package fluidswap;

import static fluidswap.PixelArt.GOLD;
import static fluidswap.PixelArt.GOLD_DARK;
import static fluidswap.PixelArt.HUD_INK;
import static fluidswap.PixelArt.INK;
import static fluidswap.PixelArt.MARBLE;
import static fluidswap.PixelArt.MARBLE_HI;
import static fluidswap.PixelArt.MARBLE_SHADE;

import fluidswap.Keymap.Action;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.event.KeyEvent;
import java.util.List;

/**
 * The settings screen's Controls tab: a row per gameplay action with its
 * {@link Keymap#SLOTS} keys and, for reference, the gamepad's buttons.
 * Choose a slot (click it, or arrows and Enter) and press the new key;
 * Backspace or Delete empties a slot, Esc cancels. Every change is saved
 * straight away.
 */
final class ControlsPage implements SettingsPage {

    private static final Action[] ACTIONS = Action.values();
    private static final int ROWS = ACTIONS.length;
    /** The row below the actions: [Reset to defaults]. */
    private static final int RESET_ROW = ROWS;

    /** The keys that can't be changed. */
    private static final List<Ui.Hint> FIXED = List.of(
            new Ui.Hint("Esc", "Start", "Pause"),
            new Ui.Hint("R", "", "Retry"),
            new Ui.Hint("M", "", "Mute"),
            new Ui.Hint("F11", "", "Fullscreen"));

    private final Keymap keymap;
    private final Settings settings;
    private final AudioManager audio;

    private final Rectangle[][] slots = new Rectangle[ROWS][Keymap.SLOTS];
    private final Rectangle reset = new Rectangle();

    private int row, col;        // the selected slot (keyboard and mouse share it)
    private boolean capturing;   // waiting for the new key for the selected slot
    private String message;      // the last refusal or confirmation, or null
    private boolean messageIsError;

    ControlsPage(Keymap keymap, Settings settings, AudioManager audio) {
        this.keymap = keymap;
        this.settings = settings;
        this.audio = audio;
        for (Rectangle[] r : slots) {
            for (int s = 0; s < r.length; s++) r[s] = new Rectangle();
        }
    }

    @Override public String title() {
        return "Controls";
    }

    @Override public void select(boolean last) {
        row = last ? RESET_ROW : 0;
        col = 0;
        capturing = false;
        message = null;
    }

    @Override public boolean capturing() {
        return capturing;
    }

    @Override public void capture(int code) {
        capturing = false;
        if (code == KeyEvent.VK_ESCAPE) {
            message = null;
        } else if (code == KeyEvent.VK_BACK_SPACE || code == KeyEvent.VK_DELETE) {
            clear();
        } else {
            Action a = ACTIONS[row];
            String why = keymap.bind(a, col, code);
            if (why == null) {
                settings.saveFrom(keymap);
                audio.play(Sfx.UI_TOGGLE);
                say(a.label + ": " + keymap.names(a, ", "), false);
            } else {
                say(why, true);
            }
        }
    }

    @Override public boolean move(int dRow, int dCol) {
        int next = row + dRow;
        if (next < 0 || next > RESET_ROW) return false;
        row = next;
        if (row < ROWS) col = Math.floorMod(col + dCol, Keymap.SLOTS);
        audio.play(Sfx.UI_HOVER);
        return true;
    }

    /** Start listening for the selected slot's new key, or reset them all. */
    @Override public void activate() {
        audio.play(Sfx.UI_SELECT);
        if (row < ROWS) {
            capturing = true;
            message = null;
            return;
        }
        keymap.reset();
        settings.saveFrom(keymap);
        say("Back to the default keys", false);
    }

    /** Empty the selected slot. */
    @Override public void clear() {
        if (row >= ROWS) return;
        String why = keymap.clear(ACTIONS[row], col);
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

    @Override public boolean hover(Point p) {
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

    /** A press on a slot or the button chooses it; anywhere else stops listening for a key. */
    @Override public boolean press(Point p) {
        capturing = false;
        int[] at = at(p);
        if (at == null) return false;
        row = at[0];
        col = at[1];
        activate();
        return true;
    }

    private int[] at(Point p) {
        for (int r = 0; r < ROWS; r++) {
            for (int s = 0; s < Keymap.SLOTS; s++) {
                if (slots[r][s].contains(p)) return new int[] {r, s};
            }
        }
        return reset.contains(p) ? new int[] {RESET_ROW, col} : null;
    }

    @Override public void paint(Graphics2D g, Rectangle area, boolean focused, boolean pad) {
        int slotW = 116, slotH = 34, pitch = 40, labelW = 244;
        int keysX = area.x + labelW, padX = keysX + Keymap.SLOTS * (slotW + 8) + 20;
        Ui.text(g, "ACTION", area.x + 12, area.y + 8, Ui.SMALL, GOLD_DARK);
        Ui.text(g, "KEYBOARD", keysX, area.y + 8, Ui.SMALL, GOLD_DARK);
        Ui.text(g, "GAMEPAD", padX, area.y + 8, Ui.SMALL, GOLD_DARK);

        int top = area.y + 24;
        for (int r = 0; r < ROWS; r++) {
            Action a = ACTIONS[r];
            int y = top + r * pitch, cy = y + pitch / 2;
            if (focused && r == row) {
                Ui.rowHighlight(g, new Rectangle(area.x, y, area.width, pitch));
            }
            Ui.text(g, a.label, area.x + 12, cy, Ui.BODY, INK);
            for (int s = 0; s < Keymap.SLOTS; s++) {
                Rectangle b = slots[r][s];
                b.setBounds(keysX + s * (slotW + 8), cy - slotH / 2, slotW, slotH);
                boolean sel = focused && r == row && s == col;
                boolean empty = keymap.key(a, s) == Keymap.NONE;
                String label = sel && capturing ? "Press..." : empty ? "-" : fit(Keymap.keyName(keymap.key(a, s)), slotW - 12);
                Color face = sel ? GOLD : empty ? MARBLE : MARBLE_HI;
                Ui.keycap(g, label, b, face, empty && !sel ? MARBLE_SHADE : INK);
            }
            int px = padX;
            for (String button : PadControls.buttonNames(a)) px += Ui.keycap(g, button, px, cy) + 6;
        }

        int by = top + ROWS * pitch + 12;
        reset.setBounds(area.x, by, 244, 40);
        Ui.button(g, "Reset to defaults", reset, focused && row == RESET_ROW);
        if (capturing) {
            Ui.text(g, "Press a key for: " + ACTIONS[row].label, area.x + 268, by + 20, Ui.BODY, INK);
        } else if (message != null) {
            Ui.text(g, message, area.x + 268, by + 20, Ui.BODY, messageIsError ? Ui.ERROR : GOLD_DARK);
        }
        Ui.text(g, "FIXED KEYS", area.x + 12, by + 70, Ui.SMALL, GOLD_DARK);
        int w = Ui.hintsWidth(false, FIXED) - 28;
        Ui.hints(g, keysX + w / 2, by + 70, false, HUD_INK, FIXED);
    }

    /** {@code s}, cut short with "..." if it's wider than {@code width}. */
    private static String fit(String s, int width) {
        if (Ui.textWidth(s, Ui.SMALL) <= width) return s;
        while (s.length() > 1 && Ui.textWidth(s + "...", Ui.SMALL) > width) s = s.substring(0, s.length() - 1);
        return s + "...";
    }

    @Override public List<Ui.Hint> hints() {
        if (capturing) {
            return List.of(new Ui.Hint("Backspace", "", "Clear"), new Ui.Hint("Esc", "B", "Cancel"));
        }
        return row == RESET_ROW
                ? List.of(new Ui.Hint("Enter", "A", "Reset"))
                : List.of(new Ui.Hint("Enter", "A", "Change key"), new Ui.Hint("Backspace", "", "Clear"));
    }
}
