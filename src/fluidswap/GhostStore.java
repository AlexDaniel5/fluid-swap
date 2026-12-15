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
 * Keeps each level's best-run {@link Ghost}, in memory and in a small binary
 * file per level ({@code ghosts/levelN.ghost} under {@link #home()}).
 *
 * <p>Like {@link Settings}, storage is best-effort: if the folder can't be
 * written, the game prints one line and keeps ghosts for the session only.
 * A file that is unreadable, or recorded on a different layout of its level,
 * is ignored.
 */
final class GhostStore {

    private final Path dir; // null: memory only
    private final Map<Integer, Ghost> ghosts = new HashMap<>();
    private final Map<Integer, Boolean> loaded = new HashMap<>();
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

    private Path file(int index) {
        return dir.resolve("level" + (index + 1) + ".ghost");
    }

    /**
     * Level {@code index}'s (0-based) best ghost, or null if there is none
     * recorded on this layout ({@code fingerprint}).
     */
    Ghost best(int index, long fingerprint) {
        if (dir != null && !loaded.containsKey(index)) {
            loaded.put(index, true);
            Path f = file(index);
            if (Files.isRegularFile(f)) {
                try (DataInputStream in = new DataInputStream(new BufferedInputStream(Files.newInputStream(f)))) {
                    ghosts.put(index, Ghost.read(in));
                } catch (IOException | RuntimeException e) {
                    System.err.println("[ghosts] Ignoring an unreadable ghost file " + f + " (" + e + ")");
                }
            }
        }
        Ghost g = ghosts.get(index);
        return g != null && g.fingerprint == fingerprint ? g : null;
    }

    /**
     * Offer a finished run: it becomes the level's ghost if there is none for
     * this layout or it is faster. True if it was kept.
     */
    boolean offer(int index, Ghost run) {
        Ghost cur = best(index, run.fingerprint);
        if (cur != null && cur.time() <= run.time()) return false;
        ghosts.put(index, run);
        loaded.put(index, true);
        if (dir != null) {
            try {
                Files.createDirectories(dir);
                Path tmp = dir.resolve("level" + (index + 1) + ".ghost.tmp");
                try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(tmp)))) {
                    run.write(out);
                }
                Files.move(tmp, file(index), StandardCopyOption.REPLACE_EXISTING);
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
