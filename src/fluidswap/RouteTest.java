package fluidswap;

import static fluidswap.CollisionTest.blocksBroken;
import static fluidswap.CollisionTest.count;
import static fluidswap.CollisionTest.step;

/**
 * The scripted routes through every real level, and the tests built on
 * them: each level can be beaten, each needs the mechanics it was built
 * around, and each pearl can be reached (but not by the main route).
 * Other suites replay these routes too (audio, checkpoints, ghosts). Run with:
 *   java -cp out fluidswap.RouteTest
 * Exits non-zero if any check fails.
 */
public final class RouteTest {

    private static int passed = 0;
    private static int failed = 0;
    private static final double DT = 1 / 60.0;

    /**
     * Called after every step of the scripted level routes, so other tests
     * (AudioTest) can watch a real playthrough. Does nothing by default.
     */
    static java.util.function.Consumer<World> afterRouteStep = w -> { };

    public static void main(String[] args) {
        testLevel1IsBeatable();
        testLevel1PearlNeedsADash();
        testLevel1StreamCarriesYouBack();
        testLevel2IsBeatable();
        testLevel2WhirlpoolNeedsDash();
        testLevel2RiverLaunch();
        testLevel2PearlRoute();
        testLevel3IsBeatable();
        testLevel3NeedsItsDashes();
        testLevel3PearlNeedsAnUnderwaterSlam();
        testLevel4IsBeatable();
        testLevel4NeedsTheRightForms();
        testLevel4PearlNeedsAMidAirSwitch();
        testLevel5IsBeatable();
        testLevel5NeedsEveryMechanic();
        testLevel5PearlRoute();
        testLevel6();
        testLevel7();
        testEveryLevelHasOnePearl();
        testMainRoutesSkipThePearl();

        System.out.println();
        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    // --- level 1 ----------------------------------------------------------

    /**
     * Drive level 1 (The Floating Pools) at 60 Hz: skip up the three stones,
     * thread the waterfall's beams, sink out of the top pool, fall between
     * the shaft's urchins and burst out of the catch pool to the flag.
     * With {@code getPearl} it first tries once for the pearl: burst out of
     * the top pool's left edge drifting left and (only if {@code dash}) dash
     * near the top of the rise, then go round again from wherever it lands.
     */
    static World playLevel1(boolean getPearl, boolean dash) {
        World w = Level.build(0);
        Player p = w.player;
        int phase = 0;
        boolean tried = false, dashed = false;
        for (int i = 0; i < 60 * 90 && !w.isFinished() && !w.isDead(); i++) {
            World.Input in = w.input();
            in.move(0);
            in.holdUp(false);
            in.holdDown(false);
            double x = p.x(), y = p.y();
            switch (phase) {
                // A: up off the bar to the spawn pool's right edge, and burst out.
                case 0 -> { in.holdUp(y > 1000 || x > 700); in.move(x < 740 || y < 930 ? 1 : 0);
                            if (!p.inWater()) phase = 1; }
                // The stones: up and right, over and over, to the ledge and the pool past it.
                case 1 -> { in.move(1); in.holdUp(true);
                            if (y > 1100) phase = 9;
                            if (p.onWaterfall()) phase = 2; }
                // B: right of the first beam, left of the second, up into the top pool.
                case 2 -> { double want = y > 560 ? 1915 : y > 400 ? 1825 : x;
                            in.move(Math.abs(x - want) < 5 ? 0 : x < want ? 1 : -1);
                            in.holdUp(true);
                            if (y < 330) phase = getPearl && !tried ? 10 : 3; }
                // C: along the top pool, sink out over the shaft, fall between the urchins.
                case 3 -> { in.move(x < 2115 ? 1 : 0); in.holdUp(y > 310);
                            if (x >= 2115 && Math.abs(p.vx()) < 30) phase = 4; }
                case 4 -> { in.holdDown(true); in.move(x < 2125 ? 1 : x > 2145 ? -1 : 0); if (y > 940) phase = 5; }
                // The catch pool, and out to the flag.
                case 5 -> { in.move(1); in.holdUp(x > 2300 || y > 1100); }
                // Fell into the stream: let it carry us back, and start over.
                case 9 -> { in.move(x > 760 ? -1 : 0); if (x < 760) phase = 0; }
                // The pearl: burst out of the left edge, dash near the top of the rise.
                case 10 -> { tried = true; in.holdUp(y > 320 || x < 1755); in.move(x > 1750 || y < 275 ? -1 : 0);
                             if (!p.inWater() && !p.onWaterfall() && y < 240) phase = 11; }
                case 11 -> { in.move(dashed && !p.dashing() || !dash && p.vy() > 0 ? 0 : -1);
                             if (dash && !dashed && p.vy() > -80) { in.pressDash(); dashed = true; }
                             if (p.inWater() || p.onGround()) phase = y > 1100 ? 9 : 1; }
                default -> { }
            }
            step(w, DT);
            afterRouteStep.accept(w);
        }
        return w;
    }

    private static void testLevel1IsBeatable() {
        World w = playLevel1(false, true);
        check("scripted route completes level 1 in " + round(w.levelTime()) + "s (dead=" + w.isDead() + ", at "
                + round(w.player.x()) + "," + round(w.player.y()) + ")", w.isFinished());
        check("level 1's route lights the lantern by the waterfall",
                count(w, WorldEvent.CheckpointReached.class) == 1);
    }

    private static void testLevel1PearlNeedsADash() {
        World w = playLevel1(true, true);
        check("level 1: burst + dash reaches the pearl and carries it to the flag", w.isFinished() && w.carryingPearl());
        World nd = playLevel1(true, false);
        check("level 1: the same burst without the dash misses the pearl (and still finishes)",
                nd.isFinished() && !nd.carryingPearl());
    }

    /** A missed stone isn't a death: the stream carries an idle player home. */
    private static void testLevel1StreamCarriesYouBack() {
        World w = Level.build(0);
        w.player.setX(1340);
        w.player.setY(1000);
        for (int i = 0; i < 60 * 8; i++) step(w, DT);
        check("level 1: the stream under the stones carries you back to the spawn pool (at "
                + round(w.player.x()) + ")", !w.isDead() && w.player.x() < 780);
    }

    // --- level 2 ----------------------------------------------------------

    /**
     * Drive level 2 (The Undertow) at the game's 60 Hz tick: weave through the
     * rapids, let the fast river fling you over the gap, dash out of the
     * whirlpool as it sweeps you past the hole, dash up the backflow, then
     * ride the geyser to the flag. With {@code dash} false the whirlpool
     * keeps you.
     */
    static World playLevel2(boolean dash, double seconds) {
        return playLevel2(dash, false, seconds);
    }

    /**
     * As above; with {@code getPearl} the route detours into the roof alcove
     * for the hidden pearl: once past the hole, hold up and right and let the
     * backflow carry you back under it, then dive out and carry on.
     */
    static World playLevel2(boolean dash, boolean getPearl, double seconds) {
        World w = Level.build(1);
        Player p = w.player;
        double far = 0; // furthest x reached, so backing off doesn't undo progress
        int alcove = 0; // 0 not yet, 1 rising into it, 2 leaving it, 3 done
        for (int i = 0; i < seconds * 60 && !w.isFinished() && !w.isDead(); i++) {
            World.Input in = w.input();
            in.move(0);
            in.holdUp(false);
            in.holdDown(false);
            double x = p.x(), y = p.y();
            far = Math.max(far, x);
            if (getPearl && alcove == 0 && far >= 3650 && x < 3760) alcove = 1;
            if (alcove == 1) {
                in.move(1);                                   // past the hole: drift back under it
                in.holdUp(true);
                if (w.carryingPearl()) alcove = 2;
            } else if (alcove == 2) {
                in.holdDown(true);                            // back down into the backflow
                if (y > 1020) alcove = 3;
            } else if (!p.inWater() && far < 2300) {
                in.move(1);                                   // into the rapids; over the gap
            } else if (far < 1040) {
                double want = x < 800 ? 975 : 845;            // under one baffle, over the next
                in.holdUp(y > want + 10);
                in.holdDown(y < want - 10);
            } else if (far < 2300) {
                in.move(1);                                   // the fast water: up and right, and out
                in.holdUp(true);
            } else if (far < 3110) {
                in.move(1);                                   // the whirlpool: dash as the hole comes by
                if (x < 2900) {
                    in.holdUp(y > 900);
                    in.holdDown(y < 860);
                } else {
                    in.holdUp(true);
                    if (dash && x > 3000 && y > 1052 && y < 1128) in.pressDash();
                }
            } else if (far < 3700) {
                double want = far < 3370 ? 1040 : far < 3570 ? 1140 : 1060;
                in.move(1);                                   // backflow: line up, then dash upstream
                if (Math.abs(y - want) > 14) {
                    in.holdUp(y > want);
                    in.holdDown(y < want);
                } else if (dash) {
                    in.pressDash();
                }
            } else {
                in.move(1);                                   // the geyser, and the flag
                in.holdUp(true);
                if (x < 3780) in.pressDash();
            }
            step(w, DT);
            afterRouteStep.accept(w);
        }
        return w;
    }

    private static void testLevel2IsBeatable() {
        World w = playLevel2(true, 60);
        check("scripted route completes level 2 in " + round(w.levelTime()) + "s (dead=" + w.isDead() + ", at "
                + round(w.player.x()) + "," + round(w.player.y()) + ")", w.isFinished());
    }

    private static void testLevel2WhirlpoolNeedsDash() {
        World w = playLevel2(false, 60);
        check("level 2's whirlpool can't be left without dashing, and doesn't kill (at "
                + round(w.player.x()) + ")", !w.isFinished() && !w.isDead() && w.player.x() < 3100);
        // Left alone, it carries you all the way round its pillar.
        World idle = Level.build(1);
        idle.player.setX(2700);
        idle.player.setY(880);
        boolean right = false, under = false, round = false;
        for (int i = 0; i < 60 * 8; i++) {
            step(idle, DT);
            double x = idle.player.x(), y = idle.player.y();
            right |= x > 2900;
            under |= right && y > 1200 && x < 2800;
            round |= under && y < 960 && x > 2620;
        }
        check("level 2's whirlpool carries an idle player right round", round);
    }

    /** Swimming off the end of the fast water flings you across; a still-water burst falls short. */
    private static void testLevel2RiverLaunch() {
        World w = Level.build(1);
        w.player.setX(1250);
        w.player.setY(790);
        while (w.player.y() < 1300 && w.levelTime() < 5 && !(w.player.onGround() && w.player.x() > 2100)) {
            w.input().move(1);
            w.input().holdUp(true);
            step(w, DT);
        }
        check("level 2: the river's speed carries a burst over the gap", w.player.onGround() && w.player.x() > 2140);
        World still = new World(new Player(1250, 790, 20));
        still.addWater(new Water(1160, 760, 640, 280));
        while (still.player.y() < 780 + 60 && still.levelTime() < 5) {
            still.input().move(1);
            still.input().holdUp(true);
            step(still, DT);
        }
        check("the same burst out of still water falls short (at " + round(still.player.x()) + ")",
                still.player.x() < 2140);
    }

    private static void testLevel2PearlRoute() {
        World w = playLevel2(true, true, 90);
        check("level 2: dashing past the alcove and drifting back up into it gets the pearl to the flag",
                w.isFinished() && w.carryingPearl());
    }

    // --- level 3 ----------------------------------------------------------

    /**
     * Drive level 3 (The Sunken Stair) at the game's 60 Hz tick: jump + dash
     * the gap, crash through the tower, swim the cistern, dash through the
     * needle's eye, then dash from curtain to curtain down to the flag. The
     * first dash or the curtains' can be withheld to show they're needed.
     */
    static World playLevel3(boolean dashGap, boolean dashCurtains) {
        return playLevel3(dashGap, dashCurtains, false, true);
    }

    /**
     * As above; with {@code getPearl} the route detours for the hidden pearl:
     * line up over the cracked tile between the cistern urchins, dive, slam
     * (only if {@code slam}) and swim back up out of the pocket.
     */
    static World playLevel3(boolean dashGap, boolean dashCurtains, boolean getPearl, boolean slam) {
        World w = Level.build(2);
        Player p = w.player;
        int phase = 0;
        double phaseTime = 0;
        boolean dashed = false;
        for (int i = 0; i < 60 * 60 && !w.isFinished() && !w.isDead(); i++) {
            phaseTime += DT;
            int prev = phase;
            World.Input in = w.input();
            in.move(0);
            in.holdUp(false);
            in.holdDown(false);
            double x = p.x(), y = p.y();
            switch (phase) {
                // A: jump and dash the gap.
                case 0 -> { in.move(1); if (x >= 545 && p.onGround()) { in.pressJump(); phase = 1; } }
                case 1 -> { in.move(1);
                            if (dashGap && !dashed && phaseTime > 0.15 && p.vy() > -60) { in.pressDash(); dashed = true; }
                            if (p.onGround() && x > 840) phase = 2; }
                // B: onto the first lid's left half, jump, slam through three.
                case 2 -> { in.move(1); if (x >= 1105) phase = 3; }
                case 3 -> { if (p.onGround() && Math.abs(p.vx()) < 1) { in.pressJump(); phase = 4; } }
                case 4 -> { if (phaseTime > 0.15) { in.pressSlam(); phase = 5; } }
                // The fourth floor: over to its cracked half if need be, and again.
                case 5 -> { if (p.inWater()) phase = 6;
                            else if (p.onGround() && y > 850) {
                                if (x > 1155) in.move(-1);
                                else if (Math.abs(p.vx()) < 1) { in.pressJump(); phase = 4; }
                            } }
                // C: down under the wall, over the urchins, out onto the ledge.
                case 6 -> { if (y < 1170) in.holdDown(true); else in.move(1);
                            in.holdUp(y > 1200);
                            if (x > 1380) phase = getPearl ? 20 : 7; }
                case 7 -> { in.move(1); in.holdUp(y > 1200 || x > 1800);
                            if (p.onGround() && x > 1900) phase = 8; }
                // D: jump off the ledge's end and dash through the window at the peak.
                case 8 -> { in.move(1); if (x >= 2150 && p.onGround()) { in.pressJump(); phase = 9; dashed = false; } }
                case 9 -> { in.move(1);
                            if (!dashed && phaseTime > 0.15 && p.vy() > -40) { in.pressDash(); dashed = true; }
                            if (p.onGround() && x > 2510) phase = 10; }
                // E: jump to the first curtain, then dash from each to the next.
                case 10 -> { in.move(1); if (x >= 2690 && p.onGround()) { in.pressJump(); phase = 11; } }
                case 11 -> { in.move(1); in.holdUp(p.onWaterfall());
                             if (dashCurtains && !p.onWaterfall() && phaseTime > 0.1 && x > 2890) in.pressDash(); }
                // The pearl: line up over the cracked tile between the urchins, dive, slam.
                case 20 -> { in.move(x < 1675 ? 1 : 0); in.holdUp(y > 1200);
                             if (x >= 1672 && Math.abs(p.vx()) < 30) phase = 21; }
                case 21 -> { in.move(x < 1677 ? 1 : x > 1683 ? -1 : 0); in.holdDown(true);
                             if (y >= 1240) { if (slam) in.pressSlam(); phase = 22; } }
                case 22 -> { in.holdDown(true); if (w.carryingPearl() || phaseTime > 2) phase = 23; }
                // Back up out of the pocket, then on along the usual route.
                case 23 -> { in.holdUp(true); if (y < 1200) phase = 7; }
                default -> { }
            }
            if (phase != prev) phaseTime = 0;
            step(w, DT);
            afterRouteStep.accept(w);
        }
        return w;
    }

    private static void testLevel3IsBeatable() {
        World w = playLevel3(true, true);
        check("scripted route completes level 3 in " + round(w.levelTime()) + "s (dead=" + w.isDead() + ", at "
                + round(w.player.x()) + "," + round(w.player.y()) + ")", w.isFinished());
        check("the route smashed the tower's four floors", blocksBroken(w) == 4);
        check("...with one slam, down the left side", count(w, WorldEvent.SlamStarted.class) == 1);
        check("level 3's route lights both lanterns", count(w, WorldEvent.CheckpointReached.class) == 2);
    }

    private static void testLevel3NeedsItsDashes() {
        check("level 3's first gap can't be cleared without a dash", playLevel3(false, true).isDead());
        World nc = playLevel3(true, false);
        check("level 3's curtains can't be crossed without a dash (at " + round(nc.player.x()) + ")",
                nc.isDead() && nc.player.x() < 3220);
        // The needle's eye: no plain jump, from anywhere on the ledge, gets through.
        boolean through = false;
        for (double x = 2000; x <= 2179; x += 1) {
            World w = Level.build(2);
            w.player.setX(x);
            w.player.setY(940);
            step(w, DT);
            w.input().pressJump();
            for (int i = 0; i < 120 && !w.isDead(); i++) {
                w.input().move(1);
                step(w, DT);
            }
            through |= w.player.x() > 2420 && w.player.y() < 1000;
        }
        check("level 3: no plain jump gets through the needle's eye", !through);
    }

    private static void testLevel3PearlNeedsAnUnderwaterSlam() {
        World w = playLevel3(true, true, true, true);
        check("level 3: slamming the cracked tile between the urchins gets the pearl to the flag",
                w.isFinished() && w.carryingPearl() && blocksBroken(w) == 5);
        World ns = playLevel3(true, true, true, false);
        check("level 3: diving onto the tile without slamming doesn't break it",
                ns.isFinished() && !ns.carryingPearl() && blocksBroken(ns) == 4);
    }

    // --- level 4 ----------------------------------------------------------

    /**
     * Drive level 4 (The Tempered Vault) with a scripted route: swim the lava
     * pit, fall down the layered shaft, hop the stepping pools, burst up the
     * tower, switching form for each. With {@code switchForms} false the
     * player never toggles, so the first pit must kill.
     */
    static World playLevel4(boolean switchForms) {
        return playLevel4(switchForms, false, true);
    }

    /**
     * As above; with {@code getPearl} the route detours for the hidden pearl
     * in the bell over the second lava pool: burst straight up and (only if
     * {@code midAirSwitch}) become the water ball on the way, then sink back
     * out, switch again and carry on.
     */
    static World playLevel4(boolean switchForms, boolean getPearl, boolean midAirSwitch) {
        World w = Level.build(3);
        Player p = w.player;
        int phase = 0;
        for (int i = 0; i < 60 * 90 && !w.isFinished() && !w.isDead(); i++) {
            World.Input in = w.input();
            in.move(0);
            in.holdUp(false);
            in.holdDown(false);
            double x = p.x(), y = p.y();
            boolean fire = p.form() == Player.Form.FIRE;
            boolean wantFire = fire;
            boolean clear = !w.formSwitchUnsafe(); // out of every liquid: safe to switch
            switch (phase) {
                // A: fireball, swim the pit, burst out onto ledge B; water ball, off its end.
                case 0 -> { wantFire = true; in.move(1); if (x >= 520) phase = 1; }
                case 1 -> { in.move(1); in.holdUp(true); if (p.onGround() && x >= 990) phase = 2; }
                case 2 -> { wantFire = false; in.move(1); if (p.inWater()) phase = 3; }
                // B: sink through the layers, switching in the air under each.
                case 3 -> { in.holdDown(p.inWater()); in.move(x < 1270 ? 1 : x > 1290 ? -1 : 0);
                            if (clear) wantFire = y > 780 && y < 980;
                            if (y > 1420) phase = 4; }
                case 4 -> { in.move(1); in.holdUp(x > 1440);
                            if (p.onGround() && x > 1560) phase = 5; }
                // C: along ledge C, then burst from pool to pool, switching in between.
                case 5 -> { wantFire = true; in.move(1);
                            if (x >= 1750 && p.onGround()) { in.pressJump(); phase = 6; } }
                case 6 -> { boolean deep = p.inWater() && y > 1290 - (x - 1910) * 50 / 330;
                            double along = (x - 1910) % 330;  // how far along its 180 px pool
                            in.move(deep && along > 90 ? 0 : 1);  // surface before leaving,
                            in.holdUp(!p.inWater() || deep || along > 90); // and not too early
                            if (clear) wantFire = x < 2100 || x > 2430 && x < 2760;
                            if (getPearl && !w.carryingPearl() && x > 2570 && p.inWater() && fire) phase = 30;
                            if (p.onGround() && x > 3200) phase = 7; }
                // D: water ball into the tower's foot, then straight up it.
                case 7 -> { wantFire = false; in.move(1); if (p.inWater() && x > 3470) phase = 8; }
                case 8 -> { in.holdUp(true); in.move(y < 305 ? 1 : 0);
                            if (clear) wantFire = y < 1040 && y > 700; }
                // The pearl: under the bell, up out of the lava, switch, in, and back.
                case 30 -> { in.move(x < 2655 ? 1 : x > 2665 ? -1 : 0); in.holdUp(y > 1230);
                             if (Math.abs(x - 2660) < 12 && Math.abs(p.vx()) < 40) phase = 31; }
                case 31 -> { in.holdUp(true); in.move(x < 2655 ? 1 : x > 2665 ? -1 : 0);
                             if (clear && midAirSwitch && y < 1120) wantFire = false;
                             if (w.carryingPearl()) phase = 32; }
                case 32 -> { in.holdDown(true); if (clear && y > 980) { wantFire = true; phase = 6; } }
                default -> { }
            }
            if (switchForms && wantFire != fire) in.pressForm();
            step(w, DT);
            afterRouteStep.accept(w);
        }
        return w;
    }

    private static void testLevel4IsBeatable() {
        World w = playLevel4(true);
        check("scripted route completes level 4 in " + round(w.levelTime()) + "s (dead=" + w.isDead() + ", at "
                + round(w.player.x()) + "," + round(w.player.y()) + ")", w.isFinished());
        check("the route toggled the form ten times (" + count(w, WorldEvent.FormSwitched.class) + ")",
                count(w, WorldEvent.FormSwitched.class) == 10);
        check("level 4's route lights both lanterns", count(w, WorldEvent.CheckpointReached.class) == 2);
    }

    private static void testLevel4NeedsTheRightForms() {
        World w = playLevel4(false);
        check("level 4's first lava pit kills the water ball",
                w.isDead() && w.deathCause() == World.DeathCause.BOILED && w.player.x() < 980);
        // The shaft and the tower: hold one form and the next layer kills you.
        World shaft = Level.build(3);
        shaft.player.setX(1280);
        shaft.player.setY(600);
        while (!shaft.isDead() && shaft.levelTime() < 10) {
            shaft.input().holdDown(true);
            step(shaft, DT);
        }
        check("level 4's shaft boils a water ball that never switches",
                shaft.isDead() && shaft.deathCause() == World.DeathCause.BOILED);
        World tower = Level.build(3);
        tower.player.setX(3500);
        tower.player.setY(1100);
        while (!tower.isDead() && tower.levelTime() < 10) {
            tower.input().holdUp(true);
            step(tower, DT);
        }
        check("level 4's tower boils a water ball that never switches",
                tower.isDead() && tower.deathCause() == World.DeathCause.BOILED);
    }

    private static void testLevel4PearlNeedsAMidAirSwitch() {
        World w = playLevel4(true, true, true);
        check("level 4: switching on the way up into the bell and back down gets the pearl to the flag",
                w.isFinished() && w.carryingPearl());
        World ns = playLevel4(true, true, false);
        check("level 4: bursting into the bell as the fireball is doused",
                ns.isDead() && ns.deathCause() == World.DeathCause.DOUSED);
    }

    // --- level 5 ----------------------------------------------------------

    /**
     * Scripted route through level 5 (The Crucible) at 60 Hz. {@code switches}:
     * how many times the route may use E (it needs 4, or 6 for the pearl);
     * {@code dash}: dash up the lava backflow; {@code getPearl}: detour
     * through the cracked tile under the still lava.
     */
    static World playLevel5(int switches, boolean dash, boolean getPearl) {
        World w = Level.build(4);
        Player p = w.player;
        double far = 0;
        int phase = 0;     // see the comments below
        int timer = 0;
        for (int i = 0; i < 90 * 60 && !w.isFinished() && !w.isDead(); i++) {
            World.Input in = w.input();
            in.move(0);
            in.holdUp(false);
            in.holdDown(false);
            far = Math.max(far, p.x());
            double x = p.x(), y = p.y();
            boolean fire = p.form() == Player.Form.FIRE;
            boolean wantFire = fire;
            double overTile = Math.abs(x - 2690) < 6 ? 0 : x < 2690 ? 1 : -1;
            if (phase == 0) {
                // A: become the fireball, walk onto the middle of the lid.
                wantFire = true;
                if (x < 676) in.move(1);
                else if (p.onGround() && Math.abs(p.vx()) < 1) { in.pressJump(); phase = 1; timer = 0; }
            } else if (phase == 1) {
                // Jump, then slam through both lids.
                if (++timer == 12) in.pressSlam();
                if (y > 1040) phase = 2;
            } else if (phase == 2) {
                // B: line up with the next gap, then dash upstream.
                double want = far < 1300 ? 1070 : far < 1560 ? 1165 : 1120;
                in.move(1);
                if (Math.abs(y - want) > 10) {
                    in.holdUp(y > want);
                    in.holdDown(y < want);
                } else if (dash) {
                    in.pressDash();
                }
                if (x > 1820) phase = 3;
            } else if (phase == 3) {
                // C: up the geyser, switch in the air, catch the curtain.
                in.holdUp(true);
                if (!p.inWater() && y < 540) {
                    in.move(1);
                    if (y < 480) wantFire = false;
                }
                if (p.onWaterfall()) phase = 4;
            } else if (phase == 4) {
                // Climb it, and off onto ledge D.
                in.holdUp(true);
                in.move(y < 235 ? 1 : 0);
                if (p.onGround()) phase = 5;
            } else if (phase == 5) {
                // D: jump into the lock and slam through its floor...
                in.move(1);
                if (p.onGround() && x > 2330) in.pressJump();
                if (x > 2430) phase = 6;
            } else if (phase == 6) {
                // ...and become the fireball on the way down to the lava.
                in.move(x > 2470 ? -1 : 0);
                if (y < 400 && p.slamReady()) in.pressSlam();
                if (y > 450) wantFire = true;
                if (y > 870) phase = getPearl ? 10 : 7;
            } else if (phase == 7) {
                // E: down the river under its roof, and out at full speed.
                in.move(1);
                in.holdUp(true);
                if (!p.inWater() && x > 3200) {
                    if (!w.formSwitchUnsafe()) wantFire = false;
                    if (x > 3500) phase = 8;
                }
            } else if (phase == 8) {
                in.move(1);                    // through the waterfall, to the flag
                in.holdUp(p.onWaterfall());
            } else if (phase == 10) {
                // Pearl: settle over the cracked tile, rise a little and slam.
                in.move(overTile);
                in.holdDown(true);
                if (p.onGround() && Math.abs(x - 2690) < 10) { phase = 11; timer = 0; }
            } else if (phase == 11) {
                in.move(overTile);
                if (++timer < 10) in.holdUp(true);
                else if (timer == 10) in.pressSlam();
                if (y > 1120 && !p.inWater()) phase = 12; // fell out through the tile
            } else {
                // Water ball for the pocket; out of it, fireball for the lava.
                in.move(overTile);
                boolean overPocket = y > 1120 && !p.inWater();
                if (overPocket && !w.carryingPearl()) wantFire = false;
                if (overPocket && w.carryingPearl() && p.vy() < 0 && y < 1215) wantFire = true;
                in.holdUp(w.carryingPearl());
                in.holdDown(!w.carryingPearl());
                if (w.carryingPearl() && fire && p.inWater() && y < 1090) phase = 7;
            }
            if (wantFire != fire && count(w, WorldEvent.FormSwitched.class) < switches) in.pressForm();
            step(w, DT);
            afterRouteStep.accept(w);
        }
        return w;
    }

    private static void testLevel5IsBeatable() {
        World w = playLevel5(4, true, false);
        check("scripted route completes level 5 in " + round(w.levelTime()) + "s (dead=" + w.isDead() + ", at "
                + round(w.player.x()) + "," + round(w.player.y()) + ")", w.isFinished());
        check("the level 5 route smashed both lids and the lock's floor", blocksBroken(w) == 3);
        check("...with two slams", count(w, WorldEvent.SlamStarted.class) == 2);
        check("the level 5 route switched forms 4 times (" + count(w, WorldEvent.FormSwitched.class) + ")",
                count(w, WorldEvent.FormSwitched.class) == 4);
    }

    private static void testLevel5NeedsEveryMechanic() {
        World noForms = playLevel5(0, true, false);
        check("level 5's lids drop the water ball into lava", noForms.isDead()
                && noForms.deathCause() == World.DeathCause.BOILED && noForms.player.x() < 800);
        World fireCurtain = playLevel5(1, true, false);
        check("level 5's curtain douses a fireball flung off the geyser (at " + round(fireCurtain.player.x()) + ")",
                fireCurtain.isDead() && fireCurtain.deathCause() == World.DeathCause.DOUSED
                        && fireCurtain.player.x() > 1960 && fireCurtain.player.x() < 2200);
        World waterLock = playLevel5(2, true, false);
        check("level 5's steam lock boils a water ball that doesn't switch on the way down", waterLock.isDead()
                && waterLock.deathCause() == World.DeathCause.BOILED && waterLock.player.x() > 2360);
        World fireLeap = playLevel5(3, true, false);
        check("level 5's last waterfall douses the fireball (at " + round(fireLeap.player.x()) + ")",
                fireLeap.isDead() && fireLeap.deathCause() == World.DeathCause.DOUSED && fireLeap.player.x() > 3600);
        World noDash = playLevel5(4, false, false);
        check("level 5's lava backflow can't be swum without dashing (at "
                + round(noDash.player.x()) + ")", !noDash.isFinished() && noDash.player.x() < 1100);
    }

    private static void testLevel5PearlRoute() {
        World w = playLevel5(6, true, true);
        check("level 5's pearl route reaches the flag with the pearl (dead=" + w.isDead() + ", at "
                + round(w.player.x()) + "," + round(w.player.y()) + ")",
                w.isFinished() && w.carryingPearl());
        check("the pearl route smashed the tile too", blocksBroken(w) == 4);
        check("the pearl route switched forms 6 times (" + count(w, WorldEvent.FormSwitched.class) + ")",
                count(w, WorldEvent.FormSwitched.class) == 6);
        World noFallSwitch = playLevel5(3, true, true);
        check("level 5's pocket douses a fireball that doesn't switch on the way down",
                noFallSwitch.isDead() && noFallSwitch.deathCause() == World.DeathCause.DOUSED
                        && noFallSwitch.player.y() > 1200);
        World noRiseSwitch = playLevel5(4, true, true);
        check("level 5's still lava boils a water ball that doesn't switch on the way up",
                noRiseSwitch.isDead() && noRiseSwitch.deathCause() == World.DeathCause.BOILED
                        && noRiseSwitch.player.y() > 1080);
    }

    // --- level 6 ----------------------------------------------------------

    private static void testLevel6() {
        World w = playLevel6(true, true, false);
        check("scripted route completes level 6 in " + Math.round(w.levelTime() * 100) / 100.0 + "s (at "
                + Math.round(w.player.x()) + "," + Math.round(w.player.y()) + ")", w.isFinished() && w.deaths() == 0);
        check("it lights three braziers and douses one", count(w, WorldEvent.BrazierChanged.class) == 4);
        check("it pops four wisps", count(w, WorldEvent.WispPopped.class) == 4);
        check("it lights the three lanterns", count(w, WorldEvent.CheckpointReached.class) == 3);
        check("the main route doesn't take the pearl", !w.carryingPearl());

        World noForms = playLevel6(false, true, false);
        check("without switching forms the first gate stays shut (stuck at x="
                + Math.round(noForms.player.x()) + ")", !noForms.isFinished() && noForms.player.x() < 800);
        World noSlam = playLevel6(true, false, false);
        check("without slamming the wisps the first void can't be crossed",
                noSlam.isDead() && noSlam.player.x() < 2400);
        World pearl = playLevel6(true, true, true);
        check("popping the patrolling wisp at the top of its path reaches the pearl",
                pearl.isFinished() && pearl.carryingPearl());
        double keep = pearlBeat;
        pearlBeat = keep + 1.2; // half a period out: the wisp is at the bottom
        World offBeat = playLevel6(true, true, true);
        pearlBeat = keep;
        check("popping it at the bottom of its path doesn't", !offBeat.carryingPearl());
    }

    /** Print the bot's progress (for tuning). */
    static boolean trace = false;

    /**
     * For the pearl: jump off ledge C when the world clock is this many
     * seconds past a multiple of the patrolling wisp's 2.4 s period, so the
     * route meets it at the top of its path.
     */
    static double pearlBeat = 1.2;

    /**
     * Scripted route through level 6 (The Ember Gallery) at 60 Hz.
     * {@code useForms}: switch forms at the braziers (without it the gates
     * stay shut); {@code slam}: slam onto the wisps (without it the voids
     * can't be crossed); {@code getPearl}: time the patrolling wisp's pop at
     * the top of its path for the pearl above it.
     */
    static World playLevel6(boolean useForms, boolean slam, boolean getPearl) {
        World w = Level.build(5);
        Player p = w.player;
        int phase = 0, timer = 0;
        int lastPhase = -1;
        for (int i = 0; i < 90 * 60 && !w.isFinished() && !w.isDead(); i++) {
            World.Input in = w.input();
            in.move(0);
            in.holdUp(false);
            in.holdDown(false);
            double x = p.x(), y = p.y();
            boolean fire = p.form() == Player.Form.FIRE;
            switch (phase) {
                case 0 -> { // A: become the fireball, light brazier a, through the gate, into the lava
                    if (useForms && !fire) in.pressForm();
                    in.move(1);
                    if (p.inWater() && x > 1000) phase = 1;
                }
                case 1 -> { // swim the lava pit, burst out onto ledge B
                    in.move(1);
                    in.holdUp(true);
                    if (p.onGround() && x > 1490) phase = 2;
                }
                case 2 -> { // B: water ball, douse brazier b, through the gate
                    if (useForms && fire && p.onGround()) in.pressForm();
                    in.move(1);
                    if (p.onGround() && x >= 1970) { in.pressJump(); phase = 3; timer = 0; }
                }
                case 3 -> { if (wispHop(w, in, 0, slam, 2400)) phase = 4; } // C: slam the wisp, bounce, dash
                case 4 -> { // ledge C to the wide void's edge (for the pearl, wait for the wisp's beat)
                    in.move(x < 2775 ? 1 : 0);
                    boolean onBeat = !getPearl
                            || Math.floorMod(Math.round((w.levelTime() - pearlBeat) * 60), 144) == 0;
                    if (p.onGround() && x >= 2775 && onBeat) { in.pressJump(); phase = 5; }
                }
                case 5 -> { if (wispHop(w, in, 1, slam, 0)) phase = 6; }
                case 6 -> { if (wispHop(w, in, 2, slam, 3440, getPearl)) phase = 9; }
                case 9 -> { // ledge D: fireball, light the first 'e' brazier, jump at the wisp
                    if (useForms && !fire && p.onGround()) in.pressForm();
                    in.move(x < 3790 ? 1 : 0);
                    if (p.onGround() && x >= 3790 && Math.abs(p.vx()) < 30) { in.pressJump(); phase = 10; timer = 0; }
                }
                case 10 -> { // slam onto the wisp, bounce up to the shelf
                    timer++;
                    in.move(x < 3878 ? 1 : x > 3884 ? -1 : 0);
                    if (slam && timer > 10 && p.vy() > -200 && !p.slamming() && count(w, WorldEvent.WispPopped.class) < 4
                            && y < 900) in.pressSlam();
                    if (count(w, WorldEvent.WispPopped.class) >= (slam ? 4 : 99)) phase = 11;
                    if (p.onGround() && timer > 30) phase = 9;
                }
                case 11 -> { // drift onto the shelf, light the second brazier
                    in.move(1);
                    if (p.onGround() && y < 800) phase = 12;
                }
                default -> in.move(1); // off the shelf, through the gate, to the flag
            }
            if (trace && phase != lastPhase) {
                System.out.printf("  t=%.2f phase %d at (%.0f, %.0f)%n", w.levelTime(), phase, x, y);
                lastPhase = phase;
            }
            step(w, DT);
            afterRouteStep.accept(w);
        }
        if (trace) System.out.printf("  end t=%.2f at (%.0f, %.0f) dead=%s finished=%s%n",
                w.levelTime(), p.x(), p.y(), w.isDead(), w.isFinished());
        return w;
    }

    /**
     * One hop: steer to above wisp {@code index} and slam onto it; once it
     * has popped, steer right and dash near the top of the bounce. True once
     * this wisp has been popped and the player is past it (on the ground
     * beyond {@code landX}, or with landX 0, once the bounce's dash is spent).
     */
    private static boolean wispHop(World w, World.Input in, int index, boolean slam, double landX) {
        return wispHop(w, in, index, slam, landX, false);
    }

    /** As above; {@code straightUp}: rise straight off the bounce before steering on (the pearl). */
    private static boolean wispHop(World w, World.Input in, int index, boolean slam, double landX,
                                   boolean straightUp) {
        Player p = w.player;
        Wisp target = w.wisps().get(index);
        if (count(w, WorldEvent.WispPopped.class) <= index) {
            double dx = target.x() - p.x();
            in.move(Math.abs(dx) < 6 ? 0 : dx > 0 ? 1 : -1);
            if (slam && !p.slamming() && p.slamReady() && Math.abs(dx) < 34 && p.y() < target.y() - 40
                    && p.vy() > -300) {
                in.pressSlam();
            }
            return false;
        }
        if (straightUp && p.vy() < -40) return false; // hold still and rise
        in.move(1);
        if (p.vy() > -120 && p.dashReady() && !p.dashing()) in.pressDash();
        if (landX == 0) return !p.dashReady() && !p.dashing(); // chained: on once the dash is spent
        return p.onGround() && p.x() >= landX;
    }

    // --- level 7 ----------------------------------------------------------

    private static void testLevel7() {
        World w = playLevel7(true, true, false);
        check("scripted route completes level 7 in " + Math.round(w.levelTime() * 100) / 100.0 + "s (at "
                + Math.round(w.player.x()) + "," + Math.round(w.player.y()) + ")", w.isFinished() && w.deaths() == 0);
        check("it lights two braziers and douses one", count(w, WorldEvent.BrazierChanged.class) == 3);
        check("it pops the river's two wisps", count(w, WorldEvent.WispPopped.class) == 2);
        check("it lights the three lanterns", count(w, WorldEvent.CheckpointReached.class) == 3);
        check("the main route doesn't take the pearl", !w.carryingPearl());
        check("the route beats silver (par " + w.par() + "s)",
                Settings.medal(w.levelTime(), w.par()).compareTo(Settings.Medal.SILVER) >= 0);

        World noForms = playLevel7(false, true, false);
        check("without switching forms the water ball boils in the basin",
                noForms.isDead() && noForms.deathCause() == World.DeathCause.BOILED && noForms.player.x() < 900);
        World noSlam = playLevel7(true, false, false);
        check("without slamming the wisps the river can't be crossed",
                !noSlam.isFinished() && noSlam.player.x() < 2540);
        World pearl = playLevel7(true, true, true);
        check("bouncing off the wisp over the vault's roof gets the pearl to the flag",
                pearl.isFinished() && pearl.carryingPearl() && pearl.deaths() == 0);

        // The pearl: a plain jump from the vault's roof peaks short of it.
        World roof = Level.build(6);
        roof.player.setX(3700);
        roof.player.setY(860);
        step(roof, DT);
        double topY = roof.player.top();
        roof.input().pressJump();
        for (int i = 0; i < 90; i++) {
            step(roof, DT);
            topY = Math.min(topY, roof.player.top());
        }
        Pearl pl = roof.pearls().get(0);
        check("a plain jump from the vault's roof peaks short of the pearl ("
                + Math.round(topY) + " vs " + Math.round(pl.centerY() + Pearl.RADIUS) + ")",
                topY > pl.centerY() + Pearl.RADIUS + 10);

        // The geyser only reaches the shelf from its foot: dropped in from
        // the top it gives a normal burst, short of the shelf.
        World top = Level.build(6);
        top.player.setForm(Player.Form.FIRE);
        top.player.setX(980);
        top.player.setY(960);
        boolean shelf = false;
        for (int i = 0; i < 240 && !top.isDead(); i++) {
            top.input().holdUp(true);
            top.input().move(top.player.y() < 780 ? 1 : 0);
            step(top, DT);
            if (top.player.onGround() && top.player.y() < 780) shelf = true;
        }
        check("dropped into the geyser from above, it falls short of the shelf", !shelf && !top.isDead());

        // The ember river: a fireball that falls in is swept back to ledge A
        // and can climb out there (staying under until it's past the first
        // wisp), but can't climb out onto ledge B.
        World back = Level.build(6);
        back.player.setForm(Player.Form.FIRE);
        back.player.setX(2400);
        back.player.setY(1200);
        for (int i = 0; i < 8 * 60 && !back.isDead(); i++) {
            back.input().holdUp(back.player.x() < 1960);
            back.input().move(-1);
            step(back, DT);
        }
        check("a fireball in the river is swept back and climbs out onto ledge A (at "
                + Math.round(back.player.x()) + "," + Math.round(back.player.y()) + ")",
                !back.isDead() && back.player.onGround() && back.player.x() < 1900 && back.player.y() < 1000);
        World far = Level.build(6);
        far.player.setForm(Player.Form.FIRE);
        far.player.setX(2500);
        far.player.setY(1150);
        boolean onB = false;
        for (int i = 0; i < 8 * 60 && !far.isDead(); i++) {
            far.input().holdUp(true);
            far.input().move(1);
            if (i % 30 == 0) far.input().pressDash();
            step(far, DT);
            if (far.player.onGround() && far.player.x() > 2540) onB = true;
        }
        check("bursting out of the river can't reach ledge B", !onB && !far.isDead());
    }

    /**
     * Drive level 7 (The Eternal Hearth) at 60 Hz: ride the lava geyser to
     * the shelf's brazier, hop the two wisps over the ember river, douse the
     * dark gate's brazier, weave the vault's rapids into the water geyser,
     * then relight the flag's brazier. {@code useForms}: switch forms (without
     * it the geyser kills the water ball); {@code slam}: slam onto the river's
     * wisps; {@code getPearl}: first detour over the vault's roof for the pearl.
     */
    static World playLevel7(boolean useForms, boolean slam, boolean getPearl) {
        World w = Level.build(6);
        Player p = w.player;
        int phase = 0, timer = 0;
        int lastPhase = -1;
        for (int i = 0; i < 120 * 60 && !w.isFinished() && !w.isDead(); i++) {
            World.Input in = w.input();
            in.move(0);
            in.holdUp(false);
            in.holdDown(false);
            double x = p.x(), y = p.y();
            boolean fire = p.form() == Player.Form.FIRE;
            switch (phase) {
                case 0 -> { // A: fireball, into the lava basin
                    if (useForms && !fire) in.pressForm();
                    in.move(1);
                    if (p.inWater()) phase = 1;
                }
                case 1 -> { // dive, and swim under the pillar into the geyser's foot
                    in.holdDown(x < 880);
                    in.move(y > 1320 ? 1 : 0);
                    if (x > 925) phase = 2;
                }
                case 2 -> { // ride it up, drift onto the shelf
                    in.holdUp(true);
                    in.move(y < 750 ? 1 : 0);
                    if (p.onGround() && y < 780) phase = 3;
                }
                case 3 -> { // light brazier a, drop to ledge A, through the gate to the river
                    in.move(x < 1878 ? 1 : 0);
                    if (p.onGround() && x >= 1878 && Math.abs(p.vx()) < 30) { in.pressJump(); phase = 4; }
                }
                case 4 -> { if (wispHop(w, in, 0, slam, 0)) phase = 9; }
                case 9 -> { if (wispHop(w, in, 1, slam, 2540)) phase = getPearl ? 20 : 5; }
                case 5 -> { // B: water ball, douse brazier c, through the gate, into the vault
                    if (useForms && fire && p.onGround()) in.pressForm();
                    in.move(1);
                    if (p.inWater()) phase = 6;
                }
                case 6 -> { // C: under the first wisp, over the second, into the geyser
                    double want = x < 3840 ? 1110 : x < 4180 ? 965 : 1020;
                    boolean there = Math.abs(y - want) < 25;
                    in.holdUp(y > want + 5);
                    in.holdDown(y < want - 5);
                    in.move(there || x > 4180 ? 1 : 0);
                    if (x > 4515) phase = 7;
                }
                case 7 -> { // up the geyser onto ledge D
                    in.holdUp(true);
                    in.move(y < 510 ? 1 : 0);
                    if (p.onGround() && y < 540) phase = 8;
                }
                case 8 -> { // D: fireball, light brazier f, to the flag
                    if (useForms && !fire) in.pressForm();
                    in.move(1);
                }
                case 20 -> { // pearl: douse brazier c, to the vault's mouth, jump onto its roof
                    if (useForms && fire && p.onGround()) in.pressForm();
                    in.move(x < 3275 ? 1 : 0);
                    if (p.onGround() && x >= 3275 && Math.abs(p.vx()) < 30) { in.pressJump(); phase = 21; timer = 0; }
                }
                case 21 -> { // along the roof to just short of the wisp, then jump at it
                    in.move(x < 3790 ? 1 : 0);
                    if (p.onGround() && x >= 3790 && Math.abs(p.vx()) < 30) { in.pressJump(); phase = 22; }
                }
                case 22 -> { // slam onto it from above, rise straight up through the pearl
                    Wisp target = w.wisps().get(4);
                    if (!target.popped()) {
                        double dx = target.x() - x;
                        in.move(Math.abs(dx) < 6 ? 0 : dx > 0 ? 1 : -1);
                        if (!p.slamming() && Math.abs(dx) < 30 && p.vy() > -150) in.pressSlam();
                    } else if (w.carryingPearl() && p.onGround()) {
                        phase = 23;
                    }
                }
                case 23 -> { // back along the roof and down into the vault's mouth
                    in.move(-1);
                    if (x < 3380) phase = 5;
                }
                default -> { }
            }
            if (trace && phase != lastPhase) {
                System.out.printf("  t=%.2f phase %d at (%.0f, %.0f)%n", w.levelTime(), phase, x, y);
                lastPhase = phase;
            }
            step(w, DT);
            afterRouteStep.accept(w);
        }
        if (trace) System.out.printf("  end t=%.2f at (%.0f, %.0f) dead=%s finished=%s cause=%s%n",
                w.levelTime(), p.x(), p.y(), w.isDead(), w.isFinished(), w.deathCause());
        return w;
    }

    // --- every level --------------------------------------------------------

    private static void testEveryLevelHasOnePearl() {
        for (int i = 0; i < Level.COUNT; i++) {
            check("level " + (i + 1) + " has exactly one pearl", Level.build(i).pearls().size() == 1);
        }
    }

    private static void testMainRoutesSkipThePearl() {
        check("level 1's main route doesn't pass the pearl", !playLevel1(false, true).carryingPearl());
        check("level 2's main route doesn't pass the pearl", !playLevel2(true, 60).carryingPearl());
        check("level 3's main route doesn't pass the pearl", !playLevel3(true, true).carryingPearl());
        check("level 4's main route doesn't pass the pearl", !playLevel4(true).carryingPearl());
        check("level 5's main route doesn't pass the pearl", !playLevel5(4, true, false).carryingPearl());
    }

    // --- helpers ------------------------------------------------------------

    private static double round(double v) {
        return Math.round(v * 100) / 100.0;
    }

    static void check(String name, boolean condition) {
        if (condition) {
            passed++;
            System.out.println("  PASS  " + name);
        } else {
            failed++;
            System.out.println("  FAIL  " + name);
        }
    }
}
