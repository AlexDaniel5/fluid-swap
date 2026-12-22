package fluidswap;

import static fluidswap.PixelArt.GOLD;
import static fluidswap.PixelArt.GOLD_DARK;
import static fluidswap.PixelArt.HUD_INK;
import static fluidswap.PixelArt.INK;
import static fluidswap.PixelArt.MARBLE_HI;
import static fluidswap.PixelArt.MARBLE_SHADE;
import static fluidswap.PixelArt.PX;
import static fluidswap.PixelArt.VOID;
import static fluidswap.PixelArt.pixelText;
import static fluidswap.PixelArt.withAlpha;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.List;

/**
 * Everything drawn over the scene in screen space while a level is on: the
 * form and ability keys, the clock and the run so far, short toasts, the
 * fade after a respawn, the slide into the void on a fall, and the two end
 * screens with their button ("LEVEL COMPLETE!" with the run's time, and
 * "YOU DIED" after an urchin).
 */
final class Hud {

    /** Seconds of fade-in after a respawn or a level start. */
    private static final double RESPAWN_FADE = 0.4;
    /**
     * The victory button becomes clickable this long after the finish, so a
     * held key or stray click right at the flag doesn't skip the screen.
     */
    private static final double BUTTON_DELAY = 0.6;
    /** The "YOU DIED" Retry button waits for the death burst to play. */
    private static final double DIED_BUTTON_DELAY = 0.9;
    private static final double TOAST_TIME = 1.4;

    /**
     * How a finished run went, for the victory screen: its medal (and whether
     * that's better than the level had), and how far ahead of (negative) or
     * behind the best ghost it was (NaN with no ghost).
     */
    record RunResult(double time, double prevBest, boolean newBest, boolean withPearl, boolean firstPearl,
                     Settings.Medal medal, boolean medalUpgrade, double vsGhost) {}

    /** A time difference as a split: "-0.42" ahead, "+1.05" behind. */
    static String delta(double seconds) {
        long cs = Math.round(Math.abs(seconds) * 100);
        String sign = seconds < 0 && cs > 0 ? "-" : "+";
        return cs >= 6000
                ? sign + String.format("%d:%02d.%02d", cs / 6000, (cs / 100) % 60, cs % 100)
                : sign + String.format("%d.%02d", cs / 100, cs % 100);
    }

    private String toast;
    private double toastTime;
    private double respawnFade;
    private RunResult result;
    private final Rectangle overlayBtn = new Rectangle();
    private boolean btnHover;
    private final Keymap keymap;

    Hud(Keymap keymap) {
        this.keymap = keymap;
    }

    /** A new run: no result yet, fade in from dark, button not hovered. */
    void reset() {
        result = null;
        respawnFade = RESPAWN_FADE;
        btnHover = false;
    }

    /** Fade in from dark (after a respawn). */
    void fadeIn() {
        respawnFade = RESPAWN_FADE;
    }

    /** Show a short confirmation near the top of the screen. */
    void toast(String text) {
        toast = text;
        toastTime = TOAST_TIME;
    }

    /** Age the toast (it keeps fading even while paused or in a menu). */
    void tickToast(double dt) {
        toastTime = Math.max(0, toastTime - dt);
    }

    /** Age the respawn fade (only while playing). */
    void tickFade(double dt) {
        if (respawnFade > 0) {
            respawnFade = Math.max(0, respawnFade - dt);
        }
    }

    /** The level was finished: remember how the run went. */
    void finished(RunResult result) {
        this.result = result;
    }

    /** True when the victory "Next Level"/"Play Again" or the death "Retry" button is clickable. */
    static boolean buttonReady(World world) {
        if (world.isFinished()) {
            return world.finishElapsed() >= BUTTON_DELAY;
        }
        return world.isDead() && world.killedByEnemy() && world.deathElapsed() >= DIED_BUTTON_DELAY;
    }

    /** The pointer moved: track whether it is over a ready button. True if that changed. */
    boolean hover(Point p, World world) {
        boolean now = buttonReady(world) && overlayBtn.contains(p);
        if (now == btnHover) return false;
        btnHover = now;
        return true;
    }

    /** True while the pointer is over a ready button. */
    boolean buttonHovered() {
        return btnHover;
    }

    /** True if {@code p} is on a ready button. */
    boolean buttonAt(Point p, World world) {
        return buttonReady(world) && overlayBtn.contains(p);
    }

    /**
     * Draw the HUD, or the end screen the level is on. {@code pad} names the
     * gamepad's buttons instead of the keys.
     */
    void paint(Graphics2D g2, int viewW, int viewH, World world, int levelIndex, boolean lastLevel,
               Settings settings, Ghost ghost, boolean pad) {
        if (world.isFinished()) {
            drawVictory(g2, viewW, viewH, world, levelIndex, lastLevel, pad);
        } else if (world.isDead() && world.killedByEnemy()) {
            drawDied(g2, viewW, viewH, world, pad);
        } else if (world.isDead()) {
            // Sink into the void toward the moment of respawn.
            int a = (int) Math.min(210, (world.deathElapsed() / World.DEATH_DURATION) * 230);
            g2.setColor(withAlpha(VOID, a));
            g2.fillRect(0, 0, viewW, viewH);
            String epitaph = switch (world.deathCause()) {
                case DOUSED -> "Doused…";
                case BOILED -> "Boiled away…";
                case WISP -> "Snuffed out by a wisp…";
                default -> "Lost to the depths…";
            };
            pixelText(g2, epitaph, viewW / 2, viewH / 2, 12, 3,
                    withAlpha(MARBLE_HI, Math.min(255, a + 40)), null, true);
        } else {
            if (respawnFade > 0) {
                int a = (int) ((respawnFade / RESPAWN_FADE) * 190);
                g2.setColor(withAlpha(VOID, a));
                g2.fillRect(0, 0, viewW, viewH);
            }
            drawStatus(g2, viewW, viewH, world, levelIndex, settings, ghost, pad);
        }
    }

    /**
     * The form and abilities top left, the clock and the run top right, and
     * (with the hints option on) the movement keys along the bottom.
     */
    private void drawStatus(Graphics2D g, int viewW, int viewH, World world, int levelIndex, Settings settings,
                            Ghost ghost, boolean pad) {
        drawAbilities(g, world, pad);
        drawRun(g, viewW, world, levelIndex, settings, ghost);
        if (settings.controlHints()) {
            List<Ui.Hint> hints = List.of(
                    new Ui.Hint(cap(Keymap.Action.LEFT) + " " + cap(Keymap.Action.RIGHT), "Stick", "Move"),
                    new Ui.Hint(cap(Keymap.Action.JUMP), "A", "Jump / swim up"),
                    new Ui.Hint(cap(Keymap.Action.DOWN), "Stick↓", "Climb down"),
                    new Ui.Hint("Esc", "Start", "Pause"));
            int w = Ui.hintsWidth(pad, hints) - 28, cy = viewH - 32;
            Ui.plate(g, viewW / 2 - w / 2 - 16, cy - 20, w + 32, 40);
            Ui.hints(g, viewW / 2, cy, pad, INK, hints);
        }
    }

    /** An action's first key as one word, since a hint's keys are split at spaces ("Page Down" is one key). */
    private String cap(Keymap.Action a) {
        return keymap.firstName(a).replace(' ', '\u00a0');
    }

    /**
     * The form the orb is in, and a key for each ability: gold when it can be
     * used, grey when it's spent, and red on the form key where switching
     * would kill you.
     */
    private void drawAbilities(Graphics2D g, World world, boolean pad) {
        Player p = world.player;
        boolean fire = p.form() == Player.Form.FIRE;
        boolean unsafe = world.formSwitchUnsafe();
        String[] keys = pad ? new String[] {"X", "B", "Y"}
                : new String[] {keymap.firstName(Keymap.Action.DASH), keymap.firstName(Keymap.Action.SLAM),
                    keymap.firstName(Keymap.Action.FORM)};
        String[] labels = {"Dash", "Slam", unsafe ? "Unsafe!" : "Switch"};
        Color ready = GOLD, spent = MARBLE_SHADE;
        Color[] faces = {p.dashReady() && p.dashCooldown() == 0 ? ready : spent,
            p.slamReady() && p.slamCooldown() == 0 ? ready : spent,
            unsafe ? new Color(232, 128, 120) : ready};

        int x = 16, y = 16, h = 48, cy = y + h / 2;
        int formW = Math.max(Ui.textWidth("Water", Ui.BODY), Ui.textWidth("Fire", Ui.BODY));
        int switchW = Math.max(Ui.textWidth("Switch", Ui.SMALL), Ui.textWidth("Unsafe!", Ui.SMALL));
        int w = 48 + formW + 20;
        for (int i = 0; i < 3; i++) {
            w += Ui.keycapWidth(keys[i]) + 8 + (i == 2 ? switchW : Ui.textWidth(labels[i], Ui.SMALL)) + 16;
        }
        Ui.plate(g, x, y, w, h);
        orb(g, x + 26, cy, fire);
        Ui.text(g, fire ? "Fire" : "Water", x + 48, cy, Ui.BODY, INK);
        x += 48 + formW + 20;
        for (int i = 0; i < 3; i++) {
            int kw = Ui.keycapWidth(keys[i]);
            boolean lit = faces[i] != spent;
            Ui.keycap(g, keys[i], new Rectangle(x, cy - Ui.KEYCAP_H / 2, kw, Ui.KEYCAP_H), faces[i],
                    lit ? INK : HUD_INK);
            x += kw + 8;
            Ui.text(g, labels[i], x, cy, Ui.SMALL, i == 2 && unsafe ? Ui.ERROR : lit ? INK : HUD_INK);
            x += (i == 2 ? switchW : Ui.textWidth(labels[i], Ui.SMALL)) + 16;
        }
    }

    /** A small picture of the orb in its current form. */
    private static void orb(Graphics2D g2, int cx, int cy, boolean fire) {
        Graphics2D d = (Graphics2D) g2.create();
        d.translate(cx, cy);
        d.scale(PX, PX);
        d.setColor(fire ? new Color(104, 26, 10) : new Color(24, 70, 112));
        PixelArt.disc(d, 0, 0, 4);
        d.setColor(fire ? new Color(228, 92, 26) : new Color(58, 140, 196));
        PixelArt.disc(d, 0, 0, 3);
        d.setColor(fire ? new Color(255, 196, 70) : new Color(118, 196, 232));
        PixelArt.disc(d, 0, fire ? 1 : 0, 1.6);
        d.setColor(MARBLE_HI);
        d.fillRect(-2, -2, 1, 1);
        d.dispose();
    }

    /**
     * The level's clock, then its par, best and ghost times, the deaths and
     * the pearl. While the run is still inside par the clock is ink; past par
     * it greys.
     */
    private void drawRun(Graphics2D g, int viewW, World world, int levelIndex, Settings settings, Ghost ghost) {
        List<String[]> rows = new ArrayList<>();
        if (world.par() > 0) rows.add(new String[] {"Par", Settings.formatTime(world.par())});
        rows.add(new String[] {"Best", Settings.formatTime(settings.bestTime(levelIndex))});
        if (ghost != null && settings.ghostShown()) {
            rows.add(new String[] {"Ghost", Settings.formatTime(ghost.time())});
        }
        rows.add(new String[] {"Deaths", String.valueOf(world.deaths())});
        boolean carrying = world.carryingPearl();
        rows.add(new String[] {"Pearl", carrying ? "Carrying" : settings.pearlFound(levelIndex) ? "Found" : "Hidden"});

        int w = 208, x = viewW - 16 - w, y = 16, line = 22;
        Ui.plate(g, x, y, w, 52 + rows.size() * line + 8);
        // Fixed-width slot for the time so the digits don't jiggle the layout.
        int timeX = x + (w - Ui.textWidth("0:00.00", Ui.CLOCK)) / 2;
        boolean underPar = world.par() <= 0 || world.levelTime() <= world.par();
        Ui.text(g, Settings.formatTime(world.levelTime()), timeX, y + 26, Ui.CLOCK, underPar ? INK : HUD_INK);
        int cy = y + 52 + line / 2 - 2;
        for (String[] row : rows) {
            boolean gold = carrying && row[0].equals("Pearl");
            Ui.text(g, row[0], x + 16, cy, Ui.SMALL, HUD_INK);
            Ui.textRight(g, row[1], x + w - 14, cy, Ui.SMALL, gold ? GOLD_DARK : INK);
            cy += line;
        }
    }

    /** Debug mode only: what the orb is moving through, and how fast that lets it go. */
    void paintDebug(Graphics2D g, World world) {
        Ui.text(g, world.player.medium() + "  speed " + (int) world.activeMoveSpeed(), 20, 84, Ui.SMALL, INK);
    }

    /** The toast, on a plate at the top of the screen, fading out at the end. */
    void paintToast(Graphics2D g2, int viewW) {
        if (toastTime <= 0 || toast == null) return;
        Graphics2D g = Ui.faded(g2, toastTime / 0.3);
        int w = Ui.textWidth(toast, Ui.BODY) + 48;
        Ui.panel(g, new Rectangle(viewW / 2 - w / 2, 84, w, 48));
        Ui.textCentered(g, toast, viewW / 2, 106, Ui.BODY, INK);
        g.dispose();
    }

    /** "LEVEL COMPLETE!": a soft white wash, the run on a marble panel, and the button. */
    private void drawVictory(Graphics2D g2, int viewW, int viewH, World world, int levelIndex,
                             boolean lastLevel, boolean pad) {
        double appear = Math.min(1.0, world.finishElapsed() / 0.4);
        g2.setColor(new Color(250, 249, 253, (int) (appear * 175)));
        g2.fillRect(0, 0, viewW, viewH);

        RunResult r = result != null ? result : new RunResult(world.levelTime(), -1, false, false, false,
                Settings.Medal.NONE, false, Double.NaN);
        List<String[]> rows = new ArrayList<>(); // label, value, "gold" if it's worth celebrating
        if (r.newBest()) {
            rows.add(new String[] {"Best", r.prevBest() < 0 ? "First clear!"
                    : "New best! Was " + Settings.formatTime(r.prevBest()), "gold"});
        } else {
            rows.add(new String[] {"Best", Settings.formatTime(r.prevBest())
                    + "  (" + delta(r.time() - r.prevBest()) + ")", ""});
        }
        if (!Double.isNaN(r.vsGhost())) {
            rows.add(new String[] {"Ghost", delta(r.vsGhost()), r.vsGhost() < 0 ? "gold" : ""});
        }
        boolean showMedal = r.medal() != Settings.Medal.NONE && world.par() > 0;
        if (showMedal) {
            rows.add(new String[] {"Medal", Ui.medalName(r.medal()) + (r.medalUpgrade() ? "!" : "")
                    + "  (par " + Settings.formatTime(world.par()) + ")",
                r.medal() == Settings.Medal.GOLD ? "gold" : ""});
        }
        int deaths = world.deaths();
        rows.add(new String[] {"Deaths", deaths == 0 ? "Deathless!" : String.valueOf(deaths), deaths == 0 ? "gold" : ""});
        if (r.withPearl()) {
            rows.add(new String[] {"Pearl", r.firstPearl() ? "Found!" : "Carried home", "gold"});
        }

        int cx = viewW / 2, w = 520, line = 32, h = 84 + rows.size() * line + 20;
        int y = (viewH - (72 + 28 + h + 24 + BTN_H + 48)) / 2;
        Graphics2D g = Ui.faded(g2, appear);
        Ui.title(g, lastLevel ? "ALL LEVELS COMPLETE!" : "LEVEL " + (levelIndex + 1) + " COMPLETE!", cx, y + 36, 4,
                INK, GOLD);
        Rectangle panel = new Rectangle((cx - w / 2) / PX * PX, y + 100, w, h);
        Ui.panel(g, panel);
        Ui.title(g, Settings.formatTime(r.time()), cx, panel.y + 40, 3, INK, null);
        Ui.rule(g, panel.x + 24, panel.y + 72, w - 48);
        int cy = panel.y + 84 + line / 2;
        for (String[] row : rows) {
            Ui.text(g, row[0], panel.x + 32, cy, Ui.BODY, HUD_INK);
            Ui.textRight(g, row[1], panel.x + w - 32, cy, Ui.BODY, row[2].isEmpty() ? INK : GOLD_DARK);
            cy += line;
        }
        if (showMedal) Ui.medal(g, panel.x + w - 40, panel.y + 40, r.medal());
        if (r.withPearl()) Ui.pearl(g, panel.x + 40, panel.y + 40, true);
        g.dispose();

        drawButton(g2, lastLevel ? "Play again" : "Next level", cx, panel.y + h + 24,
                (world.finishElapsed() - 0.3) / 0.3, buttonReady(world), pad, HUD_INK);
    }

    /** "YOU DIED": the void closes in; pale lettering and a Retry button. */
    private void drawDied(Graphics2D g2, int viewW, int viewH, World world, boolean pad) {
        double e = world.deathElapsed();
        double appear = Math.min(1.0, e / 0.5);
        g2.setColor(withAlpha(VOID, (int) (appear * 210)));
        g2.fillRect(0, 0, viewW, viewH);

        int cx = viewW / 2, y = viewH / 2 - 130;
        Graphics2D g = Ui.faded(g2, appear);
        Ui.title(g, "YOU DIED", cx, y + 36, 6, MARBLE_HI, new Color(120, 60, 80));
        Ui.textCentered(g, "Pricked by a sea urchin", cx, y + 104, Ui.BODY, MARBLE_SHADE);
        g.dispose();

        double btnAppear = (e - DIED_BUTTON_DELAY + 0.3) / 0.3;
        String where = world.activeCheckpoint() != null ? "Back to the last lantern" : "Back to the start";
        Graphics2D late = Ui.faded(g2, btnAppear);
        Ui.textCentered(late, where + ". The clock keeps running.", cx, y + 136, Ui.SMALL, MARBLE_SHADE);
        late.dispose();
        drawButton(g2, "Retry", cx, y + 168, btnAppear, buttonReady(world), pad, MARBLE_SHADE);
    }

    private static final int BTN_W = 260, BTN_H = 52;

    /** An end screen's button (laying out {@link #overlayBtn}) with its key hint below it. */
    private void drawButton(Graphics2D g2, String label, int cx, int y, double appear, boolean ready, boolean pad,
                            Color hintInk) {
        if (appear <= 0) return;
        overlayBtn.setBounds((cx - BTN_W / 2) / PX * PX, y, BTN_W, BTN_H);
        Graphics2D g = Ui.faded(g2, appear);
        Ui.button(g, label, overlayBtn, btnHover && ready, Ui.HEAD);
        Ui.hints(g, cx, y + BTN_H + 32, pad, hintInk, List.of(new Ui.Hint("Enter", "A", "Continue")));
        g.dispose();
    }
}
