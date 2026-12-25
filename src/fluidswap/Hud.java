package fluidswap;

import static fluidswap.PixelArt.GOLD;
import static fluidswap.PixelArt.GOLD_DARK;
import static fluidswap.PixelArt.HUD_INK;
import static fluidswap.PixelArt.INK;
import static fluidswap.PixelArt.MARBLE_HI;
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
 * clock, the level's tips, short toasts, the fade after a respawn, the slide
 * into the void on a death, and the "LEVEL COMPLETE!" screen with the run's
 * time and its button. The rest of the run (its best, par, deaths) is on the
 * pause menu, so that nothing but the clock is on screen in play.
 */
final class Hud {

    /** Seconds of fade-in after a respawn or a level start. */
    private static final double RESPAWN_FADE = 0.4;
    /**
     * The victory button becomes clickable this long after the finish, so a
     * held key or stray click right at the flag doesn't skip the screen.
     */
    private static final double BUTTON_DELAY = 0.6;
    private static final double TOAST_TIME = 1.4;
    /** A tip stays this long after the player leaves its zone, so bobbing in and out of one doesn't flicker. */
    private static final double TIP_LINGER = 1.0;
    private static final double TIP_FADE = 0.2;

    /** Why a run's time doesn't count: it was played slowed down, or on a level with changes that aren't saved. */
    enum Untimed { SLOWED, DRAFT }

    /**
     * How a finished run went, for the victory screen: its medal (and whether
     * that's better than the level had), and how far ahead of (negative) or
     * behind the best ghost it was (NaN with no ghost). An
     * {@code untimed} run (null if it isn't one) has no medal, and isn't
     * measured against either.
     */
    record RunResult(double time, double prevBest, boolean newBest, boolean withPearl, boolean firstPearl,
                     Settings.Medal medal, boolean medalUpgrade, double vsGhost, Untimed untimed) {}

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
    // The tip on show, how long it has been, and how long since the player left its zone.
    private HintZone tip;
    private double tipShown, tipLeft;
    private final Rectangle overlayBtn = new Rectangle();
    private boolean btnHover;
    private final Keymap keymap;
    private final Padmap padmap;

    Hud(Keymap keymap, Padmap padmap) {
        this.keymap = keymap;
        this.padmap = padmap;
    }

    /** A new run: no result yet, fade in from dark, button not hovered. */
    void reset() {
        result = null;
        respawnFade = RESPAWN_FADE;
        btnHover = false;
        tip = null;
    }

    /** The tip on show, or null (for tests). */
    HintZone tip() {
        return tip;
    }

    /** Follow the player from one tip's zone to the next (only while playing). */
    void tickTip(World world, double dt) {
        HintZone here = world.isDead() ? null : world.hintHere();
        if (here != null && here != tip) {
            tip = here;
            tipShown = 0;
        }
        if (tip == null) return;
        tipShown += dt;
        tipLeft = here != null ? 0 : tipLeft + dt;
        if (tipLeft > TIP_LINGER) tip = null;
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

    /** True when the victory screen's "Next level"/"Play again" button can be pressed. */
    static boolean buttonReady(World world) {
        return world.isFinished() && world.finishElapsed() >= BUTTON_DELAY;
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
               Settings settings, boolean pad) {
        if (world.isFinished()) {
            drawVictory(g2, viewW, viewH, world, levelIndex, lastLevel, pad);
        } else if (world.isDead()) {
            // Sink into the void toward the moment of respawn.
            int a = (int) Math.min(210, (world.deathElapsed() / World.DEATH_DURATION) * 230);
            g2.setColor(withAlpha(VOID, a));
            g2.fillRect(0, 0, viewW, viewH);
            String epitaph = switch (world.deathCause()) {
                case DOUSED -> "Doused…";
                case BOILED -> "Boiled away…";
                case WISP -> "Snuffed out by a wisp…";
                case URCHIN -> "Pricked by an urchin…";
                case PIT -> "Lost to the depths…";
            };
            pixelText(g2, epitaph, viewW / 2, viewH / 2, 12, 3,
                    withAlpha(MARBLE_HI, Math.min(255, a + 40)), null, true);
        } else {
            if (respawnFade > 0) {
                int a = (int) ((respawnFade / RESPAWN_FADE) * 190);
                g2.setColor(withAlpha(VOID, a));
                g2.fillRect(0, 0, viewW, viewH);
            }
            drawClock(g2, world);
            if (tip != null && settings.tipsShown()) drawTip(g2, viewW / 2, viewH - 48, pad);
        }
    }

    /** How long the run has taken, top left. */
    private static void drawClock(Graphics2D g, World world) {
        String time = Settings.formatTime(world.levelTime());
        // Wide enough for any digits, so the plate doesn't twitch as they change.
        int w = Ui.textWidth(time.replaceAll("[0-9]", "0"), Ui.CLOCK) + 32;
        Ui.plate(g, 16, 16, w, 48);
        Ui.text(g, time, 32, 39, Ui.CLOCK, INK);
    }

    /** The level's tip for this spot, its controls as keys, on a plate of its own. */
    private void drawTip(Graphics2D g2, int cx, int cy, boolean pad) {
        double alpha = Math.min(tipShown, TIP_LINGER - tipLeft) / TIP_FADE;
        Graphics2D g = Ui.faded(g2, alpha);
        int w = tipWidth(tip, pad), x = cx - w / 2;
        Ui.plate(g, x - 20, cy - 24, w + 40, 48);
        for (HintZone.Part p : tip.parts()) {
            if (p.action() != null) {
                x += Ui.keycap(g, keyName(p.action(), pad), x, cy) + TIP_GAP;
            } else {
                Ui.text(g, p.words(), x, cy, Ui.BODY, INK);
                x += Ui.textWidth(p.words(), Ui.BODY) + TIP_GAP;
            }
        }
        g.dispose();
    }

    private static final int TIP_GAP = 10;

    /** How wide a tip is drawn, without its plate's margins. */
    int tipWidth(HintZone tip, boolean pad) {
        int w = -TIP_GAP;
        for (HintZone.Part p : tip.parts()) {
            w += TIP_GAP + (p.action() != null ? Ui.keycapWidth(keyName(p.action(), pad))
                    : Ui.textWidth(p.words(), Ui.BODY));
        }
        return w;
    }

    /** What to press for {@code a}: its first key, or its first button on the pad. */
    private String keyName(Keymap.Action a, boolean pad) {
        return (pad ? padmap : keymap).firstName(a);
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
                Settings.Medal.NONE, false, Double.NaN, null);
        List<String[]> rows = new ArrayList<>(); // label, value, "gold" if it's worth celebrating
        if (r.untimed() == Untimed.DRAFT) {
            rows.add(new String[] {"Level", "Not saved yet, so nothing counts", ""});
        } else if (r.untimed() == Untimed.SLOWED) {
            rows.add(new String[] {"Time", "Not saved: the game was slowed", ""});
            if (r.prevBest() >= 0) rows.add(new String[] {"Best", Settings.formatTime(r.prevBest()), ""});
        } else if (r.newBest()) {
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
        boolean draft = r.untimed() == Untimed.DRAFT;
        Ui.title(g, lastLevel && !draft ? "ALL LEVELS COMPLETE!" : "LEVEL " + (levelIndex + 1) + " COMPLETE!", cx, y + 36, 4,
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

        drawButton(g2, draft ? "Back to editor" : lastLevel ? "Play again" : "Next level", cx, panel.y + h + 24,
                (world.finishElapsed() - 0.3) / 0.3, buttonReady(world), pad, HUD_INK);
    }

    private static final int BTN_W = 260, BTN_H = 52;

    /** The victory screen's button (laying out {@link #overlayBtn}) with its key hint below it. */
    private void drawButton(Graphics2D g2, String label, int cx, int y, double appear, boolean ready, boolean pad,
                            Color hintInk) {
        if (appear <= 0) return;
        overlayBtn.setBounds((cx - BTN_W / 2) / PX * PX, y, BTN_W, BTN_H);
        Graphics2D g = Ui.faded(g2, appear);
        Ui.button(g, label, overlayBtn, btnHover && ready, Ui.HEAD);
        Ui.hints(g, cx, y + BTN_H + 32, pad, hintInk, List.of(
                new Ui.Hint("Enter", "A", "Continue"), new Ui.Hint("R", "", "Restart")));
        g.dispose();
    }
}
