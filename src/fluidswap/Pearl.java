package fluidswap;

/**
 * A hidden pearl: each level has one, tucked somewhere only an expert route
 * reaches. Touching it picks it up. A carried pearl is dropped if you die
 * (it goes back to its spot), and it only counts once you reach the flag.
 *
 * Its hitbox is the square around its circle, like every other trigger region.
 */
public final class Pearl extends Rect {

    public static final double RADIUS = 12;

    /** Picked up during this life (cleared on death and restart). */
    public boolean collected;

    /** A pearl centred at ({@code cx}, {@code cy}). */
    public Pearl(double cx, double cy) {
        super(cx - RADIUS, cy - RADIUS, 2 * RADIUS, 2 * RADIUS);
    }
}
