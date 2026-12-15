package fluidswap;

import static fluidswap.PixelArt.PX;
import static fluidswap.PixelArt.pixelButton;

import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * A row of on/off option buttons ("GHOST: ON", "SHAKE: ON", ...) shown under
 * the audio row on the level-select and pause menus. Each click flips the
 * option, saves it and ticks.
 */
final class OptionToggles {

    /** One option: its label, how to read it and how to set it. */
    record Option(String label, BooleanSupplier get, Consumer<Boolean> set) {}

    private final AudioManager audio;
    private final List<Option> options;
    private final Rectangle[] buttons;
    private int hover = -1;

    OptionToggles(AudioManager audio, List<Option> options) {
        this.audio = audio;
        this.options = options;
        this.buttons = new Rectangle[options.size()];
        for (int i = 0; i < buttons.length; i++) buttons[i] = new Rectangle();
    }

    /** The standard options: the best-run ghost, screen shake and the HUD's control hints. */
    static OptionToggles standard(AudioManager audio, Settings settings) {
        return new OptionToggles(audio, List.of(
                new Option("GHOST", settings::ghostShown, settings::setGhostShown),
                new Option("SHAKE", settings::screenShake, settings::setScreenShake),
                new Option("HINTS", settings::controlHints, settings::setControlHints)));
    }

    void clearHover() {
        hover = -1;
    }

    /** The pointer moved; true when it is over a button. */
    boolean hover(Point p) {
        int now = at(p);
        if (now != hover && now >= 0) audio.play(Sfx.UI_HOVER);
        hover = now;
        return now >= 0;
    }

    /**
     * A click: flip the option under {@code p}. Returns its confirmation
     * ("GHOST OFF"), or null if the click missed.
     */
    String click(Point p) {
        int i = at(p);
        if (i < 0) return null;
        Option o = options.get(i);
        boolean on = !o.get().getAsBoolean();
        o.set().accept(on);
        audio.play(Sfx.UI_TOGGLE);
        return o.label() + (on ? " ON" : " OFF");
    }

    private int at(Point p) {
        for (int i = 0; i < buttons.length; i++) {
            if (buttons[i].contains(p)) return i;
        }
        return -1;
    }

    /** Draw the row centred with its top at {@code top}, laying out the hit areas. */
    void paint(Graphics2D g2, int viewW, int top) {
        int bw = 176, bh = 36, gap = 16;
        int total = options.size() * bw + (options.size() - 1) * gap;
        int x = (viewW - total) / 2 / PX * PX;
        top = top / PX * PX;
        for (int i = 0; i < options.size(); i++) {
            Option o = options.get(i);
            buttons[i].setBounds(x + i * (bw + gap), top, bw, bh);
            pixelButton(g2, o.label() + ": " + (o.get().getAsBoolean() ? "ON" : "OFF"), buttons[i],
                    hover == i, 8, 2);
        }
    }
}
