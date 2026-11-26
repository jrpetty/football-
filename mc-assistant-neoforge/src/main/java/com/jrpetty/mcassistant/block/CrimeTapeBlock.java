package com.jrpetty.mcassistant.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.EntityCollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * [detective] Crime scene tape: a yellow-and-black band strung between stakes, joining up with the next length as a pane
 * does. The watch strings it round a scene (Casework) and takes it down when the scene is cleaned up; anybody can make
 * it. Folk keep outside it (it is in their way, as a fence is); a player ducks under it.
 */
public class CrimeTapeBlock extends IronBarsBlock {

    public CrimeTapeBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        if (context instanceof EntityCollisionContext e && e.getEntity() instanceof Player) return Shapes.empty();
        return super.getCollisionShape(state, level, pos, context);
    }
}
