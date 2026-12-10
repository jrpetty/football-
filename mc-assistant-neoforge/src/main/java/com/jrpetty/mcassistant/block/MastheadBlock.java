package com.jrpetty.mcassistant.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import javax.annotation.Nullable;

/**
 * [harbour] The cap at a masthead: a block of oak with its sheaves, where a ship's standing rigging is made fast. It keeps the
 * lines that run from it (MastheadBlockEntity): the shrouds down to the chains at the ship's sides with their ratlines, the
 * stays fore and aft, the lifts to the yardarms; and they are drawn as rope (the client's MastheadRenderer).
 */
public class MastheadBlock extends BaseEntityBlock {

    public static final MapCodec<MastheadBlock> CODEC = simpleCodec(MastheadBlock::new);
    private static final VoxelShape SHAPE = box(4, 0, 4, 12, 12, 12);

    public MastheadBlock(Properties properties) {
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
        return new MastheadBlockEntity(pos, state);
    }
}
