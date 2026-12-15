package fluidswap;

/**
 * An elemental switch: a marble bowl on a short stand. The fireball lights
 * it by touching it; the water ball douses it. Every {@link Gate} with the
 * same {@link #id} listens to it. Braziers go back to how the level file set
 * them on every respawn, like smashed slabs are mended.
 *
 * <p>({@link #x}, {@link #y}) is the bowl's centre-bottom, standing on a
 * block top. The trigger is the bowl plus a little room above it, so
 * jumping onto it or brushing past both count.
 */
public final class Brazier extends Rect {

    public static final double HALF_WIDTH = 18;
    public static final double HEIGHT = 40;

    /** Which gates it drives. */
    public final String id;
    /** Lit when the level starts (and after each respawn). */
    public final boolean startsLit;
    private boolean lit;

    /** A brazier standing with its base centred at ({@code baseX}, {@code baseY}). */
    public Brazier(double baseX, double baseY, String id, boolean startsLit) {
        super(baseX - HALF_WIDTH, baseY - HEIGHT, 2 * HALF_WIDTH, HEIGHT);
        this.id = id;
        this.startsLit = startsLit;
        this.lit = startsLit;
    }

    public boolean lit() { return lit; }

    void setLit(boolean on) { lit = on; }

    void reset() { lit = startsLit; }
}
