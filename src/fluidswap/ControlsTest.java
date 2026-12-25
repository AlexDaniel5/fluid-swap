package fluidswap;

import fluidswap.Keymap.Action;
import java.awt.event.KeyEvent;

/**
 * Headless tests for key rebinding: the default keys, the binding rules
 * (swaps, reserved keys, no action left without a key), saving and loading,
 * held keys across two bindings, the Controls screen's flow, and a rebound
 * key really jumping in a level; and the gamepad: reading Linux joystick
 * events and XInput states, what its buttons do in play and in the menus,
 * plugging in and pulling out, and the native call XInput is read with. Run with:
 *   java -cp out fluidswap.ControlsTest
 */
public final class ControlsTest {

    private static int passed = 0;
    private static int failed = 0;

    public static void main(String[] args) {
        testDefaultsMatchTheOriginalKeys();
        testHudNamesForDefaults();
        testBindReplacesAndSwaps();
        testBindRefusals();
        testClear();
        testSaveAndLoad();
        testHeldAcrossTwoKeys();
        testOnePressPerPress();
        testOneJumpPerPress();
        testHeldJumpStillSwimsAndClimbs();
        testControlsTabFlow();
        testSettingsNavigation();
        testSettingsMouse();
        testReboundJumpWorksInALevel();
        testLinuxJoystickEvents();
        testXInputState();
        testPadInPlay();
        testPadInMenus();
        testPadStickHysteresis();
        testGamepadHotPlug();
        testPadCheck();
        testPadBindingRules();
        testPadBindingsSaved();
        testPadSlotsOnTheControlsTab();
        testReboundPadInPlay();
        testNativeCall();
        testLevelSelectArrows();

        System.out.printf("%n%d passed, %d failed%n", passed, failed);
        if (failed > 0) {
            System.exit(1);
        }
    }

    private static void testDefaultsMatchTheOriginalKeys() {
        Keymap k = new Keymap();
        check("defaults: A and ← move left",
                k.actionFor(KeyEvent.VK_A) == Action.LEFT && k.actionFor(KeyEvent.VK_LEFT) == Action.LEFT);
        check("defaults: D and → move right",
                k.actionFor(KeyEvent.VK_D) == Action.RIGHT && k.actionFor(KeyEvent.VK_RIGHT) == Action.RIGHT);
        check("defaults: Space, W and ↑ jump", k.actionFor(KeyEvent.VK_SPACE) == Action.JUMP
                && k.actionFor(KeyEvent.VK_W) == Action.JUMP && k.actionFor(KeyEvent.VK_UP) == Action.JUMP);
        check("defaults: S and ↓ climb down",
                k.actionFor(KeyEvent.VK_S) == Action.DOWN && k.actionFor(KeyEvent.VK_DOWN) == Action.DOWN);
        check("defaults: F dash, T slam, E form", k.actionFor(KeyEvent.VK_F) == Action.DASH
                && k.actionFor(KeyEvent.VK_T) == Action.SLAM && k.actionFor(KeyEvent.VK_E) == Action.FORM);
        check("defaults: other keys do nothing", k.actionFor(KeyEvent.VK_Q) == null);
        check("defaults: isDefault", k.isDefault());
    }

    private static void testHudNamesForDefaults() {
        Keymap k = new Keymap();
        check("the HUD names each action's first key", k.firstName(Action.LEFT).equals("A")
                && k.firstName(Action.RIGHT).equals("D") && k.firstName(Action.JUMP).equals("Space"));
        k.clear(Action.LEFT, 0);
        check("... or the next one if the first slot is empty", k.firstName(Action.LEFT).equals("←"));
        check("jump's keys are listed as 'Space/W/↑'", k.names(Action.JUMP, "/").equals("Space/W/↑"));
        check("climb down's keys are listed as 'S/↓'", k.names(Action.DOWN, "/").equals("S/↓"));
    }

    private static void testBindReplacesAndSwaps() {
        Keymap k = new Keymap();
        check("bind Shift to dash", k.bind(Action.DASH, 0, KeyEvent.VK_SHIFT) == null);
        check("Shift dashes", k.actionFor(KeyEvent.VK_SHIFT) == Action.DASH);
        check("F (replaced) does nothing", k.actionFor(KeyEvent.VK_F) == null);
        check("no longer default", !k.isDefault());

        // E is form's only key: dash's slot takes E, and form gets Shift back.
        check("bind E to dash (a swap)", k.bind(Action.DASH, 0, KeyEvent.VK_E) == null);
        check("E dashes", k.actionFor(KeyEvent.VK_E) == Action.DASH);
        check("form got Shift in exchange", k.actionFor(KeyEvent.VK_SHIFT) == Action.FORM);

        // Moving a key between slots of the same action.
        Keymap j = new Keymap();
        check("bind ↑ to jump's first slot", j.bind(Action.JUMP, 0, KeyEvent.VK_UP) == null);
        check("jump keys now ↑/W/Space", j.names(Action.JUMP, "/").equals("↑/W/Space"));

        // Taking one of two keys from another action into an empty slot.
        Keymap m = new Keymap();
        check("bind ← to dash's empty slot", m.bind(Action.DASH, 1, KeyEvent.VK_LEFT) == null);
        check("← dashes, A still moves left",
                m.actionFor(KeyEvent.VK_LEFT) == Action.DASH && m.actionFor(KeyEvent.VK_A) == Action.LEFT);
        check("left's second slot is empty now", m.key(Action.LEFT, 1) == Keymap.NONE);
    }

    private static void testBindRefusals() {
        Keymap k = new Keymap();
        check("Esc is reserved", k.bind(Action.JUMP, 0, KeyEvent.VK_ESCAPE) != null);
        check("M (mute) is reserved", k.bind(Action.JUMP, 0, KeyEvent.VK_M) != null);
        check("R (retry) is reserved", k.bind(Action.DASH, 0, KeyEvent.VK_R) != null);
        String why = k.bind(Action.DASH, 1, KeyEvent.VK_T);
        check("taking slam's only key into an empty slot is refused (" + why + ")", why != null);
        check("refusals change nothing", k.isDefault());
    }

    private static void testClear() {
        Keymap k = new Keymap();
        check("clear jump's second key", k.clear(Action.JUMP, 1) == null && k.actionFor(KeyEvent.VK_W) == null);
        check("clearing dash's only key is refused", k.clear(Action.DASH, 0) != null);
        check("dash still on F", k.actionFor(KeyEvent.VK_F) == Action.DASH);
        check("clearing an empty slot is fine", k.clear(Action.DASH, 2) == null);
    }

    private static void testSaveAndLoad() {
        Keymap k = new Keymap();
        k.bind(Action.DASH, 0, KeyEvent.VK_SHIFT);
        k.bind(Action.JUMP, 2, KeyEvent.VK_K);
        Keymap loaded = new Keymap();
        check("a saved map loads", loaded.decode(k.encode()));
        check("loaded map equals the saved one", loaded.encode().equals(k.encode()));
        check("loaded: Shift dashes, K jumps", loaded.actionFor(KeyEvent.VK_SHIFT) == Action.DASH
                && loaded.actionFor(KeyEvent.VK_K) == Action.JUMP);

        Keymap bad = new Keymap();
        check("garbage is rejected", !bad.decode("hello"));
        String dup = new Keymap().encode().replace("DASH=" + KeyEvent.VK_F, "DASH=" + KeyEvent.VK_E);
        check("a key bound twice is rejected", !bad.decode(dup));
        String reserved = new Keymap().encode().replace("DASH=" + KeyEvent.VK_F, "DASH=" + KeyEvent.VK_ESCAPE);
        check("a reserved key is rejected", !bad.decode(reserved));
        String empty = new Keymap().encode().replace("DASH=" + KeyEvent.VK_F, "DASH=0");
        check("an action with no key is rejected", !bad.decode(empty));
        check("a rejected map keeps the defaults", bad.isDefault());
    }

    private static void testHeldAcrossTwoKeys() {
        World w = Level.build(0);
        InputState in = new InputState(new Keymap());
        in.key(KeyEvent.VK_A, true, w.input());
        in.key(KeyEvent.VK_LEFT, true, w.input());
        in.key(KeyEvent.VK_A, false, w.input());
        double x0 = w.player.x();
        for (int i = 0; i < 20; i++) {
            in.applyTo(w.input());
            w.step(1 / 60.0);
        }
        check("letting go of A while ← is held keeps moving left", w.player.x() < x0 - 1);
        in.key(KeyEvent.VK_LEFT, false, w.input());
        for (int i = 0; i < 60; i++) {
            in.applyTo(w.input());
            w.step(1 / 60.0);
        }
        check("both released: the orb comes to a stop", w.player.vx() == 0);
    }

    private static void testOnePressPerPress() {
        World w = Level.build(2); // level 3 starts on dry ground: both forms are safe
        InputState in = new InputState(new Keymap());
        settle(w, in, 60);
        in.key(KeyEvent.VK_E, true, w.input());
        int n = switches(w, in, 1);
        in.key(KeyEvent.VK_E, true, w.input()); // key repeat
        n += switches(w, in, 10);
        check("E held with key repeat switches form once (" + n + ")", n == 1);
        in.key(KeyEvent.VK_E, false, w.input());
        in.key(KeyEvent.VK_E, true, w.input());
        n += switches(w, in, 10);
        check("a second press switches again", n == 2);
        in.clear();
        in.key(KeyEvent.VK_E, true, w.input());
        n += switches(w, in, 10);
        check("after clear, a press counts again", n == 3);
    }

    /** A long dry floor, with the player standing on it. */
    private static World floor() {
        World w = new World(new Player(500, 480, 20));
        w.addBlock(new Block(0, 500, 6000, 60, Block.Type.SOLID));
        return w;
    }

    private static int jumps(World w, InputState in, int steps) {
        int n = 0;
        for (int i = 0; i < steps; i++) {
            in.applyTo(w.input());
            w.step(1 / 60.0);
            for (WorldEvent e : w.events()) if (e instanceof WorldEvent.Jumped) n++;
        }
        return n;
    }

    /** A jump is a press, not a held key: holding it used to hop for as long as it was down. */
    private static void testOneJumpPerPress() {
        World w = floor();
        InputState in = new InputState(new Keymap());
        settle(w, in, 30);
        in.key(KeyEvent.VK_SPACE, true, w.input());
        int n = 0;
        for (int i = 0; i < 300; i++) {
            if (i > 30 && i % 2 == 0) in.key(KeyEvent.VK_SPACE, true, w.input()); // key repeat
            n += jumps(w, in, 1);
        }
        check("jump held for 5 s, key repeat and all, jumps once (" + n + ")", n == 1 && w.player.onGround());
        in.key(KeyEvent.VK_W, true, w.input());
        check("nor does a second jump key pressed while the first is down", jumps(w, in, 30) == 0);
        in.key(KeyEvent.VK_W, false, w.input());
        in.key(KeyEvent.VK_SPACE, false, w.input());
        settle(w, in, 1);
        in.key(KeyEvent.VK_SPACE, true, w.input());
        check("letting go and pressing again does", jumps(w, in, 90) == 1);

        // Pressed again on the way down, just before landing: the buffer still
        // jumps on touchdown, and since the key is down it is a full jump.
        in.key(KeyEvent.VK_SPACE, false, w.input());
        settle(w, in, 30);
        in.key(KeyEvent.VK_SPACE, true, w.input());
        settle(w, in, 10);
        in.key(KeyEvent.VK_SPACE, false, w.input());
        while (w.player.vy() < 0 || w.player.bottom() < 500 - 25) settle(w, in, 1);
        in.key(KeyEvent.VK_SPACE, true, w.input());
        double top = 500;
        n = 0;
        for (int i = 0; i < 60; i++) {
            n += jumps(w, in, 1);
            if (n > 0) top = Math.min(top, w.player.bottom());
        }
        check("a press just before landing jumps on touchdown, to full height (" + Math.round(500 - top) + " px)",
                n == 1 && 500 - top > 130);

        World p = floor();
        InputState pi = new InputState(new Keymap());
        PadControls pc = new PadControls(new Padmap());
        settle(p, pi, 30);
        n = 0;
        for (int i = 0; i < 300; i++) {
            pc.update(pad(PadState.A), PadControls.Mode.PLAY, pi, p.input(), k -> { });
            n += jumps(p, pi, 1);
        }
        check("a pad's A held for 5 s jumps once too (" + n + ")", n == 1);
    }

    /** What holding jump is for: rising through water and out of it, and climbing a waterfall. */
    private static void testHeldJumpStillSwimsAndClimbs() {
        World w = floor();
        w.addWater(new Water(300, 100, 600, 400));
        InputState in = new InputState(new Keymap());
        settle(w, in, 30);
        in.key(KeyEvent.VK_SPACE, true, w.input());
        double top = 500;
        for (int i = 0; i < 180; i++) {
            settle(w, in, 1);
            top = Math.min(top, w.player.y());
        }
        check("held from a pool's floor, it swims up and bursts out (to " + Math.round(top) + ", surface 100)", top < 0);

        World f = floor();
        f.addWaterfall(new Waterfall(450, 100, 100, 400));
        InputState fi = new InputState(new Keymap());
        settle(f, fi, 30);
        fi.key(KeyEvent.VK_SPACE, true, f.input());
        double y0 = f.player.y();
        settle(f, fi, 120);
        check("held in a waterfall, it climbs (" + Math.round(y0 - f.player.y()) + " px in 2 s)",
                y0 - f.player.y() > 150);
    }

    private static void settle(World w, InputState in, int steps) {
        for (int i = 0; i < steps; i++) {
            in.applyTo(w.input());
            w.step(1 / 60.0);
        }
    }

    /** Step {@code steps} times, counting form switches. */
    private static int switches(World w, InputState in, int steps) {
        int n = 0;
        for (int i = 0; i < steps; i++) {
            in.applyTo(w.input());
            w.step(1 / 60.0);
            for (WorldEvent e : w.events()) if (e instanceof WorldEvent.FormSwitched) n++;
        }
        return n;
    }

    private static SettingsScreen settingsScreen(Keymap k, Settings st, AudioManager audio, boolean[] full) {
        return new SettingsScreen(k, new Padmap(), st, audio, new AudioControls(audio, st), () -> full[0], on -> full[0] = on);
    }

    private static void testControlsTabFlow() {
        Keymap k = new Keymap();
        SettingsScreen cs = settingsScreen(k, Settings.memoryOnly(), AudioManager.silent(() -> 0L), new boolean[1]);
        cs.open(SettingsScreen.CONTROLS);
        check("Enter on the first slot listens for a key", !cs.key(KeyEvent.VK_ENTER) && cs.capturing());
        cs.key(KeyEvent.VK_J);
        check("J now moves left", !cs.capturing() && k.actionFor(KeyEvent.VK_J) == Action.LEFT
                && k.actionFor(KeyEvent.VK_A) == null);
        cs.key(KeyEvent.VK_ENTER);
        cs.key(KeyEvent.VK_ESCAPE);
        check("Esc while listening cancels (no change, still open)",
                !cs.capturing() && k.actionFor(KeyEvent.VK_J) == Action.LEFT);
        cs.key(KeyEvent.VK_ENTER);
        cs.key(KeyEvent.VK_M);
        check("a reserved key while listening is refused", k.actionFor(KeyEvent.VK_J) == Action.LEFT);
        cs.key(KeyEvent.VK_ENTER);
        cs.key(KeyEvent.VK_TAB);
        check("Tab while listening is bound, not a change of tab",
                k.actionFor(KeyEvent.VK_TAB) == Action.LEFT && cs.tab() == SettingsScreen.CONTROLS);
        cs.key(KeyEvent.VK_RIGHT);   // left's second slot (←)
        cs.key(KeyEvent.VK_DELETE);
        check("Delete clears the selected slot", k.actionFor(KeyEvent.VK_LEFT) == null);
        for (int i = 0; i < Action.values().length; i++) cs.key(KeyEvent.VK_DOWN);
        check("Enter on Reset doesn't close the screen", !cs.key(KeyEvent.VK_ENTER));
        check("Reset to defaults", k.isDefault());
        cs.key(KeyEvent.VK_DOWN);
        check("Back, below it, closes the screen", cs.key(KeyEvent.VK_ENTER));
        check("Esc closes the screen", cs.key(KeyEvent.VK_ESCAPE));
    }

    private static void testSettingsNavigation() {
        Settings st = Settings.memoryOnly();
        AudioManager audio = AudioManager.silent(() -> 0L);
        boolean[] full = {false};
        SettingsScreen s = settingsScreen(new Keymap(), st, audio, full);
        s.open();
        check("the settings open on the Sound tab", s.tab() == SettingsScreen.SOUND);
        s.key(KeyEvent.VK_ENTER);
        check("Enter on the first row turns the sound off", audio.muted());
        s.key(KeyEvent.VK_DOWN);
        int master = audio.masterStep();
        s.key(KeyEvent.VK_LEFT);
        check("← on Master turns it down one, and the sound back on",
                audio.masterStep() == master - 1 && !audio.muted());
        for (int i = 0; i < 15; i++) s.key(KeyEvent.VK_LEFT);
        check("... and stops at zero", audio.masterStep() == 0);
        s.key(KeyEvent.VK_DOWN);
        s.key(KeyEvent.VK_DOWN);
        int music = audio.musicStep();
        s.key(KeyEvent.VK_RIGHT);
        check("→ on Music turns it up one", audio.musicStep() == music + 1);

        s.key(KeyEvent.VK_TAB);
        check("Tab opens the Game tab", s.tab() == SettingsScreen.GAME);
        s.key(KeyEvent.VK_ENTER);
        check("Enter on Fullscreen switches the window", full[0]);
        s.key(KeyEvent.VK_DOWN);
        s.key(KeyEvent.VK_RIGHT);
        check("Game speed starts at 100%, and goes no higher", st.gameSpeed() == 100);
        s.key(KeyEvent.VK_LEFT);
        check("← slows the game to 90%", st.gameSpeed() == 90);
        for (int i = 0; i < 9; i++) s.key(KeyEvent.VK_LEFT);
        check("... and no further than 50%", st.gameSpeed() == 50);
        s.key(KeyEvent.VK_DOWN);
        s.key(KeyEvent.VK_LEFT);
        check("← switches Screen shake off", !st.screenShake());
        s.key(KeyEvent.VK_LEFT);
        check("... and again leaves it off", !st.screenShake());
        s.key(KeyEvent.VK_DOWN);
        s.key(KeyEvent.VK_SPACE);
        s.key(KeyEvent.VK_DOWN);
        s.key(KeyEvent.VK_ENTER);
        check("the ghost and the tips switch too", !st.ghostShown() && !st.tipsShown());
        s.key(KeyEvent.VK_DOWN);
        check("Back is below the last row", s.key(KeyEvent.VK_ENTER));

        s.open();
        check("reopening remembers the tab", s.tab() == SettingsScreen.GAME);
        s.key(KeyEvent.VK_UP);
        s.key(KeyEvent.VK_RIGHT);
        check("up from the first row is the tab bar, where → changes tab", s.tab() == SettingsScreen.CONTROLS);
        s.key(KeyEvent.VK_RIGHT);
        check("... wrapping round", s.tab() == SettingsScreen.SOUND);
        s.key(KeyEvent.VK_PAGE_UP);
        check("Page Up (the pad's LB) goes back a tab", s.tab() == SettingsScreen.CONTROLS);
    }

    /** The bars and switches under the mouse, found by drawing the screen as the game does. */
    private static void testSettingsMouse() {
        Settings st = Settings.memoryOnly();
        AudioManager audio = AudioManager.silent(() -> 0L);
        SettingsScreen s = settingsScreen(new Keymap(), st, audio, new boolean[1]);
        s.open();
        java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(1280, 720,
                java.awt.image.BufferedImage.TYPE_INT_RGB);
        java.awt.Graphics2D g = img.createGraphics();
        s.paint(g, 1280, 720, false, false);
        // Master is the second row: sweep a press along it, then drag.
        int y = 36 + 80 + 44 + 28 + 100 + 50;
        java.util.Set<Integer> seen = new java.util.TreeSet<>();
        int first = -1, last = -1;
        for (int x = 660; x < 1000; x += 4) {
            int before = audio.masterStep();
            s.press(new java.awt.Point(x, y));
            if (audio.masterStep() != before) {
                if (first < 0) first = x;
                last = x;
            }
            seen.add(audio.masterStep());
        }
        check("pressing along the Master bar reaches every step from 0 to 10 (" + seen + ")", seen.size() == 11);
        s.press(new java.awt.Point(last, y));
        s.drag(new java.awt.Point(first - 200, y + 300));
        check("dragging far left of the bar turns it to zero, wherever the pointer strays", audio.masterStep() == 0);
        s.press(new java.awt.Point(300, y));
        s.drag(new java.awt.Point(last, y));
        check("a drag that starts off the bar doesn't move it", audio.masterStep() == 0);
        check("pressing a bar's row doesn't close the screen", !s.press(new java.awt.Point(300, y)));
        g.dispose();
    }

    private static void testReboundJumpWorksInALevel() {
        Keymap k = new Keymap();
        k.bind(Action.JUMP, 0, KeyEvent.VK_K);
        World w = Level.build(2); // dry ground, so a jump is a jump (not a swim)
        InputState in = new InputState(k);
        for (int i = 0; i < 60; i++) {
            in.applyTo(w.input());
            w.step(1 / 60.0); // settle on the ground
        }
        in.key(KeyEvent.VK_K, true, w.input());
        boolean jumped = false;
        for (int i = 0; i < 5 && !jumped; i++) {
            in.applyTo(w.input());
            w.step(1 / 60.0);
            for (WorldEvent e : w.events()) jumped |= e instanceof WorldEvent.Jumped;
        }
        check("K (rebound) jumps in level 3", jumped);
        in.key(KeyEvent.VK_K, false, w.input());
        boolean spaceJumped = false;
        for (int i = 0; i < 90; i++) { // land again
            in.applyTo(w.input());
            w.step(1 / 60.0);
        }
        in.key(KeyEvent.VK_SPACE, true, w.input());
        for (int i = 0; i < 5; i++) {
            in.applyTo(w.input());
            w.step(1 / 60.0);
            for (WorldEvent e : w.events()) spaceJumped |= e instanceof WorldEvent.Jumped;
        }
        check("Space (replaced by K) no longer jumps", !spaceJumped);
    }

    // --- gamepad ------------------------------------------------------------

    /** One Linux joystick event: value, type (1 button, 2 axis; | 0x80 initial), number. */
    private static byte[] jsEvent(int value, int type, int number) {
        java.nio.ByteBuffer b = java.nio.ByteBuffer.allocate(8).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        b.putInt(12345).putShort((short) value).put((byte) type).put((byte) number);
        return b.array();
    }

    private static void testLinuxJoystickEvents() {
        boolean[] buttons = new boolean[32];
        int[] axes = new int[16];
        Gamepad.LinuxJoystick.apply(jsEvent(1, 0x81, 0), buttons, axes);  // initial state: A down
        Gamepad.LinuxJoystick.apply(jsEvent(1, 1, 3), buttons, axes);     // Y / triangle down
        Gamepad.LinuxJoystick.apply(jsEvent(-32767, 2, 0), buttons, axes); // stick hard left
        Gamepad.LinuxJoystick.apply(jsEvent(32767, 2, 7), buttons, axes);  // hat down
        Gamepad.LinuxJoystick.apply(jsEvent(1, 1, 7), buttons, axes);      // xpad Start / PS R2
        PadState x = Gamepad.LinuxJoystick.map(Gamepad.LinuxJoystick.Layout.XBOX, buttons, axes);
        check("joystick events: A (initial state) and Y held on an Xbox-style pad",
                x.has(PadState.A) && x.has(PadState.Y) && !x.has(PadState.X));
        check("joystick events: the hat's y axis is the D-pad", x.has(PadState.DPAD_DOWN) && !x.has(PadState.DPAD_UP));
        check("joystick events: the stick reads -1 at full left (" + x.lx() + ")", Math.abs(x.lx() + 1) < 1e-9);
        check("joystick events: button 7 is Start on an Xbox-style pad", x.has(PadState.START));
        PadState ps = Gamepad.LinuxJoystick.map(Gamepad.LinuxJoystick.Layout.PLAYSTATION, buttons, axes);
        check("PlayStation numbering: button 3 (square) is X, not Y; button 7 (R2) does nothing",
                ps.has(PadState.A) && ps.has(PadState.X) && !ps.has(PadState.Y) && !ps.has(PadState.START));
        Gamepad.LinuxJoystick.apply(jsEvent(0, 1, 0), buttons, axes);
        check("a release clears the button",
                !Gamepad.LinuxJoystick.map(Gamepad.LinuxJoystick.Layout.XBOX, buttons, axes).has(PadState.A));
        check("pads are told apart by name",
                Gamepad.LinuxJoystick.layoutFor("Sony Interactive Entertainment DualSense Wireless Controller")
                        == Gamepad.LinuxJoystick.Layout.PLAYSTATION
                && Gamepad.LinuxJoystick.layoutFor("Microsoft X-Box 360 pad") == Gamepad.LinuxJoystick.Layout.XBOX);
    }

    private static void testXInputState() {
        java.nio.ByteBuffer b = java.nio.ByteBuffer.allocate(16).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        b.putInt(0, 77);                                  // packet number
        b.putShort(4, (short) (0x1000 | 0x0010 | 0x0004)); // A, Start, D-pad left
        b.putShort(8, (short) 16384);                     // stick half right
        b.putShort(10, (short) 32767);                    // stick fully up
        PadState s = Gamepad.XInput.parse(b.array());
        check("XInput: A, Start and D-pad left", s.has(PadState.A) && s.has(PadState.START)
                && s.has(PadState.DPAD_LEFT) && !s.has(PadState.B));
        check("XInput: the stick, with y turned to point down (" + s.lx() + ", " + s.ly() + ")",
                Math.abs(s.lx() - 0.5) < 0.01 && Math.abs(s.ly() + 1) < 1e-9);
        b.putShort(4, (short) 0x8000);
        check("XInput: Y is the top bit", Gamepad.XInput.parse(b.array()).buttons() == PadState.Y);
    }

    /** A connected pad holding {@code buttons}, stick at rest. */
    private static PadState pad(int buttons) {
        return new PadState(true, buttons, 0, 0);
    }

    private static void testPadInPlay() {
        World w = Level.build(2); // dry ground
        InputState in = new InputState(new Keymap());
        PadControls pc = new PadControls(new Padmap());
        java.util.List<Integer> keys = new java.util.ArrayList<>();
        settle(w, in, 60);
        pc.update(pad(PadState.A), PadControls.Mode.PLAY, in, w.input(), keys::add);
        boolean jumped = false;
        for (int i = 0; i < 5; i++) {
            in.applyTo(w.input());
            w.step(1 / 60.0);
            for (WorldEvent e : w.events()) jumped |= e instanceof WorldEvent.Jumped;
        }
        check("pad A jumps", jumped);
        pc.update(pad(0), PadControls.Mode.PLAY, in, w.input(), keys::add);
        settle(w, in, 90);
        double x0 = w.player.x();
        pc.update(pad(PadState.DPAD_RIGHT), PadControls.Mode.PLAY, in, w.input(), keys::add);
        settle(w, in, 30);
        check("pad D-pad right moves right (" + Math.round(w.player.x() - x0) + " px)", w.player.x() > x0 + 20);
        pc.update(pad(PadState.DPAD_RIGHT | PadState.Y), PadControls.Mode.PLAY, in, w.input(), keys::add);
        int n = switches(w, in, 1);
        n += switches(w, in, 10); // Y still held
        check("pad Y switches form once per press (" + n + ")", n == 1);
        in.key(KeyEvent.VK_D, true, w.input());
        pc.update(pad(PadState.Y), PadControls.Mode.PLAY, in, w.input(), keys::add); // D-pad let go
        x0 = w.player.x();
        settle(w, in, 20);
        check("the D key keeps moving right after the pad's D-pad is let go", w.player.x() > x0 + 5);
        in.key(KeyEvent.VK_D, false, w.input());
        check("no keys sent to the panel during play", keys.isEmpty());
        pc.update(pad(PadState.START), PadControls.Mode.PLAY, in, w.input(), keys::add);
        check("Start pauses (Esc)", keys.equals(java.util.List.of(KeyEvent.VK_ESCAPE)));
        keys.clear();
        pc.update(pad(PadState.A), PadControls.Mode.END_SCREEN, in, w.input(), keys::add);
        check("A on an end screen is the button (Enter)", keys.equals(java.util.List.of(KeyEvent.VK_ENTER)));
    }

    private static void testPadInMenus() {
        World w = Level.build(2);
        InputState in = new InputState(new Keymap());
        PadControls pc = new PadControls(new Padmap());
        java.util.List<Integer> keys = new java.util.ArrayList<>();
        pc.update(pad(PadState.DPAD_DOWN), PadControls.Mode.MENU, in, w.input(), keys::add);
        pc.update(pad(PadState.DPAD_DOWN), PadControls.Mode.MENU, in, w.input(), keys::add); // still held
        pc.update(new PadState(true, 0, 0.9, 0), PadControls.Mode.MENU, in, w.input(), keys::add);
        pc.update(pad(PadState.A), PadControls.Mode.MENU, in, w.input(), keys::add);
        pc.update(pad(PadState.B), PadControls.Mode.MENU, in, w.input(), keys::add);
        java.util.List<Integer> tabs = new java.util.ArrayList<>();
        pc.update(pad(PadState.LB), PadControls.Mode.MENU, in, w.input(), tabs::add);
        pc.update(pad(PadState.RB), PadControls.Mode.MENU, in, w.input(), tabs::add);
        pc.update(pad(0), PadControls.Mode.MENU, in, w.input(), tabs::add);
        check("LB and RB change tab (Page Up / Page Down)",
                tabs.equals(java.util.List.of(KeyEvent.VK_PAGE_UP, KeyEvent.VK_PAGE_DOWN)));
        check("in the menus the pad presses ↓ (once), → (stick), Enter (A) and Esc (B): " + keys,
                keys.equals(java.util.List.of(KeyEvent.VK_DOWN, KeyEvent.VK_RIGHT, KeyEvent.VK_ENTER,
                        KeyEvent.VK_ESCAPE)));

        // A chooses "Resume" and is still held as play resumes: it must not jump.
        settle(w, in, 60);
        pc.update(pad(PadState.A), PadControls.Mode.MENU, in, w.input(), k -> { });
        boolean jumped = false;
        for (int i = 0; i < 10; i++) {
            pc.update(pad(PadState.A), PadControls.Mode.PLAY, in, w.input(), k -> { });
            in.applyTo(w.input());
            w.step(1 / 60.0);
            for (WorldEvent e : w.events()) jumped |= e instanceof WorldEvent.Jumped;
        }
        check("an A held over from the menu doesn't jump when play resumes", !jumped);
        pc.update(pad(0), PadControls.Mode.PLAY, in, w.input(), k -> { });
        pc.update(pad(PadState.A), PadControls.Mode.PLAY, in, w.input(), k -> { });
        for (int i = 0; i < 5; i++) {
            in.applyTo(w.input());
            w.step(1 / 60.0);
            for (WorldEvent e : w.events()) jumped |= e instanceof WorldEvent.Jumped;
        }
        check("... but the next press does", jumped);

        // Holding right on the pad, then opening the menu, lets go of right.
        pc.update(pad(PadState.DPAD_RIGHT), PadControls.Mode.PLAY, in, w.input(), k -> { });
        pc.update(pad(PadState.DPAD_RIGHT), PadControls.Mode.MENU, in, w.input(), k -> { });
        settle(w, in, 60);
        check("opening a menu lets go of the pad's held directions", w.player.vx() == 0);
        pc.update(PadState.NONE, PadControls.Mode.PLAY, in, w.input(), k -> { });
    }

    private static void testPadStickHysteresis() {
        World w = Level.build(2);
        InputState in = new InputState(new Keymap());
        PadControls pc = new PadControls(new Padmap());
        java.util.List<Integer> keys = new java.util.ArrayList<>();
        double[] xs = {0.3, 0.55, 0.45, 0.4, 0.3, 0.6};
        for (double x : xs) {
            pc.update(new PadState(true, 0, x, 0), PadControls.Mode.MENU, in, w.input(), keys::add);
        }
        check("the stick presses past 0.5 and lets go below 0.35, so a wobble doesn't repeat (" + keys + ")",
                keys.equals(java.util.List.of(KeyEvent.VK_RIGHT, KeyEvent.VK_RIGHT)));
    }

    private static void testGamepadHotPlug() {
        int[] scans = {0};
        boolean[] plugged = {false};
        PadState[] state = {pad(PadState.A)};
        Gamepad.Device dev = new Gamepad.Device() {
            @Override public PadState read() { return plugged[0] ? state[0] : PadState.NONE; }
            @Override public String name() { return "Test pad"; }
            @Override public void close() { }
        };
        Gamepad g = new Gamepad(() -> {
            scans[0]++;
            return plugged[0] ? dev : null;
        });
        check("no pad: nothing held", !g.poll().connected() && !g.connected() && !g.takeChange());
        g.poll();
        check("while none is found it isn't looked for every step (" + scans[0] + " scan)", scans[0] == 1);
        Gamepad quick = new Gamepad(() -> plugged[0] ? dev : null);
        plugged[0] = true;
        PadState s = quick.poll();
        check("a pad plugged in is read, and reported once", s.has(PadState.A) && quick.connected()
                && "Test pad".equals(quick.name()) && quick.takeChange() && !quick.takeChange());
        plugged[0] = false;
        check("a pad pulled out reads as nothing held, and is reported", !quick.poll().connected()
                && !quick.connected() && quick.takeChange());
    }

    private static void testPadCheck() {
        String line = PadCheck.describe(new PadState(true, PadState.A | PadState.RB | PadState.START, -0.8, 0), new Padmap());
        check("padcheck names the buttons, the stick and the actions (" + line + ")",
                line.startsWith("A RB START ") && line.contains("stick -0.80 +0.00")
                        && line.endsWith("-> JUMP, DASH, PAUSE, LEFT"));
        check("padcheck with nothing held", PadCheck.describe(pad(0), new Padmap()).startsWith("(no buttons)")
                && PadCheck.describe(pad(0), new Padmap()).endsWith("-> nothing"));
        PadState still = new PadState(true, 0, 0.30, 0);
        check("padcheck ignores a stick drift under 0.1 but prints a button or a bigger move",
                !PadCheck.worthPrinting(still, new PadState(true, 0, 0.35, 0.05))
                        && PadCheck.worthPrinting(still, new PadState(true, PadState.B, 0.30, 0))
                        && PadCheck.worthPrinting(still, new PadState(true, 0, 0.45, 0)));
    }

    private static void testPadBindingRules() {
        Padmap m = new Padmap();
        check("by default A jumps, X and RB dash, B slams, Y and LB switch form",
                m.names(Action.JUMP, "/").equals("A/D-pad ↑") && m.names(Action.DASH, "/").equals("X/RB")
                && m.names(Action.SLAM, "/").equals("B") && m.names(Action.FORM, "/").equals("Y/LB"));
        check("the stick and the D-pad move", m.names(Action.LEFT, "/").equals("Stick ←/D-pad ←")
                && m.names(Action.RIGHT, "/").equals("Stick →/D-pad →") && m.names(Action.DOWN, "/").equals("Stick ↓/D-pad ↓"));
        check("two buttons swap", m.bind(Action.JUMP, 0, PadState.B) == null
                && m.actionFor(PadState.B) == Action.JUMP && m.actionFor(PadState.A) == Action.SLAM);
        check("Start is refused", m.bind(Action.DASH, 0, PadState.START) != null);
        check("so is anything that isn't one button", m.bind(Action.DASH, 0, PadState.A | PadState.B) != null
                && m.bind(Action.DASH, 0, PadControls.STICK_UP) != null && m.bind(Action.DASH, 0, 0) != null);
        check("the stick's slots can't be changed or cleared", m.bind(Action.LEFT, 0, PadState.BACK) != null
                && m.clear(Action.LEFT, 0) != null && m.actionFor(PadControls.STICK_LEFT) == Action.LEFT);
        check("the D-pad can be let go of (the stick is left)", m.clear(Action.LEFT, 1) == null
                && m.actionFor(PadState.DPAD_LEFT) == null);
        check("an action's last button can't", m.clear(Action.SLAM, 0) != null);
        check("nor be taken for an empty slot", m.bind(Action.LEFT, 1, PadState.A) != null
                && m.actionFor(PadState.A) == Action.SLAM);
        check("Back, spare by default, can be used", m.bind(Action.SLAM, 1, PadState.BACK) == null
                && m.actionFor(PadState.BACK) == Action.SLAM);
    }

    private static void testPadBindingsSaved() {
        Padmap m = new Padmap();
        m.bind(Action.DASH, 0, PadState.LB);
        m.clear(Action.DOWN, 1);
        FeatureTest.MemoryPrefs store = new FeatureTest.MemoryPrefs();
        Settings st = Settings.at(store, i -> 1);
        st.saveFrom(m);
        Padmap back = new Padmap();
        Keymap keys = new Keymap();
        st.loadInto(back);
        st.loadInto(keys);
        check("the buttons are saved, apart from the keys", back.encode().equals(m.encode()) && !back.isDefault()
                && keys.isDefault());
        m.reset();
        st.saveFrom(m);
        check("the defaults leave nothing behind", store.entries.isEmpty());
        String good = back.encode();
        for (String bad : new String[] {"", "nonsense", good.replace("DASH=16", "DASH=128"), good.replace("DASH=16", "DASH=1"),
            good.replace("LEFT=" + PadControls.STICK_LEFT, "LEFT=64"), good.replace("SLAM=2,0", "SLAM=0,0")}) {
            Padmap into = new Padmap();
            check("saved buttons that make no sense are ignored: " + (bad.length() > 60 ? bad.substring(0, 60) + "..." : bad),
                    !bad.equals(good) && !into.decode(bad) && into.isDefault());
        }
    }

    private static void testPadSlotsOnTheControlsTab() {
        Keymap k = new Keymap();
        Padmap m = new Padmap();
        AudioManager audio = AudioManager.silent(() -> 0L);
        Settings st = Settings.memoryOnly();
        SettingsScreen s = new SettingsScreen(k, m, st, audio, new AudioControls(audio, st), () -> false, on -> { });
        s.open(SettingsScreen.CONTROLS);
        s.key(KeyEvent.VK_LEFT);     // from the first key, round to the last button: D-pad ←
        s.key(KeyEvent.VK_ENTER);
        check("a button's slot listens for the pad", s.capturing() && s.capturingButton());
        s.key(KeyEvent.VK_J);
        check("... and not for a key", s.capturingButton() && k.isDefault() && m.isDefault());
        s.button(PadState.BACK);
        check("the next button goes there", !s.capturing() && m.actionFor(PadState.BACK) == Action.LEFT);
        s.key(KeyEvent.VK_ENTER);
        s.button(PadState.START);
        check("Start gives up", !s.capturing() && m.actionFor(PadState.BACK) == Action.LEFT);
        s.key(KeyEvent.VK_ENTER);
        s.key(KeyEvent.VK_ESCAPE);
        check("so does Esc", !s.capturing() && m.actionFor(PadState.BACK) == Action.LEFT);
        s.key(KeyEvent.VK_DELETE);
        check("Delete clears it", m.actionFor(PadState.BACK) == null);
        s.key(KeyEvent.VK_LEFT);     // the stick
        s.key(KeyEvent.VK_ENTER);
        check("the stick's slot doesn't listen", !s.capturing());
        s.key(KeyEvent.VK_LEFT);     // the last key's slot
        s.key(KeyEvent.VK_ENTER);
        check("a key's slot listens for a key", s.capturing() && !s.capturingButton());
        s.key(KeyEvent.VK_J);
        for (int i = 0; i < Action.values().length; i++) s.key(KeyEvent.VK_DOWN);
        s.key(KeyEvent.VK_ENTER);
        check("Reset brings back the keys and the buttons", k.isDefault() && m.isDefault());
    }

    private static void testReboundPadInPlay() {
        World w = Level.build(2);
        InputState in = new InputState(new Keymap());
        Padmap m = new Padmap();
        m.bind(Action.FORM, 0, PadState.A);
        PadControls pc = new PadControls(m);
        settle(w, in, 60);
        pc.update(pad(PadState.A), PadControls.Mode.PLAY, in, w.input(), k -> { });
        int n = switches(w, in, 5);
        check("A, put on the form switch, switches and doesn't jump", n == 1 && w.player.onGround());
        java.util.List<Integer> keys = new java.util.ArrayList<>();
        pc.update(pad(0), PadControls.Mode.MENU, in, w.input(), keys::add);
        pc.update(pad(PadState.A), PadControls.Mode.MENU, in, w.input(), keys::add);
        check("in the menus A still chooses", keys.equals(java.util.List.of(KeyEvent.VK_ENTER)));
        keys.clear();
        pc.update(pad(PadState.A | PadState.X), PadControls.Mode.BIND, in, w.input(), keys::add);
        check("while binding, a new press is handed over as it is, and a held one isn't",
                keys.equals(java.util.List.of(PadState.X)));
    }

    private static void testNativeCall() {
        boolean linux = System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT).contains("linux");
        int version = Runtime.version().feature();
        NativeCall missing = NativeCall.find(new String[] {"no-such-library-xyz"}, "nothing", 16);
        check("a missing library finds nothing (no crash)", missing == null);
        if (version < 22) {
            check("Java " + version + " has no foreign function API: XInput is simply not found",
                    NativeCall.find(new String[] {"libc.so.6"}, "clock_gettime", 16) == null);
            return;
        }
        if (!linux) return; // the check below calls the C library's clock, found by its Linux name
        // int clock_gettime(int clock, struct timespec *t): the same int(int, buffer) shape as
        // XInputGetState, through the same reflective path.
        NativeCall clock = NativeCall.find(new String[] {"libc.so.6"}, "clock_gettime", 16);
        byte[] ts = new byte[16];
        int result = clock == null ? -1 : clock.call(0, ts); // CLOCK_REALTIME
        long seconds = java.nio.ByteBuffer.wrap(ts).order(java.nio.ByteOrder.nativeOrder()).getLong(0);
        long now = System.currentTimeMillis() / 1000;
        check("a native call through java.lang.foreign works (clock_gettime: " + seconds + " vs " + now + ")",
                result == 0 && Math.abs(seconds - now) <= 2);
    }

    private static void testLevelSelectArrows() {
        Settings settings = Settings.memoryOnly();
        AudioManager audio = AudioManager.silent(() -> 0L);
        settings.recordTime(0, 12);
        Menu m = new Menu(audio, settings);
        check("the menu starts on the first level without a time", m.levelHighlighted() == 1);
        m.openLevelSelect(0);
        check("coming back from a level selects it", m.levelHighlighted() == 0);
        check("Enter plays the selected level", m.levelSelectKey(KeyEvent.VK_ENTER) == 0);
        m.levelSelectKey(KeyEvent.VK_RIGHT);
        check("→: level 2", m.levelSelectKey(KeyEvent.VK_ENTER) == 1);
        m.levelSelectKey(KeyEvent.VK_LEFT);
        m.levelSelectKey(KeyEvent.VK_LEFT);
        check("← wraps to the last level", m.levelHighlighted() == Level.COUNT - 1);
        check("a number key chooses its level", m.levelSelectKey(KeyEvent.VK_3) == 2);
        check("a number past the last level chooses nothing",
                Level.COUNT >= 9 || m.levelSelectKey(KeyEvent.VK_9) == -1);
        m.levelSelectKey(KeyEvent.VK_DOWN);
        check("↓ stops at the last row", m.levelHighlighted() == Level.COUNT - 1);
        for (int i = 0; i <= Level.COUNT; i++) m.levelSelectKey(KeyEvent.VK_UP); // (past the first row, however many there are)
        check("↑ from the top reaches the settings gear, and Enter opens it",
                m.levelHighlighted() == -1 && m.levelSelectKey(KeyEvent.VK_ENTER) == Menu.OPEN_SETTINGS);
        m.levelSelectKey(KeyEvent.VK_DOWN);
        check("↓ goes back to the levels", m.levelHighlighted() >= 0);
        m.openPause();
        m.pauseKey(KeyEvent.VK_DOWN);
        m.pauseKey(KeyEvent.VK_DOWN);
        check("Settings is on the pause menu", m.pauseKey(KeyEvent.VK_ENTER) == Menu.PAUSE_SETTINGS);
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
