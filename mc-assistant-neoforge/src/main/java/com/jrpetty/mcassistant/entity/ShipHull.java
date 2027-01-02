package com.jrpetty.mcassistant.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * [trade-world] A merchant ship's hull, as blocks on the water. [harbour] She is laid off as the towns' own ships are
 * (ShipDesign.visitor): a cutter in her land's colours, her planking, her deck and bulwarks, her mast, gaff and furled
 * canvas, her standing rigging, her hold, her colours at the masthead, her gangway on the pier's side. It sails by being drawn a block further
 * along its lane at a time (only the blocks that change are set), and what it leaves behind is put back as it was:
 * water at and below the waterline, air above it. It is only ever drawn over open water and air (Harbours charted the
 * lane), and it waits rather than sail into anything else: ice, a boat, a swimmer, something a player built.
 *
 * <p>The lane is the harbour's (Harbours.Shore): {@code k} blocks out from the shore along it, {@code lat} blocks to its
 * side (the pier is at 0, the ship's middle at {@link #MIDDLE}). {@code pos} is the shoreward end of the hull.
 */
final class ShipHull {

    private ShipHull() {}

    /** The hull's length along the lane, and its middle's place across it. */
    static final int LENGTH = 11, MIDDLE = 5;
    /** Where it lies alongside the pier, and where it is first seen (and last). */
    static final int BERTH = 3, OFFING = 44;
    /** The gangplank's place across the lane: the gap of water between the pier's side and the hull's. */
    static final int PLANK_LAT = 2;

    /** Where in the world a place on the lane is: k out, lat across, dy over the waterline. */
    static BlockPos at(Harbours.Shore s, int k, int lat, int dy) {
        Direction side = s.side();
        return new BlockPos(s.water.getX() + s.out.getStepX() * k + side.getStepX() * lat, s.surface + dy,
            s.water.getZ() + s.out.getStepZ() * k + side.getStepZ() * lat);
    }

    /** [harbour] Her plan: the cutter of her land's colours (the flag's dye). */
    static ShipDesign.Plan plan(Block flag) {
        return ShipDesign.visitor(colourOf(flag));
    }

    /** Her land's colour, from its flag's dye. */
    static net.minecraft.world.item.DyeColor colourOf(Block flag) {
        net.minecraft.resources.ResourceLocation id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(flag);
        net.minecraft.world.item.DyeColor colour = net.minecraft.world.item.DyeColor.WHITE;
        for (net.minecraft.world.item.DyeColor d : net.minecraft.world.item.DyeColor.values()) if (id.getPath().equals(d.getName() + "_wool")) colour = d;
        return colour;
    }

    /** Her heading: bow to the shore coming in, to the sea going out. */
    static Direction bow(Harbours.Shore s, boolean bowIn) {
        return bowIn ? s.out.getOpposite() : s.out;
    }

    /** Her origin (her frame's 0, 0 at the waterline) with her shoreward end at {@code pos} down the lane's middle. */
    static BlockPos origin(Harbours.Shore s, ShipDesign.Plan p, int pos, boolean bowIn) {
        return at(s, bowIn ? pos + p.maxA : pos - p.minA, MIDDLE, 0);
    }

    /** How far down the lane her gangway is, her shoreward end at {@code pos}. */
    private static int gangK(ShipDesign.Plan p, int pos, boolean bowIn) {
        return bowIn ? pos + p.maxA - p.gangway[0] : pos + p.gangway[0] - p.minA;
    }

    /** The hull's blocks where it lies: its shoreward end at {@code pos}, its bow to the shore (coming in) or the sea. */
    static Map<BlockPos, BlockState> cells(Harbours.Shore s, Block flag, int pos, boolean bowIn) {
        Map<BlockPos, BlockState> out = new LinkedHashMap<>();
        ShipDesign.Plan p = plan(flag);
        Direction bow = bow(s, bowIn);
        BlockPos o = origin(s, p, pos, bowIn);
        net.minecraft.world.level.block.Rotation r = ShipPlace.rotation(bow);
        for (ShipDesign.Cell c : p.cells) out.put(ShipPlace.at(o, bow, c.a(), c.b(), c.y()), c.state().rotate(r));
        return out;
    }

    /** The gangplank: a step from the pier's edge up to the gap in her bulwark. */
    static BlockPos plank(Harbours.Shore s, int pos, boolean bowIn) {
        BlockPos p = at(s, gangK(plan(Blocks.WHITE_WOOL), pos, bowIn), PLANK_LAT, 0);
        return new BlockPos(p.getX(), s.deck + 1, p.getZ());
    }

    /** Where somebody steps aboard from the pier: on the pier's edge by the gangplank. */
    static BlockPos gangway(Harbours.Shore s, int pos, boolean bowIn) {
        BlockPos p = at(s, gangK(plan(Blocks.WHITE_WOOL), pos, bowIn), 1, 0);
        return new BlockPos(p.getX(), s.deck + 1, p.getZ());
    }

    /** What a place the hull has left goes back to: the sea at and under the waterline, the air above it. */
    static BlockState behind(Harbours.Shore s, BlockPos p) {
        return p.getY() <= s.surface ? Blocks.WATER.defaultBlockState() : Blocks.AIR.defaultBlockState();
    }

    /** May the hull come into this place: open water at and under the waterline, open air above it? */
    static boolean open(ServerLevel level, Harbours.Shore s, BlockPos p) {
        BlockState st = level.getBlockState(p);
        if (p.getY() <= s.surface) return st.is(Blocks.WATER) || st.is(Blocks.SEAGRASS) || st.is(Blocks.TALL_SEAGRASS)
            || st.is(Blocks.BUBBLE_COLUMN);
        return st.isAir() || st.canBeReplaced() && st.getFluidState().isEmpty() && !st.is(BlockTags.SNOW);
    }

    /** Blocks set as a hand would set them, but nothing that comes away drops into the sea as an item. */
    static final int FLAGS = Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS;

    /** What happened to a move. */
    enum Move { DONE, BLOCKED, UNLOADED }

    /** Every chunk under these blocks loaded? */
    static boolean loaded(ServerLevel level, Iterable<BlockPos> ps) {
        for (BlockPos p : ps) if (!Arrived.here(level, p.getX() >> 4, p.getZ() >> 4)) return false;
        return true;
    }

    /**
     * Draw the hull at its new place, taking it from its old (if it was drawn): only the blocks that change are set, and
     * nothing is set unless every new block's place is open (no ice, no land, nobody standing in it). Returns what came of it.
     */
    static Move move(ServerLevel level, Harbours.Shore s, Block flag, boolean wasDrawn, int fromPos, boolean fromBowIn,
                     int toPos, boolean toBowIn) {
        Map<BlockPos, BlockState> was = wasDrawn ? cells(s, flag, fromPos, fromBowIn) : Map.of();
        Map<BlockPos, BlockState> will = cells(s, flag, toPos, toBowIn);
        List<BlockPos> all = new ArrayList<>(will.keySet());
        all.addAll(was.keySet());
        if (!loaded(level, all)) return Move.UNLOADED;
        for (Map.Entry<BlockPos, BlockState> e : will.entrySet()) {
            BlockPos p = e.getKey();
            if (was.containsKey(p)) continue;
            if (!open(level, s, p)) return Move.BLOCKED;
        }
        if (inTheWay(level, will.keySet(), was.keySet())) return Move.BLOCKED;
        // What it leaves taken up from the masthead down (a lantern before the post it stands on), then what it comes to
        // set from the keel up (the post before its lantern): nothing ever drops off it into the sea.
        List<BlockPos> leave = new ArrayList<>();
        for (BlockPos p : was.keySet()) if (!will.containsKey(p)) leave.add(p);
        leave.sort((x, y) -> Integer.compare(y.getY(), x.getY()));
        for (BlockPos p : leave) level.setBlock(p, behind(s, p), FLAGS);
        List<Map.Entry<BlockPos, BlockState>> come = new ArrayList<>();
        for (Map.Entry<BlockPos, BlockState> e : will.entrySet()) {
            if (!level.getBlockState(e.getKey()).is(e.getValue().getBlock())) come.add(e);
        }
        come.sort((x, y) -> Integer.compare(x.getKey().getY(), y.getKey().getY()));
        for (Map.Entry<BlockPos, BlockState> e : come) level.setBlock(e.getKey(), e.getValue(), FLAGS);
        // The rail's fences joined up to each other, as a hand would set them.
        for (Map.Entry<BlockPos, BlockState> e : will.entrySet()) {
            if (!e.getValue().is(BlockTags.FENCES)) continue;
            BlockState now = level.getBlockState(e.getKey());
            BlockState joined = Block.updateFromNeighbourShapes(now, level, e.getKey());
            if (joined != now) level.setBlock(e.getKey(), joined, Block.UPDATE_CLIENTS);
        }
        // [harbour] Her standing rigging rove at her mastheads where she lies now.
        ShipDesign.Plan plan = plan(flag);
        ShipPlace.rig(level, plan, origin(s, plan, toPos, toBowIn), bow(s, toBowIn));
        return Move.DONE;
    }

    /** Somebody (or a boat) standing where the hull would come, and not already aboard it? */
    private static boolean inTheWay(ServerLevel level, Iterable<BlockPos> will, java.util.Set<BlockPos> was) {
        AABB box = null;
        for (BlockPos p : will) {
            if (was.contains(p)) continue;
            AABB b = new AABB(p);
            box = box == null ? b : box.minmax(b);
        }
        if (box == null) return false;
        for (Entity e : level.getEntities((Entity) null, box, x -> !(x instanceof ItemEntity) && !(x instanceof ExperienceOrb))) {
            for (BlockPos p : will) {
                if (was.contains(p)) continue;
                if (e.getBoundingBox().intersects(new AABB(p))) return true;
            }
        }
        return false;
    }

    /** The hull taken off the water altogether (gone over the horizon), the sea put back where it lay. */
    static boolean erase(ServerLevel level, Harbours.Shore s, Block flag, int pos, boolean bowIn) {
        Map<BlockPos, BlockState> was = cells(s, flag, pos, bowIn);
        if (!loaded(level, was.keySet())) return false;
        List<BlockPos> order = new ArrayList<>(was.keySet());
        order.sort((x, y) -> Integer.compare(y.getY(), x.getY()));       // from the masthead down
        for (BlockPos p : order) {
            BlockState now = level.getBlockState(p);
            if (now.is(was.get(p).getBlock())) level.setBlock(p, behind(s, p), FLAGS);
        }
        return true;
    }

    /** The gangplank laid (or taken up). */
    static void gangplank(ServerLevel level, Harbours.Shore s, int pos, boolean bowIn, boolean down) {
        BlockPos p = plank(s, pos, bowIn);
        if (!Arrived.here(level, p.getX() >> 4, p.getZ() >> 4)) return;
        BlockState now = level.getBlockState(p);
        BlockState step = Blocks.SPRUCE_STAIRS.defaultBlockState().setValue(net.minecraft.world.level.block.StairBlock.FACING, s.side());
        if (down && open(level, s, p)) level.setBlock(p, step, FLAGS);
        else if (!down && (now.is(Blocks.SPRUCE_STAIRS) || now.is(Blocks.SPRUCE_PLANKS))) level.setBlock(p, behind(s, p), FLAGS);
    }

    /** How many of the hull's blocks stand where it lies (the tests: is it really there?). */
    static int standing(ServerLevel level, Harbours.Shore s, Block flag, int pos, boolean bowIn) {
        int n = 0;
        for (Map.Entry<BlockPos, BlockState> e : cells(s, flag, pos, bowIn).entrySet()) {
            if (level.getBlockState(e.getKey()).is(e.getValue().getBlock())) n++;
        }
        return n;
    }
}
