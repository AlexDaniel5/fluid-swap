package fluidswap;

import fluidswap.Keymap.Action;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * The gameplay keys: which are held, turned into {@link World.Input} calls
 * through the player's {@link Keymap}.
 *
 * <p>Actions (jump, dash, slam, form) fire once per press, not on key
 * repeat, and a press is passed on the moment it happens, so a tap that
 * starts and ends between two steps still counts. Held controls (move, up,
 * down) are applied to the world before every step by {@link #applyTo}.
 * An action stays held while any of its keys (or gamepad buttons) is down.
 */
final class InputState {

    private final Keymap keymap;
    // Held keys by action (so letting go of one of two keys keeps the action held).
    private final Map<Action, Set<Integer>> held = new EnumMap<>(Action.class);

    InputState(Keymap keymap) {
        this.keymap = keymap;
        for (Action a : Action.values()) held.put(a, new HashSet<>());
    }

    /**
     * A key went down or up; presses go straight to {@code in}.
     * Keys that aren't bound to an action are ignored.
     */
    void key(int code, boolean pressed, World.Input in) {
        Action a = keymap.actionFor(code);
        if (a == null) return;
        press(a, code, pressed, in);
    }

    /**
     * A gamepad button went down or up ({@link PadControls} decides the
     * action). It is held alongside any keys for the same action.
     */
    void pad(Action a, int button, boolean pressed, World.Input in) {
        press(a, -button, pressed, in); // negative: never a key code
    }

    private void press(Action a, int code, boolean pressed, World.Input in) {
        Set<Integer> keys = held.get(a);
        if (!pressed) {
            keys.remove(code);
            return;
        }
        boolean wasHeld = !keys.isEmpty();
        keys.add(code);
        if (wasHeld) return; // key repeat, or a second key for the same action
        switch (a) {
            // Latch the press itself, so a tap that starts and ends between
            // two steps still jumps (World buffers it briefly).
            case JUMP -> in.pressJump();
            case DASH -> in.pressDash();
            case SLAM -> in.pressSlam();
            case FORM -> in.pressForm();
            default -> { }
        }
    }

    private boolean isHeld(Action a) {
        return !held.get(a).isEmpty();
    }

    /** Set the held controls for the coming step. */
    void applyTo(World.Input in) {
        boolean jump = isHeld(Action.JUMP);
        in.move((isHeld(Action.RIGHT) ? 1 : 0) - (isHeld(Action.LEFT) ? 1 : 0));
        if (jump) {
            in.pressJump();
        } else {
            in.releaseJump(); // let go: a rising jump is cut short
        }
        in.holdUp(jump);                    // hold up/jump to climb a waterfall
        in.holdDown(isHeld(Action.DOWN));   // hold down to descend a waterfall
    }

    /** Let go of movement (on pausing), so nothing is stuck on when play resumes. */
    void releaseMovement() {
        for (Action a : new Action[] {Action.LEFT, Action.RIGHT, Action.JUMP, Action.DOWN}) {
            held.get(a).clear();
        }
    }

    /** Let go of everything (a new level, a retry, or the keys were rebound). */
    void clear() {
        for (Set<Integer> keys : held.values()) keys.clear();
    }
}
