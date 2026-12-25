package fluidswap;

import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.util.List;

/**
 * One tab of the {@link SettingsScreen}. A page keeps its own selection; the
 * screen tells it when the selection comes in from above or below, and
 * takes over when it leaves.
 */
interface SettingsPage {

    String title();

    /** Select the first row, or the {@code last} one (when arriving from below). */
    void select(boolean last);

    /** Move the selection. False if that would leave the page at its top or bottom. */
    boolean move(int dRow, int dCol);

    /** Enter on the selection. */
    void activate();

    /** Backspace or Delete on the selection. */
    default void clear() { }

    /** True while every key press belongs to the page (a new key is being bound). */
    default boolean capturing() {
        return false;
    }

    /** A key press while {@link #capturing}. */
    default void capture(int code) { }

    /** True while waiting for a gamepad button rather than a key. */
    default boolean capturingButton() {
        return false;
    }

    /** A gamepad button (a {@link PadState} bit) pressed while {@link #capturingButton}. */
    default void captureButton(int button) { }

    /** Select what's under {@code p}. True if something is. */
    boolean hover(Point p);

    /** The mouse was pressed on what's under {@code p}. True if something is. */
    boolean press(Point p);

    /** The mouse moved with its button held since the last {@link #press}. */
    default void drag(Point p) { }

    /** Draw the page in {@code area}, laying out what the mouse can hit; {@code focused} shows the selection. */
    void paint(Graphics2D g, Rectangle area, boolean focused, boolean pad);

    /** What the keys do here, for the hint line. */
    List<Ui.Hint> hints();
}
