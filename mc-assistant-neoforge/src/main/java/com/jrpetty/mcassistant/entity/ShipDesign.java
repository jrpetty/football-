package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.block.AnchorBlock;
import com.jrpetty.mcassistant.block.FurledSailBlock;
import com.jrpetty.mcassistant.item.HarbourItems;
import net.minecraft.core.Direction;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.BannerBlock;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CrossCollisionBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BellAttachType;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * [harbour] A ship's plan: every block of her, where it is and what it is, worked out from her kind (ShipClass) the way a
 * shipwright lays off a hull from its lines: the half-breadth at each station, drawn in toward the keel, a transom aft and a
 * stem forward; then her decks, her raised quarterdeck and forecastle, her masts, yards and furled canvas, her standing
 * rigging (as rope from the mastheads), her fittings and her hold. The same plan is set down in the world at a berth or a
 * slipway (Ships) and drawn by the client as she sails (ShipEntity's renderer); it also gives the order a yard builds her in.
 *
 * <p>Her own frame: {@code a} along her from the transom (0) forward, {@code b} across her (+ to starboard), {@code y} up from
 * the waterline (0 is the level of the water's top block). Blocks are given as they stand with her bow to the east (+x);
 * ShipPlace turns them to her heading.
 *
 * <p>The merchantman (the big English trading ship): a copper-sheathed bottom, a black hull with an ochre strake and its
 * painted ports (the old chequer), a raised quarterdeck over the captain's cabin (his bed, his chart table and desk, his
 * chest, a carpet and a lamp, stern windows), the wheel on the quarterdeck, the forecastle over the galley, a lower deck with
 * the crew's berths, a cargo hatch and companion stairs down to a hold of chests and barrels, three masts with fighting tops,
 * yards with their sails furled, a bowsprit, anchors at the catheads, a bell, lanterns at the taffrail and the town's colours
 * at every masthead and the ensign aft.
 */
public final class ShipDesign {

    private ShipDesign() {}

    /** What a block of her is: the yard builds her in this order, and the roles say what each is for. */
    public enum Role { KEEL, FRAME, HULL, DECK, AIR, RAIL, MAST, YARD, RIGGING, FITTING, HOLD, FLAG }

    /** One block of her: where (her frame), what, what for. */
    public record Cell(int a, int b, int y, BlockState state, Role role) {
        public long key() { return pack(a, b, y); }
    }

    /** A rope of her standing rigging, end to end, in her frame (blocks, a block's corner at its least a, y, b). */
    public record Rope(float a0, float y0, float b0, float a1, float y1, float b1, boolean ratlines) {}

    /** The kinds of sail she sets under way. */
    public enum SailKind { SQUARE, GAFF, JIB }

    /**
     * A sail as she sets it (the renderer draws the canvas; furled, it is the blocks on the yard). SQUARE: hung from a yard at
     * {@code a0} across {@code -w0..w0} at the head ({@code y0}) to {@code -w1..w1} at the foot ({@code y1}). GAFF: in her middle
     * line, luff on the mast at {@code a0} from {@code y1} (foot) to {@code y0} (head), leech at {@code a1} from the boom's end to
     * the gaff's end at {@code w0}. JIB: a triangle from the bowsprit's end ({@code a1, y1}) to the mast ({@code a0, y0}) and
     * its tack at ({@code w1}, foot height {@code w0}).
     */
    public record Sail(SailKind kind, float a0, float y0, float a1, float y1, float w0, float w1) {}

    /** Her plan. */
    public static final class Plan {
        public final ShipClass kind;
        public final List<Cell> cells = new ArrayList<>();
        /** Her ropes, by the masthead they are made fast at (that masthead's a, b, y packed). */
        public final Map<Long, List<Rope>> ropes = new LinkedHashMap<>();
        public final List<Sail> sails = new ArrayList<>();
        /** Her hold: each chest's and barrel's place. */
        public final List<int[]> holds = new ArrayList<>();
        /** The captain's chest (in his cabin), if she has a cabin. */
        @Nullable public int[] captainsChest;
        /** The wheel, the gangway (the gap in her port bulwark, at deck level), the cargo hatch over the hold. */
        public int[] wheel = { 0, 0, 0 }, gangway = { 0, 0, 0 }, hatch = { 0, 0, 0 };
        /** Where her anchors hang at the catheads: port, starboard. */
        public int[] portAnchor, starboardAnchor;
        /** Places to stand: on her upper deck, her lower deck (or hold), her quarterdeck, in her cabin. */
        public final Map<String, int[]> stands = new LinkedHashMap<>();
        public int minA, maxA, minB, maxB, minY, maxY;
        /** Her main deck's floor, her hull's bottom (her hold's floor), the lower deck's floor (or Integer.MIN_VALUE). */
        public int mainDeck, bottom, lowerDeck;
        /** Half her beam at the main deck. */
        public int half;
        /** The canvas's colour (packed rgb) when she sets it. */
        public int canvas;

        Plan(ShipClass kind) {
            this.kind = kind;
        }

        /** Her blocks by place (her frame). */
        public Map<Long, Cell> byKey() {
            Map<Long, Cell> m = new HashMap<>();
            for (Cell c : cells) m.put(c.key(), c);
            return m;
        }

        /** How many of her blocks are solid (not the air in her). */
        public int solid() {
            int n = 0;
            for (Cell c : cells) if (c.role != Role.AIR) n++;
            return n;
        }

        public int length() { return maxA - minA + 1; }
    }

    /**
     * Her blocks the client draws by their block entity's renderer as she sails (beds, chests, a bell's bell), each in its own
     * place and turned as it stands in her plan (ShipRenderer). The rest of her is her baked hull.
     */
    public static List<Cell> drawnByBlockEntity(Plan p) {
        List<Cell> out = new ArrayList<>();
        for (Cell c : p.cells) {
            if (c.role == Role.AIR || c.role == Role.FLAG || !(c.state.getBlock() instanceof net.minecraft.world.level.block.EntityBlock)) continue;
            if (c.state.getRenderShape() == net.minecraft.world.level.block.RenderShape.ENTITYBLOCK_ANIMATED
                || c.state.getBlock() instanceof net.minecraft.world.level.block.BellBlock) out.add(c);
        }
        return out;
    }

    /**
     * The other place of a two-block fitting (a bed's other half, a door's other half), in her frame, or null for a block that
     * stands alone. A bed's foot has its head the way it faces; a head, its foot behind it.
     */
    @Nullable
    public static long[] partner(Cell c) {
        BlockState st = c.state;
        if (st.getBlock() instanceof BedBlock) {
            Direction f = st.getValue(BedBlock.FACING);
            if (st.getValue(BedBlock.PART) == BedPart.HEAD) f = f.getOpposite();
            return new long[]{ pack(c.a + f.getStepX(), c.b + f.getStepZ(), c.y) };
        }
        if (st.getBlock() instanceof DoorBlock) {
            return new long[]{ pack(c.a, c.b, c.y + (st.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER ? 1 : -1)) };
        }
        return null;
    }

    public static long pack(int a, int b, int y) {
        return ((long) (a + 512) << 40) | ((long) (b + 512) << 20) | (long) (y + 512);
    }

    public static int[] unpack(long k) {
        return new int[]{ (int) (k >> 40) - 512, (int) ((k >> 20) & 0xFFFFF) - 512, (int) (k & 0xFFFFF) - 512 };
    }

    // ================================================================== the lines of each kind

    private record Mast(int a, int lowerTop, int top, int[] yardY, int[] yardHalf, boolean platform) {}

    private static final class Spec {
        int len;
        int[] halfAt;
        int bottom, lower = Integer.MIN_VALUE, main;
        int qdEnd = -1, qdFloor;
        int fcStart = 999, fcFloor;
        Mast[] masts;
        int[] boom;        // a from, a to, y (a gaff boom aft of the mast at the boom's forward end), or null
        int gaffTop;       // the gaff's peak height
        int bowsprit;      // blocks beyond the stem
        int[] wheel;
        BlockState below, wale, strake, upper, bulwark, cap, deck, lowerFloor, inner;
        boolean ports, copper;
        int gangA;
        int[] companion;   // a of the top step, b, how many steps down (to the next floor below the main deck)
        int[] holdStair;   // a of the top step, b (lower deck to the hold), or null
        int[] hatch;       // a, half-width across (the hatch is two long)
        int canvas;
    }

    private static int[] halves(int first, int body, int bodyLen, int... bow) {
        int[] out = new int[1 + bodyLen + bow.length];
        out[0] = first;
        for (int i = 0; i < bodyLen; i++) out[1 + i] = body;
        System.arraycopy(bow, 0, out, 1 + bodyLen, bow.length);
        return out;
    }

    private static Spec spec(ShipClass c) {
        Spec s = new Spec();
        BlockState dark = Blocks.DARK_OAK_PLANKS.defaultBlockState();
        s.below = dark;
        s.wale = dark;
        s.strake = Blocks.BIRCH_PLANKS.defaultBlockState();
        s.upper = dark;
        s.bulwark = dark;
        s.cap = Blocks.SPRUCE_SLAB.defaultBlockState();
        s.deck = Blocks.OAK_PLANKS.defaultBlockState();
        s.lowerFloor = Blocks.SPRUCE_PLANKS.defaultBlockState();
        s.inner = Blocks.SPRUCE_PLANKS.defaultBlockState();
        s.canvas = 0xEDE4CF;
        switch (c) {
            case MERCHANTMAN -> {
                s.halfAt = halves(3, 4, 21, 3, 3, 2, 2, 1, 0);
                s.len = s.halfAt.length;
                s.bottom = -3;
                s.lower = 0;
                s.main = 3;
                s.qdEnd = 8;
                s.qdFloor = 6;
                s.fcStart = 22;
                s.fcFloor = 6;
                s.masts = new Mast[]{
                    new Mast(4, 14, 20, new int[]{ 11, 16 }, new int[]{ 4, 3 }, false),
                    new Mast(13, 15, 28, new int[]{ 10, 16, 22, 26 }, new int[]{ 6, 5, 4, 2 }, true),
                    new Mast(21, 14, 25, new int[]{ 10, 15, 20, 23 }, new int[]{ 5, 4, 3, 2 }, true) };
                s.boom = new int[]{ 0, 3, 8 };
                s.gaffTop = 13;
                s.bowsprit = 6;
                s.wheel = new int[]{ 7, 0, 7 };
                s.ports = true;
                s.below = Blocks.SPRUCE_PLANKS.defaultBlockState();
                s.gangA = 11;
                s.companion = new int[]{ 19, -2, 3 };
                s.holdStair = new int[]{ 11, 2 };
                s.hatch = new int[]{ 15, 1 };
            }
            case BRIG -> {
                s.halfAt = halves(2, 3, 15, 2, 2, 1, 1, 0);
                s.len = s.halfAt.length;
                s.bottom = -2;
                s.main = 2;
                s.qdEnd = 5;
                s.qdFloor = 5;
                s.masts = new Mast[]{
                    new Mast(9, 12, 21, new int[]{ 8, 13, 17, 20 }, new int[]{ 5, 4, 3, 2 }, true),
                    new Mast(15, 11, 19, new int[]{ 7, 12, 16, 18 }, new int[]{ 4, 3, 2, 1 }, true) };
                s.boom = new int[]{ 0, 8, 7 };
                s.gaffTop = 12;
                s.bowsprit = 4;
                s.wheel = new int[]{ 4, 0, 6 };
                s.ports = true;
                s.below = Blocks.SPRUCE_PLANKS.defaultBlockState();
                s.gangA = 10;
                s.companion = new int[]{ 14, 1, 4 };
                s.hatch = new int[]{ 7, 1 };
            }
            case CUTTER -> {
                s.halfAt = halves(1, 2, 11, 1, 1, 0);
                s.len = s.halfAt.length;
                s.bottom = -1;
                s.main = 2;
                s.masts = new Mast[]{ new Mast(6, 11, 16, new int[]{ 13 }, new int[]{ 2 }, false) };
                s.boom = new int[]{ 0, 5, 5 };
                s.gaffTop = 11;
                s.bowsprit = 3;
                s.wheel = new int[]{ 1, 0, 3 };
                s.strake = Blocks.WHITE_TERRACOTTA.defaultBlockState();
                s.deck = Blocks.BIRCH_PLANKS.defaultBlockState();
                s.gangA = 8;
                s.companion = new int[]{ 10, 0, 3 };
                s.hatch = new int[]{ 3, 0 };
            }
            case SMACK -> {
                s.halfAt = halves(1, 2, 7, 1, 0);
                s.len = s.halfAt.length;
                s.bottom = 0;
                s.main = 2;
                s.masts = new Mast[]{ new Mast(6, 8, 11, new int[]{ 7 }, new int[]{ 3 }, false) };
                s.bowsprit = 0;
                s.wheel = new int[]{ 1, 0, 3 };
                s.below = Blocks.SPRUCE_PLANKS.defaultBlockState();
                s.wale = Blocks.SPRUCE_PLANKS.defaultBlockState();
                s.strake = Blocks.SPRUCE_PLANKS.defaultBlockState();
                s.upper = Blocks.DARK_OAK_PLANKS.defaultBlockState();
                s.deck = Blocks.SPRUCE_PLANKS.defaultBlockState();
                s.gangA = 4;
                s.hatch = new int[]{ 3, 1 };
                s.canvas = 0xA9532F;
            }
            default -> throw new IllegalArgumentException("a skiff is the game's own boat: " + c);
        }
        return s;
    }

    // ================================================================== the hull

    private static int topY(Spec s, int a) {
        if (a <= s.qdEnd) return s.qdFloor;
        if (a >= s.fcStart) return s.fcFloor;
        return s.main;
    }

    private static int hw(Spec s, int a, int y) {
        if (a < 0 || a >= s.len) return -1;
        int h = s.halfAt[a] - Math.max(0, s.bottom + 2 - y);
        if (a == 0 && y <= s.bottom + 1) h--;
        return h;
    }

    private static boolean inside(Spec s, int a, int b, int y) {
        if (a < 0 || a >= s.len || y < s.bottom || y > topY(s, a)) return false;
        int h = hw(s, a, y);
        return h >= 0 && Math.abs(b) <= h;
    }

    private static boolean floor(Spec s, int a, int y) {
        return y == s.main || y == s.lower || y == topY(s, a);
    }

    private static final Map<ShipClass, Map<Integer, Plan>> CACHE = new EnumMap<>(ShipClass.class);

    /** Her plan, flying this colour (a plan is worked out once and kept). */
    public static synchronized Plan of(ShipClass c, DyeColor colour) {
        return CACHE.computeIfAbsent(c, k -> new HashMap<>()).computeIfAbsent(colour.getId(), k -> build(c, colour));
    }

    private static final Map<Integer, Plan> VISITORS = new HashMap<>();

    /**
     * [trade-world] A merchant ship from over the sea, as she lies alongside a town's pier (ShipHull): a cutter in her
     * land's colours, laid off as ours are, her gangway on her starboard side (the pier's side as she comes in bow first).
     */
    public static synchronized Plan visitor(DyeColor colour) {
        return VISITORS.computeIfAbsent(colour.getId(), k -> mirrored(of(ShipClass.CUTTER, colour)));
    }

    /**
     * [harbour] Her plan as fitted out by her people: blocks set (a chest, a torch, a bed put aboard, a fitting changed, a door
     * open) and fittings taken off. The rest is her plan as built. Worked out again only when her fitting changes.
     */
    public static Plan fitted(Plan p, Map<Long, BlockState> set, java.util.Set<Long> removed) {
        if (set.isEmpty() && removed.isEmpty()) return p;
        Plan m = new Plan(p.kind);
        for (Cell c : p.cells) {
            if (removed.contains(c.key())) {
                m.cells.add(new Cell(c.a(), c.b(), c.y(), Blocks.AIR.defaultBlockState(), Role.AIR));
                continue;
            }
            BlockState st = set.get(c.key());
            m.cells.add(st == null ? c : new Cell(c.a(), c.b(), c.y(), st, st.isAir() ? Role.AIR : c.role() == Role.AIR ? Role.FITTING : c.role()));
        }
        java.util.Set<Long> had = new java.util.HashSet<>();
        for (Cell c : p.cells) had.add(c.key());
        for (Map.Entry<Long, BlockState> e : set.entrySet()) {
            if (had.contains(e.getKey()) || e.getValue().isAir()) continue;
            int[] k = unpack(e.getKey());
            m.cells.add(new Cell(k[0], k[1], k[2], e.getValue(), Role.FITTING));
        }
        m.ropes.putAll(p.ropes);
        m.sails.addAll(p.sails);
        m.holds.addAll(p.holds);
        m.captainsChest = p.captainsChest;
        m.wheel = p.wheel; m.gangway = p.gangway; m.hatch = p.hatch;
        m.portAnchor = p.portAnchor; m.starboardAnchor = p.starboardAnchor;
        m.stands.putAll(p.stands);
        m.minA = p.minA; m.maxA = p.maxA; m.minB = p.minB; m.maxB = p.maxB; m.minY = p.minY; m.maxY = p.maxY;
        for (Cell c : m.cells) { m.minY = Math.min(m.minY, c.y()); m.maxY = Math.max(m.maxY, c.y()); }
        m.mainDeck = p.mainDeck; m.bottom = p.bottom; m.lowerDeck = p.lowerDeck; m.half = p.half; m.canvas = p.canvas;
        return m;
    }

    /** Her plan mirrored side for side (starboard for port): every block, rope, place and fitting. */
    static Plan mirrored(Plan p) {
        Plan m = new Plan(p.kind);
        for (Cell c : p.cells) m.cells.add(new Cell(c.a(), -c.b(), c.y(), c.state().mirror(net.minecraft.world.level.block.Mirror.LEFT_RIGHT), c.role()));
        for (Map.Entry<Long, List<Rope>> e : p.ropes.entrySet()) {
            int[] k = unpack(e.getKey());
            List<Rope> rs = new ArrayList<>();
            // A rope's ends are given from a block's corner (its least b): mirrored about the middle line, b -> 1 - b.
            for (Rope r : e.getValue()) rs.add(new Rope(r.a0(), r.y0(), 1F - r.b0(), r.a1(), r.y1(), 1F - r.b1(), r.ratlines()));
            m.ropes.put(pack(k[0], -k[1], k[2]), rs);
        }
        m.sails.addAll(p.sails);
        for (int[] h : p.holds) m.holds.add(new int[]{ h[0], -h[1], h[2] });
        m.captainsChest = p.captainsChest == null ? null : new int[]{ p.captainsChest[0], -p.captainsChest[1], p.captainsChest[2] };
        m.wheel = new int[]{ p.wheel[0], -p.wheel[1], p.wheel[2] };
        m.gangway = new int[]{ p.gangway[0], -p.gangway[1], p.gangway[2] };
        m.hatch = new int[]{ p.hatch[0], -p.hatch[1], p.hatch[2] };
        m.portAnchor = p.starboardAnchor == null ? null : new int[]{ p.starboardAnchor[0], -p.starboardAnchor[1], p.starboardAnchor[2] };
        m.starboardAnchor = p.portAnchor == null ? null : new int[]{ p.portAnchor[0], -p.portAnchor[1], p.portAnchor[2] };
        p.stands.forEach((k, v) -> m.stands.put(k, new int[]{ v[0], -v[1], v[2] }));
        m.minA = p.minA; m.maxA = p.maxA; m.minB = -p.maxB; m.maxB = -p.minB; m.minY = p.minY; m.maxY = p.maxY;
        m.mainDeck = p.mainDeck; m.bottom = p.bottom; m.lowerDeck = p.lowerDeck; m.half = p.half; m.canvas = p.canvas;
        return m;
    }

    static Plan build(ShipClass c, DyeColor colour) {
        Spec s = spec(c);
        Plan p = new Plan(c);
        p.mainDeck = s.main;
        p.bottom = s.bottom;
        p.lowerDeck = s.lower;
        p.half = s.halfAt[s.len / 2];
        p.canvas = s.canvas;
        Map<Long, Cell> m = new LinkedHashMap<>();
        // The hull: skin, floors, and the air within.
        for (int a = 0; a < s.len; a++) {
            for (int y = s.bottom; y <= topY(s, a); y++) {
                int h = hw(s, a, y);
                for (int b = -h; b <= h; b++) {
                    boolean skin = y == s.bottom || !inside(s, a, b, y - 1) || !inside(s, a + 1, b, y) || !inside(s, a - 1, b, y)
                        || !inside(s, a, b + 1, y) || !inside(s, a, b - 1, y);
                    if (skin) put(m, a, b, y, skinState(s, a, b, y), Role.HULL);
                    else if (floor(s, a, y)) put(m, a, b, y, y == s.main || y == topY(s, a) ? s.deck : s.lowerFloor, Role.DECK);
                    else put(m, a, b, y, Blocks.AIR.defaultBlockState(), Role.AIR);
                }
            }
        }
        // The keel, and the rudder on the sternpost.
        for (int a = 1; a < s.len - 1; a++) {
            put(m, a, 0, s.bottom - 1, Blocks.DARK_OAK_LOG.defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.X), Role.KEEL);
        }
        for (int y = s.bottom; y < s.main; y++) put(m, -1, 0, y, Blocks.DARK_OAK_PLANKS.defaultBlockState(), Role.KEEL);
        put(m, -1, 0, s.main, Blocks.DARK_OAK_FENCE.defaultBlockState(), Role.KEEL);
        // The bulwarks: solid with a capping rail in the waist, an open rail of turned posts on the raised decks.
        for (int a = 0; a < s.len; a++) {
            int t = topY(s, a), h = hw(s, a, t);
            for (int b = -h; b <= h; b++) {
                if (!inside(s, a, b, t)) continue;
                boolean edge = !inside(s, a + 1, b, t) || !inside(s, a - 1, b, t) || !inside(s, a, b + 1, t) || !inside(s, a, b - 1, t);
                if (!edge) continue;
                boolean raised = t != s.main;
                if (a == s.gangA && t == s.main && Math.abs(b) == h) continue;                 // the gangway, either side
                if (raised) {
                    put(m, a, b, t + 1, Blocks.DARK_OAK_FENCE.defaultBlockState(), Role.RAIL);
                } else {
                    put(m, a, b, t + 1, s.bulwark, Role.RAIL);
                    put(m, a, b, t + 2, s.cap, Role.RAIL);
                }
            }
        }
        p.gangway = new int[]{ s.gangA, -(hw(s, s.gangA, s.main) + 0), s.main };
        // Stairs up to the quarterdeck and the forecastle, and the rail opened where they come up.
        if (s.qdEnd >= 0) {
            int h = hw(s, s.qdEnd + 1, s.main) - 1;
            for (int side : new int[]{ -1, 1 }) {
                int b = side * h;
                for (int i = 1; i <= s.qdFloor - s.main; i++) {
                    put(m, s.qdEnd + 1 + (s.qdFloor - s.main) - i, b, s.main + i,
                        Blocks.SPRUCE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.WEST), Role.FITTING);
                }
                m.remove(pack(s.qdEnd, b, s.qdFloor + 1));
            }
        }
        if (s.fcStart < s.len) {
            int b = hw(s, s.fcStart, s.fcFloor) - 1;
            int steps = s.fcFloor - s.main;
            for (int i = 1; i <= steps; i++) {
                put(m, s.fcStart - 1 - steps + i, b, s.main + i,
                    Blocks.SPRUCE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.EAST), Role.FITTING);
            }
            m.remove(pack(s.fcStart, b, s.fcFloor + 1));
        }
        // The companion stairs down from the main deck, and from the lower deck to the hold.
        if (s.companion != null) {
            int a0 = s.companion[0], b = s.companion[1], n = s.companion[2];
            for (int i = 0; i < n; i++) {
                put(m, a0 - i, b, s.main - i, Blocks.SPRUCE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.EAST), Role.FITTING);
                if (i > 0) put(m, a0 - i, b, s.main, Blocks.AIR.defaultBlockState(), Role.AIR);
            }
            // Headroom over the foot of the stair: one more opened in the deck above it, so a man walks down standing up.
            if (s.main - n >= s.bottom) put(m, a0 - n, b, s.main, Blocks.AIR.defaultBlockState(), Role.AIR);
            for (int i = 1; i < n; i++) {
                for (int y = s.main - i + 1; y < s.main; y++) put(m, a0 - i, b, y, Blocks.AIR.defaultBlockState(), Role.AIR);
            }
        }
        if (s.holdStair != null && s.lower != Integer.MIN_VALUE) {
            int a0 = s.holdStair[0], b = s.holdStair[1], n = s.lower - s.bottom;
            for (int i = 0; i < n; i++) {
                put(m, a0 - i, b, s.lower - i, Blocks.SPRUCE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.EAST), Role.FITTING);
                if (i > 0) put(m, a0 - i, b, s.lower, Blocks.AIR.defaultBlockState(), Role.AIR);
            }
            put(m, a0 - n, b, s.lower, Blocks.AIR.defaultBlockState(), Role.AIR);            // headroom at the stair's foot
            p.stands.put("hold", new int[]{ a0 - n, b, s.bottom + 1 });
        }
        // The cargo hatch: a grating of trapdoors over a well down to the hold (and through the lower deck).
        if (s.hatch != null) {
            int a0 = s.hatch[0], hb = s.hatch[1];
            BlockState grate = Blocks.SPRUCE_TRAPDOOR.defaultBlockState().setValue(TrapDoorBlock.HALF, Half.TOP)
                .setValue(TrapDoorBlock.FACING, Direction.EAST);
            for (int a = a0; a <= a0 + 1; a++) {
                for (int b = -hb; b <= hb; b++) {
                    if (c == ShipClass.SMACK) {
                        put(m, a, b, s.main, Blocks.AIR.defaultBlockState(), Role.AIR);              // the smack's open well
                    } else {
                        put(m, a, b, s.main, grate, Role.FITTING);
                        if (s.lower != Integer.MIN_VALUE) put(m, a, b, s.lower, grate, Role.FITTING);
                    }
                }
            }
            p.hatch = new int[]{ a0, 0, s.main };
        }
        // The masts: a log to the top of the lower mast, a topmast above it, the masthead cap; the tops; the yards with their
        // sails furled; the colours at the masthead.
        for (Mast mast : s.masts) {
            for (int y = s.bottom + 1; y <= mast.top; y++) {
                BlockState st = y == mast.top ? HarbourItems.MASTHEAD.get().defaultBlockState()
                    : y <= mast.lowerTop ? Blocks.SPRUCE_LOG.defaultBlockState() : Blocks.SPRUCE_FENCE.defaultBlockState();
                put(m, mast.a, 0, y, st, y == mast.top ? Role.RIGGING : Role.MAST);
            }
            put(m, mast.a, 0, mast.top + 1, banner(colour, 0), Role.FLAG);
            if (mast.platform) {
                BlockState top = Blocks.SPRUCE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.TOP);
                for (int da = -1; da <= 1; da++) for (int db = -1; db <= 1; db++) {
                    if (da != 0 || db != 0) put(m, mast.a + da, db, mast.lowerTop, top, Role.MAST);
                }
            }
            for (int i = 0; i < mast.yardY.length; i++) {
                int yy = mast.yardY[i], hh = mast.yardHalf[i];
                for (int b = -hh; b <= hh; b++) {
                    if (b == 0) continue;
                    put(m, mast.a, b, yy, HarbourItems.FURLED_SAIL.get().defaultBlockState().setValue(FurledSailBlock.AXIS, Direction.Axis.Z), Role.YARD);
                }
            }
        }
        if (s.boom != null) {
            for (int a = s.boom[0]; a <= s.boom[1]; a++) {
                put(m, a, 0, s.boom[2], HarbourItems.FURLED_SAIL.get().defaultBlockState().setValue(FurledSailBlock.AXIS, Direction.Axis.X), Role.YARD);
            }
        }
        // The bowsprit, rising forward of the stem, and the knee of the head under it.
        int stemTop = topY(s, s.len - 1);
        for (int i = 1; i <= s.bowsprit; i++) {
            int y = stemTop + (i - 1) / 2;
            BlockState st = i <= 2 ? Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.X)
                : Blocks.SPRUCE_FENCE.defaultBlockState().setValue(net.minecraft.world.level.block.FenceBlock.EAST, i < s.bowsprit && (i % 2 == 1))
                    .setValue(net.minecraft.world.level.block.FenceBlock.WEST, i % 2 == 0);       // her jib-boom's lengths joined, as in the world
            put(m, s.len - 1 + i, 0, y, st, Role.MAST);
        }
        if (s.bowsprit > 0) {
            for (int y = Math.max(s.bottom + 2, 0); y < stemTop; y++) put(m, s.len, 0, y, Blocks.DARK_OAK_PLANKS.defaultBlockState(), Role.HULL);
        }
        // The wheel on its deck.
        put(m, s.wheel[0], s.wheel[1], s.wheel[2], HarbourItems.SHIP_WHEEL.get().defaultBlockState()
            .setValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING, Direction.EAST), Role.FITTING);
        p.wheel = s.wheel.clone();
        fittings(c, s, p, m, colour);
        // Lifts, stays, shrouds.
        rig(s, p);
        sails(s, p);
        // The air in her where a fitting stood is not air; and fences, panes and rails joined to what is beside them.
        connect(m);
        p.cells.addAll(m.values());
        // The yard's order: keel, then the hull from the bottom up, the decks, the rails, the masts, and the rest.
        p.cells.sort((x, y) -> {
            int r = Integer.compare(order(x.role), order(y.role));
            if (r != 0) return r;
            r = Integer.compare(x.y, y.y);
            return r != 0 ? r : Integer.compare(x.a, y.a);
        });
        p.minA = Integer.MAX_VALUE;
        p.minB = Integer.MAX_VALUE;
        p.minY = Integer.MAX_VALUE;
        p.maxA = Integer.MIN_VALUE;
        p.maxB = Integer.MIN_VALUE;
        p.maxY = Integer.MIN_VALUE;
        for (Cell cell : p.cells) {
            p.minA = Math.min(p.minA, cell.a);
            p.maxA = Math.max(p.maxA, cell.a);
            p.minB = Math.min(p.minB, cell.b);
            p.maxB = Math.max(p.maxB, cell.b);
            p.minY = Math.min(p.minY, cell.y);
            p.maxY = Math.max(p.maxY, cell.y);
        }
        p.stands.putIfAbsent("deck", new int[]{ s.gangA, 0, s.main + 1 });
        if (s.lower != Integer.MIN_VALUE) p.stands.putIfAbsent("lower", new int[]{ s.gangA, -1, s.lower + 1 });
        if (s.qdEnd >= 0) p.stands.putIfAbsent("quarterdeck", new int[]{ s.wheel[0] - 1, 0, s.qdFloor + 1 });
        return p;
    }

    private static int order(Role r) {
        return switch (r) {
            case KEEL -> 0;
            case FRAME -> 1;
            case HULL -> 2;
            case DECK -> 3;
            case AIR -> 4;
            case RAIL -> 5;
            case MAST -> 6;
            case YARD -> 7;
            case RIGGING -> 8;
            case HOLD -> 9;
            case FITTING -> 10;
            case FLAG -> 11;
        };
    }

    private static BlockState skinState(Spec s, int a, int b, int y) {
        if (y < 0) return s.below;
        if (y == 0) return s.wale;
        boolean strake = s.ports ? (y == s.main - 1 || a <= s.qdEnd && y == s.qdFloor - 1) : y == s.main - 1;
        if (strake) {
            boolean port = s.ports && Math.abs(b) == hw(s, a, y) && a % 3 == 1 && a > 1 && a < s.len - 3;
            return port ? Blocks.DARK_OAK_PLANKS.defaultBlockState() : s.strake;
        }
        return s.upper;
    }

    private static void put(Map<Long, Cell> m, int a, int b, int y, BlockState st, Role r) {
        m.put(pack(a, b, y), new Cell(a, b, y, st, r));
    }

    private static BlockState banner(DyeColor colour, int rotation) {
        Block b = BannerBlock.byColor(colour);
        return b.defaultBlockState().setValue(BannerBlock.ROTATION, rotation);
    }

    private static BlockState lantern(boolean hanging) {
        return Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, hanging);
    }

    // ================================================================== her fittings

    private static void fittings(ShipClass c, Spec s, Plan p, Map<Long, Cell> m, DyeColor colour) {
        BlockState barrel = Blocks.BARREL.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP);
        // The hold: chests along her sides and barrels at the ends, as many as her kind carries.
        List<int[]> spots = new ArrayList<>();
        int holdY = s.bottom + 1;
        if (c == ShipClass.SMACK) {
            for (int a = s.hatch[0]; a <= s.hatch[0] + 1; a++) spots.add(new int[]{ a, 0, 1, 1 });
        } else {
            int h = hw(s, s.len / 2, holdY) - 1;
            for (int a = 2; a < s.len - 2; a++) {
                for (int side : new int[]{ -1, 1 }) {
                    int b = side * Math.max(0, h);
                    if (h <= 0 && side > 0) continue;
                    if (hw(s, a, holdY) - 1 < Math.abs(b) || !(m.get(pack(a, b, holdY)) instanceof Cell cc) || cc.role != Role.AIR) continue;
                    if (isMast(s, a) && b == 0) continue;
                    if (stairNear(s, a, b)) continue;
                    if (m.get(pack(a, b, holdY + 1)) instanceof Cell above && above.role != Role.AIR) continue;
                    spots.add(new int[]{ a, b, holdY, 0 });
                }
            }
            // Barrels up forward where the hull narrows, stacked two high.
            for (int a = s.len - 3; a > s.len / 2 && spots.size() < c.holds * 2; a--) {
                for (int b = -1; b <= 1; b++) {
                    for (int y = holdY; y <= holdY + 1; y++) {
                        if (m.get(pack(a, b, y)) instanceof Cell cc && cc.role == Role.AIR && !isMast(s, a)) spots.add(new int[]{ a, b, y, 1 });
                    }
                }
            }
        }
        int n = 0;
        for (int[] sp : spots) {
            if (n >= c.holds) break;
            BlockState st = sp[3] == 1 ? barrel : Blocks.CHEST.defaultBlockState()
                .setValue(net.minecraft.world.level.block.ChestBlock.FACING, sp[1] < 0 ? Direction.SOUTH : Direction.NORTH);
            put(m, sp[0], sp[1], sp[2], st, Role.HOLD);
            p.holds.add(new int[]{ sp[0], sp[1], sp[2] });
            n++;
        }
        // Lanterns hung under the deck along the lower deck (or in the hold of a ship with none).
        for (int hy : new int[]{ s.lower != Integer.MIN_VALUE ? s.lower - 1 : s.main - 1 }) {
            if (c == ShipClass.SMACK) break;
            for (int a = 3; a < s.len - 3; a += 4) {
                if (isMast(s, a)) continue;
                if (m.get(pack(a, 0, hy)) instanceof Cell cc && cc.role == Role.AIR
                    && m.get(pack(a, 0, hy + 1)) instanceof Cell over && over.role == Role.DECK) put(m, a, 0, hy, lantern(true), Role.FITTING);
            }
        }
        int lampY = s.lower != Integer.MIN_VALUE ? s.main - 1 : -99;
        if (lampY > -99) {
            int ty = s.lower + 1, ta = s.len / 2 + 3;
            for (int a = ta; a <= ta + 2; a++) {
                if (isMast(s, a) || stairNear(s, a, 0) || stairNear(s, a, 1)) continue;
                if (!free(m, a, 0, ty) || !free(m, a, 1, ty) || !free(m, a, -1, ty)) continue;
                put(m, a, 0, ty, Blocks.SPRUCE_FENCE.defaultBlockState(), Role.FITTING);
                put(m, a, 0, ty + 1, Blocks.SPRUCE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM), Role.FITTING);
                put(m, a, 1, ty, Blocks.SPRUCE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.SOUTH), Role.FITTING);
                put(m, a, -1, ty, Blocks.SPRUCE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.NORTH), Role.FITTING);
            }
            for (int a = 3; a < s.len - 3; a += 6) {
                if (m.get(pack(a, 0, lampY)) instanceof Cell cc && cc.role == Role.AIR && !isMast(s, a)
                    && m.get(pack(a, 0, lampY + 1)) instanceof Cell over && over.role == Role.DECK) put(m, a, 0, lampY, lantern(true), Role.FITTING);
            }
        }
        // On deck: casks lashed by the bulwarks, the ship's bell, lanterns at the taffrail, the ensign aft.
        int dy = s.main + 1;
        int h = hw(s, s.len / 2, s.main) - 1;
        for (int a : new int[]{ s.gangA + 3, s.gangA + 4 }) {
            if (a < s.len - 3 && free(m, a, h, dy) && !isMast(s, a)) put(m, a, h, dy, barrel, Role.FITTING);
        }
        if (c == ShipClass.MERCHANTMAN || c == ShipClass.BRIG) {
            int ba = s.masts[s.masts.length - 1].a - 2;
            if (free(m, ba, -h, dy)) put(m, ba, -h, dy, Blocks.BELL.defaultBlockState().setValue(BlockStateProperties.BELL_ATTACHMENT, BellAttachType.FLOOR)
                .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST), Role.FITTING);
        }
        int aft = topY(s, 0);
        for (int b : new int[]{ -hw(s, 0, aft), hw(s, 0, aft) }) {
            if (m.get(pack(0, b, aft + 1)) instanceof Cell rail && rail.role == Role.RAIL && rail.state.is(Blocks.DARK_OAK_FENCE)) {
                put(m, 0, b, aft + 2, lantern(false), Role.FITTING);
            } else if (free(m, 0, b, aft + 1)) {
                put(m, 0, b, aft + 1, lantern(false), Role.FITTING);
            }
        }
        if (s.qdEnd >= 0) {
            int qh = hw(s, s.qdEnd, s.qdFloor);
            for (int b : new int[]{ -qh, qh }) if (m.get(pack(s.qdEnd, b, s.qdFloor + 1)) != null) put(m, s.qdEnd, b, s.qdFloor + 2, lantern(false), Role.FITTING);
            put(m, -1, 0, s.qdFloor, Blocks.DARK_OAK_FENCE.defaultBlockState(), Role.FITTING);
            put(m, -1, 0, s.qdFloor + 1, Blocks.DARK_OAK_FENCE.defaultBlockState(), Role.FITTING);
            put(m, -1, 0, s.qdFloor + 2, banner(colour, 0), Role.FLAG);
        } else {
            put(m, 0, 0, s.main + 1, Blocks.DARK_OAK_FENCE.defaultBlockState(), Role.FITTING);
            put(m, 0, 0, s.main + 2, banner(colour, 0), Role.FLAG);
        }
        if (s.fcStart < s.len) {
            int fh = hw(s, s.fcStart, s.fcFloor);
            for (int b : new int[]{ -fh, fh }) if (m.get(pack(s.fcStart, b, s.fcFloor + 1)) != null) put(m, s.fcStart, b, s.fcFloor + 2, lantern(false), Role.FITTING);
        }
        // The anchors at the catheads, a beam out over each bow.
        int aa = s.len - 3;
        int ay = (s.fcStart < s.len ? s.fcFloor : s.main) - 1;
        int ah = hw(s, aa, ay) + 1;
        if (c != ShipClass.SMACK) {
            put(m, aa, -ah, ay + 1, Blocks.DARK_OAK_FENCE.defaultBlockState(), Role.FITTING);
            put(m, aa, ah, ay + 1, Blocks.DARK_OAK_FENCE.defaultBlockState(), Role.FITTING);
            put(m, aa, -ah, ay, HarbourItems.ANCHOR.get().defaultBlockState().setValue(AnchorBlock.FACING, Direction.NORTH), Role.FITTING);
            put(m, aa, ah, ay, HarbourItems.ANCHOR.get().defaultBlockState().setValue(AnchorBlock.FACING, Direction.SOUTH), Role.FITTING);
            p.portAnchor = new int[]{ aa, -ah, ay };
            p.starboardAnchor = new int[]{ aa, ah, ay };
        }
        // The captain's cabin under the quarterdeck.
        if (s.qdEnd >= 0) cabin(c, s, p, m);
        // The galley and the crew's berths.
        if (s.fcStart < s.len) {
            int gy = s.main + 1;
            put(m, s.fcStart + 2, 0, gy, Blocks.SMOKER.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.WEST), Role.FITTING);
            put(m, s.fcStart + 1, -2, gy, barrel, Role.FITTING);
            put(m, s.fcStart + 1, 2, gy, Blocks.WATER_CAULDRON.defaultBlockState().setValue(BlockStateProperties.LEVEL_CAULDRON, 3), Role.FITTING);
            put(m, s.fcStart + 1, -1, gy + 1, lantern(true), Role.FITTING);
            door(m, s.fcStart, -1, s.main + 1, Direction.WEST);
            p.stands.put("galley", new int[]{ s.fcStart + 1, 0, gy });
        }
        if (s.lower != Integer.MIN_VALUE) {
            int by = s.lower + 1, bh = hw(s, s.len / 2, by) - 1;
            for (int a : new int[]{ 3, 6, s.len - 9, s.len - 6 }) {
                if (free(m, a, -bh, by) && free(m, a + 1, -bh, by) && !isMast(s, a) && !isMast(s, a + 1)) {
                    put(m, a + 1, -bh, by, bed(DyeColor.WHITE, Direction.EAST, BedPart.HEAD), Role.FITTING);
                    put(m, a, -bh, by, bed(DyeColor.WHITE, Direction.EAST, BedPart.FOOT), Role.FITTING);
                }
            }
            p.stands.put("lower", new int[]{ s.gangA + 1, 1, by });
        }
    }

    private static boolean isMast(Spec s, int a) {
        for (Mast mm : s.masts) if (mm.a == a) return true;
        return false;
    }

    private static boolean stairNear(Spec s, int a, int b) {
        if (s.holdStair != null && b == s.holdStair[1] && a <= s.holdStair[0] && a >= s.holdStair[0] - 4) return true;
        if (s.companion != null && b == s.companion[1] && a <= s.companion[0] && a >= s.companion[0] - s.companion[2] - 1) return true;
        return false;
    }

    private static boolean free(Map<Long, Cell> m, int a, int b, int y) {
        Cell c = m.get(pack(a, b, y));
        return c == null || c.role == Role.AIR;
    }

    private static BlockState bed(DyeColor colour, Direction facing, BedPart part) {
        Block b = switch (colour) {
            case RED -> Blocks.RED_BED;
            case BLUE -> Blocks.BLUE_BED;
            default -> Blocks.WHITE_BED;
        };
        return b.defaultBlockState().setValue(BedBlock.FACING, facing).setValue(BedBlock.PART, part);
    }

    private static void door(Map<Long, Cell> m, int a, int b, int y, Direction facing) {
        BlockState d = Blocks.SPRUCE_DOOR.defaultBlockState().setValue(DoorBlock.FACING, facing).setValue(DoorBlock.HINGE, DoorHingeSide.LEFT);
        put(m, a, b, y, d.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER), Role.FITTING);
        put(m, a, b, y + 1, d.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), Role.FITTING);
    }

    private static void cabin(ShipClass c, Spec s, Plan p, Map<Long, Cell> m) {
        int y = s.main + 1;
        int h = hw(s, 3, y) - 1;
        // The door in the bulkhead at the break of the quarterdeck, and a window either side of it.
        door(m, s.qdEnd, 0, y, Direction.EAST);
        if (s.qdFloor - s.main >= 3) {
            for (int b : new int[]{ -2, 2 }) {
                if (m.get(pack(s.qdEnd, b, y + 1)) instanceof Cell w && w.role == Role.HULL && Math.abs(b) < hw(s, s.qdEnd, y + 1)) {
                    put(m, s.qdEnd, b, y + 1, Blocks.GLASS_PANE.defaultBlockState(), Role.FITTING);
                }
            }
        }
        // Stern windows across the transom.
        for (int yy = y; yy < s.qdFloor; yy++) {
            int th = hw(s, 0, yy);
            for (int b = -th + 1; b <= th - 1; b++) {
                if (m.get(pack(0, b, yy)) instanceof Cell w && w.role == Role.HULL) put(m, 0, b, yy, Blocks.GLASS_PANE.defaultBlockState(), Role.FITTING);
            }
        }
        // His bed to port, aft; his chart table and desk to starboard with a candle; his chest; books; a carpet; a lamp.
        put(m, 1, -h, y, bed(DyeColor.RED, Direction.WEST, BedPart.HEAD), Role.FITTING);
        put(m, 2, -h, y, bed(DyeColor.RED, Direction.WEST, BedPart.FOOT), Role.FITTING);
        put(m, 1, h, y, Blocks.CARTOGRAPHY_TABLE.defaultBlockState(), Role.FITTING);
        put(m, 2, h, y, Blocks.SPRUCE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.TOP), Role.FITTING);
        put(m, 2, h, y + 1, Blocks.CANDLE.defaultBlockState().setValue(BlockStateProperties.CANDLES, 2), Role.FITTING);
        put(m, 2, h - 1, y, Blocks.SPRUCE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.NORTH), Role.FITTING);
        int ca = Math.min(s.qdEnd - 2, 6);
        put(m, ca, -h, y, Blocks.CHEST.defaultBlockState().setValue(net.minecraft.world.level.block.ChestBlock.FACING, Direction.SOUTH), Role.HOLD);
        p.captainsChest = new int[]{ ca, -h, y };
        if (s.qdFloor - s.main >= 3) {
            put(m, ca, h, y, Blocks.BOOKSHELF.defaultBlockState(), Role.FITTING);
            put(m, ca, h, y + 1, Blocks.BOOKSHELF.defaultBlockState(), Role.FITTING);
        } else {
            put(m, ca, h, y, Blocks.BOOKSHELF.defaultBlockState(), Role.FITTING);
        }
        for (int a = 3; a < s.qdEnd; a++) {
            for (int b = -1; b <= 1; b++) if (free(m, a, b, y) && !(isMast(s, a) && b == 0)) put(m, a, b, y, Blocks.RED_CARPET.defaultBlockState(), Role.FITTING);
        }
        put(m, 2, 0, s.qdFloor - 1, lantern(true), Role.FITTING);
        p.stands.put("cabin", new int[]{ s.qdEnd - 1, 0, y });
    }

    // ================================================================== the rigging and the canvas

    private static void rope(Plan p, long at, float a0, float y0, float b0, float a1, float y1, float b1, boolean ratlines) {
        p.ropes.computeIfAbsent(at, k -> new ArrayList<>()).add(new Rope(a0, y0, b0, a1, y1, b1, ratlines));
    }

    private static void rig(Spec s, Plan p) {
        for (int i = 0; i < s.masts.length; i++) {
            Mast mast = s.masts[i];
            long at = pack(mast.a, 0, mast.top);
            float mx = mast.a + 0.5F, mz = 0.5F;
            // Shrouds from the lower masthead to the chains at her sides, with their ratlines, and a backstay each side.
            float ht = mast.lowerTop + 0.6F;
            for (int side : new int[]{ -1, 1 }) {
                for (int da = -1; da <= 1; da++) {
                    int a = mast.a + da;
                    int t = topY(s, a);
                    float cb = mz + side * (hw(s, a, t) + 0.55F);
                    rope(p, at, mx, ht, mz + side * 0.3F, a + 0.5F, t + 1.6F, cb, da < 1);
                }
                int ba = Math.max(0, mast.a - 4);
                int bt = topY(s, ba);
                rope(p, at, mx, mast.top - 0.4F, mz + side * 0.15F, ba + 0.5F, bt + 1.6F, mz + side * (hw(s, ba, bt) + 0.55F), false);
                if (mast.platform) {
                    for (int da = -1; da <= 1; da += 2) {
                        rope(p, at, mx, mast.top - 0.6F, mz + side * 0.15F, mx + da * 0.9F, mast.lowerTop + 1.0F, mz + side * 1.4F, false);
                    }
                }
            }
            // Lifts to each yardarm.
            for (int y = 0; y < mast.yardY.length; y++) {
                float yy = mast.yardY[y] + 0.7F, end = mast.yardHalf[y] + 0.5F;
                float from = y + 1 < mast.yardY.length ? mast.yardY[y + 1] + 0.3F : mast.top;
                for (int side : new int[]{ -1, 1 }) rope(p, at, mx, from, mz, mx, yy, mz + side * end, false);
            }
            // Stays: forward to the next mast's foot, or the foremost to the bowsprit.
            if (i + 1 < s.masts.length) {
                Mast next = s.masts[i + 1];
                rope(p, at, mx, mast.top - 0.3F, mz, next.a + 0.5F, topY(s, next.a) + 2.2F, mz, false);
                rope(p, at, mx, mast.lowerTop + 0.5F, mz, next.a + 0.5F, topY(s, next.a) + 1.2F, mz, false);
            } else if (s.bowsprit > 0) {
                int tip = s.len - 1 + s.bowsprit;
                float tipY = topY(s, s.len - 1) + (s.bowsprit - 1) / 2 + 0.5F;
                rope(p, at, mx, mast.top - 0.3F, mz, tip + 0.6F, tipY, mz, false);
                rope(p, at, mx, mast.lowerTop + 0.5F, mz, s.len + 1.5F, topY(s, s.len - 1) + 0.7F, mz, false);
            } else {
                rope(p, at, mx, mast.top - 0.3F, mz, s.len - 0.5F, s.main + 1.4F, mz, false);
            }
        }
        if (s.boom != null) {
            Mast aftMost = s.masts[0];
            long at = pack(aftMost.a, 0, aftMost.top);
            // The topping lift to the boom's end, and the mainsheet down to the taffrail.
            rope(p, at, aftMost.a + 0.5F, aftMost.top - 0.5F, 0.5F, s.boom[0] + 0.3F, s.boom[2] + 0.7F, 0.5F, false);
            rope(p, at, s.boom[0] + 0.5F, s.boom[2] + 0.4F, 0.5F, s.boom[0] + 0.5F, topY(s, s.boom[0]) + 1.2F, 0.5F, false);
        }
    }

    private static void sails(Spec s, Plan p) {
        for (Mast mast : s.masts) {
            for (int i = 0; i < mast.yardY.length; i++) {
                if (i == 0 && s.boom != null && mast == s.masts[0] && mast.yardY.length > 1) continue;      // the spanker sets there
                float head = mast.yardY[i] + 0.5F;
                float foot = i == 0 ? Math.max(topY(s, mast.a) + 2.4F, head - 6.5F) : mast.yardY[i - 1] + 0.9F;
                float w0 = mast.yardHalf[i] + 0.4F, w1 = i == 0 ? w0 * 0.92F : mast.yardHalf[i - 1] + 0.4F;
                p.sails.add(new Sail(SailKind.SQUARE, mast.a + 0.5F, head, mast.a + 0.5F, foot, w0, w1));
            }
        }
        if (s.boom != null) {
            Mast aftMost = s.masts[0];
            // Luff on the mast from the boom up to the gaff's jaws; leech from the boom's end up to the gaff's peak.
            float jaws = s.gaffTop - 1.5F;
            p.sails.add(new Sail(SailKind.GAFF, aftMost.a + 0.4F, jaws, s.boom[0] + 0.2F, s.boom[2] + 0.6F, s.gaffTop + 0.5F, s.boom[2] + 0.6F));
        }
        if (s.bowsprit > 0) {
            Mast fore = s.masts[s.masts.length - 1];
            int tip = s.len - 1 + s.bowsprit;
            float tipY = topY(s, s.len - 1) + (s.bowsprit - 1) / 2 + 0.6F;
            float deck = topY(s, s.len - 1) + 1.3F;
            p.sails.add(new Sail(SailKind.JIB, fore.a + 0.5F, fore.lowerTop + (fore.top - fore.lowerTop) * 0.55F, tip + 0.4F, tipY, deck, s.len - 1.5F));
            if (s.bowsprit >= 4) {
                p.sails.add(new Sail(SailKind.JIB, fore.a + 0.5F, fore.lowerTop - 0.5F, s.len + 2.2F, topY(s, s.len - 1) + 1.0F, deck - 0.3F, fore.a + 2.0F));
            }
        }
    }

    // ================================================================== joining up

    private static net.minecraft.world.level.block.state.properties.BooleanProperty side(Direction d) {
        return switch (d) {
            case NORTH -> CrossCollisionBlock.NORTH;
            case SOUTH -> CrossCollisionBlock.SOUTH;
            case EAST -> CrossCollisionBlock.EAST;
            default -> CrossCollisionBlock.WEST;
        };
    }

    /** Fences, panes and the like joined to what stands beside them in her (her own blocks only; the world is not asked). */
    private static void connect(Map<Long, Cell> m) {
        Map<Long, Cell> out = new HashMap<>();
        for (Cell c : m.values()) {
            BlockState st = c.state;
            if (!(st.getBlock() instanceof CrossCollisionBlock)) continue;
            boolean pane = st.getBlock() instanceof net.minecraft.world.level.block.IronBarsBlock;
            for (Direction d : Direction.Plane.HORIZONTAL) {
                Cell n = m.get(pack(c.a + d.getStepX(), c.b + d.getStepZ(), c.y));
                boolean join = false;
                if (n != null && n.role != Role.AIR) {
                    BlockState ns = n.state;
                    Block nb = ns.getBlock();
                    if (pane) join = nb instanceof net.minecraft.world.level.block.IronBarsBlock || ns.isSolidRender(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, net.minecraft.core.BlockPos.ZERO);
                    else join = nb instanceof net.minecraft.world.level.block.FenceBlock && nb == st.getBlock()
                        || nb instanceof net.minecraft.world.level.block.FenceGateBlock
                        || ns.isSolidRender(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, net.minecraft.core.BlockPos.ZERO) && !(nb instanceof net.minecraft.world.level.block.BarrelBlock);
                }
                st = st.setValue(side(d), join);
            }
            out.put(c.key(), new Cell(c.a, c.b, c.y, st, c.role));
        }
        m.putAll(out);
        // Stairs shaped to their neighbours as the game would (corners); slabs and the rest are as given.
    }
}
