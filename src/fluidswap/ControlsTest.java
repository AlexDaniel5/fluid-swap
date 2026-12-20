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
        testControlsScreenFlow();
        testReboundJumpWorksInALevel();
        testLinuxJoystickEvents();
        testXInputState();
        testPadInPlay();
        testPadInMenus();
        testPadStickHysteresis();
        testGamepadHotPlug();
        testPadCheck();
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
        check("HUD move text is 'A/D or ←/→' (got '" + k.moveNames() + "')", k.moveNames().equals("A/D or ←/→"));
        check("HUD jump text is 'Space/W/↑' (got '" + k.names(Action.JUMP, "/") + "')",
                k.names(Action.JUMP, "/").equals("Space/W/↑"));
        check("HUD climb-down text is 'S/↓'", k.names(Action.DOWN, "/").equals("S/↓"));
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

    private static void testControlsScreenFlow() {
        Keymap k = new Keymap();
        ControlsScreen cs = new ControlsScreen(k, Settings.memoryOnly(), AudioManager.silent(() -> 0L));
        cs.open();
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
        cs.key(KeyEvent.VK_RIGHT);   // left's second slot (←)
        cs.key(KeyEvent.VK_DELETE);
        check("Delete clears the selected slot", k.actionFor(KeyEvent.VK_LEFT) == null);
        // Down to the button row (it keeps the column: Back), then left to Reset.
        for (int i = 0; i < Action.values().length; i++) cs.key(KeyEvent.VK_DOWN);
        cs.key(KeyEvent.VK_LEFT);
        check("Enter on Reset doesn't close the screen", !cs.key(KeyEvent.VK_ENTER));
        check("Reset to defaults", k.isDefault());
        cs.key(KeyEvent.VK_RIGHT);
        check("Back closes the screen", cs.key(KeyEvent.VK_ENTER));
        check("Esc closes the screen", cs.key(KeyEvent.VK_ESCAPE));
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
        PadControls pc = new PadControls();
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
        PadControls pc = new PadControls();
        java.util.List<Integer> keys = new java.util.ArrayList<>();
        pc.update(pad(PadState.DPAD_DOWN), PadControls.Mode.MENU, in, w.input(), keys::add);
        pc.update(pad(PadState.DPAD_DOWN), PadControls.Mode.MENU, in, w.input(), keys::add); // still held
        pc.update(new PadState(true, 0, 0.9, 0), PadControls.Mode.MENU, in, w.input(), keys::add);
        pc.update(pad(PadState.A), PadControls.Mode.MENU, in, w.input(), keys::add);
        pc.update(pad(PadState.B), PadControls.Mode.MENU, in, w.input(), keys::add);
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
        PadControls pc = new PadControls();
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
        String line = PadCheck.describe(new PadState(true, PadState.A | PadState.RB | PadState.START, -0.8, 0));
        check("padcheck names the buttons, the stick and the actions (" + line + ")",
                line.startsWith("A RB START ") && line.contains("stick -0.80 +0.00")
                        && line.endsWith("-> JUMP, DASH, PAUSE, LEFT"));
        check("padcheck with nothing held", PadCheck.describe(pad(0)).startsWith("(no buttons)")
                && PadCheck.describe(pad(0)).endsWith("-> nothing"));
        PadState still = new PadState(true, 0, 0.30, 0);
        check("padcheck ignores a stick drift under 0.1 but prints a button or a bigger move",
                !PadCheck.worthPrinting(still, new PadState(true, 0, 0.35, 0.05))
                        && PadCheck.worthPrinting(still, new PadState(true, PadState.B, 0.30, 0))
                        && PadCheck.worthPrinting(still, new PadState(true, 0, 0.45, 0)));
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
        Menu m = new Menu(audio, settings, new AudioControls(audio, settings), OptionToggles.standard(audio, settings));
        check("Enter before anything is highlighted chooses nothing", m.levelSelectKey(KeyEvent.VK_ENTER) < 0);
        m.levelSelectKey(KeyEvent.VK_RIGHT);
        check("the first → highlights level 1", m.levelHighlighted() == 0);
        m.levelSelectKey(KeyEvent.VK_RIGHT);
        check("→ again: level 2, and Enter chooses it", m.levelSelectKey(KeyEvent.VK_ENTER) == 1);
        m.levelSelectKey(KeyEvent.VK_LEFT);
        m.levelSelectKey(KeyEvent.VK_LEFT);
        check("← wraps to the last level", m.levelHighlighted() == Level.COUNT - 1);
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
