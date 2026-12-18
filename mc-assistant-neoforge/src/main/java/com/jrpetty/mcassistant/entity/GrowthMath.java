package com.jrpetty.mcassistant.entity;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * [biggrow] The arithmetic of a business that has outgrown its premises, in plain Java so it is tested without the game
 * (GrowthMathTest): what a drawing holds (its counters, its seats and tables, its ovens and benches, its beds, its shelves,
 * the hands it can take), how its rent and running costs scale with its size, a builder's rough price for it, and the
 * decision itself. BigPremises feeds it from the world.
 */
public final class GrowthMath {

    private GrowthMath() {}

    // ================================================================== what a drawing holds

    /** One block of a drawing, by the names of its part and style (BuildGoal.Part, Blueprints.Style): across, up, deep. */
    public record Spot(String part, String style, int dx, int h, int dz) {}

    /**
     * What a building can take, counted off its drawing: counters (a cask with nothing on it, served across), seats (a chair
     * at a table, a stool at the bar), tables (a post with a cloth), stations (ovens, stoves, benches, brewing gear), beds,
     * stock (every other chest and cask), the hands it has work for, its floor (blocks of ground), its storeys, and its
     * footing's width and depth.
     */
    public record Capacity(int counters, int seats, int tables, int stations, int beds, int stock, int staff, int floor, int storeys,
                           int width, int depth) {
        /** The most customers it serves at once: a seat each in a dining room, a counter each in a shop, a bed each at an inn. */
        public int served() {
            return Math.max(1, Math.max(seats, Math.max(counters, beds)));
        }

        /** "17 by 15, two storeys". */
        public String sizeWords() {
            return width + " by " + depth + ", " + storeysWord(storeys);
        }

        /** "4 counters, 12 seats, 2 ovens, 9 shelves": what it holds, nothing it hasn't. */
        public String words() {
            StringBuilder sb = new StringBuilder();
            add(sb, counters, "counter", "counters");
            add(sb, seats, "seat", "seats");
            add(sb, tables, "table", "tables");
            add(sb, stations, "oven or bench", "ovens and benches");
            add(sb, beds, "bed", "beds");
            add(sb, stock, "shelf", "shelves");
            return sb.length() == 0 ? "a bare room" : sb.toString();
        }

        private static void add(StringBuilder sb, int n, String one, String many) {
            if (n <= 0) return;
            if (sb.length() > 0) sb.append(", ");
            sb.append(n).append(' ').append(n == 1 ? one : many);
        }
    }

    static String storeysWord(int n) {
        return switch (n) {
            case 1 -> "one storey";
            case 2 -> "two storeys";
            case 3 -> "three storeys";
            case 4 -> "four storeys";
            default -> n + " storeys";
        };
    }

    private static long key(int dx, int h, int dz) {
        return ((long) (dx & 0xfffff) << 40) | ((long) (h & 0xfffff) << 20) | (dz & 0xfffff);
    }

    private static final Set<String> STATIONS = Set.of("FURNACE", "SMOKER", "CAMPFIRE", "BREWING", "CRAFTING_TABLE", "CAULDRON", "ANVIL",
        "LOOM", "GRINDSTONE", "ENCHANTING", "CARTOGRAPHY");

    private static boolean wallish(Spot s) {
        if (s.part().equals("WINDOW") || s.part().equals("DOOR")) return true;
        if (!s.part().equals("BLOCK")) return false;
        return switch (s.style()) {
            case "WALL", "POST", "MASONRY", "BRICK", "WALL_LOW", "GENERIC", "GLASS" -> true;
            default -> false;
        };
    }

    private static boolean stair(Spot s) {
        return s.part().equals("BLOCK") && (s.style().equals("ROOF_STAIR") || s.style().equals("STONE_STAIR"));
    }

    /** What a drawing holds, counted from its blocks (the game reads the same from the building as it stands). */
    public static Capacity capacity(List<Spot> cells) {
        Map<Long, Spot> at = new HashMap<>();
        for (Spot s : cells) at.put(key(s.dx(), s.h(), s.dz()), s);
        int counters = 0, seats = 0, tables = 0, stations = 0, beds = 0, stock = 0;
        int x0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, z0 = Integer.MAX_VALUE, z1 = Integer.MIN_VALUE;
        Set<Long> ground = new HashSet<>();
        Map<Integer, Integer> floors = new HashMap<>(), walls = new HashMap<>();
        Set<Long> casks = new HashSet<>();
        for (Spot s : cells) {
            if (s.h() <= 0) {
                ground.add(((long) s.dx() << 32) ^ (s.dz() & 0xffffffffL));
                x0 = Math.min(x0, s.dx()); x1 = Math.max(x1, s.dx());
                z0 = Math.min(z0, s.dz()); z1 = Math.max(z1, s.dz());
            }
            if (s.part().equals("BLOCK") && s.style().equals("FLOOR")) floors.merge(s.h(), 1, Integer::sum);
            if (wallish(s)) walls.merge(s.h(), 1, Integer::sum);
            switch (s.part()) {
                case "BARREL" -> {
                    if (!at.containsKey(key(s.dx(), s.h() + 1, s.dz()))
                        && (open(at, s.dx(), s.h(), s.dz() + 1) && open(at, s.dx(), s.h(), s.dz() - 1)
                            || open(at, s.dx() + 1, s.h(), s.dz()) && open(at, s.dx() - 1, s.h(), s.dz()))) casks.add(key(s.dx(), s.h(), s.dz()));
                    else stock++;
                }
                case "CHEST", "STOREHOUSE" -> stock++;
                case "BED" -> beds++;
                case "FENCE" -> {
                    Spot top = at.get(key(s.dx(), s.h() + 1, s.dz()));
                    if (top != null && top.part().equals("CARPET")) tables++;
                }
                default -> {
                    if (STATIONS.contains(s.part())) stations++;
                }
            }
        }
        // A seat: a stair the right way up at the height of a table's post or a counter's cask beside it, not a roof's.
        for (Spot s : cells) {
            if (!stair(s) || s.h() < 0) continue;
            boolean byTable = false;
            for (int[] d : new int[][]{ { 1, 0 }, { -1, 0 }, { 0, 1 }, { 0, -1 } }) {
                Spot n = at.get(key(s.dx() + d[0], s.h(), s.dz() + d[1]));
                if (n == null) continue;
                if (n.part().equals("FENCE") || n.part().equals("BARREL") && !at.containsKey(key(n.dx(), n.h() + 1, n.dz()))) { byTable = true; break; }
            }
            if (byTable && !at.containsKey(key(s.dx(), s.h() + 1, s.dz()))) seats++;
        }
        // A counter: a run of casks served across (nothing on them, floor before and behind), however long.
        Set<Long> seen = new HashSet<>();
        for (Spot s : cells) {
            long k = key(s.dx(), s.h(), s.dz());
            if (!s.part().equals("BARREL") || !casks.contains(k) || !seen.add(k)) continue;
            counters++;
            java.util.ArrayDeque<int[]> todo = new java.util.ArrayDeque<>();
            todo.add(new int[]{ s.dx(), s.dz() });
            while (!todo.isEmpty()) {
                int[] c = todo.poll();
                for (int[] d : new int[][]{ { 1, 0 }, { -1, 0 }, { 0, 1 }, { 0, -1 } }) {
                    long n = key(c[0] + d[0], s.h(), c[1] + d[1]);
                    if (casks.contains(n) && seen.add(n)) todo.add(new int[]{ c[0] + d[0], c[1] + d[1] });
                }
            }
        }
        int width = x0 == Integer.MAX_VALUE ? 0 : x1 - x0 + 1, depth = z0 == Integer.MAX_VALUE ? 0 : z1 - z0 + 1;
        // The storeys: the ground floor, and every floor of boards with a room's walls round it (half the ring, not a loft's
        // gables).
        int ring = Math.max(4, width + depth);
        int storeys = 1;
        for (Map.Entry<Integer, Integer> e : floors.entrySet()) {
            int h = e.getKey();
            if (h < 1 || e.getValue() < Math.max(6, ground.size() / 4)) continue;
            if (walls.getOrDefault(h + 1, 0) >= ring && walls.getOrDefault(h + 2, 0) >= ring) storeys++;
        }
        int staff = Math.max(1, Math.min(MOST_HANDS, ceil(counters, 2) + ceil(stations, 2) + ceil(tables, 4) + ceil(beds, 6)));
        return new Capacity(counters, seats, tables, stations, beds, stock, staff, ground.size(), storeys, width, depth);
    }

    /** Room to stand: nothing there, or only a rug, a light or a flower. */
    private static boolean open(Map<Long, Spot> at, int dx, int h, int dz) {
        Spot s = at.get(key(dx, h, dz));
        return s == null || s.part().equals("CARPET") || s.part().equals("TORCH") || s.part().equals("LANTERN") || s.part().equals("FLOWER");
    }

    /** The most hands any one building finds work for. */
    static final int MOST_HANDS = 12;

    static int ceil(int a, int b) {
        return a <= 0 ? 0 : (a + b - 1) / b;
    }

    // ================================================================== what a bigger building costs to keep

    /** Rent and running costs grow with the floor, a little slower than it (a big house is cheaper a block): floor over
     *  the small one's to the seven tenths, never under one nor over six. */
    public static double sizeFactor(int floorNow, int floorBase) {
        if (floorBase <= 0 || floorNow <= floorBase) return 1.0;
        return Math.max(1.0, Math.min(6.0, Math.pow(floorNow / (double) floorBase, 0.7)));
    }

    /** A day's rent, pennies: the base rent by the size factor. */
    public static long rent(long baseRentPence, double factor) {
        return Math.round(baseRentPence * factor);
    }

    /** Torches a day to light it: one, and one more for each step up in size. */
    public static int lights(double factor) {
        return Math.max(1, (int) Math.round(factor));
    }

    // ================================================================== a rough price, before the builders' quote

    /**
     * The builders' price as their quote reckons it (BuildOrders): the materials, the labour at so many blocks an hour and
     * a wage an hour, a tenth on the labour for the tools and the foreman, a twentieth of the works for the permit, a tenth
     * for the builders' margin, and the land. Coins, rounded up.
     */
    public static int estimate(int blocks, double blockPrice, int fittings, double fittingPrice, double blocksAnHour, double hourly, double land) {
        double materials = blocks * blockPrice + fittings * fittingPrice;
        double hours = (blocks + fittings * 2.0) / Math.max(0.1, blocksAnHour);
        double labour = hours * hourly;
        double overheads = labour * 0.10;
        double permit = Math.max(2, (materials + labour) * 0.05);
        double margin = (materials + labour + overheads) * 0.10;
        return (int) Math.ceil(materials + labour + overheads + permit + margin + land - 1e-9);
    }

    /** Weeks for the bigger place to pay for itself at this week's profit, with a share more trade for the room it adds. */
    public static double payback(long cost, long weeklyNet, double uplift) {
        double gain = weeklyNet * Math.max(0.0, uplift);
        return gain <= 0 ? Double.POSITIVE_INFINITY : cost / gain;
    }

    // ================================================================== the decision

    /** Days of the last fortnight that must have found it short of room; the weeks it will wait for the place to pay. */
    static final int WINDOW = 14, NEED_DAYS = 10, BOLD_DAYS = 8, CAUTIOUS_DAYS = 12;
    static final double PAYBACK_WEEKS = 30, BOLD_WEEKS = 40, CAUTIOUS_WEEKS = 20;
    /** The least margin on its takings it calls doing well (in the hundred). */
    static final int MIN_MARGIN = 6;

    /**
     * What its books and its premises say: last week's and the week before's profit and its takings (pennies), the days in a
     * row it ran at a loss, how many of the last fortnight's days it was short of room, what it can raise (its till over a
     * float, its owners' savings, what its lender would lend), the bigger place's cost all told, the share more trade the
     * room should bring, its owner's nerve (Temperament.drive: bold over one, cautious under nought), and whether a bigger
     * drawing is open to it here at all.
     */
    public record Case(long net7, long net7prev, long revenue7, int lossDays, int shortDays, long funds, long cost, double uplift,
                       int nerve, boolean allowed) {}

    /** Grow or not, and why in a few words. */
    public record Verdict(boolean grow, String why) {}

    public static Verdict decide(Case c) {
        if (!c.allowed()) return new Verdict(false, "no bigger premises to be had here yet");
        if (c.revenue7 <= 0 || c.net7 <= 0 || c.net7prev <= 0 || c.lossDays > 0) {
            return new Verdict(false, "not doing well enough to think of it: " + (c.net7 <= 0 ? "the week ran at a loss" : "a bad week the week before"));
        }
        if (c.net7 * 100 < c.revenue7 * MIN_MARGIN) return new Verdict(false, "too thin a margin to borrow against (" + c.net7 * 100 / c.revenue7 + "%)");
        int days = c.nerve >= 2 ? BOLD_DAYS : c.nerve < 0 ? CAUTIOUS_DAYS : NEED_DAYS;
        if (c.shortDays < days) return new Verdict(false, "its trade fits the room it has (short of room " + c.shortDays + " days of " + WINDOW + ")");
        if (c.cost <= 0) return new Verdict(false, "no price for it yet");
        // What it must raise before it signs: the whole price for a cautious owner, four fifths for a steady one (the balance out
        // of the trade while it is built), three fifths for a bold one.
        long need = Math.round(c.cost * (c.nerve >= 2 ? 0.6 : c.nerve < 0 ? 1.0 : 0.8));
        if (c.funds < need) return new Verdict(false, "can't raise it: " + c.funds / 100 + " of the " + need / 100 + " coins it would want to hand and to borrow");
        double weeks = payback(c.cost, c.net7, c.uplift);
        double most = c.nerve >= 2 ? BOLD_WEEKS : c.nerve < 0 ? CAUTIOUS_WEEKS : PAYBACK_WEEKS;
        if (weeks > most) return new Verdict(false, String.format(Locale.ROOT, "it would take %.0f weeks to pay for itself; %s waits for %.0f at most",
            weeks, c.nerve >= 2 ? "a bold owner" : c.nerve < 0 ? "a cautious owner" : "an owner", most));
        return new Verdict(true, String.format(Locale.ROOT, "short of room %d days of %d, %s profit a week, the place pays for itself in about %.0f weeks",
            c.shortDays, WINDOW, c.net7 / 100, weeks));
    }
}
