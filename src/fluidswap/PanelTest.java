package fluidswap;

import java.awt.Cursor;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.event.KeyEvent;
import java.awt.event.KeyListener;
import java.awt.event.MouseEvent;
import java.awt.event.MouseListener;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.Arrays;

/**
 * Headless tests of the whole game panel, driven as a player would: keys in,
 * steps, and what it saves and shows. Its saved data goes to a store in
 * memory and a temporary folder, never the player's own. Run with:
 *   java -cp out fluidswap.PanelTest
 * Exits non-zero if any check fails.
 */
public final class PanelTest {

    private static int passed = 0;
    private static int failed = 0;
    private static final double DT = 1 / 60.0;

    public static void main(String[] args) {
        System.setProperty("java.awt.headless", "true");
        testRestartAfterSmashingKeepsTheGhost();
        testRebuiltLevelStartsAfresh();
        testUrchinDeathNeedsNoButton();
        testRestartFromTheVictoryScreen();
        testLookingAwayPauses();
        testOnlyTheClockAndTipsShowInPlay();
        testGearOpensTheSettings();
        testRebindingWithThePadAlone();
        testSlowedRunsAreNotTimed();
        testSlowedGameIsTheSameGame();
        testCommonScreensShowTheDesignView();
        testEveryWindowShowsAboutTheSame();
        testInterfaceAlwaysFits();
        testViewStaysInsideTheLevels();
        testLargerScreensShowTheSamePicture();
        testArtPixelsAreAllTheSameSize();
        testBarsCoverTheRest();
        testMouseFollowsTheZoom();
        testScaledDesktops();
        testResizingWhilePausedStaysInTheLevel();

        System.out.println();
        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    // --- driving the panel -----------------------------------------------------

    private static final Gamepad NO_PAD = new Gamepad(() -> null);

    private static GamePanel panel(int level, FeatureTest.MemoryPrefs store, Path ghosts) {
        return panel(level, store, ghosts, NO_PAD);
    }

    /** A panel on level {@code level} (0-based; negative for the menu), with sounds that go nowhere. */
    private static GamePanel panel(int level, FeatureTest.MemoryPrefs store, Path ghosts, Gamepad pad) {
        GamePanel p = new GamePanel(level, false, AudioManager.silent(System::nanoTime),
                Settings.at(store, Level::layout), GhostStore.at(ghosts), pad);
        p.setSize(GamePanel.VIEW_WIDTH, GamePanel.VIEW_HEIGHT);
        return p;
    }

    private static void press(GamePanel p, int key) {
        for (KeyListener l : p.getKeyListeners()) {
            l.keyPressed(new KeyEvent(p, KeyEvent.KEY_PRESSED, 0, 0, key, KeyEvent.CHAR_UNDEFINED));
            l.keyReleased(new KeyEvent(p, KeyEvent.KEY_RELEASED, 0, 0, key, KeyEvent.CHAR_UNDEFINED));
        }
    }

    private static void run(GamePanel p, double seconds) {
        for (int i = 0; i < seconds * 60; i++) p.tick(DT);
    }

    /** Put the player on the flag's ledge, and let it land there: the quickest finish there is. */
    private static void finish(GamePanel p) {
        Finish f = p.world().finishes().get(0);
        Player pl = p.world().player;
        pl.setX(f.centerX());
        pl.setY(f.bottom() - Level.FINISH_SINK - pl.radius() - 2);
        pl.setVel(0, 0);
        for (int i = 0; i < 60 && !p.world().isFinished(); i++) p.tick(DT);
    }

    // --- records ----------------------------------------------------------------

    /**
     * The bug as a player met it: on level 3, smash the tower, choose Restart
     * level, finish slower than your best, and quit. The ghost was gone in
     * that run, replaced by the slower one, and gone again next time.
     */
    private static void testRestartAfterSmashingKeepsTheGhost() {
        FeatureTest.MemoryPrefs store = new FeatureTest.MemoryPrefs();
        Path dir = FeatureTest.tempDir("fspanel");
        long layout = Level.fingerprint(Level.build(2));
        GamePanel first = panel(2, store, dir);
        finish(first);
        Ghost best = GhostStore.at(dir).best(2, layout);
        check("finishing level 3 saves a ghost", first.world().isFinished() && best != null);

        GamePanel p = panel(2, store, dir);
        Player pl = p.world().player;
        pl.setX(1130); // over the tower's cracked floors
        pl.setY(420);
        press(p, KeyEvent.VK_T);
        run(p, 1);
        check("a slam smashes the tower's floors", p.world().blocks().size() < p.world().layoutBlocks().size());
        press(p, KeyEvent.VK_ESCAPE);
        press(p, KeyEvent.VK_R); // Restart level
        run(p, 0.1);
        check("Restart level starts the run over", p.world().levelTime() < 0.2
                && p.world().blocks().size() == p.world().layoutBlocks().size());
        check("the ghost is still there to race", p.ghost() != null && p.ghost().time() == best.time());
        run(p, 3);
        finish(p);
        check("the run after the restart is slower", p.world().isFinished() && p.world().levelTime() > best.time());
        Ghost after = GhostStore.at(dir).best(2, layout);
        check("... and doesn't replace the ghost, now or next session", after != null && after.time() == best.time());
        FeatureTest.deleteAll(dir);
    }

    /** An old save's best on a level rebuilt since: the first finish now is a new best, whatever its time. */
    private static void testRebuiltLevelStartsAfresh() {
        FeatureTest.MemoryPrefs store = new FeatureTest.MemoryPrefs();
        store.putLong("best.lvl1", 1); // unbeatable, on some earlier layout
        store.putBoolean("pearl.lvl1", true);
        Path dir = FeatureTest.tempDir("fspanel");
        GamePanel p = panel(0, store, dir);
        Settings before = Settings.at(store, Level::layout);
        check("level 1's records from before it was rebuilt don't count", before.bestTime(0) < 0 && !before.pearlFound(0));
        finish(p);
        Settings after = Settings.at(store, Level::layout);
        check("finishing it sets a best (" + after.bestTime(0) + "s)",
                after.bestTime(0) > 0 && Math.abs(after.bestTime(0) - p.world().levelTime()) < 0.001);
        check("the old save's entries are untouched", store.getLong("best.lvl1", 0) == 1
                && store.getBoolean("pearl.lvl1", false));
        FeatureTest.deleteAll(dir);
    }

    // --- screens ----------------------------------------------------------------

    /** Level 1's urchins send you back to the spawn by themselves, like the pit does. */
    private static void testUrchinDeathNeedsNoButton() {
        Path dir = FeatureTest.tempDir("fspanel");
        GamePanel p = panel(0, new FeatureTest.MemoryPrefs(), dir);
        World w = p.world();
        run(p, 0.5);
        Urchin u = w.urchins().get(0);
        w.player.setX(u.x);
        w.player.setY(u.y);
        p.tick(DT);
        check("touching an urchin on level 1 kills", w.isDead() && w.deathCause() == World.DeathCause.URCHIN);
        BufferedImage img = paint(p, 1280, 720);
        press(p, KeyEvent.VK_ENTER);
        press(p, KeyEvent.VK_R);
        check("there is no button to wait for", w.isDead() && !Hud.buttonReady(w) && img != null);
        run(p, 1.3);
        check("a second later play goes on, from the spawn", p.world() == w && !w.isDead()
                && w.deaths() == 1 && Math.abs(w.player.x() - w.spawnX()) < 1);
        FeatureTest.deleteAll(dir);
    }

    private static void testRestartFromTheVictoryScreen() {
        Path dir = FeatureTest.tempDir("fspanel");
        GamePanel p = panel(0, new FeatureTest.MemoryPrefs(), dir);
        World w = p.world();
        finish(p);
        press(p, KeyEvent.VK_R);
        check("R does nothing in the first moment after a win", w.isFinished());
        run(p, 1);
        press(p, KeyEvent.VK_R);
        check("then R runs the same level again", p.world() == w && !w.isFinished() && w.levelTime() == 0);
        check("racing the run just made", p.ghost() != null);
        finish(p);
        run(p, 1);
        press(p, KeyEvent.VK_ENTER);
        check("Enter goes on to the next", p.world() != w
                && Level.fingerprint(p.world()) == Level.layout(1));
        FeatureTest.deleteAll(dir);
    }

    /** Clicking away from the window pauses a level being played, and nothing else. */
    private static void testLookingAwayPauses() {
        Path dir = FeatureTest.tempDir("fspanel");
        GamePanel p = panel(0, new FeatureTest.MemoryPrefs(), dir);
        run(p, 0.2);
        Runnable away = () -> {
            for (var l : p.getFocusListeners()) l.focusLost(new java.awt.event.FocusEvent(p, java.awt.event.FocusEvent.FOCUS_LOST));
        };
        away.run();
        double t = p.world().levelTime();
        run(p, 0.2);
        check("losing the focus pauses the level", p.world().levelTime() == t);
        press(p, KeyEvent.VK_ESCAPE);
        finish(p);
        double done = p.world().finishElapsed();
        away.run();
        run(p, 0.2);
        check("... but not the victory screen", p.world().finishElapsed() > done);
        FeatureTest.deleteAll(dir);
    }

    /** In play there is the clock, top left, and a tip where the level has one: nothing else over the scene. */
    private static void testOnlyTheClockAndTipsShowInPlay() {
        Path dir = FeatureTest.tempDir("fspanel");
        FeatureTest.MemoryPrefs store = new FeatureTest.MemoryPrefs();
        GamePanel p = panel(0, store, dir);
        run(p, 1);
        check("level 1 opens with its first tip", p.hud().tip() == p.world().hints().get(0));
        BufferedImage scene = new BufferedImage(1280, 720, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = scene.createGraphics();
        new Renderer().paintWorld(g, View.fit(1280, 720), p.world(), p.camera(), new Particles(new java.util.Random(0)),
                false, null, 60); // (a frame for each step so far)
        g.dispose();
        Rectangle with = changed(scene, paint(p, 1280, 720));
        Settings.at(store, Level::layout).setTipsShown(false);
        GamePanel q = panel(0, store, dir);
        run(q, 1);
        Rectangle without = changed(scene, paint(q, 1280, 720));
        check("with Tips off, only the clock is drawn over the level, top left (" + without + ")",
                without.x >= 16 && without.y >= 16 && without.width <= 180 && without.height <= 48 && !without.isEmpty());
        check("with them on, the tip is as well, at the bottom", with.y + with.height > 640 && with.contains(without));
        FeatureTest.deleteAll(dir);
    }

    /** The smallest box round everywhere two pictures differ. */
    private static Rectangle changed(BufferedImage a, BufferedImage b) {
        Rectangle r = new Rectangle(-1, -1);
        for (int y = 0; y < a.getHeight(); y++) {
            for (int x = 0; x < a.getWidth(); x++) {
                if (a.getRGB(x, y) != b.getRGB(x, y)) r.add(new Rectangle(x, y, 1, 1));
            }
        }
        return r;
    }

    private static void testGearOpensTheSettings() {
        Path dir = FeatureTest.tempDir("fspanel");
        for (int[] size : new int[][] {{1280, 720}, {1920, 1080}}) {
            GamePanel p = panel(-1, new FeatureTest.MemoryPrefs(), dir);
            paint(p, size[0], size[1]);
            double k = View.fit(size[0], size[1]).uiScale();
            int x = (int) (size[0] - 50 * k), y = (int) (50 * k);
            for (MouseListener l : p.getMouseListeners()) {
                l.mousePressed(new MouseEvent(p, MouseEvent.MOUSE_PRESSED, 0, MouseEvent.BUTTON1_DOWN_MASK, x, y, 1, false,
                        MouseEvent.BUTTON1));
            }
            check("the gear in the top right corner opens the settings at " + size[0] + "x" + size[1],
                    p.settingsTab(SettingsScreen.SOUND));
        }
        FeatureTest.deleteAll(dir);
    }

    /** From the pause menu, with nothing but the pad: put the dash on LB, and dash with it. */
    private static void testRebindingWithThePadAlone() {
        Path dir = FeatureTest.tempDir("fspanel");
        FeatureTest.MemoryPrefs store = new FeatureTest.MemoryPrefs();
        int[] held = {0};
        Gamepad pad = new Gamepad(() -> new Gamepad.Device() {
            @Override public PadState read() { return new PadState(true, held[0], 0, 0); }
            @Override public String name() { return "Test pad"; }
            @Override public void close() { }
        });
        GamePanel p = panel(2, store, dir, pad);
        java.util.function.IntConsumer tap = b -> {
            held[0] = b;
            p.tick(DT);
            held[0] = 0;
            p.tick(DT);
        };
        run(p, 1);
        tap.accept(PadState.START);
        tap.accept(PadState.DPAD_DOWN);
        tap.accept(PadState.DPAD_DOWN);
        tap.accept(PadState.A);          // Settings
        tap.accept(PadState.LB);         // from Sound, the tab before it: Controls
        for (int i = 0; i < 4; i++) tap.accept(PadState.DPAD_DOWN); // the Dash row
        for (int i = 0; i < 4; i++) tap.accept(PadState.DPAD_RIGHT); // its second button, RB
        tap.accept(PadState.A);
        paint(p, 1280, 720);
        tap.accept(PadState.LB);
        Padmap saved = new Padmap();
        Settings.at(store, Level::layout).loadInto(saved);
        check("LB is the dash now, and saved; RB went where LB was", saved.actionFor(PadState.LB) == Keymap.Action.DASH
                && saved.actionFor(PadState.RB) == Keymap.Action.FORM);
        tap.accept(PadState.B);          // back to the pause menu
        tap.accept(PadState.B);          // and resume
        double t = p.world().levelTime();
        run(p, 0.1);
        check("B goes back to the game", p.world().levelTime() > t);
        tap.accept(PadState.LB);
        check("... where LB dashes", p.world().player.dashing() && p.world().player.form() == Player.Form.WATER);
        FeatureTest.deleteAll(dir);
    }

    /** Below full speed a run gets you the level and the pearl, but no best time, medal or ghost. */
    private static void testSlowedRunsAreNotTimed() {
        Path dir = FeatureTest.tempDir("fspanel");
        FeatureTest.MemoryPrefs store = new FeatureTest.MemoryPrefs();
        Settings.at(store, Level::layout).setGameSpeed(50);
        GamePanel p = panel(2, store, dir);
        run(p, 1);
        check("at 50%, a second plays half a second (" + p.world().levelTime() + ")",
                Math.abs(p.world().levelTime() - 0.5) < 0.02);
        for (int i = 0; i < 3; i++) finish(p); // (it only waits long enough for full speed)
        long layout = Level.layout(2);
        Settings after = Settings.at(store, Level::layout);
        check("a slowed finish saves no time or ghost", p.world().isFinished() && after.bestTime(2) < 0
                && GhostStore.at(dir).best(2, layout) == null);
        check("... but the level counts as finished", after.finished(2) && !after.finished(3));
        paint(p, 1280, 720);
        double t = p.world().finishElapsed();
        run(p, 0.5);
        check("the victory screen isn't slowed", p.world().finishElapsed() - t > 0.45);
        run(p, 1);

        press(p, KeyEvent.VK_R);
        run(p, 0.2);
        Settings now = Settings.at(store, Level::layout);
        check("the setting stays", now.gameSpeed() == 50);
        FeatureTest.deleteAll(dir);

        // Slow for a moment only, through the settings screen, then back to full speed.
        FeatureTest.MemoryPrefs other = new FeatureTest.MemoryPrefs();
        GamePanel q = panel(2, other, dir);
        run(q, 0.2);
        slower(q, 1);
        run(q, 0.2);
        slower(q, -1);
        run(q, 0.2);
        paint(q, 1280, 720); // (the HUD says it was)
        finish(q);
        check("a run slowed for a moment isn't timed either", q.world().isFinished()
                && Settings.at(other, Level::layout).gameSpeed() == 100
                && Settings.at(other, Level::layout).bestTime(2) < 0);
        run(q, 1);
        press(q, KeyEvent.VK_R);
        slower(q, 1);
        slower(q, -1);
        finish(q);
        check("the next is (changing the speed and back while paused slows nothing)",
                q.world().isFinished() && Settings.at(other, Level::layout).bestTime(2) > 0
                && GhostStore.at(dir).best(2, layout) != null);
        FeatureTest.deleteAll(dir);
    }

    /** From the level, turn the game speed down {@code steps} (or up, if negative) on the settings screen, and resume. */
    private static void slower(GamePanel p, int steps) {
        press(p, KeyEvent.VK_ESCAPE);
        press(p, KeyEvent.VK_DOWN);
        press(p, KeyEvent.VK_DOWN);
        press(p, KeyEvent.VK_ENTER);      // Settings, on the tab it was last on
        while (!p.settingsTab(SettingsScreen.GAME)) press(p, KeyEvent.VK_TAB);
        press(p, KeyEvent.VK_DOWN);       // Game speed
        for (int i = 0; i < Math.abs(steps); i++) press(p, steps > 0 ? KeyEvent.VK_LEFT : KeyEvent.VK_RIGHT);
        press(p, KeyEvent.VK_ESCAPE);
        press(p, KeyEvent.VK_ESCAPE);
    }

    /** Slowed down, the level takes exactly the same steps: the same keys lead to the same place. */
    private static void testSlowedGameIsTheSameGame() {
        double[][] end = new double[2][];
        for (int i = 0; i < 2; i++) {
            Path dir = FeatureTest.tempDir("fspanel");
            FeatureTest.MemoryPrefs store = new FeatureTest.MemoryPrefs();
            int speed = i == 0 ? 100 : 70;
            Settings.at(store, Level::layout).setGameSpeed(speed);
            GamePanel p = panel(2, store, dir);
            boolean jumped = false;
            hold(p, KeyEvent.VK_D, true);
            while (p.world().levelTime() < 1.5 - 1e-6) {
                if (!jumped && p.world().levelTime() > 0.5 - 1e-6) {
                    hold(p, KeyEvent.VK_SPACE, true);
                    jumped = true;
                }
                p.tick(DT);
            }
            Player pl = p.world().player;
            end[i] = new double[] {pl.x(), pl.y(), pl.vx(), pl.vy()};
            FeatureTest.deleteAll(dir);
        }
        check("the same run at 100% and 70% ends in the same place (" + java.util.Arrays.toString(end[0]) + ")",
                java.util.Arrays.equals(end[0], end[1]) && end[0][0] > 200);
    }

    private static void hold(GamePanel p, int key, boolean down) {
        for (KeyListener l : p.getKeyListeners()) {
            KeyEvent e = new KeyEvent(p, down ? KeyEvent.KEY_PRESSED : KeyEvent.KEY_RELEASED, 0, 0, key,
                    KeyEvent.CHAR_UNDEFINED);
            if (down) l.keyPressed(e); else l.keyReleased(e);
        }
    }

    // --- the view ----------------------------------------------------------------

    private static final int[][] EXACT = {{1280, 720, 4}, {1600, 900, 5}, {1920, 1080, 6}, {2560, 1440, 8},
        {3200, 1800, 10}, {3840, 2160, 12}, {640, 360, 2}};

    private static void testCommonScreensShowTheDesignView() {
        for (int[] s : EXACT) {
            View v = View.fit(s[0], s[1]);
            check(s[0] + "x" + s[1] + " shows exactly 1280x720 of the level, at x" + v.zoom(), v.zoom() == s[2]
                    && v.worldW() == 1280 && v.worldH() == 720 && v.x() == 0 && v.y() == 0
                    && v.width() == s[0] && v.height() == s[1]);
        }
        View wide = View.fit(3440, 1440), tall = View.fit(1920, 1200), old = View.fit(1600, 1200);
        check("21:9, 16:10 and 4:3 screens are filled, with no bars",
                wide.width() == 3440 && wide.height() == 1440 && tall.width() == 1920 && tall.height() == 1200
                && old.width() == 1600 && old.height() == 1200);
        View title = View.fit(1366, 705); // 1366x768, less a title bar and a taskbar
        check("losing a few rows to a title bar doesn't cost a zoom step", title.zoom() == 4 && title.worldH() == 705);
    }

    /** No window, whatever its size or shape, shows much less or more of a level than it was designed for. */
    private static void testEveryWindowShowsAboutTheSame() {
        double leastW = 9, leastH = 9;
        int mostW = 0, mostH = 0;
        boolean inside = true;
        for (int w = 304; w <= 5200; w += 7) {
            for (int h = 171; h <= 2900; h += 5) {
                View v = View.fit(w, h);
                leastW = Math.min(leastW, v.worldW() / 1280.0);
                leastH = Math.min(leastH, v.worldH() / 720.0);
                mostW = Math.max(mostW, v.worldW());
                mostH = Math.max(mostH, v.worldH());
                inside &= v.x() >= 0 && v.y() >= 0 && v.x() + v.width() <= w && v.y() + v.height() <= h
                        && Math.abs(w - v.width() - 2 * v.x()) <= 1 && Math.abs(h - v.height() - 2 * v.y()) <= 1;
            }
        }
        check("the view is always inside the window, and centred", inside);
        check(String.format("never less than %.0f%% of the design view (%.3f, %.3f)", View.LEAST * 100, leastW, leastH),
                leastW >= View.LEAST - 0.001 && leastH >= View.LEAST - 0.001);
        check("never more than " + View.MOST_W * PixelArt.PX + "x" + View.MOST_H * PixelArt.PX + " of the level ("
                + mostW + "x" + mostH + ")", mostW <= View.MOST_W * PixelArt.PX && mostH <= View.MOST_H * PixelArt.PX);
        View tiny = View.fit(1, 1);
        check("a window of one pixel is no trouble", tiny.zoom() == 1 && tiny.uiW() > 0 && tiny.uiH() > 0);
    }

    /** The menus are laid out for 1040x680 at least; larger text never leaves them less. */
    private static void testInterfaceAlwaysFits() {
        int w0 = Integer.MAX_VALUE, h0 = Integer.MAX_VALUE;
        boolean crisp = true;
        for (int w = 304; w <= 5200; w += 7) {
            for (int h = 171; h <= 2900; h += 5) {
                View v = View.fit(w, h);
                w0 = Math.min(w0, v.uiW());
                h0 = Math.min(h0, v.uiH());
                if (v.uiScale() >= 1) crisp &= v.uiScale() * 2 == Math.rint(v.uiScale() * 2);
            }
        }
        check("the interface always has the room it is laid out for (" + w0 + "x" + h0 + ")", w0 >= 1040 && h0 >= 680);
        check("it grows by whole and half steps, so its lettering stays crisp", crisp);
        check("its text is 1.5x, 2x and 3x as large at 1080p, 1440p and 4K", View.fit(1920, 1080).uiScale() == 1.5
                && View.fit(2560, 1440).uiScale() == 2 && View.fit(3840, 2160).uiScale() == 3);
    }

    /** At its largest the view is still smaller than every level, so the camera never shows past a level's edges. */
    private static void testViewStaysInsideTheLevels() {
        for (int n = 0; n < Level.COUNT; n++) {
            World w = Level.build(n);
            check("level " + (n + 1) + " is larger than the most any window shows",
                    w.width() >= View.MOST_W * PixelArt.PX && w.height() >= View.MOST_H * PixelArt.PX);
        }
    }

    private static BufferedImage paint(GamePanel p, int w, int h) {
        p.setSize(w, h);
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        p.paint(g);
        g.dispose();
        return img;
    }

    private static int[] pixels(BufferedImage img) {
        return img.getRGB(0, 0, img.getWidth(), img.getHeight(), null, 0, img.getWidth());
    }

    /** {@code img} with each pixel made {@code k} x {@code k}. */
    private static BufferedImage enlarged(BufferedImage img, int k) {
        BufferedImage out = new BufferedImage(img.getWidth() * k, img.getHeight() * k, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < out.getHeight(); y++) {
            for (int x = 0; x < out.getWidth(); x++) out.setRGB(x, y, img.getRGB(x / k, y / k));
        }
        return out;
    }

    /** 1440p and 4K show the 720p picture, HUD, menus and all, with every pixel doubled or tripled. */
    private static void testLargerScreensShowTheSamePicture() {
        Path dir = FeatureTest.tempDir("fspanel");
        for (int level : new int[] {-1, 0, 4, 5}) {
            for (boolean paused : new boolean[] {false, true}) {
                if (level < 0 && paused) continue;
                GamePanel p = panel(level, new FeatureTest.MemoryPrefs(), dir);
                run(p, 1);
                if (paused) press(p, KeyEvent.VK_ESCAPE);
                BufferedImage base = paint(p, 1280, 720);
                boolean same = Arrays.equals(pixels(enlarged(base, 2)), pixels(paint(p, 2560, 1440)))
                        && Arrays.equals(pixels(enlarged(base, 3)), pixels(paint(p, 3840, 2160)));
                check((level < 0 ? "the menu" : "level " + (level + 1) + (paused ? ", paused," : ""))
                        + " is the same picture at 720p, 1440p and 4K", same);
            }
        }
        FeatureTest.deleteAll(dir);
    }

    /** Whatever the window's size, the scene is made of squares of exactly the zoom's size. */
    private static void testArtPixelsAreAllTheSameSize() {
        World w = Level.build(4);
        Camera cam = new Camera(new java.util.Random(1));
        Particles fx = new Particles(new java.util.Random(1));
        for (int[] size : new int[][] {{1000, 700}, {1366, 768}, {1600, 900}, {1921, 1081}, {2256, 1504}}) {
            View v = View.fit(size[0], size[1]);
            BufferedImage img = new BufferedImage(v.width(), v.height(), BufferedImage.TYPE_INT_RGB);
            Graphics2D g = img.createGraphics();
            g.setColor(java.awt.Color.MAGENTA); // anything left undrawn would show
            g.fillRect(0, 0, v.width(), v.height());
            cam.reset();
            cam.follow(w, v.worldW(), v.worldH(), DT);
            new Renderer().paintWorld(g, v, w, cam, fx, false, null, 0);
            g.dispose();
            boolean even = true, covered = true;
            for (int y = 0; y < v.height(); y++) {
                for (int x = 0; x < v.width(); x++) {
                    int c = img.getRGB(x, y);
                    even &= c == img.getRGB(x - x % v.zoom(), y - y % v.zoom());
                    covered &= c != 0xffff00ff;
                }
            }
            check(size[0] + "x" + size[1] + ": every art pixel is " + v.zoom() + "x" + v.zoom()
                    + ", right up to the edges", even && covered);
        }
    }

    private static void testBarsCoverTheRest() {
        Path dir = FeatureTest.tempDir("fspanel");
        GamePanel p = panel(0, new FeatureTest.MemoryPrefs(), dir);
        run(p, 1);
        BufferedImage img = paint(p, 5120, 1440);
        View v = View.fit(5120, 1440);
        int bar = PixelArt.VOID.getRGB();
        boolean dark = true;
        for (int y = 0; y < 1440; y += 3) {
            for (int x = 0; x < v.x(); x += 3) dark &= img.getRGB(x, y) == bar && img.getRGB(5119 - x, y) == bar;
        }
        check("a 32:9 screen has bars of the void either side", v.x() > 0 && dark);
        check("... right up to the view", img.getRGB(v.x(), 100) != bar && img.getRGB(v.x() + v.width() - 1, 100) != bar);
        FeatureTest.deleteAll(dir);
    }

    /** The pointer finds the same buttons in the same places of the picture at any size. */
    private static void testMouseFollowsTheZoom() {
        Path dir = FeatureTest.tempDir("fspanel");
        GamePanel p = panel(-1, new FeatureTest.MemoryPrefs(), dir);
        boolean[][] at720 = clickable(p, 1280, 720, 0, 0, 1);
        int found = 0;
        for (boolean[] row : at720) for (boolean b : row) if (b) found++;
        check("the menu has buttons under the pointer (" + found + " points)", found > 100);
        check("they are in the same places at 1080p", Arrays.deepEquals(at720, clickable(p, 1920, 1080, 0, 0, 1.5)));
        check("... at 4K", Arrays.deepEquals(at720, clickable(p, 3840, 2160, 0, 0, 3)));
        View v = View.fit(5120, 1440);
        int extra = (v.uiW() - 1280) / 2; // the wider view has this much more either side of the menu
        boolean[][] middle = clickable(p, 5120, 1440, v.x() + 2 * extra, 0, 2), right = pointed(p, v.x() + 4 * extra, 0, 2);
        int above = 10; // the gear is in the corner, wherever that is; the rest, below it, is in the middle
        check("... and beside the bars of a 32:9 screen",
                Arrays.deepEquals(Arrays.copyOfRange(at720, above, 72), Arrays.copyOfRange(middle, above, 72))
                && Arrays.deepEquals(Arrays.copyOf(at720, above), Arrays.copyOf(right, above)));
        FeatureTest.deleteAll(dir);
    }

    /** Where in a 1280x720 layout, drawn from ({@code x0}, {@code y0}) at {@code scale}, the hand cursor shows. */
    private static boolean[][] clickable(GamePanel p, int w, int h, int x0, int y0, double scale) {
        paint(p, w, h); // the menu lays out its buttons as it draws
        return pointed(p, x0, y0, scale);
    }

    private static boolean[][] pointed(GamePanel p, double x0, double y0, double scale) {
        boolean[][] hand = new boolean[72][128];
        for (int j = 0; j < 72; j++) {
            for (int i = 0; i < 128; i++) {
                int x = (int) (x0 + (i * 10 + 5) * scale), y = (int) (y0 + (j * 10 + 5) * scale);
                MouseEvent e = new MouseEvent(p, MouseEvent.MOUSE_MOVED, 0, 0, x, y, 0, false);
                p.getMouseMotionListeners()[0].mouseMoved(e);
                hand[j][i] = p.getCursor().getType() == Cursor.HAND_CURSOR;
            }
        }
        return hand;
    }

    /**
     * On a desktop scaled up (Windows often is, by 125% or 150%) the picture is
     * the one an unscaled screen of as many pixels shows, not that one blurred,
     * and the pointer still finds the buttons.
     */
    private static void testScaledDesktops() {
        Path dir = FeatureTest.tempDir("fspanel");
        for (double scale : new double[] {1.25, 1.5, 2}) {
            for (int level : new int[] {-1, 4}) {
                GamePanel[] p = new GamePanel[2];
                BufferedImage[] img = new BufferedImage[2];
                for (int i = 0; i < 2; i++) {
                    double s = i == 0 ? 1 : scale;
                    p[i] = new GamePanel(level, false, AudioManager.silent(System::nanoTime),
                            Settings.at(new FeatureTest.MemoryPrefs(), Level::layout), GhostStore.at(dir), NO_PAD) {
                        @Override double screenScale() { return s; }
                    };
                    p[i].setSize((int) (1920 / s), (int) (1080 / s));
                    img[i] = new BufferedImage(1930, 1130, BufferedImage.TYPE_INT_RGB);
                    Graphics2D g = img[i].createGraphics();
                    g.scale(s, s);
                    if (i == 0) g.translate(10, 39); else g.translate(8 * 1.25 / s, 31 * 1.25 / s); // a title bar: 38.75 px
                    p[i].paint(g);
                    g.dispose();
                }
                String what = (level < 0 ? "the menu" : "a level") + " at " + (int) (scale * 100) + "% ";
                check(what + "is as sharp as unscaled", Arrays.equals(pixels(img[0]), pixels(img[1])));
                if (level < 0) {
                    check(what + "has its buttons where they are drawn", Arrays.deepEquals(
                            pointed(p[0], 0, 0, 1.5), pointed(p[1], 0, 0, 1.5 / scale)));
                }
            }
        }
        FeatureTest.deleteAll(dir);
    }

    /** Making the window larger while paused at a level's far corner doesn't show what is past it. */
    private static void testResizingWhilePausedStaysInTheLevel() {
        Path dir = FeatureTest.tempDir("fspanel");
        GamePanel p = panel(4, new FeatureTest.MemoryPrefs(), dir);
        World w = p.world();
        w.player.setX(w.width() - 100);
        w.player.setY(w.height() - 200);
        p.tick(DT);
        press(p, KeyEvent.VK_ESCAPE);
        for (int[] size : new int[][] {{1440, 900}, {3440, 1440}, {1280, 720}}) {
            p.setSize(size[0], size[1]);
            p.tick(DT);
            View v = View.fit(size[0], size[1]);
            int right = p.camera().gridX() * PixelArt.PX + v.worldW(), bottom = p.camera().gridY() * PixelArt.PX + v.worldH();
            check("paused, then resized to " + size[0] + "x" + size[1] + ": the view ends where the level does ("
                    + right + ", " + bottom + ")", Math.abs(right - w.width()) <= PixelArt.PX
                    && Math.abs(bottom - w.height()) <= PixelArt.PX);
        }
        FeatureTest.deleteAll(dir);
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
