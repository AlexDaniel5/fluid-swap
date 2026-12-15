import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.util.Random;
import javax.sound.sampled.AudioFileFormat;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;

/**
 * Synthesizes every Fluid Swap sound effect from scratch and writes them as
 * 16-bit mono 44.1 kHz WAVs. Nothing is sampled from anywhere: each sound is
 * built from sine partials, filtered noise and synthetic bubbles, so the
 * assets are original and can be regenerated exactly (fixed seeds).
 *
 * Run from the project root (single-file source launch, JDK 11+):
 *   java tools/SfxGen.java            -> writes assets/sfx/*.wav
 *   java tools/SfxGen.java some/dir   -> writes there instead
 *
 * Sound palette, matching the pale "white palace" art: glassy bell partials
 * and soft reverb for anything magical/UI, water built from bubble chirps,
 * a breathy void-whoosh for the dash, and marble knocks for impacts.
 */
public final class SfxGen {

    static final int SR = 44100;
    static Random rng = new Random(1);

    /** A function of time (seconds). */
    interface F { double at(double t); }

    static F c(double v) { return t -> v; }

    /** Exponential glide from a to b over dur, holding b afterwards. */
    static F glide(double a, double b, double dur) {
        return t -> t >= dur ? b : a * Math.pow(b / a, t / dur);
    }

    /** Linear attack then exponential decay with time constant tau. */
    static F ad(double attack, double tau) {
        return t -> t < attack ? t / attack : Math.exp(-(t - attack) / tau);
    }

    static double[] buf(double secs) { return new double[(int) (secs * SR)]; }

    // ------------------------------------------------------------ primitives

    /** Add a sine whose frequency and amplitude follow the given curves. */
    static void sine(double[] out, double start, double dur, F freq, F amp) {
        int s0 = (int) (start * SR), n = (int) (dur * SR);
        double ph = 0; // phase 0: clean onsets
        for (int i = 0; i < n && s0 + i < out.length; i++) {
            double t = i / (double) SR;
            ph += 2 * Math.PI * freq.at(t) / SR;
            out[s0 + i] += Math.sin(ph) * amp.at(t);
        }
    }

    /** Add a triangle wave (softer than a saw, a bit brighter than a sine). */
    static void tri(double[] out, double start, double dur, F freq, F amp) {
        int s0 = (int) (start * SR), n = (int) (dur * SR);
        double ph = 0;
        for (int i = 0; i < n && s0 + i < out.length; i++) {
            double t = i / (double) SR;
            ph += freq.at(t) / SR;
            double x = ph - Math.floor(ph);
            out[s0 + i] += (4 * Math.abs(x - 0.5) - 1) * amp.at(t);
        }
    }

    /**
     * Add white noise through a state-variable band-pass whose centre follows
     * {@code fc}; {@code q} is the damping (small = narrow/ringing).
     */
    static void bandNoise(double[] out, double start, double dur, F fc, double damp, F amp) {
        int s0 = (int) (start * SR), n = (int) (dur * SR);
        double low = 0, band = 0;
        for (int i = 0; i < n && s0 + i < out.length; i++) {
            double t = i / (double) SR;
            double f = 2 * Math.sin(Math.PI * Math.min(fc.at(t), SR / 6.5) / SR);
            double in = rng.nextDouble() * 2 - 1;
            low += f * band;
            double high = in - low - damp * band;
            band += f * high;
            out[s0 + i] += band * amp.at(t);
        }
    }

    /** Add white noise through a one-pole low-pass (cutoff follows fc). */
    static void lowNoise(double[] out, double start, double dur, F fc, F amp) {
        int s0 = (int) (start * SR), n = (int) (dur * SR);
        double y = 0;
        for (int i = 0; i < n && s0 + i < out.length; i++) {
            double t = i / (double) SR;
            double a = 1 - Math.exp(-2 * Math.PI * fc.at(t) / SR);
            y += a * ((rng.nextDouble() * 2 - 1) - y);
            out[s0 + i] += y * amp.at(t) * 2.5;
        }
    }

    /** Add white noise through a one-pole high-pass (hiss, steam, sizzle). */
    static void highNoise(double[] out, double start, double dur, double fc, F amp) {
        int s0 = (int) (start * SR), n = (int) (dur * SR);
        double a = Math.exp(-2 * Math.PI * fc / SR), prevIn = 0, y = 0;
        for (int i = 0; i < n && s0 + i < out.length; i++) {
            double t = i / (double) SR;
            double in = rng.nextDouble() * 2 - 1;
            y = a * (y + in - prevIn);
            prevIn = in;
            out[s0 + i] += y * amp.at(t);
        }
    }

    /**
     * A single synthetic bubble: a sine whose pitch rises as it decays (the
     * classic air-bubble "bloop"). Decay rate follows the bubble's size.
     */
    static void bubble(double[] out, double start, double f0, double amp, double rise) {
        double d = 0.13 * f0 + 0.0072 * Math.pow(f0, 1.5); // damping, 1/s
        double dur = Math.min(0.25, 6.0 / d);
        sine(out, start, dur, t -> f0 * (1 + rise * d * t), t -> amp * Math.exp(-d * t)
                * Math.min(1, t * SR / 40.0)); // 40-sample attack: no click
    }

    /** Tiny broadband click (grit, crackle, marble chips). */
    static void click(double[] out, double start, double amp, double lenMs) {
        int s0 = (int) (start * SR), n = (int) (lenMs / 1000 * SR);
        double prev = 0;
        for (int i = 0; i < n && s0 + i < out.length; i++) {
            double in = rng.nextDouble() * 2 - 1;
            double v = in - prev; // differentiated: bright
            prev = in;
            out[s0 + i] += v * amp * (1 - i / (double) n);
        }
    }

    /** A resonant knock: a short damped sine burst (marble chip, pebble). */
    static void knock(double[] out, double start, double freq, double amp, double tau) {
        sine(out, start, tau * 6, c(freq), t -> amp * Math.exp(-t / tau) * Math.min(1, t * SR / 8.0));
        click(out, start, amp * 0.4, 1.5);
    }

    /**
     * A glassy bell note: a few slightly inharmonic partials, the higher ones
     * dying faster, with a soft attack.
     */
    static void bell(double[] out, double start, double freq, double amp, double tau) {
        double[][] partials = {{1, 1.0, 1.0}, {2.0, 0.45, 0.6}, {2.76, 0.28, 0.4},
                               {4.07, 0.12, 0.25}, {5.4, 0.06, 0.18}};
        for (double[] p : partials) {
            double ptau = tau * p[2];
            sine(out, start, Math.min(ptau * 6, 4), c(freq * p[0]),
                    t -> amp * p[1] * Math.exp(-t / ptau) * Math.min(1, t / 0.004));
        }
    }

    /** Deep, slow tolling bell (inharmonic church-bell ratios). */
    static void toll(double[] out, double start, double freq, double amp, double tau) {
        double[][] partials = {{0.5, 0.55, 1.4}, {1, 1.0, 1.0}, {1.19, 0.5, 0.7}, {1.56, 0.35, 0.55},
                               {2.0, 0.4, 0.5}, {2.51, 0.18, 0.35}, {2.66, 0.15, 0.3}, {3.01, 0.12, 0.25},
                               {4.07, 0.06, 0.15}};
        for (double[] p : partials) {
            double ptau = tau * p[2];
            sine(out, start, Math.min(ptau * 5, 6), c(freq * p[0]),
                    t -> amp * p[1] * Math.exp(-t / ptau) * Math.min(1, t / 0.006));
        }
    }

    /** Small Schroeder reverb (4 combs + 2 all-passes), mixed in. */
    static double[] reverb(double[] x, double mix, double room, double tailSecs) {
        double[] y = new double[x.length + (int) (tailSecs * SR)];
        int[] combs = {1557, 1617, 1491, 1422};
        int[] aps = {225, 556};
        double[] wet = new double[y.length];
        for (int cd : combs) {
            int d = (int) (cd * room);
            double[] line = new double[d];
            int p = 0;
            double lp = 0;
            for (int i = 0; i < y.length; i++) {
                double in = i < x.length ? x[i] : 0;
                double outv = line[p];
                lp = outv * 0.7 + lp * 0.3; // damping: duller tail
                line[p] = in + lp * 0.84;
                p = (p + 1) % d;
                wet[i] += outv * 0.25;
            }
        }
        for (int ad : aps) {
            double[] line = new double[ad];
            int p = 0;
            for (int i = 0; i < y.length; i++) {
                double bufv = line[p];
                double outv = -wet[i] + bufv;
                line[p] = wet[i] + bufv * 0.5;
                p = (p + 1) % ad;
                wet[i] = outv;
            }
        }
        for (int i = 0; i < y.length; i++) {
            y[i] = (i < x.length ? x[i] : 0) + wet[i] * mix;
        }
        return y;
    }

    /** Fade the last {@code ms} to silence and remove any DC offset. */
    static double[] finish(double[] x, double fadeMs) {
        double mean = 0;
        for (double v : x) mean += v;
        mean /= Math.max(1, x.length);
        int n = (int) (fadeMs / 1000 * SR);
        for (int i = 0; i < x.length; i++) {
            x[i] -= mean;
            int fromEnd = x.length - 1 - i;
            if (fromEnd < n) x[i] *= fromEnd / (double) n;
        }
        // 2 ms fade-in so nothing starts with a click.
        int in = (int) (0.002 * SR);
        for (int i = 0; i < Math.min(in, x.length); i++) x[i] *= i / (double) in;
        return x;
    }

    static void normalize(double[] x, double peak) {
        double m = 1e-9;
        for (double v : x) m = Math.max(m, Math.abs(v));
        for (int i = 0; i < x.length; i++) x[i] *= peak / m;
    }

    static String outDir = "assets/sfx";

    static void write(String name, double[] x, double peak) throws IOException {
        normalize(x, peak);
        byte[] b = new byte[x.length * 2];
        for (int i = 0; i < x.length; i++) {
            int v = (int) Math.round(Math.max(-1, Math.min(1, x[i])) * 32767);
            b[2 * i] = (byte) v;
            b[2 * i + 1] = (byte) (v >> 8);
        }
        AudioFormat fmt = new AudioFormat(SR, 16, 1, true, false);
        try (AudioInputStream in = new AudioInputStream(new ByteArrayInputStream(b), fmt, x.length)) {
            File f = new File(outDir, name + ".wav");
            AudioSystem.write(in, AudioFileFormat.Type.WAVE, f);
        }
        double rms = 0;
        for (double v : x) rms += v * v;
        rms = Math.sqrt(rms / Math.max(1, x.length));
        System.out.printf("  %-22s %5.2fs  rms %.3f%n", name + ".wav", x.length / (double) SR, rms);
    }

    // ----------------------------------------------------------------- sounds

    /** Water-ball hop: a bright bubble "bloop" with a breath of air. */
    static double[] jumpWater(double f0) {
        double[] x = buf(0.2);
        bubble(x, 0, f0, 1.0, 0.11);
        bubble(x, 0.022, f0 * 1.6, 0.35, 0.1);
        bandNoise(x, 0, 0.08, c(2600), 0.9, ad(0.004, 0.025));
        return finish(x, 30);
    }

    /** Fireball hop: a quick flame "fwip" with a couple of crackles. */
    static double[] jumpFire(double base) {
        double[] x = buf(0.2);
        bandNoise(x, 0, 0.16, glide(base, base * 4, 0.12), 0.5, ad(0.012, 0.045));
        sine(x, 0, 0.12, glide(170, 260, 0.1), ad(0.004, 0.04));
        for (int i = 0; i < 4; i++) click(x, 0.01 + rng.nextDouble() * 0.1, 0.35, 1.2);
        return finish(x, 30);
    }

    /** Soft landing: a muffled marble tap. */
    static double[] land() {
        double[] x = buf(0.14);
        sine(x, 0, 0.12, glide(160, 70, 0.06), ad(0.002, 0.03));
        lowNoise(x, 0, 0.06, c(900), ad(0.001, 0.015));
        knock(x, 0, 1900, 0.06, 0.01);
        return finish(x, 30);
    }

    /** Dash: a breathy void whoosh with a dark, slightly dissonant undertone. */
    static double[] dash() {
        double[] x = buf(0.32);
        double d = 0.26;
        F sweep = t -> {
            double u = Math.min(1, t / d);
            return u < 0.35 ? 350 * Math.pow(2200 / 350.0, u / 0.35)
                            : 2200 * Math.pow(500 / 2200.0, (u - 0.35) / 0.65);
        };
        F env = t -> t < 0.03 ? t / 0.03 : Math.max(0, Math.pow(1 - (t - 0.03) / (d - 0.03), 1.6));
        bandNoise(x, 0, d, sweep, 0.6, env);
        sine(x, 0, 0.25, glide(90, 50, 0.2), t -> 0.35 * env.at(t));
        sine(x, 0, 0.22, c(220), t -> 0.06 * env.at(t));
        sine(x, 0, 0.22, c(233), t -> 0.06 * env.at(t));
        return finish(x, 40);
    }

    /** Slam wind-up: a falling whoosh that drives downward. */
    static double[] slamStart() {
        double[] x = buf(0.24);
        F env = t -> t < 0.02 ? t / 0.02 : Math.max(0, 1 - (t - 0.02) / 0.2);
        bandNoise(x, 0, 0.22, glide(2600, 380, 0.18), 0.55, env);
        sine(x, 0, 0.22, glide(560, 130, 0.18), t -> 0.3 * env.at(t));
        return finish(x, 30);
    }

    /** Slam on stone: a heavy thud, a crack, a ringing of marble, then dust. */
    static double[] slamImpact() {
        double[] x = buf(0.5);
        sine(x, 0, 0.45, glide(120, 38, 0.15), ad(0.002, 0.11));
        click(x, 0, 0.9, 5);
        lowNoise(x, 0, 0.35, glide(2400, 400, 0.3), ad(0.002, 0.09));
        for (double f : new double[] {1870, 2930, 4410}) {
            sine(x, 0, 0.3, c(f), ad(0.002, 0.06 * 1870 / f));
        }
        for (double[] p : new double[][] {{0.03, 2400}, {0.06, 3100}, {0.1, 2000}}) {
            knock(x, p[0], p[1], 0.12, 0.012); // a few chips skittering
        }
        return finish(reverb(x, 0.12, 0.8, 0.2), 60);
    }

    /** Slam on a pool floor: a muffled thump and a churn of bubbles. */
    static double[] slamImpactWater() {
        double[] x = buf(0.55);
        sine(x, 0, 0.35, glide(95, 45, 0.15), ad(0.004, 0.09));
        lowNoise(x, 0, 0.25, c(500), ad(0.004, 0.06));
        for (int i = 0; i < 9; i++) {
            bubble(x, 0.02 + rng.nextDouble() * 0.3, 300 + rng.nextDouble() * 700, 0.25, 0.1);
        }
        return finish(x, 60);
    }

    /** A cracked slab bursting: a deep crunch and a rain of marble chunks. */
    static double[] blockBreak() {
        double[] x = buf(1.0);
        sine(x, 0, 0.5, glide(110, 35, 0.2), ad(0.002, 0.14));
        click(x, 0, 1.0, 8);
        lowNoise(x, 0, 0.7, glide(3000, 250, 0.5), ad(0.002, 0.16));
        lowNoise(x, 0, 0.9, c(280), ad(0.02, 0.28));
        for (int i = 0; i < 34; i++) {
            double t = Math.pow(rng.nextDouble(), 1.6) * 0.75; // dense early, sparse late
            double a = 0.35 * (1 - t / 0.85) * (0.5 + rng.nextDouble() * 0.5);
            knock(x, 0.01 + t, 900 + rng.nextDouble() * 2800, a, 0.006 + rng.nextDouble() * 0.018);
        }
        return finish(reverb(x, 0.18, 0.9, 0.3), 120);
    }

    /** Leaving the water: a bright spray, bubbles, and droplets pattering back. */
    static double[] splashOut() {
        double[] x = buf(0.65);
        bandNoise(x, 0, 0.35, glide(3600, 1400, 0.25), 0.7, ad(0.005, 0.08));
        for (int i = 0; i < 8; i++) {
            bubble(x, rng.nextDouble() * 0.18, 600 + rng.nextDouble() * 1200, 0.35, 0.12);
        }
        for (int i = 0; i < 7; i++) { // droplets falling back in
            bubble(x, 0.2 + rng.nextDouble() * 0.3, 1400 + rng.nextDouble() * 1200, 0.18, 0.15);
        }
        return finish(x, 60);
    }

    /** Diving into water: a deep "plunk" and a short fizz of bubbles. */
    static double[] splashIn() {
        double[] x = buf(0.5);
        bubble(x, 0, 240, 1.0, 0.16);
        lowNoise(x, 0, 0.12, c(2500), ad(0.002, 0.04));
        for (int i = 0; i < 6; i++) {
            bubble(x, 0.05 + rng.nextDouble() * 0.25, 500 + rng.nextDouble() * 900, 0.25, 0.1);
        }
        return finish(x, 60);
    }

    /** Sinking into lava: a thick gloop with a bed of crackle. */
    static double[] lavaIn() {
        double[] x = buf(0.6);
        bubble(x, 0, 130, 1.0, 0.09);
        bubble(x, 0.12, 180, 0.5, 0.09);
        lowNoise(x, 0, 0.4, c(600), ad(0.01, 0.13));
        for (int i = 0; i < 22; i++) {
            click(x, rng.nextDouble() * 0.45, 0.12 + rng.nextDouble() * 0.15, 0.8);
        }
        return finish(x, 80);
    }

    /** Catching hold of a waterfall: a soft spray. */
    static double[] waterfallGrab() {
        double[] x = buf(0.3);
        bandNoise(x, 0, 0.25, glide(4200, 2000, 0.2), 0.8, ad(0.006, 0.06));
        for (int i = 0; i < 3; i++) {
            bubble(x, rng.nextDouble() * 0.08, 900 + rng.nextDouble() * 900, 0.3, 0.12);
        }
        return finish(x, 40);
    }

    /** Clinging to a waterfall: a seamless 2 s loop of rushing water. */
    static double[] waterfallLoop() {
        double len = 2.0, xf = 0.25;
        double[] x = buf(len + xf);
        bandNoise(x, 0, len + xf, c(1100), 1.3, c(0.6));
        lowNoise(x, 0, len + xf, c(450), c(0.35));
        for (int i = 0; i < 18; i++) {
            bubble(x, rng.nextDouble() * (len + xf - 0.1), 700 + rng.nextDouble() * 1500, 0.12, 0.12);
        }
        // Gentle swell: whole cycles over the loop so it wraps cleanly.
        for (int i = 0; i < x.length; i++) {
            x[i] *= 0.85 + 0.15 * Math.sin(2 * Math.PI * i / (len * SR));
        }
        // Equal-power crossfade of the overhang into the head -> seamless loop.
        int n = (int) (len * SR), m = (int) (xf * SR);
        double[] y = new double[n];
        System.arraycopy(x, 0, y, 0, n);
        for (int i = 0; i < m; i++) {
            double u = i / (double) m;
            y[i] = x[i] * Math.sin(u * Math.PI / 2) + x[n + i] * Math.cos(u * Math.PI / 2);
        }
        double mean = 0;
        for (double v : y) mean += v;
        mean /= n;
        for (int i = 0; i < n; i++) y[i] -= mean;
        return y;
    }

    /** Becoming the fireball: an ignition "fwoomp" and crackling. */
    static double[] formFire() {
        double[] x = buf(0.65);
        lowNoise(x, 0, 0.55, glide(250, 4500, 0.25), ad(0.03, 0.16));
        sine(x, 0, 0.4, glide(70, 120, 0.2), ad(0.02, 0.14));
        for (int i = 0; i < 16; i++) {
            click(x, 0.05 + rng.nextDouble() * 0.45, 0.2 + rng.nextDouble() * 0.2, 1.0);
        }
        return finish(reverb(x, 0.12, 0.7, 0.15), 60);
    }

    /** Becoming the water ball: a cool glassy fall and a rising run of bubbles. */
    static double[] formWater() {
        double[] x = buf(0.6);
        sine(x, 0, 0.35, glide(1760, 880, 0.25), ad(0.005, 0.12));
        sine(x, 0, 0.35, glide(2637, 1318, 0.25), t -> 0.5 * Math.exp(-t / 0.08));
        highNoise(x, 0, 0.18, 3000, ad(0.005, 0.05)); // last hiss of the flame
        for (int i = 0; i < 6; i++) {
            bubble(x, 0.06 + i * 0.035, 450 + i * 160, 0.55, 0.11);
        }
        return finish(reverb(x, 0.25, 0.8, 0.25), 60);
    }

    /** Falling into the pit: a long sinking glide swallowed by the void. */
    static double[] deathPit() {
        double[] x = buf(1.1);
        F pitch = t -> 520 * Math.pow(70 / 520.0, Math.min(1, t / 0.9))
                * (1 + 0.025 * Math.min(1, t / 0.5) * Math.sin(2 * Math.PI * 6 * t));
        F env = t -> (t < 0.02 ? t / 0.02 : 1) * Math.max(0, 1 - Math.pow(t / 1.0, 2));
        sine(x, 0, 1.0, pitch, t -> 0.6 * env.at(t));
        tri(x, 0, 1.0, t -> pitch.at(t) / 2, t -> 0.2 * env.at(t));
        bandNoise(x, 0, 1.0, glide(700, 180, 0.9), 0.8, t -> 0.25 * env.at(t));
        return finish(reverb(x, 0.3, 1.0, 0.4), 150);
    }

    /** Pricked by an urchin: a sharp prick and a sour, dissonant stab. */
    static double[] deathUrchin() {
        double[] x = buf(0.5);
        click(x, 0, 1.0, 2.5);
        sine(x, 0, 0.12, glide(3400, 2500, 0.05), ad(0.001, 0.025));
        tri(x, 0.005, 0.45, c(311), ad(0.004, 0.14));
        tri(x, 0.005, 0.45, c(330), ad(0.004, 0.14));
        sine(x, 0.005, 0.45, c(155), ad(0.004, 0.18));
        return finish(reverb(x, 0.2, 0.9, 0.3), 80);
    }

    /** "YOU DIED": a low, slow toll. */
    static double[] diedToll() {
        double[] x = buf(3.0);
        toll(x, 0, 98, 1.0, 1.1);
        return finish(reverb(x, 0.35, 1.1, 0.6), 400);
    }

    /** Fireball doused by water: a hiss of steam with a soft "pff". */
    static double[] deathDouse() {
        double[] x = buf(0.95);
        highNoise(x, 0, 0.9, 2200, ad(0.012, 0.3));
        bandNoise(x, 0, 0.6, glide(5000, 2500, 0.5), 0.9, t -> 0.4 * Math.exp(-t / 0.2));
        sine(x, 0, 0.15, glide(130, 55, 0.08), ad(0.002, 0.05));
        for (int i = 0; i < 6; i++) {
            bubble(x, 0.05 + rng.nextDouble() * 0.4, 500 + rng.nextDouble() * 800, 0.2, 0.1);
        }
        return finish(x, 150);
    }

    /** Water ball boiled by lava: a furious sizzle and a rising boil. */
    static double[] deathBoil() {
        double[] x = buf(0.95);
        highNoise(x, 0, 0.85, 3500, ad(0.01, 0.35));
        for (int i = 0; i < 160; i++) {
            double t = rng.nextDouble() * 0.8;
            click(x, t, (0.15 + rng.nextDouble() * 0.25) * Math.exp(-t / 0.4), 0.6);
        }
        for (int i = 0; i < 10; i++) {
            double t = 0.03 + i * 0.06;
            bubble(x, t, 300 + i * 110 + rng.nextDouble() * 80, 0.35 * Math.exp(-t / 0.5), 0.12);
        }
        return finish(x, 150);
    }

    /** Respawn / level start: a soft upward shimmer as the orb reforms. */
    static double[] respawn() {
        double[] x = buf(0.9);
        double[] notes = {659.3, 830.6, 987.8, 1318.5}; // E5 G#5 B5 E6
        for (int i = 0; i < notes.length; i++) {
            bell(x, 0.03 + i * 0.065, notes[i], 0.35, 0.22);
        }
        bandNoise(x, 0, 0.35, glide(1500, 6000, 0.3), 0.6,
                t -> 0.12 * Math.sin(Math.PI * Math.min(1, t / 0.35)));
        return finish(reverb(x, 0.4, 1.0, 0.6), 200);
    }

    /** Level complete: a glassy pentatonic run resolving to a held chord. */
    static double[] levelComplete() {
        double[] x = buf(1.6);
        double[] run = {1046.5, 1174.7, 1318.5, 1568.0, 1760.0}; // C6 D6 E6 G6 A6
        for (int i = 0; i < run.length; i++) {
            bell(x, i * 0.085, run[i], 0.4, 0.25);
        }
        double t = run.length * 0.085 + 0.04;
        for (double f : new double[] {1046.5, 1318.5, 1568.0, 2093.0}) {
            bell(x, t, f, 0.3, 0.6);
        }
        sine(x, t, 1.0, c(261.6), ad(0.02, 0.4)); // a soft root underneath
        return finish(reverb(x, 0.45, 1.1, 0.8), 300);
    }

    /** All levels complete: two rising runs and a full, ringing chord. */
    static double[] allComplete() {
        double[] x = buf(2.6);
        double[] run = {523.3, 587.3, 659.3, 784.0, 880.0, 1046.5, 1174.7, 1318.5, 1568.0, 1760.0};
        for (int i = 0; i < run.length; i++) {
            bell(x, i * 0.07, run[i], 0.35, 0.25);
        }
        double t = run.length * 0.07 + 0.06;
        for (double f : new double[] {523.3, 659.3, 784.0, 1046.5, 1318.5, 1568.0, 2093.0}) {
            bell(x, t, f, 0.25, 0.9);
        }
        sine(x, t, 1.8, c(130.8), ad(0.03, 0.7));
        sine(x, t, 1.8, c(196.0), ad(0.03, 0.6));
        bandNoise(x, t, 1.2, glide(3000, 8000, 1.0), 0.5, t2 -> 0.05 * Math.exp(-t2 / 0.5));
        return finish(reverb(x, 0.5, 1.15, 1.0), 400);
    }

    /** Menu hover: a tiny glass tick. */
    static double[] uiHover() {
        double[] x = buf(0.07);
        sine(x, 0, 0.06, c(1800), ad(0.001, 0.012));
        sine(x, 0, 0.06, c(2700), ad(0.001, 0.007));
        return finish(x, 15);
    }

    /** Menu confirm: a bright two-note bell blip. */
    static double[] uiSelect() {
        double[] x = buf(0.4);
        bell(x, 0, 1046.5, 0.5, 0.08);
        bell(x, 0.06, 1568.0, 0.6, 0.13);
        return finish(reverb(x, 0.2, 0.7, 0.2), 80);
    }

    /** Volume step: a short soft tick (pitched up/down at runtime by value). */
    static double[] uiAdjust() {
        double[] x = buf(0.09);
        sine(x, 0, 0.08, c(1200), ad(0.001, 0.02));
        sine(x, 0, 0.08, c(2400), ad(0.001, 0.008));
        return finish(x, 20);
    }

    /** Sound back on: a rising two-tone blip. */
    static double[] uiToggle() {
        double[] x = buf(0.22);
        sine(x, 0, 0.08, c(660), ad(0.003, 0.03));
        sine(x, 0.07, 0.14, c(990), ad(0.003, 0.05));
        return finish(x, 30);
    }

    /**
     * Pearl picked up: a quick, high glassy sparkle (brighter and shorter
     * than the level-complete run) over a soft shimmer of air.
     */
    static double[] pearlGet() {
        double[] x = buf(0.9);
        double[] notes = {1568.0, 1975.5, 2349.3, 3136.0}; // G6 B6 D7 G7
        for (int i = 0; i < notes.length; i++) {
            bell(x, i * 0.045, notes[i], 0.4 - i * 0.05, 0.18 + i * 0.04);
        }
        bell(x, 0.2, 2349.3, 0.18, 0.35);                  // a ringing echo of the D
        sine(x, 0, 0.5, c(784.0), ad(0.01, 0.15));          // a soft body under the sparkle
        bandNoise(x, 0, 0.3, glide(4000, 9000, 0.25), 0.5,
                t -> 0.1 * Math.sin(Math.PI * Math.min(1, t / 0.3)));
        return finish(reverb(x, 0.4, 0.9, 0.5), 150);
    }

    /** Checkpoint lantern lit: a soft breath of flame catching, then a warm two-note bell. */
    static double[] checkpoint() {
        double[] x = buf(1.1);
        bandNoise(x, 0, 0.28, glide(500, 2400, 0.22), 0.7,
                t -> 0.22 * Math.sin(Math.PI * Math.min(1, t / 0.28)));  // the flame catching
        bell(x, 0.06, 587.3, 0.32, 0.45);                    // D5
        bell(x, 0.16, 880.0, 0.3, 0.55);                     // A5
        bell(x, 0.16, 1174.7, 0.12, 0.5);                    // a faint octave shimmer
        sine(x, 0.06, 0.8, c(293.7), ad(0.02, 0.3));         // a soft root underneath
        return finish(reverb(x, 0.42, 1.0, 0.7), 250);
    }

    /** A void wisp popped by a slam: a hollow, inward "thoop" and a puff of air rushing out. */
    static double[] wispPop() {
        double[] x = buf(0.7);
        sine(x, 0, 0.25, glide(180, 620, 0.12), ad(0.003, 0.07));     // the hollow pop, rising
        sine(x, 0, 0.3, glide(90, 45, 0.2), ad(0.002, 0.09));         // a soft thump under it
        bandNoise(x, 0.01, 0.5, glide(3000, 700, 0.4), 0.6, ad(0.01, 0.14)); // air rushing out
        bell(x, 0.05, 1975.5, 0.1, 0.2);                               // a glint where it was
        return finish(reverb(x, 0.3, 0.9, 0.35), 100);
    }

    /** Snuffed out by a wisp: a cold, sinking exhale with a low hum. */
    static double[] deathWisp() {
        double[] x = buf(0.9);
        click(x, 0, 0.8, 2.0);
        lowNoise(x, 0, 0.8, glide(1800, 200, 0.7), ad(0.01, 0.3));
        sine(x, 0, 0.8, glide(330, 110, 0.7), ad(0.01, 0.3));
        sine(x, 0, 0.8, glide(349, 116, 0.7), ad(0.01, 0.3));      // a sour beat against it
        return finish(reverb(x, 0.35, 1.0, 0.4), 150);
    }

    /** A brazier catching: a short "fwoomp" and a few crackles. */
    static double[] brazierLight() {
        double[] x = buf(0.6);
        lowNoise(x, 0, 0.45, glide(300, 3800, 0.18), ad(0.015, 0.12));
        sine(x, 0, 0.3, glide(80, 140, 0.15), ad(0.01, 0.1));
        for (int i = 0; i < 10; i++) click(x, 0.06 + rng.nextDouble() * 0.4, 0.15 + rng.nextDouble() * 0.15, 1.0);
        return finish(reverb(x, 0.12, 0.7, 0.15), 60);
    }

    /** A brazier doused: a sharp hiss of steam with a drip. */
    static double[] brazierDouse() {
        double[] x = buf(0.7);
        highNoise(x, 0, 0.6, 2600, ad(0.008, 0.18));
        bandNoise(x, 0, 0.45, glide(6000, 3000, 0.4), 0.9, t -> 0.3 * Math.exp(-t / 0.15));
        bubble(x, 0.04, 900, 0.18, 0.08);
        return finish(x, 120);
    }

    /** A gate moving: a stone grind with a heavy clank at the end of its travel. */
    static double[] gateMove() {
        double[] x = buf(0.8);
        lowNoise(x, 0, 0.3, c(420), t -> 0.35 * Math.sin(Math.PI * Math.min(1, t / 0.3)));
        for (int i = 0; i < 18; i++) knock(x, rng.nextDouble() * 0.27, 300 + rng.nextDouble() * 500, 0.12, 0.01);
        knock(x, 0.27, 180, 0.7, 0.05);
        sine(x, 0.27, 0.3, glide(95, 60, 0.2), ad(0.002, 0.08));
        return finish(reverb(x, 0.2, 0.9, 0.3), 100);
    }

    public static void main(String[] args) throws IOException {
        if (args.length > 0) outDir = args[0];
        new File(outDir).mkdirs();
        System.out.println("Writing sound effects to " + new File(outDir).getAbsolutePath());
        // Each sound gets its own seed so editing one never changes another.
        int seed = 100;
        rng = new Random(seed++); write("jump_water_1", jumpWater(430), 0.8);
        rng = new Random(seed++); write("jump_water_2", jumpWater(480), 0.8);
        rng = new Random(seed++); write("jump_water_3", jumpWater(530), 0.8);
        rng = new Random(seed++); write("jump_fire_1", jumpFire(500), 0.8);
        rng = new Random(seed++); write("jump_fire_2", jumpFire(580), 0.8);
        rng = new Random(seed++); write("land", land(), 0.8);
        rng = new Random(seed++); write("dash_1", dash(), 0.8);
        rng = new Random(seed++); write("dash_2", dash(), 0.8);
        rng = new Random(seed++); write("slam_start", slamStart(), 0.8);
        rng = new Random(seed++); write("slam_impact", slamImpact(), 0.9);
        rng = new Random(seed++); write("slam_impact_water", slamImpactWater(), 0.85);
        rng = new Random(seed++); write("block_break", blockBreak(), 0.9);
        rng = new Random(seed++); write("splash_out_1", splashOut(), 0.8);
        rng = new Random(seed++); write("splash_out_2", splashOut(), 0.8);
        rng = new Random(seed++); write("splash_in", splashIn(), 0.8);
        rng = new Random(seed++); write("lava_in", lavaIn(), 0.8);
        rng = new Random(seed++); write("waterfall_grab", waterfallGrab(), 0.8);
        rng = new Random(seed++); write("waterfall_loop", waterfallLoop(), 0.7);
        rng = new Random(seed++); write("form_fire", formFire(), 0.85);
        rng = new Random(seed++); write("form_water", formWater(), 0.85);
        rng = new Random(seed++); write("death_pit", deathPit(), 0.85);
        rng = new Random(seed++); write("death_urchin", deathUrchin(), 0.85);
        rng = new Random(seed++); write("died_toll", diedToll(), 0.85);
        rng = new Random(seed++); write("death_douse", deathDouse(), 0.85);
        rng = new Random(seed++); write("death_boil", deathBoil(), 0.85);
        rng = new Random(seed++); write("respawn", respawn(), 0.8);
        rng = new Random(seed++); write("level_complete", levelComplete(), 0.9);
        rng = new Random(seed++); write("all_complete", allComplete(), 0.9);
        rng = new Random(seed++); write("ui_hover", uiHover(), 0.8);
        rng = new Random(seed++); write("ui_select", uiSelect(), 0.8);
        rng = new Random(seed++); write("ui_adjust", uiAdjust(), 0.8);
        rng = new Random(seed++); write("ui_toggle", uiToggle(), 0.8);
        rng = new Random(seed++); write("pearl_get", pearlGet(), 0.85);
        rng = new Random(seed++); write("checkpoint", checkpoint(), 0.85);
        rng = new Random(seed++); write("wisp_pop", wispPop(), 0.85);
        rng = new Random(seed++); write("death_wisp", deathWisp(), 0.85);
        rng = new Random(seed++); write("brazier_light", brazierLight(), 0.8);
        rng = new Random(seed++); write("brazier_douse", brazierDouse(), 0.8);
        rng = new Random(seed++); write("gate_move", gateMove(), 0.85);
    }
}
