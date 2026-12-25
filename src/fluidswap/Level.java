package fluidswap;

import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystem;
import java.nio.file.FileSystemAlreadyExistsException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The game's levels, read from plain-text files {@code levels/level1.txt},
 * {@code level2.txt}, ... (the format is described in {@link LevelFile}).
 * The levels are the files numbered 1, 2, 3 ... up to the first missing
 * number, so adding {@code level7.txt} adds a seventh level.
 *
 * <p>{@link #build(int)} reads level {@code n} (0-based) from disk each time
 * and checks it with {@link LevelValidator}, so an edited file takes effect
 * the next time the level starts (or at once with F5 in debug mode). A
 * broken file throws a {@link LevelFile.LevelException} naming the file and
 * line.
 *
 * <p>The folder is the {@code fluidswap.levels} system property if set;
 * otherwise the first of {@code ./levels} or {@code levels} next to the
 * compiled classes' folder (or next to the JAR) that holds a
 * {@code level1.txt}; otherwise the levels bundled inside the JAR. So a
 * {@code levels} folder beside the JAR overrides the bundled ones.
 */
public final class Level {

    // World size used before a level sets its own.
    public static final int WIDTH = 2800;
    public static final int HEIGHT = 1700;

    private Level() {}

    public static final double PLAYER_RADIUS = 20;

    // How far a finish region sinks into the platform it sits on, so a player
    // standing on the platform's top overlaps it. (The view draws the flag's
    // foot this far above the region's bottom.)
    public static final double FINISH_SINK = 10;

    private static final Path DIR = findLevelDir();

    /** Number of levels in the game (0 if no level files were found). */
    public static final int COUNT = countLevels();

    private static final String[] NAMES = new String[COUNT];
    private static final double[] PARS = new double[COUNT];
    private static final Long[] LAYOUTS = new Long[COUNT]; // null until asked for
    static {
        readHeaders();
    }

    /** The folder the levels are read from (it may not exist, or be inside the JAR). */
    public static Path dir() {
        return DIR;
    }

    /** The file level {@code n} (0-based) is read from. */
    public static Path file(int n) {
        return DIR.resolve("level" + (n + 1) + ".txt");
    }

    /** Display name of level {@code n} (0-based), as its file last said. */
    public static String name(int n) {
        return NAMES[n];
    }

    /** Level {@code n}'s (0-based) par time in seconds, as its file last said (0 if none). */
    public static double par(int n) {
        return PARS[n];
    }

    /** What {@link #layout} says of a level whose file can't be read. */
    public static final long NO_LAYOUT = -1;

    /**
     * The {@link #fingerprint} of level {@code n}'s (0-based) layout, as its
     * file last said. Best times, pearls and ghosts are kept under it.
     */
    public static long layout(int n) {
        if (LAYOUTS[n] == null) {
            try {
                LAYOUTS[n] = fingerprint(LevelFile.read(file(n)).world());
            } catch (LevelFile.LevelException e) {
                LAYOUTS[n] = NO_LAYOUT; // build() will report it properly
            }
        }
        return LAYOUTS[n];
    }

    /** Read, build and validate level {@code n} (0-based). */
    public static World build(int n) {
        return load(n).world();
    }

    /** As {@link #build}, keeping the name and source lines too. */
    public static LevelFile.Loaded load(int n) {
        if (n < 0 || n >= COUNT) {
            throw new IllegalArgumentException("no level " + (n + 1) + " (levels are 1-" + COUNT + ")");
        }
        LevelFile.Loaded loaded = load(file(n));
        NAMES[n] = loaded.name();
        PARS[n] = loaded.world().par();
        LAYOUTS[n] = fingerprint(loaded.world());
        return loaded;
    }

    /**
     * A fingerprint of a level's layout (everything but its name, par and
     * tips, written out canonically, so comments and spacing don't count). It
     * is the same at any point in a run. Ghosts, best times and pearls belong to the
     * layout they were earned on.
     */
    public static long fingerprint(World w) {
        java.util.zip.CRC32 crc = new java.util.zip.CRC32();
        String text = LevelFile.format("", w).lines()
                .filter(l -> !l.startsWith("par ") && !l.startsWith("hint ")).reduce("", (a, b) -> a + b + "\n");
        crc.update(text.getBytes(StandardCharsets.UTF_8));
        return crc.getValue();
    }

    /** Read a level file and check its layout with {@link LevelValidator}. */
    public static LevelFile.Loaded load(Path file) {
        LevelFile.Loaded loaded = LevelFile.read(file);
        List<String> problems = LevelValidator.validate(loaded.world(), loaded::lineOf);
        if (!problems.isEmpty()) {
            throw new LevelFile.LevelException(file + ": the layout has problems:\n  - "
                    + String.join("\n  - ", problems));
        }
        return loaded;
    }

    private static Path findLevelDir() {
        String prop = System.getProperty("fluidswap.levels");
        if (prop != null) return Path.of(prop); // asked for by name: no fallback
        List<File> candidates = new ArrayList<>();
        candidates.add(new File("levels"));
        try {
            File code = new File(Level.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            File parent = code.getParentFile();
            if (parent != null) candidates.add(new File(parent, "levels"));
        } catch (Exception | Error ignored) {
            // no code location (unusual class loader): the other candidates stand
        }
        for (File f : candidates) {
            if (new File(f, "level1.txt").isFile()) return f.toPath();
        }
        Path bundled = bundledLevels();
        return bundled != null ? bundled : candidates.get(0).toPath();
    }

    /** The {@code levels} folder on the class path (inside the JAR), or null. */
    private static Path bundledLevels() {
        URL url = Level.class.getResource("/levels/level1.txt");
        if (url == null) return null;
        try {
            URI uri = url.toURI();
            if (!"jar".equals(uri.getScheme())) return Path.of(uri).getParent();
            FileSystem jar;
            try {
                jar = FileSystems.newFileSystem(uri, Map.of());
            } catch (FileSystemAlreadyExistsException e) {
                jar = FileSystems.getFileSystem(uri);
            }
            return jar.getPath("/levels");
        } catch (Exception e) {
            return null;
        }
    }

    private static int countLevels() {
        int n = 0;
        while (Files.isRegularFile(file(n))) n++;
        return n;
    }

    /**
     * Each file's name and par lines, without parsing the rest (a broken
     * level still gets a menu slot).
     */
    private static void readHeaders() {
        for (int i = 0; i < COUNT; i++) {
            NAMES[i] = "Level " + (i + 1);
            try {
                for (String line : Files.readAllLines(file(i), StandardCharsets.UTF_8)) {
                    String s = line.strip();
                    int hash = s.indexOf('#');
                    if (hash >= 0) s = s.substring(0, hash).strip();
                    if (s.regionMatches(true, 0, "name", 0, 4) && s.length() > 4
                            && Character.isWhitespace(s.charAt(4))) {
                        String name = s.substring(4).strip();
                        if (!name.isEmpty()) NAMES[i] = name;
                    } else if (s.regionMatches(true, 0, "par", 0, 3) && s.length() > 3
                            && Character.isWhitespace(s.charAt(3))) {
                        try {
                            PARS[i] = Math.max(0, Double.parseDouble(s.substring(3).strip()));
                        } catch (NumberFormatException ignored) {
                            // build() will report it properly
                        }
                    }
                }
            } catch (IOException ignored) {
                // build() will report it properly
            }
        }
    }
}
