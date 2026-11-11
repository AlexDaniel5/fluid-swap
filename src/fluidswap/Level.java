package fluidswap;

/**
 * The game's levels. {@link #build(int)} builds level {@code n} (0-based);
 * {@link #build()} is level 1.
 *
 * <p><b>Level 1 — "The Floating Pools"</b>: a short, water-forward course. You spawn inside a floating square of water
 * that rests on a <b>one-way platform</b> (a thin line you can swim up through
 * but not sink down through). Burst up and leap across the gap to a second
 * square, ride the single <b>waterfall</b> up to a third square with a grass
 * block, then make one last jump onto the dry <b>finish</b> platform (off to the
 * right) with its flag pole. Everything below the squares is a bottomless pit —
 * fall in and you die and respawn back in the spawn square.
 *
 * <p><b>Level 2 — "The Sunken Stair"</b>: a dry-land course that makes the
 * dash and the slam mandatory. Dash across a gap too wide to jump, slam
 * through a cracked marble lid into a flooded cistern, swim under a wall
 * past urchins on the floor, hop an urchin, then climb a waterfall between two
 * floating pools and dash out to a distant finish.
 */
public final class Level {

    public static final int WIDTH = 2800;
    public static final int HEIGHT = 1700;

    private Level() {}

    public static final double PLAYER_RADIUS = 20;

    // A waterfall pours in this far below the upper pool's surface, so the
    // climber surfaces inside that pool rather than at its very lip.
    public static final double WATERFALL_INSET = 40;
    // How far a finish region sinks into the platform it sits on, so a player
    // standing on the platform's top overlaps it.
    public static final double FINISH_SINK = 10;

    /** Number of levels in the game. */
    public static final int COUNT = 2;

    private static final String[] NAMES = {"The Floating Pools", "The Sunken Stair"};

    /** Display name of level {@code n} (0-based). */
    public static String name(int n) {
        return NAMES[n];
    }

    /** Build level {@code n} (0-based). */
    public static World build(int n) {
        return switch (n) {
            case 0 -> build();
            case 1 -> buildSunkenStair();
            default -> throw new IllegalArgumentException("no level " + n);
        };
    }

    /** Level 1: the floating pools. */
    public static World build() {
        // Square 1 (spawn): the one-way platform runs through its MIDDLE, so you
        // spawn standing on the bar in the centre of the water (you can't sink
        // past it — you progress by swimming up and out).
        Water square1 = new Water(300, 900, 480, 360);          // x[300..780], y[900..1260]
        Platform spawnBar = new Platform(465, 1100, 150);       // mid-square line
        World world = new World(standingOn(spawnBar));
        world.addWater(square1);
        world.addPlatform(spawnBar);

        // Side walls + bottomless pit below everything.
        world.addBlock(new Block(-40, 0, 40, HEIGHT, Block.Type.SOLID));
        world.addBlock(new Block(WIDTH, 0, 40, HEIGHT, Block.Type.SOLID));
        world.addHazard(new Hazard(0, 1420, WIDTH, HEIGHT - 1420));

        // Square 2 — the leap target (~160px gap); its one-way line is the floor.
        Water square2 = floatingSquare(world, 940, 900, 480, 360); // x[940..1420]

        // Square 3: a water section with one grass block for footing.
        Water square3 = new Water(1360, 440, 640, 390);         // x[1360..2000], y[440..830]
        world.addWater(square3);
        Block square3Grass = new Block(1540, 760, 280, 48, Block.Type.GRASS);
        world.addBlock(square3Grass);
        // A sea urchin guards the middle of that grass block — touch it and you die.
        world.addUrchin(Urchin.restingOn(square3Grass, square3Grass.centerX(), 18, 14));

        // The single waterfall: climb it from square 2 up into square 3. It is
        // derived from the two pools so it always lines up flush with both.
        world.addWaterfall(waterfallBetween(square2, square3));

        // The finish: a dry grass platform off to the right, with a flag pole.
        Block finishPlatform = new Block(2180, 520, 280, 40, Block.Type.GRASS); // x[2180..2460]
        world.addBlock(finishPlatform);
        world.addFinish(finishOn(finishPlatform, 70, 180, 110));

        world.setSize(WIDTH, HEIGHT);
        return world;
    }

    public static final int L2_WIDTH = 3600;
    public static final int L2_HEIGHT = 1800;

    /**
     * Level 2, left to right:
     * <ol>
     *   <li><b>Dash gap.</b> Spawn on a dry ledge. A 280 px gap: a plain jump
     *       carries ~190 px, so you need jump + dash.</li>
     *   <li><b>Cracked lid.</b> Past the landing ledge a CRACKED slab covers a
     *       shaft, and a wall too tall to jump blocks the way on. Jump and slam
     *       (T) to smash the slab and drop into the cistern below.</li>
     *   <li><b>Cistern.</b> The wall stops short of the cistern floor: swim
     *       under it. Two urchins sit on the floor, so stay high.</li>
     *   <li><b>Urchin ledge.</b> Burst out of the water onto a ledge and hop
     *       the urchin in the middle of it.</li>
     *   <li><b>The climb.</b> Leap into a floating pool and ride its waterfall
     *       up to a second pool.</li>
     *   <li><b>Finish.</b> Burst out of the top pool and dash across a 320 px
     *       gap to the flag.</li>
     * </ol>
     * The pit below everything kills; smashed slabs are mended on respawn.
     */
    private static World buildSunkenStair() {
        // 1. Spawn ledge and the dash gap.
        Block spawnLedge = new Block(160, 1000, 400, 48, Block.Type.GRASS);   // x[160..560]
        World world = new World(standingOn(spawnLedge, 280));
        world.setSize(L2_WIDTH, L2_HEIGHT);
        world.addBlock(spawnLedge);

        world.addBlock(new Block(-40, 0, 40, L2_HEIGHT, Block.Type.SOLID));
        world.addBlock(new Block(L2_WIDTH, 0, 40, L2_HEIGHT, Block.Type.SOLID));
        world.addHazard(new Hazard(0, 1600, L2_WIDTH, L2_HEIGHT - 1600));

        Block landing = new Block(840, 1000, 240, 48, Block.Type.GRASS);      // x[840..1080]
        world.addBlock(landing);

        // 2. The cracked lid over the shaft, and the tall wall beyond it. The
        // wall stops 240 px above the cistern floor, leaving a gap to swim through.
        world.addBlock(new Block(1080, 1000, 200, 40, Block.Type.CRACKED));   // x[1080..1280]
        world.addBlock(new Block(1280, 560, 60, 700, Block.Type.SOLID));      // y[560..1260]
        world.addBlock(new Block(1040, 1048, 40, 452, Block.Type.SOLID));     // shaft's left wall

        // 3. The cistern: water from under the lid to the far wall, on a solid floor.
        Block cisternFloor = new Block(1040, 1500, 900, 60, Block.Type.SOLID);
        world.addBlock(cisternFloor);
        world.addWater(new Water(1080, 1200, 820, 300));                     // x[1080..1900] y[1200..1500]
        world.addBlock(new Block(1900, 1148, 40, 352, Block.Type.SOLID));     // cistern's right wall
        world.addUrchin(Urchin.restingOn(cisternFloor, 1520, 18, 14));
        world.addUrchin(Urchin.restingOn(cisternFloor, 1720, 18, 14));

        // 4. Ledge above the cistern's right wall, with an urchin to hop.
        Block urchinLedge = new Block(1900, 1100, 340, 48, Block.Type.GRASS); // x[1900..2240]
        world.addBlock(urchinLedge);
        world.addUrchin(Urchin.restingOn(urchinLedge, 2090, 18, 14));

        // 5. Two floating pools joined by a waterfall.
        Water lowPool = floatingSquare(world, 2400, 760, 400, 300);         // x[2400..2800] y[760..1060]
        Water highPool = floatingSquare(world, 2600, 300, 400, 260);        // x[2600..3000] y[300..560]
        world.addWaterfall(waterfallBetween(lowPool, highPool));

        // 6. The finish, a dash-length leap from the top pool.
        Block finishPlatform = new Block(3320, 360, 220, 40, Block.Type.GRASS); // x[3320..3540]
        world.addBlock(finishPlatform);
        world.addFinish(finishOn(finishPlatform, 30, 160, 110));

        return world;
    }

    /** A player standing on top of a block, centred at {@code x}. */
    private static Player standingOn(Block b, double x) {
        return new Player(x, b.top() - PLAYER_RADIUS, PLAYER_RADIUS);
    }

    /** A player standing on the centre of a platform's line. */
    private static Player standingOn(Platform pf) {
        return new Player(pf.centerX(), pf.top() - PLAYER_RADIUS, PLAYER_RADIUS);
    }

    /** A floating rectangle of water sitting on a one-way platform line (its floor). */
    private static Water floatingSquare(World w, double x, double y, double width, double height) {
        Water water = new Water(x, y, width, height);
        w.addWater(water);
        w.addPlatform(new Platform(x, water.bottom(), width)); // one-way floor at the bottom
        return water;
    }

    /**
     * A waterfall connecting a lower pool to an upper pool that overlaps it
     * horizontally. The column spans their shared x-range (upper's left edge to
     * lower's right edge) and runs from just inside the upper pool down to the
     * lower pool's floor.
     */
    private static Waterfall waterfallBetween(Water lower, Water upper) {
        double left = Math.max(lower.left(), upper.left());
        double right = Math.min(lower.right(), upper.right());
        if (right <= left) {
            throw new IllegalArgumentException("pools don't overlap horizontally");
        }
        double top = upper.top() + WATERFALL_INSET;
        return new Waterfall(left, top, right - left, lower.bottom() - top);
    }

    /** A finish region sitting on (and sunk slightly into) a platform block. */
    private static Finish finishOn(Block platform, double offsetX, double width, double height) {
        return new Finish(platform.left() + offsetX, platform.top() - height + FINISH_SINK,
                width, height);
    }
}
