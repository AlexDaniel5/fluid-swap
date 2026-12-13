package fluidswap;

import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.Map;

/**
 * The shared toolkit of the pale "white palace" pixel art: the palette, the
 * art grid, and the small drawing helpers every part of the view uses.
 *
 * <p>The world is drawn into a small canvas where one canvas pixel is one
 * art pixel ({@link #PX} screen pixels wide), with antialiasing off, then
 * blown up with nearest-neighbour scaling so every edge is a crisp, chunky
 * pixel. Screen-space UI (text, buttons) snaps to the same grid.
 */
final class PixelArt {

    private PixelArt() {}

    /** Screen pixels per art pixel. */
    static final int PX = 4;

    // Palette: ivory marble, cool lavender-grey shadow, a touch of pale gold,
    // and the black void as the only deep tone.
    static final Color OUTLINE      = new Color(86, 82, 106);
    static final Color MARBLE_HI    = new Color(253, 252, 249);
    static final Color MARBLE       = new Color(238, 236, 238);
    static final Color MARBLE_MID   = new Color(218, 216, 226);
    static final Color MARBLE_SHADE = new Color(190, 188, 206);
    static final Color GOLD         = new Color(228, 206, 142);
    static final Color GOLD_DARK    = new Color(178, 150, 96);
    static final Color VOID         = new Color(16, 14, 24);
    static final Color VOID_EDGE    = new Color(44, 40, 60);
    /** Dark ink for titles and button labels. */
    static final Color INK          = new Color(40, 36, 58);
    /** Muted ink for the HUD and hints. */
    static final Color HUD_INK      = new Color(104, 100, 128);

    /** World px -> grid px (floor, so adjacent shapes tile without gaps). */
    static int gx(double world) {
        return (int) Math.floor(world / PX);
    }

    static Color withAlpha(Color c, int a) {
        return new Color(c.getRed(), c.getGreen(), c.getBlue(), Math.max(0, Math.min(255, a)));
    }

    static Color lerp(Color a, Color b, double t) {
        return new Color(
                (int) Math.round(a.getRed() + (b.getRed() - a.getRed()) * t),
                (int) Math.round(a.getGreen() + (b.getGreen() - a.getGreen()) * t),
                (int) Math.round(a.getBlue() + (b.getBlue() - a.getBlue()) * t));
    }

    /** Cheap stable integer hash for procedural layout. */
    static int hash(int i, int seed) {
        int h = i * 0x27d4eb2d ^ seed * 0x165667b1;
        h ^= h >>> 15;
        h *= 0x85ebca6b;
        h ^= h >>> 13;
        return h & 0x7fffffff;
    }

    /** Fill a pixel disc centred at (cx, cy) in grid units. */
    static void disc(Graphics2D g, double cx, double cy, double r) {
        blob(g, cx, cy, r, r);
    }

    /** Fill a pixel ellipse with radii (rx, ry) centred at (cx, cy). */
    static void blob(Graphics2D g, double cx, double cy, double rx, double ry) {
        if (rx <= 0 || ry <= 0) return;
        int x0 = (int) Math.floor(cx - rx), x1 = (int) Math.ceil(cx + rx);
        int y0 = (int) Math.floor(cy - ry), y1 = (int) Math.ceil(cy + ry);
        final int none = Integer.MIN_VALUE; // "no run yet" (negative coordinates are valid)
        for (int y = y0; y <= y1; y++) {
            int run = none;
            for (int x = x0; x <= x1 + 1; x++) {
                double dx = (x + 0.5 - cx) / rx, dy = (y + 0.5 - cy) / ry;
                boolean in = x <= x1 && dx * dx + dy * dy <= 1.0;
                if (in && run == none) run = x;
                if (!in && run != none) {
                    g.fillRect(run, y, x - run, 1);
                    run = none;
                }
            }
        }
    }

    /** Draw a low-res canvas over the screen with hard nearest-neighbour pixels. */
    static void blowUp(Graphics2D g2, BufferedImage canvas) {
        g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);
        g2.drawImage(canvas, 0, 0, canvas.getWidth() * PX, canvas.getHeight() * PX, null);
    }

    // ------------------------------------------------------------------ text

    // Metrics for the bold sans pixel font, measured the way it is drawn:
    // no antialiasing, whole-pixel metrics.
    private static final Graphics2D MEASURE = measuringGraphics();
    private static final Map<Integer, FontMetrics> METRICS = new HashMap<>();

    private static Graphics2D measuringGraphics() {
        Graphics2D g = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB).createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_OFF);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_OFF);
        return g;
    }

    /** The font metrics of the pixel font at {@code size} (before scaling). */
    static synchronized FontMetrics metrics(int size) {
        return METRICS.computeIfAbsent(size,
                s -> MEASURE.getFontMetrics(new Font(Font.SANS_SERIF, Font.BOLD, s)));
    }

    /**
     * Text rendered small without antialiasing, then scaled up by {@code scale}
     * so it reads as pixel lettering. (x, baseline) are screen coordinates; x is
     * the centre when {@code centered}, else the left edge.
     */
    static void pixelText(Graphics2D g, String s, int x, int baseline, int size, int scale,
                          Color color, Color shadow, boolean centered) {
        FontMetrics fm = metrics(size);
        int w = fm.stringWidth(s) + 2, h = fm.getAscent() + fm.getDescent() + 2;
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D ig = img.createGraphics();
        ig.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,
                RenderingHints.VALUE_TEXT_ANTIALIAS_OFF);
        ig.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS,
                RenderingHints.VALUE_FRACTIONALMETRICS_OFF);
        ig.setFont(fm.getFont());
        if (shadow != null) {
            ig.setColor(shadow);
            ig.drawString(s, 1, fm.getAscent() + 1);
        }
        ig.setColor(color);
        ig.drawString(s, 0, fm.getAscent());
        ig.dispose();
        int left = centered ? x - (w * scale) / 2 : x;
        g.drawImage(img, left, baseline - fm.getAscent() * scale, w * scale, h * scale, null);
    }

    /** Width in screen px of {@link #pixelText} output. */
    static int pixelTextWidth(String s, int size, int scale) {
        return (metrics(size).stringWidth(s) + 2) * scale;
    }

    /** A chamfered pixel button with centred pixel text; lit gold when hovered. */
    static void pixelButton(Graphics2D g2, String label, Rectangle r, boolean hot, int size, int scale) {
        int bx = r.x, y = r.y, bw = r.width, bh = r.height;
        g2.setColor(OUTLINE);
        g2.fillRect(bx + PX, y, bw - 2 * PX, bh);
        g2.fillRect(bx, y + PX, bw, bh - 2 * PX);
        g2.setColor(hot ? GOLD : MARBLE_HI);
        g2.fillRect(bx + PX, y + PX, bw - 2 * PX, bh - 2 * PX);
        g2.setColor(MARBLE_SHADE);
        g2.fillRect(bx + PX, y + bh - 2 * PX, bw - 2 * PX, PX);

        int ascent = metrics(size).getAscent();
        pixelText(g2, label, bx + bw / 2, y + bh / 2 + ascent * scale / 2, size, scale, INK, null, true);
    }
}
