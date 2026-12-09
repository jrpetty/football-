package com.jrpetty.mcassistant.village;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.ToIntFunction;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * [bigdesign] The bigger premises (tools/premises_design.py): every trade that grows has its base drawing, a "_large" and
 * a "_grand", in that order of size, and each holds strictly more of its trade's working parts than the one under it.
 * Read from the drawings as the game reads them (BlueprintSoundnessTest's reader and legend), so this is the contract
 * the business mechanics count capacity by:
 * <ul>
 * <li>every drawing parses, and every "_large" has its "_grand" and its base (and the other way about);</li>
 * <li>a "_large" is at most 17 across and 17 deep and two storeys; a "_grand" at most 25 across, 23 deep, two to four
 *     storeys (its whole extent: eaves, steps and lamp posts included);</li>
 * <li>each tier holds strictly more than the one under it of every part its trade works with: counters (casks with
 *     nothing on them) and stock (chests and casks) for a shop, tables, chairs and kitchen stations for a restaurant,
 *     ovens for a bakery, brewing stands and cauldrons for a brewery, beds for an inn, forges and anvils for a smithy,
 *     tellers' desks and the vault for a bank...</li>
 * </ul>
 */
class BigPremisesTest {

    static final String LARGE = "_large", GRAND = "_grand";

    /** A drawing's cells by kind, as the business mechanics count them. */
    static int part(BlueprintSoundnessTest.Drawing d, String... parts) {
        Set<String> want = Set.of(parts);
        int n = 0;
        for (BlueprintSoundnessTest.Cell c : BlueprintSoundnessTest.cells(d)) if (want.contains(c.key().part())) n++;
        return n;
    }

    /** Counters: a cask with nothing on it (Cafe.counters), its wares set out on top. */
    static int counters(BlueprintSoundnessTest.Drawing d) {
        int n = 0;
        for (BlueprintSoundnessTest.Cell c : BlueprintSoundnessTest.cells(d)) {
            if ("BARREL".equals(c.key().part()) && d.key(c.dx(), c.h() + 1, c.dz()) == null) n++;
        }
        return n;
    }

    /** The chairs at tables (DiningPlaces): a stair the right way up beside a post with a cloth on it, looking at it. */
    static int seats(BlueprintSoundnessTest.Drawing d) {
        int n = 0;
        for (BlueprintSoundnessTest.Cell c : BlueprintSoundnessTest.cells(d)) {
            if (!BlueprintSoundnessTest.lowStair(c.key())) continue;
            int[] s = BlueprintSoundnessTest.step(c.key().way());
            int px = c.dx() - s[0], pz = c.dz() - s[1];
            BlueprintSoundnessTest.Key post = d.key(px, c.h(), pz), cloth = d.key(px, c.h() + 1, pz);
            if (post != null && "FENCE".equals(post.part()) && cloth != null && "CARPET".equals(cloth.part())) n++;
        }
        return n;
    }

    /** Tables: a post with a cloth on it and a chair that faces it (one diner's place). */
    static int tables(BlueprintSoundnessTest.Drawing d) {
        int n = 0;
        for (BlueprintSoundnessTest.Cell c : BlueprintSoundnessTest.cells(d)) {
            if (!"FENCE".equals(c.key().part())) continue;
            BlueprintSoundnessTest.Key cloth = d.key(c.dx(), c.h() + 1, c.dz());
            if (cloth == null || !"CARPET".equals(cloth.part())) continue;
            boolean chair = false;
            for (int[] n4 : new int[][]{ { 1, 0 }, { -1, 0 }, { 0, 1 }, { 0, -1 } }) {
                BlueprintSoundnessTest.Key k = d.key(c.dx() + n4[0], c.h(), c.dz() + n4[1]);
                if (k == null || !"ROOF_STAIR".equals(k.style())) continue;
                int[] s = BlueprintSoundnessTest.step(k.way());
                if (c.dx() + n4[0] - s[0] == c.dx() && c.dz() + n4[1] - s[1] == c.dz()) chair = true;
            }
            if (chair) n++;
        }
        return n;
    }

    static final Map<String, ToIntFunction<BlueprintSoundnessTest.Drawing>> METRIC = new LinkedHashMap<>();

    static {
        METRIC.put("counters", BigPremisesTest::counters);
        METRIC.put("stock", d -> part(d, "CHEST", "BARREL"));
        METRIC.put("tables", BigPremisesTest::tables);
        METRIC.put("seats", BigPremisesTest::seats);
        METRIC.put("kitchen", d -> part(d, "FURNACE", "SMOKER", "CAMPFIRE", "BREWING"));
        METRIC.put("ovens", d -> part(d, "FURNACE", "SMOKER"));
        METRIC.put("brewing", d -> part(d, "BREWING"));
        METRIC.put("cauldrons", d -> part(d, "CAULDRON"));
        METRIC.put("beds", d -> part(d, "BED"));
        METRIC.put("anvils", d -> part(d, "ANVIL"));
        METRIC.put("grindstones", d -> part(d, "GRINDSTONE"));
        METRIC.put("looms", d -> part(d, "LOOM"));
        METRIC.put("benches", d -> part(d, "CRAFTING_TABLE"));
        METRIC.put("desks", d -> part(d, "LECTERN"));
        METRIC.put("hearths", d -> part(d, "CAMPFIRE", "FURNACE", "SMOKER"));
    }

    /** What each trade's premises must hold more of at each tier. A trade that grows is named here. */
    static final Map<String, List<String>> GROWS = new LinkedHashMap<>();

    static {
        GROWS.put("shop", List.of("counters", "stock"));
        GROWS.put("restaurant", List.of("tables", "seats", "kitchen"));
        GROWS.put("cafe", List.of("tables", "seats", "counters", "kitchen"));
        GROWS.put("tavern", List.of("tables", "seats", "counters", "hearths"));
        GROWS.put("bakery", List.of("ovens", "counters", "stock"));
        GROWS.put("brewery", List.of("brewing", "cauldrons", "stock"));
        GROWS.put("inn", List.of("beds", "tables", "seats"));
        GROWS.put("smithy", List.of("ovens", "anvils", "grindstones", "cauldrons"));
        GROWS.put("workshop", List.of("looms", "benches", "stock", "ovens", "cauldrons"));
        GROWS.put("store", List.of("counters", "stock", "benches"));
        GROWS.put("bank", List.of("counters", "desks", "stock"));
        GROWS.put("postoffice", List.of("counters", "desks", "stock"));
        GROWS.put("market", List.of("counters", "stock", "benches"));
        GROWS.put("tradingpost", List.of("counters", "stock", "desks"));
        GROWS.put("auction", List.of("counters", "desks", "stock"));
    }

    static Map<String, BlueprintSoundnessTest.Drawing> byName() throws IOException {
        Map<String, BlueprintSoundnessTest.Drawing> out = new HashMap<>();
        for (BlueprintSoundnessTest.Drawing d : BlueprintSoundnessTest.drawn()) out.put(d.name, d);
        return out;
    }

    static String base(String name) {
        if (name.endsWith(LARGE)) return name.substring(0, name.length() - LARGE.length());
        if (name.endsWith(GRAND)) return name.substring(0, name.length() - GRAND.length());
        return name;
    }

    /** The storeys folk walk in: the layers with nine or more places to stand indoors on a floor (a stair's steps, the
     *  tops of the casks and the sills are not floors). */
    static int storeys(BlueprintSoundnessTest.Drawing d) {
        Set<Long> reach = BlueprintSoundnessTest.walk(d);
        Set<Long> ring = BlueprintSoundnessTest.ring(d);
        Map<Integer, Integer> per = new HashMap<>();
        for (long k : reach) {
            int x = (int) ((k >> 40) & 0xfffff), h = (int) ((k >> 20) & 0xfffff), z = (int) (k & 0xfffff);
            x = x >= 0x80000 ? x - 0x100000 : x;
            h = h >= 0x80000 ? h - 0x100000 : h;
            z = z >= 0x80000 ? z - 0x100000 : z;
            if (!BlueprintSoundnessTest.within(ring, x, z) || !BlueprintSoundnessTest.covered(d, x, h, z)) continue;
            BlueprintSoundnessTest.Key under = d.key(x, h - 1, z);           // on the boards (not a cask, a stair or a sill)
            if (under == null || !"BLOCK".equals(under.part()) || BlueprintSoundnessTest.shape(under) != BlueprintSoundnessTest.Shape.FULL) continue;
            per.merge(h, 1, Integer::sum);
        }
        int n = 0;
        for (int v : per.values()) if (v >= 9) n++;
        return n;
    }

    private static void report(String what, List<String> faults) {
        StringBuilder sb = new StringBuilder(what).append(": ").append(faults.size()).append(faults.size() == 1 ? " fault" : " faults");
        for (String f : faults) sb.append("\n  ").append(f);
        assertTrue(faults.isEmpty(), sb.toString());
    }

    @Test
    @DisplayName("[bigdesign] every tier is drawn in its pair, over its base: a _large, a _grand, and the base they grow from")
    void tiersInPairs() throws IOException {
        Map<String, BlueprintSoundnessTest.Drawing> all = byName();
        List<String> faults = new ArrayList<>();
        Set<String> bases = new TreeSet<>();
        for (String n : all.keySet()) if (!base(n).equals(n)) bases.add(base(n));
        for (String b : bases) {
            for (String n : List.of(b, b + LARGE, b + GRAND)) if (!all.containsKey(n)) faults.add(b + ": no drawing " + n);
            if (!GROWS.containsKey(b)) faults.add(b + ": tiers drawn, but nothing in GROWS says what they hold more of");
            for (String n : List.of(b + LARGE, b + GRAND)) {
                BlueprintSoundnessTest.Drawing d = all.get(n);
                if (d != null && (!d.unknown.isEmpty() || d.cells.isEmpty())) faults.add(n + ": does not read (" + d.unknown + ")");
            }
        }
        for (String b : GROWS.keySet()) if (!bases.contains(b)) faults.add(b + ": in GROWS, but its tiers are not drawn");
        assertTrue(bases.size() >= 10, "the trades that grow: " + bases);
        report("tiers", faults);
    }

    @Test
    @DisplayName("[bigdesign] a _large is at most 17 x 17 and two storeys; a _grand at most 25 x 23 and two to four storeys")
    void tiersWithinTheirLots() throws IOException {
        List<String> faults = new ArrayList<>();
        for (BlueprintSoundnessTest.Drawing d : byName().values()) {
            boolean large = d.name.endsWith(LARGE), grand = d.name.endsWith(GRAND);
            if (!large && !grand) continue;
            int w = d.maxX - d.minX + 1, deep = d.maxZ - d.minZ + 1;
            int wMax = large ? 17 : 25, dMax = large ? 17 : 23;
            if (w > wMax || deep > dMax) faults.add(d.name + ": " + w + " x " + deep + ", over " + wMax + " x " + dMax);
            // on the ground (its footing, steps, yard, lamps: layers -1 and 0) a _grand fits a block of the town's plan,
            // twenty-one each way; its eaves and anything upstairs may reach out over that
            int gx0 = Integer.MAX_VALUE, gx1 = Integer.MIN_VALUE, gz0 = Integer.MAX_VALUE, gz1 = Integer.MIN_VALUE;
            for (long k : d.cells.keySet()) {
                int dx = (int) (k >> 40), h = (int) ((k >> 20) & 0xfffff), dz = (int) (k & 0xfffff);
                dx = dx << 12 >> 12; h = h << 12 >> 12; dz = dz << 12 >> 12;
                if (h > 0) continue;
                gx0 = Math.min(gx0, dx); gx1 = Math.max(gx1, dx); gz0 = Math.min(gz0, dz); gz1 = Math.max(gz1, dz);
            }
            int gw = gx1 - gx0 + 1, gd = gz1 - gz0 + 1, gMax = large ? 17 : 21;
            if (gw > gMax || gd > gMax) faults.add(d.name + ": " + gw + " x " + gd + " on the ground, over " + gMax + " x " + gMax);
            int s = storeys(d);
            if (large && (s < 2 || s > 2)) faults.add(d.name + ": " + s + " storeys, a _large has two");
            if (grand && (s < 2 || s > 4)) faults.add(d.name + ": " + s + " storeys, a _grand has two to four");
            BlueprintSoundnessTest.Drawing b = byName().get(base(d.name));
            if (b != null) {
                int bw = b.maxX - b.minX + 1, bd = b.maxZ - b.minZ + 1;
                if (w * deep <= bw * bd && large) faults.add(d.name + ": no bigger on the ground than " + b.name + " (" + w + " x " + deep + " to " + bw + " x " + bd + ")");
            }
        }
        report("tier sizes", faults);
    }

    @Test
    @DisplayName("[bigdesign] each tier holds strictly more of its trade's working parts than the one under it")
    void eachTierHoldsMore() throws IOException {
        Map<String, BlueprintSoundnessTest.Drawing> all = byName();
        List<String> faults = new ArrayList<>();
        StringBuilder table = new StringBuilder();
        for (Map.Entry<String, List<String>> e : GROWS.entrySet()) {
            String b = e.getKey();
            BlueprintSoundnessTest.Drawing d0 = all.get(b), d1 = all.get(b + LARGE), d2 = all.get(b + GRAND);
            if (d0 == null || d1 == null || d2 == null) continue;
            table.append("\n  ").append(b).append(":");
            for (String m : e.getValue()) {
                ToIntFunction<BlueprintSoundnessTest.Drawing> f = METRIC.get(m);
                int a = f.applyAsInt(d0), l = f.applyAsInt(d1), g = f.applyAsInt(d2);
                table.append(" ").append(m).append(" ").append(a).append("/").append(l).append("/").append(g);
                if (!(a < l && l < g)) faults.add(b + ": " + m + " " + a + " -> " + l + " -> " + g + " (each tier wants more than the last)");
            }
        }
        System.out.println("[bigdesign] parts, base/large/grand:" + table);
        report("parts by tier", faults);
    }
}
