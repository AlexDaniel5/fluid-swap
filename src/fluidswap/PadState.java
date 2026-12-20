package fluidswap;

/**
 * A gamepad's state at one moment, in Xbox terms whatever the pad: the face
 * buttons A B X Y (on a PlayStation pad: cross, circle, square, triangle),
 * the bumpers, Back and Start, the D-pad, and the left stick.
 *
 * @param connected false when no pad is plugged in (then nothing is held)
 * @param buttons   the held buttons, a mask of the constants below
 * @param lx        left stick, -1 (left) .. 1 (right)
 * @param ly        left stick, -1 (up) .. 1 (down)
 */
record PadState(boolean connected, int buttons, double lx, double ly) {

    static final int A = 1, B = 1 << 1, X = 1 << 2, Y = 1 << 3;
    static final int LB = 1 << 4, RB = 1 << 5, BACK = 1 << 6, START = 1 << 7;
    static final int DPAD_UP = 1 << 8, DPAD_DOWN = 1 << 9, DPAD_LEFT = 1 << 10, DPAD_RIGHT = 1 << 11;

    /** No pad. */
    static final PadState NONE = new PadState(false, 0, 0, 0);

    boolean has(int button) {
        return (buttons & button) != 0;
    }
}
