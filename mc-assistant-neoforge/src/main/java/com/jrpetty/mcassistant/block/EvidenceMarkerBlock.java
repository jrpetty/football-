package com.jrpetty.mcassistant.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * [detective] An evidence marker: the little yellow folded card the watch stands beside each clue at a scene, numbered
 * one to nine. Nothing to trip over. Anybody can make a stack and set them out; NUMBER goes up by one with each placed
 * near another.
 */
public class EvidenceMarkerBlock extends Block {

    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    public static final IntegerProperty NUMBER = IntegerProperty.create("number", 1, 9);
    private static final VoxelShape SHAPE = Block.box(5, 0, 5, 11, 5, 11);

    public EvidenceMarkerBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(NUMBER, 1));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, NUMBER);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        int most = 0;
        BlockPos at = ctx.getClickedPos();
        for (BlockPos p : BlockPos.betweenClosed(at.offset(-6, -2, -6), at.offset(6, 2, 6))) {
            BlockState s = ctx.getLevel().getBlockState(p);
            if (s.getBlock() instanceof EvidenceMarkerBlock) most = Math.max(most, s.getValue(NUMBER));
        }
        return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite()).setValue(NUMBER, Math.min(9, most + 1));
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return Shapes.empty();
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP);
    }
}
