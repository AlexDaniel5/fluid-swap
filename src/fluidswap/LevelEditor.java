package fluidswap;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A level file being edited: what's selected, the changes that can be made to
 * it, undo and redo, and saving. {@link EditorScreen} draws it and turns the
 * mouse and keys into these calls.
 *
 * <p>Everything is a line of the file, so an edit is an edit of its
 * {@link LevelText}. One that would leave something that can't be read is
 * refused, so there is always a {@link #world()} to show. Its layout may still
 * have {@link #problems()} (blocks half way through being moved overlap); those
 * only have to be gone before it is played or saved.
 */
final class LevelEditor {

    /** What things snap to, in px. */
    static final int GRID = 10;

    /** What can be added: its name in the palette, and its line, given where it goes. */
    enum Kind {
        SOLID("Block", "block %s %s 200 40 solid"),
        GRASS("Grass", "block %s %s 200 40 grass"),
        CRACKED("Cracked", "block %s %s 200 40 cracked"),
        PLATFORM("Platform", "platform %s %s 200"),
        WATER("Water", "water %s %s 200 140"),
        LAVA("Lava", "lava %s %s 200 140"),
        WATERFALL("Waterfall", "waterfall %s %s 60 200"),
        HAZARD("Hazard", "hazard %s %s 200 40"),
        URCHIN("Urchin", "urchin %s %s 18 14"),
        WISP("Wisp", "wisp %s %s"),
        PEARL("Pearl", "pearl %s %s"),
        LANTERN("Lantern", "checkpoint %s %s"),
        BRAZIER("Brazier", "brazier %s %s ID"),
        GATE("Gate", "gate %s %s 40 200 ID"),
        FINISH("Flag", "finish %s %s 160 110"),
        TIP("Tip", "hint %s %s 200 200 Your tip here");

        final String label;
        private final String line;

        Kind(String label, String line) {
            this.label = label;
            this.line = line;
        }
    }

    /** Something with a place in the level: its line (from 0), and the box it's in. */
    record Item(int line, double x, double y, double w, double h) {
        boolean contains(double px, double py, double slack) {
            return px >= x - slack && px <= x + w + slack && py >= y - slack && py <= y + h + slack;
        }
    }

    /** What a drag has hold of, as bits: some of the box's edges, a wisp's far end, or none (all of it moves). */
    static final int LEFT = 1, RIGHT = 2, TOP = 4, BOTTOM = 8, FAR_END = 16;

    /** Lines that are x y w h: they can be resized from any side. */
    private static final Set<String> BOXES =
            Set.of("block", "water", "lava", "waterfall", "hazard", "finish", "gate", "hint");

    private record Moment(LevelText text, int selected) {}

    private static final int MOST_UNDO = 500;

    private final Path file;
    private LevelText text;
    private LevelText saved; // as it is on disk, as far as we know
    private LevelFile.Loaded loaded;
    private List<Item> items;
    private List<String> problems;
    private int selected = -1; // a line, or -1
    private String refused;
    private boolean overwrite; // the file was changed by something else, and the player has been told

    private final Deque<Moment> undo = new ArrayDeque<>(), redo = new ArrayDeque<>();
    private Object lastStep; // edits in a row with the same one of these undo together

    // The drag under way: what it started from, where, and what it has hold of.
    private Moment dragFrom;
    private double dragX, dragY;
    private int dragPart;
    private boolean drawing; // a new thing is being drawn, from its first corner

    /** Open a level file. Throws {@link LevelFile.LevelException}, saying why, if it can't be edited. */
    LevelEditor(Path file) {
        this.file = file;
        if (file.getFileSystem() != FileSystems.getDefault()) {
            throw new LevelFile.LevelException("The levels inside the JAR can't be edited: put a levels folder beside it");
        }
        LevelText read = read();
        show(read, read.parse(file.getFileName().toString()), -1);
        saved = read;
    }

    private LevelText read() {
        try {
            return LevelText.of(Files.readString(file, StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new LevelFile.LevelException(file.getFileName() + ": can't read it (" + e.getMessage() + ")");
        }
    }

    // ---------------------------------------------------------------- what's there

    LevelText text() {
        return text;
    }

    /** The level as it is now, before anyone has played it. */
    World world() {
        return loaded.world();
    }

    /** The level as it is now, to play. */
    World play() {
        return text.parse(file.getFileName().toString()).world();
    }

    /** What's wrong with the layout: it can't be played or saved until this is empty. */
    List<String> problems() {
        return problems;
    }

    /** True if there are changes that haven't been saved. */
    boolean changed() {
        return !text.equals(saved);
    }

    /** The selected line (from 0), or -1. */
    int selected() {
        return selected;
    }

    /** Everything with a place in the level. */
    List<Item> items() {
        return items;
    }

    /** What's on line {@code line}, or null if that has no place in the level. */
    Item item(int line) {
        for (Item i : items) if (i.line == line) return i;
        return null;
    }

    /** What's at a point: the smallest, so things inside others can be reached. Null if nothing is. */
    Item at(double x, double y, double slack) {
        Item best = null;
        for (Item i : items) {
            if (!i.contains(x, y, i.h == 0 ? Math.max(slack, 6) : 0)) continue;
            if (best == null || i.w * i.h < best.w * best.h) best = i;
        }
        return best;
    }

    /** What part of the selection a drag from this point would have hold of: see {@link #LEFT}. */
    int partAt(double x, double y, double slack) {
        Item i = selected < 0 ? null : item(selected);
        if (i == null) return 0;
        String kind = text.keyword(selected);
        if (kind.equals("wisp") && text.words(selected) > 3) {
            double ex = text.number(selected, 3), ey = text.number(selected, 4);
            return Math.hypot(x - ex, y - ey) <= Wisp.RADIUS && Math.hypot(x - i.x - i.w / 2, y - i.y - i.h / 2) > Wisp.RADIUS
                    ? FAR_END : 0;
        }
        boolean box = BOXES.contains(kind);
        if (!box && !kind.equals("platform") || !i.contains(x, y, slack)) return 0;
        int part = 0;
        // On something thin, the middle still moves it.
        double inX = Math.min(slack, i.w / 4), inY = Math.min(slack, i.h / 4);
        if (x < i.x + inX) part |= LEFT; else if (x > i.x + i.w - inX) part |= RIGHT;
        if (box && y < i.y + inY) part |= TOP; else if (box && y > i.y + i.h - inY) part |= BOTTOM;
        return part;
    }

    /** Why the last change was refused, or null. Asking clears it. */
    String takeRefusal() {
        String why = refused;
        refused = null;
        return why;
    }

    // ------------------------------------------------------------------ changes

    void select(int line) {
        selected = line;
        lastStep = null;
    }

    /** Select the next line that says something, or the one before ({@code dir} -1), wrapping round. */
    void selectNext(int dir) {
        int n = text.size(), i = selected < 0 && dir < 0 ? 0 : selected;
        do i = Math.floorMod(i + dir, n); while (text.keyword(i).isEmpty()); // (there's always a name)
        select(i);
    }

    /**
     * Change the text, unless what it would say can't be read. Edits in a row
     * with the same {@code step} (not null) are undone together.
     */
    private boolean change(LevelText next, int select, Object step) {
        LevelFile.Loaded read;
        try {
            read = next.parse("");
        } catch (LevelFile.LevelException e) {
            String first = e.getMessage().lines().findFirst().orElse("");
            refused = first.replaceFirst("^:(\\d+): ", "Line $1: ").replaceFirst("^: ", "");
            return false;
        }
        if (step == null || !step.equals(lastStep)) {
            undo.push(new Moment(text, selected));
            if (undo.size() > MOST_UNDO) undo.removeLast();
        }
        redo.clear();
        lastStep = step;
        overwrite = false;
        show(next, read, select);
        return true;
    }

    private void show(LevelText next, LevelFile.Loaded read, int select) {
        text = next;
        loaded = read;
        selected = select;
        World w = read.world();
        problems = LevelValidator.validate(w, read::lineOf);
        items = new ArrayList<>();
        double r = w.player.radius();
        items.add(new Item(next.find("spawn"), w.spawnX() - r, w.spawnY() - r, 2 * r, 2 * r));
        for (Map.Entry<Object, Integer> e : read.lines().entrySet()) {
            int line = e.getValue() - 1;
            if (e.getKey() instanceof Rect b) {
                items.add(new Item(line, b.x, b.y, b.width, b.height));
            } else if (e.getKey() instanceof Urchin u) {
                items.add(round(line, u.x, u.y, u.outerRadius()));
            } else if (e.getKey() instanceof Wisp ws) {
                items.add(round(line, ws.x1, ws.y1, Wisp.RADIUS));
            }
        }
        items.sort((a, b) -> Integer.compare(a.line, b.line));
    }

    private static Item round(int line, double x, double y, double r) {
        return new Item(line, x - r, y - r, 2 * r, 2 * r);
    }

    void undo() {
        step(undo, redo);
    }

    void redo() {
        step(redo, undo);
    }

    private void step(Deque<Moment> from, Deque<Moment> to) {
        if (from.isEmpty()) return;
        to.push(new Moment(text, selected));
        Moment m = from.pop();
        lastStep = null;
        show(m.text, m.text.parse(""), m.selected);
    }

    /** Put {@code line} in place of the selected one. False (see {@link #takeRefusal}) if it can't be read. */
    boolean rewrite(String line) {
        return selected >= 0 && change(text.withLine(selected, line), selected, null);
    }

    /** Add a line after the selected one, or at the end, and select it. */
    boolean insert(String line) {
        int at = selected >= 0 ? selected + 1 : text.end();
        return change(text.withInserted(at, line), at, null);
    }

    void delete() {
        if (selected >= 0) change(text.without(selected), -1, null);
    }

    /** Copy the selected line, a little down and to the right of it. */
    void duplicate() {
        if (selected < 0 || item(selected) == null) return;
        LevelText next = text.withInserted(selected + 1, text.line(selected));
        change(moved(next, selected + 1, 2 * GRID, 2 * GRID), selected + 1, null);
    }

    /** Move the selection by this much. */
    void nudge(double dx, double dy) {
        if (selected >= 0 && item(selected) != null) change(moved(text, selected, dx, dy), selected, "nudge " + selected);
    }

    private static LevelText moved(LevelText t, int line, double dx, double dy) {
        // Everything with a place has it first; a wisp's far end goes with it.
        LevelText out = t.withNumber(line, 1, t.number(line, 1) + dx).withNumber(line, 2, t.number(line, 2) + dy);
        if (!t.keyword(line).equals("wisp") || t.words(line) <= 3) return out;
        return out.withNumber(line, 3, t.number(line, 3) + dx).withNumber(line, 4, t.number(line, 4) + dy);
    }

    // --------------------------------------------------------------------- drags

    /** Take hold of the selection at a point: {@code part} of it (see {@link #partAt}), or all of it. */
    void grab(double x, double y, int part) {
        dragFrom = new Moment(text, selected);
        dragX = x;
        dragY = y;
        dragPart = part;
        drawing = false;
        lastStep = null;
    }

    /**
     * Add a new {@code kind} at a point, and take hold of it: dragging on
     * draws it to size, if it has one, and moves it if not.
     */
    void draw(Kind kind, double x, double y) {
        double gx = snap(x, GRID), gy = snap(y, GRID);
        String id = !world().gates().isEmpty() ? world().gates().get(0).id
                : !world().braziers().isEmpty() ? world().braziers().get(0).id : "a";
        String line = String.format(kind.line, LevelFile.num(gx), LevelFile.num(gy)).replace(" ID", " " + id);
        if (!insert(line)) return;
        grab(x, y, kind == Kind.PLATFORM ? RIGHT : BOXES.contains(text.keyword(selected)) ? RIGHT | BOTTOM : 0);
        drawing = dragPart != 0;
        lastStep = dragFrom; // (adding it and drawing it undo as one)
    }

    boolean dragging() {
        return dragFrom != null;
    }

    /** The pointer is here now. {@code fine}: go by single px, not the grid. */
    void dragTo(double x, double y, boolean fine) {
        if (dragFrom == null || dragFrom.selected < 0) return;
        LevelText from = dragFrom.text, next;
        int line = dragFrom.selected;
        double dx = x - dragX, dy = y - dragY;
        if (dragPart == FAR_END) {
            next = from.withNumber(line, 3, slid(from.number(line, 3), dx, fine))
                    .withNumber(line, 4, slid(from.number(line, 4), dy, fine));
        } else if (dragPart == 0) {
            double x0 = from.number(line, 1), y0 = from.number(line, 2);
            next = moved(from, line, slid(x0, dx, fine) - x0, slid(y0, dy, fine) - y0);
        } else {
            if (drawing && Math.hypot(dx, dy) < GRID) return; // a click leaves it the size it comes in
            next = resized(from, line, x, y, dx, dy, fine);
        }
        if (!next.equals(text)) change(next, line, dragFrom);
    }

    private LevelText resized(LevelText from, int line, double x, double y, double dx, double dy, boolean fine) {
        LevelText next = from;
        for (int axis = 0; axis < 2; axis++) {
            boolean near = (dragPart & (axis == 0 ? LEFT : TOP)) != 0, far = (dragPart & (axis == 0 ? RIGHT : BOTTOM)) != 0;
            if (!near && !far) continue;
            int at = 1 + axis, size = 3 + axis;
            double a = from.number(line, at), length = from.number(line, size), b = a + length;
            double least = Math.min(length, fine ? 1 : GRID), by = axis == 0 ? dx : dy;
            if (drawing) {
                b = Math.max(a + GRID, snap(axis == 0 ? x : y, fine ? 1 : GRID));
            } else if (near) {
                a = Math.min(slid(a, by, fine), b - least);
            } else {
                b = Math.max(slid(b, by, fine), a + least);
            }
            next = next.withNumber(line, at, a).withNumber(line, size, b - a);
        }
        return next;
    }

    void drop() {
        dragFrom = null;
        lastStep = null;
    }

    private static double snap(double v, int grid) {
        return Math.rint(v / grid) * grid;
    }

    /** {@code v} moved by about {@code by}, onto the grid; where it was, on it or not, until that's half a square. */
    private static double slid(double v, double by, boolean fine) {
        if (fine) return Math.abs(by) < 0.5 ? v : Math.rint(v + by);
        return Math.abs(by) < GRID / 2.0 ? v : snap(v + by, GRID);
    }

    // ---------------------------------------------------------------------- files

    /**
     * Write it to its file. Returns null, or why it wasn't: the layout has
     * problems (the game wouldn't load it), or something else has changed the
     * file since it was read (saving again then overwrites it).
     */
    String save() {
        if (!problems.isEmpty()) return "Not saved: " + problems.get(0);
        try {
            Path to = file;
            String now = null;
            try {
                to = file.toRealPath(); // through a link, not over it
                now = Files.readString(to, StandardCharsets.UTF_8);
            } catch (NoSuchFileException e) {
                // gone: that's a change too
            }
            if (!overwrite && !saved.text().equals(now)) {
                overwrite = true;
                return "Not saved: the file has changed since. Save again to replace it, or F5 to read it";
            }
            // All of it or none of it: written beside the file, then moved over it.
            Path beside = to.resolveSibling(to.getFileName() + ".tmp");
            try {
                Files.writeString(beside, text.text(), StandardCharsets.UTF_8);
                keepPermissions(to, beside);
                try {
                    Files.move(beside, to, StandardCopyOption.ATOMIC_MOVE);
                } catch (AtomicMoveNotSupportedException e) {
                    Files.move(beside, to, StandardCopyOption.REPLACE_EXISTING);
                }
            } finally {
                Files.deleteIfExists(beside);
            }
        } catch (IOException e) {
            return "Not saved: " + e;
        }
        saved = text;
        overwrite = false;
        return null;
    }

    private static void keepPermissions(Path from, Path to) throws IOException {
        if (!Files.exists(from)) return;
        try {
            Files.setPosixFilePermissions(to, Files.getPosixFilePermissions(from));
        } catch (UnsupportedOperationException e) {
            // Windows: the folder's apply
        }
    }

    /** Read the file again, dropping any changes (which undo brings back). False if it can't be read. */
    boolean reload() {
        LevelText read;
        try {
            read = read();
        } catch (LevelFile.LevelException e) {
            refused = e.getMessage();
            return false;
        }
        if (!read.equals(text) && !change(read, -1, null)) return false;
        saved = read;
        return true;
    }
}
