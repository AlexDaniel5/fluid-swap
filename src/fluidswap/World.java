package fluidswap;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Holds the player, terrain, and water, and advances the simulation. Kept free
 * of any rendering/windowing code so it can be driven headlessly by tests.
 *
 * Movement speed depends on the medium the character is in:
 *   - slowest when standing on land (grounded),
 *   - medium while airborne,
 *   - fastest while in water.
 *
 * Waterfalls are a fourth kind of region: while clinging to one the character
 * ignores gravity and can climb up or down slowly, which is how the islands at
 * different heights are reached.
 *
 * Liquids come in two kinds (see {@link Water.Kind}). The water ball swims in
 * water and dies in lava; the fireball (toggled with E) swims in lava and dies
 * in water and waterfalls. A death uses the same respawn as every other hazard.
 *
 * NOTE: "glowing areas" that grant the player effects are still intentionally
 * NOT implemented. They would be another list of trigger regions checked like
 * water / waterfalls are below.
 */
public final class World {

    public static final double GRAVITY = 1800.0;      // px / s^2
    public static final double JUMP_SPEED = 720.0;    // px / s (off land, one impulse)
    // In water there is no jump impulse: holding up is a sustained ascent (swim
    // up) and holding down a sustained dive. Steady speeds, not a sudden burst.
    public static final double WATER_SWIM_UP_SPEED = 380.0;
    public static final double WATER_SWIM_DOWN_SPEED = 240.0;
    // How fast the vertical swim velocity eases toward its target (px / s^2).
    // Because this is a fixed acceleration, reversing direction (ascend->dive)
    // takes longer the faster you were already moving, rather than snapping.
    public static final double WATER_SWIM_ACCEL = 2000.0;
    // Breaking the surface while holding jump launches the character out of the
    // water with a burst — a solid pop, a bit stronger than a standing land
    // jump, but not a rocket (so holding up doesn't fling you across the map).
    public static final double WATER_EXIT_JUMP_SPEED = 780.0;

    // Horizontal movement speeds by medium (px / s).
    public static final double LAND_SPEED = 140.0;    // slowest
    public static final double AIR_SPEED = 240.0;     // medium
    public static final double WATER_SPEED = 420.0;   // fastest

    // Horizontal momentum by medium (px / s^2). Velocity eases toward the input
    // target instead of snapping to it, so reversing direction is a gradual
    // slow-down-then-speed-up rather than an instant flip.
    //   ACCEL    - speeding up in the held direction
    //   TURN     - braking while holding the opposite direction
    //   FRICTION - slowing down with no input (or when over the medium's top speed)
    public static final double LAND_ACCEL = 1200.0;
    public static final double LAND_TURN = 1600.0;
    public static final double LAND_FRICTION = 1400.0;
    public static final double AIR_ACCEL = 1800.0;
    public static final double AIR_TURN = 2000.0;
    public static final double AIR_FRICTION = 800.0;
    public static final double WATER_ACCEL = 2800.0;
    public static final double WATER_TURN = 3000.0;
    public static final double WATER_FRICTION = 1500.0;
    // Turning around is a roughly constant-TIME maneuver, not constant force:
    // the brake rate scales with how fast you're going, so reversing at water
    // speed is just as snappy as reversing at a slow walk. The per-medium TURN
    // above acts as a floor so slow turns stay crisp. Smaller = quicker.
    public static final double TURN_TIME = 0.07;      // seconds to bleed off speed

    // In water the character sinks slowly and can swim; gravity is reduced and
    // damped so it stays interactive rather than dropping like a stone.
    public static final double WATER_GRAVITY_SCALE = 0.25;
    public static final double WATER_DRAG = 3.0;      // per-second velocity damping

    // Waterfall climbing. Gravity is ignored while clinging; the character
    // climbs up/down at a deliberately slow pace, and slips down gently when no
    // vertical input is held.
    public static final double CLIMB_SPEED = 90.0;         // up/down climb (slow)
    public static final double WATERFALL_SLIP = 45.0;      // gentle downward drift

    // Terminal velocity. Without a cap a fall from the top of the level reaches
    // ~2,470 px/s (~41 px per 60 Hz frame), enough to tunnel through the 40 px
    // walls and grass blocks. Movement is also substepped (MAX_SUBSTEP_FRACTION
    // of the player's radius per substep) so even a long frame can't skip
    // through thin terrain.
    public static final double MAX_FALL_SPEED = 1200.0;    // px / s
    public static final double MAX_SUBSTEP_FRACTION = 0.5; // of player.radius()

    // Dash (F): a short, fixed-length horizontal burst in the facing direction.
    // Gravity and input are ignored for its duration, so it is a dead-straight
    // line — no fall, no steering. Walls stop it. One dash per jump in mid-air
    // (refilled by touching ground, water or a waterfall), plus a short cooldown
    // between dashes. It grants no invulnerability.
    public static final double DASH_SPEED = 950.0;     // px / s
    public static final double DASH_DURATION = 0.16;   // seconds (~150 px)
    public static final double DASH_COOLDOWN = 0.35;   // seconds after a dash ends

    // Ground slam (T): a sudden downward jolt. On activation upward motion is
    // cancelled and SLAM_SPEED of extra downward speed is stacked on top of the
    // normal fall; that extra decays exponentially (time constant
    // SLAM_DECAY_TIME, much shorter in water) so the fall eases back to normal
    // speed. The slam ends once the extra drops below SLAM_END_SPEED. Hitting
    // the ground while it's still active bounces the player once: in air, to
    // 1/3 of a normal jump's height (height ~ v^2, so v = JUMP_SPEED/sqrt(3));
    // in water, a much weaker push off the pool floor. One slam per airtime
    // (refilled like the dash), plus a short cooldown. Can't start on the ground,
    // on a waterfall or mid-dash.
    public static final double SLAM_SPEED = 1500.0;          // px / s of extra fall speed
    public static final double SLAM_DECAY_TIME = 0.25;       // s (air): boost *= e^(-dt/tau)
    public static final double SLAM_WATER_DECAY_TIME = 0.15; // s (water drags it off faster)
    public static final double SLAM_END_SPEED = 40.0;        // px / s: boost below this ends it
    public static final double SLAM_BOUNCE_SPEED = JUMP_SPEED / Math.sqrt(3.0); // ~416 px / s
    public static final double SLAM_WATER_BOUNCE_SPEED = 150.0; // px / s (damped by water drag)
    public static final double SLAM_COOLDOWN = 0.3;          // seconds after a slam ends

    // A descending player lands on a one-way platform if their feet were at
    // most this far below its line on the previous substep (absorbs float error).
    public static final double PLATFORM_LANDING_TOLERANCE = 1.0; // px

    // Forgiving jumps. Coyote time: a jump still works for a moment after
    // walking off a ledge. Jump buffering: a jump pressed just before landing
    // fires on touchdown instead of being lost.
    public static final double COYOTE_TIME = 0.08;  // s after leaving the ground
    public static final double JUMP_BUFFER = 0.10;  // s a jump press is remembered

    // Variable jump height: letting go of jump while still rising from a
    // ground jump caps the rise at this speed, so a tap is a short hop
    // (~45 px, against ~144 px for a held jump). Only ground jumps are cut:
    // surface bursts, bounces and geysers keep their full height.
    public static final double JUMP_CUT_SPEED = 400.0; // px / s

    // Popping a void wisp with a slam bounces you a full jump's height and
    // refills the dash and the slam, so wisps can be chained.
    public static final double WISP_BOUNCE_SPEED = JUMP_SPEED;
    public static final double WISP_SLAM_COOLDOWN = 0.12; // s, shorter than a normal slam's

    public final Player player;
    private final List<Block> blocks = new ArrayList<>();
    private final List<Water> waters = new ArrayList<>();
    private final List<Waterfall> waterfalls = new ArrayList<>();
    private final List<Finish> finishes = new ArrayList<>();
    private final List<Hazard> hazards = new ArrayList<>();
    private final List<Platform> platforms = new ArrayList<>(); // one-way (land from above)
    private final List<Urchin> urchins = new ArrayList<>();     // enemies (touch = death)
    private final List<Pearl> pearls = new ArrayList<>();       // hidden collectibles
    private final List<Checkpoint> checkpoints = new ArrayList<>(); // respawn points, lit by touch
    private final List<Wisp> wisps = new ArrayList<>();         // patrolling enemies (slam to pop)
    private final List<Brazier> braziers = new ArrayList<>();   // elemental switches
    private final List<Gate> gates = new ArrayList<>();         // solid until their braziers say so

    // Seconds since the level started or was restarted, including deaths
    // (unlike levelTime, it runs on the "YOU DIED" screen). Drives the wisps.
    private double clock;

    // World size in px (the camera clamps to it). Defaults to level 1's size.
    private double width = Level.WIDTH;
    private double height = Level.HEIGHT;
    // The level's par (gold-medal) time in seconds, or 0 if it has none.
    private double par;

    // Whether the last move landed on a one-way platform (a slam can't smash
    // through one). A slam smashes the floor only when every block under the
    // feet is CRACKED.
    private boolean onPlatform;
    // Feet within this distance of a block's top count as standing on it.
    private static final double SUPPORT_TOLERANCE = 0.5; // px
    // CRACKED blocks smashed by a slam; put back on respawn/restart so a death
    // can't leave the level unwinnable or permanently opened.
    private final List<Block> brokenBlocks = new ArrayList<>();

    /**
     * What the controller wants, set through {@link World#input()}. Held
     * directions stay as set until changed; presses (jump, dash, slam, form)
     * are one-shots that the next step consumes. A jump press is also
     * remembered for {@link #JUMP_BUFFER}.
     */
    public static final class Input {
        private double moveDir;                 // -1 left, +1 right, 0 none
        private boolean up, down;               // up/jump and down held (swim, climb)
        private boolean jump, dash, slam, form; // pressed since the last step
        private boolean jumpReleased;           // jump let go since its last press

        /** Hold a horizontal direction: -1 left, +1 right, 0 none. */
        public void move(double dir) { moveDir = dir; }
        /** Hold up (swim up, climb a waterfall, burst out of a pool). */
        public void holdUp(boolean held) { up = held; }
        /** Hold down (dive, climb down a waterfall). */
        public void holdDown(boolean held) { down = held; }
        /** Jump (buffered briefly if it can't happen yet). Counts as held until {@link #releaseJump}. */
        public void pressJump() { jump = true; jumpReleased = false; }
        /** Let go of jump: a ground jump still rising is cut short. */
        public void releaseJump() { jumpReleased = true; }
        /** Dash in the facing direction. */
        public void pressDash() { dash = true; }
        public void pressSlam() { slam = true; }
        /** Toggle between the water ball and the fireball. */
        public void pressForm() { form = true; }

        private void clearPresses() { jump = dash = slam = form = false; }
        private void clearAll() {
            clearPresses();
            moveDir = 0;
            up = down = false;
        }
    }

    private final Input input = new Input();
    private double coyoteTimer;  // > 0: recently grounded, a jump still works
    private double jumpBuffer;   // > 0: a recent jump press is waiting to fire
    private boolean jumpRising;  // rising from a ground jump that can still be cut short

    // What happened during the last step (see WorldEvent); cleared as each
    // step begins.
    private final List<WorldEvent> events = new ArrayList<>();

    // Level completion. `finished` latches true the moment the player reaches a
    // finish region and only clears via restart(), so the goal can't be re-triggered. While
    // finished the player is locked into a gentle victory bob and ignores input.
    // `finishElapsed` is seconds since completion, driving the end sequence.
    private boolean finished = false;
    private double finishElapsed = 0;
    private double finishAnchorX, finishAnchorY;

    // Seconds of play since the level started or was restarted: the speedrun
    // timer. It stops when the level is finished and keeps running through a
    // death, so dying costs time. It only advances in step(), so pauses and
    // the view's hit-stop freezes don't count.
    private double levelTime = 0;

    // Death + respawn. `dead` latches when the player dies and plays a short
    // death sequence (DEATH_DURATION) before respawning at the last checkpoint
    // (or the spawn). Input is ignored while dead. `deathX/deathY` anchor the effect.
    public static final double DEATH_DURATION = 1.0; // seconds of death effect
    private boolean dead = false;
    private double deathElapsed = 0;
    private double deathX, deathY;
    private DeathCause deathCause;
    private final double spawnX, spawnY;
    // The last checkpoint touched (respawns go there), or null for the spawn.
    private Checkpoint activeCheckpoint;
    // Deaths since the level started or was restarted.
    private int deaths;

    /** What killed the player. */
    public enum DeathCause { PIT, URCHIN, DOUSED, BOILED, WISP }

    public World(Player player) {
        this.player = player;
        this.spawnX = player.x();
        this.spawnY = player.y();
    }

    public double spawnX() { return spawnX; }
    public double spawnY() { return spawnY; }

    public void addBlock(Block b) { blocks.add(b); }
    public void addWater(Water w) { waters.add(w); }
    public void addWaterfall(Waterfall f) { waterfalls.add(f); }
    public void addFinish(Finish g) { finishes.add(g); }
    public void addHazard(Hazard h) { hazards.add(h); }
    public void addPlatform(Platform pf) { platforms.add(pf); }
    public void addUrchin(Urchin u) { urchins.add(u); }
    public void addPearl(Pearl p) { pearls.add(p); }
    public void addCheckpoint(Checkpoint c) { checkpoints.add(c); }
    public void addWisp(Wisp w) { wisps.add(w); w.moveTo(clock); }
    public void addBrazier(Brazier b) { braziers.add(b); updateGates(true); }
    public void addGate(Gate g) { gates.add(g); updateGates(true); }

    // Read-only views of the level's contents (blocks changes as slabs break).
    public List<Block> blocks() { return Collections.unmodifiableList(blocks); }
    public List<Water> waters() { return Collections.unmodifiableList(waters); }
    public List<Waterfall> waterfalls() { return Collections.unmodifiableList(waterfalls); }
    public List<Finish> finishes() { return Collections.unmodifiableList(finishes); }
    public List<Hazard> hazards() { return Collections.unmodifiableList(hazards); }
    public List<Platform> platforms() { return Collections.unmodifiableList(platforms); }
    public List<Urchin> urchins() { return Collections.unmodifiableList(urchins); }
    public List<Pearl> pearls() { return Collections.unmodifiableList(pearls); }
    public List<Checkpoint> checkpoints() { return Collections.unmodifiableList(checkpoints); }
    public List<Wisp> wisps() { return Collections.unmodifiableList(wisps); }
    public List<Brazier> braziers() { return Collections.unmodifiableList(braziers); }
    public List<Gate> gates() { return Collections.unmodifiableList(gates); }

    /** Seconds since the level started or restarted (deaths and the "YOU DIED" wait included). */
    public double clock() { return clock; }

    /** The checkpoint a death now respawns at, or null (the level's spawn). */
    public Checkpoint activeCheckpoint() { return activeCheckpoint; }
    /** Deaths since the level started or was restarted. */
    public int deaths() { return deaths; }

    /** The controls: set them before each {@link #step}. */
    public Input input() { return input; }

    /** What happened during the most recent {@link #step} (empty before the first). */
    public List<WorldEvent> events() { return List.copyOf(events); }

    /** True once the player has landed on the flag (until {@link #restart}). */
    public boolean isFinished() { return finished; }
    /** Seconds since the level was finished (drives the victory screen). */
    public double finishElapsed() { return finishElapsed; }
    /** The speedrun timer: seconds of play since the level started or restarted. */
    public double levelTime() { return levelTime; }

    /** True from a death until the respawn (or, for an urchin, until {@link #retry}). */
    public boolean isDead() { return dead; }
    /** Seconds since the death. */
    public double deathElapsed() { return deathElapsed; }
    /** Where the player died (centre). */
    public double deathX() { return deathX; }
    public double deathY() { return deathY; }
    /** What killed the player (the most recent death). */
    public DeathCause deathCause() { return deathCause; }
    /** True for an urchin death, which waits on the "YOU DIED" screen for a retry. */
    public boolean killedByEnemy() { return dead && deathCause == DeathCause.URCHIN; }

    public double width() { return width; }
    public double height() { return height; }

    /** True while the player carries this level's pearl (picked up this life). */
    public boolean carryingPearl() {
        for (Pearl p : pearls) {
            if (p.collected) return true;
        }
        return false;
    }

    /** The level's par time in seconds (beat it for gold), or 0 if it has none. */
    public double par() { return par; }

    /** Set the level's par time (seconds; 0 for none). */
    public void setPar(double seconds) { par = seconds; }

    /** Set the world's size (px) for camera clamping. */
    public void setSize(double width, double height) {
        this.width = width;
        this.height = height;
    }

    /**
     * The active horizontal speed given the character's current medium. A
     * waterfall only governs vertical climbing — horizontal speed is unaffected
     * by it, so it uses the normal water/land/air value.
     */
    public double activeMoveSpeed() {
        if (player.inWater()) {
            return WATER_SPEED;
        }
        return player.onGround() ? LAND_SPEED : AIR_SPEED;
    }

    /** Advance the simulation by {@code dt} seconds. */
    public void step(double dt) {
        events.clear();
        for (Gate g : gates) g.tick(dt);
        if (!finished) {
            clock += dt;
            for (Wisp wisp : wisps) {
                wisp.tick(dt);
                wisp.moveTo(clock);
            }
        }
        if (finished) {
            // Victory: input is ignored and the player holds still at the flag,
            // so the level can't be disturbed or the goal re-triggered.
            finishElapsed += dt;
            input.clearAll(); // ignored until play resumes
            jumpBuffer = coyoteTimer = 0;
            jumpRising = false;
            player.setDashTime(0);
            player.setSlamBoost(0);
            player.setVel(0, 0);
            player.setX(finishAnchorX);
            player.setY(finishAnchorY);
            player.setInWater(overlapsOwnLiquid());
            player.setOnWaterfall(false);
            return;
        }

        // A death costs the same time whatever killed you: the "YOU DIED"
        // screen after an urchin waits on the player, and that wait is free.
        if (!dead || deathElapsed < DEATH_DURATION) {
            levelTime += dt;
        }

        if (dead) {
            // Death sequence: frozen at the death spot, input ignored, then
            // respawn once the effect has played out (an urchin death waits for retry()).
            deathElapsed += dt;
            input.clearAll(); // ignored until play resumes
            jumpBuffer = coyoteTimer = 0;
            jumpRising = false;
            player.setDashTime(0);
            player.setSlamBoost(0);
            player.setVel(0, 0);
            player.setX(deathX);
            player.setY(deathY);
            if (deathCause != DeathCause.URCHIN && deathElapsed >= DEATH_DURATION) {
                respawn();
                events.add(new WorldEvent.Respawned());
            }
            return;
        }

        // Remember a jump press for a moment, so one made just before landing
        // (or between two steps) still fires.
        jumpBuffer = input.jump ? JUMP_BUFFER : Math.max(0, jumpBuffer - dt);
        input.jump = false;

        // E toggles the form. It is applied before the medium is read, so the
        // new form swims (or drowns) from this very step on.
        if (input.form) {
            player.setForm(player.form() == Player.Form.WATER ? Player.Form.FIRE : Player.Form.WATER);
            events.add(new WorldEvent.FormSwitched(player.form()));
        }
        input.form = false;

        // Determine medium from current position (own liquid + previous grounded state).
        player.setInWater(overlapsOwnLiquid());
        player.setOnWaterfall(inOwnWaterfall());
        Water startWater = deepestWater();
        boolean enteredStepInWater = startWater != null;

        // A current shifts what "swimming" means: every swim target (and the
        // idle drift) is measured relative to the moving water. Only the pool
        // the player is mostly in counts, and only while actually swimming.
        double flowX = 0, flowY = 0;
        if (startWater != null && player.inWater() && !player.onWaterfall()) {
            flowX = startWater.flowX;
            flowY = startWater.flowY;
        }

        updateDash(dt);
        updateSlam(dt);
        if (!player.dashing()) {
            // Ease horizontal velocity toward the intended speed for this medium.
            player.setVx(steerHorizontal(player.vx(), input.moveDir * activeMoveSpeed() + flowX, dt));
        }

        Player.Medium medium = player.medium();
        boolean wasGrounded = player.onGround();
        if (player.dashing()) {
            // Mid-dash: a straight horizontal line. Gravity, swimming and
            // climbing are all suspended, and jump input is ignored.
            player.setVx(player.facing() * DASH_SPEED);
            player.setVy(0);
            player.setOnGround(false);
            jumpRising = false;
        } else if (medium == Player.Medium.WATERFALL) {
            // Cling to the rushing water: climb slowly up/down, or slip gently.
            // Gravity is ignored while clinging.
            if (input.up && !input.down) {
                player.setVy(-CLIMB_SPEED);
            } else if (input.down && !input.up) {
                player.setVy(CLIMB_SPEED);
            } else {
                player.setVy(WATERFALL_SLIP);
            }
            player.setOnGround(false);
            jumpBuffer = coyoteTimer = 0;
            jumpRising = false;
        } else if (medium == Player.Medium.WATER) {
            // Swimming. Holding up/down eases the vertical velocity toward a
            // target ascent/dive speed at a fixed acceleration, so reversing
            // (ascend -> dive) is a gradual turn that takes longer the faster
            // you were going — no sudden snap. With no input the body sinks
            // gently under reduced, damped gravity.
            // A vertical current offsets all of it (drag pulls toward the flow).
            if (input.up && !input.down) {
                player.setVy(approach(player.vy(), -WATER_SWIM_UP_SPEED + flowY, WATER_SWIM_ACCEL * dt));
            } else if (input.down && !input.up) {
                player.setVy(approach(player.vy(), WATER_SWIM_DOWN_SPEED + flowY, WATER_SWIM_ACCEL * dt));
            } else {
                player.setVy(player.vy() + (GRAVITY * WATER_GRAVITY_SCALE * dt));
                player.setVy(player.vy() + ((flowY - player.vy()) * Math.min(1.0, WATER_DRAG * dt)));
            }
            jumpBuffer = coyoteTimer = 0; // the surface burst is how you leave water
            jumpRising = false;
        } else {
            // On land/air: a jump is a single impulse off the ground, or off
            // the ledge just walked off (coyote time).
            if (jumpBuffer > 0 && (player.onGround() || coyoteTimer > 0)) {
                player.setVy(-JUMP_SPEED);
                player.setOnGround(false);
                jumpBuffer = coyoteTimer = 0;
                jumpRising = true;
                events.add(new WorldEvent.Jumped(player.form()));
            }
            if (jumpRising && (player.vy() >= 0 || input.jumpReleased)) {
                // Let go mid-rise: cap the climb (once), so a tap is a short hop.
                player.setVy(Math.max(player.vy(), -JUMP_CUT_SPEED));
                jumpRising = false;
            }
            player.setVy(player.vy() + (GRAVITY * dt));
        }
        player.setVy(Math.min(player.vy(), MAX_FALL_SPEED));

        // While slamming, the decaying boost rides on top of the normal fall for
        // this move (it is taken back off afterwards, so the medium's own
        // vertical physics keep running underneath it).
        boolean slamMove = player.slamming();
        if (slamMove) {
            player.setVy(player.vy() + (player.slamBoost()));
        }

        double fallSpeed = player.vy(); // before the landing zeroes it
        // Integrate and collide in small substeps so fast motion can't tunnel.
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

        // Re-evaluate region state after moving so it is accurate for rendering.
        player.setInWater(overlapsOwnLiquid());
        player.setOnWaterfall(inOwnWaterfall());

        if (slamMove) {
            if (player.onGround() && smashCrackedFloor()) {
                // Smashed through: keep the slam going so the plunge continues.
                // (The landing zeroed vel.y; restore the boost so taking it back
                // off below leaves the base fall at zero, not upward.)
                player.setVy(player.slamBoost());
            }
            if (player.onGround()) {
                slamBounce();
            } else {
                player.setVy(player.vy() - (player.slamBoost()));
                double tau = player.inWater() ? SLAM_WATER_DECAY_TIME : SLAM_DECAY_TIME;
                player.setSlamBoost(player.slamBoost() * (Math.exp(-dt / tau)));
                if (player.slamBoost() < SLAM_END_SPEED) {
                    endSlam();
                }
            }
        }

        // Touching down after being airborne (a slam's bounce clears onGround,
        // so it isn't counted here).
        if (player.onGround() && !wasGrounded) {
            events.add(new WorldEvent.Landed(Math.max(0, fallSpeed), player.inWater()));
        }
        // Plunging into your own liquid from outside it.
        if (!enteredStepInWater && player.inWater() && !player.onWaterfall()) {
            Water w = deepestWater();
            if (w != null) {
                events.add(new WorldEvent.LiquidEntered(w.kind, Math.hypot(player.vx(), player.vy())));
            }
        }

        // Tick the dash down after moving (so its first step moves too); it also
        // ends early if it ran into a wall (its velocity was zeroed).
        if (player.dashing()) {
            player.setDashTime(player.dashTime() - (dt));
            if (player.dashTime() <= 0 || player.vx() == 0) {
                endDash();
            }
        }

        // If this step carried the character up and out through the surface
        // while jump was held, launch them with a strong exit burst. (Not when
        // dashing out sideways — the dash stays a straight line.) A geyser can
        // already have you rising faster than the burst; that speed is kept.
        if (enteredStepInWater && !player.inWater() && !player.onWaterfall() && input.up
                && !player.dashing()) {
            player.setVy(Math.min(player.vy(), -WATER_EXIT_JUMP_SPEED));
            player.setOnGround(false);
        }

        // Record a water exit (into air, not into a waterfall) for the view.
        // (Lava doesn't splash like water, so only water exits are recorded.)
        if (enteredStepInWater && !player.inWater() && !player.onWaterfall()
                && startWater.kind == Water.Kind.WATER) {
            recordWaterExit(startWater);
        }

        // Standing on something refills coyote time; in the air it runs out.
        // (A slam's bounce leaves onGround false, so it grants none.)
        coyoteTimer = player.onGround() ? COYOTE_TIME : Math.max(0, coyoteTimer - dt);

        // Touching a pearl picks it up (before the hazard checks below, so a
        // pickup on the same step as a death still shows, then drops with it).
        for (Pearl pearl : pearls) {
            if (!pearl.collected && Collision.intersects(player, pearl)) {
                pearl.collected = true;
                events.add(new WorldEvent.PearlCollected(pearl));
            }
        }

        // Braziers: the fireball lights one by touching it, the water ball
        // douses it; then the gates follow their braziers.
        for (Brazier b : braziers) {
            if (Collision.intersects(player, b)) {
                boolean fire = player.form() == Player.Form.FIRE;
                if (fire != b.lit()) {
                    b.setLit(fire);
                    events.add(new WorldEvent.BrazierChanged(b, fire));
                }
            }
        }
        updateGates(false);

        // A slam landing on a wisp pops it and bounces you; any other touch is fatal.
        boolean wispKill = false;
        for (Wisp wisp : wisps) {
            if (wisp.popped() || !wisp.touches(player)) continue;
            if (slamMove && player.vy() >= 0 && player.y() < wisp.y()) {
                wisp.pop();
                player.setVy(-WISP_BOUNCE_SPEED);
                player.setOnGround(false);
                player.setSlamBoost(0);
                player.setSlamCooldown(WISP_SLAM_COOLDOWN);
                player.setSlamReady(true);
                player.setDashReady(true);
                coyoteTimer = jumpBuffer = 0;
                jumpRising = false;
                events.add(new WorldEvent.WispPopped(wisp.x(), wisp.y()));
            } else {
                wispKill = true;
            }
        }

        // Touching a checkpoint lights it: deaths now respawn there, and a
        // pearl carried to it is banked (kept through later deaths).
        for (Checkpoint cp : checkpoints) {
            if (Collision.intersects(player, cp)) {
                boolean banking = false;
                for (Pearl pearl : pearls) {
                    if (pearl.collected && !pearl.banked) {
                        pearl.banked = true;
                        banking = true;
                    }
                }
                if (cp != activeCheckpoint) {
                    activeCheckpoint = cp;
                    events.add(new WorldEvent.CheckpointReached(cp, levelTime, banking));
                } else if (banking) {
                    events.add(new WorldEvent.CheckpointReached(cp, levelTime, true));
                }
            }
        }

        // Reaching the goal completes the level (latched; triggers once) — but
        // only once the player has actually landed on the finish platform, so
        // "LEVEL COMPLETE!" waits until they hit the ground, not mid-jump.
        // Falling into a hazard kills the player (checked only if not winning).
        if (player.onGround() && overlapsAny(finishes)) {
            finished = true;
            finishElapsed = 0;
            finishAnchorX = player.x();
            finishAnchorY = player.y();
            events.add(new WorldEvent.Finished(levelTime, carryingPearl()));
        } else if (touchesUrchin()) {
            die(DeathCause.URCHIN);
        } else if (wispKill) {
            die(DeathCause.WISP);
        } else if (overlapsAny(hazards)) {
            die(DeathCause.PIT);
        } else if (touchesForeignLiquid()) {
            // The wrong element: water kills the fireball, lava kills the water ball.
            die(player.form() == Player.Form.FIRE ? DeathCause.DOUSED : DeathCause.BOILED);
        }
    }

    /**
     * Track facing, refill/cool down the dash, and start one if requested. The
     * active dash is ticked down after movement in {@link #step}.
     */
    private void updateDash(double dt) {
        if (!player.dashing() && input.moveDir != 0) {
            player.setFacing(input.moveDir > 0 ? 1 : -1);
        }
        player.setDashCooldown(Math.max(0, player.dashCooldown() - dt));
        if (player.onGround() || player.inWater() || player.onWaterfall()) {
            player.setDashReady(true);
        }

        if (input.dash && !player.dashing() && !player.slamming()
                && player.dashReady() && player.dashCooldown() == 0) {
            player.setDashTime(DASH_DURATION);
            player.setDashReady(false);
            events.add(new WorldEvent.Dashed(player.x(), player.y(), player.facing()));
        }
        input.dash = false;
    }

    /**
     * Refill/cool down the slam and start one if requested. Only from the air or
     * water (not standing, clinging to a waterfall, or mid-dash).
     */
    private void updateSlam(double dt) {
        player.setSlamCooldown(Math.max(0, player.slamCooldown() - dt));
        if (!player.slamming() && (player.onGround() || player.inWater() || player.onWaterfall())) {
            player.setSlamReady(true);
        }
        if (input.slam && !player.slamming() && !player.dashing() && player.slamReady()
                && player.slamCooldown() == 0 && !player.onGround() && !player.onWaterfall()) {
            player.setSlamBoost(SLAM_SPEED);
            player.setVy(Math.max(0, player.vy())); // kill any rise: straight down
            player.setSlamReady(false);
            jumpBuffer = coyoteTimer = 0;
            jumpRising = false;
            events.add(new WorldEvent.SlamStarted(player.x(), player.y()));
        }
        input.slam = false;
    }

    /**
     * The slam hit the ground: bounce once off it (weaker in water) and end the
     * slam. The slam isn't refilled by this touch, so the bounce can't be
     * slammed again into a second bounce; the dash is, since the ground was
     * touched.
     */
    private void slamBounce() {
        boolean wet = player.inWater();
        player.setVy(-(wet ? SLAM_WATER_BOUNCE_SPEED : SLAM_BOUNCE_SPEED));
        player.setOnGround(false);
        player.setDashReady(true);
        events.add(new WorldEvent.SlamBounced(player.x(), player.bottom(), wet));
        endSlam();
    }

    /**
     * If the slam landed only on CRACKED blocks, smash them away and drop the
     * player off the ground. Anything solid or a one-way platform underfoot
     * means the floor holds (and the slam bounces as usual).
     */
    private boolean smashCrackedFloor() {
        if (onPlatform) {
            return false;
        }
        for (Gate g : gates) {
            boolean under = !g.open() && g.right() > player.left() && g.left() < player.right()
                    && Math.abs(g.top() - player.bottom()) <= SUPPORT_TOLERANCE;
            if (under) return false; // a shut gate never breaks
        }
        List<Block> support = new ArrayList<>();
        for (Block b : blocks) {
            boolean under = b.right() > player.left() && b.left() < player.right()
                    && Math.abs(b.top() - player.bottom()) <= SUPPORT_TOLERANCE;
            if (under) {
                if (b.type != Block.Type.CRACKED) return false;
                support.add(b);
            }
        }
        if (support.isEmpty()) {
            return false;
        }
        for (Block b : support) {
            blocks.remove(b);
            brokenBlocks.add(b);
        }
        events.add(new WorldEvent.BlocksBroken(List.copyOf(support)));
        player.setOnGround(false);
        return true;
    }

    private void endSlam() {
        player.setSlamBoost(0);
        player.setSlamCooldown(SLAM_COOLDOWN);
    }

    /** Stop dashing: drop to normal top speed for the medium and start the cooldown. */
    private void endDash() {
        player.setDashTime(0);
        player.setDashCooldown(DASH_COOLDOWN);
        double cap = activeMoveSpeed();
        player.setVx(Math.max(-cap, Math.min(cap, player.vx())));
    }

    private void die(DeathCause cause) {
        player.setDashTime(0);
        player.setSlamBoost(0);
        dead = true;
        deathCause = cause;
        deathElapsed = 0;
        deathX = player.x();
        deathY = player.y();
        deaths++;
        events.add(new WorldEvent.Died(cause, deathX, deathY));
    }

    private boolean touchesUrchin() {
        for (Urchin u : urchins) {
            if (u.touches(player)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Retry after an enemy death: back to the last checkpoint (or the spawn)
     * with input cleared. The run goes on: the timer and death count are kept.
     */
    public void retry() {
        if (!dead) return;
        input.clearAll();
        events.clear(); // the caller's own doing: nothing to report
        respawn();
    }

    /**
     * Work out which edge of {@code w} the player just left through and record
     * the splash point on that edge. The player no longer overlaps {@code w},
     * so whichever side they're now fully past is the one they crossed (the
     * surface wins a corner exit, since that's the usual way out).
     */
    private void recordWaterExit(Water w) {
        double vx = player.vx(), vy = player.vy();
        double cx = Math.max(w.left(), Math.min(w.right(), player.x()));
        double cy = Math.max(w.top(), Math.min(w.bottom(), player.y()));
        WorldEvent e;
        if (player.bottom() <= w.top()) {
            e = new WorldEvent.WaterExited(cx, w.top(), 0, -1, vx, vy);
        } else if (player.top() >= w.bottom()) {
            e = new WorldEvent.WaterExited(cx, w.bottom(), 0, 1, vx, vy);
        } else if (player.right() <= w.left()) {
            e = new WorldEvent.WaterExited(w.left(), cy, -1, 0, vx, vy);
        } else {
            e = new WorldEvent.WaterExited(w.right(), cy, 1, 0, vx, vy);
        }
        events.add(e);
    }

    /** Restart the level after completion: clear the win latch and respawn. */
    public void restart() {
        finished = false;
        finishElapsed = 0;
        levelTime = 0;
        clock = 0;
        deaths = 0;
        activeCheckpoint = null;
        for (Pearl pearl : pearls) pearl.banked = false;
        input.clearAll();
        events.clear(); // a restart is the caller's own doing: nothing to report
        respawn();
    }

    /**
     * True when pressing E right here would be fatal: the other form would be
     * inside a liquid it can't survive (in practice, swimming or clinging in
     * your own liquid). The view uses it to warn before the switch.
     */
    public boolean formSwitchUnsafe() {
        Water.Kind other = player.swimsIn() == Water.Kind.WATER ? Water.Kind.LAVA : Water.Kind.WATER;
        for (Water w : waters) {
            if (w.kind != other && Collision.intersects(player, w)) {
                return true;
            }
        }
        return player.form() == Player.Form.WATER && overlapsAny(waterfalls);
    }

    /** Where the next life starts: the last checkpoint touched, or the spawn. */
    public double respawnX() { return activeCheckpoint != null ? activeCheckpoint.standX : spawnX; }
    public double respawnY() { return activeCheckpoint != null ? activeCheckpoint.standY : spawnY; }

    /** Return the player to the respawn point with cleared motion/medium state. */
    private void respawn() {
        jumpBuffer = coyoteTimer = 0;
        jumpRising = false;
        dead = false;
        deathElapsed = 0;
        blocks.addAll(brokenBlocks); // mend any floors smashed this life
        for (Pearl pearl : pearls) {
            if (!pearl.banked) pearl.collected = false; // a carried pearl is dropped
        }
        brokenBlocks.clear();
        for (Wisp wisp : wisps) {
            wisp.reform();
            wisp.moveTo(clock);
        }
        for (Brazier b : braziers) b.reset(); // every life finds the switches as the level set them
        player.setX(respawnX());
        player.setY(respawnY());
        player.setVel(0, 0);
        player.setOnGround(false);
        player.setInWater(false);
        player.setOnWaterfall(false);
        player.setForm(Player.Form.WATER); // every life starts as the water ball
        player.setDashTime(0);
        player.setDashCooldown(0);
        player.setDashReady(true);
        player.setSlamBoost(0);
        player.setSlamCooldown(0);
        player.setSlamReady(true);
        player.setFacing(1);
        updateGates(true);
        for (Gate g : gates) g.settle();
    }

    /**
     * Open or shut each gate to match its braziers. A gate that should shut
     * while the player is in it waits until they're clear. {@code quietly}:
     * report nothing (a level being built, or a respawn).
     */
    private void updateGates(boolean quietly) {
        for (Gate g : gates) {
            boolean any = false, all = true, none = true;
            for (Brazier b : braziers) {
                if (!b.id.equals(g.id)) continue;
                any = true;
                if (b.lit()) none = false; else all = false;
            }
            boolean want = any && (g.opensWhenLit ? all : none);
            if (want == g.open()) continue;
            if (!want && Collision.intersects(player, g) && !quietly) continue; // don't crush the player
            g.setOpen(want);
            if (quietly) g.settle();
            else events.add(new WorldEvent.GateMoved(g, want));
        }
    }

    /**
     * Move the player by (dx, dy) and resolve it against solid blocks and
     * one-way platforms. Sets {@code onGround} if anything is landed on; the
     * caller clears it once per step, before the first substep.
     */
    private void moveAndCollide(double dx, double dy) {
        double prevBottom = player.bottom(); // feet before this substep (one-way platforms)
        player.moveBy(dx, dy);

        for (Rect b : solids()) {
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

        // One-way platforms: a descending player that was above the line last
        // substep lands on top; a rising player passes straight up through it.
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

    /** Everything solid right now: the blocks and the shut gates. */
    private List<Rect> solids() {
        if (gates.isEmpty()) return Collections.unmodifiableList(blocks);
        List<Rect> all = new ArrayList<>(blocks);
        for (Gate g : gates) {
            if (!g.open()) all.add(g);
        }
        return all;
    }

    /** @return true if the player overlaps a liquid their current form swims in. */
    private boolean overlapsOwnLiquid() {
        Water.Kind own = player.swimsIn();
        for (Water w : waters) {
            if (w.kind == own && Collision.intersects(player, w)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Waterfalls are water, so only the water ball can cling to and climb one.
     * To the fireball a waterfall is a lethal liquid (see {@link #touchesForeignLiquid}).
     */
    private boolean inOwnWaterfall() {
        return player.form() == Player.Form.WATER && overlapsAny(waterfalls);
    }

    /** @return true if the player touches a liquid their form cannot survive. */
    private boolean touchesForeignLiquid() {
        Water.Kind own = player.swimsIn();
        for (Water w : waters) {
            if (w.kind != own && Collision.intersects(player, w)) {
                return true;
            }
        }
        return player.form() == Player.Form.FIRE && overlapsAny(waterfalls);
    }

    /** @return true if the player's hitbox overlaps any rectangle in the list. */
    private boolean overlapsAny(List<? extends Rect> regions) {
        for (Rect r : regions) {
            if (Collision.intersects(player, r)) {
                return true;
            }
        }
        return false;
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
    private static double approach(double value, double target, double maxDelta) {
        double diff = target - value;
        if (Math.abs(diff) <= maxDelta) {
            return target;
        }
        return value + Math.signum(diff) * maxDelta;
    }

    /**
     * The water region the player overlaps most, or null. With overlapping or
     * touching pools this is the one they are actually "in", so a water exit is
     * attributed to the right pool's edge.
     */
    private Water deepestWater() {
        Water best = null;
        double bestArea = 0;
        for (Water w : waters) {
            if (w.kind != player.swimsIn()) {
                continue; // a liquid your form would drown in isn't a pool you swim in
            }
            double a = w.overlapArea(player);
            if (a > bestArea) {
                bestArea = a;
                best = w;
            }
        }
        return best;
    }
}
