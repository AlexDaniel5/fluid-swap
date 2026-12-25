package fluidswap;

import java.io.PrintStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.locks.LockSupport;

/**
 * A terminal check for a real gamepad ({@code --padcheck}): it reads the pad
 * exactly as the game does and prints, on every change, the buttons held, the
 * stick and what they would do in a level. Press each button and compare
 * what you pressed with what it prints. Runs until Ctrl+C.
 */
final class PadCheck {

    private static final String[] BUTTON_NAMES = {
        "A", "B", "X", "Y", "LB", "RB", "BACK", "START", "DPAD_UP", "DPAD_DOWN", "DPAD_LEFT", "DPAD_RIGHT",
    };
    /** A stick move smaller than this isn't worth a line of its own. */
    static final double STICK_STEP = 0.1;

    private PadCheck() {
    }

    static void run(PrintStream out) {
        out.println("Fluid Swap gamepad check (" + System.getProperty("os.name") + ", Java "
                + System.getProperty("java.version") + "). Ctrl+C to stop.");
        out.println("Waiting for a pad...");
        Gamepad pad = Gamepad.open();
        Padmap padmap = new Padmap();
        Settings.open().loadInto(padmap); // the player's own buttons
        PadState last = PadState.NONE;
        while (true) {
            PadState s = pad.poll();
            if (pad.takeChange()) {
                out.println(pad.connected() ? "Connected: " + pad.name() : "Disconnected. Waiting for a pad...");
                last = PadState.NONE;
            }
            if (s.connected() && worthPrinting(last, s)) {
                out.println(describe(s, padmap));
                last = s;
            }
            LockSupport.parkNanos(1_000_000_000L / 60);
        }
    }

    /** True when {@code now} differs from the last printed state enough to print. */
    static boolean worthPrinting(PadState last, PadState now) {
        if (last.connected() != now.connected() || last.buttons() != now.buttons()) return true;
        return Math.abs(last.lx() - now.lx()) >= STICK_STEP || Math.abs(last.ly() - now.ly()) >= STICK_STEP;
    }

    /** One line: held buttons, the stick, and the actions they drive in a level. */
    static String describe(PadState s, Padmap padmap) {
        List<String> held = new ArrayList<>();
        for (int i = 0; i < BUTTON_NAMES.length; i++) {
            if (s.has(1 << i)) held.add(BUTTON_NAMES[i]);
        }
        int all = s.buttons();
        if (s.lx() < -PadControls.PRESS) all |= PadControls.STICK_LEFT;
        if (s.lx() > PadControls.PRESS) all |= PadControls.STICK_RIGHT;
        if (s.ly() > PadControls.PRESS) all |= PadControls.STICK_DOWN;
        List<String> actions = new ArrayList<>();
        for (int bit = 1; bit <= PadControls.STICK_DOWN; bit <<= 1) {
            if ((all & bit) == 0) continue;
            String a = bit == PadState.START ? "PAUSE"
                    : padmap.actionFor(bit) == null ? null : padmap.actionFor(bit).name();
            if (a != null && !actions.contains(a)) actions.add(a);
        }
        return String.format(Locale.ROOT, "%-34s stick %+.2f %+.2f   -> %s",
                held.isEmpty() ? "(no buttons)" : String.join(" ", held), s.lx(), s.ly(),
                actions.isEmpty() ? "nothing" : String.join(", ", actions));
    }
}
