package com.jrpetty.mcassistant.village;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** [convert] The civic site score's verdicts on made-up plots. */
class CivicPlotTest {

    /** A plot w along and d deep, all earth at this height, open to the sky, a path two steps off. */
    private static CivicPlot.Reading flat(int w, int d, int y) {
        CivicPlot.Reading r = new CivicPlot.Reading();
        r.w = w;
        r.d = d;
        int n = w * d;
        r.ground = new int[n];
        java.util.Arrays.fill(r.ground, y);
        r.kind = new byte[n];
        r.growth = new int[n];
        r.overhead = new boolean[n];
        r.pathsAround = true;
        r.pathSteps = 2;
        r.heartDistance = 6;
        return r;
    }

    @Test
    void levelOpenGroundByAPathIsReady() {
        CivicPlot.Verdict v = CivicPlot.judge(flat(10, 3, 64), CivicPlot.Rules.BOARD);
        assertTrue(v.fit() && v.ready(), v.why());
        assertEquals(64, v.level());
        assertEquals(0, v.work());
    }

    @Test
    void protectedGroundRulesAPlotOut() {
        CivicPlot.Reading onPath = flat(10, 3, 64);
        onPath.kind[3] = CivicPlot.PATH;
        assertFalse(CivicPlot.judge(onPath, CivicPlot.Rules.BOARD).fit(), "the board's own row on a path");
        CivicPlot.Reading pathInFront = flat(10, 3, 64);
        pathInFront.kind[25] = CivicPlot.PATH;
        assertTrue(CivicPlot.judge(pathInFront, CivicPlot.Rules.BOARD).ready(), "a path in front is where you stand to read it");
        CivicPlot.Reading heartOnPath = flat(3, 3, 64);
        heartOnPath.kind[1] = CivicPlot.PATH;
        heartOnPath.rowMayBePath = true;
        assertTrue(CivicPlot.judge(heartOnPath, CivicPlot.Rules.HEART).fit(), "the heart may stand on a worn square");
        for (byte k : new byte[]{ CivicPlot.FARM, CivicPlot.WET, CivicPlot.BUILT, CivicPlot.VOID }) {
            CivicPlot.Reading r = flat(1, 2, 64);
            r.kind[1] = k;
            assertFalse(CivicPlot.judge(r, CivicPlot.Rules.SMALL).fit(), "front on kind " + k);
        }
        CivicPlot.Reading roof = flat(1, 2, 64);
        roof.overhead[0] = true;
        assertFalse(CivicPlot.judge(roof, CivicPlot.Rules.SMALL).fit(), "under a roof");
        CivicPlot.Reading wall = flat(1, 2, 64);
        wall.builtNear = 1;
        assertEquals("against a building", CivicPlot.judge(wall, CivicPlot.Rules.SMALL).why());
        CivicPlot.Reading door = flat(1, 2, 64);
        door.doorNear = 1;
        assertEquals("by a door", CivicPlot.judge(door, CivicPlot.Rules.SMALL).why());
    }

    @Test
    void roughGroundWantsWorkAndCostsIt() {
        CivicPlot.Reading hump = flat(10, 3, 64);
        hump.ground[4] = 66;                                   // a hump two high in the board's row
        hump.ground[15] = 62;                                  // a hollow two deep in front
        CivicPlot.Verdict v = CivicPlot.judge(hump, CivicPlot.Rules.BOARD);
        assertTrue(v.fit() && !v.ready(), v.why());
        assertEquals(64, v.level());
        assertEquals(2, v.cut());
        assertEquals(2, v.fill());
        CivicPlot.Verdict level = CivicPlot.judge(flat(10, 3, 64), CivicPlot.Rules.BOARD);
        assertTrue(level.score() < v.score(), "level ground beats ground that wants work");
        CivicPlot.Reading cliff = flat(10, 3, 64);
        cliff.ground[5] = 70;
        assertFalse(CivicPlot.judge(cliff, CivicPlot.Rules.BOARD).fit(), "a column six above is no hump to cut by hand");
        CivicPlot.Reading tree = flat(1, 2, 64);
        tree.growth[0] = 5;
        CivicPlot.Verdict t = CivicPlot.judge(tree, CivicPlot.Rules.SMALL);
        assertTrue(t.fit() && !t.ready() && t.fell() == 5, "a small tree is felled for it");
    }

    @Test
    void theNearerAndTheBetterReachedWins() {
        CivicPlot.Reading near = flat(1, 2, 64);
        CivicPlot.Reading far = flat(1, 2, 64);
        far.heartDistance = 20;
        assertTrue(CivicPlot.judge(near, CivicPlot.Rules.SMALL).score() < CivicPlot.judge(far, CivicPlot.Rules.SMALL).score());
        CivicPlot.Reading cut = flat(1, 2, 64);
        cut.pathSteps = -1;
        CivicPlot.Verdict v = CivicPlot.judge(cut, CivicPlot.Rules.SMALL);
        assertTrue(v.fit() && !v.ready(), "cut off from the paths: not ready (a path is worn to it)");
        CivicPlot.Reading open = flat(1, 2, 64);
        open.pathsAround = false;
        open.pathSteps = -1;
        assertTrue(CivicPlot.judge(open, CivicPlot.Rules.SMALL).ready(), "open country has no paths to reach");
        CivicPlot.Reading edge = flat(1, 2, 64);
        edge.cliff = 6;
        assertFalse(CivicPlot.judge(edge, CivicPlot.Rules.SMALL).ready(), "at a cliff's edge");
    }
}
