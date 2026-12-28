package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * The town's mine: one stretch of rock out beyond the town, beyond the whole of its plan (a hundred-odd blocks
 * from the heart, TownDigs), where all its miners work side by side.
 *
 * <p>Each miner used to find its own plot, wherever its look round happened to land, just outside the town
 * as it stood that day. The town grew and the plots did not move: a staircase cut down from the middle of a
 * plot the town had since built over took up the floor of a house, and in one town the square. Now a town
 * has one mine, chosen once on the best rock out of its way, laid out in faces a miner's plot across (a
 * square seventeen blocks wide). Each miner works a face of it; the faces lie side by side, so their stairs
 * and galleries run into one another and the ground is dug out between them, down and across. A face
 * worked out is marked so, and its miner takes the next free one, a ring further out and away from the town:
 * the mine spreads as it is dug. [mine7] The faces it may spread over are set aside for it when it is opened, for good
 * (MineGround): the town plans round them, and the mine works them however the town grows round it. How deep each face
 * goes is the age's and the ore's question (VillageFolkEntity.seekTheSeam): the iron, the coal when the age
 * is short of it, the diamonds only when the age wants them.
 */
public final class TownMine {

    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();

    private TownMine() {}

    /** A face is one miner's plot: a square of radius eight. */
    public static final int PITCH = 17;
    /** How far out the faces go round the first one: a mine of nine faces across, at most. */
    public static final int MOST_RING = 4;
    /** The mine's first face is this far from the heart, at the least... */
    public static final int NEAREST = 50;
    /** ...and no further than this, unless the town has grown out to it. */
    public static final int FARTHEST = 110;

    // ------------------------------------------------------------------ the site

    /**
     * The middle of the mine's first face, chosen once and kept with the world: on the best rock in a ring
     * a hundred-odd blocks out, beyond the whole of the town's plan ([mine7] TownDigs.PLAN_REACH), outside the town, off the
     * farmland, short of the border with a neighbour, never on water. The rock is weighed by `stony` (the
     * caller's look at the stone under a spot) and by height, a hill having more rock above the seams.
     * Null when no ground round about is loaded and fit.
     */
    @Nullable
    public static BlockPos site(ServerLevel level, UUID village, BlockPos heart, Predicate<BlockPos> stony) {
        BlockPos kept = kept(village);
        // [mine7] Kept for good, wherever the town grows (its ground set aside: MineGround); an older world's mine set aside
        // as it stands.
        if (kept != null) {
            if (!MineGround.has(village)) MineGround.reserve(level, village, heart, kept, true);
            return kept;
        }
        // [mine7] Beyond the town's whole plan, as it will grow (three rings of lots), with a margin: the mine was
        // opened just past the town of the day, and the town grew over its stairs.
        int near = Math.max(Math.max(NEAREST, Villages.townReach(village) + PITCH / 2 + 8), TownDigs.PLAN_REACH + TownDigs.MARGIN + PITCH / 2 + 2);
        int far = Math.max(FARTHEST, near + 60);
        if (Settlers.live() && !lookedRound(level, village, heart, near + 16)) return null;   // [0.380.0] the ground seen first
        List<Place> places = new ArrayList<>();
        for (int d = near; d <= far; d += 8) {
            for (int b = 0; b < 16; b++) {
                double a = b * Math.PI / 8.0;
                int x = heart.getX() + (int) Math.round(Math.cos(a) * d);
                int z = heart.getZ() + (int) Math.round(Math.sin(a) * d);
                if (!Arrived.here(level, x >> 4, z >> 4)) continue;
                BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(x, 0, z));
                if (!fit(level, village, heart, top)) continue;
                places.add(new Place(top, placeScore(level, village, heart, top, stony.test(top), d, near)));   // [ground3]
            }
        }
        BlockPos best = pick(level, heart, places);
        if (best == null) return null;                              // [mine7] nowhere fit loaded yet: the miners wait
        LOOKING.remove(village);
        Ledger.note(village, "mine.site", best.getX() + "," + best.getZ());
        Villages.tell(village, level.getDayTime() / 24000L, "the town's mine was opened, out at " + best.getX() + ", " + best.getZ());
        MineGround.reserve(level, village, heart, best, false);   // [mine7] its whole ground set aside for it, for good
        return best;
    }

    // ------------------------------------------------------------------ [0.380.0] the ground seen before the mine is chosen

    /** A new town's look round for its mine: since when, when it last asked for ground, and the chunks it has asked for. */
    private static final class Looking {
        final long since;
        long asked = Long.MIN_VALUE;
        final it.unimi.dsi.fastutil.longs.LongOpenHashSet chunks = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();

        Looking(long since) { this.since = since; }
    }

    private static final java.util.Map<UUID, Looking> LOOKING = new java.util.concurrent.ConcurrentHashMap<>();
    /** How long a town looks round before it makes do with what it has seen, and how long the ground asked for is kept. */
    private static final int LOOK_MOST = 3600, KEPT = 4800;
    /** How many chunks of it may be on their way at once. */
    private static final int LOOK_AT_ONCE = 24;
    private static final net.minecraft.server.level.TicketType<net.minecraft.world.level.ChunkPos> LOOK = net.minecraft.server.level.TicketType.create(
        "mc_assistant:mine_look", Comparator.comparingLong(net.minecraft.world.level.ChunkPos::toLong), KEPT);

    public static void resetForTests() {
        LOOKING.clear();
    }

    /**
     * Has the ground this far round the heart been seen? What of it is not loaded is asked for, nearest first, a few chunks at a
     * time (they come on the world's own threads, and go again by themselves). A mine is for good, and it was put on the best of
     * whatever had loaded ten seconds after the founding: six places out of a hundred and twenty-eight, every one of them over
     * two rivers.
     */
    private static boolean lookedRound(ServerLevel level, UUID village, BlockPos heart, int round) {
        long now = level.getGameTime();
        Looking l = LOOKING.computeIfAbsent(village, k -> new Looking(now));
        if (now - l.since > LOOK_MOST || !com.jrpetty.mcassistant.AssistantConfig.chunkLoading()) return true;
        if (now - l.asked < 20 && now >= l.asked) return false;
        l.asked = now;
        int cx = heart.getX() >> 4, cz = heart.getZ() >> 4, r = (round >> 4) + 1;
        int all = 0, missing = 0, coming = 0;
        List<net.minecraft.world.level.ChunkPos> want = new ArrayList<>();
        for (int k = 0; k <= r; k++) {
            for (int dx = -k; dx <= k; dx++) for (int dz = -k; dz <= k; dz++) {
                if (Math.max(Math.abs(dx), Math.abs(dz)) != k) continue;
                all++;
                if (Arrived.here(level, cx + dx, cz + dz)) continue;
                missing++;
                net.minecraft.world.level.ChunkPos c = new net.minecraft.world.level.ChunkPos(cx + dx, cz + dz);
                if (l.chunks.contains(c.toLong())) coming++;
                else want.add(c);
            }
        }
        if (missing * 20 <= all) return true;                       // (nineteen in twenty of it)
        for (net.minecraft.world.level.ChunkPos c : want) {
            if (coming++ >= LOOK_AT_ONCE) break;
            l.chunks.add(c.toLong());
            level.getChunkSource().addRegionTicket(LOOK, c, 0, c);
        }
        return false;
    }

    /** A place the mine might go, and how well it would sit there (placeScore). */
    record Place(BlockPos top, double score) {}

    /**
     * [0.380.0] What the way out there takes off a place: each water to bridge, each block across it, and each bank to cut
     * steps in. The bridges and the stairs out to its mine are a new town's first days and its first logs. A town had its mine
     * put across two rivers for the sake of a rocky bank, and its miners stood at the water till the third evening while four
     * hundred and forty planks went into the bridges and not into its houses.
     */
    static final int CROSSING = 200, ACROSS = 5, BANK = 40;
    /** The most the way there takes off a place. */
    private static final int WAY_MOST = 900;

    /** The best of these places: how well the mine would sit there, less what the way out to it wants laid and cut. */
    @Nullable
    static BlockPos pick(ServerLevel level, BlockPos heart, List<Place> places) {
        if (places.isEmpty()) return null;
        int[] ways = ways(level, heart, places);
        int best = 0, richest = 0;
        for (int i = 1; i < ways.length; i++) {
            if (places.get(i).score() - ways[i] > places.get(best).score() - ways[best]) best = i;
            if (places.get(i).score() > places.get(richest).score()) richest = i;
        }
        LOG.info("[MCA-MINESITE] {} places looked at round {}: {} (sits {}, its way {}); the best ground alone {} (sits {}, its way {})",
            ways.length, heart.toShortString(), places.get(best).top().toShortString(), Math.round(places.get(best).score()), ways[best],
            places.get(richest).top().toShortString(), Math.round(places.get(richest).score()), ways[richest]);
        return places.get(best).top();
    }

    /**
     * What the cheapest way on foot from the heart to each of these places wants laid and cut ({@link #CROSSING}), all of them in
     * one walk out over the top of the ground: nothing where it can be walked as it lies, and one for every two blocks it goes
     * round. Ground not loaded is taken for water. (Each place walked to by itself, the best two dozen, was not enough: a rocky
     * far bank had that many places on it, and the near side was never looked at.)
     */
    static int[] ways(ServerLevel level, BlockPos heart, List<Place> places) {
        int r = 24;
        for (Place p : places) r = Math.max(r, Math.max(Math.abs(p.top().getX() - heart.getX()), Math.abs(p.top().getZ() - heart.getZ())) + 24);
        final int side = 2 * r + 1;
        final int far = Integer.MAX_VALUE, unread = Integer.MIN_VALUE;
        final int most = 2 * WAY_MOST + 2 * r;                       // (counted in halves: a step is one)
        int[] top = new int[side * side], cost = new int[side * side];
        boolean[] wet = new boolean[side * side];
        java.util.Arrays.fill(top, unread);
        java.util.Arrays.fill(cost, far);
        it.unimi.dsi.fastutil.ints.IntArrayList[] at = new it.unimi.dsi.fastutil.ints.IntArrayList[most + 1];
        int start = r * side + r;
        cost[start] = 0;
        read(level, heart, r, side, start, top, wet);
        wet[start] = false;
        at[0] = new it.unimi.dsi.fastutil.ints.IntArrayList();
        at[0].add(start);
        int[][] steps = { { 1, 0 }, { -1, 0 }, { 0, 1 }, { 0, -1 } };
        for (int c = 0; c <= most; c++) {
            if (at[c] == null) continue;
            while (!at[c].isEmpty()) {
                int from = at[c].removeInt(at[c].size() - 1);
                if (cost[from] != c) continue;
                int fi = from / side, fk = from % side;
                for (int[] s : steps) {
                    int ni = fi + s[0], nk = fk + s[1];
                    if (ni < 0 || nk < 0 || ni >= side || nk >= side) continue;
                    int n = ni * side + nk;
                    if (cost[n] <= c) continue;
                    if (top[n] == unread) read(level, heart, r, side, n, top, wet);
                    int step;
                    if (wet[n]) step = wet[from] ? ACROSS : CROSSING;
                    else step = wet[from] || Math.abs(top[n] - top[from]) <= 1 ? 0 : BANK;
                    int whole = c + 1 + 2 * step;
                    if (whole > most || whole >= cost[n]) continue;
                    cost[n] = whole;
                    if (at[whole] == null) at[whole] = new it.unimi.dsi.fastutil.ints.IntArrayList();
                    at[whole].add(n);
                }
            }
            at[c] = null;
        }
        int[] out = new int[places.size()];
        for (int i = 0; i < out.length; i++) {
            BlockPos p = places.get(i).top();
            int least = WAY_MOST;
            // (To within a few blocks of it: the shaft's own way in is its ramp's business, placeScore.)
            for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) {
                int x = p.getX() - heart.getX() + dx, z = p.getZ() - heart.getZ() + dz, c = cost[(x + r) * side + z + r];
                if (c != far) least = Math.min(least, (c - Math.abs(x) - Math.abs(z)) / 2);   // (less the straight walk there)
            }
            out[i] = least;
        }
        return out;
    }

    /** One column of the ground read for {@link #ways}: the height of its top, and whether that is water (or lava, or not seen). */
    private static void read(ServerLevel level, BlockPos heart, int r, int side, int n, int[] top, boolean[] wet) {
        int x = heart.getX() - r + n / side, z = heart.getZ() - r + n % side;
        if (!Arrived.here(level, x >> 4, z >> 4)) {
            top[n] = 0;
            wet[n] = true;
            return;
        }
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        top[n] = y;
        wet[n] = !level.getBlockState(new BlockPos(x, y - 1, z)).getFluidState().isEmpty();
    }

    /** Tests: which of these places the mine goes to, this well as each would sit there. */
    @Nullable
    public static BlockPos pickForTests(ServerLevel level, BlockPos heart, List<BlockPos> tops, double... scores) {
        List<Place> places = new ArrayList<>();
        for (int i = 0; i < scores.length; i++) places.add(new Place(tops.get(i), scores[i]));
        return pick(level, heart, places);
    }

    /**
     * [ground3] How well the mine's first face sits here: on rock; at the foot of the hill where the stone is (the ground
     * rising behind it, away from the town, and rock in that rise), not on a hilltop; its entrance at the town plain's level
     * or a short ramp off it; near; and with no water to bridge on the way (tp43). A mine was put up on a wooded hilltop and
     * its way cut a slot ten deep up to it.
     */
    static double placeScore(ServerLevel level, UUID village, BlockPos heart, BlockPos top, boolean stony, int d, int near) {
        double score = (stony ? 100.0 : 0.0) - (d - near) * 0.25 - MineWay.waterOnTheWay(level, heart, top) * 3.0;
        double far = Math.max(1.0, Math.hypot(top.getX() - heart.getX(), top.getZ() - heart.getZ()));
        double ux = (top.getX() - heart.getX()) / far, uz = (top.getZ() - heart.getZ()) / far;
        int behind = Integer.MIN_VALUE;
        boolean rock = false;
        for (int s = PITCH / 2 + 2; s <= PITCH / 2 + 16; s += 4) {
            int x = top.getX() + (int) Math.round(ux * s), z = top.getZ() + (int) Math.round(uz * s);
            if (!Arrived.here(level, x >> 4, z >> 4)) continue;
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
            if (y > behind) behind = y;
            BlockState under = level.getBlockState(new BlockPos(x, y - 2, z));
            if (under.is(BlockTags.BASE_STONE_OVERWORLD) || under.is(net.neoforged.neoforge.common.Tags.Blocks.ORES)) rock = true;
        }
        int rise = behind == Integer.MIN_VALUE ? 0 : behind - top.getY();
        score += Math.max(0, Math.min(rise, 24)) * 4.0 + (rock && rise >= 4 ? 60.0 : 0.0);
        int lv = TownPlain.has(village) ? TownPlain.level(village) : heart.getY() - 1;
        score -= Math.max(0, Math.abs(top.getY() - 1 - lv) - 3) * 6.0;
        // [glue5] Ground too shallow for a landing under its skin (a flat world's few blocks over bedrock) only if nowhere else.
        int sits = MineWorks.worksTop(level, top.getX(), top.getZ());                    // as the works will sit there
        if (!MineWorks.deepEnough(level, sits)) score -= 1000.0;
        // [0.380.0] Off the water's edge (a shaft beside a lake fills as it is cut), and where its way in is a short one: not
        // under a cliff.
        score -= MineWorks.wetRound(level, top.getX(), top.getZ()) * 25.0;
        int ramp = MineWorks.rampAt(level, top.getX(), top.getZ(), sits);
        score -= ramp > MineWorks.RAMP ? 400.0 : ramp * 6.0;
        return score;
    }

    /** May a face of the mine be here: outside the town, off the farmland, short of a border, not water. */
    static boolean fit(ServerLevel level, UUID village, BlockPos heart, BlockPos top) {
        int r = PITCH / 2;
        if (!Villages.outsideTown(village, heart, top, r)) return false;
        if (Villages.onFarmland(village, heart, top, r)) return false;
        if (TownDigs.inTownGroundRaw(level, village, heart, top, r)) return false;   // [mine7] the town's ground as it will grow
        if (MineGround.otherMeets(village, top.getX() - r, top.getZ() - r, top.getX() + r, top.getZ() + r)) return false;   // [mine7]
        if (Bonds.overBorder(village, heart, top, r)) return false;
        // [ground3] Never on the town's plain or its graded edge, nor on another of its sites (SiteClaims).
        for (int[] c : new int[][]{ {0, 0}, {-r, -r}, {r, -r}, {-r, r}, {r, r} }) {
            if (TownPlain.targetAt(village, top.getX() + c[0], top.getZ() + c[1]) != Integer.MIN_VALUE) return false;
        }
        if (SiteClaims.meets(village, top.getX() - r, top.getZ() - r, top.getX() + r, top.getZ() + r, 2, "mine") != null) return false;
        return level.getFluidState(top.below()).isEmpty() && level.getFluidState(top).isEmpty();
    }

    /** [mine-safety] The middle of the mine's first face (y 0), or null when the town has no mine yet. */
    @Nullable
    public static BlockPos siteOf(UUID village) {
        return kept(village);
    }

    @Nullable
    private static BlockPos kept(UUID village) {
        String s = Ledger.note(village, "mine.site");
        if (s == null || s.isEmpty()) return null;
        try {
            String[] p = s.split(",");
            return new BlockPos(Integer.parseInt(p[0].trim()), 0, Integer.parseInt(p[1].trim()));
        } catch (RuntimeException e) {
            return null;
        }
    }

    // ------------------------------------------------------------------ the faces

    /** The faces of the mine, as grid places round the first, nearest first and, ring by ring, those farthest
     *  from the town first: the mine spreads away from the houses. */
    private static List<int[]> order(BlockPos site, BlockPos heart) {
        List<int[]> out = new ArrayList<>();
        for (int i = -MOST_RING; i <= MOST_RING; i++) {
            for (int j = -MOST_RING; j <= MOST_RING; j++) out.add(new int[]{ i, j });
        }
        out.sort(Comparator.<int[]>comparingInt(c -> Math.max(Math.abs(c[0]), Math.abs(c[1])))
            .thenComparingDouble(c -> -centre(site, c).distSqr(heart.atY(0))));
        return out;
    }

    private static BlockPos centre(BlockPos site, int[] c) {
        return new BlockPos(site.getX() + c[0] * PITCH, 0, site.getZ() + c[1] * PITCH);
    }

    /** The grid place of the face this spot falls in, or null when it is outside the mine. */
    @Nullable
    private static int[] faceOf(BlockPos site, BlockPos p) {
        int i = Math.floorDiv(p.getX() - site.getX() + PITCH / 2, PITCH);
        int j = Math.floorDiv(p.getZ() - site.getZ() + PITCH / 2, PITCH);
        return Math.max(Math.abs(i), Math.abs(j)) <= MOST_RING ? new int[]{ i, j } : null;
    }

    /** Is this spot in one of the town's mine faces? */
    public static boolean inMine(UUID village, BlockPos p) {
        BlockPos site = kept(village);
        if (site == null) return false;
        if (faceOf(site, p) != null) return true;
        int[] f = MineReach.face(site, p.getX(), p.getZ());                 // [growth24] a face of the widened ground
        return f != null && MineGround.faceReserved(village, f[0], f[1]);
    }

    /** The middle of the face this spot is in (y left as given), or null outside the mine. */
    @Nullable
    public static BlockPos faceCentre(UUID village, BlockPos p) {
        BlockPos site = kept(village);
        int[] c = site == null ? null : faceOf(site, p);
        return c == null ? null : centre(site, c).atY(p.getY());
    }

    /**
     * A face for this miner: the face it already works while it is still good; else the first face of the
     * mine (ring by ring, the far side from the town first) that is not worked out, not another miner's, on the
     * mine's own ground ([mine7] MineGround), not under water, with nothing of the town's built on it. Its middle
     * at ground level; null when the mine has no face to give (none fit, or the ground not loaded).
     */
    @Nullable
    public static BlockPos faceFor(ServerLevel level, VillageFolkEntity miner, BlockPos heart, Predicate<BlockPos> stony) {
        UUID village = miner.ownerId();
        if (village == null) return null;
        BlockPos site = site(level, village, heart, stony);
        if (site == null) return null;
        // [mine8] Every miner works the mine's levels from its main shaft: its plot is the pithead.
        BlockPos head = MineWorks.pithead(level, village, site);
        if (head != null) return head;
        Set<Long> spent = spent(village);
        Set<Long> taken = new HashSet<>();
        for (AssistantEntity a : Villages.folkOf(village)) {
            if (a == miner || !(a instanceof VillageFolkEntity f) || f.stationTask() != AssistantEntity.StationTask.MINE) continue;
            WorkZone z = f.workZone();
            if (z == null) continue;
            int[] c = faceOf(site, z.center());
            if (c != null) taken.add(key(c));
        }
        int[][] built = builtGround(village, heart, level.getGameTime());
        WorkZone own = miner.workZone();
        int[] mine = own == null ? null : faceOf(site, own.center());
        List<int[]> faces = order(site, heart);
        if (mine != null) faces.add(0, mine);                         // its own face first, while it is good
        for (int[] c : faces) {
            if (spent.contains(key(c)) || taken.contains(key(c))) continue;
            if (!MineGround.faceReserved(village, c[0], c[1])) continue;   // [mine7] only the mine's own ground, however the town grows
            BlockPos mid = centre(site, c);
            if (!Arrived.here(level, mid.getX() >> 4, mid.getZ() >> 4)) continue;
            BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, mid);
            if (!level.getFluidState(top.below()).isEmpty() || !level.getFluidState(top).isEmpty()) continue;
            if (underTheTown(built, top, PITCH / 2)) continue;       // something the town built there before its ground was set aside
            return top;
        }
        return null;
    }

    /** This face is worked out: no miner is sent to it again. */
    public static void spent(UUID village, BlockPos inFace) {
        BlockPos site = kept(village);
        int[] c = site == null ? null : faceOf(site, inFace);
        if (c == null) return;
        Set<Long> all = spent(village);
        if (!all.add(key(c))) return;
        StringBuilder sb = new StringBuilder();
        for (long k : all) {
            if (sb.length() > 0) sb.append(';');
            sb.append((int) (k >> 32)).append(':').append((int) k);
        }
        Ledger.note(village, "mine.spent", sb.toString());
    }

    /** [mine7] The faces worked out, as grid places round the first. */
    public static List<int[]> spentFaces(UUID village) {
        List<int[]> out = new ArrayList<>();
        for (long k : spent(village)) out.add(new int[]{ (int) (k >> 32), (int) k });
        return out;
    }

    /** [mine7] The grid place of the face this spot is in, round a first face here, or null outside the mine. */
    @Nullable
    public static int[] faceIndex(BlockPos site, BlockPos p) {
        return faceOf(site, p);
    }

    private static Set<Long> spent(UUID village) {
        Set<Long> out = new HashSet<>();
        String s = Ledger.note(village, "mine.spent");
        if (s == null || s.isEmpty()) return out;
        for (String part : s.split(";")) {
            String[] ij = part.split(":");
            try {
                out.add(key(new int[]{ Integer.parseInt(ij[0].trim()), Integer.parseInt(ij[1].trim()) }));
            } catch (RuntimeException ignored) {
                // a damaged entry: that face is simply not marked
            }
        }
        return out;
    }

    private static long key(int[] c) {
        return ((long) c[0] << 32) | (c[1] & 0xffffffffL);
    }

    // ------------------------------------------------------------------ [caves] the cave team's lead

    /** [caves] How long a miner holds to a face the cave team's lead took it to, in days. */
    public static final long LEAD_DAYS = 10;

    /** [caves] A face toward a rich vein the cave team found: its middle at ground level, the depth to dig to (the
     *  vein's), the ore, the vein. */
    public record Lead(BlockPos top, int depth, String ore, BlockPos vein) {}

    /**
     * [caves] The cave team's lead (CaveDwellers.leads): a rich vein of iron, gold, diamond or emerald the team has
     * listed and not taken, under one of the mine's faces (within its reach) that is not worked out, not another
     * miner's and fit (as faceFor). This miner's next face goes there, dug to the vein's depth (no deeper than a mine
     * goes: `floor`), and the vein is off the team's list of work. A miner already on a lead keeps to it; an ore its pick
     * will not take (`takes`) is left for another. Null with no lead to follow, or no mine opened yet.
     */
    @Nullable
    public static Lead leadFor(ServerLevel level, VillageFolkEntity miner, BlockPos heart, int floor, Predicate<String> takes) {
        UUID village = miner.ownerId();
        BlockPos site = village == null ? null : kept(village);
        if (site == null) return null;
        if (!MineGround.has(village)) MineGround.reserve(level, village, heart, site, true);   // [mine7] an older world's mine
        WorkZone own = miner.workZone();
        long day = level.getDayTime() / 24000L;
        if (own != null && onALead(village, own.center(), day)) return null;
        List<CaveDwellers.Rich> rich = CaveDwellers.leads(village);
        if (rich.isEmpty()) return null;
        Set<Long> spent = spent(village);
        Set<Long> taken = new HashSet<>();
        for (AssistantEntity a : Villages.folkOf(village)) {
            if (a == miner || !(a instanceof VillageFolkEntity f) || f.stationTask() != AssistantEntity.StationTask.MINE) continue;
            WorkZone z = f.workZone();
            int[] c = z == null ? null : faceOf(site, z.center());
            if (c != null) taken.add(key(c));
        }
        int[][] built = builtGround(village, heart, level.getGameTime());
        for (CaveDwellers.Rich r : rich) {
            if (!takes.test(r.vein().ore())) continue;
            int[] c = faceOf(site, r.vein().at());
            if (c == null || spent.contains(key(c)) || taken.contains(key(c))) continue;
            if (!MineGround.faceReserved(village, c[0], c[1])) continue;   // [mine7] only the mine's own ground
            BlockPos mid = centre(site, c);
            if (!Arrived.here(level, mid.getX() >> 4, mid.getZ() >> 4)) continue;
            BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, mid);
            if (underTheTown(built, top, PITCH / 2)) continue;
            int depth = Math.max(floor, Math.min(top.getY() - 8, r.vein().at().getY()));
            CaveDwellers.leadTaken(village, r.cave(), r.vein());
            Ledger.note(village, "mine.lead/" + c[0] + ":" + c[1], r.vein().ore() + "|" + day);
            Villages.tell(village, day, miner.displayNameCap() + " took the town's mine toward the " + r.vein().ore()
                + " the cave team found " + Guide.direction(heart, r.vein().at()) + ", down to Y" + depth);
            return new Lead(top, depth, r.vein().ore(), r.vein().at());
        }
        return null;
    }

    /** [caves] Is the face this spot is in one the cave team's lead took a miner to, these last days (its depth held)? */
    public static boolean onALead(UUID village, BlockPos inFace, long day) {
        BlockPos site = kept(village);
        int[] c = site == null ? null : faceOf(site, inFace);
        if (c == null || spent(village).contains(key(c))) return false;
        String s = Ledger.note(village, "mine.lead/" + c[0] + ":" + c[1]);
        if (s == null || s.isEmpty()) return false;
        try {
            return day - Long.parseLong(s.substring(s.indexOf('|') + 1)) < LEAD_DAYS;
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** [caves] The ore the cave team's lead took this face toward, or null (the mine's report). */
    @Nullable
    public static String leadOre(UUID village, BlockPos inFace) {
        BlockPos site = kept(village);
        int[] c = site == null ? null : faceOf(site, inFace);
        String s = c == null ? null : Ledger.note(village, "mine.lead/" + c[0] + ":" + c[1]);
        return s == null || s.isEmpty() ? null : s.substring(0, Math.max(0, s.indexOf('|')));
    }

    // ------------------------------------------------------------------ the town over the ground

    /** The town's built ground, by village: squares (x0, z0, x1, z1) over each building and the square, and
     *  when it was last drawn up. */
    private static final java.util.Map<UUID, int[][]> BUILT = new java.util.concurrent.ConcurrentHashMap<>();
    private static final java.util.Map<UUID, Long> BUILT_AT = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * The ground the town stands on: each of its buildings with two blocks round it, and the square. No miner
     * of the town cuts a block under any of it, and a plot that has come to lie over any of it is given up
     * for a face of the mine. Drawn up afresh every ten seconds.
     */
    public static int[][] builtGround(UUID village, BlockPos heart, long now) {
        Long at = BUILT_AT.get(village);
        int[][] kept = BUILT.get(village);
        if (kept != null && at != null && now - at < 200L && now >= at) return kept;
        List<int[]> out = new ArrayList<>();
        int sq = com.jrpetty.mcassistant.village.TownPlan.PLAZA + 2;
        out.add(new int[]{ heart.getX() - sq, heart.getZ() - sq, heart.getX() + sq, heart.getZ() + sq });
        for (Ledger.Building b : Ledger.buildings(village)) {
            int half;
            try {
                int[] h = com.jrpetty.mcassistant.entity.goal.Blueprints.has(b.structure())
                    ? com.jrpetty.mcassistant.entity.goal.Blueprints.fullHalf(BigPremises.drawingOf(b))
                    : com.jrpetty.mcassistant.entity.goal.BuildGoal.footprint(BigPremises.drawingOf(b));
                half = Math.max(h[0], h[1]) + 2;
            } catch (RuntimeException e) {
                half = 8;
            }
            BlockPos a = b.anchor();
            out.add(new int[]{ a.getX() - half, a.getZ() - half, a.getX() + half, a.getZ() + half });
        }
        Railways.ground(village, out);                             // [transport] the lines and their stations: no face under them
        int[][] arr = out.toArray(new int[0][]);
        BUILT.put(village, arr);
        BUILT_AT.put(village, now);
        return arr;
    }

    /** Is this column within so many blocks of the town's built ground? */
    public static boolean underTheTown(int[][] ground, BlockPos p, int margin) {
        for (int[] r : ground) {
            if (p.getX() >= r[0] - margin && p.getX() <= r[2] + margin && p.getZ() >= r[1] - margin && p.getZ() <= r[3] + margin) return true;
        }
        return false;
    }

    // ------------------------------------------------------------------ for the books

    /** The mine in a few lines: where it is, its faces, who works which and how deep. */
    public static List<String> report(UUID village, BlockPos heart) {
        List<String> out = new ArrayList<>();
        BlockPos site = kept(village);
        if (site == null) {
            out.add("No mine yet: it is opened when the town's first miner looks for ground.");
            return out;
        }
        int d = (int) Math.round(Math.sqrt(site.atY(0).distSqr(heart.atY(0))));
        out.add("The mine: first face at " + site.getX() + ", " + site.getZ() + ", " + d + " blocks from the heart; "
            + spent(village).size() + " faces worked out.");
        String ground = MineGround.line(village);                  // [mine7] its ground, set aside for it
        if (ground != null) out.add("The mine's ground: " + ground.substring(ground.indexOf(':') + 1).trim() + ", set aside for the mine alone.");
        for (AssistantEntity a : Villages.folkOf(village)) {
            if (!(a instanceof VillageFolkEntity f) || f.stationTask() != AssistantEntity.StationTask.MINE) continue;
            WorkZone z = f.workZone();
            if (z == null) { out.add(f.displayNameCap() + ": no face yet"); continue; }
            int[] c = faceOf(site, z.center());
            String lead = c == null ? null : leadOre(village, z.center());           // [caves] following the cave team's lead
            out.add(f.displayNameCap() + ": " + (c == null ? "a plot outside the mine at " + z.center().getX() + ", " + z.center().getZ()
                : "face " + c[0] + "," + c[1]) + ", down to Y" + z.depth() + (lead == null ? "" : ", toward the cave team's " + lead));
        }
        out.addAll(MineSafety.report(village));                    // [mine-safety] who is down there; the stair heads fenced
        out.addAll(WorkTools.mineReport(village));                 // [workitems] its pit props, the falls they held, its ropes, the sacks
        return out;
    }

    /** The town's ground is drawn up afresh on the next look (a building just finished, or a test's). */
    public static void redraw(UUID village) {
        BUILT_AT.remove(village);
    }

    /** Tests: forget the mine (its site and the faces worked out). */
    public static void forgetForTests(UUID village) {
        Ledger.note(village, "mine.site", "");
        Ledger.note(village, "mine.spent", "");
        MineGround.forgetForTests(village);   // [mine7]
        BUILT.remove(village);
        BUILT_AT.remove(village);
    }
}
