package fluidswap;

import static fluidswap.PixelArt.GOLD;
import static fluidswap.PixelArt.GOLD_DARK;
import static fluidswap.PixelArt.HUD_INK;
import static fluidswap.PixelArt.INK;
import static fluidswap.PixelArt.MARBLE;
import static fluidswap.PixelArt.MARBLE_HI;
import static fluidswap.PixelArt.MARBLE_MID;
import static fluidswap.PixelArt.MARBLE_SHADE;
import static fluidswap.PixelArt.OUTLINE;
import static fluidswap.PixelArt.PX;
import static fluidswap.PixelArt.blob;
import static fluidswap.PixelArt.lerp;
import static fluidswap.PixelArt.pixelText;
import static fluidswap.PixelArt.pixelTextWidth;
import static fluidswap.PixelArt.withAlpha;

import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.util.ArrayList;
import java.util.List;

/**
 * The interface's shared look: marble panels, buttons, keycaps, switches,
 * volume bars and the hint line, so that every menu and the HUD are made of
 * the same parts. It only draws; the screens decide what things do.
 */
final class Ui {

    private Ui() {}

    /** The few text sizes the interface uses (font size, before the 2x pixel scale). */
    static final int SMALL = 9, BODY = 10, HEAD = 12, CLOCK = 14;
    private static final int SCALE = 2;

    static final Color ERROR = new Color(196, 52, 52);
    /** The tint behind the selected row, card or tab. */
    static final Color SELECTED = lerp(MARBLE_HI, GOLD, 0.45);

    // The smallest window the screens are laid out for; a smaller one shrinks them.
    private static final int MIN_W = 1040, MIN_H = 680;

    /** How much the interface shrinks to fit a small window (1 = not at all); see {@link View#uiScale}. */
    static double scaleFor(int viewW, int viewH) {
        return Math.min(1, Math.min(viewW / (double) MIN_W, viewH / (double) MIN_H));
    }

    /** A copy of {@code g2} drawing at {@code scale}, smoothed when that shrinks it; dispose it after use. */
    static Graphics2D scaled(Graphics2D g2, double scale) {
        Graphics2D g = (Graphics2D) g2.create();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, scale < 1
                ? RenderingHints.VALUE_INTERPOLATION_BILINEAR : RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        g.scale(scale, scale);
        return g;
    }

    /** A copy of {@code g2} that draws everything at {@code alpha} (0-1); dispose it after use. */
    static Graphics2D faded(Graphics2D g2, double alpha) {
        Graphics2D g = (Graphics2D) g2.create();
        g.setComposite(AlphaComposite.SrcOver.derive((float) Math.max(0, Math.min(1, alpha))));
        return g;
    }

    // ------------------------------------------------------------------ text

    static int textWidth(String s, int size) {
        return pixelTextWidth(s, size, SCALE);
    }

    /** Text from {@code x}, its capitals centred on {@code cy}. */
    static void text(Graphics2D g, String s, int x, int cy, int size, Color color) {
        pixelText(g, s, x, baseline(cy, size), size, SCALE, color, null, false);
    }

    /** Text centred on ({@code cx}, {@code cy}). */
    static void textCentered(Graphics2D g, String s, int cx, int cy, int size, Color color) {
        pixelText(g, s, cx, baseline(cy, size), size, SCALE, color, null, true);
    }

    /** Text ending at {@code right}. */
    static void textRight(Graphics2D g, String s, int right, int cy, int size, Color color) {
        text(g, s, right - textWidth(s, size), cy, size, color);
    }

    /** A screen's title, centred on ({@code cx}, {@code cy}), in letters {@code scale} pixels to a dot. */
    static void title(Graphics2D g, String s, int cx, int cy, int scale, Color color, Color shadow) {
        pixelText(g, s, cx, cy + PixelArt.capHeight(18) * scale / 2, 18, scale, color, shadow, true);
    }

    private static int baseline(int cy, int size) {
        return cy + PixelArt.capHeight(size) * SCALE / 2;
    }

    /** {@code s} broken at spaces into lines no wider than {@code width}. */
    static List<String> wrap(String s, int size, int width) {
        List<String> lines = new ArrayList<>();
        String line = "";
        for (String word : s.split(" ")) {
            String longer = line.isEmpty() ? word : line + " " + word;
            if (!line.isEmpty() && textWidth(longer, size) > width) {
                lines.add(line);
                line = word;
            } else {
                line = longer;
            }
        }
        lines.add(line);
        return lines;
    }

    // ---------------------------------------------------------------- shapes

    /** A filled box with its corners notched by {@code notch} pixels. */
    private static void notched(Graphics2D g, int x, int y, int w, int h, int notch, Color c) {
        g.setColor(c);
        g.fillRect(x + notch, y, w - 2 * notch, h);
        g.fillRect(x, y + notch, notch, h - 2 * notch);
        g.fillRect(x + w - notch, y + notch, notch, h - 2 * notch);
    }

    /** A marble slab that the menus lay their contents on. */
    static void panel(Graphics2D g, Rectangle r) {
        notched(g, r.x, r.y, r.width, r.height, PX, OUTLINE);
        notched(g, r.x + PX, r.y + PX, r.width - 2 * PX, r.height - 2 * PX, PX, MARBLE_HI);
        g.setColor(MARBLE_SHADE);
        g.fillRect(r.x + 2 * PX, r.y + r.height - 2 * PX, r.width - 4 * PX, PX);
    }

    /** A lighter, see-through plate for the HUD, so the level still shows behind it. */
    static void plate(Graphics2D g, int x, int y, int w, int h) {
        notched(g, x, y, w, h, PX, withAlpha(MARBLE_HI, 205));
        g.setColor(withAlpha(GOLD_DARK, 150));
        g.fillRect(x + PX, y + h - 2, w - 2 * PX, 2);
    }

    /** A thin line between two parts of a panel. */
    static void rule(Graphics2D g, int x, int y, int w) {
        g.setColor(MARBLE_MID);
        g.fillRect(x, y, w, 2);
    }

    /** The selected row's tint, with a gold bar down its left edge. */
    static void rowHighlight(Graphics2D g, Rectangle r) {
        g.setColor(SELECTED);
        g.fillRect(r.x, r.y, r.width, r.height);
        g.setColor(GOLD_DARK);
        g.fillRect(r.x, r.y, PX, r.height);
    }

    // --------------------------------------------------------------- widgets

    static void button(Graphics2D g, String label, Rectangle r, boolean selected) {
        button(g, label, r, selected, BODY);
    }

    static void button(Graphics2D g, String label, Rectangle r, boolean selected, int size) {
        notched(g, r.x, r.y, r.width, r.height, PX, OUTLINE);
        g.setColor(selected ? GOLD : MARBLE_HI);
        g.fillRect(r.x + PX, r.y + PX, r.width - 2 * PX, r.height - 2 * PX);
        g.setColor(selected ? GOLD_DARK : MARBLE_SHADE);
        g.fillRect(r.x + PX, r.y + r.height - 2 * PX, r.width - 2 * PX, PX);
        textCentered(g, label, r.x + r.width / 2, r.y + (r.height - PX) / 2, size, INK);
    }

    /** One tab of a tab bar: the open one joins the panel below it. */
    static void tab(Graphics2D g, String label, Rectangle r, boolean open, boolean focused) {
        Color fill = open ? focused ? GOLD : MARBLE_HI : focused ? SELECTED : MARBLE_MID;
        g.setColor(OUTLINE);
        g.fillRect(r.x + PX, r.y, r.width - 2 * PX, PX);
        g.fillRect(r.x, r.y + PX, r.width, r.height - PX);
        g.setColor(fill);
        g.fillRect(r.x + PX, r.y + PX, r.width - 2 * PX, r.height - PX + (open ? PX : 0));
        if (open && !focused) {
            g.setColor(GOLD_DARK);
            g.fillRect(r.x + PX, r.y + PX, r.width - 2 * PX, PX);
        }
        textCentered(g, label, r.x + r.width / 2, r.y + r.height / 2 + 2, BODY, open ? INK : HUD_INK);
    }

    static final int KEYCAP_H = 28;

    static int keycapWidth(String key) {
        return Math.max(KEYCAP_H, textWidth(key, SMALL) + 14);
    }

    /** A keyboard key (or gamepad button) with its name on it, centred on {@code cy}. Returns its width. */
    static int keycap(Graphics2D g, String key, int x, int cy) {
        int w = keycapWidth(key);
        keycap(g, key, new Rectangle(x, cy - KEYCAP_H / 2, w, KEYCAP_H), MARBLE_HI, INK);
        return w;
    }

    static void keycap(Graphics2D g, String key, Rectangle r, Color face, Color ink) {
        notched(g, r.x, r.y, r.width, r.height, 2, OUTLINE);
        g.setColor(face);
        g.fillRect(r.x + 2, r.y + 2, r.width - 4, r.height - 4);
        g.setColor(lerp(face, OUTLINE, 0.35));
        g.fillRect(r.x + 2, r.y + r.height - 6, r.width - 4, 4);
        textCentered(g, key, r.x + r.width / 2 + 1, r.y + (r.height - 4) / 2, SMALL, ink);
    }

    /** An on/off switch filling {@code r}: gold with the knob on the right when on. */
    static void toggle(Graphics2D g, Rectangle r, boolean on) {
        notched(g, r.x, r.y, r.width, r.height, PX, OUTLINE);
        g.setColor(on ? GOLD : MARBLE_SHADE);
        g.fillRect(r.x + PX, r.y + PX, r.width - 2 * PX, r.height - 2 * PX);
        int kw = r.height - PX;
        int kx = on ? r.x + r.width - kw : r.x;
        notched(g, kx, r.y, kw, r.height, PX, OUTLINE);
        g.setColor(MARBLE_HI);
        g.fillRect(kx + PX, r.y + PX, kw - 2 * PX, r.height - 2 * PX);
        g.setColor(MARBLE_SHADE);
        g.fillRect(kx + PX, r.y + r.height - 2 * PX, kw - 2 * PX, PX);
    }

    /** A stepped bar filling {@code r}, with {@code step} of {@code steps} blocks lit. */
    static void bar(Graphics2D g, Rectangle r, int step, int steps, boolean active) {
        int pitch = r.width / steps;
        for (int i = 0; i < steps; i++) {
            int x = r.x + i * pitch, w = pitch - PX;
            g.setColor(OUTLINE);
            g.fillRect(x, r.y, w, r.height);
            boolean lit = i < step;
            g.setColor(!lit ? MARBLE : active ? GOLD : MARBLE_SHADE);
            g.fillRect(x + 2, r.y + 2, w - 4, r.height - 4);
            if (lit && active) {
                g.setColor(GOLD_DARK);
                g.fillRect(x + 2, r.y + r.height - 6, w - 4, 4);
            }
        }
    }

    /** The step a pointer at {@code p} picks on a {@link #bar} (0 left of it, so it can reach zero). */
    static int barStep(Rectangle r, int steps, Point p) {
        int pitch = r.width / steps;
        return Math.max(0, Math.min(steps, Math.floorDiv(p.x - r.x, pitch) + 1));
    }

    // ----------------------------------------------------------------- icons

    /** The pearl: gold if {@code found}, else a dotted ring. */
    static void pearl(Graphics2D g2, int cx, int cy, boolean found) {
        if (found) {
            Graphics2D d = (Graphics2D) g2.create();
            d.translate(cx, cy);
            d.scale(PX, PX);
            d.setColor(OUTLINE);
            blob(d, 0, 0, 4, 4);
            d.setColor(GOLD);
            blob(d, 0, 0, 3, 3);
            d.setColor(MARBLE_HI);
            d.fillRect(-2, -2, 2, 1);
            d.fillRect(-2, -1, 1, 1);
            d.dispose();
        } else {
            g2.setColor(MARBLE_SHADE);
            int r = 12;
            for (int i = 0; i < 12; i++) {
                double a = i * 2 * Math.PI / 12;
                g2.fillRect(cx + (int) Math.round(Math.cos(a) * r) - PX / 2,
                        cy + (int) Math.round(Math.sin(a) * r) - PX / 2, PX, PX);
            }
        }
    }

    // The gear, one letter to an art pixel: its outline, its face, and the hole.
    private static final String[] GEAR = {
        "    #####    ",
        " ## #ooo# ## ",
        " #o##ooo##o# ",
        "  #ooooooo#  ",
        "###oo###oo###",
        "#ooo#   #ooo#",
        "#ooo#   #ooo#",
        "#ooo#   #ooo#",
        "###oo###oo###",
        "  #ooooooo#  ",
        " #o##ooo##o# ",
        " ## #ooo# ## ",
        "    #####    ",
    };

    /** The gear that opens the settings, filling {@code r} ({@link #GEAR_SIZE} square); gold when selected. */
    static void gear(Graphics2D g, Rectangle r, boolean selected) {
        for (int y = 0; y < GEAR.length; y++) {
            for (int x = 0; x < GEAR.length; x++) {
                char c = GEAR[y].charAt(x);
                if (c == ' ') continue;
                g.setColor(c == '#' ? OUTLINE : selected ? GOLD : MARBLE_HI);
                g.fillRect(r.x + x * PX, r.y + y * PX, PX, PX);
            }
        }
    }

    static final int GEAR_SIZE = GEAR.length * PX;

    /** A medal: a ribbon-hung disc in bronze, silver or gold; nothing for {@code NONE}. */
    static void medal(Graphics2D g2, int cx, int cy, Settings.Medal medal) {
        if (medal == Settings.Medal.NONE) return;
        Color face = switch (medal) {
            case GOLD -> GOLD;
            case SILVER -> new Color(214, 216, 230);
            default -> new Color(204, 140, 92);
        };
        Color rim = switch (medal) {
            case GOLD -> GOLD_DARK;
            case SILVER -> new Color(150, 150, 172);
            default -> new Color(140, 88, 56);
        };
        Graphics2D d = (Graphics2D) g2.create();
        d.translate(cx, cy);
        d.scale(PX, PX);
        d.setColor(OUTLINE);                 // ribbon
        d.fillRect(-3, -6, 2, 4);
        d.fillRect(1, -6, 2, 4);
        d.setColor(new Color(120, 132, 196));
        d.fillRect(-2, -6, 1, 3);
        d.fillRect(2, -6, 1, 3);
        d.setColor(OUTLINE);
        blob(d, 0, 1, 4, 4);
        d.setColor(rim);
        blob(d, 0, 1, 3, 3);
        d.setColor(face);
        blob(d, 0, 1, 2.2, 2.2);
        d.setColor(MARBLE_HI);
        d.fillRect(-1, 0, 1, 1);
        d.dispose();
    }

    /** "Gold", "Silver", "Bronze", or "None yet". */
    static String medalName(Settings.Medal medal) {
        return switch (medal) {
            case GOLD -> "Gold";
            case SILVER -> "Silver";
            case BRONZE -> "Bronze";
            case NONE -> "None yet";
        };
    }

    // ------------------------------------------------------------- hint line

    /**
     * What a key does, for the hint line: the keyboard's keys and the
     * gamepad's buttons (each a list split at spaces), and what they do.
     * An empty list leaves the hint out for that device.
     */
    record Hint(String keys, String pad, String label) {}

    /** The hint line, centred on ({@code cx}, {@code cy}), for the device in use. */
    static void hints(Graphics2D g, int cx, int cy, boolean pad, Color ink, List<Hint> hints) {
        int gap = 28, x = cx - (hintsWidth(pad, hints) - gap) / 2;
        for (Hint h : hints) {
            String keys = pad ? h.pad() : h.keys();
            if (keys.isEmpty()) continue;
            for (String k : keys.split(" ")) x += keycap(g, k, x, cy) + 4;
            x += 4;
            text(g, h.label(), x, cy, SMALL, ink);
            x += textWidth(h.label(), SMALL) + gap;
        }
    }

    /** The width {@link #hints} takes, counting a gap after the last one. */
    static int hintsWidth(boolean pad, List<Hint> hints) {
        int w = 0;
        for (Hint h : hints) {
            String keys = pad ? h.pad() : h.keys();
            if (keys.isEmpty()) continue;
            for (String k : keys.split(" ")) w += keycapWidth(k) + 4;
            w += 4 + textWidth(h.label(), SMALL) + 28;
        }
        return w;
    }
}
