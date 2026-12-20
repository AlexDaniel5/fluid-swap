package fluidswap;

import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.lang.reflect.InvocationTargetException;
import java.util.Random;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;

/**
 * The game window's panel: runs the fixed-step loop, routes keys and the
 * mouse to whichever screen is up (level select, a level, or the pause
 * menu over it), loads levels, and turns world events into view feedback.
 *
 * <p>The work itself lives in the parts it wires together:
 * {@link Keymap} and {@link InputState} (gameplay keys), {@link Camera}, {@link Particles},
 * {@link Renderer} (the world), {@link Hud} (in-play text and end screens),
 * {@link Menu}, {@link ControlsScreen} and {@link AudioControls} (the menus),
 * and {@link GameAudio}.
 */
public final class GamePanel extends JPanel {

    // The window is a viewport into the (much larger) world; the camera scrolls.
    public static final int VIEW_WIDTH = 1280;
    public static final int VIEW_HEIGHT = 720;

    // Fixed-timestep loop: the simulation always advances in STEP-sized ticks
    // (the same 1/60 s the tests use), as many as real time calls for, so the
    // game runs at the same speed however late a wake is. A long stall
    // (window drag, GC) is dropped rather than replayed all at once.
    private static final double STEP = 1 / 60.0;
    private static final int MAX_STEPS_PER_FRAME = 5;
    private final FrameClock clock = new FrameClock(STEP, MAX_STEPS_PER_FRAME);

    private World world;
    private int levelIndex;       // 0-based, see Level.build(int)
    private boolean inMenu;       // the level select is showing
    private boolean paused;       // the pause menu is open over the level (the world doesn't step)
    private boolean controlsOpen; // the Controls screen is over the level select or the pause menu
    private String loadError;     // why the last level failed to load (shown on the menu), or null
    private long frame;           // animation counter (it keeps running in the menu)
    // Hit-stop: the world freezes this many more seconds on a big hit, so it lands.
    private double hitStop;

    // Debug mode (./debug.sh): H toggles the hitbox overlay, F5 reloads the level file.
    private final boolean debug;
    private boolean showHitboxes;

    // One random source for every view effect, so their order is reproducible.
    private final Random fx = new Random();
    private final Keymap keymap = new Keymap();
    private final InputState input = new InputState(keymap);
    private final Camera camera = new Camera(fx);
    private final Particles particles = new Particles(fx);
    private final Renderer renderer = new Renderer();
    private final Hud hud = new Hud(keymap);
    // The first gamepad plugged in (if this system can read one), and what its buttons do.
    private final Gamepad gamepad = Gamepad.open();
    private final PadControls padControls = new PadControls();

    // Sound: the manager plays everything; GameAudio turns world events into sounds.
    private final AudioManager audio;
    private final GameAudio gameAudio;
    private final Settings settings;
    private final AudioControls audioControls;
    private final Menu menu;
    private final ControlsScreen controls;

    // Speedrun ghosts: the best run of this level (on this layout) races the
    // player, and this run is recorded in case it beats it.
    private final GhostStore ghosts = GhostStore.open();
    private Ghost bestGhost;
    private Ghost.Recorder recorder;

    public GamePanel(int levelIndex) {
        this(levelIndex, false);
    }

    /**
     * @param levelIndex 0-based level to start on, or a negative number to open
     *                   the level-select menu first
     */
    public GamePanel(int levelIndex, boolean debug) {
        this.debug = debug;
        this.showHitboxes = debug;
        this.inMenu = levelIndex < 0;
        this.levelIndex = Math.max(0, levelIndex);
        World start;
        try {
            start = Level.build(this.levelIndex);
        } catch (RuntimeException e) {
            // A broken or missing level file: report it on the menu instead.
            levelLoadFailed(this.levelIndex, e);
            start = new World(new Player(0, 0, Level.PLAYER_RADIUS));
            this.inMenu = true;
        }
        this.world = start;
        setPreferredSize(new Dimension(VIEW_WIDTH, VIEW_HEIGHT));
        setBackground(new Color(246, 245, 250));
        setFocusable(true);
        audio = AudioManager.start();
        settings = Settings.open();
        settings.loadInto(audio);
        settings.loadInto(keymap);
        gameAudio = new GameAudio(audio);
        audioControls = new AudioControls(audio, settings);
        menu = new Menu(audio, settings, audioControls, OptionToggles.standard(audio, settings));
        controls = new ControlsScreen(keymap, settings, audio);
        startRecording();
        if (!inMenu) {
            gameAudio.levelStarted(world);
        }
        updateMusic();

        addKeyListener(new KeyAdapter() {
            @Override public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_F11) {
                    toggleFullscreen();
                    return;
                }
                onKey(e.getKeyCode());
            }
            @Override public void keyReleased(KeyEvent e) {
                input.key(e.getKeyCode(), false, world.input());
            }
        });

        MouseAdapter mouse = new MouseAdapter() {
            @Override public void mouseMoved(MouseEvent e) {
                if (controlsOpen) {
                    handCursor(controls.hover(e.getPoint()));
                } else if (inMenu) {
                    handCursor(menu.hoverLevelSelect(e.getPoint()));
                } else if (paused) {
                    handCursor(menu.hoverPause(e.getPoint()));
                } else if (hud.hover(e.getPoint(), world)) {
                    if (hud.buttonHovered()) audio.play(Sfx.UI_HOVER);
                    handCursor(hud.buttonHovered());
                }
            }
            @Override public void mouseClicked(MouseEvent e) {
                if (controlsOpen) {
                    if (controls.click(e.getPoint())) closeControls();
                } else if (inMenu) {
                    int n = menu.clickLevelSelect(e.getPoint());
                    if (n == Menu.OPEN_CONTROLS) {
                        audio.play(Sfx.UI_SELECT);
                        openControls();
                    } else if (n >= 0) {
                        audio.play(Sfx.UI_SELECT);
                        loadLevel(n);
                    }
                    menu.takeOptionChange();
                } else if (paused) {
                    int item = menu.clickPause(e.getPoint());
                    if (item >= 0) choosePause(item);
                    menu.takeOptionChange();
                } else if (hud.buttonAt(e.getPoint(), world)) {
                    playAgain();
                }
            }
        };
        addMouseListener(mouse);
        addMouseMotionListener(mouse);

        // Clicking away from the window mid-level pauses it, so nothing
        // happens to the player while you aren't looking.
        addFocusListener(new FocusAdapter() {
            @Override public void focusLost(FocusEvent e) {
                if (!inMenu && !paused && !world.isFinished()) setPaused(true);
            }
        });

        startLoop();
    }

    /**
     * The loop thread: it sleeps until the next step is due, then has the
     * Swing thread run it and draw. It wakes 60 times a second and no more,
     * so an idle game costs little CPU (a laptop's battery notices).
     */
    private void startLoop() {
        Thread loop = new Thread(() -> {
            try {
                while (true) {
                    int steps = clock.stepsDue(System.nanoTime());
                    if (steps > 0) {
                        try {
                            SwingUtilities.invokeAndWait(() -> frame(steps));
                        } catch (InvocationTargetException e) {
                            e.getCause().printStackTrace(); // report a bug in a step, but keep the game running
                        }
                    }
                    clock.sleepUntilDue();
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }, "fluidswap-loop");
        loop.setDaemon(true);
        loop.start();
    }

    /**
     * One wake of the loop (on the Swing thread): run the steps that are due,
     * then draw once. Drawing is most of the game's CPU use, so a window in
     * the background is drawn at a quarter rate, and a minimised one not at all.
     */
    private void frame(int steps) {
        for (int i = 0; i < steps; i++) {
            tick(STEP);
        }
        java.awt.Window win = SwingUtilities.getWindowAncestor(this);
        boolean minimised = win instanceof java.awt.Frame f && (f.getExtendedState() & java.awt.Frame.ICONIFIED) != 0;
        boolean background = win != null && !win.isFocused();
        if (minimised) return;
        if (background && backgroundFrames++ % 4 != 0) return;
        repaint();
    }

    private long backgroundFrames;

    // ------------------------------------------------------------------ input

    /** A key went down: the audio hotkeys work everywhere; the rest depends on the screen. */
    private void onKey(int c) {
        if (controlsOpen && controls.capturing()) {
            controls.key(c); // every key is a candidate binding
            return;
        }
        String change = audioControls.hotkey(c);
        if (change != null) {
            showToast(change);
            return;
        }
        if (controlsOpen) {
            if (controls.key(c)) closeControls();
            return;
        }
        if (inMenu) {
            if (c == KeyEvent.VK_C) {
                audio.play(Sfx.UI_SELECT);
                openControls();
                return;
            }
            int chosen = menu.levelSelectKey(c);
            if (chosen >= 0) {
                audio.play(Sfx.UI_SELECT);
                loadLevel(chosen);
                return;
            }
            int n = Menu.levelKey(c);
            if (n >= 0 && n < Level.COUNT) {
                audio.play(Sfx.UI_SELECT);
                loadLevel(n);
            }
            return;
        }
        if (paused) {
            int item = menu.pauseKey(c);
            if (item >= 0) choosePause(item);
            repaint();
            return;
        }
        if ((c == KeyEvent.VK_ESCAPE || c == KeyEvent.VK_P) && !world.isFinished()) {
            setPaused(true);
            return;
        }
        if ((c == KeyEvent.VK_ENTER || c == KeyEvent.VK_R) && Hud.buttonReady(world)) {
            playAgain();
            return;
        }
        if (debug && c == KeyEvent.VK_H) {
            showHitboxes = !showHitboxes;
            return;
        }
        if (debug && c == KeyEvent.VK_F5) {
            reloadLevel();
            return;
        }
        input.key(c, true, world.input());
    }

    /**
     * F11: switch the window between a borderless window filling the screen
     * and its normal size. The view already adapts to any window size.
     */
    private void toggleFullscreen() {
        if (!(javax.swing.SwingUtilities.getWindowAncestor(this) instanceof javax.swing.JFrame frame)) return;
        boolean full = !frame.isUndecorated();
        java.awt.Rectangle before = frame.getBounds();
        frame.dispose(); // decoration can only change while not displayable
        frame.setUndecorated(full);
        if (full) {
            windowedBounds = before;
            frame.setBounds(frame.getGraphicsConfiguration().getBounds());
        } else if (windowedBounds != null) {
            frame.setBounds(windowedBounds);
        }
        frame.setVisible(true);
        requestFocusInWindow();
        input.releaseMovement();
        audio.play(Sfx.UI_TOGGLE);
    }

    private java.awt.Rectangle windowedBounds;

    private void handCursor(boolean hand) {
        setCursor(Cursor.getPredefinedCursor(hand ? Cursor.HAND_CURSOR : Cursor.DEFAULT_CURSOR));
    }

    /** Confirm something in-game (the menus show their controls instead). */
    private void showToast(String text) {
        if (inMenu || paused) return;
        hud.toast(text);
    }

    // ------------------------------------------------------------- screens

    /** Open or close the pause menu. */
    private void setPaused(boolean on) {
        if (on == paused) return;
        paused = on;
        setCursor(Cursor.getDefaultCursor());
        if (on) {
            menu.openPause();
            input.releaseMovement(); // nothing stuck on when play resumes
            gameAudio.paused();
            audio.play(Sfx.UI_TOGGLE);
        } else {
            gameAudio.resumed();
        }
        audio.duckMusic(on);
        repaint();
    }

    /** Show the Controls screen over the level select or the pause menu. */
    private void openControls() {
        controlsOpen = true;
        controls.open();
        setCursor(Cursor.getDefaultCursor());
    }

    /** Back to the screen the Controls screen was opened from. */
    private void closeControls() {
        controlsOpen = false;
        input.clear(); // the keys may mean something else now
        if (inMenu) menu.clearHover();
        setCursor(Cursor.getDefaultCursor());
    }

    /** Act on a pause-menu item. */
    private void choosePause(int item) {
        audio.play(Sfx.UI_SELECT);
        if (item == Menu.PAUSE_CONTROLS) {
            openControls(); // stays paused underneath
            return;
        }
        setPaused(false);
        switch (item) {
            case Menu.PAUSE_RESTART -> restartLevel();
            case Menu.PAUSE_LEVELS -> {
                gameAudio.leftGameplay();
                audio.stop(Sfx.DIED_TOLL, 350);
                inMenu = true;
                updateMusic();
                menu.clearHover();
                setCursor(Cursor.getDefaultCursor());
            }
            default -> { }
        }
    }

    /** True on the last level (its victory button returns to level 1). */
    private boolean lastLevel() {
        return levelIndex == Level.COUNT - 1;
    }

    /**
     * The overlay button: after a win, load the next level (or go back to
     * level 1 after the last one); after an enemy death, carry on from the
     * last checkpoint (the run, its timer and deaths, goes on).
     */
    private void playAgain() {
        audio.play(Sfx.UI_SELECT);
        if (world.isFinished()) {
            loadLevel(lastLevel() ? 0 : levelIndex + 1);
        } else {
            world.retry();
            input.clear();
            particles.clear();
            camera.reset();
            hitStop = 0;
            hud.fadeIn();
            gameAudio.retried(world);
        }
    }

    /**
     * The music for what's on screen: the menu theme on the level select;
     * in a level, the ember theme if it has lava, the palace theme otherwise.
     */
    private void updateMusic() {
        Music.Theme theme;
        if (inMenu) {
            theme = Music.Theme.MENU;
        } else {
            boolean lava = world.waters().stream().anyMatch(w -> w.kind == Water.Kind.LAVA);
            theme = lava ? Music.Theme.EMBER : Music.Theme.PALACE;
        }
        audio.playMusic(theme);
    }

    /** Start the current level over from its spawn. */
    private void restartLevel() {
        world.restart();
        resetRunState();
        startRecording();
        gameAudio.retried(world);
    }

    /**
     * A fresh run of the current world: record it, and race the best ghost
     * recorded on this layout (if any). Call right after the world is built
     * or restarted, before anything is smashed.
     */
    private void startRecording() {
        long fp = Level.fingerprint(world);
        recorder = new Ghost.Recorder(fp, world.checkpoints().size());
        bestGhost = ghosts.best(levelIndex, fp);
    }

    /**
     * Switch to level {@code idx} (0-based), leaving the menu if it is open.
     * If its file is broken, go to (or stay on) the menu and say why.
     */
    private void loadLevel(int idx) {
        World next;
        try {
            next = Level.build(idx);
        } catch (RuntimeException e) {
            levelLoadFailed(idx, e);
            if (!inMenu) {
                inMenu = true;
                gameAudio.leftGameplay();
                updateMusic();
            }
            return;
        }
        loadError = null;
        levelIndex = idx;
        world = next;
        inMenu = false;
        updateMusic();
        renderer.forgetLevel();
        inMenu = false;
        menu.clearHover();
        resetRunState();
        startRecording();
        gameAudio.levelStarted(world);
    }

    /**
     * Debug (F5): read the current level's file again and restart it, so an
     * edit shows up at once. A broken file keeps the level you're in.
     */
    private void reloadLevel() {
        try {
            World next = Level.build(levelIndex);
            world = next;
            renderer.forgetLevel();
            resetRunState();
            startRecording();
            gameAudio.levelStarted(world);
            showToast("RELOADED " + Level.file(levelIndex).getFileName());
        } catch (RuntimeException e) {
            System.err.println(e.getMessage());
            showToast("RELOAD FAILED: SEE THE TERMINAL");
        }
    }

    /** Report a level that wouldn't load: all of it to the terminal, its first line on the menu. */
    private void levelLoadFailed(int idx, RuntimeException e) {
        String msg = e.getMessage() == null ? e.toString() : e.getMessage();
        System.err.println("Level " + (idx + 1) + " failed to load:\n" + msg);
        String first = msg.lines().findFirst().orElse(msg);
        loadError = "LEVEL " + (idx + 1) + " WON'T LOAD: " + (first.length() > 90 ? first.substring(0, 87) + "..." : first);
    }

    /** Clear per-run state (inputs, effects, camera, HUD) at the start of a level or retry. */
    private void resetRunState() {
        input.clear();
        particles.clear();
        camera.reset();       // snap back to the start, no shake
        hitStop = 0;
        hud.reset();          // fades in at the spawn like a respawn
        setCursor(Cursor.getDefaultCursor());
        requestFocusInWindow();
    }

    // ------------------------------------------------------------------ tick

    /**
     * Read the gamepad: in a level its buttons join the keys in
     * {@link InputState}; in the menus it presses the arrow keys, Enter and Esc.
     * A pad pulled out mid-level pauses the game.
     */
    private void pollGamepad() {
        PadState s = gamepad.poll();
        if (gamepad.takeChange()) {
            boolean on = gamepad.connected();
            System.out.println(on ? "Gamepad connected: " + gamepad.name() : "Gamepad disconnected");
            showToast(on ? "GAMEPAD CONNECTED" : "GAMEPAD DISCONNECTED");
            if (!on && !inMenu && !world.isFinished()) setPaused(true);
        }
        PadControls.Mode mode = inMenu || paused || controlsOpen ? PadControls.Mode.MENU
                : Hud.buttonReady(world) ? PadControls.Mode.END_SCREEN : PadControls.Mode.PLAY;
        padControls.update(s, mode, input, world.input(), c -> {
            // While a new key is being bound, the pad can only cancel.
            if (controlsOpen && controls.capturing() && c != KeyEvent.VK_ESCAPE) return;
            onKey(c);
        });
    }

    private void tick(double dt) {
        pollGamepad();
        hud.tickToast(dt);
        if (inMenu) {
            frame++; // the menu backdrop keeps drifting
            return;
        }
        if (paused) {
            return; // the world and its effects hold still
        }
        camera.updateShake(dt);
        if (hitStop > 0) {
            hitStop = Math.max(0, hitStop - dt); // frozen on the impact frame
            return;
        }
        input.applyTo(world.input());
        world.step(dt);
        recorder.sample(world);
        for (WorldEvent e : world.events()) {
            onEvent(e);
        }
        hud.tickFade(dt);
        gameAudio.update(world, lastLevel());
        particles.update(world, dt, frame);
        camera.follow(world, viewWidth(), viewHeight(), dt);
        frame++;
    }

    /**
     * React to one thing that happened in the world's last step: the bursts,
     * shakes, freezes and screens that start at that moment. (Continuous
     * effects, like the dash's afterimages, follow the player's state in
     * {@link Particles#update}.)
     */
    private void onEvent(WorldEvent e) {
        double r = world.player.radius();
        if (e instanceof WorldEvent.Dashed d) {
            particles.dashPuff(d, r);
        } else if (e instanceof WorldEvent.SlamStarted s) {
            particles.slamPuff(s, r);
        } else if (e instanceof WorldEvent.SlamBounced b) {
            if (b.inWater()) impact(0.03, 3, 0.15); else impact(0.05, 7, 0.25);
            particles.slamImpact(b, r);
        } else if (e instanceof WorldEvent.BlocksBroken b) {
            for (Block blk : b.blocks()) particles.smash(blk);
            impact(0.07, 10, 0.3);
        } else if (e instanceof WorldEvent.PearlCollected pc) {
            particles.pearlPickup(pc.pearl());
            hitStop = Math.max(hitStop, 0.04);
            showToast("PEARL! CARRY IT TO THE FLAG");
        } else if (e instanceof WorldEvent.CheckpointReached cr) {
            int idx = world.checkpoints().indexOf(cr.checkpoint());
            recorder.split(idx, cr.time());
            particles.checkpointLit(cr.checkpoint());
            String toast = cr.bankedPearl() ? "CHECKPOINT - PEARL SAFE" : "CHECKPOINT";
            double split = bestGhost != null ? bestGhost.split(idx) : Double.NaN;
            if (!Double.isNaN(split)) toast += "   " + Hud.delta(cr.time() - split);
            showToast(toast);
        } else if (e instanceof WorldEvent.WispPopped wp) {
            particles.wispPop(wp);
            impact(0.04, 4, 0.18);
        } else if (e instanceof WorldEvent.BrazierChanged bc) {
            particles.brazierChanged(bc);
        } else if (e instanceof WorldEvent.GateMoved gm) {
            particles.gateDust(gm.gate());
            shake(2, 0.2);
        } else if (e instanceof WorldEvent.WaterExited x) {
            particles.waterExit(x, r);
        } else if (e instanceof WorldEvent.Died d) {
            if (d.cause() == World.DeathCause.PIT) {
                shake(4, 0.25); // a fall into the void: just a shudder
            } else {
                impact(0.10, 9, 0.35); // pricked, doused or boiled: a sharp hit
            }
        } else if (e instanceof WorldEvent.Respawned) {
            hud.fadeIn(); // respawned: fade in from dark
        } else if (e instanceof WorldEvent.Finished f) {
            double prevBest = settings.bestTime(levelIndex);
            Settings.Medal before = Settings.medal(prevBest, world.par());
            boolean newBest = settings.recordTime(levelIndex, f.time());
            boolean firstPearl = f.withPearl() && settings.recordPearl(levelIndex);
            Settings.Medal medal = Settings.medal(f.time(), world.par());
            double vsGhost = bestGhost != null ? f.time() - bestGhost.time() : Double.NaN;
            ghosts.offer(levelIndex, recorder.finish(world, f.time()));
            hud.finished(new Hud.RunResult(f.time(), prevBest, newBest, f.withPearl(), firstPearl,
                    medal, medal.compareTo(before) > 0, vsGhost));
        }
    }

    /** A big hit: freeze for {@code stop} seconds and shake the camera. */
    private void impact(double stop, double mag, double dur) {
        hitStop = Math.max(hitStop, stop);
        shake(mag, dur);
    }

    /** Shake the camera, unless the player has turned screen shake off. */
    private void shake(double mag, double dur) {
        if (settings.screenShake()) camera.shake(mag, dur);
    }

    // ----------------------------------------------------------------- paint

    private int viewWidth() {
        return getWidth() > 0 ? getWidth() : VIEW_WIDTH;
    }

    private int viewHeight() {
        return getHeight() > 0 ? getHeight() : VIEW_HEIGHT;
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2 = (Graphics2D) g;
        int viewW = viewWidth(), viewH = viewHeight();

        if (inMenu) {
            renderer.paintBackdrop(g2, viewW, viewH, frame);
            if (controlsOpen) {
                controls.paint(g2, viewW, viewH, false);
            } else {
                menu.paintLevelSelect(g2, viewW, viewH, loadError);
            }
            return;
        }
        Ghost.Pose ghost = bestGhost != null && settings.ghostShown() && !world.isFinished()
                ? bestGhost.at(world.levelTime()) : null;
        renderer.paintWorld(g2, viewW, viewH, world, camera, particles,
                settings.pearlFound(levelIndex), ghost, frame);
        if (showHitboxes) {
            renderer.paintHitboxes(g2, world, camera, viewW, viewH);
        }
        hud.paint(g2, viewW, viewH, world, levelIndex, lastLevel(), settings, bestGhost);
        if (paused && controlsOpen) {
            controls.paint(g2, viewW, viewH, true);
        } else if (paused) {
            menu.paintPause(g2, viewW, viewH, world, levelIndex);
        }
    }
}
