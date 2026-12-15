package fluidswap;

import static fluidswap.PixelArt.GOLD;
import static fluidswap.PixelArt.GOLD_DARK;
import static fluidswap.PixelArt.MARBLE;
import static fluidswap.PixelArt.MARBLE_HI;
import static fluidswap.PixelArt.MARBLE_MID;
import static fluidswap.PixelArt.MARBLE_SHADE;
import static fluidswap.PixelArt.OUTLINE;
import static fluidswap.PixelArt.PX;
import static fluidswap.PixelArt.VOID;
import static fluidswap.PixelArt.VOID_EDGE;
import static fluidswap.PixelArt.blob;
import static fluidswap.PixelArt.disc;
import static fluidswap.PixelArt.gx;
import static fluidswap.PixelArt.hash;
import static fluidswap.PixelArt.lerp;
import static fluidswap.PixelArt.withAlpha;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Draws the world: the palace backdrop, the terrain, the actors and the
 * {@link Particles}, into a low-res canvas that is then blown up to the
 * window (see {@link PixelArt}). Also the backdrop alone for the menus, and
 * the debug hitbox overlay.
 *
 * <p>All world drawing here works in grid units (world px / {@link PixelArt#PX}).
 * The renderer keeps nothing about the game between frames except caches:
 * the canvas, the dithered sky and the block sprites.
 */
final class Renderer {

    // Extra world-space margin when culling against the view, so things that
    // draw slightly outside their bounds (blades, glows) don't pop at the edge.
    private static final int CULL_MARGIN = 32;

    private static final Color SKY_TOP      = new Color(246, 245, 250);
    private static final Color SKY_BOTTOM   = new Color(204, 202, 220);
    private static final Color SPIRE_FAR    = new Color(226, 224, 236);
    private static final Color SPIRE_NEAR   = new Color(212, 210, 226);
    private static final Color SPIRE_NEAR_HI = new Color(234, 233, 242);
    private static final Color HITBOX = new Color(0, 255, 0);

    // 4x4 ordered-dither thresholds (0..15) for the stepped sky gradient.
    private static final int[][] BAYER = {
        {0, 8, 2, 10}, {12, 4, 14, 6}, {3, 11, 1, 9}, {15, 7, 13, 5}
    };

    // Blocks are static, so each is rendered once into a grid-sized sprite.
    // BLOCK_PAD (grid px) leaves room for trim that pokes past the box.
    private static final int BLOCK_PAD = 4;
    private final Map<Block, BufferedImage> blockSprites = new IdentityHashMap<>();

    private BufferedImage canvas;   // low-res world canvas
    private BufferedImage skyImage; // cached dithered gradient (per canvas size)

    // What the current paint is drawing (set at the start of each paint).
    private World world;
    private long frame;

    /** Drop the block sprites (a new level, or the same one reloaded). */
    void forgetLevel() {
        blockSprites.clear();
    }

    /** The canvas for a {@code viewW} x {@code viewH} window, made or remade to fit. */
    private BufferedImage canvasFor(int viewW, int viewH) {
        int lw = (viewW + PX - 1) / PX, lh = (viewH + PX - 1) / PX;
        if (canvas == null || canvas.getWidth() != lw || canvas.getHeight() != lh) {
            canvas = new BufferedImage(lw, lh, BufferedImage.TYPE_INT_RGB);
            skyImage = null;
        }
        return canvas;
    }

    private static Graphics2D pixelGraphics(BufferedImage img) {
        Graphics2D c = img.createGraphics();
        c.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);
        c.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_SPEED);
        return c;
    }

    /** The drifting backdrop alone, filling the window (behind the menus). */
    void paintBackdrop(Graphics2D g2, int viewW, int viewH, long frame) {
        this.frame = frame;
        BufferedImage cv = canvasFor(viewW, viewH);
        Graphics2D c = pixelGraphics(cv);
        drawBackdrop(c, cv.getWidth(), cv.getHeight(), 0, 0);
        c.dispose();
        PixelArt.blowUp(g2, cv);
    }

    /**
     * The whole scene as the camera sees it. {@code foundBefore} draws the
     * level's pearl as a ghost (found on an earlier run).
     */
    void paintWorld(Graphics2D g2, int viewW, int viewH, World world, Camera camera,
                    Particles particles, boolean foundBefore, long frame) {
        this.world = world;
        this.frame = frame;
        BufferedImage cv = canvasFor(viewW, viewH);
        int lw = cv.getWidth(), lh = cv.getHeight();

        // Camera snapped to the art-pixel grid so nothing shimmers as it scrolls.
        int camGX = camera.gridX();
        int camGY = camera.gridY();

        Graphics2D c = pixelGraphics(cv);
        drawBackdrop(c, lw, lh, camGX, camGY);

        c.translate(-camGX, -camGY);
        // World-space view rectangle for culling.
        double vl = camGX * PX - CULL_MARGIN, vt = camGY * PX - CULL_MARGIN;
        double vr = camGX * PX + viewW + CULL_MARGIN, vb = camGY * PX + viewH + CULL_MARGIN;

        for (Waterfall f : world.waterfalls()) {
            if (f.overlaps(vl, vt, vr, vb)) drawWaterfall(c, f);
        }
        for (Water w : world.waters()) {
            if (w.overlaps(vl, vt, vr, vb)) {
                if (w.kind == Water.Kind.LAVA) drawLava(c, w); else drawWater(c, w);
            }
        }
        for (Block b : world.blocks()) {
            if (b.overlaps(vl, vt, vr, vb)) {
                c.drawImage(blockSprite(b), gx(b.x) - BLOCK_PAD, gx(b.y) - BLOCK_PAD, null);
            }
        }
        for (Hazard h : world.hazards()) {
            if (h.overlaps(vl, vt, vr, vb)) drawHazard(c, h);
        }
        for (Platform pf : world.platforms()) {
            if (pf.right() < vl || pf.left() > vr || pf.top() < vt || pf.top() > vb) continue;
            drawPlatform(c, pf);
        }
        for (Urchin u : world.urchins()) {
            double o = u.outerRadius();
            if (u.x + o < vl || u.x - o > vr || u.y + o < vt || u.y - o > vb) continue;
            drawUrchin(c, u);
        }
        for (Finish gf : world.finishes()) {
            if (gf.overlaps(vl, vt, vr, vb)) drawFinish(c, gf);
        }
        for (Pearl pl : world.pearls()) {
            if (!pl.collected && pl.overlaps(vl, vt, vr, vb)) {
                // Bob gently; a pearl already found in an earlier run is a ghost
                // (still collectable, so a full-clear run can carry it again).
                double bob = Math.sin(frame * 0.07) * 1.0;
                drawPearl(c, pl.centerX() / PX, pl.centerY() / PX + bob, foundBefore ? 110 : 255, true);
            }
        }

        Player p = world.player;
        particles.drawShocks(c);
        particles.drawGhosts(c, p);
        if (!world.isDead()) {
            drawPlayer(c, p);
            if (!world.isFinished() && world.formSwitchUnsafe()) {
                drawSwitchWarning(c, p);
            }
        } else {
            drawDeathBurst(c);
        }
        particles.drawDroplets(c);
        if (!world.isDead() && world.carryingPearl() && particles.carryShown()) {
            drawPearl(c, particles.carryX() / PX, particles.carryY() / PX + Math.sin(frame * 0.12) * 0.6,
                    255, false);
        }
        particles.drawSparkles(c);
        c.dispose();

        PixelArt.blowUp(g2, cv);
    }

    // ---------------------------------------------------------------- backdrop

    /** Pale palace sky: dithered gradient, parallax spires, light shafts, motes. */
    private void drawBackdrop(Graphics2D g, int lw, int lh, int camGX, int camGY) {
        if (skyImage == null) {
            skyImage = renderSky(lw, lh);
        }
        g.drawImage(skyImage, 0, 0, null);

        // Soft light shafts slanting down from above.
        double t = frame * 0.006;
        for (int i = 0; i < 4; i++) {
            int xTop = (int) (i * lw / 3.5 + Math.sin(t + i * 1.7) * 10) - camGX / 20;
            Polygon ray = new Polygon();
            ray.addPoint(xTop, 0);
            ray.addPoint(xTop + 14, 0);
            ray.addPoint(xTop + 14 + 50, lh);
            ray.addPoint(xTop + 50, lh);
            g.setColor(new Color(255, 255, 255, 34));
            g.fillPolygon(ray);
        }

        // Two layers of distant palace spires; the nearer one scrolls faster.
        drawSpires(g, lw, lh, camGX * 0.12, camGY * 0.06, 11, 17, 30, 95, SPIRE_FAR, null, false);
        // Low mist between the layers.
        g.setColor(new Color(255, 255, 255, 60));
        g.fillRect(0, lh - 34, lw, 34);
        drawSpires(g, lw, lh, camGX * 0.28, camGY * 0.14, 23, 34, 20, 70,
                SPIRE_NEAR, SPIRE_NEAR_HI, true);
        g.setColor(new Color(255, 255, 255, 70));
        g.fillRect(0, lh - 14, lw, 14);

        // Drifting motes of light, rising slowly with a gentle sway.
        for (int i = 0; i < 46; i++) {
            int h1 = hash(i, 7);
            int span = lh + 20;
            double speed = 4 + (h1 % 9);
            double ph = ((h1 >>> 4) % span + frame * speed * 0.02) % span;
            int my = (int) (lh + 10 - ph);
            int mx = (int) (((h1 >>> 9) % (lw + 40)) - 20
                    + Math.sin(frame * 0.02 + i) * 3 - camGX * 0.2 % (lw + 40));
            mx = Math.floorMod(mx, lw + 40) - 20;
            boolean big = h1 % 5 == 0;
            int a = 120 + (int) (80 * Math.sin(frame * 0.05 + i * 2.3));
            g.setColor(new Color(255, 255, 255, Math.max(30, Math.min(255, a))));
            if (big) { // little twinkle cross
                g.fillRect(mx - 1, my, 3, 1);
                g.fillRect(mx, my - 1, 1, 3);
            } else {
                g.fillRect(mx, my, 1, 1);
            }
        }
    }

    /** Stepped, ordered-dithered vertical gradient from SKY_TOP to SKY_BOTTOM. */
    private static BufferedImage renderSky(int lw, int lh) {
        BufferedImage img = new BufferedImage(lw, lh, BufferedImage.TYPE_INT_RGB);
        final int bands = 7;
        int[] band = new int[bands + 1];
        for (int i = 0; i <= bands; i++) {
            band[i] = lerp(SKY_TOP, SKY_BOTTOM, i / (double) bands).getRGB();
        }
        for (int y = 0; y < lh; y++) {
            double level = y / (double) Math.max(1, lh - 1) * bands;
            int b = Math.min(bands - 1, (int) level);
            double frac = level - b;
            for (int x = 0; x < lw; x++) {
                boolean next = BAYER[y & 3][x & 3] < frac * 16;
                img.setRGB(x, y, next ? band[b + 1] : band[b]);
            }
        }
        return img;
    }

    /** A repeating skyline of slender towers with pointed roofs. */
    private static void drawSpires(Graphics2D g, int lw, int lh, double offX, double offY,
                                   int seed, int spacing, int minH, int maxH,
                                   Color body, Color hi, boolean detailed) {
        int base = lh + 24 - (int) offY;
        int first = (int) Math.floor(offX / spacing) - 2;
        int last = first + lw / spacing + 4;
        for (int i = first; i <= last; i++) {
            int h = hash(i, seed);
            int x = (int) Math.round(i * spacing - offX) + (h % 7) - 3;
            int w = 4 + (h >>> 3) % 6;
            int height = minH + (h >>> 7) % (maxH - minH);
            int top = base - height;
            g.setColor(body);
            g.fillRect(x, top, w, base - top);
            // Pointed roof stepping in one pixel per row (two for wider towers).
            int roof = w / 2 + (h >>> 11) % 6 + 2;
            for (int k = 0; k < roof; k++) {
                int rw = Math.max(1, w - 2 * (int) Math.round(k * (w / 2.0) / roof));
                g.fillRect(x + (w - rw) / 2, top - k - 1, rw, 1);
            }
            g.fillRect(x + w / 2, top - roof - 3, 1, 3); // needle tip
            if (detailed) {
                g.setColor(hi);
                g.fillRect(x, top, 1, base - top);           // lit edge
                g.fillRect(x - 1, top + 6, w + 2, 1);        // cornice band
                g.fillRect(x - 1, top + 18, w + 2, 1);
                if (w >= 6) {                                 // tall arched windows
                    g.setColor(new Color(200, 198, 216));
                    for (int wy = top + 9; wy < base - 8; wy += 13) {
                        g.fillRect(x + w / 2 - 1, wy + 1, 2, 6);
                        g.fillRect(x + w / 2, wy, 1, 1);
                    }
                }
            }
        }
    }

    /** Pale luminous pool with a rippling bright surface and drifting glints. */
    private void drawWater(Graphics2D g, Water w) {
        int x0 = gx(w.left()), x1 = gx(w.right()), y0 = gx(w.top()), y1 = gx(w.bottom());
        int ww = x1 - x0, hh = y1 - y0;
        g.setColor(new Color(170, 214, 234, 120));
        g.fillRect(x0, y0, ww, hh);
        // Slightly denser water toward the bottom.
        g.setColor(new Color(150, 196, 226, 50));
        g.fillRect(x0, y0 + hh / 2, ww, hh - hh / 2);
        // Faint glassy sides.
        g.setColor(new Color(240, 250, 255, 110));
        g.fillRect(x0, y0, 1, hh);
        g.fillRect(x1 - 1, y0, 1, hh);

        // Drifting glints inside the pool.
        for (int i = 0; i < Math.max(4, ww * hh / 500); i++) {
            int h = hash(i, x0 * 31 + y0);
            int gy = y0 + 4 + (h % Math.max(1, hh - 6));
            int gxp = x0 + 2 + (int) (((h >>> 8) + frame * (0.08 + (h % 5) * 0.03)) % Math.max(1, ww - 6));
            int a = 60 + (int) (50 * Math.sin(frame * 0.04 + i));
            g.setColor(new Color(255, 255, 255, Math.max(10, a)));
            g.fillRect(gxp, gy, 3 + h % 3, 1);
        }
        if (w.hasCurrent()) drawCurrent(g, w, x0, y0, ww, hh, 255, 255, 255);

        // Surface: bright line with little travelling wave crests.
        g.setColor(new Color(226, 244, 252, 200));
        g.fillRect(x0, y0 + 1, ww, 1);
        g.setColor(new Color(255, 255, 255, 240));
        for (int x = x0; x < x1; x++) {
            double wv = Math.sin((x + frame * 0.12) * 0.45) + Math.sin((x - frame * 0.07) * 0.21);
            g.fillRect(x, wv > 1.1 ? y0 - 1 : y0, 1, 1);
        }
    }

    /**
     * Flow lines for a pool with a current: pale streaks laid along the flow
     * that scroll with it, faster for a stronger current, each with a bright
     * head on its downstream end so the direction reads at a glance.
     */
    private void drawCurrent(Graphics2D g, Water w, int x0, int y0, int ww, int hh, int r, int gr, int b) {
        double speed = Math.hypot(w.flowX, w.flowY);
        double ux = w.flowX / speed, uy = w.flowY / speed;
        boolean horizontal = Math.abs(ux) >= Math.abs(uy);
        int along = horizontal ? ww : hh;   // extent along the flow
        int across = horizontal ? hh : ww;  // extent across it
        int count = Math.max(6, ww * hh / 260);
        double pxPerFrame = speed / PX / 60.0;
        for (int i = 0; i < count; i++) {
            int h = hash(i + 101, x0 * 13 + y0 * 7);
            int len = 5 + h % 6;
            int span = along + len;
            int lane = 2 + (h >>> 4) % Math.max(1, across - 4);
            double rate = pxPerFrame * (0.8 + ((h >>> 9) % 5) * 0.1);
            int pos = (int) (((h >>> 12) + frame * rate) % span);
            int a = 70 + (h >>> 7) % 80;
            for (int k = 0; k < len; k++) {
                int t = pos - k;                       // tail trails behind the head
                if (t < 0 || t >= along) continue;
                int d = (horizontal ? ux : uy) > 0 ? t : along - 1 - t;
                int px = horizontal ? x0 + d : x0 + lane;
                int py = horizontal ? y0 + lane : y0 + d;
                int alpha = k == 0 ? 230 : a * (len - k) / len;
                g.setColor(new Color(r, gr, b, alpha));
                g.fillRect(px, py, 1, 1);
            }
        }
    }

    /** A pale falling column with streaks marching downward. */
    private void drawWaterfall(Graphics2D g, Waterfall f) {
        int x0 = gx(f.left()), x1 = gx(f.right()), y0 = gx(f.top()), y1 = gx(f.bottom());
        int ww = x1 - x0, hh = y1 - y0;
        g.setColor(new Color(182, 222, 240, 130));
        g.fillRect(x0, y0, ww, hh);
        g.setColor(new Color(245, 252, 255, 140));
        g.fillRect(x0, y0, 1, hh);
        g.fillRect(x1 - 1, y0, 1, hh);

        int lanes = Math.max(3, ww / 3);
        for (int i = 0; i < lanes; i++) {
            int h = hash(i, x0 * 17 + y0);
            int lx = x0 + 1 + h % Math.max(1, ww - 2);
            int period = 10 + (h >>> 5) % 6;
            int len = 4 + (h >>> 9) % 4;
            int scroll = (int) ((frame * (1.2 + (h % 3) * 0.4) + (h >>> 12)) % period);
            g.setColor(new Color(255, 255, 255, 120 + (h >>> 3) % 110));
            for (int sy = y0 - period + scroll; sy < y1; sy += period) {
                int a = Math.max(y0, sy), b = Math.min(y1, sy + len);
                if (b > a) g.fillRect(lx, a, 1, b - a);
            }
        }
        // Foam where it pours over the top.
        g.setColor(new Color(255, 255, 255, 230));
        g.fillRect(x0, y0, ww, 1);
        for (int x = x0; x < x1; x += 2) {
            if (((x + frame / 6) & 3) == 0) g.fillRect(x, y0 + 1, 1, 1);
        }
    }

    /** One-way ledge: a thin marble beam with gold end caps. */
    private void drawPlatform(Graphics2D g, Platform pf) {
        int x0 = gx(pf.left()), x1 = gx(pf.right()), y = gx(pf.top());
        int w = x1 - x0;
        g.setColor(OUTLINE);
        g.fillRect(x0, y - 1, w, 1);
        g.fillRect(x0, y + 2, w, 1);
        g.setColor(MARBLE_HI);
        g.fillRect(x0, y, w, 1);
        g.setColor(MARBLE_SHADE);
        g.fillRect(x0, y + 1, w, 1);
        // Dotted gold inlay along the underside.
        g.setColor(GOLD);
        for (int x = x0 + 3; x < x1 - 2; x += 6) {
            g.fillRect(x, y + 1, 1, 1);
        }
        // End caps.
        g.setColor(OUTLINE);
        g.fillRect(x0 - 1, y - 1, 1, 4);
        g.fillRect(x1, y - 1, 1, 4);
        g.setColor(GOLD_DARK);
        g.fillRect(x0, y, 1, 2);
        g.fillRect(x1 - 1, y, 1, 2);
    }

    /** The abyss: the black void, wisping at its rim and lined with pale thorns. */
    private void drawHazard(Graphics2D g, Hazard h) {
        int x0 = gx(h.left()), x1 = gx(h.right()), y0 = gx(h.top()), y1 = gx(h.bottom());
        g.setColor(VOID);
        g.fillRect(x0, y0, x1 - x0, y1 - y0);

        // Wavering void tendrils licking up from the rim.
        for (int x = x0; x < x1; x++) {
            double wv = Math.sin(x * 0.37 + frame * 0.05) + Math.sin(x * 0.11 - frame * 0.03) * 1.4;
            int up = (int) Math.max(0, Math.round(wv + 1));
            if (up > 0) {
                g.setColor(VOID);
                g.fillRect(x, y0 - up, 1, up);
            }
            if (((x * 7 + frame / 8) % 29) == 0) {
                g.setColor(VOID_EDGE);
                g.fillRect(x, y0 - up - 2, 1, 1); // stray drifting fleck
            }
        }

        // Pale thorns jutting up from the void.
        for (int sx = x0 + 1; sx < x1 - 5; sx += 6) {
            int hgt = 4 + hash(sx, 3) % 4;
            int lean = (hash(sx, 5) % 3) - 1;
            for (int k = 0; k < hgt; k++) {
                int half = (hgt - k) * 2 / hgt; // 2 -> 0 toward the tip
                int cx = sx + 2 + (k * lean) / hgt;
                int y = y0 - k;
                g.setColor(OUTLINE);
                g.fillRect(cx - half - 1, y, half * 2 + 3, 1);
                g.setColor(k > hgt / 2 ? MARBLE_HI : MARBLE_MID);
                g.fillRect(cx - half, y, half * 2 + 1, 1);
                g.setColor(MARBLE_SHADE);
                if (half > 0) g.fillRect(cx + half, y, 1, 1);
            }
            g.setColor(OUTLINE);
            g.fillRect(sx + 2 + lean, y0 - hgt, 1, 1);
        }
    }

    /** The cached sprite for a block, rendering it on first use. */
    private BufferedImage blockSprite(Block b) {
        return blockSprites.computeIfAbsent(b, Renderer::renderBlockSprite);
    }

    /**
     * Render a block once into a grid-resolution sprite. The box's top-left is
     * at (BLOCK_PAD, BLOCK_PAD) in the image, so draw it at
     * (gx(b.x) - BLOCK_PAD, gx(b.y) - BLOCK_PAD).
     */
    private static BufferedImage renderBlockSprite(Block b) {
        int w = gx(b.right()) - gx(b.left()), h = gx(b.bottom()) - gx(b.top());
        BufferedImage img = new BufferedImage(w + 2 * BLOCK_PAD, h + 2 * BLOCK_PAD,
                BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.translate(BLOCK_PAD, BLOCK_PAD);
        int seed = (int) b.x * 31 + (int) b.y;
        boolean ornate = b.type == Block.Type.GRASS;
        int bodyTop = ornate ? 5 : 1;

        // Marble body laid in offset courses of bricks.
        g.setColor(MARBLE);
        g.fillRect(0, 0, w, h);
        int row = 0;
        for (int y = bodyTop; y < h - 1; y += 4, row++) {
            int off = (row & 1) * 5;
            for (int x = -off; x < w; x += 10) {
                int bx = Math.max(0, x), bw = Math.min(w, x + 10) - bx;
                int hsh = hash(x * 13 + row, seed);
                g.setColor(hsh % 4 == 0 ? MARBLE_HI : MARBLE);
                g.fillRect(bx, y, bw, Math.min(3, h - 1 - y));
                g.setColor(MARBLE_HI);
                g.fillRect(bx, y, Math.max(0, bw - 1), 1);               // lit top edge
                g.setColor(MARBLE_MID);
                if (x + 9 < w) g.fillRect(x + 9, y, 1, Math.min(3, h - 1 - y)); // joint
                if (hsh % 7 == 0 && bw > 4) {                           // hairline vein
                    g.fillRect(bx + 2 + hsh % 3, y + 1, 2, 1);
                }
            }
            g.setColor(MARBLE_MID);
            if (y + 3 < h - 1) g.fillRect(0, y + 3, w, 1);               // mortar course
        }
        // Shaded underside and right side.
        g.setColor(MARBLE_SHADE);
        g.fillRect(0, h - 2, w, 1);
        g.fillRect(w - 2, bodyTop, 1, h - bodyTop - 1);

        if (ornate) {
            // Polished capstone overhanging the body by a pixel each side.
            g.setColor(MARBLE_HI);
            g.fillRect(-1, 0, w + 2, 2);
            g.setColor(MARBLE_MID);
            g.fillRect(-1, 2, w + 2, 1);
            // Gold inlay line and dentil frieze under the cap.
            g.setColor(GOLD);
            g.fillRect(0, 3, w, 1);
            g.setColor(GOLD_DARK);
            for (int x = 2; x < w; x += 4) g.fillRect(x, 3, 1, 1);
            g.setColor(MARBLE_SHADE);
            for (int x = 0; x < w; x += 4) g.fillRect(x, 4, 2, 1);
            g.setColor(OUTLINE);
            g.fillRect(-2, 0, 1, 3);
            g.fillRect(w + 1, 0, 1, 3);
            g.fillRect(-1, 3, 1, 1);
            g.fillRect(w, 3, 1, 1);
        }
        // Crisp dark outline.
        g.setColor(OUTLINE);
        g.fillRect(ornate ? -1 : 0, -1, ornate ? w + 2 : w, 1);
        g.fillRect(0, h - 1, w, 1);
        g.fillRect(0, ornate ? 3 : 0, 1, h - (ornate ? 3 : 0));
        g.fillRect(w - 1, ornate ? 3 : 0, 1, h - (ornate ? 3 : 0));

        if (b.type == Block.Type.CRACKED) {
            // Jagged fractures zig-zagging down from the top, with pale chips
            // along each crack and a sagging dark underside.
            for (int cx = 6 + seed % 5; cx < w - 4; cx += 14 + hash(cx, seed) % 8) {
                int x = cx;
                for (int y = 0; y < h - 1; y++) {
                    g.setColor(VOID_EDGE);
                    g.fillRect(x, y, 1, 1);
                    g.setColor(MARBLE_HI);
                    if (x + 1 < w - 1) g.fillRect(x + 1, y, 1, 1);
                    if (y % 2 == 1) x += (hash(x * 7 + y, seed) % 3) - 1;
                    x = Math.max(1, Math.min(w - 3, x));
                }
            }
            g.setColor(VOID_EDGE);
            for (int x = 2; x < w - 2; x += 5) g.fillRect(x, h - 2, 2, 1);
        }

        if (ornate) {
            // Little finials along the top and drop pendants hanging beneath.
            for (int x = 6; x < w - 4; x += 16) {
                g.setColor(OUTLINE);
                g.fillRect(x - 1, -2, 3, 1);
                g.fillRect(x, -3, 1, 1);
                g.setColor(MARBLE_HI);
                g.fillRect(x, -2, 1, 1);
            }
            for (int x = 4; x < w - 4; x += 12) {
                g.setColor(OUTLINE);
                g.fillRect(x - 1, h, 4, 1);
                g.fillRect(x, h + 1, 2, 1);
                g.setColor(MARBLE_MID);
                g.fillRect(x, h, 2, 1);
                g.setColor(GOLD);
                g.fillRect(x, h + 2, 2, 1);
            }
        }
        g.dispose();
        return img;
    }

    // ---------------------------------------------------------------- actors

    // Water-orb palette: deep blue rim, clear body, pale refracted core.
    private static final Color WATER_EDGE    = new Color(24, 70, 112);
    private static final Color WATER_BODY    = new Color(58, 140, 196);
    private static final Color WATER_CORE    = new Color(118, 196, 232);
    private static final Color WATER_CAUSTIC = new Color(196, 240, 252);
    private static final Color WATER_GLINT   = new Color(246, 252, 255);

    // Fireball palette: a dark ember rim, orange body, yellow-hot core.
    private static final Color FIRE_EDGE     = new Color(104, 26, 10);
    private static final Color FIRE_BODY     = new Color(228, 92, 26);
    private static final Color FIRE_CORE     = new Color(255, 196, 70);
    private static final Color FIRE_CAUSTIC  = new Color(255, 246, 190);
    private static final Color FIRE_GLINT    = new Color(255, 252, 230);

    /**
     * The player: a water droplet (blue rim, refracted core, caustic, glint) or
     * a fireball (ember rim, hot core, flickering flame tongues). The form only
     * changes the look; the hitbox and physics are the same.
     */
    private void drawPlayer(Graphics2D g, Player p) {
        boolean fire = p.form() == Player.Form.FIRE;
        Color edge = fire ? FIRE_EDGE : WATER_EDGE;
        Color body = fire ? FIRE_BODY : WATER_BODY;
        Color core = fire ? FIRE_CORE : WATER_CORE;
        Color hot  = fire ? FIRE_CAUSTIC : WATER_CAUSTIC;
        double cx = p.x() / PX, cy = p.y() / PX, r = p.radius() / PX;
        if (p.dashing()) {
            // Stretched along the dash, with a bright leading edge.
            double rx = r + 1.5, ry = r - 1;
            double bx = cx - p.facing() * 0.5;
            orb(g, bx, cy, rx, ry, edge, body, core);
            g.setColor(hot);
            int lead = (int) Math.floor(bx + p.facing() * (rx - 2));
            g.fillRect(lead, (int) Math.floor(cy) - 1, 1, 2);
            return;
        }
        if (p.slamming()) {
            // Squashed tall along the fall, with a bright leading edge underneath.
            double k = Math.min(1.0, p.slamBoost() / (World.SLAM_SPEED * 0.5));
            double rx = r - k, ry = r + 1.5 * k;
            orb(g, cx, cy - 0.5, rx, ry, edge, body, core);
            g.setColor(hot);
            g.fillRect((int) Math.floor(cx) - 1, (int) Math.floor(cy - 0.5 + ry - 2), 2, 1);
            return;
        }
        orb(g, cx, cy, r, r, edge, body, core);
        int ix = (int) Math.floor(cx), iy = (int) Math.floor(cy), ir = (int) Math.round(r);
        // Caustic: light focused through the droplet onto its lower-left inside.
        g.setColor(hot);
        g.fillRect(ix - ir + 2, iy + ir - 3, 2, 1);
        g.fillRect(ix - ir + 3, iy + ir - 4, 1, 1);
        // Specular glint, upper-left.
        g.setColor(fire ? FIRE_GLINT : WATER_GLINT);
        g.fillRect(ix - ir / 2 - 1, iy - ir / 2 - 1, 2, 1);
        g.fillRect(ix - ir / 2 - 1, iy - ir / 2, 1, 1);
    }

    /**
     * A pearl at grid position (cx, cy): a gold-rimmed, pearly orb with a
     * glint, at opacity {@code alpha}. {@code twinkle} adds a slow rotating
     * sparkle around it, so a pearl left in the level catches the eye.
     */
    private void drawPearl(Graphics2D g, double cx, double cy, int alpha, boolean twinkle) {
        double r = Pearl.RADIUS / PX;
        g.setColor(withAlpha(OUTLINE, alpha)); // a dark rim, so it reads against pale marble and sky
        blob(g, cx, cy, r + 1, r + 1);
        g.setColor(withAlpha(GOLD_DARK, alpha));
        blob(g, cx, cy, r, r);
        g.setColor(withAlpha(new Color(236, 232, 244), alpha));
        blob(g, cx, cy, r - 1, r - 1);
        g.setColor(withAlpha(new Color(255, 252, 240), alpha));
        blob(g, cx - 0.6, cy - 0.6, r - 1.8, r - 1.8);
        g.setColor(withAlpha(Color.WHITE, alpha));
        g.fillRect((int) Math.floor(cx) - 1, (int) Math.floor(cy) - 1, 1, 1);
        if (twinkle) {
            // A four-point star that drifts round the pearl and pulses.
            double a = frame * 0.03;
            int sx = (int) Math.floor(cx + Math.cos(a) * (r + 2.5));
            int sy = (int) Math.floor(cy + Math.sin(a) * (r + 2.5));
            if ((frame / 8) % 4 != 3) {
                g.setColor(withAlpha(GOLD, alpha));
                g.fillRect(sx, sy - 1, 1, 3);
                g.fillRect(sx - 1, sy, 3, 1);
                g.setColor(withAlpha(Color.WHITE, alpha));
                g.fillRect(sx, sy, 1, 1);
            }
        }
    }

    /**
     * Warn that pressing E here would be fatal: a dotted ring around the orb in
     * the other form's colour, pulsing slowly (on two-thirds of the time).
     */
    private void drawSwitchWarning(Graphics2D g, Player p) {
        if ((frame / 10) % 3 == 2) return;
        boolean fire = p.form() == Player.Form.FIRE;
        g.setColor(fire ? WATER_EDGE : FIRE_EDGE); // the form that would die here
        double cx = p.x() / PX, cy = p.y() / PX, r = p.radius() / PX + 2.5;
        int dots = 12;
        double spin = frame * 0.03;
        for (int i = 0; i < dots; i++) {
            double a = spin + i * 2 * Math.PI / dots;
            g.fillRect((int) Math.floor(cx + Math.cos(a) * r), (int) Math.floor(cy + Math.sin(a) * r), 1, 1);
        }
    }

    /**
     * A translucent water blob at (cx, cy) with radii (rx, ry): dark edge,
     * mid body, and a lighter core offset toward the light (upper-left).
     */
    private static void orb(Graphics2D g, double cx, double cy, double rx, double ry,
                            Color edge, Color body, Color core) {
        g.setColor(edge);
        blob(g, cx, cy, rx, ry);
        g.setColor(body);
        blob(g, cx, cy, rx - 1, ry - 1);
        g.setColor(core);
        blob(g, cx - 0.7, cy - 0.7, rx - 2.4, ry - 2.4);
    }

    /**
     * Lava: a dark crust edged with hot orange, bright bubbles rising through
     * it and a flickering yellow-hot surface. Same footprint as water.
     */
    private void drawLava(Graphics2D g, Water w) {
        int x0 = gx(w.left()), x1 = gx(w.right()), y0 = gx(w.top()), y1 = gx(w.bottom());
        int ww = x1 - x0, hh = y1 - y0;
        g.setColor(new Color(150, 40, 14));
        g.fillRect(x0, y0, ww, hh);
        // Hotter toward the middle, deep red toward the floor.
        g.setColor(new Color(214, 84, 24));
        g.fillRect(x0, y0 + hh / 3, ww, hh - hh / 3);
        g.setColor(new Color(248, 140, 40));
        g.fillRect(x0, y0 + 2 * hh / 3, ww, hh - 2 * hh / 3);
        // Dark crust streaks drifting across.
        for (int i = 0; i < Math.max(4, ww * hh / 500); i++) {
            int h = hash(i + 91, x0 * 29 + y0);
            int gy = y0 + 6 + (h % Math.max(1, hh - 10));
            int gxp = x0 + 2 + (int) (((h >>> 8) + frame * (0.05 + (h % 4) * 0.02)) % Math.max(1, ww - 8));
            g.setColor(new Color(120, 30, 10, 150));
            g.fillRect(gxp, gy, 4 + h % 4, 1);
        }
        // Rising bubbles.
        for (int i = 0; i < Math.max(3, ww * hh / 900); i++) {
            int h = hash(i + 17, x0 * 13 + y0);
            int period = 40 + (h >>> 6) % 40;
            int bx = x0 + 2 + h % Math.max(1, ww - 4);
            int by = y1 - 2 - (int) (((frame + (h >>> 3)) % period) * (hh - 6) / period);
            if (by > y0 + 2) {
                g.setColor(new Color(255, 214, 110, 200));
                g.fillRect(bx, by, 2, 2);
            }
        }
        if (w.hasCurrent()) drawCurrent(g, w, x0, y0, ww, hh, 255, 226, 120); // yellow-hot flow lines

        // Surface: a bright yellow-hot crest that wavers.
        g.setColor(new Color(255, 200, 90));
        g.fillRect(x0, y0 + 1, ww, 1);
        g.setColor(new Color(255, 244, 180));
        for (int x = x0; x < x1; x++) {
            double wv = Math.sin((x + frame * 0.1) * 0.4) + Math.sin((x - frame * 0.06) * 0.17);
            g.fillRect(x, wv > 1.1 ? y0 - 1 : y0, 1, 1);
        }
    }

    /** Death effect: a dotted expanding ring and pale shards bursting outward. */
    private void drawDeathBurst(Graphics2D g) {
        double e = world.deathElapsed();
        double cx = world.deathX() / PX, cy = world.deathY() / PX;

        double rad = e * 260 / PX;
        int ringA = (int) Math.max(0, 230 - e * 240);
        if (ringA > 0 && rad > 0.5) {
            g.setColor(new Color(255, 255, 255, ringA));
            int steps = Math.max(12, (int) (rad * 6));
            for (int i = 0; i < steps; i++) {
                if ((i / 2) % 2 == 1) continue; // dashed
                double ang = i * Math.PI * 2 / steps;
                g.fillRect((int) Math.floor(cx + Math.cos(ang) * rad),
                        (int) Math.floor(cy + Math.sin(ang) * rad), 1, 1);
            }
        }
        Random r = new Random(99);
        for (int i = 0; i < 26; i++) {
            double ang = r.nextDouble() * Math.PI * 2;
            double dist = (40 + r.nextDouble() * 160) * e / PX;
            int bx = (int) Math.floor(cx + Math.cos(ang) * dist);
            int by = (int) Math.floor(cy + Math.sin(ang) * dist - e * 60 / PX);
            int ba = (int) Math.max(0, 230 - e * 170);
            int s = r.nextInt(3) == 0 ? 2 : 1;
            if (ba <= 0) continue;
            g.setColor(new Color(i % 3 == 0 ? 46 : 255, i % 3 == 0 ? 42 : 255,
                    i % 3 == 0 ? 64 : 255, ba));
            g.fillRect(bx, by, s, s);
        }
    }

    /** A thorned sentinel orb: void core, pale-tipped spines, one cold eye-slit. */
    private void drawUrchin(Graphics2D g, Urchin u) {
        double cx = u.x / PX, cy = u.y / PX, br = u.bodyRadius / PX;
        int spines = 16;
        double sway = Math.sin(frame * 0.04) * 0.08;
        for (int i = 0; i < spines; i++) {
            double ang = i * Math.PI * 2 / spines + sway;
            double len = u.spineLength / PX * (i % 2 == 0 ? 1.0 : 0.65)
                    * (0.9 + 0.1 * Math.sin(frame * 0.08 + i));
            int x1 = (int) Math.floor(cx + Math.cos(ang) * br);
            int y1 = (int) Math.floor(cy + Math.sin(ang) * br);
            int x2 = (int) Math.floor(cx + Math.cos(ang) * (br + len));
            int y2 = (int) Math.floor(cy + Math.sin(ang) * (br + len));
            g.setColor(OUTLINE);
            g.drawLine(x1, y1, x2, y2);
            g.setColor(MARBLE_HI);
            g.fillRect(x2, y2, 1, 1);
        }
        g.setColor(OUTLINE);
        disc(g, cx, cy, br + 0.6);
        g.setColor(VOID);
        disc(g, cx, cy, br - 0.4);
        g.setColor(VOID_EDGE);
        disc(g, cx - 0.7, cy - 0.7, br - 1.6);
        // A pale ring of plating and a narrow glowing eye.
        int ix = (int) Math.floor(cx), iy = (int) Math.floor(cy);
        g.setColor(MARBLE_MID);
        g.fillRect(ix - 2, iy - (int) br, 4, 1);
        boolean blink = (frame % 180) < 6;
        g.setColor(new Color(255, 250, 236));
        g.fillRect(ix - 1, iy, 3, blink ? 0 : 1);
        g.setColor(GOLD);
        g.fillRect(ix - 2, iy, 1, blink ? 0 : 1);
        g.fillRect(ix + 2, iy, 1, blink ? 0 : 1);
    }

    /** The finish: a slender white pillar flying an ivory pennant; gilds on win. */
    private void drawFinish(Graphics2D g, Finish f) {
        int poleX = gx(f.left()) + 5;
        int baseY = gx(f.bottom() - Level.FINISH_SINK);
        int topY = gx(f.top()) + 3;
        boolean won = world.isFinished();

        // Pedestal.
        g.setColor(OUTLINE);
        g.fillRect(poleX - 3, baseY - 3, 8, 3);
        g.setColor(MARBLE_HI);
        g.fillRect(poleX - 2, baseY - 3, 6, 1);
        g.setColor(MARBLE_MID);
        g.fillRect(poleX - 2, baseY - 2, 6, 1);
        // Pole.
        g.setColor(OUTLINE);
        g.fillRect(poleX - 1, topY, 4, baseY - 3 - topY);
        g.setColor(MARBLE_HI);
        g.fillRect(poleX, topY, 1, baseY - 3 - topY);
        g.setColor(MARBLE_SHADE);
        g.fillRect(poleX + 1, topY, 1, baseY - 3 - topY);
        for (int y = topY + 4; y < baseY - 4; y += 5) { // gold bands
            g.setColor(GOLD);
            g.fillRect(poleX, y, 2, 1);
        }
        // Finial orb, glowing when won.
        if (won) {
            int a = 90 + (int) (60 * Math.sin(frame * 0.15));
            g.setColor(new Color(255, 236, 170, a));
            disc(g, poleX + 1, topY - 2, 4.5);
        }
        g.setColor(OUTLINE);
        disc(g, poleX + 1, topY - 2, 2.2);
        g.setColor(won ? new Color(255, 240, 180) : GOLD);
        disc(g, poleX + 1, topY - 2, 1.3);

        // Swallow-tailed pennant, each row rippling a pixel with the breeze.
        int fw = 13, fh = 9, fy = topY + 1;
        Color cloth = won ? GOLD : MARBLE_HI, trim = won ? GOLD_DARK : GOLD;
        for (int k = 0; k < fh; k++) {
            int wave = (int) Math.round(Math.sin(frame * 0.12 - k * 0.6));
            int notch = Math.max(0, 3 - Math.abs(k - fh / 2) * 3 / (fh / 2)); // swallowtail cut
            int len = fw - notch + wave;
            int x = poleX + 3;
            boolean edge = k == 0 || k == fh - 1;
            g.setColor(OUTLINE);
            g.fillRect(x, fy + k, len + 1, 1);
            if (!edge) {
                g.setColor(k == 1 || k == 2 ? trim : cloth);
                g.fillRect(x, fy + k, len, 1);
            }
            if (!edge && k > fh / 2) {
                g.setColor(won ? GOLD_DARK : MARBLE_MID); // cloth shading
                g.fillRect(x + len - 3, fy + k, 2, 1);
            }
        }
        g.setColor(OUTLINE);
        g.fillRect(poleX + 3, fy - 1, fw - 2, 1);
        g.fillRect(poleX + 3, fy + fh, fw - 2, 1);
    }

    // ---------------------------------------------------------------- debug

    /**
     * Debug overlay (./debug.sh): every hitbox outlined in green lines, drawn in
     * full-resolution screen space so the edges sit exactly where World collides.
     */
    void paintHitboxes(Graphics2D g, World world, Camera camera, int viewW, int viewH) {
        int ox = camera.gridX() * PX, oy = camera.gridY() * PX;
        Graphics2D d = (Graphics2D) g.create();
        d.translate(-ox, -oy);
        d.setColor(HITBOX);
        double vl = ox - CULL_MARGIN, vt = oy - CULL_MARGIN;
        double vr = ox + viewW + CULL_MARGIN, vb = oy + viewH + CULL_MARGIN;

        List<Rect> rects = new ArrayList<>();
        rects.addAll(world.blocks());
        rects.addAll(world.waters());
        rects.addAll(world.waterfalls());
        rects.addAll(world.hazards());
        rects.addAll(world.finishes());
        rects.addAll(world.platforms());
        rects.addAll(world.pearls());
        for (Rect r : rects) {
            if (r.right() < vl || r.left() > vr || r.bottom() < vt || r.top() > vb) continue;
            int x = (int) Math.round(r.x), y = (int) Math.round(r.y);
            int w = (int) Math.round(r.width), h = (int) Math.round(r.height);
            if (h == 0) {
                d.drawLine(x, y, x + w - 1, y); // one-way platform: a line
            } else {
                d.drawRect(x, y, w - 1, h - 1);
            }
        }
        for (Urchin u : world.urchins()) {
            double r = u.hitRadius();
            if (u.x + r < vl || u.x - r > vr || u.y + r < vt || u.y - r > vb) continue;
            int s = (int) Math.round(2 * r);
            d.drawOval((int) Math.round(u.x - r), (int) Math.round(u.y - r), s, s);
        }
        if (!world.isDead()) {
            Player p = world.player;
            d.drawRect((int) Math.round(p.left()), (int) Math.round(p.top()),
                    (int) Math.round(p.halfW() * 2) - 1, (int) Math.round(p.halfH() * 2) - 1);
        }
        d.dispose();
    }

}
