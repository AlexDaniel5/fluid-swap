package fluidswap;

import fluidswap.Keymap.Action;
import java.util.EnumMap;
import java.util.Map;

/**
 * Which gamepad buttons do what in a level: {@link Keymap}'s counterpart,
 * rebound on the same tab. Each action has up to {@link #SLOTS} buttons. The
 * stick always moves (it is the first slot of left, right and down, and can't
 * be changed), and Start always pauses.
 *
 * <p>The codes are {@link PadState}'s button bits, and {@link PadControls}'
 * for the stick's directions. What the buttons do in the menus is fixed.
 */
final class Padmap extends Bindings {

    /** Buttons per action. */
    static final int SLOTS = 2;

    private static final Map<Action, int[]> DEFAULTS = new EnumMap<>(Map.of(
            Action.LEFT, new int[] {PadControls.STICK_LEFT, PadState.DPAD_LEFT},
            Action.RIGHT, new int[] {PadControls.STICK_RIGHT, PadState.DPAD_RIGHT},
            Action.DOWN, new int[] {PadControls.STICK_DOWN, PadState.DPAD_DOWN},
            Action.JUMP, new int[] {PadState.A, PadState.DPAD_UP},
            Action.DASH, new int[] {PadState.X, PadState.RB},
            Action.SLAM, new int[] {PadState.B, NONE},
            Action.FORM, new int[] {PadState.Y, PadState.LB}));

    /** The default buttons. */
    Padmap() {
        super(SLOTS, DEFAULTS);
    }

    @Override boolean fixed(Action a, int slot) {
        return slot == 0 && (a == Action.LEFT || a == Action.RIGHT || a == Action.DOWN);
    }

    /** Only the pad's own buttons can be bound, and not Start. */
    @Override boolean isReserved(int code) {
        return Integer.bitCount(code) != 1 || code > PadState.DPAD_RIGHT || code == PadState.START;
    }

    @Override String noun() {
        return "button";
    }

    @Override String nameOf(int code) {
        return switch (code) {
            case PadState.A -> "A";
            case PadState.B -> "B";
            case PadState.X -> "X";
            case PadState.Y -> "Y";
            case PadState.LB -> "LB";
            case PadState.RB -> "RB";
            case PadState.BACK -> "Back";
            case PadState.START -> "Start";
            case PadState.DPAD_UP -> "D-pad ↑";
            case PadState.DPAD_DOWN -> "D-pad ↓";
            case PadState.DPAD_LEFT -> "D-pad ←";
            case PadState.DPAD_RIGHT -> "D-pad →";
            case PadControls.STICK_LEFT -> "Stick ←";
            case PadControls.STICK_RIGHT -> "Stick →";
            case PadControls.STICK_DOWN -> "Stick ↓";
            case PadControls.STICK_UP -> "Stick ↑";
            default -> "";
        };
    }
}
