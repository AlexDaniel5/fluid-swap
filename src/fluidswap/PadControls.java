package fluidswap;

import fluidswap.Keymap.Action;
import java.awt.event.KeyEvent;
import java.util.function.IntConsumer;

/**
 * Turns the gamepad's state, read once per step, into the game's controls.
 *
 * <p>In a level the buttons do what the player's {@link Padmap} says, and Start
 * pauses; on the victory screen A is its button. In the menus the pad stands
 * in for the keyboard: D-pad or stick to move the highlight, A to choose, B
 * (or Start, or Back) to go back or resume, X to clear a binding, and LB / RB
 * to change tab on the settings screen.
 *
 * <p>Like the keys, the actions go through {@link InputState}, so a pad and
 * a keyboard can be used together. Only a press made during play counts in
 * play, so the A that chose "Resume" doesn't also jump.
 */
final class PadControls {

    /** What the pad is driving ({@code BIND}: the next button pressed is to be bound to something). */
    enum Mode { PLAY, END_SCREEN, MENU, BIND }

    // The stick's four directions, as extra buttons next to PadState's.
    static final int STICK_LEFT = 1 << 12, STICK_RIGHT = 1 << 13, STICK_UP = 1 << 14, STICK_DOWN = 1 << 15;
    // The stick counts as pushed past PRESS, and as let go below RELEASE (so it can't chatter).
    static final double PRESS = 0.5, RELEASE = 0.35;

    private final Padmap padmap;
    private int held;  // buttons (and stick directions) held at the last update
    private int live;  // of those, the ones pressed during play (they drive actions)

    PadControls(Padmap padmap) {
        this.padmap = padmap;
    }

    /**
     * Read one state. In play, presses and releases go to {@code input} (and
     * on to {@code in}); keys for the panel (pause, the end-screen button,
     * menu navigation) go to {@code key}. When binding, the buttons
     * themselves go to {@code key} (the stick doesn't).
     */
    void update(PadState s, Mode mode, InputState input, World.Input in, IntConsumer key) {
        int now = s.connected() ? s.buttons() | stickButtons(s) : 0;
        int pressed = now & ~held, released = held & ~now;
        held = now;

        if (mode == Mode.BIND) {
            for (int bit = 1; bit <= PadState.DPAD_RIGHT; bit <<= 1) {
                if ((pressed & bit) == 0) continue;
                key.accept(bit);
                return; // one is enough
            }
            return;
        }
        if (mode == Mode.MENU) {
            letGo(live, input, in);
            live = 0;
            if (any(pressed, PadState.DPAD_UP | STICK_UP)) key.accept(KeyEvent.VK_UP);
            if (any(pressed, PadState.DPAD_DOWN | STICK_DOWN)) key.accept(KeyEvent.VK_DOWN);
            if (any(pressed, PadState.DPAD_LEFT | STICK_LEFT)) key.accept(KeyEvent.VK_LEFT);
            if (any(pressed, PadState.DPAD_RIGHT | STICK_RIGHT)) key.accept(KeyEvent.VK_RIGHT);
            if (any(pressed, PadState.LB)) key.accept(KeyEvent.VK_PAGE_UP);
            if (any(pressed, PadState.RB)) key.accept(KeyEvent.VK_PAGE_DOWN);
            if (any(pressed, PadState.X)) key.accept(KeyEvent.VK_DELETE);
            if (any(pressed, PadState.A)) key.accept(KeyEvent.VK_ENTER);
            if (any(pressed, PadState.B | PadState.START | PadState.BACK)) key.accept(KeyEvent.VK_ESCAPE);
            return;
        }

        letGo(released & live, input, in);
        live &= ~released;
        for (int bit = 1; bit <= STICK_DOWN; bit <<= 1) {
            if ((pressed & bit) == 0) continue;
            Action a = padmap.actionFor(bit);
            if (a == null) continue;
            live |= bit;
            input.pad(a, bit, true, in);
        }
        if (any(pressed, PadState.START)) key.accept(KeyEvent.VK_ESCAPE);
        if (mode == Mode.END_SCREEN && any(pressed, PadState.A)) key.accept(KeyEvent.VK_ENTER);
    }

    private void letGo(int bits, InputState input, World.Input in) {
        for (int bit = 1; bit <= STICK_DOWN; bit <<= 1) {
            if ((bits & bit) == 0) continue;
            Action a = padmap.actionFor(bit);
            if (a != null) input.pad(a, bit, false, in);
        }
    }

    /** The stick's directions, with hysteresis against the last update. */
    private int stickButtons(PadState s) {
        int m = 0;
        if (s.lx() < -(on(STICK_LEFT) ? RELEASE : PRESS)) m |= STICK_LEFT;
        if (s.lx() > (on(STICK_RIGHT) ? RELEASE : PRESS)) m |= STICK_RIGHT;
        if (s.ly() < -(on(STICK_UP) ? RELEASE : PRESS)) m |= STICK_UP;
        if (s.ly() > (on(STICK_DOWN) ? RELEASE : PRESS)) m |= STICK_DOWN;
        return m;
    }

    private boolean on(int bit) {
        return (held & bit) != 0;
    }

    private static boolean any(int bits, int mask) {
        return (bits & mask) != 0;
    }
}
