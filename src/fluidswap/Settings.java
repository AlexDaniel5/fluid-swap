package fluidswap;

import java.util.prefs.Preferences;

/**
 * Saves the audio settings (master and effects volume, mute) between runs,
 * using the JDK's built-in {@link Preferences} store, so there are no files
 * or dependencies to manage. On Linux and macOS that is a small XML file
 * under {@code ~/.java/.userPrefs}; on Windows, the registry.
 *
 * <p>Storage is best-effort: if the store can't be read or written, the
 * game prints one line and carries on with the defaults for this session.
 */
final class Settings {
    private static final String MASTER = "audio.master";
    private static final String SFX = "audio.sfx";
    private static final String MUTED = "audio.muted";

    private final Preferences prefs;
    private boolean warned;

    private Settings(Preferences prefs) {
        this.prefs = prefs;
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
            prefs.putBoolean(MUTED, audio.muted());
            prefs.flush();
        } catch (Exception e) {
            warn();
        }
    }

    private void warn() {
        if (warned) return;
        warned = true;
        System.err.println("[settings] Can't save settings; changes last for this session only.");
    }
}
