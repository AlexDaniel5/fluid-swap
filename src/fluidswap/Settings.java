package fluidswap;

import java.util.HashMap;
import java.util.Map;
import java.util.prefs.Preferences;

/**
 * Saves the audio settings (master, effects and music volume, mute), the
 * on/off options, the key bindings, each level's best time and which hidden pearls have been found, between runs,
 * using the JDK's built-in {@link Preferences} store, so there are no files
 * or dependencies to manage. On Linux and macOS that is a small XML file
 * under {@code ~/.java/.userPrefs}; on Windows, the registry.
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
    private static final String BEST = "best.lvl"; // + level number (1-based), in ms
    private static final String PEARL = "pearl.lvl"; // + level number (1-based)
    private static final String KEYS = "keys";
    private static final String GHOST = "ghost.show";
    private static final String SHAKE = "fx.shake";
    private static final String HINTS = "hud.hints";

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

    /** Best times in ms by 0-based level, so they work this session even without a store. */
    private final Map<Integer, Long> bestMs = new HashMap<>();
    /** Pearls found, by 0-based level (only true entries are kept). */
    private final Map<Integer, Boolean> pearls = new HashMap<>();

    private final Preferences prefs;
    private boolean warned;

    private Settings(Preferences prefs) {
        this.prefs = prefs;
    }

    /** Settings kept in memory only (nothing read or saved): for tests. */
    static Settings memoryOnly() {
        return new Settings(null);
    }

    /** The settings store for this user, or one that stores nothing if none is available. */
    static Settings open() {
        try {
            return new Settings(Preferences.userRoot().node("fluidswap"));
        } catch (RuntimeException e) {
            System.err.println("[settings] Can't open the settings store; settings won't be saved.");
            return new Settings(null);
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

    /** Apply the saved key bindings to {@code keymap}; none saved, or unreadable, keeps the defaults. */
    void loadInto(Keymap keymap) {
        if (prefs == null) return;
        try {
            String saved = prefs.get(KEYS, null);
            if (saved != null && !keymap.decode(saved)) {
                System.err.println("[settings] The saved key bindings are invalid; using the defaults.");
            }
        } catch (RuntimeException e) {
            warn();
        }
    }

    /** Save the key bindings (the defaults are saved as no entry at all). */
    void saveFrom(Keymap keymap) {
        if (prefs == null) return;
        try {
            if (keymap.isDefault()) prefs.remove(KEYS); else prefs.put(KEYS, keymap.encode());
            prefs.flush();
        } catch (Exception e) {
            warn();
        }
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

    /** Whether the HUD shows the control and movement lines (on by default). */
    boolean controlHints() {
        return getBool(HINTS, true);
    }

    void setControlHints(boolean on) {
        putBool(HINTS, on);
    }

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

    /** The best time for level {@code index} (0-based) in seconds, or -1 if it has never been finished. */
    double bestTime(int index) {
        Long ms = bestMs.get(index);
        if (ms == null && prefs != null) {
            try {
                long stored = prefs.getLong(BEST + (index + 1), -1);
                if (stored > 0) ms = stored;
            } catch (RuntimeException e) {
                warn();
            }
            if (ms != null) bestMs.put(index, ms);
        }
        return ms == null ? -1 : ms / 1000.0;
    }

    /**
     * Record a finished run of level {@code index} (0-based) taking {@code seconds}.
     * Saves and returns true if it beats the best time (or is the first finish).
     */
    boolean recordTime(int index, double seconds) {
        long ms = Math.max(1, Math.round(seconds * 1000));
        double best = bestTime(index);
        if (best >= 0 && ms >= Math.round(best * 1000)) {
            return false;
        }
        bestMs.put(index, ms);
        if (prefs != null) {
            try {
                prefs.putLong(BEST + (index + 1), ms);
                prefs.flush();
            } catch (Exception e) {
                warn();
            }
        }
        return true;
    }

    /** True if level {@code index}'s (0-based) pearl has been carried to the flag. */
    boolean pearlFound(int index) {
        if (pearls.containsKey(index)) return true;
        if (prefs != null) {
            try {
                if (prefs.getBoolean(PEARL + (index + 1), false)) {
                    pearls.put(index, true);
                    return true;
                }
            } catch (RuntimeException e) {
                warn();
            }
        }
        return false;
    }

    /** Record that level {@code index}'s (0-based) pearl was found. True if it's the first time. */
    boolean recordPearl(int index) {
        if (pearlFound(index)) return false;
        pearls.put(index, true);
        if (prefs != null) {
            try {
                prefs.putBoolean(PEARL + (index + 1), true);
                prefs.flush();
            } catch (Exception e) {
                warn();
            }
        }
        return true;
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
