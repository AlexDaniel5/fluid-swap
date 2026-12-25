package fluidswap;

import fluidswap.Keymap.Action;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * What the player has put on each gameplay {@link Action}: a few slots per
 * action, each holding a code (a key's for {@link Keymap}, a gamepad
 * button's for {@link Padmap}) or {@link #NONE}. A code does at most one thing.
 * This has the rules the two share for binding, swapping, clearing and saving.
 */
abstract class Bindings {

    /** An empty slot. */
    static final int NONE = 0;

    private final int slots;
    private final Map<Action, int[]> defaults;
    private final Map<Action, int[]> codes = new EnumMap<>(Action.class);

    /** The default bindings: {@code slots} codes for every action. */
    Bindings(int slots, Map<Action, int[]> defaults) {
        this.slots = slots;
        this.defaults = defaults;
        reset();
    }

    /** True for codes that can't be bound: the game keeps them for itself, or there's no such thing. */
    abstract boolean isReserved(int code);

    /** A short display name for a code. */
    abstract String nameOf(int code);

    /** What a code is called: "key" or "button". */
    abstract String noun();

    /** True for a slot whose code can't be changed. */
    boolean fixed(Action a, int slot) {
        return false;
    }

    /** Back to the defaults. */
    final void reset() {
        for (Action a : Action.values()) codes.put(a, defaults.get(a).clone());
    }

    /** True when every action has its default codes. */
    final boolean isDefault() {
        for (Action a : Action.values()) {
            if (!Arrays.equals(codes.get(a), defaults.get(a))) return false;
        }
        return true;
    }

    /** The code in {@code a}'s slot {@code slot}, or {@link #NONE}. */
    final int key(Action a, int slot) {
        return codes.get(a)[slot];
    }

    /** The action {@code code} is bound to, or null. */
    final Action actionFor(int code) {
        if (code == NONE) return null;
        for (Action a : Action.values()) {
            for (int k : codes.get(a)) {
                if (k == code) return a;
            }
        }
        return null;
    }

    /**
     * Put {@code code} in {@code a}'s slot {@code slot}. If another slot
     * already has that code, the two swap, so it never does two things and
     * the action it came from gets this slot's old one. Returns null on
     * success, or why it was refused.
     */
    final String bind(Action a, int slot, int code) {
        if (fixed(a, slot)) return nameOf(key(a, slot)) + " can't be changed";
        if (isReserved(code)) return nameOf(code) + " is reserved";
        int[] mine = codes.get(a);
        int old = mine[slot];
        if (old == code) return null;
        for (Action b : Action.values()) {
            int[] theirs = codes.get(b);
            for (int s = 0; s < slots; s++) {
                if (theirs[s] != code) continue;
                if (b != a && old == NONE && count(theirs) == 1) {
                    return nameOf(code) + " is the only " + noun() + " for: " + b.label;
                }
                theirs[s] = old;
            }
        }
        mine[slot] = code;
        return null;
    }

    /** Empty {@code a}'s slot {@code slot}. Refused (with why) if it's the action's last. */
    final String clear(Action a, int slot) {
        int[] mine = codes.get(a);
        if (mine[slot] == NONE) return null;
        if (fixed(a, slot)) return nameOf(mine[slot]) + " can't be changed";
        if (count(mine) == 1) return a.label + " needs a " + noun();
        mine[slot] = NONE;
        return null;
    }

    private static int count(int[] codes) {
        int n = 0;
        for (int k : codes) if (k != NONE) n++;
        return n;
    }

    /** The names of {@code a}'s codes joined with {@code sep}, e.g. "Space/W/↑". */
    final String names(Action a, String sep) {
        StringBuilder sb = new StringBuilder();
        for (int k : codes.get(a)) {
            if (k == NONE) continue;
            if (sb.length() > 0) sb.append(sep);
            sb.append(nameOf(k));
        }
        return sb.toString();
    }

    /** The name of {@code a}'s first code (it always has at least one). */
    final String firstName(Action a) {
        for (int k : codes.get(a)) if (k != NONE) return nameOf(k);
        return "";
    }

    /** The bindings as text for saving: one "ACTION=1,2,3" entry per action, joined by ';'. */
    final String encode() {
        StringBuilder sb = new StringBuilder();
        for (Action a : Action.values()) {
            if (sb.length() > 0) sb.append(';');
            sb.append(a.name()).append('=');
            int[] k = codes.get(a);
            for (int s = 0; s < slots; s++) sb.append(s > 0 ? "," : "").append(k[s]);
        }
        return sb.toString();
    }

    /**
     * Load bindings saved by {@link #encode}. Anything malformed, a reserved
     * or repeated code, or an action left with none makes it keep what it has.
     * True if the saved ones were used.
     */
    final boolean decode(String text) {
        Map<Action, int[]> read = new EnumMap<>(Action.class);
        try {
            for (String entry : text.split(";")) {
                String[] kv = entry.split("=", 2);
                String[] parts = kv[1].split(",");
                if (parts.length != slots) return false;
                int[] k = new int[slots];
                for (int s = 0; s < slots; s++) k[s] = Integer.parseInt(parts[s].trim());
                read.put(Action.valueOf(kv[0].trim()), k);
            }
        } catch (RuntimeException e) {
            return false;
        }
        if (read.size() != Action.values().length) return false;
        Set<Integer> seen = new HashSet<>();
        for (Map.Entry<Action, int[]> e : read.entrySet()) {
            int[] k = e.getValue();
            if (count(k) == 0) return false;
            for (int s = 0; s < slots; s++) {
                if (fixed(e.getKey(), s)) {
                    if (k[s] != defaults.get(e.getKey())[s]) return false;
                } else if (k[s] != NONE && (isReserved(k[s]) || !seen.add(k[s]))) {
                    return false;
                }
            }
        }
        codes.putAll(read);
        return true;
    }
}
