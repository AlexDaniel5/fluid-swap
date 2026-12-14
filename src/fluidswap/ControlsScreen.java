package fluidswap;

import static fluidswap.PixelArt.GOLD;
import static fluidswap.PixelArt.GOLD_DARK;
import static fluidswap.PixelArt.HUD_INK;
import static fluidswap.PixelArt.INK;
import static fluidswap.PixelArt.MARBLE_HI;
import static fluidswap.PixelArt.MARBLE_SHADE;
import static fluidswap.PixelArt.PX;
import static fluidswap.PixelArt.VOID;
import static fluidswap.PixelArt.VOID_EDGE;
import static fluidswap.PixelArt.pixelButton;
import static fluidswap.PixelArt.pixelText;
import static fluidswap.PixelArt.withAlpha;

import fluidswap.Keymap.Action;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.event.KeyEvent;

/**
 * The Controls screen, opened from the level select or the pause menu: one
 * row per gameplay action with its {@link Keymap#SLOTS} keys. Choose a slot
 * (click it, or arrows and Enter) and press the new key; Backspace or Delete
 * empties a slot, Esc backs out. Every change is saved straight away.
 */
final class ControlsScreen {

    private static final int ROWS = Action.values().length;
    /** The row below the actions: [Reset to defaults] [Back]. */
    private static final int BUTTON_ROW = ROWS;
    private static final int COL_RESET = 0, COL_BACK = 1;
    private static final Color ERROR = new Color(196, 52, 52);

    private final Keymap keymap;
    private final Settings settings;
    private final AudioManager audio;

    private final Rectangle[][] slots = new Rectangle[ROWS][Keymap.SLOTS];
    private final Rectangle reset = new Rectangle(), back = new Rectangle();

    private int row, col;        // the selected slot or button (keyboard and mouse share it)
    private boolean capturing;   // waiting for the new key for the selected slot
    private String message;      // the last refusal or confirmation, or null
    private boolean messageIsError;

    ControlsScreen(Keymap keymap, Settings settings, AudioManager audio) {
        this.keymap = keymap;
        this.settings = settings;
        this.audio = audio;
        for (Rectangle[] r : slots) {
            for (int s = 0; s < r.length; s++) r[s] = new Rectangle();
        }
    }

    /** Opened: select the first key, nothing pending. */
    void open() {
        row = 0;
        col = 0;
        capturing = false;
        message = null;
    }

    /** True while waiting for a key to bind (every key goes to the screen then). */
    boolean capturing() {
        return capturing;
    }

    /** A key went down. Returns true when the screen should close. */
    boolean key(int code) {
        if (capturing) {
            capturing = false;
            if (code == KeyEvent.VK_ESCAPE) {
                message = null;
            } else if (code == KeyEvent.VK_BACK_SPACE || code == KeyEvent.VK_DELETE) {
                clearSelected();
            } else {
                Action a = Action.values()[row];
                String why = keymap.bind(a, col, code);
                if (why == null) {
                    settings.saveFrom(keymap);
                    audio.play(Sfx.UI_TOGGLE);
                    say(a.label.toUpperCase() + ": " + keymap.names(a, " / "), false);
                } else {
                    say(why, true);
                }
            }
            return false;
        }
        switch (code) {
            case KeyEvent.VK_ESCAPE -> {
                audio.play(Sfx.UI_SELECT);
                return true;
            }
            case KeyEvent.VK_UP -> move(-1, 0);
            case KeyEvent.VK_DOWN -> move(1, 0);
            case KeyEvent.VK_LEFT -> move(0, -1);
            case KeyEvent.VK_RIGHT -> move(0, 1);
            case KeyEvent.VK_ENTER, KeyEvent.VK_SPACE -> {
                return activate();
            }
            case KeyEvent.VK_BACK_SPACE, KeyEvent.VK_DELETE -> {
                if (row < ROWS) clearSelected();
            }
            default -> { }
        }
        return false;
    }

    private void move(int dRow, int dCol) {
        row = Math.floorMod(row + dRow, ROWS + 1);
        int cols = row == BUTTON_ROW ? 2 : Keymap.SLOTS;
        col = Math.floorMod(Math.min(col, cols - 1) + dCol, cols);
        audio.play(Sfx.UI_HOVER);
    }

    /** Act on the selection: start listening for a key, reset, or go back. True to close. */
    private boolean activate() {
        audio.play(Sfx.UI_SELECT);
        if (row < ROWS) {
            capturing = true;
            message = null;
            return false;
        }
        if (col == COL_BACK) return true;
        keymap.reset();
        settings.saveFrom(keymap);
        say("CONTROLS RESET TO DEFAULTS", false);
        return false;
    }

    private void clearSelected() {
        Action a = Action.values()[row];
        String why = keymap.clear(a, col);
        if (why == null) {
            settings.saveFrom(keymap);
            audio.play(Sfx.UI_TOGGLE);
            message = null;
        } else {
            say(why, true);
        }
    }

    private void say(String text, boolean error) {
        message = text;
        messageIsError = error;
    }

    /** The pointer moved: select what it's over. True when that's clickable. */
    boolean hover(Point p) {
        if (capturing) return false;
        int[] at = at(p);
        if (at == null) return false;
        if (at[0] != row || at[1] != col) {
            row = at[0];
            col = at[1];
            audio.play(Sfx.UI_HOVER);
        }
        return true;
    }

    /** A click: choose what's under {@code p}. True when the screen should close. */
    boolean click(Point p) {
        int[] at = at(p);
        if (at == null) return false;
        row = at[0];
        col = at[1];
        capturing = false;
        return activate();
    }

    private int[] at(Point p) {
        for (int r = 0; r < ROWS; r++) {
            for (int s = 0; s < Keymap.SLOTS; s++) {
                if (slots[r][s].contains(p)) return new int[] {r, s};
            }
        }
        if (reset.contains(p)) return new int[] {BUTTON_ROW, COL_RESET};
        if (back.contains(p)) return new int[] {BUTTON_ROW, COL_BACK};
        return null;
    }

    /**
     * Draw the screen. {@code overGame} dims the frozen level behind it (from
     * the pause menu) and uses pale lettering; otherwise it sits on the backdrop.
     */
    void paint(Graphics2D g2, int viewW, int viewH, boolean overGame) {
        Color ink = overGame ? MARBLE_HI : INK;
        Color soft = overGame ? MARBLE_SHADE : HUD_INK;
        if (overGame) {
            // Darker than the pause menu's dim: the rows reach up past the HUD lines.
            g2.setColor(withAlpha(VOID, 240));
            g2.fillRect(0, 0, viewW, viewH);
        }
        int ty = viewH / 6;
        pixelText(g2, "CONTROLS", viewW / 2, ty, 18, Math.max(3, viewW / 240), ink,
                overGame ? VOID_EDGE : GOLD, true);

        int labelW = 320, sw = 150, sh = 36, gap = 12, rowH = 44;
        int total = labelW + Keymap.SLOTS * sw + (Keymap.SLOTS - 1) * gap;
        int x0 = (viewW - total) / 2 / PX * PX;
        int y0 = (ty + 40) / PX * PX;
        int ascent = PixelArt.metrics(10).getAscent();
        for (int r = 0; r < ROWS; r++) {
            Action a = Action.values()[r];
            int y = y0 + r * rowH;
            pixelText(g2, a.label, x0, y + sh / 2 + ascent, 10, 2, ink, null, false);
            for (int s = 0; s < Keymap.SLOTS; s++) {
                Rectangle b = slots[r][s];
                b.setBounds(x0 + labelW + s * (sw + gap), y, sw, sh);
                boolean sel = r == row && s == col;
                String label = sel && capturing ? "PRESS A KEY" : Keymap.keyName(keymap.key(a, s));
                pixelButton(g2, label.isEmpty() ? "-" : label, b, sel, sel && capturing ? 8 : 10, 2);
            }
        }

        int by = y0 + ROWS * rowH + 16;
        int bw = 260, bh = 44;
        reset.setBounds((viewW / 2 - bw - 8) / PX * PX, by, bw, bh);
        back.setBounds((viewW / 2 + 8) / PX * PX, by, bw, bh);
        pixelButton(g2, "Reset to defaults", reset, row == BUTTON_ROW && col == COL_RESET, 10, 2);
        pixelButton(g2, "Back", back, row == BUTTON_ROW && col == COL_BACK, 10, 2);

        String hint = capturing
                ? "Press the new key for " + Action.values()[row].label + "    Backspace clear    Esc cancel"
                : "Click a key or use arrows + Enter to change it    Backspace clear    Esc back";
        pixelText(g2, hint, viewW / 2, by + bh + 32, 8, 2, soft, null, true);
        if (message != null) {
            pixelText(g2, message, viewW / 2, by + bh + 60, 8, 2,
                    messageIsError ? ERROR : overGame ? GOLD : GOLD_DARK, null, true);
        }
    }
}
