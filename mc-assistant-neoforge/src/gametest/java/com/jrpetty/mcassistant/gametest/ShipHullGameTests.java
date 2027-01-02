package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.entity.ShipClass;
import com.jrpetty.mcassistant.entity.ShipDesign;
import com.jrpetty.mcassistant.entity.ShipPlace;
import com.jrpetty.mcassistant.item.HarbourItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.BannerBlock;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * [harbour] Her outside is her outside: nothing of her inside (a bed, a chest, a barrel, a carpet, the cabin's furniture, the
 * cargo) shows through her side, her stern, her bow or her bottom, at any heading, set down as blocks or drawn under sail.
 *
 * <ul>
 * <li><b>sh01..sh05</b>: each kind (and the ship from over the sea) set down on the sea at each of the four headings, and the
 *     world read back: every block of her where her plan has it, turned as it should be; the air about her filled in from
 *     outside, and every block that air touches from the side or below (the deck's top and what stands on it open to the sky
 *     by design are not her side) is her planking, her trim, her rails, masts, yards, rigging, colours, windows or lamps on
 *     deck: never a bed, a chest, a barrel, a carpet or the like. Each bed is whole (its head where its foot faces), both its
 *     halves inside her hull, neither in her planking nor open to the sea air.</li>
 * <li><b>sh06</b>: her plan as the client draws her under sail: one thing to a place (no two drawn in the same block, which
 *     flickers), every bed and door whole in her plan, and what is drawn by a block entity's renderer (her beds, her chests)
 *     inside her hull (the renderer draws each in its own place, turned as it stands: ShipRenderer).</li>
 * </ul>
 * Band x 15,760,000 to 15,769,999, z 90,000; a batch each.
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class ShipHullGameTests {

    private static final String EMPTY = "empty";
    private static final int X = 15_760_000;
    private static final int Z = 90000;
    private static final int Y = 63;
    private static final Direction[] BOWS = { Direction.EAST, Direction.SOUTH, Direction.WEST, Direction.NORTH };

    /** The sea: seven deep, its surface's top block at y - 1; clear air above. */
    private static void sea(ServerLevel level, int x0, int x1, int z0, int z1, int y) {
        for (int x = x0; x <= x1; x++) {
            for (int z = z0; z <= z1; z++) {
                for (int dy = -9; dy < 34; dy++) {
                    BlockPos p = new BlockPos(x, y + dy, z);
                    BlockState want = dy < -7 ? Blocks.SAND.defaultBlockState() : dy < 0 ? Blocks.WATER.defaultBlockState() : Blocks.AIR.defaultBlockState();
                    if (!level.getBlockState(p).equals(want)) level.setBlock(p, want, 2 | 16);
                }
            }
        }
    }

    // ------------------------------------------------------------------ what may show on her outside

    /** May this block be seen on her side, stern, bow or bottom? */
    static boolean outsideMaterial(BlockState st, int y, ShipDesign.Plan plan) {
        Block b = st.getBlock();
        if (b == Blocks.DARK_OAK_PLANKS || b == Blocks.SPRUCE_PLANKS || b == Blocks.BIRCH_PLANKS || b == Blocks.OAK_PLANKS
            || b == Blocks.WHITE_TERRACOTTA) return true;                                                     // planking, strakes
        if (b == Blocks.DARK_OAK_LOG || b == Blocks.SPRUCE_LOG || b == Blocks.STRIPPED_SPRUCE_LOG) return true;  // keel, masts, bowsprit
        if (b == Blocks.DARK_OAK_FENCE || b == Blocks.SPRUCE_FENCE || b == Blocks.SPRUCE_SLAB || b == Blocks.SPRUCE_STAIRS
            || b == Blocks.SPRUCE_TRAPDOOR) return true;                                                       // rails, caps, tops, stairs, gratings
        if (b == HarbourItems.FURLED_SAIL.get() || b == HarbourItems.MASTHEAD.get() || b == HarbourItems.SHIP_WHEEL.get()
            || b == HarbourItems.ANCHOR.get() || b instanceof BannerBlock) return true;                         // yards, rigging, colours, fittings
        if (b == Blocks.GLASS_PANE) return true;                                                             // her stern and cabin windows
        if (b == Blocks.LANTERN) return y > plan.mainDeck;                                                   // lamps at her rails, never from below
        return false;
    }

    // ------------------------------------------------------------------ reading her back from the world

    /** What one look at her found. */
    record Look(List<String> offenders, List<String> beds, int misplaced, int exterior) {}

    /**
     * Read her (set down at {@code o} with her bow {@code bow}) back from the world in her frame, fill the air about her from
     * outside her box, and list each block that air touches from the side or below that is not her outside's material.
     */
    static Look look(ServerLevel level, ShipDesign.Plan plan, BlockPos o, Direction bow, String what) {
        int a0 = plan.minA - 2, a1 = plan.maxA + 2, b0 = plan.minB - 2, b1 = plan.maxB + 2, y0 = plan.minY - 2, y1 = plan.maxY + 2;
        Map<Long, BlockState> world = new HashMap<>();
        for (int a = a0; a <= a1; a++) for (int b = b0; b <= b1; b++) for (int y = y0; y <= y1; y++) {
            world.put(ShipDesign.pack(a, b, y), level.getBlockState(ShipPlace.at(o, bow, a, b, y)));
        }
        // Her blocks where her plan has them, turned to her heading.
        int misplaced = 0;
        List<String> bad = new ArrayList<>();
        net.minecraft.world.level.block.Rotation rot = ShipPlace.rotation(bow);
        for (ShipDesign.Cell c : plan.cells) {
            if (c.role() == ShipDesign.Role.AIR) continue;
            BlockState want = c.state().rotate(rot);
            if (want.hasProperty(BlockStateProperties.WATERLOGGED)) want = want.setValue(BlockStateProperties.WATERLOGGED, false);
            if (!want.equals(world.get(c.key()))) {
                misplaced++;
                if (bad.size() < 4) bad.add(c.a() + "," + c.b() + "," + c.y() + " " + want + " but " + world.get(c.key()));
            }
        }
        if (!bad.isEmpty()) Kit.log("sh " + what + " misplaced: " + bad);
        // Her footprint (where her hull is) and the lowest of her hull in each column.
        Map<Long, Integer> hullFrom = new HashMap<>();
        for (ShipDesign.Cell c : plan.cells) {
            if (c.role() == ShipDesign.Role.HULL || c.role() == ShipDesign.Role.DECK) hullFrom.merge(ShipDesign.pack(c.a(), c.b(), 0), c.y(), Math::min);
        }
        // The air about her, filled in from outside her box (water and air; never through a block of hers).
        Set<Long> outside = new HashSet<>();
        ArrayDeque<int[]> todo = new ArrayDeque<>();
        todo.add(new int[]{ a0, b0, y0 });
        outside.add(ShipDesign.pack(a0, b0, y0));
        int[][] six = { { 1, 0, 0 }, { -1, 0, 0 }, { 0, 1, 0 }, { 0, -1, 0 }, { 0, 0, 1 }, { 0, 0, -1 } };
        while (!todo.isEmpty()) {
            int[] p = todo.poll();
            for (int[] d : six) {
                int a = p[0] + d[0], b = p[1] + d[1], y = p[2] + d[2];
                if (a < a0 || a > a1 || b < b0 || b > b1 || y < y0 || y > y1) continue;
                long k = ShipDesign.pack(a, b, y);
                if (outside.contains(k) || !open(world.get(k))) continue;
                outside.add(k);
                todo.add(new int[]{ a, b, y });
            }
        }
        // Her sides, stern, bow and bottom: every block of hers touched (not from above) by outside air that is not over her deck.
        List<String> offenders = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        int exterior = 0;
        for (Map.Entry<Long, BlockState> e : world.entrySet()) {
            if (open(e.getValue())) continue;
            int[] k = ShipDesign.unpack(e.getKey());
            boolean side = false;
            for (int[] d : six) {
                if (d[2] == 1) continue;                                                       // from above: her deck's top
                int a = k[0] + d[0], b = k[1] + d[1], y = k[2] + d[2];
                long n = ShipDesign.pack(a, b, y);
                if (!outside.contains(n)) continue;
                Integer from = hullFrom.get(ShipDesign.pack(a, b, 0));
                boolean overDeck = from != null && y > from;
                if (!overDeck) side = true;
            }
            if (!side) continue;
            seen.add(e.getKey());
            exterior++;
            if (!outsideMaterial(e.getValue(), k[2], plan)) {
                offenders.add(what + " " + k[0] + "," + k[1] + "," + k[2] + "=" + e.getValue().getBlock().getName().getString());
            }
        }
        // Each bed whole, both halves inside her: not in her planking, not touching the sea air from any side.
        List<String> beds = new ArrayList<>();
        Map<Long, ShipDesign.Cell> cells = plan.byKey();
        for (Map.Entry<Long, BlockState> e : world.entrySet()) {
            BlockState st = e.getValue();
            if (!(st.getBlock() instanceof BedBlock)) continue;
            int[] k = ShipDesign.unpack(e.getKey());
            Direction f = st.getValue(BedBlock.FACING);                                         // the world's facing
            BlockPos at = ShipPlace.at(o, bow, k[0], k[1], k[2]);
            BlockPos other = st.getValue(BedBlock.PART) == BedPart.FOOT ? at.relative(f) : at.relative(f.getOpposite());
            BlockState os = level.getBlockState(other);
            if (os.getBlock() != st.getBlock() || os.getValue(BedBlock.PART) == st.getValue(BedBlock.PART) || os.getValue(BedBlock.FACING) != f) {
                beds.add(what + " bed at " + k[0] + "," + k[1] + "," + k[2] + " has no other half (" + os + ")");
            }
            ShipDesign.Cell c = cells.get(e.getKey());
            if (c != null && (c.role() == ShipDesign.Role.HULL || c.role() == ShipDesign.Role.KEEL)) beds.add(what + " bed in her planking at " + k[0] + "," + k[1] + "," + k[2]);
            if (seen.contains(e.getKey())) beds.add(what + " bed on her outside at " + k[0] + "," + k[1] + "," + k[2]);
            for (int[] d : six) {
                int a = k[0] + d[0], b = k[1] + d[1];
                if (d[2] == 0 && !hullFrom.containsKey(ShipDesign.pack(a, b, 0))) {
                    beds.add(what + " bed with a side to the sea at " + k[0] + "," + k[1] + "," + k[2]);
                    break;
                }
            }
        }
        return new Look(offenders, beds, misplaced, exterior);
    }

    private static boolean open(BlockState st) {
        return st == null || st.isAir() || st.is(Blocks.WATER);
    }

    /** Set her down at each heading on the sea, read her back, and fail on anything of her inside showing outside. */
    private static void allHeadings(GameTestHelper helper, int x, ShipDesign.Plan plan, String name) {
        ServerLevel level = helper.getLevel();
        int span = Math.max(plan.maxA - plan.minA, plan.maxB - plan.minB) + 10;
        List<String> offenders = new ArrayList<>(), beds = new ArrayList<>();
        int misplaced = 0, exterior = 0;
        for (int i = 0; i < BOWS.length; i++) {
            Direction bow = BOWS[i];
            int cx = x + i * (2 * span + 8);
            sea(level, cx - span, cx + span, Z - span, Z + span, Y);
            BlockPos o = new BlockPos(cx, Y - 1, Z);
            ShipPlace.place(level, plan, o, bow, null, 0, -1);
            Look l = look(level, plan, o, bow, name + "/" + bow.getName());
            offenders.addAll(l.offenders());
            beds.addAll(l.beds());
            misplaced += l.misplaced();
            exterior += l.exterior();
            ShipPlace.remove(level, plan, o, bow, Y - 1);
        }
        Kit.log("sh " + name + ": " + exterior + " blocks on her outside over four headings; " + offenders.size() + " not her outside's material, "
            + beds.size() + " bed faults, " + misplaced + " misplaced" + (offenders.isEmpty() ? "" : ": " + offenders.subList(0, Math.min(40, offenders.size())))
            + (beds.isEmpty() ? "" : " beds: " + beds));
        helper.assertTrue(misplaced == 0, name + ": every block of her where her plan has it, turned to her heading (" + misplaced + " not)");
        helper.assertTrue(exterior > 0, name + ": her outside read");
        helper.assertTrue(beds.isEmpty(), name + ": every bed whole and inside her: " + beds);
        helper.assertTrue(offenders.isEmpty(), name + ": nothing of her inside on her outside: " + offenders.subList(0, Math.min(12, offenders.size())));
    }

    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "sh01_smack")
    public static void sh01_smack(GameTestHelper helper) {
        Kit.reset(helper.getLevel());
        allHeadings(helper, X, ShipDesign.of(ShipClass.SMACK, DyeColor.CYAN), "smack");
        helper.succeed();
    }

    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "sh02_cutter")
    public static void sh02_cutter(GameTestHelper helper) {
        Kit.reset(helper.getLevel());
        allHeadings(helper, X + 1000, ShipDesign.of(ShipClass.CUTTER, DyeColor.CYAN), "cutter");
        helper.succeed();
    }

    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "sh03_brig")
    public static void sh03_brig(GameTestHelper helper) {
        Kit.reset(helper.getLevel());
        allHeadings(helper, X + 2000, ShipDesign.of(ShipClass.BRIG, DyeColor.CYAN), "brig");
        helper.succeed();
    }

    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "sh04_merchantman")
    public static void sh04_merchantman(GameTestHelper helper) {
        Kit.reset(helper.getLevel());
        allHeadings(helper, X + 3000, ShipDesign.of(ShipClass.MERCHANTMAN, DyeColor.CYAN), "merchantman");
        helper.succeed();
    }

    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "sh05_visitor")
    public static void sh05_visitor(GameTestHelper helper) {
        Kit.reset(helper.getLevel());
        allHeadings(helper, X + 4000, ShipDesign.visitor(DyeColor.RED), "visitor");
        helper.succeed();
    }

    /** Her plan as drawn under sail: one thing to a place, every bed and door whole, what a block entity draws inside her. */
    @GameTest(template = EMPTY, timeoutTicks = 100, batch = "sh06_drawn")
    public static void sh06_drawn(GameTestHelper helper) {
        List<String> faults = new ArrayList<>();
        List<ShipDesign.Plan> plans = new ArrayList<>();
        for (ShipClass k : ShipClass.values()) if (k.built()) plans.add(ShipDesign.of(k, DyeColor.WHITE));
        plans.add(ShipDesign.visitor(DyeColor.BLUE));
        int drawn = 0;
        for (ShipDesign.Plan p : plans) {
            String name = p.kind.name() + (p == plans.get(plans.size() - 1) ? "(visitor)" : "");
            Set<Long> keys = new HashSet<>();
            for (ShipDesign.Cell c : p.cells) if (!keys.add(c.key())) faults.add(name + " two things at " + c.a() + "," + c.b() + "," + c.y());
            Map<Long, ShipDesign.Cell> m = p.byKey();
            for (ShipDesign.Cell c : p.cells) {
                long[] o = ShipDesign.partner(c);
                if (o == null) continue;
                ShipDesign.Cell oc = m.get(o[0]);
                if (oc == null || oc.state().getBlock() != c.state().getBlock() || !java.util.Arrays.equals(ShipDesign.partner(oc), new long[]{ c.key() })) {
                    faults.add(name + " " + c.state().getBlock().getName().getString() + " at " + c.a() + "," + c.b() + "," + c.y() + " without its other half");
                }
            }
            // What the client draws by a block entity's renderer: over her hull, never in her planking.
            Map<Long, Integer> hullFrom = new HashMap<>();
            for (ShipDesign.Cell c : p.cells) {
                if (c.role() == ShipDesign.Role.HULL || c.role() == ShipDesign.Role.DECK) hullFrom.merge(ShipDesign.pack(c.a(), c.b(), 0), c.y(), Math::min);
            }
            for (ShipDesign.Cell c : ShipDesign.drawnByBlockEntity(p)) {
                drawn++;
                if (!hullFrom.containsKey(ShipDesign.pack(c.a(), c.b(), 0))) faults.add(name + " " + c.state().getBlock().getName().getString() + " overboard at " + c.a() + "," + c.b() + "," + c.y());
                if (c.role() == ShipDesign.Role.HULL) faults.add(name + " " + c.state().getBlock().getName().getString() + " in her planking at " + c.a() + "," + c.b() + "," + c.y());
            }
        }
        // A fitted plan (a bed put aboard by her people, at either heading of it) keeps one thing to a place and the bed whole.
        ShipDesign.Plan brig = ShipDesign.of(ShipClass.BRIG, DyeColor.WHITE);
        int[] d = brig.stands.get("deck");
        Map<Long, BlockState> set = new HashMap<>();
        BlockState foot = Blocks.BLUE_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.SOUTH).setValue(BedBlock.PART, BedPart.FOOT);
        set.put(ShipDesign.pack(d[0] + 2, d[1], d[2]), foot);
        set.put(ShipDesign.pack(d[0] + 2, d[1] + 1, d[2]), foot.setValue(BedBlock.PART, BedPart.HEAD));
        ShipDesign.Plan fitted = ShipDesign.fitted(brig, set, Set.of());
        Set<Long> fk = new HashSet<>();
        for (ShipDesign.Cell c : fitted.cells) if (!fk.add(c.key())) faults.add("fitted brig two things at " + c.a() + "," + c.b() + "," + c.y());
        for (ShipDesign.Cell c : fitted.cells) {
            long[] o = ShipDesign.partner(c);
            if (o != null && fitted.byKey().get(o[0]) == null) faults.add("fitted brig half a " + c.state().getBlock().getName().getString());
        }
        Kit.log("sh06 drawn under sail: " + plans.size() + " plans, " + drawn + " blocks drawn by their block entity; " + faults.size() + " faults " + faults);
        helper.assertTrue(drawn > 0, "her beds and chests are drawn by their block entities");
        helper.assertTrue(faults.isEmpty(), "her plan as drawn under sail: " + faults);
        helper.succeed();
    }
}
