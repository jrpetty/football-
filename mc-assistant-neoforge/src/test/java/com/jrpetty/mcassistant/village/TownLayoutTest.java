package com.jrpetty.mcassistant.village;

import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.BitSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** [layout409] A town's own streets: every lot clear and with a street at its door, nothing cut off, the ground's water kept off. */
class TownLayoutTest {

    private static final int SEEDS = 24;

    private static List<TownLayout> some() {
        List<TownLayout> out = new java.util.ArrayList<>();
        for (int k = 0; k < SEEDS; k++) out.add(TownLayout.of(1000 + k * 7919L, 0));
        out.add(TownLayout.of(5, 3));
        out.add(TownLayout.of(6, 4));
        out.add(TownLayout.of(7, 1));
        return out;
    }

    @Test
    void noLotIsOnAStreetOrOnAnother() {
        for (TownLayout t : some()) {
            Set<Long> taken = new HashSet<>();
            for (TownPlan.Lot l : t.lots()) {
                if (l.kind() == TownPlan.Kind.LONG || l.kind() == TownPlan.Kind.SQUARE) continue;
                int[] b = TownPlan.box(l);
                for (int x = b[0]; x <= b[2]; x++) for (int z = b[1]; z <= b[3]; z++) {
                    assertFalse(t.isStreet(x, z), t.note() + ": a street through the lot at " + l.x() + "," + l.z() + " (" + x + "," + z + ")");
                    assertTrue(taken.add(TownPlan.cellKey(x, z)), t.note() + ": two lots on " + x + "," + z);
                }
            }
        }
    }

    @Test
    void everyDoorOpensOnAStreet() {
        for (TownLayout t : some()) for (TownPlan.Lot l : t.lots()) {
            if (l.kind() == TownPlan.Kind.SQUARE) continue;
            int[] f = TownPlan.front(l);
            assertTrue(t.isStreet(f[0], f[1]) || TownPlan.isSquare(f[0], f[1]), t.note() + ": no street at the door of " + l);
        }
    }

    @Test
    void allTheStreetsAreOneNet() {
        for (TownLayout t : some()) {
            int r = TownPlan.reach(TownPlan.MAX_RINGS) + 4, side = 2 * r + 1, all = 0, met = 0;
            BitSet had = new BitSet();
            ArrayDeque<int[]> q = new ArrayDeque<>();
            q.add(new int[]{ 0, 0 });
            had.set(r * side + r);
            while (!q.isEmpty()) {
                int[] c = q.poll();
                met++;
                for (int[] d : new int[][]{ { 1, 0 }, { -1, 0 }, { 0, 1 }, { 0, -1 } }) {
                    int x = c[0] + d[0], z = c[1] + d[1];
                    if (Math.max(Math.abs(x), Math.abs(z)) > r || !t.isStreet(x, z) && !TownPlan.isSquare(x, z)) continue;
                    int i = (z + r) * side + x + r;
                    if (had.get(i)) continue;
                    had.set(i);
                    q.add(new int[]{ x, z });
                }
            }
            for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) if (t.isStreet(x, z) || TownPlan.isSquare(x, z)) all++;
            assertEquals(all, met, t.note() + ": streets cut off from the square");
        }
    }

    @Test
    void theOldRingsStayAsTheyWere() {
        for (int from = 1; from <= 5; from++) {
            TownLayout t = TownLayout.of(77 + from, from);
            int to = TownPlan.reach(from);
            for (int x = -to; x <= to; x++) for (int z = -to; z <= to; z++) {
                assertEquals(TownPlan.isStreet(x, z), t.isStreet(x, z), from + " rings: " + x + "," + z);
            }
            Set<String> now = new HashSet<>();
            for (TownPlan.Lot l : t.lots()) now.add(l.x() + "," + l.z() + "," + l.kind() + "," + l.back());
            for (TownPlan.Lot l : TownPlan.lots()) {
                if (TownPlan.ringOf(l) >= from || l.kind() == TownPlan.Kind.LONG) continue;
                assertTrue(now.contains(l.x() + "," + l.z() + "," + l.kind() + "," + l.back()), from + " rings: the lot at " + l.x() + "," + l.z() + " is gone");
            }
        }
    }

    @Test
    void aNoteGivesTheSameTownBack() {
        BitSet bad = new BitSet();
        for (int k = 0; k < 300; k++) bad.set(k * 11 % (TownLayout.Land.SIDE * TownLayout.Land.SIDE));
        TownLayout a = TownLayout.trial(4242, 0, new TownLayout.Land(bad)), b = TownLayout.read(a.note());
        assertEquals(a.note(), b.note());
        assertEquals(a.lots().size(), b.lots().size());
        for (int k = 0; k < a.lots().size(); k++) {
            TownPlan.Lot l = a.lots().get(k), o = b.lots().get(k);
            assertTrue(l.x() == o.x() && l.z() == o.z() && l.back() == o.back() && l.kind() == o.kind(), "lot " + k);
        }
        for (int x = -200; x <= 200; x++) for (int z = -200; z <= 200; z++) assertEquals(a.isStreet(x, z), b.isStreet(x, z));
        assertSame(TownLayout.grid(), TownLayout.read(null));
        assertSame(TownLayout.grid(), TownLayout.read("nonsense"));
    }

    @Test
    void aBentTownHasRoomForAsManyHomes() {
        for (TownLayout t : some()) {
            if (t.from != 0) continue;
            int bent = 0, grid = 0;
            for (TownPlan.Lot l : t.lots()) if (l.kind() == TownPlan.Kind.LOT && TownPlan.ringOf(l) < 4) bent++;
            for (TownPlan.Lot l : TownPlan.lots()) if (l.kind() == TownPlan.Kind.LOT && TownPlan.ringOf(l) < 4) grid++;
            assertTrue(bent * 100 >= grid * 60, t.note() + ": " + bent + " lots on the first four rings, the grid has " + grid);
        }
    }

    @Test
    void everyBuildingHasAPlace() {
        for (TownLayout t : some()) for (String s : new String[]{ "townhall", "storehouse", "tavern", "smithy", "house", "chapel", "school", "terrace_workers",
            "terrace_bay", "terrace_grand", "watchtower", "manor", "library", "market" }) {
            assertFalse(TownPlan.candidates(t, s).isEmpty(), t.note() + ": no place for a " + s);
        }
    }

    @Test
    void streetsKeepOffTheWater() {
        // A lake to the east: from sixty blocks out, a hundred wide.
        BitSet bad = new BitSet();
        TownLayout.Land lake = new TownLayout.Land(bad);
        for (int x = 60; x <= 160; x += 4) for (int z = -50; z <= 50; z += 4) bad.set(TownLayout.Land.cell(x, z));
        TownLayout best = null;
        for (int k = 0; k < 12; k++) {
            TownLayout t = TownLayout.trial(k * 7919L, 0, lake);
            if (best == null || t.suits(0, 3) > best.suits(0, 3)) best = t;
        }
        int lanes = 0;
        for (TownLayout.Street s : best.streets()) {
            if (s.way() != TownLayout.Way.LANE && s.way() != TownLayout.Way.CRESCENT) continue;
            int in = 0;
            for (int[] c : s.line()) if (lake.bad(c[0], c[1])) in++;
            if (in * 5 > s.line().size()) lanes++;
        }
        assertEquals(0, lanes, "lanes drawn into the lake");
        int[] common = best.common();
        assertNotNull(common);
        for (int x = common[0]; x <= common[2]; x += 4) for (int z = common[1]; z <= common[3]; z += 4) assertFalse(lake.bad(x, z), "the common in the lake");
        for (TownLayout.Green g : best.greens()) if (g.kind().equals("green")) assertFalse(lake.bad(g.x(), g.z()), "a green in the lake");
    }

    @Test
    void theCommonIsClearOfHouses() {
        for (TownLayout t : some()) {
            int[] c = t.common();
            if (c == null) continue;
            assertEquals(46, c[2] - c[0]);
            assertEquals(46, c[3] - c[1]);
            for (TownPlan.Lot l : t.lots()) {
                int[] b = TownPlan.box(l);
                assertTrue(b[2] < c[0] || b[0] > c[2] || b[3] < c[1] || b[1] > c[3], t.note() + ": a lot on the common at " + l.x() + "," + l.z());
            }
            // One street runs through it, and no other.
            Set<Integer> through = new HashSet<>();
            for (int x = c[0]; x <= c[2]; x++) for (int z = c[1]; z <= c[3]; z++) if (t.isStreet(x, z)) through.add(t.streetAt(x, z));
            assertEquals(1, through.size(), t.note() + ": streets through the common " + through);
        }
    }

    @Test
    void theCornersHaveRoomForTheirPosts() {
        for (TownLayout t : some()) {
            assertFalse(t.corners().isEmpty());
            for (TownLayout.Corner c : t.corners()) {
                assertFalse(t.isStreet(c.px(), c.pz()), t.note() + ": a post in the street");
                assertNotEquals(c.one(), c.other());
                assertTrue(c.one() > 0 && c.other() > 0);
            }
        }
    }

    @Test
    void noTwoDoorsHaveOneNumber() {
        for (TownLayout t : some()) {
            Set<String> had = new HashSet<>();
            int twice = 0, all = 0;
            for (TownPlan.Lot l : t.lots()) {
                if (l.kind() != TownPlan.Kind.LOT) continue;
                int[] f = TownPlan.front(l);
                if (t.old(f[0], f[1]) || t.part(f[0], f[1]) == 0) continue;
                all++;
                if (!had.add(t.part(f[0], f[1]) + ":" + t.number(f[0], f[1]))) twice++;
            }
            assertTrue(twice * 50 <= all, t.note() + ": " + twice + " of " + all + " doors with a number somebody else has");
        }
    }

    @Test
    void everyCellIsPavedOnce() {
        for (TownLayout t : some()) {
            int reach = TownPlan.reach(6);
            Set<Long> paved = new HashSet<>();
            for (int[] c : t.paving(reach)) {
                assertTrue(t.isStreet(c[0], c[1]));
                assertTrue(paved.add(TownPlan.cellKey(c[0], c[1])), "paved twice");
            }
            for (int x = -reach; x <= reach; x++) for (int z = -reach; z <= reach; z++) {
                if (!t.isStreet(x, z) || t.old(x, z) || Math.abs(x) <= TownPlan.AVENUE || Math.abs(z) <= TownPlan.AVENUE) continue;
                assertTrue(paved.contains(TownPlan.cellKey(x, z)), t.note() + ": never paved: " + x + "," + z);
            }
        }
    }

    /** [kept429] What is kept with a plan may be worked out of other things kept with it, whichever is asked for first. */
    @Test
    void keptOutOfWhatIsKept() {
        TownLayout t = TownLayout.of(409L, 1);
        for (int i = 0; i < 200; i++) {
            int n = i;
            Object got = t.kept.computeIfAbsent("outer" + i, k -> {
                int sum = 0;
                for (int j = 0; j < 40; j++) sum += (Integer) t.kept.computeIfAbsent("inner" + n + "/" + j, q -> 1);
                return sum + (t.isPark(0, 0) ? 1 : 0);
            });
            assertEquals(40, got);
            assertSame(got, t.kept.computeIfAbsent("outer" + i, k -> fail("worked out twice")));
        }
    }
}
