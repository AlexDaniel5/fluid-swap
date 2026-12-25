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
        // Braziers and gates come in matching sets.
        java.util.Set<String> brazierIds = new java.util.HashSet<>(), gateIds = new java.util.HashSet<>();
        for (Brazier b : w.braziers()) brazierIds.add(b.id);
        for (Gate g : w.gates()) gateIds.add(g.id);
        int ids = Sigil.ids(w).size();
        if (ids > Sigil.COUNT) {
            problems.add(ids + " brazier/gate ids, but only " + Sigil.COUNT + " sigils, so two sets would look alike");
        }
        for (Brazier b : w.braziers()) {
            if (!gateIds.contains(b.id)) problems.add("brazier at " + where.apply(b) + " drives no gate (no gate has id '" + b.id + "')");
            boolean standing = false;
            for (Block k : w.blocks()) {
                if (k.right() > b.left() && k.left() < b.right() && Math.abs(k.top() - b.bottom()) <= 1) standing = true;
            }
            if (!standing) problems.add("brazier at " + where.apply(b) + " is not standing on a block top");
        }
        for (Gate g : w.gates()) {
            if (!brazierIds.contains(g.id)) problems.add("gate at " + where.apply(g) + " has no brazier (no brazier has id '" + g.id + "')");
            for (Block k : w.blocks()) {
                if (g.overlaps(k)) problems.add("gate at " + where.apply(g) + " overlaps a block at " + where.apply(k));
            }
            if (g.overlaps(sl, st, sr, sb)) problems.add("spawn is inside a gate at " + where.apply(g));
            for (Checkpoint c : w.checkpoints()) {
                if (g.overlaps(c.standX - r, c.standY - r, c.standX + r, c.standY + r)) {
                    problems.add("checkpoint (" + (int) c.standX + "," + (int) c.standY + ")" + origin.apply(c)
                            + " is inside a gate at " + where.apply(g));
                }
            }
        }
        // A wisp hovering on the spawn would kill on arrival.
        for (Wisp wp : w.wisps()) {
            double reach = Wisp.RADIUS + r + 40;
            for (double k = 0; k <= 1.0; k += 0.05) {
                double x = wp.x1 + (wp.x2 - wp.x1) * k, y = wp.y1 + (wp.y2 - wp.y1) * k;
                if (Math.abs(x - w.spawnX()) < reach && Math.abs(y - w.spawnY()) < reach) {
                    problems.add("wisp (" + (int) wp.x1 + "," + (int) wp.y1 + ")" + origin.apply(wp)
                            + " passes within reach of the spawn");
                    break;
                }
            }
        }

        for (HintZone h : w.hints()) {
            if (!h.overlaps(0, 0, w.width(), w.height())) {
                problems.add("hint at " + where.apply(h) + " is outside the world, so it would never show");
            }
        }

        // A checkpoint is a respawn point, so it must be as safe as the spawn:
        // clear of terrain, hazards and liquids, standing on something.
        for (Checkpoint c : w.checkpoints()) {
            double cl = c.standX - r, ct = c.standY - r, cr = c.standX + r, cb = c.standY + r;
            String at = "checkpoint (" + (int) c.standX + "," + (int) c.standY + ")" + origin.apply(c);
            for (Block b : w.blocks()) {
                if (b.overlaps(cl, ct, cr, cb)) problems.add(at + " is inside a block at " + where.apply(b));
            }
            for (Hazard h : w.hazards()) {
                if (h.overlaps(cl, ct, cr, cb)) problems.add(at + " is inside a hazard at " + where.apply(h));
            }
            for (Water l : w.waters()) {
                if (l.overlaps(cl, ct, cr, cb)) problems.add(at + " is in a pool at " + where.apply(l));
            }
            for (Waterfall f : w.waterfalls()) {
                if (f.overlaps(cl, ct, cr, cb)) problems.add(at + " is in a waterfall at " + where.apply(f));
            }
            boolean standing = false;
            for (Block b : w.blocks()) {
                if (b.right() > cl && b.left() < cr && Math.abs(b.top() - cb) <= 1) standing = true;
            }
            if (!standing) problems.add(at + " is not standing on a block top (its y should be a block's top minus " + (int) r + ")");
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
