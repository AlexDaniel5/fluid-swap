package fluidswap;

/**
 * A rectangular region of liquid. Unlike {@link Block} it is NOT solid — the
 * character passes through it — but while overlapping it the character moves
 * faster and feels buoyant.
 *
 * A pool may carry a <b>current</b>: a flow velocity ({@link #flowX},
 * {@link #flowY}, px/s) that the swimmer's own swimming is measured against.
 * A current with you speeds you up, one against you slows you (or, if it is
 * stronger than {@link World#WATER_SPEED}, pushes you back unless you dash),
 * and an upward current is a geyser that flings you out of the surface.
 * Still water has a zero flow.
 *
 * The {@link Kind} says what the liquid is. Water is the water ball's element;
 * {@link Kind#LAVA} is the fireball's. Each form swims in its own liquid and is
 * killed by the other (see {@link Player.Form}).
 */
public final class Water extends Rect {

    /** What the liquid is. Both kinds swim the same way; only the forms differ. */
    public enum Kind { WATER, LAVA }

    public final double flowX;
    public final double flowY;
    public final Kind kind;

    /** Still water. */
    public Water(double x, double y, double width, double height) {
        this(x, y, width, height, 0, 0);
    }

    /** Water with a current flowing at ({@code flowX}, {@code flowY}) px/s. */
    public Water(double x, double y, double width, double height, double flowX, double flowY) {
        this(x, y, width, height, flowX, flowY, Kind.WATER);
    }

    /** A liquid of the given kind with a current at ({@code flowX}, {@code flowY}) px/s. */
    public Water(double x, double y, double width, double height, double flowX, double flowY, Kind kind) {
        super(x, y, width, height);
        this.flowX = flowX;
        this.flowY = flowY;
        this.kind = kind;
    }

    /** Still lava. */
    public static Water lava(double x, double y, double width, double height) {
        return new Water(x, y, width, height, 0, 0, Kind.LAVA);
    }

    /** @return true if this pool has a current. */
    public boolean hasCurrent() {
        return flowX != 0 || flowY != 0;
    }
}
