package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.entity.goal.Blueprints;
import com.jrpetty.mcassistant.entity.goal.BuildGoal;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [integrity] The town's buildings kept true to their drawings.
 *
 * <p>Once a day each building is looked over against its drawing ({@link #diff}): a block gone (fire, a creeper,
 * a raid, a builder who ran out half way), the wrong thing where a wall or a stair should be (a fence post, a
 * lantern, a block of earth from the ground works), something put in its doorway or across the way in. What is
 * wrong goes on the town's repair list ({@link #enqueue}), and a hand of the town works the list, the worst
 * building first, a few blocks a visit, out of the stores and in the building's own look (what the rest of its
 * walls, roof and floor are made of): what comes out goes back into the stores. The board and the Buildings page
 * say which buildings "need repair" and which were "repaired" today.
 *
 * <p>The same engine rebuilds a building to a newer drawing or look ([styles]: {@link Reason#RENOVATE}): diff the
 * building against the drawing it should be, enqueue the fixes, and the hands work them as they work repairs.
 */
public final class Restore {

    private Restore() {}

    /** What is wrong with one cell. */
    public enum Kind {
        /** Nothing there (air, grass, water) where the drawing has a block. */
        MISSING,
        /** Something else entirely: a fence where a wall should be, earth where a door should be. */
        WRONG,
        /** The right part in the wrong shape: a full block where a stair or a slab should be. */
        SHAPE,
        /** Something that is no part of the building, in a cell its drawing leaves empty that must be clear (a
         *  doorway, the way in, a stair's headroom) or inside its walls where nothing was ever meant to go. */
        FOREIGN,
        /** [odd492] Sound, but not the building's own: a stand-in laid when the stores were short (OddStones). */
        ODD
    }

    /** One thing to put right: the cell, what the drawing wants there (null: clear it), what is wrong, and what is
     *  there now. */
    public record Fix(BlockPos pos, @Nullable BuildGoal.Placement want, Kind kind, BlockState found) {
        /** How much it matters: a hole in a wall or a blocked door before a stair in the wrong shape. */
        public int weight() {
            return switch (kind) {
                case FOREIGN -> 4;
                case MISSING -> want != null && want.part() == BuildGoal.Part.DOOR ? 5 : 3;
                case WRONG -> 3;
                case SHAPE -> 1;
                case ODD -> 0;
            };
        }
    }

    /** Why a building is on the list. */
    public enum Reason { REPAIR, RENOVATE }

    /** A building on the list: its drawing, why, what is to be done, and since when. */
    public static final class Job {
        public final Ledger.Building building;
        public final String design;
        public final Reason reason;
        public final List<Fix> fixes;
        public final long since;
        int done;
        /** [stairs459] The cells of its inside stairs and their landings. */
        final java.util.Set<Long> flight;

        Job(Ledger.Building building, String design, Reason reason, List<Fix> fixes, long since) {
            this.flight = flight(building, design);
            this.building = building;
            this.design = design;
            this.reason = reason;
            this.fixes = new ArrayList<>(fixes);
            this.since = since;
        }

        /** How bad: the sum of what is wrong. */
        public int worth() {
            int n = 0;
            for (Fix f : fixes) n += f.weight();
            // [stairs459] A stair nobody can climb before any wall: everybody upstairs is shut out of their bed by it.
            return n + (noWayUp() ? NO_WAY_UP : 0);
        }

        /** [stairs459] Is something of its inside stairs wrong? */
        public boolean noWayUp() {
            for (Fix f : fixes) if (f.kind() != Kind.ODD && flight.contains(f.pos().asLong())) return true;
            return false;
        }

        /** [odd492] Is anything of it really wrong, and not only a stone that does not match? */
        public boolean needed() {
            for (Fix f : fixes) if (f.kind() != Kind.ODD) return true;
            return false;
        }

        /** Blocks put right so far. */
        public int done() {
            return done;
        }
    }

    private static final int NO_WAY_UP = 1000;

    /**
     * [stairs459] The cells a folk treads on its way up inside a building, by its drawing: every stair with a floor or a roof over it, and the
     * landings beside them. (A block of flats had a half slab laid for the landing of its first flight: the next step was a block and a half up,
     * and its eleven households on the floors above were fetched up to their beds night after night.)
     */
    public static java.util.Set<Long> flight(Ledger.Building b, String design) {
        Map<Long, BuildGoal.Placement> plan = new HashMap<>();
        for (BuildGoal.Placement p : BuildGoal.plan(design, b.anchor(), b.facing(), 13)) if (p.part() == BuildGoal.Part.BLOCK) plan.put(p.pos().asLong(), p);
        java.util.Set<Long> stairs = new java.util.HashSet<>();
        for (BuildGoal.Placement p : plan.values()) {
            if (p.style() != Blueprints.Style.ROOF_STAIR && p.style() != Blueprints.Style.STONE_STAIR || !headroom(plan, p.pos())) continue;
            boolean under = false;
            for (int h = 3; h <= 9 && !under; h++) under = plan.containsKey(p.pos().above(h).asLong());
            // An inside stair goes on up, or comes out on a floor: a cell to tread a block higher beside it, and one no higher than its foot on the other side.
            if (under && (treads(plan, p.pos(), 1) || treads(plan, p.pos(), 0)) && treads(plan, p.pos(), -1)) stairs.add(p.pos().asLong());
        }
        java.util.Set<Long> out = new java.util.HashSet<>(stairs);
        for (long at : stairs) {
            BlockPos s = BlockPos.of(at);
            for (Direction d : Direction.Plane.HORIZONTAL) for (int dy = -1; dy <= 0; dy++) {
                BlockPos n = s.relative(d).above(dy);
                if (plan.containsKey(n.asLong()) && headroom(plan, n)) out.add(n.asLong());
            }
        }
        return out;
    }

    private static boolean headroom(Map<Long, BuildGoal.Placement> plan, BlockPos p) {
        return !plan.containsKey(p.above().asLong()) && !plan.containsKey(p.above(2).asLong());
    }

    private static boolean treads(Map<Long, BuildGoal.Placement> plan, BlockPos p, int dy) {
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockPos n = p.relative(d).above(dy);
            if (plan.containsKey(n.asLong()) && headroom(plan, n)) return true;
        }
        return false;
    }

    // ------------------------------------------------------------------ the diff

    /** What is wrong with a building of the register against the drawing it stands to now (TownBlocks.designOf). */
    public static List<Fix> diff(Level level, UUID village, Ledger.Building b) {
        return diff(level, b, TownBlocks.designOf(village, b));
    }

    /**
     * What is wrong with a building against a drawing (its own, or a newer one for a renovation): every cell of the
     * drawing that does not hold what it wants, and every doorway, way in and stair with something in it that is
     * no part of the building. Cells not loaded are passed over.
     */
    public static List<Fix> diff(Level level, Ledger.Building b, String design) {
        List<Fix> out = new ArrayList<>();
        List<BuildGoal.Placement> plan = BuildGoal.plan(design, b.anchor(), b.facing(), 13);
        if (plan.isEmpty()) return out;
        java.util.Set<Long> mine = new java.util.HashSet<>();
        for (BuildGoal.Placement p : plan) if (p.part() != BuildGoal.Part.CLEAR) mine.add(p.pos().asLong());
        java.util.Set<Long> bedHeads = new java.util.HashSet<>();
        for (BuildGoal.Placement p : plan) {
            if (p.part() == BuildGoal.Part.BED) bedHeads.add(p.pos().relative(bedHead(p, b.facing())).asLong());
        }
        for (BuildGoal.Placement p : plan) {
            if (p.part() == BuildGoal.Part.CLEAR || p.part() == BuildGoal.Part.STOREHOUSE) continue;
            BlockPos at = p.pos();
            if (!Arrived.at(level, at)) continue;
            BlockState st = level.getBlockState(at);
            // A bed's head lies in the next cell, which the drawing may have as floor-level air or another part.
            if (bedHeads.contains(at.asLong()) && st.getBlock() instanceof net.minecraft.world.level.block.BedBlock) continue;
            Kind k = judge(st, p);
            if (k != null && !leftAlone(level, at, st)) out.add(new Fix(at.immutable(), p, k, st));
        }
        // The doorways and the ways in, and the stairs' headroom: nothing in them that is not the building's.
        for (BuildGoal.Placement p : plan) {
            if (p.part() == BuildGoal.Part.DOOR) {
                Direction outward = TownBlocks.outOf(p.pos(), b.anchor(), mine);
                if (outward == null) continue;
                for (int k = 1; k <= 2; k++) {
                    BlockPos step = p.pos().relative(outward, k);
                    if (mine.contains(step.asLong())) break;
                    for (BlockPos c : new BlockPos[] { step, step.above() }) foreign(level, c, mine, out);
                }
            } else if (p.part() == BuildGoal.Part.LADDER
                    || (p.part() == BuildGoal.Part.BLOCK && p.style() == Blueprints.Style.STONE_STAIR)) {
                for (int h = 1; h <= 2; h++) foreign(level, p.pos().above(h), mine, out);
            }
        }
        return out;
    }

    /**
     * [styles] What it takes to rebuild a building from one drawing to another in place: every cell of the new drawing
     * that does not hold what it wants (diff), and every cell of the old drawing the new one leaves empty that still
     * holds the old building's block, to come out (FOREIGN, nothing wanted). Enqueue the result with Reason.RENOVATE.
     */
    public static List<Fix> diffRenovation(Level level, Ledger.Building b, String fromDesign, String toDesign) {
        List<Fix> out = diff(level, b, toDesign);
        java.util.Set<Long> keep = new java.util.HashSet<>();
        for (BuildGoal.Placement p : BuildGoal.plan(toDesign, b.anchor(), b.facing(), 13)) keep.add(p.pos().asLong());
        java.util.Set<Long> listed = new java.util.HashSet<>();
        for (Fix f : out) listed.add(f.pos().asLong());
        for (BuildGoal.Placement p : BuildGoal.plan(fromDesign, b.anchor(), b.facing(), 13)) {
            if (p.part() == BuildGoal.Part.CLEAR || keep.contains(p.pos().asLong()) || !Arrived.at(level, p.pos())) continue;
            BlockState st = level.getBlockState(p.pos());
            if (empty(st) || natural(st) || !listed.add(p.pos().asLong())) continue;
            out.add(new Fix(p.pos().immutable(), null, Kind.FOREIGN, st));
        }
        return out;
    }

    private static Direction bedHead(BuildGoal.Placement p, Direction facing) {
        return p.way() == Blueprints.Way.UP ? facing : Blueprints.world(p.way(), facing);
    }

    /** Something no part of the building, in a cell that must be clear. */
    private static void foreign(Level level, BlockPos c, java.util.Set<Long> mine, List<Fix> out) {
        if (mine.contains(c.asLong()) || !Arrived.at(level, c)) return;
        BlockState st = level.getBlockState(c);
        if (clearEnough(st) || natural(st) || leftAlone(level, c, st)) return;   // ground the world made is DoorWays' to cut
        for (Fix f : out) if (f.pos().equals(c)) return;
        out.add(new Fix(c.immutable(), null, Kind.FOREIGN, st));
    }

    /**
     * [mend456] Not a fault, whatever the drawing says: what a player put there, and the town's own boards and counters (the village board stood
     * where a drawing had a course of stone, and would have been taken down for it, and put up again, day after day).
     */
    private static boolean leftAlone(Level level, BlockPos at, BlockState st) {
        if (empty(st)) return false;
        net.minecraft.resources.ResourceLocation name = BuiltInRegistries.BLOCK.getKey(st.getBlock());
        if (name.getNamespace().equals("mc_assistant") && !(st.getBlock() instanceof com.jrpetty.mcassistant.block.StorehouseBlock)
            && !name.getPath().startsWith("thatch")) return true;
        return level instanceof ServerLevel sl && PlayerBlocks.placed(sl, at);
    }

    /** Nothing a folk would walk into: air, light, grass, a flower, a rug, a pressure plate, an open door. */
    static boolean clearEnough(BlockState st) {
        if (st.isAir() || st.is(Blocks.LIGHT)) return true;
        if (st.getBlock() instanceof net.minecraft.world.level.block.CarpetBlock) return true;
        if (st.getBlock() instanceof net.minecraft.world.level.block.PressurePlateBlock) return true;
        if (st.getBlock() instanceof net.minecraft.world.level.block.DoorBlock) return true;
        return st.canBeReplaced() && st.getFluidState().isEmpty();
    }

    /** Ground and growth the world made. */
    static boolean natural(BlockState st) {
        return st.is(BlockTags.DIRT) || st.is(Blocks.GRASS_BLOCK) || st.is(Blocks.DIRT_PATH) || st.is(Blocks.STONE)
            || st.is(BlockTags.SAND) || st.is(Blocks.GRAVEL) || st.is(Blocks.SNOW_BLOCK) || st.is(BlockTags.LEAVES)
            || st.is(Blocks.DEEPSLATE) || st.is(BlockTags.BASE_STONE_OVERWORLD) || st.is(BlockTags.TERRACOTTA)
            || st.is(Blocks.CLAY) || st.is(Blocks.ICE) || st.is(Blocks.PACKED_ICE);
    }

    /** Does what is there serve what the drawing wants: null if it does, else what is wrong. */
    @Nullable
    public static Kind judge(BlockState st, BuildGoal.Placement p) {
        // [biz30] A workstation where a wall's, a floor's or a roof's block goes (a fountain raised round the square's work
        // table): never a building block, however solid, so a fault for the hands to put right (BuildGoal.wrongInCell).
        if (p.part() == BuildGoal.Part.BLOCK && !st.hasBlockEntity() && BuildingAudit.fixture(st)) return Kind.WRONG;
        if (serves(st, p)) return null;
        if (empty(st)) return Kind.MISSING;
        if (earthy(st)) return Kind.WRONG;                                  // earth where a wall, a floor or a footing goes
        if (p.part() == BuildGoal.Part.BLOCK && solidish(st)) return Kind.SHAPE;
        return Kind.WRONG;
    }

    /** An item of earth, sand or gravel (what a builder's load is not to be made of). */
    public static boolean earthyItem(ItemStack s) {
        return s.getItem() instanceof BlockItem bi && earthy(bi.getBlock().defaultBlockState());
    }

    /** Earth, sand and gravel: the ground's, never a wall's or a floor's (a footing laid where the ground stood was
     *  passed over as filled, and the shop stood on a floor of grass). */
    public static boolean earthy(BlockState st) {
        return st.is(BlockTags.DIRT) || st.is(BlockTags.SAND) || st.is(Blocks.GRAVEL) || st.is(Blocks.CLAY)
            || st.is(Blocks.SNOW_BLOCK) || st.is(Blocks.FARMLAND) || st.is(Blocks.DIRT_PATH) || st.is(Blocks.SUSPICIOUS_GRAVEL);
    }

    private static boolean empty(BlockState st) {
        return st.isAir() || st.is(Blocks.LIGHT) || (st.canBeReplaced() && !st.getFluidState().is(FluidTags.LAVA)
            && !(st.getBlock() instanceof net.minecraft.world.level.block.CarpetBlock));
    }

    /** A building block of a sort: a full cube, a stair or a slab. */
    private static boolean solidish(BlockState st) {
        Block b = st.getBlock();
        return b instanceof net.minecraft.world.level.block.StairBlock || b instanceof net.minecraft.world.level.block.SlabBlock
            || (st.isSolid() && !st.hasBlockEntity() && !(b instanceof net.minecraft.world.level.block.FenceBlock)
                && !(b instanceof net.minecraft.world.level.block.WallBlock) && !(b instanceof net.minecraft.world.level.block.DoorBlock)
                && !(b instanceof net.minecraft.world.level.block.TrapDoorBlock) && !(b instanceof net.minecraft.world.level.block.FenceGateBlock));
    }

    private static boolean fullCube(BlockState st) {
        Block b = st.getBlock();
        if (b instanceof net.minecraft.world.level.block.StairBlock || b instanceof net.minecraft.world.level.block.SlabBlock) return false;
        return solidish(st);
    }

    /**
     * Does this block do for this cell of the drawing? Not the exact block (a builder makes a wall of what the town
     * has, and the town refaces it in stone and then brick as it grows), but the right part in the right shape: a
     * stair where a stair goes, a slab where a slab goes, a full block of something built in a wall, a door in the
     * doorway, a bed where the bed goes, and so on.
     */
    public static boolean serves(BlockState st, BuildGoal.Placement p) {
        Block b = st.getBlock();
        if (p.part() == BuildGoal.Part.BLOCK && !st.hasBlockEntity() && BuildingAudit.fixture(st)) return false;   // [biz30] (judge)
        return switch (p.part()) {
            case BLOCK -> switch (p.style()) {
                case ROOF_STAIR, ROOF_STAIR_TOP, STONE_STAIR -> b instanceof net.minecraft.world.level.block.StairBlock;
                case ROOF_SLAB, ROOF_SLAB_TOP, STONE_SLAB -> b instanceof net.minecraft.world.level.block.SlabBlock;
                case PANE, GLASS -> glass(st);
                case HANGING -> b instanceof net.minecraft.world.level.block.LanternBlock;
                case SOIL, GENERIC -> fullCube(st) || earthy(st);
                default -> fullCube(st) && !earthy(st);
            };
            case WINDOW -> glass(st);
            case DOOR -> b instanceof net.minecraft.world.level.block.DoorBlock;
            case FENCE -> b instanceof net.minecraft.world.level.block.FenceBlock || b instanceof net.minecraft.world.level.block.WallBlock
                || b instanceof net.minecraft.world.level.block.IronBarsBlock;
            case GATE -> b instanceof net.minecraft.world.level.block.FenceGateBlock;
            case TORCH -> st.is(Blocks.TORCH) || st.is(Blocks.WALL_TORCH) || b instanceof net.minecraft.world.level.block.LanternBlock
                || st.is(Blocks.SOUL_TORCH) || st.is(Blocks.SOUL_WALL_TORCH);
            case LANTERN -> b instanceof net.minecraft.world.level.block.LanternBlock || st.is(Blocks.TORCH) || st.is(Blocks.WALL_TORCH)
                || st.is(Blocks.GLOWSTONE) || st.is(Blocks.SEA_LANTERN) || st.is(Blocks.SHROOMLIGHT);
            case LADDER -> b instanceof net.minecraft.world.level.block.LadderBlock;
            case BED -> b instanceof net.minecraft.world.level.block.BedBlock;
            case CHEST -> b instanceof net.minecraft.world.level.block.ChestBlock || b instanceof net.minecraft.world.level.block.BarrelBlock;
            case FURNACE -> b instanceof net.minecraft.world.level.block.AbstractFurnaceBlock;
            case CRAFTING_TABLE -> st.is(Blocks.CRAFTING_TABLE) || st.hasBlockEntity() || b instanceof net.minecraft.world.level.block.CraftingTableBlock;
            case OBSIDIAN -> st.is(Blocks.OBSIDIAN) || st.is(Blocks.CRYING_OBSIDIAN);
            case WATER -> st.getFluidState().is(FluidTags.WATER);
            case HAY -> st.is(Blocks.HAY_BLOCK);
            case BARREL -> b instanceof net.minecraft.world.level.block.BarrelBlock
                || b instanceof com.jrpetty.mcassistant.block.ServiceCounterBlock;   // [health] a counter fitted in the cask's place (ServicePoints.fit)
            case FLOWER -> st.is(BlockTags.SMALL_FLOWERS) || st.is(BlockTags.FLOWER_POTS) || st.is(BlockTags.FLOWERS);
            case CARPET -> b instanceof net.minecraft.world.level.block.CarpetBlock
                || com.jrpetty.mcassistant.block.PlaceSettingBlock.laidCloth(st);   // [dining] a table laid on its cloth
            case ANVIL -> b instanceof net.minecraft.world.level.block.AnvilBlock;
            case CAULDRON -> b instanceof net.minecraft.world.level.block.AbstractCauldronBlock;
            case BELL -> b instanceof net.minecraft.world.level.block.BellBlock;
            case BOOKSHELF -> st.is(Blocks.BOOKSHELF) || st.is(Blocks.CHISELED_BOOKSHELF);
            case LECTERN -> b instanceof net.minecraft.world.level.block.LecternBlock;
            case ENCHANTING -> b instanceof net.minecraft.world.level.block.EnchantingTableBlock;
            case BREWING -> b instanceof net.minecraft.world.level.block.BrewingStandBlock;
            case SMOKER -> b instanceof net.minecraft.world.level.block.SmokerBlock;
            case LOOM -> b instanceof net.minecraft.world.level.block.LoomBlock;
            case GRINDSTONE -> b instanceof net.minecraft.world.level.block.GrindstoneBlock;
            case CAMPFIRE -> b instanceof net.minecraft.world.level.block.CampfireBlock;
            case NOTE_BLOCK -> st.is(Blocks.NOTE_BLOCK);
            case STOREHOUSE -> b instanceof com.jrpetty.mcassistant.block.StorehouseBlock;
            case CARTOGRAPHY -> st.is(Blocks.CARTOGRAPHY_TABLE);
            case CLEAR -> true;
        };
    }

    private static boolean glass(BlockState st) {
        Block b = st.getBlock();
        return b instanceof net.minecraft.world.level.block.IronBarsBlock          // panes are iron-bars blocks
            || b instanceof net.minecraft.world.level.block.TransparentBlock || b instanceof net.minecraft.world.level.block.StainedGlassBlock
            || st.is(Blocks.GLASS) || st.is(Blocks.TINTED_GLASS) || st.is(net.minecraft.tags.BlockTags.IMPERMEABLE);
    }

    /** How much of a building is as its drawing has it: the share of its drawing's cells that serve, 0 to 1. */
    public static double fidelity(Level level, UUID village, Ledger.Building b) {
        String design = TownBlocks.designOf(village, b);
        List<BuildGoal.Placement> plan = BuildGoal.plan(design, b.anchor(), b.facing(), 13);
        int n = 0;
        for (BuildGoal.Placement p : plan) if (p.part() != BuildGoal.Part.CLEAR && p.part() != BuildGoal.Part.STOREHOUSE) n++;
        if (n == 0) return 1.0;
        int wrong = 0;
        for (Fix f : diff(level, b, design)) if (f.want() != null) wrong++;
        return Math.max(0.0, (n - wrong) / (double) n);
    }

    // ------------------------------------------------------------------ the list

    /** Each town's list, by the building's anchor. */
    private static final Map<UUID, Map<Long, Job>> QUEUE = new ConcurrentHashMap<>();
    /** When each building was last looked over (by anchor). */
    private static final Map<Long, Long> SURVEYED = new ConcurrentHashMap<>();
    /** The day each building was last put right (by anchor). */
    private static final Map<Long, Long> REPAIRED = new ConcurrentHashMap<>();
    /** What each town's hands have put right in all (blocks), and buildings mended. */
    private static final Map<UUID, int[]> TALLY = new ConcurrentHashMap<>();

    /** Put a building on the list with these fixes (replacing what was there for it). Empty fixes take it off. */
    public static void enqueue(UUID village, Ledger.Building b, String design, List<Fix> fixes, Reason reason, long now) {
        Map<Long, Job> q = QUEUE.computeIfAbsent(village, k -> new ConcurrentHashMap<>());
        if (fixes.isEmpty()) {
            q.remove(b.anchor().asLong());
            return;
        }
        Job was = q.get(b.anchor().asLong());
        // A renovation under way is not put back to a repair by the day's survey.
        if (was != null && was.reason == Reason.RENOVATE && reason == Reason.REPAIR) {
            return;
        }
        q.put(b.anchor().asLong(), new Job(b, design, reason, fixes, was != null ? was.since : now));
    }

    /** The town's list, the worst first. */
    public static List<Job> queue(UUID village) {
        Map<Long, Job> q = QUEUE.get(village);
        if (q == null) return List.of();
        List<Job> out = new ArrayList<>(q.values());
        out.sort(Comparator.comparingInt((Job j) -> j.reason == Reason.RENOVATE ? 1 : 0).thenComparingInt(j -> -j.worth()));
        return out;
    }

    /** The job on the list for the building at this anchor, or null. */
    @Nullable
    public static Job jobFor(UUID village, BlockPos anchor) {
        Map<Long, Job> q = QUEUE.get(village);
        return q == null ? null : q.get(anchor.asLong());
    }

    /** What the board and the Buildings page say of a building: "needs repair", "being renovated", "repaired" (put
     *  right within the last day), or "" (sound). */
    public static String status(UUID village, BlockPos anchor, long day) {
        Job j = jobFor(village, anchor);
        if (j != null && (j.reason == Reason.RENOVATE || j.needed())) return j.reason == Reason.RENOVATE ? "being renovated" : "needs repair";
        Long fixed = REPAIRED.get(anchor.asLong());
        return fixed != null && day - fixed <= 1 ? "repaired" : "";
    }

    /** The board's line: how many buildings need repair, and how many were put right today (null: nothing to say). */
    @Nullable
    public static String boardLine(UUID village, long day) {
        int need = 0, renovating = 0;
        for (Job j : queue(village)) if (j.reason == Reason.RENOVATE) renovating++; else if (j.needed()) need++;
        int mended = 0;
        for (Ledger.Building b : Ledger.buildings(village)) {
            Long fixed = REPAIRED.get(b.anchor().asLong());
            if (fixed != null && fixed == day) mended++;
        }
        if (need == 0 && renovating == 0 && mended == 0) return null;
        StringBuilder sb = new StringBuilder(need > 0 ? "RW|Upkeep: " : "RN|Upkeep: ");
        sb.append(need == 0 ? "every building sound" : need + (need == 1 ? " building needs" : " buildings need") + " repair");
        if (renovating > 0) sb.append("; ").append(renovating).append(" being made over");
        if (mended > 0) sb.append("; ").append(mended).append(" repaired today");
        return sb.append('.').toString();
    }

    /** {blocks put right, buildings mended} by this town's hands. */
    public static int[] tally(UUID village) {
        int[] t = TALLY.get(village);
        return t == null ? new int[2] : t.clone();
    }

    /** [rubble453] Tests: what was given up in this town taken down now, up to so many blocks. */
    public static int clearForTests(ServerLevel level, Villages.Village v, int budget) {
        TerraceRows.leftStanding(level, v);
        return clearScaffolds(level, v, budget);
    }

    public static void resetForTests() {
        IN_A_HOUSE.clear();
        QUEUE.clear();
        SURVEYED.clear();
        RESTING.clear();
        NONE.clear();
        BETWEEN.clear();
        TOLD.clear();
        EMPTY_WINDOWS.clear();
        DARK.clear();
        TORCHLIT.clear();
        REPAIRED.clear();
        TALLY.clear();
        LAST.clear();
        SCAFFOLDS.clear();
    }

    // ------------------------------------------------------------------ what was given up half built

    /** A building given up before it was finished (its lot found wanting, its builder unable to reach it): what was
     *  laid of it, and since when. Its blocks are taken down into the stores, a few a visit, unless the town takes
     *  the same building up again on the same ground (resumed). */
    public record Scaffold(Ledger.Building building, int placed, long since) {}

    private static final Map<UUID, Map<Long, Scaffold>> SCAFFOLDS = new ConcurrentHashMap<>();
    /** The Ledger note the scaffolds are kept under, so a restart does not forget a frame left standing:
     *  "structure,x,y,z,facing,since;..." */
    private static final String SCAFFOLD_NOTE = "integrity/scaffolds";

    /** A building was given up on its ground (Villages.rejectSite): what was laid of it is to come down. */
    public static void abandoned(UUID village, Ledger.Building b, long now) {
        if (of(village).putIfAbsent(b.anchor().asLong(), new Scaffold(b, -1, now)) == null) save(village);
    }

    /** The town has taken a building up again on this ground: it is not scaffolding to clear. */
    public static void resumed(UUID village, BlockPos anchor) {
        if (of(village).remove(anchor.asLong()) != null) save(village);
    }

    /** What is standing given up, half built. */
    public static List<Scaffold> scaffolds(UUID village) {
        return new ArrayList<>(of(village).values());
    }

    /** A town's scaffolds, read back from its Ledger note the first time they are asked for. */
    private static Map<Long, Scaffold> of(UUID village) {
        return SCAFFOLDS.computeIfAbsent(village, k -> {
            Map<Long, Scaffold> m = new ConcurrentHashMap<>();
            String note = Ledger.note(village, SCAFFOLD_NOTE);
            if (note == null || note.isEmpty()) return m;
            for (String one : note.split(";")) {
                String[] f = one.split(",");
                if (f.length != 6) continue;
                try {
                    Direction d = Direction.byName(f[4]);
                    if (d == null) continue;
                    BlockPos a = new BlockPos(Integer.parseInt(f[1]), Integer.parseInt(f[2]), Integer.parseInt(f[3]));
                    m.put(a.asLong(), new Scaffold(new Ledger.Building(f[0], a, d), -1, Long.parseLong(f[5])));
                } catch (NumberFormatException ignored) {
                    // an unreadable entry from an older or damaged save: dropped
                }
            }
            return m;
        });
    }

    private static void save(UUID village) {
        StringBuilder sb = new StringBuilder();
        for (Scaffold s : of(village).values()) {
            BlockPos a = s.building().anchor();
            if (sb.length() > 0) sb.append(';');
            sb.append(s.building().structure()).append(',').append(a.getX()).append(',').append(a.getY()).append(',').append(a.getZ())
                .append(',').append(s.building().facing().getName()).append(',').append(s.since());
        }
        Ledger.note(village, SCAFFOLD_NOTE, sb.toString());
    }

    /** The cells of a given-up building that still hold something it laid (its drawing's cells, not the world's
     *  own ground, nothing of a building of the register standing over the same ground). */
    static List<BlockPos> laid(Level level, Villages.Village v, Ledger.Building b) {
        List<BlockPos> out = new ArrayList<>();
        List<Villages.Village> by = NextTown.by(v, b.anchor());                     // [next467]
        for (BuildGoal.Placement p : BuildGoal.plan(b.structure(), b.anchor(), b.facing(), 13)) {
            if (p.part() == BuildGoal.Part.CLEAR || !Arrived.at(level, p.pos())) continue;
            BlockState st = level.getBlockState(p.pos());
            if (empty(st) || natural(st) || TownBlocks.fitting(st)) continue;
            // [doors474] Somebody's field, and the town's wall, are none of it: ground taken for a building begun before (WorksBegun.wall).
            if (st.is(Blocks.FARMLAND) || st.getBlock() instanceof net.minecraft.world.level.block.CropBlock || CastleWall.onWall(v.id(), v.centre(), p.pos())) continue;
            // The roof it stood on is the neighbours'. (A bed made up where their drawing has a roof tile is not.)
            if (!by.isEmpty() && p.part() != BuildGoal.Part.BED && NextTown.holds(level, by, p.pos())) continue;
            Ledger.Building over = TownBlocks.buildingAt(level, v, p.pos());
            if (over != null && (!over.anchor().equals(b.anchor()) || stands(v.id(), over)) && !inTheWay(level, v, over, p, st)) continue;
            if (over == null && holdsUp(level, v, b, p.pos())) continue;
            out.add(p.pos());
        }
        return out;
    }

    /** [rubble453] Is this part of the footing under a building that stands (its made ground down the side of a hill)? Never taken from under it. */
    private static boolean holdsUp(Level level, Villages.Village v, Ledger.Building b, BlockPos at) {
        BlockPos.MutableBlockPos up = at.mutable();
        for (int i = 0; i < 12; i++) {
            up.move(Direction.UP);
            if (level.getBlockState(up).isAir()) return false;
            Ledger.Building over = TownBlocks.buildingAt(level, v, up);
            if (over != null && !over.anchor().equals(b.anchor())) return TownBlocks.ofADrawing(level, v, up) && stands(v.id(), over);
        }
        return false;
    }

    private static boolean stands(UUID village, Ledger.Building b) {
        if (Ledger.raising(village, b.anchor())) return false;
        for (Ledger.Building o : Ledger.buildings(village)) if (o.anchor().equals(b.anchor()) && o.structure().equals(b.structure())) return true;
        return false;
    }

    /**
     * [rubble453] A given-up building's wall through the rooms of one that stands. A grand terrace had been begun across a couple's house, and its
     * footings and party walls were left there when it was given up: cobblestone from the front door to the bed, and the two of them
     * walking to another house and back of a night. Only what fills a cell the house's own drawing leaves empty, only plain building
     * blocks, and nothing a player put there.
     */
    private static boolean inTheWay(Level level, Villages.Village v, Ledger.Building over, BuildGoal.Placement p, BlockState st) {
        // [through485] Its windows, its doors and its ladders too, and its stairs whatever they were (a chapel's pews across a front room).
        boolean fitted = p.part() == BuildGoal.Part.WINDOW && (st.getBlock() instanceof net.minecraft.world.level.block.IronBarsBlock || st.is(Blocks.GLASS))
            || p.part() == BuildGoal.Part.DOOR && st.is(BlockTags.DOORS) || p.part() == BuildGoal.Part.LADDER && st.is(Blocks.LADDER)
            || p.part() == BuildGoal.Part.BLOCK && (st.is(BlockTags.STAIRS) || st.is(BlockTags.SLABS));
        if (fitted) return stands(v.id(), over) && TownBlocks.leftEmpty(level, v, p.pos()) && !(level instanceof ServerLevel own && PlayerBlocks.placed(own, p.pos()));
        if (p.part() != BuildGoal.Part.BLOCK || !stands(v.id(), over)) return false;
        if (!st.isCollisionShapeFullBlock(level, p.pos()) && !st.is(BlockTags.STAIRS) && !st.is(BlockTags.SLABS)) return false;
        return com.jrpetty.mcassistant.BlockLore.structural(new ItemStack(st.getBlock())) && !(level instanceof ServerLevel here && PlayerBlocks.placed(here, p.pos()))
            && TownBlocks.leftEmpty(level, v, p.pos());
    }

    private static final Map<Long, Boolean> IN_A_HOUSE = new ConcurrentHashMap<>();

    /** Does any of it stand within the walls of a building that is up? (Asked once a run of the server.) */
    private static boolean inAHouse(ServerLevel level, Villages.Village v, Ledger.Building b) {
        Boolean known = IN_A_HOUSE.get(b.anchor().asLong());
        if (known != null) return known;
        if (!Land.areaLoaded(level, b.anchor(), 10)) return false;
        boolean in = false;
        for (BlockPos p : laid(level, v, b)) {
            Ledger.Building over = TownBlocks.buildingAt(level, v, p);
            if (over != null && stands(v.id(), over)) { in = true; break; }
        }
        IN_A_HOUSE.put(b.anchor().asLong(), in);
        return in;
    }

    /**
     * [down468] Taking down what was given up has a hand of its own, and what of it stands in somebody's rooms another, called before the town's
     * small works. (It asked for the menders' hand, behind the menders' own call, every time: in a town with anything to mend it never got one, and
     * an academy given up stood in a row of homes for days, with no way past it to the beds.)
     */
    static final String DOWN = "clearing", DOWN_ROOMS = "clearing/rooms";

    /**
     * [square479] The hands at it, besides the one in folk's rooms: one, two from sixty folk and three from a hundred and twenty. (A city had seven such
     * buildings and one pair of hands for the lot; the shell of a terrace stood on half the next town's square for a week.)
     */
    static int downHands(int heads) {
        return handsForTests > 0 ? handsForTests : heads >= 120 ? 3 : heads >= 60 ? 2 : 1;
    }

    /** Tests: this many hands at it, however small the town; 0 as the town has it. */
    public static volatile int handsForTests;

    private static String downWorks(int hand) {
        return hand == 0 ? DOWN : DOWN + "/" + (hand + 1);
    }

    /** [square479] On a town's square, this one's or another's: what everybody walks past. */
    private static boolean onASquare(Ledger.Building b) {
        for (Villages.Village o : Villages.every()) {
            if (Math.abs(o.centre().getX() - b.anchor().getX()) < com.jrpetty.mcassistant.village.TownPlan.PLAZA + 4 && Math.abs(o.centre().getZ() - b.anchor().getZ()) < com.jrpetty.mcassistant.village.TownPlan.PLAZA + 4) return true;
        }
        return false;
    }

    /** Take down up to so many blocks a hand of what was given up, top first, into the stores. Returns how many. */
    static int clearScaffolds(ServerLevel level, Villages.Village v, int budget) {
        Map<Long, Scaffold> m = of(v.id());
        if (m.isEmpty()) return 0;
        List<Scaffold> rooms = new ArrayList<>(), rest = new ArrayList<>();
        // [rubble453] What stands in somebody's rooms by a hand of its own.
        for (Scaffold s : m.values()) (inAHouse(level, v, s.building()) ? rooms : rest).add(s);
        int done = down(level, v, m, rooms, DOWN_ROOMS, 0, 1, budget);
        if (rest.isEmpty()) return done;
        rest.sort(Comparator.comparingInt((Scaffold s) -> onASquare(s.building()) ? 0 : 1).thenComparingLong(s -> s.since()).thenComparingLong(s -> s.building().anchor().asLong()));
        int hands = downHands(Villages.headcount(v.id())), size = rest.size();
        for (int hand = 0; hand < hands; hand++) {
            // Each its own of them; with fewer of them than hands, two at one, a side of it each.
            List<Scaffold> its = new ArrayList<>();
            for (int i = hand % size; i < size; i += hands) its.add(rest.get(i));
            int sides = size >= hands ? 1 : (hands - hand % size + size - 1) / size;
            done += down(level, v, m, its, downWorks(hand), hand / size, sides, budget);
        }
        return done;
    }

    /** One hand's share of it: these buildings in turn, of each the blocks on its side. */
    private static int down(ServerLevel level, Villages.Village v, Map<Long, Scaffold> m, List<Scaffold> its, String works, int side, int sides, int budget) {
        int done = 0;
        boolean noEarth = false;
        for (Scaffold s : its) {
            if (done >= budget) break;
            Ledger.Building b = s.building();
            if (!Land.areaLoaded(level, b.anchor(), 10)) continue;
            // Built after all (the same building on the same ground, in the register): nothing to clear.
            boolean standing = false;
            for (Ledger.Building o : Ledger.buildings(v.id())) if (o.anchor().equals(b.anchor()) && o.structure().equals(b.structure())) standing = true;
            Villages.Site again = Villages.sitesOf(v.id()).get(b.structure());
            if (standing || (again != null && again.anchor().equals(b.anchor()))) { m.remove(b.anchor().asLong()); save(v.id()); continue; }
            List<BlockPos> left = laid(level, v, b);
            if (s.placed() < 0) m.put(b.anchor().asLong(), new Scaffold(b, left.size(), s.since()));
            // Gone once nothing of it stands above the ground (its footing filled back as the stores' earth allows).
            boolean standsUp = false;
            for (BlockPos p : left) if (p.getY() >= b.anchor().getY()) { standsUp = true; break; }
            if (left.isEmpty() || !standsUp && Market.stock(level, v.id(), it -> it.is(Items.DIRT)) == 0) {
                m.remove(b.anchor().asLong());
                save(v.id());
                continue;
            }
            // [bed455] What stands in somebody's rooms before the rest of it, and the top first.
            java.util.Set<BlockPos> rooms = new java.util.HashSet<>();
            if (inAHouse(level, v, b)) for (BlockPos p : left) {
                Ledger.Building over = p.getY() < b.anchor().getY() ? null : TownBlocks.buildingAt(level, v, p);
                if (over != null && stands(v.id(), over)) rooms.add(p);
            }
            if (sides > 1) left.removeIf(p -> Math.floorMod(Math.floorDiv(p.getX() + p.getZ(), 4), sides) != side);
            left.sort(Comparator.comparingInt((BlockPos p) -> rooms.contains(p) ? 0 : 1).thenComparingInt(p -> -p.getY()));
            for (BlockPos p : left) {
                if (done >= budget) break;
                // The footing, in the ground: earth back in its place out of the stores (grass on top), or the
                // footing left as a pad of stone; never a pit where a house was begun.
                boolean ground = p.getY() < b.anchor().getY();
                if (TownJobs.outOfTheWay(v.id(), works, p, level.getGameTime())) break;              // [0.381.0] nobody gets to it: the next
                // [tick84] No earth to be had: the rest of the footing waits, and is not asked for block by block.
                // [hang427] Nothing under it (the hill cut away from beneath since): down with the rest, no lawn on a slab in the air.
                boolean hangs = ground && Overhangs.nothingUnder(level, p);
                if (hangs) ground = false;
                if (ground && noEarth) continue;
                if (ground && Market.stock(level, v.id(), it -> it.is(Items.DIRT)) == 0) { noEarth = true; continue; }
                if (!TownJobs.atWork(level, v, works, p, "taking down a building given up")) return done;      // (its hand is on the way)
                // [hands468] (Taken once there is a hand to lay it: a block of earth went out of the stores at every look with nobody there yet.)
                if (ground && !Crafts.take(level, v, it -> it.is(Items.DIRT), 1)) { noEarth = true; InputWants.want(v.id(), Items.DIRT, Land.LOAD); continue; }   // [earth477]
                BlockState st = level.getBlockState(p);
                if (level.getBlockEntity(p) instanceof net.minecraft.world.Container c) {
                    for (int i = 0; i < c.getContainerSize(); i++) {
                        ItemStack it = c.removeItemNoUpdate(i);
                        if (!it.isEmpty()) Crafts.store(level, v, it);
                    }
                }
                // [next467] A bed is two blocks, and the drawing has its foot, which drops nothing (the head falls off it, wherever that lands): taken up whole.
                if (st.getBlock() instanceof net.minecraft.world.level.block.BedBlock bed) {
                    BlockPos half = p.relative(net.minecraft.world.level.block.BedBlock.getConnectedDirection(st));
                    if (level.getBlockState(half).is(bed)) level.setBlock(half, Blocks.AIR.defaultBlockState(), 18);
                    Crafts.giveBack(level, v, bed.asItem(), 1);
                } else for (ItemStack drop : Block.getDrops(st, level, p, level.getBlockEntity(p))) Crafts.store(level, v, drop);
                BlockState back = !ground ? Blocks.AIR.defaultBlockState()
                    : level.getBlockState(p.above()).isAir() ? Blocks.GRASS_BLOCK.defaultBlockState() : Blocks.DIRT.defaultBlockState();
                level.setBlock(p, back, 3);
                TownBlocks.traced(v, p, TownBlocks.Why.TIDY);
                done++;
            }
        }
        return done;
    }

    // ------------------------------------------------------------------ the survey and the work

    private static final Map<UUID, Long> LAST = new ConcurrentHashMap<>();
    /** Tests: the survey and the repairs stood down (the other features' tests, whose towns are stamped and taken
     *  apart on purpose); a test of the town's upkeep, or a long growth test, stands them up. */
    private static volatile boolean stoodDown;

    public static void standDownForTests(boolean down) {
        stoodDown = down;
    }
    /** How often a building is looked over. */
    static final long EVERY_BUILDING = 24000L;
    /** Buildings looked over in one visit (the visits are every quarter minute: TownWork). */
    private static final int LOOK = 3;
    /** Blocks put right in one visit. */
    private static final int BUDGET = 12;
    /** Buildings on the list looked at in one visit (the worst first): a long list waiting on the stores is not
     *  walked end to end every quarter minute. */
    private static final int JOBS_A_VISIT = 3;

    /** One visit (TownWork.tick): a few buildings looked over, a few blocks put right. */
    public static void tick(ServerLevel level, Villages.Village v) {
        if (stoodDown) return;
        survey(level, v);
        NextTown.look(level, v);                                          // [next467] nothing of the town's left standing in the next one's
        TerraceRows.leftStanding(level, v);                               // [rubble453]
        int budget = TownJobs.instantNow() ? BUDGET : A_LOOK;
        ZoneChests.keeping(() -> work(level, v, budget));                 // [lag87] one look round the stores for the whole visit
        countWindows(v.id());
        clearScaffolds(level, v, budget);
        told(level, v.id());
    }

    /**
     * [hands468] Between two of the town's rounds, every three seconds as at the streets: wherever a hand stands at its mending, or at what it takes
     * down, the next few blocks. (A dozen blocks in one go every quarter of a minute, and nothing between: a hand stood about, was let go for want of
     * anything to do ten seconds on, and the round came by to nobody. Three hundred folk's town had one block put right in half a day.)
     */
    static void between(ServerLevel level, Villages.Village v) {
        if (stoodDown || TownJobs.instantNow()) return;
        UUID id = v.id();
        long now = level.getGameTime(), was = BETWEEN.getOrDefault(id, -A_WHILE);
        if (now >= was && now - was < A_WHILE) return;
        BETWEEN.put(id, now);
        List<Integer> there = new ArrayList<>();
        int hands = queue(id).isEmpty() ? 0 : menders(Villages.headcount(id), queue(id).size());
        for (int i = 0; i < hands; i++) if (TownJobs.there(level, id, menderWorks(i))) there.add(i);
        if (!there.isEmpty()) ZoneChests.keeping(() -> {
            List<Job> all = queue(id);
            int done = 0;
            for (int i : there) done += mender(level, v, i, hands, all, A_LOOK);
            return done;
        });
        if (of(id).isEmpty()) return;
        boolean any = TownJobs.there(level, id, DOWN_ROOMS);
        for (int i = 0; i < 3 && !any; i++) any = TownJobs.there(level, id, downWorks(i));
        if (any) clearScaffolds(level, v, A_LOOK);
    }

    public static void betweenForTests(ServerLevel level, Villages.Village v) {
        between(level, v);
    }

    /** What a hand puts right at one look, and how long it is between two. */
    private static final int A_LOOK = 3;
    private static final long A_WHILE = 60L;
    private static final Map<UUID, Long> BETWEEN = new ConcurrentHashMap<>();

    private static String menderWorks(int which) {
        return which == 0 ? "repairs" : "repairs/" + (which + 1);
    }

    /** [hands468] For the log, as each day turns: what was put right, and what is left on the list. */
    private static final Map<UUID, long[]> TOLD = new ConcurrentHashMap<>();

    private static void told(ServerLevel level, UUID id) {
        long day = level.getDayTime() / 24000L;
        int[] t = TALLY.getOrDefault(id, new int[2]);
        long[] was = TOLD.get(id);
        if (was != null && was[0] == day) return;
        TOLD.put(id, new long[]{ day, t[0], t[1] });
        if (was == null) return;
        int blocks = 0;
        for (Job j : queue(id)) blocks += j.fixes.size();
        com.mojang.logging.LogUtils.getLogger().info("[MCA-MENDED] {}: on day {} the menders put right {} blocks and finished {} buildings; {} blocks in {} buildings to do, {} given up and still standing",
            Villages.name(id), was[0], t[0] - was[1], t[1] - was[2], blocks, queue(id).size(), of(id).size());
    }

    /** Look over the next few buildings that have not been looked at today, and list what is wrong with them. */
    public static int survey(ServerLevel level, Villages.Village v) {
        long now = level.getGameTime();
        int looked = 0;
        List<Ledger.Building> all = Ledger.buildings(v.id());
        int look = Math.max(LOOK, Math.min(10, all.size() / 20));          // [mend456] a city's two hundred gone round by mid-morning, not by night
        for (Ledger.Building b : all) {
            if (looked >= look) break;
            long key = b.anchor().asLong();
            if (now - SURVEYED.getOrDefault(key, -EVERY_BUILDING - 1) < EVERY_BUILDING && now >= SURVEYED.getOrDefault(key, 0L)) continue;
            if (!Land.areaLoaded(level, b.anchor(), 10)) continue;
            if (skip(v.id(), b)) { SURVEYED.put(key, now); continue; }
            SURVEYED.put(key, now);
            looked++;
            Job j = jobFor(v.id(), b.anchor());
            if (j != null && j.reason == Reason.RENOVATE) continue;
            String design = TownBlocks.designOf(v.id(), b);
            enqueue(v.id(), b, design, toMend(level, v.id(), b, design), Reason.REPAIR, now);
        }
        return looked;
    }

    /**
     * [glass456] What the town's hands are to put right of a building: everything, or, of a house a household had built for itself, only what the
     * builders left out of it (its windows for want of glass, a door, a wall's block): it had paid for a whole house, and nobody ever came back.
     */
    private static List<Fix> toMend(ServerLevel level, UUID id, Ledger.Building b, String design) {
        List<Fix> all = diff(level, b, design);
        // [lamp493] How many of its lamp places do with a torch near them, for the smith (Crafts.lampTurn).
        int does = 0;
        for (Fix f : all) if (lampGone(f) && lit(level, f.pos())) does++;
        Map<Long, Integer> torchlit = TORCHLIT.computeIfAbsent(id, k -> new ConcurrentHashMap<>());
        if (does > 0) torchlit.put(b.anchor().asLong(), does);
        else torchlit.remove(b.anchor().asLong());
        // [lamp481] A lamp place in the light of a torch near it waits till there are lanterns to go round.
        if (all.stream().anyMatch(Restore::lampGone) && Market.stock(level, id, s -> s.is(Items.LANTERN)) <= Crafts.LANTERNS_KEPT) {
            all.removeIf(f -> lampGone(f) && lit(level, f.pos()));
        }
        if (Grow.raisingNow(id, b.anchor())) {
            // [stairs459] Going up a storey: its roof is off on purpose, but what is under the raising is mended as in any other building. (A fourth
            // storey took a week and more, and the folk of the flats below had no front doors, and no landing to their stairs, all that while.)
            int from = Grow.raisedFrom(id, b);
            java.util.Set<Long> same = Grow.sameAfter(id, b, design);
            all.removeIf(f -> f.want() == null || f.pos().getY() >= from || !same.contains(f.pos().asLong())
                || !(f.want().part() == BuildGoal.Part.WINDOW || f.want().part() == BuildGoal.Part.DOOR || f.want().part() == BuildGoal.Part.BLOCK));
        }
        if (HousingMarket.isPrivate(id, b.anchor())) {
            all.removeIf(f -> f.want() == null || f.kind() != Kind.MISSING && !(f.kind() == Kind.SHAPE && fullStyle(f.want().style()))
                || !(f.want().part() == BuildGoal.Part.WINDOW || f.want().part() == BuildGoal.Part.DOOR
                    || f.want().part() == BuildGoal.Part.BLOCK && f.want().style() != Blueprints.Style.SOIL));
        } else if (!Grow.raisingNow(id, b.anchor())) {
            all.addAll(OddStones.in(level, id, b, design));          // [odd492]
        }
        return all;
    }

    private static boolean lampGone(Fix f) {
        return f.want() != null && f.want().part() == BuildGoal.Part.LANTERN && f.kind() == Kind.MISSING;
    }

    /** [lamp481] How far off a lamp's own place the torch that does for it may be (steps along, across and down), and the light it then has there. */
    private static final int TORCH_NEAR = 5, TORCH_LIGHT = 8;

    private static boolean lit(ServerLevel level, BlockPos p) {
        return level.getBrightness(net.minecraft.world.level.LightLayer.BLOCK, p) >= TORCH_LIGHT;
    }

    /**
     * [lamp481] No lantern for a lamp that hangs from the ceiling in the middle of a room, and nothing by it to hold a torch: a torch on the nearest wall
     * of the same room. (Ashacre, with no iron to speak of and twelve hundred torches, had a hundred and twenty such rooms in the dark.)
     */
    private static int torchNear(ServerLevel level, Villages.Village v, Job j, BlockPos at, String works, TownBlocks.Why why) {
        if (lit(level, at)) return 0;
        BlockPos on = null;
        BlockState torch = null;
        int least = Integer.MAX_VALUE;
        for (BlockPos q : BlockPos.betweenClosed(at.offset(-TORCH_NEAR, -3, -TORCH_NEAR), at.offset(TORCH_NEAR, 0, TORCH_NEAR))) {
            int off = q.distManhattan(at);
            if (off > TORCH_NEAR || off >= least || !level.getBlockState(q).isAir() || !level.getBlockState(q.below()).isAir()) continue;
            Ledger.Building in = TownBlocks.buildingAt(level, v, q);
            if (in == null || !in.anchor().equals(j.building.anchor()) || !TownBlocks.leftEmpty(level, v, q) || TownBlocks.atADoor(level, q)) continue;
            BlockState held = null;
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockPos wall = q.relative(d);
                BlockState w = level.getBlockState(wall);
                if (held == null && w.canOcclude() && w.isFaceSturdy(level, wall, d.getOpposite())) {
                    held = Blocks.WALL_TORCH.defaultBlockState().setValue(net.minecraft.world.level.block.WallTorchBlock.FACING, d.getOpposite());
                }
            }
            if (held == null) continue;
            net.minecraft.world.phys.BlockHitResult seen = level.clip(new net.minecraft.world.level.ClipContext(at.getCenter(), q.getCenter(),
                net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, net.minecraft.world.phys.shapes.CollisionContext.empty()));
            if (seen.getType() != net.minecraft.world.phys.HitResult.Type.MISS) continue;          // (the next room's wall)
            on = q.immutable();
            torch = held;
            least = off;
        }
        if (on == null || !TownBlocks.mayBuild(level, v, on, j.building.anchor(), why)) return 0;
        boolean spare = toSpare(level, v, BuildGoal.Part.TORCH);
        if (!(spare ? TownBudget.earning(() -> Crafts.take(level, v, s -> s.is(Items.TORCH), 1)) : Crafts.take(level, v, s -> s.is(Items.TORCH), 1))) return 0;
        if (!TownJobs.atWork(level, v, works, on, "mending " + Villages.spoken(j.building.structure()).replaceFirst("^(the|a) ", "the "))) {
            giveBack(level, v, torch);
            return -1;
        }
        level.setBlock(on, torch, 3);
        TownBlocks.traced(v, on, why);
        return 1;
    }

    /** [glass456] The windows with nothing in them, at the last look over the town's buildings: what the town's glass is made for (Masonry.keep). */
    private static final Map<UUID, Integer> EMPTY_WINDOWS = new ConcurrentHashMap<>();

    /** [swap486] Tests: so many windows standing empty. */
    public static void emptyWindowsForTests(UUID village, int n) { EMPTY_WINDOWS.put(village, n); }

    public static int emptyWindows(UUID village) {
        return EMPTY_WINDOWS.getOrDefault(village, 0);
    }

    private static void countWindows(UUID village) {
        int n = 0, dark = 0;
        Map<Long, Job> q = QUEUE.get(village);
        if (q != null) for (Job j : q.values()) for (Fix f : j.fixes) {
            if (f.want() == null) continue;
            if (f.want().part() == BuildGoal.Part.WINDOW) n++;
            else if (f.want().part() == BuildGoal.Part.LANTERN || f.want().part() == BuildGoal.Part.TORCH) dark++;
        }
        EMPTY_WINDOWS.put(village, n);
        DARK.put(village, dark);
    }

    /**
     * [light473] The lamp places in the town's buildings with no light at them, at the last look over them: what its torches are made for on top of the
     * mines' and the lamp posts' (Masonry.keep, Links.torches) and charcoal burnt for (Fuel). Nobody counted them: a town with seventeen hundred logs
     * and two hundred and thirty dark lamp places kept its torches at the two dozen its miners had left, and made no more.
     */
    private static final Map<UUID, Integer> DARK = new ConcurrentHashMap<>();

    public static int darkPlaces(UUID village) {
        return DARK.getOrDefault(village, 0);
    }

    /**
     * [lamp493] By town and building: the places for a lamp that have none but stand in the light of a torch put up near them till there was one. They
     * were no dark places, so no smith heard of them: Rowanleigh had eighty-five, two hundred bars of iron of an evening and not one lantern in its stores.
     */
    private static final Map<UUID, Map<Long, Integer>> TORCHLIT = new ConcurrentHashMap<>();

    /** Tests: so many of them in the light of a torch. */
    public static void torchlitForTests(UUID village, int n) {
        TORCHLIT.put(village, new ConcurrentHashMap<>(Map.of(0L, n)));
    }

    public static int torchlitPlaces(UUID village) {
        int n = 0;
        for (int k : TORCHLIT.getOrDefault(village, Map.of()).values()) n += k;
        return n;
    }

    /** Tests: so many of them dark. */
    public static void darkForTests(UUID village, int n) { DARK.put(village, n); }

    /** Every building looked over now (the operator's command, the smoke): how many. */
    public static int surveyAll(ServerLevel level, Villages.Village v) {
        int n = 0;
        long now = level.getGameTime();
        for (Ledger.Building b : Ledger.buildings(v.id())) {
            if (!Land.areaLoaded(level, b.anchor(), 10) || skip(v.id(), b)) continue;
            Job j = jobFor(v.id(), b.anchor());
            if (j != null && j.reason == Reason.RENOVATE) continue;
            String design = TownBlocks.designOf(v.id(), b);
            enqueue(v.id(), b, design, toMend(level, v.id(), b, design), Reason.REPAIR, now);
            SURVEYED.put(b.anchor().asLong(), now);
            n++;
        }
        countWindows(v.id());
        return n;
    }

    /** [lamp481] The operator's list of faults: how this building stands with the menders. */
    static String standing(ServerLevel level, UUID village, Ledger.Building b) {
        Job j = jobFor(village, b.anchor());
        if (j != null) return j.reason == Reason.RENOVATE ? "being renovated" : "listed";
        if (!Land.areaLoaded(level, b.anchor(), 10)) return "not loaded";
        if (Renovation.holds(village, b)) return "held for renovation";
        if (skip(village, b)) return "left alone";
        if (Grow.raisingNow(village, b.anchor())) return "being raised";
        return HousingMarket.isPrivate(village, b.anchor()) ? "own" : SURVEYED.containsKey(b.anchor().asLong()) ? "looked over" : "not looked over yet";
    }

    /** Buildings the survey leaves alone: the founders' first house as they left it, a folk's own house, the wall. */
    private static boolean skip(UUID village, Ledger.Building b) {
        if (b.structure().equals("fortify")) return true;
        if (OneWood.playersOwn(village, b.anchor())) return true;      // [glass456] a player's house is the player's to do as they like with
        if (Renovation.holds(village, b)) return true;                 // [styles] being renovated: its furniture moved, not mended round
        return Beliefs.untouchable(village, b);
    }

    /** [mend457] The building each of a city's menders is at ("village/which"), kept to till it is done or waits on the stores. */
    private static final Map<String, Long> MENDING = new ConcurrentHashMap<>();

    /** [mend457] How many a town has at its mending: one, and in a town of eighty and more another for every score of buildings on the list, four at
     *  the most (a city had a hundred and fifty to put right, and one hand for them all). */
    static int menders(int folk, int buildings) {
        return folk < 80 ? 1 : Math.max(1, Math.min(4, 1 + buildings / 20));
    }

    /** Put right up to so many blocks a mender, the worst building first. Returns how many. */
    public static int work(ServerLevel level, Villages.Village v, int budget) {
        return work(level, v, budget, menders(Villages.headcount(v.id()), (int) queue(v.id()).stream().filter(j -> j.reason == Reason.RENOVATE || j.needed()).count()));
    }

    /** The same with this many menders at it (the tests, whose towns are small ones). */
    public static int work(ServerLevel level, Villages.Village v, int budget, int hands) {
        List<Job> all = queue(v.id());
        int done = 0;
        for (int which = 0; which < hands; which++) done += mender(level, v, which, hands, all, budget);
        return done;
    }

    private static int mender(ServerLevel level, Villages.Village v, int which, int hands, List<Job> all, int budget) {
        int done = 0;
        String mine = v.id() + "/" + which, works = menderWorks(which);
        java.util.Set<Long> others = new java.util.HashSet<>();
        for (int o = 0; o < hands; o++) if (o != which) others.add(MENDING.getOrDefault(v.id() + "/" + o, Long.MIN_VALUE));
        long at = MENDING.getOrDefault(mine, Long.MIN_VALUE);
        List<Job> mend = new ArrayList<>(all.size());
        for (Job j : all) {
            long key = j.building.anchor().asLong();
            if (key == at) mend.add(0, j);
            else if (!others.contains(key)) mend.add(j);
        }
        // [hands468] When that one is done, the nearest to where the hand stands, not the worst of the town's whatever way off it is: two thirds
        // of the menders' day went on walking from one end of the town to the other for a pane of glass at each.
        VillageFolkEntity hand = TownJobs.handAt(level, v.id(), works);
        if (hand != null && mend.size() > 1) {
            BlockPos by = hand.blockPosition();
            mend.sort(Comparator.comparingInt((Job j) -> j.building.anchor().asLong() == at ? 0 : j.reason == Reason.RENOVATE ? 2 : 1)
                .thenComparingInt(j -> (int) (Math.sqrt(j.building.anchor().distSqr(by)) / 24.0)));
        }
        mend.sort(Comparator.comparingInt(j -> j.building.anchor().asLong() == at || j.reason == Reason.RENOVATE || j.needed() ? 0 : 1));   // [odd492] the look of a thing last
        long day = level.getDayTime() / 24000L;
        int jobs = 0;
        long gt = level.getGameTime();
        for (Job j : mend) {
            if (done >= budget || jobs >= JOBS_A_VISIT) break;
            long rest = RESTING.getOrDefault(j.building.anchor().asLong(), 0L);
            if (rest > gt && rest - gt <= REST) continue;                  // [mend456]
            if (!Land.areaLoaded(level, j.building.anchor(), 10)) continue;
            jobs++;
            MENDING.put(mine, j.building.anchor().asLong());
            int before = done;
            if (j.reason == Reason.REPAIR && skip(v.id(), j.building)) {
                enqueue(v.id(), j.building, j.design, List.of(), j.reason, 0);
                continue;
            }
            j.fixes.sort(Comparator.comparingInt((Fix f) -> f.kind() == Kind.ODD ? 3 : j.flight.contains(f.pos().asLong()) ? -1 : f.want() == null ? 0 : finishing(f.want()) ? 2 : 1)
                .thenComparingInt(f -> f.pos().getY()));
            // [stairs459] A storey begun on it since the survey: what is under it only.
            int from = Grow.raisingNow(v.id(), j.building.anchor()) ? Grow.raisedFrom(v.id(), j.building) : Integer.MAX_VALUE;
            if (from != Integer.MAX_VALUE) j.fixes.removeIf(f -> f.pos().getY() >= from);
            List<Fix> left = new ArrayList<>();
            boolean waited = false;
            Map<String, Block> look = new HashMap<>();        // the building's own look, worked out when first wanted
            for (Fix f : j.fixes) {
                if (done >= budget || waited) { left.add(f); continue; }
                // Still wrong? (Something else may have put it right, or a hand mended it meanwhile.)
                BlockState now = level.getBlockState(f.pos());
                if (f.kind() == Kind.ODD ? !now.is(f.found().getBlock()) : f.want() != null ? serves(now, f.want()) : clearEnough(now) || natural(now)) continue;
                int r = mend(level, v, j, f, now, look, works);
                if (r < 0) { waited = true; left.add(f); continue; }
                if (r == 0) { left.add(f); continue; }
                done++;
                j.done++;
                TALLY.computeIfAbsent(v.id(), k -> new int[2])[0]++;
            }
            if (left.isEmpty()) {
                QUEUE.getOrDefault(v.id(), Map.of()).remove(j.building.anchor().asLong());
                REPAIRED.put(j.building.anchor().asLong(), day);
                TALLY.computeIfAbsent(v.id(), k -> new int[2])[1]++;
                if (j.done > 0) Villages.tell(v.id(), day, (j.reason == Reason.RENOVATE ? "the builders made over " : "the builders mended ")
                    + Villages.spoken(j.building.structure()) + " at " + j.building.anchor().getX() + ", " + j.building.anchor().getZ());
            } else {
                j.fixes.clear();
                j.fixes.addAll(left);
            }
            if (waited) break;
            if (done == before && !left.isEmpty()) RESTING.put(j.building.anchor().asLong(), gt + REST);
        }
        return done;
    }

    /**
     * [mend456] The buildings whose mending waits on something the stores have not got, by anchor, and until when they are passed over. The
     * three worst on a city's list all waited on glass: nobody ever got to the thirty-five after them, whose blocks were lying in the stores.
     */
    private static final Map<Long, Long> RESTING = new ConcurrentHashMap<>();
    private static final long REST = 2400L;

    /**
     * [glaze458] Is this mended whatever the town owes: a window or a door anywhere, and anything missing of a home? Its tenants pay rent for a
     * whole house, and the glass is the town's own sand, fired for nothing else. (A city in debt had its smelters at glass all day for eighteen
     * hundred empty windows, and its menders were not allowed a pane of it.)
     */
    private static boolean owed(Job j, BuildGoal.Placement want) {
        return j.reason == Reason.REPAIR && (want.part() == BuildGoal.Part.WINDOW || want.part() == BuildGoal.Part.DOOR
            || want.part() == BuildGoal.Part.BLOCK && (Homes.isHome(j.building.structure()) || Villages.isHome(j.building.structure())));
    }

    /** [furnish480] Torches the stores keep for the miners and the streets, and wool for what is not a bed, before any goes into a building's mending. */
    static final int TORCHES_KEPT = 64, WOOL_KEPT = 48;

    /**
     * [furnish480] Is this piece of a building's furniture lying in the stores, or the makings of it, wanted by nobody: it goes in whatever the town owes,
     * and is owed for like the rest. (Ashacre had six hundred torches, three hundred wool and five thousand timber in its storehouse, and two hundred
     * lamps, a hundred rugs and thirty barrels wanting in its houses; its menders, held to the day's money, put five blocks right in a day.)
     */
    private static boolean toSpare(ServerLevel level, Villages.Village v, BuildGoal.Part part) {
        return switch (part) {
            case LANTERN, TORCH -> Market.stock(level, v.id(), s -> s.is(Items.LANTERN)) > 0 || Market.stock(level, v.id(), s -> s.is(Items.TORCH)) > TORCHES_KEPT;
            case CARPET -> Market.stock(level, v.id(), s -> s.is(net.minecraft.tags.ItemTags.WOOL_CARPETS)) > 0 || woolForRugs(level, v);
            case BARREL, CHEST, CRAFTING_TABLE, LADDER, FENCE, GATE -> Market.stock(level, v.id(), s -> s.is(net.minecraft.tags.ItemTags.LOGS)) >= PLENTY || lyingThere(level, v, part);
            case HAY -> lyingThere(level, v, part) || wheatToBale(level, v);
            // [lying493] A bed, a cauldron, a shelf, an anvil: made already, and for nothing else. (Rowanleigh had five beds and a cauldron in its storehouse
            // for days, sixteen beds wanting in its terraces, and its menders not allowed one of them: it owed for its bread.)
            case BED, CAULDRON, BOOKSHELF, LECTERN, ENCHANTING, BREWING, SMOKER, LOOM, GRINDSTONE, CAMPFIRE, NOTE_BLOCK, CARTOGRAPHY, ANVIL, BELL, FURNACE ->
                lyingThere(level, v, part);
            default -> false;
        };
    }

    /**
     * [lying488] Is the very piece lying there ready made? Swanhurst went over to coin with nothing in its treasury, and the pen stood open along two sides
     * for want of eighteen fences, with ninety-four in the storehouse. (A few kept back of what hands use by the dozen.)
     */
    private static boolean lyingThere(ServerLevel level, Villages.Village v, BuildGoal.Part part) {
        java.util.function.Predicate<ItemStack> piece = BuildGoal.itemForPart(part);
        int kept = switch (part) {
            case FENCE, LADDER -> 8;
            case CHEST -> 2;
            default -> 0;
        };
        return Market.stock(level, v.id(), piece::test) > kept;
    }

    /** [hay488] Wheat over what the ovens want (two a head, and never under two stacks): a granary stood without its hay beside fifteen hundred wheat. */
    private static boolean wheatToBale(ServerLevel level, Villages.Village v) {
        return Market.stock(level, v.id(), s -> s.is(Items.WHEAT)) >= 9 + Math.max(128, 2 * Villages.headcount(v.id()));
    }

    /** [furnish480] Wool over what the beds still to be made up want (three each). */
    private static boolean woolForRugs(ServerLevel level, Villages.Village v) {
        return Market.stock(level, v.id(), s -> s.is(net.minecraft.tags.ItemTags.WOOL)) > WOOL_KEPT + 3 * Market.bedsShort(v.id());
    }

    /** [plenty470] So much timber, or so much rough stone, in the stores is plenty. */
    static final int PLENTY = 512;

    /**
     * [plenty470] A block of a public building's walls or roof, in a town that owes too much to buy any for it today: out of the town's own timber or stone
     * all the same, if the stores are full of it. (Ashacre owed its market twenty thousand, and its meeting hall stood for weeks with no posts
     * and no wall under its windows, across the street from two and a half thousand logs.)
     */
    @Nullable
    private static BlockState outOfPlenty(ServerLevel level, Villages.Village v, BuildGoal.Placement want, Map<String, Block> look, Direction facing, BlockPos at) {
        boolean wood = Market.stock(level, v.id(), s -> s.is(net.minecraft.tags.ItemTags.LOGS)) >= PLENTY;
        boolean stone = Market.stock(level, v.id(), BuildGoal::isRoughStone) >= PLENTY;
        if (!wood && !stone) return null;
        BlockState got = TownBudget.earning(() -> fromStores(level, v, want, look, facing, at));
        if (got == null) return null;
        boolean timber = got.is(net.minecraft.tags.BlockTags.LOGS) || got.is(net.minecraft.tags.BlockTags.PLANKS) || got.is(net.minecraft.tags.BlockTags.WOODEN_STAIRS)
            || got.is(net.minecraft.tags.BlockTags.WOODEN_SLABS) || got.is(net.minecraft.tags.BlockTags.WOODEN_FENCES);
        boolean rock = BuildGoal.isRoughStone(new ItemStack(got.getBlock())) || got.is(net.minecraft.tags.BlockTags.STONE_BRICKS) || got.is(Blocks.COBBLESTONE_SLAB)
            || got.is(Blocks.COBBLESTONE_STAIRS) || got.is(Blocks.STONE_BRICK_SLAB) || got.is(Blocks.STONE_BRICK_STAIRS);
        if (wood && timber || stone && rock) return got;
        giveBack(level, v, got);
        return null;
    }

    private static boolean finishing(BuildGoal.Placement p) {
        return p.part() == BuildGoal.Part.LANTERN || p.part() == BuildGoal.Part.TORCH || p.part() == BuildGoal.Part.FLOWER
            || p.part() == BuildGoal.Part.CARPET || p.part() == BuildGoal.Part.BELL || p.part() == BuildGoal.Part.WATER;
    }

    /** [lag87] By town: the kinds of cell its stores had nothing for (part, style and the building's own block), and until when. */
    private static final Map<UUID, Map<String, Long>> NONE = new java.util.concurrent.ConcurrentHashMap<>();
    private static final long NONE_FOR = 200L;

    /**
     * Put one cell right: 1 done, 0 not now (nothing in the stores to do it with: it waits for them), -1 waiting for
     * a hand to come to it.
     */
    private static int mend(ServerLevel level, Villages.Village v, Job j, Fix f, BlockState now, Map<String, Block> look,
                            String works) {
        BlockPos at = f.pos();
        TownBlocks.Why why = j.reason == Reason.RENOVATE ? TownBlocks.Why.RENOVATE : TownBlocks.Why.REPAIR;
        if (!TownBlocks.mayBuild(level, v, at, j.building.anchor(), why)) return 0;
        BuildGoal.Placement want = f.want();
        // What to put in, before anything comes out: a wall is not opened up for want of the block to close it.
        BlockState put = null;
        if (want != null && look.isEmpty()) look.putAll(lookOf(level, j));
        if (want != null && f.kind() == Kind.ODD) {
            Block own = look.get(want.part() + "/" + want.style());
            put = own == null || now.is(own) ? null : OddStones.take(level, v, own);
            if (put == null) return 0;
        } else if (want != null) {
            // [lag87] What the stores had nothing for is not looked for again for the next cell that wants the same, nor for ten seconds.
            String kind = want.part() + "/" + want.style();
            Block seen = look.get(kind);
            if (seen != null) kind += "/" + BuiltInRegistries.BLOCK.getKey(seen);
            long gt = level.getGameTime();
            Map<String, Long> none = NONE.computeIfAbsent(v.id(), k -> new HashMap<>());
            Long until = none.get(kind);
            if (until != null && gt < until && until - gt <= NONE_FOR) return grownOver(level, v, j, at, now, works, why);
            put = owed(j, want) ? TownBudget.earning(() -> fromStores(level, v, want, look, j.building.facing(), at))
                : fromStores(level, v, want, look, j.building.facing(), at);
            if (put == null && j.reason == Reason.REPAIR && want.part() == BuildGoal.Part.BLOCK && !owed(j, want)) {
                put = outOfPlenty(level, v, want, look, j.building.facing(), at);
            }
            if (put == null && j.reason == Reason.REPAIR && toSpare(level, v, want.part())) {
                put = TownBudget.earning(() -> fromStores(level, v, want, look, j.building.facing(), at));
            }
            // [furnish480] A lamp out in the middle of a room has no wall for a torch: that one waits for a lantern, and the next has its torch all the same.
            if (put == null && want.part() == BuildGoal.Part.LANTERN && Masonry.torchFor(level, at) == null) {
                return j.reason == Reason.REPAIR ? torchNear(level, v, j, at, works, why) : 0;
            }
            if (put == null) {
                none.put(kind, gt + NONE_FOR);
                return grownOver(level, v, j, at, now, works, why);
            }
            none.remove(kind);
        }
        String what = f.kind() == Kind.ODD ? OddStones.doing(put) : want == null ? "clearing the way into " : j.reason == Reason.RENOVATE ? "making over " : "mending ";
        if (!TownJobs.atWork(level, v, works, at, what + Villages.spoken(j.building.structure()).replaceFirst("^(the|a) ", "the "))) {
            if (put != null) giveBack(level, v, put);
            return -1;
        }
        // What is there comes out into the stores (a chest's goods with it).
        if (!empty(now)) {
            if (level.getBlockEntity(at) instanceof net.minecraft.world.Container c) {
                for (int i = 0; i < c.getContainerSize(); i++) {
                    ItemStack s = c.removeItemNoUpdate(i);
                    if (!s.isEmpty()) Crafts.store(level, v, s);
                }
            }
            for (ItemStack drop : Block.getDrops(now, level, at, level.getBlockEntity(at))) Crafts.store(level, v, drop);
            if (now.getBlock() instanceof net.minecraft.world.level.block.DoorBlock || now.getBlock() instanceof net.minecraft.world.level.block.BedBlock) {
                level.destroyBlock(at, false);
            } else {
                level.setBlock(at, Blocks.AIR.defaultBlockState(), 2 | 16);
            }
        }
        if (put == null) {
            TownBlocks.traced(v, at, why);
            return 1;
        }
        boolean ok = lay(level, j, want, put, at);
        if (!ok) {
            giveBack(level, v, put);
            return 0;
        }
        TownBlocks.traced(v, at, why);
        return 1;
    }

    /**
     * [leaf486] A tree grown into it, and nothing in the stores to go in its place today: the leaves out of it all the same. (They hung in a market's
     * stalls and in four windows of a house for as long as the town was short of wool and of glass.)
     */
    private static int grownOver(ServerLevel level, Villages.Village v, Job j, BlockPos at, BlockState now, String works, TownBlocks.Why why) {
        if (!(now.getBlock() instanceof net.minecraft.world.level.block.LeavesBlock) || PlayerBlocks.placed(level, at)) return 0;
        if (!TownJobs.atWork(level, v, works, at, "clearing leaves out of " + Villages.spoken(j.building.structure()).replaceFirst("^(the|a) ", "the "))) return -1;
        for (ItemStack drop : Block.getDrops(now, level, at, null)) Crafts.store(level, v, drop);
        level.setBlock(at, Blocks.AIR.defaultBlockState(), 3);
        TownBlocks.traced(v, at, why);
        return 1;
    }

    private static boolean lay(ServerLevel level, Job j, BuildGoal.Placement want, BlockState put, BlockPos at) {
        Direction facing = j.building.facing();
        if (want.part() == BuildGoal.Part.BED) {
            Direction lie = bedHead(want, facing);
            BlockPos head = at.relative(lie);
            if (!level.getBlockState(head).canBeReplaced()) return false;
            BlockState bed = put.setValue(net.minecraft.world.level.block.BedBlock.FACING, lie);
            level.setBlock(at, bed.setValue(net.minecraft.world.level.block.BedBlock.PART,
                net.minecraft.world.level.block.state.properties.BedPart.FOOT), 2 | 16);
            level.setBlock(head, bed.setValue(net.minecraft.world.level.block.BedBlock.PART,
                net.minecraft.world.level.block.state.properties.BedPart.HEAD), 3);
            return true;
        }
        if (want.part() == BuildGoal.Part.WATER) {
            if (!CityWater.holds(level, at, CityWater.own(j.building, CityWater.waterCells(j.building)))) return false;   // [city9] never water that runs off
            level.setBlockAndUpdate(at, Blocks.WATER.defaultBlockState());
            return true;
        }
        BlockState st = put;
        if (want.part() == BuildGoal.Part.FURNACE || want.part() == BuildGoal.Part.CHEST || want.part() == BuildGoal.Part.LADDER) {
            Direction d = want.way() == Blueprints.Way.UP || want.way() == Blueprints.Way.FRONT
                ? facing.getOpposite() : Blueprints.world(want.way(), facing);
            if (st.hasProperty(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING)) {
                st = st.setValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING, d);
            }
        } else if (want.part() != BuildGoal.Part.LANTERN || !(st.getBlock() instanceof net.minecraft.world.level.block.TorchBlock)) {   // (a torch: turned to its wall already)
            st = BuildGoal.orient(st, want, facing, level, at);
        }
        if (want.part() == BuildGoal.Part.DOOR) return BuildGoal.hangDoor(level, at, st);
        level.setBlock(at, st, 3);
        BlockState joined = Block.updateFromNeighbourShapes(level.getBlockState(at), level, at);
        if (joined != level.getBlockState(at)) level.setBlock(at, joined, 2 | 16);
        return true;
    }

    /** What the rest of the building is made of, part by part and style by style (the most of each), so a mend
     *  matches the wall round it. */
    private static Map<String, Block> lookOf(ServerLevel level, Job j) {
        Map<String, Map<Block, Integer>> seen = new HashMap<>();
        for (BuildGoal.Placement p : BuildGoal.plan(j.design, j.building.anchor(), j.building.facing(), 13)) {
            if (p.part() == BuildGoal.Part.CLEAR || !Arrived.at(level, p.pos())) continue;
            BlockState st = level.getBlockState(p.pos());
            if (!serves(st, p)) continue;
            seen.computeIfAbsent(p.part() + "/" + p.style(), k -> new HashMap<>()).merge(st.getBlock(), 1, Integer::sum);
        }
        Map<String, Block> out = new HashMap<>();
        for (Map.Entry<String, Map<Block, Integer>> e : seen.entrySet()) {
            Block best = null;
            int most = -1;
            for (Map.Entry<Block, Integer> b : e.getValue().entrySet()) if (b.getValue() > most) { most = b.getValue(); best = b.getKey(); }
            if (best != null) out.put(e.getKey(), best);
        }
        return out;
    }

    /** A block for this cell out of the stores: the building's own look for it first, then what the drawing would
     *  have a builder look for, then (a wall's or a floor's block) any building block. Null: the stores have none. */
    @Nullable
    private static BlockState fromStores(ServerLevel level, Villages.Village v, BuildGoal.Placement want, Map<String, Block> look,
                                         Direction facing, BlockPos at) {
        Block seen = look.get(want.part() + "/" + want.style());
        // [styles] Never the earth or the gold an older town patched a wall with: that is no look to match (Materials).
        Block own = seen != null && want.part() == BuildGoal.Part.BLOCK && Materials.unfit(v.id(), want.style(), seen.defaultBlockState()) ? null : seen;
        if (own != null && own.asItem() != Items.AIR) {
            ItemStack one = Crafts.takeOne(level, v, s -> s.is(own.asItem()));
            if (!one.isEmpty()) return own.defaultBlockState();
        }
        if (want.part() == BuildGoal.Part.BLOCK) {
            // [styles] The town's own block, then the theme's stand-ins for its age, as a builder would (Materials).
            BlockState got = Materials.take(level, v, want.style());
            if (got != null) return got;
            ItemStack one = ItemStack.EMPTY;
            // A roof's stair or slab cut there of the stores' planks: six make four stairs, three make six slabs.
            if (one.isEmpty() && (want.style() == Blueprints.Style.ROOF_STAIR || want.style() == Blueprints.Style.ROOF_STAIR_TOP)) {
                return make(level, v, 6, Blocks.OAK_STAIRS, Items.OAK_STAIRS, 3);
            }
            if (one.isEmpty() && (want.style() == Blueprints.Style.ROOF_SLAB || want.style() == Blueprints.Style.ROOF_SLAB_TOP)) {
                return make(level, v, 3, Blocks.OAK_SLAB, Items.OAK_SLAB, 5);
            }
            if (one.isEmpty() || !(one.getItem() instanceof BlockItem bi)) return null;
            return bi.getBlock().defaultBlockState();
        }
        // [glass456] A pane where panes go, cut from the stores' glass if there are none (sixteen of six): a whole block of it did for a pane before.
        if (want.part() == BuildGoal.Part.WINDOW) {
            Block pane = want.style() == Blueprints.Style.GLASS ? Blocks.GLASS : Blocks.GLASS_PANE;
            return Masonry.take(level, v, pane) ? pane.defaultBlockState() : null;
        }
        if (want.part() == BuildGoal.Part.WATER) {
            return Crafts.take(level, v, s -> s.is(Items.WATER_BUCKET), 1) ? giveBucket(level, v) : null;
        }
        java.util.function.Predicate<ItemStack> part = BuildGoal.itemForPart(want.part());
        ItemStack one = Crafts.takeOne(level, v, s -> part.test(s) && s.getItem() instanceof BlockItem);
        if (one.isEmpty() || !(one.getItem() instanceof BlockItem bi)) return made(level, v, want, at);
        return bi.getBlock().defaultBlockState();
    }

    /**
     * A wooden part made there and then of the stores' planks, as a hand would at a bench, when the stores have none
     * made: a door (six planks make three, two go back), a chest, a crafting table, a ladder's rungs, a fence, a gate,
     * a barrel, a roof stair (six planks make four) or a roof slab (three make six); a cauldron of seven iron. A house left with no door for want
     * of a door was a house nobody could get into. Null if the planks are not there either.
     */
    @Nullable
    private static BlockState made(ServerLevel level, Villages.Village v, BuildGoal.Placement want, BlockPos at) {
        return switch (want.part()) {
            case CARPET -> rug(level, v);
            // [glass456] A torch where a lantern goes, as a builder puts one up till there is a lantern to be had: a hundred and fifty homes had none.
            case LANTERN -> {
                BlockState torch = Masonry.torchFor(level, at);
                yield torch != null && Crafts.take(level, v, s -> s.is(Items.TORCH), 1) ? torch : null;
            }
            case DOOR -> make(level, v, 6, Blocks.OAK_DOOR, Items.OAK_DOOR, 2);
            case CHEST -> make(level, v, 8, Blocks.CHEST, Items.CHEST, 0);
            case CRAFTING_TABLE -> make(level, v, 4, Blocks.CRAFTING_TABLE, Items.CRAFTING_TABLE, 0);
            case LADDER -> make(level, v, 4, Blocks.LADDER, Items.LADDER, 2);
            case FENCE -> make(level, v, 4, Blocks.OAK_FENCE, Items.OAK_FENCE, 2);
            case GATE -> make(level, v, 4, Blocks.OAK_FENCE_GATE, Items.OAK_FENCE_GATE, 0);
            case BARREL -> make(level, v, 7, Blocks.BARREL, Items.BARREL, 0);
            case HAY -> wheatToBale(level, v) && Crafts.take(level, v, s -> s.is(Items.WHEAT), 9) ? Blocks.HAY_BLOCK.defaultBlockState() : null;    // [hay488]
            case CAULDRON -> Crafts.ironToSpare(level, v) && Crafts.take(level, v, s -> s.is(Items.IRON_INGOT), 7) ? Blocks.CAULDRON.defaultBlockState() : null;   // [growth22]
            default -> null;
        };
    }

    /** [glass456] A rug of the stores' wool: two of a colour make three, the other two back in. (Fifteen thousand wool lay there, and the floors bare.) */
    @Nullable
    private static BlockState rug(ServerLevel level, Villages.Village v) {
        if (Market.bedsShort(v.id()) > 0 && !woolForRugs(level, v)) return null;             // [furnish480] the beds first
        ItemStack one = Crafts.takeOne(level, v, s -> s.is(net.minecraft.tags.ItemTags.WOOL));
        if (one.isEmpty()) return null;
        net.minecraft.world.item.Item wool = one.getItem();
        if (!Crafts.take(level, v, s -> s.is(wool), 1)) {
            Crafts.store(level, v, one);
            return null;
        }
        net.minecraft.world.item.Item rug = Crafts.byColour(wool, "_carpet", Items.WHITE_CARPET);
        Crafts.store(level, v, Mint.make(Mint.Reason.CRAFT_FROM_INPUTS, new ItemStack(rug, 2)));
        return Block.byItem(rug).defaultBlockState();
    }

    /** Planks made into a thing: so many planks out of the stores, one of it set, the rest of the batch back in. */
    @Nullable
    private static BlockState make(ServerLevel level, Villages.Village v, int planks, Block block, net.minecraft.world.item.Item item, int spare) {
        if (!Crafts.usePlanks(level, v, planks)) return null;
        // [organic3] Of the planks' own wood (a birch town's door a birch door), the rest of the batch likewise.
        BlockState made = TownWood.local(level, v, block.defaultBlockState());
        net.minecraft.world.item.Item madeItem = made.getBlock().asItem() == Items.AIR ? item : made.getBlock().asItem();
        if (spare > 0) Crafts.store(level, v, Mint.make(Mint.Reason.CRAFT_FROM_INPUTS, new ItemStack(madeItem, spare)));
        return made;
    }

    private static BlockState giveBucket(ServerLevel level, Villages.Village v) {
        Crafts.store(level, v, new ItemStack(Items.BUCKET));
        return Blocks.WATER.defaultBlockState();
    }

    /** Styles any full building block will stand in for at a pinch (not a stair, a slab, glass or earth). */
    private static boolean fullStyle(Blueprints.Style s) {
        return switch (s) {
            case GENERIC, FOUNDATION, WALL_LOW, MASONRY, BRICK, FLOOR, WALL, ROOF_BLOCK, POST, BEAM_ACROSS, BEAM_ALONG -> true;
            default -> false;
        };
    }

    private static void giveBack(ServerLevel level, Villages.Village v, BlockState put) {
        if (put.is(Blocks.WATER)) {
            Crafts.take(level, v, s -> s.is(Items.BUCKET), 1);
            Crafts.store(level, v, new ItemStack(Items.WATER_BUCKET));
            return;
        }
        net.minecraft.world.item.Item item = put.getBlock().asItem();
        if (item != Items.AIR) Crafts.store(level, v, new ItemStack(item));
    }
}
