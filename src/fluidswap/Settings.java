package fluidswap;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.IntToLongFunction;
import java.util.prefs.BackingStoreException;
import java.util.prefs.Preferences;

/**
 * Saves the audio settings (master, effects and music volume, mute), the
 * on/off options, the key bindings, each level's best time and which hidden pearls have been found, between runs,
 * using the JDK's built-in {@link Preferences} store, so there are no files
 * or dependencies to manage. On Linux and macOS that is a small XML file
 * under {@code ~/.java/.userPrefs}; on Windows, the registry.
 *
 * <p>Best times and pearls belong to the layout they were earned on (see
 * {@link Level#layout}), so a rebuilt level, or another set of levels, starts
 * afresh and its old records wait for the old layout to come back. Records
 * from before that was so are brought over by {@link #importOldRecords}.
 *
 * <p>Storage is best-effort: if the store can't be read or written, the
 * game prints one line and carries on with the defaults for this session
 * (best times and pearls are still kept in memory until the game closes).
 */
final class Settings {
    private static final String MASTER = "audio.master";
    private static final String SFX = "audio.sfx";
    private static final String MUSIC = "audio.music";
    private static final String MUTED = "audio.muted";
    // Each + level number (1-based) + "." + the layout's fingerprint in hex.
    // Older versions left the layout out; those entries are read, never changed.
    private static final String BEST = "best.lvl"; // in ms
    private static final String PEARL = "pearl.lvl";
    private static final String DONE = "done.lvl"; // finished, if only in a slowed run
    private static final String KEYS = "keys";
    private static final String BUTTONS = "pad.buttons";
    private static final String GHOST = "ghost.show";
    private static final String SHAKE = "fx.shake";
    private static final String HINTS = "hud.hints"; // the tips (once with the movement keys as well)
    private static final String SPEED = "game.speed"; // in percent

    /** The slowest the game can be set to run, in percent of its normal speed. */
    static final int MIN_SPEED = 50;

    /** A medal for a level's best time against its par. */
    enum Medal { NONE, BRONZE, SILVER, GOLD }

    /** Silver is within this factor of par; gold is par or better; any finish is bronze. */
    static final double SILVER_FACTOR = 1.5;

    /** The medal a time earns against {@code par} (seconds; 0 = the level has no par). */
    static Medal medal(double time, double par) {
        if (time < 0) return Medal.NONE;
        if (par <= 0) return Medal.BRONZE;
        if (time <= par + 1e-9) return Medal.GOLD;
        if (time <= par * SILVER_FACTOR + 1e-9) return Medal.SILVER;
        return Medal.BRONZE;
    }

    /**
     * The layouts of the levels that had only ever had one when records began
     * to be kept per layout: "The Ember Gallery" and "The Eternal Hearth".
     * An older record of theirs can't be from any other.
     */
    private static final Set<Long> NEVER_REBUILT = Set.of(0x39c38a93L, 0x2b7fae17L);

    /** Best times in ms by store key, so they work this session even without a store. */
    private final Map<String, Long> bestMs = new HashMap<>();
    /** Pearls found and levels done, by store key (only true entries are kept). */
    private final Map<String, Boolean> flags = new HashMap<>();
    /** Whether a level has a best on some other layout, by the key it would have on this one. */
    private final Map<String, Boolean> bestElsewhere = new HashMap<>();

    private final Preferences prefs;
    private final IntToLongFunction layouts;
    private boolean warned;

    private Settings(Preferences prefs, IntToLongFunction layouts) {
        this.prefs = prefs;
        this.layouts = layouts;
    }

    /** Settings kept in memory only (nothing read or saved): for tests. */
    static Settings memoryOnly() {
        return new Settings(null, Level::layout);
    }

    /** Settings in {@code prefs}, with {@code layouts} giving each 0-based level's layout: for tests. */
    static Settings at(Preferences prefs, IntToLongFunction layouts) {
        return new Settings(prefs, layouts);
    }

    /** The settings store for this user, or one that stores nothing if none is available. */
    static Settings open() {
        try {
            return new Settings(Preferences.userRoot().node("fluidswap"), Level::layout);
        } catch (RuntimeException e) {
            System.err.println("[settings] Can't open the settings store; settings won't be saved.");
            return new Settings(null, Level::layout);
        }
    }

    /** Apply the saved settings to {@code audio}; anything never saved keeps its default. */
    void loadInto(AudioManager audio) {
        if (prefs == null) return;
        try {
            audio.setMasterStep(prefs.getInt(MASTER, audio.masterStep()));
            audio.setSfxStep(prefs.getInt(SFX, audio.sfxStep()));
            audio.setMusicStep(prefs.getInt(MUSIC, audio.musicStep()));
            audio.setMuted(prefs.getBoolean(MUTED, audio.muted()));
        } catch (RuntimeException e) {
            warn();
        }
    }

    /** Save the current audio settings. */
    void saveFrom(AudioManager audio) {
        if (prefs == null) return;
        try {
            prefs.putInt(MASTER, audio.masterStep());
            prefs.putInt(SFX, audio.sfxStep());
            prefs.putInt(MUSIC, audio.musicStep());
            prefs.putBoolean(MUTED, audio.muted());
            prefs.flush();
        } catch (Exception e) {
            warn();
        }
    }

    /** Apply the saved keys (or gamepad buttons) to {@code b}; none saved, or unreadable, keeps the defaults. */
    void loadInto(Bindings b) {
        if (prefs == null) return;
        try {
            String saved = prefs.get(entry(b), null);
            if (saved != null && !b.decode(saved)) {
                System.err.println("[settings] The saved " + b.noun() + " bindings are invalid; using the defaults.");
            }
        } catch (RuntimeException e) {
            warn();
        }
    }

    /** Save the keys or gamepad buttons (the defaults are saved as no entry at all). */
    void saveFrom(Bindings b) {
        if (prefs == null) return;
        try {
            if (b.isDefault()) prefs.remove(entry(b)); else prefs.put(entry(b), b.encode());
            prefs.flush();
        } catch (Exception e) {
            warn();
        }
    }

    private static String entry(Bindings b) {
        return b instanceof Padmap ? BUTTONS : KEYS;
    }

    /** Whether the best-run ghost is shown (on by default). */
    boolean ghostShown() {
        return getBool(GHOST, true);
    }

    void setGhostShown(boolean on) {
        putBool(GHOST, on);
    }

    /** Whether hits shake the screen (on by default). */
    boolean screenShake() {
        return getBool(SHAKE, true);
    }

    void setScreenShake(boolean on) {
        putBool(SHAKE, on);
    }

    /** Whether the levels' tips show (on by default). */
    boolean tipsShown() {
        return getBool(HINTS, true);
    }

    void setTipsShown(boolean on) {
        putBool(HINTS, on);
    }

    /** How fast the levels run, in percent: 100, or down to {@link #MIN_SPEED} for more time to react. */
    int gameSpeed() {
        if (speed == 0) {
            speed = 100;
            if (prefs != null) {
                try {
                    speed = validSpeed(prefs.getInt(SPEED, 100));
                } catch (RuntimeException e) {
                    warn();
                }
            }
        }
        return speed;
    }

    void setGameSpeed(int percent) {
        speed = validSpeed(percent);
        if (prefs == null) return;
        try {
            prefs.putInt(SPEED, speed);
            prefs.flush();
        } catch (Exception e) {
            warn();
        }
    }

    private static int validSpeed(int percent) {
        return Math.max(MIN_SPEED, Math.min(100, percent));
    }

    private int speed; // 0 until it's read

    // Toggles: kept in memory too, so they work this session without a store.
    private final Map<String, Boolean> toggles = new HashMap<>();

    private boolean getBool(String key, boolean def) {
        Boolean v = toggles.get(key);
        if (v == null && prefs != null) {
            try {
                v = prefs.getBoolean(key, def);
            } catch (RuntimeException e) {
                warn();
            }
        }
        if (v == null) v = def;
        toggles.put(key, v);
        return v;
    }

    private void putBool(String key, boolean on) {
        toggles.put(key, on);
        if (prefs == null) return;
        try {
            prefs.putBoolean(key, on);
            prefs.flush();
        } catch (Exception e) {
            warn();
        }
    }

    /** The store key for a record of level {@code index} (0-based) on its current layout, or null if it can't be read. */
    private String key(String kind, int index) {
        long layout = layouts.applyAsLong(index);
        return layout == Level.NO_LAYOUT ? null : kind + (index + 1) + "." + String.format("%08x", layout);
    }

    /**
     * The best time for level {@code index} (0-based) on its current layout,
     * in seconds, or -1 if that has never been finished.
     */
    double bestTime(int index) {
        String key = key(BEST, index);
        if (key == null) return -1;
        Long ms = bestMs.get(key);
        if (ms == null) {
            ms = storedMs(key);
            if (ms != null) bestMs.put(key, ms);
        }
        return ms == null ? -1 : ms / 1000.0;
    }

    /** The time stored under {@code key} in ms, or null. */
    private Long storedMs(String key) {
        if (prefs == null) return null;
        try {
            long stored = prefs.getLong(key, -1);
            return stored > 0 ? stored : null;
        } catch (RuntimeException e) {
            warn();
            return null;
        }
    }

    /**
     * Record a finished run of level {@code index} (0-based) taking {@code seconds}.
     * Saves and returns true if it beats the best time (or is the first finish).
     */
    boolean recordTime(int index, double seconds) {
        String key = key(BEST, index);
        if (key == null) return false;
        long ms = Math.max(1, Math.round(seconds * 1000));
        double best = bestTime(index);
        if (best >= 0 && ms >= Math.round(best * 1000)) {
            return false;
        }
        bestMs.put(key, ms);
        if (prefs != null) {
            try {
                prefs.putLong(key, ms);
                prefs.flush();
            } catch (Exception e) {
                warn();
            }
        }
        return true;
    }

    /** True if level {@code index} (0-based) has been finished on its current layout, at any speed. */
    boolean finished(int index) {
        return bestTime(index) >= 0 || flag(DONE, index);
    }

    /** Remember that level {@code index} (0-based) was finished in a run whose time doesn't count. */
    void recordFinish(int index) {
        if (!finished(index)) setFlag(DONE, index);
    }

    /**
     * True if level {@code index} (0-based) has been finished before, but only
     * on some other layout: its record went when the level changed.
     */
    boolean finishedOnlyOnAnotherLayout(int index) {
        String key = key(BEST, index);
        if (key == null || prefs == null || finished(index)) return false;
        return bestElsewhere.computeIfAbsent(key, k -> {
            String level = BEST + (index + 1);
            try {
                for (String stored : prefs.keys()) {
                    if (stored.equals(level) || stored.startsWith(level + ".") && !stored.equals(key)) return true;
                }
            } catch (BackingStoreException | RuntimeException e) {
                warn();
            }
            return false;
        });
    }

    /** True if level {@code index}'s (0-based) pearl has been carried to the flag on its current layout. */
    boolean pearlFound(int index) {
        return flag(PEARL, index);
    }

    private boolean flag(String kind, int index) {
        String key = key(kind, index);
        if (key == null) return false;
        if (flags.containsKey(key)) return true;
        if (!storedFlag(key)) return false;
        flags.put(key, true);
        return true;
    }

    private boolean storedFlag(String key) {
        if (prefs == null) return false;
        try {
            return prefs.getBoolean(key, false);
        } catch (RuntimeException e) {
            warn();
            return false;
        }
    }

    /** Record that level {@code index}'s (0-based) pearl was found. True if it's the first time. */
    boolean recordPearl(int index) {
        return !pearlFound(index) && setFlag(PEARL, index);
    }

    /** Set and save a flag of level {@code index}. False if the level can't be read. */
    private boolean setFlag(String kind, int index) {
        String key = key(kind, index);
        if (key == null) return false;
        flags.put(key, true);
        if (prefs != null) {
            try {
                prefs.putBoolean(key, true);
                prefs.flush();
            } catch (Exception e) {
                warn();
            }
        }
        return true;
    }

    /**
     * Bring over the best times and pearls that older versions saved by level
     * number alone, for the first {@code levels} levels, where it is certain
     * they were earned on the level's current layout:
     * <ul>
     *   <li>The level has only ever had this one: both.</li>
     *   <li>There is a ghost of a run on this layout: that run's time. (The
     *       old best may be a faster one from before the level was rebuilt.)</li>
     * </ul>
     * The old entries stay as they are, so nothing is lost where it isn't
     * certain, and an older version of the game still finds them. Harmless to
     * repeat: a record is only ever improved.
     */
    void importOldRecords(int levels, GhostStore ghosts) {
        for (int i = 0; i < levels; i++) {
            long layout = layouts.applyAsLong(i);
            if (layout == Level.NO_LAYOUT) continue;
            boolean certain = NEVER_REBUILT.contains(layout);
            Long oldBest = storedMs(BEST + (i + 1));
            if (oldBest != null) {
                Ghost ghost = ghosts.best(i, layout);
                if (ghost != null) recordTime(i, ghost.time());
                if (certain) recordTime(i, oldBest / 1000.0);
            }
            if (certain && storedFlag(PEARL + (i + 1))) recordPearl(i);
        }
    }

    /** How many of the first {@code levels} levels' pearls have been found. */
    int pearlsFound(int levels) {
        int n = 0;
        for (int i = 0; i < levels; i++) {
            if (pearlFound(i)) n++;
        }
        return n;
    }

    /** A time in seconds as {@code m:ss.cc}, or {@code -:--.--} when negative (no time yet). */
    static String formatTime(double seconds) {
        if (seconds < 0) return "-:--.--";
        long cs = Math.round(seconds * 100);
        return String.format("%d:%02d.%02d", cs / 6000, (cs / 100) % 60, cs % 100);
    }

    private void warn() {
        if (warned) return;
        warned = true;
        System.err.println("[settings] Can't save settings; changes last for this session only.");
    }
}
