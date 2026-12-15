package fluidswap;

import static fluidswap.PixelArt.GOLD;
import static fluidswap.PixelArt.GOLD_DARK;
import static fluidswap.PixelArt.MARBLE_HI;
import static fluidswap.PixelArt.MARBLE_SHADE;
import static fluidswap.PixelArt.OUTLINE;
import static fluidswap.PixelArt.PX;
import static fluidswap.PixelArt.pixelButton;
import static fluidswap.PixelArt.pixelText;
import static fluidswap.PixelArt.pixelTextWidth;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.event.KeyEvent;

/**
 * The audio row shown on the level-select and pause menus: master, effects
 * and music volume as ten-segment bars with -/+ buttons, and a sound on/off
 * button. Also the audio hotkeys (M mute, -/+ master, [/] effects), which
 * work in-game too. Every change is saved straight away.
 */
final class AudioControls {

    // Control ids: each bar's -/+ buttons, the mute button, and each bar's
    // segments as BAR_BASE * (bar + 1) + index.
    private static final int MASTER = 0, SFX = 1, MUSIC = 2, BARS = 3;
    private static final int MUTE = 2 * BARS, BAR_BASE = 10;
    private static final String[] LABELS = {"MASTER", "EFFECTS", "MUSIC"};

    private final AudioManager audio;
    private final Settings settings;
    private final Rectangle[] buttons = new Rectangle[2 * BARS + 1]; // down/up per bar, then mute
    private final Rectangle[][] segs = new Rectangle[BARS][AudioManager.VOLUME_STEPS];
    private int hover = -1;

    AudioControls(AudioManager audio, Settings settings) {
        this.audio = audio;
        this.settings = settings;
        for (int i = 0; i < buttons.length; i++) buttons[i] = new Rectangle();
        for (Rectangle[] bar : segs) {
            for (int i = 0; i < bar.length; i++) bar[i] = new Rectangle();
        }
    }

    /** Forget the hovered control (the row was hidden or changed screens). */
    void clearHover() {
        hover = -1;
    }

    /**
     * The pointer moved: track the hovered control and tick when it arrives on
     * a new one (a bar counts as one control, so dragging along it doesn't
     * rattle). True when it is over a control.
     */
    boolean hover(Point p) {
        int now = at(p);
        if (now != hover) {
            if (now >= 0 && group(now) != group(hover)) audio.play(Sfx.UI_HOVER);
            hover = now;
        }
        return now >= 0;
    }

    /** A click: act on the control under {@code p}. True if there was one. */
    boolean click(Point p) {
        int id = at(p);
        if (id < 0) return false;
        apply(id);
        return true;
    }

    /**
     * An audio hotkey, if {@code code} is one: apply it and return the
     * confirmation to show (e.g. "MASTER VOLUME 70%"); otherwise null.
     */
    String hotkey(int code) {
        return switch (code) {
            case KeyEvent.VK_M -> apply(MUTE);
            case KeyEvent.VK_MINUS, KeyEvent.VK_SUBTRACT -> apply(down(MASTER));
            case KeyEvent.VK_EQUALS, KeyEvent.VK_PLUS, KeyEvent.VK_ADD -> apply(up(MASTER));
            case KeyEvent.VK_OPEN_BRACKET -> apply(down(SFX));
            case KeyEvent.VK_CLOSE_BRACKET -> apply(up(SFX));
            default -> null;
        };
    }

    private static int down(int bar) { return 2 * bar; }
    private static int up(int bar) { return 2 * bar + 1; }
    private static int seg(int bar, int i) { return BAR_BASE * (bar + 1) + i; }

    /** The control under {@code p} (an id), or -1. */
    private int at(Point p) {
        for (int i = 0; i < buttons.length; i++) {
            if (buttons[i].contains(p)) return i;
        }
        for (int b = 0; b < BARS; b++) {
            for (int i = 0; i < segs[b].length; i++) {
                if (segs[b][i].contains(p)) return seg(b, i);
            }
        }
        return -1;
    }

    /** Collapse a bar segment id to its bar, so the whole bar is one control. */
    private static int group(int id) {
        return id >= BAR_BASE ? id / BAR_BASE * BAR_BASE : id;
    }

    /** Which bar a control belongs to, or -1 (mute). */
    private static int barOf(int id) {
        if (id >= BAR_BASE) return id / BAR_BASE - 1;
        if (id == MUTE) return -1;
        return id / 2;
    }

    private int step(int bar) {
        return switch (bar) {
            case MASTER -> audio.masterStep();
            case SFX -> audio.sfxStep();
            default -> audio.musicStep();
        };
    }

    private void setStep(int bar, int step) {
        switch (bar) {
            case MASTER -> audio.setMasterStep(step);
            case SFX -> audio.setSfxStep(step);
            default -> audio.setMusicStep(step);
        }
    }

    /**
     * Change a setting and give feedback: a tick pitched by the new level (so
     * you hear the volume you picked). Turning a volume up or down also
     * unmutes, so the change is audible. Returns the confirmation text.
     */
    private String apply(int id) {
        if (id == MUTE) {
            audio.setMuted(!audio.muted());
            if (!audio.muted()) audio.play(Sfx.UI_TOGGLE);
            settings.saveFrom(audio);
            return audio.muted() ? "SOUND OFF" : "SOUND ON";
        }
        int bar = barOf(id);
        int old = step(bar), step;
        if (id == down(bar)) {
            step = old - 1;
        } else if (id == up(bar)) {
            step = old + 1;
        } else {
            // Clicking a segment sets the bar to it; clicking the last lit one
            // again turns it down one (so the first segment can reach zero).
            int s = id - group(id);
            step = old == s + 1 ? s : s + 1;
        }
        setStep(bar, step);
        int now = step(bar);
        audio.setMuted(false);
        if (now != old) {
            audio.play(Sfx.UI_ADJUST, 1.0, 0.8 + 0.04 * now);
        }
        settings.saveFrom(audio);
        return LABELS[bar] + " VOLUME " + now * 10 + "%";
    }

    /** Draw the row centred in the window with its top at {@code top}, laying out the hit areas. */
    void paint(Graphics2D g2, int viewW, int top, Color ink) {
        int bs = 32, segW = 8, segGap = 4, gap = 8, groupGap = 32, muteW = 152;
        int labelScale = 2, labelSize = 8;
        int barW = AudioManager.VOLUME_STEPS * segW + (AudioManager.VOLUME_STEPS - 1) * segGap;
        int[] labelW = new int[BARS];
        int total = muteW + BARS * groupGap;
        for (int i = 0; i < BARS; i++) {
            labelW[i] = pixelTextWidth(LABELS[i], labelSize, labelScale);
            total += labelW[i] + gap + bs + gap + barW + gap + bs;
        }
        int x = (viewW - total) / 2 / PX * PX;
        top = top / PX * PX;
        int labelBase = top + bs / 2 + PixelArt.metrics(labelSize).getAscent() * labelScale / 2;
        for (int bar = 0; bar < BARS; bar++) {
            int step = step(bar);
            pixelText(g2, LABELS[bar], x, labelBase, labelSize, labelScale, ink, null, false);
            x += labelW[bar] + gap;
            buttons[down(bar)].setBounds(x, top, bs, bs);
            pixelButton(g2, "-", buttons[down(bar)], hover == down(bar), 10, 2);
            x += bs + gap;
            boolean barHot = group(hover) == group(seg(bar, 0));
            for (int i = 0; i < segs[bar].length; i++) {
                segs[bar][i].setBounds(x + i * (segW + segGap), top, segW, bs);
                int sy = top + 8, sh = bs - 16;
                g2.setColor(OUTLINE);
                g2.fillRect(segs[bar][i].x, sy, segW, sh);
                Color on = audio.muted() ? MARBLE_SHADE : barHot ? GOLD : GOLD_DARK;
                g2.setColor(i < step ? on : MARBLE_HI);
                g2.fillRect(segs[bar][i].x + PX / 2, sy + PX / 2, segW - PX, sh - PX);
            }
            x += barW + gap;
            buttons[up(bar)].setBounds(x, top, bs, bs);
            pixelButton(g2, "+", buttons[up(bar)], hover == up(bar), 10, 2);
            x += bs + groupGap;
        }
        buttons[MUTE].setBounds(x, top, muteW, bs);
        pixelButton(g2, audio.muted() ? "SOUND: OFF" : "SOUND: ON", buttons[MUTE], hover == MUTE, 8, 2);

        pixelText(g2, "M mute    - / + master volume    [ / ] effects volume    F11 fullscreen", viewW / 2, top + bs + 32,
                8, 2, ink, null, true);
    }
}
