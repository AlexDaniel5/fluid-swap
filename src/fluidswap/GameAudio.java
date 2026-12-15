package fluidswap;

/**
 * Turns gameplay into sound. After each {@link World#step} it plays a sound
 * for each of that step's {@link WorldEvent}s, through the
 * {@link AudioManager}. Continuous sounds (the waterfall's rush, the "YOU
 * DIED" toll) follow the world's state instead. {@code World} itself stays
 * free of audio.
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

    private boolean wasClinging, tolled;
    private long ticks, lastSplashTick = Long.MIN_VALUE / 2;

    GameAudio(AudioManager audio) {
        this.audio = audio;
    }

    /**
     * Silence anything continuous and forget the cling: call whenever a new
     * world starts or the current one restarts.
     */
    void reset(World w) {
        wasClinging = false;
        tolled = false;
        audio.loop(Sfx.WATERFALL_LOOP, false);
    }

    /** A level was entered (from the menu or the victory screen). */
    void levelStarted(World w) {
        reset(w);
        audio.play(Sfx.RESPAWN);
    }

    /** The player chose Retry after an urchin death (or restarted the level). */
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
        for (WorldEvent e : w.events()) {
            play(e, lastLevel);
        }

        // Waterfall: a spray as you catch hold, and its rush while you cling.
        Player p = w.player;
        boolean clinging = p.onWaterfall() && !w.isDead() && !w.isFinished();
        if (clinging && !wasClinging) {
            audio.play(Sfx.WATERFALL_GRAB);
        }
        if (clinging != wasClinging) {
            audio.loop(Sfx.WATERFALL_LOOP, clinging);
            wasClinging = clinging;
        }

        // The "YOU DIED" toll, once the title has started to fade in.
        if (w.killedByEnemy() && !tolled && w.deathElapsed() >= TOLL_DELAY) {
            tolled = true;
            audio.play(Sfx.DIED_TOLL);
        }
    }

    /** The sound for one event. */
    private void play(WorldEvent e, boolean lastLevel) {
        if (e instanceof WorldEvent.FormSwitched f) {
            audio.play(f.form() == Player.Form.FIRE ? Sfx.FORM_FIRE : Sfx.FORM_WATER);
        } else if (e instanceof WorldEvent.Jumped j) {
            audio.play(j.form() == Player.Form.FIRE ? Sfx.JUMP_FIRE : Sfx.JUMP_WATER);
        } else if (e instanceof WorldEvent.Landed l) {
            // A pool floor is soft (and the swim sounds already cover it).
            if (!l.inLiquid() && l.speed() >= MIN_LANDING_SPEED) {
                double k = clamp01((l.speed() - MIN_LANDING_SPEED)
                        / (World.MAX_FALL_SPEED - MIN_LANDING_SPEED));
                audio.play(Sfx.LAND, 0.35 + 0.65 * k, 1.06 - 0.16 * k); // harder = louder, lower
            }
        } else if (e instanceof WorldEvent.Dashed) {
            audio.play(Sfx.DASH);
        } else if (e instanceof WorldEvent.SlamStarted) {
            audio.play(Sfx.SLAM_START);
        } else if (e instanceof WorldEvent.BlocksBroken) {
            audio.play(Sfx.BLOCK_BREAK); // several slabs in one smash: one crash
        } else if (e instanceof WorldEvent.PearlCollected) {
            audio.play(Sfx.PEARL_GET);
        } else if (e instanceof WorldEvent.CheckpointReached) {
            audio.play(Sfx.CHECKPOINT);
        } else if (e instanceof WorldEvent.WispPopped) {
            audio.play(Sfx.WISP_POP);
        } else if (e instanceof WorldEvent.BrazierChanged b) {
            audio.play(b.lit() ? Sfx.BRAZIER_LIGHT : Sfx.BRAZIER_DOUSE);
        } else if (e instanceof WorldEvent.GateMoved) {
            audio.play(Sfx.GATE_MOVE);
        } else if (e instanceof WorldEvent.SlamBounced b) {
            audio.play(b.inWater() ? Sfx.SLAM_IMPACT_WATER : Sfx.SLAM_IMPACT);
        } else if (e instanceof WorldEvent.WaterExited x) {
            // Same "power" the splash particles use: speed out through the edge.
            double out = Math.max(0, x.vx() * x.nx() + x.vy() * x.ny());
            double max = x.ny() != 0 ? World.WATER_EXIT_JUMP_SPEED : World.WATER_SPEED;
            double power = clamp01(out / max);
            if (splashFree()) {
                audio.play(Sfx.SPLASH_OUT, 0.4 + 0.6 * power, 1.06 - 0.12 * power);
            }
        } else if (e instanceof WorldEvent.LiquidEntered in) {
            double k = clamp01(in.speed() / World.MAX_FALL_SPEED);
            if (splashFree()) {
                audio.play(in.kind() == Water.Kind.LAVA ? Sfx.LAVA_IN : Sfx.SPLASH_IN,
                        0.4 + 0.6 * k, 1.05 - 0.1 * k);
            }
        } else if (e instanceof WorldEvent.Died d) {
            tolled = false;
            switch (d.cause()) {
                case URCHIN -> audio.play(Sfx.DEATH_URCHIN);
                case DOUSED -> audio.play(Sfx.DEATH_DOUSE);
                case BOILED -> audio.play(Sfx.DEATH_BOIL);
                case WISP -> audio.play(Sfx.DEATH_WISP);
                default -> audio.play(Sfx.DEATH_PIT);
            }
        } else if (e instanceof WorldEvent.Respawned) {
            audio.play(Sfx.RESPAWN); // back at the spawn after a fall (Retry is announced by retried())
        } else if (e instanceof WorldEvent.Finished) {
            audio.play(lastLevel ? Sfx.ALL_COMPLETE : Sfx.LEVEL_COMPLETE);
        }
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
