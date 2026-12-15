package fluidswap;

/**
 * A checkpoint: a marble lantern standing on a ledge. Touching it lights it,
 * and from then on every death respawns the player at its foot instead of
 * the level's spawn. A pearl carried to a lit lantern is banked: it stays
 * with the player through later deaths (a restart still drops it).
 *
 * <p>({@link #standX}, {@link #standY}) is where the player's centre is put
 * on a respawn, the same as a level's {@code spawn}. The trigger is a column
 * around the lantern from a little above head height down to the feet, so
 * walking or jumping past it both count.
 */
public final class Checkpoint extends Rect {

    /** Half the width of the trigger column (px). */
    public static final double HALF_WIDTH = 24;
    /** How far above the respawn point the trigger reaches (px). */
    public static final double REACH_UP = 110;

    public final double standX, standY;

    /** A checkpoint whose respawn point (player centre) is ({@code x}, {@code y}). */
    public Checkpoint(double x, double y) {
        super(x - HALF_WIDTH, y - REACH_UP, 2 * HALF_WIDTH, REACH_UP + Level.PLAYER_RADIUS);
        this.standX = x;
        this.standY = y;
    }

    /** The y of the ground the lantern stands on (the respawned player's feet). */
    public double groundY() {
        return standY + Level.PLAYER_RADIUS;
    }
}
