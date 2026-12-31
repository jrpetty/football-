package com.jrpetty.mcassistant.entity;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import com.jrpetty.mcassistant.entity.goal.BuildGoal;
import com.jrpetty.mcassistant.village.Ledger;

/**
 * [hang427] Made ground left hanging in the air, taken down.
 *
 * <p>A building begun on a hillside stands on a footing made up under its floor. One given up had its footing filled back with
 * earth and turf, and where the hill under it had been cut away for the square since, that was a lawn on a slab of cobble with
 * nothing beneath it but five blocks of air: Willowplain had three of them over its graveyard, and its mason faced their edges
 * with brick. Such a footing now comes down with the building (Restore); this finds the slabs already hanging in a town and has
 * a hand take them down, the top first, into the stores.
 *
 * <p>Only ground somebody made: its underside is a footing's stone (cobble or brick), its top turf or earth. Never rock or
 * earth hanging as the world made it, never a building, its footing or its lot's works, a street's paving, the town's wall, the
 * mine, nor anything a player put there.
 */
final class Overhangs {

    private Overhangs() {}

    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();

    static final String WORKS = "overhang";
    /** The thickest slab looked for; how much air there is under one; how many columns make one. */
    private static final int DEEP = 10, AIR = 2, LEAST = 4;
    /** The most columns one slab is followed over, and the slabs a town keeps on its list. */
    private static final int MOST = 1500, KEPT = 8;
    /** Blocks taken down in one visit (the visits are every three seconds: TownWork.paving). */
    private static final int BLOCKS = 6;

    /** A column of made ground with nothing under it: its lowest and highest block, and the floor it hangs over. */
    record Column(int x, int z, int low, int high, int floor, boolean stone, boolean turf) {}

    private static final class Slab {
        final ArrayDeque<BlockPos> blocks = new ArrayDeque<>();
        final Map<Long, Integer> floors = new HashMap<>();
        BlockPos at;
        int size;
    }

    private static final Map<UUID, List<Slab>> FOUND = new ConcurrentHashMap<>();
    private static final Map<UUID, Integer> DOWN = new ConcurrentHashMap<>();

    static void resetForTests() {
        FOUND.clear();
        DOWN.clear();
    }

    /** The books: what hangs, and what has been taken down. */
    static String state(UUID town) {
        List<Slab> l = FOUND.get(town);
        int left = 0;
        if (l != null) synchronized (l) { for (Slab s : l) left += s.blocks.size(); }
        return left + " blocks of ground left hanging, " + DOWN.getOrDefault(town, 0) + " taken down";
    }

    /** Stone a footing is laid in, or the bank's mason has faced it with. */
    private static boolean footing(BlockState st) {
        return st.is(Blocks.COBBLESTONE) || st.is(Blocks.COBBLED_DEEPSLATE) || st.is(Blocks.MOSSY_COBBLESTONE) || st.is(Blocks.STONE_BRICKS);
    }

    private static boolean soil(BlockState st) {
        return st.is(Blocks.GRASS_BLOCK) || st.is(Blocks.DIRT) || st.is(Blocks.COARSE_DIRT);
    }

    private static boolean empty(BlockState st) {
        return st.isAir() || st.canBeReplaced() && st.getFluidState().isEmpty();
    }

    /** What hangs in this column with its top at y, or null: made ground, no thicker than DEEP, and air under it. */
    static Column hanging(ServerLevel level, int x, int y, int z) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        boolean turf = soil(level.getBlockState(p.set(x, y, z)));
        int low = y;
        BlockState st = level.getBlockState(p.set(x, y, z));
        while (y - low < DEEP && (soil(st) || footing(st))) st = level.getBlockState(p.set(x, --low, z));
        if (low == y || !empty(st)) return null;                             // rock, a building, or earth all the way down
        for (int k = 1; k < AIR; k++) if (!empty(level.getBlockState(p.set(x, low - k, z)))) return null;
        int floor = low - AIR;
        while (low - floor < 24 && empty(level.getBlockState(p.set(x, floor, z)))) floor--;
        return new Column(x, z, low + 1, y, floor, footing(level.getBlockState(p.set(x, low + 1, z))), turf);
    }

    /**
     * Asked of each column as the town is walked over (Eyesores): the edge of a slab, by its neighbour's top far below it and
     * air where a bank would have its foot. One found is followed all over and put on the town's list.
     */
    static void look(ServerLevel level, Villages.Village v, int x, int y, int z) {
        BlockState top = level.getBlockState(new BlockPos(x, y, z));
        if (!soil(top)) return;
        boolean edge = false;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            int ex = x + d.getStepX(), ez = z + d.getStepZ();
            if (!Arrived.here(level, ex >> 4, ez >> 4)) return;
            int h = Eyesores.top(level, ex, ez);
            if (y - h < AIR + 1) continue;
            if (empty(level.getBlockState(new BlockPos(x, h + AIR, z)))) { edge = true; break; }
        }
        if (!edge) return;
        Column c = hanging(level, x, y, z);
        if (c == null || !c.stone() || !ours(level, v, c)) return;
        List<Slab> l = FOUND.computeIfAbsent(v.id(), k -> new ArrayList<>());
        synchronized (l) {
            if (l.size() >= KEPT) return;
            for (Slab s : l) if (s.floors.containsKey(BlockPos.asLong(x, 0, z))) return;
            Slab s = follow(level, v, c);
            if (s == null) return;
            l.add(s);
            LOG.info("[MCA-HANG] {}: {} blocks of made ground hanging over nothing at {}: to come down", Villages.name(v.id()), s.size, s.at.toShortString());
        }
    }

    /** The town's to take down: nothing of a building or of its footing, a site's, a street's paving, the wall's, the mine's or a player's. */
    private static boolean ours(ServerLevel level, Villages.Village v, Column c) {
        BlockPos low = new BlockPos(c.x(), c.low(), c.z()), high = new BlockPos(c.x(), c.high(), c.z());
        if (LandPlots.at(v.id(), c.x(), c.z()) != null) return false;
        for (int y = c.low(); y <= c.high(); y++) if (PlayerBlocks.placed(level, new BlockPos(c.x(), y, c.z()))) return false;
        if (CityStreets.bySite(v, high) || CastleWall.onWall(v.id(), v.centre(), high) || TownMine.inMine(v.id(), low)) return false;
        if (TownBlocks.buildingAt(level, v, low) != null || TownBlocks.buildingAt(level, v, high) != null
            || TownBlocks.buildingAt(level, v, high.above()) != null) return false;
        for (Ledger.Building b : Ledger.buildings(v.id())) {                  // a standing building's own footing, or the ground at its door
            if (b.anchor().getY() <= c.low() || b.anchor().getY() > c.high() + 3 || b.structure().equals("fortify")) continue;
            int[] box = BuildGoal.box(b.structure(), b.anchor(), b.facing(), true);
            if (c.x() >= box[0] - 2 && c.x() <= box[1] + 2 && c.z() >= box[2] - 2 && c.z() <= box[3] + 2) return false;
        }
        return true;
    }

    /** The whole of a slab from one column of it, its blocks from the top down; null if it is too little to be one, or mostly bare stone. */
    private static Slab follow(ServerLevel level, Villages.Village v, Column first) {
        Map<Long, Column> in = new HashMap<>();
        ArrayDeque<Column> next = new ArrayDeque<>();
        in.put(BlockPos.asLong(first.x(), 0, first.z()), first);
        next.add(first);
        int turf = 0;
        while (!next.isEmpty() && in.size() < MOST) {
            Column c = next.poll();
            if (c.turf()) turf++;
            for (Direction d : Direction.Plane.HORIZONTAL) {
                int x = c.x() + d.getStepX(), z = c.z() + d.getStepZ();
                long k = BlockPos.asLong(x, 0, z);
                if (in.containsKey(k) || !Arrived.here(level, x >> 4, z >> 4)) continue;
                Column n = hanging(level, x, Eyesores.top(level, x, z), z);
                if (n == null || n.high() < c.low() || n.low() > c.high() || !ours(level, v, n)) continue;
                in.put(k, n);
                next.add(n);
            }
        }
        if (in.size() < LEAST || turf * 3 < in.size()) return null;
        List<BlockPos> blocks = new ArrayList<>();
        Slab s = new Slab();
        for (Column c : in.values()) {
            s.floors.put(BlockPos.asLong(c.x(), 0, c.z()), c.floor());
            for (int y = c.low(); y <= c.high(); y++) blocks.add(new BlockPos(c.x(), y, c.z()));
        }
        // From the top down, and along it a strip at a time, as it would be dug.
        blocks.sort(Comparator.<BlockPos>comparingInt(p -> -p.getY()).thenComparingInt(p -> p.getX() >> 2)
            .thenComparingInt(BlockPos::getZ).thenComparingInt(BlockPos::getX));
        s.blocks.addAll(blocks);
        s.size = blocks.size();
        s.at = new BlockPos(first.x(), first.high(), first.z());
        return s;
    }

    /** One visit (TownWork.paving): a few blocks of the first slab on the list, by a hand under it, into the stores. */
    static void tick(ServerLevel level, Villages.Village v, long now) {
        UUID id = v.id();
        List<Slab> l = FOUND.get(id);
        if (l == null || l.isEmpty()) return;
        synchronized (l) {
            Slab s = l.get(0);
            int done = 0;
            while (done < BLOCKS && !s.blocks.isEmpty()) {
                BlockPos p = s.blocks.peek();
                if (!Arrived.at(level, p)) return;
                BlockState st = level.getBlockState(p);
                Integer floor = s.floors.get(BlockPos.asLong(p.getX(), 0, p.getZ()));
                if (!(soil(st) || footing(st)) || floor == null || PlayerBlocks.placed(level, p)) { s.blocks.poll(); continue; }
                BlockPos stand = new BlockPos(p.getX(), floor + 1, p.getZ());
                if (TownJobs.outOfTheWay(id, WORKS, stand, now)) { s.blocks.poll(); continue; }          // nobody gets to it: the next look finds it again
                if (!TownJobs.atWork(level, v, WORKS, stand, "taking down ground left hanging in the air")) return;
                BlockPos over = p.above();
                BlockState plant = level.getBlockState(over);
                if (!plant.isAir() && plant.canBeReplaced()) level.setBlock(over, Blocks.AIR.defaultBlockState(), 3);   // the grass on it
                for (ItemStack d : Block.getDrops(st, level, p, null)) Crafts.store(level, v, d);
                level.setBlock(p, Blocks.AIR.defaultBlockState(), 3);
                TownBlocks.traced(v, p, TownBlocks.Why.TIDY);
                s.blocks.poll();
                DOWN.merge(id, 1, Integer::sum);
                TownJobs.had(level, id);                                      // something came of it (its hand was sent home at it)
                done++;
            }
            if (!s.blocks.isEmpty()) return;
            l.remove(0);
            LOG.info("[MCA-HANG] {}: the ground left hanging at {} is down ({} blocks)", Villages.name(id), s.at.toShortString(), s.size);
        }
    }

    /** A given-up building's footing with nothing under it: this cell of it hangs (Restore takes it down and puts no earth back). */
    static boolean nothingUnder(net.minecraft.world.level.Level level, BlockPos cell) {
        BlockPos.MutableBlockPos p = cell.mutable();
        for (int k = 0; k < DEEP; k++) {
            p.move(Direction.DOWN);
            BlockState st = level.getBlockState(p);
            if (empty(st)) return empty(level.getBlockState(p.below()));
            if (!soil(st) && !footing(st)) return false;
        }
        return false;
    }
}
