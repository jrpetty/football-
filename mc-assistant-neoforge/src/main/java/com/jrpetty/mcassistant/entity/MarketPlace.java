package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.block.TillBlock;
import com.jrpetty.mcassistant.block.TillBlockEntity;
import com.jrpetty.mcassistant.item.TillItems;
import com.jrpetty.mcassistant.village.Ledger;
import com.jrpetty.mcassistant.village.TownPlan;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.WallSignBlock;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.AABB;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * [square6] The market place: the town's stalls on ground of their own just off the square, laid out whole, built whole.
 *
 * <p>The stalls used to stand in the square's four corners, each put up where the square's own fittings (the paving, the
 * board, the well, the benches, the lamps, the camp) left room, and the square's dressing and levelling took bits of them
 * back: a town's market read as four skeletons of fence posts with half an awning. Now the market has its own place:
 * <ul>
 * <li><b>Four layouts</b> ({@link Layout}), each bigger and dearer than the last: a row of three stalls on one lot; a
 *     market square of six round a walkway on two; a covered market of eight under one roof down a central aisle, on two;
 *     a market hall of sixteen in stone, two aisles, on four. Each paved, with a border, a kerb or low fence round it, lamp
 *     posts and an entrance from the street. The town takes the one its size runs to (or the one its leader orders: the
 *     talk menu), and moves up as it grows.</li>
 * <li><b>Its ground</b> ({@link #choose}): lots of the plan near the square, free, level and dry, claimed in the one
 *     register (SiteClaims, and the plan's lots kept off for it), a gap kept from anything else.</li>
 * <li><b>Planned whole, built whole</b>: the whole layout is drawn before a block goes down, every cell checked free; then
 *     it goes up a piece at a time (the ground, each stall, the roof), each piece paid for out of the stores in full first
 *     and then laid in one go. A piece the stores cannot yet pay for waits, nothing of it laid, and nothing taken for
 *     it till the whole of it can be had; what was taken for it (a make at the bench that fell through) is held back for
 *     it ({@link #HELD}): never a skeleton.</li>
 * <li><b>Each stall</b> the same: a counter at the front with the till on it where the keeper stands, its stock behind
 *     and beside it (a crate and a barrel with the goods shown on them), an awning in the trade's colour over it, and a
 *     sign with the trade's name hung from the awning's edge over the aisle.</li>
 * <li><b>Moving up</b>: the old place taken down (every block of it back into the stores) and the new one laid.</li>
 * </ul>
 * [organic] Every block out of the stores (made at the bench of the stores' makings where the thing itself is not put by),
 * in the town's own wood; what comes down goes back.
 */
public final class MarketPlace {

    private MarketPlace() {}

    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();

    /** The ledger's notes: the site, the pieces built, what is held back for the next piece, the old corner stalls cleared. */
    static final String SITE = "market.place", BUILT = "market.built", HELD = "market.held", CHOICE = "market.choice", OLD = "market.oldstalls";
    /** [lifefix] The ground kept for it to grow into (a bigger layout's box from its first lot). */
    static final String ROOM = "market.room";
    /** The register's kind for its ground. */
    public static final String CLAIM = "market place";

    // ------------------------------------------------------------------ the layouts

    /** The market places a town may have: stalls, lots across and deep, the folk it takes, and what it is. */
    public enum Layout {
        ROW("a row of stalls", 3, 1, 1, 0, "three stalls side by side along the back of one lot, a paved yard before them"),
        SQUARE("a market square", 6, 1, 2, 20, "six stalls facing each other across a paved walkway, two lots long"),
        COVERED("a covered market", 8, 1, 2, 40, "eight stalls down a central aisle under one roof on posts, two lots long"),
        HALL("a market hall", 16, 2, 2, 70, "sixteen stalls along two aisles inside stone walls under a roof, four lots");

        public final String label, about;
        public final int stalls, lotsAcross, lotsDeep, folk;

        Layout(String label, int stalls, int lotsAcross, int lotsDeep, int folk, String about) {
            this.label = label;
            this.stalls = stalls;
            this.lotsAcross = lotsAcross;
            this.lotsDeep = lotsDeep;
            this.folk = folk;
            this.about = about;
        }

        public int width() { return lotsAcross * TownPlan.LOT; }

        public int depth() { return lotsDeep * TownPlan.LOT; }
    }

    /** The trades a stall keeps, in turn, with their awning's colour. */
    static final String[] TRADES = { "Greengrocer", "Baker", "Fishmonger", "Butcher", "Dairy", "Flowers", "Ironmonger", "Weaver",
        "Potter", "Cooper", "Herbalist", "Chandler", "Fruiterer", "Miller", "Cheesemonger", "Toymaker" };
    static final Block[] COLOURS = { Blocks.GREEN_WOOL, Blocks.YELLOW_WOOL, Blocks.BLUE_WOOL, Blocks.RED_WOOL, Blocks.LIGHT_BLUE_WOOL,
        Blocks.PINK_WOOL, Blocks.GRAY_WOOL, Blocks.PURPLE_WOOL, Blocks.ORANGE_WOOL, Blocks.BROWN_WOOL, Blocks.LIME_WOOL, Blocks.CYAN_WOOL,
        Blocks.MAGENTA_WOOL, Blocks.WHITE_WOOL, Blocks.YELLOW_WOOL, Blocks.RED_WOOL };

    /** Its ground: the layout, the box (inclusive), the side its entrance is on (outward, toward the street), its floor's height. */
    public record Site(Layout layout, int x0, int z0, int x1, int z1, Direction front, int y) {
        int width() { return front.getAxis() == Direction.Axis.Z ? x1 - x0 + 1 : z1 - z0 + 1; }

        int depth() { return front.getAxis() == Direction.Axis.Z ? z1 - z0 + 1 : x1 - x0 + 1; }

        /** The world's column for (across, in) of the layout's own drawing, (0, 0) at the entrance's left. */
        BlockPos at(int a, int d, int up) {
            int x, z;
            switch (front) {
                case NORTH -> { x = x0 + a; z = z0 + d; }
                case SOUTH -> { x = x1 - a; z = z1 - d; }
                case WEST -> { x = x0 + d; z = z1 - a; }
                default -> { x = x1 - d; z = z0 + a; }
            }
            return new BlockPos(x, y + up, z);
        }

        /** The world's way of the drawing's +across, +in. */
        Direction across() { return front.getClockWise(); }

        Direction in() { return front.getOpposite(); }

        String write() {
            return layout.name() + "," + x0 + "," + z0 + "," + x1 + "," + z1 + "," + front.getName() + "," + y;
        }

        @Nullable
        static Site read(@Nullable String s) {
            if (s == null || s.isEmpty()) return null;
            try {
                String[] p = s.split(",");
                return new Site(Layout.valueOf(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2]), Integer.parseInt(p[3]),
                    Integer.parseInt(p[4]), Direction.byName(p[5]), Integer.parseInt(p[6]));
            } catch (RuntimeException bad) {
                return null;
            }
        }
    }

    /** One stall of a drawing: its keeper's spot, the way its counter faces (to the aisle), the till, the shown stock, its sign, its trade. */
    public record Stall(int index, BlockPos keeper, Direction front, BlockPos counter, BlockPos till, List<BlockPos> shows, BlockPos sign,
                        String trade) {}

    /** One piece of the work, laid whole: its name, its blocks in the order laid, and the stall it is, if one. */
    record Piece(String name, LinkedHashMap<BlockPos, BlockState> blocks, @Nullable Stall stall) {}

    // ------------------------------------------------------------------ the town's

    /** This town's market place, or null if it has none yet. */
    @Nullable
    public static Site site(UUID village) {
        String raw = Ledger.note(village, SITE);
        if (raw == null || raw.isEmpty()) return null;
        Object[] c = SITES.get(village);
        if (c != null && raw.equals(c[0])) return (Site) c[1];
        Site s = Site.read(raw);
        SITES.put(village, new Object[]{ raw, s });
        return s;
    }

    /** The sites read, by town, with the note they were read from. */
    private static final Map<UUID, Object[]> SITES = new java.util.concurrent.ConcurrentHashMap<>();

    /** The layout this town would have now: its leader's order if it has the folk for it, else the biggest its size runs to. */
    public static Layout wanted(UUID village) {
        int folk = Villages.headcount(village);
        Layout best = Layout.ROW;
        for (Layout l : Layout.values()) if (folk >= l.folk) best = l;
        String c = Ledger.note(village, CHOICE);
        if (c != null && !c.isEmpty()) {
            try {
                Layout chosen = Layout.valueOf(c);
                if (folk >= chosen.folk || anySizeForTests) return chosen;
            } catch (IllegalArgumentException ignored) { }
        }
        return best;
    }

    /** [square6] The town's leader orders a market place of this layout (the talk menu): what is said back. */
    public static String order(ServerLevel level, Villages.Village v, Layout l) {
        if (Villages.headcount(v.id()) < l.folk) return Villages.name(v.id()) + " is too small for " + l.label + " yet: it wants " + l.folk + " folk.";
        Ledger.note(v.id(), CHOICE, l.name());
        Site s = site(v.id());
        if (s != null && s.layout() == l) return "We have " + l.label + " already.";
        return "Right: " + l.label + " it is. " + costLine(level, v, l) + " It goes up a stall at a time as the stores can pay.";
    }

    /** What a layout costs to build, in the stores' things, and about what that is worth: "About 1,240 blocks: ...". */
    public static String costLine(ServerLevel level, Villages.Village v, Layout l) {
        Map<Item, Integer> bill = bill(level, v, l);
        int blocks = 0;
        double worth = 0;
        List<Map.Entry<Item, Integer>> rows = new ArrayList<>(bill.entrySet());
        rows.sort((a, b) -> b.getValue() - a.getValue());
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<Item, Integer> e : rows) {
            blocks += e.getValue();
            worth += e.getValue() * Math.max(0.0, Prices.each(e.getKey()));
        }
        for (int k = 0; k < Math.min(5, rows.size()); k++) {
            if (k > 0) sb.append(", ");
            sb.append(rows.get(k).getValue()).append(' ').append(rows.get(k).getKey().getDescription().getString().toLowerCase(java.util.Locale.ROOT));
        }
        // [eras] Costed in coin only where coin is the town's measure: in the commons, barter and a collective, in goods.
        String measure = EconomyEra.market(v.id()) ? Math.round(worth) + " coins"
            : Math.round(worth) + " in goods by the worth list (" + (EconomyEra.collective(v.id()) ? "the common stores', not coin" : "there is no coin here to price it in") + ")";
        return "About " + blocks + " things from the stores (" + sb + (rows.size() > 5 ? ", and the rest" : "") + "), worth some " + measure + ".";
    }

    /** A layout's whole bill, drawn on a site of its size at the origin (the stalls' trades as the town would have them). */
    static Map<Item, Integer> bill(ServerLevel level, Villages.Village v, Layout l) {
        Site s = new Site(l, 0, 0, l.width() - 1, l.depth() - 1, Direction.NORTH, 64);
        Map<Item, Integer> out = new HashMap<>();
        for (Piece p : draw(s, woodOf(level, v))) for (BlockState st : p.blocks().values()) out.merge(itemOf(st), 1, Integer::sum);
        out.remove(Items.AIR);
        return out;
    }

    /** One line for the board and the books. */
    public static String line(UUID village) {
        Site s = site(village);
        if (s == null) return "No market place yet: " + wanted(village).label + " is next, on a lot by the square.";
        int built = built(village).size(), all = pieces(s);
        String waits = SHORT.get(village);
        return capital(s.layout().label) + " (" + s.layout().stalls + " stalls) " + (built >= all ? "standing" : "going up: " + built + " of " + all + " pieces"
            + (waits == null ? "" : ", waiting on " + waits))
            + ", " + Math.max(Math.abs((s.x0() + s.x1()) / 2), 0) + "," + (s.z0() + s.z1()) / 2 + ".";
    }

    private static String capital(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    /** How many pieces a site's drawing has. */
    static int pieces(Site s) {
        return draw(s, null).size();
    }

    static java.util.Set<Integer> built(UUID village) {
        java.util.Set<Integer> out = new java.util.HashSet<>();
        String b = Ledger.note(village, BUILT);
        if (b == null || b.isEmpty()) return out;
        for (String k : b.split(",")) {
            try { out.add(Integer.parseInt(k)); } catch (NumberFormatException ignored) { }
        }
        return out;
    }

    private static void markBuilt(UUID village, int k) {
        java.util.Set<Integer> b = built(village);
        b.add(k);
        StringBuilder sb = new StringBuilder();
        for (int i : new java.util.TreeSet<>(b)) sb.append(sb.length() == 0 ? "" : ",").append(i);
        Ledger.note(village, BUILT, sb.toString());
    }

    /** The stalls standing, whole, in this town's market place. */
    public static List<Stall> stalls(UUID village) {
        Site s = site(village);
        List<Stall> out = new ArrayList<>();
        if (s == null) return out;
        java.util.Set<Integer> b = built(village);
        List<Piece> ps = draw(s, null);
        for (int k = 0; k < ps.size(); k++) if (b.contains(k) && ps.get(k).stall() != null) out.add(ps.get(k).stall());
        return out;
    }

    /** Is this lot of the plan the market place's ground (kept off for the builders: Villages.lotKeptOff)? */
    public static boolean reserved(UUID village, BlockPos heart, TownPlan.Lot lot) {
        Site s = site(village);
        if (s == null) return false;
        int h = TownPlan.LOT / 2;
        int x = heart.getX() + lot.x(), z = heart.getZ() + lot.z();
        if (x + h >= s.x0() && x - h <= s.x1() && z + h >= s.z0() && z - h <= s.z1()) return true;
        Site r = Site.read(Ledger.note(village, ROOM));                      // [lifefix] and the room kept for it to grow into
        return r != null && x + h >= r.x0() && x - h <= r.x1() && z + h >= r.z0() && z - h <= r.z1();
    }

    /** Is this spot on the town's market place's ground? */
    public static boolean within(@Nullable UUID village, BlockPos p) {
        Site s = village == null ? null : site(village);
        return s != null && p.getX() >= s.x0() && p.getX() <= s.x1() && p.getZ() >= s.z0() && p.getZ() <= s.z1();
    }

    /** Where market-day crowds go: the middle of its aisle, or null for none. */
    @Nullable
    public static BlockPos middle(UUID village) {
        Site s = site(village);
        return s == null ? null : s.at(s.width() / 2, s.depth() / 2, 0);
    }

    // ------------------------------------------------------------------ the drawing

    /**
     * Every piece of a layout on its site, in the order laid: the ground (pavement, border, kerb and fence, lamps), the
     * stalls one by one, then (covered, hall) the roof and walls. {@code level} null: no world to read (the bill).
     */
    static List<Piece> draw(Site s, @Nullable String wood) {
        List<Piece> out = new ArrayList<>();
        int w = s.width(), dp = s.depth();
        Layout l = s.layout();
        BlockState aisle = Blocks.STONE_BRICKS.defaultBlockState(), border = Blocks.POLISHED_ANDESITE.defaultBlockState();
        BlockState fence = wooden(Blocks.SPRUCE_FENCE.defaultBlockState(), wood);
        BlockState lantern = Blocks.LANTERN.defaultBlockState();
        // Where the stalls stand: {across, in, facing as 0 front/1 back/2 +across/3 -across}.
        List<int[]> at = new ArrayList<>();
        switch (l) {
            case ROW -> { for (int a : new int[]{ 1, 5, 9 }) at.add(new int[]{ a, 9, 0 }); }
            case SQUARE -> { for (int d : new int[]{ 5, 10, 15 }) { at.add(new int[]{ 1, d, 2 }); at.add(new int[]{ 9, d, 3 }); } }
            case COVERED -> { for (int d : new int[]{ 5, 9, 13, 17 }) { at.add(new int[]{ 1, d, 2 }); at.add(new int[]{ 9, d, 3 }); } }
            case HALL -> {
                for (int d : new int[]{ 5, 9, 13, 17 }) {
                    at.add(new int[]{ 2, d, 2 }); at.add(new int[]{ 9, d, 3 }); at.add(new int[]{ 12, d, 2 }); at.add(new int[]{ 19, d, 3 });
                }
            }
        }
        java.util.Set<Long> stallCells = new java.util.HashSet<>();
        for (int[] c : at) for (int i = -1; i <= 1; i++) for (int j = -1; j <= 1; j++) stallCells.add(key(c[0] + i, c[1] + j));
        // The ground: border round the edge, aisle paving inside; the kerb's fence along the open sides, the entrances left
        // open; lamp posts by the entrances.
        LinkedHashMap<BlockPos, BlockState> ground = new LinkedHashMap<>();
        boolean walled = l == Layout.HALL;
        for (int a = 0; a < w; a++) {
            for (int d = 0; d < dp; d++) {
                boolean edge = a == 0 || d == 0 || a == w - 1 || d == dp - 1;
                ground.put(s.at(a, d, -1), edge ? border : aisle);
            }
        }
        List<int[]> lamps = new ArrayList<>();
        if (!walled) {
            for (int a = 0; a < w; a++) {
                for (int d = 0; d < dp; d++) {
                    boolean side = a == 0 || a == w - 1, end = d == 0 || d == dp - 1;
                    if (!side && !end || stallCells.contains(key(a, d))) continue;
                    if (end && Math.abs(a - (w - 1) / 2) <= 2) continue;                 // the entrance, five wide
                    if (l == Layout.COVERED && side && (d == 2 || d == 7 || d == 11 || d == 15 || d == dp - 3)) continue;   // the roof's posts
                    if (l == Layout.ROW && d == dp - 1) continue;                       // the back: the stalls' own backs
                    ground.put(s.at(a, d, 0), fence);
                }
            }
            int mid = (w - 1) / 2;
            lamps.add(new int[]{ mid - 3, 0 });
            lamps.add(new int[]{ mid + 3, 0 });
            if (l != Layout.ROW) { lamps.add(new int[]{ mid - 3, dp - 1 }); lamps.add(new int[]{ mid + 3, dp - 1 }); }
            for (int[] p : lamps) {
                ground.put(s.at(p[0], p[1], 0), fence);
                ground.put(s.at(p[0], p[1], 1), fence);
                ground.put(s.at(p[0], p[1], 2), lantern);
            }
        }
        out.add(new Piece("the ground", ground, null));
        // The hall's walls and the covered market's posts go up before the stalls.
        if (walled) {
            LinkedHashMap<BlockPos, BlockState> walls = new LinkedHashMap<>();
            BlockState stone = Blocks.STONE_BRICKS.defaultBlockState(), glass = Blocks.GLASS_PANE.defaultBlockState();
            for (int a = 0; a < w; a++) {
                for (int d = 0; d < dp; d++) {
                    if (!(a == 0 || d == 0 || a == w - 1 || d == dp - 1)) continue;
                    boolean door = d == 0 && (a >= 4 && a <= 7 || a >= 14 && a <= 17);
                    for (int up = 0; up <= 5; up++) {
                        if (door && up <= 3) continue;
                        boolean window = (up == 2 || up == 3) && !(a == 0 && d == 0) && ((a + d) % 3 == 1) && !door;
                        walls.put(s.at(a, d, up), window ? glass : stone);
                    }
                }
            }
            out.add(new Piece("the walls", walls, null));
        }
        int n = 0;
        for (int[] c : at) {
            Direction face = c[2] == 0 ? s.front() : c[2] == 1 ? s.in() : c[2] == 2 ? s.across() : s.across().getOpposite();
            out.add(stall(s, c[0], c[1], face, n, wood));
            n++;
        }
        if (l == Layout.COVERED || walled) {
            LinkedHashMap<BlockPos, BlockState> roof = new LinkedHashMap<>();
            BlockState post = wooden(Blocks.SPRUCE_LOG.defaultBlockState(), wood);
            BlockState slab = wooden(Blocks.SPRUCE_SLAB.defaultBlockState(), wood).setValue(SlabBlock.TYPE, SlabType.BOTTOM);
            int top = walled ? 6 : 5;
            int from = walled ? 0 : 2, to = walled ? dp - 1 : dp - 3;
            if (!walled) {
                for (int d : new int[]{ from, 7, 11, 15, to }) {
                    for (int a : new int[]{ 0, w - 1 }) for (int up = 0; up < top; up++) roof.put(s.at(a, d, up), post);
                }
            }
            for (int a = 0; a < w; a++) for (int d = from; d <= to; d++) roof.put(s.at(a, d, top), slab);
            // Lanterns hung from the roof down the aisles.
            List<Integer> aisles = walled ? List.of(5, 15) : List.of((w - 1) / 2);
            for (int a : aisles) {
                for (int d = from + 2; d <= to - 1; d += 4) {
                    roof.put(s.at(a, d, top - 1), lantern.setValue(LanternBlock.HANGING, true));
                }
            }
            out.add(new Piece("the roof", roof, null));
        }
        return out;
    }

    /**
     * One stall, three by three, round its keeper's spot: posts at the four corners, the counter at the front with the
     * till on it, a crate and a barrel of its stock either side of the keeper, a barrel behind, an awning over it in its
     * trade's colour striped with white, and its sign hung from the awning's front edge over the aisle.
     */
    static Piece stall(Site s, int a, int d, Direction face, int n, @Nullable String wood) {
        BlockPos keeper = s.at(a, d, 0);
        Direction side = face.getClockWise();
        // (The drawing's across may run either way round in the world: the stall's own sides are its own, either way.)
        LinkedHashMap<BlockPos, BlockState> b = new LinkedHashMap<>();
        BlockState post = wooden(Blocks.SPRUCE_FENCE.defaultBlockState(), wood);
        for (int f : new int[]{ -1, 1 }) {
            for (int k : new int[]{ -1, 1 }) {
                BlockPos p = keeper.relative(face, f).relative(side, k);
                for (int up = 0; up <= 2; up++) b.put(p.above(up), post);
            }
        }
        BlockState barrel = Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, Direction.UP);
        BlockPos counter = keeper.relative(face);
        b.put(counter, barrel);
        b.put(counter.above(), TillItems.TILL.get().defaultBlockState().setValue(TillBlock.FACING, face));
        BlockPos crate = keeper.relative(side, -1), cask = keeper.relative(side, 1), back = keeper.relative(face.getOpposite());
        b.put(crate, TillItems.PRODUCE_CRATE.get().defaultBlockState());
        b.put(cask, barrel);
        b.put(back, barrel);
        Block colour = COLOURS[n % COLOURS.length];
        for (int f = -1; f <= 1; f++) {
            for (int k = -1; k <= 1; k++) {
                b.put(keeper.relative(face, f).relative(side, k).above(3), ((k + 2) % 2 == 0 ? colour : Blocks.WHITE_WOOL).defaultBlockState());
            }
        }
        BlockPos sign = counter.relative(face).above(3);
        b.put(sign, wooden(Blocks.SPRUCE_WALL_SIGN.defaultBlockState(), wood).setValue(WallSignBlock.FACING, face));
        String trade = TRADES[n % TRADES.length];
        Stall st = new Stall(n, keeper, face, counter, counter.above(), List.of(cask.above(), back.above()), sign, trade);
        return new Piece("the " + trade.toLowerCase(java.util.Locale.ROOT) + "'s stall", b, st);
    }

    private static long key(int a, int d) {
        return ((long) a << 32) ^ (d & 0xffffffffL);
    }

    private static BlockState wooden(BlockState st, @Nullable String wood) {
        if (wood == null) return st;
        BlockState c = TownWood.as(st, wood);
        return c == null ? st : c;
    }

    /** The thing a block of the drawing is paid for in. */
    static Item itemOf(BlockState st) {
        Block b = st.getBlock();
        if (b instanceof WallSignBlock) {
            ResourceLocation id = BuiltInRegistries.BLOCK.getKey(b);
            Item it = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath(id.getNamespace(), id.getPath().replace("_wall_sign", "_sign")));
            return it == Items.AIR ? Items.OAK_SIGN : it;
        }
        return b.asItem();
    }

    // ------------------------------------------------------------------ the talk

    /**
     * [FolkTalk.answer] Words about the market place, said to anybody grown of a town: what could be built and what each
     * costs, or an order for one ("Build us a covered market"), which only the town's leader, or its founder, may give.
     * Null when the words are about none of it.
     */
    @Nullable
    public static String talk(VillageFolkEntity f, net.minecraft.world.entity.player.Player p, String text) {
        if (f.isBaby() || f.ownerId() == null || text == null || !(f.level() instanceof ServerLevel level)) return null;
        String lower = text.toLowerCase(java.util.Locale.ROOT);
        Layout asked = null;
        for (Layout l : Layout.values()) if (lower.contains(l.label.substring(2))) asked = l;
        boolean about = lower.contains("market place") || lower.contains("market places");
        if (asked == null && !about) return null;
        Villages.Village v = Villages.get(f.ownerId());
        if (v == null) return null;
        UUID id = v.id();
        if (asked != null && (lower.startsWith("build") || lower.contains("build us") || lower.contains("we'll have"))) {
            boolean may = PlayerLeader.leads(id, p.getUUID()) || p.getUUID().equals(Advancements.founder(id));
            if (!may) return "That's for whoever leads " + Villages.name(id) + " to say. " + capital(asked.label) + " would cost: "
                + costLine(level, v, asked);
            return order(level, v, asked);
        }
        StringBuilder sb = new StringBuilder();
        Site s = site(id);
        sb.append(s == null ? "We've no market place yet. " : "We have " + s.layout().label + ". ");
        int folk = Villages.headcount(id);
        for (Layout l : Layout.values()) {
            sb.append(capital(l.label)).append(": ").append(l.about).append(", ").append(l.width()).append(" by ").append(l.depth())
                .append(folk >= l.folk ? "" : " (wants " + l.folk + " folk)").append(". ").append(costLine(level, v, l)).append(' ');
        }
        return sb.toString().trim();
    }

    // ------------------------------------------------------------------ its ground

    /** The box a layout would take on the plan's lots round this lot (its first), or null if they do not make one. */
    /** [lifefix] The box a layout takes on the plan from this lot (its first), with its entrance's side: geometry only. */
    static Site box(Villages.Village v, Layout l, TownPlan.Lot first) {
        BlockPos heart = v.centre();
        int h = TownPlan.LOT / 2;
        // The entrance faces the street the lot faces (its door); the layout runs back from it, and across to one side.
        Direction door = Villages.direction(first.back()).getOpposite();
        int cx = heart.getX() + first.x(), cz = heart.getZ() + first.z();
        int w = l.width(), dp = l.depth();
        Direction in = door.getOpposite(), across = door.getClockWise();
        // The entrance's left corner of the first lot.
        BlockPos corner = new BlockPos(cx, 0, cz).relative(door, h).relative(across, -h);
        BlockPos far = corner.relative(in, dp - 1).relative(across, w - 1);
        return new Site(l, Math.min(corner.getX(), far.getX()), Math.min(corner.getZ(), far.getZ()), Math.max(corner.getX(), far.getX()),
            Math.max(corner.getZ(), far.getZ()), door, 0);
    }

    /** [lifefix] Is this box off the streets and the square, every column of it? */
    static boolean offTheWays(Villages.Village v, Site b) {
        BlockPos heart = v.centre();
        com.jrpetty.mcassistant.village.TownLayout plan = Layouts.of(v);
        for (int x = b.x0(); x <= b.x1(); x++) {
            for (int z = b.z0(); z <= b.z1(); z++) {
                int dx = x - heart.getX(), dz = z - heart.getZ();
                if (plan.isStreet(dx, dz) || TownPlan.isSquare(dx, dz)) return false;
            }
        }
        return true;
    }

    @Nullable
    static Site fit(ServerLevel level, Villages.Village v, Layout l, TownPlan.Lot first, @Nullable Site old) {
        BlockPos heart = v.centre();
        Site geo = box(v, l, first);
        Direction door = geo.front();
        int x0 = geo.x0(), x1 = geo.x1(), z0 = geo.z0(), z1 = geo.z1();
        // Every column of it off the streets and the square, every lot under it free.
        for (int x = x0; x <= x1; x++) {
            for (int z = z0; z <= z1; z++) {
                int dx = x - heart.getX(), dz = z - heart.getZ();
                if (Layouts.way(v, dx, dz)) return no("a street or the square");
            }
        }
        for (TownPlan.Lot lot : Layouts.lots(v.id())) {
            if (lot.kind() != TownPlan.Kind.LOT) continue;
            int lx = heart.getX() + lot.x(), lz = heart.getZ() + lot.z();
            if (lx < x0 || lx > x1 || lz < z0 || lz > z1) continue;
            if (Villages.lotTaken(v.id(), lot) || keptOffBesides(v.id(), heart, lot)) return no(Villages.lotTaken(v.id(), lot) ? "a lot taken" : "a lot kept off");
        }
        if (SiteClaims.meets(v.id(), x0, z0, x1, z1, 1, CLAIM) != null) return no("another site: " + SiteClaims.meets(v.id(), x0, z0, x1, z1, 1, CLAIM));
        // Level and clear: the ground within a block of one height, nothing standing on it.
        List<Integer> ys = new ArrayList<>();
        for (int x = x0; x <= x1; x++) {
            for (int z = z0; z <= z1; z++) {
                if (inBox(old, x, z)) { ys.add(old.y()); continue; }           // the old place's ground: it comes down first
                BlockPos g = Land.surface(level, x, z);
                if (g == null) return no("ground not loaded");
                if (!level.getFluidState(g.below()).isEmpty() || !level.getFluidState(g).isEmpty()) return no("water");
                ys.add(g.getY());
            }
        }
        ys.sort(Integer::compare);
        int y = ys.get(ys.size() / 2);
        if (ys.get(0) < y - 1 || ys.get(ys.size() - 1) > y + 1) return no("not level");
        Site s = new Site(l, x0, z0, x1, z1, door, y);
        for (int x = x0; x <= x1; x++) {
            for (int z = z0; z <= z1; z++) {
                if (inBox(old, x, z)) continue;
                for (int up = 0; up <= 7; up++) {
                    BlockState st = level.getBlockState(new BlockPos(x, y + up, z));
                    if (!clearable(level, new BlockPos(x, y + up, z), st)) return no("something standing: " + st.getBlock());
                }
            }
        }
        return s;
    }

    /** Why the lots looked at would not do, by reason (the last choose's), for the log and the tests. */
    static final Map<String, Integer> WHY_NOT = new java.util.concurrent.ConcurrentHashMap<>();

    @Nullable
    private static Site no(String why) {
        WHY_NOT.merge(why.length() > 60 ? why.substring(0, 60) : why, 1, Integer::sum);
        return null;
    }

    /** Tests and the log: why no ground was found, last time it was looked for. */
    public static String whyNotForTests() {
        return new java.util.TreeMap<>(WHY_NOT).toString();
    }

    private static boolean inBox(@Nullable Site s, int x, int z) {
        return s != null && x >= s.x0() && x <= s.x1() && z >= s.z0() && z <= s.z1();
    }

    /** As Villages.lotKeptOff, its own ground not counted. */
    private static boolean keptOffBesides(UUID village, BlockPos heart, TownPlan.Lot lot) {
        if (reserved(village, heart, lot)) return false;
        return Villages.lotKeptOff(village, heart, lot);
    }

    /** Ground for this layout: the plan's lots nearest the square that make its box, free, level and clear. Null: none yet. */
    @Nullable
    static Site choose(ServerLevel level, Villages.Village v, Layout l, @Nullable Site old) {
        WHY_NOT.clear();
        // [lifefix] By the square or along its avenues: the first ring of lots, the second at most. A grown town's market
        // went up a hundred and ten blocks out, three rings off, every lot nearer taken: market day nobody walked to.
        for (TownPlan.Lot lot : Layouts.lots(v.id())) {
            if (lot.kind() != TownPlan.Kind.LOT || TownPlan.ringOf(lot) > RINGS_OUT) continue;   // (nearest the square first)
            Site s = fit(level, v, l, lot, old);
            if (s != null) {
                room(v, lot);
                return s;
            }
        }
        return null;
    }

    /** [lifefix] How far out its ground may be: the plan's first two rings of lots (TownPlan.ringOf). */
    static final int RINGS_OUT = 1;

    /**
     * [lifefix] Room kept for it to grow into: the biggest layout's box from the same first lot, where that box is off the
     * streets (else the next biggest), kept off for the builders like its ground (Villages.lotKeptOff: reserved), so the
     * covered market and the hall go up where the row of stalls stood, by the square, and not out at the edge.
     */
    static void room(Villages.Village v, TownPlan.Lot first) {
        for (int i = Layout.values().length - 1; i >= 0; i--) {
            Site b = box(v, Layout.values()[i], first);
            if (!offTheWays(v, b)) continue;
            Ledger.note(v.id(), ROOM, b.write());
            return;
        }
    }

    // ------------------------------------------------------------------ the work

    /** Once in a while for each town (TownLife): the old corner stalls cleared, the place chosen or moved up, a piece laid. */
    public static void tick(ServerLevel level, Villages.Village v) {
        UUID id = v.id();
        clearOldStalls(level, v);
        Layout want = wanted(id);
        Site s = site(id);
        // Up as the town grows; [lifefix] and to the layout its leader ordered, smaller or bigger (ordering the market square in
        // a town of forty had the covered market go on standing).
        boolean ordered = Ledger.note(id, CHOICE) != null && !Ledger.note(id, CHOICE).isEmpty() && want.name().equals(Ledger.note(id, CHOICE));
        if (s != null && s.layout() != want && (ordered || want.ordinal() > s.layout().ordinal() && allBuilt(id, s))) {
            Site next = choose(level, v, want, s);
            if (next != null) {
                takeDown(level, v, s, (want.ordinal() > s.layout().ordinal() ? "moving up to " : "making way for ") + want.label);
                s = next;
                adopt(level, v, s);
            }
        }
        if (s == null) {
            s = choose(level, v, want, null);
            if (s == null) return;
            adopt(level, v, s);
        }
        String wood = woodOf(level, v);
        List<Piece> ps = draw(s, wood);
        java.util.Set<Integer> done = built(id);
        for (int k = 0; k < ps.size(); k++) {
            if (done.contains(k)) continue;
            Piece p = ps.get(k);
            if (!Arrived.at(level, p.blocks().keySet().iterator().next())) return;
            if (!clear(level, p)) {                                 // something set down in its way since: it waits
                String in = blocker(level, p);
                if (in != null) WHY_NOT.merge(("in the way of " + p.name() + ": " + in).substring(0, Math.min(90, ("in the way of " + p.name() + ": " + in).length())), 1, Integer::sum);
                return;
            }
            if (!TownJobs.atWork(level, v, "market", s.at(s.width() / 2, s.depth() / 2, 0), "building the market place: " + p.name())) return;
            java.util.Set<Item> later = pay(level, v, p);
            if (later == null) return;                              // not to be had yet: it waits, nothing of it laid
            lay(level, v, p, later);
            if (k == 0) clearPlants(level, v, s, ps);                 // the ground laid: what grew on it taken up
            markBuilt(id, k);
            Villages.tell(id, level.getDayTime() / 24000L, "The market place: " + p.name() + " finished.");
            return;                                                 // one piece a visit
        }
        // All standing: what is on the stalls, and anything knocked off them put back (paid for, as it was).
        dress(level, v, s, ps);
    }

    /** A site taken on: written down, its ground claimed, the board told. */
    private static void adopt(ServerLevel level, Villages.Village v, Site s) {
        UUID id = v.id();
        Ledger.note(id, SITE, s.write());
        Ledger.note(id, BUILT, "");
        SiteClaims.release(id, CLAIM);
        SiteClaims.claim(id, CLAIM, s.x0(), s.z0(), s.x1(), s.z1());
        Villages.tell(id, level.getDayTime() / 24000L, "The market place is to be " + s.layout().label + " (" + s.layout().stalls
            + " stalls), on the lots off the square.");
        LOG.info("[MCA-MARKET] {}: {} laid out at {},{}..{},{} facing {}", Villages.name(id), s.layout().label, s.x0(), s.z0(), s.x1(), s.z1(), s.front());
    }

    static boolean allBuilt(UUID village, Site s) {
        return built(village).size() >= pieces(s);
    }

    private static String woodOf(ServerLevel level, Villages.Village v) {
        List<String> held = TownWood.held(level, v.id());
        return held.isEmpty() ? null : held.get(0);
    }

    /** Is every cell a piece is to fill free (air, a plant, snow, the ground's own earth where the floor goes)? */
    static boolean clear(ServerLevel level, Piece p) {
        for (Map.Entry<BlockPos, BlockState> e : p.blocks().entrySet()) {
            BlockState now = level.getBlockState(e.getKey());
            if (now.getBlock() == e.getValue().getBlock()) continue;
            if (clearable(level, e.getKey(), now)) continue;
            if (floor(now)) continue;                                // the pavement goes in place of the ground's top
            return false;
        }
        return true;
    }

    /**
     * [lifefix] Is this the drawn block as it was laid, in whatever wood: the drawing is made in the stores' wood of today
     * (woodOf), and a place laid in spruce and taken down when the stores ran to oak left every fence, post and sign
     * standing, the next layout's ground blocked by them for good (the leader's order for the market square never went up).
     */
    static boolean laid(BlockState now, BlockState was) {
        if (now.getBlock() == was.getBlock()) return true;
        if (now.getBlock() instanceof net.minecraft.world.level.block.FenceBlock && was.getBlock() instanceof net.minecraft.world.level.block.FenceBlock) return true;
        if (now.getBlock() instanceof WallSignBlock && was.getBlock() instanceof WallSignBlock) return true;
        if (now.is(net.minecraft.tags.BlockTags.WOODEN_SLABS) && was.is(net.minecraft.tags.BlockTags.WOODEN_SLABS)) return true;
        if (now.is(net.minecraft.tags.BlockTags.LOGS) && was.is(net.minecraft.tags.BlockTags.LOGS)) return true;
        return now.is(net.minecraft.tags.BlockTags.PLANKS) && was.is(net.minecraft.tags.BlockTags.PLANKS);
    }

    /** [lifefix] What stands in a piece's way, in words (the log and the tests), or null. */
    @Nullable
    static String blocker(ServerLevel level, Piece p) {
        for (Map.Entry<BlockPos, BlockState> e : p.blocks().entrySet()) {
            BlockState now = level.getBlockState(e.getKey());
            if (now.getBlock() == e.getValue().getBlock() || clearable(level, e.getKey(), now) || floor(now)) continue;
            return now.getBlock().getDescriptionId().replace("block.minecraft.", "").replace("block.mc_assistant.", "") + " at " + e.getKey().toShortString();
        }
        return null;
    }

    /** Is this in the way only as a plant, a torch or a loose leaf is (taken up into the stores as the piece is laid)? */
    static boolean clearable(ServerLevel level, BlockPos p, BlockState st) {
        if (st.isAir() || st.canBeReplaced() || st.is(net.minecraft.tags.BlockTags.LEAVES)) return true;
        if (st.getBlock() instanceof net.minecraft.world.level.block.SignBlock || st.getBlock() instanceof net.minecraft.world.level.block.BedBlock
            || st.getBlock() instanceof net.minecraft.world.level.block.DoorBlock || st.getBlock() instanceof net.minecraft.world.level.block.BaseRailBlock
            || st.hasBlockEntity()) return false;
        return st.getCollisionShape(level, p).isEmpty();
    }

    /** The ground's own top, which a pavement takes the place of. */
    static boolean floor(BlockState st) {
        return st.is(net.minecraft.tags.BlockTags.DIRT) || st.is(Blocks.GRAVEL) || st.is(Blocks.SAND) || st.is(Blocks.DIRT_PATH)
            || st.is(Blocks.COBBLESTONE) || st.is(Blocks.STONE) || st.is(Blocks.ANDESITE) || st.is(Blocks.STONE_BRICKS)
            || st.is(Blocks.POLISHED_ANDESITE) || st.is(Blocks.MOSSY_COBBLESTONE) || st.is(Blocks.CLAY);
    }

    /**
     * [organic] A piece paid for in full before a block of it goes down: what is held back for it already, then the stores,
     * then the bench for what is made of the stores' planks (fences, slabs, signs, barrels, the crate, the till); stone,
     * glass and wool the stores must hold, as the masons, the glassblower and the weavers leave them. Nothing is taken
     * unless the whole of it can be had (a lamp's lantern apart: the posts go up and the lantern is hung when the stores
     * have one, the place kept whole meanwhile); should a make fall through after all, what was taken is held back for it
     * (the market's own pile) and it waits. The lanterns put off, or null when it is not paid for.
     */
    @Nullable
    static java.util.Set<Item> pay(ServerLevel level, Villages.Village v, Piece p) {
        Map<Item, Integer> bill = new LinkedHashMap<>();
        for (Map.Entry<BlockPos, BlockState> e : p.blocks().entrySet()) {
            if (level.getBlockState(e.getKey()).getBlock() == e.getValue().getBlock()) continue;   // already there
            bill.merge(itemOf(e.getValue()), 1, Integer::sum);
        }
        bill.remove(Items.AIR);
        Map<Item, Integer> held = held(v.id());
        java.util.Set<Item> later = new java.util.HashSet<>();
        Bench.Hand hand = Bench.handOf(level, v, null, "workshop");
        // First, can the whole of it be had? If not, nothing more is taken: the stores are not stripped for a piece that
        // cannot go up yet (and the beds' wool comes first, as ever).
        if (Market.bedsShort(v.id()) > 0 && bill.keySet().stream().anyMatch(it -> new ItemStack(it).is(net.minecraft.tags.ItemTags.WOOL))) {
            SHORT.put(v.id(), "wool, the beds' first, for " + p.name());       // [lifefix] said, not a silent wait
            return null;
        }
        for (Map.Entry<Item, Integer> e : bill.entrySet()) {
            Item it = e.getKey();
            int need = e.getValue() - held.getOrDefault(it, 0);
            if (need <= 0) continue;
            int have = Crafts.stock(level, v, s -> s.is(it) && s.isComponentsPatchEmpty());
            if (have >= need) continue;
            if (it == Items.LANTERN && p.stall() == null) { later.add(it); continue; }      // hung when there is one
            if (!benchMade(it) || !Bench.plan(level, v, it, need - have, hand).ok()) {
                SHORT.put(v.id(), it.getDescription().getString().toLowerCase(java.util.Locale.ROOT) + " for " + p.name());
                return null;
            }
        }
        SHORT.remove(v.id());
        boolean all = true;
        for (Map.Entry<Item, Integer> e : bill.entrySet()) {
            Item it = e.getKey();
            if (later.contains(it)) continue;
            int need = e.getValue() - held.getOrDefault(it, 0);
            if (need <= 0) continue;
            int have = Crafts.stock(level, v, s -> s.is(it) && s.isComponentsPatchEmpty());
            int take = Math.min(need, have);
            if (take > 0 && TownWork.take(level, v, s -> s.is(it) && s.isComponentsPatchEmpty(), take)) {
                held.merge(it, take, Integer::sum);
                need -= take;
            }
            if (need > 0) {
                Bench.Plan plan = Bench.plan(level, v, it, need, hand);
                if (plan.ok() && !Bench.make(level, v, plan, null, hand).isEmpty()
                        && TownWork.take(level, v, s -> s.is(it) && s.isComponentsPatchEmpty(), need)) {
                    held.merge(it, need, Integer::sum);
                    need = 0;
                }
            }
            if (need > 0) all = false;
        }
        if (!all) {
            writeHeld(v.id(), held);
            return null;
        }
        for (Map.Entry<Item, Integer> e : bill.entrySet()) {
            if (later.contains(e.getKey())) continue;
            int left = held.getOrDefault(e.getKey(), 0) - e.getValue();
            if (left > 0) held.put(e.getKey(), left);
            else held.remove(e.getKey());
        }
        writeHeld(v.id(), held);
        return later;
    }

    /** What the bench may make for the market place out of the stores' planks (never their coal, iron or stone). */
    static boolean benchMade(Item it) {
        if (it == Items.BARREL || it == TillItems.TILL_ITEM.get() || it == TillItems.PRODUCE_CRATE_ITEM.get()) return true;
        ItemStack st = new ItemStack(it);
        return st.is(net.minecraft.tags.ItemTags.WOODEN_FENCES) || st.is(net.minecraft.tags.ItemTags.WOODEN_SLABS) || st.is(net.minecraft.tags.ItemTags.SIGNS);
    }

    /** Lay a piece, paid for (what was put off left for later): what grew there cleared, the ground's top back into the stores. */
    static void lay(ServerLevel level, Villages.Village v, Piece p, java.util.Set<Item> later) {
        int laid = 0;
        for (Map.Entry<BlockPos, BlockState> e : p.blocks().entrySet()) {
            BlockPos at = e.getKey();
            BlockState now = level.getBlockState(at);
            if (now.getBlock() == e.getValue().getBlock() || later.contains(itemOf(e.getValue()))) continue;
            if (!now.isAir() && !now.canBeReplaced()) {
                Item back = now.is(Blocks.GRASS_BLOCK) || now.is(Blocks.DIRT_PATH) ? Items.DIRT : now.getBlock().asItem();
                Crafts.giveBack(level, v, back, 1);
            }
            level.setBlock(at, e.getValue(), 3);
            laid++;
        }
        Mint.placed("MarketPlace", true, laid);
        if (p.stall() != null) fit(level, v, p.stall());
    }

    /** What grows or lies loose on the place's walks (a flower, a sapling, a torch): taken up into the stores. */
    static void clearPlants(ServerLevel level, Villages.Village v, Site s, List<Piece> ps) {
        java.util.Set<BlockPos> drawn = new java.util.HashSet<>();
        for (Piece p : ps) drawn.addAll(p.blocks().keySet());
        for (int x = s.x0(); x <= s.x1(); x++) {
            for (int z = s.z0(); z <= s.z1(); z++) {
                for (int up = 0; up <= 3; up++) {
                    BlockPos p = new BlockPos(x, s.y() + up, z);
                    if (drawn.contains(p)) continue;
                    BlockState st = level.getBlockState(p);
                    if (st.isAir() || !clearable(level, p, st)) continue;
                    Item it = st.getBlock().asItem();
                    level.setBlock(p, Blocks.AIR.defaultBlockState(), 3);
                    if (it != Items.AIR && !st.canBeReplaced()) Crafts.giveBack(level, v, it, 1);
                }
            }
        }
    }

    /** A stall just laid (or found standing): its till bound to the town's market, its sign written. */
    static void fit(ServerLevel level, Villages.Village v, Stall st) {
        if (level.getBlockEntity(st.till()) instanceof TillBlockEntity be) {
            if (!be.bound()) { be.bind(v.id(), "town:shop", null); be.setSelfServe(false); }
            Tills.known(be);
        }
        if (level.getBlockEntity(st.sign()) instanceof SignBlockEntity sign) {
            TownLife.write(sign, new String[]{ "", st.trade(), "Market stall", "" });
        }
    }

    /** The stalls' stock set out (one of each good on its shelves), and every piece kept whole: a block gone, put back. */
    static void dress(ServerLevel level, Villages.Village v, Site s, List<Piece> ps) {
        List<Item> goods = TownLife.storeGoods(level, v.id());
        int g = 0;
        for (Piece p : ps) {
            if (!Arrived.at(level, p.blocks().keySet().iterator().next())) continue;
            // Kept whole: a missing block of a standing piece put back, out of the stores, one piece a visit.
            LinkedHashMap<BlockPos, BlockState> missing = new LinkedHashMap<>();
            for (Map.Entry<BlockPos, BlockState> e : p.blocks().entrySet()) {
                BlockState now = level.getBlockState(e.getKey());
                if (now.getBlock() != e.getValue().getBlock() && (now.isAir() || now.canBeReplaced())) missing.put(e.getKey(), e.getValue());
            }
            if (!missing.isEmpty()) {
                Piece mend = new Piece(p.name(), missing, null);
                java.util.Set<Item> later = pay(level, v, mend);
                if (later != null && missing.values().stream().anyMatch(st -> !later.contains(itemOf(st)))) { lay(level, v, mend, later); break; }
            }
            Stall st = p.stall();
            if (st == null) continue;
            fit(level, v, st);
            for (BlockPos show : st.shows()) {
                Item it = goods.isEmpty() ? null : goods.get(g % goods.size());   // (round again: every stall has something out)
                g++;
                TownLife.frameOn(level, show, it == null ? ItemStack.EMPTY : new ItemStack(it));
            }
        }
    }

    /** The whole place taken down (moving up, or given up): every block of it that is what was laid, back into the stores. */
    static void takeDown(ServerLevel level, Villages.Village v, Site s, String why) {
        UUID id = v.id();
        List<Piece> ps = draw(s, woodOf(level, v));
        java.util.Set<Integer> b = built(id);
        int back = 0;
        for (int k = ps.size() - 1; k >= 0; k--) {
            if (!b.contains(k)) continue;
            List<BlockPos> cells = new ArrayList<>(ps.get(k).blocks().keySet());
            java.util.Collections.reverse(cells);                    // top down
            for (BlockPos at : cells) {
                if (!Arrived.at(level, at)) continue;
                BlockState now = level.getBlockState(at), was = ps.get(k).blocks().get(at);
                for (ItemFrame fr : level.getEntitiesOfClass(ItemFrame.class, new AABB(at))) if (fr.getTags().contains("mca_stall")) fr.discard();
                if (!laid(now, was)) continue;                          // [lifefix] in whatever wood it went up in
                if (level.getBlockEntity(at) instanceof net.minecraft.world.Container c) c.clearContent();
                if (at.getY() < s.y()) continue;                          // the pavement stays: it is ground now
                if (now.getBlock() instanceof TillBlock) Tills.forget(at);
                level.setBlock(at, Blocks.AIR.defaultBlockState(), 3);
                Crafts.giveBack(level, v, itemOf(now), 1);
                back++;
            }
        }
        for (Map.Entry<Item, Integer> e : held(id).entrySet()) Crafts.giveBack(level, v, e.getKey(), e.getValue());
        Ledger.note(id, HELD, "");
        Ledger.note(id, SITE, "");
        Ledger.note(id, BUILT, "");
        SiteClaims.release(id, CLAIM);
        LOG.info("[MCA-MARKET] {}: {} taken down ({}): {} blocks back into the stores", Villages.name(id), s.layout().label, why, back);
    }

    // ------------------------------------------------------------------ what is held back for the next piece

    /** What each town's next piece is waiting for, in words (the board's line). */
    static final Map<UUID, String> SHORT = new java.util.concurrent.ConcurrentHashMap<>();

    static Map<Item, Integer> held(UUID village) {
        Map<Item, Integer> out = new LinkedHashMap<>();
        String s = Ledger.note(village, HELD);
        if (s == null || s.isEmpty()) return out;
        for (String one : s.split(";")) {
            int star = one.lastIndexOf('*');
            if (star <= 0) continue;
            Item it = BuiltInRegistries.ITEM.get(ResourceLocation.tryParse(one.substring(0, star)));
            if (it == Items.AIR) continue;
            try { out.merge(it, Integer.parseInt(one.substring(star + 1)), Integer::sum); } catch (NumberFormatException ignored) { }
        }
        return out;
    }

    private static void writeHeld(UUID village, Map<Item, Integer> held) {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<Item, Integer> e : held.entrySet()) {
            if (e.getValue() <= 0) continue;
            if (sb.length() > 0) sb.append(';');
            sb.append(BuiltInRegistries.ITEM.getKey(e.getKey())).append('*').append(e.getValue());
        }
        Ledger.note(village, HELD, sb.toString());
    }

    /** Tests: the pile held back for the next piece, in a line. */
    public static String heldLine(UUID village) {
        return held(village).toString();
    }

    // ------------------------------------------------------------------ the old corner stalls

    /**
     * The stalls the square's corners used to have (TownLife's, eight out from the heart each way), taken down once a town
     * has a market place laid out: what is still standing of them, whole or half, back into the stores.
     */
    static void clearOldStalls(ServerLevel level, Villages.Village v) {
        UUID id = v.id();
        if ("1".equals(Ledger.note(id, OLD))) return;
        BlockPos heart = v.centre();
        if (!Arrived.at(level, heart.offset(9, 0, 9)) || !Arrived.at(level, heart.offset(-9, 0, -9))) return;
        int back = 0;
        for (int[] c : new int[][]{ { 8, 8 }, { -8, 8 }, { 8, -8 }, { -8, -8 } }) {
            for (int dx = -2; dx <= 2; dx++) {
                for (int dz = -2; dz <= 2; dz++) {
                    for (int up = -3; up <= 6; up++) {
                        BlockPos p = heart.offset(c[0] + dx, up, c[1] + dz);
                        BlockState st = level.getBlockState(p);
                        boolean stall = st.is(net.minecraft.tags.BlockTags.WOODEN_FENCES) || st.is(Blocks.BARREL) || st.is(Blocks.HAY_BLOCK)
                            || st.is(net.minecraft.tags.BlockTags.WOOL) || st.getBlock() instanceof WallSignBlock;
                        if (!stall) continue;
                        if (st.is(net.minecraft.tags.BlockTags.WOODEN_FENCES) && lampPost(level, p)) continue;   // the square's own lamp
                        for (ItemFrame fr : level.getEntitiesOfClass(ItemFrame.class, new AABB(p.above()))) if (fr.getTags().contains("mca_stall")) fr.discard();
                        if (level.getBlockEntity(p) instanceof net.minecraft.world.Container ct) ct.clearContent();
                        level.setBlock(p, Blocks.AIR.defaultBlockState(), 3);
                        Crafts.giveBack(level, v, itemOf(st), 1);
                        back++;
                    }
                }
            }
        }
        Ledger.note(id, OLD, "1");
        if (back > 0) LOG.info("[MCA-MARKET] {}: the old corner stalls on the square taken down: {} blocks back into the stores", Villages.name(id), back);
    }

    /** A fence that holds up a lamp (a lantern or a torch on the column above it): the square's, not a stall's. */
    private static boolean lampPost(ServerLevel level, BlockPos p) {
        for (int up = 1; up <= 4; up++) {
            BlockState st = level.getBlockState(p.above(up));
            if (st.getBlock() instanceof LanternBlock || st.is(Blocks.TORCH) || st.is(Blocks.LANTERN) || st.is(Blocks.REDSTONE_LAMP)) return true;
            if (!st.is(net.minecraft.tags.BlockTags.WOODEN_FENCES)) return false;
        }
        return false;
    }

    /** Tests: the next piece laid now, whatever the hour (the hands' walk skipped by TownJobs' instant). */
    public static void tickForTests(ServerLevel level, Villages.Village v) {
        tick(level, v);
    }

    /** Tests: forget a town's market place notes (the world's blocks stay). */
    public static void forgetForTests(UUID village) {
        Ledger.note(village, SITE, "");
        Ledger.note(village, BUILT, "");
        Ledger.note(village, HELD, "");
        Ledger.note(village, CHOICE, "");
        Ledger.note(village, OLD, "");
        SiteClaims.release(village, CLAIM);
    }

    /** Tests: a layout ordered is built whatever the town's size. */
    public static boolean anySizeForTests;

    /** Tests: order this layout ("ROW"...). */
    public static void chooseForTests(UUID village, @Nullable String layout) {
        Ledger.note(village, CHOICE, layout == null ? "" : layout);
    }

    /** Tests: every piece of a site's drawing: {name, block count, stall trade or ""}. */
    public static List<String[]> piecesForTests(Site s) {
        List<String[]> out = new ArrayList<>();
        for (Piece p : draw(s, null)) out.add(new String[]{ p.name(), String.valueOf(p.blocks().size()), p.stall() == null ? "" : p.stall().trade() });
        return out;
    }

    /** Tests: a layout's whole bill, in the town's wood. */
    public static Map<Item, Integer> billForTests(ServerLevel level, Villages.Village v, Layout l) {
        return bill(level, v, l);
    }

    /**
     * Tests: what is wrong with the town's market place as it stands, or "": a block of the drawing missing, two pieces on
     * one cell, its ground on the square, a street or another site, an aisle or the entrance blocked, a stall without its
     * counter, till, stock or sign.
     */
    public static String auditForTests(ServerLevel level, Villages.Village v) {
        Site s = site(v.id());
        if (s == null) return "no site";
        List<String> bad = new ArrayList<>();
        List<Piece> ps = draw(s, woodOf(level, v));
        dress(level, v, s, ps);
        Map<BlockPos, Integer> owner = new HashMap<>();
        int missing = 0;
        for (int k = 0; k < ps.size(); k++) {
            for (Map.Entry<BlockPos, BlockState> e : ps.get(k).blocks().entrySet()) {
                Integer was = owner.put(e.getKey(), k);
                if (was != null && was != k) bad.add("two pieces on " + e.getKey().toShortString() + " (" + ps.get(was).name() + ", " + ps.get(k).name() + ")");
                if (level.getBlockState(e.getKey()).getBlock() != e.getValue().getBlock()) {
                    if (missing++ < 3) bad.add("missing " + e.getValue().getBlock() + " at " + e.getKey().toShortString() + " (" + ps.get(k).name()
                        + "; there " + level.getBlockState(e.getKey()).getBlock() + ")");
                }
            }
        }
        if (missing > 3) bad.add(missing + " blocks missing in all");
        String hit = SiteClaims.meets(v.id(), s.x0(), s.z0(), s.x1(), s.z1(), 0, CLAIM);
        if (hit != null) bad.add("its ground meets the " + hit);
        BlockPos heart = v.centre();
        int blocked = 0;
        for (int x = s.x0(); x <= s.x1(); x++) {
            for (int z = s.z0(); z <= s.z1(); z++) {
                if (TownPlan.isSquare(x - heart.getX(), z - heart.getZ()) || Layouts.street(v, x - heart.getX(), z - heart.getZ())) {
                    bad.add("on the square or a street at " + x + "," + z);
                    x = s.x1() + 1;
                    break;
                }
                for (int up = 0; up <= 1; up++) {
                    BlockPos p = new BlockPos(x, s.y() + up, z);
                    if (owner.containsKey(p)) continue;
                    BlockState st = level.getBlockState(p);
                    if (!st.isAir() && !st.canBeReplaced() && !(st.getBlock() instanceof WallSignBlock) && blocked++ < 3)
                        bad.add("in the way: " + st.getBlock() + " at " + p.toShortString());
                }
            }
        }
        if (blocked > 0) bad.add(blocked + " cells of its aisles blocked");
        BlockPos door = s.at((s.width() - 1) / 2 + (s.layout() == Layout.HALL ? -5 : 0), 0, 0);
        if (!level.getBlockState(door).isAir() || !level.getBlockState(door.above()).isAir()) bad.add("its entrance blocked at " + door.toShortString());
        for (Piece p : ps) {
            Stall st = p.stall();
            if (st == null) continue;
            String who = st.trade();
            if (!level.getBlockState(st.counter()).is(Blocks.BARREL)) bad.add(who + ": no counter");
            if (!(level.getBlockEntity(st.till()) instanceof TillBlockEntity be) || !be.bound()) bad.add(who + ": no till rung up for the market");
            if (!level.getBlockState(st.keeper().relative(st.front().getClockWise(), -1)).is(TillItems.PRODUCE_CRATE.get())) bad.add(who + ": no crate of stock");
            int frames = 0;
            for (BlockPos show : st.shows()) frames += level.getEntitiesOfClass(ItemFrame.class, new AABB(show), f -> !f.getItem().isEmpty()).size();
            if (frames == 0 && !TownLife.storeGoods(level, v.id()).isEmpty()) bad.add(who + ": nothing shown");
            if (!(level.getBlockEntity(st.sign()) instanceof SignBlockEntity sign)
                    || !sign.getFrontText().getMessage(1, false).getString().equals(who)) bad.add(who + ": no sign with its name");
        }
        return String.join("; ", bad);
    }

    /** Tests: every cell of every piece of the town's site and what it should be. */
    public static Map<BlockPos, BlockState> drawingForTests(ServerLevel level, Villages.Village v) {
        Site s = site(v.id());
        Map<BlockPos, BlockState> out = new LinkedHashMap<>();
        if (s == null) return out;
        for (Piece p : draw(s, woodOf(level, v))) out.putAll(p.blocks());
        return out;
    }
}
