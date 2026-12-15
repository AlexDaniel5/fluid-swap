package fluidswap;

/**
 * Something that happened during one {@link World#step}. The world records
 * them as it simulates, and {@link World#events()} returns the events from
 * the most recent step. The view and the audio react to these events instead
 * of reading the world's internals, and the world has no idea who listens.
 *
 * <p>Each record carries what a listener needs to react (where it happened,
 * how hard), so nobody has to work it out from the world's state afterwards.
 */
public sealed interface WorldEvent {

    /** A jump off the ground (in the form that jumped). */
    record Jumped(Player.Form form) implements WorldEvent {}

    /** Touched down after being airborne, falling at {@code speed} px/s. */
    record Landed(double speed, boolean inLiquid) implements WorldEvent {}

    /** A dash started at (x, y), heading {@code facing} (-1 or +1). */
    record Dashed(double x, double y, int facing) implements WorldEvent {}

    /** A ground slam started at (x, y). */
    record SlamStarted(double x, double y) implements WorldEvent {}

    /** A slam hit the floor at (x, y) (feet) and bounced; softer on a pool floor. */
    record SlamBounced(double x, double y, boolean inWater) implements WorldEvent {}

    /** A slam smashed these CRACKED blocks (one event per smash, however many slabs). */
    record BlocksBroken(java.util.List<Block> blocks) implements WorldEvent {}

    /**
     * Left a pool of water into the air through its edge at (x, y), whose
     * outward normal is (nx, ny), moving at (vx, vy).
     */
    record WaterExited(double x, double y, double nx, double ny, double vx, double vy) implements WorldEvent {}

    /** Plunged into your own liquid from outside it at {@code speed} px/s. */
    record LiquidEntered(Water.Kind kind, double speed) implements WorldEvent {}

    /** The form toggle (E) switched to {@code form}. */
    record FormSwitched(Player.Form form) implements WorldEvent {}

    /** Picked up a hidden pearl. */
    record PearlCollected(Pearl pearl) implements WorldEvent {}

    /**
     * Lit a checkpoint {@code time} seconds into the run (deaths now respawn
     * there). {@code bankedPearl}: a carried pearl was banked by it. Touching
     * the lit checkpoint again only reports when it banks a pearl.
     */
    record CheckpointReached(Checkpoint checkpoint, double time, boolean bankedPearl) implements WorldEvent {}

    /** A brazier was lit (by the fireball) or doused (by the water ball). */
    record BrazierChanged(Brazier brazier, boolean lit) implements WorldEvent {}

    /** A gate opened or shut because its braziers changed. */
    record GateMoved(Gate gate, boolean open) implements WorldEvent {}

    /** A slam popped a void wisp at (x, y), bouncing the player. */
    record WispPopped(double x, double y) implements WorldEvent {}

    /** Died at (x, y). */
    record Died(World.DeathCause cause, double x, double y) implements WorldEvent {}

    /** Respawned on its own after a death other than an urchin's (not a retry or restart, which the caller asks for). */
    record Respawned() implements WorldEvent {}

    /** Landed on the flag after {@code time} seconds of play, carrying the pearl or not. */
    record Finished(double time, boolean withPearl) implements WorldEvent {}
}
