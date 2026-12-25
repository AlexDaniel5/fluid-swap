package fluidswap;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.Map;

/**
 * Keeps the best-run {@link Ghost} of each layout of each level, in memory
 * and in a small binary file each ({@code ghosts/levelN-<fingerprint>.ghost}
 * under {@link #home()}). So a rebuilt level, or another set of levels, never
 * costs a level its ghost. Older versions kept one {@code levelN.ghost} per
 * level; it is still read, but never written.
 *
 * <p>Like {@link Settings}, storage is best-effort: if the folder can't be
 * written, the game prints one line and keeps ghosts for the session only.
 * A file that is unreadable, or isn't of the layout asked for, is ignored.
 */
final class GhostStore {

    private final Path dir; // null: memory only
    // By file name; null where there is none to be found.
    private final Map<String, Ghost> ghosts = new HashMap<>();
    private boolean warned;

    private GhostStore(Path dir) {
        this.dir = dir;
    }

    /** The game's own folder: {@code -Dfluidswap.home} if set, else {@code ~/.fluidswap}. */
    static Path home() {
        String prop = System.getProperty("fluidswap.home");
        return prop != null ? Path.of(prop) : Path.of(System.getProperty("user.home"), ".fluidswap");
    }

    /** The store under {@link #home()}. */
    static GhostStore open() {
        return new GhostStore(home().resolve("ghosts"));
    }

    /** A store in {@code dir} (tests). */
    static GhostStore at(Path dir) {
        return new GhostStore(dir);
    }

    /** A store that keeps ghosts in memory only. */
    static GhostStore memoryOnly() {
        return new GhostStore(null);
    }

    private static String fileName(int index, long fingerprint) {
        return "level" + (index + 1) + "-" + String.format("%08x", fingerprint) + ".ghost";
    }

    /**
     * Level {@code index}'s (0-based) best ghost, or null if there is none
     * recorded on this layout ({@code fingerprint}).
     */
    Ghost best(int index, long fingerprint) {
        String name = fileName(index, fingerprint);
        if (!ghosts.containsKey(name)) {
            Ghost g = read(name, fingerprint);
            if (g == null) g = read("level" + (index + 1) + ".ghost", fingerprint); // an older version's
            ghosts.put(name, g);
        }
        return ghosts.get(name);
    }

    /** The ghost in the file {@code name}, or null if it isn't there, or isn't of this layout. */
    private Ghost read(String name, long fingerprint) {
        if (dir == null) return null;
        Path f = dir.resolve(name);
        if (!Files.isRegularFile(f)) return null;
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(Files.newInputStream(f)))) {
            Ghost g = Ghost.read(in);
            return g.fingerprint == fingerprint ? g : null;
        } catch (IOException | RuntimeException e) {
            System.err.println("[ghosts] Ignoring an unreadable ghost file " + f + " (" + e + ")");
            return null;
        }
    }

    /**
     * Offer a finished run: it becomes the level's ghost if there is none for
     * this layout or it is faster. True if it was kept.
     */
    boolean offer(int index, Ghost run) {
        Ghost cur = best(index, run.fingerprint);
        if (cur != null && cur.time() <= run.time()) return false;
        String name = fileName(index, run.fingerprint);
        ghosts.put(name, run);
        if (dir != null) {
            try {
                Files.createDirectories(dir);
                Path tmp = dir.resolve(name + ".tmp");
                try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(tmp)))) {
                    run.write(out);
                }
                Files.move(tmp, dir.resolve(name), StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException | RuntimeException e) {
                if (!warned) {
                    warned = true;
                    System.err.println("[ghosts] Can't save ghosts in " + dir + "; they last for this session only.");
                }
            }
        }
        return true;
    }
}
