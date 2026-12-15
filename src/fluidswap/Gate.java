package fluidswap;

/**
 * A marble portcullis driven by the {@link Brazier}s that share its id.
 * Closed, it is solid like a block; open, it is drawn raised and lets
 * everything through.
 *
 * <p>A gate {@link #opensWhenLit} opens while <em>every</em> brazier with its
 * id is lit; an inverted gate opens while <em>none</em> is. A gate never
 * drops shut on the player: if it should close while they stand in it, it
 * waits until they're clear.
 */
public final class Gate extends Rect {

    public final String id;
    /** True: open while its braziers are all lit. False: open while all are dark. */
    public final boolean opensWhenLit;
    private boolean open;
    // How far open it is drawn, 0 shut .. 1 raised (the view eases it; play doesn't).
    private double lift;

    public Gate(double x, double y, double width, double height, String id, boolean opensWhenLit) {
        super(x, y, width, height);
        this.id = id;
        this.opensWhenLit = opensWhenLit;
    }

    /** True while the gate lets the player through. */
    public boolean open() { return open; }

    /** How far raised the gate is drawn, 0..1 (eases after it opens or shuts). */
    public double lift() { return lift; }

    void setOpen(boolean on) { open = on; }

    /** Ease the drawn lift toward the gate's state. */
    void tick(double dt) {
        double target = open ? 1 : 0;
        double speed = 4.0; // a quarter-second rise or fall
        lift = target > lift ? Math.min(target, lift + speed * dt) : Math.max(target, lift - speed * dt);
    }

    /** Snap the drawn lift to the state (a level start or respawn). */
    void settle() {
        lift = open ? 1 : 0;
    }
}
