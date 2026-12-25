package fluidswap;

import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.KeyListener;
import java.awt.event.MouseEvent;
import java.awt.event.MouseListener;
import java.awt.event.MouseMotionListener;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Tests of the level editor: that its edits leave the rest of the file alone,
 * the edits themselves, undo, saving, and the whole of it as a player drives
 * it, with the mouse and keys. All of it runs on a copy of the levels in a
 * temporary folder, so nothing here can write to the real ones.
 */
public final class EditorTest {

    private static int passed = 0;
    private static int failed = 0;

    private static final String SMALL = """
            # A small level.
            name  Test Yard          # shown in the menu
            size  2000 1000
            spawn 200 480

            # The floor.
            block  100 500 800 100 grass      # start here
            platform 400 380 200
            water  1000 520 300 200 0 -40
            wisp   600 300 800 300 4 0.25
            finish 700 420 160 110
            """;

    public static void main(String[] args) throws IOException {
        System.setProperty("java.awt.headless", "true");
        Path levels = FeatureTest.tempDir("fslevels");
        try (var files = Files.list(Path.of("levels"))) {
            for (Path f : files.toList()) Files.copy(f, levels.resolve(f.getFileName()));
        }
        System.setProperty("fluidswap.levels", levels.toString()); // (before anything asks Level for them)
        testTextIsKeptAsWritten();
        testNumbersChangeInPlace();
        testEveryLevelSurvivesTheEditor();
        testSelecting();
        testMoving();
        testResizing();
        testDrawingNewThings();
        testEditsThatCannotBeReadAreRefused();
        testUndo();
        testSaving();
        testSavingOverSomeoneElsesChange();
        testLevelsInAJarAreLeftAlone();
        testMouseInTheWindow();
        testTypingALine();
        testDraftsDoNotCount();
        testEditorNeedsDebugMode();
        testSavingFromTheGame();
        FeatureTest.deleteAll(levels);

        System.out.println();
        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    private static Path file(String text) throws IOException {
        Path f = FeatureTest.tempDir("fseditor").resolve("level1.txt");
        Files.writeString(f, text, StandardCharsets.UTF_8);
        return f;
    }

    private static void done(Path f) {
        FeatureTest.deleteAll(f.getParent());
    }

    private static LevelEditor small() throws IOException {
        Path f = file(SMALL);
        LevelEditor e = new LevelEditor(f);
        done(f);
        return e;
    }

    /** The lines of {@code after} that aren't in the same place in {@code before} (the same number of lines). */
    private static List<String> changed(String before, String after) {
        String[] a = before.split("\n", -1), b = after.split("\n", -1);
        List<String> out = new ArrayList<>();
        if (a.length != b.length) return List.of(a.length + " lines became " + b.length);
        for (int i = 0; i < a.length; i++) if (!a[i].equals(b[i])) out.add(b[i]);
        return out;
    }

    private static void drag(LevelEditor e, double x0, double y0, double x1, double y1) {
        e.grab(x0, y0, e.partAt(x0, y0, 8));
        e.dragTo((x0 + x1) / 2, (y0 + y1) / 2, false);
        e.dragTo(x1, y1, false);
        e.drop();
    }

    // --- the text --------------------------------------------------------------

    private static void testTextIsKeptAsWritten() {
        for (String s : new String[] {SMALL, SMALL.stripTrailing(), SMALL.replace("\n", "\r\n"), "", "\n\n", "\t name x \r\n#"}) {
            check("text goes in and out as it was (" + s.length() + " characters)", LevelText.of(s).text().equals(s));
        }
        LevelText t = LevelText.of(SMALL.replace("\n", "\r\n"));
        check("Windows line endings are kept by edits and given to new lines",
                t.withNumber(3, 1, 210).withInserted(4, "pearl 1 2").text()
                        .equals(SMALL.replace("spawn 200 480\n", "spawn 210 480\npearl 1 2\n").replace("\n", "\r\n")));
    }

    private static void testNumbersChangeInPlace() {
        LevelText t = LevelText.of("  block  100 500   40 48\tsolid    # note 100 500");
        check("only the number changes", t.withNumber(0, 2, 510).line(0).equals("  block  100 510   40 48\tsolid    # note 100 500"));
        check("a longer one takes its room from the space before the comment",
                t.withNumber(0, 1, -1100).line(0).equals("  block  -1100 500   40 48\tsolid  # note 100 500"));
        check("a shorter one gives it back", t.withNumber(0, 1, 5).line(0).equals("  block  5 500   40 48\tsolid      # note 100 500"));
        check("there's always a space left", t.withNumber(0, 1, 123456789).line(0).endsWith("solid # note 100 500"));
        check("fractions are kept", t.withNumber(0, 1, 12.5).word(0, 1).equals("12.5"));
        check("a comment has no keyword, and an indented line does",
                LevelText.of(" # block 1 2").keyword(0).isEmpty() && t.keyword(0).equals("block"));
    }

    /** Moving any one thing in any of the game's levels, and back, is the same file again; and only its line changed. */
    private static void testEveryLevelSurvivesTheEditor() throws IOException {
        for (int n = 0; n < Level.COUNT; n++) {
            String before = Files.readString(Level.file(n), StandardCharsets.UTF_8);
            Path f = file(before);
            LevelEditor e = new LevelEditor(f);
            boolean oneLine = true, back = true, kept = true;
            int comments = (int) before.lines().filter(l -> l.contains("#")).count();
            for (LevelEditor.Item i : e.items()) {
                e.select(i.line());
                e.nudge(30, -20);
                oneLine &= changed(before, e.text().text()).size() == 1;
                kept &= e.text().text().lines().filter(l -> l.contains("#")).count() == comments;
                e.select(i.line()); // (so the two are undone apart)
                e.nudge(-30, 20);
                back &= e.text().text().equals(before);
            }
            LevelFile.Loaded l = LevelFile.read(f);
            check("level " + (n + 1) + ": each of its " + e.items().size() + " things moves by its own line, and back",
                    oneLine && back && kept && e.items().size() == l.lines().size() + 1);
            check("... and it has no problems", e.problems().isEmpty() && !e.changed());
            done(f);
        }
    }

    // --- edits -----------------------------------------------------------------

    private static void testSelecting() throws IOException {
        LevelEditor e = small();
        check("a click finds the block", e.at(150, 550, 8).line() == 6);
        check("the smallest thing wins: the flag's box, over the block", e.at(750, 510, 8).line() == 10);
        check("a platform, which is only a line, can be hit from beside it", e.at(500, 384, 2).line() == 7);
        check("there's nothing in the sky", e.at(300, 100, 8) == null);
        check("the spawn is there too", e.at(200, 480, 8).line() == 3);
        List<String> seen = new ArrayList<>();
        for (int i = 0; i < 9; i++) {
            e.selectNext(1);
            seen.add(e.text().keyword(e.selected()));
        }
        check("Tab goes through the file's lines, skipping comments, and round again " + seen,
                seen.equals(List.of("name", "size", "spawn", "block", "platform", "water", "wisp", "finish", "name")));
        e.selectNext(-1);
        check("... and back", e.text().keyword(e.selected()).equals("finish"));
    }

    private static void testMoving() throws IOException {
        LevelEditor e = small();
        e.select(6);
        drag(e, 300, 550, 323, 556);
        check("dragging moves by the grid (" + e.text().line(6) + ")",
                changed(SMALL, e.text().text()).equals(List.of("block  120 510 800 100 grass      # start here")));
        e = small();
        e.select(6);
        e.grab(300, 550, 0);
        e.dragTo(303, 553, false);
        check("a slip of the hand moves nothing", !e.changed());
        e.dragTo(303, 553, true);
        check("with Alt it moves by the px", e.text().line(6).startsWith("block  103 503 800 100"));
        e.drop();

        e = small();
        e.select(9);
        e.nudge(0, 10);
        check("a wisp's far end goes with it", e.text().line(9).equals("wisp   600 310 800 310 4 0.25"));
        drag(e, 800, 310, 860, 250);
        check("... unless that's what is dragged", e.text().line(9).equals("wisp   600 310 860 250 4 0.25"));
        check("an off-grid thing comes onto the grid when moved, in the way it's moved", offGrid());
    }

    private static boolean offGrid() throws IOException {
        LevelEditor e = small();
        e.select(3);
        e.rewrite("spawn 203 477");
        e.select(3);
        e.grab(203, 477, 0);
        e.dragTo(230, 478, false);
        return e.text().line(3).equals("spawn 230 477");
    }

    private static void testResizing() throws IOException {
        LevelEditor e = small();
        e.select(8); // water 1000 520 300 200, with a current
        drag(e, 1299, 600, 1339, 640);
        check("the right edge", e.text().line(8).equals("water  1000 520 340 200 0 -40"));
        drag(e, 1001, 521, 961, 501);
        check("the top left corner, the others staying put", e.text().line(8).equals("water  960 500 380 220 0 -40"));
        drag(e, 961, 600, 2000, 600);
        check("no edge goes past the other (" + e.text().line(8) + ")", e.text().line(8).equals("water  1330 500 10 220 0 -40"));
        e.select(7);
        drag(e, 599, 380, 699, 440);
        check("a platform only gets longer", e.text().line(7).equals("platform 400 380 300"));
        e.select(3);
        check("the spawn has no edges to drag", e.partAt(181, 480, 8) == 0);
        check("nor has anything that isn't selected", e.partAt(101, 550, 8) == 0);
    }

    private static void testDrawingNewThings() throws IOException {
        for (LevelEditor.Kind kind : LevelEditor.Kind.values()) {
            LevelEditor e = small();
            int items = e.items().size(), lines = e.text().size();
            e.draw(kind, 1503, 298);
            e.drop();
            LevelEditor.Item i = e.item(e.selected());
            boolean added = e.items().size() == items + 1 && e.text().size() == lines + 1 && i != null
                    && e.takeRefusal() == null;
            check("a click adds: " + kind.label + " (" + e.text().line(e.selected()) + ")", added
                    && e.text().number(e.selected(), 1) == 1500 && e.text().number(e.selected(), 2) == 300);
            check("... at the end of the file, before its last line ending", e.selected() == lines - 1
                    && e.text().text().endsWith("\n"));
            e.undo();
            check("... and one undo takes it out", e.text().text().equals(SMALL));
        }
        LevelEditor e = small();
        e.draw(LevelEditor.Kind.LAVA, 1500, 300);
        e.dragTo(1560, 420, false);
        e.dragTo(1650, 390, false);
        e.drop();
        check("dragging draws it to size", e.text().line(e.selected()).equals("lava 1500 300 150 90"));
        e.undo();
        check("... which is one undo too", !e.changed());
        e.select(6);
        e.draw(LevelEditor.Kind.PEARL, 1500, 300);
        e.dragTo(1540, 320, false);
        e.drop();
        check("something without a size is moved instead, and goes after the selected line",
                e.selected() == 7 && e.text().line(7).equals("pearl 1540 320"));
        e.select(6);
        e.duplicate();
        check("a copy goes after its original, a little to the side",
                e.selected() == 7 && e.text().line(7).equals("block  120 520 800 100 grass      # start here"));
        check("... where it's a problem until it's moved", e.problems().size() == 1
                && e.problems().get(0).contains("(line 7)") && e.problems().get(0).contains("(line 8)"));
        e.delete();
        check("Delete takes the line out", e.problems().isEmpty() && e.selected() == -1);
    }

    private static void testEditsThatCannotBeReadAreRefused() throws IOException {
        LevelEditor e = small();
        e.select(6);
        check("a line that can't be read is refused", !e.rewrite("block 1 2 3 solid") && !e.changed());
        String why = e.takeRefusal();
        check("... saying which and why (" + why + ")", why.startsWith("Line 7: block needs") && e.takeRefusal() == null);
        e.select(3);
        e.delete();
        why = e.takeRefusal();
        check("the spawn can't be deleted (" + why + ")", !e.changed() && why.equals("missing 'spawn'"));
        e.duplicate();
        check("or doubled", !e.changed() && e.takeRefusal().contains("a second spawn"));
        e.select(1);
        e.nudge(10, 0);
        e.duplicate();
        check("a line with no place in the level can't be moved or copied", !e.changed() && e.takeRefusal() == null);
        check("but it can be rewritten", e.rewrite("name Another Yard") && e.text().line(1).equals("name Another Yard"));
    }

    private static void testUndo() throws IOException {
        LevelEditor e = small();
        e.undo();
        e.redo();
        check("nothing to undo or redo is fine", !e.changed());
        e.select(6);
        for (int i = 0; i < 5; i++) e.nudge(10, 0);
        drag(e, 300, 550, 340, 550);
        String moved = e.text().text();
        e.select(-1);
        e.undo();
        check("a drag is one step", e.text().line(6).startsWith("block  150 "));
        e.undo();
        check("a run of nudges is one step", !e.changed() && e.selected() == 6);
        e.redo();
        e.redo();
        check("redo brings them back", e.text().text().equals(moved));
        e.undo();
        e.nudge(0, 10);
        e.redo();
        check("a new change ends what could be redone", e.text().line(6).startsWith("block  150 510"));
        for (int i = 0; i < 2000; i++) {
            e.select(6);
            e.nudge(i % 2 == 0 ? 10 : -10, 0);
        }
        int steps = 0;
        for (LevelText last = null; !e.text().equals(last) && steps < 5000; steps++) {
            last = e.text();
            e.undo();
        }
        check("it goes back a long way, but not without end (" + steps + ")", steps >= 500 && steps < 600);
    }

    // --- files -----------------------------------------------------------------

    private static void testSaving() throws IOException {
        Path f = file(SMALL);
        LevelEditor e = new LevelEditor(f);
        e.select(6);
        e.nudge(10, 0);
        check("a change is not saved by itself", e.changed() && Files.readString(f).equals(SMALL));
        check("it saves", e.save() == null && !e.changed());
        check("... just that line", changed(SMALL, Files.readString(f)).equals(List.of("block  110 500 800 100 grass      # start here")));
        check("... leaving nothing else behind", f.getParent().toFile().list().length == 1);
        e.undo();
        check("undoing past a save is a change", e.changed());
        e.duplicate();
        String why = e.save();
        check("a layout with problems isn't saved (" + why + ")", why != null && why.contains("overlap") && e.changed()
                && changed(SMALL, Files.readString(f)).size() == 1);
        done(f);

        Path real = file(SMALL), link = real.resolveSibling("level2.txt");
        try {
            Files.createSymbolicLink(link, real);
        } catch (IOException | UnsupportedOperationException noLinks) {
            done(real);
            return;
        }
        LevelEditor l = new LevelEditor(link);
        l.select(6);
        l.nudge(10, 0);
        check("a linked file is saved where it really is", l.save() == null && Files.isSymbolicLink(link)
                && Files.readString(real).contains("block  110 "));
        done(real);
    }

    private static void testSavingOverSomeoneElsesChange() throws IOException {
        Path f = file(SMALL);
        LevelEditor e = new LevelEditor(f);
        e.select(6);
        e.nudge(10, 0);
        String theirs = SMALL.replace("Test Yard", "Their Yard");
        Files.writeString(f, theirs);
        String why = e.save();
        check("a file changed by something else isn't overwritten (" + why + ")", why != null && Files.readString(f).equals(theirs));
        check("unless it's saved again", e.save() == null && Files.readString(f).contains("block  110 "));
        Files.writeString(f, theirs);
        check("reading it again takes their version", e.reload() && !e.changed() && e.text().text().equals(theirs));
        e.undo();
        check("... and undo still has ours", e.changed() && e.text().text().contains("block  110 "));
        Files.writeString(f, "name Broken\n");
        check("a file that can't be read is not taken", !e.reload() && e.takeRefusal() != null
                && e.text().text().contains("block  110 "));
        done(f);
    }

    private static void testLevelsInAJarAreLeftAlone() throws IOException {
        Path dir = FeatureTest.tempDir("fseditor"), zip = dir.resolve("game.jar");
        try (var fs = java.nio.file.FileSystems.newFileSystem(java.net.URI.create("jar:" + zip.toUri()), java.util.Map.of("create", "true"))) {
            Path inside = fs.getPath("/level1.txt");
            Files.writeString(inside, SMALL);
            String why = null;
            try {
                new LevelEditor(inside);
            } catch (LevelFile.LevelException e) {
                why = e.getMessage();
            }
            check("a level inside the JAR can't be edited (" + why + ")", why != null && why.contains("beside it"));
        }
        FeatureTest.deleteAll(dir);
    }

    // --- the screen --------------------------------------------------------------

    /** A panel in debug mode on level {@code n} (0-based), nothing kept. */
    private static GamePanel panel(int n, boolean debug, FeatureTest.MemoryPrefs store) {
        GamePanel p = new GamePanel(n, debug, AudioManager.silent(System::nanoTime), Settings.at(store, Level::layout),
                GhostStore.memoryOnly(), new Gamepad(() -> null));
        p.setSize(1280, 720);
        return p;
    }

    private static void key(GamePanel p, int code, int modifiers) {
        for (KeyListener l : p.getKeyListeners()) {
            l.keyPressed(new KeyEvent(p, KeyEvent.KEY_PRESSED, 0, modifiers, code, KeyEvent.CHAR_UNDEFINED));
            l.keyReleased(new KeyEvent(p, KeyEvent.KEY_RELEASED, 0, modifiers, code, KeyEvent.CHAR_UNDEFINED));
        }
    }

    private static void type(GamePanel p, String s) {
        for (char c : s.toCharArray()) {
            for (KeyListener l : p.getKeyListeners()) l.keyTyped(new KeyEvent(p, KeyEvent.KEY_TYPED, 0, 0, KeyEvent.VK_UNDEFINED, c));
        }
    }

    private static void mouse(GamePanel p, int id, int button, Point at) {
        int mods = button == MouseEvent.BUTTON1 ? InputEvent.BUTTON1_DOWN_MASK : InputEvent.BUTTON3_DOWN_MASK;
        MouseEvent e = new MouseEvent(p, id, 0, mods, at.x, at.y, 1, false, button);
        if (id == MouseEvent.MOUSE_DRAGGED || id == MouseEvent.MOUSE_MOVED) {
            for (MouseMotionListener l : p.getMouseMotionListeners()) {
                if (id == MouseEvent.MOUSE_DRAGGED) l.mouseDragged(e); else l.mouseMoved(e);
            }
        } else {
            for (MouseListener l : p.getMouseListeners()) {
                if (id == MouseEvent.MOUSE_PRESSED) l.mousePressed(e); else l.mouseReleased(e);
            }
        }
    }

    private static void drag(GamePanel p, int button, Point from, Point to) {
        mouse(p, MouseEvent.MOUSE_PRESSED, button, from);
        mouse(p, MouseEvent.MOUSE_DRAGGED, button, to);
        mouse(p, MouseEvent.MOUSE_RELEASED, button, to);
        BufferedImage img = new BufferedImage(1280, 720, BufferedImage.TYPE_INT_RGB); // (drawing it breaks nothing)
        Graphics2D g = img.createGraphics();
        p.paint(g);
        g.dispose();
    }

    /** With the real mouse events, on level 3: its first ledge is {@code 160 380 400 48}, and the view starts at the left. */
    private static void testMouseInTheWindow() {
        GamePanel p = panel(2, true, new FeatureTest.MemoryPrefs());
        for (int i = 0; i < 30; i++) p.tick(1 / 60.0);
        key(p, KeyEvent.VK_F2, 0);
        check("F2 opens the editor", p.editor() != null && !p.editor().level().changed());
        LevelEditor e = p.editor().level();
        LevelEditor.Item ledge = e.at(p.world().player.x() + 100, p.world().player.bottom() + 10, 0);
        BufferedImage img = new BufferedImage(1280, 720, BufferedImage.TYPE_INT_RGB);
        p.paint(img.createGraphics());
        // Find it on screen by what a click selects, not by working out where it should be.
        Point on = null;
        for (int y = 60; y < 600 && on == null; y += 8) {
            for (int x = 200; x < 1200 && on == null; x += 8) {
                Point at = new Point(x, y);
                mouse(p, MouseEvent.MOUSE_PRESSED, MouseEvent.BUTTON1, at);
                mouse(p, MouseEvent.MOUSE_RELEASED, MouseEvent.BUTTON1, at);
                if (e.selected() == ledge.line()) on = at;
            }
        }
        check("a click selects the ledge under it, changing nothing", on != null && !e.changed());
        on = new Point(on.x + 60, on.y + 16); // (in from its corner)
        drag(p, MouseEvent.BUTTON1, on, new Point(on.x + 50, on.y + 30));
        LevelEditor.Item now = e.item(ledge.line());
        check("dragging it moves it as far as the mouse went (" + (now.x() - ledge.x()) + ", " + (now.y() - ledge.y()) + ")",
                now.x() - ledge.x() == 50 && now.y() - ledge.y() == 30);
        key(p, KeyEvent.VK_Z, InputEvent.CTRL_DOWN_MASK);
        check("Ctrl+Z puts it back", !e.changed());
        key(p, KeyEvent.VK_MINUS, 0);
        drag(p, MouseEvent.BUTTON3, new Point(700, 300), new Point(690, 300));
        key(p, KeyEvent.VK_ESCAPE, 0);
        int items = e.items().size();
        Point palette = new Point(60, 64 + 6 + LevelEditor.Kind.PEARL.ordinal() * 28 + 10);
        mouse(p, MouseEvent.MOUSE_PRESSED, MouseEvent.BUTTON1, palette);
        mouse(p, MouseEvent.MOUSE_RELEASED, MouseEvent.BUTTON1, palette);
        check("choosing something to add adds nothing yet", e.items().size() == items);
        drag(p, MouseEvent.BUTTON1, new Point(640, 200), new Point(640, 200));
        check("... until the level is clicked", e.items().size() == items + 1 && e.text().keyword(e.selected()).equals("pearl"));
        double x = e.text().number(e.selected(), 1);
        drag(p, MouseEvent.BUTTON1, new Point(640, 200), new Point(690, 200));
        check("zoomed out, the mouse moves things twice as far (" + (e.text().number(e.selected(), 1) - x) + ")",
                e.text().number(e.selected(), 1) - x == 100);
        key(p, KeyEvent.VK_ESCAPE, 0);
        check("Esc lets go of the selection", p.editor() != null && e.selected() == -1);
        key(p, KeyEvent.VK_ESCAPE, 0);
        check("Esc again leaves", p.editor() == null);
        check("... with the changes kept", p.unsavedLevels().equals(List.of(3)));
        key(p, KeyEvent.VK_F2, 0);
        check("F2 on the level select opens them again", p.editor() != null && p.editor().level() == e);
    }

    private static void testTypingALine() {
        GamePanel p = panel(0, true, new FeatureTest.MemoryPrefs());
        key(p, KeyEvent.VK_F2, 0);
        LevelEditor e = p.editor().level();
        key(p, KeyEvent.VK_TAB, 0);
        key(p, KeyEvent.VK_ENTER, 0);
        type(p, "\n!"); // (Enter's own character comes too)
        key(p, KeyEvent.VK_HOME, 0);
        key(p, KeyEvent.VK_DELETE, 0);
        type(p, "N");
        key(p, KeyEvent.VK_M, 0); // the mute key, but it's only a letter here
        key(p, KeyEvent.VK_ENTER, 0);
        String line = e.text().line(e.selected());
        check("the name's line can be typed over (" + line + ")", line.startsWith("Name") && line.endsWith("!") && e.changed());
        key(p, KeyEvent.VK_INSERT, 0);
        type(p, "par nonsense");
        key(p, KeyEvent.VK_ENTER, 0);
        check("a line that can't be read says why (" + p.editor().message() + ")",
                p.editor().message() != null && p.editor().message().contains("is not a number"));
        int before = e.text().size();
        for (int i = 0; i < "par nonsense".length(); i++) key(p, KeyEvent.VK_BACK_SPACE, 0);
        type(p, "# a note");
        key(p, KeyEvent.VK_ENTER, 0);
        check("... and is still there to put right", p.editor().message() == null && e.text().size() == before + 1
                && e.text().line(e.selected()).equals("# a note"));
        key(p, KeyEvent.VK_ENTER, 0);
        type(p, "xyz");
        key(p, KeyEvent.VK_ESCAPE, 0);
        check("Esc gives up typing", e.text().line(e.selected()).equals("# a note") && p.editor() != null);
    }

    /** Playing a level with unsaved changes, to the flag: no time, no pearl, no ghost, and back to the editor. */
    private static void testDraftsDoNotCount() {
        FeatureTest.MemoryPrefs store = new FeatureTest.MemoryPrefs();
        GamePanel p = panel(2, true, store);
        World real = p.world();
        key(p, KeyEvent.VK_F2, 0);
        key(p, KeyEvent.VK_F2, 0);
        check("F2 plays the level, from the start", p.editor() == null && p.world() != real && p.world().levelTime() == 0);
        key(p, KeyEvent.VK_F2, 0);
        LevelEditor e = p.editor().level();
        e.select(e.text().find("spawn"));
        e.nudge(20, 0);
        key(p, KeyEvent.VK_F2, 0);
        check("the changes are in it", p.editor() == null && p.world().player.x() == real.spawnX() + 20);
        for (int i = 0; i < 2; i++) { // (and R keeps it a draft)
            finish(p);
            check("finishing it saves nothing", p.world().isFinished() && store.entries.isEmpty());
            for (int k = 0; k < 60; k++) p.tick(1 / 60.0);
            key(p, i == 0 ? KeyEvent.VK_R : KeyEvent.VK_ENTER, 0);
        }
        check("and its button goes back to the editor", p.editor() != null && p.editor().level() == e);
        e.select(e.text().find("block"));
        e.duplicate(); // (they overlap)
        key(p, KeyEvent.VK_F2, 0);
        check("a level with problems can't be played", p.editor() != null && !e.problems().isEmpty());
        e.undo();
        e.undo();
        key(p, KeyEvent.VK_F2, 0);
        finish(p);
        check("with the changes undone, it's the real level and counts", !e.changed() && !store.entries.isEmpty());
        check("the game's own files weren't touched", Level.fingerprint(Level.build(2)) == Level.fingerprint(real));
    }

    /** Save a change to level 3, and find it on the menu and in the records from then on. */
    private static void testSavingFromTheGame() {
        FeatureTest.MemoryPrefs store = new FeatureTest.MemoryPrefs();
        GamePanel p = panel(2, true, store);
        finish(p);
        long before = Level.layout(2);
        check("level 3 has a best time", Settings.at(store, Level::layout).bestTime(2) > 0);
        key(p, KeyEvent.VK_F2, 0);
        LevelEditor e = p.editor().level();
        e.select(e.text().find("name"));
        e.rewrite("name  The New Yard");
        e.select(e.text().find("spawn"));
        e.nudge(20, 0);
        key(p, KeyEvent.VK_S, InputEvent.CTRL_DOWN_MASK);
        check("Ctrl+S saves (" + p.editor().message() + ")", !e.changed() && p.unsavedLevels().isEmpty());
        key(p, KeyEvent.VK_ESCAPE, 0); // the selection
        key(p, KeyEvent.VK_ESCAPE, 0);
        Settings now = Settings.at(store, Level::layout);
        check("the menu has its new name", p.editor() == null && Level.name(2).equals("The New Yard"));
        check("... and, as it's a new layout, no best time", Level.layout(2) != before && now.bestTime(2) < 0
                && now.finishedOnlyOnAnotherLayout(2));
        key(p, KeyEvent.VK_ENTER, 0);
        check("it plays as it was saved", !p.world().isFinished() && p.world().spawnX() == e.world().spawnX());
        finish(p);
        check("... and counts", Settings.at(store, Level::layout).bestTime(2) > 0);
    }

    private static void finish(GamePanel p) {
        Finish f = p.world().finishes().get(0);
        Player pl = p.world().player;
        pl.setX(f.centerX());
        pl.setY(f.bottom() - Level.FINISH_SINK - pl.radius() - 2);
        pl.setVel(0, 0);
        for (int i = 0; i < 60 && !p.world().isFinished(); i++) p.tick(1 / 60.0);
    }

    private static void testEditorNeedsDebugMode() {
        GamePanel p = panel(0, false, new FeatureTest.MemoryPrefs());
        key(p, KeyEvent.VK_F2, 0);
        check("without --debug, F2 does nothing", p.editor() == null);
    }

    private static void check(String name, boolean condition) {
        if (condition) {
            passed++;
            System.out.println("  PASS  " + name);
        } else {
            failed++;
            System.out.println("  FAIL  " + name);
        }
    }
}
