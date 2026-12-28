package com.jrpetty.mcassistant.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Half;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * [fix78] The steps between a made edge at the water (a ferry's jetty, a quay, a wharf's root, a house's floor on the quay)
 * and the ground behind it. A jetty lies at the water and its bank may stand two blocks over it; a quay stands two over the
 * water and the bank behind it lower: either was a wall nobody walked up. A stair a block from the edge, up into the bank
 * (cut open over it) or down onto it (filled under), till it meets the ground. Read off the world each time, so what stands
 * already is never drawn again, and a step knocked out is.
 */
final class LandSteps {

    private LandSteps() {}

    /** The longest flight, and the deepest fill under a step. */
    static final int MOST = 8, MOST_FILL = 6;

    /** One block of a flight, in the order they are set: a stair, the fill under one, or air (the bank dug away). */
    record Piece(BlockPos pos, BlockState state) {}

    /**
     * What a flight from this edge still wants: {@code edge} the place one stands on the edge's last block, {@code out} the way
     * off it. Empty when it can be walked already; null where none can be made (somebody's block or a tree in the way, water,
     * a drop too deep).
     */
    @Nullable
    static List<Piece> flight(ServerLevel level, BlockPos edge, Direction out, Block stairs, Block fill) {
        List<Piece> pieces = new ArrayList<>(), landed = null;              // (landed: the flight as far as the ground, once it is met)
        int walk = edge.getY();
        for (int k = 1; k <= MOST; k++) {
            BlockPos t = edge.relative(out, k).atY(walk);
            if (!Arrived.here(level, t.getX() >> 4, t.getZ() >> 4)) return landed;
            BlockState at = level.getBlockState(t);
            if (!at.getFluidState().isEmpty()) return landed;
            boolean up = step(at, out);
            if (!up && !open(level, t)) {
                if (!ground(level, t)) return landed;
                up = true;
                pieces.add(new Piece(t, stair(stairs, out)));
            }
            if (!headroom(level, t, up ? 3 : 1, pieces)) return landed;
            if (up) { walk++; continue; }
            BlockPos s = t.below();
            BlockState under = level.getBlockState(s);
            if (step(under, out.getOpposite())) { walk--; continue; }
            if (!open(level, s)) {                                           // the ground, level with where one walks
                // Done, unless the bank goes on up from here (a step gone out of the middle of a flight leaves such a ledge).
                if (open(level, t.relative(out))) return pieces;
                landed = new ArrayList<>(pieces);
                continue;
            }
            if (PlayerBlocks.placed(level, s)) return landed;
            // Lower ground: the step onto it, filled under.
            List<Piece> below = new ArrayList<>();
            BlockPos q = s.below();
            while (open(level, q) && below.size() < MOST_FILL) {
                below.add(0, new Piece(q, fill.defaultBlockState()));
                q = q.below();
            }
            if (open(level, q)) return landed;
            pieces.addAll(below);
            BlockState st = stair(stairs, out.getOpposite());
            pieces.add(new Piece(s, under.getFluidState().isEmpty() ? st : st.setValue(BlockStateProperties.WATERLOGGED, true)));
            walk--;
        }
        return pieces;                                                       // the ground goes on rising or falling a block a step
    }

    /** The cells over a step (from the top down: nothing left to fall on it) open, or dug: false where they cannot be. */
    private static boolean headroom(ServerLevel level, BlockPos t, int over, List<Piece> pieces) {
        List<Piece> dug = new ArrayList<>();
        for (int h = over; h >= 1; h--) {
            BlockPos q = t.above(h);
            if (open(level, q)) continue;
            if (!ground(level, q)) return false;
            dug.add(new Piece(q, Blocks.AIR.defaultBlockState()));
        }
        pieces.addAll(0, dug);
        return true;
    }

    /** A step that climbs this way. */
    private static boolean step(BlockState st, Direction up) {
        return st.getBlock() instanceof StairBlock && st.getValue(StairBlock.FACING) == up && st.getValue(StairBlock.HALF) == Half.BOTTOM;
    }

    private static BlockState stair(Block b, Direction up) {
        return b.defaultBlockState().setValue(StairBlock.FACING, up);
    }

    /** Nothing here to stand on or walk into. */
    private static boolean open(ServerLevel level, BlockPos p) {
        return level.getBlockState(p).getCollisionShape(level, p).isEmpty();
    }

    /** Earth or stone that a step's place was dug out of (it goes back into the stores). */
    static boolean dug(BlockState was) {
        return !was.isAir() && was.getFluidState().isEmpty() && !was.canBeReplaced() && BridgeKit.earth(was);
    }

    /** The bank's own stuff, or leaves over it, that may be dug: never anybody's block. */
    private static boolean ground(ServerLevel level, BlockPos p) {
        BlockState st = level.getBlockState(p);
        return !st.hasBlockEntity() && (BridgeKit.earth(st) || st.is(BlockTags.LEAVES)) && !PlayerBlocks.placed(level, p);
    }
}
