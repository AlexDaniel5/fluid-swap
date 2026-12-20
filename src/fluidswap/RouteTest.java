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
        testLevel2IsBeatable();
        testLevel2BackflowNeedsDash();
        testLevel2PearlRoute();
        testLevel3IsBeatable();
        testLevel3NeedsBothDashes();
        testLevel3PearlNeedsAnUnderwaterSlam();
        testLevel4IsBeatable();
        testLevel4NeedsTheRightForms();
        testLevel4PearlNeedsAMidAirSwitch();
        testLevel4BasinOutOfAFireballsJump();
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
     * Drive level 1 (The Floating Pools) at 60 Hz: burst out of square 1 to
     * square 2, climb the waterfall into square 3, then burst out to the flag.
     * With {@code getPearl} it first tries once for the pearl: burst out of
     * square 3's left edge drifting left and (only if {@code dash}) dash near
     * the top of the rise, then steer back over square 2 and go round again.
     */
    static World playLevel1(boolean getPearl, boolean dash) {
        World w = Level.build(0);
        Player p = w.player;
        double dt = 1 / 60.0;
        int phase = 0, tries = 0;
        boolean dashed = false;
        for (int i = 0; i < 60 * 90 && !w.isFinished() && !w.isDead(); i++) {
            w.input().move(0);
            w.input().holdUp(false); w.input().holdDown(false);
            double x = p.x(), y = p.y();
            switch (phase) {
                // Square 1: up off the bar, over to its right edge, burst out toward square 2.
                case 0 -> { w.input().holdUp(y > 1000); w.input().move(x < 740 ? 1 : 0); if (x >= 740) phase = 1; }
                case 1 -> { w.input().holdUp(true); w.input().move(y < 930 ? 1 : 0); if (!p.inWater()) phase = 2; }
                case 2 -> { w.input().move(1); if (p.inWater()) phase = 3; }
                // Square 2: to the waterfall at its right end, and climb into square 3.
                case 3 -> { w.input().move(x < 1390 ? 1 : 0); w.input().holdUp(y > 1000); if (p.onWaterfall()) phase = 4; }
                case 4 -> { w.input().holdUp(true);
                            if (!p.onWaterfall() && p.inWater()) phase = getPearl && tries == 0 ? 10 : 5; }
                // Square 3: swim right staying high, then burst out to the flag.
                case 5 -> { w.input().move(1); w.input().holdUp(y > 520 || x > 1940); if (!p.inWater() && x > 1960) phase = 6; }
                case 6 -> { w.input().move(1); }
                // The pearl: burst out drifting left, dash near the top of the rise...
                case 10 -> { tries = 1; w.input().holdUp(true); w.input().move(y < 470 ? -1 : 0);
                             if (!p.inWater()) { phase = 11; dashed = false; } }
                // ...then steer back over square 2 and go round again.
                case 11 -> { w.input().move(dashed && !p.dashing() || !dash && p.vy() > 0 ? 1 : -1);
                             if (dash && !dashed && p.vy() > -80) { w.input().pressDash(); dashed = true; }
                             if (p.inWater()) phase = x < 860 ? 0 : 3; }
                default -> { }
            }
            step(w, dt);
            afterRouteStep.accept(w);
        }
        return w;
    }

    private static void testLevel1IsBeatable() {
        World w = playLevel1(false, true);
        check("scripted route completes level 1 (dead=" + w.isDead() + ", at "
                + round(w.player.x()) + "," + round(w.player.y()) + ")", w.isFinished());
        check("level 1's route lights the lantern by the top pool",
                count(w, WorldEvent.CheckpointReached.class) == 1);
    }

    private static void testLevel1PearlNeedsADash() {
        World w = playLevel1(true, true);
        check("level 1: burst + dash reaches the pearl and carries it to the flag", w.isFinished() && w.carryingPearl());
        World nd = playLevel1(true, false);
        check("level 1: the same burst without the dash misses the pearl (and still finishes)",
                nd.isFinished() && !nd.carryingPearl());
    }

    // --- level 2 ----------------------------------------------------------

    /**
     * Drive level 2 (The Undertow) at the game's 60 Hz tick: drift through the
     * rapids changing depth around the baffles, ride the geyser up to the
     * ledge, dash upstream through the backflow, then burst out to the flag.
     * With {@code dash} false the backflow must be swum against unaided.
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
        double dt = 1 / 60.0;
        double far = 0; // furthest x reached, so backing off doesn't undo progress
        int alcove = 0; // 0 not yet, 1 rising into it, 2 leaving it, 3 done
        for (int i = 0; i < seconds * 60 && !w.isFinished() && !w.isDead(); i++) {
            w.input().move(0);
            w.input().holdUp(false); w.input().holdDown(false);
            double y = p.y();
            far = Math.max(far, p.x());
            double x = far;
            if (getPearl && alcove == 0 && far >= 3070 && p.inWater() && p.x() < 3300) alcove = 1;
            if (alcove == 1) {
                w.input().move(1);                                   // past the hole: drift back under it
                w.input().holdUp(true);
                if (w.carryingPearl()) alcove = 2;
            } else if (alcove == 2) {
                w.input().holdDown(true);                              // back down into the backflow
                if (p.y() > 470) alcove = 3;
            } else if (!p.inWater() && x < 1800 && p.y() < 760) {
                w.input().move(1);                                   // walk off into the rapids
            } else if (x < 1800) {
                // Rapids: drift with the current, changing depth around the baffles.
                double want = x < 940 ? 990 : x < 1320 ? 800 : 990;
                if (Math.abs(y - want) > 20) {
                    w.input().holdUp(y > want);
                    w.input().holdDown(y < want);
                }
            } else if (x < 2260 || !p.inWater() && x < 3300) {
                w.input().move(1);                                   // geyser, then the ledge
                w.input().holdUp(p.inWater());
            } else if (x < 3320) {
                // Backflow: line up with the next gap, then dash upstream.
                double want = x < 2840 ? 470 : x < 3090 ? 575 : 470;
                w.input().move(1);
                if (Math.abs(y - want) > 12) {
                    w.input().holdUp(y > want);
                    w.input().holdDown(y < want);
                } else if (dash) {
                    w.input().pressDash();
                }
            } else {
                w.input().move(1);                                   // exit pool: out to the flag
                w.input().holdUp(true);
            }
            step(w, dt);
            afterRouteStep.accept(w);
        }
        return w;
    }

    private static void testLevel2IsBeatable() {
        World w = playLevel2(true, 60);
        check("scripted route completes level 2 (dead=" + w.isDead() + ", at "
                + round(w.player.x()) + "," + round(w.player.y()) + ")", w.isFinished());
    }

    private static void testLevel2BackflowNeedsDash() {
        World w = playLevel2(false, 60);
        check("level 2's backflow can't be swum without dashing (at "
                + round(w.player.x()) + ")", !w.isFinished() && !w.isDead() && w.player.x() < 2600);
    }

    private static void testLevel2PearlRoute() {
        World w = playLevel2(true, true, 90);
        check("level 2: dashing past the alcove and drifting back up into it gets the pearl to the flag",
                w.isFinished() && w.carryingPearl());
    }

    // --- level 3 ----------------------------------------------------------

    /**
     * Drive level 3 with a scripted route at the game's 60 Hz tick:
     * jump + dash the gap, slam the lid, swim under the wall, hop the urchin,
     * climb the waterfall, then burst out and dash to the flag. Either dash can
     * be withheld to show the gap is impassable without it.
     */
    static World playLevel3(boolean dashGap, boolean dashFinish) {
        return playLevel3(dashGap, dashFinish, false, true);
    }

    /**
     * As above; with {@code getPearl} the route detours for the hidden pearl:
     * line up over the cracked tile between the cistern urchins, dive, slam
     * (only if {@code slam}) and swim back up out of the pocket.
     */
    static World playLevel3(boolean dashGap, boolean dashFinish, boolean getPearl, boolean slam) {
        World w = Level.build(2);
        Player p = w.player;
        double dt = 1 / 60.0;
        int phase = 0;
        double phaseTime = 0;
        boolean dashed = false;
        for (int i = 0; i < 60 * 60 && !w.isFinished() && !w.isDead(); i++) {
            phaseTime += dt;
            int prev = phase;
            w.input().move(0);
            w.input().holdUp(false); w.input().holdDown(false);
            switch (phase) {
                case 0 -> { w.input().move(1); if (p.x() >= 545 && p.onGround()) { w.input().pressJump(); phase = 1; } }
                case 1 -> { w.input().move(1);
                            if (dashGap && !dashed && p.vy() > -60) { w.input().pressDash(); dashed = true; }
                            if (p.onGround() && p.x() > 840) phase = 2; }
                case 2 -> { w.input().move(1); if (p.x() >= 1170) phase = 3; }
                case 3 -> { if (p.onGround() && Math.abs(p.vx()) < 1) { w.input().pressJump(); phase = 4; } }
                case 4 -> { if (phaseTime > 0.15) { w.input().pressSlam(); phase = 5; } }
                case 5 -> { if (p.inWater() && p.y() > 1210) phase = 6; }
                case 6 -> { if (p.y() < 1300) w.input().holdDown(true); else w.input().move(1);
                            if (p.x() > 1380) phase = getPearl ? 20 : 7; }
                case 7 -> { w.input().move(1); w.input().holdUp(p.y() > 1360); if (p.x() > 1860) phase = 8; }
                case 8 -> { w.input().move(1); w.input().holdUp(true); if (p.onGround() && p.x() > 1900) phase = 9; }
                case 9 -> { w.input().move(1); if (p.x() >= 2010 && p.onGround()) { w.input().pressJump(); phase = 10; } }
                case 10 -> { w.input().move(1); if (p.onGround() && p.x() > 2140) phase = 11; }
                case 11 -> { w.input().move(1); if (p.x() >= 2225 && p.onGround()) { w.input().pressJump(); phase = 12; } }
                case 12 -> { w.input().move(1); if (p.inWater()) phase = 13; }
                case 13 -> { w.input().move(p.x() < 2700 ? 1 : 0); w.input().holdUp(p.y() > 900);
                             if (p.x() >= 2690) phase = 14; }
                case 14 -> { w.input().holdUp(true); if (!p.onWaterfall() && p.inWater() && p.y() < 560) phase = 15; }
                case 15 -> { w.input().move(1); if (p.x() > 2950) phase = 16; }
                case 16 -> { w.input().move(1); w.input().holdUp(true);
                             if (!p.inWater() && p.y() < 300) { phase = 17; dashed = false; } }
                case 17 -> { w.input().move(1);
                             if (dashFinish && !dashed && p.vy() > -100) { w.input().pressDash(); dashed = true; } }
                // The pearl: line up over the cracked tile between the urchins, dive, slam.
                case 20 -> { w.input().move(p.x() < 1615 ? 1 : 0); w.input().holdUp(p.y() > 1340);
                             if (p.x() >= 1612 && Math.abs(p.vx()) < 30) phase = 21; }
                case 21 -> { w.input().move(p.x() < 1617 ? 1 : p.x() > 1623 ? -1 : 0); w.input().holdDown(true);
                             if (p.y() >= 1380) { if (slam) w.input().pressSlam(); phase = 22; } }
                case 22 -> { w.input().holdDown(true); if (w.carryingPearl() || phaseTime > 2) phase = 23; }
                // Back up out of the pocket, then on along the usual route.
                case 23 -> { w.input().holdUp(true); if (p.y() < 1340) phase = 7; }
                default -> { }
            }
            if (phase != prev) phaseTime = 0;
            step(w, dt);
            afterRouteStep.accept(w);
        }
        return w;
    }

    private static void testLevel3IsBeatable() {
        World w = playLevel3(true, true);
        check("scripted route completes level 3 (dead=" + w.isDead() + ", at "
                + round(w.player.x()) + "," + round(w.player.y()) + ")", w.isFinished());
        check("the route smashed the cracked lid", blocksBroken(w) == 1);
    }

    private static void testLevel3NeedsBothDashes() {
        check("level 3's first gap can't be cleared without a dash", playLevel3(false, true).isDead());
        check("level 3's finish can't be reached without a dash", playLevel3(true, false).isDead());
    }

    private static void testLevel3PearlNeedsAnUnderwaterSlam() {
        World w = playLevel3(true, true, true, true);
        check("level 3: slamming the cracked tile between the urchins gets the pearl to the flag",
                w.isFinished() && w.carryingPearl() && blocksBroken(w) == 2);
        World ns = playLevel3(true, true, true, false);
        check("level 3: diving onto the tile without slamming doesn't break it",
                ns.isFinished() && !ns.carryingPearl() && blocksBroken(ns) == 1);
    }

    // --- level 4 ----------------------------------------------------------

    // The top of level 4's pearl basin rim (its right wall, in levels/level4.txt):
    // below a water burst's peak, above a jump's.
    static final double L4_BASIN_RIM = 846;

    /**
     * Drive level 4 with a scripted route: switch to fireball, swim the lava
     * pit, switch to water, swim the water pit, switch to fireball, swim the
     * last lava pit, then jump to the flag. With {@code switchForms} false the
     * player never toggles, so the first pit must kill.
     */
    static World playLevel4(boolean switchForms) {
        return playLevel4(switchForms, false, true);
    }

    /**
     * As above; with {@code getPearl} the route detours for the hidden pearl
     * in the lava basin over ledge B: dive in pit B, burst straight up beside
     * the basin, drift left over its rim and (only if {@code midAirSwitch})
     * become the fireball in mid-air, then burst out over its tall left wall
     * back onto ledge B and carry on.
     */
    static World playLevel4(boolean switchForms, boolean getPearl, boolean midAirSwitch) {
        World w = Level.build(3);
        Player p = w.player;
        double dt = 1 / 60.0;
        int phase = 0;
        boolean pressed = false;
        for (int i = 0; i < 60 * 90 && !w.isFinished() && !w.isDead(); i++) {
            w.input().move(0);
            w.input().holdUp(false); w.input().holdDown(false);
            boolean wantForm = false;
            switch (phase) {
                case 0 -> { wantForm = switchForms; w.input().move(1); if (p.x() >= 620) phase = 1; }
                case 1 -> { w.input().move(1); w.input().holdUp(true); if (p.onGround() && p.x() >= 1090) phase = 2; }
                case 2 -> { wantForm = switchForms; w.input().move(1);
                            if (p.x() >= 1395) phase = getPearl && !w.carryingPearl() ? 30 : 3; }
                case 3 -> { w.input().move(1); w.input().holdUp(true); if (p.onGround() && p.x() >= 1890) phase = 4; }
                case 4 -> { wantForm = switchForms; w.input().move(1); if (p.x() >= 2235) phase = 5; }
                case 5 -> { w.input().move(1); w.input().holdUp(true); if (p.onGround() && p.x() >= 2730) phase = 6; }
                case 6 -> { w.input().move(1); if (p.x() >= 2990 && p.onGround()) { w.input().pressJump(); phase = 7; } }
                case 7 -> { w.input().move(1); if (p.onGround() && p.x() > 3130) phase = 8; }
                case 8 -> { w.input().move(1); }
                // The pearl: dive in pit B and burst straight up beside the basin...
                case 30 -> { w.input().holdDown(true); w.input().move(p.x() < 1425 ? 1 : p.x() > 1435 ? -1 : 0);
                             if (p.y() > 1150) phase = 31; }
                case 31 -> { w.input().holdUp(true); w.input().move(p.x() < 1425 ? 1 : p.x() > 1435 ? -1 : 0);
                             if (!p.inWater() && p.y() < 1000) phase = 32; }
                // ...drift left over the rim and become the fireball in mid-air...
                case 32 -> { w.input().move(-1);
                             wantForm = midAirSwitch && p.left() < 1400 && p.bottom() < L4_BASIN_RIM;
                             if (p.form() == Player.Form.FIRE || p.inWater()) phase = 33; }
                case 33 -> { w.input().move(-1); if (w.carryingPearl()) phase = 34; }
                // ...then burst out over the tall left wall onto ledge B, and carry on.
                case 34 -> { w.input().holdUp(p.inWater()); w.input().move(p.bottom() < 760 || !p.inWater() ? -1 : 0);
                             if (p.onGround()) phase = 2; }
                default -> { }
            }
            // Press E once per pit, at the moment the phase asks for it.
            if (wantForm && !pressed) {
                w.input().pressForm();
                pressed = true;
            } else if (!wantForm) {
                pressed = false;
            }
            step(w, dt);
            afterRouteStep.accept(w);
        }
        return w;
    }

    private static void testLevel4IsBeatable() {
        World w = playLevel4(true);
        check("scripted route completes level 4 (dead=" + w.isDead() + ", at "
                + round(w.player.x()) + "," + round(w.player.y()) + ")", w.isFinished());
        check("the route toggled the form three times", count(w, WorldEvent.FormSwitched.class) == 3);
    }

    private static void testLevel4NeedsTheRightForms() {
        check("level 4's first lava pit kills the water ball", playLevel4(false).isDead());
    }

    private static void testLevel4PearlNeedsAMidAirSwitch() {
        World w = playLevel4(true, true, true);
        check("level 4: water burst + mid-air switch into the lava basin gets the pearl to the flag",
                w.isFinished() && w.carryingPearl());
        World ns = playLevel4(true, true, false);
        check("level 4: dropping into the basin as the water ball boils",
                ns.isDead() && ns.deathCause() == World.DeathCause.BOILED);
    }

    private static void testLevel4BasinOutOfAFireballsJump() {
        // A fireball jumping anywhere along ledge B, either way, never reaches
        // the basin: it is the burst out of pit B that rises above the rim.
        double dt = 1 / 60.0;
        boolean reached = false;
        for (double x = 1100; x <= 1380; x += 20) {
            for (int dir : new int[] {-1, 1}) {
                World w = Level.build(3);
                Player p = w.player;
                p.setForm(Player.Form.FIRE);
                p.setX(x);
                p.setY(980);
                step(w, dt);
                w.input().pressJump();
                for (int i = 0; i < 90 && !w.isDead(); i++) {
                    w.input().move(dir);
                    step(w, dt);
                }
                reached |= w.carryingPearl() || p.inWater() && p.y() < 940; // in the basin, not pit A
            }
        }
        check("level 4: no fireball jump from ledge B reaches the lava basin", !reached);
    }

    // --- level 5 ----------------------------------------------------------

    /**
     * Scripted route through level 5 at 60 Hz. {@code switches}: how many
     * times the route may use E (it needs 3, or 5 for the pearl); {@code dash}: dash up the lava backflow;
     * {@code getPearl}: detour through the cracked tile under the last lava pool.
     */
    static World playLevel5(int switches, boolean dash, boolean getPearl) {
        World w = Level.build(4);
        Player p = w.player;
        double dt = 1 / 60.0;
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
            boolean switchForms = count(w, WorldEvent.FormSwitched.class) < switches;
            if (phase == 0) {
                // Spawn: become the fireball, walk onto the middle of the lid.
                if (switchForms && p.form() == Player.Form.WATER) in.pressForm();
                if (x < 676) in.move(1);
                else if (p.onGround() && Math.abs(p.vx()) < 1) { in.pressJump(); phase = 1; timer = 0; }
            } else if (phase == 1) {
                // Jump, then slam through the lid.
                if (++timer == 12) in.pressSlam();
                if (y > 1040) phase = 2;
            } else if (phase == 2) {
                // Backflow: line up with the next gap, then dash upstream.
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
                // Geyser: ride it up, then drift onto ledge D.
                in.holdUp(p.inWater());
                if (!p.inWater() && y < 420) in.move(1);
                if (p.onGround() && x > 1960 && y < 440) phase = 4;
            } else if (phase == 4) {
                // Ledge D: become the water ball, leap into the curtain, cross it.
                if (switchForms && p.form() == Player.Form.FIRE) in.pressForm();
                in.move(1);
                if (p.onGround() && x > 2300) in.pressJump();
                if (p.onGround() && x > 2540) phase = 5;
            } else if (phase == 5) {
                // Ledge E: back to the fireball, into the last pool.
                if (switchForms && p.form() == Player.Form.WATER && p.onGround()) in.pressForm();
                in.move(1);
                if (p.inWater()) phase = getPearl ? 6 : 9;
            } else if (phase == 6) {
                // Pearl: dive to the cracked tile, rise a little and slam.
                in.move(Math.abs(x - 3090) < 6 ? 0 : x < 3090 ? 1 : -1);
                in.holdDown(true);
                if (p.onGround() && Math.abs(x - 3090) < 10) { phase = 7; timer = 0; }
            } else if (phase == 7) {
                in.move(Math.abs(x - 3090) < 6 ? 0 : x < 3090 ? 1 : -1);
                if (++timer < 10) in.holdUp(true);
                else if (timer == 10) in.pressSlam();
                if (y > 820 && !p.inWater()) phase = 8; // fell out through the tile
            } else if (phase == 8) {
                // Water ball for the pocket; out of it, fireball for the lava.
                in.move(Math.abs(x - 3090) < 6 ? 0 : x < 3090 ? 1 : -1);
                if (switchForms) {
                    boolean overPocket = y > 820 && !p.inWater();
                    if (overPocket && p.form() == Player.Form.FIRE && !w.carryingPearl()) in.pressForm();
                    if (overPocket && p.form() == Player.Form.WATER && w.carryingPearl()
                            && p.vy() < 0 && y < 915) in.pressForm();
                }
                in.holdUp(w.carryingPearl());
                if (!w.carryingPearl()) in.holdDown(true);
                if (w.carryingPearl() && p.form() == Player.Form.FIRE && p.inWater() && y < 800) phase = 9;
            } else {
                // Swim for the far wall near the surface and burst out to the flag.
                in.move(1);
                in.holdUp(true);
            }
            step(w, dt);
            afterRouteStep.accept(w);
        }
        return w;
    }

    private static void testLevel5IsBeatable() {
        World w = playLevel5(3, true, false);
        check("scripted route completes level 5 (dead=" + w.isDead() + ", at "
                + round(w.player.x()) + "," + round(w.player.y()) + ")", w.isFinished());
        check("the level 5 route smashed the lid", blocksBroken(w) == 1);
        check("the level 5 route switched forms 3 times (" + count(w, WorldEvent.FormSwitched.class) + ")",
                count(w, WorldEvent.FormSwitched.class) == 3);
    }

    private static void testLevel5NeedsEveryMechanic() {
        World noForms = playLevel5(0, true, false);
        check("level 5's lid drops the water ball into lava", noForms.isDead()
                && noForms.deathCause() == World.DeathCause.BOILED && noForms.player.x() < 800);
        World fireCurtain = playLevel5(1, true, false);
        check("level 5's waterfall curtain douses the fireball (at " + round(fireCurtain.player.x()) + ")",
                fireCurtain.isDead() && fireCurtain.deathCause() == World.DeathCause.DOUSED
                        && fireCurtain.player.x() > 2300 && fireCurtain.player.x() < 2560);
        World waterLast = playLevel5(2, true, false);
        check("level 5's last pool boils the water ball", waterLast.isDead()
                && waterLast.deathCause() == World.DeathCause.BOILED && waterLast.player.x() > 2880);
        World noDash = playLevel5(3, false, false);
        check("level 5's lava backflow can't be swum without dashing (at "
                + round(noDash.player.x()) + ")", !noDash.isFinished() && noDash.player.x() < 1100);
    }

    private static void testLevel5PearlRoute() {
        World w = playLevel5(5, true, true);
        check("level 5's pearl route reaches the flag with the pearl (dead=" + w.isDead() + ", at "
                + round(w.player.x()) + "," + round(w.player.y()) + ")",
                w.isFinished() && w.carryingPearl());
        check("the pearl route smashed both cracked slabs", blocksBroken(w) == 2);
        check("the pearl route switched forms 5 times (" + count(w, WorldEvent.FormSwitched.class) + ")",
                count(w, WorldEvent.FormSwitched.class) == 5);
        World noFallSwitch = playLevel5(3, true, true);
        check("level 5's pocket douses a fireball that doesn't switch on the way down",
                noFallSwitch.isDead() && noFallSwitch.deathCause() == World.DeathCause.DOUSED
                        && noFallSwitch.player.y() > 900);
        World noRiseSwitch = playLevel5(4, true, true);
        check("level 5's pool boils a water ball that doesn't switch on the way up",
                noRiseSwitch.isDead() && noRiseSwitch.deathCause() == World.DeathCause.BOILED
                        && noRiseSwitch.player.y() > 780);
        check("level 5's main route doesn't pick up the pearl",
                count(playLevel5(3, true, false), WorldEvent.PearlCollected.class) == 0);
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
                            || Math.floorMod(Math.round((w.clock() - pearlBeat) * 60), 144) == 0;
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
