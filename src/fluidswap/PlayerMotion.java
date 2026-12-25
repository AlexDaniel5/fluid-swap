package fluidswap;

import static fluidswap.World.AIR_ACCEL;
import static fluidswap.World.AIR_FRICTION;
import static fluidswap.World.AIR_SPEED;
import static fluidswap.World.AIR_TURN;
import static fluidswap.World.CLIMB_SPEED;
import static fluidswap.World.COYOTE_TIME;
import static fluidswap.World.DASH_SPEED;
import static fluidswap.World.GRAVITY;
import static fluidswap.World.JUMP_BUFFER;
import static fluidswap.World.JUMP_CUT_SPEED;
import static fluidswap.World.JUMP_SPEED;
import static fluidswap.World.LAND_ACCEL;
import static fluidswap.World.LAND_FRICTION;
import static fluidswap.World.LAND_SPEED;
import static fluidswap.World.LAND_TURN;
import static fluidswap.World.MAX_FALL_SPEED;
import static fluidswap.World.MAX_SUBSTEP_FRACTION;
import static fluidswap.World.PLATFORM_LANDING_TOLERANCE;
import static fluidswap.World.TURN_TIME;
import static fluidswap.World.WATERFALL_SLIP;
import static fluidswap.World.WATER_ACCEL;
import static fluidswap.World.WATER_DRAG;
import static fluidswap.World.WATER_FRICTION;
import static fluidswap.World.WATER_GRAVITY_SCALE;
import static fluidswap.World.WATER_SPEED;
import static fluidswap.World.WATER_SWIM_ACCEL;
import static fluidswap.World.WATER_SWIM_DOWN_SPEED;
import static fluidswap.World.WATER_SWIM_UP_SPEED;
import static fluidswap.World.WATER_TURN;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * How the player moves through each medium, for {@link World#step}: the
 * horizontal steering, the vertical rules for land and air (jumps, coyote
 * time, the jump buffer and cut-short jumps), water (swimming) and waterfalls
 * (climbing), and the substepped move that collides with blocks, shut gates
 * and one-way platforms.
 *
 * <p>The tuning constants stay on {@link World}, where the rest of the game
 * and the tests read them.
 */
final class PlayerMotion {

    private final Player player;
    private final List<Block> blocks;
    private final List<Gate> gates;
    private final List<Platform> platforms;

    private double coyoteTimer;  // > 0: recently grounded, a jump still works
    private double jumpBuffer;   // > 0: a recent jump press is waiting to fire
    private boolean jumpRising;  // rising from a ground jump that can still be cut short
    // Whether the last move landed on a one-way platform (a slam can't smash through one).
    private boolean onPlatform;

    /** Moves {@code player} among the world's own (live) lists of blocks, gates and platforms. */
    PlayerMotion(Player player, List<Block> blocks, List<Gate> gates, List<Platform> platforms) {
        this.player = player;
        this.blocks = blocks;
        this.gates = gates;
        this.platforms = platforms;
    }

    // ------------------------------------------------------------ jump state

    /**
     * Remember a jump press for {@link World#JUMP_BUFFER}, so one made just
     * before landing (or between two steps) still fires.
     */
    void bufferJump(boolean pressed, double dt) {
        jumpBuffer = pressed ? JUMP_BUFFER : Math.max(0, jumpBuffer - dt);
    }

    /** Drop any pending jump, coyote time and cut-short rise (a death, a slam, a pop...). */
    void forgetJump() {
        jumpBuffer = coyoteTimer = 0;
        jumpRising = false;
    }

    /** After the move: standing on something refills coyote time; in the air it runs out. */
    void updateCoyote(double dt) {
        coyoteTimer = player.onGround() ? COYOTE_TIME : Math.max(0, coyoteTimer - dt);
    }

    /** True if the last move landed on a one-way platform. */
    boolean onPlatform() {
        return onPlatform;
    }

    // ------------------------------------------------------------- horizontal

    /**
     * The active horizontal speed given the character's current medium. A
     * waterfall only governs vertical climbing, so it uses the water, land or
     * air value.
     */
    double moveSpeed() {
        if (player.inWater()) {
            return WATER_SPEED;
        }
        return player.onGround() ? LAND_SPEED : AIR_SPEED;
    }

    /** Ease the horizontal velocity toward {@code dir} at this medium's speed, plus a current. */
    void steer(double dir, double flowX, double dt) {
        player.setVx(steerHorizontal(player.vx(), dir * moveSpeed() + flowX, dt));
    }

    /**
     * Move {@code vx} toward {@code target} by at most rate*dt, where the rate
     * depends on whether we're accelerating, turning around, or coasting.
     */
    private double steerHorizontal(double vx, double target, double dt) {
        double accel, turn, friction;
        if (player.inWater()) {
            accel = WATER_ACCEL; turn = WATER_TURN; friction = WATER_FRICTION;
        } else if (player.onGround()) {
            accel = LAND_ACCEL; turn = LAND_TURN; friction = LAND_FRICTION;
        } else {
            accel = AIR_ACCEL; turn = AIR_TURN; friction = AIR_FRICTION;
        }

        double rate;
        if (target == 0 || Math.abs(vx) > Math.abs(target) && Math.signum(vx) == Math.signum(target)) {
            rate = friction;                 // coasting, or above this medium's top speed
        } else if (vx != 0 && Math.signum(vx) != Math.signum(target)) {
            // Braking against current motion (turning around): scale with the
            // reverse top speed so the maneuver takes ~TURN_TIME regardless of
            // how fast we're going. The medium's turn rate acts as a floor.
            rate = Math.max(turn, Math.abs(target) / TURN_TIME);
        } else {
            rate = accel;                    // speeding up in the held direction
        }

        return approach(vx, target, rate * dt);
    }

    /** Move {@code value} toward {@code target} by at most {@code maxDelta}. */
    static double approach(double value, double target, double maxDelta) {
        double diff = target - value;
        if (Math.abs(diff) <= maxDelta) {
            return target;
        }
        return value + Math.signum(diff) * maxDelta;
    }

    // --------------------------------------------------------------- vertical

    /**
     * Mid-dash: a straight horizontal line. Gravity, swimming and climbing
     * are all suspended, and jump input is ignored.
     */
    void dash() {
        player.setVx(player.facing() * DASH_SPEED);
        player.setVy(0);
        player.setOnGround(false);
        jumpRising = false;
    }

    /**
     * Cling to a waterfall: climb slowly up or down, or slip gently.
     * Gravity is ignored while clinging.
     */
    void climb(boolean up, boolean down) {
        if (up && !down) {
            player.setVy(-CLIMB_SPEED);
        } else if (down && !up) {
            player.setVy(CLIMB_SPEED);
        } else {
            player.setVy(WATERFALL_SLIP);
        }
        player.setOnGround(false);
        forgetJump();
    }

    /**
     * Swimming. Holding up/down eases the vertical velocity toward a target
     * ascent/dive speed at a fixed acceleration, so reversing (ascend -> dive)
     * is a gradual turn that takes longer the faster you were going. With no
     * input the body sinks gently under reduced, damped gravity. A vertical
     * current ({@code flowY}) offsets all of it (drag pulls toward the flow).
     */
    void swim(boolean up, boolean down, double flowY, double dt) {
        if (up && !down) {
            player.setVy(approach(player.vy(), -WATER_SWIM_UP_SPEED + flowY, WATER_SWIM_ACCEL * dt));
        } else if (down && !up) {
            player.setVy(approach(player.vy(), WATER_SWIM_DOWN_SPEED + flowY, WATER_SWIM_ACCEL * dt));
        } else {
            player.setVy(player.vy() + (GRAVITY * WATER_GRAVITY_SCALE * dt));
            player.setVy(player.vy() + ((flowY - player.vy()) * Math.min(1.0, WATER_DRAG * dt)));
        }
        forgetJump(); // the surface burst is how you leave water
    }

    /**
     * On land or in the air: a jump is a single impulse off the ground, or
     * off the ledge just walked off (coyote time); letting go of jump while
     * still rising cuts it short. Then gravity. True if a jump fired.
     */
    boolean landOrAir(boolean jumpReleased, double dt) {
        boolean jumped = false;
        if (jumpBuffer > 0 && (player.onGround() || coyoteTimer > 0)) {
            player.setVy(-JUMP_SPEED);
            player.setOnGround(false);
            jumpBuffer = coyoteTimer = 0;
            jumpRising = true;
            jumped = true;
        }
        if (jumpRising && (player.vy() >= 0 || jumpReleased)) {
            // Let go mid-rise: cap the climb (once), so a tap is a short hop.
            player.setVy(Math.max(player.vy(), -JUMP_CUT_SPEED));
            jumpRising = false;
        }
        player.setVy(player.vy() + (GRAVITY * dt));
        return jumped;
    }

    /** Cap the fall at terminal velocity. */
    void capFall() {
        player.setVy(Math.min(player.vy(), MAX_FALL_SPEED));
    }

    // ------------------------------------------------------------------ move

    /**
     * Move by the player's velocity for {@code dt}, in substeps small enough
     * that fast motion can't tunnel through thin terrain. Clears and then
     * sets {@code onGround} (and {@link #onPlatform}) from what is landed on.
     */
    void move(double dt) {
        player.setOnGround(false);
        onPlatform = false;
        double dx = player.vx() * dt, dy = player.vy() * dt;
        double maxStep = Math.max(1e-6, player.radius() * MAX_SUBSTEP_FRACTION);
        int substeps = Math.max(1, (int) Math.ceil(Math.max(Math.abs(dx), Math.abs(dy)) / maxStep));
        double subDt = dt / substeps;
        for (int i = 0; i < substeps; i++) {
            // Re-read velocity each substep: a wall or floor hit zeroes it, and
            // the remaining substeps must not keep driving into the surface.
            moveAndCollide(player.vx() * subDt, player.vy() * subDt);
        }
    }

    /**
     * Move the player by (dx, dy) and resolve it against one-way platforms
     * and solid blocks. Sets {@code onGround} if anything is landed on.
     *
     * <p>Where blocks meet, the player can touch two at once: the one it is
     * really on, and a sliver of its neighbour, whose nearest way out may be
     * through its end (which would stop a walk dead) or its hidden top (which
     * would "land" on the side of a wall). So platforms go first, then the
     * blocks from the largest contact to the smallest: being put back on the
     * surface it is really on takes the player clear of the sliver too.
     */
    private void moveAndCollide(double dx, double dy) {
        double prevBottom = player.bottom(); // feet before this substep (one-way platforms)
        player.moveBy(dx, dy);
        landOnPlatforms(prevBottom);

        for (Rect b : solidsByContact()) {
            Collision.Hit hit = Collision.resolve(player, b);
            if (!hit.collided) {
                continue;
            }
            player.moveBy(hit.pushX, hit.pushY);

            // Cancel velocity into the surface.
            if (hit.normalX != 0 && Math.signum(player.vx()) == -Math.signum(hit.normalX)) {
                player.setVx(0);
            }
            if (hit.normalY != 0 && Math.signum(player.vy()) == -Math.signum(hit.normalY)) {
                player.setVy(0);
            }
            // Landing on top of a block (normal points up).
            if (hit.normalY < 0) {
                player.setOnGround(true);
            }
        }
    }

    /**
     * One-way platforms: a descending player whose feet were above the line
     * last substep ({@code prevBottom}) lands on top; a rising player passes
     * straight up through it.
     */
    private void landOnPlatforms(double prevBottom) {
        for (Platform pf : platforms) {
            if (player.vy() >= 0
                    && player.right() > pf.left() && player.left() < pf.right()
                    && prevBottom <= pf.top() + PLATFORM_LANDING_TOLERANCE
                    && player.bottom() >= pf.top()) {
                player.setY(pf.top() - player.radius());
                player.setVy(0);
                player.setOnGround(true);
                onPlatform = true;
            }
        }
    }

    /** True if the player is inside something solid. */
    boolean blocked() {
        for (Rect r : solidsByContact()) {
            if (Collision.intersects(player, r)) return true;
        }
        return false;
    }

    /**
     * Everything solid right now (the blocks and the shut gates), from the
     * largest overlap with the player to none.
     */
    private List<Rect> solidsByContact() {
        List<Rect> all = new ArrayList<>(blocks);
        for (Gate g : gates) {
            if (!g.open()) all.add(g);
        }
        all.sort(Comparator.comparingDouble(r -> -r.overlapArea(player)));
        return all;
    }
}
