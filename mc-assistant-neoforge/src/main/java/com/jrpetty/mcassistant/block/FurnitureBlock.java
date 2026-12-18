package com.jrpetty.mcassistant.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BlockItemStateProperties;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * [social] The street furniture's common ground (StreetItems): a piece faces the way it was set down (its front to the one
 * who set it, a bench's sitter looking that way), is made in a wood or a colour that it keeps when picked up, is walked
 * round and not over, and, if it has seats, is sat on: a player by a right-click (entity/Seating, riding the chair's
 * unseen seat as at a dining table), a folk by walking over and sitting down.
 *
 * <p>Shapes and seats are drawn for the piece facing north (its sitter looking north, its back to the south) and turned
 * for the others.
 */
public abstract class FurnitureBlock extends Block {

    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;

    /** A seat on a piece: where the sitter is, within the block (its feet on the seat), and which way it looks. */
    public record Seat(double x, double y, double z, Direction looks) {}

    protected FurnitureBlock(Properties p) {
        super(p);
    }

    /** Does it face a way (a bench, a chair), or look the same all round (a table, a bin)? */
    protected boolean faces() {
        return defaultBlockState().hasProperty(FACING);
    }

    /** Its seats, as it stands (none for most). */
    public List<Seat> seats(BlockState st) {
        return List.of();
    }

    /** Its seats turned to the way it faces: authored facing north. */
    protected static List<Seat> turned(BlockState st, Seat... north) {
        Direction f = st.hasProperty(FACING) ? st.getValue(FACING) : Direction.NORTH;
        List<Seat> out = new ArrayList<>();
        for (Seat s : north) {
            double[] xz = turn(s.x(), s.z(), f);
            out.add(new Seat(xz[0], s.y(), xz[1], turn(s.looks(), f)));
        }
        return out;
    }

    /** A point within the block (0..1), authored facing north, turned to face {@code f}. */
    static double[] turn(double x, double z, Direction f) {
        return switch (f) {
            case EAST -> new double[]{ 1 - z, x };
            case SOUTH -> new double[]{ 1 - x, 1 - z };
            case WEST -> new double[]{ z, 1 - x };
            default -> new double[]{ x, z };
        };
    }

    static Direction turn(Direction d, Direction f) {
        return switch (f) {
            case EAST -> d.getClockWise();
            case SOUTH -> d.getOpposite();
            case WEST -> d.getCounterClockWise();
            default -> d;
        };
    }

    /** Boxes (in sixteenths, x0 y0 z0 x1 y1 z1 each) authored facing north, as a shape for each way it can face. */
    protected static Map<Direction, VoxelShape> shapes(double[]... boxes) {
        Map<Direction, VoxelShape> out = new EnumMap<>(Direction.class);
        for (Direction f : Direction.Plane.HORIZONTAL) {
            VoxelShape s = Shapes.empty();
            for (double[] b : boxes) {
                double[] a = turn(b[0] / 16.0, b[2] / 16.0, f), c = turn(b[3] / 16.0, b[5] / 16.0, f);
                s = Shapes.or(s, Shapes.box(Math.min(a[0], c[0]), b[1] / 16.0, Math.min(a[1], c[1]),
                    Math.max(a[0], c[0]), b[4] / 16.0, Math.max(a[1], c[1])));
            }
            out.put(f, s.optimize());
        }
        return out;
    }

    protected static Direction facing(BlockState st) {
        return st.hasProperty(FACING) ? st.getValue(FACING) : Direction.NORTH;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        BlockState st = defaultBlockState();
        if (faces()) st = st.setValue(FACING, ctx.getHorizontalDirection().getOpposite());
        return st;
    }

    @Override
    protected BlockState rotate(BlockState st, Rotation rot) {
        return faces() ? st.setValue(FACING, rot.rotate(st.getValue(FACING))) : st;
    }

    @Override
    protected BlockState mirror(BlockState st, Mirror mirror) {
        return faces() ? st.rotate(mirror.getRotation(st.getValue(FACING))) : st;
    }

    /** Walked round, not over: a folk's path goes by a bench, not up onto it. */
    @Override
    protected boolean isPathfindable(BlockState st, PathComputationType type) {
        return false;
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState st, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return getShape(st, level, pos, ctx);
    }

    /** Picked up (or picked in creative) in its wood and colour. */
    @Override
    public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState st) {
        return stackOf(this, st);
    }

    /** One of this piece as it stands: its wood and colour on it (the plain oak or white one bare, so they stack). */
    public static ItemStack stackOf(Block block, BlockState st) {
        ItemStack s = new ItemStack(block);
        BlockItemStateProperties p = BlockItemStateProperties.EMPTY;
        boolean any = false;
        if (st.hasProperty(Wood.PROPERTY) && st.getValue(Wood.PROPERTY) != Wood.OAK) {
            p = p.with(Wood.PROPERTY, st.getValue(Wood.PROPERTY));
            any = true;
        }
        if (st.hasProperty(ParasolBlock.COLOUR) && st.getValue(ParasolBlock.COLOUR) != net.minecraft.world.item.DyeColor.WHITE) {
            p = p.with(ParasolBlock.COLOUR, st.getValue(ParasolBlock.COLOUR));
            any = true;
        }
        if (any) s.set(DataComponents.BLOCK_STATE, p);
        return s;
    }

    /** A state of this piece in this wood (if it has one). */
    public BlockState inWood(Wood w) {
        BlockState st = defaultBlockState();
        return st.hasProperty(Wood.PROPERTY) ? st.setValue(Wood.PROPERTY, w) : st;
    }

    /** The value of a property on a stack's state, or the default. */
    public static <T extends Comparable<T>> T on(ItemStack s, Property<T> prop, T dflt) {
        BlockItemStateProperties p = s.getOrDefault(DataComponents.BLOCK_STATE, BlockItemStateProperties.EMPTY);
        T v = p.get(prop);
        return v == null ? dflt : v;
    }

    /** A right-click: sat down on the nearest free seat of it (entity/Seating), if it has any. */
    @Override
    protected InteractionResult useWithoutItem(BlockState st, Level level, BlockPos pos, Player p, BlockHitResult hit) {
        if (seats(st).isEmpty() || p.isShiftKeyDown()) return InteractionResult.PASS;
        if (!(level instanceof ServerLevel server)) return InteractionResult.SUCCESS;
        Vec3 h = hit.getLocation();
        return com.jrpetty.mcassistant.entity.Seating.playerSits(server, p, pos, st, h) ? InteractionResult.CONSUME : InteractionResult.PASS;
    }
}
