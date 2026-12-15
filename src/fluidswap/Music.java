package fluidswap;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

/**
 * The background music: generated live, sample by sample, in the mixer
 * (no audio files). Each {@link Theme} is a slow chord progression played
 * by a soft pad and a sine bass, with celesta-like bells picking out an
 * arpeggio over it and a feedback echo for space. Everything comes from a
 * fixed seed, so a theme always plays the same way.
 *
 * <p>Changing theme crossfades: the old one fades out over a couple of
 * seconds while the new one fades in. {@link Theme#NONE} fades to silence.
 *
 * <p>The output sits well under full scale (peaks around 0.35) so it never
 * leans on the mixer's limiter and leaves room for the effects.
 */
final class Music {

    /** What is playing. */
    enum Theme {
        /** Nothing (fades out). */
        NONE(0, 0, 0, new int[][] {}),
        /** The level select: pads and sparse bells, slow. */
        MENU(58, 0.25, 0.0, new int[][] {
            {50, 62, 66, 69, 73},   // Dmaj7(9): D3 | D4 F#4 A4 C#5
            {47, 62, 66, 69, 71},   // Bm7: B2 | D4 F#4 A4 B4
            {43, 62, 66, 67, 71},   // Gmaj7: G2 | D4 F#4 G4 B4
            {45, 61, 64, 67, 69},   // A6: A2 | C#4 E4 G4 A4
        }),
        /** Water and palace levels: brighter, with a moving arpeggio. */
        PALACE(66, 0.7, 0.25, new int[][] {
            {50, 62, 66, 69, 73, 76},   // Dmaj9
            {47, 62, 66, 69, 71, 74},   // Bm9-ish
            {43, 62, 67, 71, 74, 78},   // Gmaj9
            {45, 61, 64, 67, 69, 73},   // A7(13)
            {50, 62, 66, 69, 73, 76},
            {42, 61, 64, 66, 69, 73},   // F#m7
            {43, 62, 67, 71, 74, 79},   // Gmaj7
            {45, 62, 64, 69, 71, 74},   // Asus
        }),
        /** Lava levels: a darker minor progression, a little quicker. */
        EMBER(72, 0.75, 0.35, new int[][] {
            {50, 62, 65, 69, 72, 76},   // Dm9
            {46, 62, 65, 69, 70, 74},   // Bbmaj7
            {43, 62, 65, 67, 70, 74},   // Gm9
            {45, 61, 64, 67, 69, 73},   // A7
            {50, 62, 65, 69, 72, 76},
            {48, 60, 64, 67, 70, 72},   // C7
            {46, 62, 65, 70, 74, 77},   // Bbmaj7
            {45, 61, 64, 69, 71, 73},   // A7sus-ish
        });

        final double bpm;
        /** Chance a bell sounds on each eighth note. */
        final double bellDensity;
        /** How often a bell is pitched an octave up for sparkle. */
        final double sparkle;
        /** Each chord: bass note, then the pad and arpeggio tones (MIDI). */
        final int[][] chords;

        Theme(double bpm, double bellDensity, double sparkle, int[][] chords) {
            this.bpm = bpm;
            this.bellDensity = bellDensity;
            this.sparkle = sparkle;
            this.chords = chords;
        }
    }

    static final int RATE = AudioManager.RATE;
    private static final double FADE_SECONDS = 2.0;
    private static final double BARS_PER_CHORD = 2;

    // A sine table: much cheaper than Math.sin per oscillator per sample.
    private static final int TABLE = 4096;
    private static final float[] SINE = new float[TABLE + 1];
    static {
        for (int i = 0; i <= TABLE; i++) SINE[i] = (float) Math.sin(2 * Math.PI * i / TABLE);
    }

    private static float sin(double phase) { // phase in cycles
        double p = phase - Math.floor(phase);
        double f = p * TABLE;
        int i = (int) f;
        return SINE[i] + (SINE[i + 1] - SINE[i]) * (float) (f - i);
    }

    /** One sounding note: a few partials with an attack/decay or a held envelope. */
    private static final class Note {
        final double[] ratios;
        final double[] levels;
        final double[] decays;  // seconds; <= 0 means held (pad) until released
        final double[] phase;
        final double freq;
        final double amp;
        final double attack;
        double t;
        double releaseAt = -1;  // seconds of age at which a held note starts releasing
        double release = 1.5;

        Note(double freq, double amp, double attack, double[] ratios, double[] levels, double[] decays) {
            this.freq = freq;
            this.amp = amp;
            this.attack = attack;
            this.ratios = ratios;
            this.levels = levels;
            this.decays = decays;
            this.phase = new double[ratios.length];
        }

        /** The next sample; NaN once it has died away. */
        double next() {
            double env = t < attack ? t / attack : 1;
            if (releaseAt >= 0 && t > releaseAt) {
                env *= Math.max(0, 1 - (t - releaseAt) / release);
                if (t - releaseAt >= release) return Double.NaN;
            }
            double s = 0;
            boolean alive = false;
            for (int k = 0; k < ratios.length; k++) {
                double e = decays[k] > 0 ? Math.exp(-t / decays[k]) : 1;
                if (e > 0.0005) alive = true;
                s += sin(phase[k]) * levels[k] * e;
                phase[k] += freq * ratios[k] / RATE;
                if (phase[k] > 1e6) phase[k] -= Math.floor(phase[k]);
            }
            t += 1.0 / RATE;
            if (!alive) return Double.NaN;
            return s * env * amp;
        }
    }

    /** A theme being played: its clock, its notes and its echo. */
    private static final class Player {
        final Theme theme;
        final Random rnd;
        final List<Note> notes = new ArrayList<>();
        final List<Note> pad = new ArrayList<>();
        final float[] echo;
        int echoPos;
        long sample;
        int chord = -1;
        long nextEighth;
        double gain, gainTarget;
        // A gentle one-pole low-pass over the pad, so it stays soft.
        double lp;

        Player(Theme theme) {
            this.theme = theme;
            this.rnd = new Random(0x5EEDL * (theme.ordinal() + 1));
            int echoLen = theme == Theme.NONE ? 1 : (int) (RATE * 60.0 / theme.bpm * 0.75); // a dotted eighth
            this.echo = new float[echoLen];
        }

        double eighthSamples() {
            return RATE * 60.0 / theme.bpm / 2;
        }

        float next() {
            if (theme == Theme.NONE) return 0;
            long eighth = (long) eighthSamples();
            if (sample >= nextEighth) {
                long index = sample / eighth;
                onEighth(index);
                nextEighth = (index + 1) * eighth;
            }
            double padSum = 0, bellSum = 0;
            for (Iterator<Note> it = pad.iterator(); it.hasNext(); ) {
                double v = it.next().next();
                if (Double.isNaN(v)) it.remove(); else padSum += v;
            }
            for (Iterator<Note> it = notes.iterator(); it.hasNext(); ) {
                double v = it.next().next();
                if (Double.isNaN(v)) it.remove(); else bellSum += v;
            }
            lp += (padSum - lp) * 0.08;
            double dry = lp + bellSum;
            float wet = echo[echoPos];
            echo[echoPos] = (float) (bellSum * 0.55 + wet * 0.38);
            echoPos = (echoPos + 1) % echo.length;
            sample++;
            return (float) (dry + wet * 0.5);
        }

        /** Each eighth note: maybe change chord, maybe ring a bell. */
        void onEighth(long index) {
            int eighthsPerChord = (int) (BARS_PER_CHORD * 8);
            int c = (int) ((index / eighthsPerChord) % theme.chords.length);
            if (c != chord || pad.isEmpty()) {
                chord = c;
                changeChord(theme.chords[c], 60.0 / theme.bpm / 2 * eighthsPerChord);
            }
            int[] tones = theme.chords[chord];
            int beatInChord = (int) (index % eighthsPerChord);
            boolean downbeat = beatInChord % 8 == 0;
            double chance = downbeat ? Math.max(0.6, theme.bellDensity) : theme.bellDensity;
            if (rnd.nextDouble() < chance) {
                int tone = tones[1 + rnd.nextInt(tones.length - 1)];
                if (rnd.nextDouble() < theme.sparkle) tone += 12;
                double amp = (downbeat ? 0.075 : 0.045) * (0.6 + 0.4 * rnd.nextDouble());
                notes.add(bell(midi(tone + 12), amp));
            }
        }

        void changeChord(int[] tones, double chordSeconds) {
            double age;
            for (Note n : pad) {
                age = n.t;
                if (n.releaseAt < 0) n.releaseAt = age;
            }
            // Bass: a soft sine with a slow decay.
            notes.add(new Note(midi(tones[0]), 0.09, 0.08,
                    new double[] {1, 2}, new double[] {1, 0.15}, new double[] {chordSeconds * 0.6, 1.2}));
            // Pad: each chord tone as two slightly detuned partials, swelling in.
            for (int i = 1; i < Math.min(tones.length, 5); i++) {
                double f = midi(tones[i]);
                Note n = new Note(f, 0.028, 1.6,
                        new double[] {1, 1.003, 2.0}, new double[] {1, 0.8, 0.12}, new double[] {0, 0, 0});
                n.release = 1.8;
                pad.add(n);
            }
        }

        static Note bell(double f, double amp) {
            return new Note(f, amp, 0.004,
                    new double[] {1, 2.0, 2.76, 4.07},
                    new double[] {1, 0.42, 0.2, 0.07},
                    new double[] {1.4, 0.7, 0.4, 0.2});
        }

        static double midi(int n) {
            return 440 * Math.pow(2, (n - 69) / 12.0);
        }
    }

    private Player current = new Player(Theme.NONE);
    private Player previous;
    private Theme requested = Theme.NONE;

    /** The theme asked for most recently. */
    synchronized Theme theme() {
        return requested;
    }

    /**
     * Crossfade to {@code theme} (a no-op if it is already playing). The new
     * theme starts from its beginning.
     */
    synchronized void play(Theme theme) {
        if (theme == requested) return;
        requested = theme;
        previous = current;
        previous.gainTarget = 0;
        current = new Player(theme);
        current.gain = 0;
        current.gainTarget = 1;
    }

    /** Add the next {@code frames} samples of music into {@code out} (at unity gain). */
    synchronized void render(float[] out, int frames) {
        double step = 1.0 / (FADE_SECONDS * RATE);
        for (int i = 0; i < frames; i++) {
            float s = 0;
            if (previous != null) {
                previous.gain = Math.max(0, previous.gain - step);
                s += previous.next() * (float) previous.gain;
                if (previous.gain <= 0) previous = null;
            }
            if (current.gain < current.gainTarget) current.gain = Math.min(1, current.gain + step);
            s += current.next() * (float) current.gain;
            out[i] += s;
        }
    }
}
