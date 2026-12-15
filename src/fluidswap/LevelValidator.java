package fluidswap;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * Static sanity checks for a built {@link World}'s terrain. Catches layout
 * mistakes that hand-placed coordinates make easy — a spawn inside a wall, a
 * finish floating in mid-air, a waterfall that doesn't reach the pools it is
 * meant to connect — before anyone has to play the level to find them.
 *
 * This checks local placement only; it does NOT prove the finish is reachable
 * (that needs a movement-aware search).
 */
public final class LevelValidator {

    private LevelValidator() {}

    /** @return human-readable problems; empty when the layout is valid. */
    public static List<String> validate(World w) {
        return validate(w, o -> "");
    }

    /**
     * As {@link #validate(World)}; {@code origin} adds where each object came
     * from to the messages (a level file's {@code " (line N)"}).
     */
    public static List<String> validate(World w, Function<Object, String> origin) {
        Function<Rect, String> where = r -> at(r) + origin.apply(r);
        List<String> problems = new ArrayList<>();
        double r = w.player.radius();
        double sl = w.spawnX() - r, st = w.spawnY() - r, sr = w.spawnX() + r, sb = w.spawnY() + r;

        for (Block b : w.blocks()) {
            if (b.overlaps(sl, st, sr, sb)) problems.add("spawn is inside a block at " + where.apply(b));
        }
        for (Hazard h : w.hazards()) {
            if (h.overlaps(sl, st, sr, sb)) problems.add("spawn is inside a hazard at " + where.apply(h));
        }

        if (w.spawnX() < 0 || w.spawnX() > w.width() || w.spawnY() < 0 || w.spawnY() > w.height()) {
            problems.add("spawn (" + (int) w.spawnX() + "," + (int) w.spawnY() + ") is outside the "
                    + (int) w.width() + "x" + (int) w.height() + " world");
        }

        if (w.finishes().isEmpty()) problems.add("level has no finish");
        for (Finish f : w.finishes()) {
            if (!hasStandableBlockUnder(w, f)) {
                problems.add("finish at " + where.apply(f) + " has no block top to stand on inside it");
            }
        }

        for (int i = 0; i < w.blocks().size(); i++) {
            for (int j = i + 1; j < w.blocks().size(); j++) {
                if (w.blocks().get(i).overlaps(w.blocks().get(j))) {
                    problems.add("blocks overlap: " + where.apply(w.blocks().get(i)) + " and " + where.apply(w.blocks().get(j)));
                }
            }
        }

        for (Waterfall f : w.waterfalls()) {
            if (!edgeInWater(w, f, f.top())) {
                problems.add("waterfall at " + where.apply(f) + " does not start inside a pool");
            }
            if (!edgeInWater(w, f, f.bottom())) {
                problems.add("waterfall at " + where.apply(f) + " does not end inside a pool");
            }
        }
        // Pearls must be in open space: not buried in terrain or a hazard.
        for (Pearl pearl : w.pearls()) {
            for (Block b : w.blocks()) {
                if (pearl.overlaps(b)) problems.add("pearl at " + where.apply(pearl) + " is inside a block at " + where.apply(b));
            }
            for (Hazard h : w.hazards()) {
                if (pearl.overlaps(h)) problems.add("pearl at " + where.apply(pearl) + " is inside a hazard at " + where.apply(h));
            }
        }
        return problems;
    }

    /** Finish completes only when grounded, so a block top must lie within it. */
    private static boolean hasStandableBlockUnder(World w, Finish f) {
        for (Block b : w.blocks()) {
            boolean xOverlap = b.right() > f.left() && b.left() < f.right();
            if (xOverlap && b.top() > f.top() && b.top() <= f.bottom()) return true;
        }
        return false;
    }

    /** True if horizontal line y (across the waterfall's width) lies within some pool. */
    private static boolean edgeInWater(World w, Waterfall f, double y) {
        for (Water water : w.waters()) {
            boolean xOverlap = water.right() > f.left() && water.left() < f.right();
            if (xOverlap && y >= water.top() && y <= water.bottom()) return true;
        }
        return false;
    }

    private static String at(Rect r) {
        return "(" + (int) r.x + "," + (int) r.y + " " + (int) r.width + "x" + (int) r.height + ")";
    }
}
