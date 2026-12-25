package fluidswap;

import static fluidswap.PixelArt.GOLD;
import static fluidswap.PixelArt.GOLD_DARK;
import static fluidswap.PixelArt.HUD_INK;
import static fluidswap.PixelArt.INK;
import static fluidswap.PixelArt.MARBLE_HI;
import static fluidswap.PixelArt.PX;
import static fluidswap.PixelArt.VOID_EDGE;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.Consumer;

/**
 * The level editor's screen (F2 in debug mode): the level standing still, with
 * what can be added down the left, the selected line of its file along the
 * bottom, and any problems top right. The mouse adds, moves and resizes
 * things; Enter edits the line itself, which reaches everything else. The
 * changes are made by {@link LevelEditor}.
 */
final class EditorScreen {

    /** What a key asks the panel to do. */
    enum Ask { NOTHING, PLAY, LEAVE }

    private static final LevelEditor.Kind[] KINDS = LevelEditor.Kind.values();
    private static final int PALETTE_W = 124, ROW_H = 28, LINE_H = 40;
    /** How far past the level's edges the view can go, in world px. */
    private static final int MARGIN = 200;
    /** How near an edge a press takes hold of it, in screen px at the usual zoom. */
    private static final int GRIP = 8;

    /** The keys, the ones to know first; a narrow window leaves off the last. */
    private static final List<Ui.Hint> HINTS = List.of(
            new Ui.Hint("F2", "", "Play"), new Ui.Hint("Ctrl+S", "", "Save"), new Ui.Hint("Esc", "", "Leave"),
            new Ui.Hint("Enter", "", "Edit line"), new Ui.Hint("Ctrl+Z", "", "Undo"), new Ui.Hint("Del", "", "Delete"),
            new Ui.Hint("- +", "", "Zoom"), new Ui.Hint("Ctrl+D", "", "Copy"));
    private static final List<Ui.Hint> TYPING_HINTS = List.of(
            new Ui.Hint("Enter", "", "Done"), new Ui.Hint("Esc", "", "Cancel"));

    private final LevelEditor level;
    private final int index; // 0-based
    private final Consumer<String> say;
    private final Camera camera = new Camera(new Random(0));
    private double left, top;   // the view's corner, world px
    private int zoomOut;        // times the usual zoom is halved
    private boolean outlines = true;

    private LevelEditor.Kind tool;     // what the next press adds, or null to select
    private LevelEditor.Item hovered;
    private int hoveredTool = -1;
    private StringBuilder typing;      // the line being typed, or null
    private boolean typingNew;         // it will be a new line
    private int caret;
    private String message;            // why the last thing asked for wasn't done, or null; shown with the problems
    private Point panFrom;             // where the pointer last was while dragging the view, or null

    /** {@code index} is the level's (0-based); the view starts around a point of it. {@code say} shows a message. */
    EditorScreen(LevelEditor level, int index, double x, double y, Consumer<String> say) {
        this.level = level;
        this.index = index;
        this.say = say;
        left = x - GamePanel.VIEW_WIDTH / 2.0;
        top = y - GamePanel.VIEW_HEIGHT / 2.0;
    }

    LevelEditor level() {
        return level;
    }

    int index() {
        return index;
    }

    // ---------------------------------------------------------------------- view

    /** The game's view of the window, zoomed out as far as the editor is. */
    private View zoomed(View v) {
        return new View(v.x(), v.y(), v.width(), v.height(), Math.max(1, v.zoom() >> zoomOut));
    }

    /** World px at a point of the window (in screen px). */
    private double[] world(View game, Point screen) {
        View v = zoomed(game);
        place(v);
        double k = (double) PX / v.zoom();
        return new double[] {camera.gridX() * PX + (screen.x - v.x()) * k, camera.gridY() * PX + (screen.y - v.y()) * k};
    }

    /** Keep the view on the level, and put the camera there. */
    private void place(View v) {
        World w = level.world();
        left = within(left, w.width(), v.worldW());
        top = within(top, w.height(), v.worldH());
        camera.lookAt(left, top);
    }

    private static double within(double at, double world, int view) {
        if (world + 2 * MARGIN <= view) return (world - view) / 2;
        return Math.max(-MARGIN, Math.min(world + MARGIN - view, at));
    }

    /** Zoom in ({@code by} -1) or out, about the middle of the view. */
    private void zoom(View game, int by) {
        View before = zoomed(game);
        int most = 31 - Integer.numberOfLeadingZeros(game.zoom()); // to one screen pixel an art pixel
        zoomOut = Math.max(0, Math.min(most, zoomOut + by));
        View after = zoomed(game);
        left += (before.worldW() - after.worldW()) / 2.0;
        top += (before.worldH() - after.worldH()) / 2.0;
        place(after);
    }

    /** Bring the selection into view, if it has a place and isn't there already. */
    private void showSelected(View game) {
        LevelEditor.Item i = level.selected() < 0 ? null : level.item(level.selected());
        if (i == null) return;
        View v = zoomed(game);
        place(v);
        if (i.x() + i.w() < left || i.x() > left + v.worldW() || i.y() + i.h() < top || i.y() > top + v.worldH()) {
            left = i.x() + i.w() / 2 - v.worldW() / 2.0;
            top = i.y() + i.h() / 2 - v.worldH() / 2.0;
        }
    }

    // ---------------------------------------------------------------------- keys

    /** A key went down. */
    Ask key(int code, int modifiers, View game) {
        if (typing != null) {
            typingKey(code);
            return Ask.NOTHING;
        }
        message = null;
        boolean shift = (modifiers & InputEvent.SHIFT_DOWN_MASK) != 0;
        if ((modifiers & (InputEvent.CTRL_DOWN_MASK | InputEvent.META_DOWN_MASK)) != 0) {
            level.drop();
            switch (code) {
                case KeyEvent.VK_Z -> {
                    if (shift) level.redo(); else level.undo();
                }
                case KeyEvent.VK_Y -> level.redo();
                case KeyEvent.VK_D -> level.duplicate();
                case KeyEvent.VK_S -> {
                    String why = level.save();
                    if (why == null) say.accept("SAVED"); else message = why;
                }
                default -> { }
            }
            tellRefusal();
            return Ask.NOTHING;
        }
        switch (code) {
            case KeyEvent.VK_F2 -> {
                level.drop();
                if (level.problems().isEmpty()) return Ask.PLAY;
                message = "Can't play it yet: this has to be put right first";
            }
            case KeyEvent.VK_F5 -> {
                level.drop();
                if (level.reload()) say.accept("READ FROM THE FILE AGAIN");
            }
            case KeyEvent.VK_ESCAPE -> {
                level.drop();
                if (tool != null) tool = null;
                else if (level.selected() >= 0) level.select(-1);
                else return Ask.LEAVE;
            }
            case KeyEvent.VK_ENTER -> {
                level.drop();
                if (level.selected() >= 0) type(level.text().line(level.selected()), false);
                else say.accept("SELECT SOMETHING FIRST");
            }
            case KeyEvent.VK_INSERT -> {
                level.drop();
                type("", true);
            }
            case KeyEvent.VK_DELETE, KeyEvent.VK_BACK_SPACE -> {
                level.drop();
                level.delete();
            }
            case KeyEvent.VK_TAB -> {
                level.drop();
                level.selectNext(shift ? -1 : 1);
                showSelected(game);
            }
            case KeyEvent.VK_LEFT -> arrow(-1, 0, shift);
            case KeyEvent.VK_RIGHT -> arrow(1, 0, shift);
            case KeyEvent.VK_UP -> arrow(0, -1, shift);
            case KeyEvent.VK_DOWN -> arrow(0, 1, shift);
            case KeyEvent.VK_MINUS, KeyEvent.VK_SUBTRACT -> zoom(game, 1);
            case KeyEvent.VK_EQUALS, KeyEvent.VK_PLUS, KeyEvent.VK_ADD -> zoom(game, -1);
            case KeyEvent.VK_H -> outlines = !outlines;
            default -> { }
        }
        tellRefusal();
        return Ask.NOTHING;
    }

    /** An arrow moves the selection (by a px with Shift), or the view if there isn't one. */
    private void arrow(int dx, int dy, boolean fine) {
        if (level.dragging()) return;
        if (level.selected() >= 0 && level.item(level.selected()) != null) {
            int by = fine ? 1 : LevelEditor.GRID;
            level.nudge(dx * by, dy * by);
        } else {
            left += dx * 80 << zoomOut;
            top += dy * 80 << zoomOut;
        }
    }

    private void type(String line, boolean isNew) {
        typing = new StringBuilder(line);
        caret = typing.length();
        typingNew = isNew;
        tool = null;
    }

    private void typingKey(int code) {
        switch (code) {
            case KeyEvent.VK_ESCAPE -> {
                typing = null;
                message = null;
            }
            case KeyEvent.VK_ENTER -> {
                String line = typing.toString();
                message = null;
                if (typingNew ? line.isBlank() || level.insert(line) : level.rewrite(line)) typing = null;
                tellRefusal(); // still typing, to put it right
            }
            case KeyEvent.VK_LEFT -> caret = Math.max(0, caret - 1);
            case KeyEvent.VK_RIGHT -> caret = Math.min(typing.length(), caret + 1);
            case KeyEvent.VK_HOME -> caret = 0;
            case KeyEvent.VK_END -> caret = typing.length();
            case KeyEvent.VK_BACK_SPACE -> {
                if (caret > 0) typing.deleteCharAt(--caret);
            }
            case KeyEvent.VK_DELETE -> {
                if (caret < typing.length()) typing.deleteCharAt(caret);
            }
            default -> { }
        }
    }

    /** A character was typed (the keys that edit come through {@link #key}). */
    void typed(char c) {
        if (typing == null || Character.isISOControl(c) || c == KeyEvent.CHAR_UNDEFINED) return;
        typing.insert(caret++, c);
    }

    private void tellRefusal() {
        String why = level.takeRefusal();
        if (why != null) message = why;
    }

    /** Why the last thing asked for wasn't done, or null: for the tests. */
    String message() {
        return message;
    }

    // --------------------------------------------------------------------- mouse

    /** The mouse was pressed: {@code ui} is where in the interface, {@code screen} in the window's pixels. */
    void press(Point ui, Point screen, boolean leftButton, View game) {
        if (leftButton && !level.dragging()) {
            int t = toolAt(ui);
            if (t >= 0) {
                typing = null;
                tool = tool == KINDS[t] ? null : KINDS[t];
                return;
            }
            if (paletteBounds().contains(ui) || lineBounds(game).contains(ui)) return;
        }
        typing = null;
        message = null;
        double[] at = world(game, screen);
        if (leftButton && tool != null) {
            level.draw(tool, at[0], at[1]);
            tool = null;
            tellRefusal();
            return;
        }
        if (leftButton) {
            int part = level.partAt(at[0], at[1], grip(game));
            LevelEditor.Item i = level.at(at[0], at[1], grip(game));
            if (part == 0 && i != null) level.select(i.line());
            if (part != 0 || i != null) {
                level.grab(at[0], at[1], part);
                return;
            }
            level.select(-1);
        }
        panFrom = screen; // on nothing, or with another button
    }

    void drag(Point screen, boolean fine, View game) {
        if (panFrom != null) {
            double k = (double) PX / zoomed(game).zoom();
            left -= (screen.x - panFrom.x) * k;
            top -= (screen.y - panFrom.y) * k;
            panFrom = screen;
        } else if (level.dragging()) {
            double[] at = world(game, screen);
            level.dragTo(at[0], at[1], fine);
        }
    }

    void release() {
        panFrom = null;
        level.drop();
    }

    /** The wheel turned: move the view (sideways with Shift). */
    void wheel(double notches, boolean sideways) {
        double by = notches * 80 * (1 << zoomOut);
        if (sideways) left += by; else top += by;
    }

    /** The pointer moved with no button down. Returns the cursor for where it is. */
    Cursor hover(Point ui, Point screen, View game) {
        hoveredTool = toolAt(ui);
        hovered = null;
        if (hoveredTool >= 0) return Cursor.getPredefinedCursor(Cursor.HAND_CURSOR);
        if (paletteBounds().contains(ui) || lineBounds(game).contains(ui)) return Cursor.getDefaultCursor();
        if (tool != null) return Cursor.getPredefinedCursor(Cursor.CROSSHAIR_CURSOR);
        double[] at = world(game, screen);
        int part = level.partAt(at[0], at[1], grip(game));
        if (part == 0) hovered = level.at(at[0], at[1], grip(game));
        return Cursor.getPredefinedCursor(switch (part) {
            case 0 -> hovered == null ? Cursor.DEFAULT_CURSOR : Cursor.MOVE_CURSOR;
            case LevelEditor.LEFT -> Cursor.W_RESIZE_CURSOR;
            case LevelEditor.RIGHT -> Cursor.E_RESIZE_CURSOR;
            case LevelEditor.TOP -> Cursor.N_RESIZE_CURSOR;
            case LevelEditor.BOTTOM -> Cursor.S_RESIZE_CURSOR;
            case LevelEditor.LEFT | LevelEditor.TOP -> Cursor.NW_RESIZE_CURSOR;
            case LevelEditor.RIGHT | LevelEditor.TOP -> Cursor.NE_RESIZE_CURSOR;
            case LevelEditor.LEFT | LevelEditor.BOTTOM -> Cursor.SW_RESIZE_CURSOR;
            case LevelEditor.RIGHT | LevelEditor.BOTTOM -> Cursor.SE_RESIZE_CURSOR;
            default -> Cursor.MOVE_CURSOR;
        });
    }

    private double grip(View game) {
        return GRIP << zoomOut;
    }

    private static Rectangle paletteBounds() {
        return new Rectangle(12, 64, PALETTE_W, KINDS.length * ROW_H + 12);
    }

    private static int toolAt(Point ui) {
        Rectangle b = paletteBounds();
        return ui.x >= b.x && ui.x < b.x + b.width && ui.y >= b.y + 6 && ui.y < b.y + 6 + KINDS.length * ROW_H
                ? (ui.y - b.y - 6) / ROW_H : -1;
    }

    /** The bar along the bottom with the selected line, and the hints below it. */
    private static Rectangle lineBounds(View game) {
        return new Rectangle(12, game.uiH() - LINE_H - 52, game.uiW() - 24, LINE_H);
    }

    // --------------------------------------------------------------------- paint

    /** The level as it stands. */
    void paintLevel(Graphics2D g2, View game, Renderer renderer, Particles none, long frame) {
        View v = zoomed(game);
        place(v);
        World w = level.world();
        renderer.paintWorld(g2, v, w, camera, none, false, null, frame);
        if (outlines) renderer.paintHitboxes(g2, v, w, camera);

        Graphics2D g = (Graphics2D) g2.create();
        double k = (double) v.zoom() / PX;
        g.scale(k, k);
        g.translate(-camera.gridX() * PX, -camera.gridY() * PX);
        g.setStroke(new BasicStroke((float) (2 / k)));
        g.setColor(VOID_EDGE);
        g.drawRect(0, 0, (int) w.width(), (int) w.height());
        if (hovered != null && hovered.line() != level.selected() && !level.dragging()) outline(g, hovered, MARBLE_HI, k);
        LevelEditor.Item i = level.selected() < 0 ? null : level.item(level.selected());
        if (i != null) {
            LevelText t = level.text();
            if (t.keyword(i.line()).equals("wisp") && t.words(i.line()) > 3) {
                int ex = (int) t.number(i.line(), 3), ey = (int) t.number(i.line(), 4), r = (int) Wisp.RADIUS;
                g.setColor(GOLD_DARK);
                g.drawLine((int) (i.x() + i.w() / 2), (int) (i.y() + i.h() / 2), ex, ey);
                g.drawOval(ex - r, ey - r, 2 * r, 2 * r);
            }
            outline(g, i, GOLD, k);
        }
        g.dispose();
    }

    /** A box around something, dark-edged so it shows on anything. */
    private static void outline(Graphics2D g, LevelEditor.Item i, Color color, double k) {
        int pad = (int) Math.ceil(3 / k), x = (int) i.x() - pad, y = (int) i.y() - pad;
        int w = (int) i.w() + 2 * pad, h = (int) i.h() + 2 * pad;
        g.setStroke(new BasicStroke((float) (5 / k)));
        g.setColor(INK);
        g.drawRect(x, y, w, h);
        g.setStroke(new BasicStroke((float) (2 / k)));
        g.setColor(color);
        g.drawRect(x, y, w, h);
    }

    /** The palette, the selected line, the problems and the keys. */
    void paintInterface(Graphics2D g, View game) {
        int w = game.uiW(), h = game.uiH();
        String title = "Editing level " + (index + 1) + (level.changed() ? " (not saved)" : "");
        Ui.plate(g, 12, 12, Ui.textWidth(title, Ui.BODY) + 32, 40);
        Ui.text(g, title, 28, 31, Ui.BODY, INK);

        Rectangle p = paletteBounds();
        Ui.panel(g, p);
        for (int i = 0; i < KINDS.length; i++) {
            Rectangle r = new Rectangle(p.x + 4, p.y + 6 + i * ROW_H, p.width - 8, ROW_H);
            if (KINDS[i] == tool || i == hoveredTool) Ui.rowHighlight(g, r);
            Ui.text(g, KINDS[i].label, r.x + 12, r.y + ROW_H / 2, Ui.SMALL, KINDS[i] == tool || i == hoveredTool ? INK : HUD_INK);
        }

        List<String> problems = level.problems();
        if (message != null || !problems.isEmpty()) {
            int pw = 400, shown = Math.min(3, problems.size());
            List<String> lines = new ArrayList<>();
            if (message != null) lines.addAll(Ui.wrap(message, Ui.SMALL, pw - 32));
            for (int i = 0; i < shown; i++) lines.addAll(Ui.wrap(problems.get(i), Ui.SMALL, pw - 32));
            if (problems.size() > shown) lines.add("... and " + (problems.size() - shown) + " more");
            Rectangle r = new Rectangle(w - 12 - pw, 12, pw, lines.size() * 20 + 24);
            Ui.panel(g, r);
            for (int i = 0; i < lines.size(); i++) {
                Ui.text(g, lines.get(i), r.x + 16, r.y + 20 + i * 20, Ui.SMALL, Ui.ERROR);
            }
        }

        Rectangle bar = lineBounds(game);
        Ui.panel(g, bar);
        int cy = bar.y + bar.height / 2 - 1, x = bar.x + 16, room = bar.width - 32;
        if (typing != null) {
            // As much of it as fits, with the caret always in it.
            int from = 0;
            while (Ui.textWidth(typing.substring(from, caret), Ui.SMALL) > room - 16) from++;
            int to = typing.length();
            while (to > caret && Ui.textWidth(typing.substring(from, to), Ui.SMALL) > room) to--;
            Ui.text(g, typing.substring(from, to), x, cy, Ui.SMALL, INK);
            g.setColor(GOLD_DARK);
            g.fillRect(x + Ui.textWidth(typing.substring(from, caret), Ui.SMALL), cy - 10, 2, 20);
        } else {
            int line = level.selected();
            String s = tool != null ? "Drag in the level to add: " + tool.label
                    : line >= 0 ? "Line " + (line + 1) + ":  " + level.text().line(line).strip()
                    : "Click something to select it, or choose something to add. Tab goes through the file's lines";
            while (Ui.textWidth(s, Ui.SMALL) > room) s = s.substring(0, s.length() - 4) + "...";
            Ui.text(g, s, x, cy, Ui.SMALL, line >= 0 && tool == null ? INK : HUD_INK);
        }
        List<Ui.Hint> hints = typing != null ? TYPING_HINTS : HINTS;
        while (Ui.hintsWidth(false, hints) > w - 24) hints = hints.subList(0, hints.size() - 1);
        int hw = Ui.hintsWidth(false, hints);
        Ui.plate(g, (w - hw) / 2, h - 44, hw, 38);
        Ui.hints(g, w / 2, h - 26, false, HUD_INK, hints);
    }
}
