package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.entity.goal.Blueprints;
import com.jrpetty.mcassistant.entity.goal.BuildGoal;
import com.jrpetty.mcassistant.village.Ledger;
import com.jrpetty.mcassistant.village.TownPlan;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * [paths] The town's footways: where a folk can walk, and what stands in its way.
 *
 * <p>The ground a folk can walk to from a place ({@link #reach}) is worked out the way a folk walks it: two blocks of room
 * to stand in, something under its feet, a block up at a time (a jump) and no more than three down, through any wooden door
 * or gate (a folk opens them) and up a ladder. It is the measure the town's doors are held to (WayAudit: every door reached
 * from the heart) and it is cheap enough to work out on a command, though never on a tick.
 *
 * <p>A building's ground (its footing, and its whole reach with the eaves) is worked out from its drawing and the way it
 * faces ({@link #footprint}), so the lots can be kept apart (Layout) and a block in a street told from a block in a wall.
 */
public final class Footways {

    private Footways() {}

    /** The paths work live (the lots kept apart, the paths to doors laid, the stuck spots mended); off only for the tests'
     *  look at a town grown without it. */
    private static volatile boolean live = true;

    public static boolean live() {
        return live;
    }

    public static void liveForTests(boolean on) {
        live = on;
    }

    /** The furthest a folk drops without thinking twice (AssistantEntity.CAREFUL_DROP). */
    public static final int DROP = 3;

    // ------------------------------------------------------------------ standing and walking

    /** Can a folk be in this block: nothing in it to bump into (or a wooden door or a gate, which it opens), and no lava. */
    public static boolean passable(Level level, BlockPos p) {
        BlockState st = level.getBlockState(p);
        if (st.getFluidState().is(FluidTags.LAVA)) return false;
        if (st.getBlock() instanceof DoorBlock) return st.is(BlockTags.WOODEN_DOORS) || st.getValue(DoorBlock.OPEN);
        if (st.getBlock() instanceof FenceGateBlock) return true;
        VoxelShape shape = st.getCollisionShape(level, p);
        return shape.isEmpty() || shape.max(Direction.Axis.Y) <= 0.1875;   // a carpet, a little snow
    }

    /** Is something under this place to stand on (not a fence's or a wall's top, which a folk cannot get onto)? */
    public static boolean floor(Level level, BlockPos below) {
        BlockState st = level.getBlockState(below);
        VoxelShape shape = st.getCollisionShape(level, below);
        if (shape.isEmpty()) return false;
        return shape.max(Direction.Axis.Y) <= 1.0;
    }

    private static boolean wet(Level level, BlockPos p) {
        return level.getFluidState(p).is(FluidTags.WATER);
    }

    private static boolean climbable(Level level, BlockPos p) {
        return level.getBlockState(p).is(BlockTags.CLIMBABLE);
    }

    /** Can a folk stand here, its feet in this block: room for it, and a floor (or water to swim in, or a ladder to hold). */
    public static boolean standable(Level level, BlockPos feet) {
        if (!passable(level, feet) || !passable(level, feet.above())) return false;
        return floor(level, feet.below()) || wet(level, feet) || climbable(level, feet);
    }

    /** The place nearest this one, up to {@code up} above and {@code down} below, where a folk could stand; null if none. */
    @Nullable
    public static BlockPos standNear(Level level, BlockPos p, int up, int down) {
        for (int d = 0; d <= Math.max(up, down); d++) {
            if (d <= down && standable(level, p.below(d))) return p.below(d);
            if (d > 0 && d <= up && standable(level, p.above(d))) return p.above(d);
        }
        return null;
    }

    /**
     * Every place a folk can walk to from {@code from} (feet blocks, as BlockPos.asLong), within {@code radius} of it
     * across and {@code depth} up or down, at most {@code most} places. Walked as a folk walks: to the four sides a
     * block up (with room over its head to jump), on the level, or down as far as {@link #DROP}; up and down a ladder.
     */
    public static LongOpenHashSet reach(Level level, BlockPos from, int radius, int depth, int most) {
        LongOpenHashSet seen = new LongOpenHashSet();
        BlockPos start = standNear(level, from, 3, 4);
        if (start == null) return seen;
        LongArrayFIFOQueue queue = new LongArrayFIFOQueue();
        seen.add(start.asLong());
        queue.enqueue(start.asLong());
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        int x0 = start.getX(), z0 = start.getZ(), y0 = start.getY();
        while (!queue.isEmpty() && seen.size() < most) {
            long at = queue.dequeueLong();
            int x = BlockPos.getX(at), y = BlockPos.getY(at), z = BlockPos.getZ(at);
            BlockPos here = new BlockPos(x, y, z);
            // Up and down a ladder.
            if (climbable(level, here) || climbable(level, here.above())) {
                BlockPos up = here.above();
                if (passable(level, up.above()) && standable(level, up)) visit(seen, queue, up);
            }
            if (climbable(level, here.below()) && standable(level, here.below())) visit(seen, queue, here.below());
            boolean jump = passable(level, here.above(2));
            for (Direction d : Direction.Plane.HORIZONTAL) {
                int nx = x + d.getStepX(), nz = z + d.getStepZ();
                if (Math.abs(nx - x0) > radius || Math.abs(nz - z0) > radius) continue;
                // A block up, with room to jump.
                if (jump && Math.abs(y + 1 - y0) <= depth) {
                    m.set(nx, y + 1, nz);
                    if (standable(level, m)) visit(seen, queue, m.immutable());
                }
                // Level, or down: the way off this block clear, then a fall to the first floor.
                m.set(nx, y, nz);
                if (!passable(level, m) || !passable(level, m.above())) continue;
                for (int ny = y; ny >= y - DROP && Math.abs(ny - y0) <= depth; ny--) {
                    m.set(nx, ny, nz);
                    if (!passable(level, m)) break;
                    if (floor(level, m.below()) || wet(level, m) || climbable(level, m)) {
                        if (passable(level, m.above())) visit(seen, queue, m.immutable());
                        break;
                    }
                }
            }
        }
        return seen;
    }

    private static void visit(LongOpenHashSet seen, LongArrayFIFOQueue queue, BlockPos p) {
        long k = p.asLong();
        if (seen.add(k)) queue.enqueue(k);
    }

    // ------------------------------------------------------------------ the ground a building stands on

    /** A building's ground, as {minX, maxX, minZ, maxZ} in the world: its footing ({@code eaves} false) or all of it. */
    public static int[] footprint(Ledger.Building b, boolean eaves) {
        return footprint(b.structure(), b.anchor(), b.facing(), eaves);
    }

    /** As above, for a building of this kind with its middle here and its back toward {@code back}. */
    public static int[] footprint(String structure, BlockPos anchor, Direction back, boolean eaves) {
        // [house34b] A drawing's own extent: one drawn an even number across runs a block further right than left.
        if (Blueprints.has(structure)) {
            try {
                return BuildGoal.box(structure, anchor, back, eaves);
            } catch (RuntimeException e) {
                // a drawing that will not read: as below
            }
        }
        int[] h = half(structure, eaves);
        boolean turned = back.getAxis() == Direction.Axis.X;
        int hx = turned ? h[1] : h[0], hz = turned ? h[0] : h[1];
        return new int[]{ anchor.getX() - hx, anchor.getX() + hx, anchor.getZ() - hz, anchor.getZ() + hz };
    }

    /** Each drawing's half width and depth, footing and eaves ({width, depth, eaves width, eaves depth}), worked out once:
     *  a drawing's cells are thousands, and the lots are weighed against every building in town. */
    private static final Map<String, int[]> HALVES = new java.util.concurrent.ConcurrentHashMap<>();

    /** A building's half width and depth: its footing, or all of it with the eaves. */
    private static int[] half(String structure, boolean eaves) {
        int[] h = HALVES.computeIfAbsent(structure, s -> {
            try {
                if (!Blueprints.has(s)) {
                    int[] f = BuildGoal.footprint(s);
                    return new int[]{ f[0], f[1], f[0], f[1] };
                }
                int[] g = Blueprints.groundHalf(s), f = Blueprints.fullHalf(s);
                return new int[]{ g[0], g[1], f[0], f[1] };
            } catch (RuntimeException e) {
                return new int[]{ 4, 4, 4, 4 };            // a drawing that will not read: a house's ground
            }
        });
        return eaves ? new int[]{ h[2], h[3] } : new int[]{ h[0], h[1] };
    }

    /** How many blocks of open ground lie between two pieces of ground (0: they touch; -1: they overlap). */
    public static int gap(int[] a, int[] b) {
        int gx = Math.max(a[0] - b[1], b[0] - a[1]) - 1;
        int gz = Math.max(a[2] - b[3], b[2] - a[3]) - 1;
        return gx < 0 && gz < 0 ? -1 : Math.max(gx, gz);
    }

    public static boolean inside(int[] r, int x, int z) {
        return x >= r[0] && x <= r[1] && z >= r[2] && z <= r[3];
    }

    /** Is this spot within the ground of any building the town has put up (with its eaves), or one going up? */
    public static boolean builtOn(Villages.Village v, int x, int z) {
        for (Ledger.Building b : Ledger.buildings(v.id())) {
            if (skip(b.structure())) continue;
            if (inside(footprint(b, true), x, z)) return true;
        }
        for (Map.Entry<String, Villages.Site> s : Villages.sitesOf(v.id()).entrySet()) {
            if (skip(s.getKey())) continue;
            if (inside(footprint(s.getKey(), s.getValue().anchor(), s.getValue().facing(), true), x, z)) return true;
        }
        return false;
    }

    /** The open ground kept between any two buildings: a way round each, and light to their windows. */
    public static final int GAP = 1;

    /**
     * Would a building of this kind, its middle here and its back toward {@code back}, crowd one already standing or going
     * up: its ground (eaves and all) overlapping theirs, or touching it with no way between? A lot of the plan is eleven
     * across and most buildings leave a block or two of it, so two neighbours on lots back to back keep a way between them;
     * the few that fill their lots (a villa, a museum, a block of flats) would stand wall to wall with another such, and go
     * to another lot instead.
     */
    public static boolean crowds(UUID village, String project, int x, int z, Direction back) {
        return crowds(village, project, x, z, back, HomeSites.begun(village));
    }

    /** The same, the ground of what was begun before a restart in hand (a look over many lots reads it once). */
    static boolean crowds(UUID village, String project, int x, int z, Direction back, Map<String, Villages.Site> begun) {
        if (!live) return false;
        int[] mine = footprint(project, new BlockPos(x, 0, z), back, true);
        for (Map.Entry<String, Villages.Site> s : begun.entrySet()) {     // [homes97]
            if (skip(s.getKey()) || s.getKey().equals(project)) continue;
            if (gap(mine, footprint(s.getKey(), s.getValue().anchor(), s.getValue().facing(), true)) < GAP) return true;
        }
        for (Ledger.Building b : Ledger.buildings(village)) {
            if (skip(b.structure())) continue;
            if (gap(mine, footprint(b, true)) < GAP) return true;
        }
        for (Map.Entry<String, Villages.Site> s : Villages.sitesOf(village).entrySet()) {
            if (skip(s.getKey()) || s.getKey().equals(project)) continue;
            if (gap(mine, footprint(s.getKey(), s.getValue().anchor(), s.getValue().facing(), true)) < GAP) return true;
        }
        return NextTown.built(village, mine, GAP);                          // [next467] nor one of the next town's: a house was set out on its roof
    }

    /** Ground a building of the ledger does not hold to itself: the wall round the square, the storehouse in its shed. */
    static boolean skip(String structure) {
        return structure.equals("fortify") || structure.equals("storehouse") || structure.equals("colony");
    }

    // ------------------------------------------------------------------ the plan's ground

    /** Is this spot (in the world) on one of the town plan's streets, avenues or the ring street? */
    public static boolean street(Villages.Village v, int x, int z) {
        return Layouts.street(v, x - v.centre().getX(), z - v.centre().getZ());
    }

    /** Is this spot (in the world) on the square? */
    public static boolean square(Villages.Village v, int x, int z) {
        return TownPlan.isSquare(x - v.centre().getX(), z - v.centre().getZ());
    }

    /** How far the bell frame's slabs and lamps reach from its middle (BellFrame.pieces: two each side). */
    private static final int BELL_REACH = 2;

    /** The heart's own ground on the square: the founders' camp and the stores, kept as they are. */
    public static final int CAMP = 4;

    /**
     * Is this spot (in the world) on the square's open ground: on the square, but not the camp at its middle, the well's or
     * a monument's place, the bell's frame, the board or the courtyard before it? Nothing is set down there but what the square was laid out
     * for: no bed, no chest, no stall.
     */
    public static boolean squareOpen(Villages.Village v, int x, int z) {
        int dx = x - v.centre().getX(), dz = z - v.centre().getZ();
        if (!TownPlan.isSquare(dx, dz)) return false;
        if (Math.max(Math.abs(dx), Math.abs(dz)) <= CAMP) return false;
        for (TownPlan.Lot s : TownPlan.squareSpots()) {
            if (Math.abs(dx - s.x()) <= s.halfAcross() + 1 && Math.abs(dz - s.z()) <= s.halfDeep() + 1) return false;
        }
        BellFrame.Frame bell = BellFrame.of(v.id());                  // the town bell's frame: its posts, its roof, its lamps
        if (bell != null && Math.abs(x - bell.origin.getX()) <= BELL_REACH && Math.abs(z - bell.origin.getZ()) <= BELL_REACH) return false;
        int[] court = Villages.courtRect(v.id());
        if (court != null && x >= court[0] - 1 && x <= court[1] + 1 && z >= court[2] - 1 && z <= court[3] + 1) return false;
        BlockPos board = VillageBoards.boardOf(v.id());
        Direction f = VillageBoards.facingOf(v.id());
        if (board != null && f != null) {
            BlockPos mid = board.relative(com.jrpetty.mcassistant.block.VillageBoardBlock.right(f), com.jrpetty.mcassistant.block.VillageBoardBlock.WIDE / 2);
            if (Math.abs(x - mid.getX()) <= com.jrpetty.mcassistant.block.VillageBoardBlock.WIDE / 2 + 2
                && Math.abs(z - mid.getZ()) <= com.jrpetty.mcassistant.block.VillageBoardBlock.WIDE / 2 + 2) return false;
        }
        return !builtOn(v, x, z);
    }

    /**
     * A stray block the town may take out of a way: loose stuff anywhere (the ground the world made, sand, gravel, a
     * scaffold left standing), rubble (cobblestone, cobbled deepslate, netherrack) only off a building's ground, since a
     * porch's or a footing's stones are the building's own. Never a block with something in it.
     */
    public static boolean stray(Level level, Villages.Village v, BlockPos p, BlockState st) {
        if (st.hasBlockEntity()) return false;
        if (st.is(net.minecraft.world.level.block.Blocks.SCAFFOLDING) || st.is(net.minecraft.world.level.block.Blocks.GRAVEL)
            || st.is(net.minecraft.world.level.block.Blocks.SAND) || DoorWays.diggable(level, p, st)) return true;
        return (st.is(net.minecraft.world.level.block.Blocks.COBBLESTONE) || st.is(net.minecraft.world.level.block.Blocks.COBBLED_DEEPSLATE)
            || st.is(net.minecraft.world.level.block.Blocks.NETHERRACK)) && !builtOn(v, p.getX(), p.getZ());
    }

    /** The doors of every building the town has put up. */
    public static List<DoorWays.Door> doors(ServerLevel level, Villages.Village v) {
        List<DoorWays.Door> out = new ArrayList<>();
        for (Ledger.Building b : Ledger.buildings(v.id())) {
            if (skip(b.structure())) continue;
            out.addAll(DoorWays.doorsOf(level, b));
        }
        return out;
    }
}
