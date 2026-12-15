package fluidswap;

import static fluidswap.PixelArt.GOLD;
import static fluidswap.PixelArt.PX;
import static fluidswap.PixelArt.blob;
import static fluidswap.PixelArt.gx;
import static fluidswap.PixelArt.withAlpha;

import java.awt.Color;
import java.awt.Graphics2D;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

/**
 * The view's short-lived effects, none of which affect play: splash
 * droplets and drips, void smoke and marble chips, dash and slam
 * afterimages, slam shockwaves, pearl-pickup sparkles, and the carried
 * pearl easing along behind the orb.
 *
 * <p>Bursts are started by the {@code spawn}-style methods as world events
 * arrive; {@link #update} ages everything once per tick, and the
 * {@code draw} methods paint them into the world canvas (grid units).
 */
final class Particles {

    // Water-exit splash: droplets thrown up from the surface and a short
    // dripping trail shed by the player while they're still wet.
    private static final double SPLASH_GRAVITY = 1400.0; // px / s^2 on droplets
    private static final double DRIP_DURATION = 0.7;     // seconds of dripping
    private static final double SPLASH_COOLDOWN = 0.15;  // ignore surface jitter
    // Dash afterimages left along its path (the slam reuses them for its streak).
    private static final double GHOST_LIFE = 0.22;
    // A slam impact's flat shockwave spreading along the floor.
    private static final double SHOCK_LIFE = 0.35;
    private static final double SPARKLE_LIFE = 0.6;

    private static final class Droplet {
        double x, y, vx, vy, life, maxLife, size;
        boolean smoke; // void wisp from a dash: no gravity, drifts and fades
        int kind;      // for smoke: SMOKE_VOID, SMOKE_STEAM or SMOKE_EMBER
    }

    private static final int SMOKE_VOID = 0, SMOKE_STEAM = 1, SMOKE_EMBER = 2;

    private final Random fx;
    private final List<Droplet> droplets = new ArrayList<>();
    private final List<double[]> ghosts = new ArrayList<>();   // {x, y, life}
    private final List<double[]> shocks = new ArrayList<>();   // {x, y, life, wet}
    private final List<double[]> sparkles = new ArrayList<>(); // {x, y, vx, vy, life}
    private double dripTime, dripAccum, splashCooldown;

    // The carried pearl's drawn position (world px), eased toward a spot over
    // the orb's shoulder.
    private double carryX, carryY;
    private boolean carryInit;

    /** @param fx where the effects' randomness comes from (shared with the camera's shake) */
    Particles(Random fx) {
        this.fx = fx;
    }

    /** Drop every effect (a new level, a retry). */
    void clear() {
        droplets.clear();
        ghosts.clear();
        shocks.clear();
        sparkles.clear();
        dripTime = dripAccum = splashCooldown = 0;
        carryInit = false;
    }

    // ----------------------------------------------------------- bursts

    /** A puff of void smoke where a dash starts, blown back behind it. */
    void dashPuff(WorldEvent.Dashed e, double r) {
        for (int i = 0; i < 14; i++) {
            Droplet d = new Droplet();
            d.smoke = true;
            d.x = e.x() - e.facing() * r * 0.6 + (fx.nextDouble() - 0.5) * 8;
            d.y = e.y() + (fx.nextDouble() - 0.5) * r * 1.6;
            d.vx = -e.facing() * (60 + fx.nextDouble() * 160);
            d.vy = (fx.nextDouble() - 0.5) * 120 - 30;
            d.life = d.maxLife = 0.3 + fx.nextDouble() * 0.3;
            d.size = 1 + fx.nextInt(2);
            droplets.add(d);
        }
    }

    /** A puff above the orb as a slam starts. */
    void slamPuff(WorldEvent.SlamStarted e, double r) {
        for (int i = 0; i < 10; i++) {
            Droplet d = new Droplet();
            d.smoke = true;
            d.x = e.x() + (fx.nextDouble() - 0.5) * r * 1.6;
            d.y = e.y() - r * 0.6;
            d.vx = (fx.nextDouble() - 0.5) * 160;
            d.vy = -(40 + fx.nextDouble() * 120);
            d.life = d.maxLife = 0.25 + fx.nextDouble() * 0.25;
            d.size = 1 + fx.nextInt(2);
            droplets.add(d);
        }
    }

    /** A slam's impact: a shockwave along the floor, and debris (or churn underwater). */
    void slamImpact(WorldEvent.SlamBounced e, double r) {
        boolean wet = e.inWater();
        double x = e.x(), y = e.y();
        shocks.add(new double[] {x, y, SHOCK_LIFE, wet ? 1 : 0});
        int count = wet ? 10 : 20;
        for (int i = 0; i < count; i++) {
            double side = fx.nextBoolean() ? 1 : -1;
            if (wet) {
                // Bubbly churn off the pool floor: slow, pale.
                addDroplet(x + side * fx.nextDouble() * r, y - 2,
                        side * (40 + fx.nextDouble() * 120), -(60 + fx.nextDouble() * 140),
                        0.3 + fx.nextDouble() * 0.2, 2 + fx.nextDouble() * 2);
            } else {
                // Marble chips and void dust thrown out low along the floor.
                Droplet d = new Droplet();
                d.smoke = i % 2 == 0;
                d.x = x + side * fx.nextDouble() * r;
                d.y = y - 2;
                d.vx = side * (120 + fx.nextDouble() * 260);
                d.vy = -(80 + fx.nextDouble() * (d.smoke ? 80 : 320));
                d.life = d.maxLife = 0.3 + fx.nextDouble() * 0.3;
                d.size = d.smoke ? 1 + fx.nextInt(2) : 2 + fx.nextDouble() * 4;
                droplets.add(d);
            }
        }
    }

    /** A cracked slab bursts: marble chunks rain down across its width, plus dust. */
    void smash(Block b) {
        shocks.add(new double[] {b.centerX(), b.top(), SHOCK_LIFE, 0});
        int count = (int) (b.width / 5);
        for (int i = 0; i < count; i++) {
            Droplet d = new Droplet();
            d.smoke = i % 3 == 0;
            d.x = b.left() + fx.nextDouble() * b.width;
            d.y = b.top() + fx.nextDouble() * b.height;
            d.vx = (d.x - b.centerX()) * 1.5 + (fx.nextDouble() - 0.5) * 120;
            d.vy = d.smoke ? -(20 + fx.nextDouble() * 60) : -(fx.nextDouble() * 220);
            d.life = d.maxLife = 0.5 + fx.nextDouble() * 0.4;
            d.size = d.smoke ? 1 + fx.nextInt(2) : 3 + fx.nextDouble() * 5;
            droplets.add(d);
        }
    }

    /** Sparkles from a picked-up pearl, which then starts trailing from its spot. */
    void pearlPickup(Pearl pl) {
        for (int i = 0; i < 18; i++) {
            double a = i * 2 * Math.PI / 18 + fx.nextDouble() * 0.3;
            double sp = 90 + fx.nextDouble() * 160;
            sparkles.add(new double[] {pl.centerX(), pl.centerY(), Math.cos(a) * sp,
                    Math.sin(a) * sp, SPARKLE_LIFE * (0.6 + fx.nextDouble() * 0.4)});
        }
        carryX = pl.centerX();
        carryY = pl.centerY();
        carryInit = true;
    }

    /** A popped wisp: void smoke bursting outward and a pale ring. */
    void wispPop(WorldEvent.WispPopped e) {
        for (int i = 0; i < 22; i++) {
            double a = i * 2 * Math.PI / 22 + fx.nextDouble() * 0.3;
            double sp = 120 + fx.nextDouble() * 200;
            addSmoke(e.x(), e.y(), Math.cos(a) * sp, Math.sin(a) * sp, 0.3 + fx.nextDouble() * 0.35, SMOKE_VOID);
        }
        // An even ring of pale specks flying out where it burst.
        for (int i = 0; i < 16; i++) {
            double a = i * 2 * Math.PI / 16;
            sparkles.add(new double[] {e.x(), e.y(), Math.cos(a) * 220, Math.sin(a) * 220, SPARKLE_LIFE * 0.5});
        }
    }

    /** A brazier changed: embers leaping up when lit, a burst of steam when doused. */
    void brazierChanged(WorldEvent.BrazierChanged e) {
        Brazier b = e.brazier();
        double x = b.centerX(), y = b.bottom() - 30;
        for (int i = 0; i < (e.lit() ? 16 : 20); i++) {
            double vx = (fx.nextDouble() - 0.5) * (e.lit() ? 120 : 200);
            double vy = -(60 + fx.nextDouble() * (e.lit() ? 220 : 120));
            addSmoke(x + (fx.nextDouble() - 0.5) * 20, y, vx, vy, 0.4 + fx.nextDouble() * 0.5,
                    e.lit() ? SMOKE_EMBER : SMOKE_STEAM);
        }
    }

    /** A gate moved: dust shaken from its lintel and foot. */
    void gateDust(Gate g) {
        for (int i = 0; i < 14; i++) {
            boolean top = i % 2 == 0;
            addSmoke(g.left() + fx.nextDouble() * g.width, top ? g.top() + 8 : g.bottom() - 4,
                    (fx.nextDouble() - 0.5) * 80, top ? 20 + fx.nextDouble() * 40 : -(10 + fx.nextDouble() * 40),
                    0.4 + fx.nextDouble() * 0.4, SMOKE_STEAM);
        }
    }

    private void addSmoke(double x, double y, double vx, double vy, double life, int kind) {
        Droplet d = new Droplet();
        d.smoke = true;
        d.kind = kind;
        d.x = x;
        d.y = y;
        d.vx = vx;
        d.vy = vy;
        d.life = d.maxLife = life;
        d.size = 1 + fx.nextInt(2);
        droplets.add(d);
    }

    /**
     * A lantern catching light: gold and white motes fountaining up out of its
     * cage and settling back.
     */
    void checkpointLit(Checkpoint cp) {
        double x = cp.standX, y = cp.groundY() - Renderer.LANTERN_FLAME_HEIGHT;
        for (int i = 0; i < 22; i++) {
            double a = -Math.PI / 2 + (fx.nextDouble() - 0.5) * 1.6;
            double sp = 80 + fx.nextDouble() * 170;
            sparkles.add(new double[] {x + (fx.nextDouble() - 0.5) * 8, y, Math.cos(a) * sp,
                    Math.sin(a) * sp, SPARKLE_LIFE * (0.7 + fx.nextDouble() * 0.6)});
        }
    }

    /**
     * The player left a pool: a burst of droplets thrown out of whichever
     * edge they crossed, scaled by how hard they were moving out of it, then
     * a dripping trail. Exits right after another (surface jitter) are skipped.
     */
    void waterExit(WorldEvent.WaterExited e, double r) {
        if (splashCooldown != 0) return;
        splashCooldown = SPLASH_COOLDOWN;

        double x = e.x(), y = e.y();
        double nx = e.nx(), ny = e.ny(); // outward normal
        double tx = -ny, ty = nx;        // along the edge
        double vx = e.vx(), vy = e.vy();

        // Power from speed out through the edge: the surface is judged against
        // the exit burst, a side against top swim speed.
        double outSpeed = Math.max(0, vx * nx + vy * ny);
        double maxOut = ny != 0 ? World.WATER_EXIT_JUMP_SPEED : World.WATER_SPEED;
        double power = Math.min(1.0, outSpeed / maxOut);
        double strength = 0.4 + 0.6 * power;
        double along = vx * tx + vy * ty; // carried along the edge

        int count = (int) (10 + 22 * strength);
        double base = Math.atan2(ny, nx);
        for (int i = 0; i < count; i++) {
            // Fan outward, mostly within ±60° of the edge's normal.
            double ang = base + (fx.nextDouble() - 0.5) * (Math.PI * 2 / 3);
            double speed = (180 + fx.nextDouble() * 320) * strength;
            double off = (fx.nextDouble() - 0.5) * r * 2; // spread along the edge
            addDroplet(x + tx * off, y + ty * off,
                    Math.cos(ang) * speed + tx * along * 0.35,
                    Math.sin(ang) * speed + ty * along * 0.35,
                    0.5 + fx.nextDouble() * 0.5, 2.5 + fx.nextDouble() * 4 * strength);
        }

        dripTime = DRIP_DURATION;
        dripAccum = 0;
    }

    private void addDroplet(double x, double y, double vx, double vy, double life, double size) {
        Droplet d = new Droplet();
        d.x = x; d.y = y; d.vx = vx; d.vy = vy;
        d.life = d.maxLife = life;
        d.size = size;
        droplets.add(d);
    }

    // ----------------------------------------------------------- update

    /** Age every effect by {@code dt}, and shed the ones that follow the player's state. */
    void update(World world, double dt, long frame) {
        updatePearl(world, dt);
        updateDash(world, dt);
        updateSlam(world, dt, frame);
        updateDroplets(world, dt);
    }

    /** The pickup sparkles, and the carried pearl easing after the orb. */
    private void updatePearl(World world, double dt) {
        for (Iterator<double[]> it = sparkles.iterator(); it.hasNext(); ) {
            double[] sp = it.next();
            sp[0] += sp[2] * dt;
            sp[1] += sp[3] * dt;
            sp[2] *= Math.max(0, 1 - 4 * dt);
            sp[3] = sp[3] * Math.max(0, 1 - 4 * dt) + 60 * dt; // slow, then drift down
            sp[4] -= dt;
            if (sp[4] <= 0) it.remove();
        }
        Player p = world.player;
        if (world.carryingPearl()) {
            double tx = p.x() - p.facing() * 30, ty = p.y() - 26;
            if (!carryInit) {
                carryX = tx;
                carryY = ty;
                carryInit = true;
            }
            double k = Math.min(1.0, 8.0 * dt);
            carryX += (tx - carryX) * k;
            carryY += (ty - carryY) * k;
        } else {
            carryInit = false;
        }
    }

    /** The dash's afterimages while it runs; age them. */
    private void updateDash(World world, double dt) {
        Player p = world.player;
        for (Iterator<double[]> it = ghosts.iterator(); it.hasNext(); ) {
            double[] gh = it.next();
            gh[2] -= dt;
            if (gh[2] <= 0) it.remove();
        }
        if (p.dashing() && !world.isDead()) {
            ghosts.add(new double[] {p.x(), p.y(), GHOST_LIFE});
            // A thin streak of wisps shed from the trailing edge.
            Droplet d = new Droplet();
            d.smoke = true;
            d.x = p.x() - p.facing() * p.radius();
            d.y = p.y() + (fx.nextDouble() - 0.5) * p.radius() * 1.4;
            d.vx = -p.facing() * 40;
            d.vy = -20 - fx.nextDouble() * 30;
            d.life = d.maxLife = 0.25 + fx.nextDouble() * 0.2;
            d.size = 1;
            droplets.add(d);
        }
    }

    /** The slam's vertical afterimage streak while it drives down; age the shockwaves. */
    private void updateSlam(World world, double dt, long frame) {
        Player p = world.player;
        if (p.slamming() && !world.isDead()) {
            // Denser while the boost is strong; thins out as it decays.
            if (p.slamBoost() > World.SLAM_SPEED * 0.25 || frame % 2 == 0) {
                ghosts.add(new double[] {p.x(), p.y(), GHOST_LIFE});
            }
        }
        for (Iterator<double[]> it = shocks.iterator(); it.hasNext(); ) {
            double[] sh = it.next();
            sh[2] -= dt;
            if (sh[2] <= 0) it.remove();
        }
    }

    /** Drips off a still-wet player, then advance every droplet and wisp. */
    private void updateDroplets(World world, double dt) {
        splashCooldown = Math.max(0, splashCooldown - dt);

        Player p = world.player;
        if (dripTime > 0) {
            dripTime = Math.max(0, dripTime - dt);
            if (p.inWater() || world.isDead()) {
                dripTime = 0;
            } else {
                dripAccum += dt * 30 * (dripTime / DRIP_DURATION); // tapers off
                while (dripAccum >= 1) {
                    dripAccum -= 1;
                    addDroplet(p.x() + (fx.nextDouble() - 0.5) * p.radius() * 1.6,
                            p.y() + p.radius() * 0.6,
                            p.vx() * 0.3 + (fx.nextDouble() - 0.5) * 40,
                            p.vy() * 0.2 + 40,
                            0.35 + fx.nextDouble() * 0.25, 2 + fx.nextDouble() * 2);
                }
            }
        }

        for (Iterator<Droplet> it = droplets.iterator(); it.hasNext(); ) {
            Droplet d = it.next();
            d.life -= dt;
            if (d.life <= 0) {
                it.remove();
                continue;
            }
            if (d.smoke) {
                double drag = Math.max(0, 1 - 6 * dt);
                d.vx *= drag;
                d.vy = d.vy * drag - 40 * dt; // curls gently upward
            } else {
                d.vy += SPLASH_GRAVITY * dt;
            }
            d.x += d.vx * dt;
            d.y += d.vy * dt;
        }
    }

    // ----------------------------------------------------------- drawing

    /** True when the carried pearl has a position to be drawn at. */
    boolean carryShown() {
        return carryInit;
    }

    double carryX() {
        return carryX;
    }

    double carryY() {
        return carryY;
    }

    /** Dash afterimages: translucent copies of the orb fading out behind it. */
    void drawGhosts(Graphics2D g, Player p) {
        double r = p.radius() / PX;
        for (double[] gh : ghosts) {
            double t = gh[2] / GHOST_LIFE; // 1 fresh -> 0 gone
            boolean fire = p.form() == Player.Form.FIRE;
            g.setColor(fire ? new Color(230, 110, 40, (int) (130 * t))
                            : new Color(60, 140, 196, (int) (130 * t)));
            blob(g, gh[0] / PX, gh[1] / PX, r * (0.6 + 0.4 * t), r * (0.45 + 0.4 * t));
        }
    }

    /**
     * Slam impact: a dotted line spreading out both ways along the floor from
     * the impact point, with a pale flash at its ends. Fainter in water.
     */
    void drawShocks(Graphics2D g) {
        for (double[] sh : shocks) {
            double t = 1 - sh[2] / SHOCK_LIFE;          // 0 fresh -> 1 gone
            boolean wet = sh[3] != 0;
            double reach = (wet ? 70 : 140) * Math.sqrt(t) / PX;
            int a = (int) ((wet ? 140 : 230) * (1 - t));
            int cx = gx(sh[0]), y = gx(sh[1]) - 1;
            int span = (int) Math.round(reach);
            g.setColor(new Color(30, 26, 44, a / 2));
            for (int dx = 0; dx <= span; dx += 2) {
                g.fillRect(cx + dx, y, 1, 1);
                g.fillRect(cx - dx, y, 1, 1);
            }
            g.setColor(wet ? new Color(196, 230, 246, a) : new Color(255, 255, 255, a));
            g.fillRect(cx + span, y - 1, 1, 2);
            g.fillRect(cx - span, y - 1, 1, 2);
        }
    }

    /** Splash droplets as tiny pale pixels, stretched when falling fast; smoke as dark specks. */
    void drawDroplets(Graphics2D g) {
        for (Droplet d : droplets) {
            if (d.smoke) {
                int a = (int) (200 * Math.min(1.0, d.life / d.maxLife * 1.5));
                int s = (int) d.size;
                Color c = switch (d.kind) {
                    case SMOKE_STEAM -> new Color(236, 236, 244, a);
                    case SMOKE_EMBER -> d.life / d.maxLife > 0.5 ? new Color(255, 214, 110, a) : new Color(228, 92, 26, a);
                    default -> new Color(26, 22, 38, a);
                };
                g.setColor(c);
                g.fillRect(gx(d.x), gx(d.y), s, s);
                continue;
            }
            int a = (int) (240 * Math.min(1.0, d.life / d.maxLife * 2));
            int s = d.size > 4.5 ? 2 : 1;
            int sy = s + (Math.abs(d.vy) > 500 ? 1 : 0);
            int x = gx(d.x), y = gx(d.y);
            g.setColor(new Color(196, 230, 246, a));
            g.fillRect(x, y, s, sy);
            g.setColor(new Color(255, 255, 255, a));
            g.fillRect(x, y, 1, 1);
        }
    }

    /** The sparkles thrown out by a pearl pickup: gold and white specks fading out. */
    void drawSparkles(Graphics2D g) {
        for (double[] sp : sparkles) {
            int a = (int) (255 * Math.min(1.0, sp[4] / SPARKLE_LIFE * 1.6));
            g.setColor(withAlpha(((int) (sp[0] + sp[1]) & 1) == 0 ? GOLD : Color.WHITE, a));
            g.fillRect(gx(sp[0]), gx(sp[1]), 1, 1);
        }
    }
}
