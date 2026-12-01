package com.jrpetty.mcassistant.village;

import com.jrpetty.mcassistant.village.Ballistics.Air;
import com.jrpetty.mcassistant.village.SiegeSpec.Ammo;
import com.jrpetty.mcassistant.village.SiegeSpec.Engine;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * [siege] The siege engines' numbers, checked on an ordinary machine: the flight (gravity, the air, the wind), each engine's
 * reach over its whole range of settings (a trebuchet 100 to 160 blocks, a mangonel up to about 80, a ballista 60 to 100 on a
 * flat line, a cannon 80 to 140), the aim solved back to the distance it was asked for, the crew's spread and reload, and the
 * blocks: obsidian and bedrock never give, a stone wall takes several shots, wood gives at once.
 */
class BallisticsTest {

    private static final Air VACUUM = new Air(Ballistics.GRAVITY, 1.0, 0, 0);

    @Test
    @DisplayName("a tick of flight: moves, then the air and gravity act; with no air, the sum is the textbook's")
    void step() {
        double[] p = { 0, 0, 0 }, v = { 1, 1, 0 };
        Ballistics.step(p, v, VACUUM);
        assertEquals(1, p[0], 1e-12);
        assertEquals(1, p[1], 1e-12);
        assertEquals(1 - Ballistics.GRAVITY, v[1], 1e-12);
        // After n ticks with no air: y = n*v0 - g*n(n-1)/2, exactly.
        p = new double[]{ 0, 0, 0 };
        v = new double[]{ 0, 2, 0 };
        for (int n = 1; n <= 30; n++) {
            Ballistics.step(p, v, VACUUM);
            assertEquals(n * 2 - Ballistics.GRAVITY * n * (n - 1) / 2.0, p[1], 1e-9, "tick " + n);
        }
    }

    @Test
    @DisplayName("over flat ground with no air, 45° goes furthest, about v²/g, and the pitches either side of it match")
    void vacuumRange() {
        double v = 3.0;
        double r45 = Ballistics.range(v, 45, 0, VACUUM);
        assertEquals(v * v / Ballistics.GRAVITY, r45, 4.0, "v²/g, near enough a tick at a time");
        assertEquals(Ballistics.range(v, 30, 0, VACUUM), Ballistics.range(v, 60, 0, VACUUM), 3.5, "30° and 60° land together");
        assertTrue(Ballistics.range(v, 40, 0, VACUUM) < r45 + 1 && Ballistics.range(v, 50, 0, VACUUM) < r45 + 1);
        assertEquals(45, Ballistics.bestPitch(v, 0, VACUUM), 1.5);
    }

    @Test
    @DisplayName("the air shortens a throw and lowers its best pitch; a tail wind lengthens it, a head wind shortens it")
    void airAndWind() {
        double v = 3.0;
        Air air = Air.still(0.995);
        assertTrue(Ballistics.range(v, 45, 0, air) < Ballistics.range(v, 45, 0, VACUUM) - 10);
        assertTrue(Ballistics.bestPitch(v, 0, air) < 45);
        Air tail = new Air(Ballistics.GRAVITY, 0.995, 0, 0.001), head = new Air(Ballistics.GRAVITY, 0.995, 0, -0.001);
        double still = Ballistics.range(v, 45, 0, air);
        assertTrue(Ballistics.range(v, 45, 0, tail) > still + 2, "tail wind");
        assertTrue(Ballistics.range(v, 45, 0, head) < still - 2, "head wind");
    }

    @Test
    @DisplayName("a trebuchet throws 100 to 160 blocks over its whole range of counterweight and sling")
    void trebuchet() {
        double[] r = Engine.TREBUCHET.reach(Ammo.STONE);
        assertTrue(r[0] >= 98 && r[0] <= 115, "nearest " + r[0]);
        assertTrue(r[1] >= 150 && r[1] <= 166, "furthest " + r[1]);
        // More counterweight, further; the sling sets the angle (a longer sling flatter).
        assertTrue(Engine.TREBUCHET.range(5000, 3.5, Ammo.STONE) > Engine.TREBUCHET.range(4200, 3.5, Ammo.STONE) + 10);
        assertTrue(Ballistics.trebuchetRelease(5) < Ballistics.trebuchetRelease(2));
        // Energy: speed goes as the square root of the counterweight.
        double ratio = Ballistics.trebuchetSpeed(5000, 2) / Ballistics.trebuchetSpeed(4050, 2);
        assertEquals(Math.sqrt(5000 / 4050.0), ratio, 1e-9);
    }

    @Test
    @DisplayName("a mangonel throws up to about 80 blocks; a ballista flat, 60 to 100; a cannon 80 to 140")
    void theOthers() {
        double[] m = Engine.MANGONEL.reach(Ammo.STONE);
        assertTrue(m[1] >= 60 && m[1] <= 85, "mangonel furthest " + m[1]);
        double[] b = Engine.BALLISTA.reach(Ammo.BOLT);
        assertTrue(b[1] >= 85 && b[1] <= 110, "ballista furthest " + b[1]);
        // Flat: at its middle draw, 60 to 100 blocks out with the bolt never more than a few blocks over the line.
        double mid = Engine.BALLISTA.range(5, 3, Ammo.BOLT);
        assertTrue(mid >= 60 && mid <= 100, "ballista at 5°, 3 clicks: " + mid);
        assertTrue(Ballistics.apex(Engine.BALLISTA.speed(5, 3), 5, Air.still(Ammo.BOLT.drag)) < 4.0, "flat");
        double[] c = Engine.CANNON.reach(Ammo.CANNONBALL);
        assertTrue(c[1] >= 125 && c[1] <= 140, "cannon furthest " + c[1]);
        assertTrue(Ballistics.maxRange(Engine.CANNON.speed(0, 1), Engine.CANNON.muzzleUp, Air.still(Ammo.CANNONBALL.drag)) >= 80,
            "a cannon reaches 80 on its smallest charge");
    }

    @Test
    @DisplayName("aimed at a spot, each engine's settings put the shot down there to within half a block")
    void solve() {
        for (Engine k : Engine.values()) {
            if (!k.throwsShot()) continue;
            Ammo a = k.usual();
            double[] reach = k.reach(a);
            for (double f : new double[]{ 0.2, 0.5, 0.85 }) {
                double d = reach[0] + (reach[1] - reach[0]) * f;
                double[] s = k.solve(d, k.muzzleUp, a, k.a.start(), k.b.start());
                assertNotNull(s, k + " at " + d);
                assertEquals(d, k.range(s[0], s[1], a), 0.5, k + " solved for " + d + ": " + s[0] + ", " + s[1]);
            }
            assertNull(k.solve(reach[1] + 40, k.muzzleUp, a, k.a.start(), k.b.start()), k + " out of reach");
        }
        // The high arc and the low arc both land where asked.
        Air air = Air.still(0.995);
        double lo = Ballistics.pitchFor(2.0, 50, 0, air, false), hi = Ballistics.pitchFor(2.0, 50, 0, air, true);
        assertTrue(lo < hi);
        assertEquals(50, Ballistics.range(2.0, lo, 0, air), 0.2);
        assertEquals(50, Ballistics.range(2.0, hi, 0, air), 0.2);
    }

    @Test
    @DisplayName("the path the screen draws is the flight the shot flies, point for point")
    void pathIsTheFlight() {
        double[] v0 = Ballistics.velocity(3.0, 45, 30);
        List<double[]> path = Ballistics.path(v0, Air.still(0.995), 0, 200);
        double[] p = { 0, 0, 0 }, v = v0.clone();
        for (int i = 1; i < path.size(); i++) {
            Ballistics.step(p, v, Air.still(0.995));
            assertEquals(p[0], path.get(i)[0], 1e-12);
            assertEquals(p[1], path.get(i)[1], 1e-12);
            assertEquals(p[2], path.get(i)[2], 1e-12);
        }
        // Yaw 0 is south (+z), 90 west (-x), as the game has it.
        assertTrue(Ballistics.velocity(1, 0, 0)[2] > 0.99);
        assertTrue(Ballistics.velocity(1, 0, 90)[0] < -0.99);
    }

    @Test
    @DisplayName("a skilled, full crew throws truer and winds quicker; a short-handed one slower and wider; the wind widens it")
    void crew() {
        double raw = Ballistics.spread(0.5, 0, 4, 4, 0), skilled = Ballistics.spread(0.5, 1, 4, 4, 0), short2 = Ballistics.spread(0.5, 0.5, 2, 4, 0);
        assertTrue(skilled < raw && short2 > Ballistics.spread(0.5, 0.5, 4, 4, 0));
        assertTrue(Ballistics.spread(0.5, 0.5, 4, 4, 0.003) > Ballistics.spread(0.5, 0.5, 4, 4, 0));
        int full = Ballistics.reload(260, 4, 4, 0.5), one = Ballistics.reload(260, 1, 4, 0.5), drilled = Ballistics.reload(260, 4, 4, 1.0);
        assertTrue(one > full * 3, "one hand " + one + " vs four " + full);
        assertTrue(drilled < full);
        assertTrue(Ballistics.reload(260, 6, 4, 0.5) < full, "more hands than it wants still help a little");
    }

    @Test
    @DisplayName("obsidian and bedrock hold; dressed stone takes several trebuchet stones; planks give to one")
    void blocks() {
        assertTrue(Double.isInfinite(SiegeSpec.blockHealth(50, 1200, false, true, false, false)), "obsidian");
        assertTrue(Double.isInfinite(SiegeSpec.blockHealth(-1, 3600000, false, false, false, false)), "bedrock");
        double bricks = SiegeSpec.blockHealth(1.5F, 6, false, true, false, false), planks = SiegeSpec.blockHealth(2, 3, true, false, false, false);
        double heart = SiegeSpec.strike(Ammo.STONE.power, Ammo.STONE.radius, 0.5);
        int hits = (int) Math.ceil(bricks / heart);
        assertTrue(hits >= 2 && hits <= 5, "stone bricks take " + hits + " trebuchet stones at the heart");
        assertTrue(planks < heart, "planks give to one");
        assertTrue(SiegeSpec.blockHealth(3, 3, true, false, true, false) > planks * 3, "a door holds better than its planks");
        assertEquals(0, SiegeSpec.strike(10, 2.5, 2.5), 1e-12);
        assertTrue(SiegeSpec.strike(10, 2.5, 1) < SiegeSpec.strike(10, 2.5, 0.2));
        // A cannonball strikes harder than a stone; a bolt hardly at all.
        assertTrue(Ammo.CANNONBALL.power > Ammo.STONE.power && Ammo.BOLT.power < 3);
    }
}
