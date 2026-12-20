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
import static fluidswap.PixelArt.blob;
import static fluidswap.PixelArt.pixelButton;
import static fluidswap.PixelArt.pixelText;
import static fluidswap.PixelArt.withAlpha;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.event.KeyEvent;

/**
 * The two menus: the level select (one numbered button per level, chosen
 * with its number key, ←/→ and Enter, or a click, with best times and found pearls) and the
 * pause menu (Resume / Restart level / Controls / Level select, chosen with a
 * click or ↑/↓ and Enter). Both carry the {@link AudioControls} row, and both
 * lead to the {@link ControlsScreen}.
 *
 * <p>The menus lay out their hit areas as they draw, and report what was
 * chosen; the panel decides what happens.
 */
final class Menu {

    static final String[] PAUSE_ITEMS = {"Resume", "Restart level", "Controls", "Level select"};
    static final int PAUSE_RESUME = 0, PAUSE_RESTART = 1, PAUSE_CONTROLS = 2, PAUSE_LEVELS = 3;
    /** {@link #clickLevelSelect} result for the Controls button. */
    static final int OPEN_CONTROLS = -2;

    private final AudioManager audio;
    private final Settings settings;
    private final AudioControls audioRow;
    private final OptionToggles options;
    private String optionChanged; // the last option flipped here, for the panel to confirm

    private final Rectangle[] levelBtns = new Rectangle[Level.COUNT];
    private int levelHover = -1;
    private final Rectangle controlsBtn = new Rectangle();
    private boolean controlsHover;
    private final Rectangle[] pauseBtns = new Rectangle[PAUSE_ITEMS.length];
    private int pauseSel; // highlighted item (keyboard and mouse share it)

    Menu(AudioManager audio, Settings settings, AudioControls audioRow, OptionToggles options) {
        this.audio = audio;
        this.settings = settings;
        this.audioRow = audioRow;
        this.options = options;
        for (int i = 0; i < levelBtns.length; i++) levelBtns[i] = new Rectangle();
        for (int i = 0; i < pauseBtns.length; i++) pauseBtns[i] = new Rectangle();
    }

    // ------------------------------------------------------------ level select

    /** Forget what was hovered (on arriving at the level select). */
    void clearHover() {
        levelHover = -1;
        controlsHover = false;
        audioRow.clearHover();
        options.clearHover();
    }

    /** The option a click just flipped ("GHOST OFF"), once, or null. */
    String takeOptionChange() {
        String s = optionChanged;
        optionChanged = null;
        return s;
    }

    /** Digit key (1-9, top row or keypad) to a 0-based level index, or -1. */
    static int levelKey(int code) {
        if (code >= KeyEvent.VK_1 && code <= KeyEvent.VK_9) return code - KeyEvent.VK_1;
        if (code >= KeyEvent.VK_NUMPAD1 && code <= KeyEvent.VK_NUMPAD9) return code - KeyEvent.VK_NUMPAD1;
        return -1;
    }

    /**
     * A key on the level select: ←/→ move the highlight (from the first
     * level, if none is lit yet), Enter/Space choose it. Returns the level
     * chosen (0-based), or -1.
     */
    int levelSelectKey(int c) {
        int n = Level.COUNT;
        if (n == 0) return -1;
        switch (c) {
            case KeyEvent.VK_LEFT -> {
                levelHover = levelHover < 0 ? 0 : (levelHover + n - 1) % n;
                audio.play(Sfx.UI_HOVER);
            }
            case KeyEvent.VK_RIGHT -> {
                levelHover = levelHover < 0 ? 0 : (levelHover + 1) % n;
                audio.play(Sfx.UI_HOVER);
            }
            case KeyEvent.VK_ENTER, KeyEvent.VK_SPACE -> {
                return levelHover;
            }
            default -> { }
        }
        return -1;
    }

    /** The highlighted level (by pointer or arrow keys), or -1. */
    int levelHighlighted() {
        return levelHover;
    }

    /** The pointer moved over the level select. True when it is over something clickable. */
    boolean hoverLevelSelect(Point p) {
        int h = levelAt(p);
        if (h >= 0 && h != levelHover) audio.play(Sfx.UI_HOVER);
        levelHover = h;
        boolean overControls = controlsBtn.contains(p);
        if (overControls && !controlsHover) audio.play(Sfx.UI_HOVER);
        controlsHover = overControls;
        boolean overSetting = audioRow.hover(p);
        boolean overOption = options.hover(p);
        return h >= 0 || overControls || overSetting || overOption;
    }

    /**
     * A click on the level select: the level chosen (0-based), {@link #OPEN_CONTROLS},
     * or -1 (audio controls act themselves).
     */
    int clickLevelSelect(Point p) {
        int n = levelAt(p);
        if (n >= 0) return n;
        if (controlsBtn.contains(p)) return OPEN_CONTROLS;
        if (!audioRow.click(p)) optionChanged = options.click(p);
        return -1;
    }

    private int levelAt(Point p) {
        for (int i = 0; i < levelBtns.length; i++) {
            if (levelBtns[i].contains(p)) return i;
        }
        return -1;
    }

    /** The title, one numbered button per level, best times, pearls, the audio row and any load error. */
    void paintLevelSelect(Graphics2D g2, int viewW, int viewH, String loadError) {
        pixelText(g2, "FLUID SWAP", viewW / 2, viewH / 3, 18, Math.max(3, viewW / 240), INK, GOLD, true);

        int bw = 160, bh = 160, gap = 40;
        int total = Level.COUNT * bw + (Level.COUNT - 1) * gap;
        if (total > viewW - 80 && Level.COUNT > 0) {
            // Many levels: shrink the buttons (on the art grid) to fit the window.
            gap = 20;
            bw = Math.max(64, ((viewW - 80 - (Level.COUNT - 1) * gap) / Level.COUNT) / PX * PX);
            total = Level.COUNT * bw + (Level.COUNT - 1) * gap;
        }
        int x0 = (viewW - total) / 2 / PX * PX;
        int y = (viewH / 2 - bh / 2 + 16) / PX * PX;
        for (int i = 0; i < Level.COUNT; i++) {
            levelBtns[i].setBounds(x0 + i * (bw + gap), y, bw, bh);
            pixelButton(g2, String.valueOf(i + 1), levelBtns[i], i == levelHover, 16, 4);
            drawPearlMark(g2, levelBtns[i].x + bw - 28, levelBtns[i].y + 28, settings.pearlFound(i));
            double best = settings.bestTime(i);
            drawMedal(g2, levelBtns[i].x + 28, levelBtns[i].y + 28, Settings.medal(best, Level.par(i)));
            pixelText(g2, best < 0 ? "no time yet" : "BEST " + Settings.formatTime(best),
                    levelBtns[i].x + bw / 2, y + bh + 28, 8, 2,
                    best < 0 ? new Color(150, 146, 170) : GOLD_DARK, null, true);
        }
        int found = settings.pearlsFound(Level.COUNT);
        int golds = 0;
        for (int i = 0; i < Level.COUNT; i++) {
            if (Settings.medal(settings.bestTime(i), Level.par(i)) == Settings.Medal.GOLD) golds++;
        }
        pixelText(g2, "Press 1-" + Level.COUNT + ", ←/→ + Enter or click a level      PEARLS " + found + "/" + Level.COUNT
                        + "      GOLD " + golds + "/" + Level.COUNT,
                viewW / 2, y + bh + 60, 8, 2, HUD_INK, null, true);
        audioRow.paint(g2, viewW, y + bh + 84, HUD_INK);
        options.paint(g2, viewW, y + bh + 168);
        controlsBtn.setBounds((viewW - 24 - 216) / PX * PX, 24, 216, 44);
        pixelButton(g2, "Controls (C)", controlsBtn, controlsHover, 10, 2);
        String error = Level.COUNT == 0 ? "NO LEVEL FILES FOUND IN " + Level.dir() : loadError;
        if (error != null) {
            pixelText(g2, error, viewW / 2, y - 24, 8, 2, new Color(196, 52, 52), null, true);
        }
    }

    /** The pearl marker in a level button's corner: a pearl if found, an empty ring if not. */
    private static void drawPearlMark(Graphics2D g2, int cx, int cy, boolean found) {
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

    /**
     * A level's medal in its button's corner: a ribbon-hung disc in bronze,
     * silver or gold; nothing before the first finish.
     */
    static void drawMedal(Graphics2D g2, int cx, int cy, Settings.Medal medal) {
        if (medal == Settings.Medal.NONE) return;
        Color face = switch (medal) {
            case GOLD -> GOLD;
            case SILVER -> new Color(214, 216, 230);
            default -> new Color(204, 140, 92);
        };
        Color rim = switch (medal) {
            case GOLD -> GOLD_DARK;
            case SILVER -> new Color(150, 150, 172);
            default -> new Color(140, 88, 56);
        };
        Graphics2D d = (Graphics2D) g2.create();
        d.translate(cx, cy);
        d.scale(PX, PX);
        d.setColor(OUTLINE);                 // ribbon
        d.fillRect(-3, -6, 2, 4);
        d.fillRect(1, -6, 2, 4);
        d.setColor(new Color(120, 132, 196));
        d.fillRect(-2, -6, 1, 3);
        d.fillRect(2, -6, 1, 3);
        d.setColor(OUTLINE);
        blob(d, 0, 1, 4, 4);
        d.setColor(rim);
        blob(d, 0, 1, 3, 3);
        d.setColor(face);
        blob(d, 0, 1, 2.2, 2.2);
        d.setColor(MARBLE_HI);
        d.fillRect(-1, 0, 1, 1);
        d.dispose();
    }

    // -------------------------------------------------------------- pause menu

    /** The pause menu opened: highlight Resume. */
    void openPause() {
        pauseSel = PAUSE_RESUME;
        audioRow.clearHover();
        options.clearHover();
    }

    /**
     * A key while paused: Esc/P resume, R restart, ↑/↓ move the highlight,
     * Enter/Space choose it. Returns the item chosen, or -1.
     */
    int pauseKey(int c) {
        int n = PAUSE_ITEMS.length;
        switch (c) {
            case KeyEvent.VK_ESCAPE, KeyEvent.VK_P -> {
                return PAUSE_RESUME;
            }
            case KeyEvent.VK_R -> {
                return PAUSE_RESTART;
            }
            case KeyEvent.VK_UP, KeyEvent.VK_W -> {
                pauseSel = (pauseSel + n - 1) % n;
                audio.play(Sfx.UI_HOVER);
            }
            case KeyEvent.VK_DOWN, KeyEvent.VK_S -> {
                pauseSel = (pauseSel + 1) % n;
                audio.play(Sfx.UI_HOVER);
            }
            case KeyEvent.VK_ENTER, KeyEvent.VK_SPACE -> {
                return pauseSel;
            }
            default -> { }
        }
        return -1;
    }

    /** The pointer moved over the pause menu. True when it is over something clickable. */
    boolean hoverPause(Point p) {
        int h = pauseAt(p);
        if (h >= 0 && h != pauseSel) {
            audio.play(Sfx.UI_HOVER);
            pauseSel = h;
        }
        boolean overSetting = audioRow.hover(p);
        boolean overOption = options.hover(p);
        return h >= 0 || overSetting || overOption;
    }

    /** A click on the pause menu: the item chosen, or -1 (audio controls act themselves). */
    int clickPause(Point p) {
        int n = pauseAt(p);
        if (n >= 0) return n;
        if (!audioRow.click(p)) optionChanged = options.click(p);
        return -1;
    }

    private int pauseAt(Point p) {
        for (int i = 0; i < pauseBtns.length; i++) {
            if (pauseBtns[i].contains(p)) return i;
        }
        return -1;
    }

    /** The pause menu over the frozen scene: dim it, then the title, buttons and audio row. */
    void paintPause(Graphics2D g2, int viewW, int viewH, World world, int levelIndex) {
        g2.setColor(withAlpha(VOID, 170));
        g2.fillRect(0, 0, viewW, viewH);
        int scale = Math.max(4, viewW / 200);
        int ty = viewH / 4;
        pixelText(g2, "PAUSED", viewW / 2, ty, 18, scale, MARBLE_HI, VOID_EDGE, true);
        String par = world.par() > 0 ? "    Par " + Settings.formatTime(world.par()) : "";
        pixelText(g2, "Level " + (levelIndex + 1) + ": " + Level.name(levelIndex)
                + "    Time " + Settings.formatTime(world.levelTime())
                + "    Best " + Settings.formatTime(settings.bestTime(levelIndex)) + par
                + "    Deaths " + world.deaths(), viewW / 2, ty + 36,
                10, 2, MARBLE_SHADE, null, true);

        int bw = 320, bh = 48, gap = 12;
        int bx = (viewW / 2 - bw / 2) / PX * PX;
        int y = (ty + 60) / PX * PX;
        for (int i = 0; i < PAUSE_ITEMS.length; i++) {
            pauseBtns[i].setBounds(bx, y + i * (bh + gap), bw, bh);
            pixelButton(g2, PAUSE_ITEMS[i], pauseBtns[i], i == pauseSel, 12, 2);
        }
        int below = y + PAUSE_ITEMS.length * (bh + gap);
        pixelText(g2, "Esc resume    ↑/↓ + Enter choose    R restart", viewW / 2, below + 20,
                8, 2, MARBLE_SHADE, null, true);
        audioRow.paint(g2, viewW, below + 40, MARBLE_SHADE);
        options.paint(g2, viewW, below + 124);
    }
}
