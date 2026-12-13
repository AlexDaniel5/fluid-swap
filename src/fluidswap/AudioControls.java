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
 * The audio row shown on the level-select and pause menus: master and
 * effects volume as ten-segment bars with -/+ buttons, and a sound on/off
 * button. Also the audio hotkeys (M mute, -/+ master, [/] effects), which
 * work in-game too. Every change is saved straight away.
 */
final class AudioControls {

    // Control ids: the buttons, and each bar's segments as BAR + index.
    private static final int MASTER_DOWN = 0, MASTER_UP = 1, SFX_DOWN = 2, SFX_UP = 3, MUTE = 4,
            MASTER_BAR = 10, SFX_BAR = 20;

    private final AudioManager audio;
    private final Settings settings;
    private final Rectangle[] buttons = new Rectangle[5];
    private final Rectangle[] masterSegs = new Rectangle[AudioManager.VOLUME_STEPS];
    private final Rectangle[] sfxSegs = new Rectangle[AudioManager.VOLUME_STEPS];
    private int hover = -1;

    AudioControls(AudioManager audio, Settings settings) {
        this.audio = audio;
        this.settings = settings;
        for (int i = 0; i < buttons.length; i++) buttons[i] = new Rectangle();
        for (int i = 0; i < masterSegs.length; i++) {
            masterSegs[i] = new Rectangle();
            sfxSegs[i] = new Rectangle();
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
            case KeyEvent.VK_MINUS, KeyEvent.VK_SUBTRACT -> apply(MASTER_DOWN);
            case KeyEvent.VK_EQUALS, KeyEvent.VK_PLUS, KeyEvent.VK_ADD -> apply(MASTER_UP);
            case KeyEvent.VK_OPEN_BRACKET -> apply(SFX_DOWN);
            case KeyEvent.VK_CLOSE_BRACKET -> apply(SFX_UP);
            default -> null;
        };
    }

    /** The control under {@code p} (an id, bar segments as BAR + index), or -1. */
    private int at(Point p) {
        for (int i = 0; i < buttons.length; i++) {
            if (buttons[i].contains(p)) return i;
        }
        for (int i = 0; i < masterSegs.length; i++) {
            if (masterSegs[i].contains(p)) return MASTER_BAR + i;
            if (sfxSegs[i].contains(p)) return SFX_BAR + i;
        }
        return -1;
    }

    /** Collapse a bar segment id to its bar, so the whole bar is one control. */
    private static int group(int id) {
        if (id >= SFX_BAR) return SFX_BAR;
        if (id >= MASTER_BAR) return MASTER_BAR;
        return id;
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
        boolean master = id == MASTER_DOWN || id == MASTER_UP || group(id) == MASTER_BAR;
        int old = master ? audio.masterStep() : audio.sfxStep(), step;
        if (id == MASTER_DOWN || id == SFX_DOWN) {
            step = old - 1;
        } else if (id == MASTER_UP || id == SFX_UP) {
            step = old + 1;
        } else {
            // Clicking a segment sets the bar to it; clicking the last lit one
            // again turns it down one (so the first segment can reach zero).
            int seg = id - group(id);
            step = old == seg + 1 ? seg : seg + 1;
        }
        if (master) audio.setMasterStep(step); else audio.setSfxStep(step);
        int now = master ? audio.masterStep() : audio.sfxStep();
        audio.setMuted(false);
        if (now != old) {
            audio.play(Sfx.UI_ADJUST, 1.0, 0.8 + 0.04 * now);
        }
        settings.saveFrom(audio);
        return (master ? "MASTER VOLUME " : "EFFECTS VOLUME ") + now * 10 + "%";
    }

    /** Draw the row centred in the window with its top at {@code top}, laying out the hit areas. */
    void paint(Graphics2D g2, int viewW, int top, Color ink) {
        int bs = 36, segW = 12, segGap = 4, gap = 8, groupGap = 48, muteW = 176;
        int labelScale = 2, labelSize = 8;
        int barW = AudioManager.VOLUME_STEPS * segW + (AudioManager.VOLUME_STEPS - 1) * segGap;
        String[] labels = {"MASTER", "EFFECTS"};
        int[] labelW = new int[2];
        int total = muteW + 2 * groupGap;
        for (int i = 0; i < 2; i++) {
            labelW[i] = pixelTextWidth(labels[i], labelSize, labelScale);
            total += labelW[i] + gap + bs + gap + barW + gap + bs;
        }
        int x = (viewW - total) / 2 / PX * PX;
        top = top / PX * PX;
        int labelBase = top + bs / 2 + PixelArt.metrics(labelSize).getAscent() * labelScale / 2;
        for (int grp = 0; grp < 2; grp++) {
            boolean master = grp == 0;
            int step = master ? audio.masterStep() : audio.sfxStep();
            Rectangle[] segs = master ? masterSegs : sfxSegs;
            int down = master ? MASTER_DOWN : SFX_DOWN, up = master ? MASTER_UP : SFX_UP;
            int bar = master ? MASTER_BAR : SFX_BAR;

            pixelText(g2, labels[grp], x, labelBase, labelSize, labelScale, ink, null, false);
            x += labelW[grp] + gap;
            buttons[down].setBounds(x, top, bs, bs);
            pixelButton(g2, "-", buttons[down], hover == down, 10, 2);
            x += bs + gap;
            boolean barHot = group(hover) == bar;
            for (int i = 0; i < segs.length; i++) {
                segs[i].setBounds(x + i * (segW + segGap), top, segW, bs);
                int sy = top + 8, sh = bs - 16;
                g2.setColor(OUTLINE);
                g2.fillRect(segs[i].x, sy, segW, sh);
                Color on = audio.muted() ? MARBLE_SHADE : barHot ? GOLD : GOLD_DARK;
                g2.setColor(i < step ? on : MARBLE_HI);
                g2.fillRect(segs[i].x + PX / 2, sy + PX / 2, segW - PX, sh - PX);
            }
            x += barW + gap;
            buttons[up].setBounds(x, top, bs, bs);
            pixelButton(g2, "+", buttons[up], hover == up, 10, 2);
            x += bs + groupGap;
        }
        buttons[MUTE].setBounds(x, top, muteW, bs);
        pixelButton(g2, audio.muted() ? "SOUND: OFF" : "SOUND: ON", buttons[MUTE], hover == MUTE, 8, 2);

        pixelText(g2, "M mute    - / + master volume    [ / ] effects volume", viewW / 2, top + bs + 36,
                8, 2, ink, null, true);
    }
}
