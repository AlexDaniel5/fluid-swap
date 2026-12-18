package fluidswap;

import static fluidswap.CollisionTest.count;
import static fluidswap.CollisionTest.step;

import java.util.List;

/**
 * Headless tests for the newer systems: checkpoints and the death count,
 * and their effect on the real levels. Run with:
 *   java -cp out fluidswap.FeatureTest
 * Exits non-zero if any check fails.
 */
public final class FeatureTest {

    private static int passed = 0;
    private static int failed = 0;
    private static final double DT = 1 / 60.0;

    public static void main(String[] args) {
        testCheckpointLightsOnTouch();
        testDeathRespawnsAtCheckpoint();
        testCheckpointBanksPearl();
        testRestartForgetsCheckpoint();
        testUrchinRetryAtCheckpointKeepsRun();
        testYouDiedScreenDoesNotRunTheClock();
        testDeathCount();
        testCheckpointFileFormat();
        testCheckpointValidation();
        testRoutesLightCheckpoints();
        testGhostRecordsAndReplays();
        testGhostHiddenWhileDead();
        testGhostRoundTrip();
        testGhostStoreKeepsFastest();
        testGhostStoreOnDisk();
        testFingerprint();
        testGhostOfARealRoute();
        testMedals();
        testParInLevelFiles();
        testDeltaFormat();
        testWispPatrols();
        testWispTouchKills();
        testSlamPopsWisp();
        testWispReformsOnRespawn();
        testBrazierAndGate();
        testGateWaitsForPlayer();
        testInvertedGate();
        testBraziersResetOnRespawn();
        testShutGateIsNotSmashed();
        testNewKeywordsInFiles();
        testLevel6();
        testLevel7();

        System.out.println();
        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    // --- checkpoints -------------------------------------------------------

    /** A long floor with a pit-hazard column at x[900..1000] and a checkpoint at x=600. */
    private static World corridor() {
        Player p = new Player(100, 480, 20);
        World w = new World(p);
        w.addBlock(new Block(0, 500, 1200, 60, Block.Type.SOLID));
        w.addHazard(new Hazard(900, 300, 100, 200));
        w.addCheckpoint(new Checkpoint(600, 480));
        return w;
    }

    private static void run(World w, double seconds) {
        for (int i = 0; i < seconds * 60; i++) step(w, DT);
    }

    private static void testCheckpointLightsOnTouch() {
        World w = corridor();
        run(w, 0.3);
        check("no checkpoint is lit at the start", w.activeCheckpoint() == null);
        w.input().move(1);
        for (int i = 0; i < 600 && w.activeCheckpoint() == null; i++) step(w, DT);
        check("walking past the lantern lights it", w.activeCheckpoint() == w.checkpoints().get(0));
        check("lighting reports one event", count(w, WorldEvent.CheckpointReached.class) == 1);
        w.input().move(-1);
        run(w, 0.5);
        w.input().move(1);
        run(w, 0.5);
        check("passing a lit lantern again reports nothing", count(w, WorldEvent.CheckpointReached.class) == 1);
    }

    private static void testDeathRespawnsAtCheckpoint() {
        World w = corridor();
        w.input().move(1);
        for (int i = 0; i < 1200 && !w.isDead(); i++) step(w, DT);
        check("walking on into the hazard dies (after the lantern)", w.isDead() && w.activeCheckpoint() != null);
        w.input().move(0);
        run(w, World.DEATH_DURATION + 0.1);
        check("the respawn is at the checkpoint (x=" + w.player.x() + ")",
                !w.isDead() && w.player.x() == 600 && w.player.y() == 480);
        check("respawnX/Y name the checkpoint", w.respawnX() == 600 && w.respawnY() == 480);
    }

    private static void testCheckpointBanksPearl() {
        World w = corridor();
        w.addPearl(new Pearl(300, 470));
        w.input().move(1);
        for (int i = 0; i < 1200 && !w.isDead(); i++) step(w, DT);
        WorldEvent.CheckpointReached cr = CollisionTest.last(w, WorldEvent.CheckpointReached.class);
        check("the lantern banks a carried pearl", cr != null && cr.bankedPearl() && w.pearls().get(0).banked);
        w.input().move(0);
        run(w, World.DEATH_DURATION + 0.1);
        check("a banked pearl survives a death", !w.isDead() && w.carryingPearl());
        w.restart();
        check("a restart drops even a banked pearl", !w.carryingPearl() && !w.pearls().get(0).banked);

        // A pearl picked up after the lantern isn't banked by it.
        World w2 = corridor();
        w2.addPearl(new Pearl(800, 470));
        w2.input().move(1);
        for (int i = 0; i < 1200 && !w2.isDead(); i++) step(w2, DT);
        check("a pearl picked up after the lantern was carried into the hazard", w2.isDead());
        w2.input().move(0);
        run(w2, World.DEATH_DURATION + 0.1);
        check("...and is dropped by the death", !w2.carryingPearl());
    }

    private static void testRestartForgetsCheckpoint() {
        World w = corridor();
        w.input().move(1);
        for (int i = 0; i < 600 && w.activeCheckpoint() == null; i++) step(w, DT);
        w.restart();
        check("a restart puts the lanterns out", w.activeCheckpoint() == null);
        check("and returns to the level's spawn", w.player.x() == 100 && w.respawnX() == 100);
    }

    private static World urchinCorridor() {
        Player p = new Player(100, 480, 20);
        World w = new World(p);
        Block floor = new Block(0, 500, 1200, 60, Block.Type.SOLID);
        w.addBlock(floor);
        w.addCheckpoint(new Checkpoint(600, 480));
        w.addUrchin(Urchin.restingOn(floor, 900, 18, 14));
        return w;
    }

    private static void testUrchinRetryAtCheckpointKeepsRun() {
        World w = urchinCorridor();
        w.input().move(1);
        for (int i = 0; i < 1200 && !w.isDead(); i++) step(w, DT);
        check("the urchin kills past the lantern", w.killedByEnemy());
        double t = w.levelTime();
        run(w, 0.5);
        w.retry();
        check("Retry returns to the lantern", !w.isDead() && w.player.x() == 600);
        check("Retry keeps the run's clock running (" + t + " -> " + w.levelTime() + ")", w.levelTime() > t);
        check("and its death count", w.deaths() == 1);
        w.retry();
        check("Retry while alive does nothing", !w.isDead() && w.player.x() == 600);
    }

    private static void testYouDiedScreenDoesNotRunTheClock() {
        World w = urchinCorridor();
        w.input().move(1);
        for (int i = 0; i < 1200 && !w.isDead(); i++) step(w, DT);
        double atDeath = w.levelTime();
        w.input().move(0);
        run(w, 10);
        double cost = w.levelTime() - atDeath;
        check("an urchin death costs the same time as any death, however long the screen waits ("
                + cost + "s)", Math.abs(cost - World.DEATH_DURATION) < 2 * DT);
    }

    private static void testDeathCount() {
        Player p = new Player(100, 100, 20);
        World w = new World(p);
        w.addBlock(new Block(0, 300, 400, 60, Block.Type.SOLID));
        w.addHazard(new Hazard(0, 0, 400, 300)); // dies on every respawn
        run(w, 3.5);
        check("each death is counted (" + w.deaths() + ")", w.deaths() == 4);
        w.restart();
        check("a restart zeroes the count", w.deaths() == 0);
    }

    private static void testCheckpointFileFormat() {
        LevelFile.Loaded l = LevelFile.parse("t", List.of(
                "name T", "size 1000 1000", "spawn 100 480",
                "block 0 500 1000 60 solid", "finish 800 400 100 110", "checkpoint 500 480"));
        check("a checkpoint line is read", l.world().checkpoints().size() == 1
                && l.world().checkpoints().get(0).standX == 500);
        String text = LevelFile.format("T", l.world());
        check("and written back", text.contains("checkpoint 500 480"));
    }

    private static void testCheckpointValidation() {
        List<String> bad = LevelValidator.validate(LevelFile.parse("t", List.of(
                "name T", "size 1000 1000", "spawn 100 480",
                "block 0 500 1000 60 solid", "finish 800 400 100 110",
                "checkpoint 500 300",              // floating
                "checkpoint 300 520",              // in the floor
                "water 600 400 100 100", "checkpoint 650 480")).world()); // in a pool
        check("a floating checkpoint is reported", bad.stream().anyMatch(s -> s.contains("(500,300)") && s.contains("not standing")));
        check("a buried checkpoint is reported", bad.stream().anyMatch(s -> s.contains("(300,520)") && s.contains("inside a block")));
        check("a checkpoint in a pool is reported", bad.stream().anyMatch(s -> s.contains("(650,480)") && s.contains("in a pool")));
    }

    private static void testRoutesLightCheckpoints() {
        World l2 = CollisionTest.playLevel2(true, 60);
        check("level 2's route lights its lantern", l2.isFinished() && l2.activeCheckpoint() != null);
        World l3 = CollisionTest.playLevel3(true, true);
        check("level 3's route lights its lantern", l3.isFinished() && l3.activeCheckpoint() != null);
        World l4 = CollisionTest.playLevel4(true);
        check("level 4's route lights its lantern", l4.isFinished() && l4.activeCheckpoint() != null);
        World l5 = CollisionTest.playLevel5(3, true, false);
        check("level 5's route lights both lanterns",
                l5.isFinished() && l5.activeCheckpoint() == l5.checkpoints().get(1)
                && count(l5, WorldEvent.CheckpointReached.class) == 2);
        check("the scripted routes are deathless", l2.deaths() + l3.deaths() + l4.deaths() + l5.deaths() == 0);
    }

    // --- ghosts, splits, medals ----------------------------------------------

    /** Walk right along the corridor for {@code seconds}, recording; returns the recorder. */
    private static Ghost.Recorder recordWalk(World w, double seconds) {
        Ghost.Recorder rec = new Ghost.Recorder(42, w.checkpoints().size());
        w.input().move(1);
        for (int i = 0; i < seconds * 60; i++) {
            step(w, DT);
            rec.sample(w);
            for (WorldEvent e : w.events()) {
                if (e instanceof WorldEvent.CheckpointReached cr) {
                    rec.split(w.checkpoints().indexOf(cr.checkpoint()), cr.time());
                }
            }
        }
        return rec;
    }

    private static void testGhostRecordsAndReplays() {
        World w = corridor();
        List<double[]> path = new java.util.ArrayList<>();
        Ghost.Recorder rec = new Ghost.Recorder(42, 1);
        w.input().move(1);
        for (int i = 0; i < 120; i++) {
            step(w, DT);
            rec.sample(w);
            path.add(new double[] {w.levelTime(), w.player.x(), w.player.y()});
        }
        Ghost g = rec.finish(w, w.levelTime());
        check("a 2 s run keeps ~30 samples a second (" + g.samples() + ")", g.samples() >= 60 && g.samples() <= 63);
        double worst = 0;
        for (double[] at : path) {
            Ghost.Pose pose = g.at(at[0]);
            worst = Math.max(worst, Math.hypot(pose.x() - at[1], pose.y() - at[2]));
        }
        check("playback follows the run to within 4 px (worst " + Math.round(worst * 10) / 10.0 + ")", worst < 4);
        check("the ghost waits at the finish a moment", g.at(g.time() + 0.3).shown());
        check("then leaves the stage", !g.at(g.time() + 1).shown());
        World w2 = corridor();
        Ghost.Recorder rec2 = recordWalk(w2, 6);
        Ghost g2 = rec2.finish(w2, w2.levelTime());
        WorldEvent.CheckpointReached cr = CollisionTest.last(w2, WorldEvent.CheckpointReached.class);
        check("the checkpoint's split is kept", cr != null && g2.split(0) == cr.time());
        check("an unknown checkpoint has no split", Double.isNaN(g2.split(3)));
    }

    private static void testGhostHiddenWhileDead() {
        World w = corridor();
        Ghost.Recorder rec = recordWalk(w, 9); // walks into the hazard at x=900 and respawns
        Ghost g = rec.finish(w, w.levelTime());
        WorldEvent.Died d = CollisionTest.last(w, WorldEvent.Died.class);
        check("the recorded run died", d != null);
        double deathT = -1;
        for (double t = 0; t < g.time(); t += Ghost.SAMPLE_DT) {
            if (!g.at(t).shown()) { deathT = t; break; }
        }
        check("the ghost vanishes while the run was dead", deathT > 0);
        check("and reappears after the respawn", g.at(deathT + World.DEATH_DURATION + 0.2).shown());
    }

    private static void testGhostRoundTrip() {
        World w = corridor();
        Ghost g = recordWalk(w, 3).finish(w, 3.0);
        try {
            java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
            g.write(new java.io.DataOutputStream(bytes));
            Ghost back = Ghost.read(new java.io.DataInputStream(new java.io.ByteArrayInputStream(bytes.toByteArray())));
            boolean same = back.samples() == g.samples() && back.time() == g.time()
                    && back.fingerprint == g.fingerprint && Double.compare(back.split(0), g.split(0)) == 0;
            for (double t = 0; t < 3 && same; t += 0.1) {
                same = back.at(t).equals(g.at(t));
            }
            check("a ghost survives being written and read (" + bytes.size() + " bytes)", same);
            boolean rejected = false;
            try {
                Ghost.read(new java.io.DataInputStream(new java.io.ByteArrayInputStream(new byte[] {1, 2, 3, 4, 5, 6, 7, 8})));
            } catch (java.io.IOException e) {
                rejected = true;
            }
            check("junk isn't read as a ghost", rejected);
        } catch (java.io.IOException e) {
            check("ghost round trip threw " + e, false);
        }
    }

    private static Ghost ghostOf(long fingerprint, double time) {
        World w = corridor();
        Ghost.Recorder rec = new Ghost.Recorder(fingerprint, 1);
        step(w, DT);
        rec.sample(w);
        return rec.finish(w, time);
    }

    private static void testGhostStoreKeepsFastest() {
        GhostStore st = GhostStore.memoryOnly();
        check("no ghost at first", st.best(0, 7) == null);
        check("the first finish becomes the ghost", st.offer(0, ghostOf(7, 12)) && st.best(0, 7).time() == 12);
        check("a slower run doesn't replace it", !st.offer(0, ghostOf(7, 13)) && st.best(0, 7).time() == 12);
        check("a faster one does", st.offer(0, ghostOf(7, 11)) && st.best(0, 7).time() == 11);
        check("a ghost from another layout is ignored", st.best(0, 8) == null);
        check("a run on the new layout replaces it even if slower", st.offer(0, ghostOf(8, 20)) && st.best(0, 8).time() == 20);
    }

    private static void testGhostStoreOnDisk() {
        try {
            java.nio.file.Path dir = java.nio.file.Files.createTempDirectory("fsghosts");
            GhostStore a = GhostStore.at(dir);
            a.offer(2, ghostOf(99, 15.5));
            GhostStore b = GhostStore.at(dir);
            Ghost g = b.best(2, 99);
            check("a saved ghost is there next session", g != null && g.time() == 15.5);
            java.nio.file.Files.write(dir.resolve("level4.ghost"), new byte[] {9, 9, 9});
            check("a corrupt ghost file is ignored", GhostStore.at(dir).best(3, 99) == null);
            try (var files = java.nio.file.Files.list(dir)) {
                files.forEach(f -> f.toFile().delete());
            }
            java.nio.file.Files.delete(dir);
        } catch (java.io.IOException e) {
            check("ghost store on disk threw " + e, false);
        }
    }

    private static void testFingerprint() {
        List<String> base = List.of("name A", "size 1000 1000", "spawn 100 480", "par 9",
                "block 0 500 1000 60 solid", "finish 800 400 100 110");
        long fp = Level.fingerprint(LevelFile.parse("t", base).world());
        List<String> renamed = new java.util.ArrayList<>(base);
        renamed.set(0, "name B   # a comment");
        renamed.set(3, "par 12");
        check("renaming, re-commenting or a new par keep the fingerprint",
                Level.fingerprint(LevelFile.parse("t", renamed).world()) == fp);
        List<String> moved = new java.util.ArrayList<>(base);
        moved.set(4, "block 0 510 1000 60 solid");
        check("moving a block changes it", Level.fingerprint(LevelFile.parse("t", moved).world()) != fp);
    }

    private static void testGhostOfARealRoute() {
        World fresh = Level.build(1);
        long fp = Level.fingerprint(fresh);
        Ghost.Recorder[] rec = {null};
        CollisionTest.afterRouteStep = w -> {
            if (rec[0] == null) rec[0] = new Ghost.Recorder(fp, w.checkpoints().size());
            rec[0].sample(w);
        };
        World w;
        try {
            w = CollisionTest.playLevel2(true, 60);
        } finally {
            CollisionTest.afterRouteStep = x -> { };
        }
        Ghost g = rec[0].finish(w, w.levelTime());
        Ghost.Pose end = g.at(w.levelTime());
        check("level 2's route records a ghost that ends at the flag",
                w.isFinished() && Math.hypot(end.x() - w.player.x(), end.y() - w.player.y()) < 1);
        check("a real level's fingerprint is stable", Level.fingerprint(Level.build(1)) == fp);
    }

    private static void testMedals() {
        check("no finish, no medal", Settings.medal(-1, 10) == Settings.Medal.NONE);
        check("par or better is gold", Settings.medal(10, 10) == Settings.Medal.GOLD
                && Settings.medal(8, 10) == Settings.Medal.GOLD);
        check("within 1.5x par is silver", Settings.medal(15, 10) == Settings.Medal.SILVER);
        check("any other finish is bronze", Settings.medal(15.01, 10) == Settings.Medal.BRONZE);
        check("a level without a par gives bronze", Settings.medal(3, 0) == Settings.Medal.BRONZE);
    }

    private static void testParInLevelFiles() {
        for (int i = 0; i < Level.COUNT; i++) {
            World w = Level.build(i);
            check("level " + (i + 1) + " has a par (" + w.par() + "s) the menu knows",
                    w.par() > 0 && Level.par(i) == w.par());
        }
        boolean rejected;
        try {
            LevelFile.parse("t", List.of("name T", "size 10 10", "spawn 1 1", "par -3"));
            rejected = false;
        } catch (LevelFile.LevelException e) {
            rejected = e.getMessage().contains("par must be");
        }
        check("a negative par is an error", rejected);
        World routes = CollisionTest.playLevel1(false, false);
        check("level 1's scripted route beats silver (" + routes.levelTime() + "s)",
                Settings.medal(routes.levelTime(), routes.par()).compareTo(Settings.Medal.SILVER) >= 0);
    }

    private static void testDeltaFormat() {
        check("ahead reads as minus", Hud.delta(-0.424).equals("-0.42"));
        check("behind reads as plus", Hud.delta(1.05).equals("+1.05"));
        check("a dead heat is +0.00", Hud.delta(0.001).equals("+0.00") && Hud.delta(-0.001).equals("+0.00"));
        check("over a minute shows minutes", Hud.delta(-75.5).equals("-1:15.50"));
    }

    // --- wisps, braziers, gates ---------------------------------------------

    private static void testWispPatrols() {
        Wisp w = new Wisp(100, 200, 500, 200, 4, 0);
        w.moveTo(0);
        boolean atStart = w.x() == 100;
        w.moveTo(2);
        boolean atFar = Math.abs(w.x() - 500) < 1e-9;
        w.moveTo(1);
        boolean midway = Math.abs(w.x() - 300) < 1e-9;
        w.moveTo(4);
        check("a wisp eases from one end to the other and back over its period",
                atStart && atFar && midway && Math.abs(w.x() - 100) < 1e-9);
        Wisp phased = new Wisp(100, 200, 500, 200, 4, 0.5);
        phased.moveTo(0);
        check("a phase of 0.5 starts it at the far end", Math.abs(phased.x() - 500) < 1e-9);
    }

    /** A floor with the player on it, and a hovering wisp at (cx, cy). */
    private static World wispWorld(double cx, double cy) {
        Player p = new Player(100, 480, 20);
        World w = new World(p);
        w.addBlock(new Block(0, 500, 1200, 60, Block.Type.SOLID));
        w.addWisp(Wisp.hovering(cx, cy));
        return w;
    }

    private static void testWispTouchKills() {
        World w = wispWorld(400, 480);
        w.input().move(1);
        for (int i = 0; i < 600 && !w.isDead(); i++) step(w, DT);
        check("walking into a wisp kills", w.isDead() && w.deathCause() == World.DeathCause.WISP);
        check("it's not the urchin's YOU DIED screen", !w.killedByEnemy());
        w.input().move(0);
        run(w, World.DEATH_DURATION + 0.1);
        check("a wisp death respawns by itself", !w.isDead() && w.player.x() == 100);
    }

    private static void testSlamPopsWisp() {
        World w = wispWorld(100, 380);    // hovering 100 px above the player's centre
        w.player.setPos(100, 250);
        w.player.setVel(0, 0);
        step(w, DT);
        w.input().pressSlam();
        Wisp wisp = w.wisps().get(0);
        double peakAfter = Double.MAX_VALUE;
        boolean popped = false;
        for (int i = 0; i < 120 && !w.isDead(); i++) {
            step(w, DT);
            if (!popped && wisp.popped()) popped = true;
            if (popped) peakAfter = Math.min(peakAfter, w.player.y());
        }
        check("a slam landing on a wisp pops it", popped && !w.isDead()
                && count(w, WorldEvent.WispPopped.class) == 1);
        WorldEvent.WispPopped pop = CollisionTest.last(w, WorldEvent.WispPopped.class);
        double rise = pop == null ? 0 : (pop.y() - Wisp.RADIUS) - peakAfter;
        check("and bounces the player up about a jump's height (rose " + Math.round(rise) + " px)",
                rise > 100 && rise < 200);
        check("the bounce refills the slam and the dash", w.player.dashReady());
        run(w, Wisp.REFORM_TIME);
        check("the wisp reforms a few seconds later", !wisp.popped());

        // Falling onto it without slamming is fatal.
        World w2 = wispWorld(100, 380);
        w2.player.setPos(100, 250);
        for (int i = 0; i < 120 && !w2.isDead(); i++) step(w2, DT);
        check("just falling onto a wisp kills", w2.isDead() && w2.deathCause() == World.DeathCause.WISP);

        // A slam from below or beside doesn't count: the player must be above it.
        World w3 = wispWorld(100, 430);
        w3.player.setPos(30, 380);
        step(w3, DT);
        w3.input().pressSlam();
        w3.input().move(1);
        for (int i = 0; i < 60 && !w3.isDead() && !w3.wisps().get(0).popped(); i++) step(w3, DT);
        check("slamming into a wisp's side still kills", w3.isDead());
    }

    private static void testWispReformsOnRespawn() {
        Player p = new Player(100, 480, 20);
        World w = new World(p);
        w.addBlock(new Block(0, 500, 1200, 60, Block.Type.SOLID));
        w.addHazard(new Hazard(0, 900, 1200, 100));
        w.addWisp(Wisp.hovering(600, 380));
        p.setPos(600, 250);
        step(w, DT);
        w.input().pressSlam();
        for (int i = 0; i < 30 && !w.wisps().get(0).popped(); i++) step(w, DT);
        check("(popped it)", w.wisps().get(0).popped());
        p.setPos(600, 950); // into the hazard
        for (int i = 0; i < 5 && !w.isDead(); i++) step(w, DT);
        run(w, World.DEATH_DURATION + 0.1);
        check("a respawn reforms popped wisps", !w.isDead() && !w.wisps().get(0).popped());
    }

    /** Floor; a brazier 'a' at x=300; a gate at x[600..640] (floor to ceiling); a lava strip to switch in. */
    private static World gateWorld(boolean opensWhenLit) {
        Player p = new Player(100, 480, 20);
        World w = new World(p);
        w.addBlock(new Block(0, 500, 1200, 60, Block.Type.SOLID));
        w.addBlock(new Block(0, 0, 1200, 300, Block.Type.SOLID)); // ceiling at y=300
        w.addBrazier(new Brazier(300, 500, "a", false));
        w.addGate(new Gate(600, 300, 40, 200, "a", opensWhenLit));
        return w;
    }

    private static void testBrazierAndGate() {
        World w = gateWorld(true);
        Gate g = w.gates().get(0);
        Brazier b = w.braziers().get(0);
        check("a gate starts shut while its brazier is dark", !g.open());
        w.input().move(1);
        run(w, 6);
        check("a shut gate blocks the way like a wall", w.player.right() <= 600 + 1e-6 && !b.lit());
        w.restart();
        w.input().pressForm(); // fireball
        step(w, DT);
        w.input().move(1);
        for (int i = 0; i < 600 && !b.lit(); i++) step(w, DT);
        check("the fireball lights the brazier by touching it", b.lit()
                && CollisionTest.last(w, WorldEvent.BrazierChanged.class).lit());
        check("and its gate opens", g.open() && CollisionTest.last(w, WorldEvent.GateMoved.class).open());
        run(w, 6);
        check("an open gate lets the player through", w.player.x() > 700);
        w.input().move(-1);
        w.input().pressForm(); // back to water
        for (int i = 0; i < 900 && b.lit(); i++) step(w, DT);
        check("the water ball douses it", !b.lit());
        check("and the gate shuts again", !g.open());
    }

    private static void testGateWaitsForPlayer() {
        World w = gateWorld(true);
        Gate g = w.gates().get(0);
        Brazier b = w.braziers().get(0);
        b.setLit(true);
        w.player.setPos(620, 480); // standing in the gateway
        step(w, DT);
        check("(open)", g.open());
        b.setLit(false);
        step(w, DT);
        check("a gate doesn't shut on the player", g.open());
        w.player.setPos(800, 480);
        step(w, DT);
        check("it shuts once they're clear", !g.open());
    }

    private static void testInvertedGate() {
        World w = gateWorld(false);
        Gate g = w.gates().get(0);
        check("an 'unlit' gate starts open while its brazier is dark", g.open());
        w.braziers().get(0).setLit(true);
        step(w, DT);
        check("and shuts when it's lit", !g.open());
    }

    private static void testBraziersResetOnRespawn() {
        World w = gateWorld(true);
        w.addHazard(new Hazard(0, 900, 1200, 100));
        w.braziers().get(0).setLit(true);
        step(w, DT);
        check("(lit, open)", w.gates().get(0).open());
        w.player.setPos(900, 950);
        for (int i = 0; i < 5 && !w.isDead(); i++) step(w, DT);
        run(w, World.DEATH_DURATION + 0.1);
        check("a respawn puts braziers back as the level set them", !w.braziers().get(0).lit());
        check("and their gates with them", !w.gates().get(0).open() && w.gates().get(0).lift() == 0);
    }

    private static void testShutGateIsNotSmashed() {
        Player p = new Player(620, 100, 20);
        World w = new World(p);
        w.addBlock(new Block(0, 500, 1200, 60, Block.Type.SOLID));
        w.addBrazier(new Brazier(300, 500, "a", false));
        w.addGate(new Gate(560, 300, 120, 40, "a", true)); // a horizontal gate, like a trapdoor
        step(w, DT);
        w.input().pressSlam();
        for (int i = 0; i < 60; i++) step(w, DT);
        check("a slam bounces off a shut gate instead of breaking it",
                count(w, WorldEvent.SlamBounced.class) == 1 && w.player.y() < 300 && !w.gates().get(0).open());
    }

    private static void testNewKeywordsInFiles() {
        List<String> lines = List.of("name T", "size 1200 800", "spawn 100 480",
                "block 0 500 1200 60 solid", "finish 1000 400 100 110",
                "wisp 600 300", "wisp 600 200 900 200 3 0.25",
                "brazier 300 500 red lit", "gate 700 300 40 200 red unlit");
        LevelFile.Loaded l = LevelFile.parse("t", lines);
        World w = l.world();
        check("wisps, braziers and gates are read", w.wisps().size() == 2 && w.braziers().size() == 1
                && w.gates().size() == 1 && w.braziers().get(0).lit() && !w.gates().get(0).opensWhenLit);
        String text = LevelFile.format("T", w);
        World again = LevelFile.parse("t2", text.lines().toList()).world();
        check("and written back the same", LevelFile.format("T", again).equals(text)
                && text.contains("wisp 600 200 900 200 3 0.25") && text.contains("gate 700 300 40 200 red unlit"));
        check("a level with them validates", LevelValidator.validate(w).isEmpty());

        List<String> bad = LevelValidator.validate(LevelFile.parse("t", List.of("name T", "size 1200 800",
                "spawn 100 480", "block 0 500 1200 60 solid", "finish 1000 400 100 110",
                "brazier 300 450 lonely", "gate 700 300 40 200 orphan", "wisp 120 470")).world());
        check("a brazier with no gate is reported", bad.stream().anyMatch(x -> x.contains("drives no gate")));
        check("a floating brazier is reported", bad.stream().anyMatch(x -> x.contains("brazier") && x.contains("not standing")));
        check("a gate with no brazier is reported", bad.stream().anyMatch(x -> x.contains("has no brazier")));
        check("a wisp on the spawn is reported", bad.stream().anyMatch(x -> x.contains("within reach of the spawn")));
        String err;
        try {
            LevelFile.parse("t", List.of("name T", "size 10 10", "spawn 1 1", "wisp 1 2 3", "gate 1 1 1 1 a?b"));
            err = "";
        } catch (LevelFile.LevelException e) {
            err = e.getMessage();
        }
        check("malformed wisp and gate lines are errors", err.contains("t:4") && err.contains("t:5"));
    }

    // --- level 6 -----------------------------------------------------------

    private static void testLevel6() {
        World w = playLevel6(true, true, false);
        check("scripted route completes level 6 in " + Math.round(w.levelTime() * 100) / 100.0 + "s (at "
                + Math.round(w.player.x()) + "," + Math.round(w.player.y()) + ")", w.isFinished() && w.deaths() == 0);
        check("it lights three braziers and douses one", count(w, WorldEvent.BrazierChanged.class) == 4);
        check("it pops four wisps", count(w, WorldEvent.WispPopped.class) == 4);
        check("it lights the three lanterns", count(w, WorldEvent.CheckpointReached.class) == 3);
        check("the main route doesn't take the pearl", !w.carryingPearl());

        World noForms = playLevel6(false, true, false);
        check("without switching forms the first gate stays shut (stuck at x="
                + Math.round(noForms.player.x()) + ")", !noForms.isFinished() && noForms.player.x() < 800);
        World noSlam = playLevel6(true, false, false);
        check("without slamming the wisps the first void can't be crossed",
                noSlam.isDead() && noSlam.player.x() < 2400);
        World pearl = playLevel6(true, true, true);
        check("popping the patrolling wisp at the top of its path reaches the pearl",
                pearl.isFinished() && pearl.carryingPearl());
        double keep = pearlBeat;
        pearlBeat = keep + 1.2; // half a period out: the wisp is at the bottom
        World offBeat = playLevel6(true, true, true);
        pearlBeat = keep;
        check("popping it at the bottom of its path doesn't", !offBeat.carryingPearl());
    }

    /** Print the bot's progress (for tuning). */
    static boolean trace = false;
    /**
     * For the pearl: jump off ledge C when the world clock is this many
     * seconds past a multiple of the patrolling wisp's 2.4 s period, so the
     * route meets it at the top of its path.
     */
    static double pearlBeat = 1.2;

    /**
     * Scripted route through level 6 (The Ember Gallery) at 60 Hz.
     * {@code useForms}: switch forms at the braziers (without it the gates
     * stay shut); {@code slam}: slam onto the wisps (without it the voids
     * can't be crossed); {@code getPearl}: time the patrolling wisp's pop at
     * the top of its path for the pearl above it.
     */
    static World playLevel6(boolean useForms, boolean slam, boolean getPearl) {
        World w = Level.build(5);
        Player p = w.player;
        int phase = 0, timer = 0;
        int lastPhase = -1;
        for (int i = 0; i < 90 * 60 && !w.isFinished() && !w.isDead(); i++) {
            World.Input in = w.input();
            in.move(0);
            in.holdUp(false);
            in.holdDown(false);
            double x = p.x(), y = p.y();
            boolean fire = p.form() == Player.Form.FIRE;
            switch (phase) {
                case 0 -> { // A: become the fireball, light brazier a, through the gate, into the lava
                    if (useForms && !fire) in.pressForm();
                    in.move(1);
                    if (p.inWater() && x > 1000) phase = 1;
                }
                case 1 -> { // swim the lava pit, burst out onto ledge B
                    in.move(1);
                    in.holdUp(true);
                    if (p.onGround() && x > 1490) phase = 2;
                }
                case 2 -> { // B: water ball, douse brazier b, through the gate
                    if (useForms && fire && p.onGround()) in.pressForm();
                    in.move(1);
                    if (p.onGround() && x >= 1970) { in.pressJump(); phase = 3; timer = 0; }
                }
                case 3 -> { if (wispHop(w, in, 0, slam, 2400)) phase = 4; } // C: slam the wisp, bounce, dash
                case 4 -> { // ledge C to the wide void's edge (for the pearl, wait for the wisp's beat)
                    in.move(x < 2775 ? 1 : 0);
                    boolean onBeat = !getPearl
                            || Math.floorMod(Math.round((w.clock() - pearlBeat) * 60), 144) == 0;
                    if (p.onGround() && x >= 2775 && onBeat) { in.pressJump(); phase = 5; }
                }
                case 5 -> { if (wispHop(w, in, 1, slam, 0)) phase = 6; }
                case 6 -> { if (wispHop(w, in, 2, slam, 3440, getPearl)) phase = 9; }
                case 9 -> { // ledge D: fireball, light the first 'e' brazier, jump at the wisp
                    if (useForms && !fire && p.onGround()) in.pressForm();
                    in.move(x < 3790 ? 1 : 0);
                    if (p.onGround() && x >= 3790 && Math.abs(p.vx()) < 30) { in.pressJump(); phase = 10; timer = 0; }
                }
                case 10 -> { // slam onto the wisp, bounce up to the shelf
                    timer++;
                    in.move(x < 3878 ? 1 : x > 3884 ? -1 : 0);
                    if (slam && timer > 10 && p.vy() > -200 && !p.slamming() && count(w, WorldEvent.WispPopped.class) < 4
                            && y < 900) in.pressSlam();
                    if (count(w, WorldEvent.WispPopped.class) >= (slam ? 4 : 99)) phase = 11;
                    if (p.onGround() && timer > 30) phase = 9;
                }
                case 11 -> { // drift onto the shelf, light the second brazier
                    in.move(1);
                    if (p.onGround() && y < 800) phase = 12;
                }
                default -> in.move(1); // off the shelf, through the gate, to the flag
            }
            if (trace && phase != lastPhase) {
                System.out.printf("  t=%.2f phase %d at (%.0f, %.0f)%n", w.levelTime(), phase, x, y);
                lastPhase = phase;
            }
            step(w, DT);
            CollisionTest.afterRouteStep.accept(w);
        }
        if (trace) System.out.printf("  end t=%.2f at (%.0f, %.0f) dead=%s finished=%s%n",
                w.levelTime(), p.x(), p.y(), w.isDead(), w.isFinished());
        return w;
    }

    /**
     * One hop: steer to above wisp {@code index} and slam onto it; once it
     * has popped, steer right and dash near the top of the bounce. True once
     * this wisp has been popped and the player is past it (on the ground
     * beyond {@code landX}, or with landX 0, once the bounce's dash is spent).
     */
    private static boolean wispHop(World w, World.Input in, int index, boolean slam, double landX) {
        return wispHop(w, in, index, slam, landX, false);
    }

    /** As above; {@code straightUp}: rise straight off the bounce before steering on (the pearl). */
    private static boolean wispHop(World w, World.Input in, int index, boolean slam, double landX,
                                   boolean straightUp) {
        Player p = w.player;
        Wisp target = w.wisps().get(index);
        if (count(w, WorldEvent.WispPopped.class) <= index) {
            double dx = target.x() - p.x();
            in.move(Math.abs(dx) < 6 ? 0 : dx > 0 ? 1 : -1);
            if (slam && !p.slamming() && p.slamReady() && Math.abs(dx) < 34 && p.y() < target.y() - 40
                    && p.vy() > -300) {
                in.pressSlam();
            }
            return false;
        }
        if (straightUp && p.vy() < -40) return false; // hold still and rise
        in.move(1);
        if (p.vy() > -120 && p.dashReady() && !p.dashing()) in.pressDash();
        if (landX == 0) return !p.dashReady() && !p.dashing(); // chained: on once the dash is spent
        return p.onGround() && p.x() >= landX;
    }

    // --- level 7 -----------------------------------------------------------

    private static void testLevel7() {
        World w = playLevel7(true, true, false);
        check("scripted route completes level 7 in " + Math.round(w.levelTime() * 100) / 100.0 + "s (at "
                + Math.round(w.player.x()) + "," + Math.round(w.player.y()) + ")", w.isFinished() && w.deaths() == 0);
        check("it lights two braziers and douses one", count(w, WorldEvent.BrazierChanged.class) == 3);
        check("it pops the river's two wisps", count(w, WorldEvent.WispPopped.class) == 2);
        check("it lights the three lanterns", count(w, WorldEvent.CheckpointReached.class) == 3);
        check("the main route doesn't take the pearl", !w.carryingPearl());
        check("the route beats silver (par " + w.par() + "s)",
                Settings.medal(w.levelTime(), w.par()).compareTo(Settings.Medal.SILVER) >= 0);

        World noForms = playLevel7(false, true, false);
        check("without switching forms the water ball boils in the basin",
                noForms.isDead() && noForms.deathCause() == World.DeathCause.BOILED && noForms.player.x() < 900);
        World noSlam = playLevel7(true, false, false);
        check("without slamming the wisps the river can't be crossed",
                !noSlam.isFinished() && noSlam.player.x() < 2540);
        World pearl = playLevel7(true, true, true);
        check("bouncing off the wisp over the vault's roof gets the pearl to the flag",
                pearl.isFinished() && pearl.carryingPearl() && pearl.deaths() == 0);

        // The pearl: a plain jump from the vault's roof peaks short of it.
        World roof = Level.build(6);
        roof.player.setX(3700);
        roof.player.setY(860);
        step(roof, DT);
        double topY = roof.player.top();
        roof.input().pressJump();
        for (int i = 0; i < 90; i++) {
            step(roof, DT);
            topY = Math.min(topY, roof.player.top());
        }
        Pearl pl = roof.pearls().get(0);
        check("a plain jump from the vault's roof peaks short of the pearl ("
                + Math.round(topY) + " vs " + Math.round(pl.centerY() + Pearl.RADIUS) + ")",
                topY > pl.centerY() + Pearl.RADIUS + 10);

        // The geyser only reaches the shelf from its foot: dropped in from
        // the top it gives a normal burst, short of the shelf.
        World top = Level.build(6);
        top.player.setForm(Player.Form.FIRE);
        top.player.setX(980);
        top.player.setY(960);
        boolean shelf = false;
        for (int i = 0; i < 240 && !top.isDead(); i++) {
            top.input().holdUp(true);
            top.input().move(top.player.y() < 780 ? 1 : 0);
            step(top, DT);
            if (top.player.onGround() && top.player.y() < 780) shelf = true;
        }
        check("dropped into the geyser from above, it falls short of the shelf", !shelf && !top.isDead());

        // The ember river: a fireball that falls in is swept back to ledge A
        // and can climb out there (staying under until it's past the first
        // wisp), but can't climb out onto ledge B.
        World back = Level.build(6);
        back.player.setForm(Player.Form.FIRE);
        back.player.setX(2400);
        back.player.setY(1200);
        for (int i = 0; i < 8 * 60 && !back.isDead(); i++) {
            back.input().holdUp(back.player.x() < 1960);
            back.input().move(-1);
            step(back, DT);
        }
        check("a fireball in the river is swept back and climbs out onto ledge A (at "
                + Math.round(back.player.x()) + "," + Math.round(back.player.y()) + ")",
                !back.isDead() && back.player.onGround() && back.player.x() < 1900 && back.player.y() < 1000);
        World far = Level.build(6);
        far.player.setForm(Player.Form.FIRE);
        far.player.setX(2500);
        far.player.setY(1150);
        boolean onB = false;
        for (int i = 0; i < 8 * 60 && !far.isDead(); i++) {
            far.input().holdUp(true);
            far.input().move(1);
            if (i % 30 == 0) far.input().pressDash();
            step(far, DT);
            if (far.player.onGround() && far.player.x() > 2540) onB = true;
        }
        check("bursting out of the river can't reach ledge B", !onB && !far.isDead());
    }

    /**
     * Drive level 7 (The Eternal Hearth) at 60 Hz: ride the lava geyser to
     * the shelf's brazier, hop the two wisps over the ember river, douse the
     * dark gate's brazier, weave the vault's rapids into the water geyser,
     * then relight the flag's brazier. {@code useForms}: switch forms (without
     * it the geyser kills the water ball); {@code slam}: slam onto the river's
     * wisps; {@code getPearl}: first detour over the vault's roof for the pearl.
     */
    static World playLevel7(boolean useForms, boolean slam, boolean getPearl) {
        World w = Level.build(6);
        Player p = w.player;
        int phase = 0, timer = 0;
        int lastPhase = -1;
        for (int i = 0; i < 120 * 60 && !w.isFinished() && !w.isDead(); i++) {
            World.Input in = w.input();
            in.move(0);
            in.holdUp(false);
            in.holdDown(false);
            double x = p.x(), y = p.y();
            boolean fire = p.form() == Player.Form.FIRE;
            switch (phase) {
                case 0 -> { // A: fireball, into the lava basin
                    if (useForms && !fire) in.pressForm();
                    in.move(1);
                    if (p.inWater()) phase = 1;
                }
                case 1 -> { // dive, and swim under the pillar into the geyser's foot
                    in.holdDown(x < 880);
                    in.move(y > 1320 ? 1 : 0);
                    if (x > 925) phase = 2;
                }
                case 2 -> { // ride it up, drift onto the shelf
                    in.holdUp(true);
                    in.move(y < 750 ? 1 : 0);
                    if (p.onGround() && y < 780) phase = 3;
                }
                case 3 -> { // light brazier a, drop to ledge A, through the gate to the river
                    in.move(x < 1878 ? 1 : 0);
                    if (p.onGround() && x >= 1878 && Math.abs(p.vx()) < 30) { in.pressJump(); phase = 4; }
                }
                case 4 -> { if (wispHop(w, in, 0, slam, 0)) phase = 9; }
                case 9 -> { if (wispHop(w, in, 1, slam, 2540)) phase = getPearl ? 20 : 5; }
                case 5 -> { // B: water ball, douse brazier c, through the gate, into the vault
                    if (useForms && fire && p.onGround()) in.pressForm();
                    in.move(1);
                    if (p.inWater()) phase = 6;
                }
                case 6 -> { // C: under the first wisp, over the second, into the geyser
                    double want = x < 3840 ? 1110 : x < 4180 ? 965 : 1020;
                    boolean there = Math.abs(y - want) < 25;
                    in.holdUp(y > want + 5);
                    in.holdDown(y < want - 5);
                    in.move(there || x > 4180 ? 1 : 0);
                    if (x > 4515) phase = 7;
                }
                case 7 -> { // up the geyser onto ledge D
                    in.holdUp(true);
                    in.move(y < 510 ? 1 : 0);
                    if (p.onGround() && y < 540) phase = 8;
                }
                case 8 -> { // D: fireball, light brazier f, to the flag
                    if (useForms && !fire) in.pressForm();
                    in.move(1);
                }
                case 20 -> { // pearl: douse brazier c, to the vault's mouth, jump onto its roof
                    if (useForms && fire && p.onGround()) in.pressForm();
                    in.move(x < 3275 ? 1 : 0);
                    if (p.onGround() && x >= 3275 && Math.abs(p.vx()) < 30) { in.pressJump(); phase = 21; timer = 0; }
                }
                case 21 -> { // along the roof to just short of the wisp, then jump at it
                    in.move(x < 3790 ? 1 : 0);
                    if (p.onGround() && x >= 3790 && Math.abs(p.vx()) < 30) { in.pressJump(); phase = 22; }
                }
                case 22 -> { // slam onto it from above, rise straight up through the pearl
                    Wisp target = w.wisps().get(4);
                    if (!target.popped()) {
                        double dx = target.x() - x;
                        in.move(Math.abs(dx) < 6 ? 0 : dx > 0 ? 1 : -1);
                        if (!p.slamming() && Math.abs(dx) < 30 && p.vy() > -150) in.pressSlam();
                    } else if (w.carryingPearl() && p.onGround()) {
                        phase = 23;
                    }
                }
                case 23 -> { // back along the roof and down into the vault's mouth
                    in.move(-1);
                    if (x < 3380) phase = 5;
                }
                default -> { }
            }
            if (trace && phase != lastPhase) {
                System.out.printf("  t=%.2f phase %d at (%.0f, %.0f)%n", w.levelTime(), phase, x, y);
                lastPhase = phase;
            }
            step(w, DT);
            CollisionTest.afterRouteStep.accept(w);
        }
        if (trace) System.out.printf("  end t=%.2f at (%.0f, %.0f) dead=%s finished=%s cause=%s%n",
                w.levelTime(), p.x(), p.y(), w.isDead(), w.isFinished(), w.deathCause());
        return w;
    }

    // --- helpers -------------------------------------------------------------

    static void check(String name, boolean condition) {
        if (condition) {
            passed++;
            System.out.println("  PASS  " + name);
        } else {
            failed++;
            System.out.println("  FAIL  " + name);
        }
    }
}
