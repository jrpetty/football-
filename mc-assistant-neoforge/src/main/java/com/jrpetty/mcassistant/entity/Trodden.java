package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.village.Ledger;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [worn450] The paths a town's feet make. Its streets are laid as far as its rings go (Villages.townReach); the homes, the tavern and the mine's
 * shops past that stood in the open grass, a doorstep each and not a mark on the ground to say anybody ever came home. Three of Willowplain's
 * houses in four are out there.
 * <ul>
 * <li><b>The way.</b> From every door past the streets the town knows the way its folk walk in ({@link Reach}). Its corners cut over open ground,
 *     as feet cut them, and as far as the first street or the first path of a neighbour's near it: what comes of it is a few paths that
 *     branch, not one a house. Kept with the town (its ledger, the corners of it), so it is the same path after a restart.</li>
 * <li><b>The wear.</b> Nobody lays it. A folk on its way along it wears the grass under its feet, a block here and there, and in a few days of
 *     going to work and home there is a path. One nobody uses never shows. Here and there a tuft is left in it.</li>
 * </ul>
 * Only bare earth is worn: nothing built, no field, nothing a player put down. Cost: one building's way worked out every few seconds till all
 * have theirs; a few look-ups in a set every half a second for a folk that is walking.
 */
public final class Trodden {

    private Trodden() {}

    /** The ledger's note of a building's path: its corners from the door in, "x,z;x,z;...". */
    private static final String NOTE = "worn/";
    /** How near a neighbour's path is joined, and how far off the line of a path a folk still wears it. */
    static final int JOIN = 18, BESIDE = 2;
    /** The most ground one town's paths take up, and how long a building with no way in is left before it is looked at again. */
    static final int MOST_CELLS = 8000;
    static final long AGAIN = 24000L;

    private static final class Paths {
        /** Every place on the town's paths, and those that are done with (worn, or not to be worn). */
        final LongOpenHashSet cells = new LongOpenHashSet(), done = new LongOpenHashSet();
        /** The buildings whose way is on it. */
        final Set<BlockPos> have = new HashSet<>();
        final Map<BlockPos, Long> none = new java.util.HashMap<>();
        int worn;
    }

    private static final Map<UUID, Paths> PATHS = new ConcurrentHashMap<>();

    public static void resetForTests() {
        PATHS.clear();
    }

    private static long key(int x, int z) {
        return ((long) x << 32) ^ (z & 0xffffffffL);
    }

    // ------------------------------------------------------------------ the ways

    /** One more building's way in worked out (TownWork.paving, every three seconds), nearest the town first. */
    static void plan(ServerLevel level, Villages.Village v, long now) {
        Paths p = PATHS.computeIfAbsent(v.id(), k -> new Paths());
        if (p.cells.size() > MOST_CELLS) return;
        List<Ledger.Building> all = Ledger.buildings(v.id());
        int reach = Villages.townReach(v.id());
        Ledger.Building next = null;
        double best = Double.MAX_VALUE;
        for (Ledger.Building b : all) {
            if (p.have.contains(b.anchor()) || !past(v, b.anchor(), reach) || Footways.skip(b.structure())) continue;
            Long no = p.none.get(b.anchor());
            if (no != null && now - no < AGAIN && now >= no) continue;
            double d = b.anchor().distSqr(v.centre());
            if (d < best) { best = d; next = b; }
        }
        if (next == null) return;
        List<BlockPos> corners = load(v.id(), next.anchor());
        if (corners == null) {
            if (!Arrived.at(level, next.anchor())) { p.none.put(next.anchor(), now - AGAIN + 1200L); return; }   // its ground is not in: in a minute
            corners = way(level, v, p, next, reach);
            if (corners.size() < 2) { p.none.put(next.anchor(), now); return; }
            StringBuilder sb = new StringBuilder();
            for (BlockPos c : corners) sb.append(sb.length() == 0 ? "" : ";").append(c.getX()).append(',').append(c.getZ());
            Ledger.note(v.id(), NOTE + next.anchor().asLong(), sb.toString());
        }
        p.have.add(next.anchor());
        for (int i = 0; i + 1 < corners.size(); i++) for (long c : line(corners.get(i), corners.get(i + 1))) p.cells.add(c);
    }

    private static boolean past(Villages.Village v, BlockPos at, int reach) {
        return Math.abs(at.getX() - v.centre().getX()) > reach || Math.abs(at.getZ() - v.centre().getZ()) > reach;
    }

    /** The corners of the way from this building's door to the town's streets, or to the first path by the way; fewer than two when there is none. */
    private static List<BlockPos> way(ServerLevel level, Villages.Village v, Paths p, Ledger.Building b, int reach) {
        Reach r = Reach.of(level, v.id(), v.centre());
        if (r == null) return List.of();
        List<DoorWays.Door> doors = DoorWays.doorsOf(level, b);
        BlockPos door = doors.isEmpty() ? FireSafety.front(b, 1) : doors.get(0).pos().relative(doors.get(0).out());
        List<BlockPos> in = r.lane(door, 5);
        List<BlockPos> out = new ArrayList<>();
        if (in.isEmpty()) return out;
        out.add(in.get(0));
        int walked = 0;
        for (int i = 0; i + 1 < in.size(); i++) {
            for (long c : line(in.get(i), in.get(i + 1))) {
                int x = (int) (c >> 32), z = (int) c;
                BlockPos here = new BlockPos(x, in.get(i).getY(), z);
                if (!past(v, here, reach) && (Footways.street(v, x, z) || Footways.square(v, x, z))) { out.add(here); return out; }
                BlockPos other = p.cells.contains(c) ? here : walked++ % 4 == 0 ? joins(p, r, here, v.centre()) : null;
                if (other != null) {
                    if (out.get(out.size() - 1).getX() != x || out.get(out.size() - 1).getZ() != z) out.add(here);
                    if (!other.equals(here)) out.add(other);
                    return out;
                }
            }
            out.add(in.get(i + 1));
        }
        return out;
    }

    /** A path of the town's near enough to this place to cut across to: the nearest of it that is nearer the town's heart than here. */
    @Nullable
    private static BlockPos joins(Paths p, Reach reach, BlockPos at, BlockPos heart) {
        double here = flat(at, heart);
        for (int r = 1; r <= JOIN; r++) {
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz += Math.abs(dx) == r ? 1 : 2 * r) {
                    if (!p.cells.contains(key(at.getX() + dx, at.getZ() + dz))) continue;
                    BlockPos to = at.offset(dx, 0, dz);
                    if (flat(to, heart) < here && reach.across(at, to)) return to;
                }
            }
        }
        return null;
    }

    private static double flat(BlockPos a, BlockPos b) {
        double x = a.getX() - b.getX(), z = a.getZ() - b.getZ();
        return x * x + z * z;
    }

    /** Every place on the straight line from one to the other, each beside the last (both ends with it). */
    static long[] line(BlockPos a, BlockPos b) {
        int x = a.getX(), z = a.getZ(), dx = Math.abs(b.getX() - x), dz = Math.abs(b.getZ() - z);
        int sx = Integer.signum(b.getX() - x), sz = Integer.signum(b.getZ() - z);
        long[] out = new long[dx + dz + 1];
        out[0] = key(x, z);
        for (int k = 1, ix = 0, iz = 0; k < out.length; k++) {
            if (iz >= dz || ix < dx && (1L + 2 * ix) * dz < (1L + 2 * iz) * dx) { x += sx; ix++; } else { z += sz; iz++; }
            out[k] = key(x, z);
        }
        return out;
    }

    /** A building's path as the ledger has it: null when it has none, or something has been built across it since. */
    @Nullable
    private static List<BlockPos> load(UUID village, BlockPos anchor) {
        String note = Ledger.note(village, NOTE + anchor.asLong());
        if (note == null || note.isEmpty()) return null;
        List<BlockPos> out = new ArrayList<>();
        try {
            for (String s : note.split(";")) {
                int c = s.indexOf(',');
                out.add(new BlockPos(Integer.parseInt(s.substring(0, c)), anchor.getY(), Integer.parseInt(s.substring(c + 1))));
            }
        } catch (RuntimeException e) {
            return null;
        }
        Villages.Village v = Villages.get(village);
        for (int i = 0; v != null && i + 1 < out.size(); i++) {
            for (long c : line(out.get(i), out.get(i + 1))) if (Footways.builtOn(v, (int) (c >> 32), (int) c)) return null;
        }
        return out.size() < 2 ? null : out;
    }

    // ------------------------------------------------------------------ the wear

    /** From a folk's tick, twice a second while it walks: on one of its town's paths, or a step or two beside it, the grass there worn a little. */
    static void step(VillageFolkEntity f, ServerLevel level) {
        UUID id = f.ownerId();
        Paths p = id == null ? null : PATHS.get(id);
        if (p == null || p.cells.isEmpty() || f.getRandom().nextInt(3) != 0) return;
        wear(level, id, p, f.blockPosition());
    }

    private static boolean wear(ServerLevel level, UUID id, Paths p, BlockPos at) {
        for (int r = 0; r <= BESIDE; r++) {
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz += Math.abs(dx) == r || r == 0 ? 1 : 2 * r) {
                    long k = key(at.getX() + dx, at.getZ() + dz);
                    if (!p.cells.contains(k) || p.done.contains(k)) continue;
                    int x = at.getX() + dx, z = at.getZ() + dz;
                    if (!Arrived.here(level, x >> 4, z >> 4)) return false;
                    int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
                    if (Math.abs(y - at.getY()) > 2) continue;                 // a roof, a bridge, another storey
                    p.done.add(k);
                    if (!worn(level, id, new BlockPos(x, y - 1, z))) continue;
                    p.worn++;
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean worn(ServerLevel level, UUID id, BlockPos floor) {
        if (Math.floorMod(floor.getX() * 7 + floor.getZ() * 13 + (floor.getX() ^ floor.getZ()), 11) == 0) return false;   // a tuft left in it
        if (!TownWork.earth(level.getBlockState(floor)) || PlayerBlocks.placed(level, floor) || PlayerBlocks.placed(level, floor.above())) return false;
        Villages.Village v = Villages.get(id);
        if (v == null || Villages.onFarmland(id, floor.getX() - v.centre().getX(), floor.getZ() - v.centre().getZ(), 0, 0)) return false;
        if (Footways.builtOn(v, floor.getX(), floor.getZ()) || !TownBlocks.allows(level, v, floor, TownBlocks.Why.ROAD)) return false;
        BlockState over = level.getBlockState(floor.above());
        if (!over.isAir()) {
            if (!over.canBeReplaced() || !over.getFluidState().isEmpty()) return false;
            level.removeBlock(floor.above(), false);                             // the long grass trodden flat, the snow trodden in
        }
        level.setBlockAndUpdate(floor, Blocks.DIRT_PATH.defaultBlockState());
        TownBlocks.traced(v, floor, TownBlocks.Why.ROAD);
        return true;
    }

    // ------------------------------------------------------------------ for the reports and the tests

    /** "31 buildings on 1,204 blocks of path, 310 worn since the town woke". */
    public static String state(UUID village) {
        Paths p = PATHS.get(village);
        return p == null ? "no paths worked out yet" : p.have.size() + " buildings past the streets on " + p.cells.size() + " blocks of path, " + p.worn
            + " worn since the town woke, " + p.none.size() + " with no way in";
    }

    /** Tests: every building's way worked out now; the places of them, {x, z} each. */
    public static List<int[]> planForTests(ServerLevel level, Villages.Village v, int times) {
        for (int i = 0; i < times; i++) plan(level, v, level.getGameTime());
        Paths p = PATHS.get(v.id());
        List<int[]> out = new ArrayList<>();
        if (p != null) for (long c : p.cells) out.add(new int[]{ (int) (c >> 32), (int) c });
        out.sort(Comparator.comparingInt(c -> c[0]));
        return out;
    }

    /** Tests: feet at this spot. */
    public static boolean wearForTests(ServerLevel level, UUID village, BlockPos at) {
        Paths p = PATHS.get(village);
        return p != null && wear(level, village, p, at);
    }
}
