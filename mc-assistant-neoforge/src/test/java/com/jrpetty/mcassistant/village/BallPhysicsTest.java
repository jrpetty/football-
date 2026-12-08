package com.jrpetty.mcassistant.village;

import com.jrpetty.mcassistant.sport.Aim;
import com.jrpetty.mcassistant.sport.BallPhysics;
import com.jrpetty.mcassistant.sport.BallPhysics.Ball;
import com.jrpetty.mcassistant.sport.BallPhysics.Events;
import com.jrpetty.mcassistant.sport.BallPhysics.Flat;
import com.jrpetty.mcassistant.sport.BallPhysics.Shapes;
import com.jrpetty.mcassistant.sport.BallPhysics.State;
import com.jrpetty.mcassistant.sport.BallPhysics.Surface;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * [sports6] The balls' physics, checked by the numbers (BallPhysics, Aim): a dropped ball comes back up to e² of the height
 * it fell, bounce after bounce; a rolled ball stops where the rolling resistance and the drag say it must; a ball struck
 * with sidespin bends and one without does not; a ball at its hardest does not pass through a post, nor a golf ball
 * through a pane; a jump shot at the solved arc drops through the rim, and one short hits the front of the rim and stays
 * out; a putt across a slope breaks downhill and on a level green runs straight; the sand stops a ball the turf lets run;
 * topspin kicks a bounce on and backspin checks it; and the golf clubs' reaches, each a club apart.
 */
class BallPhysicsTest {

    private static final Shapes SH = new Shapes();
    private static final Events EV = new Events();

    private static void log(String s) {
        System.out.println("[ballphysics] " + s);
    }

    @Test
    @DisplayName("a dropped ball bounces back to e^2 of its fall, each bounce in turn")
    void dropBounce() {
        for (Ball b : new Ball[]{ BallPhysics.FOOTBALL, BallPhysics.BASKETBALL }) {
            Surface floor = b == BallPhysics.BASKETBALL ? Surface.COURT : Surface.TURF;
            Flat w = new Flat(0.0, floor);
            double h0 = 3.0;
            State s = new State().set(0.5, h0 + b.radius, 0.5);
            double e = b.bounce * floor.bounce;
            double peak = 0, lastPeak = h0;
            boolean rising = false;
            int bounces = 0;
            StringBuilder seen = new StringBuilder();
            for (int t = 0; t < 600 && bounces < 3; t++) {
                double vyBefore = s.vy;
                BallPhysics.step(s, b, w, SH, EV);
                if (vyBefore < 0 && s.vy > 0) rising = true;
                double h = s.y - b.radius;
                if (rising) peak = Math.max(peak, h);
                if (rising && s.vy <= 0 && vyBefore > 0) {
                    // The top of a bounce (to within the tick it is seen at, g/8): e^2 of the last, with the drag reckoned (the fall's speed short of free fall's,
                    // the rise short of v'^2/2g): v^2 = (g/k)(1 - exp(-2kh)) down, h' = ln(1 + k(ev)^2/g)/2k up.
                    double g = BallPhysics.G, k = b.drag;
                    double v2 = g / k * (1.0 - Math.exp(-2.0 * k * lastPeak));
                    double want = Math.log(1.0 + k * e * e * v2 / g) / (2.0 * k);
                    seen.append(String.format(Locale.ROOT, " %.3f (want %.3f)", peak, want));
                    assertEquals(want, peak, want * 0.03 + 0.006, b.name() + " bounce " + (bounces + 1) + " to " + peak + ", want " + want);
                    lastPeak = peak;
                    peak = 0;
                    rising = false;
                    bounces++;
                }
            }
            log(b.name() + " dropped 3 on " + floor.words + ", e " + String.format(Locale.ROOT, "%.3f", e) + ": peaks" + seen);
            assertEquals(3, bounces, b.name() + " bounced three times");
        }
    }

    @Test
    @DisplayName("a rolling ball stops where the rolling resistance and the drag say it must")
    void rollToRest() {
        Ball b = BallPhysics.FOOTBALL;
        for (Surface s : new Surface[]{ Surface.TURF, Surface.GRASS }) {
            Flat w = new Flat(0.0, s);
            double v0 = 0.3;
            State st = BallPhysics.onFloor(b, 0.5, 0.0, 0.5).vel(v0, 0, 0);
            st.rollTrue(b.radius);
            int ticks = BallPhysics.settle(st, b, w, 4000);
            double c = b.roll * s.roll * BallPhysics.G, k = b.drag / (1.0 + b.alpha);
            double want = Math.log(1.0 + k * v0 * v0 / c) / (2.0 * k);
            double went = st.x - 0.5;
            log(String.format(Locale.ROOT, "football rolled at %.2f on %s: %.2f blocks in %d ticks (want %.2f)", v0, s.words, went, ticks, want));
            assertEquals(want, went, want * 0.04, "rolled to rest on " + s.words);
            assertTrue(st.still, "lying still at the end");
            assertEquals(0.5, st.z, 1e-6, "dead straight");
        }
    }

    @Test
    @DisplayName("sidespin bends a struck ball (Magnus), and none keeps it straight")
    void swerve() {
        Ball b = BallPhysics.FOOTBALL;
        Flat w = new Flat(0.0, Surface.TURF);
        double[] off = new double[2];
        for (int i = 0; i < 2; i++) {
            State s = new State().set(0, 1.0, 0).vel(1.0, 0.12, 0);
            if (i == 1) s.spin(0, 3.0, 0);           // ten turns a second about the upright
            for (int t = 0; t < 400 && s.x < 20.0; t++) BallPhysics.step(s, b, w, SH, EV);
            off[i] = s.z;
        }
        log(String.format(Locale.ROOT, "football struck at 1.0 over 20 blocks: no spin %.3f across, sidespin 3 rad/t %.3f across", off[0], off[1]));
        assertEquals(0.0, off[0], 1e-9, "no spin, no swerve");
        assertTrue(off[1] < -1.5, "the sidespin bent it well across (ω × v toward -z): " + off[1]);
    }

    @Test
    @DisplayName("no tunnelling: a ball at its hardest comes off a post, a golf ball off a pane")
    void noTunnelling() {
        // A fence post: a quarter of a block square, two high, ten blocks off.
        for (double speed : new double[]{ 1.7, 2.7 }) {
            Flat w = new Flat(0.0, Surface.TURF).box(10.375, 0, 0.375, 10.625, 2.0, 0.625, Surface.WOOD);
            State s = new State().set(0, 1.0, 0.5).vel(speed, 0, 0);
            double most = 0;
            int steps = 0;
            for (int t = 0; t < 40; t++) {
                BallPhysics.step(s, BallPhysics.FOOTBALL, w, SH, EV);
                most = Math.max(most, s.x);
                steps = Math.max(steps, EV.steps);
            }
            log(String.format(Locale.ROOT, "football at %.1f at a post: got to x %.3f, back to %.2f going %.2f (%d sub-steps a tick)", speed, most, s.x, s.vx, steps));
            assertTrue(most < 10.375, "never through the post: " + most);
            assertTrue(s.vx < 0, "came back off it");
        }
        // A golf ball at a drive's speed at a glass pane an eighth thick.
        Flat w = new Flat(0.0, Surface.TURF).box(20.4375, 0, -2, 20.5625, 3.0, 2, Surface.GLASS);
        State g = new State().set(0, 1.0, 0).vel(4.2, 0.0, 0);
        double most = 0;
        for (int t = 0; t < 30; t++) {
            BallPhysics.step(g, BallPhysics.GOLF, w, SH, EV);
            most = Math.max(most, g.x);
        }
        log(String.format(Locale.ROOT, "golf ball at 4.2 at a pane: got to x %.4f", most));
        assertTrue(most < 20.4375, "never through the pane: " + most);
    }

    /** A hoop: rim at (rimX, 3.05, 0), radius 0.38, the board behind it, the net under it. */
    private static Flat court(double rimX) {
        double R = 0.38;
        return new Flat(0.0, Surface.COURT)
            .ring(rimX, 3.05, 0.0, R, 0.025, Surface.METAL)
            .box(rimX + R + 0.15, 2.7, -0.9, rimX + R + 0.2, 3.9, 0.9, Surface.WOOD)
            .soft(rimX, 3.05, 0.0, R, 0.45);
    }

    @Test
    @DisplayName("a jump shot at the solved arc drops through the rim; one short hits the front of it and stays out")
    void jumpShot() {
        Ball b = BallPhysics.BASKETBALL;
        for (double dist : new double[]{ 2.5, 4.5, 6.5 }) {
            double release = 2.3, angle = Aim.shotAngle(dist);
            double v = Aim.shotSpeed(b, dist, 3.05 - release, angle, 0.4);
            assertTrue(!Double.isNaN(v), "a speed for " + dist);
            Flat w = court(dist);
            State s = new State().set(0, release, 0).vel(v * Math.cos(angle), v * Math.sin(angle), 0).spin(0, 0, 0.4);
            int through = -1, rim = 0;
            for (int t = 0; t < 200; t++) {
                BallPhysics.step(s, b, w, SH, EV);
                rim += EV.rimHits;
                if (EV.through >= 0) { through = t; break; }
            }
            log(String.format(Locale.ROOT, "jump shot from %.1f at %.0f° and %.3f b/t: %s, rim touches %d", dist, Math.toDegrees(angle), v,
                through >= 0 ? "through at tick " + through : "missed", rim));
            assertTrue(through >= 0, "through the hoop from " + dist);
        }
        // A lay-up: a stride out, up at the top of the reach, the steep soft arc close in.
        for (double dist : new double[]{ 1.15, 1.6 }) {
            double release = 2.7, angle = Aim.shotAngle(dist);
            double v = Aim.shotSpeed(b, dist, 3.05 - release, angle, 0.4);
            Flat w = court(dist);
            State s = new State().set(0, release, 0).vel(v * Math.cos(angle), v * Math.sin(angle), 0).spin(0, 0, 0.4);
            int through = -1;
            for (int t = 0; t < 200 && through < 0; t++) {
                BallPhysics.step(s, b, w, SH, EV);
                if (EV.through >= 0) through = t;
            }
            log(String.format(Locale.ROOT, "lay-up from %.2f at %.0f° and %.3f b/t: %s", dist, Math.toDegrees(angle), v, through >= 0 ? "in at tick " + through : "missed"));
            assertTrue(through >= 0, "the lay-up in from " + dist);
        }
        // Aimed at the front of the rim: off it, and out.
        double dist = 4.5, angle = Aim.shotAngle(dist);
        double v = Aim.shotSpeed(b, dist - 0.38, 3.05 - 2.3, angle);
        Flat w = court(dist);
        State s = new State().set(0, 2.3, 0).vel(v * Math.cos(angle), v * Math.sin(angle), 0);
        int through = -1, rim = 0;
        for (int t = 0; t < 200; t++) {
            BallPhysics.step(s, b, w, SH, EV);
            rim += EV.rimHits;
            if (EV.through >= 0) through = t;
        }
        log(String.format(Locale.ROOT, "short shot at the front rim: rim touches %d, %s; ends at x %.2f", rim, through >= 0 ? "dropped in" : "out", s.x));
        assertTrue(rim > 0, "it hit the rim");
        assertTrue(through < 0, "and stayed out");
    }

    @Test
    @DisplayName("a putt across a slope breaks downhill; on a level green it runs straight")
    void puttBreaks() {
        Ball b = BallPhysics.GOLF;
        double[] across = new double[2];
        for (int i = 0; i < 2; i++) {
            Flat w = new Flat(0.0, Surface.GREEN);
            w.slopeZ = i == 0 ? 0.0 : 0.04;              // rising four in a hundred toward +z
            State s = BallPhysics.onFloor(b, 0.5, 0.0, 0.5);
            Aim.strike(s, Aim.Club.PUTTER, Aim.puttPower(6.0, 0.0), 0.0, 0.0);
            BallPhysics.settle(s, b, w, 3000);
            across[i] = s.z - 0.5;
            log(String.format(Locale.ROOT, "putt for six on %s green: finished %.2f along, %.3f across", i == 0 ? "a level" : "a 4%", s.x - 0.5, across[i]));
            if (i == 0) assertEquals(6.0, s.x - 0.5, 0.35, "the putt's weight right on the level");
        }
        assertEquals(0.0, across[0], 1e-9, "straight on the level");
        assertTrue(across[1] < -0.15, "broke downhill (toward -z) on the slope: " + across[1]);
    }

    @Test
    @DisplayName("the sand stops a ball the turf lets run; topspin kicks on, backspin checks")
    void bunkerAndSpin() {
        Ball b = BallPhysics.GOLF;
        double[] went = new double[2];
        Surface[] lies = { Surface.TURF, Surface.SAND };
        for (int i = 0; i < 2; i++) {
            Flat w = new Flat(0.0, lies[i]);
            State s = BallPhysics.onFloor(b, 0.5, 0.0, 0.5).vel(0.3, 0, 0);
            s.rollTrue(b.radius);
            BallPhysics.settle(s, b, w, 3000);
            went[i] = s.x - 0.5;
        }
        log(String.format(Locale.ROOT, "golf ball rolled at 0.3: %.2f on the turf, %.2f in the sand", went[0], went[1]));
        assertTrue(went[1] < went[0] / 5.0, "the bunker held it: " + went[1] + " against " + went[0]);
        // The same landing (down at 0.4 and on at 0.6) with topspin and with backspin: the run after it.
        Ball f = BallPhysics.FOOTBALL;
        double[] run = new double[2];
        for (int i = 0; i < 2; i++) {
            Flat w = new Flat(0.0, Surface.TURF);
            State s = new State().set(0, f.radius + 0.05, 0).vel(0.6, -0.4, 0).spin(0, 0, i == 0 ? -3.0 : 3.0);
            BallPhysics.step(s, f, w, SH, EV);
            BallPhysics.step(s, f, w, SH, EV);
            run[i] = s.vx;
        }
        log(String.format(Locale.ROOT, "football landing at 0.6 on: topspin comes off at %.3f, backspin at %.3f", run[0], run[1]));
        assertTrue(run[0] > 0.6 && run[1] < 0.5, "topspin kicked it on, backspin checked it");
    }

    @Test
    @DisplayName("the clubs: a driver furthest, an iron, a wedge short and high, the putter a roll; the wind carries a drive")
    void clubs() {
        double drive = Aim.reach(Aim.Club.DRIVER, 1.0, Surface.TURF), iron = Aim.reach(Aim.Club.IRON, 1.0, Surface.TURF),
            wedge = Aim.reach(Aim.Club.WEDGE, 1.0, Surface.TURF), putt = Aim.reach(Aim.Club.PUTTER, 1.0, Surface.GREEN);
        double cDrive = Aim.carry(Aim.Club.DRIVER, 1.0), cIron = Aim.carry(Aim.Club.IRON, 1.0), cWedge = Aim.carry(Aim.Club.WEDGE, 1.0);
        log(String.format(Locale.ROOT, "full swings: driver carry %.1f reach %.1f; iron carry %.1f reach %.1f; wedge carry %.1f reach %.1f; putter %.1f",
            cDrive, drive, cIron, iron, cWedge, wedge, putt));
        assertTrue(drive > 100 && drive < 175, "a drive: " + drive);
        assertTrue(iron > 55 && iron < drive * 0.8, "an iron: " + iron);
        assertTrue(wedge > 20 && wedge < iron * 0.7, "a wedge: " + wedge);
        assertTrue(putt > 6 && putt < 25, "a full putt: " + putt);
        double p = Aim.powerFor(Aim.Club.IRON, 50.0, Surface.TURF);
        double got = Aim.reach(Aim.Club.IRON, p, Surface.TURF);
        log(String.format(Locale.ROOT, "an iron for fifty: power %.3f, finished %.2f", p, got));
        assertEquals(50.0, got, 1.0, "the power solved for the distance");
        // A following wind of a breeze (4 m/s) carries the drive further, a head wind holds it up.
        double[] with = new double[3];
        double[] winds = { 0.0, 0.2, -0.2 };
        for (int i = 0; i < 3; i++) {
            Flat w = new Flat(0.0, Surface.TURF);
            w.windX = winds[i];
            State s = BallPhysics.onFloor(BallPhysics.GOLF, 0, 0, 0);
            Aim.strike(s, Aim.Club.DRIVER, 1.0, 0.0, 0.0);
            BallPhysics.settle(s, BallPhysics.GOLF, w, 2000);
            with[i] = s.x;
        }
        log(String.format(Locale.ROOT, "a drive in still air %.1f, with a following breeze %.1f, into one %.1f", with[0], with[1], with[2]));
        assertTrue(with[1] > with[0] + 3 && with[2] < with[0] - 3, "the wind tells");
    }

    /** A green of blocks (top at 0) round a golf hole's block at (0, 0): the block less its cup, as the game's shape. */
    private static Flat green() {
        Flat w = new Flat(-8.0, Surface.GREEN);
        for (int x = -6; x <= 6; x++) for (int z = -2; z <= 8; z++) {
            if (x == 0 && z == 0) continue;
            w.box(x, -1, z, x + 1, 0, z + 1, Surface.GREEN);
        }
        double a = 5 / 16.0, c = 11 / 16.0, lip = -4 / 16.0;
        w.box(0, -1, 0, 1, lip, 1, Surface.GREEN);                       // under the cup
        w.box(0, lip, 0, a, 0, 1, Surface.GREEN);                         // the lip's four sides
        w.box(c, lip, 0, 1, 0, 1, Surface.GREEN);
        w.box(a, lip, 0, c, 0, a, Surface.GREEN);
        w.box(a, lip, c, c, 0, 1, Surface.GREEN);
        return w;
    }

    @Test
    @DisplayName("a putt at the right weight drops in the cup, in a breeze too; one struck far too hard rides over it")
    void cup() {
        Ball b = BallPhysics.GOLF;
        double[] powers = { Aim.puttPower(3.0, 0.3), Aim.puttPower(3.0, 0.8), Aim.puttPower(3.0, 6.0) };
        double[] lyingY = new double[3];
        for (int i = 0; i < powers.length; i++) {
            Flat w = green();
            State s = BallPhysics.onFloor(b, 0.5, 0.0, 3.5);
            Aim.strike(s, Aim.Club.PUTTER, powers[i], -Math.PI / 2, 0.0);
            BallPhysics.settle(s, b, w, 3000);
            lyingY[i] = s.y;
            log(String.format(Locale.ROOT, "putt from three at power %.3f: lies at %.2f, %.3f, %.2f", powers[i], s.x, s.y, s.z));
        }
        for (double[] wv : new double[][]{ { 0.12, 0 }, { 0, 0.12 }, { 0, -0.12 } }) {
            Flat w = green();
            w.windX = wv[0]; w.windZ = wv[1];
            State s = BallPhysics.onFloor(b, 0.5, 0.0, 3.5);
            Aim.strike(s, Aim.Club.PUTTER, powers[0], -Math.PI / 2, 0.0);
            BallPhysics.settle(s, b, w, 3000);
            log(String.format(Locale.ROOT, "putt from three in a wind %.2f,%.2f: lies at %.2f, %.3f, %.2f", wv[0], wv[1], s.x, s.y, s.z));
            assertTrue(s.y < -0.1, "a fair breeze does not keep it out: " + s.y);
        }
        assertTrue(lyingY[0] < -0.1, "the right weight in the cup: " + lyingY[0]);
        assertTrue(lyingY[1] < -0.1, "a firm putt in the cup too: " + lyingY[1]);
        assertTrue(lyingY[2] > 0.0, "the one struck far too hard over it: " + lyingY[2]);
    }
}
