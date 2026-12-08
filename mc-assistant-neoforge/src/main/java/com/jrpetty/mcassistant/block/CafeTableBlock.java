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
 * [social] The café table: a small round top on a turned pedestal and a cross of feet, set out on the terrace in front of
 * a café, a diner or the tavern with a chair or two round it (CafeChairBlock), a parasol through it on a sunny day.
 */
public class CafeTableBlock extends FurnitureBlock {

    private static final Map<Direction, VoxelShape> SHAPES = shapes(
        new double[]{ 2, 12, 2, 14, 13.5, 14 },
        new double[]{ 6.5, 0, 6.5, 9.5, 12, 9.5 },
        new double[]{ 3, 0, 6.5, 13, 1.5, 9.5 },
        new double[]{ 6.5, 0, 3, 9.5, 1.5, 13 });

    public CafeTableBlock(Properties p) {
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
