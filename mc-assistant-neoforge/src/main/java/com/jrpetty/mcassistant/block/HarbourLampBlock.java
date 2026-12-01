package com.jrpetty.mcassistant.block;

import com.jrpetty.mcassistant.item.HarbourItems;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import javax.annotation.Nullable;

/**
 * [harbour] A lighthouse lens: a lamp in a brass cage of glass prisms. It always gives light; from dusk to dawn (and in
 * rain) its beam sweeps round over the water, two shafts turning once in eight seconds (HarbourLampRenderer), and the
 * gulls keep near it by day. The town sets one in the lamp room of its light when the port is a deep-water port (Port),
 * and a player may set one on any tower.
 */
public class HarbourLampBlock extends BaseEntityBlock {

    public static final MapCodec<HarbourLampBlock> CODEC = simpleCodec(HarbourLampBlock::new);
    private static final VoxelShape SHAPE = box(2, 0, 2, 14, 16, 14);

    public HarbourLampBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return SHAPE;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new HarbourLampBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? createTickerHelper(type, HarbourItems.LAMP_BE.get(), HarbourLampBlockEntity::clientTick) : null;
    }
}
