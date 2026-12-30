package com.jrpetty.mcassistant.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.CollisionGetter;
import net.minecraft.world.level.PathNavigationRegion;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.PathfindingContext;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;

import javax.annotation.Nullable;

/**
 * The game's walking evaluator, answering exactly as it does, only without reading the same blocks over and over within
 * one search (FolkNavigation).
 *
 * <p>A search asks what kind of ground each place it might step on is, and for every place of open ground over a floor it
 * looks at the twenty-six blocks round it for fire, a berry bush, water and the like ({@code checkNeighbourBlocks}): for
 * each, a word with the level's path-type cache, then the block read again and asked three or four questions of its tags.
 * The places a search weighs share nearly all their neighbours, so each block round a long walk was read and asked a dozen
 * times and more in one search; in a busy town that was a fifth of the server's tick. Here what a block makes of the
 * places beside it is worked out once a search and kept, and what kind of block each is asked of the level's path-type
 * cache once a search. The rest is the game's own steps, in its own order. The world cannot change while a search runs (it is
 * done there and then, on the server thread), and nothing is kept from one search to the next. Outside a search (the
 * game asks its evaluator now and then about a single block) it is the game's own code, as ever.
 */
public class FolkNodeEvaluator extends WalkNodeEvaluator {

    /**
     * What each block is, and what it makes of the places beside it, for the search under way: a table with a place for each of 32768
     * blocks, a block's place picked by where it is, the newest block to come to a place taking it over (a block put out
     * is only looked at again when next asked about). For each place two numbers, side by side: which block, and in which search (a search's
     * own number, so nothing is ever left over from the last search and nothing need be cleared) with the answer ({@link #answer}).
     * One table for each thread.
     */
    private static final class Memo {
        static final int SIZE = 1 << 15, MASK = SIZE - 1;
        final long[] table = new long[SIZE << 1];
        /** [smooth113] The answer for each kind of block in each of its states, once it has been worked out: the game's own blocks, and this
         *  mod's, are the same to walk by wherever they are. */
        final it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap<BlockState> states = new it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap<>();
        int tags;
        /** The same for the floor under each place (getFloorLevel): which place, in which search, how high. */
        final long[] floorKeys = new long[SIZE];
        final int[] floorSearches = new int[SIZE];
        final double[] floors = new double[SIZE];
        int search;
    }

    /** How many times the game's lists of blocks have been read in. */
    private static volatile int tagsRead;

    /** Counts them. */
    @net.neoforged.fml.common.EventBusSubscriber(modid = com.jrpetty.mcassistant.McAssistantMod.MODID)
    static final class Tags {
        private Tags() {}

        @net.neoforged.bus.api.SubscribeEvent
        public static void read(net.neoforged.neoforge.event.TagsUpdatedEvent event) {
            tagsRead++;
        }
    }

    private static final ThreadLocal<Memo> MEMO = ThreadLocal.withInitial(Memo::new);
    private static final PathType[] TYPES = PathType.values();

    /** The table of the search under way, while this evaluator's search is the one under way; null otherwise. */
    @Nullable private Memo memo;
    /** Which search of the table's is this evaluator's. */
    private int search;
    private final BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();

    @Override
    public void prepare(PathNavigationRegion region, Mob mob) {
        super.prepare(region, mob);
        Memo m = MEMO.get();
        if (++m.search == 0) {                         // once in four thousand million searches: start the count again
            java.util.Arrays.fill(m.table, 0L);
            java.util.Arrays.fill(m.floorSearches, 0);
            m.search = 1;
        }
        search = m.search;
        memo = m;
        if (m.tags != tagsRead) {                      // [smooth113] the game's lists of what is a fence, a trapdoor and so on read again: every answer with them
            m.states.clear();
            m.tags = tagsRead;
        }
        gates = FolkWays.opensGates(mob);   // [access-3]
        liftWorld = mob.level().dimension() == net.minecraft.world.level.Level.OVERWORLD;   // [tp48]
    }

    /** [tp48] Is the search in the world the mines' cages are in (MineLift.barred)? */
    private boolean liftWorld;

    /** [access-3] Does the mob this search is for open fence gates (FolkWays)? */
    private boolean gates;

    @Override
    public void done() {
        memo = null;
        super.done();
    }

    @Override
    public PathType getPathType(PathfindingContext context, int x, int y, int z) {
        Memo m = memo;
        // Only the search under way, and only through its own context: anything else is the game's own answer.
        if (m == null || m.search != search || context != this.currentContext) return super.getPathType(context, x, y, z);
        return pathTypeStatic(context, m, x, y, z);
    }

    /**
     * How high the floor is under this place (WalkNodeEvaluator.getFloorLevel: water's surface for a swimmer, else the
     * top of the block below): the same place is weighed from each of its neighbours in turn, and was worked out afresh
     * each time. It asks nothing of the path-type cache, only of the blocks, which cannot change during a search.
     */
    @Override
    protected double getFloorLevel(BlockPos pos) {
        Memo m = memo;
        if (m == null || m.search != search) return super.getFloorLevel(pos);
        long key = pos.asLong();
        int slot = (int) it.unimi.dsi.fastutil.HashCommon.mix(key) & Memo.MASK;
        if (m.floorKeys[slot] == key && m.floorSearches[slot] == search) return m.floors[slot];
        double y = super.getFloorLevel(pos);
        m.floorKeys[slot] = key;
        m.floorSearches[slot] = search;
        m.floors[slot] = y;
        return y;
    }

    /** WalkNodeEvaluator.getPathTypeStatic, step for step, its look round the place memoised. */
    private PathType pathTypeStatic(PathfindingContext context, Memo m, int x, int y, int z) {
        if (liftWorld && MineLift.barred(x, y, z)) return PathType.BLOCKED;   // [tp48] a mine's cage well and the doorway to its pool
        PathType here = kind(context, m, x, y, z);
        // [access-3] A shut gate, to one who opens gates, is a way through as a shut door is (FolkWays).
        if (here == PathType.FENCE && gates && FolkWays.shutGate(context.level().getBlockState(at.set(x, y, z)))) return PathType.WALKABLE_DOOR;
        if (here != PathType.OPEN || y < context.level().getMinBuildHeight() + 1) return here;
        return switch (kind(context, m, x, y - 1, z)) {
            case OPEN, WATER, LAVA, WALKABLE -> PathType.OPEN;
            case DAMAGE_FIRE -> PathType.DAMAGE_FIRE;
            case DAMAGE_OTHER -> PathType.DAMAGE_OTHER;
            case STICKY_HONEY -> PathType.STICKY_HONEY;
            case POWDER_SNOW -> PathType.DANGER_POWDER_SNOW;
            case DAMAGE_CAUTIOUS -> PathType.DAMAGE_CAUTIOUS;
            case TRAPDOOR -> PathType.DANGER_TRAPDOOR;
            default -> perch(context, x, y - 1, z, neighbours(context, m, x, y, z));
        };
    }

    /** [perch91] On top of a chest, a bench, a fence: no place to walk over where there is a floor to walk on (as dear as honey). */
    private PathType perch(PathfindingContext context, int x, int y, int z, PathType t) {
        if (t != PathType.WALKABLE) return t;
        PathType under = kind(context, memo, x, y, z);
        return under == PathType.FENCE || under == PathType.BLOCKED && FolkWays.fitting(context.level().getBlockState(at.set(x, y, z))) ? PathType.STICKY_HONEY : t;
    }

    /** WalkNodeEvaluator.checkNeighbourBlocks (with WALKABLE): the first block round the place, in the game's own order,
     *  that makes something of it. [access-3] A lit campfire beside it makes it ground to walk round, not barred, unless
     *  something else round it bars it (FolkWays). */
    private PathType neighbours(PathfindingContext context, Memo m, int x, int y, int z) {
        hearthBeside = false;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (dx == 0 && dz == 0) continue;
                    PathType t = beside(context, m, x + dx, y + dy, z + dz);
                    if (t != null) return t;
                }
            }
        }
        return hearthBeside ? PathType.DAMAGE_CAUTIOUS : PathType.WALKABLE;
    }

    /** [access-3] A lit campfire was among the blocks round the place being weighed. */
    private boolean hearthBeside;

    /**
     * [health] Where a search starts: for a folk holding a ladder, the rung its feet are in (the game's own start drops
     * down the shaft to whatever floor is under it, as for one in mid-air); otherwise the game's own.
     */
    @Override
    public net.minecraft.world.level.pathfinder.Node getStart() {
        if (this.mob != null && this.currentContext != null && FolkWays.onLadder(this.mob)) return getStartNode(this.mob.blockPosition());
        net.minecraft.world.level.pathfinder.Node start = super.getStart();
        if (this.mob == null || this.currentContext == null || !this.mob.onGround()) return start;
        // [perch91] Up against a post, its middle over the post's own place: the game starts it on top of the post, and its way leads over it.
        // It starts from what it is stood on.
        double feet = this.mob.getY();
        if (getFloorLevel(new BlockPos(start.x, start.y, start.z)) <= feet + this.mob.maxUpStep()) return start;
        net.minecraft.world.phys.AABB box = this.mob.getBoundingBox();
        for (int k = 0; k < 8; k++) {
            BlockPos c = BlockPos.containing((k & 1) == 0 ? box.minX : box.maxX, (k & 4) == 0 ? feet + 0.5 : feet, (k & 2) == 0 ? box.minZ : box.maxZ);
            PathType t = getCachedPathType(c.getX(), c.getY(), c.getZ());
            if (t == PathType.OPEN || this.mob.getPathfindingMalus(t) < 0.0F || Math.abs(getFloorLevel(c) - feet) > 0.1) continue;
            return getStartNode(c);
        }
        return start;
    }

    /** [access-3] The search's neighbours, with a ladder's ways up and down it (FolkWays). */
    @Override
    public int getNeighbors(net.minecraft.world.level.pathfinder.Node[] out, net.minecraft.world.level.pathfinder.Node node) {
        int n = super.getNeighbors(out, node);
        return this.currentContext == null ? n : FolkWays.neighbours(this, out, n, node);
    }

    /** [access-3] The level being searched, and the mob it is for (FolkWays). */
    @Nullable CollisionGetter level() {
        return this.currentContext == null ? null : this.currentContext.level();
    }

    @Nullable net.minecraft.world.entity.Mob mob() {
        return this.mob;
    }

    /** [access-3] The search's node for a rung of a ladder, of the kind of ground it is; null where the mob would not go. */
    @Nullable net.minecraft.world.level.pathfinder.Node ladderNode(int x, int y, int z) {
        PathType t = getCachedPathType(x, y, z);
        float malus = this.mob.getPathfindingMalus(t);
        if (malus < 0.0F) return null;
        net.minecraft.world.level.pathfinder.Node node = getNode(x, y, z);
        node.type = t;
        node.costMalus = Math.max(node.costMalus, malus);
        return node;
    }

    /** In an answer: what the block makes of the places beside it (ordinal plus one, nought for nothing) in the low twelve bits, what kind of
     *  block it is to walk in (ordinal plus one) in the next twelve, and whether it is a ladder. */
    private static final int BESIDE = 0xFFF, KIND = 12, LADDER = 1 << 24;

    /**
     * [smooth113] What this block is to one walking: read out of the world once a search, and worked out once for each kind of block. The
     * game's own cache for it has room for four thousand blocks; a search across a town looks at more than that, and each block, asked for
     * from a dozen sides, had been turned out again in between and was read and worked out anew. It cannot change while the search runs.
     */
    private int answer(PathfindingContext context, Memo m, int x, int y, int z) {
        long key = BlockPos.asLong(x, y, z);
        int slot = ((int) it.unimi.dsi.fastutil.HashCommon.mix(key) & Memo.MASK) << 1;
        long[] t = m.table;
        if (t[slot] == key && (int) (t[slot + 1] >>> 32) == search) return (int) t[slot + 1];
        CollisionGetter level = context.level();
        BlockPos pos = at.set(x, y, z);
        BlockState state = level.getBlockState(pos);
        int a = m.states.getInt(state);
        if (a == 0) {
            PathType type = getPathTypeFromState(level, pos);
            PathType adj = state.getAdjacentBlockPathType(level, pos, null, type);
            if (adj == null) adj = state.getFluidState().getAdjacentBlockPathType(level, pos, null, type);
            a = (type.ordinal() + 1) << KIND | (adj == null ? 0 : adj.ordinal() + 1) | (state.is(net.minecraft.world.level.block.Blocks.LADDER) ? LADDER : 0);
            // (Another mod's block may answer by where it is, or what is in it: asked every time.)
            String from = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace();
            if (from.equals("minecraft") || from.equals(com.jrpetty.mcassistant.McAssistantMod.MODID)) m.states.put(state, a);
        }
        t[slot] = key;
        t[slot + 1] = (long) search << 32 | a;
        return a;
    }

    private PathType kind(PathfindingContext context, Memo m, int x, int y, int z) {
        return TYPES[(answer(context, m, x, y, z) >>> KIND & 0xFFF) - 1];
    }

    /** [smooth113] Is there a ladder here (FolkWays asks at every step of a search, for the step's own block and those round it)? */
    boolean ladder(int x, int y, int z) {
        Memo m = memo;
        PathfindingContext context = this.currentContext;
        if (context == null) return false;
        if (m == null || m.search != search) return context.level().getBlockState(new BlockPos(x, y, z)).is(net.minecraft.world.level.block.Blocks.LADDER);
        return (answer(context, m, x, y, z) & LADDER) != 0;
    }

    /** One turn of checkNeighbourBlocks' loop: what this block makes of the place beside it, or null for nothing. */
    @Nullable
    private PathType beside(PathfindingContext context, Memo m, int x, int y, int z) {
        int a = answer(context, m, x, y, z), own = a & BESIDE;
        PathType type = TYPES[(a >>> KIND & 0xFFF) - 1];
        // [access-3] A lit campfire (its own say is "danger: fire", as for any fire): ground to walk round, not barred.
        if (type == PathType.DAMAGE_FIRE && FolkWays.hearth(context.level().getBlockState(at.set(x, y, z)))) {
            hearthBeside = true;
            return null;
        }
        if (own != 0) return TYPES[own - 1];
        if (type == PathType.DAMAGE_OTHER) return PathType.DANGER_OTHER;
        if (type == PathType.DAMAGE_FIRE || type == PathType.LAVA) return PathType.DANGER_FIRE;
        if (type == PathType.WATER) return PathType.WATER_BORDER;
        if (type == PathType.DAMAGE_CAUTIOUS) return PathType.DAMAGE_CAUTIOUS;
        return null;
    }
}
