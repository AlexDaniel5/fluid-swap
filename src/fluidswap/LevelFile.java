package fluidswap;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The plain-text level format: one thing per line, a keyword followed by
 * numbers, in px with y pointing down. {@code #} starts a comment. A level is
 * read with {@link #parse} and can be written back out with {@link #format}.
 *
 * <pre>
 * name      The Floating Pools        # shown on the menus
 * size      2800 1700                 # world width, height (the camera clamps to it)
 * spawn     540 1080                  # the player's centre at the start of every life
 * par       12.5                      # optional: the gold-medal time in seconds
 *
 * block     x y w h  solid|grass|cracked
 * water     x y w h  [flowX flowY]    # a still pool, or one with a current (px/s)
 * lava      x y w h  [flowX flowY]
 * waterfall x y w h                   # should start and end inside pools
 * platform  x y w                     # one-way: land on it from above, pass up through it
 * hazard    x y w h                   # touching it is a fall into the pit
 * urchin    x y body spine            # centre, shell radius, spine length
 * finish    x y w h                   # the flag's trigger; a block top must lie inside it
 * pearl     x y                       # centre of the hidden pearl
 * checkpoint x y                      # a lantern; deaths respawn here (player centre) once it is lit
 * wisp      x y [x2 y2 period [phase]]  # a void wisp: hovering, or patrolling x,y <-> x2,y2 (round trip s)
 * brazier   x y id [lit]              # base centre on a block top; fire lights it, water douses it
 * gate      x y w h id [unlit]        # solid until every brazier 'id' is lit (unlit: until none is)
 *
 * hint      x y w h  Jump, then {dash} dash   # a tip shown while the player is in the box
 * </pre>
 *
 * {@code name}, {@code size} and {@code spawn} must each appear exactly once,
 * and {@code par} at most once; everything else may appear any number of
 * times, in any order. Mistakes are reported as {@code file:line: message}.
 */
public final class LevelFile {

    private LevelFile() {}

    /** A level file that can't be read, or whose layout is broken. */
    public static final class LevelException extends RuntimeException {
        public LevelException(String message) {
            super(message);
        }
    }

    /** A parsed level: its name, a freshly built world, and where each object came from. */
    public record Loaded(String name, World world, Map<Object, Integer> lines) {
        /** " (line N)" for an object from the file, or "". */
        public String lineOf(Object o) {
            Integer n = lines.get(o);
            return n == null ? "" : " (line " + n + ")";
        }
    }

    /** Read and parse a level file. */
    public static Loaded read(Path file) {
        List<String> text;
        try {
            text = Files.readAllLines(file, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new LevelException(file + ": can't read it (" + e.getMessage() + ")");
        }
        return parse(file.toString(), text);
    }

    /** Parse a level from its lines; {@code source} names it in error messages. */
    public static Loaded parse(String source, List<String> text) {
        String name = null;
        double[] size = null, spawn = null, par = null;
        int nameLine = 0, sizeLine = 0, spawnLine = 0, parLine = 0;
        // Objects wait until the spawn is known (the World is built around the player).
        List<Object> objects = new ArrayList<>();
        Map<Object, Integer> lines = new IdentityHashMap<>();
        List<String> errors = new ArrayList<>();
        java.util.Set<String> mentioned = new java.util.HashSet<>(); // keywords seen, even if malformed

        for (int i = 0; i < text.size(); i++) {
            int n = i + 1;
            String line = text.get(i);
            int hash = line.indexOf('#');
            if (hash >= 0) line = line.substring(0, hash);
            line = line.strip();
            if (line.isEmpty()) continue;
            String[] tok = line.split("\\s+");
            String key = tok[0].toLowerCase(Locale.ROOT);
            mentioned.add(key);
            try {
                Object made = null;
                switch (key) {
                    case "name" -> {
                        if (name != null) throw new IllegalArgumentException("a second name (the first is on line " + nameLine + ")");
                        name = line.substring(tok[0].length()).strip();
                        if (name.isEmpty()) throw new IllegalArgumentException("name needs some text");
                        nameLine = n;
                    }
                    case "size" -> {
                        if (size != null) throw new IllegalArgumentException("a second size (the first is on line " + sizeLine + ")");
                        size = numbers(tok, 2, 2);
                        if (size[0] <= 0 || size[1] <= 0) throw new IllegalArgumentException("size must be positive");
                        sizeLine = n;
                    }
                    case "spawn" -> {
                        if (spawn != null) throw new IllegalArgumentException("a second spawn (the first is on line " + spawnLine + ")");
                        spawn = numbers(tok, 2, 2);
                        spawnLine = n;
                    }
                    case "par" -> {
                        if (par != null) throw new IllegalArgumentException("a second par (the first is on line " + parLine + ")");
                        par = numbers(tok, 1, 1);
                        if (par[0] <= 0) throw new IllegalArgumentException("par must be a positive number of seconds");
                        parLine = n;
                    }
                    case "block" -> {
                        if (tok.length != 6) throw new IllegalArgumentException("block needs x y w h and a type (solid, grass or cracked)");
                        double[] v = numbers(java.util.Arrays.copyOf(tok, 5), 4, 4);
                        made = new Block(v[0], v[1], positive(v[2]), positive(v[3]), blockType(tok[5]));
                    }
                    case "water", "lava" -> {
                        double[] v = numbers(tok, 4, 6);
                        if (v.length == 5) throw new IllegalArgumentException("a current needs both flowX and flowY");
                        double fx = v.length == 6 ? v[4] : 0, fy = v.length == 6 ? v[5] : 0;
                        made = new Water(v[0], v[1], positive(v[2]), positive(v[3]), fx, fy,
                                key.equals("lava") ? Water.Kind.LAVA : Water.Kind.WATER);
                    }
                    case "waterfall" -> {
                        double[] v = numbers(tok, 4, 4);
                        made = new Waterfall(v[0], v[1], positive(v[2]), positive(v[3]));
                    }
                    case "platform" -> {
                        double[] v = numbers(tok, 3, 3);
                        made = new Platform(v[0], v[1], positive(v[2]));
                    }
                    case "hazard" -> {
                        double[] v = numbers(tok, 4, 4);
                        made = new Hazard(v[0], v[1], positive(v[2]), positive(v[3]));
                    }
                    case "urchin" -> {
                        double[] v = numbers(tok, 4, 4);
                        made = new Urchin(v[0], v[1], positive(v[2]), v[3]);
                    }
                    case "finish" -> {
                        double[] v = numbers(tok, 4, 4);
                        made = new Finish(v[0], v[1], positive(v[2]), positive(v[3]));
                    }
                    case "pearl" -> {
                        double[] v = numbers(tok, 2, 2);
                        made = new Pearl(v[0], v[1]);
                    }
                    case "checkpoint" -> {
                        double[] v = numbers(tok, 2, 2);
                        made = new Checkpoint(v[0], v[1]);
                    }
                    case "wisp" -> {
                        double[] v = numbers(tok, 2, 6);
                        if (v.length == 3 || v.length == 4) {
                            throw new IllegalArgumentException("wisp needs x y, or x y x2 y2 period [phase]");
                        }
                        if (v.length == 2) {
                            made = Wisp.hovering(v[0], v[1]);
                        } else {
                            if (v[4] <= 0) throw new IllegalArgumentException("a wisp's period must be positive seconds");
                            double phase = v.length == 6 ? v[5] : 0;
                            if (phase < 0 || phase >= 1) throw new IllegalArgumentException("a wisp's phase must be in 0..1");
                            made = new Wisp(v[0], v[1], v[2], v[3], v[4], phase);
                        }
                    }
                    case "brazier" -> {
                        if (tok.length < 4 || tok.length > 5) throw new IllegalArgumentException("brazier needs x y id [lit]");
                        double[] v = numbers(java.util.Arrays.copyOf(tok, 3), 2, 2);
                        boolean lit = false;
                        if (tok.length == 5) {
                            if (!tok[4].equalsIgnoreCase("lit")) throw new IllegalArgumentException("a brazier's last word can only be 'lit'");
                            lit = true;
                        }
                        made = new Brazier(v[0], v[1], id(tok[3]), lit);
                    }
                    case "gate" -> {
                        if (tok.length < 6 || tok.length > 7) throw new IllegalArgumentException("gate needs x y w h id [lit|unlit]");
                        double[] v = numbers(java.util.Arrays.copyOf(tok, 5), 4, 4);
                        boolean whenLit = true;
                        if (tok.length == 7) {
                            if (tok[6].equalsIgnoreCase("unlit")) whenLit = false;
                            else if (!tok[6].equalsIgnoreCase("lit")) throw new IllegalArgumentException("a gate opens when its braziers are 'lit' or 'unlit'");
                        }
                        made = new Gate(v[0], v[1], positive(v[2]), positive(v[3]), id(tok[5]), whenLit);
                    }
                    case "hint" -> {
                        if (tok.length < 6) throw new IllegalArgumentException("hint needs x y w h and some text");
                        double[] v = numbers(java.util.Arrays.copyOf(tok, 5), 4, 4);
                        made = new HintZone(v[0], v[1], positive(v[2]), positive(v[3]), line.split("\\s+", 6)[5]);
                    }
                    default -> throw new IllegalArgumentException("unknown keyword '" + tok[0]
                            + "' (expected name, size, spawn, par, block, water, lava, waterfall,"
                            + " platform, hazard, urchin, finish, pearl, checkpoint, wisp, brazier, gate or hint)");
                }
                if (made != null) {
                    objects.add(made);
                    lines.put(made, n);
                }
            } catch (IllegalArgumentException e) {
                errors.add(source + ":" + n + ": " + e.getMessage());
            }
        }
        // (A line that was there but broken has been reported already.)
        if (name == null && !mentioned.contains("name")) errors.add(source + ": missing 'name'");
        if (size == null && !mentioned.contains("size")) errors.add(source + ": missing 'size'");
        if (spawn == null && !mentioned.contains("spawn")) errors.add(source + ": missing 'spawn'");
        if (!errors.isEmpty()) throw new LevelException(String.join("\n", errors));

        World world = new World(new Player(spawn[0], spawn[1], Level.PLAYER_RADIUS));
        world.setSize(size[0], size[1]);
        if (par != null) world.setPar(par[0]);
        for (Object o : objects) {
            if (o instanceof Block b) world.addBlock(b);
            else if (o instanceof Water w) world.addWater(w);
            else if (o instanceof Waterfall f) world.addWaterfall(f);
            else if (o instanceof Platform p) world.addPlatform(p);
            else if (o instanceof Hazard h) world.addHazard(h);
            else if (o instanceof Urchin u) world.addUrchin(u);
            else if (o instanceof Finish g) world.addFinish(g);
            else if (o instanceof Pearl p) world.addPearl(p);
            else if (o instanceof Checkpoint c) world.addCheckpoint(c);
            else if (o instanceof Wisp wp) world.addWisp(wp);
            else if (o instanceof Brazier b) world.addBrazier(b);
            else if (o instanceof Gate g) world.addGate(g);
            else if (o instanceof HintZone h) world.addHint(h);
        }
        return new Loaded(name, world, lines);
    }

    /**
     * Write a world out in this format (no comments; one section per kind).
     * {@code parse(format(w))} rebuilds the same level. It is the level as it
     * was built, whatever has been smashed or lit since.
     */
    public static String format(String name, World w) {
        StringBuilder sb = new StringBuilder();
        sb.append("name ").append(name).append('\n');
        sb.append("size ").append(num(w.width())).append(' ').append(num(w.height())).append('\n');
        sb.append("spawn ").append(num(w.spawnX())).append(' ').append(num(w.spawnY())).append('\n');
        if (w.par() > 0) sb.append("par ").append(num(w.par())).append('\n');
        for (Block b : w.layoutBlocks()) {
            line(sb, "block", b.x, b.y, b.width, b.height).append(' ')
                    .append(b.type.name().toLowerCase(Locale.ROOT)).append('\n');
        }
        for (Water l : w.waters()) {
            line(sb, l.kind == Water.Kind.LAVA ? "lava" : "water", l.x, l.y, l.width, l.height);
            if (l.hasCurrent()) sb.append(' ').append(num(l.flowX)).append(' ').append(num(l.flowY));
            sb.append('\n');
        }
        for (Waterfall f : w.waterfalls()) line(sb, "waterfall", f.x, f.y, f.width, f.height).append('\n');
        for (Platform p : w.platforms()) line(sb, "platform", p.x, p.y, p.width).append('\n');
        for (Hazard h : w.hazards()) line(sb, "hazard", h.x, h.y, h.width, h.height).append('\n');
        for (Urchin u : w.urchins()) line(sb, "urchin", u.x, u.y, u.bodyRadius, u.spineLength).append('\n');
        for (Finish g : w.finishes()) line(sb, "finish", g.x, g.y, g.width, g.height).append('\n');
        for (Pearl p : w.pearls()) line(sb, "pearl", p.centerX(), p.centerY()).append('\n');
        for (Checkpoint c : w.checkpoints()) line(sb, "checkpoint", c.standX, c.standY).append('\n');
        for (Wisp wp : w.wisps()) {
            if (wp.period <= 0) {
                line(sb, "wisp", wp.x1, wp.y1).append('\n');
            } else {
                line(sb, "wisp", wp.x1, wp.y1, wp.x2, wp.y2, wp.period);
                if (wp.phase != 0) sb.append(' ').append(num(wp.phase));
                sb.append('\n');
            }
        }
        for (Brazier b : w.braziers()) {
            line(sb, "brazier", b.centerX(), b.bottom()).append(' ').append(b.id)
                    .append(b.startsLit ? " lit" : "").append('\n');
        }
        for (Gate g : w.gates()) {
            line(sb, "gate", g.x, g.y, g.width, g.height).append(' ').append(g.id)
                    .append(g.opensWhenLit ? "" : " unlit").append('\n');
        }
        for (HintZone h : w.hints()) line(sb, "hint", h.x, h.y, h.width, h.height).append(' ').append(h.text).append('\n');
        return sb.toString();
    }

    private static StringBuilder line(StringBuilder sb, String key, double... v) {
        sb.append(key);
        for (double d : v) sb.append(' ').append(num(d));
        return sb;
    }

    /** A number as written in a level file: no ".0" on whole numbers. */
    static String num(double d) {
        return d == Math.rint(d) && Math.abs(d) < 1e15 ? Long.toString((long) d) : Double.toString(d);
    }

    /** The numbers after the keyword: between {@code min} and {@code max} of them. */
    private static double[] numbers(String[] tok, int min, int max) {
        int count = tok.length - 1;
        if (count < min || count > max) {
            String want = min == max ? String.valueOf(min) : min + " or " + max;
            throw new IllegalArgumentException(tok[0] + " needs " + want + " numbers, got " + count);
        }
        double[] v = new double[count];
        for (int i = 0; i < count; i++) {
            try {
                v[i] = Double.parseDouble(tok[i + 1]);
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("'" + tok[i + 1] + "' is not a number");
            }
            if (!Double.isFinite(v[i])) throw new IllegalArgumentException("'" + tok[i + 1] + "' is not a finite number");
        }
        return v;
    }

    private static double positive(double v) {
        if (v <= 0) throw new IllegalArgumentException("widths and heights must be positive (got " + num(v) + ")");
        return v;
    }

    /** A brazier/gate id: letters, digits, '-' and '_'. */
    private static String id(String s) {
        if (!s.matches("[A-Za-z0-9_-]+")) throw new IllegalArgumentException("'" + s + "' isn't a usable id (letters, digits, - and _)");
        return s;
    }

    private static Block.Type blockType(String s) {
        return switch (s.toLowerCase(Locale.ROOT)) {
            case "solid" -> Block.Type.SOLID;
            case "grass" -> Block.Type.GRASS;
            case "cracked" -> Block.Type.CRACKED;
            default -> throw new IllegalArgumentException("unknown block type '" + s + "' (solid, grass or cracked)");
        };
    }
}
