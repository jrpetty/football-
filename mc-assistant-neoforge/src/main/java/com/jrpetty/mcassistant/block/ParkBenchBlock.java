package com.jrpetty.mcassistant.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * [social] The park bench: three slats to sit on and two to lean on, its ends of the wood's own log with an arm each.
 * Benches set side by side join into one long bench (its inner arms left off, a leg under the middle), a seat to each
 * block. Sat on by folk on their breaks and outings and by a player (a right-click), facing out from its back.
 */
public class ParkBenchBlock extends FurnitureBlock {

    /** Where in a row of benches this one is: on its own, the sitter's left end, the middle, the right end. */
    public enum Part implements StringRepresentable {
        SINGLE, LEFT, MIDDLE, RIGHT;

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    public static final EnumProperty<Part> PART = EnumProperty.create("part", Part.class);

    private static final Map<Direction, VoxelShape> SHAPES = shapes(
        new double[]{ 0, 0, 3, 16, 7, 13 },          // the seat
        new double[]{ 0, 7, 11.5, 16, 14.5, 13.5 }); // the back

    public ParkBenchBlock(Properties p) {
        super(p);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(Wood.PROPERTY, Wood.OAK).setValue(PART, Part.SINGLE));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(FACING, Wood.PROPERTY, PART);
    }

    @Override
    public List<Seat> seats(BlockState st) {
        return turned(st, new Seat(0.5, 7 / 16.0, 0.56, Direction.NORTH));
    }

    @Override
    protected VoxelShape getShape(BlockState st, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return SHAPES.get(facing(st));
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        BlockState st = super.getStateForPlacement(ctx);
        return st.setValue(PART, part(ctx.getLevel(), ctx.getClickedPos(), st.getValue(FACING)));
    }

    @Override
    protected BlockState updateShape(BlockState st, Direction dir, BlockState other, LevelAccessor level, BlockPos pos, BlockPos from) {
        if (dir.getAxis().isHorizontal()) return st.setValue(PART, part(level, pos, st.getValue(FACING)));
        return st;
    }

    /** Its part of a row: a bench facing the same way on its left, its right, both or neither. */
    static Part part(BlockGetter level, BlockPos pos, Direction f) {
        boolean left = same(level.getBlockState(pos.relative(f.getCounterClockWise())), f);
        boolean right = same(level.getBlockState(pos.relative(f.getClockWise())), f);
        return left && right ? Part.MIDDLE : left ? Part.RIGHT : right ? Part.LEFT : Part.SINGLE;
    }

    private static boolean same(BlockState st, Direction f) {
        return st.getBlock() instanceof ParkBenchBlock && st.getValue(FACING) == f;
    }
}
