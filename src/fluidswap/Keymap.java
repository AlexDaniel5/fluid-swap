package fluidswap;

import java.awt.event.KeyEvent;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.Map;

/**
 * Which keys do what in a level. Each gameplay {@link Action} has up to
 * {@link #SLOTS} keys, and a key belongs to at most one action. The player
 * rebinds them on the Controls screen; {@link Settings} saves them.
 *
 * <p>Some keys can't be bound because the game needs them for itself: Esc
 * and P (pause), Enter and R (the end-screen buttons), and the audio
 * hotkeys M, - / + and [ / ].
 */
final class Keymap {

    /** The gameplay controls, in the order the Controls screen lists them. */
    enum Action {
        LEFT("Move left"),
        RIGHT("Move right"),
        JUMP("Jump / swim / climb up"),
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
    /** An empty slot. */
    static final int NONE = KeyEvent.VK_UNDEFINED;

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

    private final Map<Action, int[]> keys = new EnumMap<>(Action.class);

    /** The default keys. */
    Keymap() {
        reset();
    }

    /** Back to the default keys. */
    void reset() {
        for (Action a : Action.values()) keys.put(a, DEFAULTS.get(a).clone());
    }

    /** True when every action has its default keys. */
    boolean isDefault() {
        for (Action a : Action.values()) {
            if (!Arrays.equals(keys.get(a), DEFAULTS.get(a))) return false;
        }
        return true;
    }

    /** The key in {@code a}'s slot {@code slot}, or {@link #NONE}. */
    int key(Action a, int slot) {
        return keys.get(a)[slot];
    }

    /** The action {@code code} is bound to, or null. */
    Action actionFor(int code) {
        if (code == NONE) return null;
        for (Action a : Action.values()) {
            for (int k : keys.get(a)) {
                if (k == code) return a;
            }
        }
        return null;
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

    /**
     * Put {@code code} in {@code a}'s slot {@code slot}. If another slot
     * already has that key, the two swap, so a key never does two things and
     * the action it came from gets this slot's old key. Returns null on
     * success, or why it was refused.
     */
    String bind(Action a, int slot, int code) {
        if (reserved(code)) return keyName(code) + " IS RESERVED";
        int[] mine = keys.get(a);
        int old = mine[slot];
        if (old == code) return null;
        for (Action b : Action.values()) {
            int[] theirs = keys.get(b);
            for (int s = 0; s < SLOTS; s++) {
                if (theirs[s] != code) continue;
                if (b != a && old == NONE && count(b) == 1) {
                    return keyName(code) + " IS " + b.label.toUpperCase() + "'S ONLY KEY";
                }
                theirs[s] = old;
            }
        }
        mine[slot] = code;
        return null;
    }

    /** Empty {@code a}'s slot {@code slot}. Refused (with why) if it's the action's last key. */
    String clear(Action a, int slot) {
        int[] mine = keys.get(a);
        if (mine[slot] == NONE) return null;
        if (count(a) == 1) return a.label.toUpperCase() + " NEEDS A KEY";
        mine[slot] = NONE;
        return null;
    }

    private int count(Action a) {
        int n = 0;
        for (int k : keys.get(a)) if (k != NONE) n++;
        return n;
    }

    /** {@code a}'s keys joined with {@code sep}, e.g. "Space/W/↑". */
    String names(Action a, String sep) {
        StringBuilder sb = new StringBuilder();
        for (int k : keys.get(a)) {
            if (k == NONE) continue;
            if (sb.length() > 0) sb.append(sep);
            sb.append(keyName(k));
        }
        return sb.toString();
    }

    /** The movement keys as pairs, e.g. "A/D or ←/→". */
    String moveNames() {
        StringBuilder sb = new StringBuilder();
        int[] l = keys.get(Action.LEFT), r = keys.get(Action.RIGHT);
        for (int s = 0; s < SLOTS; s++) {
            if (l[s] == NONE && r[s] == NONE) continue;
            if (sb.length() > 0) sb.append(" or ");
            sb.append(l[s] == NONE ? "-" : keyName(l[s])).append('/').append(r[s] == NONE ? "-" : keyName(r[s]));
        }
        return sb.toString();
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

    /** The map as text for saving: one "ACTION=k1,k2,k3" entry per action, joined by ';'. */
    String encode() {
        StringBuilder sb = new StringBuilder();
        for (Action a : Action.values()) {
            if (sb.length() > 0) sb.append(';');
            int[] k = keys.get(a);
            sb.append(a.name()).append('=').append(k[0]).append(',').append(k[1]).append(',').append(k[2]);
        }
        return sb.toString();
    }

    /**
     * Load a map saved by {@link #encode}. Anything malformed, a reserved or
     * repeated key, or an action left with no key makes it keep the defaults.
     * True if the saved map was used.
     */
    boolean decode(String text) {
        Map<Action, int[]> read = new EnumMap<>(Action.class);
        try {
            for (String entry : text.split(";")) {
                String[] kv = entry.split("=", 2);
                Action a = Action.valueOf(kv[0].trim());
                String[] parts = kv[1].split(",");
                if (parts.length != SLOTS) return false;
                int[] k = new int[SLOTS];
                for (int s = 0; s < SLOTS; s++) k[s] = Integer.parseInt(parts[s].trim());
                read.put(a, k);
            }
        } catch (RuntimeException e) {
            return false;
        }
        if (read.size() != Action.values().length) return false;
        java.util.Set<Integer> seen = new java.util.HashSet<>();
        for (int[] k : read.values()) {
            int n = 0;
            for (int code : k) {
                if (code == NONE) continue;
                if (reserved(code) || !seen.add(code)) return false;
                n++;
            }
            if (n == 0) return false;
        }
        keys.clear();
        keys.putAll(read);
        return true;
    }
}
