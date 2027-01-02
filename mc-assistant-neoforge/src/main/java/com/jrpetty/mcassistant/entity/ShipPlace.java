package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.block.MastheadBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.Clearable;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * [harbour] A ship's plan (ShipDesign) set down in the world and taken up again: where each of her blocks goes for her
 * origin (the place of her a=0, b=0 at the waterline) and heading (the way her bow points), the blocks set without a ripple
 * to their neighbours (so no water runs into her hold while she is being drawn, and nothing she is made of drops), what is in
 * her chests and barrels kept as she goes (her cargo is the blocks' own), and the sea put back where she lay.
 *
 * <p>Water: everything of her at or under the water's level goes back to still water when she leaves, everything above to
 * air, and she is only set down where every block she will fill is open water or air (Ships checks it first). Her hull is
 * whole below the waterline, so the air in her hold stays dry.
 */
public final class ShipPlace {

    private ShipPlace() {}

    /** Set as a hand would, but no neighbour is told (no flow, no rail popping off) and nothing drops. */
    public static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;

    /** The turn from her own frame (bow east) to this heading. */
    public static Rotation rotation(Direction bow) {
        return switch (bow) {
            case SOUTH -> Rotation.CLOCKWISE_90;
            case WEST -> Rotation.CLOCKWISE_180;
            case NORTH -> Rotation.COUNTERCLOCKWISE_90;
            default -> Rotation.NONE;
        };
    }

    /** Her frame's (a, b) turned to the world's (dx, dz) for this heading. */
    public static int[] turn(Direction bow, int a, int b) {
        return switch (bow) {
            case SOUTH -> new int[]{ -b, a };
            case WEST -> new int[]{ -a, -b };
            case NORTH -> new int[]{ b, -a };
            default -> new int[]{ a, b };
        };
    }

    /** The same for a point (her frame, in blocks, measured from her origin block's corner). */
    public static Vec3 turn(Direction bow, double a, double y, double b) {
        // About the origin block's middle, so a quarter turn keeps every block on the grid.
        double u = a - 0.5, v = b - 0.5;
        double x, z;
        switch (bow) {
            case SOUTH -> { x = -v; z = u; }
            case WEST -> { x = -u; z = -v; }
            case NORTH -> { x = v; z = -u; }
            default -> { x = u; z = v; }
        }
        return new Vec3(x + 0.5, y, z + 0.5);
    }

    /** Where in the world her block (a, b, y) is. */
    public static BlockPos at(BlockPos origin, Direction bow, int a, int b, int y) {
        int[] d = turn(bow, a, b);
        return origin.offset(d[0], y, d[1]);
    }

    /** Every place she fills (her air included). */
    public static List<BlockPos> places(ShipDesign.Plan plan, BlockPos origin, Direction bow) {
        List<BlockPos> out = new ArrayList<>(plan.cells.size());
        for (ShipDesign.Cell c : plan.cells) out.add(at(origin, bow, c.a(), c.b(), c.y()));
        return out;
    }

    /** All her ground loaded? */
    public static boolean loaded(ServerLevel level, ShipDesign.Plan plan, BlockPos origin, Direction bow) {
        for (int a = plan.minA; a <= plan.maxA + 15; a += 15) {
            for (int b = plan.minB; b <= plan.maxB + 15; b += 15) {
                BlockPos p = at(origin, bow, Math.min(a, plan.maxA), Math.min(b, plan.maxB), 0);
                if (!Arrived.here(level, p.getX() >> 4, p.getZ() >> 4)) return false;
            }
        }
        return true;
    }

    /** May this place take a block of her: open water at or under the water's level, open air above it (or her own block)? */
    public static boolean open(ServerLevel level, BlockPos p, int surface) {
        BlockState st = level.getBlockState(p);
        if (p.getY() <= surface) {
            return st.is(Blocks.WATER) || st.is(Blocks.SEAGRASS) || st.is(Blocks.TALL_SEAGRASS) || st.is(Blocks.KELP)
                || st.is(Blocks.KELP_PLANT) || st.is(Blocks.BUBBLE_COLUMN) || st.isAir();
        }
        return st.isAir() || st.canBeReplaced() && st.getFluidState().isEmpty() && !st.is(BlockTags.SNOW);
    }

    /** What is in the way of setting her down here (a place that is not open water or air), or null if nothing. */
    @Nullable
    public static BlockPos blocked(ServerLevel level, ShipDesign.Plan plan, BlockPos origin, Direction bow, int surface) {
        for (ShipDesign.Cell c : plan.cells) {
            BlockPos p = at(origin, bow, c.a(), c.b(), c.y());
            if (!open(level, p, surface)) return p;
        }
        return null;
    }

    /** Somebody (not riding her) standing where she would be set down? */
    @Nullable
    public static Entity inTheWay(ServerLevel level, ShipDesign.Plan plan, BlockPos origin, Direction bow, @Nullable Entity ship) {
        AABB box = box(plan, origin, bow);
        for (Entity e : level.getEntities((Entity) null, box, x -> !(x instanceof ItemEntity) && !(x instanceof ExperienceOrb) && x != ship
                && (ship == null || x.getRootVehicle() != ship) && !(x instanceof ShipEntity))) {
            for (ShipDesign.Cell c : plan.cells) {
                if (c.role() == ShipDesign.Role.AIR) continue;
                if (e.getBoundingBox().intersects(new AABB(at(origin, bow, c.a(), c.b(), c.y())))) return e;
            }
        }
        return null;
    }

    /** The box she fills. */
    public static AABB box(ShipDesign.Plan plan, BlockPos origin, Direction bow) {
        BlockPos p0 = at(origin, bow, plan.minA, plan.minB, plan.minY), p1 = at(origin, bow, plan.maxA, plan.maxB, plan.maxY);
        return new AABB(Vec3.atLowerCornerOf(p0), Vec3.atLowerCornerOf(p1)).inflate(0.5).move(0.5, 0.5, 0.5).inflate(0.5);
    }

    /**
     * Set her down: every block of her from the keel up, turned to her heading, then what was in her chests and barrels
     * (by her block's place in her frame), then her rigging made fast at the mastheads. {@code only} limits it to so many of
     * her blocks in order (the yard's work, a piece at a time); -1 for all of her.
     */
    public static int place(ServerLevel level, ShipDesign.Plan plan, BlockPos origin, Direction bow, @Nullable Map<Long, CompoundTag> stowed,
                            int from, int only) {
        Rotation rot = rotation(bow);
        int n = 0;
        List<ShipDesign.Cell> cells = plan.cells;
        int end = only < 0 ? cells.size() : Math.min(cells.size(), from + only);
        for (int i = from; i < end; i++) {
            ShipDesign.Cell c = cells.get(i);
            BlockPos p = at(origin, bow, c.a(), c.b(), c.y());
            BlockState st = c.state().rotate(rot);
            if (st.hasProperty(BlockStateProperties.WATERLOGGED)) st = st.setValue(BlockStateProperties.WATERLOGGED, false);
            BlockState was = level.getBlockState(p);
            if (was.getBlock() == st.getBlock() && was.equals(st)) {
                n++;
                continue;
            }
            if (level.getBlockEntity(p) instanceof Clearable cl) cl.clearContent();
            level.setBlock(p, st, FLAGS);
            n++;
        }
        if (stowed != null) {
            for (Map.Entry<Long, CompoundTag> e : stowed.entrySet()) {
                int[] k = ShipDesign.unpack(e.getKey());
                BlockPos p = at(origin, bow, k[0], k[1], k[2]);
                BlockEntity be = level.getBlockEntity(p);
                if (be != null) {
                    be.loadWithComponents(e.getValue(), level.registryAccess());
                    be.setChanged();
                }
            }
        }
        if (end >= cells.size()) rig(level, plan, origin, bow);
        return n;
    }

    /** Her ropes made fast at each masthead, turned to her heading. */
    public static void rig(ServerLevel level, ShipDesign.Plan plan, BlockPos origin, Direction bow) {
        for (Map.Entry<Long, List<ShipDesign.Rope>> e : plan.ropes.entrySet()) {
            int[] k = ShipDesign.unpack(e.getKey());
            BlockPos head = at(origin, bow, k[0], k[1], k[2]);
            if (!(level.getBlockEntity(head) instanceof MastheadBlockEntity mh)) continue;
            int[] out = new int[e.getValue().size() * MastheadBlockEntity.STRIDE];
            int i = 0;
            for (ShipDesign.Rope r : e.getValue()) {
                Vec3 p0 = turn(bow, r.a0(), r.y0(), r.b0()).add(origin.getX() - head.getX(), origin.getY() - head.getY(), origin.getZ() - head.getZ());
                Vec3 p1 = turn(bow, r.a1(), r.y1(), r.b1()).add(origin.getX() - head.getX(), origin.getY() - head.getY(), origin.getZ() - head.getZ());
                out[i++] = (int) Math.round(p0.x * 100);
                out[i++] = (int) Math.round(p0.y * 100);
                out[i++] = (int) Math.round(p0.z * 100);
                out[i++] = (int) Math.round(p1.x * 100);
                out[i++] = (int) Math.round(p1.y * 100);
                out[i++] = (int) Math.round(p1.z * 100);
                out[i++] = r.ratlines() ? 1 : 0;
            }
            mh.setRopes(out);
        }
    }

    /** What is in her chests, barrels and other keeping blocks now, by her block's place in her frame (the contents left in place). */
    public static Map<Long, CompoundTag> stowed(ServerLevel level, ShipDesign.Plan plan, BlockPos origin, Direction bow) {
        Map<Long, CompoundTag> out = new HashMap<>();
        for (ShipDesign.Cell c : plan.cells) {
            if (c.role() == ShipDesign.Role.AIR) continue;
            BlockPos p = at(origin, bow, c.a(), c.b(), c.y());
            BlockEntity be = level.getBlockEntity(p);
            if (be instanceof net.minecraft.world.Container) out.put(c.key(), be.saveWithoutMetadata(level.registryAccess()));
        }
        return out;
    }

    /**
     * Take her up off the water: what was in her kept (returned), then every place she filled given back to the sea (at or
     * under {@code surface}) or the air, from her mastheads down. Places that are no longer hers (a player broke a block and
     * set his own) are left alone above the water, and made sea below it only if they were hers.
     */
    public static Map<Long, CompoundTag> remove(ServerLevel level, ShipDesign.Plan plan, BlockPos origin, Direction bow, int surface) {
        Map<Long, CompoundTag> kept = stowed(level, plan, origin, bow);
        List<ShipDesign.Cell> order = new ArrayList<>(plan.cells);
        order.sort((x, y) -> Integer.compare(y.y(), x.y()));
        for (ShipDesign.Cell c : order) {
            BlockPos p = at(origin, bow, c.a(), c.b(), c.y());
            if (level.getBlockEntity(p) instanceof Clearable cl) cl.clearContent();
            if (level.getBlockEntity(p) instanceof MastheadBlockEntity mh) {
                mh.setRopes(new int[0]);                                   // her rigging cast off with her
                level.removeBlockEntity(p);
            }
            BlockState now = level.getBlockState(p);
            BlockState back = p.getY() <= surface ? Blocks.WATER.defaultBlockState() : Blocks.AIR.defaultBlockState();
            if (now.equals(back)) continue;
            boolean hers = c.role() == ShipDesign.Role.AIR ? now.isAir() || now.is(Blocks.WATER) || now.getBlock() == c.state().getBlock()
                : now.getBlock() == c.state().getBlock() || now.isAir();
            if (!hers && p.getY() > surface) continue;
            level.setBlock(p, back, FLAGS);
        }
        return kept;
    }

    /** How many of her solid blocks stand where they should (the tests, and the yard's progress). */
    public static int standing(ServerLevel level, ShipDesign.Plan plan, BlockPos origin, Direction bow) {
        int n = 0;
        for (ShipDesign.Cell c : plan.cells) {
            if (c.role() == ShipDesign.Role.AIR) continue;
            if (level.getBlockState(at(origin, bow, c.a(), c.b(), c.y())).getBlock() == c.state().getBlock()) n++;
        }
        return n;
    }

    /** Is any of her air under the waterline wet (the sea got into her)? The first wet place, or null. */
    @Nullable
    public static BlockPos leak(ServerLevel level, ShipDesign.Plan plan, BlockPos origin, Direction bow, int surface) {
        for (ShipDesign.Cell c : plan.cells) {
            if (c.role() != ShipDesign.Role.AIR) continue;
            BlockPos p = at(origin, bow, c.a(), c.b(), c.y());
            if (p.getY() <= surface && !level.getFluidState(p).isEmpty()) return p;
        }
        return null;
    }
}
