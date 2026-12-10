package fluidswap;

/**
 * Turns gameplay into sound. Once per tick it compares the {@link World}'s
 * event counters and state flags with what it saw last tick, the same way the
 * view spawns its particle effects, and plays each new event exactly once
 * through the {@link AudioManager}. {@code World} itself stays free of audio.
 */
final class GameAudio {

    /** Delay before the "YOU DIED" toll, so it lands as the title fades in. */
    static final double TOLL_DELAY = 0.45;
    /** Landings slower than this (px/s) are too gentle to be heard. */
    static final double MIN_LANDING_SPEED = 220;
    /**
     * Skimming a surface can enter and leave a pool within a frame or two;
     * one splash covers both, so a second within this many ticks is skipped.
     */
    static final int SPLASH_MERGE_TICKS = 8; // ~130 ms at 60 Hz

    private final AudioManager audio;

    private int seenJumps, seenLandings, seenDashes, seenSlams, seenSlamBounces;
    private int seenBlocksBroken, seenWaterExits, seenLiquidEntries, seenFormSwitches, seenRespawns;
    private int seenPearls;
    private boolean wasDead, wasFinished, wasClinging, tolled;
    private long ticks, lastSplashTick = Long.MIN_VALUE / 2;

    GameAudio(AudioManager audio) {
        this.audio = audio;
    }

    /**
     * Forget past events and silence the waterfall: call whenever a new world
     * starts or the current one restarts, so stale counters never replay.
     */
    void reset(World w) {
        seenJumps = w.jumps;
        seenLandings = w.landings;
        seenDashes = w.dashes;
        seenSlams = w.slams;
        seenSlamBounces = w.slamBounces;
        seenBlocksBroken = w.blocksBroken;
        seenWaterExits = w.waterExits;
        seenLiquidEntries = w.liquidEntries;
        seenFormSwitches = w.formSwitches;
        seenRespawns = w.respawns;
        seenPearls = w.pearlsCollected;
        wasDead = w.dead;
        wasFinished = w.finished;
        wasClinging = false;
        tolled = false;
        audio.loop(Sfx.WATERFALL_LOOP, false);
    }

    /** A level was entered (from the menu or the victory screen). */
    void levelStarted(World w) {
        reset(w);
        audio.play(Sfx.RESPAWN);
    }

    /** The player chose Retry after an urchin death. */
    void retried(World w) {
        audio.stop(Sfx.DIED_TOLL, 350); // don't let the toll ring over the new life
        reset(w);
        audio.play(Sfx.RESPAWN);
    }

    /** Leaving gameplay (e.g. back to a menu): stop anything continuous. */
    void leftGameplay() {
        audio.loop(Sfx.WATERFALL_LOOP, false);
        wasClinging = false;
    }

    /** The game was paused: silence the waterfall rush, but remember the cling. */
    void paused() {
        audio.loop(Sfx.WATERFALL_LOOP, false);
    }

    /** The game resumed: bring the waterfall rush back if still clinging (no new grab). */
    void resumed() {
        if (wasClinging) audio.loop(Sfx.WATERFALL_LOOP, true);
    }

    /** Play whatever happened during the last {@link World#step}. */
    void update(World w, boolean lastLevel) {
        ticks++;
        Player p = w.player;
        boolean fire = p.form == Player.Form.FIRE;

        if (w.formSwitches != seenFormSwitches) {
            seenFormSwitches = w.formSwitches;
            audio.play(fire ? Sfx.FORM_FIRE : Sfx.FORM_WATER);
        }
        if (w.jumps != seenJumps) {
            seenJumps = w.jumps;
            audio.play(fire ? Sfx.JUMP_FIRE : Sfx.JUMP_WATER);
        }
        if (w.landings != seenLandings) {
            seenLandings = w.landings;
            // A pool floor is soft (and the swim sounds already cover it).
            if (!p.inWater && w.landingSpeed >= MIN_LANDING_SPEED) {
                double k = clamp01((w.landingSpeed - MIN_LANDING_SPEED)
                        / (World.MAX_FALL_SPEED - MIN_LANDING_SPEED));
                audio.play(Sfx.LAND, 0.35 + 0.65 * k, 1.06 - 0.16 * k); // harder = louder, lower
            }
        }
        if (w.dashes != seenDashes) {
            seenDashes = w.dashes;
            audio.play(Sfx.DASH);
        }
        if (w.slams != seenSlams) {
            seenSlams = w.slams;
            audio.play(Sfx.SLAM_START);
        }
        if (w.blocksBroken != seenBlocksBroken) {
            seenBlocksBroken = w.blocksBroken; // several slabs in one smash: one crash
            audio.play(Sfx.BLOCK_BREAK);
        }
        if (w.pearlsCollected != seenPearls) {
            seenPearls = w.pearlsCollected;
            audio.play(Sfx.PEARL_GET);
        }
        if (w.slamBounces != seenSlamBounces) {
            seenSlamBounces = w.slamBounces;
            audio.play(w.slamBounceInWater ? Sfx.SLAM_IMPACT_WATER : Sfx.SLAM_IMPACT);
        }
        if (w.waterExits != seenWaterExits) {
            seenWaterExits = w.waterExits;
            // Same "power" the splash particles use: speed out through the edge.
            double out = Math.max(0, w.waterExitVX * w.waterExitNX + w.waterExitVY * w.waterExitNY);
            double max = w.waterExitNY != 0 ? World.WATER_EXIT_JUMP_SPEED : World.WATER_SPEED;
            double power = clamp01(out / max);
            if (splashFree()) {
                audio.play(Sfx.SPLASH_OUT, 0.4 + 0.6 * power, 1.06 - 0.12 * power);
            }
        }
        if (w.liquidEntries != seenLiquidEntries) {
            seenLiquidEntries = w.liquidEntries;
            double k = clamp01(w.liquidEntrySpeed / World.MAX_FALL_SPEED);
            if (splashFree()) {
                audio.play(w.liquidEntryKind == Water.Kind.LAVA ? Sfx.LAVA_IN : Sfx.SPLASH_IN,
                        0.4 + 0.6 * k, 1.05 - 0.1 * k);
            }
        }

        // Waterfall: a spray as you catch hold, and its rush while you cling.
        boolean clinging = p.onWaterfall && !w.dead && !w.finished;
        if (clinging && !wasClinging) {
            audio.play(Sfx.WATERFALL_GRAB);
        }
        if (clinging != wasClinging) {
            audio.loop(Sfx.WATERFALL_LOOP, clinging);
            wasClinging = clinging;
        }

        if (w.dead && !wasDead) {
            tolled = false;
            switch (w.deathCause) {
                case URCHIN -> audio.play(Sfx.DEATH_URCHIN);
                case DOUSED -> audio.play(Sfx.DEATH_DOUSE);
                case BOILED -> audio.play(Sfx.DEATH_BOIL);
                default -> audio.play(Sfx.DEATH_PIT);
            }
        }
        if (w.dead && w.killedByEnemy && !tolled && w.deathElapsed >= TOLL_DELAY) {
            tolled = true;
            audio.play(Sfx.DIED_TOLL);
        }
        wasDead = w.dead;

        // Back at the spawn after a fall (Retry is announced by retried()).
        if (w.respawns != seenRespawns) {
            seenRespawns = w.respawns;
            if (!w.dead) audio.play(Sfx.RESPAWN);
        }

        if (w.finished && !wasFinished) {
            audio.play(lastLevel ? Sfx.ALL_COMPLETE : Sfx.LEVEL_COMPLETE);
        }
        wasFinished = w.finished;
    }

    /** True (and claims the slot) if no splash sounded in the last few ticks. */
    private boolean splashFree() {
        if (ticks - lastSplashTick < SPLASH_MERGE_TICKS) return false;
        lastSplashTick = ticks;
        return true;
    }

    private static double clamp01(double v) {
        return Math.max(0, Math.min(1, v));
    }
}
