package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.entity.goal.BuildGoal;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * [laid418] The town's building, laid a block at a time where somebody can see it.
 *
 * <p>A storey on a house, a household's own house, a building a player ordered: each was worked a visit at a time, the hand
 * stood by it with its arms folded for five or fifteen seconds and then eight blocks, or forty-eight, were there all at once.
 * What a visit lays is still settled and paid for at the visit; with a player near enough to see, it goes in one block after
 * another over the time to the next visit, from the bottom up and along the wall, the hand going round to each, looking at it
 * and swinging, the block heard and seen going in. With nobody by it goes in at once, as it did.
 *
 * <p>Nothing is ever left out: what is still to lay goes in at once when the next visit comes, when the player leaves, or when the
 * server stops.
 */
@EventBusSubscriber(modid = com.jrpetty.mcassistant.McAssistantMod.MODID)
public final class Laid {

    private Laid() {}

    /** Nobody nearer than this across the ground: laid all at once. */
    static final double NEAR = 80.0;
    /** The quickest a hand lays, and the slowest, ticks a block. */
    static final int QUICK = 3, SLOW = 24;

    /** The batch going in at a building. */
    private static final class Batch {
        final ServerLevel level;
        final java.util.UUID village;
        final String works, drawing;
        final BlockPos anchor;
        final Direction facing;
        final Function<BuildGoal.Placement, BlockState> paint;
        final Deque<BlockPos> left;
        /** What comes down first (an old roof), from the top: each with the block that stood there at the visit. */
        final Deque<Map.Entry<BlockPos, BlockState>> down;
        final int every;
        long next;

        Batch(ServerLevel level, java.util.UUID village, String works, String drawing, BlockPos anchor, Direction facing,
              Function<BuildGoal.Placement, BlockState> paint, Deque<BlockPos> left, Deque<Map.Entry<BlockPos, BlockState>> down, int every) {
            this.level = level;
            this.village = village;
            this.works = works;
            this.drawing = drawing;
            this.anchor = anchor.immutable();
            this.facing = facing;
            this.paint = paint;
            this.left = left;
            this.down = down;
            this.every = every;
            this.next = level.getGameTime() + 1;
        }
    }

    /** What is going in now, by the building's anchor. */
    private static final Map<Long, Batch> GOING = new HashMap<>();
    private static long oneByOne, atOnce;

    /**
     * Lay these cells of a drawing: one after another over so many ticks with a player near, else at once. What was still going in at
     * this building from the visit before goes in first. Returns how many blocks it comes to.
     *
     * @param works the town's works whose hand is at it (TownJobs), to go round with the blocks; null for none
     */
    static int lay(ServerLevel level, @Nullable java.util.UUID village, @Nullable String works, String drawing, BlockPos anchor, Direction facing,
                   Function<BuildGoal.Placement, BlockState> paint, Collection<BlockPos> cells, long over) {
        return lay(level, village, works, drawing, anchor, facing, paint, List.of(), cells, over);
    }

    /** The same, with what has to come down for it taken out first, from the top down, a block at a time too (its goods the visit's to see to). */
    static int lay(ServerLevel level, @Nullable java.util.UUID village, @Nullable String works, String drawing, BlockPos anchor, Direction facing,
                   Function<BuildGoal.Placement, BlockState> paint, Collection<BlockPos> down, Collection<BlockPos> cells, long over) {
        finish(anchor);
        java.util.Set<BlockPos> set = new java.util.HashSet<>(cells);
        int n = down.size() + set.size();
        if (n == 0) return 0;
        if (n < 2 || !watched(level, anchor)) {
            atOnce += n;
            for (BlockPos p : down) level.setBlock(p, Blocks.AIR.defaultBlockState(), OUT);
            return down.size() + (set.isEmpty() ? 0 : BuildGoal.stampOnly(level, drawing, anchor, facing, 13, paint, p -> set.contains(p.pos())));
        }
        Deque<Map.Entry<BlockPos, BlockState>> off = new ArrayDeque<>();
        List<BlockPos> top = new ArrayList<>(down);
        BlockPos last = anchor;
        while (!top.isEmpty()) {                                           // the highest first, and along it from block to nearest block
            BlockPos from = last;
            BlockPos next = top.stream().min(Comparator.<BlockPos>comparingInt(p -> -p.getY()).thenComparingDouble(p -> p.distSqr(from))).orElseThrow();
            top.remove(next);
            off.add(Map.entry(next.immutable(), level.getBlockState(next)));
            last = next;
        }
        int every = (int) Math.max(QUICK, Math.min(SLOW, (over - 10) / n));
        GOING.put(anchor.asLong(), new Batch(level, village, works, drawing, anchor, facing, paint, order(level, drawing, anchor, facing, set), off, every));
        return n;
    }

    /** How a block is taken out: nothing round it stirred (a roof's lamps and stairs do not fall about while it comes off). */
    private static final int OUT = 2 | 16;

    /** One block of the old taken out, if it is still the one that stood there. */
    private static boolean out(Batch b, Map.Entry<BlockPos, BlockState> e) {
        if (b.level.getBlockState(e.getKey()).getBlock() != e.getValue().getBlock()) return false;
        return b.level.setBlock(e.getKey(), Blocks.AIR.defaultBlockState(), OUT);
    }

    /** Is a player near enough to see it go in? */
    static boolean watched(ServerLevel level, BlockPos at) {
        return Blink.seenAt(level, at.getX() + 0.5, at.getZ() + 0.5, NEAR - Blink.SIGHT);
    }

    /** From the bottom up, the doors, lamps and the like after the walls they hang on, and each layer round from block to nearest block. */
    private static Deque<BlockPos> order(ServerLevel level, String drawing, BlockPos anchor, Direction facing, java.util.Set<BlockPos> set) {
        Map<Integer, List<BlockPos>> layers = new java.util.TreeMap<>();
        for (BuildGoal.Placement p : BuildGoal.plan(drawing, anchor, facing, 13)) {
            if (set.contains(p.pos())) layers.computeIfAbsent((BuildGoal.finishing(p) ? 10000 : 0) + p.pos().getY(), k -> new ArrayList<>()).add(p.pos().immutable());
        }
        Deque<BlockPos> out = new ArrayDeque<>();
        java.util.Set<BlockPos> in = new java.util.HashSet<>();
        BlockPos last = anchor;
        for (List<BlockPos> layer : layers.values()) {
            layer.removeIf(p -> !in.add(p));
            while (!layer.isEmpty()) {
                BlockPos from = last;
                BlockPos next = layer.stream().min(Comparator.comparingDouble(p -> p.distSqr(from))).orElseThrow();
                layer.remove(next);
                out.add(next);
                last = next;
            }
        }
        return out;
    }

    /** What is still going in at this building goes in now, all of it. */
    static void finish(BlockPos anchor) {
        Batch b = GOING.remove(anchor.asLong());
        if (b != null) rest(b);
    }

    private static void rest(Batch b) {
        atOnce += b.down.size();
        for (Map.Entry<BlockPos, BlockState> e : b.down) out(b, e);
        b.down.clear();
        if (b.left.isEmpty()) return;
        java.util.Set<BlockPos> set = new java.util.HashSet<>(b.left);
        atOnce += set.size();
        BuildGoal.stampOnly(b.level, b.drawing, b.anchor, b.facing, 13, b.paint, p -> set.contains(p.pos()));
    }

    /**
     * A piece of work that finds its own next block (a wall turned from timber to stone, each block of it paid for as it goes in): with a
     * player near, one now and the rest of the visit's one after another, till it says there is no more; else all of it now. Returns the
     * whole visit's worth where it has begun (nothing else is taken up meanwhile), or what was done.
     */
    static int each(ServerLevel level, java.util.UUID village, @Nullable String works, BlockPos anchor, int budget, long over, java.util.function.IntUnaryOperator work) {
        STEPS.remove(anchor.asLong());
        if (budget < 2 || !watched(level, anchor)) return work.applyAsInt(budget);
        int n = work.applyAsInt(1);
        if (n <= 0) return n;
        int every = (int) Math.max(QUICK, Math.min(SLOW, (over - 10) / budget));
        STEPS.put(anchor.asLong(), new Steps(level, village, works, anchor.immutable(), work, new int[]{ budget - n }, every, new long[]{ level.getGameTime() + every }));
        return budget;
    }

    /** Work going on a block at a time at a building: what is left of this visit's worth, and when the next is due. */
    private record Steps(ServerLevel level, java.util.UUID village, @Nullable String works, BlockPos anchor, java.util.function.IntUnaryOperator work, int[] left, int every, long[] next) {}
    private static final Map<Long, Steps> STEPS = new HashMap<>();

    private static void step(Steps s) {
        long now = s.level.getGameTime();
        if (now < s.next[0]) return;
        s.next[0] = now + s.every;
        int n = watched(s.level, s.anchor) && Arrived.at(s.level, s.anchor) ? s.work.applyAsInt(1) : 0;
        s.left[0] -= n;
        oneByOne += Math.max(0, n);
        if (n <= 0 || s.left[0] <= 0) STEPS.remove(s.anchor.asLong(), s);
    }

    /** Is a piece of work that finds its own next block going on at this building now? */
    static boolean stepping(BlockPos anchor) {
        return STEPS.containsKey(anchor.asLong());
    }

    /** Is something going in at this building now? */
    static boolean going(BlockPos anchor) {
        return GOING.containsKey(anchor.asLong());
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        if (GOING.isEmpty() && STEPS.isEmpty()) return;
        com.jrpetty.mcassistant.Guard.run("blocks laid by hand", () -> {
            for (Batch b : new ArrayList<>(GOING.values())) {
                long now = b.level.getGameTime();
                if (now < b.next) continue;
                b.next = now + b.every;
                if (!watched(b.level, b.anchor) || !Arrived.at(b.level, b.anchor)) {
                    finish(b.anchor);
                    continue;
                }
                Map.Entry<BlockPos, BlockState> old = b.down.poll();
                BlockPos at = old == null ? b.left.poll() : null;
                if (old != null) down(b, old);
                else if (at != null) one(b, at);
                if (b.down.isEmpty() && b.left.isEmpty()) GOING.remove(b.anchor.asLong(), b);
            }
            for (Steps s : new ArrayList<>(STEPS.values())) step(s);
        });
    }

    private static void one(Batch b, BlockPos at) {
        BuildGoal.stampOnly(b.level, b.drawing, b.anchor, b.facing, 13, b.paint, p -> p.pos().equals(at));
        oneByOne++;
        BuildFx.laid(b.level, at, true);
        hand(b, at);
    }

    private static void down(Batch b, Map.Entry<BlockPos, BlockState> old) {
        if (!out(b, old)) return;
        oneByOne++;
        b.level.levelEvent(net.minecraft.world.level.block.LevelEvent.PARTICLES_DESTROY_BLOCK, old.getKey(), net.minecraft.world.level.block.Block.getId(old.getValue()));
        hand(b, old.getKey());
    }

    /** The hand at the works goes round to it, looks at it and swings. */
    private static void hand(Batch b, BlockPos at) {
        if (b.works != null) hand(b.level, b.village, b.works, at);
    }

    static void hand(ServerLevel level, java.util.UUID village, String works, BlockPos at) {
        VillageFolkEntity f = TownJobs.goesRound(level, village, works, at);
        if (f == null) return;
        f.getLookControl().setLookAt(at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5);
        f.swing(InteractionHand.MAIN_HAND);
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        for (Batch b : new ArrayList<>(GOING.values())) finish(b.anchor);
        GOING.clear();
        STEPS.clear();
    }

    /** Tests: blocks laid one after another, and laid at once, since the server started. */
    public static long[] countForTests() {
        return new long[]{ oneByOne, atOnce };
    }
}
