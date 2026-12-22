package fluidswap;

import java.awt.event.KeyEvent;

/**
 * Changes the sound settings and saves them: the volumes and mute on the
 * settings screen's Sound tab, and the hotkeys that work everywhere (M mute,
 * - / + master volume, [ / ] effects volume). A volume change ticks at a
 * pitch set by the new level, so you hear what you picked.
 */
final class AudioControls {

    /** The three volumes. */
    enum Volume { MASTER, EFFECTS, MUSIC }

    private final AudioManager audio;
    private final Settings settings;

    AudioControls(AudioManager audio, Settings settings) {
        this.audio = audio;
        this.settings = settings;
    }

    /**
     * An audio hotkey, if {@code code} is one: apply it and return the
     * confirmation to show (e.g. "MASTER VOLUME 70%"); otherwise null.
     */
    String hotkey(int code) {
        return switch (code) {
            case KeyEvent.VK_M -> {
                setSoundOn(audio.muted());
                if (soundOn()) audio.play(Sfx.UI_TOGGLE);
                yield soundOn() ? "SOUND ON" : "SOUND OFF";
            }
            case KeyEvent.VK_MINUS, KeyEvent.VK_SUBTRACT -> nudge(Volume.MASTER, -1);
            case KeyEvent.VK_EQUALS, KeyEvent.VK_PLUS, KeyEvent.VK_ADD -> nudge(Volume.MASTER, 1);
            case KeyEvent.VK_OPEN_BRACKET -> nudge(Volume.EFFECTS, -1);
            case KeyEvent.VK_CLOSE_BRACKET -> nudge(Volume.EFFECTS, 1);
            default -> null;
        };
    }

    private String nudge(Volume v, int by) {
        setStep(v, step(v) + by);
        return v + " VOLUME " + step(v) * 10 + "%";
    }

    boolean soundOn() {
        return !audio.muted();
    }

    void setSoundOn(boolean on) {
        audio.setMuted(!on);
        settings.saveFrom(audio);
    }

    int step(Volume v) {
        return switch (v) {
            case MASTER -> audio.masterStep();
            case EFFECTS -> audio.sfxStep();
            case MUSIC -> audio.musicStep();
        };
    }

    /** Set a volume (clamped to 0-10). This also unmutes, so the change can be heard. */
    void setStep(Volume v, int step) {
        int old = step(v);
        switch (v) {
            case MASTER -> audio.setMasterStep(step);
            case EFFECTS -> audio.setSfxStep(step);
            case MUSIC -> audio.setMusicStep(step);
        }
        int now = step(v);
        audio.setMuted(false);
        if (now != old) audio.play(Sfx.UI_ADJUST, 1.0, 0.8 + 0.04 * now);
        settings.saveFrom(audio);
    }
}
