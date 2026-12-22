package fluidswap;

import fluidswap.Keymap.Action;
import java.awt.event.KeyEvent;
import java.util.function.IntConsumer;

/**
 * Turns the gamepad's state, read once per step, into the game's controls.
 *
 * <p>In a level: the D-pad or left stick moves (down climbs down), A or
 * D-pad up jumps, X or RB dashes, B slams, Y or LB switches form, and Start
 * pauses; on the end screens A is the button (next level / retry). In the
 * menus the pad stands in for the keyboard: D-pad or stick to move the
 * highlight, A to choose, B (or Start, or Back) to go back or resume, and
 * LB / RB to change tab on the settings screen.
 *
 * <p>Like the keys, the actions go through {@link InputState}, so a pad and
 * a keyboard can be used together. Only a press made during play counts in
 * play, so the A that chose "Resume" doesn't also jump.
 */
final class PadControls {

    /** What the pad is driving. */
    enum Mode { PLAY, END_SCREEN, MENU }

    // The stick's four directions, as extra buttons next to PadState's.
    static final int STICK_LEFT = 1 << 12, STICK_RIGHT = 1 << 13, STICK_UP = 1 << 14, STICK_DOWN = 1 << 15;
    // The stick counts as pushed past PRESS, and as let go below RELEASE (so it can't chatter).
    static final double PRESS = 0.5, RELEASE = 0.35;

    private int held;  // buttons (and stick directions) held at the last update
    private int live;  // of those, the ones pressed during play (they drive actions)

    /**
     * Read one state. In play, presses and releases go to {@code input} (and
     * on to {@code in}); keys for the panel (pause, the end-screen button,
     * menu navigation) go to {@code key}.
     */
    void update(PadState s, Mode mode, InputState input, World.Input in, IntConsumer key) {
        int now = s.connected() ? s.buttons() | stickButtons(s) : 0;
        int pressed = now & ~held, released = held & ~now;
        held = now;

        if (mode == Mode.MENU) {
            letGo(live, input, in);
            live = 0;
            if (any(pressed, PadState.DPAD_UP | STICK_UP)) key.accept(KeyEvent.VK_UP);
            if (any(pressed, PadState.DPAD_DOWN | STICK_DOWN)) key.accept(KeyEvent.VK_DOWN);
            if (any(pressed, PadState.DPAD_LEFT | STICK_LEFT)) key.accept(KeyEvent.VK_LEFT);
            if (any(pressed, PadState.DPAD_RIGHT | STICK_RIGHT)) key.accept(KeyEvent.VK_RIGHT);
            if (any(pressed, PadState.LB)) key.accept(KeyEvent.VK_PAGE_UP);
            if (any(pressed, PadState.RB)) key.accept(KeyEvent.VK_PAGE_DOWN);
            if (any(pressed, PadState.A)) key.accept(KeyEvent.VK_ENTER);
            if (any(pressed, PadState.B | PadState.START | PadState.BACK)) key.accept(KeyEvent.VK_ESCAPE);
            return;
        }

        letGo(released & live, input, in);
        live &= ~released;
        for (int bit = 1; bit <= STICK_DOWN; bit <<= 1) {
            if ((pressed & bit) == 0) continue;
            Action a = actionFor(bit);
            if (a == null) continue;
            live |= bit;
            input.pad(a, bit, true, in);
        }
        if (any(pressed, PadState.START)) key.accept(KeyEvent.VK_ESCAPE);
        if (mode == Mode.END_SCREEN && any(pressed, PadState.A)) key.accept(KeyEvent.VK_ENTER);
    }

    /** The action a pad button (or stick direction) does in play, or null. */
    static Action actionFor(int bit) {
        return switch (bit) {
            case PadState.DPAD_LEFT, STICK_LEFT -> Action.LEFT;
            case PadState.DPAD_RIGHT, STICK_RIGHT -> Action.RIGHT;
            case PadState.DPAD_DOWN, STICK_DOWN -> Action.DOWN;
            case PadState.A, PadState.DPAD_UP -> Action.JUMP;
            case PadState.X, PadState.RB -> Action.DASH;
            case PadState.B -> Action.SLAM;
            case PadState.Y, PadState.LB -> Action.FORM;
            default -> null;
        };
    }

    /** What the settings screen calls the buttons that do {@code a}: {@link #actionFor} the other way round. */
    static String[] buttonNames(Action a) {
        return switch (a) {
            case LEFT -> new String[] {"Stick", "D-pad ←"};
            case RIGHT -> new String[] {"Stick", "D-pad →"};
            case DOWN -> new String[] {"Stick", "D-pad ↓"};
            case JUMP -> new String[] {"A", "D-pad ↑"};
            case DASH -> new String[] {"X", "RB"};
            case SLAM -> new String[] {"B"};
            case FORM -> new String[] {"Y", "LB"};
        };
    }

    private static void letGo(int bits, InputState input, World.Input in) {
        for (int bit = 1; bit <= STICK_DOWN; bit <<= 1) {
            if ((bits & bit) == 0) continue;
            Action a = actionFor(bit);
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
