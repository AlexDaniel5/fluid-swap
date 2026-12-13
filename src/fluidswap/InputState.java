package fluidswap;

import java.awt.event.KeyEvent;

/**
 * The gameplay keys: which are held, turned into {@link World.Input} calls.
 *
 * <p>Actions (jump, dash, slam, form) fire once per key press, not on key
 * repeat, and a press is passed on the moment it happens, so a tap that
 * starts and ends between two steps still counts. Held keys (move, up,
 * down) are applied to the world before every step by {@link #applyTo}.
 */
final class InputState {

    private boolean left, right, jump, down;
    private boolean dashHeld; // F is down (a dash fires once per press, not on key repeat)
    private boolean slamHeld; // T is down (likewise one slam per press)
    private boolean formHeld; // E is down (likewise one form switch per press)

    /**
     * A gameplay key went down or up; presses go straight to {@code in}.
     * Keys that aren't gameplay keys are ignored.
     */
    void key(int code, boolean pressed, World.Input in) {
        switch (code) {
            case KeyEvent.VK_LEFT, KeyEvent.VK_A -> left = pressed;
            case KeyEvent.VK_RIGHT, KeyEvent.VK_D -> right = pressed;
            case KeyEvent.VK_SPACE, KeyEvent.VK_UP, KeyEvent.VK_W -> {
                // Latch the press itself, so a tap that starts and ends
                // between two steps still jumps (World buffers it briefly).
                if (pressed && !jump) {
                    in.pressJump();
                }
                jump = pressed;
            }
            case KeyEvent.VK_DOWN, KeyEvent.VK_S -> down = pressed;
            case KeyEvent.VK_F -> {
                if (pressed && !dashHeld) {
                    in.pressDash();
                }
                dashHeld = pressed;
            }
            case KeyEvent.VK_T -> {
                if (pressed && !slamHeld) {
                    in.pressSlam();
                }
                slamHeld = pressed;
            }
            case KeyEvent.VK_E -> {
                if (pressed && !formHeld) {
                    in.pressForm();
                }
                formHeld = pressed;
            }
            default -> { }
        }
    }

    /** Set the held controls for the coming step. */
    void applyTo(World.Input in) {
        in.move((right ? 1 : 0) - (left ? 1 : 0));
        if (jump) {
            in.pressJump();
        }
        in.holdUp(jump);   // hold up/jump to climb a waterfall
        in.holdDown(down); // hold down to descend a waterfall
    }

    /** Let go of movement (on pausing), so nothing is stuck on when play resumes. */
    void releaseMovement() {
        left = right = jump = down = false;
    }

    /** Let go of everything (a new level or a retry). */
    void clear() {
        left = right = jump = down = dashHeld = slamHeld = formHeld = false;
    }
}
