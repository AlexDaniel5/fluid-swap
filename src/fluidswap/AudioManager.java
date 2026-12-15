package fluidswap;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.SourceDataLine;
import javax.sound.sampled.UnsupportedAudioFileException;

/**
 * The one place sound is played from. It preloads every {@link Sfx} into
 * memory and mixes them in software onto a single output line on its own
 * daemon thread, so playing a sound from the game loop costs no I/O and never
 * blocks. Mixing in software (rather than one {@code Clip} per sound) gives
 * the same behaviour on every platform and lets the manager:
 * <ul>
 *   <li>vary pitch per play and rotate between takes,</li>
 *   <li>drop retriggers inside a sound's cooldown and cap how many copies
 *       ring at once (plus a global voice cap),</li>
 *   <li>fade loops in and out, and fade anything out on request,</li>
 *   <li>apply master volume, effects volume and mute smoothly (no clicks).</li>
 * </ul>
 *
 * Failure is never fatal: if there is no audio device, the game runs silently;
 * a missing or unreadable file only silences that one effect. Each problem is
 * reported once on stderr.
 */
public final class AudioManager {

    public static final int RATE = 44100;
    /** Volume settings are whole steps from 0 to VOLUME_STEPS (10 = 100%). */
    public static final int VOLUME_STEPS = 10;

    private static final int BLOCK = 256;          // frames mixed per pass (~6 ms)
    private static final int LINE_FRAMES = 2048;   // output buffer (~46 ms latency)
    private static final int MAX_VOICES = 16;      // global cap on simultaneous sounds
    private static final double STEAL_FADE_MS = 6; // fade when a voice is replaced
    private static final double LOOP_FADE_IN_MS = 150;
    private static final double LOOP_FADE_OUT_MS = 250;

    /** Where the sound files are looked for (first that exists wins). */
    private static final String ASSET_DIR = "assets/sfx";

    private final LongSupplier clock;
    private final Random rnd = new Random();
    private final float[][][] samples = new float[Sfx.values().length][][];
    private final long[] lastPlay = new long[Sfx.values().length];
    private final int[] lastVariant = new int[Sfx.values().length];
    private final List<Voice> voices = new ArrayList<>(); // guarded by this
    private long voiceSeq;
    private volatile boolean loaded;

    // Settings (written from the UI thread, read by the mixer).
    private volatile int masterStep = 8;
    private volatile int sfxStep = VOLUME_STEPS;
    private volatile int musicStep = 6;
    private volatile boolean muted;
    private volatile boolean ducked; // music lowered (the game is paused)
    private float outGain = -1;   // smoothed effects gain (mixer thread only)
    private float musicOut = -1;  // smoothed music gain (mixer thread only)
    private final Music music = new Music();
    private float[] musicBuf = new float[BLOCK];
    /** How far the music drops while ducked (about -10 dB). */
    static final double DUCK = 0.32;

    private volatile boolean outputAvailable;
    // Something drains the voice list: an open output line, or a test calling
    // mix(). Without it (no device) sounds are accepted but never queued.
    private volatile boolean mixing;
    private Consumer<Sfx> playListener; // test hook: told about every accepted play

    private static final class Voice {
        final Sfx sfx;
        final float[] data;
        final double rate;
        final float gain;
        final boolean loop;
        final long seq;
        double pos;
        float fade, fadeTarget, fadeStep;
        boolean stopping;

        Voice(Sfx sfx, float[] data, double rate, float gain, boolean loop, long seq) {
            this.sfx = sfx;
            this.data = data;
            this.rate = rate;
            this.gain = gain;
            this.loop = loop;
            this.seq = seq;
        }

        void fadeTo(float target, double ms) {
            fadeTarget = target;
            fadeStep = (float) (1.0 / Math.max(1, ms / 1000.0 * RATE));
        }
    }

    private AudioManager(LongSupplier clock) {
        this.clock = clock;
        for (int i = 0; i < lastPlay.length; i++) {
            lastPlay[i] = Long.MIN_VALUE / 2;
            lastVariant[i] = -1;
        }
    }

    /**
     * Start the audio system: every sound is preloaded now (a few tens of ms),
     * then the output line is opened on a background thread. Sounds played
     * before it opens are queued and start as soon as it does; if no device
     * can be opened they are dropped and the game carries on silently.
     */
    public static AudioManager start() {
        AudioManager a = new AudioManager(System::nanoTime);
        a.loadAll();
        a.mixing = true;
        a.loaded = true;
        Thread t = new Thread(a::runOutput, "fluidswap-audio");
        t.setDaemon(true);
        t.setPriority(Thread.MAX_PRIORITY - 1);
        t.start();
        return a;
    }

    /**
     * A manager with no output device, for tests: everything loads up front,
     * and audio is produced only by calling {@link #mix}. Time comes from
     * {@code clock} (nanoseconds) so cooldowns can be tested deterministically.
     */
    static AudioManager offline(LongSupplier clock) {
        AudioManager a = new AudioManager(clock);
        a.loadAll();
        a.mixing = true;
        a.loaded = true;
        return a;
    }

    /**
     * A manager in the state the game is in when no device can be opened:
     * sounds load and plays are accepted, but nothing is queued. For tests.
     */
    static AudioManager silent(LongSupplier clock) {
        AudioManager a = new AudioManager(clock);
        a.loadAll();
        a.loaded = true;
        return a;
    }

    // ------------------------------------------------------------- settings

    public int masterStep() { return masterStep; }
    public int sfxStep() { return sfxStep; }
    public int musicStep() { return musicStep; }
    public boolean muted() { return muted; }
    /** True once an output device was opened (false: the game runs silently). */
    public boolean outputAvailable() { return outputAvailable; }

    public void setMasterStep(int step) { masterStep = clampStep(step); }
    public void setSfxStep(int step) { sfxStep = clampStep(step); }
    public void setMusicStep(int step) { musicStep = clampStep(step); }

    /** Crossfade the background music to {@code theme} (NONE fades it out). */
    public void playMusic(Music.Theme theme) { music.play(theme); }

    /** The music theme asked for most recently. */
    public Music.Theme musicTheme() { return music.theme(); }

    /** Lower the music (while paused) or bring it back. */
    public void duckMusic(boolean on) { ducked = on; }

    /** The music's gain from the settings: master and music, squared like the effects. */
    public double musicGain() {
        if (muted) return 0;
        double m = masterStep / (double) VOLUME_STEPS, s = musicStep / (double) VOLUME_STEPS;
        return (m * m) * (s * s) * (ducked ? DUCK : 1);
    }
    public void setMuted(boolean m) { muted = m; }

    private static int clampStep(int s) {
        return Math.max(0, Math.min(VOLUME_STEPS, s));
    }

    /**
     * The overall output gain from the settings. Steps are squared so each
     * one sounds like a similar change in loudness (50% is about -12 dB).
     */
    public double effectiveGain() {
        if (muted) return 0;
        double m = masterStep / (double) VOLUME_STEPS, s = sfxStep / (double) VOLUME_STEPS;
        return (m * m) * (s * s);
    }

    void setPlayListener(Consumer<Sfx> l) { playListener = l; }

    // -------------------------------------------------------------- playback

    /** Play a sound at its normal level and pitch. */
    public void play(Sfx s) {
        play(s, 1.0, 1.0);
    }

    /**
     * Play a sound. {@code volume} scales its mix level (0..1) and
     * {@code pitch} its playback rate (1 = as recorded) before the random
     * per-play variation. Returns false if it was dropped (cooldown, not
     * loaded, or missing file).
     */
    public synchronized boolean play(Sfx s, double volume, double pitch) {
        float[][] takes = samples[s.ordinal()];
        if (!loaded || takes == null || volume <= 0) {
            return false;
        }
        long now = clock.getAsLong();
        if (now - lastPlay[s.ordinal()] < s.cooldownNanos) {
            return false;
        }
        lastPlay[s.ordinal()] = now;

        int v = pickVariant(s, takes.length);
        double jitter = 1 + (rnd.nextDouble() * 2 - 1) * s.pitchJitter;
        Voice voice = new Voice(s, takes[v], pitch * jitter, (float) (s.gain * Math.min(1, volume)),
                false, voiceSeq++);
        voice.fade = voice.fadeTarget = 1;

        // Per-sound cap: replace the oldest copy still sounding.
        if (countActive(s) >= s.maxVoices) {
            stopOldest(s);
        }
        // Global cap: replace the oldest one-shot.
        if (countActive(null) >= MAX_VOICES) {
            stopOldest(null);
        }
        if (mixing) {
            voices.add(voice);
        }
        if (playListener != null) {
            playListener.accept(s);
        }
        return true;
    }

    private int pickVariant(Sfx s, int n) {
        if (n <= 1) return 0;
        int v = rnd.nextInt(n - 1);
        if (v >= lastVariant[s.ordinal()]) v++; // never the same take twice in a row
        lastVariant[s.ordinal()] = v;
        return v;
    }

    /** Start (fade in) or stop (fade out) a looping sound. Idempotent. */
    public synchronized void loop(Sfx s, boolean on) {
        Voice existing = null;
        for (Voice v : voices) {
            if (v.sfx == s && v.loop && !v.stopping) existing = v;
        }
        if (on && existing == null) {
            float[][] takes = samples[s.ordinal()];
            if (!loaded || takes == null) return;
            Voice v = new Voice(s, takes[0], 1.0, (float) s.gain, true, voiceSeq++);
            v.fade = 0;
            v.fadeTo(1, LOOP_FADE_IN_MS);
            if (!mixing) return;
            voices.add(v);
            if (playListener != null) playListener.accept(s);
        } else if (!on && existing != null) {
            existing.stopping = true;
            existing.fadeTo(0, LOOP_FADE_OUT_MS);
        }
    }

    /** Fade out every playing copy of {@code s}. */
    public synchronized void stop(Sfx s, double fadeMs) {
        for (Voice v : voices) {
            if (v.sfx == s && !v.stopping) {
                v.stopping = true;
                v.fadeTo(0, fadeMs);
            }
        }
    }

    /** Fade out everything that is playing. */
    public synchronized void stopAll(double fadeMs) {
        for (Voice v : voices) {
            if (!v.stopping) {
                v.stopping = true;
                v.fadeTo(0, fadeMs);
            }
        }
    }

    /** True if a loop of {@code s} is running (and not fading out). */
    public synchronized boolean looping(Sfx s) {
        for (Voice v : voices) {
            if (v.sfx == s && v.loop && !v.stopping) return true;
        }
        return false;
    }

    /** Voices currently sounding (including ones fading out). */
    synchronized int voiceCount() {
        return voices.size();
    }

    /** Copies of {@code s} (or of anything, if null) that aren't already fading out. */
    private int countActive(Sfx s) {
        int n = 0;
        for (Voice v : voices) {
            if (!v.stopping && (s == null ? !v.loop : v.sfx == s)) n++;
        }
        return n;
    }

    private void stopOldest(Sfx s) {
        Voice oldest = null;
        for (Voice v : voices) {
            if (v.stopping || (s == null ? v.loop : v.sfx != s)) continue;
            if (oldest == null || v.seq < oldest.seq) oldest = v;
        }
        if (oldest != null) {
            oldest.stopping = true;
            oldest.fadeTo(0, STEAL_FADE_MS);
        }
    }

    // ----------------------------------------------------------------- mixing

    /**
     * Mix the next {@code frames} mono samples into {@code out} (overwriting
     * it). Called by the output thread, or directly by tests.
     */
    void mix(float[] out, int frames) {
        java.util.Arrays.fill(out, 0, frames, 0f);
        synchronized (this) {
            for (Iterator<Voice> it = voices.iterator(); it.hasNext(); ) {
                if (mixVoice(it.next(), out, frames)) it.remove();
            }
        }
        // The music, rendered on its own so it has its own volume.
        if (musicBuf.length < frames) musicBuf = new float[frames];
        java.util.Arrays.fill(musicBuf, 0, frames, 0f);
        music.render(musicBuf, frames);
        // Settings changes ramp across one block instead of jumping (no clicks).
        float target = (float) effectiveGain();
        float start = outGain < 0 ? target : outGain;
        float mTarget = (float) musicGain();
        float mStart = musicOut < 0 ? mTarget : musicOut;
        for (int i = 0; i < frames; i++) {
            float k = (i + 1) / (float) frames;
            float g = start + (target - start) * k;
            float mg = mStart + (mTarget - mStart) * k;
            out[i] = softLimit(out[i] * g + musicBuf[i] * mg);
        }
        outGain = target;
        musicOut = mTarget;
    }

    /** Add one voice into the block; returns true when it has finished. */
    private static boolean mixVoice(Voice v, float[] out, int frames) {
        float[] d = v.data;
        int len = d.length;
        for (int i = 0; i < frames; i++) {
            if (v.fade != v.fadeTarget) {
                v.fade = v.fade < v.fadeTarget ? Math.min(v.fadeTarget, v.fade + v.fadeStep)
                                               : Math.max(v.fadeTarget, v.fade - v.fadeStep);
            }
            if (v.stopping && v.fade <= 0) return true;
            int idx = (int) v.pos;
            if (idx >= len) {
                if (!v.loop) return true;
                v.pos -= len;
                idx = (int) v.pos;
            }
            float a = d[idx];
            float b = idx + 1 < len ? d[idx + 1] : (v.loop ? d[0] : 0f);
            float frac = (float) (v.pos - idx);
            out[i] += (a + (b - a) * frac) * v.gain * v.fade;
            v.pos += v.rate;
        }
        return false;
    }

    /** Transparent below 0.8; above it, peaks are rounded off instead of clipping. */
    private static float softLimit(float x) {
        float ax = Math.abs(x);
        if (ax <= 0.8f) return x;
        float y = 0.8f + 0.2f * (float) Math.tanh((ax - 0.8f) / 0.2f);
        return x < 0 ? -y : y;
    }

    // ----------------------------------------------------------------- output

    private void runOutput() {
        SourceDataLine line = openLine();
        if (line == null) {
            // Silent mode: plays are still accepted, just never queued or heard.
            mixing = false;
            synchronized (this) {
                voices.clear();
            }
            return;
        }
        outputAvailable = true;
        int channels = line.getFormat().getChannels();
        float[] mono = new float[BLOCK];
        byte[] bytes = new byte[BLOCK * channels * 2];
        try {
            while (true) {
                mix(mono, BLOCK);
                int b = 0;
                for (int i = 0; i < BLOCK; i++) {
                    int s = Math.round(mono[i] * 32767f);
                    for (int c = 0; c < channels; c++) {
                        bytes[b++] = (byte) s;
                        bytes[b++] = (byte) (s >> 8);
                    }
                }
                line.write(bytes, 0, bytes.length); // blocks: paces the loop
            }
        } catch (RuntimeException e) {
            outputAvailable = false;
            mixing = false;
            synchronized (this) {
                voices.clear();
            }
            System.err.println("[audio] Output stopped (" + e + "); continuing without sound.");
        }
    }

    private static SourceDataLine openLine() {
        Exception last = null;
        for (int channels : new int[] {2, 1}) {
            AudioFormat fmt = new AudioFormat(RATE, 16, channels, true, false);
            try {
                SourceDataLine line = AudioSystem.getSourceDataLine(fmt);
                line.open(fmt, LINE_FRAMES * fmt.getFrameSize());
                line.start();
                return line;
            } catch (LineUnavailableException | IllegalArgumentException | SecurityException e) {
                last = e;
            }
        }
        System.err.println("[audio] No sound output device available; the game will run silently. ("
                + (last == null ? "unknown" : last.getMessage()) + ")");
        return null;
    }

    // ---------------------------------------------------------------- loading

    private void loadAll() {
        File dir = findAssetDir();
        for (Sfx s : Sfx.values()) {
            List<float[]> takes = new ArrayList<>();
            for (int i = 0; i < s.variants; i++) {
                float[] pcm = load(dir, s.fileName(i));
                if (pcm != null) takes.add(pcm);
            }
            samples[s.ordinal()] = takes.isEmpty() ? null : takes.toArray(new float[0][]);
        }
        // The caller then sets the volatile `loaded`, publishing `samples`.
    }

    /** The decoded samples of take {@code i} of {@code s} (null if missing). For tests. */
    float[] take(Sfx s, int i) {
        float[][] t = samples[s.ordinal()];
        return t == null || i >= t.length ? null : t[i];
    }

    /** True if every take of {@code s} loaded. */
    boolean hasSound(Sfx s) {
        float[][] t = samples[s.ordinal()];
        return t != null && t.length == s.variants;
    }

    /** The first existing sound folder: -Dfluidswap.sfx, ./assets/sfx, or next to the classes. */
    private static File findAssetDir() {
        List<File> candidates = new ArrayList<>();
        String prop = System.getProperty("fluidswap.sfx");
        if (prop != null) candidates.add(new File(prop));
        candidates.add(new File(ASSET_DIR));
        try {
            File code = new File(AudioManager.class.getProtectionDomain().getCodeSource()
                    .getLocation().toURI());
            candidates.add(new File(code.getParentFile(), ASSET_DIR)); // out/ -> project root
        } catch (URISyntaxException | RuntimeException ignored) {
            // No code source (unusual class loader): rely on the other locations.
        }
        for (File f : candidates) {
            if (f.isDirectory()) return f;
        }
        return null;
    }

    /** Decode one file to mono floats at RATE, or null (reported once) if it can't be. */
    private static float[] load(File dir, String name) {
        try (InputStream raw = open(dir, name)) {
            if (raw == null) {
                System.err.println("[audio] Missing sound file " + ASSET_DIR + "/" + name
                        + "; that effect will be silent.");
                return null;
            }
            try (AudioInputStream in = AudioSystem.getAudioInputStream(new BufferedInputStream(raw))) {
                return decode(in);
            }
        } catch (IOException | UnsupportedAudioFileException | IllegalArgumentException e) {
            System.err.println("[audio] Could not read " + ASSET_DIR + "/" + name + " (" + e.getMessage()
                    + "); that effect will be silent.");
            return null;
        }
    }

    private static InputStream open(File dir, String name) throws IOException {
        if (dir != null) {
            File f = new File(dir, name);
            if (f.isFile()) return new java.io.FileInputStream(f);
        }
        return AudioManager.class.getResourceAsStream("/" + ASSET_DIR + "/" + name);
    }

    private static float[] decode(AudioInputStream in) throws IOException {
        AudioFormat src = in.getFormat();
        AudioFormat pcm = new AudioFormat(AudioFormat.Encoding.PCM_SIGNED, src.getSampleRate(), 16,
                src.getChannels(), src.getChannels() * 2, src.getSampleRate(), false);
        try (AudioInputStream conv = src.matches(pcm) ? in : AudioSystem.getAudioInputStream(pcm, in)) {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            conv.transferTo(bytes);
            byte[] b = bytes.toByteArray();
            int ch = pcm.getChannels(), frames = b.length / (2 * ch);
            float[] mono = new float[frames];
            for (int i = 0; i < frames; i++) {
                float sum = 0;
                for (int c = 0; c < ch; c++) {
                    int o = (i * ch + c) * 2;
                    sum += (short) ((b[o] & 0xff) | (b[o + 1] << 8)) / 32768f;
                }
                mono[i] = sum / ch;
            }
            return resample(mono, src.getSampleRate());
        }
    }

    private static float[] resample(float[] x, float fromRate) {
        if (Math.abs(fromRate - RATE) < 1 || x.length == 0) return x;
        double ratio = fromRate / RATE;
        float[] y = new float[(int) (x.length / ratio)];
        for (int i = 0; i < y.length; i++) {
            double p = i * ratio;
            int k = (int) p;
            float a = x[Math.min(k, x.length - 1)], b = x[Math.min(k + 1, x.length - 1)];
            y[i] = a + (b - a) * (float) (p - k);
        }
        return y;
    }
}
