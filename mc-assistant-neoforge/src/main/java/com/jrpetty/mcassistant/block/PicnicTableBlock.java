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
 * [social] The picnic table: a long top on its legs with a bench along each side, a gingham runner down the middle. A seat
 * on each bench, the two facing each other over the top; tables set end to end make one long table. Families and friends
 * sit at them in the parks and by the water; a player sits at one with a right-click.
 */
public class PicnicTableBlock extends FurnitureBlock {

    private static final Map<Direction, VoxelShape> SHAPES = shapes(
        new double[]{ 0, 0, 0, 16, 7, 3 },             // the near bench
        new double[]{ 0, 0, 13, 16, 7, 16 },           // the far bench
        new double[]{ 0, 10.5, 4, 16, 12.5, 12 },      // the top
        new double[]{ 1.5, 0, 5, 3, 10.5, 11 },        // the legs at each end
        new double[]{ 13, 0, 5, 14.5, 10.5, 11 });

    public PicnicTableBlock(Properties p) {
        super(p);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(Wood.PROPERTY, Wood.OAK));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(FACING, Wood.PROPERTY);
    }

    /** Its two seats, one on each bench, facing across the top. */
    @Override
    public List<Seat> seats(BlockState st) {
        return turned(st, new Seat(0.5, 7 / 16.0, 0.11, Direction.SOUTH), new Seat(0.5, 7 / 16.0, 0.89, Direction.NORTH));
    }

    @Override
    protected VoxelShape getShape(BlockState st, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return SHAPES.get(facing(st));
    }
}
