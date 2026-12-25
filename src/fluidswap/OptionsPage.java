package fluidswap;

import static fluidswap.PixelArt.HUD_INK;
import static fluidswap.PixelArt.INK;

import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

/**
 * A settings page of rows, each an on/off switch or a bar with its
 * name and a line saying what it does. ←/→ turn a bar down and up, or a
 * switch off and on; Enter flips a switch; the mouse can click or drag.
 */
final class OptionsPage implements SettingsPage {

    /** One row. {@code keys} is its shortcut (keys split at spaces), or empty. */
    sealed interface Row permits Switch, Bar {
        String label();
        String note();
        String keys();
    }

    record Switch(String label, String note, String keys, BooleanSupplier get, Consumer<Boolean> set)
            implements Row {}

    /**
     * A bar from {@code min} tenths to all ten; {@code live} is false while it
     * has no effect (a volume, with the sound off).
     */
    record Bar(String label, String note, String keys, BooleanSupplier live, int min, IntSupplier get, IntConsumer set)
            implements Row {}

    private static final int STEPS = AudioManager.VOLUME_STEPS;
    /** A row's height, unless there are too many for the page. */
    private static final int ROW_H = 100;

    private final String title;
    private final AudioManager audio;
    private final List<Row> rows;
    private final Rectangle[] bounds;   // each row
    private final Rectangle[] controls; // each row's switch or bar
    private int sel;
    private int dragging = -1; // the bar being dragged, or -1

    OptionsPage(String title, AudioManager audio, List<Row> rows) {
        this.title = title;
        this.audio = audio;
        this.rows = rows;
        bounds = new Rectangle[rows.size()];
        controls = new Rectangle[rows.size()];
        for (int i = 0; i < rows.size(); i++) {
            bounds[i] = new Rectangle();
            controls[i] = new Rectangle();
        }
    }

    @Override public String title() {
        return title;
    }

    @Override public void select(boolean last) {
        sel = last ? rows.size() - 1 : 0;
        dragging = -1;
    }

    @Override public boolean move(int dRow, int dCol) {
        if (dCol != 0) {
            Row row = rows.get(sel);
            if (row instanceof Bar b) {
                setBar(b, b.get().getAsInt() + dCol);
            } else if (row instanceof Switch s) {
                setSwitch(s, dCol > 0);
            }
            return true;
        }
        int next = sel + dRow;
        if (next < 0 || next >= rows.size()) return false;
        sel = next;
        audio.play(Sfx.UI_HOVER);
        return true;
    }

    @Override public void activate() {
        if (rows.get(sel) instanceof Switch s) setSwitch(s, !s.get().getAsBoolean());
    }

    private void setSwitch(Switch s, boolean on) {
        if (s.get().getAsBoolean() == on) return;
        s.set().accept(on);
        audio.play(Sfx.UI_TOGGLE);
    }

    private static void setBar(Bar b, int step) {
        int to = Math.max(b.min(), Math.min(STEPS, step));
        if (to != b.get().getAsInt() || !b.live().getAsBoolean()) b.set().accept(to);
    }

    private int at(Point p) {
        for (int i = 0; i < bounds.length; i++) {
            if (bounds[i].contains(p)) return i;
        }
        return -1;
    }

    @Override public boolean hover(Point p) {
        int i = at(p);
        if (i < 0) return false;
        if (i != sel) audio.play(Sfx.UI_HOVER);
        sel = i;
        return true;
    }

    /** A switch flips from anywhere on its row; a bar needs the pointer on it (or just left of it, for zero). */
    @Override public boolean press(Point p) {
        dragging = -1;
        int i = at(p);
        if (i < 0) return false;
        sel = i;
        if (rows.get(i) instanceof Bar b) {
            Rectangle r = controls[i];
            if (p.x >= r.x - 20 && p.x < r.x + r.width) {
                dragging = i;
                setBar(b, Ui.barStep(r, STEPS, p));
            }
        } else {
            activate();
        }
        return true;
    }

    @Override public void drag(Point p) {
        if (dragging >= 0 && rows.get(dragging) instanceof Bar b) {
            int step = Ui.barStep(controls[dragging], STEPS, p);
            if (Math.max(b.min(), step) != b.get().getAsInt()) setBar(b, step);
        }
    }

    @Override public void paint(Graphics2D g, Rectangle area, boolean focused, boolean pad) {
        int rowH = Math.min(ROW_H, area.height / rows.size());
        for (int i = 0; i < rows.size(); i++) {
            Row row = rows.get(i);
            Rectangle b = bounds[i];
            b.setBounds(area.x, area.y + i * rowH, area.width, rowH);
            if (focused && i == sel) Ui.rowHighlight(g, b);
            else if (i > 0 && !(focused && i - 1 == sel)) Ui.rule(g, b.x, b.y, b.width);

            int cy = b.y + b.height / 2, right = b.x + b.width - 24;
            Ui.text(g, row.label(), b.x + 24, cy - 14, Ui.HEAD, INK);
            Ui.text(g, row.note(), b.x + 24, cy + 18, Ui.SMALL, HUD_INK);

            Rectangle c = controls[i];
            if (row instanceof Switch s) {
                boolean on = s.get().getAsBoolean();
                c.setBounds(right - 72, cy - 16, 72, 32);
                Ui.toggle(g, c, on);
                Ui.textRight(g, on ? "On" : "Off", c.x - 14, cy, Ui.BODY, on ? INK : HUD_INK);
            } else if (row instanceof Bar bar) {
                int step = bar.get().getAsInt();
                boolean live = bar.live().getAsBoolean();
                c.setBounds(right - 72 - 280, cy - 16, 280, 32);
                Ui.bar(g, c, step, STEPS, live);
                Ui.textRight(g, step * 10 + "%", right, cy, Ui.BODY, live ? INK : HUD_INK);
            }
            if (!row.keys().isEmpty() && !pad) {
                int kx = b.x + 330;
                for (String k : row.keys().split(" ")) kx += Ui.keycap(g, k, kx, cy) + 4;
            }
        }
    }

    @Override public List<Ui.Hint> hints() {
        return List.of(new Ui.Hint("↑ ↓", "D-pad", "Select"),
                rows.get(sel) instanceof Bar
                        ? new Ui.Hint("← →", "← →", "Adjust")
                        : new Ui.Hint("Enter", "A", "Switch"));
    }
}
