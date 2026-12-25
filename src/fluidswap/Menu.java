package fluidswap;

import static fluidswap.PixelArt.GOLD;
import static fluidswap.PixelArt.GOLD_DARK;
import static fluidswap.PixelArt.HUD_INK;
import static fluidswap.PixelArt.INK;
import static fluidswap.PixelArt.MARBLE_HI;
import static fluidswap.PixelArt.PX;
import static fluidswap.PixelArt.VOID;
import static fluidswap.PixelArt.VOID_EDGE;
import static fluidswap.PixelArt.withAlpha;

import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.event.KeyEvent;
import java.util.List;

/**
 * The two menus: the level select (a card per level, the chosen level's
 * details below them, and a gear for the settings) and the pause menu (Resume / Restart
 * level / Settings / Level select). Everything can be chosen with the arrow
 * keys and Enter, the gamepad, or the mouse; both lead to the
 * {@link SettingsScreen}, where all the options are.
 *
 * <p>The menus lay out their hit areas as they draw, and report what was
 * chosen; the panel decides what happens.
 */
final class Menu {

    static final String[] PAUSE_ITEMS = {"Resume", "Restart level", "Settings", "Level select"};
    static final int PAUSE_RESUME = 0, PAUSE_RESTART = 1, PAUSE_SETTINGS = 2, PAUSE_LEVELS = 3;
    /** What the level select returns for the settings gear. */
    static final int OPEN_SETTINGS = -2;

    private static final int CARD_GAP = 20, DETAILS_W = 720, DETAILS_H = 116;

    private final AudioManager audio;
    private final Settings settings;

    private final Rectangle[] cards = new Rectangle[Level.COUNT];
    private int level;            // the selected level (keyboard and mouse share it)
    private boolean onSettings;   // the selection is on the settings gear, top right
    private int columns = Math.max(1, Level.COUNT); // cards per row, as last drawn
    private String error;         // why a level failed to load, until another is selected, or null
    private final Rectangle settingsBtn = new Rectangle();

    private final Rectangle[] pauseBtns = new Rectangle[PAUSE_ITEMS.length];
    private int pauseSel; // highlighted item (keyboard and mouse share it)

    Menu(AudioManager audio, Settings settings) {
        this.audio = audio;
        this.settings = settings;
        for (int i = 0; i < cards.length; i++) cards[i] = new Rectangle();
        for (int i = 0; i < pauseBtns.length; i++) pauseBtns[i] = new Rectangle();
        level = firstUnfinished();
    }

    // ------------------------------------------------------------ level select

    /** The first level not finished yet, or level 1 if they're all done. */
    private int firstUnfinished() {
        for (int i = 0; i < Level.COUNT; i++) {
            if (!settings.finished(i)) return i;
        }
        return 0;
    }

    /** Arriving at the level select: start on level {@code index}. */
    void openLevelSelect(int index) {
        level = index;
        onSettings = false;
        error = null;
    }

    /** Level {@code index} wouldn't load: select it and say why, until another is selected. */
    void showError(int index, String why) {
        openLevelSelect(index);
        error = why;
    }

    /** Digit key (1-9, top row or keypad) to a 0-based level index, or -1. */
    static int levelKey(int code) {
        if (code >= KeyEvent.VK_1 && code <= KeyEvent.VK_9) return code - KeyEvent.VK_1;
        if (code >= KeyEvent.VK_NUMPAD1 && code <= KeyEvent.VK_NUMPAD9) return code - KeyEvent.VK_NUMPAD1;
        return -1;
    }

    /**
     * A key on the level select: the arrows move the selection (up past the
     * first row reaches the settings gear), Enter/Space choose it, and a number chooses
     * its level. Returns the level chosen (0-based), {@link #OPEN_SETTINGS}, or -1.
     */
    int levelSelectKey(int c) {
        int n = Level.COUNT;
        if (n == 0) return c == KeyEvent.VK_ENTER || c == KeyEvent.VK_S ? OPEN_SETTINGS : -1;
        switch (c) {
            case KeyEvent.VK_LEFT -> selectLevel((level + n - 1) % n);
            case KeyEvent.VK_RIGHT -> selectLevel((level + 1) % n);
            case KeyEvent.VK_UP -> {
                if (level >= columns) {
                    if (!onSettings) selectLevel(level - columns);
                } else if (!onSettings) {
                    onSettings = true;
                    audio.play(Sfx.UI_HOVER);
                }
            }
            case KeyEvent.VK_DOWN -> {
                boolean lastRow = level / columns == (n - 1) / columns;
                if (onSettings) selectLevel(level);
                else if (!lastRow) selectLevel(Math.min(n - 1, level + columns));
            }
            case KeyEvent.VK_ENTER, KeyEvent.VK_SPACE -> {
                return onSettings ? OPEN_SETTINGS : level;
            }
            case KeyEvent.VK_S -> {
                return OPEN_SETTINGS;
            }
            default -> {
                int d = levelKey(c);
                return d < n ? d : -1;
            }
        }
        return -1;
    }

    private void selectLevel(int index) {
        if (index == level && !onSettings) return;
        if (index != level) error = null;
        level = index;
        onSettings = false;
        audio.play(Sfx.UI_HOVER);
    }

    /** The selected level, or -1 while Settings is selected. */
    int levelHighlighted() {
        return onSettings ? -1 : level;
    }

    /** The pointer moved over the level select. True when it is over something clickable. */
    boolean hoverLevelSelect(Point p) {
        int h = cardAt(p);
        if (h >= 0) {
            selectLevel(h);
            return true;
        }
        if (!settingsBtn.contains(p)) return false;
        if (!onSettings) audio.play(Sfx.UI_HOVER);
        onSettings = true;
        return true;
    }

    /** A click on the level select: the level chosen (0-based), {@link #OPEN_SETTINGS}, or -1. */
    int clickLevelSelect(Point p) {
        int n = cardAt(p);
        if (n >= 0) return n;
        return settingsBtn.contains(p) ? OPEN_SETTINGS : -1;
    }

    private int cardAt(Point p) {
        for (int i = 0; i < cards.length; i++) {
            if (cards[i].contains(p)) return i;
        }
        return -1;
    }

    /** The title, the level cards, the selected level's details, and the settings gear in the corner. */
    void paintLevelSelect(Graphics2D g, int viewW, int viewH) {
        int n = Level.COUNT, cx = viewW / 2;
        // As many cards to a row as fit at their smallest, then as wide as that leaves room for.
        int room = viewW - 80;
        columns = Math.max(1, Math.min(n, (room + CARD_GAP) / (112 + CARD_GAP)));
        int cardW = Math.min(152, (room - (columns - 1) * CARD_GAP) / columns) / PX * PX;
        int rows = (n + columns - 1) / columns;
        int cardH = rows > 1 ? 112 : 160;
        int cardsH = rows * cardH + Math.max(0, rows - 1) * CARD_GAP;

        int total = 72 + 60 + 28 + cardsH + 20 + DETAILS_H;
        int y = Math.max(8, (viewH - total) / 2);
        Ui.title(g, "FLUID SWAP", cx, y + 36, 5, INK, GOLD);
        y += 72;
        paintProgress(g, cx, y + 42);
        y += 60 + 28;

        int x0 = (viewW - (columns * cardW + (columns - 1) * CARD_GAP)) / 2 / PX * PX;
        for (int i = 0; i < n; i++) {
            cards[i].setBounds(x0 + i % columns * (cardW + CARD_GAP), y + i / columns * (cardH + CARD_GAP),
                    cardW, cardH);
            paintCard(g, i, cards[i]);
        }
        y += cardsH + 20;

        paintDetails(g, new Rectangle((viewW - DETAILS_W) / 2 / PX * PX, y, DETAILS_W, DETAILS_H));
        if (n > 0 && error == null && settings.finishedOnlyOnAnotherLayout(level)) {
            Ui.textCentered(g, "This level has changed since you finished it", cx, y + DETAILS_H + 14, Ui.SMALL, HUD_INK);
        }

        settingsBtn.setBounds(viewW - 24 - Ui.GEAR_SIZE, 24, Ui.GEAR_SIZE, Ui.GEAR_SIZE);
        Ui.gear(g, settingsBtn, onSettings);
    }

    /** How many golds and pearls there are so far, under the title. */
    private void paintProgress(Graphics2D g, int cx, int cy) {
        int golds = 0;
        for (int i = 0; i < Level.COUNT; i++) {
            if (medal(i) == Settings.Medal.GOLD) golds++;
        }
        String gold = golds + "/" + Level.COUNT + " gold";
        String pearls = settings.pearlsFound(Level.COUNT) + "/" + Level.COUNT + " pearls";
        int gw = Ui.textWidth(gold, Ui.BODY), pw = Ui.textWidth(pearls, Ui.BODY);
        int x = cx - (28 + gw + 36 + 28 + pw) / 2;
        Ui.medal(g, x + 10, cy, Settings.Medal.GOLD);
        Ui.text(g, gold, x + 32, cy, Ui.BODY, HUD_INK);
        x += 28 + gw + 36;
        Ui.pearl(g, x + 10, cy, true);
        Ui.text(g, pearls, x + 34, cy, Ui.BODY, HUD_INK);
    }

    private Settings.Medal medal(int i) {
        return Settings.medal(settings.bestTime(i), Level.par(i));
    }

    /** A level's card: its number, its medal and pearl in the corners, and its best time. */
    private void paintCard(Graphics2D g, int i, Rectangle r) {
        boolean selected = i == level && !onSettings;
        double best = settings.bestTime(i);
        Ui.button(g, "", r, selected);
        Ui.title(g, String.valueOf(i + 1), r.x + r.width / 2, r.y + r.height / 2 - 4, 3, INK, null);
        Ui.medal(g, r.x + 26, r.y + 28, medal(i));
        Ui.pearl(g, r.x + r.width - 26, r.y + 28, settings.pearlFound(i));
        if (settings.finished(i)) { // with no time, if only ever slowed down
            Ui.textCentered(g, best >= 0 ? Settings.formatTime(best) : "Finished", r.x + r.width / 2, r.y + r.height - 26, Ui.SMALL,
                    selected ? INK : HUD_INK);
        }
    }

    /** The selected level's name, best time, par, medal and pearl; or why it (or every level) won't load. */
    private void paintDetails(Graphics2D g, Rectangle r) {
        Ui.panel(g, r);
        String problem = Level.COUNT == 0 ? "No level files found in " + Level.dir() : error;
        if (problem != null) {
            List<String> lines = Ui.wrap(problem, Ui.SMALL, r.width - 48);
            int shown = Math.min(4, lines.size());
            for (int i = 0; i < shown; i++) {
                Ui.textCentered(g, lines.get(i), r.x + r.width / 2,
                        r.y + r.height / 2 + (2 * i - shown + 1) * 11, Ui.SMALL, Ui.ERROR);
            }
            return;
        }
        double par = Level.par(level);
        Ui.textCentered(g, Level.name(level), r.x + r.width / 2, r.y + 30, Ui.HEAD, INK);
        Ui.rule(g, r.x + 24, r.y + 50, r.width - 48);
        String[] labels = {"Best", "Par", "Medal", "Pearl"};
        String[] values = {Settings.formatTime(settings.bestTime(level)), par > 0 ? Settings.formatTime(par) : "None",
            Ui.medalName(medal(level)), settings.pearlFound(level) ? "Found" : "Hidden"};
        int colW = (r.width - 48) / labels.length;
        for (int i = 0; i < labels.length; i++) {
            int cx = r.x + 24 + colW * i + colW / 2;
            Ui.textCentered(g, labels[i], cx, r.y + 68, Ui.SMALL, GOLD_DARK);
            Ui.textCentered(g, values[i], cx, r.y + 92, Ui.BODY, INK);
        }
    }

    // -------------------------------------------------------------- pause menu

    /** The pause menu opened: highlight Resume. */
    void openPause() {
        pauseSel = PAUSE_RESUME;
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
        int h = clickPause(p);
        if (h >= 0 && h != pauseSel) {
            audio.play(Sfx.UI_HOVER);
            pauseSel = h;
        }
        return h >= 0;
    }

    /** A click on the pause menu: the item chosen, or -1. */
    int clickPause(Point p) {
        for (int i = 0; i < pauseBtns.length; i++) {
            if (pauseBtns[i].contains(p)) return i;
        }
        return -1;
    }

    /** The pause menu over the frozen scene: dim it, then a panel with the run so far and the buttons. */
    void paintPause(Graphics2D g, int viewW, int viewH, World world, int levelIndex) {
        g.setColor(withAlpha(VOID, 170));
        g.fillRect(0, 0, viewW, viewH);
        int cx = viewW / 2, w = 520, h = 396;
        int y = (viewH - (72 + 28 + h)) / 2;
        Ui.title(g, "PAUSED", cx, y + 36, 5, MARBLE_HI, VOID_EDGE);

        Rectangle panel = new Rectangle((cx - w / 2) / PX * PX, y + 100, w, h);
        Ui.panel(g, panel);
        Ui.textCentered(g, "Level " + (levelIndex + 1) + ": " + Level.name(levelIndex), cx, panel.y + 32,
                Ui.BODY, INK);
        String[] labels = {"Time", "Best", "Par", "Deaths"};
        String[] values = {Settings.formatTime(world.levelTime()),
            Settings.formatTime(settings.bestTime(levelIndex)),
            world.par() > 0 ? Settings.formatTime(world.par()) : "None", String.valueOf(world.deaths())};
        int colW = (w - 40) / labels.length;
        for (int i = 0; i < labels.length; i++) {
            int x = panel.x + 20 + colW * i + colW / 2;
            Ui.textCentered(g, labels[i], x, panel.y + 66, Ui.SMALL, GOLD_DARK);
            Ui.textCentered(g, values[i], x, panel.y + 90, Ui.BODY, INK);
        }
        Ui.rule(g, panel.x + 24, panel.y + 114, w - 48);

        int by = panel.y + 134, bw = 360, bh = 48;
        for (int i = 0; i < PAUSE_ITEMS.length; i++) {
            pauseBtns[i].setBounds((cx - bw / 2) / PX * PX, by + i * (bh + 12), bw, bh);
            Ui.button(g, PAUSE_ITEMS[i], pauseBtns[i], i == pauseSel, Ui.HEAD);
        }
    }
}
