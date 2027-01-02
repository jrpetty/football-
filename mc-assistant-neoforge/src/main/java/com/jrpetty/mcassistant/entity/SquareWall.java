package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.entity.goal.BuildGoal;
import com.jrpetty.mcassistant.village.Ledger;
import com.jrpetty.mcassistant.village.TownPlan;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [seen415] The wall round the square kept to its drawing: low, whole, and of one stone.
 *
 * <p>Looked at for the first time through a player's eyes, a town of seventy-six had a ruin in the middle of it: three courses
 * of wall in bits, some of cobble and some of brick, gaps where the builders had gone round something since taken away, stumps
 * a block high at one corner and five at the next, and behind it every shop on the square out of sight. No part of the town
 * ever looked at it again: every survey of its buildings passes the wall over, and the square's own mend (SquareMend) leaves a
 * town on a levelled plain to the plain. Now the drawing is a low wall between four arches and four corner towers (BuildGoal's
 * "fortify"), and a hand goes round it every little while: what stands over the drawing is taken down course by course into
 * the stores, what is missing is laid out of them, and a wall of two stones is laid in one once there is brick for all of it.
 *
 * <p>Never a player's block, a machine set in the wall (Engineers), the gates the watch hung, or a building on the line.
 */
final class SquareWall {

    private SquareWall() {}

    /** How often the whole ring is looked over (ticks), the most blocks a visit, and how far from the hand. */
    private static final long LOOK = 2400L;
    private static final int VISIT = 16, WITHIN = 6;
    /** How long one spot waits for a hand before the next is tried. */
    private static final long PATIENCE = 1200L;
    /** The stores keep this much brick besides, for the builders. */
    private static final int KEEP = 64;
    /** How far up over the ground an old wall's columns are looked at: they went up on top of each other. */
    private static final int HIGH = 18, HIGHEST = 48;

    /** One cell to put right: taken down if there is something of the wall's there it does not want, then laid if it wants something. */
    private record Fix(BlockPos pos, @Nullable BlockState want, boolean arch) {}

    /** What the wall is to be of this time round. */
    private enum Kind { BRICK, COBBLE, EITHER }

    private static final class Work {
        final List<Fix> left = new ArrayList<>();
        long since;
        int down, laid, passed, unpaid;
        /** What came down off it and went into the stores, still to be drawn on: its own stone is no expense of the town's. */
        final Map<Item, Integer> own = new HashMap<>();
    }

    private static final Map<UUID, Work> WORK = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> NEXT = new ConcurrentHashMap<>();

    static void resetForTests() {
        WORK.clear();
        NEXT.clear();
    }

    /** One visit (TownLook, every quarter of a minute). */
    static void tick(ServerLevel level, Villages.Village v) {
        UUID id = v.id();
        if (!Villages.hasBuilt(id, "fortify") || Villages.headcount(id) < TownJobs.SETTLED) return;
        if (Founding.settling(level, v.centre(), 16)) return;
        long now = level.getGameTime();
        Work w = WORK.get(id);
        if (w == null) {
            long next = NEXT.getOrDefault(id, 0L);
            if (now < next && next - now <= LOOK) return;
            NEXT.put(id, now + LOOK);
            w = survey(level, v);
            if (w == null || w.left.isEmpty()) return;
            w.since = now;
            WORK.put(id, w);
        }
        Fix first = w.left.get(0);
        if (!TownJobs.atWork(level, v, "squarewall", foot(v, first.pos()), first.want() == null ? "taking down the old wall round the square"
                : "mending the wall round the square")) {
            if (now - w.since < PATIENCE) return;
            w.since = now;                                                       // nobody gets there: the rest first, and this last
            List<Fix> later = near(w, first.pos());
            w.left.removeAll(later);
            w.left.addAll(later);
            if (++w.passed > 8) WORK.remove(id);
            return;
        }
        w.since = now;
        w.passed = 0;
        List<Fix> here = near(w, first.pos());
        for (Fix f : here) put(level, v, w, f);
        w.left.removeAll(here);
        if (!w.left.isEmpty()) return;
        WORK.remove(id);
        Watch.keep(level, v, false);                                             // its posts and gates where they are now
        if (w.down > 60) Villages.tell(id, level.getDayTime() / 24000L, "the high wall round the square was taken down to a low one, and you can see the shops from the well");
        com.mojang.logging.LogUtils.getLogger().info("[MCA-SQUARE] {}: its wall put right: {} blocks down, {} laid, {} the stores could not give", Villages.name(id), w.down, w.laid, w.unpaid);
    }

    /** Where a hand stands to work on this cell: the ground on the square's side of it. */
    private static BlockPos foot(Villages.Village v, BlockPos p) {
        int dx = p.getX() - v.centre().getX(), dz = p.getZ() - v.centre().getZ();
        int in = TownPlan.PLAZA - 1;
        return new BlockPos(v.centre().getX() + Math.max(-in, Math.min(in, dx)), v.centre().getY(), v.centre().getZ() + Math.max(-in, Math.min(in, dz)));
    }

    /** The next of the work within reach of here, a visit's worth. */
    private static List<Fix> near(Work w, BlockPos at) {
        List<Fix> out = new ArrayList<>();
        for (Fix f : w.left) {
            if (out.size() >= VISIT || Math.abs(f.pos().getX() - at.getX()) > WITHIN || Math.abs(f.pos().getZ() - at.getZ()) > WITHIN) break;
            out.add(f);
        }
        return out;
    }

    private static void put(ServerLevel level, Villages.Village v, Work w, Fix f) {
        if (!Arrived.at(level, f.pos()) || PlayerBlocks.placed(level, f.pos())) return;
        BlockState s = level.getBlockState(f.pos());
        boolean there = !s.isAir() && !s.canBeReplaced();
        if (there && (!course(s) || f.want() != null && fits(s, f.want(), false))) return;
        if (f.want() == null) {
            if (there) down(level, v, w, f.pos(), s);
            return;
        }
        // Nothing on top of nothing (but an arch, which springs from its pillars); and no course taken out till there is one to go in.
        if (!f.arch() && open(level.getBlockState(f.pos().below()))) { w.unpaid++; return; }
        BlockState lay = pay(level, v, w, f.want());
        if (lay == null) { w.unpaid++; return; }
        if (there) down(level, v, w, f.pos(), s);
        Mint.placed("SquareWall", true);
        level.setBlock(f.pos(), lay, 3);
        w.laid++;
    }

    private static boolean open(BlockState s) {
        return s.isAir() || s.canBeReplaced();
    }

    /** [organic] A stone of it taken down, into the stores: never thrown away, never made. */
    private static void down(ServerLevel level, Villages.Village v, Work w, BlockPos p, BlockState s) {
        Item it = s.getBlock().asItem();
        level.setBlock(p, Blocks.AIR.defaultBlockState(), 3);
        w.down++;
        if (it == Items.AIR) return;
        w.own.merge(it, 1, Integer::sum);
        TownWork.give(level, v, Mint.make(Mint.Reason.HARVEST, new ItemStack(it)));
    }

    /** One block of this out of the stores (the plainer kinds of it if there is none), what came off the wall itself first: what to lay, or null. */
    @Nullable
    private static BlockState pay(ServerLevel level, Villages.Village v, Work w, BlockState want) {
        for (BlockState c : SquareDress.plainer(want)) {
            Item it = c.getBlock().asItem();
            if (take(level, v, w, it)) return c;
            // Two slabs out of a block of its stone, the other into the stores for the next.
            Item whole = it == Items.STONE_BRICK_SLAB ? Items.STONE_BRICKS : it == Items.COBBLESTONE_SLAB ? Items.COBBLESTONE : null;
            if (whole == null || !take(level, v, w, whole)) continue;
            w.own.merge(it, 1, Integer::sum);
            TownWork.give(level, v, Mint.make(Mint.Reason.CRAFT_FROM_INPUTS, new ItemStack(it)));
            return c;
        }
        return null;
    }

    private static boolean take(ServerLevel level, Villages.Village v, Work w, Item it) {
        if (it == Items.AIR) return false;
        java.util.function.Supplier<Boolean> one = () -> TownWork.take(level, v, s -> s.is(it) && s.isComponentsPatchEmpty(), 1);
        if (w.own.getOrDefault(it, 0) <= 0) return one.get();
        if (!TownBudget.earning(one)) return false;
        w.own.merge(it, -1, Integer::sum);
        return true;
    }

    /** What the stores hold of this that the town may use today. */
    private static int spare(ServerLevel level, UUID village, Item it) {
        int n = Market.stock(level, village, s -> s.is(it));
        return n <= 0 ? 0 : Math.min(n, TownBudget.mayTake(level, village, new ItemStack(it), n));
    }

    /** Is what stands here good enough for what the drawing wants there: a light for a light, a slab for a slab, its own stone for a block? */
    private static boolean fits(BlockState s, BlockState want, boolean either) {
        if (either && want.is(Blocks.STONE_BRICKS) && s.is(Blocks.COBBLESTONE)) return true;
        if (either && want.getBlock() instanceof SlabBlock && s.is(Blocks.COBBLESTONE_SLAB)) return true;
        if (want.is(Blocks.LANTERN) || want.is(Blocks.TORCH)) return s.is(Blocks.LANTERN) || s.is(Blocks.TORCH);
        if (want.getBlock() instanceof SlabBlock) return s.getBlock() instanceof SlabBlock && (!want.is(Blocks.STONE_BRICK_SLAB) || !s.is(Blocks.COBBLESTONE_SLAB));
        if (s.getBlock() instanceof SlabBlock || !s.isSolid() || s.is(BlockTags.STAIRS)) return false;
        return want.is(Blocks.STONE_BRICKS) ? s.is(BlockTags.STONE_BRICKS) : s.is(want.getBlock()) || s.is(Blocks.MOSSY_COBBLESTONE);
    }

    /** What the wall may have been laid of, or patched with when there was nothing better in the stores: its stone, rough stone, boards. */
    private static boolean course(BlockState s) {
        return SiteWork.wallStuff(s) || s.is(BlockTags.PLANKS) || s.is(BlockTags.WOODEN_SLABS) || s.is(BlockTags.BASE_STONE_OVERWORLD)
            || s.is(Blocks.GRAVEL) || s.is(Blocks.DIRT);
    }

    /** The drawing on this column's ground, its stones named; empty if it has none there. */
    private static Map<Integer, BlockState> drawn(List<BuildGoal.Placement> column, int up, Kind kind) {
        Map<Integer, BlockState> want = new HashMap<>();
        for (BuildGoal.Placement p : column) {
            BlockState st = SquareDress.paint(p);
            if (kind == Kind.COBBLE) st = st.is(Blocks.STONE_BRICKS) ? Blocks.COBBLESTONE.defaultBlockState()
                : st.is(Blocks.STONE_BRICK_SLAB) ? Blocks.COBBLESTONE_SLAB.withPropertiesOf(st)
                : st.is(Blocks.STONE_BRICK_STAIRS) ? Blocks.COBBLESTONE_STAIRS.withPropertiesOf(st) : st;
            want.put(p.pos().getY() + up, st);
        }
        return want;
    }

    /** Some other building's cell, its eaves over the wall included? */
    private static boolean others(ServerLevel level, Villages.Village v, BlockPos p) {
        Ledger.Building b = TownBlocks.buildingAt(level, v, p);
        return b != null && !b.structure().equals("fortify");
    }

    /** Nothing on this column but the wall itself, what grows and what blows about: no machine, chest, door or post of anybody's. */
    private static boolean clear(ServerLevel level, int x, int z, int g, boolean gateway) {
        for (int y = g; y <= g + 5; y++) {
            BlockPos p = new BlockPos(x, y, z);
            BlockState s = level.getBlockState(p);
            if (s.isAir() || course(s) || SiteWork.litter(s) || s.canBeReplaced() && s.getFluidState().isEmpty()) continue;
            if (gateway && y < g + 4 || s.is(BlockTags.CLIMBABLE)) continue;      // the gate hung in it, a ladder up a pier
            return false;
        }
        return true;
    }

    /** The ring looked over: what is to come down and what is to be laid, in order round it. Null if it is not all in sight. */
    @Nullable
    private static Work survey(ServerLevel level, Villages.Village v) {
        UUID id = v.id();
        BlockPos base = Watch.wall(id);
        if (base == null || !Land.areaLoaded(level, base, TownPlan.PLAZA + 1)) return null;
        List<BuildGoal.Placement> drawing = BuildGoal.plan("fortify", base, Direction.NORTH, TownPlan.PLAZA);
        Map<Long, List<BuildGoal.Placement>> plan = columns(drawing), wet = columns(BuildGoal.onTheGround(level, drawing, base));
        // One stone all round: the masons' brick once there is enough of it for all that is not brick yet, else cobble if there is
        // enough of that, else whichever of the two is in it or to be had.
        int blocks = 0, slabs = 0, bricks = 0, coped = 0, cobbles = 0, rough = 0;
        for (int[] c : ring()) {
            int x = base.getX() + c[0], z = base.getZ() + c[1], g = ground(level, base, c);
            for (Map.Entry<Integer, BlockState> e : drawn(plan.getOrDefault(ChunkPos.asLong(x, z), List.of()), g - base.getY(), Kind.BRICK).entrySet()) {
                BlockState there = level.getBlockState(new BlockPos(x, e.getKey(), z));
                if (e.getValue().is(Blocks.STONE_BRICKS)) { blocks++; if (there.is(BlockTags.STONE_BRICKS)) bricks++; else if (there.is(Blocks.COBBLESTONE)) cobbles++; }
                else if (e.getValue().getBlock() instanceof SlabBlock) { slabs++; if (there.is(Blocks.STONE_BRICK_SLAB)) coped++; else if (there.is(Blocks.COBBLESTONE_SLAB)) rough++; }
            }
        }
        int more = blocks - bricks + (slabs - coped + 1) / 2;
        Kind kind = more <= 8 || spare(level, id, Items.STONE_BRICKS) >= more + KEEP ? Kind.BRICK
            : spare(level, id, Items.COBBLESTONE) >= blocks - cobbles + (slabs - rough + 1) / 2 + KEEP ? Kind.COBBLE : Kind.EITHER;
        if (kind != Kind.BRICK && Villages.ageOf(id).ordinal() >= Villages.Age.IRON.ordinal()) InputWants.want(id, Items.STONE_BRICKS, more);
        it.unimi.dsi.fastutil.longs.LongSet machines = Engineers.columns(level, v);
        Work w = new Work();
        for (int[] c : ring()) {
            int x = base.getX() + c[0], z = base.getZ() + c[1];
            long key = ChunkPos.asLong(x, z);
            if (machines.contains(key)) continue;
            int g = ground(level, base, c);
            int along = Math.abs(c[0]) == TownPlan.PLAZA ? c[1] : c[0];
            boolean gateway = Math.abs(along) <= TownPlan.AVENUE;                 // the watch's gate hangs in it: only the arch over it seen to
            boolean pond = !level.getFluidState(new BlockPos(x, g - 1, z)).isEmpty();
            // [tower470] On the town's notice board there is no wall: what was laid on it comes down. On anything else of somebody's, none of ours to touch.
            BlockState under = level.getBlockState(new BlockPos(x, g - 1, z));
            boolean board = under.getBlock() instanceof com.jrpetty.mcassistant.block.VillageBoardBlock;
            if (!board && others(level, v, new BlockPos(x, g - 1, z))) continue;
            int high = Math.max(HIGH, Math.min(HIGHEST, BuildGoal.groundTop(level, x, z) - g + 1));
            if (!pond && (!clear(level, x, z, g, gateway) || level.getBlockState(new BlockPos(x, g - 1, z)).is(Blocks.FARMLAND))) continue;   // somebody's: the wall goes round it
            if (others(level, v, new BlockPos(x, g, z))) continue;
            boolean theirs = false;
            for (int y = board ? g : g - 1; y <= g + high && !theirs; y++) theirs = PlayerBlocks.placed(level, new BlockPos(x, y, z));
            if (theirs) continue;
            Map<Integer, BlockState> want = board ? Map.of() : pond ? drawn(wet.getOrDefault(key, List.of()), 0, kind)
                : drawn(plan.getOrDefault(key, List.of()), g - base.getY(), kind);
            for (int y = g + high; y >= g; y--) {
                BlockPos p = new BlockPos(x, y, z);
                BlockState s = level.getBlockState(p), wants = want.get(y);
                if (board && !SiteWork.wallStuff(s)) continue;
                if (gateway && wants == null || !course(s) || wants != null && fits(s, wants, kind == Kind.EITHER) || others(level, v, p)) continue;
                w.left.add(new Fix(p, wants, gateway));
            }
            for (int y = pond ? g - 7 : g; y <= g + 8; y++) {                     // (its footing first, where it stands in water)
                BlockState wants = want.get(y);
                BlockPos p = new BlockPos(x, y, z);
                BlockState s = level.getBlockState(p);
                if (wants != null && (s.isAir() || s.canBeReplaced() && (y < g || s.getFluidState().isEmpty())) && !others(level, v, p)) w.left.add(new Fix(p, wants, gateway));
            }
        }
        // Nothing in the stores to lay and nothing to take down: no hand called out to stand and look at it.
        boolean idle = true;
        for (Fix f : w.left) if (f.want() == null) { idle = false; break; }
        if (idle && spare(level, id, Items.STONE_BRICKS) + spare(level, id, Items.COBBLESTONE) < 1) w.left.clear();
        return w;
    }

    /** The ground this column of the ring stands on. A gateway's is its pillars': with a gate hung in it there is a lintel over its
     *  own, and an arch measured from the top of that would go up by an arch each time it was looked at. */
    private static int ground(ServerLevel level, BlockPos base, int[] c) {
        int r = TownPlan.PLAZA, p = TownPlan.AVENUE + 1;
        boolean ew = Math.abs(c[0]) == r;
        if (Math.abs(ew ? c[1] : c[0]) > TownPlan.AVENUE) return SiteWork.wallGround(level, base.getX() + c[0], base.getZ() + c[1]);
        int one = SiteWork.wallGround(level, base.getX() + (ew ? c[0] : -p), base.getZ() + (ew ? -p : c[1]));
        return Math.max(one, SiteWork.wallGround(level, base.getX() + (ew ? c[0] : p), base.getZ() + (ew ? p : c[1])));
    }

    private static Map<Long, List<BuildGoal.Placement>> columns(List<BuildGoal.Placement> plan) {
        Map<Long, List<BuildGoal.Placement>> out = new HashMap<>();
        for (BuildGoal.Placement p : plan) out.computeIfAbsent(ChunkPos.asLong(p.pos().getX(), p.pos().getZ()), k -> new ArrayList<>()).add(p);
        return out;
    }

    private static List<int[]> RING;

    /** The ring's columns (offsets from the heart), one after the next all the way round. */
    private static List<int[]> ring() {
        if (RING != null) return RING;
        List<int[]> out = new ArrayList<>();
        int r = TownPlan.PLAZA;
        for (int k = -r; k < r; k++) out.add(new int[]{ k, -r });
        for (int k = -r; k < r; k++) out.add(new int[]{ r, k });
        for (int k = r; k > -r; k--) out.add(new int[]{ k, r });
        for (int k = r; k > -r; k--) out.add(new int[]{ -r, k });
        return RING = List.copyOf(out);
    }

    /** Tests: the wall seen to now, so many visits; {blocks still to do, taken down, laid} at the end. */
    static int[] nowForTests(ServerLevel level, Villages.Village v, int visits) {
        NEXT.remove(v.id());
        WORK.remove(v.id());
        int down = 0, laid = 0;
        BlockPos at = Watch.wall(v.id());                                        // [ci460] (on a slow machine a test's ground had not all arrived yet)
        int far = TownPlan.PLAZA + 1;
        if (at != null) for (int cx = at.getX() - far >> 4; cx <= at.getX() + far >> 4; cx++) for (int cz = at.getZ() - far >> 4; cz <= at.getZ() + far >> 4; cz++) level.getChunk(cx, cz);
        for (int i = 0; i < visits; i++) {
            tick(level, v);
            Work w = WORK.get(v.id());
            if (w == null) break;
            down = w.down;
            laid = w.laid;
        }
        Work after = survey(level, v);
        if (after != null && !after.left.isEmpty()) com.mojang.logging.LogUtils.getLogger().info("[MCA-SQUARE] tests: still to do {}", after.left);
        return new int[]{ after == null ? -1 : after.left.size(), down, laid };
    }
}
