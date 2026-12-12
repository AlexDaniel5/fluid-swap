package fluidswap;

import java.awt.Color;
import java.awt.Cursor;
import java.awt.Rectangle;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Polygon;
import java.awt.RenderingHints;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import javax.swing.JPanel;
import javax.swing.Timer;

/** Swing panel: runs the fixed-step loop, reads keys, and draws the world. */
public final class GamePanel extends JPanel {

    // The window is a viewport into the (much larger) world; the camera scrolls.
    public static final int VIEW_WIDTH = 1280;
    public static final int VIEW_HEIGHT = 720;

    private World world;
    private int levelIndex; // 0-based, see Level.build(int)

    private boolean left, right, jump, down;
    private boolean dashHeld; // F is down (a dash fires once per press, not on key repeat)
    private boolean slamHeld; // T is down (likewise one slam per press)
    private boolean formHeld; // E is down (likewise one form switch per press)
    private long frame; // animation counter for the waterfalls

    // Blocks are static, so each is rendered once into a sprite (see
    // renderBlockSprite) and blitted every frame.
    private final Map<Block, BufferedImage> blockSprites = new IdentityHashMap<>();
    // Extra world-space margin when culling against the view, so things that
    // draw slightly outside their bounds (blades, glows) don't pop at the edge.
    private static final int CULL_MARGIN = 32;

    // Camera top-left in world coordinates (eased toward the player each tick).
    private double camX, camY;
    private boolean camInit;

    // Short fade-in played right after a respawn (view-layer only).
    private static final double RESPAWN_FADE = 0.4;

    // Speedrun timer: the World counts play time; when a level is finished the
    // run is recorded here and checked against the saved best.
    private double runTime;      // the finished run's time (s)
    private double prevBest;     // the best before this run (s), or -1
    private boolean newBest;     // this run set a new best

    // Hidden pearls (view side). The carried pearl trails behind the orb,
    // eased toward a spot over its shoulder; picking one up throws sparkles.
    private boolean pearlThisRun;   // the finished run carried the pearl
    private boolean firstPearl;     // ...and it was the first time it was found
    private double carryX, carryY;  // the carried pearl's drawn position (world px)
    private boolean carryInit;
    private final List<double[]> sparkles = new ArrayList<>(); // {x, y, vx, vy, life}
    private static final double SPARKLE_LIFE = 0.6;
    private double respawnFade;

    // Water-exit splash (view-layer only): droplets thrown up from the surface
    // and a short dripping trail shed by the player while they're still wet.
    private static final double SPLASH_GRAVITY = 1400.0; // px / s^2 on droplets
    private static final double DRIP_DURATION = 0.7;     // seconds of dripping
    private static final double SPLASH_COOLDOWN = 0.15;  // ignore surface jitter
    private final List<Droplet> droplets = new ArrayList<>();
    private final Random fx = new Random();
    private double dripTime, dripAccum, splashCooldown;

    // "Play Again" button on the victory overlay (screen space). It fades in
    // with the overlay and becomes clickable once BUTTON_DELAY has passed, so a
    // held key or stray click right at the finish doesn't instantly restart.
    private static final double BUTTON_DELAY = 0.6;
    // The "YOU DIED" screen (enemy deaths) shows its Retry button after the
    // death burst has had a moment to play.
    private static final double DIED_BUTTON_DELAY = 0.9;
    private final Rectangle overlayBtn = new Rectangle();
    private boolean btnHover;

    // Level-select menu (shown when started without a level argument): one
    // numbered button per level, chosen with its number key or a click.
    private boolean inMenu;
    private final Rectangle[] levelBtns = new Rectangle[Level.COUNT];
    {
        for (int i = 0; i < levelBtns.length; i++) levelBtns[i] = new Rectangle();
    }
    private int menuHover = -1;

    // Pause menu (Esc in a level): Resume / Restart level / Level select, plus
    // the same audio row as the level-select menu. The world doesn't step
    // while it is open. Chosen with a click, or ↑/↓ and Enter.
    private static final String[] PAUSE_ITEMS = {"Resume", "Restart level", "Level select"};
    private static final int PAUSE_RESUME = 0, PAUSE_RESTART = 1, PAUSE_LEVELS = 2;
    private boolean paused;
    private final Rectangle[] pauseBtns = new Rectangle[PAUSE_ITEMS.length];
    {
        for (int i = 0; i < pauseBtns.length; i++) pauseBtns[i] = new Rectangle();
    }
    private int pauseSel; // highlighted item (keyboard and mouse share it)

    // Fixed-timestep loop: the simulation always advances in STEP-sized ticks
    // (the same 1/60 s the tests use), as many as real time calls for, so the
    // game runs at the same speed whatever the timer's accuracy. A long stall
    // (window drag, GC) is dropped rather than replayed all at once.
    private static final double STEP = 1 / 60.0;
    private static final int MAX_STEPS_PER_FRAME = 5;
    private long lastNanos = -1;
    private double accumulator;

    // Sound: the manager plays everything; GameAudio turns world events into
    // sounds. The audio settings row lives on the level-select menu, and the
    // same hotkeys work in-game (M mute, -/+ master, [/] effects), where a
    // short toast confirms the change.
    private final AudioManager audio;
    private final GameAudio gameAudio;
    private final Settings settings;
    private static final int SET_MASTER_DOWN = 0, SET_MASTER_UP = 1, SET_SFX_DOWN = 2,
            SET_SFX_UP = 3, SET_MUTE = 4, SET_MASTER_BAR = 10, SET_SFX_BAR = 20;
    private final Rectangle[] settingBtns = new Rectangle[5];
    private final Rectangle[] masterSegs = new Rectangle[AudioManager.VOLUME_STEPS];
    private final Rectangle[] sfxSegs = new Rectangle[AudioManager.VOLUME_STEPS];
    {
        for (int i = 0; i < settingBtns.length; i++) settingBtns[i] = new Rectangle();
        for (int i = 0; i < masterSegs.length; i++) {
            masterSegs[i] = new Rectangle();
            sfxSegs[i] = new Rectangle();
        }
    }
    private int settingHover = -1;
    private static final double TOAST_TIME = 1.4;
    private String toast;
    private double toastTime;
    // Why the last level failed to load (shown on the menu), or null.
    private String loadError;

    private static final class Droplet {
        double x, y, vx, vy, life, maxLife, size;
        boolean smoke; // void wisp from a dash: no gravity, drifts and fades
    }

    // Dash effects (view-layer only): fading afterimages left along the dash
    // path, plus a puff of void smoke where it starts.
    private static final double GHOST_LIFE = 0.22;
    private final List<double[]> ghosts = new ArrayList<>(); // {x, y, life}

    // Slam effects (view-layer only): the dash afterimages are reused for the
    // vertical streak; an impact leaves a flat shockwave spreading along the
    // floor ({x, y, life, wet}) and a kick of marble dust / water.
    private static final double SHOCK_LIFE = 0.35;

    // Impact feedback (view-layer only). Hit-stop freezes the world for a few
    // frames on a big hit so it lands; screen shake jolts the camera and eases
    // off. Shake offsets are rolled once per tick and snapped to the art grid
    // with the camera, so the pixel art stays crisp.
    private double hitStop;              // seconds left of the freeze
    private double shakeTime, shakeDur;  // seconds left / total of the current shake
    private double shakeMag;             // peak offset in world px
    private double shakeX, shakeY;       // this tick's offset
    private final List<double[]> shocks = new ArrayList<>();

    // Debug mode (./debug.sh): outline every hitbox and trigger region. Only
    // available when launched with --debug; H toggles the overlay there.
    private final boolean debug;
    private boolean showHitboxes;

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
        gameAudio = new GameAudio(audio);
        if (!inMenu) {
            gameAudio.levelStarted(world);
        }

        addKeyListener(new KeyAdapter() {
            @Override public void keyPressed(KeyEvent e) {
                int c = e.getKeyCode();
                if (audioHotkey(c)) {
                    return;
                }
                if (inMenu) {
                    int n = levelKey(c);
                    if (n >= 0 && n < Level.COUNT) {
                        audio.play(Sfx.UI_SELECT);
                        loadLevel(n);
                    }
                    return;
                }
                if (paused) {
                    pauseKey(c);
                    return;
                }
                if ((c == KeyEvent.VK_ESCAPE || c == KeyEvent.VK_P) && !world.isFinished()) {
                    setPaused(true);
                    return;
                }
                if ((c == KeyEvent.VK_ENTER || c == KeyEvent.VK_R) && buttonReady()) {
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
                setKey(c, true);
            }
            @Override public void keyReleased(KeyEvent e) { setKey(e.getKeyCode(), false); }
        });

        MouseAdapter mouse = new MouseAdapter() {
            @Override public void mouseMoved(MouseEvent e) {
                if (inMenu) {
                    int h = levelAt(e.getPoint());
                    int sh = settingAt(e.getPoint());
                    if (h != menuHover || sh != settingHover) {
                        // Tick when the pointer arrives on a new control (bar
                        // segments count as one control, so a drag along the bar
                        // doesn't rattle).
                        boolean newLevel = h >= 0 && h != menuHover;
                        boolean newSetting = sh >= 0 && settingGroup(sh) != settingGroup(settingHover);
                        if (newLevel || newSetting) audio.play(Sfx.UI_HOVER);
                        menuHover = h;
                        settingHover = sh;
                        boolean hand = h >= 0 || sh >= 0;
                        setCursor(Cursor.getPredefinedCursor(hand ? Cursor.HAND_CURSOR : Cursor.DEFAULT_CURSOR));
                    }
                    return;
                }
                if (paused) {
                    int h = pauseAt(e.getPoint());
                    int sh = settingAt(e.getPoint());
                    if (h >= 0 && h != pauseSel) {
                        audio.play(Sfx.UI_HOVER);
                        pauseSel = h;
                    }
                    if (sh != settingHover) {
                        if (sh >= 0 && settingGroup(sh) != settingGroup(settingHover)) audio.play(Sfx.UI_HOVER);
                        settingHover = sh;
                    }
                    boolean hand = h >= 0 || sh >= 0;
                    setCursor(Cursor.getPredefinedCursor(hand ? Cursor.HAND_CURSOR : Cursor.DEFAULT_CURSOR));
                    return;
                }
                boolean hover = buttonReady() && overlayBtn.contains(e.getPoint());
                if (hover != btnHover) {
                    btnHover = hover;
                    if (hover) audio.play(Sfx.UI_HOVER);
                    setCursor(Cursor.getPredefinedCursor(hover ? Cursor.HAND_CURSOR : Cursor.DEFAULT_CURSOR));
                }
            }
            @Override public void mouseClicked(MouseEvent e) {
                if (inMenu) {
                    int n = levelAt(e.getPoint());
                    if (n >= 0) {
                        audio.play(Sfx.UI_SELECT);
                        loadLevel(n);
                        return;
                    }
                    int sh = settingAt(e.getPoint());
                    if (sh >= 0) {
                        applySetting(sh);
                    }
                    return;
                }
                if (paused) {
                    int n = pauseAt(e.getPoint());
                    if (n >= 0) {
                        choosePause(n);
                        return;
                    }
                    int sh = settingAt(e.getPoint());
                    if (sh >= 0) {
                        applySetting(sh);
                    }
                    return;
                }
                if (buttonReady() && overlayBtn.contains(e.getPoint())) {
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

        // The timer only wakes the loop; frame() works out how many fixed
        // steps real time calls for. Waking often keeps frames evenly spaced.
        Timer timer = new Timer(2, e -> frame());
        timer.setCoalesce(true);
        timer.start();
    }

    /** One wake of the loop: run the fixed steps real time calls for, then draw once. */
    private void frame() {
        long now = System.nanoTime();
        if (lastNanos < 0) {
            lastNanos = now;
            return;
        }
        accumulator += (now - lastNanos) / 1e9;
        lastNanos = now;
        int steps = 0;
        while (accumulator >= STEP && steps < MAX_STEPS_PER_FRAME) {
            tick(STEP);
            accumulator -= STEP;
            steps++;
        }
        if (steps == MAX_STEPS_PER_FRAME) {
            accumulator = Math.min(accumulator, STEP); // drop the rest of a long stall
        }
        if (steps > 0) {
            repaint();
        }
    }

    // ------------------------------------------------------------ pause menu

    /** Open or close the pause menu. */
    private void setPaused(boolean on) {
        if (on == paused) return;
        paused = on;
        settingHover = -1;
        setCursor(Cursor.getDefaultCursor());
        if (on) {
            pauseSel = PAUSE_RESUME;
            // Drop held movement so nothing is stuck on when play resumes.
            left = right = jump = down = false;
            gameAudio.paused();
            audio.play(Sfx.UI_TOGGLE);
        } else {
            gameAudio.resumed();
        }
        repaint();
    }

    /** Keys while paused: Esc/P resume, ↑/↓ choose, Enter/Space confirm, R restart. */
    private void pauseKey(int c) {
        int n = PAUSE_ITEMS.length;
        switch (c) {
            case KeyEvent.VK_ESCAPE, KeyEvent.VK_P -> choosePause(PAUSE_RESUME);
            case KeyEvent.VK_R -> choosePause(PAUSE_RESTART);
            case KeyEvent.VK_UP, KeyEvent.VK_W -> {
                pauseSel = (pauseSel + n - 1) % n;
                audio.play(Sfx.UI_HOVER);
            }
            case KeyEvent.VK_DOWN, KeyEvent.VK_S -> {
                pauseSel = (pauseSel + 1) % n;
                audio.play(Sfx.UI_HOVER);
            }
            case KeyEvent.VK_ENTER, KeyEvent.VK_SPACE -> choosePause(pauseSel);
            default -> { }
        }
        repaint();
    }

    /** Act on a pause-menu item. */
    private void choosePause(int item) {
        audio.play(Sfx.UI_SELECT);
        setPaused(false);
        switch (item) {
            case PAUSE_RESTART -> {
                world.restart();
                resetRunState();
                gameAudio.retried(world);
            }
            case PAUSE_LEVELS -> {
                gameAudio.leftGameplay();
                audio.stop(Sfx.DIED_TOLL, 350);
                inMenu = true;
                menuHover = -1;
                settingHover = -1;
                setCursor(Cursor.getDefaultCursor());
            }
            default -> { }
        }
    }

    /** Index of the pause-menu button under {@code p}, or -1. */
    private int pauseAt(Point p) {
        for (int i = 0; i < pauseBtns.length; i++) {
            if (pauseBtns[i].contains(p)) return i;
        }
        return -1;
    }

    private void setKey(int code, boolean down) {
        switch (code) {
            case KeyEvent.VK_LEFT, KeyEvent.VK_A -> left = down;
            case KeyEvent.VK_RIGHT, KeyEvent.VK_D -> right = down;
            case KeyEvent.VK_SPACE, KeyEvent.VK_UP, KeyEvent.VK_W -> {
                // Latch the press itself, so a tap that starts and ends
                // between two steps still jumps (World buffers it briefly).
                if (down && !jump) {
                    world.input().pressJump();
                }
                jump = down;
            }
            case KeyEvent.VK_DOWN, KeyEvent.VK_S -> this.down = down;
            case KeyEvent.VK_F -> {
                if (down && !dashHeld) {
                    world.input().pressDash();
                }
                dashHeld = down;
            }
            case KeyEvent.VK_T -> {
                if (down && !slamHeld) {
                    world.input().pressSlam();
                }
                slamHeld = down;
            }
            case KeyEvent.VK_E -> {
                if (down && !formHeld) {
                    world.input().pressForm();
                }
                formHeld = down;
            }
        }
    }

    /** True when the victory "Play Again" or the death "Retry" button is clickable. */
    private boolean buttonReady() {
        if (world.isFinished()) {
            return world.finishElapsed() >= BUTTON_DELAY;
        }
        return world.isDead() && world.killedByEnemy() && world.deathElapsed() >= DIED_BUTTON_DELAY;
    }

    /** True on the last level (its victory button returns to level 1). */
    private boolean lastLevel() {
        return levelIndex == Level.COUNT - 1;
    }

    /**
     * The overlay button: after a win, load the next level (or go back to
     * level 1 after the last one); after an enemy death, retry this level.
     */
    private void playAgain() {
        audio.play(Sfx.UI_SELECT);
        if (world.isFinished()) {
            loadLevel(lastLevel() ? 0 : levelIndex + 1);
        } else {
            world.restart();
            resetRunState();
            gameAudio.retried(world);
        }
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
            }
            return;
        }
        loadError = null;
        levelIndex = idx;
        world = next;
        blockSprites.clear();
        inMenu = false;
        settingHover = -1;
        resetRunState();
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
            blockSprites.clear();
            resetRunState();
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

    /** Clear per-run state (inputs, effects, camera) at the start of a level or retry. */
    private void resetRunState() {
        left = right = jump = down = dashHeld = slamHeld = formHeld = false;
        droplets.clear();
        ghosts.clear();
        shocks.clear();
        dripTime = dripAccum = splashCooldown = 0;
        newBest = false;
        pearlThisRun = firstPearl = false;
        carryInit = false;
        sparkles.clear();
        respawnFade = RESPAWN_FADE; // fade in at the spawn like a respawn
        camInit = false;            // snap the camera back to the start
        hitStop = shakeTime = shakeX = shakeY = 0;
        btnHover = false;
        setCursor(Cursor.getDefaultCursor());
        requestFocusInWindow();
    }

    private void tick(double dt) {
        toastTime = Math.max(0, toastTime - dt);
        if (inMenu) {
            frame++; // the menu backdrop keeps drifting
            return;
        }
        if (paused) {
            return; // the world and its effects hold still
        }
        updateShake(dt);
        if (hitStop > 0) {
            hitStop = Math.max(0, hitStop - dt); // frozen on the impact frame
            return;
        }
        world.input().move((right ? 1 : 0) - (left ? 1 : 0));
        if (jump) {
            world.input().pressJump();
        }
        world.input().holdUp(jump);    // hold up/jump to climb a waterfall
        world.input().holdDown(down);  // hold down to descend a waterfall
        world.step(dt);
        for (WorldEvent e : world.events()) {
            onEvent(e);
        }
        if (respawnFade > 0) {
            respawnFade = Math.max(0, respawnFade - dt);
        }
        gameAudio.update(world, lastLevel());
        updatePearlFx(dt);
        updateDashFx(dt);
        updateSlamFx(dt);
        updateSplash(dt);
        updateCamera(dt);
        frame++;
    }

    /**
     * React to one thing that happened in the world's last step: the bursts,
     * shakes and screens that start at that moment. (Continuous effects, like
     * the dash's afterimages, follow the player's state in the update methods.)
     */
    private void onEvent(WorldEvent e) {
        if (e instanceof WorldEvent.Dashed d) {
            dashPuff(d);
        } else if (e instanceof WorldEvent.SlamStarted s) {
            slamPuff(s);
        } else if (e instanceof WorldEvent.SlamBounced b) {
            slamImpactFx(b);
        } else if (e instanceof WorldEvent.BlocksBroken b) {
            for (Block blk : b.blocks()) smashFx(blk);
            impact(0.07, 10, 0.3);
        } else if (e instanceof WorldEvent.PearlCollected pc) {
            pearlPickupFx(pc.pearl());
        } else if (e instanceof WorldEvent.WaterExited x) {
            if (splashCooldown == 0) {
                spawnSplash(x);
                splashCooldown = SPLASH_COOLDOWN;
            }
        } else if (e instanceof WorldEvent.Died d) {
            if (d.cause() == World.DeathCause.PIT) {
                shake(4, 0.25); // a fall into the void: just a shudder
            } else {
                impact(0.10, 9, 0.35); // pricked, doused or boiled: a sharp hit
            }
        } else if (e instanceof WorldEvent.Respawned) {
            respawnFade = RESPAWN_FADE; // back at the spawn: fade in from dark
        } else if (e instanceof WorldEvent.Finished f) {
            runTime = f.time();
            prevBest = settings.bestTime(levelIndex);
            newBest = settings.recordTime(levelIndex, runTime);
            pearlThisRun = f.withPearl();
            firstPearl = pearlThisRun && settings.recordPearl(levelIndex);
        }
    }

    /** A puff of void smoke where a dash starts, blown back behind it. */
    private void dashPuff(WorldEvent.Dashed e) {
        double r = world.player.radius;
        for (int i = 0; i < 14; i++) {
            Droplet d = new Droplet();
            d.smoke = true;
            d.x = e.x() - e.facing() * r * 0.6 + (fx.nextDouble() - 0.5) * 8;
            d.y = e.y() + (fx.nextDouble() - 0.5) * r * 1.6;
            d.vx = -e.facing() * (60 + fx.nextDouble() * 160);
            d.vy = (fx.nextDouble() - 0.5) * 120 - 30;
            d.life = d.maxLife = 0.3 + fx.nextDouble() * 0.3;
            d.size = 1 + fx.nextInt(2);
            droplets.add(d);
        }
    }

    /** The dash's afterimages while it runs; age them. */
    private void updateDashFx(double dt) {
        Player p = world.player;
        for (Iterator<double[]> it = ghosts.iterator(); it.hasNext(); ) {
            double[] gh = it.next();
            gh[2] -= dt;
            if (gh[2] <= 0) it.remove();
        }
        if (p.dashing() && !world.isDead()) {
            ghosts.add(new double[] {p.pos.x, p.pos.y, GHOST_LIFE});
            // A thin streak of wisps shed from the trailing edge.
            Droplet d = new Droplet();
            d.smoke = true;
            d.x = p.pos.x - p.facing * p.radius;
            d.y = p.pos.y + (fx.nextDouble() - 0.5) * p.radius * 1.4;
            d.vx = -p.facing * 40;
            d.vy = -20 - fx.nextDouble() * 30;
            d.life = d.maxLife = 0.25 + fx.nextDouble() * 0.2;
            d.size = 1;
            droplets.add(d);
        }
    }

    /**
     * Slam: a puff above the orb as it starts, a vertical afterimage streak
     * while it drives down, and a shockwave + debris kick on impact.
     */
    private void updateSlamFx(double dt) {
        Player p = world.player;
        if (p.slamming() && !world.isDead()) {
            // Denser while the boost is strong; thins out as it decays.
            if (p.slamBoost > World.SLAM_SPEED * 0.25 || frame % 2 == 0) {
                ghosts.add(new double[] {p.pos.x, p.pos.y, GHOST_LIFE});
            }
        }
        for (Iterator<double[]> it = shocks.iterator(); it.hasNext(); ) {
            double[] sh = it.next();
            sh[2] -= dt;
            if (sh[2] <= 0) it.remove();
        }
    }

    /** A puff above the orb as a slam starts. */
    private void slamPuff(WorldEvent.SlamStarted e) {
        double r = world.player.radius;
        for (int i = 0; i < 10; i++) {
            Droplet d = new Droplet();
            d.smoke = true;
            d.x = e.x() + (fx.nextDouble() - 0.5) * r * 1.6;
            d.y = e.y() - r * 0.6;
            d.vx = (fx.nextDouble() - 0.5) * 160;
            d.vy = -(40 + fx.nextDouble() * 120);
            d.life = d.maxLife = 0.25 + fx.nextDouble() * 0.25;
            d.size = 1 + fx.nextInt(2);
            droplets.add(d);
        }
    }

    /** A slam's impact: hit-stop and shake, a shockwave along the floor, and debris (or churn). */
    private void slamImpactFx(WorldEvent.SlamBounced e) {
        Player p = world.player;
        boolean wet = e.inWater();
        double x = e.x(), y = e.y();
        if (wet) impact(0.03, 3, 0.15); else impact(0.05, 7, 0.25);
        shocks.add(new double[] {x, y, SHOCK_LIFE, wet ? 1 : 0});
        int count = wet ? 10 : 20;
        for (int i = 0; i < count; i++) {
            double side = fx.nextBoolean() ? 1 : -1;
            if (wet) {
                // Bubbly churn off the pool floor: slow, pale.
                addDroplet(x + side * fx.nextDouble() * p.radius, y - 2,
                        side * (40 + fx.nextDouble() * 120), -(60 + fx.nextDouble() * 140),
                        0.3 + fx.nextDouble() * 0.2, 2 + fx.nextDouble() * 2);
            } else {
                // Marble chips and void dust thrown out low along the floor.
                Droplet d = new Droplet();
                d.smoke = i % 2 == 0;
                d.x = x + side * fx.nextDouble() * p.radius;
                d.y = y - 2;
                d.vx = side * (120 + fx.nextDouble() * 260);
                d.vy = -(80 + fx.nextDouble() * (d.smoke ? 80 : 320));
                d.life = d.maxLife = 0.3 + fx.nextDouble() * 0.3;
                d.size = d.smoke ? 1 + fx.nextInt(2) : 2 + fx.nextDouble() * 4;
                droplets.add(d);
            }
        }
    }

    /** A pearl pickup: sparkles, a moment of hit-stop and a toast; the pearl starts trailing from its spot. */
    private void pearlPickupFx(Pearl pl) {
        for (int i = 0; i < 18; i++) {
            double a = i * 2 * Math.PI / 18 + fx.nextDouble() * 0.3;
            double sp = 90 + fx.nextDouble() * 160;
            sparkles.add(new double[] {pl.centerX(), pl.centerY(), Math.cos(a) * sp,
                    Math.sin(a) * sp, SPARKLE_LIFE * (0.6 + fx.nextDouble() * 0.4)});
        }
        carryX = pl.centerX();
        carryY = pl.centerY();
        carryInit = true;
        hitStop = Math.max(hitStop, 0.04);
        showToast("PEARL! CARRY IT TO THE FLAG");
    }

    /** The pickup sparkles, and the carried pearl easing after the orb. */
    private void updatePearlFx(double dt) {
        for (Iterator<double[]> it = sparkles.iterator(); it.hasNext(); ) {
            double[] sp = it.next();
            sp[0] += sp[2] * dt;
            sp[1] += sp[3] * dt;
            sp[2] *= Math.max(0, 1 - 4 * dt);
            sp[3] = sp[3] * Math.max(0, 1 - 4 * dt) + 60 * dt; // slow, then drift down
            sp[4] -= dt;
            if (sp[4] <= 0) it.remove();
        }
        Player p = world.player;
        if (world.carryingPearl()) {
            double tx = p.pos.x - p.facing * 30, ty = p.pos.y - 26;
            if (!carryInit) {
                carryX = tx;
                carryY = ty;
                carryInit = true;
            }
            double k = Math.min(1.0, 8.0 * dt);
            carryX += (tx - carryX) * k;
            carryY += (ty - carryY) * k;
        } else {
            carryInit = false;
        }
    }

    /** A big hit: freeze for {@code stop} seconds and shake the camera. */
    private void impact(double stop, double mag, double dur) {
        hitStop = Math.max(hitStop, stop);
        shake(mag, dur);
    }

    /** Start a camera shake of {@code mag} world px easing out over {@code dur} s (the stronger shake wins). */
    private void shake(double mag, double dur) {
        double now = shakeTime > 0 ? shakeMag * (shakeTime / shakeDur) * (shakeTime / shakeDur) : 0;
        if (mag >= now) {
            shakeMag = mag;
            shakeTime = shakeDur = dur;
        }
    }

    /** Roll this tick's shake offset; it fades out quadratically. */
    private void updateShake(double dt) {
        if (shakeTime <= 0) {
            shakeX = shakeY = 0;
            return;
        }
        double k = shakeTime / shakeDur;
        double amp = shakeMag * k * k;
        shakeX = (fx.nextDouble() * 2 - 1) * amp;
        shakeY = (fx.nextDouble() * 2 - 1) * amp;
        shakeTime = Math.max(0, shakeTime - dt);
    }

    /** A cracked slab bursts: marble chunks rain down across its width, plus dust. */
    private void smashFx(Block b) {
        if (b == null) return;
        shocks.add(new double[] {b.centerX(), b.top(), SHOCK_LIFE, 0});
        int count = (int) (b.width / 5);
        for (int i = 0; i < count; i++) {
            Droplet d = new Droplet();
            d.smoke = i % 3 == 0;
            d.x = b.left() + fx.nextDouble() * b.width;
            d.y = b.top() + fx.nextDouble() * b.height;
            d.vx = (d.x - b.centerX()) * 1.5 + (fx.nextDouble() - 0.5) * 120;
            d.vy = d.smoke ? -(20 + fx.nextDouble() * 60) : -(fx.nextDouble() * 220);
            d.life = d.maxLife = 0.5 + fx.nextDouble() * 0.4;
            d.size = d.smoke ? 1 + fx.nextInt(2) : 3 + fx.nextDouble() * 5;
            droplets.add(d);
        }
    }

    /** Spawn a splash when the player leaves water, then advance all particles. */
    private void updateSplash(double dt) {
        splashCooldown = Math.max(0, splashCooldown - dt);

        // While still wet, the player sheds the odd drip as they fly.
        Player p = world.player;
        if (dripTime > 0) {
            dripTime = Math.max(0, dripTime - dt);
            if (p.inWater || world.isDead()) {
                dripTime = 0;
            } else {
                dripAccum += dt * 30 * (dripTime / DRIP_DURATION); // tapers off
                while (dripAccum >= 1) {
                    dripAccum -= 1;
                    addDroplet(p.pos.x + (fx.nextDouble() - 0.5) * p.radius * 1.6,
                            p.pos.y + p.radius * 0.6,
                            p.vel.x * 0.3 + (fx.nextDouble() - 0.5) * 40,
                            p.vel.y * 0.2 + 40,
                            0.35 + fx.nextDouble() * 0.25, 2 + fx.nextDouble() * 2);
                }
            }
        }

        for (Iterator<Droplet> it = droplets.iterator(); it.hasNext(); ) {
            Droplet d = it.next();
            d.life -= dt;
            if (d.life <= 0) {
                it.remove();
                continue;
            }
            if (d.smoke) {
                double drag = Math.max(0, 1 - 6 * dt);
                d.vx *= drag;
                d.vy = d.vy * drag - 40 * dt; // curls gently upward
            } else {
                d.vy += SPLASH_GRAVITY * dt;
            }
            d.x += d.vx * dt;
            d.y += d.vy * dt;
        }
    }

    /**
     * Burst of droplets thrown out of whichever edge the player left through,
     * scaled by how hard they were moving out of it.
     */
    private void spawnSplash(WorldEvent.WaterExited e) {
        double x = e.x(), y = e.y();
        double nx = e.nx(), ny = e.ny(); // outward normal
        double tx = -ny, ty = nx;        // along the edge
        double vx = e.vx(), vy = e.vy();

        // Power from speed out through the edge: the surface is judged against
        // the exit burst, a side against top swim speed.
        double outSpeed = Math.max(0, vx * nx + vy * ny);
        double maxOut = ny != 0 ? World.WATER_EXIT_JUMP_SPEED : World.WATER_SPEED;
        double power = Math.min(1.0, outSpeed / maxOut);
        double strength = 0.4 + 0.6 * power;
        double r = world.player.radius;
        double along = vx * tx + vy * ty; // carried along the edge

        int count = (int) (10 + 22 * strength);
        double base = Math.atan2(ny, nx);
        for (int i = 0; i < count; i++) {
            // Fan outward, mostly within ±60° of the edge's normal.
            double ang = base + (fx.nextDouble() - 0.5) * (Math.PI * 2 / 3);
            double speed = (180 + fx.nextDouble() * 320) * strength;
            double off = (fx.nextDouble() - 0.5) * r * 2; // spread along the edge
            addDroplet(x + tx * off, y + ty * off,
                    Math.cos(ang) * speed + tx * along * 0.35,
                    Math.sin(ang) * speed + ty * along * 0.35,
                    0.5 + fx.nextDouble() * 0.5, 2.5 + fx.nextDouble() * 4 * strength);
        }

        dripTime = DRIP_DURATION;
        dripAccum = 0;
    }

    private void addDroplet(double x, double y, double vx, double vy, double life, double size) {
        Droplet d = new Droplet();
        d.x = x; d.y = y; d.vx = vx; d.vy = vy;
        d.life = d.maxLife = life;
        d.size = size;
        droplets.add(d);
    }

    /** Ease the camera toward keeping the player centered, clamped to the world. */
    private void updateCamera(double dt) {
        int viewW = getWidth() > 0 ? getWidth() : VIEW_WIDTH;
        int viewH = getHeight() > 0 ? getHeight() : VIEW_HEIGHT;
        Player p = world.player;

        double targetX = clampCam(p.pos.x - viewW / 2.0, (int) world.width(), viewW);
        double targetY = clampCam(p.pos.y - viewH / 2.0, (int) world.height(), viewH);

        if (!camInit) {              // snap on the first frame, then ease
            camX = targetX;
            camY = targetY;
            camInit = true;
            return;
        }
        double k = Math.min(1.0, 10.0 * dt); // follow stiffness
        camX += (targetX - camX) * k;
        camY += (targetY - camY) * k;
    }

    /** Clamp a camera edge so the view stays inside the world (centering if smaller). */
    private static double clampCam(double v, int worldSize, int viewSize) {
        if (worldSize <= viewSize) {
            return (worldSize - viewSize) / 2.0; // world narrower than view: center it
        }
        return Math.max(0, Math.min(worldSize - viewSize, v));
    }

    // ------------------------------------------------------------------
    // Rendering — pale "white palace" pixel art.
    //
    // The world is drawn into a small canvas where one canvas pixel is one
    // art pixel (PX screen pixels wide), with antialiasing off, then blown up
    // with nearest-neighbour scaling so every edge is a crisp, chunky pixel.
    // All world drawing below works in grid units (world px / PX).
    // ------------------------------------------------------------------

    /** Screen pixels per art pixel. */
    private static final int PX = 4;

    // Palette: ivory marble, cool lavender-grey shadow, a touch of pale gold,
    // and the black void as the only deep tone.
    private static final Color OUTLINE      = new Color(86, 82, 106);
    private static final Color MARBLE_HI    = new Color(253, 252, 249);
    private static final Color MARBLE       = new Color(238, 236, 238);
    private static final Color MARBLE_MID   = new Color(218, 216, 226);
    private static final Color MARBLE_SHADE = new Color(190, 188, 206);
    private static final Color GOLD         = new Color(228, 206, 142);
    private static final Color GOLD_DARK    = new Color(178, 150, 96);
    private static final Color VOID         = new Color(16, 14, 24);
    private static final Color VOID_EDGE    = new Color(44, 40, 60);
    private static final Color SKY_TOP      = new Color(246, 245, 250);
    private static final Color SKY_BOTTOM   = new Color(204, 202, 220);
    private static final Color SPIRE_FAR    = new Color(226, 224, 236);
    private static final Color SPIRE_NEAR   = new Color(212, 210, 226);
    private static final Color SPIRE_NEAR_HI = new Color(234, 233, 242);

    // 4x4 ordered-dither thresholds (0..15) for the stepped sky gradient.
    private static final int[][] BAYER = {
        {0, 8, 2, 10}, {12, 4, 14, 6}, {3, 11, 1, 9}, {15, 7, 13, 5}
    };

    // Blocks are static, so each is rendered once into a grid-sized sprite.
    // BLOCK_PAD (grid px) leaves room for trim that pokes past the box.
    private static final int BLOCK_PAD = 4;

    private BufferedImage canvas;   // low-res world canvas
    private BufferedImage skyImage; // cached dithered gradient (per canvas size)

    /** World px -> grid px (floor, so adjacent shapes tile without gaps). */
    private static int gx(double world) {
        return (int) Math.floor(world / PX);
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        int viewW = getWidth() > 0 ? getWidth() : VIEW_WIDTH;
        int viewH = getHeight() > 0 ? getHeight() : VIEW_HEIGHT;
        int lw = (viewW + PX - 1) / PX, lh = (viewH + PX - 1) / PX;
        if (canvas == null || canvas.getWidth() != lw || canvas.getHeight() != lh) {
            canvas = new BufferedImage(lw, lh, BufferedImage.TYPE_INT_RGB);
            skyImage = null;
        }

        if (inMenu) {
            paintMenu((Graphics2D) g, lw, lh, viewW, viewH);
            return;
        }

        // Camera snapped to the art-pixel grid so nothing shimmers as it scrolls.
        int camGX = (int) Math.round((camX + shakeX) / PX);
        int camGY = (int) Math.round((camY + shakeY) / PX);

        Graphics2D c = canvas.createGraphics();
        c.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);
        c.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_SPEED);
        drawBackdrop(c, lw, lh, camGX, camGY);

        c.translate(-camGX, -camGY);
        // World-space view rectangle for culling.
        double vl = camGX * PX - CULL_MARGIN, vt = camGY * PX - CULL_MARGIN;
        double vr = camGX * PX + viewW + CULL_MARGIN, vb = camGY * PX + viewH + CULL_MARGIN;

        for (Waterfall f : world.waterfalls()) {
            if (f.overlaps(vl, vt, vr, vb)) drawWaterfall(c, f);
        }
        for (Water w : world.waters()) {
            if (w.overlaps(vl, vt, vr, vb)) {
                if (w.kind == Water.Kind.LAVA) drawLava(c, w); else drawWater(c, w);
            }
        }
        for (Block b : world.blocks()) {
            if (b.overlaps(vl, vt, vr, vb)) {
                c.drawImage(blockSprite(b), gx(b.x) - BLOCK_PAD, gx(b.y) - BLOCK_PAD, null);
            }
        }
        for (Hazard h : world.hazards()) {
            if (h.overlaps(vl, vt, vr, vb)) drawHazard(c, h);
        }
        for (Platform pf : world.platforms()) {
            if (pf.right() < vl || pf.left() > vr || pf.top() < vt || pf.top() > vb) continue;
            drawPlatform(c, pf);
        }
        for (Urchin u : world.urchins()) {
            double o = u.outerRadius();
            if (u.x + o < vl || u.x - o > vr || u.y + o < vt || u.y - o > vb) continue;
            drawUrchin(c, u);
        }
        for (Finish gf : world.finishes()) {
            if (gf.overlaps(vl, vt, vr, vb)) drawFinish(c, gf);
        }
        boolean foundBefore = settings.pearlFound(levelIndex);
        for (Pearl pl : world.pearls()) {
            if (!pl.collected && pl.overlaps(vl, vt, vr, vb)) {
                // Bob gently; a pearl already found in an earlier run is a ghost
                // (still collectable, so a full-clear run can carry it again).
                double bob = Math.sin(frame * 0.07) * 1.0;
                drawPearl(c, pl.centerX() / PX, pl.centerY() / PX + bob, foundBefore ? 110 : 255, true);
            }
        }

        Player p = world.player;
        drawShocks(c);
        drawGhosts(c, p);
        if (!world.isDead()) {
            drawPlayer(c, p);
            if (!world.isFinished() && world.formSwitchUnsafe()) {
                drawSwitchWarning(c, p);
            }
        } else {
            drawDeathBurst(c);
        }
        drawSplash(c);
        if (!world.isDead() && world.carryingPearl() && carryInit) {
            drawPearl(c, carryX / PX, carryY / PX + Math.sin(frame * 0.12) * 0.6, 255, false);
        }
        drawSparkles(c);
        c.dispose();

        // Blow the canvas up to the window with hard nearest-neighbour pixels.
        Graphics2D g2 = (Graphics2D) g;
        g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);
        g2.drawImage(canvas, 0, 0, lw * PX, lh * PX, null);

        if (showHitboxes) {
            drawHitboxes(g2, camGX * PX, camGY * PX, viewW, viewH);
        }

        // HUD and overlays (screen space, but still drawn on the pixel grid).
        if (world.isFinished()) {
            drawVictoryOverlay(g2, viewW, viewH);
        } else if (world.isDead() && world.killedByEnemy()) {
            drawDiedOverlay(g2, viewW, viewH);
        } else if (world.isDead()) {
            // Sink into the void toward the moment of respawn.
            int a = (int) Math.min(210, (world.deathElapsed() / World.DEATH_DURATION) * 230);
            g2.setColor(withAlpha(VOID, a));
            g2.fillRect(0, 0, viewW, viewH);
            pixelText(g2, "Lost to the depths…", viewW / 2, viewH / 2, 12, 3,
                    withAlpha(MARBLE_HI, Math.min(255, a + 40)), null, true);
        } else {
            if (respawnFade > 0) {
                int a = (int) ((respawnFade / RESPAWN_FADE) * 190);
                g2.setColor(withAlpha(VOID, a));
                g2.fillRect(0, 0, viewW, viewH);
            }
            String medium = switch (p.medium()) {
                case WATERFALL -> "WATERFALL (climb)";
                case WATER -> "WATER (fast)";
                case LAND -> "LAND (slow)";
                case AIR -> "AIR (medium)";
            };
            Color hud = new Color(104, 100, 128);
            pixelText(g2, "Move: A/D or ←/→   Jump/Swim/Climb up: Space/W/↑   Climb down: S/↓   Dash: F   Slam: T   Form: E   Pause: Esc   Mute: M",
                    12, 22, 9, 2, hud, MARBLE_HI, false);
            String dash = p.dashing() ? "DASHING"
                    : p.dashReady && p.dashCooldown == 0 ? "ready" : "spent";
            String slam = p.slamming() ? "SLAMMING"
                    : p.slamReady && p.slamCooldown == 0 ? "ready" : "spent";
            pixelText(g2, "Medium: " + medium + "   speed=" + (int) world.activeMoveSpeed()
                    + "   dash: " + dash + "   slam: " + slam,
                    12, 44, 9, 2, hud, MARBLE_HI, false);
            String form = p.form == Player.Form.FIRE ? "FIRE (lava-proof)" : "WATER (water-proof)";
            String swap = world.formSwitchUnsafe() ? "[E: UNSAFE here]" : "[E to switch]";
            pixelText(g2, "Level " + (levelIndex + 1) + ": " + Level.name(levelIndex)
                    + "   Form: " + form + "  " + swap,
                    12, 66, 9, 2, hud, MARBLE_HI, false);
            drawTimer(g2, viewW);
        }
        drawToast(g2, viewW);
        if (paused) {
            drawPauseOverlay(g2, viewW, viewH);
        }
    }

    /** The pause menu: dim the frozen scene, then the title, buttons and audio row. */
    private void drawPauseOverlay(Graphics2D g2, int viewW, int viewH) {
        g2.setColor(withAlpha(VOID, 170));
        g2.fillRect(0, 0, viewW, viewH);
        int scale = Math.max(4, viewW / 200);
        int ty = viewH / 4;
        pixelText(g2, "PAUSED", viewW / 2, ty, 18, scale, MARBLE_HI, VOID_EDGE, true);
        pixelText(g2, "Level " + (levelIndex + 1) + ": " + Level.name(levelIndex)
                + "    Time " + Settings.formatTime(world.levelTime())
                + "    Best " + Settings.formatTime(settings.bestTime(levelIndex)), viewW / 2, ty + 36,
                10, 2, MARBLE_SHADE, null, true);

        int bw = 320, bh = 52, gap = 16;
        int bx = (viewW / 2 - bw / 2) / PX * PX;
        int y = (ty + 72) / PX * PX;
        for (int i = 0; i < PAUSE_ITEMS.length; i++) {
            pauseBtns[i].setBounds(bx, y + i * (bh + gap), bw, bh);
            drawPixelButton(g2, PAUSE_ITEMS[i], pauseBtns[i], i == pauseSel, 12, 2);
        }
        int below = y + PAUSE_ITEMS.length * (bh + gap);
        pixelText(g2, "Esc resume    ↑/↓ + Enter choose    R restart", viewW / 2, below + 24,
                8, 2, MARBLE_SHADE, null, true);
        drawAudioSettings(g2, viewW, below + 56, MARBLE_SHADE);
    }

    /** The running level timer and this level's best, right-aligned under the controls line. */
    private void drawTimer(Graphics2D g2, int viewW) {
        String time = Settings.formatTime(world.levelTime());
        String best = "BEST " + Settings.formatTime(settings.bestTime(levelIndex));
        int bestW = pixelTextWidth(best, 9, 2);
        // Fixed-width slot for the time so the digits don't jiggle the layout.
        int timeW = pixelTextWidth("00:00.00", 14, 2);
        int right = viewW - 16;
        pixelText(g2, best, right - bestW, 66, 9, 2, new Color(104, 100, 128), MARBLE_HI, false);
        pixelText(g2, time, right - timeW, 48, 14, 2, new Color(40, 36, 58), MARBLE_HI, false);
        String pearl = world.carryingPearl() ? "PEARL: CARRYING"
                : settings.pearlFound(levelIndex) ? "PEARL: FOUND" : "PEARL: ?";
        int pw = pixelTextWidth(pearl, 9, 2);
        pixelText(g2, pearl, right - pw, 88, 9, 2,
                world.carryingPearl() ? GOLD_DARK : new Color(104, 100, 128), MARBLE_HI, false);
    }

    /** The in-game confirmation of an audio hotkey, fading out at the end. */
    private void drawToast(Graphics2D g2, int viewW) {
        if (toastTime <= 0 || toast == null) return;
        int a = (int) (255 * Math.min(1.0, toastTime / 0.3));
        pixelText(g2, toast, viewW / 2, 110, 10, 2, withAlpha(new Color(40, 36, 58), a),
                withAlpha(MARBLE_HI, a), true);
    }

    // ------------------------------------------------------------------ menu

    /** Digit key (1-9, top row or keypad) to a 0-based level index, or -1. */
    private static int levelKey(int code) {
        if (code >= KeyEvent.VK_1 && code <= KeyEvent.VK_9) return code - KeyEvent.VK_1;
        if (code >= KeyEvent.VK_NUMPAD1 && code <= KeyEvent.VK_NUMPAD9) return code - KeyEvent.VK_NUMPAD1;
        return -1;
    }

    /** Index of the level button under {@code p}, or -1. */
    private int levelAt(Point p) {
        for (int i = 0; i < levelBtns.length; i++) {
            if (levelBtns[i].contains(p)) return i;
        }
        return -1;
    }

    /** Level-select menu: the drifting backdrop, a title, and one numbered button per level. */
    private void paintMenu(Graphics2D g2, int lw, int lh, int viewW, int viewH) {
        Graphics2D c = canvas.createGraphics();
        c.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);
        c.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_SPEED);
        drawBackdrop(c, lw, lh, 0, 0);
        c.dispose();

        g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);
        g2.drawImage(canvas, 0, 0, lw * PX, lh * PX, null);

        pixelText(g2, "FLUID SWAP", viewW / 2, viewH / 3, 18, Math.max(3, viewW / 240),
                new Color(40, 36, 58), GOLD, true);

        int bw = 160, bh = 160, gap = 40;
        int total = Level.COUNT * bw + (Level.COUNT - 1) * gap;
        if (total > viewW - 80 && Level.COUNT > 0) {
            // Many levels: shrink the buttons (on the art grid) to fit the window.
            gap = 20;
            bw = Math.max(64, ((viewW - 80 - (Level.COUNT - 1) * gap) / Level.COUNT) / PX * PX);
            total = Level.COUNT * bw + (Level.COUNT - 1) * gap;
        }
        int x0 = (viewW - total) / 2 / PX * PX;
        int y = (viewH / 2 - bh / 2 + 40) / PX * PX;
        for (int i = 0; i < Level.COUNT; i++) {
            levelBtns[i].setBounds(x0 + i * (bw + gap), y, bw, bh);
            drawNumberButton(g2, String.valueOf(i + 1), levelBtns[i], i == menuHover);
            drawMenuPearl(g2, levelBtns[i].x + bw - 28, levelBtns[i].y + 28, settings.pearlFound(i));
            double best = settings.bestTime(i);
            pixelText(g2, best < 0 ? "no time yet" : "BEST " + Settings.formatTime(best),
                    levelBtns[i].x + bw / 2, y + bh + 28, 8, 2,
                    best < 0 ? new Color(150, 146, 170) : GOLD_DARK, null, true);
        }
        int found = settings.pearlsFound(Level.COUNT);
        pixelText(g2, "Press 1-" + Level.COUNT + " or click a level      PEARLS " + found + "/" + Level.COUNT,
                viewW / 2, y + bh + 60, 8, 2, new Color(104, 100, 128), null, true);
        drawAudioSettings(g2, viewW, y + bh + 96, new Color(104, 100, 128));
        if (Level.COUNT == 0) {
            loadError = "NO LEVEL FILES FOUND IN " + Level.dir().getPath();
        }
        if (loadError != null) {
            pixelText(g2, loadError, viewW / 2, y - 24, 8, 2, new Color(196, 52, 52), null, true);
        }
    }

    /** The pearl marker in a level button's corner: a pearl if found, an empty ring if not. */
    private void drawMenuPearl(Graphics2D g2, int cx, int cy, boolean found) {
        if (found) {
            // A gold disc with a dark rim and a glint, drawn on the art grid.
            Graphics2D d = (Graphics2D) g2.create();
            d.translate(cx, cy);
            d.scale(PX, PX);
            d.setColor(OUTLINE);
            blob(d, 0, 0, 4, 4);
            d.setColor(GOLD);
            blob(d, 0, 0, 3, 3);
            d.setColor(MARBLE_HI);
            d.fillRect(-2, -2, 2, 1);
            d.fillRect(-2, -1, 1, 1);
            d.dispose();
        } else {
            g2.setColor(new Color(190, 188, 206));
            int r = 12;
            for (int i = 0; i < 12; i++) {
                double a = i * 2 * Math.PI / 12;
                g2.fillRect(cx + (int) Math.round(Math.cos(a) * r) - PX / 2,
                        cy + (int) Math.round(Math.sin(a) * r) - PX / 2, PX, PX);
            }
        }
    }

    /** A chamfered pixel button with a centred numeral; lit gold when hovered. */
    private void drawNumberButton(Graphics2D g2, String label, Rectangle r, boolean hot) {
        drawPixelButton(g2, label, r, hot, 16, 4);
    }

    /** A chamfered pixel button with centred pixel text; lit gold when hovered. */
    private void drawPixelButton(Graphics2D g2, String label, Rectangle r, boolean hot, int size, int scale) {
        int bx = r.x, y = r.y, bw = r.width, bh = r.height;
        g2.setColor(OUTLINE);
        g2.fillRect(bx + PX, y, bw - 2 * PX, bh);
        g2.fillRect(bx, y + PX, bw, bh - 2 * PX);
        g2.setColor(hot ? GOLD : MARBLE_HI);
        g2.fillRect(bx + PX, y + PX, bw - 2 * PX, bh - 2 * PX);
        g2.setColor(MARBLE_SHADE);
        g2.fillRect(bx + PX, y + bh - 2 * PX, bw - 2 * PX, PX);

        int ascent = getFontMetrics(new Font(Font.SANS_SERIF, Font.BOLD, size)).getAscent();
        pixelText(g2, label, bx + bw / 2, y + bh / 2 + ascent * scale / 2, size, scale,
                new Color(40, 36, 58), null, true);
    }

    // --------------------------------------------------------- audio settings

    /**
     * The audio row under the level buttons: master and effects volume as
     * ten-segment bars with -/+ buttons, and a sound on/off button. Lays out
     * the hit rectangles as it draws (like the level buttons).
     */
    private void drawAudioSettings(Graphics2D g2, int viewW, int top, Color ink) {
        int bs = 36, segW = 12, segGap = 4, gap = 8, groupGap = 48, muteW = 176;
        int labelScale = 2, labelSize = 8;
        int barW = AudioManager.VOLUME_STEPS * segW + (AudioManager.VOLUME_STEPS - 1) * segGap;
        String[] labels = {"MASTER", "EFFECTS"};
        int[] labelW = new int[2];
        int total = muteW + 2 * groupGap;
        for (int i = 0; i < 2; i++) {
            labelW[i] = pixelTextWidth(labels[i], labelSize, labelScale);
            total += labelW[i] + gap + bs + gap + barW + gap + bs;
        }
        int x = (viewW - total) / 2 / PX * PX;
        top = top / PX * PX;
        int labelBase = top + bs / 2 + getFontMetrics(new Font(Font.SANS_SERIF, Font.BOLD, labelSize))
                .getAscent() * labelScale / 2;
        for (int grp = 0; grp < 2; grp++) {
            boolean master = grp == 0;
            int step = master ? audio.masterStep() : audio.sfxStep();
            Rectangle[] segs = master ? masterSegs : sfxSegs;
            int down = master ? SET_MASTER_DOWN : SET_SFX_DOWN, up = master ? SET_MASTER_UP : SET_SFX_UP;
            int bar = master ? SET_MASTER_BAR : SET_SFX_BAR;

            pixelText(g2, labels[grp], x, labelBase, labelSize, labelScale, ink, null, false);
            x += labelW[grp] + gap;
            settingBtns[down].setBounds(x, top, bs, bs);
            drawPixelButton(g2, "-", settingBtns[down], settingHover == down, 10, 2);
            x += bs + gap;
            boolean barHot = settingGroup(settingHover) == bar;
            for (int i = 0; i < segs.length; i++) {
                segs[i].setBounds(x + i * (segW + segGap), top, segW, bs);
                int sy = top + 8, sh = bs - 16;
                g2.setColor(OUTLINE);
                g2.fillRect(segs[i].x, sy, segW, sh);
                Color on = audio.muted() ? MARBLE_SHADE : barHot ? GOLD : GOLD_DARK;
                g2.setColor(i < step ? on : MARBLE_HI);
                g2.fillRect(segs[i].x + PX / 2, sy + PX / 2, segW - PX, sh - PX);
            }
            x += barW + gap;
            settingBtns[up].setBounds(x, top, bs, bs);
            drawPixelButton(g2, "+", settingBtns[up], settingHover == up, 10, 2);
            x += bs + groupGap;
        }
        settingBtns[SET_MUTE].setBounds(x, top, muteW, bs);
        drawPixelButton(g2, audio.muted() ? "SOUND: OFF" : "SOUND: ON", settingBtns[SET_MUTE],
                settingHover == SET_MUTE, 8, 2);

        pixelText(g2, "M mute    - / + master volume    [ / ] effects volume", viewW / 2, top + bs + 36,
                8, 2, ink, null, true);
    }

    /** Width in screen px of {@link #pixelText} output. */
    private int pixelTextWidth(String s, int size, int scale) {
        return (getFontMetrics(new Font(Font.SANS_SERIF, Font.BOLD, size)).stringWidth(s) + 2) * scale;
    }

    /** The audio control under {@code p} (a SET_* id, bar segments as BAR + index), or -1. */
    private int settingAt(Point p) {
        for (int i = 0; i < settingBtns.length; i++) {
            if (settingBtns[i].contains(p)) return i;
        }
        for (int i = 0; i < masterSegs.length; i++) {
            if (masterSegs[i].contains(p)) return SET_MASTER_BAR + i;
            if (sfxSegs[i].contains(p)) return SET_SFX_BAR + i;
        }
        return -1;
    }

    /** Collapse a bar segment id to its bar, so the whole bar is one control. */
    private static int settingGroup(int id) {
        if (id >= SET_SFX_BAR) return SET_SFX_BAR;
        if (id >= SET_MASTER_BAR) return SET_MASTER_BAR;
        return id;
    }

    /** Audio hotkeys, available in the menu and in-game. True if handled. */
    private boolean audioHotkey(int c) {
        switch (c) {
            case KeyEvent.VK_M -> applySetting(SET_MUTE);
            case KeyEvent.VK_MINUS, KeyEvent.VK_SUBTRACT -> applySetting(SET_MASTER_DOWN);
            case KeyEvent.VK_EQUALS, KeyEvent.VK_PLUS, KeyEvent.VK_ADD -> applySetting(SET_MASTER_UP);
            case KeyEvent.VK_OPEN_BRACKET -> applySetting(SET_SFX_DOWN);
            case KeyEvent.VK_CLOSE_BRACKET -> applySetting(SET_SFX_UP);
            default -> {
                return false;
            }
        }
        return true;
    }

    /**
     * Change an audio setting and give feedback: a tick pitched by the new
     * level (so you hear the volume you picked), and a toast when in-game.
     * Turning a volume up or down also unmutes, so the change is audible.
     */
    private void applySetting(int id) {
        if (id == SET_MUTE) {
            audio.setMuted(!audio.muted());
            if (!audio.muted()) audio.play(Sfx.UI_TOGGLE);
            showToast(audio.muted() ? "SOUND OFF" : "SOUND ON");
            settings.saveFrom(audio);
            return;
        }
        boolean master = id == SET_MASTER_DOWN || id == SET_MASTER_UP || settingGroup(id) == SET_MASTER_BAR;
        int old = master ? audio.masterStep() : audio.sfxStep(), step;
        if (id == SET_MASTER_DOWN || id == SET_SFX_DOWN) {
            step = old - 1;
        } else if (id == SET_MASTER_UP || id == SET_SFX_UP) {
            step = old + 1;
        } else {
            // Clicking a segment sets the bar to it; clicking the last lit one
            // again turns it down one (so the first segment can reach zero).
            int seg = id - settingGroup(id);
            step = old == seg + 1 ? seg : seg + 1;
        }
        if (master) audio.setMasterStep(step); else audio.setSfxStep(step);
        int now = master ? audio.masterStep() : audio.sfxStep();
        audio.setMuted(false);
        if (now != old) {
            audio.play(Sfx.UI_ADJUST, 1.0, 0.8 + 0.04 * now);
        }
        showToast((master ? "MASTER VOLUME " : "EFFECTS VOLUME ") + now * 10 + "%");
        settings.saveFrom(audio);
    }

    /** Briefly confirm an audio change in-game (the menu shows the controls). */
    private void showToast(String text) {
        if (inMenu || paused) return;
        toast = text;
        toastTime = TOAST_TIME;
    }

    // ------------------------------------------------------------ debug overlay

    private static final Color HITBOX = new Color(0, 255, 0);

    /**
     * Debug overlay (./debug.sh): every hitbox outlined in green lines, drawn in
     * full-resolution screen space so the edges sit exactly where World collides.
     * (ox, oy) is the camera's top-left in world px.
     */
    private void drawHitboxes(Graphics2D g, int ox, int oy, int viewW, int viewH) {
        Graphics2D d = (Graphics2D) g.create();
        d.translate(-ox, -oy);
        d.setColor(HITBOX);
        double vl = ox - CULL_MARGIN, vt = oy - CULL_MARGIN;
        double vr = ox + viewW + CULL_MARGIN, vb = oy + viewH + CULL_MARGIN;

        List<Rect> rects = new ArrayList<>();
        rects.addAll(world.blocks());
        rects.addAll(world.waters());
        rects.addAll(world.waterfalls());
        rects.addAll(world.hazards());
        rects.addAll(world.finishes());
        rects.addAll(world.platforms());
        rects.addAll(world.pearls());
        for (Rect r : rects) {
            if (r.right() < vl || r.left() > vr || r.bottom() < vt || r.top() > vb) continue;
            int x = (int) Math.round(r.x), y = (int) Math.round(r.y);
            int w = (int) Math.round(r.width), h = (int) Math.round(r.height);
            if (h == 0) {
                d.drawLine(x, y, x + w - 1, y); // one-way platform: a line
            } else {
                d.drawRect(x, y, w - 1, h - 1);
            }
        }
        for (Urchin u : world.urchins()) {
            double r = u.hitRadius();
            if (u.x + r < vl || u.x - r > vr || u.y + r < vt || u.y - r > vb) continue;
            int s = (int) Math.round(2 * r);
            d.drawOval((int) Math.round(u.x - r), (int) Math.round(u.y - r), s, s);
        }
        if (!world.isDead()) {
            Player p = world.player;
            d.drawRect((int) Math.round(p.left()), (int) Math.round(p.top()),
                    (int) Math.round(p.halfW() * 2) - 1, (int) Math.round(p.halfH() * 2) - 1);
        }
        d.dispose();
    }

    private static Color withAlpha(Color c, int a) {
        return new Color(c.getRed(), c.getGreen(), c.getBlue(), Math.max(0, Math.min(255, a)));
    }

    private static Color lerp(Color a, Color b, double t) {
        return new Color(
                (int) Math.round(a.getRed() + (b.getRed() - a.getRed()) * t),
                (int) Math.round(a.getGreen() + (b.getGreen() - a.getGreen()) * t),
                (int) Math.round(a.getBlue() + (b.getBlue() - a.getBlue()) * t));
    }

    /** Cheap stable integer hash for procedural layout. */
    private static int hash(int i, int seed) {
        int h = i * 0x27d4eb2d ^ seed * 0x165667b1;
        h ^= h >>> 15;
        h *= 0x85ebca6b;
        h ^= h >>> 13;
        return h & 0x7fffffff;
    }

    /** Fill a filled pixel disc centred at (cx, cy) in grid units. */
    private static void disc(Graphics2D g, double cx, double cy, double r) {
        blob(g, cx, cy, r, r);
    }

    /** Fill a filled pixel ellipse with radii (rx, ry) centred at (cx, cy). */
    private static void blob(Graphics2D g, double cx, double cy, double rx, double ry) {
        if (rx <= 0 || ry <= 0) return;
        int x0 = (int) Math.floor(cx - rx), x1 = (int) Math.ceil(cx + rx);
        int y0 = (int) Math.floor(cy - ry), y1 = (int) Math.ceil(cy + ry);
        final int none = Integer.MIN_VALUE; // "no run yet" (negative coordinates are valid)
        for (int y = y0; y <= y1; y++) {
            int run = none;
            for (int x = x0; x <= x1 + 1; x++) {
                double dx = (x + 0.5 - cx) / rx, dy = (y + 0.5 - cy) / ry;
                boolean in = x <= x1 && dx * dx + dy * dy <= 1.0;
                if (in && run == none) run = x;
                if (!in && run != none) {
                    g.fillRect(run, y, x - run, 1);
                    run = none;
                }
            }
        }
    }

    /**
     * Text rendered small without antialiasing, then scaled up by {@code scale}
     * so it reads as pixel lettering. (x, baseline) are screen coordinates; x is
     * the centre when {@code centered}, else the left edge.
     */
    private void pixelText(Graphics2D g, String s, int x, int baseline, int size, int scale,
                           Color color, Color shadow, boolean centered) {
        Font f = new Font(Font.SANS_SERIF, Font.BOLD, size);
        FontMetrics fm = getFontMetrics(f);
        int w = fm.stringWidth(s) + 2, h = fm.getAscent() + fm.getDescent() + 2;
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D ig = img.createGraphics();
        ig.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,
                RenderingHints.VALUE_TEXT_ANTIALIAS_OFF);
        ig.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS,
                RenderingHints.VALUE_FRACTIONALMETRICS_OFF);
        ig.setFont(f);
        if (shadow != null) {
            ig.setColor(shadow);
            ig.drawString(s, 1, fm.getAscent() + 1);
        }
        ig.setColor(color);
        ig.drawString(s, 0, fm.getAscent());
        ig.dispose();
        int left = centered ? x - (w * scale) / 2 : x;
        g.drawImage(img, left, baseline - fm.getAscent() * scale, w * scale, h * scale, null);
    }

    // ---------------------------------------------------------------- backdrop

    /** Pale palace sky: dithered gradient, parallax spires, light shafts, motes. */
    private void drawBackdrop(Graphics2D g, int lw, int lh, int camGX, int camGY) {
        if (skyImage == null) {
            skyImage = renderSky(lw, lh);
        }
        g.drawImage(skyImage, 0, 0, null);

        // Soft light shafts slanting down from above.
        double t = frame * 0.006;
        for (int i = 0; i < 4; i++) {
            int xTop = (int) (i * lw / 3.5 + Math.sin(t + i * 1.7) * 10) - camGX / 20;
            Polygon ray = new Polygon();
            ray.addPoint(xTop, 0);
            ray.addPoint(xTop + 14, 0);
            ray.addPoint(xTop + 14 + 50, lh);
            ray.addPoint(xTop + 50, lh);
            g.setColor(new Color(255, 255, 255, 34));
            g.fillPolygon(ray);
        }

        // Two layers of distant palace spires; the nearer one scrolls faster.
        drawSpires(g, lw, lh, camGX * 0.12, camGY * 0.06, 11, 17, 30, 95, SPIRE_FAR, null, false);
        // Low mist between the layers.
        g.setColor(new Color(255, 255, 255, 60));
        g.fillRect(0, lh - 34, lw, 34);
        drawSpires(g, lw, lh, camGX * 0.28, camGY * 0.14, 23, 34, 20, 70,
                SPIRE_NEAR, SPIRE_NEAR_HI, true);
        g.setColor(new Color(255, 255, 255, 70));
        g.fillRect(0, lh - 14, lw, 14);

        // Drifting motes of light, rising slowly with a gentle sway.
        for (int i = 0; i < 46; i++) {
            int h1 = hash(i, 7);
            int span = lh + 20;
            double speed = 4 + (h1 % 9);
            double ph = ((h1 >>> 4) % span + frame * speed * 0.02) % span;
            int my = (int) (lh + 10 - ph);
            int mx = (int) (((h1 >>> 9) % (lw + 40)) - 20
                    + Math.sin(frame * 0.02 + i) * 3 - camGX * 0.2 % (lw + 40));
            mx = Math.floorMod(mx, lw + 40) - 20;
            boolean big = h1 % 5 == 0;
            int a = 120 + (int) (80 * Math.sin(frame * 0.05 + i * 2.3));
            g.setColor(new Color(255, 255, 255, Math.max(30, Math.min(255, a))));
            if (big) { // little twinkle cross
                g.fillRect(mx - 1, my, 3, 1);
                g.fillRect(mx, my - 1, 1, 3);
            } else {
                g.fillRect(mx, my, 1, 1);
            }
        }
    }

    /** Stepped, ordered-dithered vertical gradient from SKY_TOP to SKY_BOTTOM. */
    private static BufferedImage renderSky(int lw, int lh) {
        BufferedImage img = new BufferedImage(lw, lh, BufferedImage.TYPE_INT_RGB);
        final int bands = 7;
        int[] band = new int[bands + 1];
        for (int i = 0; i <= bands; i++) {
            band[i] = lerp(SKY_TOP, SKY_BOTTOM, i / (double) bands).getRGB();
        }
        for (int y = 0; y < lh; y++) {
            double level = y / (double) Math.max(1, lh - 1) * bands;
            int b = Math.min(bands - 1, (int) level);
            double frac = level - b;
            for (int x = 0; x < lw; x++) {
                boolean next = BAYER[y & 3][x & 3] < frac * 16;
                img.setRGB(x, y, next ? band[b + 1] : band[b]);
            }
        }
        return img;
    }

    /** A repeating skyline of slender towers with pointed roofs. */
    private static void drawSpires(Graphics2D g, int lw, int lh, double offX, double offY,
                                   int seed, int spacing, int minH, int maxH,
                                   Color body, Color hi, boolean detailed) {
        int base = lh + 24 - (int) offY;
        int first = (int) Math.floor(offX / spacing) - 2;
        int last = first + lw / spacing + 4;
        for (int i = first; i <= last; i++) {
            int h = hash(i, seed);
            int x = (int) Math.round(i * spacing - offX) + (h % 7) - 3;
            int w = 4 + (h >>> 3) % 6;
            int height = minH + (h >>> 7) % (maxH - minH);
            int top = base - height;
            g.setColor(body);
            g.fillRect(x, top, w, base - top);
            // Pointed roof stepping in one pixel per row (two for wider towers).
            int roof = w / 2 + (h >>> 11) % 6 + 2;
            for (int k = 0; k < roof; k++) {
                int rw = Math.max(1, w - 2 * (int) Math.round(k * (w / 2.0) / roof));
                g.fillRect(x + (w - rw) / 2, top - k - 1, rw, 1);
            }
            g.fillRect(x + w / 2, top - roof - 3, 1, 3); // needle tip
            if (detailed) {
                g.setColor(hi);
                g.fillRect(x, top, 1, base - top);           // lit edge
                g.fillRect(x - 1, top + 6, w + 2, 1);        // cornice band
                g.fillRect(x - 1, top + 18, w + 2, 1);
                if (w >= 6) {                                 // tall arched windows
                    g.setColor(new Color(200, 198, 216));
                    for (int wy = top + 9; wy < base - 8; wy += 13) {
                        g.fillRect(x + w / 2 - 1, wy + 1, 2, 6);
                        g.fillRect(x + w / 2, wy, 1, 1);
                    }
                }
            }
        }
    }

    // ---------------------------------------------------------------- terrain

    /** Pale luminous pool with a rippling bright surface and drifting glints. */
    private void drawWater(Graphics2D g, Water w) {
        int x0 = gx(w.left()), x1 = gx(w.right()), y0 = gx(w.top()), y1 = gx(w.bottom());
        int ww = x1 - x0, hh = y1 - y0;
        g.setColor(new Color(170, 214, 234, 120));
        g.fillRect(x0, y0, ww, hh);
        // Slightly denser water toward the bottom.
        g.setColor(new Color(150, 196, 226, 50));
        g.fillRect(x0, y0 + hh / 2, ww, hh - hh / 2);
        // Faint glassy sides.
        g.setColor(new Color(240, 250, 255, 110));
        g.fillRect(x0, y0, 1, hh);
        g.fillRect(x1 - 1, y0, 1, hh);

        // Drifting glints inside the pool.
        for (int i = 0; i < Math.max(4, ww * hh / 500); i++) {
            int h = hash(i, x0 * 31 + y0);
            int gy = y0 + 4 + (h % Math.max(1, hh - 6));
            int gxp = x0 + 2 + (int) (((h >>> 8) + frame * (0.08 + (h % 5) * 0.03)) % Math.max(1, ww - 6));
            int a = 60 + (int) (50 * Math.sin(frame * 0.04 + i));
            g.setColor(new Color(255, 255, 255, Math.max(10, a)));
            g.fillRect(gxp, gy, 3 + h % 3, 1);
        }
        if (w.hasCurrent()) drawCurrent(g, w, x0, y0, ww, hh, 255, 255, 255);

        // Surface: bright line with little travelling wave crests.
        g.setColor(new Color(226, 244, 252, 200));
        g.fillRect(x0, y0 + 1, ww, 1);
        g.setColor(new Color(255, 255, 255, 240));
        for (int x = x0; x < x1; x++) {
            double wv = Math.sin((x + frame * 0.12) * 0.45) + Math.sin((x - frame * 0.07) * 0.21);
            g.fillRect(x, wv > 1.1 ? y0 - 1 : y0, 1, 1);
        }
    }

    /**
     * Flow lines for a pool with a current: pale streaks laid along the flow
     * that scroll with it, faster for a stronger current, each with a bright
     * head on its downstream end so the direction reads at a glance.
     */
    private void drawCurrent(Graphics2D g, Water w, int x0, int y0, int ww, int hh, int r, int gr, int b) {
        double speed = Math.hypot(w.flowX, w.flowY);
        double ux = w.flowX / speed, uy = w.flowY / speed;
        boolean horizontal = Math.abs(ux) >= Math.abs(uy);
        int along = horizontal ? ww : hh;   // extent along the flow
        int across = horizontal ? hh : ww;  // extent across it
        int count = Math.max(6, ww * hh / 260);
        double pxPerFrame = speed / PX / 60.0;
        for (int i = 0; i < count; i++) {
            int h = hash(i + 101, x0 * 13 + y0 * 7);
            int len = 5 + h % 6;
            int span = along + len;
            int lane = 2 + (h >>> 4) % Math.max(1, across - 4);
            double rate = pxPerFrame * (0.8 + ((h >>> 9) % 5) * 0.1);
            int pos = (int) (((h >>> 12) + frame * rate) % span);
            int a = 70 + (h >>> 7) % 80;
            for (int k = 0; k < len; k++) {
                int t = pos - k;                       // tail trails behind the head
                if (t < 0 || t >= along) continue;
                int d = (horizontal ? ux : uy) > 0 ? t : along - 1 - t;
                int px = horizontal ? x0 + d : x0 + lane;
                int py = horizontal ? y0 + lane : y0 + d;
                int alpha = k == 0 ? 230 : a * (len - k) / len;
                g.setColor(new Color(r, gr, b, alpha));
                g.fillRect(px, py, 1, 1);
            }
        }
    }

    /** A pale falling column with streaks marching downward. */
    private void drawWaterfall(Graphics2D g, Waterfall f) {
        int x0 = gx(f.left()), x1 = gx(f.right()), y0 = gx(f.top()), y1 = gx(f.bottom());
        int ww = x1 - x0, hh = y1 - y0;
        g.setColor(new Color(182, 222, 240, 130));
        g.fillRect(x0, y0, ww, hh);
        g.setColor(new Color(245, 252, 255, 140));
        g.fillRect(x0, y0, 1, hh);
        g.fillRect(x1 - 1, y0, 1, hh);

        int lanes = Math.max(3, ww / 3);
        for (int i = 0; i < lanes; i++) {
            int h = hash(i, x0 * 17 + y0);
            int lx = x0 + 1 + h % Math.max(1, ww - 2);
            int period = 10 + (h >>> 5) % 6;
            int len = 4 + (h >>> 9) % 4;
            int scroll = (int) ((frame * (1.2 + (h % 3) * 0.4) + (h >>> 12)) % period);
            g.setColor(new Color(255, 255, 255, 120 + (h >>> 3) % 110));
            for (int sy = y0 - period + scroll; sy < y1; sy += period) {
                int a = Math.max(y0, sy), b = Math.min(y1, sy + len);
                if (b > a) g.fillRect(lx, a, 1, b - a);
            }
        }
        // Foam where it pours over the top.
        g.setColor(new Color(255, 255, 255, 230));
        g.fillRect(x0, y0, ww, 1);
        for (int x = x0; x < x1; x += 2) {
            if (((x + frame / 6) & 3) == 0) g.fillRect(x, y0 + 1, 1, 1);
        }
    }

    /** One-way ledge: a thin marble beam with gold end caps. */
    private void drawPlatform(Graphics2D g, Platform pf) {
        int x0 = gx(pf.left()), x1 = gx(pf.right()), y = gx(pf.top());
        int w = x1 - x0;
        g.setColor(OUTLINE);
        g.fillRect(x0, y - 1, w, 1);
        g.fillRect(x0, y + 2, w, 1);
        g.setColor(MARBLE_HI);
        g.fillRect(x0, y, w, 1);
        g.setColor(MARBLE_SHADE);
        g.fillRect(x0, y + 1, w, 1);
        // Dotted gold inlay along the underside.
        g.setColor(GOLD);
        for (int x = x0 + 3; x < x1 - 2; x += 6) {
            g.fillRect(x, y + 1, 1, 1);
        }
        // End caps.
        g.setColor(OUTLINE);
        g.fillRect(x0 - 1, y - 1, 1, 4);
        g.fillRect(x1, y - 1, 1, 4);
        g.setColor(GOLD_DARK);
        g.fillRect(x0, y, 1, 2);
        g.fillRect(x1 - 1, y, 1, 2);
    }

    /** The abyss: the black void, wisping at its rim and lined with pale thorns. */
    private void drawHazard(Graphics2D g, Hazard h) {
        int x0 = gx(h.left()), x1 = gx(h.right()), y0 = gx(h.top()), y1 = gx(h.bottom());
        g.setColor(VOID);
        g.fillRect(x0, y0, x1 - x0, y1 - y0);

        // Wavering void tendrils licking up from the rim.
        for (int x = x0; x < x1; x++) {
            double wv = Math.sin(x * 0.37 + frame * 0.05) + Math.sin(x * 0.11 - frame * 0.03) * 1.4;
            int up = (int) Math.max(0, Math.round(wv + 1));
            if (up > 0) {
                g.setColor(VOID);
                g.fillRect(x, y0 - up, 1, up);
            }
            if (((x * 7 + frame / 8) % 29) == 0) {
                g.setColor(VOID_EDGE);
                g.fillRect(x, y0 - up - 2, 1, 1); // stray drifting fleck
            }
        }

        // Pale thorns jutting up from the void.
        for (int sx = x0 + 1; sx < x1 - 5; sx += 6) {
            int hgt = 4 + hash(sx, 3) % 4;
            int lean = (hash(sx, 5) % 3) - 1;
            for (int k = 0; k < hgt; k++) {
                int half = (hgt - k) * 2 / hgt; // 2 -> 0 toward the tip
                int cx = sx + 2 + (k * lean) / hgt;
                int y = y0 - k;
                g.setColor(OUTLINE);
                g.fillRect(cx - half - 1, y, half * 2 + 3, 1);
                g.setColor(k > hgt / 2 ? MARBLE_HI : MARBLE_MID);
                g.fillRect(cx - half, y, half * 2 + 1, 1);
                g.setColor(MARBLE_SHADE);
                if (half > 0) g.fillRect(cx + half, y, 1, 1);
            }
            g.setColor(OUTLINE);
            g.fillRect(sx + 2 + lean, y0 - hgt, 1, 1);
        }
    }

    /** The cached sprite for a block, rendering it on first use. */
    private BufferedImage blockSprite(Block b) {
        return blockSprites.computeIfAbsent(b, GamePanel::renderBlockSprite);
    }

    /**
     * Render a block once into a grid-resolution sprite. The box's top-left is
     * at (BLOCK_PAD, BLOCK_PAD) in the image, so draw it at
     * (gx(b.x) - BLOCK_PAD, gx(b.y) - BLOCK_PAD).
     */
    private static BufferedImage renderBlockSprite(Block b) {
        int w = gx(b.right()) - gx(b.left()), h = gx(b.bottom()) - gx(b.top());
        BufferedImage img = new BufferedImage(w + 2 * BLOCK_PAD, h + 2 * BLOCK_PAD,
                BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.translate(BLOCK_PAD, BLOCK_PAD);
        int seed = (int) b.x * 31 + (int) b.y;
        boolean ornate = b.type == Block.Type.GRASS;
        int bodyTop = ornate ? 5 : 1;

        // Marble body laid in offset courses of bricks.
        g.setColor(MARBLE);
        g.fillRect(0, 0, w, h);
        int row = 0;
        for (int y = bodyTop; y < h - 1; y += 4, row++) {
            int off = (row & 1) * 5;
            for (int x = -off; x < w; x += 10) {
                int bx = Math.max(0, x), bw = Math.min(w, x + 10) - bx;
                int hsh = hash(x * 13 + row, seed);
                g.setColor(hsh % 4 == 0 ? MARBLE_HI : MARBLE);
                g.fillRect(bx, y, bw, Math.min(3, h - 1 - y));
                g.setColor(MARBLE_HI);
                g.fillRect(bx, y, Math.max(0, bw - 1), 1);               // lit top edge
                g.setColor(MARBLE_MID);
                if (x + 9 < w) g.fillRect(x + 9, y, 1, Math.min(3, h - 1 - y)); // joint
                if (hsh % 7 == 0 && bw > 4) {                           // hairline vein
                    g.fillRect(bx + 2 + hsh % 3, y + 1, 2, 1);
                }
            }
            g.setColor(MARBLE_MID);
            if (y + 3 < h - 1) g.fillRect(0, y + 3, w, 1);               // mortar course
        }
        // Shaded underside and right side.
        g.setColor(MARBLE_SHADE);
        g.fillRect(0, h - 2, w, 1);
        g.fillRect(w - 2, bodyTop, 1, h - bodyTop - 1);

        if (ornate) {
            // Polished capstone overhanging the body by a pixel each side.
            g.setColor(MARBLE_HI);
            g.fillRect(-1, 0, w + 2, 2);
            g.setColor(MARBLE_MID);
            g.fillRect(-1, 2, w + 2, 1);
            // Gold inlay line and dentil frieze under the cap.
            g.setColor(GOLD);
            g.fillRect(0, 3, w, 1);
            g.setColor(GOLD_DARK);
            for (int x = 2; x < w; x += 4) g.fillRect(x, 3, 1, 1);
            g.setColor(MARBLE_SHADE);
            for (int x = 0; x < w; x += 4) g.fillRect(x, 4, 2, 1);
            g.setColor(OUTLINE);
            g.fillRect(-2, 0, 1, 3);
            g.fillRect(w + 1, 0, 1, 3);
            g.fillRect(-1, 3, 1, 1);
            g.fillRect(w, 3, 1, 1);
        }
        // Crisp dark outline.
        g.setColor(OUTLINE);
        g.fillRect(ornate ? -1 : 0, -1, ornate ? w + 2 : w, 1);
        g.fillRect(0, h - 1, w, 1);
        g.fillRect(0, ornate ? 3 : 0, 1, h - (ornate ? 3 : 0));
        g.fillRect(w - 1, ornate ? 3 : 0, 1, h - (ornate ? 3 : 0));

        if (b.type == Block.Type.CRACKED) {
            // Jagged fractures zig-zagging down from the top, with pale chips
            // along each crack and a sagging dark underside.
            for (int cx = 6 + seed % 5; cx < w - 4; cx += 14 + hash(cx, seed) % 8) {
                int x = cx;
                for (int y = 0; y < h - 1; y++) {
                    g.setColor(VOID_EDGE);
                    g.fillRect(x, y, 1, 1);
                    g.setColor(MARBLE_HI);
                    if (x + 1 < w - 1) g.fillRect(x + 1, y, 1, 1);
                    if (y % 2 == 1) x += (hash(x * 7 + y, seed) % 3) - 1;
                    x = Math.max(1, Math.min(w - 3, x));
                }
            }
            g.setColor(VOID_EDGE);
            for (int x = 2; x < w - 2; x += 5) g.fillRect(x, h - 2, 2, 1);
        }

        if (ornate) {
            // Little finials along the top and drop pendants hanging beneath.
            for (int x = 6; x < w - 4; x += 16) {
                g.setColor(OUTLINE);
                g.fillRect(x - 1, -2, 3, 1);
                g.fillRect(x, -3, 1, 1);
                g.setColor(MARBLE_HI);
                g.fillRect(x, -2, 1, 1);
            }
            for (int x = 4; x < w - 4; x += 12) {
                g.setColor(OUTLINE);
                g.fillRect(x - 1, h, 4, 1);
                g.fillRect(x, h + 1, 2, 1);
                g.setColor(MARBLE_MID);
                g.fillRect(x, h, 2, 1);
                g.setColor(GOLD);
                g.fillRect(x, h + 2, 2, 1);
            }
        }
        g.dispose();
        return img;
    }

    // ---------------------------------------------------------------- actors

    /** Dash afterimages: translucent water copies of the orb fading out behind it. */
    private void drawGhosts(Graphics2D g, Player p) {
        double r = p.radius / PX;
        for (double[] gh : ghosts) {
            double t = gh[2] / GHOST_LIFE; // 1 fresh -> 0 gone
            boolean fire = p.form == Player.Form.FIRE;
            g.setColor(fire ? new Color(230, 110, 40, (int) (130 * t))
                            : new Color(60, 140, 196, (int) (130 * t)));
            blob(g, gh[0] / PX, gh[1] / PX, r * (0.6 + 0.4 * t), r * (0.45 + 0.4 * t));
        }
    }

    /**
     * Slam impact: a dotted line spreading out both ways along the floor from
     * the impact point, with a pale flash at its ends. Fainter in water.
     */
    private void drawShocks(Graphics2D g) {
        for (double[] sh : shocks) {
            double t = 1 - sh[2] / SHOCK_LIFE;          // 0 fresh -> 1 gone
            boolean wet = sh[3] != 0;
            double reach = (wet ? 70 : 140) * Math.sqrt(t) / PX;
            int a = (int) ((wet ? 140 : 230) * (1 - t));
            int cx = gx(sh[0]), y = gx(sh[1]) - 1;
            int span = (int) Math.round(reach);
            g.setColor(new Color(30, 26, 44, a / 2));
            for (int dx = 0; dx <= span; dx += 2) {
                g.fillRect(cx + dx, y, 1, 1);
                g.fillRect(cx - dx, y, 1, 1);
            }
            g.setColor(wet ? new Color(196, 230, 246, a) : new Color(255, 255, 255, a));
            g.fillRect(cx + span, y - 1, 1, 2);
            g.fillRect(cx - span, y - 1, 1, 2);
        }
    }

    // Water-orb palette: deep blue rim, clear body, pale refracted core.
    private static final Color WATER_EDGE    = new Color(24, 70, 112);
    private static final Color WATER_BODY    = new Color(58, 140, 196);
    private static final Color WATER_CORE    = new Color(118, 196, 232);
    private static final Color WATER_CAUSTIC = new Color(196, 240, 252);
    private static final Color WATER_GLINT   = new Color(246, 252, 255);

    // Fireball palette: a dark ember rim, orange body, yellow-hot core.
    private static final Color FIRE_EDGE     = new Color(104, 26, 10);
    private static final Color FIRE_BODY     = new Color(228, 92, 26);
    private static final Color FIRE_CORE     = new Color(255, 196, 70);
    private static final Color FIRE_CAUSTIC  = new Color(255, 246, 190);
    private static final Color FIRE_GLINT    = new Color(255, 252, 230);

    /**
     * The player: a water droplet (blue rim, refracted core, caustic, glint) or
     * a fireball (ember rim, hot core, flickering flame tongues). The form only
     * changes the look; the hitbox and physics are the same.
     */
    private void drawPlayer(Graphics2D g, Player p) {
        boolean fire = p.form == Player.Form.FIRE;
        Color edge = fire ? FIRE_EDGE : WATER_EDGE;
        Color body = fire ? FIRE_BODY : WATER_BODY;
        Color core = fire ? FIRE_CORE : WATER_CORE;
        Color hot  = fire ? FIRE_CAUSTIC : WATER_CAUSTIC;
        double cx = p.pos.x / PX, cy = p.pos.y / PX, r = p.radius / PX;
        if (p.dashing()) {
            // Stretched along the dash, with a bright leading edge.
            double rx = r + 1.5, ry = r - 1;
            double bx = cx - p.facing * 0.5;
            orb(g, bx, cy, rx, ry, edge, body, core);
            g.setColor(hot);
            int lead = (int) Math.floor(bx + p.facing * (rx - 2));
            g.fillRect(lead, (int) Math.floor(cy) - 1, 1, 2);
            return;
        }
        if (p.slamming()) {
            // Squashed tall along the fall, with a bright leading edge underneath.
            double k = Math.min(1.0, p.slamBoost / (World.SLAM_SPEED * 0.5));
            double rx = r - k, ry = r + 1.5 * k;
            orb(g, cx, cy - 0.5, rx, ry, edge, body, core);
            g.setColor(hot);
            g.fillRect((int) Math.floor(cx) - 1, (int) Math.floor(cy - 0.5 + ry - 2), 2, 1);
            return;
        }
        orb(g, cx, cy, r, r, edge, body, core);
        int ix = (int) Math.floor(cx), iy = (int) Math.floor(cy), ir = (int) Math.round(r);
        // Caustic: light focused through the droplet onto its lower-left inside.
        g.setColor(hot);
        g.fillRect(ix - ir + 2, iy + ir - 3, 2, 1);
        g.fillRect(ix - ir + 3, iy + ir - 4, 1, 1);
        // Specular glint, upper-left.
        g.setColor(fire ? FIRE_GLINT : WATER_GLINT);
        g.fillRect(ix - ir / 2 - 1, iy - ir / 2 - 1, 2, 1);
        g.fillRect(ix - ir / 2 - 1, iy - ir / 2, 1, 1);
    }

    /**
     * A pearl at grid position (cx, cy): a gold-rimmed, pearly orb with a
     * glint, at opacity {@code alpha}. {@code twinkle} adds a slow rotating
     * sparkle around it, so a pearl left in the level catches the eye.
     */
    private void drawPearl(Graphics2D g, double cx, double cy, int alpha, boolean twinkle) {
        double r = Pearl.RADIUS / PX;
        g.setColor(withAlpha(OUTLINE, alpha)); // a dark rim, so it reads against pale marble and sky
        blob(g, cx, cy, r + 1, r + 1);
        g.setColor(withAlpha(GOLD_DARK, alpha));
        blob(g, cx, cy, r, r);
        g.setColor(withAlpha(new Color(236, 232, 244), alpha));
        blob(g, cx, cy, r - 1, r - 1);
        g.setColor(withAlpha(new Color(255, 252, 240), alpha));
        blob(g, cx - 0.6, cy - 0.6, r - 1.8, r - 1.8);
        g.setColor(withAlpha(Color.WHITE, alpha));
        g.fillRect((int) Math.floor(cx) - 1, (int) Math.floor(cy) - 1, 1, 1);
        if (twinkle) {
            // A four-point star that drifts round the pearl and pulses.
            double a = frame * 0.03;
            int sx = (int) Math.floor(cx + Math.cos(a) * (r + 2.5));
            int sy = (int) Math.floor(cy + Math.sin(a) * (r + 2.5));
            if ((frame / 8) % 4 != 3) {
                g.setColor(withAlpha(GOLD, alpha));
                g.fillRect(sx, sy - 1, 1, 3);
                g.fillRect(sx - 1, sy, 3, 1);
                g.setColor(withAlpha(Color.WHITE, alpha));
                g.fillRect(sx, sy, 1, 1);
            }
        }
    }

    /** The sparkles thrown out by a pearl pickup: gold and white specks fading out. */
    private void drawSparkles(Graphics2D g) {
        for (double[] sp : sparkles) {
            int a = (int) (255 * Math.min(1.0, sp[4] / SPARKLE_LIFE * 1.6));
            g.setColor(withAlpha(((int) (sp[0] + sp[1]) & 1) == 0 ? GOLD : Color.WHITE, a));
            g.fillRect(gx(sp[0]), gx(sp[1]), 1, 1);
        }
    }

    /**
     * Warn that pressing E here would be fatal: a dotted ring around the orb in
     * the other form's colour, pulsing slowly (on two-thirds of the time).
     */
    private void drawSwitchWarning(Graphics2D g, Player p) {
        if ((frame / 10) % 3 == 2) return;
        boolean fire = p.form == Player.Form.FIRE;
        g.setColor(fire ? WATER_EDGE : FIRE_EDGE); // the form that would die here
        double cx = p.pos.x / PX, cy = p.pos.y / PX, r = p.radius / PX + 2.5;
        int dots = 12;
        double spin = frame * 0.03;
        for (int i = 0; i < dots; i++) {
            double a = spin + i * 2 * Math.PI / dots;
            g.fillRect((int) Math.floor(cx + Math.cos(a) * r), (int) Math.floor(cy + Math.sin(a) * r), 1, 1);
        }
    }

    /**
     * A translucent water blob at (cx, cy) with radii (rx, ry): dark edge,
     * mid body, and a lighter core offset toward the light (upper-left).
     */
    private static void orb(Graphics2D g, double cx, double cy, double rx, double ry,
                            Color edge, Color body, Color core) {
        g.setColor(edge);
        blob(g, cx, cy, rx, ry);
        g.setColor(body);
        blob(g, cx, cy, rx - 1, ry - 1);
        g.setColor(core);
        blob(g, cx - 0.7, cy - 0.7, rx - 2.4, ry - 2.4);
    }

    /**
     * Lava: a dark crust edged with hot orange, bright bubbles rising through
     * it and a flickering yellow-hot surface. Same footprint as water.
     */
    private void drawLava(Graphics2D g, Water w) {
        int x0 = gx(w.left()), x1 = gx(w.right()), y0 = gx(w.top()), y1 = gx(w.bottom());
        int ww = x1 - x0, hh = y1 - y0;
        g.setColor(new Color(150, 40, 14));
        g.fillRect(x0, y0, ww, hh);
        // Hotter toward the middle, deep red toward the floor.
        g.setColor(new Color(214, 84, 24));
        g.fillRect(x0, y0 + hh / 3, ww, hh - hh / 3);
        g.setColor(new Color(248, 140, 40));
        g.fillRect(x0, y0 + 2 * hh / 3, ww, hh - 2 * hh / 3);
        // Dark crust streaks drifting across.
        for (int i = 0; i < Math.max(4, ww * hh / 500); i++) {
            int h = hash(i + 91, x0 * 29 + y0);
            int gy = y0 + 6 + (h % Math.max(1, hh - 10));
            int gxp = x0 + 2 + (int) (((h >>> 8) + frame * (0.05 + (h % 4) * 0.02)) % Math.max(1, ww - 8));
            g.setColor(new Color(120, 30, 10, 150));
            g.fillRect(gxp, gy, 4 + h % 4, 1);
        }
        // Rising bubbles.
        for (int i = 0; i < Math.max(3, ww * hh / 900); i++) {
            int h = hash(i + 17, x0 * 13 + y0);
            int period = 40 + (h >>> 6) % 40;
            int bx = x0 + 2 + h % Math.max(1, ww - 4);
            int by = y1 - 2 - (int) (((frame + (h >>> 3)) % period) * (hh - 6) / period);
            if (by > y0 + 2) {
                g.setColor(new Color(255, 214, 110, 200));
                g.fillRect(bx, by, 2, 2);
            }
        }
        if (w.hasCurrent()) drawCurrent(g, w, x0, y0, ww, hh, 255, 226, 120); // yellow-hot flow lines

        // Surface: a bright yellow-hot crest that wavers.
        g.setColor(new Color(255, 200, 90));
        g.fillRect(x0, y0 + 1, ww, 1);
        g.setColor(new Color(255, 244, 180));
        for (int x = x0; x < x1; x++) {
            double wv = Math.sin((x + frame * 0.1) * 0.4) + Math.sin((x - frame * 0.06) * 0.17);
            g.fillRect(x, wv > 1.1 ? y0 - 1 : y0, 1, 1);
        }
    }

    /** Splash droplets as tiny pale pixels, stretched when falling fast. */
    private void drawSplash(Graphics2D g) {
        for (Droplet d : droplets) {
            if (d.smoke) {
                int a = (int) (200 * Math.min(1.0, d.life / d.maxLife * 1.5));
                int s = (int) d.size;
                g.setColor(new Color(26, 22, 38, a));
                g.fillRect(gx(d.x), gx(d.y), s, s);
                continue;
            }
            int a = (int) (240 * Math.min(1.0, d.life / d.maxLife * 2));
            int s = d.size > 4.5 ? 2 : 1;
            int sy = s + (Math.abs(d.vy) > 500 ? 1 : 0);
            int x = gx(d.x), y = gx(d.y);
            g.setColor(new Color(196, 230, 246, a));
            g.fillRect(x, y, s, sy);
            g.setColor(new Color(255, 255, 255, a));
            g.fillRect(x, y, 1, 1);
        }
    }

    /** Death effect: a dotted expanding ring and pale shards bursting outward. */
    private void drawDeathBurst(Graphics2D g) {
        double e = world.deathElapsed();
        double cx = world.deathX() / PX, cy = world.deathY() / PX;

        double rad = e * 260 / PX;
        int ringA = (int) Math.max(0, 230 - e * 240);
        if (ringA > 0 && rad > 0.5) {
            g.setColor(new Color(255, 255, 255, ringA));
            int steps = Math.max(12, (int) (rad * 6));
            for (int i = 0; i < steps; i++) {
                if ((i / 2) % 2 == 1) continue; // dashed
                double ang = i * Math.PI * 2 / steps;
                g.fillRect((int) Math.floor(cx + Math.cos(ang) * rad),
                        (int) Math.floor(cy + Math.sin(ang) * rad), 1, 1);
            }
        }
        Random r = new Random(99);
        for (int i = 0; i < 26; i++) {
            double ang = r.nextDouble() * Math.PI * 2;
            double dist = (40 + r.nextDouble() * 160) * e / PX;
            int bx = (int) Math.floor(cx + Math.cos(ang) * dist);
            int by = (int) Math.floor(cy + Math.sin(ang) * dist - e * 60 / PX);
            int ba = (int) Math.max(0, 230 - e * 170);
            int s = r.nextInt(3) == 0 ? 2 : 1;
            if (ba <= 0) continue;
            g.setColor(new Color(i % 3 == 0 ? 46 : 255, i % 3 == 0 ? 42 : 255,
                    i % 3 == 0 ? 64 : 255, ba));
            g.fillRect(bx, by, s, s);
        }
    }

    /** A thorned sentinel orb: void core, pale-tipped spines, one cold eye-slit. */
    private void drawUrchin(Graphics2D g, Urchin u) {
        double cx = u.x / PX, cy = u.y / PX, br = u.bodyRadius / PX;
        int spines = 16;
        double sway = Math.sin(frame * 0.04) * 0.08;
        for (int i = 0; i < spines; i++) {
            double ang = i * Math.PI * 2 / spines + sway;
            double len = u.spineLength / PX * (i % 2 == 0 ? 1.0 : 0.65)
                    * (0.9 + 0.1 * Math.sin(frame * 0.08 + i));
            int x1 = (int) Math.floor(cx + Math.cos(ang) * br);
            int y1 = (int) Math.floor(cy + Math.sin(ang) * br);
            int x2 = (int) Math.floor(cx + Math.cos(ang) * (br + len));
            int y2 = (int) Math.floor(cy + Math.sin(ang) * (br + len));
            g.setColor(OUTLINE);
            g.drawLine(x1, y1, x2, y2);
            g.setColor(MARBLE_HI);
            g.fillRect(x2, y2, 1, 1);
        }
        g.setColor(OUTLINE);
        disc(g, cx, cy, br + 0.6);
        g.setColor(VOID);
        disc(g, cx, cy, br - 0.4);
        g.setColor(VOID_EDGE);
        disc(g, cx - 0.7, cy - 0.7, br - 1.6);
        // A pale ring of plating and a narrow glowing eye.
        int ix = (int) Math.floor(cx), iy = (int) Math.floor(cy);
        g.setColor(MARBLE_MID);
        g.fillRect(ix - 2, iy - (int) br, 4, 1);
        boolean blink = (frame % 180) < 6;
        g.setColor(new Color(255, 250, 236));
        g.fillRect(ix - 1, iy, 3, blink ? 0 : 1);
        g.setColor(GOLD);
        g.fillRect(ix - 2, iy, 1, blink ? 0 : 1);
        g.fillRect(ix + 2, iy, 1, blink ? 0 : 1);
    }

    /** The finish: a slender white pillar flying an ivory pennant; gilds on win. */
    private void drawFinish(Graphics2D g, Finish f) {
        int poleX = gx(f.left()) + 5;
        int baseY = gx(f.bottom() - Level.FINISH_SINK);
        int topY = gx(f.top()) + 3;
        boolean won = world.isFinished();

        // Pedestal.
        g.setColor(OUTLINE);
        g.fillRect(poleX - 3, baseY - 3, 8, 3);
        g.setColor(MARBLE_HI);
        g.fillRect(poleX - 2, baseY - 3, 6, 1);
        g.setColor(MARBLE_MID);
        g.fillRect(poleX - 2, baseY - 2, 6, 1);
        // Pole.
        g.setColor(OUTLINE);
        g.fillRect(poleX - 1, topY, 4, baseY - 3 - topY);
        g.setColor(MARBLE_HI);
        g.fillRect(poleX, topY, 1, baseY - 3 - topY);
        g.setColor(MARBLE_SHADE);
        g.fillRect(poleX + 1, topY, 1, baseY - 3 - topY);
        for (int y = topY + 4; y < baseY - 4; y += 5) { // gold bands
            g.setColor(GOLD);
            g.fillRect(poleX, y, 2, 1);
        }
        // Finial orb, glowing when won.
        if (won) {
            int a = 90 + (int) (60 * Math.sin(frame * 0.15));
            g.setColor(new Color(255, 236, 170, a));
            disc(g, poleX + 1, topY - 2, 4.5);
        }
        g.setColor(OUTLINE);
        disc(g, poleX + 1, topY - 2, 2.2);
        g.setColor(won ? new Color(255, 240, 180) : GOLD);
        disc(g, poleX + 1, topY - 2, 1.3);

        // Swallow-tailed pennant, each row rippling a pixel with the breeze.
        int fw = 13, fh = 9, fy = topY + 1;
        Color cloth = won ? GOLD : MARBLE_HI, trim = won ? GOLD_DARK : GOLD;
        for (int k = 0; k < fh; k++) {
            int wave = (int) Math.round(Math.sin(frame * 0.12 - k * 0.6));
            int notch = Math.max(0, 3 - Math.abs(k - fh / 2) * 3 / (fh / 2)); // swallowtail cut
            int len = fw - notch + wave;
            int x = poleX + 3;
            boolean edge = k == 0 || k == fh - 1;
            g.setColor(OUTLINE);
            g.fillRect(x, fy + k, len + 1, 1);
            if (!edge) {
                g.setColor(k == 1 || k == 2 ? trim : cloth);
                g.fillRect(x, fy + k, len, 1);
            }
            if (!edge && k > fh / 2) {
                g.setColor(won ? GOLD_DARK : MARBLE_MID); // cloth shading
                g.fillRect(x + len - 3, fy + k, 2, 1);
            }
        }
        g.setColor(OUTLINE);
        g.fillRect(poleX + 3, fy - 1, fw - 2, 1);
        g.fillRect(poleX + 3, fy + fh, fw - 2, 1);
    }

    // ---------------------------------------------------------------- overlays

    /** "LEVEL COMPLETE!" — a soft white wash with ink-and-gold lettering. */
    private void drawVictoryOverlay(Graphics2D g2, int viewW, int viewH) {
        double appear = Math.min(1.0, world.finishElapsed() / 0.4);
        g2.setColor(new Color(250, 249, 253, (int) (appear * 175)));
        g2.fillRect(0, 0, viewW, viewH);

        int ty = viewH / 2;
        int size = 18, scale = Math.max(3, viewW / 240);
        pixelText(g2, lastLevel() ? "ALL LEVELS COMPLETE!" : "LEVEL " + (levelIndex + 1) + " COMPLETE!",
                viewW / 2, ty, size, scale,
                withAlpha(new Color(40, 36, 58), (int) (appear * 255)),
                withAlpha(GOLD, (int) (appear * 255)), true);

        // The run's time, and either NEW BEST! or the best it was up against.
        String result = "TIME " + Settings.formatTime(runTime);
        String sub = newBest
                ? (prevBest < 0 ? "FIRST CLEAR - BEST SET" : "NEW BEST!  (was " + Settings.formatTime(prevBest) + ")")
                : "BEST " + Settings.formatTime(prevBest) + "   (+" + Settings.formatTime(runTime - prevBest) + ")";
        pixelText(g2, result, viewW / 2, ty + 44, 12, 2,
                withAlpha(new Color(40, 36, 58), (int) (appear * 255)),
                withAlpha(MARBLE_HI, (int) (appear * 255)), true);
        pixelText(g2, sub, viewW / 2, ty + 72, 9, 2,
                withAlpha(newBest ? GOLD_DARK : new Color(110, 104, 136), (int) (appear * 255)),
                withAlpha(MARBLE_HI, (int) (appear * 255)), true);
        int btnY = ty + 96;
        if (pearlThisRun) {
            pixelText(g2, firstPearl ? "HIDDEN PEARL FOUND!" : "PEARL CARRIED HOME", viewW / 2, ty + 100, 10, 2,
                    withAlpha(GOLD_DARK, (int) (appear * 255)), withAlpha(MARBLE_HI, (int) (appear * 255)), true);
            btnY = ty + 120;
        }

        double btnAppear = Math.max(0, Math.min(1.0, (world.finishElapsed() - 0.3) / 0.3));
        if (btnAppear <= 0) {
            return;
        }
        drawOverlayButton(g2, lastLevel() ? "Play Again" : "Next Level", viewW, viewH, btnY, btnAppear,
                MARBLE_HI, GOLD, new Color(40, 36, 58), OUTLINE, new Color(110, 104, 136));
    }

    /** "YOU DIED" — the void closes in; pale lettering and a Retry button. */
    private void drawDiedOverlay(Graphics2D g2, int viewW, int viewH) {
        double e = world.deathElapsed();
        double appear = Math.min(1.0, e / 0.5);
        g2.setColor(withAlpha(VOID, (int) (appear * 210)));
        g2.fillRect(0, 0, viewW, viewH);

        int ty = viewH / 2;
        int scale = Math.max(4, viewW / 200);
        pixelText(g2, "YOU DIED", viewW / 2, ty, 18, scale,
                withAlpha(MARBLE_HI, (int) (appear * 255)),
                withAlpha(new Color(120, 60, 80), (int) (appear * 255)), true);
        pixelText(g2, "Pricked by a sea urchin", viewW / 2, ty + 36, 10, 2,
                withAlpha(MARBLE_SHADE, (int) (appear * 230)), null, true);

        double btnAppear = Math.max(0, Math.min(1.0, (e - DIED_BUTTON_DELAY + 0.3) / 0.3));
        drawOverlayButton(g2, "Retry", viewW, viewH, ty + 64, btnAppear,
                VOID_EDGE, new Color(78, 72, 102), MARBLE_HI, MARBLE_SHADE, MARBLE_SHADE);
    }

    /**
     * A centred pixel-style button with notched corners (sets
     * {@link #overlayBtn}) and a key hint below it.
     */
    private void drawOverlayButton(Graphics2D g2, String label, int viewW, int viewH, int y,
                                   double appear, Color fill, Color hotFill, Color text,
                                   Color border, Color hint) {
        if (appear <= 0) {
            return;
        }
        int bw = Math.max(200, viewW / 6) / PX * PX, bh = Math.max(52, viewH / 13) / PX * PX;
        int bx = (viewW / 2 - bw / 2) / PX * PX;
        overlayBtn.setBounds(bx, y, bw, bh);
        int ba = (int) (appear * 255);
        Color f = btnHover && buttonReady() ? hotFill : fill;

        // Border with chamfered corners, then fill, then a lit top row.
        g2.setColor(withAlpha(border, ba));
        g2.fillRect(bx + PX, y, bw - 2 * PX, bh);
        g2.fillRect(bx, y + PX, bw, bh - 2 * PX);
        g2.setColor(withAlpha(f, ba));
        g2.fillRect(bx + PX, y + PX, bw - 2 * PX, bh - 2 * PX);
        g2.setColor(withAlpha(new Color(255, 255, 255), ba / 3));
        g2.fillRect(bx + 2 * PX, y + PX, bw - 4 * PX, PX);
        g2.setColor(withAlpha(GOLD, ba));
        g2.fillRect(bx + PX, y + bh - 2 * PX, bw - 2 * PX, PX / 2);

        FontMetrics lfm = getFontMetrics(new Font(Font.SANS_SERIF, Font.BOLD, 12));
        int th = (lfm.getAscent() + lfm.getDescent()) * 2;
        pixelText(g2, label, viewW / 2, y + (bh - th) / 2 + lfm.getAscent() * 2, 12, 2,
                withAlpha(text, ba), null, true);
        pixelText(g2, "Click or press Enter / R", viewW / 2, y + bh + 28, 8, 2,
                withAlpha(hint, (int) (appear * 230)), null, true);
    }
}
