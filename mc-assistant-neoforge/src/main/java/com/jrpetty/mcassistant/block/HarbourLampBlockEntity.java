package com.jrpetty.mcassistant.block;

import com.jrpetty.mcassistant.item.HarbourItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** [harbour] The lens's block entity: nothing kept; it is there for the beam to be drawn, and the gulls by day. */
public class HarbourLampBlockEntity extends BlockEntity {

    public HarbourLampBlockEntity(BlockPos pos, BlockState state) {
        super(HarbourItems.LAMP_BE.get(), pos, state);
    }

    /** Is the beam turning now: from dusk to dawn, or in the rain? */
    public static boolean shining(Level level) {
        long t = level.getDayTime() % 24000L;
        return t >= 12300L && t < 23700L || level.isRaining();
    }

    public static void clientTick(Level level, BlockPos pos, BlockState state, HarbourLampBlockEntity be) {
        ParticleOptions gull = HarbourItems.gull();
        if (gull != null && !shining(level) && level.random.nextInt(500) == 0) {
            level.addParticle(gull, pos.getX() + 0.5 + level.random.nextGaussian() * 8, pos.getY() + 2 + level.random.nextInt(8),
                pos.getZ() + 0.5 + level.random.nextGaussian() * 8, 0, 0, 0);
        }
    }
}
