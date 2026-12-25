package fluidswap;

/**
 * How the game fits its window: the part of the window the game is drawn in,
 * and its zoom, the whole number of screen pixels to an art pixel (one art
 * pixel is {@link PixelArt#PX} world px).
 *
 * <p>The levels are designed for a view of 1280x720 world px, 320x180 art
 * pixels. The zoom is the largest that still shows (nearly) all of that, so
 * every window shows about the same amount of the level, however large it
 * is, and the art stays crisp because no pixel is ever drawn wider than its
 * neighbour. At the common 16:9 sizes the fit is exact: x4 at 1280x720, x6 at
 * 1920x1080, x8 at 2560x1440, x12 at 3840x2160. A window that isn't an exact
 * multiple, or isn't 16:9, shows a little more to fill the space, up to
 * {@link #MOST_W} x {@link #MOST_H}; past that (32:9, or upright) there are
 * bars at the sides, so no window shape can see far ahead.
 *
 * <p>The interface is laid out in its own units, of which there are
 * {@link #uiScale} screen pixels each: whole or half steps, which keep its
 * two-pixel lettering crisp too, or less than 1 to fit a small window.
 *
 * @param x      the left edge of the game's part of the window (screen px)
 * @param y      its top edge
 * @param width  its width
 * @param height its height
 * @param zoom   screen pixels to an art pixel
 */
record View(int x, int y, int width, int height, int zoom) {

    /** The view the levels are designed for, in art pixels. */
    static final int DESIGN_W = GamePanel.VIEW_WIDTH / PixelArt.PX, DESIGN_H = GamePanel.VIEW_HEIGHT / PixelArt.PX;
    /** The most of a level ever shown, in art pixels: enough to fill a 21:9 screen, or a 4:3 one. */
    static final int MOST_W = 432, MOST_H = 240;
    /**
     * The least of the design view a zoom may leave showing. Just under all of
     * it, so losing a few rows to a title bar doesn't cost a whole zoom step.
     */
    static final double LEAST = 0.95;

    /** The view for a window of {@code windowW} x {@code windowH} screen pixels. */
    static View fit(int windowW, int windowH) {
        int zoom = Math.max(1, (int) Math.min(windowW / (DESIGN_W * LEAST), windowH / (DESIGN_H * LEAST)));
        int w = Math.min(windowW, MOST_W * zoom), h = Math.min(windowH, MOST_H * zoom);
        return new View((windowW - w) / 2, (windowH - h) / 2, w, h, zoom);
    }

    /** How much of the level shows across, in world px. */
    int worldW() {
        return worldPx(width);
    }

    /** How much of the level shows down, in world px. */
    int worldH() {
        return worldPx(height);
    }

    private int worldPx(int screen) {
        return (screen * PixelArt.PX + zoom - 1) / zoom; // rounded up: a part pixel at the edge is drawn too
    }

    /** Screen pixels to a unit of the interface's layout. */
    double uiScale() {
        return Math.max(Ui.scaleFor(width, height), zoom / 2 / 2.0);
    }

    /** The interface's layout width. */
    int uiW() {
        return (int) Math.ceil(width / uiScale());
    }

    /** The interface's layout height. */
    int uiH() {
        return (int) Math.ceil(height / uiScale());
    }
}
