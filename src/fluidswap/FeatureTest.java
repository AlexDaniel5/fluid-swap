package fluidswap;

import static fluidswap.CollisionTest.count;
import static fluidswap.CollisionTest.step;

import java.util.List;

/**
 * Headless tests for the newer systems: checkpoints and the death count,
 * ghosts and medals, wisps, braziers and gates and their sigils, and the
 * game loop's frame clock. (The level routes are in {@link RouteTest}.) Run with:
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
        testUrchinDeathAtCheckpointKeepsRun();
        testEveryDeathCostsTheSame();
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
        testMendedSlabsKeepTheirPlace();
        testFingerprintSurvivesARun();
        testRestartKeepsTheGhost();
        testGhostOfARealRoute();
        testGhostsOfOtherLayoutsAreKept();
        testRecordsBelongToALayout();
        testRecordsOfAnUnreadableLevel();
        testImportOfOldRecords();
        testImportIsHarmlessToRepeat();
        testTipsInLevelFiles();
        testTipsAreNotPartOfTheLayout();
        testTipFollowsThePlayer();
        testRoutesMeetEveryTip();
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
        testSigils();
        testFrameClock();
        testNewKeywordsInFiles();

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

    private static void testUrchinDeathAtCheckpointKeepsRun() {
        World w = urchinCorridor();
        w.input().move(1);
        for (int i = 0; i < 1200 && !w.isDead(); i++) step(w, DT);
        check("the urchin kills past the lantern", w.isDead() && w.deathCause() == World.DeathCause.URCHIN);
        double t = w.levelTime();
        w.input().move(0);
        run(w, World.DEATH_DURATION + 0.1);
        check("the respawn is at the lantern, with nothing to press", !w.isDead() && w.player.x() == 600);
        check("the run's clock keeps running (" + t + " -> " + w.levelTime() + ")", w.levelTime() > t);
        check("and its death count", w.deaths() == 1);
    }

    /** Whatever kills you, you are back after the same wait, and it costs the run the same time. */
    private static void testEveryDeathCostsTheSame() {
        for (World.DeathCause cause : World.DeathCause.values()) {
            World w = deadlyWorld(cause);
            for (int i = 0; i < 1200 && !w.isDead(); i++) step(w, DT);
            double atDeath = w.levelTime();
            boolean right = w.isDead() && w.deathCause() == cause;
            w.input().move(0);
            int steps = 0;
            while (w.isDead() && steps < 1200) {
                step(w, DT);
                steps++;
            }
            double cost = w.levelTime() - atDeath;
            check(cause + ": back by itself after " + Math.round(cost * 100) / 100.0 + " s, all of it on the clock",
                    right && Math.abs(cost - World.DEATH_DURATION) < 2 * DT && Math.abs(steps * DT - cost) < 1e-6);
        }
    }

    /** A corridor where walking right ends in {@code cause}. */
    private static World deadlyWorld(World.DeathCause cause) {
        World w = new World(new Player(100, 480, 20));
        Block floor = new Block(0, 500, 600, 60, Block.Type.SOLID);
        w.addBlock(floor);
        switch (cause) {
            case PIT -> w.addHazard(new Hazard(600, 900, 2000, 200));
            case URCHIN -> w.addUrchin(Urchin.restingOn(floor, 400, 18, 14));
            case WISP -> w.addWisp(Wisp.hovering(400, 480));
            case BOILED -> w.addWater(new Water(600, 500, 2000, 400, 0, 0, Water.Kind.LAVA));
            case DOUSED -> {
                w.addWater(new Water(600, 500, 2000, 400));
                w.input().pressForm(); // the fireball
            }
        }
        w.input().move(1);
        return w;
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
        World l2 = RouteTest.playLevel2(true, 60);
        check("level 2's route lights its lantern", l2.isFinished() && l2.activeCheckpoint() != null);
        World l3 = RouteTest.playLevel3(true, true);
        check("level 3's route ends on its last lantern", l3.isFinished() && l3.activeCheckpoint() == l3.checkpoints().get(1));
        World l4 = RouteTest.playLevel4(true);
        check("level 4's route ends on its last lantern", l4.isFinished() && l4.activeCheckpoint() == l4.checkpoints().get(1));
        World l5 = RouteTest.playLevel5(4, true, false);
        check("level 5's route lights its lantern", l5.isFinished() && l5.activeCheckpoint() != null);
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

    /** A slab smashed from the middle of the list goes back where it was, on a respawn and on a restart. */
    private static void testMendedSlabsKeepTheirPlace() {
        World w = new World(new Player(100, 300, 20));
        w.addBlock(new Block(0, 500, 300, 40, Block.Type.CRACKED));
        w.addBlock(new Block(0, 650, 300, 40, Block.Type.CRACKED));
        w.addBlock(new Block(400, 500, 300, 40, Block.Type.SOLID));
        w.addHazard(new Hazard(0, 900, 300, 200));
        List<Block> built = List.copyOf(w.blocks());
        w.input().pressSlam();
        run(w, 1);
        check("one slam smashes both slabs and falls into the pit", w.isDead() && w.blocks().size() == 1);
        check("the level's layout still lists them", w.layoutBlocks().equals(built));
        run(w, World.DEATH_DURATION);
        check("a respawn mends them in their old order", !w.isDead() && w.blocks().equals(built));
        w.input().pressSlam();
        run(w, 0.5);
        check("they smash again", w.blocks().size() == 1);
        w.restart();
        check("a restart mends them in their old order", w.blocks().equals(built));
    }

    /** The main route through level {@code n} (0-based). */
    private static World playRoute(int n) {
        return switch (n) {
            case 0 -> RouteTest.playLevel1(false, true);
            case 1 -> RouteTest.playLevel2(true, 60);
            case 2 -> RouteTest.playLevel3(true, true);
            case 3 -> RouteTest.playLevel4(true);
            case 4 -> RouteTest.playLevel5(4, true, false);
            case 5 -> RouteTest.playLevel6(true, true, false);
            case 6 -> RouteTest.playLevel7(true, true, false);
            default -> throw new IllegalArgumentException("no route for level " + (n + 1));
        };
    }

    /**
     * Nothing done in a run changes the level's fingerprint: not smashing
     * slabs, lighting braziers or popping wisps, nor the restart after.
     * (Levels 3 and 5 used to come back from a restart with another one.)
     */
    private static void testFingerprintSurvivesARun() {
        for (int n = 0; n < Level.COUNT; n++) {
            long fp = Level.fingerprint(Level.build(n));
            World w = playRoute(n);
            boolean after = w.isFinished() && Level.fingerprint(w) == fp;
            w.restart();
            check("level " + (n + 1) + " has the same fingerprint after a run, and after a restart",
                    after && Level.fingerprint(w) == fp);
        }
    }

    /**
     * Finish level 3 (or 5), smash its slabs, and choose Restart level: the
     * best ghost must still be there, a slower run mustn't replace it, and
     * the next session must find it.
     */
    private static void testRestartKeepsTheGhost() {
        for (int n : new int[] {2, 4}) {
            java.nio.file.Path dir = tempDir("fsrestart");
            GhostStore ghosts = GhostStore.at(dir);
            long fp = Level.fingerprint(Level.build(n));
            ghosts.offer(n, ghostOf(fp, 10));
            World w = playRoute(n);
            check("level " + (n + 1) + "'s route smashes slabs", w.blocks().size() < w.layoutBlocks().size());
            w.restart();
            long restarted = Level.fingerprint(w); // what the panel records the new run under
            Ghost g = ghosts.best(n, restarted);
            check("level " + (n + 1) + ": the ghost still races after a restart", g != null && g.time() == 10);
            check("... a slower run doesn't replace it", !ghosts.offer(n, ghostOf(restarted, 30)));
            Ghost next = GhostStore.at(dir).best(n, fp);
            check("... and the next session finds it", next != null && next.time() == 10);
            deleteAll(dir);
        }
    }

    static java.nio.file.Path tempDir(String prefix) {
        try {
            return java.nio.file.Files.createTempDirectory(prefix);
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    /** Delete a test's own temporary folder of plain files. */
    static void deleteAll(java.nio.file.Path dir) {
        try (var files = java.nio.file.Files.list(dir)) {
            files.forEach(f -> f.toFile().delete());
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        dir.toFile().delete();
    }

    private static void testGhostOfARealRoute() {
        World fresh = Level.build(1);
        long fp = Level.fingerprint(fresh);
        Ghost.Recorder[] rec = {null};
        RouteTest.afterRouteStep = w -> {
            if (rec[0] == null) rec[0] = new Ghost.Recorder(fp, w.checkpoints().size());
            rec[0].sample(w);
        };
        World w;
        try {
            w = RouteTest.playLevel2(true, 60);
        } finally {
            RouteTest.afterRouteStep = x -> { };
        }
        Ghost g = rec[0].finish(w, w.levelTime());
        Ghost.Pose end = g.at(w.levelTime());
        check("level 2's route records a ghost that ends at the flag",
                w.isFinished() && Math.hypot(end.x() - w.player.x(), end.y() - w.player.y()) < 1);
        check("a real level's fingerprint is stable", Level.fingerprint(Level.build(1)) == fp);
    }

    // --- best times and pearls, per layout ------------------------------------

    /** A preferences store that lives in memory, so the tests never touch the player's own. */
    static final class MemoryPrefs extends java.util.prefs.AbstractPreferences {
        final java.util.Map<String, String> entries = new java.util.TreeMap<>();

        MemoryPrefs() { super(null, ""); }

        @Override protected void putSpi(String key, String value) { entries.put(key, value); }
        @Override protected String getSpi(String key) { return entries.get(key); }
        @Override protected void removeSpi(String key) { entries.remove(key); }
        @Override protected void removeNodeSpi() { entries.clear(); }
        @Override protected String[] keysSpi() { return entries.keySet().toArray(new String[0]); }
        @Override protected String[] childrenNamesSpi() { return new String[0]; }
        @Override protected java.util.prefs.AbstractPreferences childSpi(String name) { throw new UnsupportedOperationException(); }
        @Override protected void syncSpi() { }
        @Override protected void flushSpi() { }
    }

    /** The ghost of a layout that has been and gone, saved the old way, survives a new layout's ghost. */
    private static void testGhostsOfOtherLayoutsAreKept() {
        java.nio.file.Path dir = tempDir("fslayouts");
        writeOldGhost(dir, 3, ghostOf(7, 12));
        GhostStore a = GhostStore.at(dir);
        check("an older version's ghost file is still found", a.best(2, 7) != null && a.best(2, 7).time() == 12);
        check("... but not for another layout", a.best(2, 8) == null);
        a.offer(2, ghostOf(8, 20));
        a.offer(2, ghostOf(7, 11));
        GhostStore b = GhostStore.at(dir);
        check("each layout keeps its own ghost next session", b.best(2, 8).time() == 20 && b.best(2, 7).time() == 11);
        java.nio.file.Path old = dir.resolve("level3.ghost");
        try (var in = new java.io.DataInputStream(java.nio.file.Files.newInputStream(old))) {
            check("the older version's file is left as it was", Ghost.read(in).time() == 12);
        } catch (java.io.IOException e) {
            check("the older version's file is left as it was (" + e + ")", false);
        }
        deleteAll(dir);
    }

    /** Save {@code g} where versions before per-layout ghosts did. */
    static void writeOldGhost(java.nio.file.Path dir, int level, Ghost g) {
        try (var out = new java.io.DataOutputStream(
                java.nio.file.Files.newOutputStream(dir.resolve("level" + level + ".ghost")))) {
            g.write(out);
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    private static void testRecordsBelongToALayout() {
        MemoryPrefs store = new MemoryPrefs();
        long[] layout = {0xaaaL};
        Settings s = Settings.at(store, i -> layout[0]);
        s.recordTime(0, 5.08);
        s.recordPearl(0);
        check("a fresh level has no record elsewhere", !s.finishedOnlyOnAnotherLayout(1));

        layout[0] = 0xbbbL; // the level is rebuilt
        check("a rebuilt level starts with no best time and no pearl", s.bestTime(0) < 0 && !s.pearlFound(0));
        check("... and says it was finished before it changed", s.finishedOnlyOnAnotherLayout(0));
        check("a slower run on the new layout is a new best", s.recordTime(0, 14) && s.bestTime(0) == 14);
        check("... after which nothing needs saying", !s.finishedOnlyOnAnotherLayout(0));
        check("the new pearl counts as a first find", s.recordPearl(0) && s.pearlFound(0));

        layout[0] = 0xaaaL; // and put back as it was
        Settings next = Settings.at(store, i -> layout[0]);
        check("the old layout's records are still there, next session too",
                s.bestTime(0) == 5.08 && next.bestTime(0) == 5.08 && next.pearlFound(0));
        check("levels 1 and 11 don't share records", next.bestTime(10) < 0 && !next.finishedOnlyOnAnotherLayout(10));
        next.recordTime(10, 9);
        layout[0] = 0xcccL;
        check("... nor does level 11's old record count as level 1's",
                Settings.at(store, i -> layout[0]).finishedOnlyOnAnotherLayout(10));
    }

    private static void testRecordsOfAnUnreadableLevel() {
        MemoryPrefs store = new MemoryPrefs();
        Settings s = Settings.at(store, i -> Level.NO_LAYOUT);
        check("a level whose file can't be read has no records and takes none", s.bestTime(0) < 0
                && !s.pearlFound(0) && !s.recordTime(0, 5) && !s.recordPearl(0)
                && !s.finishedOnlyOnAnotherLayout(0) && store.entries.isEmpty());
    }

    /**
     * A real save from before records were per layout (levels 1-5 since
     * rebuilt, 6 not): only what is certainly of the current layouts comes over.
     */
    private static void testImportOfOldRecords() {
        MemoryPrefs store = new MemoryPrefs();
        long[] oldBests = {5083, 15417, 37950, 36583, 65383, 71750};
        for (int i = 0; i < oldBests.length; i++) store.putLong("best.lvl" + (i + 1), oldBests[i]);
        for (int i = 1; i <= 6; i++) store.putBoolean("pearl.lvl" + i, true);
        java.util.Map<String, String> before = new java.util.TreeMap<>(store.entries);
        java.nio.file.Path dir = tempDir("fsimport");
        writeOldGhost(dir, 1, ghostOf(0x0b489701L, 9.783));             // rebuilt since
        writeOldGhost(dir, 2, ghostOf(0xdc547ee8L, 18.2));              // run on the layout it has now
        writeOldGhost(dir, 6, ghostOf(0x39c38a93L, 71.75));
        long[] now = {0xbad92796L, 0xdc547ee8L, 0xa05f8543L, 0xeec44c2cL, 0x81778741L, 0x39c38a93L, 0x2b7fae17L};

        Settings s = Settings.at(store, i -> now[i]);
        s.importOldRecords(now.length, GhostStore.at(dir));
        check("a best from before level 1 was rebuilt isn't its best now", s.bestTime(0) < 0);
        check("... so no gold is shown for it", Settings.medal(s.bestTime(0), 12) == Settings.Medal.NONE);
        check("... nor its old pearl, and the menu can say why", !s.pearlFound(0) && s.finishedOnlyOnAnotherLayout(0));
        check("a ghost run on the current layout proves its own time, not the older best", s.bestTime(1) == 18.2);
        check("levels 3-5 start afresh too", s.bestTime(2) < 0 && s.bestTime(3) < 0 && s.bestTime(4) < 0);
        check("level 6 was never rebuilt: its best and pearl come over", s.bestTime(5) == 71.75 && s.pearlFound(5));
        check("level 7 was never finished, and still isn't", s.bestTime(6) < 0 && !s.finishedOnlyOnAnotherLayout(6));
        check("any run on the new level 1 is a new best", s.recordTime(0, 30));
        check("the old entries are all still there, unchanged",
                store.entries.entrySet().containsAll(before.entrySet()));
        deleteAll(dir);

        MemoryPrefs noGhosts = new MemoryPrefs();
        noGhosts.putLong("best.lvl7", 40_000);
        Settings t = Settings.at(noGhosts, i -> now[i]);
        t.importOldRecords(now.length, GhostStore.memoryOnly());
        check("level 7's old best comes over even with no ghost to prove it", t.bestTime(6) == 40);
    }

    private static void testImportIsHarmlessToRepeat() {
        MemoryPrefs store = new MemoryPrefs();
        store.putLong("best.lvl6", 71_750);
        GhostStore none = GhostStore.memoryOnly();
        Settings s = Settings.at(store, i -> 0x39c38a93L);
        s.importOldRecords(6, none);
        s.recordTime(5, 50);
        Settings next = Settings.at(store, i -> 0x39c38a93L);
        next.importOldRecords(6, none);
        check("importing again next session doesn't undo a better time", next.bestTime(5) == 50);
        store.putLong("best.lvl6", 45_000); // an older version of the game was played in between
        next.importOldRecords(6, none);
        check("a better time set in an older version comes over", next.bestTime(5) == 45);
    }

    // --- tips -------------------------------------------------------------------

    private static final java.util.List<String> TIP_BASE = java.util.List.of("name T", "size 2000 1000", "spawn 100 480",
            "block 0 500 2000 60 solid", "finish 1800 400 100 110");

    private static World level(String... more) {
        java.util.List<String> text = new java.util.ArrayList<>(TIP_BASE);
        text.addAll(java.util.List.of(more));
        return LevelFile.parse("t", text).world();
    }

    private static String errorFrom(String line) {
        try {
            level(line);
            return "";
        } catch (LevelFile.LevelException e) {
            return e.getMessage();
        }
    }

    private static void testTipsInLevelFiles() {
        World w = level("hint 400 300 200 200  {jump} Jump, then {dash}  dash   # a comment");
        HintZone h = w.hints().get(0);
        check("a hint line is read, its text as written (" + h.text + ")", h.x == 400 && h.width == 200
                && h.text.equals("{jump} Jump, then {dash}  dash"));
        check("its text splits into words and keys", h.parts().size() == 4
                && h.parts().get(0).action() == Keymap.Action.JUMP && h.parts().get(1).words().equals("Jump, then")
                && h.parts().get(2).action() == Keymap.Action.DASH && h.parts().get(3).words().equals("dash"));
        String line = "hint 1 2 3 4 {switch} Go", once = LevelFile.format("T", level(line));
        check("format writes back '" + line + "'", once.contains(line + "\n")
                && LevelFile.format("T", LevelFile.parse("t", once.lines().toList()).world()).equals(once));
        check("mistakes are reported with the line", errorFrom("hint 1 2 3 4").contains("t:6: hint needs")
                && errorFrom("hint 1 2 3 4 Press {fire}").contains("'{fire}' isn't a control")
                && errorFrom("hint 1 2 3 4 Press {dash").contains("no '}'"));
        check("a tip outside the world is a layout problem",
                LevelValidator.validate(level("hint 5000 0 10 10 Lost")).stream().anyMatch(p -> p.startsWith("hint at")));
    }

    private static void testTipsAreNotPartOfTheLayout() {
        long plain = Level.fingerprint(level());
        check("tips leave the fingerprint, and so the records, alone",
                Level.fingerprint(level("hint 1 2 3 4 Hello")) == plain
                && Level.fingerprint(level("block 600 400 50 50 solid")) != plain);
    }

    private static void testTipFollowsThePlayer() {
        World w = level("hint 0 300 300 200 One", "hint 600 300 300 200 Two");
        Hud hud = new Hud(new Keymap(), new Padmap());
        hud.reset();
        hud.tickTip(w, DT);
        HintZone one = w.hints().get(0), two = w.hints().get(1);
        check("a tip shows in its zone", hud.tip() == one);
        w.player.setX(450);
        for (int i = 0; i < 30; i++) hud.tickTip(w, DT);
        check("it stays a moment after leaving", hud.tip() == one);
        for (int i = 0; i < 40; i++) hud.tickTip(w, DT);
        check("then goes", hud.tip() == null);
        w.player.setX(100);
        hud.tickTip(w, DT);
        w.player.setX(700);
        hud.tickTip(w, DT);
        check("the next zone's replaces it at once", hud.tip() == two);
        hud.reset();
        check("a new run starts with none", hud.tip() == null);
    }

    /** Played the way it's meant to be, each level shows all its tips. */
    private static void testRoutesMeetEveryTip() {
        for (int n = 0; n < Level.COUNT; n++) {
            java.util.Set<String> met = new java.util.HashSet<>();
            RouteTest.afterRouteStep = w -> {
                if (w.hintHere() != null) met.add(w.hintHere().text);
            };
            playRoute(n);
            RouteTest.afterRouteStep = w -> { };
            World w = Level.build(n);
            java.util.List<String> missed = w.hints().stream().map(h -> h.text).filter(t -> !met.contains(t)).toList();
            check("level " + (n + 1) + "'s route passes each of its " + w.hints().size() + " tips"
                    + (missed.isEmpty() ? "" : " (missed " + missed + ")"), missed.isEmpty());
            Hud hud = new Hud(new Keymap(), new Padmap());
            for (HintZone h : w.hints()) {
                int wide = Math.max(hud.tipWidth(h, false), hud.tipWidth(h, true));
                if (wide > 960) check("tip fits the narrowest interface: " + h.text + " (" + wide + ")", false);
            }
        }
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
        World routes = RouteTest.playLevel1(false, false);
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

    /**
     * Braziers and gates pair by a sigil, colour and shape: within each level
     * no two ids share one, the shapes differ in outline, and the colours stay
     * apart for normal vision and under simulated protanopia, deuteranopia and
     * tritanopia (Machado et al. 2009, full severity, compared in CIELAB).
     */
    private static void testSigils() {
        for (int n = 0; n < Level.COUNT; n++) {
            World w = Level.build(n);
            List<String> ids = Sigil.ids(w);
            java.util.Set<Integer> marks = new java.util.HashSet<>();
            for (String id : ids) marks.add(Sigil.index(w, id));
            check("level " + (n + 1) + ": each brazier/gate id has its own sigil ("
                    + ids.size() + " ids)", marks.size() == ids.size() && ids.size() <= Sigil.COUNT);
        }
        int fewest = Integer.MAX_VALUE;
        for (int a = 0; a < Sigil.COUNT; a++) {
            for (int b = a + 1; b < Sigil.COUNT; b++) {
                int diff = 0;
                for (int r = 0; r < Sigil.SIZE; r++) {
                    for (int c = 0; c < Sigil.SIZE; c++) {
                        if (Sigil.filled(a, c, r) != Sigil.filled(b, c, r)) diff++;
                    }
                }
                fewest = Math.min(fewest, diff);
            }
        }
        World many = gateWorld(true);
        for (int i = 0; i < Sigil.COUNT; i++) {
            many.addBrazier(new Brazier(100 + 60 * i, 500, "x" + i, false));
            many.addGate(new Gate(1000 + 60 * i, 300, 40, 200, "x" + i, true));
        }
        check("the validator refuses more brazier/gate ids than there are sigils",
                LevelValidator.validate(many).stream().anyMatch(p -> p.contains("sigils")));
        check("every two sigil shapes differ in at least 4 pixels (fewest " + fewest + ")", fewest >= 4);

        double[][][] sims = {
            {{1, 0, 0}, {0, 1, 0}, {0, 0, 1}},
            {{0.152286, 1.052583, -0.204868}, {0.114503, 0.786281, 0.099216}, {-0.003882, -0.048116, 1.051998}},
            {{0.367322, 0.860646, -0.227968}, {0.280085, 0.672501, 0.047413}, {-0.011820, 0.042940, 0.968881}},
            {{1.255528, -0.076749, -0.178779}, {-0.078411, 0.930809, 0.147602}, {0.004733, 0.691367, 0.303900}},
        };
        String[] names = {"normal vision", "protanopia", "deuteranopia", "tritanopia"};
        for (int s = 0; s < sims.length; s++) {
            double closest = Double.MAX_VALUE;
            for (int a = 0; a < Sigil.COUNT; a++) {
                for (int b = a + 1; b < Sigil.COUNT; b++) {
                    double[] la = lab(Sigil.color(a), sims[s]), lb = lab(Sigil.color(b), sims[s]);
                    closest = Math.min(closest, Math.sqrt(sq(la[0] - lb[0]) + sq(la[1] - lb[1]) + sq(la[2] - lb[2])));
                }
            }
            check(String.format("sigil colours stay apart under %s (closest pair dE %.1f >= 15)", names[s], closest),
                    closest >= 15);
        }
    }

    /**
     * The game loop's pacing: one step per on-time wake, none early, a late
     * wake catches up without shifting the schedule, a long stall runs at most
     * the cap and drops the rest, and the real sleep lands near its deadline.
     */
    private static void testFrameClock() {
        long ms = 1_000_000L;
        FrameClock fc = new FrameClock(1 / 60.0, 5);
        long t = 1_000 * ms;
        check("the first wake only starts the schedule", fc.stepsDue(t) == 0);
        long step = fc.nextDue() - t;
        check("steps are 1/60 s apart (" + step + " ns)", Math.abs(step - 16_666_667) <= 1);
        int total = 0, extra = 0;
        java.util.Random rng = new java.util.Random(5);
        for (int i = 1; i <= 600; i++) {
            long wake = t + i * step + rng.nextInt(3 * (int) ms); // up to 3 ms late
            int n = fc.stepsDue(wake);
            total += n;
            if (n != 1) extra++;
        }
        check("600 wakes, each up to 3 ms late, run one step each (" + total + " steps, " + extra + " not 1)",
                total == 600 && extra == 0);
        long due = fc.nextDue();
        check("a wake before the next step is due runs none", fc.stepsDue(due - ms) == 0);
        check("a wake 1.5 steps after a step fell due catches up 2 steps", fc.stepsDue(due + 3 * step / 2) == 2);
        check("... and keeps to the schedule (the next is due 1/2 step later)",
                Math.abs(fc.nextDue() - (due + 2 * step)) <= 1);
        long stall = fc.nextDue() + 1_000 * ms;
        check("a 1 s stall runs only the cap of 5 steps", fc.stepsDue(stall) == 5);
        check("... and drops the rest: the next step is a full step away",
                fc.nextDue() - stall == step && fc.stepsDue(stall + step) == 1);

        FrameClock real = new FrameClock(1 / 60.0, 5);
        long typical = Long.MAX_VALUE;
        try {
            // The median of 30 sleeps, and the best of three goes: another program
            // taking the processor makes some sleeps late, and says nothing about ours.
            for (int round = 0; round < 3 && typical >= 2 * ms; round++) {
                long[] late = new long[30];
                for (int i = 0; i < late.length; i++) {
                    long deadline = System.nanoTime() + 10 * ms;
                    real.sleepUntil(deadline);
                    late[i] = System.nanoTime() - deadline;
                }
                java.util.Arrays.sort(late);
                typical = Math.min(typical, late[late.length / 2]);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        check(String.format("sleeping to a deadline wakes close to it (typically %.2f ms late)",
                typical / (double) ms), typical < 2 * ms);
    }

    private static double sq(double v) { return v * v; }

    /** {@code c} as seen through the colour-vision matrix {@code m}, in CIELAB (D65). */
    private static double[] lab(java.awt.Color c, double[][] m) {
        double[] in = {c.getRed(), c.getGreen(), c.getBlue()};
        double[] lin = new double[3];
        for (int i = 0; i < 3; i++) {
            double v = in[i] / 255;
            lin[i] = v <= 0.04045 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4);
        }
        double[] rgb = new double[3];
        for (int i = 0; i < 3; i++) {
            rgb[i] = Math.max(0, Math.min(1, m[i][0] * lin[0] + m[i][1] * lin[1] + m[i][2] * lin[2]));
        }
        double x = (0.4124 * rgb[0] + 0.3576 * rgb[1] + 0.1805 * rgb[2]) / 0.95047;
        double y = 0.2126 * rgb[0] + 0.7152 * rgb[1] + 0.0722 * rgb[2];
        double z = (0.0193 * rgb[0] + 0.1192 * rgb[1] + 0.9505 * rgb[2]) / 1.08883;
        double fx = labF(x), fy = labF(y), fz = labF(z);
        return new double[] {116 * fy - 16, 500 * (fx - fy), 200 * (fy - fz)};
    }

    private static double labF(double t) {
        return t > 0.008856 ? Math.cbrt(t) : 7.787 * t + 16.0 / 116;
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

    // --- level 7 -----------------------------------------------------------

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
