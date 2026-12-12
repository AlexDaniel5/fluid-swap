package fluidswap;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * The game's levels, read from plain-text files {@code levels/level1.txt},
 * {@code level2.txt}, ... (the format is described in {@link LevelFile}).
 * The levels are the files numbered 1, 2, 3 ... up to the first missing
 * number, so adding {@code level6.txt} adds a sixth level.
 *
 * <p>{@link #build(int)} reads level {@code n} (0-based) from disk each time
 * and checks it with {@link LevelValidator}, so an edited file takes effect
 * the next time the level starts (or at once with F5 in debug mode). A
 * broken file throws a {@link LevelFile.LevelException} naming the file and
 * line.
 *
 * <p>The folder is the {@code fluidswap.levels} system property if set;
 * otherwise the first of {@code ./levels} or {@code levels} next to the
 * compiled classes' folder that holds a {@code level1.txt}.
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

    private static final File DIR = findLevelDir();

    /** Number of levels in the game (0 if no level files were found). */
    public static final int COUNT = countLevels();

    private static final String[] NAMES = readNames();

    /** The folder the levels are read from (it may not exist). */
    public static File dir() {
        return DIR;
    }

    /** The file level {@code n} (0-based) is read from. */
    public static Path file(int n) {
        return new File(DIR, "level" + (n + 1) + ".txt").toPath();
    }

    /** Display name of level {@code n} (0-based), as its file last said. */
    public static String name(int n) {
        return NAMES[n];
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
        return loaded;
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

    private static File findLevelDir() {
        String prop = System.getProperty("fluidswap.levels");
        if (prop != null) return new File(prop); // asked for by name: no fallback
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
            if (new File(f, "level1.txt").isFile()) return f;
        }
        return candidates.get(0);
    }

    private static int countLevels() {
        int n = 0;
        while (new File(DIR, "level" + (n + 1) + ".txt").isFile()) n++;
        return n;
    }

    /** Each file's name line, without parsing the rest (a broken level still gets a menu slot). */
    private static String[] readNames() {
        String[] names = new String[COUNT];
        for (int i = 0; i < COUNT; i++) {
            names[i] = "Level " + (i + 1);
            try {
                for (String line : Files.readAllLines(file(i), StandardCharsets.UTF_8)) {
                    String s = line.strip();
                    if (s.regionMatches(true, 0, "name", 0, 4) && s.length() > 4
                            && Character.isWhitespace(s.charAt(4))) {
                        int hash = s.indexOf('#');
                        String name = (hash >= 0 ? s.substring(4, hash) : s.substring(4)).strip();
                        if (!name.isEmpty()) names[i] = name;
                        break;
                    }
                }
            } catch (IOException ignored) {
                // build() will report it properly
            }
        }
        return names;
    }
}
