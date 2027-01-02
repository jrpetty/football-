package com.jrpetty.mcassistant.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * [sports6] A golf hole: a block of the green with the cup sunk in its middle, three-eighths of a block across and a
 * quarter deep, lined with tin. It is the green to walk on and to roll over, and the cup is a real hole in it (its shape
 * is the block less the cup): a ball rolling slowly enough over it drops in, a ball too quick rides the lip or hops it,
 * one off line catches the edge and spins out (BallPhysics: the cup's edges are boxes like any other). A flag
 * (GolfFlagBlock) stands over it. A ball lying in the cup is holed (entity/Golf).
 */
public class GolfHoleBlock extends Block {

    /** The cup: half its width, and its depth (blocks). */
    public static final double CUP = 3.0 / 16.0, DEPTH = 4.0 / 16.0;
    private static final VoxelShape SHAPE = Shapes.join(Shapes.block(), Block.box(5, 12, 5, 11, 16, 11), BooleanOp.ONLY_FIRST);

    public GolfHoleBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return SHAPE;
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return SHAPE;
    }

    /** The bottom of the cup's middle, in the world. */
    public static Vec3 cup(BlockPos pos) {
        return new Vec3(pos.getX() + 0.5, pos.getY() + 1.0 - DEPTH, pos.getZ() + 0.5);
    }

    /** Is a ball's centre down in this cup (below the lip, inside it)? */
    public static boolean inCup(BlockPos pos, Vec3 centre, double radius) {
        double dx = centre.x - (pos.getX() + 0.5), dz = centre.z - (pos.getZ() + 0.5);
        return Math.abs(dx) < CUP && Math.abs(dz) < CUP && centre.y < pos.getY() + 1.0 - radius * 0.4 && centre.y > pos.getY() + 1.0 - DEPTH - 0.05;
    }
}
