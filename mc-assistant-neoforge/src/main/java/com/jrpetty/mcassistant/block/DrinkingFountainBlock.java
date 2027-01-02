package com.jrpetty.mcassistant.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.Map;

/**
 * [social] The drinking fountain: a stone pedestal with a basin and a copper spout, and a step at its foot for the little
 * ones. Fed off the town's water like its wells, so it never runs dry. Folk out walking stop at it on a warm day; a player
 * has a drink at it (a right-click) or fills a bottle there.
 */
public class DrinkingFountainBlock extends FurnitureBlock {

    private static final Map<Direction, VoxelShape> SHAPES = shapes(
        new double[]{ 4, 0, 4, 12, 2, 12 },
        new double[]{ 5.5, 2, 5.5, 10.5, 10, 10.5 },
        new double[]{ 3, 10, 3, 13, 13, 13 },
        new double[]{ 5, 0, 1, 11, 2, 4 });

    public DrinkingFountainBlock(Properties p) {
        super(p);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(FACING);
    }

    @Override
    protected VoxelShape getShape(BlockState st, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return SHAPES.get(facing(st));
    }

    /** A bottle filled at the spout. */
    @Override
    protected ItemInteractionResult useItemOn(ItemStack held, BlockState st, Level level, BlockPos pos, Player p, InteractionHand hand, BlockHitResult hit) {
        if (!held.is(Items.GLASS_BOTTLE)) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (level instanceof ServerLevel server) {
            ItemStack water = PotionContents.createItemStack(Items.POTION, Potions.WATER);
            p.setItemInHand(hand, ItemUtils.createFilledResult(held, p, water));
            server.playSound(null, pos, SoundEvents.BOTTLE_FILL, SoundSource.BLOCKS, 1.0F, 1.0F);
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    /** A drink at the spout: a splash and a word. */
    @Override
    protected InteractionResult useWithoutItem(BlockState st, Level level, BlockPos pos, Player p, BlockHitResult hit) {
        if (level instanceof ServerLevel server) {
            sip(server, pos);
            p.displayClientMessage(Component.literal(com.jrpetty.mcassistant.entity.Outings.fountainLine(server.getRandom())), true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    /** The sound and splash of a drink at the fountain here (a player's, or a folk's on its walk). */
    public static void sip(ServerLevel level, BlockPos pos) {
        level.playSound(null, pos, SoundEvents.GENERIC_DRINK, SoundSource.BLOCKS, 0.6F, 1.1F);
        level.sendParticles(ParticleTypes.SPLASH, pos.getX() + 0.5, pos.getY() + 0.95, pos.getZ() + 0.5, 6, 0.15, 0.05, 0.15, 0.05);
    }
}
