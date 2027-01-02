package com.jrpetty.mcassistant.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * [social] The parasol, or market umbrella: a striped canvas canopy two and a half blocks across on a pole, in the colour of
 * the wool it was made of. Stood on its own weighted foot, or through a café table (set on one, its pole goes down into
 * the table's top and the foot is left off). The town shades its café terraces with them in summer.
 */
public class ParasolBlock extends FurnitureBlock {

    public static final EnumProperty<DyeColor> COLOUR = EnumProperty.create("colour", DyeColor.class);
    /** Stood through a café table. */
    public static final BooleanProperty ON_TABLE = BooleanProperty.create("on_table");

    private static final VoxelShape POLE = Block.box(7, 0, 7, 9, 16, 9);
    private static final VoxelShape FOOT = Shapes.or(POLE, Block.box(5, 0, 5, 11, 1.5, 11));

    public ParasolBlock(Properties p) {
        super(p);
        registerDefaultState(stateDefinition.any().setValue(COLOUR, DyeColor.WHITE).setValue(ON_TABLE, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(COLOUR, ON_TABLE);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState().setValue(ON_TABLE, ctx.getLevel().getBlockState(ctx.getClickedPos().below()).getBlock() instanceof CafeTableBlock);
    }

    @Override
    protected BlockState updateShape(BlockState st, Direction dir, BlockState other, LevelAccessor level, BlockPos pos, BlockPos from) {
        if (dir == Direction.DOWN) return st.setValue(ON_TABLE, other.getBlock() instanceof CafeTableBlock);
        return st;
    }

    @Override
    protected VoxelShape getShape(BlockState st, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return st.getValue(ON_TABLE) ? POLE : FOOT;
    }

    /** "Light blue", for its name. */
    public static String words(DyeColor c) {
        String w = c.getName().replace('_', ' ');
        return Character.toUpperCase(w.charAt(0)) + w.substring(1);
    }
}
