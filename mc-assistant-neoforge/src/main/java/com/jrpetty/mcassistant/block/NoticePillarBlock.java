package com.jrpetty.mcassistant.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.Map;

/**
 * [social] The notice pillar: a round column pasted over with bills under a green cap, two blocks tall. What is on it is
 * the town's own: the market day, the next match, the fair, the vacancies, what the gazette said (entity/StreetAmenities
 * reads them off the town's books). Read with a right-click; folk out walking stop and read it too.
 */
public class NoticePillarBlock extends FurnitureBlock {

    private static final Map<Direction, VoxelShape> SHAPES = shapes(new double[]{ 3, 0, 3, 13, 24, 13 });

    public NoticePillarBlock(Properties p) {
        super(p);
    }

    @Override
    protected VoxelShape getShape(BlockState st, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return SHAPES.get(Direction.NORTH);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState st, Level level, BlockPos pos, Player p, BlockHitResult hit) {
        if (level instanceof ServerLevel server) {
            for (String line : com.jrpetty.mcassistant.entity.StreetAmenities.notices(server, pos)) p.sendSystemMessage(Component.literal(line));
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
