package com.jrpetty.mcassistant.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * [harbour] A ship's wheel on its pedestal: eight spokes and a rim of turned oak round a brass hub, on the quarterdeck of a
 * ship of the town's yard (ShipDesign), facing the way she sails. Taking it on a ship of your own that is under sail is
 * taking her helm (ShipEntity); on a moored ship, or set down anywhere else, it is only a wheel, and it says whose ship it
 * is if it knows.
 */
public class ShipWheelBlock extends HorizontalDirectionalBlock {

    public static final MapCodec<ShipWheelBlock> CODEC = simpleCodec(ShipWheelBlock::new);

    /** The pedestal and the wheel across it: the wheel stands across the way the helmsman faces. */
    private static final VoxelShape ACROSS_X = Shapes.or(Block.box(6, 0, 6, 10, 10, 10), Block.box(0, 2, 6, 16, 16, 9));
    private static final VoxelShape ACROSS_Z = Shapes.or(Block.box(6, 0, 6, 10, 10, 10), Block.box(6, 2, 0, 9, 16, 16));

    /** [harbour] Who answers a hand on the wheel (the ship it belongs to, if any): set by the harbour. */
    public interface Helm {
        InteractionResult use(Level level, BlockPos pos, Player player);
    }

    @javax.annotation.Nullable
    public static volatile Helm helm;

    public ShipWheelBlock(Properties properties) {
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

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection());
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return state.getValue(FACING).getAxis() == Direction.Axis.Z ? ACROSS_X : ACROSS_Z;
    }

    @Override
    protected boolean isPathfindable(BlockState state, net.minecraft.world.level.pathfinder.PathComputationType type) {
        return false;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        Helm h = helm;
        if (h != null) return h.use(level, pos, player);
        if (!level.isClientSide) player.displayClientMessage(Component.literal("A ship's wheel. It steers nothing here."), true);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
