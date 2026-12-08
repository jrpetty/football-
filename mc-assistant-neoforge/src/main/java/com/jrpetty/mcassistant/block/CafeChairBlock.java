package com.jrpetty.mcassistant.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;
import java.util.Map;

/**
 * [social] The café chair: a bistro chair of the wood with a woven cane seat and a hooped back. Set round a café table on a
 * terrace, facing it; sat on by a folk out for a bite or a drink, and by a player (a right-click).
 */
public class CafeChairBlock extends FurnitureBlock {

    private static final Map<Direction, VoxelShape> SHAPES = shapes(
        new double[]{ 3, 0, 3, 13, 8, 13 },
        new double[]{ 3, 8, 11, 13, 16, 13 });

    public CafeChairBlock(Properties p) {
        super(p);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(Wood.PROPERTY, Wood.OAK));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(FACING, Wood.PROPERTY);
    }

    @Override
    public List<Seat> seats(BlockState st) {
        return turned(st, new Seat(0.5, 0.5, 0.47, Direction.NORTH));
    }

    @Override
    protected VoxelShape getShape(BlockState st, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return SHAPES.get(facing(st));
    }
}
