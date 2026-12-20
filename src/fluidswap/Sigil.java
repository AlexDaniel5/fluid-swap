package fluidswap;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;

/**
 * The mark a brazier shares with the gates it drives: a gem colour <em>and</em>
 * a shape, so the pairing never rests on colour alone.
 *
 * <p>Each level numbers its ids in the order they first appear (braziers
 * first, then gates), and id number {@code i} gets colour {@code i} and shape
 * {@code i}. So two ids in one level never share a mark, up to {@link #COUNT}
 * of them. The colours are the Okabe-Ito set, chosen to stay apart under
 * the common kinds of colour blindness; the shapes have distinct outlines.
 */
final class Sigil {

    /** Colours (and shapes) before they repeat. */
    static final int COUNT = 6;

    private static final Color[] COLORS = {
        new Color(213, 94, 0),    // vermilion
        new Color(86, 180, 233),  // sky blue
        new Color(0, 158, 115),   // bluish green
        new Color(240, 228, 66),  // yellow
        new Color(0, 114, 178),   // blue
        new Color(204, 121, 167), // reddish purple
    };

    static final String[] SHAPE_NAMES = {"circle", "triangle", "square", "diamond", "plus", "hourglass"};

    // 5 x 5 art-pixel shapes, '#' filled.
    private static final String[][] SHAPES = {
        {".###.", "#####", "#####", "#####", ".###."},
        {"..#..", ".###.", ".###.", "#####", "#####"},
        {"#####", "#####", "#####", "#####", "#####"},
        {"..#..", ".###.", "#####", ".###.", "..#.."},
        {"..#..", "..#..", "#####", "..#..", "..#.."},
        {"#####", ".###.", "..#..", ".###.", "#####"},
    };

    static final int SIZE = 5;

    private Sigil() { }

    /** The ids of {@code world}'s braziers and gates, each once, in the order they first appear. */
    static List<String> ids(World world) {
        List<String> ids = new ArrayList<>();
        for (Brazier b : world.braziers()) if (!ids.contains(b.id)) ids.add(b.id);
        for (Gate g : world.gates()) if (!ids.contains(g.id)) ids.add(g.id);
        return ids;
    }

    /** The mark number for {@code id} in {@code world} (0 .. {@link #COUNT}-1). */
    static int index(World world, String id) {
        int i = ids(world).indexOf(id);
        return Math.floorMod(i < 0 ? id.hashCode() : i, COUNT);
    }

    static Color color(int index) {
        return COLORS[Math.floorMod(index, COUNT)];
    }

    /** True where shape {@code index} fills art pixel ({@code col}, {@code row}) of its 5 x 5 box. */
    static boolean filled(int index, int col, int row) {
        if (col < 0 || row < 0 || col >= SIZE || row >= SIZE) return false;
        return SHAPES[Math.floorMod(index, COUNT)][row].charAt(col) == '#';
    }
}
