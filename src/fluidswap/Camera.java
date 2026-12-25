package fluidswap;

import java.util.Random;

/**
 * The view's camera: its top-left corner in world px, eased toward keeping
 * the player centred and clamped to the world, plus screen shake.
 *
 * <p>Shake offsets are rolled once per tick and added when the view snaps
 * the camera to the art grid ({@link #gridX()}, {@link #gridY()}), so the
 * pixel art stays crisp while it jolts.
 */
final class Camera {

    private final Random rng;

    private double x, y;          // top-left, world px
    private boolean placed;       // false until the first follow (which snaps)
    private int lastViewW, lastViewH; // the view's size when last followed (world px)

    private double shakeTime, shakeDur;  // seconds left / total of the current shake
    private double shakeMag;             // peak offset in world px
    private double shakeX, shakeY;       // this tick's offset

    /** @param rng where shake offsets come from (shared with the effects) */
    Camera(Random rng) {
        this.rng = rng;
    }

    /** Forget the position (the next follow snaps) and stop any shake. */
    void reset() {
        placed = false;
        shakeTime = shakeX = shakeY = 0;
    }

    /**
     * Ease toward keeping the player centred in a view of this many world px,
     * clamped to the world. When the view's size changes it goes straight there,
     * so a window made larger never shows past the level's edge.
     */
    void follow(World world, int viewW, int viewH, double dt) {
        Player p = world.player;
        double targetX = clamp(p.x() - viewW / 2.0, (int) world.width(), viewW);
        double targetY = clamp(p.y() - viewH / 2.0, (int) world.height(), viewH);

        boolean resized = viewW != lastViewW || viewH != lastViewH;
        lastViewW = viewW;
        lastViewH = viewH;
        if (!placed || resized) {    // snap on the first frame, then ease
            x = targetX;
            y = targetY;
            placed = true;
            return;
        }
        double k = Math.min(1.0, 10.0 * dt); // follow stiffness
        x += (targetX - x) * k;
        y += (targetY - y) * k;
    }

    /** Look straight at the part of the level with its top-left corner here (the level editor's view). */
    void lookAt(double left, double top) {
        x = left;
        y = top;
        placed = true;
    }

    /** Clamp a camera edge so the view stays inside the world (centering if smaller). */
    private static double clamp(double v, int worldSize, int viewSize) {
        if (worldSize <= viewSize) {
            return (worldSize - viewSize) / 2.0; // world narrower than view: center it
        }
        return Math.max(0, Math.min(worldSize - viewSize, v));
    }

    /** Start a shake of {@code mag} world px easing out over {@code dur} s (the stronger shake wins). */
    void shake(double mag, double dur) {
        double now = shakeTime > 0 ? shakeMag * (shakeTime / shakeDur) * (shakeTime / shakeDur) : 0;
        if (mag >= now) {
            shakeMag = mag;
            shakeTime = shakeDur = dur;
        }
    }

    /** Roll this tick's shake offset; it fades out quadratically. */
    void updateShake(double dt) {
        if (shakeTime <= 0) {
            shakeX = shakeY = 0;
            return;
        }
        double k = shakeTime / shakeDur;
        double amp = shakeMag * k * k;
        shakeX = (rng.nextDouble() * 2 - 1) * amp;
        shakeY = (rng.nextDouble() * 2 - 1) * amp;
        shakeTime = Math.max(0, shakeTime - dt);
    }

    /** The camera's left edge on the art grid, shake included. */
    int gridX() {
        return (int) Math.round((x + shakeX) / PixelArt.PX);
    }

    /** The camera's top edge on the art grid, shake included. */
    int gridY() {
        return (int) Math.round((y + shakeY) / PixelArt.PX);
    }
}
