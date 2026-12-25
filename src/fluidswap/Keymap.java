package fluidswap;

import java.awt.event.KeyEvent;
import java.util.EnumMap;
import java.util.Map;

/**
 * Which keys do what in a level. Each gameplay {@link Action} has up to
 * {@link #SLOTS} keys, and a key belongs to at most one action. The player
 * rebinds them on the settings screen's Controls tab; {@link Settings} saves them.
 *
 * <p>Some keys can't be bound because the game needs them for itself: Esc
 * and P (pause), Enter and R (the victory screen's button, and restarting),
 * and the audio hotkeys M, - / + and [ / ].
 */
final class Keymap extends Bindings {

    /** The gameplay controls, in the order the Controls tab lists them. */
    enum Action {
        LEFT("Move left"),
        RIGHT("Move right"),
        JUMP("Jump / swim up"),
        DOWN("Climb down"),
        DASH("Dash"),
        SLAM("Ground slam"),
        FORM("Switch form");

        final String label;

        Action(String label) {
            this.label = label;
        }
    }

    /** Keys per action. */
    static final int SLOTS = 3;

    private static final Map<Action, int[]> DEFAULTS = new EnumMap<>(Action.class);
    static {
        DEFAULTS.put(Action.LEFT, new int[] {KeyEvent.VK_A, KeyEvent.VK_LEFT, NONE});
        DEFAULTS.put(Action.RIGHT, new int[] {KeyEvent.VK_D, KeyEvent.VK_RIGHT, NONE});
        DEFAULTS.put(Action.JUMP, new int[] {KeyEvent.VK_SPACE, KeyEvent.VK_W, KeyEvent.VK_UP});
        DEFAULTS.put(Action.DOWN, new int[] {KeyEvent.VK_S, KeyEvent.VK_DOWN, NONE});
        DEFAULTS.put(Action.DASH, new int[] {KeyEvent.VK_F, NONE, NONE});
        DEFAULTS.put(Action.SLAM, new int[] {KeyEvent.VK_T, NONE, NONE});
        DEFAULTS.put(Action.FORM, new int[] {KeyEvent.VK_E, NONE, NONE});
    }

    /** The default keys. */
    Keymap() {
        super(SLOTS, DEFAULTS);
    }

    @Override boolean isReserved(int code) {
        return reserved(code);
    }

    @Override String nameOf(int code) {
        return keyName(code);
    }

    @Override String noun() {
        return "key";
    }

    /** True for keys the game keeps for itself (pause, end screens, audio). */
    static boolean reserved(int code) {
        return switch (code) {
            case KeyEvent.VK_ESCAPE, KeyEvent.VK_P, KeyEvent.VK_ENTER, KeyEvent.VK_R,
                 KeyEvent.VK_M, KeyEvent.VK_MINUS, KeyEvent.VK_SUBTRACT, KeyEvent.VK_EQUALS,
                 KeyEvent.VK_PLUS, KeyEvent.VK_ADD, KeyEvent.VK_OPEN_BRACKET,
                 KeyEvent.VK_CLOSE_BRACKET, KeyEvent.VK_F5, NONE -> true;
            default -> false;
        };
    }

    /** A short display name: arrows as ←→↑↓, otherwise the JDK's name. */
    static String keyName(int code) {
        return switch (code) {
            case KeyEvent.VK_LEFT, KeyEvent.VK_KP_LEFT -> "←";
            case KeyEvent.VK_RIGHT, KeyEvent.VK_KP_RIGHT -> "→";
            case KeyEvent.VK_UP, KeyEvent.VK_KP_UP -> "↑";
            case KeyEvent.VK_DOWN, KeyEvent.VK_KP_DOWN -> "↓";
            case NONE -> "";
            default -> KeyEvent.getKeyText(code);
        };
    }
}
