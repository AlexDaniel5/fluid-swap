package fluidswap;

import static fluidswap.PixelArt.GOLD;
import static fluidswap.PixelArt.GOLD_DARK;
import static fluidswap.PixelArt.HUD_INK;
import static fluidswap.PixelArt.INK;
import static fluidswap.PixelArt.MARBLE_HI;
import static fluidswap.PixelArt.MARBLE_SHADE;
import static fluidswap.PixelArt.OUTLINE;
import static fluidswap.PixelArt.PX;
import static fluidswap.PixelArt.VOID;
import static fluidswap.PixelArt.VOID_EDGE;
import static fluidswap.PixelArt.pixelText;
import static fluidswap.PixelArt.pixelTextWidth;
import static fluidswap.PixelArt.withAlpha;

import java.awt.Color;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;

/**
 * Everything drawn over the scene in screen space while a level is on: the
 * control and status lines, the timer and pearl status, short toasts, the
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

    /** How a finished run went, for the victory screen. */
    record RunResult(double time, double prevBest, boolean newBest, boolean withPearl, boolean firstPearl) {}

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

    /** Draw the HUD or the screen the level is on, then any toast. */
    void paint(Graphics2D g2, int viewW, int viewH, World world, int levelIndex, boolean lastLevel,
               Settings settings) {
        if (world.isFinished()) {
            drawVictory(g2, viewW, viewH, world, levelIndex, lastLevel);
        } else if (world.isDead() && world.killedByEnemy()) {
            drawDied(g2, viewW, viewH, world);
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
            drawStatus(g2, viewW, world, levelIndex, settings);
        }
        drawToast(g2, viewW);
    }

    /** The control line, the movement status, the level and form, and the timer. */
    private void drawStatus(Graphics2D g2, int viewW, World world, int levelIndex, Settings settings) {
        Player p = world.player;
        String medium = switch (p.medium()) {
            case WATERFALL -> "WATERFALL (climb)";
            case WATER -> "WATER (fast)";
            case LAND -> "LAND (slow)";
            case AIR -> "AIR (medium)";
        };
        // The keys as the player has bound them (the defaults read
        // "Move: A/D or ←/→   Jump/Swim/Climb up: Space/W/↑   ...").
        pixelText(g2, "Move: " + keymap.moveNames()
                + "   Jump/Swim/Climb up: " + keymap.names(Keymap.Action.JUMP, "/")
                + "   Climb down: " + keymap.names(Keymap.Action.DOWN, "/")
                + "   Dash: " + keymap.names(Keymap.Action.DASH, "/")
                + "   Slam: " + keymap.names(Keymap.Action.SLAM, "/")
                + "   Form: " + keymap.names(Keymap.Action.FORM, "/")
                + "   Pause: Esc   Mute: M",
                12, 22, 9, 2, HUD_INK, MARBLE_HI, false);
        String dash = p.dashing() ? "DASHING"
                : p.dashReady() && p.dashCooldown() == 0 ? "ready" : "spent";
        String slam = p.slamming() ? "SLAMMING"
                : p.slamReady() && p.slamCooldown() == 0 ? "ready" : "spent";
        pixelText(g2, "Medium: " + medium + "   speed=" + (int) world.activeMoveSpeed()
                + "   dash: " + dash + "   slam: " + slam,
                12, 44, 9, 2, HUD_INK, MARBLE_HI, false);
        String form = p.form() == Player.Form.FIRE ? "FIRE (lava-proof)" : "WATER (water-proof)";
        String formKey = keymap.names(Keymap.Action.FORM, "/");
        String swap = world.formSwitchUnsafe() ? "[" + formKey + ": UNSAFE here]" : "[" + formKey + " to switch]";
        pixelText(g2, "Level " + (levelIndex + 1) + ": " + Level.name(levelIndex)
                + "   Form: " + form + "  " + swap,
                12, 66, 9, 2, HUD_INK, MARBLE_HI, false);
        drawTimer(g2, viewW, world, levelIndex, settings);
    }

    /** The running level timer and this level's best, right-aligned under the controls line. */
    private void drawTimer(Graphics2D g2, int viewW, World world, int levelIndex, Settings settings) {
        String time = Settings.formatTime(world.levelTime());
        String best = "BEST " + Settings.formatTime(settings.bestTime(levelIndex));
        int bestW = pixelTextWidth(best, 9, 2);
        // Fixed-width slot for the time so the digits don't jiggle the layout.
        int timeW = pixelTextWidth("00:00.00", 14, 2);
        int right = viewW - 16;
        pixelText(g2, best, right - bestW, 66, 9, 2, HUD_INK, MARBLE_HI, false);
        pixelText(g2, time, right - timeW, 48, 14, 2, INK, MARBLE_HI, false);
        String pearl = world.carryingPearl() ? "PEARL: CARRYING"
                : settings.pearlFound(levelIndex) ? "PEARL: FOUND" : "PEARL: ?";
        int pw = pixelTextWidth(pearl, 9, 2);
        pixelText(g2, pearl, right - pw, 88, 9, 2,
                world.carryingPearl() ? GOLD_DARK : HUD_INK, MARBLE_HI, false);
    }

    /** The toast, fading out at the end. */
    private void drawToast(Graphics2D g2, int viewW) {
        if (toastTime <= 0 || toast == null) return;
        int a = (int) (255 * Math.min(1.0, toastTime / 0.3));
        pixelText(g2, toast, viewW / 2, 110, 10, 2, withAlpha(INK, a), withAlpha(MARBLE_HI, a), true);
    }

    /** "LEVEL COMPLETE!" — a soft white wash with ink-and-gold lettering. */
    private void drawVictory(Graphics2D g2, int viewW, int viewH, World world, int levelIndex,
                             boolean lastLevel) {
        double appear = Math.min(1.0, world.finishElapsed() / 0.4);
        g2.setColor(new Color(250, 249, 253, (int) (appear * 175)));
        g2.fillRect(0, 0, viewW, viewH);

        int ty = viewH / 2;
        int size = 18, scale = Math.max(3, viewW / 240);
        pixelText(g2, lastLevel ? "ALL LEVELS COMPLETE!" : "LEVEL " + (levelIndex + 1) + " COMPLETE!",
                viewW / 2, ty, size, scale,
                withAlpha(INK, (int) (appear * 255)),
                withAlpha(GOLD, (int) (appear * 255)), true);

        // The run's time, and either NEW BEST! or the best it was up against.
        RunResult r = result != null ? result : new RunResult(world.levelTime(), -1, false, false, false);
        String time = "TIME " + Settings.formatTime(r.time());
        String sub = r.newBest()
                ? (r.prevBest() < 0 ? "FIRST CLEAR - BEST SET" : "NEW BEST!  (was " + Settings.formatTime(r.prevBest()) + ")")
                : "BEST " + Settings.formatTime(r.prevBest()) + "   (+" + Settings.formatTime(r.time() - r.prevBest()) + ")";
        pixelText(g2, time, viewW / 2, ty + 44, 12, 2,
                withAlpha(INK, (int) (appear * 255)),
                withAlpha(MARBLE_HI, (int) (appear * 255)), true);
        pixelText(g2, sub, viewW / 2, ty + 72, 9, 2,
                withAlpha(r.newBest() ? GOLD_DARK : new Color(110, 104, 136), (int) (appear * 255)),
                withAlpha(MARBLE_HI, (int) (appear * 255)), true);
        int btnY = ty + 96;
        if (r.withPearl()) {
            pixelText(g2, r.firstPearl() ? "HIDDEN PEARL FOUND!" : "PEARL CARRIED HOME", viewW / 2, ty + 100, 10, 2,
                    withAlpha(GOLD_DARK, (int) (appear * 255)), withAlpha(MARBLE_HI, (int) (appear * 255)), true);
            btnY = ty + 120;
        }

        double btnAppear = Math.max(0, Math.min(1.0, (world.finishElapsed() - 0.3) / 0.3));
        if (btnAppear <= 0) {
            return;
        }
        drawButton(g2, lastLevel ? "Play Again" : "Next Level", viewW, viewH, btnY, btnAppear,
                buttonReady(world), MARBLE_HI, GOLD, INK, OUTLINE, new Color(110, 104, 136));
    }

    /** "YOU DIED" — the void closes in; pale lettering and a Retry button. */
    private void drawDied(Graphics2D g2, int viewW, int viewH, World world) {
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
        drawButton(g2, "Retry", viewW, viewH, ty + 64, btnAppear, buttonReady(world),
                VOID_EDGE, new Color(78, 72, 102), MARBLE_HI, MARBLE_SHADE, MARBLE_SHADE);
    }

    /**
     * A centred pixel-style button with notched corners (laying out
     * {@link #overlayBtn}) and a key hint below it.
     */
    private void drawButton(Graphics2D g2, String label, int viewW, int viewH, int y, double appear,
                            boolean ready, Color fill, Color hotFill, Color text, Color border, Color hint) {
        if (appear <= 0) {
            return;
        }
        int bw = Math.max(200, viewW / 6) / PX * PX, bh = Math.max(52, viewH / 13) / PX * PX;
        int bx = (viewW / 2 - bw / 2) / PX * PX;
        overlayBtn.setBounds(bx, y, bw, bh);
        int ba = (int) (appear * 255);
        Color f = btnHover && ready ? hotFill : fill;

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

        FontMetrics lfm = PixelArt.metrics(12);
        int th = (lfm.getAscent() + lfm.getDescent()) * 2;
        pixelText(g2, label, viewW / 2, y + (bh - th) / 2 + lfm.getAscent() * 2, 12, 2,
                withAlpha(text, ba), null, true);
        pixelText(g2, "Click or press Enter / R", viewW / 2, y + bh + 28, 8, 2,
                withAlpha(hint, (int) (appear * 230)), null, true);
    }
}
