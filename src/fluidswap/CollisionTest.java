package fluidswap;

import java.util.List;

/**
 * Headless tests. No external test framework needed — run with:
 *   java -cp out fluidswap.CollisionTest
 * Exits non-zero if any assertion fails.
 */
public final class CollisionTest {

    private static int passed = 0;
    private static int failed = 0;

    public static void main(String[] args) throws Exception {
        testIntersectsOverlapping();
        testNoCollisionWhenApart();
        testBallRestsOnGround();
        testBallStoppedByWall();
        testBallFallsThroughEmptySpace();
        testCornerPushOut();
        testGradualTurnAround();
        testSpeedByMedium();
        testWaterDetection();
        testTurnAroundTimeIsSpeedIndependent();
        testWaterSwimUpIsSustainedAscent();
        testWaterVerticalReversalIsGradual();
        testWaterExitJumpBurst();
        testVariableJumpHeight();
        testWaterExitEventAtSurface();
        testWaterExitEventOutOfSide();
        testReachingFinishCompletesLevel();
        testFinishNeedsGround();
        testRestartAfterFinish();
        testFinishNotTriggeredWhenAway();
        testHazardKillsAndRespawns();
        testNoDeathOnSafeGround();
        testUrchinKillsAndRespawns();
        testUrchinSparesNearbyPlayer();
        testSpawnPlatformIsSafe();
        testOneWayPlatformLandsFromAbove();
        testOneWayPlatformPassesFromBelow();
        testWaterfallDetection();
        testWaterfallClimbUp();
        testWaterfallSlipIsSlow();
        testFallSpeedIsCapped();
        testNoTunnelingOnLongFrame();
        testWaterfallTakesPriorityOverWater();
        testWalkAcrossAdjacentBlocks();
        testFloorJoinsNeverSnag();
        testWallJoinsNeverCatch();
        testCeilingJoinsNeverSnag();
        testPlatformToBlockJoinNeverSnags();
        testLevelFloorJoinsNeverSnag();
        testLevelWallJoinsNeverCatch();
        testRealLevelValidates();
        testValidatorCatchesBadLayout();
        testDashIsStraightFixedBurst();
        testDashFollowsFacing();
        testOneAirDashUntilLanding();
        testDashCooldown();
        testDashStoppedByWall();
        testDashRefilledByWater();
        testSlamJoltsThenEasesToNormal();
        testSlamBouncesOnceToAThirdJump();
        testSlamNotFromGround();
        testSlamThatFadesDoesNotBounce();
        testOneSlamPerAirtime();
        testSlamBounceWeakerInWater();
        testSlamSmashesCrackedBlock();
        testCrackedBlockHoldsWithoutSlam();
        testSlamOnMixedFloorBounces();
        testSlamJustOverASlabsEdgeStillSmashes();
        testSmashedBlockMendedOnRespawn();
        testEveryLevelValidates();
        testCurrentCarriesSwimmer();
        testGeyserLaunchesHigherThanBurst();
        testWaterFormDrownsInLava();
        testFireFormDrownsInWater();
        testFireFormSwimsInLava();
        testFormToggleWithE();
        testFormSwitchInLiquidIsFatal();
        testRespawnResetsForm();
        testCoyoteJumpJustAfterLedge();
        testNoCoyoteJumpLongAfterLedge();
        testNoDoubleJumpFromCoyote();
        testJumpBufferedBeforeLanding();
        testJumpTooEarlyIsNotBuffered();
        testFormSwitchUnsafeOnlyInOwnLiquid();
        testLevelTimerCountsPlayAndStopsAtFinish();
        testLevelTimerRunsThroughDeathAndResetsOnRestart();
        testBestTimeKeepsTheFastestRun();
        testTimeFormatting();
        testPearlPickedUpOnTouch();
        testPearlDroppedOnDeathAndRestart();
        testPearlStoreKeepsFinds();
        testWorldEvents();
        testLevelFilesLoad();
        testLevelFileErrors();
        testLevelValidationNamesLines();

        System.out.printf("%n%d passed, %d failed%n", passed, failed);
        if (failed > 0) {
            System.exit(1);
        }
    }

    // --- individual cases ------------------------------------------------

    private static void testIntersectsOverlapping() {
        Player p = new Player(100, 100, 20);
        Block b = new Block(110, 90, 50, 50, Block.Type.SOLID); // overlaps the circle
        check("intersects detects overlap", Collision.intersects(p, b));
    }

    private static void testNoCollisionWhenApart() {
        Player p = new Player(100, 100, 20);
        Block b = new Block(300, 300, 50, 50, Block.Type.SOLID);
        check("no collision when far apart", !Collision.intersects(p, b));
        check("resolve reports no hit when apart", !Collision.resolve(p, b).collided);
    }

    private static void testBallRestsOnGround() {
        Player p = new Player(100, 0, 20);
        World w = new World(p);
        w.addBlock(new Block(0, 500, 400, 100, Block.Type.SOLID)); // ground at y=500

        simulate(w, 3.0); // let it fall and settle

        // Bottom of the circle should rest on the ground surface.
        double bottom = p.y() + p.radius();
        check("ball lands and rests on ground (bottom≈500, got " + round(bottom) + ")",
                Math.abs(bottom - 500) < 1.0);
        check("ball is marked onGround", p.onGround());
        check("vertical velocity settled to ~0 (got " + round(p.vy()) + ")",
                Math.abs(p.vy()) < 1.0);
    }

    private static void testBallStoppedByWall() {
        Player p = new Player(100, 100, 20);
        World w = new World(p);
        w.addBlock(new Block(0, 460, 400, 140, Block.Type.SOLID));  // floor to stand on
        w.addBlock(new Block(200, 0, 40, 460, Block.Type.SOLID));   // wall; left face at x=200
        w.input().move(1); // drive right into the wall

        simulate(w, 2.0);

        check("ball stopped by wall (right≈200, got " + round(p.x() + p.radius()) + ")",
                p.x() + p.radius() <= 200.5);
        check("ball did not tunnel through wall", p.x() < 200);
    }

    private static void testBallFallsThroughEmptySpace() {
        Player p = new Player(100, 100, 20);
        World w = new World(p); // no terrain at all
        double startY = p.y();

        simulate(w, 0.5);

        check("ball falls under gravity when nothing to hit", p.y() > startY + 10);
        check("ball is not grounded in empty space", !p.onGround());
    }

    private static void testCornerPushOut() {
        // Circle center diagonally off a block corner, overlapping it.
        Player p = new Player(100, 100, 20);
        Block b = new Block(105, 105, 60, 60, Block.Type.SOLID);
        Collision.Hit hit = Collision.resolve(p, b);
        check("corner overlap is detected", hit.collided);

        // Applying the push should remove the overlap.
        p.moveBy(hit.pushX, hit.pushY);
        check("push resolves the corner overlap", !Collision.intersects(p, b));
    }

    private static void testSpeedByMedium() {
        Player p = new Player(100, 100, 20);
        World w = new World(p);

        p.setInWater(false); p.setOnGround(true);
        check("land speed is slowest", w.activeMoveSpeed() == World.LAND_SPEED);

        p.setOnGround(false);
        check("air speed is medium", w.activeMoveSpeed() == World.AIR_SPEED);

        p.setInWater(true);
        check("water speed is fastest", w.activeMoveSpeed() == World.WATER_SPEED);

        check("ordering land < air < water",
                World.LAND_SPEED < World.AIR_SPEED && World.AIR_SPEED < World.WATER_SPEED);
    }

    private static void testWaterDetection() {
        Player p = new Player(100, 300, 20);
        World w = new World(p);
        w.addWater(new Water(50, 200, 200, 200)); // covers the player
        step(w, 1.0 / 240.0);
        check("player detected in water", p.inWater());

        // Moving in water uses the fast speed and covers more ground than on land.
        Player land = new Player(100, 100, 20);
        World lw = new World(land);
        lw.addBlock(new Block(0, 140, 400, 60, Block.Type.SOLID)); // floor to stand on
        land.setOnGround(true);
        lw.input().move(1);
        for (int i = 0; i < 60; i++) step(lw, 1.0 / 60.0);

        Player swim = new Player(100, 300, 20);
        World sw = new World(swim);
        sw.addWater(new Water(-1000, 0, 4000, 2000)); // big pool, always in water
        sw.input().move(1);
        for (int i = 0; i < 60; i++) step(sw, 1.0 / 60.0);

        double landDist = land.x() - 100;
        double swimDist = swim.x() - 100;
        check("travels farther in water than on land (water=" + round(swimDist)
                + ", land=" + round(landDist) + ")", swimDist > landDist);
    }

    private static void testGradualTurnAround() {
        Player p = new Player(100, 100, 20);
        World w = new World(p);
        w.addBlock(new Block(-2000, 120, 6000, 60, Block.Type.SOLID)); // long floor
        w.input().move(1);
        simulate(w, 1.0);
        check("reaches land top speed moving right (got " + round(p.vx()) + ")",
                Math.abs(p.vx() - World.LAND_SPEED) < 0.01);

        w.input().move(-1);
        step(w, 1.0 / 60.0);
        check("one frame after reversing, still moving right (got " + round(p.vx()) + ")",
                p.vx() > 0);

        simulate(w, 1.0);
        check("eventually reaches top speed moving left (got " + round(p.vx()) + ")",
                Math.abs(p.vx() + World.LAND_SPEED) < 0.01);

        w.input().move(0);
        step(w, 1.0 / 60.0);
        check("releasing input slows rather than stops instantly", p.vx() < 0);
        simulate(w, 1.0);
        check("coasts to a stop with no input", p.vx() == 0);
    }

    private static void testTurnAroundTimeIsSpeedIndependent() {
        // Reversing direction should take about the same (short) time whether
        // you're crawling on land or racing through water — not proportional to
        // speed. We count frames for vx to cross back through zero.
        int landFrames = framesToReverse(false);
        int waterFrames = framesToReverse(true);

        check("fast (water) turnaround isn't much slower than slow (land) one"
                + " (land=" + landFrames + "f, water=" + waterFrames + "f)",
                waterFrames <= landFrames + 2);
        check("turnaround is quick (land reverses within ~0.1s: " + landFrames + "f)",
                landFrames <= 25); // 25 frames @240Hz ≈ 0.1s
    }

    /** Frames for vx to cross back through zero after reversing input at top speed. */
    private static int framesToReverse(boolean inWater) {
        double dt = 1.0 / 240.0;
        Player p = new Player(100, 100, 20);
        World w = new World(p);
        if (inWater) {
            w.addWater(new Water(-5000, 0, 10000, 5000));
        } else {
            w.addBlock(new Block(-5000, 120, 10000, 60, Block.Type.SOLID));
            p.setOnGround(true);
        }
        w.input().move(1);
        for (int i = 0; i < 240; i++) step(w, dt); // reach top speed moving right
        w.input().move(-1);
        int frames = 0;
        while (p.vx() > 0 && frames < 1000) { step(w, dt); frames++; }
        return frames;
    }

    private static void testWaterSwimUpIsSustainedAscent() {
        // Holding up in water eases into a steady ascent (not an impulse that
        // decays): once ramped up, the upward velocity holds at the swim-up
        // speed for as long as it is held.
        double dt = 1.0 / 240.0;
        Player swim = new Player(100, 300, 20);
        World sw = new World(swim);
        sw.addWater(new Water(-1000, 0, 4000, 4000)); // deep, fully submerged
        sw.input().holdUp(true);

        double startY = swim.y();
        for (int i = 0; i < 60; i++) step(sw, dt);      // let the ascent ramp in
        double v1 = swim.vy();      // upward is negative
        for (int i = 0; i < 60; i++) step(sw, dt);
        double vLater = swim.vy();

        check("swimming up ascends (upward velocity, got " + round(v1) + ")", v1 < 0);
        check("ascent settles at the steady swim-up speed (got " + round(-v1) + ")",
                Math.abs(-v1 - World.WATER_SWIM_UP_SPEED) < 0.01);
        check("ascent is sustained, not a decaying burst (earlier=" + round(v1)
                + ", later=" + round(vLater) + ")", Math.abs(vLater - v1) < 0.01);
        check("ascent actually carries the swimmer up", swim.y() < startY - 50);

        // A land jump is still a single impulse at ~JUMP_SPEED.
        Player land = new Player(100, 100, 20);
        World lw = new World(land);
        land.setOnGround(true);
        lw.input().pressJump();
        step(lw, dt);
        double landJumpSpeed = -land.vy();
        check("land jump unchanged (~JUMP_SPEED, got " + round(landJumpSpeed) + ")",
                Math.abs(landJumpSpeed - World.JUMP_SPEED) < 10);
    }

    private static void testWaterVerticalReversalIsGradual() {
        // Switching from ascending to diving in water is a gradual turn, not an
        // instant snap, and reversing from a higher speed takes longer.
        int fast = framesToReverseVertical(120); // ramp to full ascent first
        int slow = framesToReverseVertical(2);    // reverse from a low speed

        check("vertical reversal in water is not instant (took " + fast + "f)", fast > 1);
        check("reversing a faster ascent takes longer (fast=" + fast + "f, slow=" + slow + "f)",
                fast > slow);
    }

    /** Ascend for {@code upFrames}, then dive; count frames for vy to cross zero. */
    private static int framesToReverseVertical(int upFrames) {
        double dt = 1.0 / 240.0;
        Player p = new Player(100, 4000, 20);
        World w = new World(p);
        w.addWater(new Water(-5000, 0, 10000, 8000)); // very deep, always submerged
        w.input().holdUp(true);
        for (int i = 0; i < upFrames; i++) step(w, dt);
        w.input().holdUp(false);
        w.input().holdDown(true);
        int frames = 0;
        while (p.vy() < 0 && frames < 2000) { step(w, dt); frames++; }
        return frames;
    }

    private static void testWaterExitJumpBurst() {
        // Holding jump while breaking the surface launches out with a strong
        // burst — much faster than the steady swim-up or a standing land jump.
        double dt = 1.0 / 240.0;
        Player p = new Player(100, 230, 20);
        World w = new World(p);
        w.addWater(new Water(-1000, 200, 4000, 2000)); // surface at y=200, player just below
        double peakUp = 0;        // most-negative (fastest upward) vel.y seen
        boolean leftWater = false;
        for (int i = 0; i < 240; i++) {
            w.input().holdUp(true);
            w.input().pressJump(); // jump held
            step(w, dt);
            peakUp = Math.min(peakUp, p.vy());
            if (!p.inWater()) leftWater = true;
        }
        check("player breaks the surface", leftWater);
        check("exit jump bursts faster than a land jump (peak up=" + round(-peakUp) + ")",
                -peakUp > World.JUMP_SPEED);
        check("exit burst is the strong WATER_EXIT_JUMP_SPEED (got " + round(-peakUp) + ")",
                Math.abs(-peakUp - World.WATER_EXIT_JUMP_SPEED) < 15);
    }

    /** Peak rise (px) of a standing jump whose key is let go after {@code releaseAfter} s (never if < 0). */
    private static double jumpRise(double releaseAfter) {
        double dt = 1.0 / 240.0;
        Player p = new Player(100, 280, 20);
        World w = new World(p);
        w.addBlock(new Block(0, 300, 400, 60, Block.Type.SOLID));
        simulate(w, 0.1); // settle on the floor
        double startY = p.y(), top = startY;
        w.input().pressJump();
        for (double t = 0; t < 1.0; t += dt) {
            if (releaseAfter >= 0 && t >= releaseAfter) w.input().releaseJump();
            step(w, dt);
            top = Math.min(top, p.y());
        }
        return startY - top;
    }

    private static void testVariableJumpHeight() {
        // Holding jump gives the full jump; letting go early cuts it short.
        double held = jumpRise(-1);
        double tap = jumpRise(0);
        double half = jumpRise(0.12);
        double late = jumpRise(0.6); // after the peak: no effect
        double full = World.JUMP_SPEED * World.JUMP_SPEED / (2 * World.GRAVITY);
        check("a held jump rises the full height (" + round(held) + " px)", Math.abs(held - full) < 6);
        check("a tap is a short hop (" + round(tap) + " px)", tap > 30 && tap < 60);
        check("letting go mid-rise lands in between (" + round(half) + " px)", half > tap + 10 && half < held - 10);
        check("letting go after the peak changes nothing (" + round(late) + " px)", Math.abs(late - held) < 0.5);

        // A press after a release counts as held again.
        double dt = 1.0 / 240.0;
        Player p = new Player(100, 280, 20);
        World w = new World(p);
        w.addBlock(new Block(0, 300, 400, 60, Block.Type.SOLID));
        w.input().releaseJump();
        simulate(w, 0.1);
        double startY = p.y(), top = startY;
        w.input().pressJump();
        for (int i = 0; i < 240; i++) { step(w, dt); top = Math.min(top, p.y()); }
        check("a new press after a release jumps full height (" + round(startY - top) + " px)",
                Math.abs((startY - top) - full) < 6);

        // Only ground jumps are cut: the water-exit burst ignores a release.
        Player q = new Player(100, 230, 20);
        World ww = new World(q);
        ww.addWater(new Water(-1000, 200, 4000, 2000));
        double peak = 0;
        boolean out = false;
        for (int i = 0; i < 240; i++) {
            ww.input().holdUp(!out);
            if (out) ww.input().releaseJump();
            step(ww, dt);
            if (!q.inWater()) out = true;
            peak = Math.min(peak, q.vy());
        }
        check("letting go after a surface burst keeps its full speed (" + round(-peak) + ")",
                Math.abs(-peak - World.WATER_EXIT_JUMP_SPEED) < 15);
    }

    private static void testWaterExitEventAtSurface() {
        // Leaving water records one exit event, placed on the surface line,
        // so the view can play a splash there.
        double dt = 1.0 / 240.0;
        Player p = new Player(100, 230, 20);
        World w = new World(p);
        w.addWater(new Water(-1000, 200, 4000, 2000)); // surface at y=200
        check("no water exit before leaving", count(w, WorldEvent.WaterExited.class) == 0);
        for (int i = 0; i < 240 && count(w, WorldEvent.WaterExited.class) == 0; i++) {
            w.input().holdUp(true);
            step(w, dt);
        }
        check("leaving the water records one exit (got " + count(w, WorldEvent.WaterExited.class) + ")", count(w, WorldEvent.WaterExited.class) == 1);
        check("exit splash sits on the surface (y=" + round(last(w, WorldEvent.WaterExited.class).y()) + ")",
                Math.abs(last(w, WorldEvent.WaterExited.class).y() - 200) < 0.5);
        check("exit records upward velocity (vy=" + round(last(w, WorldEvent.WaterExited.class).vy()) + ")", last(w, WorldEvent.WaterExited.class).vy() < 0);
        check("surface exit normal points up", last(w, WorldEvent.WaterExited.class).nx() == 0 && last(w, WorldEvent.WaterExited.class).ny() == -1);
    }

    private static void testWaterExitEventOutOfSide() {
        // Swimming out the right wall (even while also rising) splashes on that
        // wall, not up on the surface.
        double dt = 1.0 / 240.0;
        Player p = new Player(360, 300, 20);
        World w = new World(p);
        w.addWater(new Water(0, 200, 400, 400)); // right wall at x=400, surface y=200
        for (int i = 0; i < 240 && count(w, WorldEvent.WaterExited.class) == 0; i++) {
            w.input().move(1);
            w.input().holdUp(true);
            step(w, dt);
        }
        check("swimming out the side records an exit", count(w, WorldEvent.WaterExited.class) == 1);
        check("side exit normal points right (n=" + last(w, WorldEvent.WaterExited.class).nx() + "," + last(w, WorldEvent.WaterExited.class).ny() + ")",
                last(w, WorldEvent.WaterExited.class).nx() == 1 && last(w, WorldEvent.WaterExited.class).ny() == 0);
        check("side splash sits on the wall (x=" + round(last(w, WorldEvent.WaterExited.class).x()) + ")",
                Math.abs(last(w, WorldEvent.WaterExited.class).x() - 400) < 0.5);
        check("side splash is below the surface (y=" + round(last(w, WorldEvent.WaterExited.class).y()) + ")",
                last(w, WorldEvent.WaterExited.class).y() > 200 && last(w, WorldEvent.WaterExited.class).y() < 600);
    }

    private static void testRestartAfterFinish() {
        Player p = new Player(100, 100, 20);
        World w = new World(p);
        w.addBlock(new Block(0, 300, 400, 60, Block.Type.GRASS));
        w.addFinish(new Finish(0, 240, 400, 120));
        simulate(w, 2.0);
        check("level finished before restart", w.isFinished());

        w.restart();
        check("restart clears completion", !w.isFinished() && w.finishElapsed() == 0);
        check("restart returns player to spawn (got " + round(p.x()) + "," + round(p.y()) + ")",
                p.x() == 100 && p.y() == 100);
        check("restart clears velocity", p.vx() == 0 && p.vy() == 0);

        simulate(w, 2.0);
        check("level can be completed again after restart", w.isFinished());
    }

    private static void testReachingFinishCompletesLevel() {
        double dt = 1.0 / 240.0;
        Player p = new Player(100, 100, 20);
        World w = new World(p);
        w.addBlock(new Block(0, 300, 400, 60, Block.Type.GRASS)); // finish platform
        w.addFinish(new Finish(0, 240, 400, 120));                // over its standing band
        check("level not finished before landing", !w.isFinished());

        simulate(w, 2.0); // fall and land on the finish platform
        check("landing on the finish completes the level", w.isFinished());

        // Latches and locks the player: driving input does nothing afterward.
        double lockedX = p.x();
        w.input().move(1);
        w.input().pressJump();
        for (int i = 0; i < 240; i++) step(w, dt);
        check("completion latches (stays finished)", w.isFinished());
        check("player is locked after finishing (no horizontal travel, x="
                + round(p.x()) + ")", Math.abs(p.x() - lockedX) < 0.5);
        check("finish timer advances for the end sequence (" + round(w.finishElapsed()) + "s)",
                w.finishElapsed() > 0.9);
    }

    private static void testFinishNeedsGround() {
        // Overlapping the finish mid-air (not grounded) must NOT complete it.
        double dt = 1.0 / 240.0;
        Player p = new Player(100, 100, 20);
        World w = new World(p);
        w.addFinish(new Finish(0, 0, 400, 400)); // player is inside it but falling
        for (int i = 0; i < 10; i++) step(w, dt);
        check("finish does not trigger while airborne in the region",
                !w.isFinished() && !p.onGround());
    }

    private static void testFinishNotTriggeredWhenAway() {
        Player p = new Player(100, 100, 20);
        World w = new World(p);
        w.addBlock(new Block(0, 140, 400, 60, Block.Type.SOLID)); // floor
        w.addFinish(new Finish(3000, 3000, 100, 100));            // far away
        p.setOnGround(true);
        for (int i = 0; i < 120; i++) step(w, 1.0 / 240.0);
        check("goal not triggered when the player is nowhere near it", !w.isFinished());
    }

    private static void testUrchinKillsAndRespawns() {
        double dt = 1.0 / 240.0;
        Player p = new Player(500, 100, 20);
        World w = new World(p);
        Block ground = new Block(300, 180, 600, 60, Block.Type.SOLID);
        w.addBlock(ground);
        w.addUrchin(Urchin.restingOn(ground, 620, 18, 14));
        for (int i = 0; i < 120; i++) step(w, dt); // settle on the ground
        check("alive before touching the urchin", !w.isDead());

        w.input().move(1);
        for (int i = 0; i < 480 && !w.isDead(); i++) step(w, dt); // walk into it
        check("walking into the urchin kills", w.isDead() && w.deathCause() == World.DeathCause.URCHIN);

        w.input().move(0);
        for (int i = 0; i < (int) (World.DEATH_DURATION / dt) - 5; i++) step(w, dt);
        check("still dead during the death sequence", w.isDead());
        for (int i = 0; i < 10; i++) step(w, dt);
        check("then respawns by itself at the spawn", !w.isDead() && p.x() == w.spawnX());
    }

    private static void testUrchinSparesNearbyPlayer() {
        Player p = new Player(500, 100, 20);
        Urchin u = new Urchin(500 + 20 + 18 + 14 + 1, 100, 18, 14); // just past spine tips
        check("player beyond the spines is safe", !u.touches(p));
        Urchin close = new Urchin(500 + 20 + 18, 100, 18, 14);       // touching the shell
        check("player touching the shell is hit", close.touches(p));
    }

    private static void testHazardKillsAndRespawns() {
        double dt = 1.0 / 240.0;
        Player p = new Player(500, 100, 20);   // spawn point captured here
        World w = new World(p);
        w.addBlock(new Block(400, 180, 200, 60, Block.Type.SOLID)); // ground under spawn
        w.addHazard(new Hazard(0, 1000, 2000, 200));                // deadly depths, far below

        for (int i = 0; i < 180; i++) step(w, dt); // settle on the spawn ground
        double restY = p.y();
        check("not dead during normal play", !w.isDead());

        // Fall into the hazard.
        p.setX(800);
        p.setY(1100);
        step(w, dt);
        check("entering a hazard kills the player", w.isDead());

        // Input is ignored while dead (can't crawl out).
        w.input().move(1);
        w.input().pressJump();
        for (int i = 0; i < (int) (World.DEATH_DURATION * 240) - 5; i++) step(w, dt);
        check("still dead during the death sequence", w.isDead());

        // After the sequence, respawn at the spawn point.
        for (int i = 0; i < 20; i++) step(w, dt);
        check("respawns (death cleared)", !w.isDead());
        check("respawns at the spawn x (got " + round(p.x()) + ")", Math.abs(p.x() - 500) < 1.0);

        // And lands safely back on the spawn ground.
        for (int i = 0; i < 240; i++) step(w, dt);
        check("respawn settles on safe ground (y≈" + round(restY) + ", got " + round(p.y()) + ")",
                p.onGround() && Math.abs(p.y() - restY) < 2.0 && !w.isDead());
    }

    private static void testNoDeathOnSafeGround() {
        Player p = new Player(100, 100, 20);
        World w = new World(p);
        w.addBlock(new Block(0, 140, 400, 60, Block.Type.SOLID));
        w.addHazard(new Hazard(2000, 2000, 100, 100)); // far away
        p.setOnGround(true);
        for (int i = 0; i < 240; i++) step(w, 1.0 / 240.0);
        check("no death when standing safely away from hazards", !w.isDead());
    }

    private static void testSpawnPlatformIsSafe() {
        // In the real level the player should settle on the spawn square's
        // one-way floor and not fall into the pit; goal/pit/platforms exist.
        World w = Level.build(0);
        Player p = w.player;
        for (int i = 0; i < 240 * 3; i++) step(w, 1.0 / 240.0);
        check("spawn settles on the one-way floor (grounded)", p.onGround());
        check("player does not die on the spawn platform", !w.isDead());
        check("spawn floats in water", p.inWater());
        check("level has a finish, a pit hazard and a one-way platform",
                !w.finishes().isEmpty() && !w.hazards().isEmpty() && !w.platforms().isEmpty());
    }

    private static void testOneWayPlatformLandsFromAbove() {
        double dt = 1.0 / 240.0;
        Player p = new Player(100, 100, 20); // starts above the line
        World w = new World(p);
        w.addPlatform(new Platform(50, 300, 200)); // line at y=300, x[50..250]
        simulate(w, 2.0); // fall onto it
        check("a descending player lands on the one-way line (bottom≈300, got "
                + round(p.y() + p.radius()) + ")", Math.abs((p.y() + p.radius()) - 300) < 1.0);
        check("resting on the one-way line marks onGround", p.onGround());
        check("did not tunnel through the one-way line", p.y() + p.radius() <= 300.5);
    }

    private static void testOneWayPlatformPassesFromBelow() {
        double dt = 1.0 / 240.0;
        Player p = new Player(100, 360, 20); // starts below the line
        World w = new World(p);
        w.addPlatform(new Platform(50, 300, 200)); // line at y=300
        p.setVy(-600); // launched upward
        boolean roseAbove = false;
        for (int i = 0; i < 60; i++) {
            step(w, dt);
            if (p.y() + p.radius() < 300) { roseAbove = true; break; }
        }
        check("a rising player passes up through the one-way line", roseAbove);
    }

    private static void testWaterfallDetection() {
        Player p = new Player(100, 300, 20);
        World w = new World(p);
        w.addWaterfall(new Waterfall(60, 100, 80, 400)); // covers the player
        step(w, 1.0 / 240.0);
        check("player detected on waterfall", p.onWaterfall());
        // A waterfall only governs vertical climbing; horizontal speed is the
        // normal medium (airborne here, since not grounded or in water).
        check("waterfall leaves horizontal speed unaffected (got "
                + round(w.activeMoveSpeed()) + ")",
                w.activeMoveSpeed() == World.AIR_SPEED);
    }

    private static void testWaterfallClimbUp() {
        Player p = new Player(100, 400, 20);
        World w = new World(p);
        w.addWaterfall(new Waterfall(60, 0, 80, 800)); // tall column around the player
        w.input().holdUp(true);                               // hold "up" to climb

        double startY = p.y();
        simulate(w, 1.0);

        // Climbing beats gravity: the player ends up clearly higher than it began.
        check("holding up climbs the waterfall (rose from " + round(startY)
                + " to " + round(p.y()) + ")", p.y() < startY - 50);
        check("still on the waterfall while climbing", p.onWaterfall());
    }

    private static void testWaterfallSlipIsSlow() {
        // On a waterfall with no input, the player slips down far slower than a
        // real gravity free-fall would carry them over the same time.
        Player p = new Player(100, 100, 20);
        World w = new World(p);
        w.addWaterfall(new Waterfall(60, 0, 80, 4000));
        double startY = p.y();
        simulate(w, 1.0);
        double slipDist = p.y() - startY;

        Player fall = new Player(100, 100, 20);
        World fw = new World(fall); // empty: pure gravity free-fall
        double fallStart = fall.y();
        simulate(fw, 1.0);
        double fallDist = fall.y() - fallStart;

        check("clinging slip is downward but gentle (slip=" + round(slipDist) + ")",
                slipDist > 0 && slipDist < 120);
        check("clinging is far slower than free-fall (slip=" + round(slipDist)
                + ", freefall=" + round(fallDist) + ")", slipDist < fallDist / 2);
    }

    private static void testFallSpeedIsCapped() {
        Player p = new Player(100, 0, 20);
        World w = new World(p); // empty: free-fall
        simulate(w, 3.0);
        check("free-fall is capped at MAX_FALL_SPEED (got " + round(p.vy()) + ")",
                p.vy() <= World.MAX_FALL_SPEED + 1e-9);
    }

    private static void testNoTunnelingOnLongFrame() {
        // One 0.25 s frame at terminal velocity moves 300 px — far more than
        // the 40 px block — yet substepping must still land the player on it.
        Player p = new Player(100, 0, 20);
        World w = new World(p);
        w.addBlock(new Block(0, 200, 400, 40, Block.Type.GRASS));
        p.setVy(World.MAX_FALL_SPEED);
        step(w, 0.25);
        check("long frame does not tunnel through a thin block (bottom="
                + round(p.bottom()) + ")", Math.abs(p.bottom() - 200) < 1.0);
        check("landed on the block after a long frame", p.onGround());
    }

    private static void testWaterfallTakesPriorityOverWater() {
        Player p = new Player(100, 300, 20);
        World w = new World(p);
        w.addWater(new Water(0, 0, 400, 800));
        w.addWaterfall(new Waterfall(60, 0, 80, 800)); // poured into the pool
        w.input().holdUp(true);
        step(w, 1.0 / 240.0);
        check("waterfall beats water when both overlap", p.medium() == Player.Medium.WATERFALL);
        check("…so the climb speed applies, not swimming (vy=" + round(p.vy()) + ")",
                p.vy() == -World.CLIMB_SPEED);
    }

    private static void testWalkAcrossAdjacentBlocks() {
        // Two floor blocks meeting at a seam: walking across must not snag.
        Player p = new Player(150, 120, 20);
        World w = new World(p);
        w.addBlock(new Block(0, 140, 200, 60, Block.Type.GRASS));
        w.addBlock(new Block(200, 140, 200, 60, Block.Type.GRASS));
        p.setOnGround(true);
        w.input().move(1);
        simulate(w, 1.0);
        check("walked across the block seam (x=" + round(p.x()) + ")", p.x() > 250);
        check("stayed grounded across the seam", p.onGround());
    }

    // --- where blocks meet -------------------------------------------------
    //
    // Which block is listed first must not matter, and nor must where in its
    // stride the player reaches the join, so these try both orders and many
    // starting points. (Before contacts were resolved largest first, walking
    // left over a join stopped dead about one time in five.)

    private static final double TICK = 1 / 60.0;
    private static final int STARTS = 120;

    /** A world of two solid blocks, added in either order. */
    private static World twoBlocks(Player p, Block a, Block b, boolean aFirst) {
        World w = new World(p);
        w.addBlock(aFirst ? a : b);
        w.addBlock(aFirst ? b : a);
        return w;
    }

    private static Block solid(double x, double y, double w, double h) {
        return new Block(x, y, w, h, Block.Type.SOLID);
    }

    private static void testFloorJoinsNeverSnag() {
        for (int dir : new int[] {-1, 1}) {
            int snags = 0, airborne = 0;
            for (int i = 0; i < 2 * STARTS; i++) {
                Player p = new Player(500 - dir * (120 + i * 0.237), 480, 20);
                World w = twoBlocks(p, solid(0, 500, 500, 40), solid(500, 500, 500, 40), i % 2 == 0);
                w.input().move(dir);
                for (int k = 0; k < 40; k++) step(w, TICK); // up to full speed
                for (int k = 0; k < 90; k++) {
                    step(w, TICK);
                    if (Math.abs(p.vx()) < World.LAND_SPEED) snags++;
                    if (!p.onGround()) airborne++;
                }
            }
            check("walking " + (dir < 0 ? "left" : "right") + " over a join keeps full speed and stays grounded ("
                    + snags + " snags)", snags == 0 && airborne == 0);
        }
    }

    /** Two blocks stacked into a wall: the join is neither a ledge to land on nor a lip to stop at. */
    private static void testWallJoinsNeverCatch() {
        int landings = 0, stops = 0, stuck = 0;
        for (int i = 0; i < 2 * STARTS; i++) {
            for (int dir : new int[] {-1, 1}) {
                Block upper = solid(500, 0, 40, 400), lower = solid(500, 400, 40, 600);
                double x = dir > 0 ? 480 : 560; // against the wall, pushing into it
                World fall = twoBlocks(new Player(x, 100 + i * 0.237, 20), upper, lower, i % 2 == 0);
                fall.input().move(dir);
                double vy = 0;
                for (int k = 0; k < 40; k++) {
                    step(fall, TICK);
                    if (fall.player.onGround()) landings++;
                    if (fall.player.vy() < vy) stops++;
                    vy = fall.player.vy();
                }
                World swim = twoBlocks(new Player(x, 700 + i * 0.237, 20), upper, lower, i % 2 == 0);
                swim.addWater(new Water(300, 0, 500, 1000));
                swim.input().move(dir);
                swim.input().holdUp(true);
                for (int k = 0; k < 90; k++) step(swim, TICK);
                if (swim.player.y() > 250) stuck++;
            }
        }
        check("falling down a wall while pushing into it never lands on a join (" + landings + ")", landings == 0);
        check("... or slows at one (" + stops + ")", stops == 0);
        check("swimming up a wall while pushing into it never sticks at a join (" + stuck + ")", stuck == 0);
    }

    private static void testCeilingJoinsNeverSnag() {
        int snags = 0;
        for (int i = 0; i < 2 * STARTS; i++) {
            for (int dir : new int[] {-1, 1}) {
                Player p = new Player(500 - dir * (90 + i * 0.237), 561, 20);
                World w = twoBlocks(p, solid(0, 500, 500, 40), solid(500, 500, 500, 40), i % 2 == 0);
                w.input().move(dir);
                for (int k = 0; k < 60; k++) {
                    p.setVy(-300); // pressed up against it
                    step(w, TICK);
                    if (k > 20 && p.vx() == 0) snags++;
                }
            }
        }
        check("sliding along a ceiling never snags at a join (" + snags + ")", snags == 0);
    }

    private static void testPlatformToBlockJoinNeverSnags() {
        int snags = 0;
        for (int i = 0; i < STARTS; i++) {
            Player p = new Player(380 + i * 0.237, 480, 20);
            World w = new World(p);
            w.addPlatform(new Platform(0, 500, 500));
            w.addBlock(solid(500, 500, 500, 40));
            w.input().move(1);
            for (int k = 0; k < 120; k++) {
                step(w, TICK);
                if (k > 20 && p.vx() == 0) snags++;
            }
        }
        check("walking off a one-way platform onto a level block never snags (" + snags + ")", snags == 0);
    }

    /**
     * Every place in the real levels where two blocks' tops meet, walked over
     * both ways (levels 3 and 5 have the ones that used to snag).
     */
    private static void testLevelFloorJoinsNeverSnag() {
        for (int n = 0; n < Level.COUNT; n++) {
            int joins = 0, walks = 0;
            java.util.Set<String> snagged = new java.util.TreeSet<>();
            List<Block> blocks = Level.build(n).blocks();
            for (Block a : blocks) {
                for (Block b : blocks) {
                    if (a.right() != b.left() || a.top() != b.top()) continue;
                    joins++;
                    for (int i = 0; i < 60; i++) {
                        for (int dir : new int[] {-1, 1}) {
                            Boolean ok = walkOver(n, a.right(), a.top(), dir, 45 + i * 0.237);
                            if (ok == null) continue; // something else is in the way there
                            walks++;
                            if (!ok) snagged.add("x=" + (int) a.right() + (dir < 0 ? " leftward" : " rightward"));
                        }
                    }
                }
            }
            if (joins > 0) {
                check("level " + (n + 1) + ": no snags at its " + joins + " floor joins (" + walks + " walks) " + snagged,
                        walks > 0 && snagged.isEmpty());
            }
        }
    }

    /** Walk over a join in level {@code n}: true if never stopped, or null if the way there isn't clear floor. */
    private static Boolean walkOver(int n, double joinX, double top, int dir, double runUp) {
        World w = Level.build(n);
        Player p = w.player;
        p.setX(joinX - dir * runUp);
        p.setY(top - p.radius());
        for (Block b : w.blocks()) {
            if (b.overlaps(Math.min(p.left(), joinX - 30), p.top(), Math.max(p.right(), joinX + 30), p.bottom())) return null;
        }
        w.input().move(dir);
        for (int k = 0; k < 90 && (p.x() - joinX) * dir < 25; k++) {
            step(w, TICK);
            if (w.isDead() || k > 2 && !p.onGround()) return null;
            if (k > 8 && p.vx() == 0) return false;
        }
        return true;
    }

    /** Two walls in the real levels where holding toward them used to stop you at a join. */
    private static void testLevelWallJoinsNeverCatch() {
        World l4 = Level.build(3);
        l4.player.setX(3420);
        l4.player.setY(1125);
        boolean lava = l4.waters().stream().anyMatch(q -> q.kind == Water.Kind.LAVA && Collision.intersects(l4.player, q));
        if (lava) l4.player.setForm(Player.Form.FIRE);
        l4.input().move(-1);
        l4.input().holdUp(true);
        for (int i = 0; i < 30; i++) step(l4, TICK);
        check("level 4: swimming up the wall at x=3400 gets past its join (y=" + round(l4.player.y()) + ")",
                l4.player.y() < 1050);

        World l7 = Level.build(6);
        l7.player.setX(4640);
        l7.player.setY(640);
        l7.player.setVy(-800); // thrown up by the last geyser
        l7.input().move(1);
        l7.input().holdUp(true);
        for (int i = 0; i < 6; i++) step(l7, TICK);
        check("level 7: the last geyser's throw isn't lost against its wall's join (vy=" + round(l7.player.vy()) + ")",
                l7.player.vy() < -500);
    }

    private static void testRealLevelValidates() {
        java.util.List<String> problems = LevelValidator.validate(Level.build(0));
        check("real level passes terrain validation " + problems, problems.isEmpty());
    }

    private static void testValidatorCatchesBadLayout() {
        Player p = new Player(100, 100, 20);
        World w = new World(p);
        w.addBlock(new Block(80, 80, 60, 60, Block.Type.SOLID));   // spawn inside
        w.addBlock(new Block(120, 120, 60, 60, Block.Type.SOLID)); // overlaps the first
        w.addFinish(new Finish(1000, 0, 100, 100));                // nothing to stand on
        w.addWaterfall(new Waterfall(500, 0, 40, 300));            // no pools at all
        String all = String.join(" | ", LevelValidator.validate(w));
        check("validator flags spawn inside a block", all.contains("spawn is inside a block"));
        check("validator flags overlapping blocks", all.contains("blocks overlap"));
        check("validator flags a floating finish", all.contains("no block top to stand on"));
        check("validator flags a waterfall outside pools",
                all.contains("does not start inside a pool") && all.contains("does not end inside a pool"));
    }

    // --- dash -------------------------------------------------------------

    /** A player hanging in empty air (no terrain), facing right. */
    private static World airWorld(Player p) {
        return new World(p);
    }

    private static void testDashIsStraightFixedBurst() {
        Player p = new Player(100, 100, 20);
        World w = airWorld(p);
        w.input().pressDash();
        double dt = 1.0 / 240.0;
        step(w, dt);
        check("dash starts on request", p.dashing());
        double y0 = p.y();
        double x0 = p.x() - World.DASH_SPEED * dt;
        while (p.dashing()) step(w, dt);
        double dist = p.x() - x0;
        double expected = World.DASH_SPEED * World.DASH_DURATION;
        check("dash covers ~DASH_SPEED*DASH_DURATION (" + round(expected) + ", got " + round(dist) + ")",
                Math.abs(dist - expected) < World.DASH_SPEED * dt * 1.5);
        check("dash ignores gravity: no drop mid-air (dy=" + round(p.y() - y0) + ")",
                Math.abs(p.y() - y0) < 0.01);
        check("after the dash speed drops back to the medium cap (vx=" + round(p.vx()) + ")",
                Math.abs(p.vx()) <= World.AIR_SPEED + 1e-9);
    }

    private static void testDashFollowsFacing() {
        Player p = new Player(500, 100, 20);
        World w = airWorld(p);
        w.input().move(-1);
        step(w, 1.0 / 240.0);   // face left
        w.input().move(0);
        double x0 = p.x();
        w.input().pressDash();
        simulate(w, World.DASH_DURATION);
        check("dash goes the way the player last faced (left)", p.x() < x0 - 100);
        check("facing is recorded as -1", p.facing() == -1);
    }

    private static void testOneAirDashUntilLanding() {
        Player p = new Player(100, 100, 20);
        World w = airWorld(p);
        w.addBlock(new Block(0, 1000, 2000, 100, Block.Type.SOLID)); // far-below floor
        w.input().pressDash();
        simulate(w, World.DASH_DURATION + World.DASH_COOLDOWN + 0.05);
        check("first air dash spends the dash", !p.dashReady() && !p.dashing());
        int before = count(w, WorldEvent.Dashed.class);
        w.input().pressDash();
        step(w, 1.0 / 240.0);
        check("no second dash before landing", count(w, WorldEvent.Dashed.class) == before && !p.dashing());
        simulate(w, 2.0); // fall to the floor
        check("landing refills the dash", p.onGround() && p.dashReady());
        w.input().pressDash();
        step(w, 1.0 / 240.0);
        check("can dash again after landing", count(w, WorldEvent.Dashed.class) == before + 1);
    }

    private static void testDashCooldown() {
        Player p = new Player(100, 480, 20);
        World w = new World(p);
        w.addBlock(new Block(0, 500, 3000, 100, Block.Type.SOLID));
        simulate(w, 0.2); // settle on the ground
        w.input().pressDash();
        simulate(w, World.DASH_DURATION + 0.05); // dash ends, cooldown running
        int before = count(w, WorldEvent.Dashed.class);
        w.input().pressDash();
        step(w, 1.0 / 240.0);
        check("no dash during the cooldown", count(w, WorldEvent.Dashed.class) == before);
        simulate(w, World.DASH_COOLDOWN);
        w.input().pressDash();
        step(w, 1.0 / 240.0);
        check("dash available again once the cooldown passes", count(w, WorldEvent.Dashed.class) == before + 1);
    }

    private static void testDashStoppedByWall() {
        Player p = new Player(100, 100, 20);
        World w = new World(p);
        w.addBlock(new Block(160, 0, 40, 400, Block.Type.SOLID)); // wall face at x=160
        w.input().pressDash();
        simulate(w, 0.05);
        check("dash does not tunnel through a wall (right=" + round(p.right()) + ")",
                p.right() <= 160.5);
        check("hitting a wall ends the dash", !p.dashing());
    }

    private static void testDashRefilledByWater() {
        Player p = new Player(100, 100, 20);
        World w = new World(p);
        w.addWater(new Water(200, 0, 400, 400)); // dash right into a pool
        w.input().pressDash();
        simulate(w, World.DASH_DURATION + 0.02);
        check("dashing into water refills the dash", p.inWater() && p.dashReady());
    }

    // --- slam -------------------------------------------------------------

    private static void testSlamJoltsThenEasesToNormal() {
        Player p = new Player(100, 100, 20);
        World w = airWorld(p);
        p.setVy(-500); // rising: the slam cancels it
        w.input().pressSlam();
        double dt = 1.0 / 240.0;
        step(w, dt);
        double v0 = p.vy() + p.slamBoost();
        check("slam starts on request", p.slamming() && count(w, WorldEvent.SlamStarted.class) == 1);
        check("slam jolts straight down at ~SLAM_SPEED (v=" + round(v0) + ")",
                v0 >= World.SLAM_SPEED * 0.95);
        double prevBoost = p.slamBoost();
        step(w, dt);
        check("the extra speed decays exponentially",
                Math.abs(p.slamBoost() - prevBoost * Math.exp(-dt / World.SLAM_DECAY_TIME)) < 1e-6);
        while (p.slamming()) step(w, dt);
        check("slam ends; fall is back to normal gravity (vy=" + round(p.vy()) + ")",
                p.vy() <= World.MAX_FALL_SPEED && p.slamBoost() == 0);
    }

    /** Highest point (min y) reached after the first slam bounce, in a world with a floor. */
    private static double bounceRise(World w, Player p) {
        double dt = 1.0 / 240.0;
        for (int i = 0; i < 2000 && count(w, WorldEvent.SlamBounced.class) == 0; i++) step(w, dt);
        double y0 = p.y(), top = y0;
        for (int i = 0; i < 480; i++) {
            step(w, dt);
            top = Math.min(top, p.y());
        }
        return y0 - top;
    }

    private static void testSlamBouncesOnceToAThirdJump() {
        Player p = new Player(100, 300, 20);
        World w = new World(p);
        w.addBlock(new Block(0, 500, 3000, 100, Block.Type.SOLID));
        w.input().pressSlam();
        double rise = bounceRise(w, p);
        double jumpHeight = World.JUMP_SPEED * World.JUMP_SPEED / (2 * World.GRAVITY);
        check("slam into the ground bounces (1 bounce)", count(w, WorldEvent.SlamBounced.class) == 1);
        check("bounce rises ~1/3 of a jump (" + round(jumpHeight / 3) + ", got " + round(rise) + ")",
                Math.abs(rise - jumpHeight / 3) < 4);
        simulate(w, 1.0);
        check("only one bounce: then it lands and stays", count(w, WorldEvent.SlamBounced.class) == 1 && p.onGround());
    }

    private static void testSlamNotFromGround() {
        Player p = new Player(100, 480, 20);
        World w = new World(p);
        w.addBlock(new Block(0, 500, 3000, 100, Block.Type.SOLID));
        simulate(w, 0.2);
        w.input().pressSlam();
        step(w, 1.0 / 240.0);
        check("no slam while standing on the ground", !p.slamming() && count(w, WorldEvent.SlamStarted.class) == 0);
    }

    private static void testSlamThatFadesDoesNotBounce() {
        Player p = new Player(100, 100, 20);
        World w = new World(p);
        w.addBlock(new Block(0, 4000, 3000, 100, Block.Type.SOLID)); // a long way down
        w.input().pressSlam();
        simulate(w, 4.0);
        check("a slam that has worn off by landing doesn't bounce",
                count(w, WorldEvent.SlamStarted.class) == 1 && count(w, WorldEvent.SlamBounced.class) == 0 && p.onGround());
    }

    private static void testOneSlamPerAirtime() {
        Player p = new Player(100, 100, 20);
        World w = new World(p);
        w.addBlock(new Block(0, 4000, 3000, 100, Block.Type.SOLID));
        w.input().pressSlam();
        simulate(w, 1.5); // slam worn off, cooldown passed, still falling
        check("still airborne after the slam wears off", !p.onGround() && !p.slamming());
        w.input().pressSlam();
        step(w, 1.0 / 240.0);
        check("no second slam before landing", count(w, WorldEvent.SlamStarted.class) == 1);
    }

    private static void testSlamBounceWeakerInWater() {
        Player dry = new Player(100, 300, 20);
        World wd = new World(dry);
        wd.addBlock(new Block(0, 500, 3000, 100, Block.Type.SOLID));
        wd.input().pressSlam();
        double dryRise = bounceRise(wd, dry);

        Player wet = new Player(100, 300, 20);
        World ww = new World(wet);
        ww.addBlock(new Block(0, 500, 3000, 100, Block.Type.SOLID));
        ww.addWater(new Water(0, 100, 3000, 400)); // pool down to the floor
        simulate(ww, 0.02);
        ww.input().pressSlam();
        double wetRise = bounceRise(ww, wet);
        check("slam works underwater and bounces off the pool floor", count(ww, WorldEvent.SlamBounced.class) == 1);
        check("underwater bounce is weaker (" + round(wetRise) + " < " + round(dryRise) + ")",
                wetRise > 1 && wetRise < dryRise * 0.6);
    }

    // --- cracked blocks -----------------------------------------------------

    private static void testSlamSmashesCrackedBlock() {
        Player p = new Player(100, 300, 20);
        World w = new World(p);
        Block lid = new Block(0, 500, 300, 40, Block.Type.CRACKED);
        w.addBlock(lid);
        w.addBlock(new Block(0, 900, 300, 60, Block.Type.SOLID));
        w.input().pressSlam();
        for (int i = 0; i < 2000 && blocksBroken(w) == 0; i++) step(w, 1.0 / 240.0);
        check("slam smashes a cracked block", blocksBroken(w) == 1 && !w.blocks().contains(lid)
                && lastBrokenBlock(w) == lid);
        check("no bounce off the smashed block", count(w, WorldEvent.SlamBounced.class) == 0);
        simulate(w, 1.0);
        check("player plunges through to the floor below (y=" + round(p.y()) + ")",
                p.onGround() && Math.abs(p.bottom() - 900) < 1);
    }

    private static void testCrackedBlockHoldsWithoutSlam() {
        Player p = new Player(100, 300, 20);
        World w = new World(p);
        w.addBlock(new Block(0, 500, 300, 40, Block.Type.CRACKED));
        simulate(w, 1.0);
        check("a cracked block holds a normal landing", p.onGround() && blocksBroken(w) == 0
                && Math.abs(p.bottom() - 500) < 1);
    }

    private static void testSlamOnMixedFloorBounces() {
        Player p = new Player(100, 300, 20);
        World w = new World(p);
        w.addBlock(new Block(0, 500, 100, 40, Block.Type.CRACKED));  // under the left half
        w.addBlock(new Block(100, 500, 200, 40, Block.Type.SOLID));  // under the right half
        w.input().pressSlam();
        for (int i = 0; i < 2000 && count(w, WorldEvent.SlamBounced.class) == 0; i++) step(w, 1.0 / 240.0);
        check("slam straddling solid + cracked bounces and breaks nothing",
                count(w, WorldEvent.SlamBounced.class) == 1 && blocksBroken(w) == 0 && w.blocks().size() == 2);
    }

    /**
     * A slam a few px over the solid floor beside a slab slides off it and
     * smashes the slab, from either side, in either order and from any
     * height; well over it, the floor holds.
     */
    private static void testSlamJustOverASlabsEdgeStillSmashes() {
        int smashedJustOver = 0, smashedWellOver = 0, tries = 0;
        boolean cleared = true;
        for (double height = 40; height < 100; height += 1.7) {
            for (int side : new int[] {-1, 1}) {
                for (boolean slabFirst : new boolean[] {true, false}) {
                    for (double over : new double[] {World.SLAM_EDGE_FORGIVENESS - 1, World.SLAM_EDGE_FORGIVENESS + 2}) {
                        Block slab = new Block(400, 500, 100, 40, Block.Type.CRACKED);
                        Block floor = side < 0 ? solid(0, 500, 400, 40) : solid(500, 500, 400, 40);
                        double x = side < 0 ? 420 - over : 480 + over;
                        World w = twoBlocks(new Player(x, 480 - height, 20), slab, floor, slabFirst);
                        w.input().pressSlam();
                        for (int k = 0; k < 40 && count(w, WorldEvent.SlamBounced.class) == 0
                                && w.blocks().contains(slab); k++) step(w, TICK);
                        boolean smashed = !w.blocks().contains(slab);
                        if (over > World.SLAM_EDGE_FORGIVENESS) {
                            if (smashed) smashedWellOver++;
                        } else {
                            tries++;
                            if (smashed) smashedJustOver++;
                            cleared &= !Collision.intersects(w.player, floor);
                        }
                    }
                }
            }
        }
        check("a slam just over a slab's edge always smashes it (" + smashedJustOver + " of " + tries + ")",
                smashedJustOver == tries && cleared);
        check("a slam well over the edge never does (" + smashedWellOver + ")", smashedWellOver == 0);

        // Nowhere to slide to: a wall stands on the slab's far side.
        World w = new World(new Player(395, 400, 20));
        w.addBlock(solid(0, 500, 380, 40));
        Block slab = new Block(380, 500, 100, 40, Block.Type.CRACKED);
        w.addBlock(slab);
        w.addBlock(solid(415, 0, 40, 500));
        w.input().pressSlam();
        simulate(w, 0.3);
        check("... nor one with a wall in the way of the slide", w.blocks().contains(slab));
    }

    private static void testSmashedBlockMendedOnRespawn() {
        Player p = new Player(100, 300, 20);
        World w = new World(p);
        Block lid = new Block(0, 500, 300, 40, Block.Type.CRACKED);
        w.addBlock(lid);
        w.addHazard(new Hazard(0, 800, 300, 200));
        w.input().pressSlam();
        simulate(w, 1.0);
        check("smashed through into the pit", w.isDead() && !w.blocks().contains(lid));
        simulate(w, World.DEATH_DURATION + 0.1);
        check("respawn mends the smashed block", !w.isDead() && w.blocks().contains(lid));
    }

    // --- levels (their scripted routes are in RouteTest) -------------------

    private static void testEveryLevelValidates() {
        for (int n = 0; n < Level.COUNT; n++) {
            java.util.List<String> problems = LevelValidator.validate(Level.build(n));
            check("level " + (n + 1) + " passes terrain validation " + problems, problems.isEmpty());
        }
        World l2 = Level.build(1);
        check("level 2 has its own size (4300x1800)", l2.width() == 4300 && l2.height() == 1800);
        World l3 = Level.build(2);
        check("level 3 has its own size (4200x1800)", l3.width() == 4200 && l3.height() == 1800);
    }

    private static void testCurrentCarriesSwimmer() {
        // An idle swimmer in a current is carried along at the flow speed;
        // swimming against a current stronger than WATER_SPEED loses ground.
        Player p = new Player(500, 500, 20);
        World w = new World(p);
        w.addWater(new Water(-5000, 0, 10000, 2000, 200, 0));
        simulate(w, 1.0);
        check("idle swimmer drifts with the current (vx=" + round(p.vx()) + ")",
                Math.abs(p.vx() - 200) < 1);

        Player q = new Player(500, 500, 20);
        World v = new World(q);
        v.addWater(new Water(-5000, 0, 10000, 2000, -(World.WATER_SPEED + 100), 0));
        double x0 = q.x();
        for (double t = 0; t < 1.0; t += 1 / 240.0) { v.input().move(1); step(v, 1 / 240.0); }
        check("swimming into a too-strong current is pushed back", q.x() < x0);
    }

    /** Level 2's geyser current (the pool that flows up), from its level file. */
    private static double level2GeyserFlow() {
        for (Water w : Level.build(1).waters()) {
            if (w.flowY < 0) return w.flowY;
        }
        throw new AssertionError("level 2 has no geyser");
    }

    private static void testGeyserLaunchesHigherThanBurst() {
        // Holding up in an upwelling column exits faster than the normal burst.
        Player p = new Player(100, 1950, 20);
        World w = new World(p);
        w.addWater(new Water(-1000, 1000, 4000, 1000, 0, level2GeyserFlow()));
        double peakUp = 0;
        for (int i = 0; i < 240 * 3; i++) {
            w.input().holdUp(true);
            step(w, 1 / 240.0);
            if (!p.inWater()) peakUp = Math.min(peakUp, p.vy());
        }
        check("geyser exit outpaces the surface burst (up=" + round(-peakUp) + ")",
                -peakUp > World.WATER_EXIT_JUMP_SPEED + 100);
    }

    // --- forms and liquids -----------------------------------------------

    /** A lava pool and a water pool, each with a floor, side by side. */
    private static World liquidWorld(Player p) {
        World w = new World(p);
        w.addBlock(new Block(-100, 300, 1000, 60, Block.Type.SOLID)); // floor under both pools
        w.addWater(Water.lava(-100, 100, 300, 200));                    // x[-100..200]
        w.addWater(new Water(300, 100, 300, 200));                      // x[300..600]
        return w;
    }

    private static void testWaterFormDrownsInLava() {
        Player p = new Player(50, 200, 20);                             // centred over the lava
        World w = liquidWorld(p);
        simulate(w, 0.05);
        check("the water ball dies in lava", w.isDead());
    }

    private static void testFireFormDrownsInWater() {
        Player p = new Player(450, 200, 20);                            // centred over the water
        p.setForm(Player.Form.FIRE);
        World w = liquidWorld(p);
        simulate(w, 0.05);
        check("the fireball dies in water", w.isDead());
    }

    private static void testFireFormSwimsInLava() {
        Player p = new Player(50, 200, 20);
        p.setForm(Player.Form.FIRE);
        World w = liquidWorld(p);
        simulate(w, 1.0);
        check("the fireball survives lava", !w.isDead());
        check("the fireball swims in lava", p.inWater());
        check("the fireball swims at water speed", w.activeMoveSpeed() == World.WATER_SPEED);
    }

    private static void testFormToggleWithE() {
        Player p = new Player(500, 200, 20);
        World w = new World(p);
        w.addBlock(new Block(-100, 300, 1000, 60, Block.Type.SOLID));   // dry floor only
        w.input().pressForm();
        step(w, 1.0 / 240.0);
        check("E switches the water ball to fire", p.form() == Player.Form.FIRE && count(w, WorldEvent.FormSwitched.class) == 1);
        w.input().pressForm();
        step(w, 1.0 / 240.0);
        check("E switches back to water", p.form() == Player.Form.WATER && count(w, WorldEvent.FormSwitched.class) == 2);
    }

    private static void testFormSwitchInLiquidIsFatal() {
        Player q = new Player(50, 200, 20);
        q.setForm(Player.Form.FIRE);
        World v = liquidWorld(q);
        simulate(v, 0.05);
        check("the fireball is safe in lava before switching", !v.isDead());
        v.input().pressForm();                                          // fire -> water inside lava
        simulate(v, 0.05);
        check("switching to water while in lava is fatal", v.isDead());
    }

    private static void testRespawnResetsForm() {
        Player p = new Player(500, 200, 20);
        World w = liquidWorld(p);
        p.setForm(Player.Form.FIRE);
        w.addHazard(new Hazard(0, 900, 2000, 200));
        p.setY(950);
        simulate(w, 0.05);
        check("fell into the hazard", w.isDead());
        simulate(w, World.DEATH_DURATION + 0.2);
        check("respawn starts as the water ball", !w.isDead() && p.form() == Player.Form.WATER);
    }

    // --- helpers ---------------------------------------------------------

    /** Step the world in small fixed increments for {@code seconds}. */
    private static void simulate(World w, double seconds) {
        double dt = 1.0 / 240.0;
        for (double t = 0; t < seconds; t += dt) {
            step(w, dt);
        }
    }

    private static void check(String name, boolean condition) {
        if (condition) {
            passed++;
            System.out.println("  PASS  " + name);
        } else {
            failed++;
            System.out.println("  FAIL  " + name);
        }
    }

    private static double round(double v) {
        return Math.round(v * 100) / 100.0;
    }

    // --- forgiving jumps -------------------------------------------------

    /** A ledge (top at y=500, right edge at x=300) with the player walking off it to the right. */
    private static World walkOffLedge(Player p) {
        World w = new World(p);
        w.addBlock(new Block(0, 500, 300, 100, Block.Type.SOLID));
        simulate(w, 1.0); // settle on the ledge
        w.input().move(1);
        double dt = 1 / 60.0;
        while (p.onGround()) step(w, dt); // walk until the first airborne step
        return w;
    }

    private static void testCoyoteJumpJustAfterLedge() {
        Player p = new Player(250, 400, 20);
        World w = walkOffLedge(p);
        step(w, 1 / 60.0); // two steps past the edge, inside COYOTE_TIME
        int jumps = count(w, WorldEvent.Jumped.class);
        w.input().pressJump();
        step(w, 1 / 60.0);
        check("a jump just after walking off a ledge still fires (coyote time)",
                count(w, WorldEvent.Jumped.class) == jumps + 1 && p.vy() < -World.JUMP_SPEED * 0.9);
    }

    private static void testNoCoyoteJumpLongAfterLedge() {
        Player p = new Player(250, 400, 20);
        World w = walkOffLedge(p);
        simulate(w, World.COYOTE_TIME + 0.1);
        int jumps = count(w, WorldEvent.Jumped.class);
        w.input().pressJump();
        step(w, 1 / 60.0);
        check("no jump once coyote time has run out", count(w, WorldEvent.Jumped.class) == jumps && p.vy() > 0);
    }

    private static void testNoDoubleJumpFromCoyote() {
        Player p = new Player(100, 400, 20);
        World w = new World(p);
        w.addBlock(new Block(0, 500, 400, 100, Block.Type.SOLID));
        simulate(w, 1.0);
        w.input().pressJump();
        step(w, 1 / 60.0);
        int jumps = count(w, WorldEvent.Jumped.class);
        step(w, 1 / 60.0);
        w.input().pressJump(); // a second press right after leaving the ground
        step(w, 1 / 60.0);
        check("coyote time doesn't give a second jump after a jump", count(w, WorldEvent.Jumped.class) == jumps);
    }

    private static void testJumpBufferedBeforeLanding() {
        Player p = new Player(100, 300, 20);
        World w = new World(p);
        w.addBlock(new Block(0, 500, 400, 100, Block.Type.SOLID));
        double dt = 1 / 60.0;
        // Fall until a few steps above the floor, then press (and release) jump once.
        while (p.bottom() + p.vy() * dt * 3 < 500) step(w, dt);
        int jumps = count(w, WorldEvent.Jumped.class);
        w.input().pressJump();
        simulate(w, World.JUMP_BUFFER);
        check("a jump pressed just before landing fires on touchdown (buffered)", count(w, WorldEvent.Jumped.class) == jumps + 1);
    }

    private static void testJumpTooEarlyIsNotBuffered() {
        Player p = new Player(100, 0, 20);
        World w = new World(p);
        w.addBlock(new Block(0, 500, 400, 100, Block.Type.SOLID));
        step(w, 1 / 60.0);
        w.input().pressJump(); // pressed long before landing
        simulate(w, 2.0);
        check("a jump pressed well before landing is dropped", count(w, WorldEvent.Jumped.class) == 0 && p.onGround());
    }

    private static void testFormSwitchUnsafeOnlyInOwnLiquid() {
        Player p = new Player(100, 100, 20);
        World w = new World(p);
        w.addWater(new Water(0, 0, 200, 200));
        w.addBlock(new Block(0, 400, 600, 100, Block.Type.SOLID));
        check("in water, switching the water ball to fire is flagged unsafe", w.formSwitchUnsafe());
        p.setX(400);
        p.setY(300);
        check("on dry ground, switching is safe", !w.formSwitchUnsafe());
    }

    // --- speedrun timer --------------------------------------------------

    private static void testLevelTimerCountsPlayAndStopsAtFinish() {
        Player p = new Player(100, 100, 20);
        World w = new World(p);
        w.addBlock(new Block(0, 300, 400, 60, Block.Type.GRASS));
        w.addFinish(new Finish(0, 240, 400, 120));
        check("timer starts at zero", w.levelTime() == 0);
        double dt = 1 / 60.0;
        int steps = 0;
        while (!w.isFinished() && steps < 600) {
            step(w, dt);
            steps++;
        }
        double atFinish = w.levelTime();
        check("timer counts every step up to the finish (" + round(atFinish) + "s)",
                w.isFinished() && Math.abs(atFinish - steps * dt) < 1e-9);
        for (int i = 0; i < 120; i++) step(w, dt);
        check("timer stops once the level is finished", w.levelTime() == atFinish);
    }

    private static void testLevelTimerRunsThroughDeathAndResetsOnRestart() {
        Player p = new Player(100, 100, 20);
        World w = new World(p);
        w.addBlock(new Block(0, 300, 400, 60, Block.Type.SOLID));
        w.addHazard(new Hazard(0, 0, 400, 300)); // dies straight away, then respawns into it
        double dt = 1 / 60.0;
        for (int i = 0; i < 30; i++) step(w, dt);
        check("timer keeps running while dead (dying costs time)", w.isDead() && Math.abs(w.levelTime() - 0.5) < 1e-9);
        w.restart();
        check("restart resets the timer", w.levelTime() == 0);
    }

    private static void testBestTimeKeepsTheFastestRun() {
        Settings st = Settings.memoryOnly();
        check("no best time before a level is finished", st.bestTime(0) < 0);
        check("the first finish sets the best", st.recordTime(0, 12.5) && st.bestTime(0) == 12.5);
        check("a slower run doesn't replace the best", !st.recordTime(0, 13.0) && st.bestTime(0) == 12.5);
        check("an equal run isn't a new best", !st.recordTime(0, 12.5));
        check("a faster run becomes the best", st.recordTime(0, 11.25) && st.bestTime(0) == 11.25);
        check("each level keeps its own best", st.bestTime(1) < 0);
    }

    private static void testTimeFormatting() {
        check("time formats as m:ss.cc (" + Settings.formatTime(75.256) + ")",
                Settings.formatTime(75.256).equals("1:15.26"));
        check("no time formats as dashes", Settings.formatTime(-1).equals("-:--.--"));
        check("sub-minute time keeps a leading 0:", Settings.formatTime(9.5).equals("0:09.50"));
    }

    // --- hidden pearls ---------------------------------------------------

    private static void testPearlPickedUpOnTouch() {
        Player p = new Player(100, 100, 20);
        World w = new World(p);
        w.addBlock(new Block(0, 300, 400, 60, Block.Type.SOLID));
        w.addPearl(new Pearl(300, 260));
        simulate(w, 0.5);
        check("a pearl out of reach isn't picked up", !w.carryingPearl());
        w.input().move(1);
        simulate(w, 2.0);
        check("walking into a pearl picks it up", w.carryingPearl() && count(w, WorldEvent.PearlCollected.class) == 1);
        w.input().move(-1);
        simulate(w, 2.0);
        check("a pearl is only picked up once", count(w, WorldEvent.PearlCollected.class) == 1);
    }

    private static void testPearlDroppedOnDeathAndRestart() {
        Player p = new Player(100, 100, 20);
        World w = new World(p);
        w.addBlock(new Block(0, 300, 400, 60, Block.Type.SOLID));
        w.addPearl(new Pearl(100, 260));
        w.addHazard(new Hazard(500, 0, 100, 400));
        simulate(w, 0.5);
        check("pearl picked up at the spawn", w.carryingPearl());
        p.setX(550); // into the hazard
        simulate(w, 0.1);
        check("dying...", w.isDead());
        simulate(w, World.DEATH_DURATION + 0.1);
        check("...drops the carried pearl (it's back in place after the respawn)",
                !w.isDead() && !w.pearls().get(0).collected);
        simulate(w, 0.5);
        check("it can be picked up again", w.carryingPearl());
        w.restart();
        check("restart drops it too", !w.carryingPearl());
    }

    private static void testPearlStoreKeepsFinds() {
        Settings st = Settings.memoryOnly();
        check("no pearls found at first", !st.pearlFound(0) && st.pearlsFound(4) == 0);
        check("the first find is recorded", st.recordPearl(2) && st.pearlFound(2));
        check("finding it again isn't new", !st.recordPearl(2));
        check("pearls are counted per level", st.pearlsFound(4) == 1 && !st.pearlFound(1));
    }

    /** World reports each step's happenings as events, and its state is read-only. */
    private static void testWorldEvents() {
        double dt = 1.0 / 240.0;
        Player p = new Player(500, 100, 20);
        World w = new World(p);
        w.addBlock(new Block(400, 180, 200, 60, Block.Type.SOLID));
        w.addHazard(new Hazard(0, 1000, 2000, 200));
        check("no events before the first step", w.events().isEmpty());

        for (int i = 0; i < 120; i++) step(w, dt);
        check("settling reports a landing", count(w, WorldEvent.Landed.class) == 1);
        step(w, dt);
        check("a quiet step reports nothing", w.events().isEmpty());

        w.input().pressJump();
        step(w, dt);
        check("a jump is reported on its own step",
                w.events().size() == 1 && w.events().get(0) instanceof WorldEvent.Jumped);
        step(w, dt);
        check("a press is consumed: the next step jumps no more", count(w, WorldEvent.Jumped.class) == 1);

        p.setY(1100);
        step(w, dt);
        WorldEvent.Died died = last(w, WorldEvent.Died.class);
        check("a death reports its cause", died != null && died.cause() == World.DeathCause.PIT);
        for (int i = 0; i < 300 && w.isDead(); i++) step(w, dt);
        check("the automatic respawn is reported", count(w, WorldEvent.Respawned.class) == 1);

        w.restart();
        check("a restart reports nothing", w.events().isEmpty());

        // Finishing reports the run's time.
        Player fp = new Player(500, 100, 20);
        World fw = new World(fp);
        fw.addBlock(new Block(400, 180, 200, 60, Block.Type.SOLID));
        fw.addFinish(new Finish(400, 100, 200, 80));
        for (int i = 0; i < 240 && !fw.isFinished(); i++) step(fw, dt);
        WorldEvent.Finished fin = last(fw, WorldEvent.Finished.class);
        check("finishing is reported once with the level time",
                fin != null && count(fw, WorldEvent.Finished.class) == 1
                        && Math.abs(fin.time() - fw.levelTime()) < 1e-9 && !fin.withPearl());
        for (int i = 0; i < 60; i++) step(fw, dt);
        check("a finished level reports no more finishes", count(fw, WorldEvent.Finished.class) == 1);

        boolean readOnly;
        try {
            w.blocks().clear();
            readOnly = false;
        } catch (UnsupportedOperationException e) {
            readOnly = true;
        }
        check("the level's contents can't be changed from outside", readOnly && w.blocks().size() == 1);
    }

    // --- level files -------------------------------------------------------

    private static void testLevelFilesLoad() {
        check("every level file found (" + Level.COUNT + " in " + Level.dir() + ")", Level.COUNT >= 5 && java.nio.file.Files.isRegularFile(Level.file(Level.COUNT - 1)));
        String[] names = {"The Floating Pools", "The Undertow", "The Sunken Stair",
                "The Tempered Vault", "The Crucible", "The Ember Gallery", "The Eternal Hearth"};
        for (int i = 0; i < Level.COUNT && i < names.length; i++) {
            LevelFile.Loaded l = Level.load(i);
            check("level " + (i + 1) + " is named '" + names[i] + "' in its file",
                    l.name().equals(names[i]) && Level.name(i).equals(names[i]));
            // Writing a level out and reading it back gives the same level.
            String once = LevelFile.format(l.name(), l.world());
            LevelFile.Loaded again = LevelFile.parse("round trip", once.lines().toList());
            check("level " + (i + 1) + " survives a write and re-read",
                    LevelFile.format(again.name(), again.world()).equals(once));
        }
        check("each build is a fresh world (a broken slab doesn't carry over)",
                Level.build(2) != Level.build(2) && Level.build(2).blocks() != Level.build(2).blocks());
    }

    /** The message a level source fails with, or "" if it parses. */
    private static String parseError(String... lines) {
        try {
            LevelFile.parse("test.txt", java.util.List.of(lines));
            return "";
        } catch (LevelFile.LevelException e) {
            return e.getMessage();
        }
    }

    private static void testLevelFileErrors() {
        String[] head = {"name Test", "size 1000 800", "spawn 100 100"};
        check("a minimal level parses", parseError(head).isEmpty());
        check("comments, blank lines and inline comments are ignored", parseError(
                "# a level", "", "name  Test  # the name", "size 1000 800", "   ", "spawn 100 100 # here",
                "block 0 200 400 40 GRASS   # types are case-insensitive").isEmpty());

        String e = parseError("name Test", "size 1000 800", "spawn 100 100", "blok 0 0 10 10 solid");
        check("an unknown keyword names its line (" + e + ")",
                e.startsWith("test.txt:4: unknown keyword 'blok'"));
        e = parseError("name Test", "size 1000 800", "spawn 100 100", "block 0 0 10 10 marble");
        check("an unknown block type is reported (" + e + ")", e.contains("test.txt:4: unknown block type 'marble'"));
        e = parseError("name Test", "size 1000 800", "spawn 100 100", "water 0 0 10 10 50");
        check("a current needs both numbers (" + e + ")", e.contains("test.txt:4: a current needs both"));
        e = parseError("name Test", "size 1000 800", "spawn 100 abc");
        check("a non-number is reported (" + e + ")", e.contains("test.txt:3: 'abc' is not a number"));
        e = parseError("name Test", "size 1000 800", "spawn 100 100", "pearl 5");
        check("a short line says how many numbers it needs (" + e + ")",
                e.contains("test.txt:4: pearl needs 2 numbers, got 1"));
        e = parseError("name Test", "size 1000 800", "spawn 100 100", "hazard 0 0 -5 10");
        check("negative sizes are refused (" + e + ")", e.contains("test.txt:4: widths and heights must be positive"));
        e = parseError("name Test", "size 1000 800", "spawn 100 100", "size 10 10");
        check("a second size is refused (" + e + ")", e.contains("test.txt:4: a second size (the first is on line 2)"));
        e = parseError("name Test", "size 1000 800");
        check("a missing spawn is reported (" + e + ")", e.contains("missing 'spawn'"));
        e = parseError("name Test", "spawn 100 100", "blok", "pearl x 1");
        check("every mistake is reported at once (" + e + ")",
                e.contains(":3:") && e.contains(":4:") && e.contains("missing 'size'"));
    }

    private static void testLevelValidationNamesLines() throws Exception {
        String[] text = {
            "name Broken",
            "size 1000 800",
            "spawn 100 100",
            "block 0 80 300 40 solid      # the spawn is inside this",
            "block 0 300 300 40 grass",
        };
        LevelFile.Loaded l = LevelFile.parse("broken.txt", java.util.List.of(text));
        java.util.List<String> problems = LevelValidator.validate(l.world(), l::lineOf);
        String all = String.join(" | ", problems);
        check("validation names the offending line (" + all + ")",
                all.contains("spawn is inside a block at (0,80 300x40) (line 4)")
                        && all.contains("level has no finish"));

        java.nio.file.Path tmp = java.nio.file.Files.createTempFile("fluidswap-level", ".txt");
        try {
            java.nio.file.Files.write(tmp, java.util.List.of(text));
            String msg;
            try {
                Level.load(tmp);
                msg = "";
            } catch (LevelFile.LevelException ex) {
                msg = ex.getMessage();
            }
            check("loading a file with layout problems fails with the file and line",
                    msg.startsWith(tmp.toString()) && msg.contains("(line 4)"));
        } finally {
            java.nio.file.Files.deleteIfExists(tmp);
        }
        String missing;
        try {
            Level.load(java.nio.file.Path.of("levels", "no-such-level.txt"));
            missing = "";
        } catch (LevelFile.LevelException ex) {
            missing = ex.getMessage();
        }
        check("a missing file is reported (" + missing + ")", missing.contains("can't read it"));
    }

    // --- event log ---------------------------------------------------------

    /** Every event each world has reported, in order (worlds are compared by identity). */
    private static final java.util.Map<World, java.util.List<WorldEvent>> EVENTS = new java.util.WeakHashMap<>();

    /** Step {@code w} and record the events it reports. All stepping in these tests goes through here. */
    static void step(World w, double dt) {
        w.step(dt);
        EVENTS.computeIfAbsent(w, k -> new java.util.ArrayList<>()).addAll(w.events());
    }

    /** Everything {@code w} has reported so far. */
    static java.util.List<WorldEvent> events(World w) {
        return EVENTS.getOrDefault(w, java.util.List.of());
    }

    /** How many events of this type {@code w} has reported. */
    static int count(World w, Class<? extends WorldEvent> type) {
        int n = 0;
        for (WorldEvent e : events(w)) if (type.isInstance(e)) n++;
        return n;
    }

    /** The most recent event of this type, or null. */
    static <T extends WorldEvent> T last(World w, Class<T> type) {
        T found = null;
        for (WorldEvent e : events(w)) if (type.isInstance(e)) found = type.cast(e);
        return found;
    }

    /** How many blocks slams have smashed in {@code w}. */
    static int blocksBroken(World w) {
        int n = 0;
        for (WorldEvent e : events(w)) {
            if (e instanceof WorldEvent.BlocksBroken b) n += b.blocks().size();
        }
        return n;
    }

    /** The last block a slam smashed in {@code w}, or null. */
    static Block lastBrokenBlock(World w) {
        WorldEvent.BlocksBroken b = last(w, WorldEvent.BlocksBroken.class);
        return b == null ? null : b.blocks().get(b.blocks().size() - 1);
    }
}
