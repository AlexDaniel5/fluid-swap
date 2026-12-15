package fluidswap;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.Arrays;

/**
 * A recorded run, played back as a translucent "ghost" orb racing the player.
 *
 * <p>A ghost is the player's path sampled every {@link #SAMPLE_DT} seconds of
 * <em>level time</em> (so pauses, hit-stop and the untimed wait on the "YOU
 * DIED" screen don't skew it), with the form and whether the orb was showing
 * (not dead), plus the time each checkpoint was lit and the finishing time.
 * Playback looks up the sample at the current run's level time, so the two
 * runs start together and the ghost shows where the best run was at that
 * moment.
 *
 * <p>A ghost carries its level's {@linkplain Level#fingerprint fingerprint}:
 * after the layout changes, an old ghost is ignored rather than drifting
 * through walls that weren't there.
 */
public final class Ghost {

    /** Seconds of level time between samples (30 per second). */
    public static final double SAMPLE_DT = 1 / 30.0;

    private static final int MAGIC = 0x46534748; // "FSGH"
    private static final int VERSION = 1;
    /** Longest run kept (samples beyond it are dropped): 30 minutes. */
    static final int MAX_SAMPLES = 30 * 60 * 30;

    private static final int FIRE = 1, SHOWN = 2;

    public final long fingerprint;
    private final double time;
    private final double[] splits; // per checkpoint index, NaN if never lit
    private final short[] xs, ys;
    private final byte[] flags;

    private Ghost(long fingerprint, double time, double[] splits, short[] xs, short[] ys, byte[] flags) {
        this.fingerprint = fingerprint;
        this.time = time;
        this.splits = splits;
        this.xs = xs;
        this.ys = ys;
        this.flags = flags;
    }

    /** The finishing time of the run (seconds). */
    public double time() { return time; }

    /** Number of samples. */
    public int samples() { return xs.length; }

    /** When checkpoint {@code index} was lit in this run, or NaN if it wasn't. */
    public double split(int index) {
        return index >= 0 && index < splits.length ? splits[index] : Double.NaN;
    }

    /** Where the ghost is at level time {@code t}. */
    public record Pose(double x, double y, boolean fire, boolean shown) {}

    /**
     * The ghost at level time {@code t}: interpolated between samples, and
     * hidden before the start and once the run has finished.
     */
    public Pose at(double t) {
        if (xs.length == 0) return new Pose(0, 0, false, false);
        double f = t / SAMPLE_DT;
        if (f < 0) f = 0;
        int i = (int) Math.floor(f);
        if (i >= xs.length - 1 || t >= time) {
            int last = xs.length - 1;
            // Rest at the flag for a moment, then fade from view.
            return new Pose(xs[last], ys[last], (flags[last] & FIRE) != 0,
                    t <= time + 0.5 && (flags[last] & SHOWN) != 0);
        }
        double k = f - i;
        boolean shown = (flags[i] & SHOWN) != 0 && (flags[i + 1] & SHOWN) != 0;
        // Don't interpolate across a respawn (the jump back to a checkpoint).
        double x = shown ? xs[i] + (xs[i + 1] - xs[i]) * k : xs[i];
        double y = shown ? ys[i] + (ys[i + 1] - ys[i]) * k : ys[i];
        return new Pose(x, y, (flags[i] & FIRE) != 0, (flags[i] & SHOWN) != 0);
    }

    // ---------------------------------------------------------------- record

    /**
     * Records a run as it is played: call {@link #sample} after every world
     * step, and {@link #finish} once the flag is reached.
     */
    public static final class Recorder {
        private final long fingerprint;
        private short[] xs = new short[1024], ys = new short[1024];
        private byte[] flags = new byte[1024];
        private int n;
        private double[] splits;

        public Recorder(long fingerprint, int checkpoints) {
            this.fingerprint = fingerprint;
            this.splits = new double[checkpoints];
            Arrays.fill(splits, Double.NaN);
        }

        /** Start over (a restart). */
        public void reset() {
            n = 0;
            Arrays.fill(splits, Double.NaN);
        }

        /** Record the world as it stands after a step (samples up to its level time). */
        public void sample(World w) {
            if (w.isFinished()) return;
            Player p = w.player;
            int fl = (p.form() == Player.Form.FIRE ? FIRE : 0) | (w.isDead() ? 0 : SHOWN);
            while (n < MAX_SAMPLES && n * SAMPLE_DT <= w.levelTime() + 1e-9) {
                add(p.x(), p.y(), fl);
            }
        }

        /** Checkpoint {@code index} was lit at level time {@code t} (the first lighting counts). */
        public void split(int index, double t) {
            if (index >= 0 && index < splits.length && Double.isNaN(splits[index])) splits[index] = t;
        }

        /** The run finished in {@code time} seconds at the world's final pose: the ghost. */
        public Ghost finish(World w, double time) {
            Player p = w.player;
            int fl = (p.form() == Player.Form.FIRE ? FIRE : 0) | SHOWN;
            add(p.x(), p.y(), fl);
            return new Ghost(fingerprint, time, splits.clone(),
                    Arrays.copyOf(xs, n), Arrays.copyOf(ys, n), Arrays.copyOf(flags, n));
        }

        private void add(double x, double y, int fl) {
            if (n == xs.length) {
                int cap = n * 2;
                xs = Arrays.copyOf(xs, cap);
                ys = Arrays.copyOf(ys, cap);
                flags = Arrays.copyOf(flags, cap);
            }
            xs[n] = clampShort(x);
            ys[n] = clampShort(y);
            flags[n] = (byte) fl;
            n++;
        }

        private static short clampShort(double v) {
            return (short) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, Math.round(v)));
        }
    }

    // --------------------------------------------------------------- storage

    /** Write in the ghost file format. */
    public void write(DataOutputStream out) throws IOException {
        out.writeInt(MAGIC);
        out.writeInt(VERSION);
        out.writeLong(fingerprint);
        out.writeDouble(time);
        out.writeInt(splits.length);
        for (double s : splits) out.writeDouble(s);
        out.writeInt(xs.length);
        for (int i = 0; i < xs.length; i++) {
            out.writeShort(xs[i]);
            out.writeShort(ys[i]);
            out.writeByte(flags[i]);
        }
    }

    /** Read a ghost written by {@link #write}; throws IOException if it isn't one. */
    public static Ghost read(DataInputStream in) throws IOException {
        if (in.readInt() != MAGIC) throw new IOException("not a ghost file");
        if (in.readInt() != VERSION) throw new IOException("unknown ghost version");
        long fp = in.readLong();
        double time = in.readDouble();
        int ns = in.readInt();
        if (ns < 0 || ns > 1000) throw new IOException("bad split count");
        double[] splits = new double[ns];
        for (int i = 0; i < ns; i++) splits[i] = in.readDouble();
        int n = in.readInt();
        if (n < 1 || n > MAX_SAMPLES + 1) throw new IOException("bad sample count");
        short[] xs = new short[n], ys = new short[n];
        byte[] flags = new byte[n];
        for (int i = 0; i < n; i++) {
            xs[i] = in.readShort();
            ys[i] = in.readShort();
            flags[i] = in.readByte();
        }
        if (!(time >= 0) || Double.isInfinite(time)) throw new IOException("bad time");
        return new Ghost(fp, time, splits, xs, ys, flags);
    }
}
