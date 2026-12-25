package fluidswap;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * A place in a level where a tip shows: the HUD draws its text for as long as
 * the player is in it. It has no effect on play, and isn't part of the
 * level's layout (see {@link Level#fingerprint}), so tips can be added and
 * reworded without touching anyone's records.
 *
 * <p>A control in braces, as in <code>{jump} Jump, then {dash} dash</code>,
 * shows as the key (or gamepad button) it is on. The names are in
 * {@link #CONTROLS}.
 */
public final class HintZone extends Rect {

    /** What can be in braces, and the action each is. */
    private static final List<String> CONTROLS = List.of("left", "right", "jump", "down", "dash", "slam", "switch");

    /** A piece of a tip: some words, or (with {@code action} set) a control's key. */
    record Part(String words, Keymap.Action action) {}

    public final String text;
    private final List<Part> parts;

    /** @throws IllegalArgumentException if {@code text} is empty or names a control there isn't */
    public HintZone(double x, double y, double width, double height, String text) {
        super(x, y, width, height);
        this.text = text;
        this.parts = split(text);
    }

    /** The text's words and keys, in order. */
    List<Part> parts() {
        return parts;
    }

    private static List<Part> split(String text) {
        List<Part> out = new ArrayList<>();
        int at = 0;
        while (at < text.length()) {
            int open = text.indexOf('{', at);
            String words = (open < 0 ? text.substring(at) : text.substring(at, open)).strip();
            if (!words.isEmpty()) out.add(new Part(words, null));
            if (open < 0) break;
            int close = text.indexOf('}', open);
            if (close < 0) throw new IllegalArgumentException("a hint's '{' has no '}'");
            String name = text.substring(open + 1, close).strip().toLowerCase(Locale.ROOT);
            int i = CONTROLS.indexOf(name);
            if (i < 0) throw new IllegalArgumentException("'{" + name + "}' isn't a control (" + String.join(", ", CONTROLS) + ")");
            out.add(new Part("", Keymap.Action.values()[i]));
            at = close + 1;
        }
        if (out.isEmpty()) throw new IllegalArgumentException("a hint needs some text");
        return List.copyOf(out);
    }
}
