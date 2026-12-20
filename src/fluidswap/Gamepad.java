package fluidswap;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.function.Supplier;

/**
 * The first gamepad plugged in, read without any library outside the JDK:
 * <ul>
 *   <li>Linux: the kernel's joystick device, {@code /dev/input/js0..3}, read
 *       on a background thread. Xbox-style and PlayStation pads are told apart
 *       by name, so A/cross jumps on both.</li>
 *   <li>Windows: XInput (Xbox and XInput-compatible pads), through
 *       {@link NativeCall}, which needs Java 22 or newer.</li>
 *   <li>Elsewhere (macOS), or on Windows with Java 17-21: no gamepad.</li>
 * </ul>
 * A pad can be plugged in or pulled out at any time; while none is connected
 * it is looked for every {@link #RESCAN_NANOS}.
 */
final class Gamepad {

    /** A connected pad. */
    interface Device {
        /** Its state now ({@link PadState#NONE} once it has gone). */
        PadState read();
        String name();
        void close();
    }

    static final long RESCAN_NANOS = 2_000_000_000L;

    private final Supplier<Device> finder;
    private Device device;
    private long nextScan = Long.MIN_VALUE;
    private boolean changed; // connected or disconnected since the last takeChange()

    Gamepad(Supplier<Device> finder) {
        this.finder = finder;
    }

    /** The gamepad for this system (one that never connects where none is supported). */
    static Gamepad open() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (os.contains("linux")) return new Gamepad(LinuxJoystick::find);
        if (os.contains("windows")) return new Gamepad(XInput::find);
        return new Gamepad(() -> null);
    }

    /** The pad's state now, looking for one (now and then) if none is connected. */
    PadState poll() {
        long now = System.nanoTime();
        if (device == null && (nextScan == Long.MIN_VALUE || now - nextScan >= 0)) {
            nextScan = now + RESCAN_NANOS;
            device = finder.get();
            if (device != null) changed = true;
        }
        if (device == null) return PadState.NONE;
        PadState s = device.read();
        if (!s.connected()) {
            device.close();
            device = null;
            nextScan = now + RESCAN_NANOS;
            changed = true;
        }
        return s;
    }

    boolean connected() {
        return device != null;
    }

    /** The connected pad's name, or null. */
    String name() {
        return device == null ? null : device.name();
    }

    /** True once after a pad connects or disconnects. */
    boolean takeChange() {
        boolean c = changed;
        changed = false;
        return c;
    }

    // ------------------------------------------------------------------ Linux

    /**
     * A pad through the Linux joystick API. Each event is 8 bytes: a time
     * (u32), a value (s16), a type (u8: 1 button, 2 axis, | 0x80 for the
     * initial state) and the button or axis number (u8).
     */
    static final class LinuxJoystick implements Device {

        enum Layout { XBOX, PLAYSTATION }

        private final String name;
        private final Layout layout;
        private final InputStream in;
        private final boolean[] buttons = new boolean[32];
        private final int[] axes = new int[16];
        private volatile boolean gone;

        LinuxJoystick(String name, InputStream in) {
            this.name = name;
            this.layout = layoutFor(name);
            this.in = in;
        }

        /** The first readable joystick device, or null. */
        static Device find() {
            for (int i = 0; i < 4; i++) {
                Path dev = Path.of("/dev/input/js" + i);
                if (!Files.isReadable(dev)) continue;
                try {
                    String name = deviceName(i);
                    LinuxJoystick js = new LinuxJoystick(name, Files.newInputStream(dev));
                    js.start();
                    return js;
                } catch (IOException e) {
                    // Gone or not ours to read: try the next.
                }
            }
            return null;
        }

        private static String deviceName(int i) {
            try {
                return Files.readString(Path.of("/sys/class/input/js" + i + "/device/name")).trim();
            } catch (IOException e) {
                return "Gamepad";
            }
        }

        /** PlayStation pads number their face buttons differently from Xbox-style ones. */
        static Layout layoutFor(String name) {
            String n = name.toLowerCase(Locale.ROOT);
            boolean ps = n.contains("playstation") || n.contains("sony") || n.contains("dualshock")
                    || n.contains("dualsense") || n.equals("wireless controller");
            return ps ? Layout.PLAYSTATION : Layout.XBOX;
        }

        private void start() {
            Thread t = new Thread(() -> {
                byte[] ev = new byte[8];
                try {
                    while (in.readNBytes(ev, 0, 8) == 8) {
                        synchronized (this) {
                            apply(ev, buttons, axes);
                        }
                    }
                } catch (IOException e) {
                    // Unplugged.
                }
                gone = true;
            }, "fluidswap-gamepad");
            t.setDaemon(true);
            t.start();
        }

        /** Apply one joystick event to the button and axis tables. */
        static void apply(byte[] ev, boolean[] buttons, int[] axes) {
            ByteBuffer b = ByteBuffer.wrap(ev).order(ByteOrder.LITTLE_ENDIAN);
            short value = b.getShort(4);
            int type = ev[6] & 0x7f; // without the "initial state" flag
            int number = ev[7] & 0xff;
            if (type == 1 && number < buttons.length) buttons[number] = value != 0;
            if (type == 2 && number < axes.length) axes[number] = value;
        }

        @Override public PadState read() {
            if (gone) return PadState.NONE;
            synchronized (this) {
                return map(layout, buttons, axes);
            }
        }

        /** The tables as a {@link PadState}, by the driver's numbering for {@code layout}. */
        static PadState map(Layout layout, boolean[] buttons, int[] axes) {
            int m = 0;
            if (layout == Layout.PLAYSTATION) {
                // hid-playstation / hid-sony: cross, circle, triangle, square, L1, R1, L2, R2, share, options.
                if (buttons[0]) m |= PadState.A;
                if (buttons[1]) m |= PadState.B;
                if (buttons[2]) m |= PadState.Y;
                if (buttons[3]) m |= PadState.X;
                if (buttons[4]) m |= PadState.LB;
                if (buttons[5]) m |= PadState.RB;
                if (buttons[8]) m |= PadState.BACK;
                if (buttons[9]) m |= PadState.START;
            } else {
                // xpad and most others: A, B, X, Y, LB, RB, back, start (then guide, the sticks,
                // and, on pads whose D-pad is buttons, left, right, up, down).
                if (buttons[0]) m |= PadState.A;
                if (buttons[1]) m |= PadState.B;
                if (buttons[2]) m |= PadState.X;
                if (buttons[3]) m |= PadState.Y;
                if (buttons[4]) m |= PadState.LB;
                if (buttons[5]) m |= PadState.RB;
                if (buttons[6]) m |= PadState.BACK;
                if (buttons[7]) m |= PadState.START;
                if (buttons[11]) m |= PadState.DPAD_LEFT;
                if (buttons[12]) m |= PadState.DPAD_RIGHT;
                if (buttons[13]) m |= PadState.DPAD_UP;
                if (buttons[14]) m |= PadState.DPAD_DOWN;
            }
            // The D-pad as a hat: axes 6 (x) and 7 (y).
            if (axes[6] < -16384) m |= PadState.DPAD_LEFT;
            if (axes[6] > 16384) m |= PadState.DPAD_RIGHT;
            if (axes[7] < -16384) m |= PadState.DPAD_UP;
            if (axes[7] > 16384) m |= PadState.DPAD_DOWN;
            return new PadState(true, m, axes[0] / 32767.0, axes[1] / 32767.0);
        }

        @Override public String name() {
            return name;
        }

        @Override public void close() {
            try {
                in.close();
            } catch (IOException e) {
                // Already gone.
            }
        }
    }

    // ---------------------------------------------------------------- Windows

    /**
     * A pad through XInput's {@code XInputGetState(slot, &state)}: 0 when a
     * pad is in that slot. XINPUT_STATE is a packet number (u32), then the
     * buttons (u16), the triggers (u8 x2) and the sticks (s16 x4, y up).
     */
    static final class XInput implements Device {

        private static final String[] LIBRARIES = {"xinput1_4", "xinput9_1_0"};
        private static NativeCall getState;
        private static boolean looked;

        private final int slot;
        private final byte[] state = new byte[16];

        private XInput(int slot) {
            this.slot = slot;
        }

        /** The first connected XInput pad, or null (also on Java 17-21, which can't call XInput). */
        static synchronized Device find() {
            if (!looked) {
                looked = true;
                getState = NativeCall.find(LIBRARIES, "XInputGetState", 16);
                if (getState == null) {
                    System.err.println("Gamepads on Windows need Java 22 or newer (this is Java "
                            + Runtime.version().feature() + ").");
                }
            }
            if (getState == null) return null;
            byte[] probe = new byte[16];
            for (int slot = 0; slot < 4; slot++) {
                if (getState.call(slot, probe) == 0) return new XInput(slot);
            }
            return null;
        }

        @Override public PadState read() {
            return getState.call(slot, state) == 0 ? parse(state) : PadState.NONE;
        }

        /** An XINPUT_STATE as a {@link PadState}. */
        static PadState parse(byte[] s) {
            ByteBuffer b = ByteBuffer.wrap(s).order(ByteOrder.LITTLE_ENDIAN);
            int w = b.getShort(4) & 0xffff;
            int m = 0;
            if ((w & 0x0001) != 0) m |= PadState.DPAD_UP;
            if ((w & 0x0002) != 0) m |= PadState.DPAD_DOWN;
            if ((w & 0x0004) != 0) m |= PadState.DPAD_LEFT;
            if ((w & 0x0008) != 0) m |= PadState.DPAD_RIGHT;
            if ((w & 0x0010) != 0) m |= PadState.START;
            if ((w & 0x0020) != 0) m |= PadState.BACK;
            if ((w & 0x0100) != 0) m |= PadState.LB;
            if ((w & 0x0200) != 0) m |= PadState.RB;
            if ((w & 0x1000) != 0) m |= PadState.A;
            if ((w & 0x2000) != 0) m |= PadState.B;
            if ((w & 0x4000) != 0) m |= PadState.X;
            if ((w & 0x8000) != 0) m |= PadState.Y;
            double lx = b.getShort(8) / 32767.0;
            double ly = -b.getShort(10) / 32767.0; // XInput's y points up
            return new PadState(true, m, Math.max(-1, lx), Math.max(-1, Math.min(1, ly)));
        }

        @Override public String name() {
            return "Xbox controller " + (slot + 1);
        }

        @Override public void close() { }
    }
}
