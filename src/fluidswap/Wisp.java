package fluidswap;

/**
 * A void wisp: a drifting knot of the abyss that patrols back and forth
 * between two points, easing in and out at each end. Touching it is fatal,
 * but a ground slam that lands on it from above <b>pops</b> it and bounces
 * the player up, so a line of wisps can be crossed by slamming from one to
 * the next. A popped wisp reforms {@link #REFORM_TIME} seconds later (and on
 * every respawn).
 *
 * <p>Its position is a pure function of the world's clock, so a level plays
 * out the same way every time (which keeps ghosts and tests honest).
 */
public final class Wisp {

    /** Radius of the lethal (and slammable) circle (px). */
    public static final double RADIUS = 16;
    /** Seconds a popped wisp takes to reform. */
    public static final double REFORM_TIME = 2.5;

    public final double x1, y1, x2, y2;
    /** Seconds for a full round trip (0: it hovers at the first point). */
    public final double period;
    /** Where in its round trip it starts, 0..1. */
    public final double phase;

    private double x, y;
    private double poppedFor; // > 0: popped, seconds until it reforms

    public Wisp(double x1, double y1, double x2, double y2, double period, double phase) {
        this.x1 = x1;
        this.y1 = y1;
        this.x2 = x2;
        this.y2 = y2;
        this.period = period;
        this.phase = phase;
        moveTo(0);
    }

    /** A wisp hovering in place at (x, y). */
    public static Wisp hovering(double x, double y) {
        return new Wisp(x, y, x, y, 0, 0);
    }

    /** Centre x now. */
    public double x() { return x; }
    /** Centre y now. */
    public double y() { return y; }
    /** True while popped (harmless and invisible until it reforms). */
    public boolean popped() { return poppedFor > 0; }
    /** Seconds until a popped wisp reforms. */
    public double reformIn() { return poppedFor; }

    /** Place the wisp where it is {@code clock} seconds into the level. */
    void moveTo(double clock) {
        if (period <= 0) {
            x = x1;
            y = y1;
            return;
        }
        double t = clock / period + phase;
        double k = (1 - Math.cos(2 * Math.PI * t)) / 2; // 0 at the first point, 1 at the second
        x = x1 + (x2 - x1) * k;
        y = y1 + (y2 - y1) * k;
    }

    /** Count down a pop. */
    void tick(double dt) {
        if (poppedFor > 0) poppedFor = Math.max(0, poppedFor - dt);
    }

    void pop() {
        poppedFor = REFORM_TIME;
    }

    /** Reform at once (a respawn or restart). */
    void reform() {
        poppedFor = 0;
    }

    /** True if the player's box touches the wisp's circle. */
    public boolean touches(Player p) {
        double cx = Math.max(p.left(), Math.min(p.right(), x));
        double cy = Math.max(p.top(), Math.min(p.bottom(), y));
        double dx = cx - x, dy = cy - y;
        return dx * dx + dy * dy < RADIUS * RADIUS;
    }
}
