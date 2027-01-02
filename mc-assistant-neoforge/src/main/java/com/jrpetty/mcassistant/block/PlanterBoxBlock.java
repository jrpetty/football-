package com.jrpetty.mcassistant.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.Map;

/**
 * [social] The planter box: a boarded trough on corner posts, full of good earth and a mix of flowers (which mix is the
 * spot's own: each box planted differently). The town sets them along its avenues and at the corners of its terraces.
 */
public class PlanterBoxBlock extends FurnitureBlock {

    private static final Map<Direction, VoxelShape> SHAPES = shapes(new double[]{ 1, 0, 1, 15, 11, 15 });

    public PlanterBoxBlock(Properties p) {
        super(p);
        registerDefaultState(stateDefinition.any().setValue(Wood.PROPERTY, Wood.OAK));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(Wood.PROPERTY);
    }

    @Override
    protected VoxelShape getShape(BlockState st, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return SHAPES.get(Direction.NORTH);
    }
}
