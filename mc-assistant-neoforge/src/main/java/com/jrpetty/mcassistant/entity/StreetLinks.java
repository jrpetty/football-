package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.village.TownLayout;
import com.jrpetty.mcassistant.village.TownPlan;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [streetup423] The ways round a cliff in the middle of a street.
 *
 * <p>A street whose bank is too steep to be made a slope of (StreetGrades) has nothing laid on it, and the streets on past it cannot be
 * walked to: a hill town of a hundred and thirty-six, forty-four households of it waiting for a house, passed over a hundred and seventeen
 * lots for that, more than for anything else but its fields.
 *
 * <p>So the streets nobody can walk to are gone over a part at a time (a part: the street cells that can be walked between), the lots on
 * each that would take a house counted, and the best part joined to the town: by a way there is already over the open ground beside the
 * street, or by a stair cut up the bank (BankStair, which finds the way and does the work). The way is kept in the town's record, and its
 * walk (CityPlan) goes over it for as long as it is open.
 */
final class StreetLinks {

    private StreetLinks() {}

    private static final String NOTE = "streetlinks";
    /** The fewest lots for a house that are worth a stair; how far it may be from a street that is walked to. */
    static final int WORTH = 2, GAP = 48;
    private static final Set<UUID> ALWAYS = ConcurrentHashMap.newKeySet();

    static void resetForTests() { ALWAYS.clear(); }

    /** Tests: as if the town's houses waited on its streets. */
    static void wantedForTests(UUID village) { ALWAYS.add(village); }

    /** Do its houses wait for want of a street anybody can walk up? */
    static boolean wanted(UUID village) { return ALWAYS.contains(village) || SiteWhy.homesWaitOnStreets(village); }

    /** A part of the streets that cannot be walked to: where to come out on it (to stand), and the lots for a house along it. */
    record Part(BlockPos at, int lots, int cells) {}

    /**
     * The part most worth joining, or null; {@code skip} says of a place whether it has been looked at lately. (Heights off the open sky,
     * a few thousand columns: once a minute at most, and only while houses wait.)
     */
    @Nullable
    static Part best(ServerLevel level, Villages.Village v, java.util.function.Predicate<BlockPos> skip) {
        CityPlan.Net n = CityPlan.net(level, v);
        TownLayout plan = Layouts.of(v);
        final int r = n.r(), side = 2 * r + 1;
        BlockPos heart = v.centre();
        int[] floor = new int[side * side], part = new int[side * side];
        Arrays.fill(floor, CityPlan.NONE);
        for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
            if (n.has(dx, dz) || !CityPlan.walkway(plan, dx, dz)) continue;
            int x = heart.getX() + dx, z = heart.getZ() + dz;
            if (!Arrived.here(level, x >> 4, z >> 4)) continue;
            BlockPos top = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1, z);
            if (level.getFluidState(top).isEmpty()) floor[(dx + r) * side + dz + r] = top.getY();
        }
        // The parts, each walked from its first cell.
        int parts = 0;
        List<int[]> cells = new ArrayList<>();
        for (int i = 0; i < floor.length; i++) {
            if (floor[i] == CityPlan.NONE || part[i] != 0) continue;
            parts++;
            int[] mine = new int[16];
            int size = 0;
            ArrayDeque<Integer> queue = new ArrayDeque<>();
            part[i] = parts;
            queue.add(i);
            while (!queue.isEmpty()) {
                int c = queue.poll();
                if (size == mine.length) mine = Arrays.copyOf(mine, size * 2);
                mine[size++] = c;
                int a = c / side, b = c % side;
                for (int d = 0; d < 4; d++) {
                    int na = a + (d == 0 ? 1 : d == 1 ? -1 : 0), nb = b + (d == 2 ? 1 : d == 3 ? -1 : 0);
                    if (na < 0 || nb < 0 || na >= side || nb >= side) continue;
                    int k = na * side + nb;
                    if (floor[k] == CityPlan.NONE || part[k] != 0 || Math.abs(floor[k] - floor[c]) > 2) continue;
                    part[k] = parts;
                    queue.add(k);
                }
            }
            cells.add(Arrays.copyOf(mine, size));
        }
        if (parts == 0) return null;
        int[] lots = new int[parts + 1];
        for (TownPlan.Lot lot : Quarters.candidates(v.id(), "house")) {
            int[] f = CityPlan.front(lot);
            if (f == null || CityPlan.reaches(level, v, lot)) continue;
            boolean along = lot.back() == TownPlan.NORTH || lot.back() == TownPlan.SOUTH;
            int on = 0;
            for (int k = -2; k <= 2 && on == 0; k++) {
                int a = (along ? f[0] + k : f[0]) + r, b = (along ? f[1] : f[1] + k) + r;
                if (a >= 0 && b >= 0 && a < side && b < side) on = part[a * side + b];
            }
            if (on != 0 && Villages.takesAHouse(level, v, lot)) lots[on]++;
        }
        Part best = null;
        int[] off = null;                                                    // how far each cell is from a street that is walked to, at the least
        for (int p = 1; p <= parts; p++) {
            if (lots[p] < WORTH || best != null && best.lots() >= lots[p]) continue;
            // Where on it: the cell with a street that is walked to nearest it, by the ground between and the height.
            if (off == null) off = off(n, r, side);
            int near = -1, least = Integer.MAX_VALUE;
            for (int c : cells.get(p - 1)) {
                int dx = c / side - r, dz = c % side - r;
                // (Of places as near, the one nearer the square: a cliff the whole side of a town long had its stair ninety blocks along it.)
                int out = (Math.abs(dx) + Math.abs(dz)) / 4, most = least == Integer.MAX_VALUE ? least : least - out, was = most;
                // [links491] (From the nearest there can be one on: nine million looks for a thousand cells of street, 300 ms at a go, without.)
                if (off[c] > GAP || off[c] >= most) continue;
                for (int q = Math.max(1, off[c]); q <= GAP && q < most; q++) {
                    for (int k = -q; k <= q; k++) {
                        most = nearer(n, floor[c], dx + k, dz - q, q, most);
                        most = nearer(n, floor[c], dx + k, dz + q, q, most);
                        most = nearer(n, floor[c], dx - q, dz + k, q, most);
                        most = nearer(n, floor[c], dx + q, dz + k, q, most);
                    }
                }
                // [links491] (Where a folk can stand: under a tree's low leaves there is "nowhere to start from", and the same place came up every
                // hour, with nine hundred blocks of street and every lot along them waiting on it.)
                if (most < was && BankStair.stands(level, new BlockPos(heart.getX() + dx, floor[c] + 1, heart.getZ() + dz))) { near = c; least = most + out; }
            }
            if (near < 0) continue;
            BlockPos at = new BlockPos(heart.getX() + near / side - r, floor[near] + 1, heart.getZ() + near % side - r);
            if (skip.test(at)) continue;
            best = new Part(at, lots[p], cells.get(p - 1).length);
        }
        return best;
    }

    /** For every cell of the square {@code side} across: how many cells off (the corner way too) the nearest street that is walked to is. */
    private static int[] off(CityPlan.Net n, int r, int side) {
        int[] off = new int[side * side], queue = new int[side * side];
        Arrays.fill(off, Integer.MAX_VALUE);
        int from = 0, to = 0;
        for (int i = 0; i < off.length; i++) if (n.at(i / side - r, i % side - r) != CityPlan.NONE) { off[i] = 0; queue[to++] = i; }
        while (from < to) {
            int c = queue[from++], a = c / side, b = c % side;
            for (int da = -1; da <= 1; da++) for (int db = -1; db <= 1; db++) {
                int na = a + da, nb = b + db;
                if (na < 0 || nb < 0 || na >= side || nb >= side || off[na * side + nb] != Integer.MAX_VALUE) continue;
                off[na * side + nb] = off[c] + 1;
                queue[to++] = na * side + nb;
            }
        }
        return off;
    }

    private static int nearer(CityPlan.Net n, int floor, int dx, int dz, int q, int least) {
        int f = n.at(dx, dz);
        return f == CityPlan.NONE ? least : Math.min(least, q + 2 * Math.abs(f - floor));
    }

    /** The way there is kept: from the last place on it the town walks to now, to its end. */
    static void keep(ServerLevel level, Villages.Village v, List<BlockPos> path) {
        CityPlan.Net n = CityPlan.net(level, v);
        BlockPos heart = v.centre();
        int from = 0;
        for (int i = 0; i < path.size(); i++) {
            BlockPos p = path.get(i);
            int f = n.at(p.getX() - heart.getX(), p.getZ() - heart.getZ());
            if (f != CityPlan.NONE && Math.abs(f + 1 - p.getY()) <= 1) from = i;
        }
        CompoundTag one = new CompoundTag();
        one.putLongArray("way", path.subList(from, path.size()).stream().mapToLong(BlockPos::asLong).toArray());
        ListTag all = CivicRecord.list(CivicRecord.town(v.id()), NOTE);
        BlockPos end = path.get(path.size() - 1);
        all.removeIf(t -> t instanceof CompoundTag c && end.asLong() == last(c));   // (a way there before, shut since)
        all.add(one);
        CivicRecord.changed();
        CityPlan.forget(v.id());
    }

    private static long last(CompoundTag c) {
        long[] way = c.getLongArray("way");
        return way.length == 0 ? Long.MIN_VALUE : way[way.length - 1];
    }

    /** The town's ways round its cliffs that are open now (or on ground that is not in). */
    static List<List<BlockPos>> open(ServerLevel level, Villages.Village v) {
        CompoundTag town = CivicRecord.town(v.id());
        if (!town.contains(NOTE, Tag.TAG_LIST)) return List.of();
        List<List<BlockPos>> out = new ArrayList<>();
        for (Tag t : CivicRecord.list(town, NOTE)) {
            if (!(t instanceof CompoundTag c)) continue;
            List<BlockPos> way = new ArrayList<>(), off = new ArrayList<>();
            for (long l : c.getLongArray("way")) {
                BlockPos p = BlockPos.of(l);
                way.add(p);
                // (What of it lies along a street is the street's own to keep walkable, at whatever height its levelling leaves it.)
                if (!Layouts.street(v, p.getX() - v.centre().getX(), p.getZ() - v.centre().getZ())) off.add(p);
            }
            if (way.size() > 1 && !Boolean.FALSE.equals(WayThrough.open(level, off))) out.add(way);
        }
        return out;
    }
}
