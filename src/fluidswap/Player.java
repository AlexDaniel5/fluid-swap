package fluidswap;

/**
 * The main character. It is drawn as a circle, but its collision hitbox is an
 * axis-aligned box. {@link #radius()} is used both for drawing and as the box
 * half-extent, so the square hitbox matches the circle sprite's bounds.
 *
 * <p>Anyone can read the player's state through the public getters. Only
 * {@link World} changes it, through the package-private setters, as it
 * simulates each step (the tests use them too, to set up a situation).
 */
public final class Player {

    /**
     * The character's form. The water ball swims in water and is killed by
     * lava; the fireball swims in lava and is killed by water (and by
     * waterfalls, which are water). Toggled with E.
     */
    public enum Form { WATER, FIRE }

    /**
     * What the character is moving through. When regions overlap (a waterfall
     * poured into a pool, say) the priority is explicit and in declaration
     * order: WATERFALL beats WATER beats LAND beats AIR.
     */
    public enum Medium { WATERFALL, WATER, LAND, AIR }

    private final double radius;     // circle draw radius == box half-extent
    private double x, y;             // center of the hitbox (and the circle)
    private double vx, vy;           // px / s

    private boolean onGround;        // resting on something below (lets us jump)
    private boolean inWater;         // the hitbox overlaps a pool it swims in
    private boolean onWaterfall;     // the hitbox overlaps a waterfall column (can cling and climb)
    private Form form = Form.WATER;

    private int facing = 1;          // last horizontal direction moved; the dash goes this way
    private double dashTime;         // seconds left in the current dash (0 when not dashing)
    private double dashCooldown;     // seconds until another dash may start
    private boolean dashReady = true;
    private double slamBoost;        // extra downward speed of a slam (0 when not slamming)
    private double slamCooldown;     // seconds until another slam may start
    private boolean slamReady = true;

    public Player(double x, double y, double radius) {
        this.x = x;
        this.y = y;
        this.radius = radius;
    }

    // ------------------------------------------------------------------ reading

    /** Circle radius, and the hitbox's half-extent. */
    public double radius() { return radius; }
    /** Center x (px). */
    public double x() { return x; }
    /** Center y (px, down is positive). */
    public double y() { return y; }
    /** Horizontal velocity (px / s). */
    public double vx() { return vx; }
    /** Vertical velocity (px / s, down is positive). */
    public double vy() { return vy; }

    /** True when the box is resting on something below it (lets us jump). */
    public boolean onGround() { return onGround; }
    /** True when the hitbox overlaps a pool of the liquid this form swims in. */
    public boolean inWater() { return inWater; }
    /** True when the hitbox overlaps a waterfall column (can cling and climb). */
    public boolean onWaterfall() { return onWaterfall; }
    /** The current form. */
    public Form form() { return form; }

    /** The liquid this form swims in (the other kind kills it). */
    public Water.Kind swimsIn() {
        return form == Form.FIRE ? Water.Kind.LAVA : Water.Kind.WATER;
    }

    /** Last horizontal direction moved (+1 right, -1 left); the dash goes this way. */
    public int facing() { return facing; }
    /** Seconds left in the current dash (0 when not dashing). */
    public double dashTime() { return dashTime; }
    /** Seconds until another dash may start. */
    public double dashCooldown() { return dashCooldown; }
    /**
     * Whether a dash is available. Spent by dashing; refilled by touching the
     * ground, water or a waterfall — so only one dash per jump in mid-air.
     */
    public boolean dashReady() { return dashReady; }
    /** True while a dash is in progress. */
    public boolean dashing() { return dashTime > 0; }

    /**
     * Ground slam (T): extra downward speed stacked on top of normal falling.
     * Starts at {@link World#SLAM_SPEED} and decays exponentially back to 0, so
     * the fall jolts and then eases back to normal. 0 when not slamming.
     */
    public double slamBoost() { return slamBoost; }
    /** Seconds until another slam may start. */
    public double slamCooldown() { return slamCooldown; }
    /** Whether a slam is available: spent by slamming, refilled by landing, water or a waterfall. */
    public boolean slamReady() { return slamReady; }
    /** True while a slam is in progress. */
    public boolean slamming() { return slamBoost > 0; }

    /** The current medium, derived from the region flags by the priority above. */
    public Medium medium() {
        if (onWaterfall) return Medium.WATERFALL;
        if (inWater)     return Medium.WATER;
        return onGround ? Medium.LAND : Medium.AIR;
    }

    // Axis-aligned hitbox edges.
    public double halfW()  { return radius; }
    public double halfH()  { return radius; }
    public double left()   { return x - radius; }
    public double right()  { return x + radius; }
    public double top()    { return y - radius; }
    public double bottom() { return y + radius; }

    // ------------------------------------------------- changing (World, tests)

    void setPos(double x, double y) { this.x = x; this.y = y; }
    void moveBy(double dx, double dy) { x += dx; y += dy; }
    void setX(double x) { this.x = x; }
    void setY(double y) { this.y = y; }
    void setVel(double vx, double vy) { this.vx = vx; this.vy = vy; }
    void setVx(double vx) { this.vx = vx; }
    void setVy(double vy) { this.vy = vy; }
    void setOnGround(boolean on) { onGround = on; }
    void setInWater(boolean in) { inWater = in; }
    void setOnWaterfall(boolean on) { onWaterfall = on; }
    void setForm(Form form) { this.form = form; }
    void setFacing(int facing) { this.facing = facing; }
    void setDashTime(double t) { dashTime = t; }
    void setDashCooldown(double t) { dashCooldown = t; }
    void setDashReady(boolean ready) { dashReady = ready; }
    void setSlamBoost(double boost) { slamBoost = boost; }
    void setSlamCooldown(double t) { slamCooldown = t; }
    void setSlamReady(boolean ready) { slamReady = ready; }
}
