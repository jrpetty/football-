package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.village.CivicPlot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.StructureTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.entity.BellBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * [convert] Where a town's civic pieces stand: the village board, the stores chest, the bell, and the heart itself.
 *
 * <p>A town founded on open ground has its square levelled before anything goes up on it (entity/Founding), and its
 * pieces go where the plan puts them. A town the folk moved into (a village of the game's own villagers, taken over:
 * VillagerTakeover) has no such square: houses, paths, fields, a well, the ground as the world left it. Its pieces used
 * to go where the plan would have put them all the same, and the board stood on stilts over a hollow, against a house,
 * across a path or in front of a door; the heart was wherever the first villager happened to be standing (often inside
 * a house), and the stores chest and the bell went down there.
 *
 * <p>So each piece is sited here, by one score shared by all of them (village/CivicPlot): solid and level ground, room
 * overhead, a path within a short walk, near the heart, nothing built against it, no door beside it or looking onto it,
 * not on a path, a field, water, a roof or the well, open to the sky and not at a cliff's edge. Plots are tried from the
 * heart outwards, the same way every time. Where none will do as it is, the best plot that wants the least work is made
 * ready ({@link #prepare}): what grows on it cleared (grass, flowers, a small tree), a hollow filled with earth, a hump
 * cut down, and a path worn from it to the nearest path. Only what the world put there is ever moved (Terraform.shape);
 * a house, a workstation, a bed, a chest or a field is never touched.
 *
 * <p>Every read is of loaded ground only (nothing is loaded to site a piece), once per column per search.
 */
public final class CivicSites {

    private CivicSites() {}

    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();

    /** The pieces sited here: how many columns along, how many deep (the piece's own row and the room in front of it to
     *  stand and use it), how much headroom it needs, and how hard its ground may be worked. */
    public enum Piece {
        BOARD("the village board", com.jrpetty.mcassistant.block.VillageBoardBlock.WIDE, 3, 7, CivicPlot.Rules.BOARD),
        CHEST("the stores", 1, 2, 2, CivicPlot.Rules.SMALL),
        BELL("the bell", 1, 2, 3, CivicPlot.Rules.SMALL),
        HEART("the heart", 3, 3, 3, CivicPlot.Rules.HEART);

        public final String words;
        public final int w, d, tall;
        final CivicPlot.Rules rules;

        Piece(String words, int w, int d, int tall, CivicPlot.Rules rules) {
            this.words = words;
            this.w = w;
            this.d = d;
            this.tall = tall;
            this.rules = rules;
        }
    }

    /** A plot: the piece, the column of its first cell (at the height somebody stands on it), which way it faces (its
     *  front is that way), and the verdict on it. */
    public record Plot(Piece piece, BlockPos origin, Direction facing, CivicPlot.Verdict verdict) {
        /** A cell of the plot, at the height somebody stands: {@code i} along (to the right as you face it), {@code j}
         *  deep (0 the piece's own row, then the room in front of it). */
        public BlockPos cell(int i, int j) {
            return origin.relative(right(facing), i).relative(facing, j);
        }

        /** The height somebody stands at on it (the level's top block, plus one). */
        public int floor() {
            return verdict.level() + 1;
        }

        public boolean ready() {
            return verdict.ready();
        }

        /** The middle of the piece's own row. */
        public BlockPos middle() {
            return cell(piece.w / 2, 0);
        }

        /** The middle of its front, where somebody stands to use it. */
        public BlockPos front() {
            return cell(piece.w / 2, piece.d - 1);
        }
    }

    /** What the world paves a village's streets with besides worn earth (a desert village's smooth sandstone). */
    public static boolean paving(BlockState s) {
        return s.is(Blocks.SMOOTH_SANDSTONE) || s.is(Blocks.SMOOTH_RED_SANDSTONE);
    }

    /** To the right as you face this way (the board's columns run so: VillageBoardBlock.right). */
    static Direction right(Direction facing) {
        return facing.getCounterClockWise();
    }

    private static final Direction[] FACINGS = { Direction.SOUTH, Direction.WEST, Direction.NORTH, Direction.EAST };

    // ------------------------------------------------------------------ finding

    /**
     * The best plot for a piece round this heart, out to {@code radius} blocks: the best that will do as it is, or, if
     * none will, the best that wants the least work. {@code facing}: the way it must face (null: whichever is best, the
     * heart's way first). {@code keepOff}: columns it may not take (another piece's), as BlockPos.asLong(x, 0, z).
     * Null if there is nowhere at all.
     */
    @Nullable
    public static Plot find(ServerLevel level, BlockPos heart, Piece piece, int radius, @Nullable Direction facing,
                            Set<Long> keepOff) {
        long t0 = System.nanoTime();
        int reach = radius + Math.max(piece.w, piece.d) + 4;
        Ground g = new Ground(level, heart, reach, piece != Piece.HEART);
        Plot best = null;
        double bestScore = Double.MAX_VALUE;
        int tried = 0;
        for (int r = 0; r <= radius; r++) {
            if (r - 1 > bestScore) break;                     // nothing further out can beat it on distance alone
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                    if (r > 10 && ((dx | dz) & 1) != 0) continue;    // further out, every other column will do
                    for (Direction f : FACINGS) {
                        if (facing != null && f != facing) continue;
                        // The plot centred on this column: its first cell back by half its width and depth.
                        int ox = heart.getX() + dx, oz = heart.getZ() + dz;
                        Direction rt = right(f);
                        ox -= rt.getStepX() * (piece.w / 2) + f.getStepX() * (piece.d / 2);
                        oz -= rt.getStepZ() * (piece.w / 2) + f.getStepZ() * (piece.d / 2);
                        tried++;
                        Plot p = judge(g, heart, piece, ox, oz, f, keepOff);
                        if (p == null || !p.verdict().fit()) continue;
                        double s = p.verdict().score() + facingCost(heart, p);
                        if (s < bestScore) {
                            bestScore = s;
                            best = p;
                        }
                    }
                }
            }
        }
        long ms = (System.nanoTime() - t0) / 1_000_000L;
        boolean loud = piece == Piece.BOARD || piece == Piece.HEART || ms > 20;   // the small pieces, asked again and again, quietly
        if (loud || LOG.isDebugEnabled()) LOG.info("[MCA-CIVIC] {} round {}: {} plots tried in {} ms; {}", piece.words, heart.toShortString(), tried, ms,
            best == null ? "nowhere" : best.origin().toShortString() + " facing " + best.facing() + " (" + best.verdict().why()
                + ", score " + Math.round(bestScore) + (best.ready() ? "" : ", work " + best.verdict().work()) + ")");
        return best;
    }

    /** A board is read from the square: one that turns its back on the heart is passed over unless it is much better. */
    private static double facingCost(BlockPos heart, Plot p) {
        if (p.piece() == Piece.HEART) return 0.0;
        BlockPos m = p.middle();
        double tx = heart.getX() - m.getX(), tz = heart.getZ() - m.getZ();
        double len = Math.sqrt(tx * tx + tz * tz);
        if (len < 1.0) return 0.0;
        double dot = (tx * p.facing().getStepX() + tz * p.facing().getStepZ()) / len;
        return (1.0 - dot) * (p.piece() == Piece.BOARD ? 3.0 : 1.0);
    }

    /** The verdict on one plot, its first cell at this column, facing so. Null if it is off the ground read. */
    @Nullable
    public static Plot check(ServerLevel level, BlockPos heart, Piece piece, BlockPos origin, Direction facing) {
        return check(level, heart, piece, origin, facing, false);
    }

    /** The same; {@code asItStands}: what grows on it is not held against it (a spot chosen by the town's plan clears
     *  its own grass and saplings as it goes up). */
    @Nullable
    public static Plot check(ServerLevel level, BlockPos heart, Piece piece, BlockPos origin, Direction facing, boolean asItStands) {
        Ground g = new Ground(level, origin, Math.max(piece.w, piece.d) + 8, piece != Piece.HEART);
        g.noGrowth = asItStands;
        return judge(g, heart, piece, origin.getX(), origin.getZ(), facing, Set.of());
    }

    /** [colony485] The same, a spot on the town's own square: its ground is trodden bare from wall to wall, and that is no path of anybody's. */
    @Nullable
    public static Plot checkOnSquare(ServerLevel level, BlockPos heart, Piece piece, BlockPos origin, Direction facing) {
        Ground g = new Ground(level, origin, Math.max(piece.w, piece.d) + 8, piece != Piece.HEART);
        g.noGrowth = true;
        g.square = true;
        return judge(g, heart, piece, origin.getX(), origin.getZ(), facing, Set.of());
    }

    @Nullable
    private static Plot judge(Ground g, BlockPos heart, Piece piece, int ox, int oz, Direction f, Set<Long> keepOff) {
        int w = piece.w, d = piece.d, n = w * d;
        Direction rt = right(f);
        CivicPlot.Reading r = new CivicPlot.Reading();
        r.w = w;
        r.d = d;
        r.ground = new int[n];
        r.kind = new byte[n];
        r.growth = new int[n];
        r.overhead = new boolean[n];
        r.rowMayBePath = piece == Piece.HEART || g.square;
        int x0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE, rowHi = Integer.MIN_VALUE;
        for (int j = 0; j < d; j++) {
            for (int i = 0; i < w; i++) {
                int x = ox + rt.getStepX() * i + f.getStepX() * j, z = oz + rt.getStepZ() * i + f.getStepZ() * j;
                int c = g.index(x, z);
                if (c < 0) return null;
                if (!keepOff.isEmpty() && keepOff.contains(BlockPos.asLong(x, 0, z))) return null;
                int k = j * w + i;
                byte kind = g.kind(c);
                if (kind != CivicPlot.VOID && g.house[c] && kind != CivicPlot.PATH) kind = CivicPlot.BUILT;   // a house's own ground
                r.kind[k] = kind;
                r.ground[k] = g.top[c];
                r.growth[k] = g.noGrowth ? 0 : g.growth[c];
                x0 = Math.min(x0, x); x1 = Math.max(x1, x); z0 = Math.min(z0, z); z1 = Math.max(z1, z);
                if (kind == CivicPlot.VOID) continue;
                lo = Math.min(lo, g.top[c]);
                hi = Math.max(hi, g.top[c]);
                if (j == 0) rowHi = Math.max(rowHi, g.top[c]);
            }
        }
        if (lo == Integer.MAX_VALUE) return null;
        // Ground no plot may have rules it out at once (most plots in a village), before the rest is read.
        for (int k = 0; k < n; k++) {
            byte kind = r.kind[k];
            if (kind == CivicPlot.VOID || kind == CivicPlot.BUILT || kind == CivicPlot.WET || kind == CivicPlot.FARM
                    || (k < w && kind == CivicPlot.PATH && !r.rowMayBePath)) {
                boolean own = k < w;
                String why = kind == CivicPlot.VOID ? "not loaded" : kind == CivicPlot.PATH ? "on a path"
                    : kind == CivicPlot.BUILT ? (own ? "on something built" : "something built in front")
                    : kind == CivicPlot.WET ? (own ? "in water" : "water in front") : (own ? "on farmland" : "farmland in front");
                return new Plot(piece, new BlockPos(ox, rowHi + 1, oz), f, CivicPlot.Verdict.no(why));
            }
        }
        // Anything built over the plot, up to its headroom above the highest column (a roof, an awning, a lamp).
        for (int k = 0; k < n; k++) {
            int i = k % w, j = k / w;
            int x = ox + rt.getStepX() * i + f.getStepX() * j, z = oz + rt.getStepZ() * i + f.getStepZ() * j;
            int c = g.index(x, z);
            r.overhead[k] = g.builtBetween(c, Math.min(lo, r.ground[k]) + 1, hi + piece.tall + 1);
        }
        // Round it: what stands against it, the doors, the fields and water, the drop beyond it.
        int level = rowHi;
        for (int x = x0 - 4; x <= x1 + 4; x++) {
            for (int z = z0 - 4; z <= z1 + 4; z++) {
                int ring = Math.max(Math.max(x0 - x, x - x1), Math.max(z0 - z, z - z1));
                if (ring <= 0) continue;
                int c = g.index(x, z);
                if (c < 0) continue;
                byte kind = g.kind(c);
                boolean inLine = (x >= x0 && x <= x1) || (z >= z0 && z <= z1);
                if (g.doorBetween(c, level - 1, level + 3) && (ring <= 2 || (inLine && ring <= 4))) r.doorNear++;
                if (ring > 2) continue;
                if (ring == 1 && (g.builtBetween(c, lo, hi + Math.max(3, piece.tall)) || (g.house[c] && kind != CivicPlot.PATH))) r.builtNear++;
                if (kind == CivicPlot.FARM) r.farmNear++;
                if (kind == CivicPlot.WET) r.wetNear++;
                if (kind != CivicPlot.VOID && kind != CivicPlot.WET) r.cliff = Math.max(r.cliff, level - g.top[c]);
            }
        }
        int steps = Integer.MAX_VALUE;
        for (int i = 0; i < w; i++) {
            int j = d - 1;
            int x = ox + rt.getStepX() * i + f.getStepX() * j, z = oz + rt.getStepZ() * i + f.getStepZ() * j;
            int c = g.index(x, z);
            if (c >= 0 && g.pathDist()[c] >= 0) steps = Math.min(steps, g.pathDist()[c]);
        }
        r.pathSteps = steps == Integer.MAX_VALUE ? -1 : steps;
        r.pathsAround = g.paths > 0;
        double mx = (x0 + x1) / 2.0, mz = (z0 + z1) / 2.0;
        r.heartDistance = Math.sqrt((mx - heart.getX()) * (mx - heart.getX()) + (mz - heart.getZ()) * (mz - heart.getZ()));
        CivicPlot.Verdict v = CivicPlot.judge(r, piece.rules);
        if (v.ready()) {                                       // the sky looked at only where it would make the difference
            BlockPos mid = new BlockPos(ox + rt.getStepX() * (w / 2), rowHi + 1, oz + rt.getStepZ() * (w / 2));
            r.sky = g.level.canSeeSky(mid.above());
            if (!r.sky) v = CivicPlot.judge(r, piece.rules);
        }
        return new Plot(piece, new BlockPos(ox, v.fit() ? v.level() + 1 : rowHi + 1, oz), f, v);
    }

    // ------------------------------------------------------------------ the ground, read

    /** The ground round a spot, read a column at a time as it is asked for, and kept for the one search. */
    static final class Ground {
        final ServerLevel level;
        final int x0, z0, size, baseY;
        final int[] top;
        final byte[] kind;
        final int[] growth;
        final long[] built, doors;
        final boolean[] read, house;
        int paths = -1;
        boolean noGrowth;
        /** [colony485] Its spots are on the town's own square. */
        boolean square;
        private int[] pathDist;

        Ground(ServerLevel level, BlockPos centre, int reach, boolean houses) {
            this.level = level;
            this.size = 2 * reach + 1;
            this.x0 = centre.getX() - reach;
            this.z0 = centre.getZ() - reach;
            this.baseY = centre.getY() - 24;
            int n = size * size;
            top = new int[n];
            kind = new byte[n];
            growth = new int[n];
            built = new long[n];
            doors = new long[n];
            read = new boolean[n];
            house = new boolean[n];
            if (houses) markHouses();
        }

        int index(int x, int z) {
            int i = x - x0, k = z - z0;
            if (i < 0 || k < 0 || i >= size || k >= size) return -1;
            return i * size + k;
        }

        byte kind(int c) {
            if (!read[c]) read(c);
            return kind[c];
        }

        boolean builtBetween(int c, int ya, int yb) {
            if (!read[c]) read(c);
            return bits(built[c], ya, yb);
        }

        boolean doorBetween(int c, int ya, int yb) {
            if (!read[c]) read(c);
            return bits(doors[c], ya, yb);
        }

        private boolean bits(long mask, int ya, int yb) {
            if (mask == 0L) return false;
            for (int y = Math.max(ya, baseY); y <= Math.min(yb, baseY + 63); y++) {
                if ((mask & (1L << (y - baseY))) != 0L) return true;
            }
            return false;
        }

        private void mark(long[] masks, int c, int y) {
            if (y >= baseY && y <= baseY + 63) masks[c] |= 1L << (y - baseY);
        }

        /** One column: down from its top to its earth, noting what is built on the way, what grows, and what tops it. */
        private void read(int c) {
            read[c] = true;
            int x = x0 + c / size, z = z0 + c % size;
            LevelChunk chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
            if (chunk == null) {
                kind[c] = CivicPlot.VOID;
                return;
            }
            BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
            int y = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x & 15, z & 15);
            int floor = Math.max(level.getMinBuildHeight(), Math.min(y, baseY + 63) - 96);
            for (; y > floor; y--) {
                BlockState s = chunk.getBlockState(m.set(x, y, z));
                if (s.isAir()) continue;
                if (Terraform.wet(s)) { top[c] = y; kind[c] = CivicPlot.WET; return; }
                if (s.is(Blocks.DIRT_PATH)) { top[c] = y; kind[c] = CivicPlot.PATH; return; }
                if (paving(s) && built[c] == 0L) {                    // a street the world paved (a desert village's)
                    BlockState under = chunk.getBlockState(m.set(x, y - 1, z));
                    if (!under.isAir() && under.getFluidState().isEmpty()) { top[c] = y; kind[c] = CivicPlot.PATH; return; }
                }
                if (s.is(Blocks.FARMLAND)) { top[c] = y; kind[c] = CivicPlot.FARM; return; }
                if (Terraform.earth(s) && !(houseEarth(s) && builtUnder(chunk, m, x, y, z))) { top[c] = y; kind[c] = CivicPlot.EARTH; return; }
                if (s.is(Blocks.DARK_OAK_LOG) && post(chunk, m)) continue;   // a board's post, not a tree
                if (tree(chunk, m, s)) { growth[c]++; continue; }
                if (s.is(BlockTags.CROPS)) continue;                   // its farmland is under it
                if (Terraform.growth(s) && !s.is(BlockTags.LOGS) && !s.is(BlockTags.LEAVES)) continue;   // grass, flowers, snow
                mark(built, c, y);
                if (s.is(BlockTags.DOORS)) mark(doors, c, y);
            }
            top[c] = floor;
            kind[c] = CivicPlot.BUILT;
        }

        /** Earth a village's houses are built of (a desert's sandstone, a snowy village's snow and ice, terracotta). */
        private static boolean houseEarth(BlockState s) {
            return s.is(Blocks.SANDSTONE) || s.is(Blocks.RED_SANDSTONE) || s.is(Blocks.SNOW_BLOCK) || s.is(Blocks.PACKED_ICE)
                || s.is(Blocks.BLUE_ICE) || s.is(BlockTags.TERRACOTTA);
        }

        /** Something built under this block, within three: it is part of what was built, not the ground. */
        private boolean builtUnder(LevelChunk chunk, BlockPos.MutableBlockPos m, int x, int y, int z) {
            for (int d = 1; d <= 3; d++) {
                BlockState b = chunk.getBlockState(m.set(x, y - d, z));
                if (!b.isAir() && !Terraform.natural(b) && !b.is(Blocks.DIRT_PATH) && !b.is(Blocks.FARMLAND)) {
                    m.set(x, y, z);
                    return true;
                }
            }
            m.set(x, y, z);
            return false;
        }

        /** A post of a board (old or standing): a dark oak log with no leaves round it. */
        private boolean post(LevelChunk chunk, BlockPos.MutableBlockPos m) {
            int x = m.getX(), y = m.getY(), z = m.getZ();
            for (int dy = -2; dy <= 3; dy++) {
                for (Direction d : Direction.values()) {
                    BlockPos q = new BlockPos(x, y + dy, z).relative(d);
                    LevelChunk c = level.getChunkSource().getChunkNow(q.getX() >> 4, q.getZ() >> 4);
                    if (c != null && c.getBlockState(q).is(BlockTags.LEAVES)) return false;
                }
            }
            return true;
        }

        /** A tree's log or leaf, which may be felled: leaves the world grew, and a log of a trunk with nothing built
         *  beside it (a house's corner post is a log too). */
        private boolean tree(LevelChunk chunk, BlockPos.MutableBlockPos m, BlockState s) {
            if (s.is(BlockTags.LEAVES)) return !s.hasProperty(LeavesBlock.PERSISTENT) || !s.getValue(LeavesBlock.PERSISTENT);
            if (!s.is(BlockTags.LOGS) || !Terraform.growth(s)) return false;
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockPos p = m.relative(d);
                LevelChunk side = (p.getX() >> 4) == chunk.getPos().x && (p.getZ() >> 4) == chunk.getPos().z ? chunk
                    : level.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4);
                if (side == null) continue;
                BlockState n = side.getBlockState(p);
                if (n.isAir() || n.is(BlockTags.LEAVES) || Terraform.natural(n)) continue;
                return false;
            }
            return true;
        }

        /** Steps on foot from each column to the nearest path, over ground somebody can walk (a step up or down at a
         *  time, room overhead); -1 where none is reached within thirty. */
        int[] pathDist() {
            if (pathDist != null) return pathDist;
            int n = size * size;
            pathDist = new int[n];
            java.util.Arrays.fill(pathDist, -1);
            ArrayDeque<Integer> q = new ArrayDeque<>();
            paths = 0;
            for (int c = 0; c < n; c++) {
                if (kind(c) == CivicPlot.PATH) {
                    pathDist[c] = 0;
                    q.add(c);
                    paths++;
                }
            }
            while (!q.isEmpty()) {
                int c = q.poll();
                if (pathDist[c] >= 30) continue;
                int cx = c / size, cz = c % size;
                for (Direction d : Direction.Plane.HORIZONTAL) {
                    int nx = cx + d.getStepX(), nz = cz + d.getStepZ();
                    if (nx < 0 || nz < 0 || nx >= size || nz >= size) continue;
                    int o = nx * size + nz;
                    if (pathDist[o] >= 0) continue;
                    byte k = kind(o);
                    if (k != CivicPlot.EARTH && k != CivicPlot.PATH) continue;
                    if (Math.abs(top[o] - top[c]) > 1 || builtBetween(o, top[o] + 1, top[o] + 2)) continue;
                    pathDist[o] = pathDist[c] + 1;
                    q.add(o);
                }
            }
            return pathDist;
        }

        /** The houses of a village the world built: the ground of its rigid pieces (houses, the well, the farms, the
         *  lamps; not its streets), never levelled under or built on, whatever they are made of (a desert house of
         *  sandstone reads as earth). */
        private void markHouses() {
            Set<Long> starts = new HashSet<>();
            List<BoundingBox> boxes = new ArrayList<>();
            var registry = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
            for (int cx = x0 >> 4; cx <= (x0 + size) >> 4; cx++) {
                for (int cz = z0 >> 4; cz <= (z0 + size) >> 4; cz++) {
                    LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
                    if (chunk == null) continue;
                    for (var e : chunk.getAllReferences().entrySet()) {
                        Structure st = e.getKey();
                        if (!registry.wrapAsHolder(st).is(StructureTags.VILLAGE)) continue;
                        for (long at : e.getValue()) {
                            if (!starts.add(at)) continue;
                            ChunkAccess sc = level.getChunk(ChunkPos.getX(at), ChunkPos.getZ(at), ChunkStatus.STRUCTURE_STARTS, false);
                            if (sc == null) continue;
                            StructureStart start = sc.getStartForStructure(st);
                            if (start == null || !start.isValid()) continue;
                            for (StructurePiece p : start.getPieces()) {
                                if (p instanceof PoolElementStructurePiece pe
                                        && pe.getElement().getProjection() == StructureTemplatePool.Projection.RIGID) {
                                    boxes.add(p.getBoundingBox());
                                }
                            }
                        }
                    }
                }
            }
            for (BoundingBox b : boxes) {
                for (int x = Math.max(b.minX(), x0); x <= Math.min(b.maxX(), x0 + size - 1); x++) {
                    for (int z = Math.max(b.minZ(), z0); z <= Math.min(b.maxZ(), z0 + size - 1); z++) {
                        house[index(x, z)] = true;
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------------ making it ready

    /**
     * Make a plot ready for its piece: what grows on it cleared, its earth cut down or built up to the level (only what
     * the world put there: Terraform.shape, which leaves any column with something built in it as it is), plants
     * cleared round its edge, and a path worn from its front to the nearest path. Seen and heard as it is done. The town
     * (if any) is told in its chronicle. Returns the blocks changed.
     */
    public static int prepare(ServerLevel level, @Nullable Villages.Village v, Plot p) {
        if (p.ready() || !p.verdict().fit()) return 0;
        GroundCrew.Job j = groundwork(level, v, "now:" + p.piece() + ":" + p.origin().asLong(), p, null);
        if (!j.done) GroundCrew.allAtOnce(level, j, "asked for at once");
        GroundCrew.forget(j.key);
        return j.byFolk + j.atOnce;
    }

    /**
     * [convert] The groundwork for a plot started (GroundCrew): its trees felled whole, its ground brought level and its
     * edge feathered out, dug by a hand of the town where a player could see it and done at once where nobody could; a
     * path worn from its front to the nearest path when it is done, and then {@code then}. The job (done, if it was done
     * at once or there was nothing to do).
     */
    public static GroundCrew.Job groundwork(ServerLevel level, @Nullable Villages.Village v, String key, Plot p, @Nullable Runnable then) {
        Runnable after = () -> {
            int worn = linkPath(level, p);
            if (worn > 0) LOG.info("[MCA-CIVIC] {} of path worn to {} at {}", worn, p.piece().words, p.origin().toShortString());
            if (then != null) then.run();
        };
        return GroundCrew.start(level, v, key, p.piece().words, columns(p, 0), p.verdict().level(), 3, after);
    }

    /** Grass, flowers, saplings and snow over this spot, cleared (never a log or anything built). */
    private static int clearPlants(ServerLevel level, BlockPos from, int tall) {
        int n = 0;
        for (int y = 0; y < tall; y++) {
            BlockPos q = from.above(y);
            BlockState s = level.getBlockState(q);
            if (s.isAir() || !Terraform.growth(s) || s.is(BlockTags.LOGS) || s.is(BlockTags.LEAVES) || !s.getFluidState().isEmpty()) continue;
            level.setBlock(q, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            n++;
        }
        return n;
    }

    /** The soil the plot is dressed in: what most of it is topped with now (grass, sand, snow...). */
    private static Block surfaceOf(ServerLevel level, Plot p) {
        java.util.Map<Block, Integer> count = new java.util.HashMap<>();
        for (int j = 0; j < p.piece().d; j++) {
            for (int i = 0; i < p.piece().w; i++) {
                BlockPos at = p.cell(i, j);
                BlockState s = level.getBlockState(new BlockPos(at.getX(), Terraform.groundY(level, at.getX(), at.getZ()), at.getZ()));
                Block b = Terraform.top(Terraform.topOf(s));
                if (Terraform.topOf(s) == Terraform.ROCK || Terraform.topOf(s) == 0) b = Blocks.GRASS_BLOCK;
                count.merge(b, 1, Integer::sum);
            }
        }
        Block best = Blocks.GRASS_BLOCK;
        int most = 0;
        for (var e : count.entrySet()) if (e.getValue() > most) { most = e.getValue(); best = e.getKey(); }
        return best;
    }

    /** Soil a path may be worn into. */
    private static boolean wearable(BlockState s) {
        return s.is(Blocks.GRASS_BLOCK) || s.is(Blocks.DIRT) || s.is(Blocks.COARSE_DIRT) || s.is(Blocks.PODZOL)
            || s.is(Blocks.MYCELIUM) || s.is(Blocks.ROOTED_DIRT);
    }

    /**
     * A path worn from the plot's front to the nearest path, the shortest way on foot (a step up or down at a time,
     * room overhead, never over a field, water or anything built), at most twenty blocks. Returns the blocks worn.
     */
    static int linkPath(ServerLevel level, Plot p) {
        BlockPos start = p.front();
        int reach = 22;
        Ground g = new Ground(level, start, reach, false);
        int s0 = g.index(start.getX(), start.getZ());
        if (s0 < 0) return 0;
        int n = g.size * g.size;
        int[] from = new int[n];
        java.util.Arrays.fill(from, -2);
        ArrayDeque<Integer> q = new ArrayDeque<>();
        from[s0] = -1;
        q.add(s0);
        int found = -1;
        int[] dist = new int[n];
        Set<Long> plot = new HashSet<>();
        for (int j = 0; j < p.piece().d; j++) for (int i = 0; i < p.piece().w; i++) plot.add(BlockPos.asLong(p.cell(i, j).getX(), 0, p.cell(i, j).getZ()));
        while (!q.isEmpty()) {
            int c = q.poll();
            if (g.kind(c) == CivicPlot.PATH && c != s0) { found = c; break; }
            if (dist[c] >= 20) continue;
            int cx = c / g.size, cz = c % g.size;
            for (Direction d : Direction.Plane.HORIZONTAL) {
                int nx = cx + d.getStepX(), nz = cz + d.getStepZ();
                if (nx < 0 || nz < 0 || nx >= g.size || nz >= g.size) continue;
                int o = nx * g.size + nz;
                if (from[o] != -2) continue;
                byte k = g.kind(o);
                if (k != CivicPlot.EARTH && k != CivicPlot.PATH) continue;
                if (plot.contains(BlockPos.asLong(g.x0 + nx, 0, g.z0 + nz))) continue;
                if (Math.abs(g.top[o] - g.top[c]) > 1 || g.builtBetween(o, g.top[o] + 1, g.top[o] + 2)) continue;
                from[o] = c;
                dist[o] = dist[c] + 1;
                q.add(o);
            }
        }
        if (found < 0 || g.kind(s0) == CivicPlot.PATH) return 0;
        int worn = 0;
        for (int c = from[found]; c >= 0; c = from[c]) {
            int x = g.x0 + c / g.size, z = g.z0 + c % g.size;
            BlockPos topAt = new BlockPos(x, g.top[c], z);
            BlockState s = level.getBlockState(topAt);
            if (!wearable(s)) continue;
            BlockPos over = topAt.above();
            BlockState o = level.getBlockState(over);
            if (!o.isAir()) {
                if (!Terraform.growth(o) || o.is(BlockTags.LOGS) || o.is(BlockTags.LEAVES)) continue;
                level.setBlock(over, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            }
            level.setBlock(topAt, Blocks.DIRT_PATH.defaultBlockState(), Block.UPDATE_ALL);
            worn++;
        }
        return worn;
    }

    // ------------------------------------------------------------------ the heart

    /** The nearest bell to this spot within so many blocks (a village's meeting place), in loaded ground; null if none. */
    @Nullable
    public static BlockPos nearestBell(ServerLevel level, BlockPos near, int range) {
        BlockPos best = null;
        double bd = (double) range * range;
        for (int cx = (near.getX() - range) >> 4; cx <= (near.getX() + range) >> 4; cx++) {
            for (int cz = (near.getZ() - range) >> 4; cz <= (near.getZ() + range) >> 4; cz++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue;
                for (BlockEntity be : chunk.getBlockEntities().values()) {
                    if (!(be instanceof BellBlockEntity)) continue;
                    BlockPos p = be.getBlockPos();
                    if (Math.abs(p.getY() - near.getY()) > 24) continue;
                    double d = p.distSqr(near);
                    if (d < bd) { bd = d; best = p.immutable(); }
                }
            }
        }
        return best;
    }

    /**
     * [convert] Where the heart of a town taken over from the villagers goes: on open, level, walkable ground by their
     * meeting place (the bell), off the well and out of the houses and their doorways; the villager's own spot was used
     * before, and was as often as not inside a house. The spot as given if there is nowhere better.
     */
    public static BlockPos heartFor(ServerLevel level, BlockPos near) {
        BlockPos bell = nearestBell(level, near, 80);
        BlockPos around = bell != null ? bell : near;
        BlockPos from = around.atY(Terraform.groundY(level, around.getX(), around.getZ()) + 1);
        if (from.getY() <= level.getMinBuildHeight() + 1) from = around;
        Plot p = find(level, from, Piece.HEART, 24, null, Set.of());
        if (p == null) return near;
        BlockPos centre = p.middle().relative(p.facing(), 1);
        // Stood on the centre's own ground (a worn path's top, or the earth's), not the plot's highest.
        BlockPos at = centre.atY(level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, centre.getX(), centre.getZ()));
        LOG.info("[MCA-CIVIC] the heart of a town taken over: {} ({}; {} {})", at.toShortString(), p.verdict().why(),
            bell != null ? "by the bell at" : "near the villager at", around.toShortString());
        return at;
    }

    // ------------------------------------------------------------------ the other pieces

    /** A town taken over from the villagers (VillagerTakeover), by its notes. */
    public static final String TAKEN_NOTE = "civic.takenOver";
    /** Where the town's bell was hung off the plan's spot, by its notes. */
    static final String BELL_NOTE = "civic.bell";

    /** The columns no small piece takes: the board, its posts and the ground in front of it, and the heart. */
    public static Set<Long> keepOff(Villages.Village v) {
        Set<Long> out = keepOffBoard(v);
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) out.add(BlockPos.asLong(v.centre().getX() + dx, 0, v.centre().getZ() + dz));
        return out;
    }

    /** The board's columns, its posts' and the ground in front of it. */
    static Set<Long> keepOffBoard(Villages.Village v) {
        Set<Long> out = new HashSet<>();
        BlockPos board = VillageBoards.boardOf(v.id());
        Direction f = VillageBoards.facingOf(v.id());
        if (board != null && f != null) {
            for (int c = -1; c <= com.jrpetty.mcassistant.block.VillageBoardBlock.WIDE; c++) {
                for (int j = -1; j <= 3; j++) {
                    BlockPos q = board.relative(right(f), c).relative(f, j);
                    out.add(BlockPos.asLong(q.getX(), 0, q.getZ()));
                }
            }
        }
        return out;
    }

    /** The town's bell where it hangs off the plan's spot: where it was hung (noted), or, in a town taken over from the
     *  villagers, their own bell by the heart. Null if neither. */
    @Nullable
    public static BlockPos bellOf(ServerLevel level, Villages.Village v) {
        String noted = com.jrpetty.mcassistant.village.Ledger.note(v.id(), BELL_NOTE);
        if (noted != null) {
            try {
                BlockPos p = BlockPos.of(Long.parseLong(noted));
                if (Arrived.at(level, p) && level.getBlockState(p).is(Blocks.BELL)) return p;
            } catch (NumberFormatException ignored) {
                // an old note: looked for afresh
            }
        }
        if (com.jrpetty.mcassistant.village.Ledger.note(v.id(), TAKEN_NOTE) != null) return nearestBell(level, v.centre(), 32);
        return null;
    }

    /** The bell hung here, off the plan's spot: noted, so it is found again. */
    public static void bellHung(Villages.Village v, BlockPos bell) {
        com.jrpetty.mcassistant.village.Ledger.note(v.id(), BELL_NOTE, Long.toString(bell.asLong()));
    }

    /** Will the plan's spot do for the bell's plinth (nothing built against it, not on a path or a field, no door by
     *  it), whichever way its ringer stands? */
    public static boolean bellSpotOk(ServerLevel level, Villages.Village v, BlockPos floor) {
        for (Direction f : FACINGS) {
            Plot p = check(level, v.centre(), Piece.BELL, floor, f, true);
            if (p == null || p.verdict().fit() || p.verdict().why().startsWith("too ")) return true;
        }
        return false;
    }

    /** The best plot round the heart for the bell. */
    @Nullable
    public static Plot bellPlot(ServerLevel level, Villages.Village v) {
        return find(level, v.centre(), Piece.BELL, 16, null, keepOff(v));
    }

    /** Where the first stores chest of a town with none goes: the best plot by the heart. Null if none within twelve. */
    @Nullable
    public static Plot storesPlot(ServerLevel level, Villages.Village v) {
        return find(level, v.centre(), Piece.CHEST, 12, null, keepOffBoard(v));
    }

    // ------------------------------------------------------------------ the town's buildings, in a village taken over

    /** Was this town taken over from the villagers (its ground their village, houses, paths and fields and all)? */
    public static boolean takenOver(java.util.UUID village) {
        return com.jrpetty.mcassistant.village.Ledger.note(village, TAKEN_NOTE) != null;
    }

    /**
     * [convert] What keeps a building's lot (centred here, so many blocks each way) off the villagers' own ground in a
     * town taken over from them: one of their houses (its walls, its ground), a path, a field, water, a door, a bed or a
     * workstation inside the lot or right against it. Null if nothing does. The plan's own test (Villages.groundFor) lets a
     * fifth of a lot be built on, and nothing under its floor was looked at, so the storehouse went up over the villagers'
     * farm, across their paths and into the corner of a house.
     */
    @Nullable
    public static String lotOnTheirGround(ServerLevel level, int x, int z, int hx, int hz) {
        if (level.getChunkSource().getChunkNow(x >> 4, z >> 4) == null) return null;
        Ground g = new Ground(level, new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z), Math.max(hx, hz) + 2, true);
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
        for (int dx = -hx; dx <= hx; dx++) {
            for (int dz = -hz; dz <= hz; dz++) {
                int c = g.index(x + dx, z + dz);
                if (c < 0) continue;
                byte k = g.kind(c);
                if (k == CivicPlot.VOID) return null;                     // not loaded: the plan's own test waits for it
                if (g.house[c]) return "their houses";
                if (k == CivicPlot.PATH) return "their paths";
                if (k == CivicPlot.FARM) return "their fields";
                if (k == CivicPlot.WET) return "water";
                lo = Math.min(lo, g.top[c]);
                hi = Math.max(hi, g.top[c]);
            }
        }
        if (lo == Integer.MAX_VALUE) return null;
        for (int dx = -hx - 1; dx <= hx + 1; dx++) {
            for (int dz = -hz - 1; dz <= hz + 1; dz++) {
                int c = g.index(x + dx, z + dz);
                if (c < 0 || g.kind(c) == CivicPlot.VOID) continue;
                boolean edge = Math.abs(dx) > hx || Math.abs(dz) > hz;
                if (g.doorBetween(c, lo - 1, hi + 3)) return "their doors";
                if (g.builtBetween(c, lo + 1, hi + 4)) return edge ? "against their houses" : "their houses";
                if (edge && g.house[c]) return "against their houses";
            }
        }
        return null;
    }

    /**
     * [convert] Is this block one of the villagers' own, in a town taken over from them: a block of what their houses are
     * built of that also reads as earth (snow, packed ice, sandstone, terracotta: a snowy or desert house), or anything
     * inside one of their houses, their well or their farms (the rigid pieces of the village the world built)? Such a block
     * is never dug out by the town's tidying, whatever it reads as. False in any other town.
     */
    public static boolean theirs(ServerLevel level, Villages.Village v, BlockPos p, BlockState s) {
        if (!takenOver(v.id())) return false;
        if (s.is(Blocks.SNOW_BLOCK) || s.is(Blocks.PACKED_ICE) || s.is(Blocks.BLUE_ICE) || s.is(BlockTags.TERRACOTTA)
                || s.is(Blocks.SANDSTONE) || s.is(Blocks.RED_SANDSTONE)) return true;
        StructureStart start = level.structureManager().getStructureWithPieceAt(p, StructureTags.VILLAGE);
        if (start == null || !start.isValid()) return false;
        for (StructurePiece piece : start.getPieces()) {
            if (piece instanceof PoolElementStructurePiece pe && pe.getElement().getProjection() == StructureTemplatePool.Projection.RIGID
                    && piece.getBoundingBox().isInside(p)) return true;
        }
        return false;
    }

    /** [convert] In a town taken over from the villagers: is anything of theirs (not earth, plants, water or a worn path)
     *  right beside this block of ground, or on it, so that cutting it down or banking it up would undermine a house, a
     *  well or a field? False in any other town. */
    public static boolean besideTheirs(ServerLevel level, Villages.Village v, BlockPos ground) {
        if (!takenOver(v.id())) return false;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                for (int dy = -1; dy <= 3; dy++) {
                    BlockState s = level.getBlockState(ground.offset(dx, dy, dz));
                    if (s.isAir() || s.is(Blocks.DIRT_PATH)) continue;
                    if (s.is(Blocks.FARMLAND) || !Terraform.natural(s) || (s.is(BlockTags.LOGS) && dy > 0)) return true;
                }
            }
        }
        return false;
    }

    /** May a chest be set down here without blocking a door or a path (a store chest added beside the others)? */
    public static boolean chestSpotOk(ServerLevel level, BlockPos p) {
        if (level.getBlockState(p.below()).is(Blocks.DIRT_PATH) || level.getBlockState(p.below()).is(Blocks.FARMLAND)) return false;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            for (int dy = -1; dy <= 1; dy++) {
                if (level.getBlockState(p.relative(d).above(dy)).is(BlockTags.DOORS)) return false;
            }
        }
        return true;
    }

    /** How a column round a spot reads (its top, what tops it, what is built in it), for the log and the tests. */
    public static String describe(ServerLevel level, BlockPos centre, int x, int z) {
        Ground g = new Ground(level, centre, Math.max(Math.abs(x - centre.getX()), Math.abs(z - centre.getZ())) + 1, true);
        int c = g.index(x, z);
        if (c < 0) return "off the ground read";
        byte k = g.kind(c);
        StringBuilder b = new StringBuilder("kind " + k + " top " + g.top[c] + " growth " + g.growth[c] + (g.house[c] ? " house" : "") + " built at");
        for (int y = g.baseY; y <= g.baseY + 63; y++) if ((g.built[c] & (1L << (y - g.baseY))) != 0L) b.append(' ').append(y);
        return b.toString();
    }

    /** The columns a plot takes, and those in front of it (to keep other pieces off them), as BlockPos.asLong(x, 0, z). */
    public static Set<Long> columns(Plot p, int margin) {
        Set<Long> out = new HashSet<>();
        for (int j = -margin; j < p.piece().d + margin; j++) {
            for (int i = -margin; i < p.piece().w + margin; i++) {
                BlockPos c = p.cell(i, j);
                out.add(BlockPos.asLong(c.getX(), 0, c.getZ()));
            }
        }
        return out;
    }
}
