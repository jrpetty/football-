package com.jrpetty.mcassistant.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import javax.annotation.Nullable;
import java.util.Map;

/**
 * [social] The litter bin: a slatted box of the wood with a dark iron band round its mouth. Folk drop their empties in it
 * (a drink's bottle, a bowl, the paper off a bite) rather than in the street; a player drops in what it holds with a
 * right-click. The streets' hand empties it into the town's stores once it is half full (entity/StreetAmenities), where the
 * bottles and bowls are used again. Its fill shows: empty, a little, half, full to the brim.
 */
public class LitterBinBlock extends FurnitureBlock implements EntityBlock {

    public static final IntegerProperty FILL = IntegerProperty.create("fill", 0, 3);

    private static final Map<Direction, VoxelShape> SHAPES = shapes(new double[]{ 3, 0, 3, 13, 14, 13 });

    public LitterBinBlock(Properties p) {
        super(p);
        registerDefaultState(stateDefinition.any().setValue(Wood.PROPERTY, Wood.OAK).setValue(FILL, 0));
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return simpleCodec(LitterBinBlock::new);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(Wood.PROPERTY, FILL);
    }

    @Override
    protected VoxelShape getShape(BlockState st, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return SHAPES.get(Direction.NORTH);
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState st) {
        return new LitterBinBlockEntity(pos, st);
    }

    /** What is held, dropped in. */
    @Override
    protected ItemInteractionResult useItemOn(ItemStack held, BlockState st, Level level, BlockPos pos, Player p, InteractionHand hand, BlockHitResult hit) {
        if (held.isEmpty()) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (!(level instanceof ServerLevel server) || !(level.getBlockEntity(pos) instanceof LitterBinBlockEntity bin)) {
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        int before = held.getCount();
        ItemStack left = bin.drop(held.copy());
        if (left.getCount() == before) {
            p.displayClientMessage(Component.literal("The bin's full to the brim. It wants emptying."), true);
            return ItemInteractionResult.CONSUME;
        }
        p.setItemInHand(hand, left);
        server.playSound(null, pos, SoundEvents.BUNDLE_INSERT, SoundSource.BLOCKS, 0.7F, 0.9F);
        p.displayClientMessage(Component.literal("In the bin. The streets' hand takes it to the stores when it's emptied."), true);
        return ItemInteractionResult.CONSUME;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState st, Level level, BlockPos pos, Player p, BlockHitResult hit) {
        if (level instanceof ServerLevel && level.getBlockEntity(pos) instanceof LitterBinBlockEntity bin) {
            int n = bin.count();
            p.displayClientMessage(Component.literal(n == 0 ? "An empty bin. Somebody's been round with it."
                : "The bin holds " + n + (n == 1 ? " thing" : " things") + ": " + bin.words() + "."), true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    /** Broken up: what was in it spills out. */
    @Override
    protected void onRemove(BlockState st, Level level, BlockPos pos, BlockState now, boolean moved) {
        if (!st.is(now.getBlock()) && level.getBlockEntity(pos) instanceof LitterBinBlockEntity bin) {
            Containers.dropContents(level, pos, bin);
            level.updateNeighbourForOutputSignal(pos, this);
        }
        super.onRemove(st, level, pos, now, moved);
    }
}
