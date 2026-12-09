package com.jrpetty.mcassistant.entity;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * [biggrow] A business outgrowing its premises, by the arithmetic (GrowthMath): busy, short of room and able to pay, it grows;
 * busy with room to spare, or short of room and losing money, it doesn't; a drawing's counters, seats, tables, ovens and
 * shelves counted off it; rent and running costs growing with the floor; the builders' rough price.
 */
class GrowthMathTest {

    // ------------------------------------------------------------------ the decision

    /** Two good weeks (80 and 70 coins on 400 of takings), a steady owner, a 500-coin place that brings a third more trade. */
    private static GrowthMath.Case busy(int shortDays, long net, long prev, long funds, long cost) {
        return new GrowthMath.Case(net, prev, 40000, net > 0 && prev > 0 ? 0 : 3, shortDays, funds, cost, 0.33, 0, true);
    }

    @Test
    void busyConstrainedAndAbleToPayGrows() {
        GrowthMath.Verdict v = GrowthMath.decide(busy(12, 8000, 7000, 90000, 50000));
        assertTrue(v.grow(), v.why());
        assertTrue(v.why().contains("short of room 12 days"), v.why());
    }

    @Test
    void busyButNotShortOfRoomDoesNotGrow() {
        GrowthMath.Verdict v = GrowthMath.decide(busy(3, 8000, 7000, 90000, 50000));
        assertFalse(v.grow(), "trade fits the room");
        assertTrue(v.why().contains("fits the room"), v.why());
    }

    @Test
    void shortOfRoomButLosingMoneyDoesNotGrow() {
        GrowthMath.Verdict v = GrowthMath.decide(busy(14, -1500, 2000, 90000, 50000));
        assertFalse(v.grow(), "a business losing money never grows");
        assertTrue(v.why().startsWith("not doing well"), v.why());
        // Merely middling: a sliver of a margin.
        GrowthMath.Verdict thin = GrowthMath.decide(new GrowthMath.Case(500, 600, 30000, 0, 14, 90000, 70000, 0.33, 0, true));
        assertFalse(thin.grow(), thin.why());
    }

    @Test
    void notAbleToPayDoesNotGrow() {
        GrowthMath.Verdict v = GrowthMath.decide(busy(12, 8000, 7000, 20000, 50000));
        assertFalse(v.grow(), v.why());
        assertTrue(v.why().startsWith("can't raise"), v.why());
    }

    @Test
    void nerveMovesIt() {
        // Nine days short: enough for a bold owner, not a steady one.
        assertFalse(GrowthMath.decide(new GrowthMath.Case(8000, 7000, 40000, 0, 9, 90000, 50000, 0.33, 0, true)).grow());
        assertTrue(GrowthMath.decide(new GrowthMath.Case(8000, 7000, 40000, 0, 9, 90000, 50000, 0.33, 3, true)).grow());
        // A slow payback (92000 / (8000 x 0.33) = 35 weeks): a bold owner waits that long, a steady or a cautious one doesn't.
        assertTrue(GrowthMath.decide(new GrowthMath.Case(8000, 7000, 40000, 0, 14, 200000, 92000, 0.33, 3, true)).grow());
        assertFalse(GrowthMath.decide(new GrowthMath.Case(8000, 7000, 40000, 0, 14, 200000, 92000, 0.33, 0, true)).grow());
        assertFalse(GrowthMath.decide(new GrowthMath.Case(8000, 7000, 40000, 0, 14, 200000, 92000, 0.33, -2, true)).grow());
        // Three fifths of the price to hand is enough for a bold owner, not for a cautious one.
        assertTrue(GrowthMath.decide(new GrowthMath.Case(8000, 7000, 40000, 0, 14, 31000, 50000, 0.33, 3, true)).grow());
        assertFalse(GrowthMath.decide(new GrowthMath.Case(8000, 7000, 40000, 0, 14, 31000, 50000, 0.33, -2, true)).grow());
        // No bigger drawing here (the age, the town): never.
        assertFalse(GrowthMath.decide(new GrowthMath.Case(9000, 9000, 30000, 0, 14, 900000, 70000, 1.0, 3, false)).grow());
    }

    // ------------------------------------------------------------------ a drawing's capacity

    private static Path blueprints() {
        Path p = Path.of(System.getProperty("user.dir")).toAbsolutePath();
        Path here = p.resolve("src/main/resources/data/mc_assistant/blueprints");
        return Files.isDirectory(here) ? here : p.resolve("mc-assistant-neoforge/src/main/resources/data/mc_assistant/blueprints");
    }

    /** The legend's parts and styles for the marks a capacity counts (the rest are walls and air to it). */
    private static final Map<Character, String[]> MARKS = new HashMap<>();
    static {
        for (char c : "FfwSWLR#Z".toCharArray()) MARKS.put(c, new String[]{ "BLOCK", c == 'f' ? "FLOOR" : c == 'W' ? "WALL" : c == 'L' ? "POST" : "GENERIC" });
        for (char c : "<>^v".toCharArray()) MARKS.put(c, new String[]{ "BLOCK", "ROOF_STAIR" });
        MARKS.put('k', new String[]{ "BLOCK", "STONE_STAIR" });
        MARKS.put('G', new String[]{ "WINDOW", "PANE" });
        MARKS.put('D', new String[]{ "DOOR", "NONE" });
        MARKS.put('P', new String[]{ "FENCE", "NONE" });
        MARKS.put('X', new String[]{ "CARPET", "NONE" });
        MARKS.put('Q', new String[]{ "BARREL", "NONE" });
        for (char c : "Cc()".toCharArray()) MARKS.put(c, new String[]{ "CHEST", "NONE" });
        for (char c : "Bb[]".toCharArray()) MARKS.put(c, new String[]{ "BED", "NONE" });
        for (char c : "U123".toCharArray()) MARKS.put(c, new String[]{ "FURNACE", "NONE" });
        MARKS.put('M', new String[]{ "SMOKER", "NONE" });
        MARKS.put('T', new String[]{ "CRAFTING_TABLE", "NONE" });
        MARKS.put('I', new String[]{ "BREWING", "NONE" });
        MARKS.put('&', new String[]{ "CAULDRON", "NONE" });
        MARKS.put('h', new String[]{ "CAMPFIRE", "NONE" });
    }

    /** A drawing read into spots the way Blueprints reads it (the middle row and column its centre line). */
    static List<GrowthMath.Spot> read(List<String> lines) {
        List<GrowthMath.Spot> out = new ArrayList<>();
        Integer layer = null;
        List<String> rows = new ArrayList<>();
        List<String> all = new ArrayList<>(lines);
        all.add("layer 999");
        for (String raw : all) {
            String line = raw.stripTrailing();
            if (line.startsWith("#") || line.isBlank() || line.startsWith("name ")) continue;
            if (line.startsWith("layer ")) {
                if (layer != null) {
                    int depth = rows.size(), width = 0;
                    for (String r : rows) width = Math.max(width, r.length());
                    for (int i = 0; i < depth; i++) {
                        String row = rows.get(i);
                        for (int j = 0; j < row.length(); j++) {
                            String[] m = MARKS.get(row.charAt(j));
                            if (m != null) out.add(new GrowthMath.Spot(m[0], m[1], j - (width - 1) / 2, layer, (depth - 1) / 2 - i));
                        }
                    }
                }
                layer = Integer.parseInt(line.substring(6).trim());
                rows = new ArrayList<>();
                continue;
            }
            rows.add(line);
        }
        return out;
    }

    @Test
    void theRestaurantsCapacityIsCountedOffItsDrawing() throws IOException {
        GrowthMath.Capacity c = GrowthMath.capacity(read(Files.readAllLines(blueprints().resolve("restaurant.txt"), StandardCharsets.UTF_8)));
        assertEquals(6, c.tables(), "six tables with cloths: " + c);
        assertEquals(6, c.seats(), "a chair at each: " + c);
        assertTrue(c.stations() >= 4, "the smoker, the oven, the bench, the brewing stand, the sink: " + c);
        assertEquals(9, c.width(), "nine across on the ground: " + c);
        assertEquals(1, c.storeys(), "one storey and a loft: " + c);
        assertTrue(c.staff() >= 3, "work for a few hands: " + c);
    }

    @Test
    void theShopsCountersAndShelves() throws IOException {
        GrowthMath.Capacity c = GrowthMath.capacity(read(Files.readAllLines(blueprints().resolve("shop.txt"), StandardCharsets.UTF_8)));
        assertEquals(2, c.counters(), "the counter of casks across the room, a gap in the middle to get behind: " + c);
        assertTrue(c.stock() >= 5, "the chests, the casks on casks and the casks by the walls: " + c);
        assertEquals(0, c.seats(), "no chairs in a shop: " + c);
    }

    @Test
    void aBiggerDrawingHoldsMoreAndOnTwoStoreys() {
        // A made-up hall of two storeys: ten tables and chairs on each floor, a kitchen of four ovens, shelves.
        List<String> d = new ArrayList<>();
        d.add("layer -1");
        for (int i = 0; i < 9; i++) d.add("fffffffffffff");
        for (int floor : new int[]{ 0, 4 }) {
            if (floor == 4) {
                d.add("layer 3");
                for (int i = 0; i < 9; i++) d.add("fffffffffffff");
            }
            d.add("layer " + floor);
            d.add("WWWWWWWWWWWWW");
            d.add("WUUUUCCCCQQQW");
            d.add("W...........W");
            d.add("W<P>.<P>.<P>W");
            d.add("W...........W");
            d.add("W<P>.<P>.<P>W");
            d.add("W...........W");
            d.add("W..<P>.<P>..W");
            d.add("WWWWWWDWWWWWW");
            d.add("layer " + (floor + 1));
            d.add("WWWWWWWWWWWWW");
            d.add("W...........W");
            d.add("W...........W");
            d.add("W.X...X...X.W");
            d.add("W...........W");
            d.add("W.X...X...X.W");
            d.add("W...........W");
            d.add("W...X...X...W");
            d.add("WWWWWWWWWWWWW");
            d.add("layer " + (floor + 2));
            for (int i = 0; i < 9; i++) d.add(i == 0 || i == 8 ? "WWWWWWWWWWWWW" : "W...........W");
        }
        GrowthMath.Capacity c = GrowthMath.capacity(read(d));
        assertEquals(16, c.tables(), "eight tables a floor: " + c);
        assertEquals(32, c.seats(), "a chair either side of every table: " + c);
        assertEquals(8, c.stations(), "four ovens a floor: " + c);
        assertEquals(2, c.storeys(), "two storeys: " + c);
        assertEquals(13, c.width(), c.toString());
        assertTrue(c.staff() > 3 && c.staff() <= 12, "work for more hands, never more than twelve: " + c);
    }

    // ------------------------------------------------------------------ what it costs to keep, and to build

    @Test
    void rentAndRunningCostsGrowWithTheFloorAndSlowerThanIt() {
        assertEquals(1.0, GrowthMath.sizeFactor(49, 49), 1e-9);
        assertEquals(1.0, GrowthMath.sizeFactor(30, 49), 1e-9, "never under the small one's");
        double f = GrowthMath.sizeFactor(196, 49);                          // four times the floor
        assertTrue(f > 2.5 && f < 3.0, "four times the floor, under three times the rent: " + f);
        assertEquals(6.0, GrowthMath.sizeFactor(4900, 49), 1e-9, "never over six");
        assertEquals(Math.round(120 * f), GrowthMath.rent(120, f));
        assertEquals(1, GrowthMath.lights(1.0));
        assertEquals(3, GrowthMath.lights(f));
    }

    @Test
    void theRoughPriceAddsUpAsTheBuildersQuote() {
        // 1000 blocks at a coin, 20 fittings at two, 10 blocks an hour at a coin an hour, no land:
        // materials 1040, labour 104 hours = 104, overheads 10.4, permit 57.2, margin 115.44: 1327.04, so 1328.
        assertEquals(1328, GrowthMath.estimate(1000, 1.0, 20, 2.0, 10, 1.0, 0));
        assertEquals(1328 + 200, GrowthMath.estimate(1000, 1.0, 20, 2.0, 10, 1.0, 200), "the land on top");
        assertTrue(GrowthMath.estimate(2000, 1.0, 20, 2.0, 10, 1.0, 0) > GrowthMath.estimate(1000, 1.0, 20, 2.0, 10, 1.0, 0), "a bigger building dearer");
    }

    @Test
    void paybackIsTheCostOverTheGain() {
        assertEquals(50.0, GrowthMath.payback(10000, 1000, 0.2), 1e-9);
        assertTrue(Double.isInfinite(GrowthMath.payback(10000, -10, 0.5)), "a loss never pays it back");
    }
}
