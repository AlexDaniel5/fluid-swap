package fluidswap;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Headless tests for the sound system: the assets, the mixer (volume, mute,
 * cooldowns, voice caps, loops, failure modes) and the triggers (each game
 * event plays its sound exactly once, including over real level routes).
 * Needs no audio device. Run with:
 *   java -cp out fluidswap.AudioTest
 */
public final class AudioTest {

    private static int passed = 0;
    private static int failed = 0;
    private static final long MS = 1_000_000L;
    private static long now; // fake clock (ns) for cooldowns

    public static void main(String[] args) throws Exception {
        testEverySoundLoads();
        testAssetsAreClean();
        testLoopIsSeamless();
        testPlayProducesSound();
        testMuteSilences();
        testVolumeScalesOutput();
        testSettingsClamp();
        testCooldownDropsRetrigger();
        testPerSoundVoiceCap();
        testGlobalVoiceCap();
        testLoopStartsAndFadesOut();
        testStopAllSilences();
        testOutputNeverClips();
        testSilentModeQueuesNothing();
        testMissingFilesAreGraceful();
        testJumpAndLandingPlayOnce();
        testStandingStillIsQuiet();
        testUrchinDeathTollsOnce();
        testRetryStopsTollAndRespawns();
        testPitDeathThenRespawn();
        testLevelCompletePlaysOnce();
        testWrongLiquidDeaths();
        testWaterfallLoopStopsOnDeath();
        testLevel3RouteSounds();
        testPearlRouteSounds();
        testLevel4RouteSounds();
        testLevel2RouteSounds();
        testLevel5RouteSounds();
        testLevel6RouteSounds();
        testMusicThemes();
        testMusicIsDeterministic();
        testMusicCrossfadeIsSmooth();
        testMusicVolumes();
        testMusicFadesToSilence();
        testMusicIsCheap();

        System.out.printf("%n%d passed, %d failed%n", passed, failed);
        if (failed > 0) {
            System.exit(1);
        }
    }

    // ----------------------------------------------------------------- assets

    private static void testEverySoundLoads() {
        AudioManager a = offline();
        List<Sfx> missing = new ArrayList<>();
        for (Sfx s : Sfx.values()) {
            if (!a.hasSound(s)) missing.add(s);
        }
        check("every sound effect file loads (missing: " + missing + ")", missing.isEmpty());
    }

    private static void testAssetsAreClean() {
        AudioManager a = offline();
        List<String> bad = new ArrayList<>();
        for (Sfx s : Sfx.values()) {
            for (int i = 0; i < s.variants; i++) {
                float[] x = a.take(s, i);
                if (x == null) continue;
                double peak = 0;
                for (float v : x) peak = Math.max(peak, Math.abs(v));
                double secs = x.length / (double) AudioManager.RATE;
                boolean loop = s == Sfx.WATERFALL_LOOP;
                // Short, not clipped, and (one-shots) silent at both ends: no clicks.
                if (peak > 0.95 || peak < 0.1) bad.add(s.fileName(i) + " peak " + peak);
                if (secs > 4) bad.add(s.fileName(i) + " is " + secs + "s");
                if (!loop && (Math.abs(x[0]) > 0.01 || Math.abs(x[x.length - 1]) > 0.01)) {
                    bad.add(s.fileName(i) + " starts/ends with a click");
                }
            }
        }
        check("assets are short, unclipped and click-free " + bad, bad.isEmpty());
    }

    private static void testLoopIsSeamless() {
        float[] x = offline().take(Sfx.WATERFALL_LOOP, 0);
        // The wrap from the last sample to the first should be no bigger a
        // jump than a typical step inside the loop.
        double maxStep = 0;
        for (int i = 1; i < x.length; i++) maxStep = Math.max(maxStep, Math.abs(x[i] - x[i - 1]));
        double wrap = Math.abs(x[0] - x[x.length - 1]);
        check("waterfall loop wraps seamlessly (wrap " + round(wrap) + " vs max step " + round(maxStep) + ")",
                wrap <= maxStep);
    }

    // ------------------------------------------------------------------ mixer

    private static void testPlayProducesSound() {
        AudioManager a = offline();
        check("play is accepted", a.play(Sfx.UI_SELECT, 1, 1));
        check("a played sound reaches the output", rms(render(a, 0.1)) > 0.005);
        render(a, 1.0);
        check("a one-shot ends and frees its voice", a.voiceCount() == 0);
    }

    private static void testMuteSilences() {
        AudioManager a = offline();
        a.setMuted(true);
        a.play(Sfx.LEVEL_COMPLETE);
        render(a, 0.01); // one block to ramp down
        check("mute silences the output", peak(render(a, 0.2)) == 0);
        a.setMuted(false);
        check("unmuting brings the sound back", rms(render(a, 0.2)) > 0.005);
    }

    private static void testVolumeScalesOutput() {
        double full = level(10, 10), half = level(5, 10), sfxHalf = level(10, 5);
        // Steps are squared: 50% is a quarter of the amplitude (-12 dB).
        check("master 50% is about a quarter of full (ratio " + round(half / full) + ")",
                Math.abs(half / full - 0.25) < 0.02);
        check("effects 50% scales the same way (ratio " + round(sfxHalf / full) + ")",
                Math.abs(sfxHalf / full - 0.25) < 0.02);
        check("master 0 is silent", level(0, 10) == 0);
        check("effects 0 is silent", level(10, 0) == 0);
    }

    private static double level(int master, int sfx) {
        AudioManager a = offline();
        a.setMasterStep(master);
        a.setSfxStep(sfx);
        a.play(Sfx.UI_SELECT, 1, 1); // no pitch jitter: identical every time
        return rms(render(a, 0.3));
    }

    private static void testSettingsClamp() {
        AudioManager a = offline();
        a.setMasterStep(99);
        a.setSfxStep(-4);
        check("volume steps clamp to 0..10", a.masterStep() == 10 && a.sfxStep() == 0);
    }

    private static void testCooldownDropsRetrigger() {
        AudioManager a = offline();
        check("first landing plays", a.play(Sfx.LAND, 1, 1));
        now += 10 * MS;
        check("retrigger inside the cooldown is dropped", !a.play(Sfx.LAND, 1, 1));
        now += 200 * MS;
        check("after the cooldown it plays again", a.play(Sfx.LAND, 1, 1));
    }

    private static void testPerSoundVoiceCap() {
        AudioManager a = offline();
        for (int i = 0; i < 6; i++) {
            a.play(Sfx.BLOCK_BREAK, 1, 1);
            now += 200 * MS;
        }
        render(a, 0.02); // let replaced copies finish their short fade
        check("a sound never exceeds its own voice cap (" + a.voiceCount() + " ≤ "
                + Sfx.BLOCK_BREAK.maxVoices + ")", a.voiceCount() <= Sfx.BLOCK_BREAK.maxVoices);
    }

    private static void testGlobalVoiceCap() {
        AudioManager a = offline();
        for (int round = 0; round < 3; round++) {
            for (Sfx s : Sfx.values()) {
                if (s != Sfx.WATERFALL_LOOP) a.play(s, 1, 1);
            }
            now += 1000 * MS;
        }
        render(a, 0.02);
        check("no more than 16 sounds ever ring at once (" + a.voiceCount() + ")", a.voiceCount() <= 16);
    }

    private static void testLoopStartsAndFadesOut() {
        AudioManager a = offline();
        a.loop(Sfx.WATERFALL_LOOP, true);
        a.loop(Sfx.WATERFALL_LOOP, true); // idempotent
        check("loop starts once", a.looping(Sfx.WATERFALL_LOOP) && a.voiceCount() == 1);
        check("loop keeps playing past its length", rms(render(a, 3.0)) > 0.005 && a.voiceCount() == 1);
        a.loop(Sfx.WATERFALL_LOOP, false);
        check("stopping a loop marks it stopped at once", !a.looping(Sfx.WATERFALL_LOOP));
        render(a, 0.4); // longer than the fade-out
        check("a stopped loop fades to nothing and is freed",
                a.voiceCount() == 0 && peak(render(a, 0.1)) == 0);
    }

    private static void testStopAllSilences() {
        AudioManager a = offline();
        a.play(Sfx.ALL_COMPLETE);
        a.play(Sfx.DIED_TOLL);
        a.loop(Sfx.WATERFALL_LOOP, true);
        render(a, 0.1);
        a.stopAll(50);
        render(a, 0.1);
        check("stopAll fades everything out", a.voiceCount() == 0 && peak(render(a, 0.1)) == 0);
    }

    private static void testOutputNeverClips() {
        AudioManager a = offline();
        for (Sfx s : Sfx.values()) {
            if (s != Sfx.WATERFALL_LOOP) a.play(s, 1, 1);
        }
        double p = peak(render(a, 1.0));
        check("everything at once stays within full scale (peak " + round(p) + ")", p <= 1.0);
    }

    private static void testSilentModeQueuesNothing() {
        AudioManager a = AudioManager.silent(() -> now);
        for (int i = 0; i < 200; i++) {
            a.play(Sfx.UI_HOVER, 1, 1);
            a.loop(Sfx.WATERFALL_LOOP, i % 2 == 0);
            now += 100 * MS;
        }
        check("without a device, sounds are never queued (no buildup)", a.voiceCount() == 0);
    }

    private static void testMissingFilesAreGraceful() throws Exception {
        File empty = Files.createTempDirectory("fluidswap-nosfx").toFile();
        String old = System.getProperty("fluidswap.sfx");
        System.setProperty("fluidswap.sfx", empty.getPath());
        java.io.PrintStream err = System.err;
        java.io.ByteArrayOutputStream log = new java.io.ByteArrayOutputStream();
        System.setErr(new java.io.PrintStream(log));
        try {
            AudioManager a = offline();
            boolean played = a.play(Sfx.JUMP_WATER, 1, 1);
            a.loop(Sfx.WATERFALL_LOOP, true);
            float[] out = render(a, 0.1);
            check("missing files: plays are skipped without errors", !played && peak(out) == 0);
            check("missing files are reported once each",
                    log.toString().split("Missing sound file", -1).length - 1 == fileCount());
        } finally {
            System.setErr(err);
            if (old == null) System.clearProperty("fluidswap.sfx"); else System.setProperty("fluidswap.sfx", old);
            empty.delete();
        }
    }

    private static int fileCount() {
        int n = 0;
        for (Sfx s : Sfx.values()) n += s.variants;
        return n;
    }

    // --------------------------------------------------------------- triggers

    /** A world plus a director whose plays are counted, stepped at 60 Hz like the game. */
    private static final class Rig {
        final World w;
        final AudioManager a = offline();
        final GameAudio ga = new GameAudio(a);
        final Map<Sfx, Integer> plays = new EnumMap<>(Sfx.class);
        boolean lastLevel;

        Rig(World w) {
            this(w, true);
        }

        /** {@code sync}: adopt the world's current state as already heard. */
        Rig(World w, boolean sync) {
            this.w = w;
            a.setPlayListener(s -> plays.merge(s, 1, Integer::sum));
            if (sync) ga.reset(w);
        }

        void step(double seconds) {
            for (int i = 0; i < Math.round(seconds * 60); i++) {
                w.step(1 / 60.0);
                tick();
            }
        }

        void tick() {
            now += 16_666_667L;
            ga.update(w, lastLevel);
        }

        int n(Sfx s) { return plays.getOrDefault(s, 0); }
        int total() { return plays.values().stream().mapToInt(Integer::intValue).sum(); }
    }

    private static World flat(double spawnX) {
        Player p = new Player(spawnX, 100, 20);
        World w = new World(p);
        w.addBlock(new Block(0, 300, 2000, 60, Block.Type.SOLID));
        return w;
    }

    private static void testJumpAndLandingPlayOnce() {
        Rig r = new Rig(flat(200));
        r.step(1.5); // fall from the spawn and settle
        check("falling onto the ground plays one landing", r.n(Sfx.LAND) == 1);
        r.w.input().pressJump();
        r.step(1.5);
        check("a jump plays one jump sound", r.n(Sfx.JUMP_WATER) == 1);
        check("coming back down plays one more landing", r.n(Sfx.LAND) == 2);
        r.w.input().pressForm();
        r.step(0.2);
        r.w.input().pressJump();
        r.step(1.5);
        check("switching to fire plays the ignition once", r.n(Sfx.FORM_FIRE) == 1);
        check("the fireball's jump has its own sound", r.n(Sfx.JUMP_FIRE) == 1 && r.n(Sfx.JUMP_WATER) == 1);
    }

    private static void testStandingStillIsQuiet() {
        Rig r = new Rig(flat(200));
        r.step(1.5);
        int before = r.total();
        r.w.input().move(1);
        r.step(3); // walking along flat ground
        r.w.input().move(0);
        r.step(3);
        check("walking and standing make no repeated sounds", r.total() == before);
    }

    private static World urchinWorld() {
        Player p = new Player(500, 100, 20);
        World w = new World(p);
        Block ground = new Block(300, 180, 600, 60, Block.Type.SOLID);
        w.addBlock(ground);
        w.addUrchin(Urchin.restingOn(ground, 620, 18, 14));
        return w;
    }

    private static void testUrchinDeathTollsOnce() {
        Rig r = new Rig(urchinWorld());
        r.step(1);
        r.w.input().move(1);
        for (int i = 0; i < 600 && !r.w.isDead(); i++) r.step(1 / 60.0);
        r.w.input().move(0);
        check("urchin death plays its sting", r.n(Sfx.DEATH_URCHIN) == 1);
        check("no toll before the title appears", r.n(Sfx.DIED_TOLL) == 0);
        r.step(4); // sit on the YOU DIED screen
        check("the toll rings once on the YOU DIED screen", r.n(Sfx.DIED_TOLL) == 1);
        check("the sting doesn't repeat while dead", r.n(Sfx.DEATH_URCHIN) == 1);
    }

    private static void testRetryStopsTollAndRespawns() {
        Rig r = new Rig(urchinWorld());
        r.step(1);
        r.w.input().move(1);
        for (int i = 0; i < 600 && !r.w.isDead(); i++) r.step(1 / 60.0);
        r.w.input().move(0);
        r.step(1.0);
        render(r.a, 1.0); // toll ringing
        // What GamePanel does on Retry.
        r.w.retry();
        r.ga.retried(r.w);
        r.tick();
        check("retry plays the respawn shimmer once", r.n(Sfx.RESPAWN) == 1);
        render(r.a, 0.5);
        check("retry fades the toll out (only the shimmer left)",
                r.a.voiceCount() <= 1);
        r.step(2);
        check("nothing replays after the retry", r.n(Sfx.RESPAWN) == 1 && r.n(Sfx.DIED_TOLL) == 1);
    }

    private static void testPitDeathThenRespawn() {
        Player p = new Player(500, 100, 20);
        World w = new World(p);
        w.addBlock(new Block(400, 180, 200, 60, Block.Type.SOLID));
        w.addHazard(new Hazard(0, 1000, 2000, 200));
        Rig r = new Rig(w);
        r.step(1);
        r.w.input().move(1); // walk off the ledge into the pit
        r.step(3);
        check("falling into the pit plays the void fall once", r.n(Sfx.DEATH_PIT) == 1);
        check("auto-respawn plays the shimmer once", r.n(Sfx.RESPAWN) == 1);
        check("no urchin toll for a fall", r.n(Sfx.DIED_TOLL) == 0);
    }

    private static void testLevelCompletePlaysOnce() {
        Player p = new Player(100, 100, 20);
        World w = new World(p);
        w.addBlock(new Block(0, 300, 400, 60, Block.Type.GRASS));
        w.addFinish(new Finish(0, 240, 400, 120));
        Rig r = new Rig(w);
        r.step(4);
        check("level complete chime plays exactly once", r.n(Sfx.LEVEL_COMPLETE) == 1);
        check("not the final fanfare on an ordinary level", r.n(Sfx.ALL_COMPLETE) == 0);

        Rig last = new Rig(flat(100));
        last.w.addFinish(new Finish(0, 240, 400, 120));
        last.lastLevel = true;
        last.step(4);
        check("the last level plays the final fanfare instead",
                last.n(Sfx.ALL_COMPLETE) == 1 && last.n(Sfx.LEVEL_COMPLETE) == 0);
    }

    private static void testWrongLiquidDeaths() {
        Player p = new Player(200, 200, 20);
        World w = new World(p);
        w.addWater(new Water(0, 100, 600, 300));
        Rig r = new Rig(w);
        r.step(0.5);
        r.w.input().pressForm(); // fireball inside water
        r.step(0.2);
        check("fire in water: form sound then steam death",
                r.n(Sfx.FORM_FIRE) == 1 && r.n(Sfx.DEATH_DOUSE) == 1);

        Player q = new Player(200, 50, 20);
        World lw = new World(q);
        lw.addWater(new Water(0, 100, 600, 300, 0, 0, Water.Kind.LAVA));
        Rig r2 = new Rig(lw);
        r2.step(1);
        check("water ball falling into lava boils", r2.n(Sfx.DEATH_BOIL) == 1);
    }

    private static void testWaterfallLoopStopsOnDeath() {
        Player p = new Player(200, 200, 20);
        World w = new World(p);
        w.addWaterfall(new Waterfall(150, 0, 100, 600));
        w.addHazard(new Hazard(0, 700, 600, 100));
        Rig r = new Rig(w);
        r.step(0.5);
        check("catching a waterfall plays a spray and starts its rush",
                r.n(Sfx.WATERFALL_GRAB) == 1 && r.a.looping(Sfx.WATERFALL_LOOP));
        r.w.input().holdDown(true); // climb down out of the bottom into the pit
        for (int i = 0; i < 60 * 10 && !r.w.isDead(); i++) r.step(1 / 60.0);
        check("the rush stops the moment the player dies",
                r.w.isDead() && r.n(Sfx.DEATH_PIT) == 1 && !r.a.looping(Sfx.WATERFALL_LOOP));
        r.ga.leftGameplay();
        check("leaving gameplay stops the rush", !r.a.looping(Sfx.WATERFALL_LOOP));
    }

    /** Run one of CollisionTest's scripted level routes with the director listening. */
    private static Rig route(java.util.function.Supplier<World> play, boolean lastLevel) {
        Rig[] holder = new Rig[1];
        RouteTest.afterRouteStep = w -> {
            if (holder[0] == null) {
                // Created after the route's first step: a fresh director has
                // heard nothing, so that step's events still play.
                holder[0] = new Rig(w, false);
                holder[0].lastLevel = lastLevel;
            }
            holder[0].tick();
        };
        try {
            play.get();
        } finally {
            RouteTest.afterRouteStep = w -> { };
        }
        return holder[0];
    }

    private static void testLevel3RouteSounds() {
        Rig r = route(() -> RouteTest.playLevel3(true, true), false);
        System.out.println("        level 3 route sounds: " + r.plays);
        check("level 3 route: finished with one completion chime", r.w.isFinished() && r.n(Sfx.LEVEL_COMPLETE) == 1);
        check("level 3 route: every dash heard (the gap, the needle's eye, the curtains)", r.n(Sfx.DASH) >= 5);
        check("level 3 route: one slam, and the tower's floors breaking", r.n(Sfx.SLAM_START) == 1 && r.n(Sfx.BLOCK_BREAK) >= 2);
        check("level 3 route: jumps and landings heard", r.n(Sfx.JUMP_WATER) >= 3 && r.n(Sfx.LAND) >= 3);
        check("level 3 route: splashing in and out", r.n(Sfx.SPLASH_IN) >= 1 && r.n(Sfx.SPLASH_OUT) >= 1);
        check("level 3 route: three curtains caught, rush stopped at the end",
                r.n(Sfx.WATERFALL_GRAB) == 3 && !r.a.looping(Sfx.WATERFALL_LOOP));
        check("level 3 route: no deaths heard", r.n(Sfx.DEATH_PIT) + r.n(Sfx.DEATH_URCHIN) == 0);
    }

    private static void testPearlRouteSounds() {
        Rig r = route(() -> RouteTest.playLevel3(true, true, true, true), false);
        check("level 3 pearl route: one pearl chime, and the tile's slam and break",
                r.n(Sfx.PEARL_GET) == 1 && r.n(Sfx.SLAM_START) == 2 && r.w.isFinished());
        Rig plain = route(() -> RouteTest.playLevel3(true, true), false);
        check("level 3 pearl route: one more break than the main route",
                r.n(Sfx.BLOCK_BREAK) == plain.n(Sfx.BLOCK_BREAK) + 1);
        check("level 3 main route: no pearl chime", plain.n(Sfx.PEARL_GET) == 0);
    }

    private static void testLevel4RouteSounds() {
        Rig r = route(() -> RouteTest.playLevel4(true), false);
        System.out.println("        level 4 route sounds: " + r.plays);
        check("level 4 route: ten form switches heard (5 fire, 5 water)",
                r.n(Sfx.FORM_FIRE) == 5 && r.n(Sfx.FORM_WATER) == 5);
        check("level 4 route: lava plunges and a water plunge",
                r.n(Sfx.LAVA_IN) >= 2 && r.n(Sfx.SPLASH_IN) >= 1);
        check("level 4 route: one completion chime, no final fanfare",
                r.n(Sfx.LEVEL_COMPLETE) == 1 && r.n(Sfx.ALL_COMPLETE) == 0);

        Rig bad = route(() -> RouteTest.playLevel4(false), false);
        check("level 4 without switching: the water ball boils in lava", bad.n(Sfx.DEATH_BOIL) == 1);
    }

    private static void testLevel5RouteSounds() {
        Rig r = route(() -> RouteTest.playLevel5(4, true, false), true);
        System.out.println("        level 5 route sounds: " + r.plays);
        check("level 5 route: slams through the lids and the lock into lava",
                r.n(Sfx.SLAM_START) == 2 && r.n(Sfx.BLOCK_BREAK) >= 2 && r.n(Sfx.LAVA_IN) >= 1);
        check("level 5 route: dashes up the lava backflow", r.n(Sfx.DASH) >= 3);
        check("level 5 route: four form switches heard (2 fire, 2 water)",
                r.n(Sfx.FORM_FIRE) == 2 && r.n(Sfx.FORM_WATER) == 2);
        check("level 5 route: both waterfalls caught as the water ball, rush stopped",
                r.n(Sfx.WATERFALL_GRAB) >= 2 && !r.a.looping(Sfx.WATERFALL_LOOP));
        check("level 5 route: the last level ends with the final fanfare",
                r.w.isFinished() && r.n(Sfx.ALL_COMPLETE) == 1 && r.n(Sfx.LEVEL_COMPLETE) == 0);

        Rig fire = route(() -> RouteTest.playLevel5(1, true, false), true);
        check("level 5 curtain as the fireball: doused", fire.n(Sfx.DEATH_DOUSE) == 1);
        Rig pearl = route(() -> RouteTest.playLevel5(6, true, true), true);
        check("level 5 pearl route: one pearl chime, a third slam for the tile",
                pearl.n(Sfx.PEARL_GET) == 1 && pearl.n(Sfx.SLAM_START) == 3 && pearl.w.isFinished());
    }

    private static void testLevel6RouteSounds() {
        Rig r = route(() -> RouteTest.playLevel6(true, true, false), false);
        System.out.println("        level 6 route sounds: " + r.plays);
        check("level 6 route: three braziers lit and one doused, heard",
                r.n(Sfx.BRAZIER_LIGHT) == 3 && r.n(Sfx.BRAZIER_DOUSE) == 1);
        check("level 6 route: the gates heard moving", r.n(Sfx.GATE_MOVE) == 3);
        check("level 6 route: four wisps popped", r.n(Sfx.WISP_POP) == 4);
        check("level 6 route: three lanterns lit", r.n(Sfx.CHECKPOINT) == 3);
        check("level 6 route: finished, no deaths heard", r.w.isFinished() && r.n(Sfx.LEVEL_COMPLETE) == 1
                && r.n(Sfx.DEATH_WISP) + r.n(Sfx.DEATH_PIT) == 0);
        Rig noSlam = route(() -> RouteTest.playLevel6(true, false, false), false);
        check("level 6 without slamming: snuffed by a wisp, heard", noSlam.n(Sfx.DEATH_WISP) == 1);
    }

    // ------------------------------------------------------------------ music

    /** {@code seconds} of {@code m}'s output, in blocks like the mixer. */
    private static float[] renderMusic(Music m, double seconds) {
        int n = (int) (seconds * AudioManager.RATE);
        float[] out = new float[n];
        float[] block = new float[256];
        for (int i = 0; i < n; i += 256) {
            int len = Math.min(256, n - i);
            java.util.Arrays.fill(block, 0f);
            m.render(block, len);
            System.arraycopy(block, 0, out, i, len);
        }
        return out;
    }

    private static double peak(float[] x, int from) {
        double p = 0;
        for (int i = from; i < x.length; i++) p = Math.max(p, Math.abs(x[i]));
        return p;
    }

    private static double maxStep(float[] x) {
        double d = 0;
        for (int i = 1; i < x.length; i++) d = Math.max(d, Math.abs(x[i] - x[i - 1]));
        return d;
    }

    private static void testMusicThemes() {
        for (Music.Theme t : new Music.Theme[] {Music.Theme.MENU, Music.Theme.PALACE, Music.Theme.EMBER}) {
            Music m = new Music();
            m.play(t);
            float[] x = renderMusic(m, 20);
            boolean finite = true;
            for (float v : x) finite &= Float.isFinite(v);
            double pk = peak(x, 0), rms = 0;
            for (float v : x) rms += v * v;
            rms = Math.sqrt(rms / x.length);
            check(t + " music plays (rms " + Math.round(rms * 1000) / 1000.0 + ", peak "
                    + Math.round(pk * 100) / 100.0 + ") well under full scale",
                    finite && rms > 0.01 && pk < 0.6);
            check(t + " music has no clicks (largest step " + Math.round(maxStep(x) * 1000) / 1000.0 + ")",
                    maxStep(x) < 0.08);
        }
    }

    private static void testMusicIsDeterministic() {
        Music a = new Music(), b = new Music();
        a.play(Music.Theme.PALACE);
        b.play(Music.Theme.PALACE);
        check("a theme always plays the same way", java.util.Arrays.equals(renderMusic(a, 5), renderMusic(b, 5)));
    }

    private static void testMusicCrossfadeIsSmooth() {
        Music m = new Music();
        m.play(Music.Theme.MENU);
        float[] first = renderMusic(m, 6);
        m.play(Music.Theme.EMBER);
        float[] after = renderMusic(m, 6);
        float[] joined = new float[first.length + after.length];
        System.arraycopy(first, 0, joined, 0, first.length);
        System.arraycopy(after, 0, joined, first.length, after.length);
        check("switching themes crossfades without a click", maxStep(joined) < 0.08);
        check("asking for the playing theme again changes nothing", sameAfterReplay());
    }

    private static boolean sameAfterReplay() {
        Music a = new Music(), b = new Music();
        a.play(Music.Theme.PALACE);
        b.play(Music.Theme.PALACE);
        renderMusic(a, 1);
        renderMusic(b, 1);
        b.play(Music.Theme.PALACE);
        return java.util.Arrays.equals(renderMusic(a, 2), renderMusic(b, 2));
    }

    private static double mixedPeak(AudioManager a, double seconds) {
        float[] out = new float[256];
        double p = 0;
        for (int i = 0; i < seconds * AudioManager.RATE / 256; i++) {
            a.mix(out, 256);
            if (i * 256 > AudioManager.RATE) p = Math.max(p, peak(out, 0)); // after the first second
        }
        return p;
    }

    private static void testMusicVolumes() {
        AudioManager a = AudioManager.offline(System::nanoTime);
        a.setMasterStep(10);
        a.setMusicStep(10);
        a.playMusic(Music.Theme.PALACE);
        double full = mixedPeak(a, 6);
        check("music reaches the mix", full > 0.02);
        a.setSfxStep(0);
        double noSfx = mixedPeak(a, 4);
        check("the effects volume doesn't touch the music", noSfx > 0.02);
        a.setMusicStep(0);
        check("music volume 0 silences it", mixedPeak(a, 2) == 0);
        a.setMusicStep(10);
        a.setMuted(true);
        check("mute silences the music", mixedPeak(a, 2) == 0);
        a.setMuted(false);
        a.duckMusic(true);
        check("ducking (paused) lowers the music's gain to " + AudioManager.DUCK,
                Math.abs(a.musicGain() - AudioManager.DUCK) < 1e-9);
        a.duckMusic(false);
        check("and un-ducking brings it back", a.musicGain() == 1.0);
        Settings st = Settings.memoryOnly();
        st.saveFrom(a); // memory-only: nothing to save, but must not fail
        check("the music theme is reported", a.musicTheme() == Music.Theme.PALACE);
    }

    private static void testMusicFadesToSilence() {
        Music m = new Music();
        m.play(Music.Theme.EMBER);
        renderMusic(m, 4);
        m.play(Music.Theme.NONE);
        float[] tail = renderMusic(m, 3);
        int start = (int) (2.1 * AudioManager.RATE);
        check("NONE fades the music out to silence", peak(tail, start) == 0);
    }

    private static void testMusicIsCheap() {
        Music m = new Music();
        m.play(Music.Theme.PALACE);
        renderMusic(m, 1); // warm up
        long t0 = System.nanoTime();
        renderMusic(m, 10);
        double secs = (System.nanoTime() - t0) / 1e9;
        check("ten seconds of music render in " + Math.round(secs * 1000) + " ms (well under real time)", secs < 1.5);
    }

    private static void testLevel2RouteSounds() {
        Rig r = route(() -> RouteTest.playLevel2(true, 60), false);
        System.out.println("        level 2 route sounds: " + r.plays);
        check("level 2 route: dashes through the backflow heard", r.n(Sfx.DASH) >= 3);
        check("level 2 route: geyser launch splashes out", r.n(Sfx.SPLASH_OUT) >= 1);
        check("level 2 route: one completion chime", r.n(Sfx.LEVEL_COMPLETE) == 1);
    }

    // ----------------------------------------------------------------- helpers

    private static AudioManager offline() {
        return AudioManager.offline(() -> now);
    }

    private static float[] render(AudioManager a, double seconds) {
        int n = (int) (seconds * AudioManager.RATE);
        float[] out = new float[n];
        float[] block = new float[256];
        for (int i = 0; i < n; i += 256) {
            int k = Math.min(256, n - i);
            a.mix(block, k);
            System.arraycopy(block, 0, out, i, k);
        }
        return out;
    }

    private static double rms(float[] x) {
        double s = 0;
        for (float v : x) s += v * v;
        return Math.sqrt(s / Math.max(1, x.length));
    }

    private static double peak(float[] x) {
        double m = 0;
        for (float v : x) m = Math.max(m, Math.abs(v));
        return m;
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
        return Math.round(v * 1000) / 1000.0;
    }
}
