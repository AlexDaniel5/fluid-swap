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
 * <p><b>Level 2 — "The Undertow"</b>: a water course built on <b>currents</b>.
 * Ride a rapids tunnel through an urchin slalom, let a geyser fling you up to
 * a ledge no swim could reach, then dash upstream through a backflow tunnel
 * stronger than you can swim against, to the flag.
 *
 * <p><b>Level 3 — "The Sunken Stair"</b>: a dry-land course that makes the
 * dash and the slam mandatory. Dash across a gap too wide to jump, slam
 * through a cracked marble lid into a flooded cistern, swim under a wall
 * past urchins on the floor, hop an urchin, then climb a waterfall between two
 * floating pools and dash out to a distant finish.
 *
 * <p><b>Level 4 — "The Tempered Vault"</b>: the first level where the form
 * toggle (E) is mandatory. Three pits too wide to jump or dash across: lava,
 * then water, then lava. Each must be entered in the right form, so switch
 * before you step off each ledge.
 *
 * <p><b>Level 5 — "The Crucible"</b>: the finale mixes it all. Slam through a
 * cracked lid into a lava backflow as the fireball, dash upstream to a lava
 * geyser, cross a waterfall curtain as the water ball (it douses a fireball),
 * then switch back to swim the last lava pool up to the flag.
 *
 * <p>Every level also hides one {@link Pearl} off the main route, reached only
 * by an expert move (see each builder). The pearl routes are played end to
 * end in {@code CollisionTest}.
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
    public static final int COUNT = 5;

    private static final String[] NAMES = {
        "The Floating Pools", "The Undertow", "The Sunken Stair", "The Tempered Vault",
        "The Crucible"
    };

    /** Display name of level {@code n} (0-based). */
    public static String name(int n) {
        return NAMES[n];
    }

    /** Build level {@code n} (0-based). */
    public static World build(int n) {
        return switch (n) {
            case 0 -> build();
            case 1 -> buildUndertow();
            case 2 -> buildSunkenStair();
            case 3 -> buildTemperedVault();
            case 4 -> buildCrucible();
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

        // Hidden pearl: hanging in the air left of square 3, above the gap.
        // Burst out of square 3's surface near its left edge, drifting left,
        // and dash left at the top of the rise. A miss falls back into a pool.
        world.addPearl(new Pearl(L1_PEARL_X, L1_PEARL_Y));

        world.setSize(WIDTH, HEIGHT);
        return world;
    }

    public static final double L1_PEARL_X = 1100, L1_PEARL_Y = 262;

    public static final int L2_WIDTH = 4000;
    public static final int L2_HEIGHT = 1800;

    // The Undertow's currents (px/s). The backflow is stronger than
    // World.WATER_SPEED, so swimming alone loses ground: you must dash.
    public static final double RAPIDS_FLOW = 240;
    public static final double GEYSER_FLOW = -600;
    public static final double BACKFLOW_FLOW = -520;

    /**
     * Level 2, left to right:
     * <ol>
     *   <li><b>Rapids.</b> Drop off the spawn ledge into an enclosed tunnel
     *       whose current sweeps you right. Weave under, over, then under the
     *       marble baffles; an urchin hangs just past the first and another
     *       sits just past the second, so change depth at the right moment.</li>
     *   <li><b>Geyser.</b> The rapids empty into a tall column of upwelling
     *       water. Hold up and it flings you out far higher than a normal
     *       surface burst, onto the ledge above.</li>
     *   <li><b>Backflow.</b> A second tunnel whose current runs against you
     *       faster than you can swim. Dash upstream (the dash ignores the
     *       current and refills in water), weaving over, under, then over
     *       three baffles between dashes.</li>
     *   <li><b>Finish.</b> Surface in the still pool at the end and burst out
     *       onto the flag platform.</li>
     * </ol>
     */
    private static World buildUndertow() {
        double W = L2_WIDTH, H = L2_HEIGHT;
        Block spawnLedge = new Block(100, 700, 300, 48, Block.Type.GRASS);      // x[100..400]
        World world = new World(standingOn(spawnLedge, 220));
        world.setSize(W, H);
        world.addBlock(spawnLedge);

        world.addBlock(new Block(-40, 0, 40, H, Block.Type.SOLID));
        world.addBlock(new Block(W, 0, 40, H, Block.Type.SOLID));
        world.addHazard(new Hazard(0, 1600, W, H - 1600));

        // 1. Rapids: water x[400..1800] y[760..1040], open to the sky only over
        // x[400..560] where you drop in. The tall geyser wall at its far end
        // stops anyone who jumps onto the tunnel roof from skipping it.
        world.addWater(new Water(400, 760, 1400, 280, RAPIDS_FLOW, 0));
        world.addBlock(new Block(360, 748, 40, 292, Block.Type.SOLID));        // left wall (under the ledge)
        world.addBlock(new Block(360, 1040, 1640, 60, Block.Type.SOLID));      // floor x[360..2000]
        world.addBlock(new Block(560, 720, 1200, 40, Block.Type.GRASS));       // roof x[560..1760]
        world.addBlock(new Block(760, 760, 60, 150, Block.Type.SOLID));        // baffle: hangs, pass under
        world.addBlock(new Block(1120, 890, 60, 150, Block.Type.SOLID));       // baffle: rises, pass over
        world.addBlock(new Block(1480, 760, 60, 150, Block.Type.SOLID));       // baffle: hangs, pass under
        world.addUrchin(new Urchin(900, 760 + 18, 18, 14));                    // clings to the roof
        world.addUrchin(new Urchin(1260, 1040 - 18, 18, 14));                  // sits on the floor

        // 2. Geyser: a column x[1800..1960] y[540..1040] welling upward. The
        // ledge sits 200 px above its surface: a normal burst rises ~170 px,
        // so only the geyser's launch gets you up there.
        world.addWater(new Water(1800, 540, 160, 500, 0, GEYSER_FLOW));
        world.addBlock(new Block(1760, 0, 40, 760, Block.Type.SOLID));         // left wall, full height
        world.addBlock(new Block(1960, 380, 40, 660, Block.Type.SOLID));       // right wall
        world.addBlock(new Block(1960, 340, 300, 40, Block.Type.GRASS));       // ledge x[1960..2260]

        // 3. Backflow: water x[2260..3300] y[420..620] flowing left, open to
        // the sky only over x[2260..2400]. Its roof is walled off at the start.
        world.addWater(new Water(2260, 420, 1040, 200, BACKFLOW_FLOW, 0));
        world.addBlock(new Block(2220, 380, 40, 240, Block.Type.SOLID));       // left wall (under the ledge)
        world.addBlock(new Block(2220, 620, 1420, 40, Block.Type.SOLID));      // floor x[2220..3640]
        // The roof x[2400..3300] has a hole at x[3000..3080]: a still-water
        // alcove holding the hidden pearl, closed above, so it can only be
        // entered from below, against the backflow.
        world.addBlock(new Block(2400, 380, 600, 40, Block.Type.GRASS));       // roof x[2400..3000]
        world.addBlock(new Block(3080, 380, 220, 40, Block.Type.GRASS));       // roof x[3080..3300]
        world.addWater(new Water(3000, 300, 80, 120));                         // alcove x[3000..3080] y[300..420]
        world.addBlock(new Block(2960, 300, 40, 80, Block.Type.SOLID));        // alcove's left wall
        world.addBlock(new Block(3080, 300, 40, 80, Block.Type.SOLID));        // alcove's right wall
        world.addBlock(new Block(2960, 260, 160, 40, Block.Type.SOLID));       // alcove's cap
        world.addPearl(new Pearl(L2_PEARL_X, L2_PEARL_Y));
        world.addBlock(new Block(2400, 0, 40, 380, Block.Type.SOLID));         // wall on the roof's start
        world.addBlock(new Block(2600, 520, 60, 100, Block.Type.SOLID));       // baffle: rises, pass over
        world.addBlock(new Block(2900, 420, 60, 100, Block.Type.SOLID));       // baffle: hangs, pass under
        world.addBlock(new Block(3150, 520, 60, 100, Block.Type.SOLID));       // baffle: rises, pass over

        // 4. The still exit pool x[3300..3600] y[300..620], and the flag above it.
        world.addWater(new Water(3300, 300, 300, 320));
        world.addBlock(new Block(3260, 260, 40, 120, Block.Type.SOLID));       // pool's left lip
        world.addBlock(new Block(3600, 300, 40, 320, Block.Type.SOLID));       // pool's right wall
        Block finishPlatform = new Block(3600, 260, 300, 40, Block.Type.GRASS); // x[3600..3900]
        world.addBlock(finishPlatform);
        world.addFinish(finishOn(finishPlatform, 80, 160, 110));

        return world;
    }

    public static final double L2_PEARL_X = 3040, L2_PEARL_Y = 330;

    public static final int L3_WIDTH = 3600;
    public static final int L3_HEIGHT = 1800;

    /**
     * Level 3, left to right:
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
        world.setSize(L3_WIDTH, L3_HEIGHT);
        world.addBlock(spawnLedge);

        world.addBlock(new Block(-40, 0, 40, L3_HEIGHT, Block.Type.SOLID));
        world.addBlock(new Block(L3_WIDTH, 0, 40, L3_HEIGHT, Block.Type.SOLID));
        world.addHazard(new Hazard(0, 1600, L3_WIDTH, L3_HEIGHT - 1600));

        Block landing = new Block(840, 1000, 240, 48, Block.Type.GRASS);      // x[840..1080]
        world.addBlock(landing);

        // 2. The cracked lid over the shaft, and the tall wall beyond it. The
        // wall stops 240 px above the cistern floor, leaving a gap to swim through.
        world.addBlock(new Block(1080, 1000, 200, 40, Block.Type.CRACKED));   // x[1080..1280]
        world.addBlock(new Block(1280, 560, 60, 700, Block.Type.SOLID));      // y[560..1260]
        world.addBlock(new Block(1040, 1048, 40, 452, Block.Type.SOLID));     // shaft's left wall

        // 3. The cistern: water from under the lid to the far wall, on a solid floor.
        // The floor x[1040..1940] has a CRACKED tile between the two urchins,
        // over a sealed pocket holding the hidden pearl: dive between the
        // urchins and slam underwater to break through, then swim back out.
        Block cisternFloor = new Block(1040, 1500, 530, 60, Block.Type.SOLID);  // x[1040..1570]
        world.addBlock(cisternFloor);
        world.addBlock(new Block(1670, 1500, 270, 60, Block.Type.SOLID));       // x[1670..1940]
        world.addBlock(new Block(1570, 1500, 100, 40, Block.Type.CRACKED));     // the tile x[1570..1670]
        world.addWater(new Water(1570, 1500, 100, 90));                        // pocket y[1500..1590]
        world.addBlock(new Block(1530, 1560, 40, 40, Block.Type.SOLID));       // pocket's left wall
        world.addBlock(new Block(1670, 1560, 40, 40, Block.Type.SOLID));       // pocket's right wall
        world.addBlock(new Block(1570, 1590, 100, 10, Block.Type.SOLID));      // pocket's floor (above the pit)
        world.addPearl(new Pearl(L3_PEARL_X, L3_PEARL_Y));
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

    public static final double L3_PEARL_X = 1620, L3_PEARL_Y = 1566;

    public static final int L4_WIDTH = 3600;
    public static final int L4_HEIGHT = 1800;

    /**
     * Level 4, left to right. Every pit is 480 px wide, wider than a jump plus
     * a dash reaches, so the only way across is down into the liquid.
     * <ol>
     *   <li><b>Spawn ledge, then lava.</b> Start as the water ball. Switch to
     *       the fireball (E) before stepping off, then swim the lava pit.</li>
     *   <li><b>Landing ledge, then water.</b> Switch back to the water ball (E)
     *       before dropping into the water pit, then swim it.</li>
     *   <li><b>Ledge, then lava again.</b> Switch to the fireball (E) once more.</li>
     *   <li><b>Finish.</b> A dry platform up and to the right, reached by a jump.</li>
     * </ol>
     */
    private static World buildTemperedVault() {
        double W = L4_WIDTH, H = L4_HEIGHT;
        Block spawnLedge = new Block(160, 1000, 440, 48, Block.Type.GRASS);     // x[160..600]
        World world = new World(standingOn(spawnLedge, 280));
        world.setSize(W, H);
        world.addBlock(spawnLedge);

        world.addBlock(new Block(-40, 0, 40, H, Block.Type.SOLID));
        world.addBlock(new Block(W, 0, 40, H, Block.Type.SOLID));
        world.addHazard(new Hazard(0, 1600, W, H - 1600));

        // Solid floor under everything, and solid cavern walls that bound each
        // pit (the walls are the ones the liquids sit between).
        world.addBlock(new Block(0, 1400, W, 60, Block.Type.SOLID));            // floor
        world.addBlock(new Block(0, 1048, 600, 352, Block.Type.SOLID));        // under spawn; pit A's left wall
        world.addBlock(new Block(1080, 1048, 320, 352, Block.Type.SOLID));     // pit A's right wall; under ledge B
        world.addBlock(new Block(1880, 1048, 360, 352, Block.Type.SOLID));     // pit B's right wall; under ledge C
        world.addBlock(new Block(2720, 1048, 360, 352, Block.Type.SOLID));     // pit C's right wall; under ledge D

        // Pit A: lava, x[600..1080], between the spawn ledge and ledge B.
        world.addWater(Water.lava(600, 1000, 480, 400));
        Block ledgeB = new Block(1080, 1000, 320, 48, Block.Type.GRASS);       // x[1080..1400]
        world.addBlock(ledgeB);

        // Hidden pearl: a small lava basin hanging over ledge B's right end.
        // Its rim is just above a jump's reach, so a fireball can't hop in from
        // the ledge. A water ball bursting out of pit B does rise above it:
        // drift left over the rim, switch to the fireball (E) in mid-air, and
        // drop into the lava. Its tall left wall stops a fireball launched out
        // of pit A from dashing in, and its solid floor keeps it clear of
        // anyone walking or jumping on the ledge below.
        world.addBlock(new Block(1260, 760, 20, 160, Block.Type.SOLID));       // tall left wall
        world.addBlock(new Block(1380, L4_BASIN_RIM, 20, 920 - L4_BASIN_RIM, Block.Type.SOLID)); // right wall (the rim)
        world.addBlock(new Block(1280, 900, 100, 20, Block.Type.SOLID));       // floor
        world.addWater(Water.lava(1280, 856, 100, 44));                         // the basin x[1280..1380] y[856..900]
        world.addPearl(new Pearl(L4_PEARL_X, L4_PEARL_Y));

        // Pit B: water, x[1400..1880], between ledge B and ledge C.
        world.addWater(new Water(1400, 1000, 480, 400));
        Block ledgeC = new Block(1880, 1000, 360, 48, Block.Type.GRASS);       // x[1880..2240]
        world.addBlock(ledgeC);

        // Pit C: lava, x[2240..2720], between ledge C and ledge D.
        world.addWater(Water.lava(2240, 1000, 480, 400));
        Block ledgeD = new Block(2720, 1000, 360, 48, Block.Type.GRASS);       // x[2720..3080]
        world.addBlock(ledgeD);

        // The finish: a dry platform up and right of ledge D, with a flag.
        Block finishPlatform = new Block(3120, 900, 280, 40, Block.Type.GRASS); // x[3120..3400]
        world.addBlock(finishPlatform);
        world.addFinish(finishOn(finishPlatform, 80, 160, 110));

        return world;
    }

    public static final double L4_PEARL_X = 1330, L4_PEARL_Y = 872;
    // Height of the basin's right wall: below a water burst's peak (feet at
    // ~831) and above a jump's (feet at ~856).
    public static final double L4_BASIN_RIM = 846;

    public static final int L5_WIDTH = 3600;
    public static final int L5_HEIGHT = 1800;

    // The Crucible's lava currents (px/s): a backflow too strong to swim
    // against, and an upwelling geyser (the same strengths as level 2's).
    public static final double LAVA_BACKFLOW_FLOW = BACKFLOW_FLOW;
    public static final double LAVA_GEYSER_FLOW = GEYSER_FLOW;

    /**
     * Level 5, left to right. It asks for everything the first four taught,
     * in combinations.
     * <ol>
     *   <li><b>Cracked lid over lava.</b> A wall to the sky blocks the spawn
     *       ledge; the only way on is down through the CRACKED lid past its
     *       end, into lava. Switch to the fireball (E), jump and slam (T).</li>
     *   <li><b>Lava backflow.</b> The lava runs back toward the lid faster than
     *       you can swim. Dash upstream, over the first baffle and under the
     *       second.</li>
     *   <li><b>Lava geyser.</b> At the tunnel's end the lava wells upward: hold
     *       up and it flings you onto the ledge above.</li>
     *   <li><b>Waterfall curtain.</b> A waterfall pours from a ceiling pool
     *       across the gap ahead, into a pool below. It douses the fireball, so
     *       switch to the water ball (E) on the ledge, jump into the curtain
     *       and swim across it to the next ledge.</li>
     *   <li><b>Last lava pool.</b> Too wide to jump: switch back to the
     *       fireball, swim it and burst out onto the raised flag platform.</li>
     * </ol>
     */
    private static World buildCrucible() {
        double W = L5_WIDTH, H = L5_HEIGHT;
        Block spawnLedge = new Block(160, 1000, 440, 48, Block.Type.GRASS);     // x[160..600]
        World world = new World(standingOn(spawnLedge, 280));
        world.setSize(W, H);
        world.addBlock(spawnLedge);

        world.addBlock(new Block(-40, 0, 40, H, Block.Type.SOLID));
        world.addBlock(new Block(W, 0, 40, H, Block.Type.SOLID));
        world.addHazard(new Hazard(0, 1600, W, H - 1600));
        world.addBlock(new Block(0, 1400, W, 60, Block.Type.SOLID));            // floor under everything
        world.addBlock(new Block(0, 1048, 600, 352, Block.Type.SOLID));        // under the spawn ledge

        // 1. The lid x[600..760], flush with the ledge, and the wall past it.
        world.addBlock(new Block(600, 1000, 160, 40, Block.Type.CRACKED));
        world.addBlock(new Block(760, 0, 80, 1000, Block.Type.SOLID));         // wall to the sky
        world.addBlock(new Block(760, 1000, 1040, 40, Block.Type.SOLID));      // tunnel roof x[760..1800]

        // 2. Lava backflow x[600..1800] y[1040..1200], running left.
        world.addWater(new Water(600, 1040, 1200, 160, LAVA_BACKFLOW_FLOW, 0, Water.Kind.LAVA));
        world.addBlock(new Block(600, 1200, 1400, 200, Block.Type.SOLID));    // tunnel floor x[600..2000]
        world.addBlock(new Block(1100, 1110, 60, 90, Block.Type.SOLID));       // baffle: rises, pass over
        world.addBlock(new Block(1450, 1040, 60, 90, Block.Type.SOLID));       // baffle: hangs, pass under

        // 3. Lava geyser x[1800..1960] y[640..1200]. Ledge D sits 200 px above
        // its surface: only the geyser's launch reaches it.
        world.addWater(new Water(1800, 640, 160, 560, 0, LAVA_GEYSER_FLOW, Water.Kind.LAVA));
        world.addBlock(new Block(1760, 0, 40, 1000, Block.Type.SOLID));        // left wall, full height
        world.addBlock(new Block(1960, 480, 40, 720, Block.Type.SOLID));       // right wall
        Block ledgeD = new Block(1960, 440, 400, 40, Block.Type.GRASS);        // x[1960..2360]
        world.addBlock(ledgeD);
        world.addBlock(new Block(2000, 480, 360, 920, Block.Type.SOLID));      // under ledge D

        // 4. The waterfall curtain x[2360..2520], from a pool in the ceiling
        // down into a pool below the ledges. Nothing gets over or under it.
        Water ceilingPool = new Water(2360, 0, 160, 240);
        Water lowerPool = new Water(2360, 560, 160, 240);
        world.addWater(ceilingPool);
        world.addWater(lowerPool);
        world.addWaterfall(waterfallBetween(lowerPool, ceilingPool));
        world.addBlock(new Block(2320, 0, 40, 240, Block.Type.SOLID));         // ceiling pool's walls
        world.addBlock(new Block(2520, 0, 40, 240, Block.Type.SOLID));
        world.addBlock(new Block(2360, 800, 160, 600, Block.Type.SOLID));      // under the lower pool
        Block ledgeE = new Block(2520, 440, 380, 40, Block.Type.GRASS);        // x[2520..2900]
        world.addBlock(ledgeE);
        world.addBlock(new Block(2520, 480, 380, 920, Block.Type.SOLID));      // under ledge E

        // 5. The last lava pool x[2900..3380] y[440..800], too wide to jump.
        world.addWater(Water.lava(2900, 440, 480, 360));
        world.addBlock(new Block(2900, 800, 140, 40, Block.Type.SOLID));      // pool floor x[2900..3040]
        world.addBlock(new Block(3040, 800, 100, 40, Block.Type.CRACKED));     // pool floor x[3040..3140]
        world.addBlock(new Block(3140, 800, 240, 40, Block.Type.SOLID));       // pool floor x[3140..3380]

        // Hidden pearl: in a water pocket under the pool's cracked floor
        // tile. Slam through it as the fireball, switch to the water ball
        // while falling through the air gap, grab the pearl, then burst back up
        // and switch to the fireball before re-entering the lava.
        world.addWater(new Water(3000, 940, 180, 100));                        // pocket x[3000..3180] y[940..1040]
        world.addBlock(new Block(2900, 840, 100, 560, Block.Type.SOLID));      // pocket's left side
        world.addBlock(new Block(3180, 840, 200, 560, Block.Type.SOLID));      // pocket's right side
        world.addBlock(new Block(3000, 1040, 180, 360, Block.Type.SOLID));     // pocket's floor
        world.addPearl(new Pearl(L5_PEARL_X, L5_PEARL_Y));

        // The finish: 100 px above the lava, reached by a surface burst.
        Block finishPlatform = new Block(3380, 340, 220, 40, Block.Type.GRASS); // x[3380..3600]
        world.addBlock(finishPlatform);
        world.addBlock(new Block(3380, 380, 220, 1020, Block.Type.SOLID));     // pool's right wall
        world.addFinish(finishOn(finishPlatform, 50, 140, 110));

        return world;
    }

    public static final double L5_PEARL_X = 3090, L5_PEARL_Y = 1010;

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
