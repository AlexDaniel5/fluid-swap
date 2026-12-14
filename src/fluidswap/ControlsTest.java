package fluidswap;

import fluidswap.Keymap.Action;
import java.awt.event.KeyEvent;

/**
 * Headless tests for key rebinding: the default keys, the binding rules
 * (swaps, reserved keys, no action left without a key), saving and loading,
 * held keys across two bindings, the Controls screen's flow, and a rebound
 * key really jumping in a level. Run with:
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
        double x0 = w.player.pos.x;
        for (int i = 0; i < 20; i++) {
            in.applyTo(w.input());
            w.step(1 / 60.0);
        }
        check("letting go of A while ← is held keeps moving left", w.player.pos.x < x0 - 1);
        in.key(KeyEvent.VK_LEFT, false, w.input());
        for (int i = 0; i < 60; i++) {
            in.applyTo(w.input());
            w.step(1 / 60.0);
        }
        check("both released: the orb comes to a stop", w.player.vel.x == 0);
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
