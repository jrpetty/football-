package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.block.GoalNetBlock;
import com.jrpetty.mcassistant.block.GolfHoleBlock;
import com.jrpetty.mcassistant.block.HoopBlock;
import com.jrpetty.mcassistant.sport.BallPhysics;
import com.jrpetty.mcassistant.sport.BallPhysics.Surface;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * [sports6] The game's world as a ball sees it (BallPhysics.World): every block's own shape near it, and what it is made
 * of. A fence, a wall or iron bars by the shape you see (their taller collision is only there to stop a jump); a hoop
 * (HoopBlock) by its board, its rim (a ring) and its net (a soft hold under the rim); a golf hole by its cup. The lie of
 * the land from the tops of the columns, the water, and the wind out under the sky (Wind: the way it blows and how hard).
 *
 * <p>The surfaces: grass is turf, and rough where the grass grows long on it; moss (the green, the cup's own block) the
 * green; sand the bunker; earth and paths; planks and logs wood; smooth stone, concrete, polished stone and terracotta a
 * hard court; iron, glass, wool and leaves, snow and ice their own; a goal's net the net.
 */
public final class BallWorld implements BallPhysics.World {

    private final Level level;
    private final BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
    /** Most blocks a side of the region looked at in a tick (a hard-struck golf ball's tick and its margin). */
    private static final int MOST = 14;

    /** [shot443] How much of the wind gets to the ball: all of it out on a pitch or a links, little on a court down among the houses. */
    private final double open;

    public BallWorld(Level level) { this(level, 1.0); }

    BallWorld(Level level, double open) {
        this.level = level;
        this.open = open;
    }

    @Override
    public void shapes(double minX, double minY, double minZ, double maxX, double maxY, double maxZ, BallPhysics.Shapes out) {
        int x0 = Mth.floor(minX), y0 = Mth.floor(minY), z0 = Mth.floor(minZ);
        int x1 = Math.min(x0 + MOST, Mth.floor(maxX)), y1 = Math.min(y0 + MOST, Mth.floor(maxY)), z1 = Math.min(z0 + MOST, Mth.floor(maxZ));
        for (int x = x0; x <= x1; x++) {
            for (int z = z0; z <= z1; z++) {
                for (int y = y0; y <= y1; y++) {
                    at.set(x, y, z);
                    BlockState st = level.getBlockState(at);
                    if (st.isAir()) continue;
                    if (st.getBlock() instanceof HoopBlock) {
                        HoopBlock.shapes(st, at, out);
                        continue;
                    }
                    VoxelShape shape = thin(st) ? st.getShape(level, at) : st.getCollisionShape(level, at);
                    if (shape.isEmpty()) continue;
                    Surface s = surface(st, x, y, z);
                    final int bx = x, by = y, bz = z;
                    shape.forAllBoxes((a, b, c, d, e, f) -> out.box(bx + a, by + b, bz + c, bx + d, by + e, bz + f, s));
                }
            }
        }
    }

    /** A fence, a wall, bars or a gate: met by the shape that is drawn. */
    static boolean thin(BlockState st) {
        return st.getBlock() instanceof FenceBlock || st.getBlock() instanceof WallBlock || st.getBlock() instanceof IronBarsBlock
            || st.getBlock() instanceof FenceGateBlock;
    }

    /** What this block is to a ball. */
    public Surface surface(BlockState st, int x, int y, int z) {
        if (st.getBlock() instanceof GoalNetBlock) return Surface.NET;
        if (st.is(Blocks.MOSS_BLOCK) && Golf.fairwayAt(x, z)) return Surface.TURF;   // [sportfix] a fairway's mown band, not a green
        if (st.getBlock() instanceof GolfHoleBlock || st.is(Blocks.MOSS_BLOCK) || st.is(Blocks.MOSS_CARPET)) return Surface.GREEN;
        if (st.is(Blocks.GRASS_BLOCK)) {
            if (Golf.greenAt(x, z)) return Surface.GREEN;               // a course's green of mown grass
            BlockState over = level.getBlockState(new BlockPos(x, y + 1, z));
            return over.is(Blocks.SHORT_GRASS) || over.is(Blocks.TALL_GRASS) || over.is(Blocks.FERN) || over.is(Blocks.LARGE_FERN)
                ? Surface.ROUGH : Surface.TURF;
        }
        return surfaceOf(st);
    }

    /** What a block is made of, as a ball meets it (no neighbours looked at). */
    public static Surface surfaceOf(BlockState st) {
        if (st.is(BlockTags.SAND) || st.is(Blocks.SUSPICIOUS_SAND)) return Surface.SAND;
        if (st.is(BlockTags.DIRT) || st.is(Blocks.DIRT_PATH) || st.is(Blocks.FARMLAND) || st.is(Blocks.GRAVEL) || st.is(Blocks.CLAY)) return Surface.EARTH;
        if (st.is(BlockTags.PLANKS) || st.is(BlockTags.LOGS) || st.is(BlockTags.WOODEN_SLABS) || st.is(BlockTags.WOODEN_STAIRS)
            || st.is(BlockTags.WOODEN_FENCES) || st.is(BlockTags.FENCE_GATES) || st.is(BlockTags.WOODEN_DOORS) || st.is(BlockTags.WOODEN_TRAPDOORS)) return Surface.WOOD;
        if (st.is(BlockTags.WOOL) || st.is(BlockTags.WOOL_CARPETS) || st.is(Blocks.HAY_BLOCK) || st.is(BlockTags.LEAVES)) return Surface.SOFT;
        if (st.is(Blocks.SNOW) || st.is(Blocks.SNOW_BLOCK) || st.is(Blocks.POWDER_SNOW)) return Surface.SNOW;
        if (st.is(BlockTags.ICE)) return Surface.ICE;
        if (st.is(Blocks.IRON_BARS) || st.is(Blocks.IRON_BLOCK) || st.is(BlockTags.ANVIL) || st.is(Blocks.CHAIN) || st.is(Blocks.CAULDRON)
            || st.is(Blocks.HOPPER) || st.is(Blocks.IRON_DOOR) || st.is(Blocks.IRON_TRAPDOOR)) return Surface.METAL;
        if (st.is(net.neoforged.neoforge.common.Tags.Blocks.GLASS_BLOCKS) || st.is(net.neoforged.neoforge.common.Tags.Blocks.GLASS_PANES)) return Surface.GLASS;
        if (st.is(BlockTags.TERRACOTTA) || st.is(Blocks.SMOOTH_STONE) || st.is(Blocks.SMOOTH_STONE_SLAB) || st.is(Blocks.SMOOTH_QUARTZ)
            || st.is(Blocks.POLISHED_ANDESITE) || st.is(Blocks.POLISHED_DIORITE) || st.is(Blocks.POLISHED_GRANITE)
            || st.is(Blocks.POLISHED_DEEPSLATE) || st.is(Blocks.POLISHED_BLACKSTONE) || st.is(Blocks.QUARTZ_BLOCK)
            || net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(st.getBlock()).getPath().endsWith("_concrete")) return Surface.COURT;
        if (st.is(Blocks.GRASS_BLOCK)) return Surface.TURF;
        return Surface.STONE;
    }

    @Override
    public double top(int bx, int bz, double nearY) {
        int from = Mth.floor(nearY + 0.6), to = Mth.floor(nearY) - 2;
        for (int y = from; y >= to; y--) {
            at.set(bx, y, bz);
            BlockState st = level.getBlockState(at);
            if (st.isAir() || thin(st)) continue;
            VoxelShape shape = st.getCollisionShape(level, at);
            if (shape.isEmpty()) continue;
            double top = y + shape.max(net.minecraft.core.Direction.Axis.Y);
            if (top <= nearY + 0.6) return top;
        }
        return Double.NaN;
    }

    @Override
    public boolean water(double x, double y, double z) {
        at.set(Mth.floor(x), Mth.floor(y), Mth.floor(z));
        FluidState f = level.getFluidState(at);
        return f.is(FluidTags.WATER) && y < at.getY() + f.getHeight(level, at);
    }

    @Override
    public void wind(double x, double y, double z, double[] out) {
        at.set(Mth.floor(x), Mth.floor(y), Mth.floor(z));
        if (!level.canSeeSky(at)) {
            out[0] = 0; out[1] = 0; out[2] = 0;
            return;
        }
        double toward = Math.toRadians(Wind.toward(level)), speed = 0.12 * Wind.strength(level) * open;
        out[0] = Math.cos(toward) * speed;
        out[1] = 0;
        out[2] = Math.sin(toward) * speed;
    }
}
