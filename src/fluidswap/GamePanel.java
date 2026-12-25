package fluidswap;

import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GraphicsConfiguration;
import java.awt.Point;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.geom.AffineTransform;
import java.lang.reflect.InvocationTargetException;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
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
 * {@link Menu} and {@link SettingsScreen} (the menus), {@link GameAudio},
 * and in debug mode {@link EditorScreen} (the level editor).
 */
public class GamePanel extends JPanel {

    // The window is a viewport into the (much larger) world; the camera scrolls.
    // This is the view the levels are designed for, and the window's first
    // size; View fits it to whatever size the window is.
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
    private boolean settingsOpen; // the settings screen is over the level select or the pause menu
    private long frame;           // animation counter (it keeps running in the menu)
    private Hud.Untimed untimed;  // why this run's time doesn't count, or null
    private int stepDue;          // percent of a step the slowed game still owes (see tick)
    // Hit-stop: the world freezes this many more seconds on a big hit, so it lands.
    private double hitStop;

    // Debug mode (./debug.sh): H toggles the hitbox overlay, F5 reloads the level file, F2 edits it.
    private final boolean debug;
    private boolean showHitboxes;
    // F2 opens the level editor: it is on screen while this isn't null. Changes that
    // haven't been saved are kept, by level (0-based), until the game is closed.
    private EditorScreen editor;
    private final Map<Integer, LevelEditor> drafts = new TreeMap<>();
    private boolean playingDraft; // the level being played has changes that aren't saved: nothing about it counts

    // One random source for every view effect, so their order is reproducible.
    private final Random fx = new Random();
    private final Keymap keymap = new Keymap();
    private final Padmap padmap = new Padmap();
    private final InputState input = new InputState(keymap);
    private final Camera camera = new Camera(fx);
    private final Particles particles = new Particles(fx);
    private final Renderer renderer = new Renderer();
    private final Hud hud = new Hud(keymap, padmap);
    // The first gamepad plugged in (if this system can read one), and what its buttons do.
    private final Gamepad gamepad;
    private final PadControls padControls = new PadControls(padmap);
    private boolean usingPad; // the last input came from the pad: the hints name its buttons

    // Sound: the manager plays everything; GameAudio turns world events into sounds.
    private final AudioManager audio;
    private final GameAudio gameAudio;
    private final Settings settings;
    private final AudioControls audioControls;
    private final Menu menu;
    private final SettingsScreen settingsScreen;

    // Speedrun ghosts: the best run of this level (on this layout) races the
    // player, and this run is recorded in case it beats it.
    private final GhostStore ghosts;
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
        this(levelIndex, debug, AudioManager.start(), Settings.open(), GhostStore.open(), Gamepad.open());
        startLoop();
    }

    /**
     * A panel using the given sound, saved data and gamepad, that only moves when
     * {@link #tick} is called: what the tests drive.
     */
    GamePanel(int levelIndex, boolean debug, AudioManager audio, Settings settings, GhostStore ghosts,
              Gamepad gamepad) {
        this.debug = debug;
        this.audio = audio;
        this.settings = settings;
        this.ghosts = ghosts;
        this.gamepad = gamepad;
        this.showHitboxes = debug;
        this.inMenu = levelIndex < 0;
        this.levelIndex = Math.max(0, levelIndex);
        World start;
        String loadError = null;
        try {
            start = Level.build(this.levelIndex);
        } catch (RuntimeException e) {
            // A broken or missing level file: report it on the menu instead.
            loadError = levelLoadFailed(this.levelIndex, e);
            start = new World(new Player(0, 0, Level.PLAYER_RADIUS));
            this.inMenu = true;
        }
        this.world = start;
        setPreferredSize(new Dimension(VIEW_WIDTH, VIEW_HEIGHT));
        setBackground(new Color(246, 245, 250));
        setFocusable(true);
        settings.loadInto(audio);
        settings.loadInto(keymap);
        settings.loadInto(padmap);
        settings.importOldRecords(Level.COUNT, ghosts);
        gameAudio = new GameAudio(audio);
        audioControls = new AudioControls(audio, settings);
        menu = new Menu(audio, settings);
        if (loadError != null) menu.showError(this.levelIndex, loadError);
        settingsScreen = new SettingsScreen(keymap, padmap, settings, audio, audioControls,
                this::fullscreen, this::setFullscreen);
        startRecording();
        if (!inMenu) {
            gameAudio.levelStarted(world);
        }
        updateMusic();

        setFocusTraversalKeysEnabled(false); // Tab changes tab on the settings screen
        addKeyListener(new KeyAdapter() {
            @Override public void keyPressed(KeyEvent e) {
                usingPad = false;
                if (e.getKeyCode() == KeyEvent.VK_F11) {
                    setFullscreen(!fullscreen());
                    audio.play(Sfx.UI_TOGGLE);
                    return;
                }
                if (editor != null) {
                    EditorScreen.Ask ask = editor.key(e.getKeyCode(), e.getModifiersEx(), view());
                    if (ask != EditorScreen.Ask.NOTHING) closeEditor(ask == EditorScreen.Ask.PLAY);
                    return;
                }
                onKey(e.getKeyCode());
            }
            @Override public void keyTyped(KeyEvent e) {
                if (editor != null) editor.typed(e.getKeyChar());
            }
            @Override public void keyReleased(KeyEvent e) {
                input.key(e.getKeyCode(), false, world.input());
            }
        });

        MouseAdapter mouse = new MouseAdapter() {
            @Override public void mouseMoved(MouseEvent e) {
                Point p = uiPoint(e);
                if (editor != null) {
                    setCursor(editor.hover(p, screenPoint(e), view()));
                } else if (settingsOpen) {
                    handCursor(settingsScreen.hover(p));
                } else if (inMenu) {
                    handCursor(menu.hoverLevelSelect(p));
                } else if (paused) {
                    handCursor(menu.hoverPause(p));
                } else if (hud.hover(p, world)) {
                    if (hud.buttonHovered()) audio.play(Sfx.UI_HOVER);
                    handCursor(hud.buttonHovered());
                }
            }
            // Presses rather than clicks: Swing drops a click if the mouse moves at all during it.
            @Override public void mousePressed(MouseEvent e) {
                if (editor != null) {
                    editor.press(uiPoint(e), screenPoint(e), SwingUtilities.isLeftMouseButton(e), view());
                    return;
                }
                if (!SwingUtilities.isLeftMouseButton(e)) return;
                Point p = uiPoint(e);
                if (settingsOpen) {
                    if (settingsScreen.press(p)) closeSettings();
                } else if (inMenu) {
                    chooseOnLevelSelect(menu.clickLevelSelect(p));
                } else if (paused) {
                    int item = menu.clickPause(p);
                    if (item >= 0) choosePause(item);
                } else if (hud.buttonAt(p, world)) {
                    playAgain();
                }
            }
            @Override public void mouseReleased(MouseEvent e) {
                if (editor != null) editor.release();
            }
            @Override public void mouseWheelMoved(MouseWheelEvent e) {
                if (editor != null) editor.wheel(e.getPreciseWheelRotation(), e.isShiftDown());
            }
            @Override public void mouseDragged(MouseEvent e) {
                if (editor != null) editor.drag(screenPoint(e), e.isAltDown(), view());
                else if (settingsOpen && SwingUtilities.isLeftMouseButton(e)) settingsScreen.drag(uiPoint(e));
            }
        };
        addMouseListener(mouse);
        addMouseMotionListener(mouse);
        addMouseWheelListener(mouse);

        // Clicking away from the window mid-level pauses it, so nothing
        // happens to the player while you aren't looking.
        addFocusListener(new FocusAdapter() {
            @Override public void focusLost(FocusEvent e) {
                if (switching == 0) pauseIfPlaying();
            }
            @Override public void focusGained(FocusEvent e) {
                switching = 0;
            }
        });
    }

    private void pauseIfPlaying() {
        if (!inMenu && editor == null && !paused && !world.isFinished()) setPaused(true);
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
        if (settingsOpen && settingsScreen.capturing()) {
            settingsScreen.key(c); // every key is a candidate binding
            return;
        }
        String change = audioControls.hotkey(c);
        if (change != null) {
            hud.toast(change);
            return;
        }
        if (settingsOpen) {
            if (settingsScreen.key(c)) closeSettings();
            return;
        }
        if (debug && c == KeyEvent.VK_F2) {
            int idx = inMenu ? menu.levelHighlighted() : levelIndex;
            if (idx >= 0 && idx < Level.COUNT) openEditor(idx);
            return;
        }
        if (inMenu) {
            if (c == KeyEvent.VK_C) {
                audio.play(Sfx.UI_SELECT);
                openSettings();
                settingsScreen.open(SettingsScreen.CONTROLS);
                return;
            }
            chooseOnLevelSelect(menu.levelSelectKey(c));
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
        if (c == KeyEvent.VK_ENTER && Hud.buttonReady(world)) {
            playAgain();
            return;
        }
        if (c == KeyEvent.VK_R && Hud.buttonReady(world)) {
            audio.play(Sfx.UI_SELECT);
            restartLevel();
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

    /** Act on what was chosen on the level select: a level, {@link Menu#OPEN_SETTINGS}, or -1 for nothing. */
    private void chooseOnLevelSelect(int choice) {
        if (choice == -1) return;
        audio.play(Sfx.UI_SELECT);
        if (choice == Menu.OPEN_SETTINGS) openSettings(); else loadLevel(choice);
    }

    /** Whether the window is the borderless one that fills the screen. */
    private boolean fullscreen() {
        return SwingUtilities.getWindowAncestor(this) instanceof javax.swing.JFrame frame && frame.isUndecorated();
    }

    /**
     * Switch the window between a borderless window filling the screen and its
     * normal size (F11, or the settings screen). The view adapts to any window size.
     */
    private void setFullscreen(boolean full) {
        if (!(SwingUtilities.getWindowAncestor(this) instanceof javax.swing.JFrame frame)) return;
        if (full == frame.isUndecorated()) return;
        java.awt.Rectangle before = frame.getBounds();
        switching = MOST_SWITCHING; // the new window takes a moment to get the focus: that's no reason to pause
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
    }

    private java.awt.Rectangle windowedBounds;
    /** Steps to wait for the focus after the window changes mode, before taking it that it went elsewhere. */
    private static final int MOST_SWITCHING = 60;
    private int switching; // steps left of that wait (the level holds still through it), or 0

    private void handCursor(boolean hand) {
        setCursor(Cursor.getPredefinedCursor(hand ? Cursor.HAND_CURSOR : Cursor.DEFAULT_CURSOR));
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

    /** Show the settings screen over the level select or the pause menu. */
    private void openSettings() {
        settingsOpen = true;
        settingsScreen.open();
        setCursor(Cursor.getDefaultCursor());
    }

    /** Back to the screen the settings were opened from. */
    private void closeSettings() {
        settingsOpen = false;
        input.clear(); // the keys may mean something else now
        setCursor(Cursor.getDefaultCursor());
    }

    /** Act on a pause-menu item. */
    private void choosePause(int item) {
        audio.play(Sfx.UI_SELECT);
        if (item == Menu.PAUSE_SETTINGS) {
            openSettings(); // stays paused underneath
            return;
        }
        setPaused(false);
        switch (item) {
            case Menu.PAUSE_RESTART -> restartLevel();
            case Menu.PAUSE_LEVELS -> {
                gameAudio.leftGameplay();
                inMenu = true;
                updateMusic();
                menu.openLevelSelect(levelIndex);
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
     * The victory screen's button: on to the next level, or back to level 1
     * after the last one; or, from a level being edited, back to that.
     */
    private void playAgain() {
        audio.play(Sfx.UI_SELECT);
        if (playingDraft) {
            openEditor(levelIndex);
            return;
        }
        loadLevel(lastLevel() ? 0 : levelIndex + 1);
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
        gameAudio.levelStarted(world);
    }

    /**
     * A fresh run of the current world: record it, and race the best ghost
     * recorded on this layout (if any).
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
            menu.showError(idx, levelLoadFailed(idx, e));
            if (!inMenu) {
                inMenu = true;
                gameAudio.leftGameplay();
                updateMusic();
            }
            return;
        }
        startLevel(idx, next, false);
    }

    /** Play {@code next}: level {@code idx} as it is in its file, or a {@code draft} of it from the editor. */
    private void startLevel(int idx, World next, boolean draft) {
        levelIndex = idx;
        world = next;
        playingDraft = draft;
        inMenu = false;
        updateMusic();
        renderer.forgetLevel();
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
            playingDraft = false;
            renderer.forgetLevel();
            resetRunState();
            startRecording();
            gameAudio.levelStarted(world);
            hud.toast("RELOADED " + Level.file(levelIndex).getFileName());
        } catch (RuntimeException e) {
            System.err.println(e.getMessage());
            hud.toast("RELOAD FAILED: SEE THE TERMINAL");
        }
    }

    /** Debug (F2): stop, and open level {@code idx} (0-based) in the editor, with any changes left there earlier. */
    private void openEditor(int idx) {
        LevelEditor level = drafts.get(idx);
        if (level == null || !level.changed()) {
            try {
                level = new LevelEditor(Level.file(idx));
            } catch (LevelFile.LevelException e) {
                System.err.println(e.getMessage());
                hud.toast(e.getMessage().lines().findFirst().orElse(""));
                return;
            }
            drafts.put(idx, level);
        }
        // Around the player, if it's the level they were in; or the spawn.
        Player at = !inMenu && idx == levelIndex ? world.player : level.world().player;
        setPaused(false);
        if (!inMenu) gameAudio.leftGameplay();
        particles.clear();
        input.releaseMovement();
        editor = new EditorScreen(level, idx, at.x(), at.y(), hud::toast);
        setCursor(Cursor.getDefaultCursor());
    }

    /** Leave the editor: play what's there, or go to the level select. */
    private void closeEditor(boolean play) {
        LevelEditor level = editor.level();
        int idx = editor.index();
        editor = null;
        setCursor(Cursor.getDefaultCursor());
        if (play && level.changed()) {
            startLevel(idx, level.play(), true);
        } else if (play) {
            loadLevel(idx); // as it is in its file, so this counts
        } else {
            inMenu = true;
            updateMusic();
            menu.openLevelSelect(idx);
            try {
                Level.load(idx); // its name, par and records on the menu are the saved file's
            } catch (RuntimeException e) {
                menu.showError(idx, levelLoadFailed(idx, e));
            }
            if (level.changed()) hud.toast("Changes kept until you quit: F2 opens them");
        }
    }

    /** The levels (by number, from 1) with changes in the editor that haven't been saved. */
    List<Integer> unsavedLevels() {
        return drafts.entrySet().stream().filter(e -> e.getValue().changed()).map(e -> e.getKey() + 1).toList();
    }

    /** The level editor if it's open, or null: for the tests. */
    EditorScreen editor() {
        return editor;
    }

    /** Report a level that wouldn't load: all of it to the terminal, its first line (returned) for the menu. */
    private static String levelLoadFailed(int idx, RuntimeException e) {
        String msg = e.getMessage() == null ? e.toString() : e.getMessage();
        System.err.println("Level " + (idx + 1) + " failed to load:\n" + msg);
        String first = msg.lines().findFirst().orElse(msg);
        return "Level " + (idx + 1) + " won't load: " + first;
    }

    /** Clear per-run state (inputs, effects, camera, HUD) at the start of a run. */
    private void resetRunState() {
        input.clear();
        particles.clear();
        camera.reset();       // snap back to the start, no shake
        hitStop = 0;
        hud.reset();          // fades in at the spawn like a respawn
        untimed = playingDraft ? Hud.Untimed.DRAFT : null;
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
            if (!on) usingPad = false;
            System.out.println(on ? "Gamepad connected: " + gamepad.name() : "Gamepad disconnected");
            hud.toast(on ? "GAMEPAD CONNECTED" : "GAMEPAD DISCONNECTED");
            if (!on) pauseIfPlaying();
        }
        if (s.buttons() != 0 || Math.hypot(s.lx(), s.ly()) > PadControls.PRESS) usingPad = true;
        boolean binding = settingsOpen && settingsScreen.capturingButton();
        PadControls.Mode mode = binding ? PadControls.Mode.BIND : inMenu || editor != null || paused || settingsOpen ? PadControls.Mode.MENU
                : Hud.buttonReady(world) ? PadControls.Mode.END_SCREEN : PadControls.Mode.PLAY;
        padControls.update(s, mode, input, world.input(), c -> {
            if (editor != null) return; // that's for the mouse and keyboard
            if (binding) {
                settingsScreen.button(c);
                return;
            }
            // While a new key is being bound, the pad can only cancel.
            if (settingsOpen && settingsScreen.capturing() && c != KeyEvent.VK_ESCAPE) return;
            onKey(c);
        });
    }

    /** The level being played (or paused, or behind the menu): for the tests. */
    World world() {
        return world;
    }

    /** What shows of the level: for the tests. */
    Camera camera() {
        return camera;
    }

    /** What is drawn over the level: for the tests. */
    Hud hud() {
        return hud;
    }

    /** The ghost this run is racing, or null: for the tests. */
    Ghost ghost() {
        return bestGhost;
    }

    /** Whether the settings are open on {@code tab}: for the tests. */
    boolean settingsTab(int tab) {
        return settingsOpen && settingsScreen.tab() == tab;
    }

    /** One step of the game, whichever screen is up. */
    void tick(double dt) {
        pollGamepad();
        hud.tickToast(dt);
        if (switching > 0 && --switching == 0) pauseIfPlaying();
        if (inMenu || editor != null) {
            frame++; // the menu backdrop keeps drifting, and the edited level's water flowing
            return;
        }
        View view = view();
        if (paused) {
            camera.follow(world, view.worldW(), view.worldH(), 0); // only if the window is resized
            return; // the world and its effects hold still
        }
        if (switching > 0) return;
        // Slowed down, the level takes some of the steps: the same ones, so nothing in it changes.
        int speed = world.isFinished() ? 100 : settings.gameSpeed();
        stepDue += speed;
        if (stepDue < 100) return;
        stepDue -= 100;
        camera.updateShake(dt);
        if (hitStop > 0) {
            hitStop = Math.max(0, hitStop - dt); // frozen on the impact frame
            return;
        }
        if (speed < 100 && untimed == null) untimed = Hud.Untimed.SLOWED;
        input.applyTo(world.input());
        world.step(dt);
        recorder.sample(world);
        for (WorldEvent e : world.events()) {
            onEvent(e);
        }
        hud.tickFade(dt);
        hud.tickTip(world, dt);
        gameAudio.update(world, lastLevel());
        particles.update(world, dt, frame);
        camera.follow(world, view.worldW(), view.worldH(), dt);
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
            hud.toast("PEARL! CARRY IT TO THE FLAG");
        } else if (e instanceof WorldEvent.CheckpointReached cr) {
            int idx = world.checkpoints().indexOf(cr.checkpoint());
            recorder.split(idx, cr.time());
            particles.checkpointLit(cr.checkpoint());
            String toast = cr.bankedPearl() ? "CHECKPOINT - PEARL SAFE" : "CHECKPOINT";
            double split = bestGhost != null ? bestGhost.split(idx) : Double.NaN;
            if (!Double.isNaN(split) && untimed == null) toast += "   " + Hud.delta(cr.time() - split);
            hud.toast(toast);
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
            // A slowed run gets you the level and its pearl, but its time doesn't count. A draft's gets nothing.
            boolean timed = untimed == null, draft = untimed == Hud.Untimed.DRAFT;
            boolean newBest = timed && settings.recordTime(levelIndex, f.time());
            if (untimed == Hud.Untimed.SLOWED) settings.recordFinish(levelIndex);
            boolean firstPearl = !draft && f.withPearl() && settings.recordPearl(levelIndex);
            Settings.Medal medal = timed ? Settings.medal(f.time(), world.par()) : Settings.Medal.NONE;
            double vsGhost = timed && bestGhost != null ? f.time() - bestGhost.time() : Double.NaN;
            if (timed) ghosts.offer(levelIndex, recorder.finish(world, f.time()));
            hud.finished(new Hud.RunResult(f.time(), prevBest, newBest, f.withPearl(), firstPearl,
                    medal, medal.compareTo(before) > 0, vsGhost, untimed));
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

    /** Screen pixels to one of Swing's (more than 1 where the desktop is scaled up). */
    double screenScale() {
        GraphicsConfiguration gc = getGraphicsConfiguration();
        return gc == null ? 1 : gc.getDefaultTransform().getScaleX();
    }

    /** How the game fits the window as it is now. */
    private View view() {
        double s = screenScale();
        return getWidth() > 0 && getHeight() > 0
                ? View.fit((int) Math.round(getWidth() * s), (int) Math.round(getHeight() * s))
                : View.fit(VIEW_WIDTH, VIEW_HEIGHT);
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2 = (Graphics2D) g.create();
        // Work in the screen's own pixels, from a whole one, so the art lines up
        // with them: on a desktop scaled by 125%, a title bar can end part way down one.
        AffineTransform at = g2.getTransform();
        g2.setTransform(AffineTransform.getTranslateInstance(
                Math.ceil(at.getTranslateX() - 0.5), Math.ceil(at.getTranslateY() - 0.5)));
        View view = view();
        if (view.x() > 0 || view.y() > 0) { // bars beside the view
            g2.setColor(PixelArt.VOID);
            g2.fillRect(0, 0, view.width() + 2 * view.x() + 1, view.height() + 2 * view.y() + 1);
        }
        g2.translate(view.x(), view.y());
        g2.clipRect(0, 0, view.width(), view.height());

        if (editor != null) {
            editor.paintLevel(g2, view, renderer, particles, frame);
        } else if (inMenu) {
            renderer.paintBackdrop(g2, view, frame);
        } else {
            Ghost.Pose ghost = bestGhost != null && settings.ghostShown() && !world.isFinished()
                    ? bestGhost.at(world.levelTime()) : null;
            renderer.paintWorld(g2, view, world, camera, particles,
                    settings.pearlFound(levelIndex), ghost, frame);
            if (showHitboxes) {
                renderer.paintHitboxes(g2, view, world, camera);
            }
        }
        paintInterface(g2, view);
        g2.dispose();
    }

    /** The HUD or menu on top of the scene. */
    private void paintInterface(Graphics2D g2, View view) {
        Graphics2D g = Ui.scaled(g2, view.uiScale());
        int w = view.uiW(), h = view.uiH();
        if (editor != null) {
            editor.paintInterface(g, view);
            hud.paintToast(g, w);
            g.dispose();
            return;
        }
        if (!inMenu && !paused) { // the pause menu shows the run itself
            hud.paint(g, w, h, world, levelIndex, lastLevel(), settings, usingPad);
            if (debug) hud.paintDebug(g, world);
        }
        if (settingsOpen) {
            settingsScreen.paint(g, w, h, !inMenu, usingPad);
        } else if (inMenu) {
            menu.paintLevelSelect(g, w, h);
        } else if (paused) {
            menu.paintPause(g, w, h, world, levelIndex);
        }
        // The Sound tab shows a volume change itself.
        if (!settingsOpen || settingsScreen.tab() != SettingsScreen.SOUND) hud.paintToast(g, w);
        g.dispose();
    }

    /** Where the mouse is in the window's own pixels. */
    private Point screenPoint(MouseEvent e) {
        double s = screenScale();
        return new Point((int) Math.floor(e.getX() * s), (int) Math.floor(e.getY() * s));
    }

    /** Where the mouse is in the interface's coordinates (see {@link View#uiScale}). */
    private Point uiPoint(MouseEvent e) {
        View view = view();
        double s = screenScale(), ui = view.uiScale();
        return new Point((int) Math.floor((e.getX() * s - view.x()) / ui), (int) Math.floor((e.getY() * s - view.y()) / ui));
    }
}
