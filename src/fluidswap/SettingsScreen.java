package fluidswap;

import static fluidswap.PixelArt.GOLD;
import static fluidswap.PixelArt.HUD_INK;
import static fluidswap.PixelArt.INK;
import static fluidswap.PixelArt.MARBLE_HI;
import static fluidswap.PixelArt.MARBLE_SHADE;
import static fluidswap.PixelArt.VOID;
import static fluidswap.PixelArt.VOID_EDGE;
import static fluidswap.PixelArt.withAlpha;

import fluidswap.AudioControls.Volume;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * The one place every setting lives, opened from the level select or the
 * pause menu: a tab each for the sound, the game and the controls. All of it
 * works from the keyboard, the gamepad and the mouse, and every change is
 * saved straight away.
 *
 * <p>The selection moves between three zones, top to bottom: the tab bar, the
 * open {@link SettingsPage}, and the Back button.
 */
final class SettingsScreen {

    static final int SOUND = 0, GAME = 1, CONTROLS = 2;

    private enum Zone { TABS, PAGE, BACK }

    private static final int W = 880, PANEL_H = 456, TAB_W = 200, TAB_H = 44;

    private final AudioManager audio;
    private final SettingsPage[] pages;
    private final Rectangle[] tabs;
    private final Rectangle back = new Rectangle();
    private int open;
    private Zone zone = Zone.PAGE;

    /** {@code fullscreen} and {@code setFullscreen} read and change the window's mode. */
    SettingsScreen(Keymap keymap, Padmap padmap, Settings settings, AudioManager audio, AudioControls sound,
                   BooleanSupplier fullscreen, Consumer<Boolean> setFullscreen) {
        this.audio = audio;
        pages = new SettingsPage[] {
            new OptionsPage("Sound", audio, List.of(
                    new OptionsPage.Switch("Sound", "Everything on or off", "M", sound::soundOn, sound::setSoundOn),
                    volume(sound, Volume.MASTER, "Master", "Overall volume", "- +"),
                    volume(sound, Volume.EFFECTS, "Effects", "Jumps, splashes, menus", "[ ]"),
                    volume(sound, Volume.MUSIC, "Music", "Background music", ""))),
            new OptionsPage("Game", audio, List.of(
                    new OptionsPage.Switch("Fullscreen", "Fill the whole screen", "F11", fullscreen, setFullscreen),
                    new OptionsPage.Bar("Game speed", "Slowed runs set no best time", "",
                            () -> true, Settings.MIN_SPEED / 10, () -> settings.gameSpeed() / 10, s -> {
                                if (s * 10 != settings.gameSpeed()) audio.play(Sfx.UI_ADJUST);
                                settings.setGameSpeed(s * 10);
                            }),
                    new OptionsPage.Switch("Screen shake", "Shake the view on big hits", "",
                            settings::screenShake, settings::setScreenShake),
                    new OptionsPage.Switch("Best-run ghost", "Race your fastest run of each level", "",
                            settings::ghostShown, settings::setGhostShown),
                    new OptionsPage.Switch("Tips", "Show how to do things where a level first needs them", "",
                            settings::tipsShown, settings::setTipsShown))),
            new ControlsPage(keymap, padmap, settings, audio)
        };
        tabs = new Rectangle[pages.length];
        for (int i = 0; i < tabs.length; i++) tabs[i] = new Rectangle();
    }

    private static OptionsPage.Bar volume(AudioControls sound, Volume v, String label, String note, String keys) {
        return new OptionsPage.Bar(label, note, keys, sound::soundOn, 0, () -> sound.step(v), s -> sound.setStep(v, s));
    }

    /** Opened: on the tab it was last on. */
    void open() {
        open(open);
    }

    /** Opened on one tab ({@link #SOUND}, {@link #GAME} or {@link #CONTROLS}), its first row selected. */
    void open(int tab) {
        open = tab;
        zone = Zone.PAGE;
        page().select(false);
    }

    private SettingsPage page() {
        return pages[open];
    }

    /** The open tab. */
    int tab() {
        return open;
    }

    /** True while waiting for a key or button to bind (every key goes to the screen then). */
    boolean capturing() {
        return page().capturing();
    }

    /** True while waiting for a gamepad button to bind: give it to {@link #button}. */
    boolean capturingButton() {
        return page().capturingButton();
    }

    /** A gamepad button (a {@link PadState} bit) went down while {@link #capturingButton}. */
    void button(int button) {
        page().captureButton(button);
    }

    /** A key went down. Returns true when the screen should close. */
    boolean key(int code) {
        if (capturing()) {
            page().capture(code);
            return false;
        }
        switch (code) {
            case KeyEvent.VK_ESCAPE -> {
                audio.play(Sfx.UI_SELECT);
                return true;
            }
            case KeyEvent.VK_TAB, KeyEvent.VK_PAGE_DOWN -> switchTab(open + 1);
            case KeyEvent.VK_PAGE_UP -> switchTab(open - 1);
            case KeyEvent.VK_UP, KeyEvent.VK_W -> vertical(-1);
            case KeyEvent.VK_DOWN, KeyEvent.VK_S -> vertical(1);
            case KeyEvent.VK_LEFT, KeyEvent.VK_A -> horizontal(-1);
            case KeyEvent.VK_RIGHT, KeyEvent.VK_D -> horizontal(1);
            case KeyEvent.VK_ENTER, KeyEvent.VK_SPACE -> {
                if (zone == Zone.BACK) {
                    audio.play(Sfx.UI_SELECT);
                    return true;
                }
                if (zone == Zone.PAGE) page().activate(); else vertical(1);
            }
            case KeyEvent.VK_BACK_SPACE, KeyEvent.VK_DELETE -> {
                if (zone == Zone.PAGE) page().clear();
            }
            default -> { }
        }
        return false;
    }

    /** Open a tab (wrapping round), keeping the selection on the tab bar if it's there. */
    private void switchTab(int tab) {
        open = Math.floorMod(tab, pages.length);
        page().select(false);
        if (zone == Zone.BACK) zone = Zone.PAGE;
        audio.play(Sfx.UI_HOVER);
    }

    private void vertical(int d) {
        if (zone == Zone.PAGE && page().move(d, 0)) return;
        Zone[] z = Zone.values();
        zone = z[Math.floorMod(zone.ordinal() + d, z.length)];
        if (zone == Zone.PAGE) page().select(d < 0);
        audio.play(Sfx.UI_HOVER);
    }

    private void horizontal(int d) {
        if (zone == Zone.TABS) switchTab(open + d);
        else if (zone == Zone.PAGE) page().move(0, d);
    }

    /** The pointer moved: select what it's over. True when that's clickable. */
    boolean hover(Point p) {
        if (capturing()) return false;
        if (tabAt(p) >= 0) return true;
        if (back.contains(p)) {
            if (zone != Zone.BACK) audio.play(Sfx.UI_HOVER);
            zone = Zone.BACK;
            return true;
        }
        if (!page().hover(p)) return false;
        zone = Zone.PAGE;
        return true;
    }

    /** The mouse was pressed. True when the screen should close. */
    boolean press(Point p) {
        if (page().press(p)) {
            zone = Zone.PAGE;
            return false;
        }
        int tab = tabAt(p);
        if (tab >= 0) {
            zone = Zone.PAGE;
            switchTab(tab);
        } else if (back.contains(p)) {
            audio.play(Sfx.UI_SELECT);
            return true;
        }
        return false;
    }

    /** The mouse moved with its button held. */
    void drag(Point p) {
        page().drag(p);
    }

    private int tabAt(Point p) {
        for (int i = 0; i < tabs.length; i++) {
            if (tabs[i].contains(p)) return i;
        }
        return -1;
    }

    /**
     * Draw the screen. {@code overGame} dims the frozen level behind it (from
     * the pause menu); {@code pad} names the gamepad's buttons in the hints.
     */
    void paint(Graphics2D g, int viewW, int viewH, boolean overGame, boolean pad) {
        if (overGame) {
            g.setColor(withAlpha(VOID, 190));
            g.fillRect(0, 0, viewW, viewH);
        }
        int x = (viewW - W) / 2, y = (viewH - 648) / 2, cx = viewW / 2;
        Ui.title(g, "SETTINGS", cx, y + 28, 4, overGame ? MARBLE_HI : INK, overGame ? VOID_EDGE : GOLD);

        int panelY = y + 80 + TAB_H;
        Rectangle panel = new Rectangle(x, panelY, W, PANEL_H);
        Ui.panel(g, panel);
        for (int i = 0; i < pages.length; i++) {
            tabs[i].setBounds(x + 24 + i * (TAB_W + 8), panelY - TAB_H, TAB_W, TAB_H);
            Ui.tab(g, pages[i].title(), tabs[i], i == open, i == open && zone == Zone.TABS);
        }
        page().paint(g, new Rectangle(x + 28, panelY + 28, W - 56, PANEL_H - 56), zone == Zone.PAGE, pad);

        int footY = panelY + PANEL_H + 40;
        back.setBounds(x + W - 156, footY - 22, 156, 44);
        Ui.button(g, "", back, zone == Zone.BACK);
        int kw = Ui.keycap(g, pad ? "B" : "Esc", back.x + 16, footY - 2);
        Ui.text(g, "Back", back.x + 16 + kw + 12, footY - 2, Ui.BODY, INK);
        List<Ui.Hint> hints = new ArrayList<>();
        if (zone == Zone.PAGE) hints.addAll(page().hints());
        if (!capturing()) hints.add(new Ui.Hint("Tab", "LB RB", "Next tab"));
        int w = Ui.hintsWidth(pad, hints) - 28;
        Ui.hints(g, x + w / 2, footY, pad, overGame ? MARBLE_SHADE : HUD_INK, hints);
    }
}
