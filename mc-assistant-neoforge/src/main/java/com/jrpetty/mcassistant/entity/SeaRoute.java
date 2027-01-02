package com.jrpetty.mcassistant.entity;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.concurrent.CompletableFuture;

/**
 * [harbour] A ship's course from one port to another by sea: laid off on a chart of the world's water (squares of
 * {@link #CELL} blocks, each sounded from the world's own lie of the land: deep enough for her keel, with room either
 * side), the shortest way round the land found (A*), then straightened to as few legs as keep her in deep water. Worked out
 * off the server's thread (the ground's shape only, never a chunk touched), while she stands out from her port.
 */
public final class SeaRoute {

    private SeaRoute() {}

    /** A square of the chart, in blocks. */
    static final int CELL = 16;
    /** The most squares sounded before the chart is given up (no way round found). */
    static final int BUDGET = 9000;

    /**
     * Her course from (sx, sz) to (gx, gz): the turning points after the start, the goal last; an empty list if there is no
     * way by sea. {@code deepest}: the highest the bottom may come (the top of the ground under her keel, a world y).
     */
    public static CompletableFuture<List<Vec3>> plot(ServerLevel level, double sx, double sz, double gx, double gz, int deepest, int y) {
        return plot(level, sx, sz, gx, gz, deepest, y, 6);
    }

    /** The same for a hull that wants {@code room} blocks of water either side of her course (Voyages.room: her beam, her length). */
    public static CompletableFuture<List<Vec3>> plot(ServerLevel level, double sx, double sz, double gx, double gz, int deepest, int y, int room) {
        ChunkGenerator gen = level.getChunkSource().getGenerator();
        RandomState rs = level.getChunkSource().randomState();
        Sounder t = SOUNDER_FOR_TESTS;
        // The ground as it lies where it is loaded (a harbour dredged, a pier built), read here on the server's thread;
        // elsewhere, the world's own lie of the land.
        Map<Long, int[]> known = new HashMap<>();
        int x0 = (int) Math.floor(Math.min(sx, gx)) - 320 >> 4, x1 = (int) Math.floor(Math.max(sx, gx)) + 320 >> 4;
        int z0 = (int) Math.floor(Math.min(sz, gz)) - 320 >> 4, z1 = (int) Math.floor(Math.max(sz, gz)) + 320 >> 4;
        if ((long) (x1 - x0 + 1) * (z1 - z0 + 1) < 200_000) {
            for (int cx = x0; cx <= x1; cx++) {
                for (int cz = z0; cz <= z1; cz++) {
                    net.minecraft.world.level.chunk.LevelChunk c = level.getChunkSource().getChunkNow(cx, cz);
                    if (c == null) continue;
                    int[] h = new int[256];
                    for (int i = 0; i < 256; i++) h[i] = c.getHeight(Heightmap.Types.OCEAN_FLOOR, i & 15, i >> 4) + 1;
                    known.put(net.minecraft.world.level.ChunkPos.asLong(cx, cz), h);
                }
            }
        }
        Sounder s = t != null ? t : (x, z) -> {
            int[] h = known.get(net.minecraft.world.level.ChunkPos.asLong(x >> 4, z >> 4));
            int floor = h != null ? h[(x & 15) | (z & 15) << 4] : gen.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, level, rs);
            return floor <= deepest + 1;
        };
        return CompletableFuture.supplyAsync(() -> plot(s, sx, sz, gx, gz, y, room), net.minecraft.Util.backgroundExecutor());
    }

    /** Tests: the chart's soundings from the test's own sea (null: the world's lie of the land). */
    public static volatile Sounder SOUNDER_FOR_TESTS;

    /** Is there water deep enough for her here? */
    public interface Sounder {
        boolean deep(int x, int z);
    }

    /** The course worked out with a given sounder (the tests use their own). */
    public static List<Vec3> plot(Sounder s, double sx, double sz, double gx, double gz, int y) {
        return plot(s, sx, sz, gx, gz, y, 6);
    }

    /**
     * [harbour] With {@code r} blocks of room either side: deep water at the square's middle and every block out to r each
     * way (a neck narrower than her beam and her turning want, or a shoal across it, and there is no way through for her).
     */
    public static List<Vec3> plot(Sounder s, double sx, double sz, double gx, double gz, int y, int r) {
        Map<Long, Boolean> memo = new HashMap<>();
        Sounder room = (x, z) -> {
            long k = ((long) x << 32) ^ (z & 0xFFFFFFFFL);
            Boolean b = memo.get(k);
            if (b == null) {
                b = s.deep(x, z);
                for (int d = 1; b && d <= r; d++) b = s.deep(x + d, z) && s.deep(x - d, z) && s.deep(x, z + d) && s.deep(x, z - d);
                memo.put(k, b);
            }
            return b;
        };
        int cx0 = Math.floorDiv((int) Math.floor(sx), CELL), cz0 = Math.floorDiv((int) Math.floor(sz), CELL);
        int cx1 = Math.floorDiv((int) Math.floor(gx), CELL), cz1 = Math.floorDiv((int) Math.floor(gz), CELL);
        record Node(int x, int z, double g, double f, Node from) {}
        PriorityQueue<Node> open = new PriorityQueue<>((a, b) -> Double.compare(a.f, b.f));
        Map<Long, Double> best = new HashMap<>();
        open.add(new Node(cx0, cz0, 0, h(cx0, cz0, cx1, cz1), null));
        best.put(key(cx0, cz0), 0.0);
        Node end = null;
        int sounded = 0;
        while (!open.isEmpty() && sounded < BUDGET) {
            Node n = open.poll();
            if (n.g > best.getOrDefault(key(n.x, n.z), Double.MAX_VALUE) + 1e-9) continue;
            if (Math.abs(n.x - cx1) <= 1 && Math.abs(n.z - cz1) <= 1) {
                end = n;
                break;
            }
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (dx == 0 && dz == 0) continue;
                    int x = n.x + dx, z = n.z + dz;
                    boolean near = Math.abs(x - cx0) <= 1 && Math.abs(z - cz0) <= 1 || Math.abs(x - cx1) <= 1 && Math.abs(z - cz1) <= 1;
                    sounded++;
                    if (!near && !room.deep(x * CELL + CELL / 2, z * CELL + CELL / 2)) continue;
                    // A diagonal not between two land squares (she would scrape the corner).
                    if (dx != 0 && dz != 0 && !near && (!room.deep((n.x + dx) * CELL + CELL / 2, n.z * CELL + CELL / 2)
                        || !room.deep(n.x * CELL + CELL / 2, (n.z + dz) * CELL + CELL / 2))) continue;
                    double g = n.g + (dx != 0 && dz != 0 ? 1.4142 : 1.0);
                    if (g >= best.getOrDefault(key(x, z), Double.MAX_VALUE)) continue;
                    best.put(key(x, z), g);
                    open.add(new Node(x, z, g, g + h(x, z, cx1, cz1), n));
                }
            }
        }
        if (end == null) return List.of();
        List<Vec3> path = new ArrayList<>();
        for (Node n = end; n != null; n = n.from) path.add(new Vec3(n.x * CELL + CELL / 2.0, y, n.z * CELL + CELL / 2.0));
        Collections.reverse(path);
        path.set(0, new Vec3(sx, y, sz));
        path.add(new Vec3(gx, y, gz));
        // Straightened: from each turning point, on to the farthest that lies in open water all the way.
        List<Vec3> out = new ArrayList<>();
        int i = 0;
        while (i < path.size() - 1) {
            int j = path.size() - 1;
            while (j > i + 1 && !clear(room, path.get(i), path.get(j), i == 0, j == path.size() - 1)) j--;
            out.add(path.get(j));
            i = j;
        }
        return out;
    }

    /** Open water all the way from a to b (sounded every eight blocks; the ends' own squares taken as found)? */
    static boolean clear(Sounder room, Vec3 a, Vec3 b, boolean fromStart, boolean toEnd) {
        double d = Math.sqrt(a.distanceToSqr(b));
        int n = Math.max(1, (int) (d / 8));
        for (int k = 1; k < n; k++) {
            double t = k / (double) n;
            if (fromStart && t * d < CELL * 1.5 || toEnd && (1 - t) * d < CELL * 1.5) continue;
            Vec3 p = a.lerp(b, t);
            if (!room.deep((int) Math.floor(p.x), (int) Math.floor(p.z))) return false;
        }
        return true;
    }

    private static double h(int x, int z, int gx, int gz) {
        int dx = Math.abs(x - gx), dz = Math.abs(z - gz);
        return Math.max(dx, dz) + 0.4142 * Math.min(dx, dz);
    }

    private static long key(int x, int z) {
        return ((long) x << 32) ^ (z & 0xFFFFFFFFL);
    }
}
