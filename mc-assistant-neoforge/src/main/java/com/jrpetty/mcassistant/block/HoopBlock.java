package com.jrpetty.mcassistant.block;

import com.jrpetty.mcassistant.sport.BallPhysics;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import javax.annotation.Nullable;

/**
 * [sports6] A basketball hoop: a white backboard with its red square, an iron rim standing out from it with the net hung
 * under, set on the top of a post three blocks above the court so the rim is at three blocks and a twentieth (the real
 * game's ten feet). It faces the court (the way it was put up facing).
 *
 * <p>What a ball meets (BallPhysics, by way of BallWorld): the board, as a box (a ball off the glass); the rim, a ring of
 * iron of its own thickness, three-eighths of a block across the middle, so a ball can roll round it, rattle in or out, or
 * drop clean through; and the net under it, a soft hold that slows a ball through and gives the swish. A ball down through
 * the rim is a basket (entity/Basketball).
 */
public class HoopBlock extends HorizontalDirectionalBlock {

    public static final MapCodec<HoopBlock> CODEC = simpleCodec(HoopBlock::new);
    /** The rim: its radius, its iron's thickness, how far its middle stands out from the board's face, its height in the block. */
    public static final double RIM = 0.38, TUBE = 0.025, OUT = 0.53, RIM_Y = 0.05;
    /** The board: its thickness at the back of the block. */
    static final double BOARD = 2.0 / 16.0;
    /** The net's depth under the rim. */
    public static final double NET = 0.45;

    private static final VoxelShape[] SHAPE = {
        Block.box(0, 0, 14, 16, 16, 16),     // facing north: the board at the south side
        Block.box(0, 0, 0, 16, 16, 2),       // south
        Block.box(14, 0, 0, 16, 16, 16),     // west
        Block.box(0, 0, 0, 2, 16, 16)        // east
    };

    public HoopBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite());
    }

    private static int index(Direction d) {
        return switch (d) {
            case SOUTH -> 1;
            case WEST -> 2;
            case EAST -> 3;
            default -> 0;
        };
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return SHAPE[index(state.getValue(FACING))];
    }

    /** The middle of the rim, in the world. */
    public static Vec3 rim(BlockState state, BlockPos pos) {
        Direction f = state.getValue(FACING);
        double back = 0.5 - BOARD - OUT;                         // from the block's middle toward its front
        return new Vec3(pos.getX() + 0.5 - f.getStepX() * back, pos.getY() + RIM_Y, pos.getZ() + 0.5 - f.getStepZ() * back);
    }

    /** What a ball meets of it: the board, the rim, the net. */
    public static void shapes(BlockState state, BlockPos pos, BallPhysics.Shapes out) {
        Direction f = state.getValue(FACING);
        VoxelShape board = SHAPE[index(f)];
        board.forAllBoxes((a, b, c, d, e, g) -> out.box(pos.getX() + a, pos.getY() + b, pos.getZ() + c, pos.getX() + d, pos.getY() + e,
            pos.getZ() + g, BallPhysics.Surface.GLASS));
        Vec3 r = rim(state, pos);
        out.ring(r.x, r.y, r.z, RIM, TUBE, BallPhysics.Surface.METAL);
        out.soft(r.x, r.y, r.z, RIM - 0.02, NET);
    }
}
