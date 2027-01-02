package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.WallTorchBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [mine8] The town's mine as a mine: one main shaft, levels opened off it at the depths the ores lie at, and on each level
 * drifts driven out straight from a landing, branch tunnels off them at a regular spacing, the whole level a tidy grid of
 * corridors with the turns a real mine has in it.
 *
 * <p>Before this each miner cut its own staircase down from the middle of a face of the mine (TownMine) and a gallery off
 * the foot of it, a different way each run, wherever the rock took it: a field of open trenches at the surface, and
 * underground a warren that went nowhere in particular. Now:
 *
 * <ul>
 * <li><b>The shaft</b>: a broad stair two blocks wide winding down round a square pillar of rock (seven blocks across in
 * all), at the middle of the mine's first face. Each side of the square drops three steps and turns on a flat landing at
 * the corner, twelve blocks down a turn, four blocks of headroom all the way, so a folk or a player walks it up and down
 * (ShaftStair: the corner's risers stairs too, never a whole block to climb; kept clear, shored, lit and signed).
 * The steps are dressed as stairs in the rock they are cut in; a torch at each landing, a timber set across the middle of
 * each side. Only its first few steps are open to the sky, fenced round; the headframe stands over the pillar.</li>
 * <li><b>The levels</b>: off a corner landing at the depths where the ores lie (MineDemand): the coal level as near ninety-six
 * as the ground allows, copper about forty-eight, the iron level about sixteen, the gold level about minus sixteen and the
 * deep level for the diamonds and the redstone as deep as the town's mines go (VillageFolkEntity.deepestMine). A level is
 * opened when the shaft is sunk to it: a landing room five blocks square and three high cut beside the corner, with a
 * chest, a crafting table and a bench under a hanging lantern.</li>
 * <li><b>The drifts</b>: from the middle of each wall of the landing a drift is driven out (two high, one wide) by the miner
 * who starts it, straight, with a timber set every eight blocks and a torch every six. Every fourth block a branch is cut off
 * each side (five to seven long). A drift turns now and then: a short dog-leg after a long straight run (each drift its own
 * lengths), and where it meets the edge of the mine's ground, water, lava or a cave it bends away. A drift that can go no
 * further is closed.</li>
 * <li><b>The miners</b>: each is sent to a level by what the town is short of (MineDemand), and there drives its own drift,
 * cuts the branches of its own, joins a friend's drift to cut its branches, starts a new drift from a free wall of the
 * landing, or takes on a drift left without its miner; never two on the same face. Everything is kept with the world
 * (ledger note mine.works), so the drifts go on across days and loads.</li>
 * </ul>
 */
public final class MineWorks {

    private MineWorks() {}

    /** A mine job's word for a shift in the works (MineGoal leaves these to WorksGoal). */
    public static final String ARG = "works";
    /** The shaft: its square's half-width (the ring of stair two blocks wide round a pillar three across). */
    static final int RING = 3;
    /** No drift or branch comes this near the shaft's middle. */
    static final int KEEP = 5;
    /** The landing room's middle is this far off the shaft's, corner-ways; the room is five across. */
    static final int ROOM_OFF = 6, ROOM_HALF = 2;
    static final int TORCH_EVERY = 6, FRAME_EVERY = 8, BRANCH_EVERY = 4;
    /** Cells of drift cut in one go at the face. */
    static final int FACE_CELLS = 6;
    static final long CLAIM_TICKS = 3600L;

    public enum Kind { SHAFT, ROOM, FACE, BRANCH }

    /** The level ids (kept with the drifts), what each is cut for, and the depth it is cut at as near as the ground allows. */
    public static final int COAL = 0, COPPER = 1, IRON = 2, GOLD = 3, DEEP = 4;
    static final String[] NAMES = { "the coal level", "the copper level", "the iron level", "the gold level", "the deep level" };
    static final int[] AIM = { 95, 48, 16, -16, Integer.MIN_VALUE };

    /** A level: its id, its name, how many sides of the shaft down its corner is, and the height of its floor (feet). */
    public record Lvl(int id, String name, int sides, int y) {
        int corner() { return 4 * sides; }
        int side() { return sides % 4; }
    }

    // ------------------------------------------------------------------ the record

    static final class Drift {
        int id, level;
        @Nullable UUID by;
        int ox, oz;                 // the middle of the landing's wall it starts from
        int heading;                // its way out (2D data value)
        final StringBuilder path = new StringBuilder();   // a letter a cell cut: n e s w
        final List<int[]> branches = new ArrayList<>();   // {anchor, side (1 clockwise, -1), cut, done}
        char closed = '-';          // '-' open; e edge, w water, l lava, c cave, j into another tunnel, r rock, m made
        int bends, turns;
        int parent, pAnchor, pSide;  // a cross-cut: the drift and the branch it was driven on from (0: from the landing)
        boolean blocked;            // its last face met something: it turns next
        char why = 'e';             // what it met
        int shut = Integer.MAX_VALUE;   // [plug483] the first of its cells there is no walking to (looked at afresh, never saved)

        Direction dir() {
            return path.length() == 0 ? Direction.from2DDataValue(heading) : dirOf(path.charAt(path.length() - 1));
        }

        int straight() {
            int n = 0;
            for (int i = path.length() - 1; i >= 0 && path.charAt(i) == path.charAt(path.length() - 1); i--) n++;
            return n;
        }

        BlockPos cell(int k, int y) {
            int x = ox, z = oz;
            for (int i = 0; i <= k && i < path.length(); i++) {
                Direction d = dirOf(path.charAt(i));
                x += d.getStepX();
                z += d.getStepZ();
            }
            return new BlockPos(x, y, z);
        }

        List<BlockPos> cells(int y) {
            List<BlockPos> out = new ArrayList<>(path.length());
            int x = ox, z = oz;
            for (int i = 0; i < path.length(); i++) {
                Direction d = dirOf(path.charAt(i));
                x += d.getStepX();
                z += d.getStepZ();
                out.add(new BlockPos(x, y, z));
            }
            return out;
        }

        int segLen() { return 16 + Math.floorMod(id * 7, 12); }
        int jogLen() { return 3 + Math.floorMod(id * 3 + turns, 4); }
        int branchLen(int a) { return 5 + Math.floorMod(id + a, 3); }

        @Nullable int[] branch(int a, int side) {
            for (int[] b : branches) if (b[0] == a && b[1] == side) return b;
            return null;
        }
    }

    static final class Works {
        final UUID village;
        int sx, sz, top;
        int sunk;                   // steps of the shaft cut
        int rooms;                  // a bit a level: its landing cut and furnished
        int nextId = 1;
        long week = -1;
        final int[] oreWeek = new int[MineLevels.BASES * (MineLevels.MOST + 1)], oreAll = new int[MineLevels.BASES * (MineLevels.MOST + 1)];   // [growth24] a count a level, further levels too
        int spent;                  // [growth24] a bit a level worked out (MineLevels)
        final int[] sinceOre = new int[MineLevels.BASES * (MineLevels.MOST + 1)];   // [econ32b] blocks of drift since each level's last ore (MineLevels.barren)
        int dug, heap;
        boolean head;
        final List<Drift> drifts = new ArrayList<>();
        String raw;
        int ramp;                   // [0.380.0] steps from the way in up to the ground beyond it (0: level with it), read when the works are read
        int mouthY;                 // and the ground's height there, where the ramp comes out

        Works(UUID village) { this.village = village; }
    }

    private static final Map<UUID, Works> CACHE = new ConcurrentHashMap<>();
    private static final String NOTE = "mine.works";

    static char letter(Direction d) {
        return switch (d) { case NORTH -> 'n'; case EAST -> 'e'; case SOUTH -> 's'; default -> 'w'; };
    }

    static Direction dirOf(char c) {
        return switch (c) { case 'n' -> Direction.NORTH; case 'e' -> Direction.EAST; case 's' -> Direction.SOUTH; default -> Direction.WEST; };
    }

    /** The town's works, read from the ledger (laid out on the first look once the mine has a site and its ground is loaded). */
    @Nullable
    static Works works(ServerLevel level, @Nullable UUID village) {
        if (village == null) return null;
        String raw = Ledger.note(village, NOTE);
        Works w = CACHE.get(village);
        if (w != null && raw != null && raw.equals(w.raw)) return w;
        if (raw != null && !raw.isEmpty()) {
            w = parse(village, raw);
            if (w != null) {
                groundAtTheWayIn(level, w);
                CACHE.put(village, w);
                return w;
            }
        }
        BlockPos site = TownMine.siteOf(village);
        if (site == null || !Arrived.here(level, site.getX() >> 4, site.getZ() >> 4)) return null;
        w = new Works(village);
        w.sx = site.getX();
        w.sz = site.getZ();
        w.top = worksTop(level, w.sx, w.sz);
        groundAtTheWayIn(level, w);
        save(w);
        Villages.tell(village, level.getDayTime() / 24000L, "the town's miners began the main shaft of the mine, at " + w.sx + ", " + w.sz);
        return w;
    }

    /** The way in stands on the ground there (a slope may stand over the first landing). */
    private static void groundAtTheWayIn(ServerLevel level, Works w) {
        // [0.380.0] How far off the open ground is, a step up a block out. The way in was taken for the ground beside the
        // landing when that was within three of it, and else for the landing's own height: on a bank five high (a taiga town's
        // mine at the lip of a ravine) that was a spot four blocks inside the hill. Every miner walked to it, found no way, and
        // went home, and the shaft never had a block cut.
        int j = rampAt(level, w.sx, w.sz, w.top);
        w.ramp = j > RAMP ? 0 : j;
        w.mouthY = w.ramp == 0 ? w.top : groundAt(level, w.sx - 4 - w.ramp, w.sz - 2);
    }

    /** [0.380.0] The most steps a way in is cut up a bank to the ground beyond it. */
    static final int RAMP = 14;

    /** [0.380.0] The first open block over the ground in this column: under its trees, not on a trunk. */
    static int groundAt(ServerLevel level, int x, int z) {
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (; y > level.getMinBuildHeight() + 1; y--) {
            BlockState s = level.getBlockState(p.set(x, y - 1, z));
            if (!(s.is(BlockTags.LOGS) || s.is(BlockTags.LEAVES) || s.canBeReplaced() && s.getFluidState().isEmpty())) break;
        }
        return y;
    }

    /** [0.380.0] Steps from the way in of a shaft there, its landing at this height, up to open ground; over RAMP if there is none. */
    static int rampAt(ServerLevel level, int sx, int sz, int top) {
        for (int j = 0; j <= RAMP; j++) {
            int x = sx - 4 - j;
            if (!Arrived.here(level, x >> 4, (sz - 2) >> 4) || !Arrived.here(level, x >> 4, (sz - 3) >> 4)) return 0;
            if (Math.max(groundAt(level, x, sz - 2), groundAt(level, x, sz - 3)) <= top + j) return j;
        }
        return RAMP + 1;
    }

    /** [0.380.0] How much water stands round a shaft there: columns of sixteen round it with water on top. */
    static int wetRound(ServerLevel level, int sx, int sz) {
        int n = 0;
        for (int r : new int[]{ 5, 8 }) {
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) continue;
                int x = sx + dx * r, z = sz + dz * r;
                if (!Arrived.here(level, x >> 4, z >> 4)) continue;
                int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
                if (!level.getFluidState(new BlockPos(x, y - 1, z)).isEmpty()) n++;
            }
        }
        return n;
    }

    /** [0.380.0] Where the way in comes out on the ground: the miners walk to it, and come up by it. */
    static BlockPos mouth(Works w) {
        return w.ramp == 0 ? approach(w) : new BlockPos(w.sx - 4 - w.ramp, w.mouthY, w.sz - 2);
    }

    /** [0.380.0] In the way in's ramp: over its steps, no higher than what falls into it. */
    private static boolean inRamp(Works w, BlockPos p) {
        int j = w.sx - 4 - p.getX();
        return j >= 0 && j < w.ramp && (p.getZ() == w.sz - 2 || p.getZ() == w.sz - 3) && p.getY() >= w.top + j && p.getY() < w.top + j + ShaftStair.HEAD + 6;
    }

    /** [0.380.0] The way in to be cut, from the ground down to the landing, where rock or earth still fills it; null if it is open. */
    @Nullable
    private static Task rampTask(ServerLevel level, Works w) {
        if (w.ramp == 0) return null;
        Task t = new Task(Kind.SHAFT, -1, 0, 0, 0, ShaftStair.HEAD, "shaft");
        t.ramp = true;
        for (int j = w.ramp - 1; j >= 0; j--) {
            BlockPos from = j == w.ramp - 1 ? mouth(w) : new BlockPos(w.sx - 5 - j, w.top + j + 1, w.sz - 2);
            for (int lane = 2; lane <= 3; lane++) {
                BlockPos c = new BlockPos(w.sx - 4 - j, w.top + j, w.sz - lane);
                boolean shut = false, made = false;
                for (int h = 0; h < ShaftStair.HEAD; h++) {
                    BlockPos p = c.above(h);
                    BlockState s = level.getBlockState(p);
                    if (s.isAir() || s.canBeReplaced()) continue;
                    if (!mayCut(level, w.village, p, s)) made = true;            // [0.384.0] something built: never cut, so no work here
                    else if (!s.getCollisionShape(level, p).isEmpty()) shut = true;
                }
                if (!shut || made) continue;
                t.cells.add(c);
                t.stand.add(from);
            }
        }
        if (t.cells.isEmpty()) return null;
        t.route = new ArrayList<>(List.of(mouth(w)));
        return t;
    }

    /**
     * [0.380.0] A block of the shaft's wall a miner can take to stop water with, its pack empty of anything to do it with:
     * out past the steps, within reach of where it stands, bare on one side, with no water behind it. Null if there is none.
     */
    @Nullable
    public static BlockPos plugFrom(ServerLevel level, AssistantEntity a, double reach) {
        Works w = works(level, villageOf(a));
        if (w == null) return null;
        BlockPos feet = a.blockPosition(), best = null;
        double bestD = reach * reach;
        for (BlockPos q : BlockPos.betweenClosed(feet.offset(-4, 0, -4), feet.offset(4, 2, 4))) {
            if (Math.max(Math.abs(q.getX() - w.sx), Math.abs(q.getZ() - w.sz)) <= RING) continue;
            BlockState s = level.getBlockState(q);
            if (s.isAir() || !s.getFluidState().isEmpty() || !s.isCollisionShapeFullBlock(level, q) || !ShaftStair.natural(level, q, s)) continue;
            if (s.getDestroySpeed(level, q) < 0 || s.hasBlockEntity() || com.jrpetty.mcassistant.entity.OreSight.isOre(s)) continue;
            double d = a.getEyePosition().distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(q));
            if (d >= bestD) continue;
            boolean bare = false, wet = false;
            for (Direction dir : Direction.values()) {
                BlockPos n = q.relative(dir);
                if (!level.getFluidState(n).isEmpty()) { wet = true; break; }
                if (level.getBlockState(n).getCollisionShape(level, n).isEmpty()) bare = true;
            }
            if (wet || !bare) continue;
            bestD = d;
            best = q.immutable();
        }
        return best;
    }

    /** [0.380.0] When each town's shaft last went down a step, and how far down it was then (only while no level is open). */
    private static final Map<UUID, long[]> SUNK = new ConcurrentHashMap<>();
    /** How long miners may be at a shaft without a step gained before the town looks for other ground: a good day's work. */
    static final long STALLED = 12_000L;
    /** When a miner of each town was last at the works, on its way or cutting (WorksGoal). */
    private static final Map<UUID, Long> AT_IT = new ConcurrentHashMap<>();

    /** A miner of this town is at its works just now, walking to its piece or cutting it. */
    public static void atIt(@Nullable UUID village, long now) {
        if (village != null) AT_IT.put(village, now);
    }

    /** [0.380.0] Has this town a shaft to sink still: works, and not a level of them open? Its miners are for that first (MineHands). */
    static boolean opening(ServerLevel level, UUID village) {
        Works w = works(level, village);
        if (w == null) return false;
        List<Lvl> plan = plan(level, w);
        return !plan.isEmpty() && w.sunk <= plan.get(0).corner();
    }

    /**
     * [0.380.0] A shaft that has not gone down a step in a day's work at it, and no level open yet, is left, and a new mine
     * opened on other ground (MineSites). By the work put in and not by the days gone by: a town whose one miner was at the
     * quarry had its mine moved twice in five days, further out each time, and nobody had yet set foot in it. A town's shaft
     * stood seven steps down beside a lake from its first day to its fifty-first, forty-five miners finding "nothing free to cut", and with no stone and no iron the whole town stood with it.
     */
    private static void stalled(ServerLevel level, Villages.Village v, Works w) {
        List<Lvl> plan = plan(level, w);
        long now = level.getGameTime();
        long[] at = SUNK.get(w.village);                         // the steps down, when last looked, and the ticks somebody was at it since
        if (plan.isEmpty() || w.sunk > plan.get(0).corner() || at == null || at[0] != w.sunk || now < at[1]) {
            SUNK.put(w.village, new long[]{ w.sunk, now, 0 });
            return;
        }
        Long last = AT_IT.get(w.village);
        if (last != null && last >= at[1]) at[2] += Math.min(1200L, now - at[1]);
        at[1] = now;
        if (at[2] < STALLED) return;
        at[2] = 0;
        com.mojang.logging.LogUtils.getLogger().info("[MCA-WORKS] {}: the shaft at {}, {} has stood at {} steps through a day's work at it", Villages.name(w.village), w.sx, w.sz, w.sunk);
        MineSites.stuck(level, w);
    }

    /** Tests: the shaft looked at this long ago, and this long worked at since its last step. */
    public static void stallForTests(ServerLevel level, UUID village, long ago, long worked) {
        Works w = works(level, village);
        if (w != null) SUNK.put(village, new long[]{ w.sunk, level.getGameTime() - ago, worked });
    }

    /** Tests: steps of ramp up to the ground, and where it comes out. */
    public static BlockPos mouthForTests(ServerLevel level, UUID village) {
        Works w = works(level, village);
        return w == null ? null : mouth(w);
    }

    static void save(Works w) {
        StringBuilder sb = new StringBuilder();
        sb.append(w.sx).append(',').append(w.sz).append(',').append(w.top).append(',').append(w.sunk).append(',').append(w.rooms)
            .append(',').append(w.nextId).append(',').append(w.week).append(',').append(w.dug).append(',').append(w.heap)
            .append(',').append(w.head ? 1 : 0);
        for (int i = 0; i < 5; i++) sb.append(',').append(w.oreWeek[i]);
        for (int i = 0; i < 5; i++) sb.append(',').append(w.oreAll[i]);
        sb.append(',').append(w.spent);                                          // [growth24] the levels worked out, and the further levels' ore
        for (int i = 5; i < w.oreWeek.length; i++) sb.append(',').append(w.oreWeek[i]).append(',').append(w.oreAll[i]);
        sb.append('|');
        for (int i = 0; i < w.drifts.size(); i++) {
            Drift d = w.drifts.get(i);
            if (i > 0) sb.append(';');
            sb.append(d.id).append(':').append(d.level).append(':').append(d.by == null ? "-" : d.by.toString()).append(':').append(d.ox).append(':')
                .append(d.oz).append(':').append(d.heading).append(':').append(d.path.length() == 0 ? "." : d.path).append(':').append(d.closed)
                .append(':').append(d.bends).append(':').append(d.turns).append(':').append(d.blocked ? 1 : 0).append(':');
            for (int j = 0; j < d.branches.size(); j++) {
                int[] b = d.branches.get(j);
                if (j > 0) sb.append('+');
                sb.append(b[0]).append('/').append(b[1]).append('/').append(b[2]).append('/').append(b[3]);
            }
            sb.append(':').append(d.parent).append('/').append(d.pAnchor).append('/').append(d.pSide);
        }
        // [econ32b] The barren count, kept with the works (an older note has none: every count starts at nothing).
        sb.append('|');
        for (int i = 0; i < w.sinceOre.length; i++) sb.append(i == 0 ? "" : ",").append(w.sinceOre[i]);
        w.raw = sb.toString();
        Ledger.note(w.village, NOTE, w.raw);
        CACHE.put(w.village, w);
    }

    @Nullable
    static Works parse(UUID village, String raw) {
        try {
            Works w = new Works(village);
            String[] parts = raw.split("\\|", -1);
            String[] h = parts[0].split(",");
            w.sx = Integer.parseInt(h[0]);
            w.sz = Integer.parseInt(h[1]);
            w.top = Integer.parseInt(h[2]);
            w.sunk = Integer.parseInt(h[3]);
            w.rooms = Integer.parseInt(h[4]);
            w.nextId = Integer.parseInt(h[5]);
            w.week = Long.parseLong(h[6]);
            w.dug = Integer.parseInt(h[7]);
            w.heap = Integer.parseInt(h[8]);
            w.head = "1".equals(h[9]);
            for (int i = 0; i < 5; i++) w.oreWeek[i] = Integer.parseInt(h[10 + i]);
            for (int i = 0; i < 5; i++) w.oreAll[i] = Integer.parseInt(h[15 + i]);
            if (h.length > 20) w.spent = Integer.parseInt(h[20]);                  // [growth24] (an older note has none)
            for (int i = 5, k = 21; i < w.oreWeek.length && k + 1 < h.length; i++, k += 2) {
                w.oreWeek[i] = Integer.parseInt(h[k]);
                w.oreAll[i] = Integer.parseInt(h[k + 1]);
            }
            if (parts.length > 1 && !parts[1].isEmpty()) {
                for (String s : parts[1].split(";")) {
                    String[] f = s.split(":", -1);
                    Drift d = new Drift();
                    d.id = Integer.parseInt(f[0]);
                    d.level = Integer.parseInt(f[1]);
                    d.by = "-".equals(f[2]) ? null : UUID.fromString(f[2]);
                    d.ox = Integer.parseInt(f[3]);
                    d.oz = Integer.parseInt(f[4]);
                    d.heading = Integer.parseInt(f[5]);
                    if (!".".equals(f[6])) d.path.append(f[6]);
                    d.closed = f[7].charAt(0);
                    d.bends = Integer.parseInt(f[8]);
                    d.turns = Integer.parseInt(f[9]);
                    d.blocked = "1".equals(f[10]);
                    if (f.length > 11 && !f[11].isEmpty()) {
                        for (String b : f[11].split("\\+")) {
                            String[] n = b.split("/");
                            d.branches.add(new int[]{ Integer.parseInt(n[0]), Integer.parseInt(n[1]), Integer.parseInt(n[2]), Integer.parseInt(n[3]) });
                        }
                    }
                    if (f.length > 12 && !f[12].isEmpty()) {
                        String[] n = f[12].split("/");
                        d.parent = Integer.parseInt(n[0]);
                        d.pAnchor = Integer.parseInt(n[1]);
                        d.pSide = Integer.parseInt(n[2]);
                    }
                    w.drifts.add(d);
                }
            }
            // [econ32b] A level marked worked out with not a block of drift dug on it (marked so the moment it opened, its
            // landing walls refused) is opened again: it was never worked.
            for (int id = 0; id < 32; id++) {
                if ((w.spent & (1 << id)) == 0) continue;
                int dug = 0;
                for (Drift d : w.drifts) if (d.level == id) dug += d.path.length();
                if (dug == 0 && (w.rooms & (1 << id)) != 0) w.spent &= ~(1 << id);
            }
            if (parts.length > 2 && !parts[2].isEmpty()) {                               // [econ32b] the barren count
                String[] c = parts[2].split(",");
                for (int i = 0; i < Math.min(c.length, w.sinceOre.length); i++) w.sinceOre[i] = Integer.parseInt(c[i].trim());
            }
            w.raw = raw;
            return w;
        } catch (RuntimeException e) {
            com.mojang.logging.LogUtils.getLogger().warn("[MCA-WORKS] unreadable works note: {}", e.toString());
            return null;
        }
    }

    // ------------------------------------------------------------------ the shaft

    /** How far down step i's floor is from the top: three a side, the corner landings flat. */
    static int drop(int i) { return 3 * (i / 4) + (i % 4); }

    /** The way each side of the square is walked down: east along the north side, then south, west, north. */
    static Direction walk(int side) {
        return switch (side) { case 0 -> Direction.EAST; case 1 -> Direction.SOUTH; case 2 -> Direction.WEST; default -> Direction.NORTH; };
    }

    /** The corner a side starts from, as signs: north-west, north-east, south-east, south-west. */
    static int[] diag(int side) {
        return switch (side) { case 0 -> new int[]{ -1, -1 }; case 1 -> new int[]{ 1, -1 }; case 2 -> new int[]{ 1, 1 }; default -> new int[]{ -1, 1 }; };
    }

    /** The columns of step i (two across a side, four on a corner) at its feet. */
    static List<BlockPos> stepCells(Works w, int i) {
        int s = (i / 4) % 4, k = i % 4, y = w.top - drop(i);
        List<BlockPos> out = new ArrayList<>(4);
        if (k == 0) {
            int[] o = diag(s);
            out.add(new BlockPos(w.sx + 2 * o[0], y, w.sz + 2 * o[1]));
            out.add(new BlockPos(w.sx + 3 * o[0], y, w.sz + 2 * o[1]));
            out.add(new BlockPos(w.sx + 2 * o[0], y, w.sz + 3 * o[1]));
            out.add(new BlockPos(w.sx + 3 * o[0], y, w.sz + 3 * o[1]));
            return out;
        }
        int a = k - 2;
        switch (s) {
            case 0 -> { out.add(new BlockPos(w.sx + a, y, w.sz - 2)); out.add(new BlockPos(w.sx + a, y, w.sz - 3)); }
            case 1 -> { out.add(new BlockPos(w.sx + 2, y, w.sz + a)); out.add(new BlockPos(w.sx + 3, y, w.sz + a)); }
            case 2 -> { out.add(new BlockPos(w.sx - a, y, w.sz + 2)); out.add(new BlockPos(w.sx - a, y, w.sz + 3)); }
            default -> { out.add(new BlockPos(w.sx - 2, y, w.sz - a)); out.add(new BlockPos(w.sx - 3, y, w.sz - a)); }
        }
        return out;
    }

    /** Where a folk walks on step i: its inner column. */
    static BlockPos stepPoint(Works w, int i) {
        return stepCells(w, i).get(0);
    }

    /** The way in from the surface: beside the first landing, to the west. */
    /** [econ32b] The way in at the top of the works for this town (WorksGoal: a climb that ran out of time ends there), or null. */
    @Nullable
    public static BlockPos topFor(ServerLevel level, AssistantEntity a) {
        Works w = works(level, villageOf(a));
        return w == null ? null : mouth(w);
    }

    /** Beside the first landing, level with it; the ground beyond is reached from it by the ramp (mouth). */
    static BlockPos approach(Works w) {
        return new BlockPos(w.sx - 4, w.top, w.sz - 2);
    }

    // ------------------------------------------------------------------ the levels

    /** The levels the ground has room for here, top first: each at least four sides of the shaft below the last. */
    static List<Lvl> plan(ServerLevel level, Works w) {
        List<Lvl> out = new ArrayList<>();
        int floor = level.getMinBuildHeight() + 14;          // VillageFolkEntity.deepestMine: no village mine goes deeper
        int prev = -100;
        for (int id = 0; id < NAMES.length; id++) {
            int n = id == DEEP ? (w.top - floor) / 3 : Math.round((w.top - AIM[id]) / 3.0f);
            n = Math.max(n, 4);
            int y = w.top - 3 * n;
            if (y < floor || n < prev + 4) continue;
            out.add(new Lvl(id, NAMES[id], n, y));
            prev = n;
        }
        // Ground too low for any level over the deepest a mine goes (a flat world's few blocks of rock): one level as deep as
        // the rock goes, a few blocks over the bottom of the world.
        // [glue5] Never a landing whose top row is in the surface skin (mayCut: y >= top - 1): it is refused cell by cell and
        // the level never opens. Two sides down at the least, if the rock goes that far; else one (the site is too shallow).
        if (out.isEmpty()) {
            // [glue5] as deep as the rock goes (a block of it under the floor), so its drifts have the most rock round them
            // before the daylight stops them (a low hill's flank, MineWorks.daylight)
            int n = Math.max(1, (w.top - Math.max(w.top - 12, level.getMinBuildHeight() + 1)) / 3);
            while (!clearOfSkin(w.top, w.top - 3 * n) && w.top - 3 * (n + 1) > level.getMinBuildHeight()) n++;
            out.add(new Lvl(COAL, NAMES[COAL], n, w.top - 3 * n));
        }
        MineLevels.extend(level, w, out, floor);           // [growth24] the next level of an ore whose level is worked out
        return out;
    }

    /** [glue5] A landing three high with its floor at y is cut below the surface skin of ground whose top is this. */
    static boolean clearOfSkin(int top, int y) {
        return y + 2 < top - 1;
    }

    /** The first landing at the lowest of the ground under it: a landing is never left hanging over a slope. [glue5] The
     *  works' top for a site there (TownMine weighs a site by it). */
    public static int worksTop(ServerLevel level, int sx, int sz) {
        int top = Integer.MAX_VALUE;
        for (int dx = 2; dx <= 3; dx++) for (int dz = 2; dz <= 3; dz++)
            top = Math.min(top, groundAt(level, sx - dx, sz - dz));
        // [0.380.0] Nor over the ground at the way in, where that is a few blocks lower (the first landing is cut into the slope).
        if (Arrived.here(level, (sx - 4) >> 4, (sz - 2) >> 4) && Arrived.here(level, (sx - 4) >> 4, (sz - 3) >> 4)) {
            int way = Math.min(groundAt(level, sx - 4, sz - 2), groundAt(level, sx - 4, sz - 3));
            if (way < top) top = Math.max(way, top - 4);
        }
        return top;
    }

    /** [glue5] Has ground whose top is this the depth for a level clear of the skin, with rock under its floor? */
    public static boolean deepEnough(ServerLevel level, int top) {
        for (int n = 1; top - 3 * n > level.getMinBuildHeight(); n++) if (clearOfSkin(top, top - 3 * n)) return true;
        return false;
    }

    @Nullable
    static Lvl lvl(List<Lvl> plan, int id) {
        for (Lvl l : plan) if (l.id() == id) return l;
        return null;
    }

    static BlockPos roomMiddle(Works w, Lvl l) {
        int[] o = diag(l.side());
        return new BlockPos(w.sx + ROOM_OFF * o[0], l.y(), w.sz + ROOM_OFF * o[1]);
    }

    /** The landing's cells in the order they are cut: the mouth from the corner first, then outward. */
    static List<BlockPos> roomCells(Works w, Lvl l) {
        int[] o = diag(l.side());
        int y = l.y();
        List<BlockPos> out = new ArrayList<>();
        out.add(new BlockPos(w.sx + 3 * o[0], y, w.sz + 4 * o[1]));
        out.add(new BlockPos(w.sx + 2 * o[0], y, w.sz + 4 * o[1]));
        out.add(new BlockPos(w.sx + 4 * o[0], y, w.sz + 3 * o[1]));
        out.add(new BlockPos(w.sx + 4 * o[0], y, w.sz + 2 * o[1]));
        for (int r = 0; r <= 4; r++) {                       // rows out from the shaft, corner-ways
            for (int a = 0; a <= r; a++) {
                int b = r - a;
                out.add(new BlockPos(w.sx + (4 + a) * o[0], y, w.sz + (4 + b) * o[1]));
            }
        }
        for (int r = 5; r <= 8; r++) {
            for (int a = r - 4; a <= 4; a++) {
                int b = r - a;
                out.add(new BlockPos(w.sx + (4 + a) * o[0], y, w.sz + (4 + b) * o[1]));
            }
        }
        return out;
    }

    // ------------------------------------------------------------------ where it may cut

    /** Inside the mine's own ground (its reserved faces, two blocks in from their edge), clear of the town and other mines. */
    static boolean inGround(ServerLevel level, Works w, int x, int y, int z) {
        boolean deep = DeepGround.under(level, w, x, y, z);                    // [deep438] so far down, out under the town's plan too
        BlockPos site = new BlockPos(w.sx, 0, w.sz);
        for (int[] c : new int[][]{ { x, z }, { x - 2, z - 2 }, { x + 2, z - 2 }, { x - 2, z + 2 }, { x + 2, z + 2 } }) {
            int[] f = MineReach.face(site, c[0], c[1]);                    // [growth24] out to the widened ground's rings
            if (f == null || !MineGround.faceReserved(w.village, f[0], f[1]) && !(deep && DeepGround.may(level, w, f[0], f[1]))) return false;
        }
        if (MineGround.otherMeets(w.village, x - 2, z - 2, x + 2, z + 2)) return false;
        if (deep) return true;
        Villages.Village v = Villages.get(w.village);
        // [econ32b] The mine's ground is set aside for good: only what the town has built over it keeps a drift off, not the
        // plan's reach. A town that laid out its fourth and fifth rings (CityGrowth) had its plan run out over its mine, every
        // landing wall of a new level "in the town's ground", and its new levels were called worked out with no drift on them.
        return v == null || !TownMine.underTheTown(TownMine.builtGround(w.village, v.centre(), level.getGameTime()), new BlockPos(x, 0, z), 2);
    }

    /** May a drift or a branch be cut at this column: in the mine's ground and clear of the shaft. */
    static boolean fits(ServerLevel level, Works w, int x, int y, int z) {
        if (Math.max(Math.abs(x - w.sx), Math.abs(z - w.sz)) <= KEEP) return false;
        return inGround(level, w, x, y, z);
    }

    /** [growth22] Rock a drift keeps between itself and the open air outside, every way and overhead. */
    public static final int SKIN = 2;

    /**
     * [growth22] Would a tunnel cell here, this tall, come within {@link #SKIN} blocks of the open air: a column within two
     * blocks (corners too) whose ground (the first thing a body stands on, leaves and grass not counted) is no higher than
     * two over its roof. On a mountain's flank a drift driven level out of the hill met its side and broke out into the
     * daylight, and its miners walked out of it onto the slope; now it stops two blocks short and turns, or ends there.
     */
    public static boolean daylight(ServerLevel level, BlockPos cell, int height) {
        int roof = cell.getY() + height + SKIN - 1;
        for (int dx = -SKIN; dx <= SKIN; dx++) {
            for (int dz = -SKIN; dz <= SKIN; dz++) {
                int x = cell.getX() + dx, z = cell.getZ() + dz;
                if (!Arrived.here(level, x >> 4, z >> 4)) continue;
                if (level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) <= roof) return true;
            }
        }
        return false;
    }

    /** May a miner of the works break this block (a vein it follows, a cell of its task): the world's own, in the mine's ground. */
    public static boolean mayCut(ServerLevel level, @Nullable UUID village, BlockPos pos, BlockState s) {
        Works w = village == null ? null : works(level, village);
        if (w == null) return false;
        boolean ramp = inRamp(w, pos);                       // [0.380.0] the way in, up through the bank
        if (pos.getY() >= w.top - 1 && !inShaftTop(w, pos) && !ramp) return false;
        if (s.getDestroySpeed(level, pos) < 0 || s.hasBlockEntity()) return false;
        if (pos.getY() < w.top - DeepGround.COVER && PlayerBlocks.placed(level, pos)) return false;     // [deep438] somebody's own digging, down there
        if (ramp) return ShaftStair.natural(level, pos, s);
        // In the works' own ground anything the rock holds is cut through (a cave's tuff and calcite, an old mineshaft's
        // timbers, its own cobblestone seals); what holds something (a chest, a spawner) never.
        // The shaft and its landings (the works' own core, on the mine's first face) always; the drifts in the mine's ground.
        return Math.max(Math.abs(pos.getX() - w.sx), Math.abs(pos.getZ() - w.sz)) <= ROOM_OFF + ROOM_HALF + 1 || inGround(level, w, pos.getX(), pos.getY(), pos.getZ());
    }

    /** [tp47] Out on the ground's top under the sky (not down the shaft's open first steps, not in the works). */
    static boolean onSurface(ServerLevel level, Works w, BlockPos p) {
        return !inShaftTop(w, p) && level.canSeeSky(p.above());
    }

    private static boolean inShaftTop(Works w, BlockPos pos) {
        return Math.max(Math.abs(pos.getX() - w.sx), Math.abs(pos.getZ() - w.sz)) <= RING && pos.getY() <= w.top + 3;
    }

    // ------------------------------------------------------------------ tasks

    /** A piece of work in the works: the cells to cut (feet, in order), where it stands for each, and the way there. */
    public static final class Task {
        public final Kind kind;
        public final int level, drift, anchor, side, height;
        public final List<BlockPos> cells = new ArrayList<>();
        public final List<BlockPos> stand = new ArrayList<>();
        public List<BlockPos> route = List.of();
        final String claim;
        /** Filled in as it is worked: cells cut, ore taken, blocks broken, and why it stopped short ("" when it did not). */
        public int cut, ore, broke;
        /** [0.380.0] The way in, cut down to the first landing: none of the shaft's steps. */
        boolean ramp;
        public String why = "";

        Task(Kind kind, int level, int drift, int anchor, int side, int height, String claim) {
            this.kind = kind;
            this.level = level;
            this.drift = drift;
            this.anchor = anchor;
            this.side = side;
            this.height = height;
            this.claim = claim;
        }

        public String words() {
            return switch (kind) {
                case SHAFT -> ramp ? "cutting the way in to the shaft" : "sinking the main shaft";
                case ROOM -> "cutting the landing of " + MineLevels.name(level);   // [growth24] further levels named too
                case FACE -> "driving a drift on " + MineLevels.name(level);
                case BRANCH -> "cutting a branch on " + MineLevels.name(level);
            };
        }
    }

    private record Claim(UUID by, long until, int level, String words) {}
    private static final Map<UUID, Map<String, Claim>> CLAIMS = new ConcurrentHashMap<>();
    /** Miners with nothing free to cut: they wait at the pithead till then. */
    private static final Map<UUID, Long> REST = new ConcurrentHashMap<>();
    /** Each miner's way down as it stands (its last task's), for the walk to its next. */
    private static final Map<UUID, Task> LAST = new ConcurrentHashMap<>();

    private static boolean claim(Works w, String key, VillageFolkEntity f, long now, int level, String words) {
        Map<String, Claim> m = CLAIMS.computeIfAbsent(w.village, k -> new ConcurrentHashMap<>());
        Claim c = m.get(key);
        if (c != null && c.until() > now && !c.by().equals(f.getUUID()) && onShift(w.village, c.by())) return false;
        m.values().removeIf(x -> x.by().equals(f.getUUID()) || x.until() <= now);
        m.put(key, new Claim(f.getUUID(), now + CLAIM_TICKS, level, words));
        return true;
    }

    private static boolean claimed(Works w, String key, VillageFolkEntity f, long now) {
        Map<String, Claim> m = CLAIMS.get(w.village);
        Claim c = m == null ? null : m.get(key);
        return c != null && c.until() > now && !c.by().equals(f.getUUID()) && onShift(w.village, c.by());
    }

    /** Is this miner on a shift in the works now? A claim held by one called away to other work is let go. */
    private static boolean onShift(UUID village, UUID by) {
        for (AssistantEntity a : Villages.folkOf(village)) {
            if (a.getUUID().equals(by)) return a.running(com.jrpetty.mcassistant.entity.goal.WorksGoal.class);
        }
        return false;
    }

    /** [works98] The pieces put down with nothing done on them, by town and claim: how many times. */
    private static final Map<UUID, Map<String, Integer>> NOWHERE = new ConcurrentHashMap<>();

    /** [works98] A piece a miner got nowhere with: true the second time (a drift's face, a branch), when it is closed. */
    public static boolean nowhereAgain(@Nullable UUID village, Task t) {
        if (village == null || t.kind != Kind.FACE && t.kind != Kind.BRANCH) return false;
        Map<String, Integer> m = NOWHERE.computeIfAbsent(village, k -> new ConcurrentHashMap<>());
        if (m.merge(t.claim, 1, Integer::sum) < 2) return false;
        m.remove(t.claim);
        return true;
    }

    /** Its claim let go (its shift over, or broken off). */
    public static void release(@Nullable UUID village, @Nullable Task t, UUID by) {
        if (village == null || t == null) return;
        Map<String, Claim> m = CLAIMS.get(village);
        Claim c = m == null ? null : m.get(t.claim);
        if (c != null && c.by().equals(by)) m.remove(t.claim);
    }

    /** Tests: towns whose shaft is left as deep as it is. */
    private static final Set<UUID> SHAFT_HELD = ConcurrentHashMap.newKeySet();

    /** Tests: nobody takes this town's shaft on past where it is (its levels in a test's few layers of rock are soon worked out). */
    public static void holdShaftForTests(UUID village) { SHAFT_HELD.add(village); }

    /**
     * [near483] Down on a level of the very ore it is wanted for, with work still on it: it stays there. (Sent from the iron level to the second iron level
     * and back as the town's wants were shared out afresh each minute, a miner spent its shift on the stairs between them.)
     */
    private static Lvl stayOn(ServerLevel level, Works w, List<Lvl> plan, Lvl want, VillageFolkEntity f) {
        Task last = LAST.get(f.getUUID());
        if (last == null || last.level == want.id() || MineLevels.base(last.level) != MineLevels.base(want.id()) || !below(f)) return want;
        Lvl on = lvl(plan, last.level);
        return on == null || Math.abs(f.getBlockY() - on.y()) > 6 || MineLevels.spent(w, on.id()) || !MineDemand.mayWork(plan, on, f.pickTierCarried()) ? want : on;
    }

    /** This miner's next piece of work in the works, claimed for it; null when nothing is free for it now. */
    @Nullable
    public static Task next(ServerLevel level, VillageFolkEntity f) {
        Works w = works(level, f.ownerId());
        if (w == null) return null;
        List<Lvl> plan = plan(level, w);
        if (plan.isEmpty()) return null;
        long now = level.getGameTime();
        newWeek(level, w);
        Lvl want = stayOn(level, w, plan, MineDemand.levelFor(level, w, plan, f), f);
        Task t = MineLevels.spent(w, want.id()) ? null : workOn(level, w, plan, want, f, now);   // [growth24] a worked-out level never looked over again
        if (t != null) return t;
        // Nothing free on its own level: the nearest other it may work.
        List<Lvl> others = new ArrayList<>(plan);
        others.remove(want);
        others.sort(java.util.Comparator.comparingInt(l -> Math.abs(l.y() - want.y())));
        int tier = f.pickTierCarried();
        for (Lvl l : others) {
            if (!MineDemand.mayWork(plan, l, tier) || MineLevels.spent(w, l.id())) continue;   // [growth24]
            t = workOn(level, w, plan, l, f, now);
            if (t != null) return t;
        }
        return null;
    }

    @Nullable
    private static Task workOn(ServerLevel level, Works w, List<Lvl> plan, Lvl want, VillageFolkEntity f, long now) {
        if (w.sunk <= want.corner()) {
            // The shaft is not down to it yet: sink it (one miner at a time), or work the deepest level open above it.
            if (!SHAFT_HELD.contains(w.village) && claim(w, "shaft", f, now, -1, "sinking the main shaft")) {
                Task t = rampTask(level, w);
                if (t == null) t = shaftTask(w, plan);
                if (t != null) {
                    com.mojang.logging.LogUtils.getLogger().info("[MCA-WORKS] {}: {} takes the main shaft on from step {} of {}, for {} at Y{}", Villages.name(w.village),
                        f.displayNameCap(), w.sunk, want.corner(), want.name(), want.y());
                    return t;
                }
                release(w.village, new Task(Kind.SHAFT, -1, 0, 0, 0, 3, "shaft"), f.getUUID());
            }
            return null;
        }
        if ((w.rooms & (1 << want.id())) == 0) {
            if (!claim(w, "room:" + want.id(), f, now, want.id(), "cutting the landing of " + want.name())) return null;
            return roomTask(w, want);
        }
        return driftTask(level, w, want, f, now);
    }

    @Nullable
    private static Task shaftTask(Works w, List<Lvl> plan) {
        int bottom = plan.get(plan.size() - 1).corner();
        if (w.sunk > bottom) return null;
        Task t = new Task(Kind.SHAFT, -1, 0, w.sunk, 0, ShaftStair.HEAD, "shaft");   // [stairs44] four high: a jump up it clears the roof
        for (int i = w.sunk; i < Math.min(w.sunk + 4, bottom + 1); i++) {
            BlockPos from = i == 0 ? approach(w) : stepPoint(w, i - 1);
            for (BlockPos c : stepCells(w, i)) {
                t.cells.add(c);
                t.stand.add(from);
            }
        }
        t.route = shaftUp(w, w.sunk - 1);
        java.util.Collections.reverse(t.route);
        return t;
    }

    private static Task roomTask(Works w, Lvl l) {
        Task t = new Task(Kind.ROOM, l.id(), 0, 0, 0, 3, "room:" + l.id());
        List<BlockPos> cells = roomCells(w, l);
        Set<Long> open = new HashSet<>();
        for (BlockPos c : stepCells(w, l.corner())) open.add(c.asLong());
        for (BlockPos c : cells) {
            BlockPos from = null;
            for (Direction d : Direction.Plane.HORIZONTAL) {
                if (open.contains(c.relative(d).asLong())) { from = c.relative(d); break; }
            }
            if (from == null) from = stepPoint(w, l.corner());
            t.cells.add(c);
            t.stand.add(from);
            open.add(c.asLong());
        }
        t.route = new ArrayList<>(shaftUp(w, l.corner()));
        java.util.Collections.reverse(t.route);
        return t;
    }

    /** The drift work on a level for this miner: its own, a friend's, a new one, anybody's left. */
    @Nullable
    private static Task driftTask(ServerLevel level, Works w, Lvl l, VillageFolkEntity f, long now) {
        UUID me = f.getUUID();
        // [econ32] A level gone barren (hundreds of blocks of drift since its last ore): worked out, and the next of its ore opened.
        if (MineLevels.barren(w, l)) {
            com.mojang.logging.LogUtils.getLogger().info("[MCA-WORKS] {}: {} gone barren ({} blocks since its last ore)", Villages.name(w.village), l.name(), MineLevels.sinceOre(w, l.id()));
            MineLevels.clearCut(w, l.id());
            MineLevels.markSpent(level, w, l);
            return null;
        }
        List<Drift> here = new ArrayList<>();
        for (Drift d : w.drifts) if (d.level == l.id()) here.add(d);
        shutOff(level, w, l, here, now);
        Map<Long, Integer> up = stepsUp(level, f);
        // Its own drift: the branches behind the face first while two or more wait, then the face.
        for (Drift d : here) {
            if (!me.equals(d.by)) continue;
            Task t = pendingBranches(level, w, d, l) >= 2 ? branchTask(level, w, l, d, f, now, up, Integer.MAX_VALUE) : null;
            if (t == null && d.closed == '-' && !claimed(w, "face:" + d.id, f, now)) t = faceTask(level, w, l, d, f, now);
            if (t == null) t = branchTask(level, w, l, d, f, now, up, Integer.MAX_VALUE);
            if (t != null) return t;
        }
        // Company: a friend's drift (or, for a sociable one, anybody's) to cut the branches of, working the other side of it.
        if (wantsCompany(f, level)) {
            Drift best = null;
            int bestAff = Integer.MIN_VALUE;
            for (Drift d : here) {
                if (d.by == null || me.equals(d.by) || pendingBranches(level, w, d, l) == 0) continue;
                int aff = f.life().affinity(d.by);
                if (aff < Social.FRIEND && !f.life().has(Social.Trait.SOCIABLE)) continue;
                if (aff > bestAff) { bestAff = aff; best = d; }
            }
            if (best != null) {
                Task t = branchTask(level, w, l, best, f, now, up, COMPANY_WALK);
                if (t != null) return t;
            }
        }
        // A drift of its own from a wall of the landing nobody has started from.
        BlockPos r = roomMiddle(w, l);
        List<Direction> ways = new ArrayList<>(Direction.Plane.HORIZONTAL.stream().toList());
        java.util.Collections.rotate(ways, Math.floorMod(me.hashCode(), 4));          // each its own way first
        Direction pinned = PIN.get(w.village);
        if (pinned != null) { ways.remove(pinned); ways.add(0, pinned); }
        for (Direction d : ways) {
            int ox = r.getX() + 2 * d.getStepX(), oz = r.getZ() + 2 * d.getStepZ();
            boolean taken = false;
            for (Drift o : here) if (o.ox == ox && o.oz == oz) { taken = true; break; }
            if (taken || !fits(level, w, ox + d.getStepX(), l.y(), oz + d.getStepZ())) continue;
            Drift n = new Drift();
            n.id = w.nextId++;
            n.level = l.id();
            n.by = me;
            n.ox = ox;
            n.oz = oz;
            n.heading = d.get2DDataValue();
            w.drifts.add(n);
            save(w);
            Task t = faceTask(level, w, l, n, f, now);
            if (t != null) {
                Villages.tell(w.village, level.getDayTime() / 24000L, f.displayNameCap() + " started a drift " + d.getName() + " on " + l.name() + " of the mine");
                return t;
            }
        }
        // The landing's walls all taken: a cross-cut driven on from the end of a branch, every fourth branch along a drift, so the level is laid out
        // in panels (parallel drifts sixteen apart, their branches meeting between them); anybody's branches; a drift whose miner is not at its face.
        // [near483] Whichever is the shortest walk from where it stands. (The first of them in the books, before: in a mine a hundred and sixty blocks
        // across every stretch of six blocks cut was followed by a walk from one corner of it to the other, half a miner's shift.)
        List<Open> open = new ArrayList<>();
        for (Drift d : here) {
            int[] far = null;
            for (int a = BRANCH_EVERY; a < d.path.length() && a < d.shut; a += BRANCH_EVERY) {
                for (int side : new int[]{ 1, -1 }) {
                    int[] b = d.branch(a, side);
                    boolean cut = b != null && b[3] != 0;
                    if (cut ? b[2] < d.branchLen(a) || a % (4 * BRANCH_EVERY) != 0 : !anchor(d, a) || claimed(w, "branch:" + d.id + ":" + a + ":" + side, f, now)) continue;
                    if (far == null) far = far(w, l, d, up);
                    open.add(new Open(d, a, side, cut ? far[a] + b[2] : far[a] + BRANCH_TOLL));
                }
            }
            if (d.closed != '-' || claimed(w, "face:" + d.id, f, now)) continue;
            if (far == null) far = far(w, l, d, up);
            open.add(new Open(d, -1, 0, far[d.path.length()] + FACE_TOLL));
        }
        open.sort(java.util.Comparator.comparingInt(Open::far));
        for (Open o : open) {
            if (o.a() < 0) {
                Task t = faceTask(level, w, l, o.d(), f, now);
                if (t != null) return t;
                continue;
            }
            int[] b = o.d().branch(o.a(), o.side());
            if (b == null || b[3] == 0) {
                Task t = branchAt(level, w, l, o.d(), o.a(), o.side(), f, now);
                if (t != null) return t;
                continue;
            }
            Direction along = dirOf(o.d().path.charAt(o.a()));
            Direction out = o.side() > 0 ? along.getClockWise() : along.getCounterClockWise();
            BlockPos end = o.d().cell(o.a(), l.y()).relative(out, b[2]);
            boolean taken = false;
            for (Drift x : w.drifts) if (x.level == l.id() && x.ox == end.getX() && x.oz == end.getZ()) { taken = true; break; }
            if (taken || !fitsAhead(level, w, end, out, 3)) continue;
            Drift n = new Drift();
            n.id = w.nextId++;
            n.level = l.id();
            n.by = me;
            n.ox = end.getX();
            n.oz = end.getZ();
            n.heading = out.get2DDataValue();
            n.parent = o.d().id;
            n.pAnchor = o.a();
            n.pSide = o.side();
            w.drifts.add(n);
            save(w);
            Task t = faceTask(level, w, l, n, f, now);
            if (t != null) return t;
        }
        if (MineLevels.workedOut(level, w, l, here)) MineLevels.markSpent(level, w, l);   // [growth24] nothing left on it: the next level of its ore
        return null;
    }

    /** [plug483] When each level's drifts were last looked along, by town and level. */
    private static final Map<String, Long> LOOKED_ALONG = new ConcurrentHashMap<>();
    /** [plug483] Drifts closed for water kept back by a plug across them (the tests). */
    public static volatile int SHUT_OFF;

    /**
     * [plug483] The drifts of a level looked along once a minute for a plug across them that keeps water or lava back (a lake come through the roof, stopped
     * with cobblestone where it ran in): what lies beyond it is not to be had. Its face is closed, no branch is cut from beyond it, nor from a cross-cut off
     * beyond it. (Two drifts under a lake were plugged so near their ends: their faces were booked as open, and every miner the town had for its coal walked
     * down to one of them, stood at the plug three minutes, and was sent up for the next, for days. The level was never worked out, so no more was opened.)
     */
    private static void shutOff(ServerLevel level, Works w, Lvl l, List<Drift> here, long now) {
        String key = w.village + "/" + l.id();
        Long was = LOOKED_ALONG.get(key);
        if (was != null && now >= was && now - was < 1200L) return;
        LOOKED_ALONG.put(key, now);
        boolean any = false;
        for (Drift d : here) {
            d.shut = Integer.MAX_VALUE;
            BlockPos.MutableBlockPos c = new BlockPos.MutableBlockPos(d.ox, l.y(), d.oz);
            for (int i = 0; i < d.path.length(); i++) {
                c.move(dirOf(d.path.charAt(i)));
                if (!Arrived.here(level, c)) break;                                          // (not in the world just now: taken for open)
                if (plugged(level, c)) { d.shut = i; any = true; break; }
            }
        }
        for (boolean more = any; more; ) {                                                   // and what was driven on from beyond a plug
            more = false;
            for (Drift d : here) {
                if (d.parent == 0 || d.shut == 0) continue;
                for (Drift p : here) if (p.id == d.parent && d.pAnchor >= p.shut) { d.shut = 0; more = true; }
            }
        }
        if (!any) return;
        int closed = 0;
        for (Drift d : here) if (d.closed == '-' && d.shut <= d.path.length() && (d.shut < d.path.length() || d.shut == 0)) { d.closed = 'w'; d.blocked = false; closed++; }
        if (closed == 0) return;
        SHUT_OFF += closed;
        save(w);
        com.mojang.logging.LogUtils.getLogger().info("[MCA-WORKS] {}: {} drifts of {} shut off by water kept back with a plug: closed", Villages.name(w.village), closed, l.name());
    }

    /** [plug483] Solid across a tunnel's way at the feet or the head, with water or lava against it? (A fall of sand or gravel is dug out; so is a dry plug.) */
    private static boolean plugged(ServerLevel level, BlockPos c) {
        boolean solid = false, wet = false;
        for (int h = 0; h < 2; h++) {
            BlockPos p = c.above(h);
            BlockState s = level.getBlockState(p);
            if (s.getBlock() instanceof net.minecraft.world.level.block.FallingBlock || !s.isCollisionShapeFullBlock(level, p)) continue;
            solid = true;
            for (Direction d : Direction.values()) if (!level.getFluidState(p.relative(d)).isEmpty()) wet = true;
        }
        return solid && wet;
    }

    /** [near483] Something free to cut on a level: a branch off this drift at this cell, a cross-cut from that branch's end, or (a below 0) the drift's face. */
    private record Open(Drift d, int a, int side, int far) {}
    /** A branch is six blocks and then another walk, a face six and then on, a cross-cut a drift of its own: so much further is as good. */
    private static final int BRANCH_TOLL = 10, FACE_TOLL = 4, COMPANY_WALK = 64;

    /** The cells of this folk's way up from where it stands, by how many steps off each is; empty on the surface. */
    private static Map<Long, Integer> stepsUp(ServerLevel level, AssistantEntity a) {
        Map<Long, Integer> out = new HashMap<>();
        List<BlockPos> up = wayUp(level, a);
        if (up != null) for (int i = 0; i < up.size(); i++) out.putIfAbsent(up.get(i).asLong(), i);
        return out;
    }

    /** How many steps it is through the works to each cell of a drift (and last, to where its next one will be), from the foot of that way up. */
    private static int[] far(Works w, Lvl l, Drift d, Map<Long, Integer> up) {
        int n = d.path.length(), at = 0;
        List<BlockPos> way = driftUp(w, l, d, n - 1);
        int[] out = new int[n + 1];
        for (int i = way.size() - 1; i >= 0; i--) {
            Integer u = up.get(way.get(i).asLong());
            at = u != null ? u : at + 1;
            if (n - 1 - i >= 0) out[n - 1 - i] = at;
        }
        out[n] = at + 1;
        return out;
    }

    /** A sociable one always likes company; a shy one never; the rest one day in three. */
    static boolean wantsCompany(VillageFolkEntity f, ServerLevel level) {
        if (f.life().has(Social.Trait.SOCIABLE)) return true;
        if (f.life().has(Social.Trait.SHY)) return false;
        return Math.floorMod(f.getUUID().hashCode() + level.getDayTime() / 24000L, 3) == 0;
    }

    static int pendingBranches(ServerLevel level, Works w, Drift d, Lvl l) {
        int n = 0;
        for (int a = BRANCH_EVERY; a < d.path.length() - 1 && a < d.shut; a += BRANCH_EVERY) {
            if (!anchor(d, a)) continue;
            for (int side : new int[]{ 1, -1 }) {
                int[] b = d.branch(a, side);
                if (b == null || b[3] == 0) n++;
            }
        }
        return n;
    }

    /** A branch may be cut here: the drift runs straight through it (not by a turn). */
    static boolean anchor(Drift d, int a) {
        if (a < 1 || a + 1 >= d.path.length()) return false;
        char c = d.path.charAt(a);
        return d.path.charAt(a - 1) == c && d.path.charAt(a + 1) == c;
    }

    /** The nearest of a drift's branches still to cut, no further than this. */
    @Nullable
    private static Task branchTask(ServerLevel level, Works w, Lvl l, Drift d, VillageFolkEntity f, long now, Map<Long, Integer> up, int most) {
        List<Open> open = new ArrayList<>();
        int[] far = null;
        for (int a = BRANCH_EVERY; a < d.path.length() - 1 && a < d.shut; a += BRANCH_EVERY) {
            if (!anchor(d, a)) continue;
            for (int side : new int[]{ 1, -1 }) {
                int[] b = d.branch(a, side);
                if (b != null && b[3] != 0) continue;
                if (far == null) far = far(w, l, d, up);
                if (far[a] <= most) open.add(new Open(d, a, side, far[a]));
            }
        }
        open.sort(java.util.Comparator.comparingInt(Open::far));
        for (Open o : open) {
            Task t = branchAt(level, w, l, d, o.a(), o.side(), f, now);
            if (t != null) return t;
        }
        return null;
    }

    @Nullable
    private static Task branchAt(ServerLevel level, Works w, Lvl l, Drift d, int a, int side, VillageFolkEntity f, long now) {
        int[] b = d.branch(a, side);
        if (b != null && b[3] != 0) return null;
        String key = "branch:" + d.id + ":" + a + ":" + side;
        if (claimed(w, key, f, now)) return null;
        Direction along = dirOf(d.path.charAt(a));
        Direction out = side > 0 ? along.getClockWise() : along.getCounterClockWise();
        BlockPos root = d.cell(a, l.y());
        int done = b == null ? 0 : b[2];
        int len = d.branchLen(a);
        Task t = new Task(Kind.BRANCH, l.id(), d.id, a, side, 2, key);
        boolean bare = done == 0 && CaveCrossing.bare(level, w.village, root.relative(out));     // [cross438] out over a cave: no rock there, only the way's low wall
        for (int j = done + 1; j <= len && !bare; j++) {
            BlockPos c = root.relative(out, j);
            if (!fits(level, w, c.getX(), c.getY(), c.getZ()) || daylight(level, c, 2)) break;   // [growth22] never out to the open air
            t.cells.add(c);
            t.stand.add(root.relative(out, j - 1));
        }
        if (t.cells.isEmpty()) {                     // nothing to cut there: done with it
            if (b == null) d.branches.add(new int[]{ a, side, done, 1 }); else b[3] = 1;
            save(w);
            return null;
        }
        if (!claim(w, key, f, now, l.id(), "cutting a branch of " + who(w, d) + " drift on " + l.name())) return null;
        t.route = new ArrayList<>(driftUp(w, l, d, a));
        if (done > 0) for (int j = done; j >= 1; j--) t.route.add(0, root.relative(out, j));
        java.util.Collections.reverse(t.route);
        return t;
    }

    private static String who(Works w, Drift d) {
        AssistantEntity a = null;
        if (d.by != null) for (AssistantEntity x : Villages.folkOf(w.village)) if (x.getUUID().equals(d.by)) a = x;
        return a != null ? a.displayNameCap() + "'s" : "a";
    }

    /** The face of a drift: its next few cells, turning first where it is due to turn or must. */
    @Nullable
    private static Task faceTask(ServerLevel level, Works w, Lvl l, Drift d, VillageFolkEntity f, long now) {
        if (d.closed != '-') return null;
        // [fixes14] Turned and turned again and got nowhere (a cave or the open works on every side of its tip): closed. A
        // miner took its face up a thousand times in two days, each time "stopped: cave" before a block was cut.
        if (d.turns > d.path.length() + 8) {
            d.closed = d.why;
            save(w);
            return null;
        }
        Direction dir = d.dir();
        BlockPos tip = d.path.length() == 0 ? new BlockPos(d.ox, l.y(), d.oz) : d.cell(d.path.length() - 1, l.y());
        Direction head = Direction.from2DDataValue(d.heading);
        boolean onHeading = dir == head;
        int straight = d.path.length() == 0 ? 0 : d.straight();
        Direction way = dir;
        boolean edge = !fitsAhead(level, w, tip, dir, 1);
        boolean blocked = d.blocked || edge;
        if (blocked) {
            way = turn(level, w, d, tip, dir, head, true);
        } else if (d.path.length() > 2 && !CaveCrossing.open(level, tip.relative(dir)) && (onHeading ? straight >= d.segLen() : straight >= d.jogLen())) {
            Direction t = turn(level, w, d, tip, dir, head, false);
            if (t != null) way = t;
        }
        if (way == null) {
            d.closed = d.blocked ? d.why : 'e';
            d.blocked = false;
            save(w);
            return null;
        }
        // On a dog-leg whose way back is the edge of the ground: the dog-leg becomes the drift's way (a bend), and it is
        // driven on in long runs again, not a block at a time.
        if (way == dir && !onHeading && !fitsAhead(level, w, tip, head, 3) && d.bends < 2) {
            d.heading = dir.get2DDataValue();
            d.bends++;
        }
        if (way != dir) {
            d.turns++;
            if (edge && onHeading && way != head) {                     // bent away for good at the edge; round water, lava or a cave, a dog-leg
                d.heading = way.get2DDataValue();
                d.bends++;
            }
        }
        d.blocked = false;
        if (!claim(w, "face:" + d.id, f, now, l.id(), "driving " + who(w, d) + " drift " + Direction.from2DDataValue(d.heading).getName() + " on " + l.name())) {
            save(w);
            return null;
        }
        Task t = new Task(Kind.FACE, l.id(), d.id, d.path.length(), 0, 2, "face:" + d.id);
        BlockPos at = tip;
        int run = way == dir ? straight : 0;
        boolean wayIsHead = way == Direction.from2DDataValue(d.heading);
        for (int k = 0; k < FACE_CELLS; k++) {
            BlockPos c = at.relative(way);
            if (!fits(level, w, c.getX(), c.getY(), c.getZ()) || daylight(level, c, 2)) break;   // [growth22] never out to the open air
            t.cells.add(c);
            t.stand.add(at);
            at = c;
            run++;
            if (d.path.length() + k + 1 > 2 && run >= (wayIsHead ? d.segLen() : d.jogLen()) && !CaveCrossing.open(level, c.relative(way))) break;   // a turn is due here (never half way over a cave)
        }
        save(w);
        if (t.cells.isEmpty()) {
            release(w.village, t, f.getUUID());
            return null;
        }
        t.route = new ArrayList<>(driftUp(w, l, d, d.path.length() - 1));
        java.util.Collections.reverse(t.route);
        return t;
    }

    static boolean fitsAhead(ServerLevel level, Works w, BlockPos from, Direction d, int n) {
        for (int i = 1; i <= n; i++) {
            BlockPos c = from.relative(d, i);
            if (!fits(level, w, c.getX(), c.getY(), c.getZ())) return false;
            if (daylight(level, c, 2)) return false;                     // [growth22] the hillside ahead: an edge, as the ground's is
        }
        return true;
    }

    /**
     * Which way a drift turns. Due a turn on a long straight run: a dog-leg to one side (each drift its own way first, the
     * next the other), and back on its heading after a few blocks. Blocked: to whichever side has room for three blocks
     * (two bends at most, then it is closed); on a dog-leg, back to its heading. Null when it can go no further.
     */
    @Nullable
    private static Direction turn(ServerLevel level, Works w, Drift d, BlockPos tip, Direction cur, Direction head, boolean blocked) {
        if (cur != head) {
            if (fitsAhead(level, w, tip, head, 3)) return head;
            return blocked ? null : cur;
        }
        if (blocked && d.bends >= 2) return null;
        Direction a = Math.floorMod(d.id + d.turns, 2) == 0 ? head.getClockWise() : head.getCounterClockWise();
        for (Direction side : new Direction[]{ a, a.getOpposite() }) {
            if (fitsAhead(level, w, tip, side, 3) && !runsBack(d, side)) return side;
        }
        return null;
    }

    /** Would it run back along its own way (the way it came in by on its last bend)? */
    private static boolean runsBack(Drift d, Direction side) {
        for (int i = 0; i < d.path.length(); i++) if (dirOf(d.path.charAt(i)) == side.getOpposite()) return true;
        return false;
    }

    // ------------------------------------------------------------------ ways

    /** From step i up the shaft to the way in. */
    static List<BlockPos> shaftUp(Works w, int i) {
        List<BlockPos> out = new ArrayList<>();
        for (int k = i; k >= 0; k--) out.add(stepPoint(w, k));
        out.add(approach(w));
        for (int j = 1; j < w.ramp; j++) out.add(new BlockPos(w.sx - 4 - j, w.top + j, w.sz - 2));     // [0.380.0] and up the ramp
        if (w.ramp > 0) out.add(mouth(w));
        return out;
    }

    static List<BlockPos> roomUp(Works w, Lvl l) {
        int[] o = diag(l.side());
        List<BlockPos> out = new ArrayList<>();
        out.add(roomMiddle(w, l));
        out.add(new BlockPos(w.sx + 4 * o[0], l.y(), w.sz + 4 * o[1]));
        out.add(new BlockPos(w.sx + 3 * o[0], l.y(), w.sz + 4 * o[1]));
        out.add(new BlockPos(w.sx + 3 * o[0], l.y(), w.sz + 3 * o[1]));
        out.addAll(shaftUp(w, l.corner()));
        return out;
    }

    static List<BlockPos> driftUp(Works w, Lvl l, Drift d, int k) {
        List<BlockPos> out = new ArrayList<>();
        List<BlockPos> cells = d.cells(l.y());
        for (int i = Math.min(k, cells.size() - 1); i >= 0; i--) out.add(cells.get(i));
        out.add(new BlockPos(d.ox, l.y(), d.oz));
        Drift p = d.parent == 0 ? null : drift(w, d.parent);
        if (p != null && p != d && d.pAnchor < p.path.length()) {
            // A cross-cut: back along the branch it was driven on from, to its parent drift, and that drift's way up.
            BlockPos root = p.cell(d.pAnchor, l.y());
            Direction along = dirOf(p.path.charAt(d.pAnchor));
            Direction o = d.pSide > 0 ? along.getClockWise() : along.getCounterClockWise();
            int len = Math.max(Math.abs(d.ox - root.getX()), Math.abs(d.oz - root.getZ()));
            for (int j = len - 1; j >= 1; j--) out.add(root.relative(o, j));
            out.addAll(driftUp(w, l, p, d.pAnchor));
            return out;
        }
        out.addAll(roomUp(w, l));
        return out;
    }

    /** The way from where this folk stands to the stand of its task's first cell. */
    public static List<BlockPos> route(ServerLevel level, AssistantEntity a, Task t) { return route(level, a, t.route); }

    /** From where this folk stands to the end of a way down the works (surface first). */
    static List<BlockPos> route(ServerLevel level, AssistantEntity a, List<BlockPos> down) {
        List<BlockPos> up = wayUp(level, a);
        if (up == null || up.isEmpty()) return new ArrayList<>(down);
        Map<Long, Integer> at = new HashMap<>();
        for (int i = 0; i < down.size(); i++) at.put(down.get(i).asLong(), i);
        List<BlockPos> out = new ArrayList<>();
        for (BlockPos p : up) {
            out.add(p);
            Integer i = at.get(p.asLong());
            if (i != null) {
                out.addAll(down.subList(i + 1, down.size()));
                return out;
            }
        }
        out.addAll(down);
        return out;
    }

    /** The way up to the surface from where this folk stands, by the works' tunnels and the shaft; null on the surface. */
    @Nullable
    public static List<BlockPos> wayUp(ServerLevel level, AssistantEntity a) {
        Works w = works(level, villageOf(a));
        if (w == null) return null;
        BlockPos p = a.blockPosition();
        if (p.getY() >= w.top - 1 && !inShaftTop(w, p)) return null;
        // [tp47] Under the open sky, off the shaft's head: on the surface, if lower than the pithead (the hill falling away to a
        // lake below it), not in the works. Its way up was to the shaft's step nearest its height, in the rock thirty blocks
        // off: the walk to it went down the hill as far as it could get toward it, to the shore under an old bridge's end,
        // and the miner swam out of there.
        if (onSurface(level, w, p)) return null;
        List<Lvl> plan = plan(level, w);
        List<BlockPos> best = null;
        double bestD = Double.MAX_VALUE;
        Task last = LAST.get(a.getUUID());
        for (Lvl l : plan) {
            // [econ32b] A level's tunnels within six blocks up or down, not two: a miner who followed a vein down into a cave
            // three blocks under its drift found no tunnel of the works near it and was sent for the shaft's nearest step,
            // a hundred blocks off through the rock ("Can't find my way to the pithead"). The nearest cell is still the
            // nearest, up and down counted.
            if (Math.abs(p.getY() - l.y()) > 6) continue;
            if ((w.rooms & (1 << l.id())) != 0) {
                BlockPos r = roomMiddle(w, l);
                if (Math.max(Math.abs(p.getX() - r.getX()), Math.abs(p.getZ() - r.getZ())) <= ROOM_HALF + 1) {
                    double dd = r.distSqr(p);
                    if (dd < bestD) { bestD = dd; best = roomUp(w, l); }
                }
            }
            for (Drift d : w.drifts) {
                if (d.level != l.id()) continue;
                List<BlockPos> cells = d.cells(l.y());
                for (int i = 0; i < cells.size(); i++) {
                    double dd = cells.get(i).distSqr(p);
                    if (dd < bestD) { bestD = dd; best = driftUp(w, l, d, i); }
                }
                for (int[] b : d.branches) {
                    if (b[0] >= cells.size()) continue;
                    Direction along = dirOf(d.path.charAt(b[0]));
                    Direction out = b[1] > 0 ? along.getClockWise() : along.getCounterClockWise();
                    for (int j = 1; j <= b[2]; j++) {
                        BlockPos c = cells.get(b[0]).relative(out, j);
                        double dd = c.distSqr(p);
                        if (dd < bestD) {
                            bestD = dd;
                            best = new ArrayList<>();
                            for (int k = j; k >= 1; k--) best.add(cells.get(b[0]).relative(out, k));
                            best.addAll(driftUp(w, l, d, b[0]));
                        }
                    }
                }
            }
            if (last != null && last.level == l.id()) {
                for (int i = 0; i < last.cut && i < last.cells.size(); i++) {
                    double dd = last.cells.get(i).distSqr(p);
                    if (dd < bestD - 0.5 && last.kind == Kind.ROOM) { bestD = dd; best = roomUp(w, l); }
                }
            }
        }
        for (int i = 0; i < w.sunk; i++) {
            double dd = stepPoint(w, i).distSqr(p);
            if (dd < bestD) { bestD = dd; best = shaftUp(w, i); }
        }
        if (best == null) return null;
        List<BlockPos> out = new ArrayList<>();
        out.add(p);
        out.addAll(best);
        return out;
    }

    @Nullable
    static UUID villageOf(AssistantEntity a) {
        return a instanceof VillageFolkEntity f ? f.ownerId() : null;
    }

    /** Below ground in the works: under the top of the shaft, within the mine's faces. */
    public static boolean below(AssistantEntity a) {
        if (!(a.level() instanceof ServerLevel level)) return false;
        UUID v = villageOf(a);
        Works w = v == null ? null : works(level, v);
        if (w == null) return false;
        BlockPos p = a.blockPosition();
        // [econ32b] Off the mine's ground, only deep under the rock: a smelter at its furnaces eight blocks under the pithead's
        // height, seventy-six off, was "below in the works", sent up by a way out of the works it was never in ("Can't find
        // my way to the pithead").
        boolean ground = MineGround.has(v) ? MineGround.reserved(v, p.getX(), p.getZ()) : TownMine.inMine(v, p);   // the faces set aside, not the whole grid round the first
        // Deep under the rock it is below however far out (a vein followed into a cave a hundred and thirty blocks off
        // the shaft is still the works' to get it out of: at eighty, such a miner's way up was refused, and it was sent
        // up forty-eight times where it stood).
        // [econ32c] Off its ground, under the rock as the world made it (MineStairs.underground), and never in the town's own
        // buildings: a miner in a cellar under the square, eleven blocks under the pithead's height and roofed, was "below in
        // the works" and sent up a way that was never there, every second.
        if (p.getY() >= w.top - 2) return false;
        if (onSurface(level, w, p)) return false;                       // [tp47] the hill under the pithead's height, in the open
        if (ground) return true;
        if (Math.max(Math.abs(p.getX() - w.sx), Math.abs(p.getZ() - w.sz)) > 256 || p.getY() >= w.top - 12 || level.canSeeSky(p)) return false;
        if (!MineStairs.underground(level, p)) return false;
        Villages.Village vv = Villages.get(v);
        return vv == null || !MineStairs.indoors(level, v, vv.centre(), p);
    }

    /** [aside440] For one up top and within three blocks of the stair's first step: a place of its own to stand, six or seven blocks from it; null
     *  for anybody else, and where there is none. */
    @javax.annotation.Nullable
    public static BlockPos standOff(ServerLevel level, AssistantEntity a) {
        UUID v = villageOf(a);
        Works w = v == null ? null : works(level, v);
        if (w == null || below(a)) return null;
        BlockPos head = new BlockPos(w.sx - 2, w.top, w.sz - 2);
        if (a.blockPosition().distSqr(head) > 9 || Math.abs(a.getY() - w.top) > 2) return null;
        for (int i = 0; i < 16; i++) {
            double at = Math.PI * 2 * ((a.getId() + i) % 16) / 16;
            int x = head.getX() + (int) Math.round(Math.cos(at) * 6.5), z = head.getZ() + (int) Math.round(Math.sin(at) * 6.5);
            for (int y = w.top + 2; y >= w.top - 2; y--) {
                BlockPos p = new BlockPos(x, y, z);
                if (!level.getBlockState(p.below()).isFaceSturdy(level, p.below(), net.minecraft.core.Direction.UP)) continue;
                if (level.getBlockState(p).isAir() && level.getBlockState(p.above()).isAir()
                    && level.getEntitiesOfClass(AssistantEntity.class, new net.minecraft.world.phys.AABB(p), o -> o != a).isEmpty()) return p;
                break;
            }
        }
        return null;
    }

    /** [bank420] Out from under the rock, and well away from the shaft. */
    public static boolean clearOf(ServerLevel level, AssistantEntity a) {
        UUID v = villageOf(a);
        Works w = v == null ? null : works(level, v);
        if (w == null) return true;
        BlockPos p = a.blockPosition();
        return Math.max(Math.abs(p.getX() - w.sx), Math.abs(p.getZ() - w.sz)) > 24 && !below(a) && !MineStairs.underground(level, p);
    }

    /** [mine8] Is this column in the ground of a town's mine whose works are laid out (no hand cuts stone or earth there)? */
    public static boolean keepsOff(ServerLevel level, BlockPos p) {
        if (!MineGround.anyMeets(p.getX(), p.getZ(), p.getX(), p.getZ())) return false;
        Villages.Village v = MineGround.villageAt(level, p);
        return v == null || Ledger.note(v.id(), NOTE) != null;
    }

    /**
     * [way91] Is this one of the works' ways: down in them, and not a corner of a landing out of everybody's road? A miner whose
     * pick broke on its way up set a crafting table down beside it, in the mouth of a landing two blocks wide, and the next one
     * stood pressed against it till it was put past (seven times in sixteen shifts).
     */
    public static boolean aWay(ServerLevel level, @Nullable UUID village, BlockPos p) {
        Works w = village == null ? null : works(level, village);
        if (w == null || w.sunk <= 0 || p.getY() >= w.top - 1) return false;
        if ((MineGround.has(village) ? !MineGround.reserved(village, p.getX(), p.getZ()) : !TownMine.inMine(village, p))
            && !inGround(level, w, p.getX(), p.getY(), p.getZ())) return false;
        for (Lvl l : plan(level, w)) {
            if (p.getY() != l.y()) continue;
            int[] o = diag(l.side());
            int a = (p.getX() - w.sx) * o[0], b = (p.getZ() - w.sz) * o[1];
            if (a >= 4 && a <= 8 && b >= 4 && b <= 8) return a == ROOM_OFF || b == ROOM_OFF || a + b <= 10;   // its mouth, and the lines to its drifts
        }
        return true;
    }

    /** [way91] A bench or a furnace left standing in a landing's mouth, taken up into the stores (never a player's). */
    static int clearMouths(ServerLevel level, Works w) {
        Villages.Village v = Villages.get(w.village);
        if (v == null || w.rooms == 0) return 0;
        int n = 0;
        for (Lvl l : plan(level, w)) {
            if ((w.rooms & (1 << l.id())) == 0) continue;
            for (BlockPos c : roomCells(w, l).subList(0, 7)) {
                BlockState s = level.getBlockState(c);
                if (!s.is(Blocks.CRAFTING_TABLE) && !s.is(Blocks.FURNACE) || PlayerBlocks.placed(level, c)) continue;
                if (level.getBlockEntity(c) instanceof net.minecraft.world.Container box) {
                    for (int i = 0; i < box.getContainerSize(); i++) {
                        net.minecraft.world.item.ItemStack st = box.getItem(i);
                        if (!st.isEmpty()) Crafts.giveBack(level, v, st.getItem(), st.getCount());
                    }
                    box.clearContent();
                }
                level.setBlock(c, Blocks.AIR.defaultBlockState(), 3);
                Crafts.giveBack(level, v, s.getBlock().asItem(), 1);
                n++;
            }
        }
        return n;
    }

    /** [mine-safety] Is this spot down in a town's works (MineSafety.dug)? */
    static boolean dug(ServerLevel level, UUID village, BlockPos p) {
        Works w = works(level, village);
        return w != null && w.sunk > 4 && p.getY() < w.top - 2 && TownMine.inMine(village, p);
    }

    // ------------------------------------------------------------------ the work reported

    /** The last few things done in the works, any town's (the tests and the debug line read them). */
    private static final java.util.concurrent.ConcurrentLinkedDeque<String> EVENTS = new java.util.concurrent.ConcurrentLinkedDeque<>();

    public static void event(AssistantEntity a, String what) {
        UUID v = villageOf(a);
        EVENTS.addLast((v == null ? "-" : v.toString()) + "|" + a.level().getGameTime() + " " + a.displayNameCap() + ": " + what);
        while (EVENTS.size() > 60) EVENTS.pollFirst();
    }

    /** The last few things done in this town's works, latest last. */
    static List<String> lately(UUID village, int most) {
        List<String> out = new ArrayList<>();
        String key = village.toString() + "|";
        for (String e : EVENTS) if (e.startsWith(key)) out.add(e.substring(key.length()));
        return out.subList(Math.max(0, out.size() - most), out.size());
    }

    public static List<String> eventsForTests() {
        List<String> out = new ArrayList<>();
        for (String e : EVENTS) out.add(e.substring(e.indexOf('|') + 1));
        return out;
    }

    /** [tp52] Why a task left part-cut by its miner (not by anything ahead of it) ended: what it cut is booked, nothing more. */
    public static final String STOPPED = "stopped";

    /** The task worked: the record brought up to date, the claim let go. */
    public static void done(ServerLevel level, VillageFolkEntity f, Task t) {
        event(f, t.words() + ": " + t.cut + " of " + t.cells.size() + " cells" + (t.why.isEmpty() ? "" : ", stopped: " + t.why));
        Works w = works(level, f.ownerId());
        LAST.put(f.getUUID(), t);
        if (w == null) return;
        newWeek(level, w);
        w.dug += t.broke;
        if (t.kind == Kind.FACE || t.kind == Kind.BRANCH) MineLevels.cut(w, t.level, t.broke, t.ore);   // [econ32] a level gone barren
        if (t.level >= 0 && t.level < w.oreWeek.length) {                       // [growth24] further levels counted too
            w.oreWeek[t.level] += t.ore;
            w.oreAll[t.level] += t.ore;
            IronPace.cut(level, w.village, t.level, t.ore);                     // [econ32d] the iron levels' pace, day by day
        }
        List<Lvl> plan = plan(level, w);
        switch (t.kind) {
            case SHAFT -> {
                if (t.ramp) break;
                int steps = 0, k = 0;
                for (int i = t.anchor; k < t.cells.size(); i++) {
                    int n = stepCells(w, i).size();
                    if (k + n <= t.cut) { steps++; k += n; } else break;
                }
                int before = w.sunk;
                w.sunk = Math.max(w.sunk, t.anchor + steps);
                for (Lvl l : plan) {
                    if (before <= l.corner() && w.sunk > l.corner()) {
                        Villages.tell(w.village, level.getDayTime() / 24000L, "the mine's main shaft was sunk to " + l.name() + " (Y" + l.y() + ")");
                    }
                }
            }
            case ROOM -> {
                if (t.cut >= t.cells.size()) {
                    w.rooms |= 1 << t.level;
                    Lvl l = lvl(plan, t.level);
                    if (l != null) furnish(level, w, l);
                    Villages.tell(w.village, level.getDayTime() / 24000L, "the landing of " + MineLevels.name(t.level) + " of the mine was cut, and its drifts begun");
                }
            }
            case FACE -> {
                Drift d = drift(w, t.drift);
                if (d != null) {
                    for (int i = 0; i < t.cut && i < t.cells.size(); i++) {
                        BlockPos from = t.stand.get(i), to = t.cells.get(i);
                        d.path.append(letter(Direction.fromDelta(to.getX() - from.getX(), 0, to.getZ() - from.getZ())));
                    }
                    // [tp52] A face left part-cut ("stopped": the shift over, a breather, the miner called off) has met nothing: its
                    // cells are booked and the drift goes on as it was heading. Taken for the edge of the ground, each one turned the
                    // drift; a miner whose shifts kept ending at its face turned it sixteen times in seven blocks and closed it.
                    if (!t.why.isEmpty() && !STOPPED.equals(t.why)) {
                        if (t.why.startsWith("tunnel")) d.closed = 'j';
                        else {
                            d.blocked = true;
                            d.why = switch (t.why) { case "water" -> 'w'; case "lava" -> 'l'; case "cave" -> 'c'; case "rock" -> 'r'; case "made" -> 'm'; case "daylight" -> 'd'; default -> 'e'; };   // [growth22] 'd'
                        }
                    }
                }
            }
            case BRANCH -> {
                Drift d = drift(w, t.drift);
                if (d != null && t.cut > 0 && d.by != null && !d.by.equals(f.getUUID())) JOINS++;   // working the other side of a mate's drift
                if (d != null) {
                    int[] b = d.branch(t.anchor, t.side);
                    if (b == null) { b = new int[]{ t.anchor, t.side, 0, 0 }; d.branches.add(b); }
                    b[2] += t.cut;
                    if (!t.why.isEmpty() && !STOPPED.equals(t.why) || t.cut >= t.cells.size()) b[3] = 1;   // [tp52] (a branch left part-cut goes on)
                }
            }
        }
        save(w);
        release(w.village, t, f.getUUID());
    }

    @Nullable
    static Drift drift(Works w, int id) {
        for (Drift d : w.drifts) if (d.id == id) return d;
        return null;
    }

    private static void newWeek(ServerLevel level, Works w) {
        long week = level.getDayTime() / 24000L / 7;
        if (week != w.week) {
            w.week = week;
            java.util.Arrays.fill(w.oreWeek, 0);
        }
    }

    // ------------------------------------------------------------------ the dressing of the works

    /** Is there something wrong ahead in this cell (the goal asks before cutting it): why, or null. Water and lava in a
     *  drift's way are left behind its wall; in the shaft and the landing they are sealed and cut through. */
    @Nullable
    public static String ahead(ServerLevel level, Task t, BlockPos cell) {
        boolean tunnel = t.kind == Kind.FACE || t.kind == Kind.BRANCH;
        int open = 0;
        for (int h = 0; h < t.height; h++) {
            BlockPos p = cell.above(h);
            BlockState s = level.getBlockState(p);
            if (!s.getFluidState().isEmpty()) {
                if (tunnel) return s.getFluidState().is(net.minecraft.tags.FluidTags.LAVA) ? "lava" : "water";
                continue;
            }
            if (s.isAir() || s.canBeReplaced()) { open++; continue; }
            if (s.getDestroySpeed(level, p) < 0) return "rock";
            if (s.hasBlockEntity()) return "made";
        }
        // [growth22] Two blocks short of the open air (a hill's flank, a ravine): stopped, and the drift turns or ends.
        if (tunnel && daylight(level, cell, t.height)) return "daylight";
        if (tunnel && open >= t.height) {
            // Open already: one of the works' own tunnels (it has met it), or a cave.
            if (ourTunnel(level, t, cell)) return "tunnel";
            // [tp52] Or opened by the works' own picks and on no drift's books: a vein followed out of the wall ahead of the face,
            // or the cell a miner was cutting when it was called off. Cut on through, as the works' own; taken for a cave, the
            // drift turned off round its own tip and turned again until it was closed six blocks out.
            if (dugByUs(t, cell)) return null;
            // [cross438] A cave with rock on its far side is gone over (CaveCrossing); any other turns the drift.
            Direction on = t.kind == Kind.FACE ? along(t, cell) : null;
            if (on == null || !CaveCrossing.over(level, cell, on)) return "cave";
        }
        if (tunnel) {
            for (Direction d : Direction.values()) {
                for (int h = 0; h < t.height; h++) {
                    if (level.getFluidState(cell.above(h).relative(d)).is(net.minecraft.tags.FluidTags.LAVA) && d != Direction.DOWN) return "lava";
                }
            }
        }
        return null;
    }

    /** The way a task's cell is come at; null for a cell that is none of its own. */
    @Nullable
    private static Direction along(Task t, BlockPos cell) {
        int i = t.cells.indexOf(cell);
        if (i < 0 || i >= t.stand.size()) return null;
        BlockPos from = t.stand.get(i);
        return Direction.fromDelta(cell.getX() - from.getX(), 0, cell.getZ() - from.getZ());
    }

    /** [lava436] The lava that stops a drift at this cell (ahead): in it, and beside and over it. */
    public static List<BlockPos> lavaAt(ServerLevel level, Task t, BlockPos cell) {
        List<BlockPos> out = new ArrayList<>();
        for (int h = 0; h < t.height; h++) {
            BlockPos p = cell.above(h);
            if (level.getFluidState(p).is(net.minecraft.tags.FluidTags.LAVA)) out.add(p);
            for (Direction d : Direction.values()) {
                BlockPos side = p.relative(d);
                if (d != Direction.DOWN && level.getFluidState(side).is(net.minecraft.tags.FluidTags.LAVA) && !out.contains(side)) out.add(side);
            }
        }
        return out;
    }

    /** [tp52] The blocks the works' miners have broken lately (cells and the veins they followed), by village; a bounded set. */
    private static final Map<UUID, it.unimi.dsi.fastutil.longs.LongOpenHashSet> DUG = new ConcurrentHashMap<>();
    private static final int DUG_MOST = 50_000;

    /** [tp52] A block broken by a miner of the works (WorksGoal). */
    public static void dug(@Nullable UUID village, BlockPos p) {
        if (village == null) return;
        it.unimi.dsi.fastutil.longs.LongOpenHashSet s = DUG.computeIfAbsent(village, k -> new it.unimi.dsi.fastutil.longs.LongOpenHashSet());
        if (s.size() >= DUG_MOST) s.clear();
        s.add(p.asLong());
    }

    /** Did a miner of this town's works break this block lately? */
    static boolean isDug(UUID village, BlockPos p) {
        it.unimi.dsi.fastutil.longs.LongOpenHashSet s = DUG.get(village);
        return s != null && s.contains(p.asLong());
    }

    /** [tp52] Is every open block of this cell one the works' miners broke? */
    private static boolean dugByUs(Task t, BlockPos cell) {
        UUID v = null;
        for (Map.Entry<UUID, Works> e : CACHE.entrySet()) {
            Works w = e.getValue();
            if (Math.abs(cell.getX() - w.sx) < 100 && Math.abs(cell.getZ() - w.sz) < 100) v = e.getKey();
        }
        it.unimi.dsi.fastutil.longs.LongOpenHashSet s = v == null ? null : DUG.get(v);
        if (s == null) return false;
        for (int h = 0; h < t.height; h++) if (!s.contains(cell.above(h).asLong())) return false;
        return true;
    }

    private static boolean ourTunnel(ServerLevel level, Task t, BlockPos cell) {
        UUID v = null;
        for (Map.Entry<UUID, Works> e : CACHE.entrySet()) {
            Works w = e.getValue();
            if (Math.abs(cell.getX() - w.sx) < 100 && Math.abs(cell.getZ() - w.sz) < 100) v = e.getKey();
        }
        if (v == null) return false;
        Works w = CACHE.get(v);
        for (Drift d : w.drifts) {
            if (d.level != t.level) continue;
            for (BlockPos c : d.cells(cell.getY())) if (c.equals(cell)) return true;
        }
        return false;
    }

    /** A cell cut: what goes in it (the stair of a step, a torch, a timber set), as the works are kept. */
    public static void dress(ServerLevel level, AssistantEntity a, Task t, int i) {
        Works w = works(level, villageOf(a));
        if (w == null) return;
        BlockPos c = t.cells.get(i);
        switch (t.kind) {
            case SHAFT -> {
                // The step's index and whether this is its last cell.
                int k = 0, step = t.anchor;
                while (true) {
                    int n = stepCells(w, step).size();
                    if (i < k + n) {
                        if (i == k + n - 1) dressStep(level, w, a, step);
                        break;
                    }
                    k += n;
                    step++;
                }
            }
            case FACE -> {
                int idx = t.anchor + i;
                Direction along = Direction.fromDelta(c.getX() - t.stand.get(i).getX(), 0, c.getZ() - t.stand.get(i).getZ());
                if (along == null) return;
                if (idx % FRAME_EVERY == 0 && setWanted(level, w, c, idx)) frame(level, w, c, along, 2);
                else if (idx % TORCH_EVERY == 3) {
                    torch(level, a, c.above(), Math.floorMod(idx / TORCH_EVERY, 2) == 0 ? along.getClockWise() : along.getCounterClockWise());
                    if (t.kind == Kind.FACE) CaveCrossing.light(level, a, c);          // [cross438] no wall to hang it on
                }
            }
            case BRANCH -> {
                if (i == 3) {
                    Direction along = Direction.fromDelta(c.getX() - t.stand.get(i).getX(), 0, c.getZ() - t.stand.get(i).getZ());
                    if (along != null) torch(level, a, c.above(), along.getClockWise(), t.cells.size() - 1 - i);     // [lamps463] dark at its end, if none
                }
            }
            case ROOM -> { }
        }
    }

    /** A step finished: kept as the stair is kept (ShaftStair): its floor laid as stairs, the corner's risers, a light, a set. */
    private static void dressStep(ServerLevel level, Works w, AssistantEntity a, int step) {
        ShaftStair.cut(level, w, a, step);
    }

    /**
     * [lamps463] As faint as this, and the next torch of a drift is wanted: one every twelve blocks, and nowhere between them under a light of eight.
     * It was one at every six, and one in every branch whatever light reached it: five hundred a day in a town of fifty miners, a hundred and twenty
     * lumps of coal, which was all it dug. Nothing comes out of the dark where there is any light at all.
     */
    static final int FAINT = 4;

    /** A wall torch here on the wall to that side, out of the miner's pack, where it is dark and the wall is rock. */
    static void torch(ServerLevel level, AssistantEntity a, BlockPos at, Direction wallSide) {
        torch(level, a, at, wallSide, FAINT);
    }

    /** As above, where the light is no better than this. */
    private static void torch(ServerLevel level, AssistantEntity a, BlockPos at, Direction wallSide, int faint) {
        BlockPos wall = at.relative(wallSide);
        if (!level.getBlockState(at).isAir() || !level.getBlockState(wall).isFaceSturdy(level, wall, wallSide.getOpposite())) return;
        if (level.getBrightness(net.minecraft.world.level.LightLayer.BLOCK, at) > faint) return;
        if (a.removeMatching(s -> s.is(Items.TORCH), 1) != 1) return;
        level.setBlock(at, Blocks.WALL_TORCH.defaultBlockState().setValue(WallTorchBlock.FACING, wallSide.getOpposite()), 3);
        a.placeSound(at);
    }

    /** [props462] In sound rock a set of timber every so many blocks of a drift; where the roof is earth, gravel or sand, one every FRAME_EVERY. */
    static final int SOUND_EVERY = 24;

    /**
     * [props462] Is a set of timber wanted here? One went in every eight blocks of every drift, seven logs to a set: Fernshaw's seventy-seven miners
     * drove twenty drifts at once, and the mine had more logs in a day than all the houses going up, with seventy-five households waiting on a roof
     * and not a lump of charcoal for the furnaces. Sound rock stands by itself; and while the homes wait on logs it stands without any.
     */
    public static boolean setWantedForTests(ServerLevel level, UUID village, BlockPos c, int idx) { return setWanted(level, works(level, village), c, idx); }

    private static boolean setWanted(ServerLevel level, Works w, BlockPos c, int idx) {
        BlockState roof = level.getBlockState(c.above(2));
        if (roof.is(net.minecraft.tags.BlockTags.DIRT) || roof.is(Blocks.GRAVEL) || roof.is(net.minecraft.tags.BlockTags.SAND)) return true;
        if (Math.floorMod(idx, SOUND_EVERY) != 0 || Villages.timberShort(w.village)) return false;
        // [sets463] And only of what the town can spare: a hundred logs of a town's seven hundred were in the rock by noon, and four hundred by night.
        int folk = Villages.headcount(w.village);
        return folk < 60 || Market.stock(level, w.village, s -> s.is(net.minecraft.tags.ItemTags.LOGS)) >= 2 * com.jrpetty.mcassistant.village.VillageMath.timberMark(folk);
    }

    /**
     * [lava473] Is there lava about here, near enough to set wood alight? Lava lights whatever burns up to three over it and a block to the side at
     * each. Greenveld's stair goes down through a lake of it, walled out on every side, with a set of timber at every turn: the posts burnt through,
     * the lava ran in over the steps, rubble stopped the hole, the next round put the post back, and every miner on the way down was alight.
     */
    static boolean lavaAbout(ServerLevel level, BlockPos c, int out, int high) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int x = -out; x <= out; x++) for (int z = -out; z <= out; z++) {
            p.set(c.getX() + x, c.getY(), c.getZ() + z);
            if (!Arrived.at(level, p)) continue;
            for (int y = -4; y <= high + 1; y++) {
                p.setY(c.getY() + y);
                if (level.getFluidState(p).is(net.minecraft.tags.FluidTags.LAVA)) return true;
            }
        }
        return false;
    }

    /** [lava473] A set of timber near lava taken out: each post and cap rubble in its place, its log the stores'. How many. */
    static int unframe(ServerLevel level, Works w, BlockPos c, Direction along, int high, java.util.function.BooleanSupplier rubble) {
        Villages.Village v = Villages.get(w.village);
        int n = 0;
        for (BlockPos p : framePlaces(level, c, along, high)) {
            BlockState was = level.getBlockState(p);
            if (!was.is(net.minecraft.tags.BlockTags.LOGS) || PlayerBlocks.placed(level, p)) continue;
            if (!rubble.getAsBoolean()) return n;                                // none to put in its place: it stays, rather than the lava come in
            level.setBlock(p, ShaftStair.rubble(p.getY()).defaultBlockState(), 3);
            if (v != null) Crafts.giveBack(level, v, was.getBlock().asItem(), 1);
            n++;
        }
        return n;
    }

    public static int unframeForTests(ServerLevel level, UUID village, BlockPos c, Direction along, int high) {
        return lavaAbout(level, c, 5, high) ? unframe(level, works(level, village), c, along, high, () -> true) : 0;
    }

    public static void frameForTests(ServerLevel level, UUID village, BlockPos c, Direction along, int high) {
        frame(level, works(level, village), c, along, high);
    }

    /** A timber set across the way here: a post in each wall, a cap over them, of the town's wood; in the rock only. */
    static void frame(ServerLevel level, Works w, BlockPos c, Direction along, int high) {
        frame(level, w, c, along, high, false);
    }

    /** [fix78] The places of a set across the way here: its posts, {@code high} a side, then its cap from post to post. */
    private static List<BlockPos> framePlaces(ServerLevel level, BlockPos c, Direction along, int high) {
        Direction side = along.getClockWise();
        // A post in each wall: the shaft's two-wide steps have theirs a lane further out.
        BlockPos left = c.relative(side.getOpposite()), right = c.relative(side);
        if (high >= 3) {
            BlockPos other = c.relative(side);
            boolean two = level.getBlockState(other).isAir() && level.getBlockState(other.above()).isAir();
            if (two) right = other.relative(side);
            else { left = c.relative(side.getOpposite(), 2); }
        }
        List<BlockPos> out = new ArrayList<>();
        for (int h = 0; h < high; h++) { out.add(left.above(h)); out.add(right.above(h)); }
        int span = (int) Math.round(Math.sqrt(left.distSqr(right)));
        for (int s = 0; s <= span; s++) out.add(left.relative(side, s).above(high));
        return out;
    }

    /** [fix78] Rubble the works stopped a break in the rock with (ShaftStair.seal), not a player's. */
    private static boolean rubble(ServerLevel level, BlockPos p) {
        BlockState s = level.getBlockState(p);
        return (s.is(Blocks.COBBLESTONE) || s.is(Blocks.COBBLED_DEEPSLATE)) && !PlayerBlocks.placed(level, p);
    }

    /** [fix78] Has a cave or a fall taken some of the set here, and rubble been put in its place (ShaftStair.keep mends it)? */
    static boolean frameBroken(ServerLevel level, BlockPos c, Direction along, int high) {
        for (BlockPos p : framePlaces(level, c, along, high)) if (rubble(level, p)) return true;
        return false;
    }

    /** As {@link #frame}; with {@code mend}, a post or a cap put back where rubble stopped the hole it left. */
    static void frame(ServerLevel level, Works w, BlockPos c, Direction along, int high, boolean mend) {
        if (lavaAbout(level, c, 5, high)) return;                                 // [lava473] no wood by lava
        String wood = wood(level, w);
        BlockState post = log(wood, true).defaultBlockState(), cap = log(wood, false).defaultBlockState();
        if (cap.hasProperty(RotatedPillarBlock.AXIS)) cap = cap.setValue(RotatedPillarBlock.AXIS, along.getClockWise().getAxis());
        int k = 0;
        for (BlockPos p : framePlaces(level, c, along, high)) setInRock(level, w, p, k++ < 2 * high ? post : cap, mend);
    }

    private static void setInRock(ServerLevel level, Works w, BlockPos p, BlockState st, boolean mend) {
        BlockState was = level.getBlockState(p);
        if (!(mend && rubble(level, p)) && !was.isAir() && was.getFluidState().isEmpty() && !com.jrpetty.mcassistant.entity.goal.MineGoal.wild(level, p, was)) return;
        if (was.isAir() || !was.getFluidState().isEmpty()) return;     // into the rock, never hung in the open
        if (com.jrpetty.mcassistant.entity.OreSight.isOre(was)) return; // an ore left for the miner
        // [organic3] The set's timber out of the stores, in the town's own wood (a stripped log paid as its log); the rock cut
        // for it into the stores. None to be had: no set there.
        Villages.Village v = Villages.get(w.village);
        BlockState lay = TownWood.pay(level, v, st, "MineWorks set");
        if (lay == null) return;
        net.minecraft.world.item.Item cut = was.getBlock().asItem();
        if (cut != Items.AIR) TownWork.give(level, v, Mint.make(Mint.Reason.HARVEST, new net.minecraft.world.item.ItemStack(cut)));
        level.setBlock(p, lay, 3);
    }

    private static final Map<UUID, String> WOOD = new ConcurrentHashMap<>();

    static String wood(ServerLevel level, Works w) {
        // [organic3] The wood the stores hold most of now, not what they held (or "oak", holding none) the first time it was
        // asked: a dark-oak wood's mine once stood in stripped oak for good.
        java.util.List<String> held = TownWood.held(level, w.village);
        if (!held.isEmpty()) return held.get(0);
        String s = WOOD.get(w.village);
        return s != null ? s : "spruce";
    }

    static Block log(String wood, boolean stripped) {
        Block b = BuiltInRegistries.BLOCK.get(ResourceLocation.withDefaultNamespace((stripped ? "stripped_" : "") + wood + "_log"));
        if (b == Blocks.AIR) b = BuiltInRegistries.BLOCK.get(ResourceLocation.withDefaultNamespace((stripped ? "stripped_" : "") + wood + "_stem"));
        return b == Blocks.AIR ? (stripped ? Blocks.STRIPPED_SPRUCE_LOG : Blocks.SPRUCE_LOG) : b;
    }

    /** [organic] One of a landing's fittings paid for out of the town's stores: the thing itself, or its planks. */
    private static boolean paid(ServerLevel level, @Nullable Villages.Village v, java.util.function.Predicate<net.minecraft.world.item.ItemStack> what, int planks) {
        if (v == null) return false;
        if (TownWork.take(level, v, what, 1)) return true;
        return planks > 0 && Crafts.usePlanks(level, v, planks);
    }

    /** [fix80] Is this spot on a landing's floor open for its fitting: bare, or with a torch a miner stood there as it cut? */
    private static boolean free(ServerLevel level, BlockPos p) {
        BlockState s = level.getBlockState(p);
        return s.isAir() || s.is(Blocks.TORCH) && !PlayerBlocks.placed(level, p);
    }

    /** One of a landing's fittings set down, the torch that stood there taken up into the stores. */
    private static void fit(ServerLevel level, Villages.Village v, BlockPos p, BlockState fitting) {
        if (level.getBlockState(p).is(Blocks.TORCH)) Crafts.giveBack(level, v, net.minecraft.world.item.Items.TORCH, 1);
        level.setBlock(p, fitting, 3);
    }

    /** The landing furnished: a chest, a crafting table and a bench, a lantern hung in the middle, a timber set at the mouth.
     *  [organic] Each out of the town's stores (the thing, or the planks it is made of), or left out. */
    static void furnish(ServerLevel level, Works w, Lvl l) {
        Villages.Village v = Villages.get(w.village);
        int[] o = diag(l.side());
        int y = l.y();
        BlockPos chest = new BlockPos(w.sx + 8 * o[0], y, w.sz + 8 * o[1]);
        BlockPos table = new BlockPos(w.sx + 8 * o[0], y, w.sz + 4 * o[1]);
        BlockPos bench = new BlockPos(w.sx + 4 * o[0], y, w.sz + 8 * o[1]);
        BlockPos lamp = roomMiddle(w, l).above(2);
        if (free(level, chest) && paid(level, v, s -> s.is(net.minecraft.world.item.Items.CHEST), 8)) fit(level, v, chest, Blocks.CHEST.defaultBlockState()
            .setValue(net.minecraft.world.level.block.ChestBlock.FACING, o[0] < 0 ? Direction.EAST : Direction.WEST));
        if (free(level, table) && paid(level, v, s -> s.is(net.minecraft.world.item.Items.CRAFTING_TABLE), 4)) fit(level, v, table, Blocks.CRAFTING_TABLE.defaultBlockState());
        String wood = wood(level, w);
        Block stairs = BuiltInRegistries.BLOCK.get(ResourceLocation.withDefaultNamespace(wood + "_stairs"));
        if (stairs == Blocks.AIR) stairs = Blocks.SPRUCE_STAIRS;
        if (free(level, bench) && paid(level, v, s -> s.is(net.minecraft.tags.ItemTags.WOODEN_STAIRS), 6)) fit(level, v, bench, stairs.defaultBlockState()
            .setValue(StairBlock.FACING, o[1] < 0 ? Direction.NORTH : Direction.SOUTH));
        if (level.getBlockState(lamp).isAir() && level.getBlockState(lamp.above()).isFaceSturdy(level, lamp.above(), Direction.DOWN)
                && paid(level, v, s -> s.is(net.minecraft.world.item.Items.LANTERN), 0)) {
            level.setBlock(lamp, Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true), 3);
        }
        // A torch either side of the room, on the walls away from the drifts' mouths.
        BlockPos r = roomMiddle(w, l);
        for (int s = -1; s <= 1; s += 2) {
            BlockPos at = new BlockPos(r.getX() + s, y + 1, r.getZ() + 2 * -o[1]);
            BlockPos wall = at.relative(o[1] < 0 ? Direction.SOUTH : Direction.NORTH);
            if (level.getBlockState(at).isAir() && level.getBlockState(wall).isSolid() && paid(level, v, st -> st.is(net.minecraft.world.item.Items.TORCH), 0)) {
                level.setBlock(at, Blocks.WALL_TORCH.defaultBlockState().setValue(WallTorchBlock.FACING, o[1] < 0 ? Direction.NORTH : Direction.SOUTH), 3);
            }
        }
    }

    /**
     * [fix80] A landing's chest and lantern still wanting, one landing a round: they were seen to once, the moment the landing
     * was cut, and a town with no lantern in its stores that minute left it dark for good.
     */
    private static void fittings(ServerLevel level, Works w) {
        if (w.rooms == 0) return;
        List<Lvl> cut = new ArrayList<>();
        for (Lvl l : plan(level, w)) if ((w.rooms & (1 << l.id())) != 0) cut.add(l);
        if (cut.isEmpty()) return;
        Lvl l = cut.get((int) Math.floorMod(level.getGameTime() / 600L, (long) cut.size()));
        int[] o = diag(l.side());
        BlockPos chest = new BlockPos(w.sx + 8 * o[0], l.y(), w.sz + 8 * o[1]), lamp = roomMiddle(w, l).above(2);
        if (free(level, chest) || level.getBlockState(lamp).isAir()) furnish(level, w, l);
    }

    // ------------------------------------------------------------------ the pithead

    /** Every half minute (TownDigs.tick): the headframe over the shaft, the railings round its open top, the spoil heap. */
    public static void tick(ServerLevel level, Villages.Village v) {
        MineSites.tick(level, v);                            // [econ32] a new mine, when the old is worked out to the edge of its ground
        Works w = works(level, v.id());
        if (w == null) return;
        if (!Land.areaLoaded(level, new BlockPos(w.sx, w.top, w.sz), 12)) {
            com.mojang.logging.LogUtils.getLogger().debug("[MCA-WORKS] {}: the pithead not loaded", Villages.name(v.id()));
            return;
        }
        boolean changed = false;
        stalled(level, v, w);
        int felled = clearing(level, w, 96);
        if (felled > 0) com.mojang.logging.LogUtils.getLogger().info("[MCA-WORKS] {}: {} blocks of the trees over the pithead cleared", Villages.name(v.id()), felled);
        if (w.sunk >= 4) {
            headframe(level, v, w);                          // what is missing of it put up (a post on rising ground, a beam)
            if (!w.head) {
                w.head = true;
                changed = true;
                Villages.tell(w.village, level.getDayTime() / 24000L, "a headframe went up over the mine's main shaft");
            }
        }
        if (w.sunk >= 2) rail(level, v, w);
        int spoil = ShaftStair.upkeep(level, w);              // [stairs44] the stair kept walkable, clear, shored and lit
        ShaftStair.drain(level, w);                          // [tp47] and the drifts kept dry
        clearMouths(level, w);                               // [way91] and its landings' mouths clear
        if (spoil > 0) { w.dug += spoil; changed = true; }
        ZoneChests.keeping(() -> { MineLift.upkeep(level, w); return null; });   // [lag434] [econ32c] the cage, once the works are deep enough
        fittings(level, w);                                  // [fix80] what a landing went without the day it was cut
        CaveCrossing.look(level, w);                         // [cross438] the drifts a cave stopped that could go over it
        MineLevels.look(level, w);                           // [again452] every iron level worked out: more of it found, or a new mine asked for
        IronPace.tick(level, w);                             // [econ32d] poor iron levels left for the next, while the age waits on iron
        int want = Math.min(60, w.dug / 96);
        for (int n = 0; w.heap < want && n < 8; n++) {
            if (!heap(level, v, w, w.heap)) { w.heap = want; break; }
            w.heap++;
            changed = true;
        }
        if (changed) save(w);
    }

    /**
     * The pithead cleared of the trees over it (the trunks and the crowns standing within seven blocks of the shaft's
     * middle, from the top of the shaft up), no more than so many blocks a look: a pithead in a wood had its headframe
     * lost in the leaves and a tree growing out of the pillar.
     */
    static int clearing(ServerLevel level, Works w, int most) {
        int n = 0;
        // [0.384.0] The trunks first, whole, while their crowns still tell them for trees: the crowns were taken from the top down,
        // and the foot of the trunk, no leaf left near it, passed for something built. It was left standing in the way in, no
        // miner would cut it, and a town's twenty-two miners stood at a shaft of no steps for a day and more.
        // (And out over the way in, where the ground comes up to it a longer way off than the seven blocks.)
        java.util.ArrayDeque<BlockPos> trunks = new java.util.ArrayDeque<>();
        Set<Long> seen = new HashSet<>();
        int west = Math.max(7, w.ramp + 5);
        for (BlockPos q : BlockPos.betweenClosed(w.sx - west, w.top - 1, w.sz - 7, w.sx + 7, w.top + 24, w.sz + 7)) {
            BlockState s = level.getBlockState(q);
            if (!s.is(BlockTags.LOGS) || headframes(w, q)) continue;
            if (!com.jrpetty.mcassistant.entity.goal.BuildGoal.isTreeLog(level, q) && !ShaftStair.stump(level, q)) continue;
            if (seen.add(q.asLong())) trunks.add(q.immutable());
        }
        while (!trunks.isEmpty() && n < most) {
            BlockPos q = trunks.poll();
            Block wood = level.getBlockState(q).getBlock();
            level.setBlock(q, Blocks.AIR.defaultBlockState(), 2 | 16);
            n++;
            for (BlockPos r : BlockPos.betweenClosed(q.offset(-1, -1, -1), q.offset(1, 1, 1))) {
                if (!level.getBlockState(r).is(wood) || r.getY() < w.top - 1 || headframes(w, r)) continue;
                if (r.getX() < w.sx - west || r.getX() > w.sx + 7 || Math.abs(r.getZ() - w.sz) > 7) continue;
                if (seen.add(r.asLong())) trunks.add(r.immutable());
            }
        }
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int y = w.top + 24; y >= w.top - 1 && n < most; y--) {
            for (int dx = -west; dx <= 7 && n < most; dx++) {
                for (int dz = -7; dz <= 7 && n < most; dz++) {
                    p.set(w.sx + dx, y, w.sz + dz);
                    BlockState s = level.getBlockState(p);
                    if (!s.is(BlockTags.LEAVES) && !s.is(Blocks.RED_MUSHROOM_BLOCK) && !s.is(Blocks.BROWN_MUSHROOM_BLOCK) && !s.is(Blocks.MUSHROOM_STEM)) continue;
                    level.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16);
                    n++;
                }
            }
        }
        return n;
    }

    /** One of the headframe's own timbers, once it is up (its posts and beams stand over the pillar). */
    private static boolean headframes(Works w, BlockPos p) {
        return w.head && Math.abs(p.getX() - w.sx) <= 1 && Math.abs(p.getZ() - w.sz) <= 1;
    }

    /**
     * Over the pillar: four posts standing on the ground at the pillar's corners, a frame of beams on them level over the
     * highest, a beam across with the lantern hung from it, and a rail along the pillar's edge over the open stair.
     */
    static void headframe(ServerLevel level, Villages.Village v, Works w) {
        String wood = wood(level, w);
        Block post = log(wood, true), beam = log(wood, false);
        int high = w.top;
        for (int dx = -1; dx <= 1; dx += 2) {
            for (int dz = -1; dz <= 1; dz += 2) high = Math.max(high, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, w.sx + dx, w.sz + dz));
        }
        int cap = Math.min(high + 4, w.top + 7);
        for (int dx = -1; dx <= 1; dx += 2) {
            for (int dz = -1; dz <= 1; dz += 2) {
                int base = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, w.sx + dx, w.sz + dz);
                if (level.getBlockState(new BlockPos(w.sx + dx, base - 1, w.sz + dz)).is(BlockTags.LOGS)) base--;     // its own post already
                for (int y = Math.min(base, cap - 1); y < cap; y++) put(level, v, new BlockPos(w.sx + dx, y, w.sz + dz), post.defaultBlockState());
            }
        }
        for (int a = -1; a <= 1; a++) {
            put(level, v, new BlockPos(w.sx + a, cap, w.sz - 1), beam.defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.X));
            put(level, v, new BlockPos(w.sx + a, cap, w.sz + 1), beam.defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.X));
            put(level, v, new BlockPos(w.sx + a, cap, w.sz), beam.defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.X));
        }
        put(level, v, new BlockPos(w.sx, cap - 1, w.sz), Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
        Block fence = BuiltInRegistries.BLOCK.get(ResourceLocation.withDefaultNamespace(wood + "_fence"));
        if (fence == Blocks.AIR) fence = Blocks.SPRUCE_FENCE;
        BlockPos rail = new BlockPos(w.sx, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, w.sx, w.sz - 1), w.sz - 1);
        if (rail.getY() <= cap - 2) put(level, v, rail, Block.updateFromNeighbourShapes(fence.defaultBlockState(), level, rail));
    }

    /** A fence round each column of the shaft open to the sky, the way in (the first landing) left open. */
    static void rail(ServerLevel level, Villages.Village v, Works w) {
        Set<Long> open = new HashSet<>();
        Set<Long> shaft = new HashSet<>();
        for (int dx = -RING; dx <= RING; dx++) {
            for (int dz = -RING; dz <= RING; dz++) {
                int x = w.sx + dx, z = w.sz + dz;
                if (Math.max(Math.abs(dx), Math.abs(dz)) >= 2) shaft.add(BlockPos.asLong(x, 0, z));
                if (Math.max(Math.abs(dx), Math.abs(dz)) < 2) continue;
                if (level.getBlockState(new BlockPos(x, w.top - 1, z)).isAir() && level.getBlockState(new BlockPos(x, w.top - 2, z)).isAir()) {
                    open.add(BlockPos.asLong(x, 0, z));
                }
            }
        }
        if (open.isEmpty()) return;
        Set<Long> way = new HashSet<>();
        for (BlockPos c : stepCells(w, 0)) way.add(BlockPos.asLong(c.getX(), 0, c.getZ()));
        way.add(BlockPos.asLong(w.sx - 4, 0, w.sz - 2));
        way.add(BlockPos.asLong(w.sx - 4, 0, w.sz - 3));
        String wood = wood(level, w);
        Block fence = BuiltInRegistries.BLOCK.get(ResourceLocation.withDefaultNamespace(wood + "_fence"));
        if (fence == Blocks.AIR) fence = Blocks.SPRUCE_FENCE;
        Set<Long> done = new HashSet<>();
        for (long o : open) {
            int ox = BlockPos.getX(o), oz = BlockPos.getZ(o);
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    long n = BlockPos.asLong(ox + dx, 0, oz + dz);
                    if (open.contains(n) || way.contains(n) || !done.add(n)) continue;
                    // Never on a step of the stair (its first steps are the way down, open at head height): round the
                    // outside of the shaft and on the edge of the pillar only.
                    int ring = Math.max(Math.abs(ox + dx - w.sx), Math.abs(oz + dz - w.sz));
                    if (ring == 2 || ring == 3) continue;
                    // [0.380.0] Nor where the headframe's posts stand: railed at two steps down and framed at four, a post
                    // found a fence in its place and the frame went up a block off the ground.
                    if (ring == 1 && ox + dx != w.sx && oz + dz != w.sz) continue;
                    BlockPos p = new BlockPos(ox + dx, w.top, oz + dz);
                    if (!level.getBlockState(p).canBeReplaced() || !level.getBlockState(p.below()).isFaceSturdy(level, p.below(), Direction.UP)) continue;
                    put(level, v, p, Block.updateFromNeighbourShapes(fence.defaultBlockState(), level, p));
                }
            }
        }
    }

    /** One more block on the spoil heap: a low mound beside the shaft on the side away from the town. */
    static boolean heap(ServerLevel level, Villages.Village v, Works w, int n) {
        BlockPos heart = v.centre();
        int ax = w.sx >= heart.getX() ? 1 : -1, az = w.sz >= heart.getZ() ? 1 : -1;
        if (ax < 0 && az < 0) az = 1;                        // never on the way in (north-west)
        int cx = w.sx + 8 * ax, cz = w.sz + 8 * az;
        int k = 0;
        for (int h = 0; h < 4; h++) {
            int r = 3 - h;
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (h == 0 && Math.abs(dx) == r && Math.abs(dz) == r) continue;   // round off the corners
                    if (k++ != n) continue;
                    BlockPos g = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(cx + dx, 0, cz + dz));
                    if (!level.getFluidState(g.below()).isEmpty() || g.getY() > w.top + h + 1) return true;
                    BlockState st = Math.floorMod(dx * 31 + dz * 17 + h, 5) < 2 ? Blocks.GRAVEL.defaultBlockState()
                        : g.getY() < 0 || w.top < 8 ? Blocks.COBBLED_DEEPSLATE.defaultBlockState() : Blocks.COBBLESTONE.defaultBlockState();
                    put(level, v, g, st);
                    return true;
                }
            }
        }
        return false;
    }

    private static void put(ServerLevel level, Villages.Village v, BlockPos p, BlockState st) {
        if (!level.getBlockState(p).canBeReplaced() && !level.getBlockState(p).isAir()) return;
        // Never on anybody standing there.
        if (!level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class, new net.minecraft.world.phys.AABB(p)).isEmpty()) return;
        if (!TownBlocks.mayPlace(level, v, p, TownBlocks.Why.MINE)) return;
        // [organic3] Out of the stores, its wood the town's own (a stripped-oak headframe once stood over a dark-oak wood's
        // mine), the spoil heap of the stores' own stone; nothing laid that they cannot give.
        BlockState lay = TownWood.pay(level, v, st, "MineWorks");
        if (lay == null) return;
        level.setBlock(p, lay, 3);
    }

    // ------------------------------------------------------------------ the miners' side

    /** Does this miner work the town's works: a miner of a town with a mine, its plot at the pithead. */
    public static boolean handles(VillageFolkEntity f) {
        if (!(f.level() instanceof ServerLevel level) || f.ownerId() == null || f.workZone() == null) return false;
        BlockPos site = TownMine.siteOf(f.ownerId());
        if (site == null) return false;
        BlockPos c = f.workZone().center();
        if (Math.abs(c.getX() - site.getX()) > 1 || Math.abs(c.getZ() - site.getZ()) > 1) return false;
        return works(level, f.ownerId()) != null;
    }

    /** The plot every miner of the works holds: the pithead, at ground level (TownMine.faceFor). */
    @Nullable
    public static BlockPos pithead(ServerLevel level, UUID village, BlockPos site) {
        if (!Arrived.here(level, site.getX() >> 4, site.getZ() >> 4)) return null;
        // [econ32d] The pithead's floor, not the top of the headframe over it (MineRoof.floor): the heightmap's top over the
        // shaft was the headframe's beams, and the miners' plot, and the miners, stood up there.
        BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, site);
        Works w = works(level, village);
        if (w != null && w.head && top.getY() >= w.top + 2 && Math.abs(w.sx - site.getX()) <= 1 && Math.abs(w.sz - site.getZ()) <= 1) return MineRoof.floor(level, w);
        return top;
    }

    /** The station's turn for a miner of the works: to the pithead, then down for a shift. Whether it did anything. */
    public static boolean station(VillageFolkEntity f) {
        if (!(f.level() instanceof ServerLevel level)) return false;
        Works w = works(level, f.ownerId());
        if (w == null) return false;
        long now = level.getGameTime();
        Long rest = REST.get(f.getUUID());
        if (rest != null && now < rest && now > rest - 2400) {
            f.brain("waiting at the pithead: nothing free to cut in the works just now");
            return false;
        }
        BlockPos at = mouth(w);
        if (!below(f) && f.blockPosition().distSqr(at) > 16) {
            int tries = f.getNavigation().isDone() ? WALKS.merge(f.getUUID(), 1, Integer::sum) : WALKS.getOrDefault(f.getUUID(), 0);
            if (tries <= 30) {
                if (f.getNavigation().isDone()) f.walkTo(at, 1.1D);
                f.brain("walking to the pithead");
                return true;
            }
        }
        WALKS.remove(f.getUUID());
        int depth = f.workZone() != null ? f.workZone().depth() : 16;
        f.enqueue(Job.mine(depth, ARG));
        f.brain("down the works for a shift");
        return true;
    }

    /**
     * [shift451] A miner down in the works with nothing in its hands, its shift not over, that has not been at a face since it came into the
     * world: the world was shut with it down there (or its ground went out from round it). On with the shift where it stands. True while that
     * is in hand; two minutes of it at the most, and then it is lost like anybody else.
     *
     * <p>What a folk is at is not saved. Every time a world was opened its whole pit was "lost underground", and nineteen of Willowplain's
     * climbed two hundred steps to the top, walked home, and had lost the day.
     */
    static boolean carryOn(VillageFolkEntity f) {
        if (f.beenDown || f.stationTask() != AssistantEntity.StationTask.MINE || f.sentOn > 24 || !f.onShift() || !handles(f) || !below(f)) return false;
        Long rest = REST.get(f.getUUID());
        if (rest != null && f.level().getGameTime() < rest) return false;
        f.sentOn++;
        if (f.onBreak() || f.getTarget() != null || f.peekJob() != null) return true;              // its bite to eat first, or the thing at its throat
        f.enqueue(Job.mine(f.workZone().depth(), ARG));
        f.brain("back to the face, where it left off");
        return true;
    }

    private static final Map<UUID, Integer> WALKS = new ConcurrentHashMap<>();

    /** Nothing free for it: it waits a minute before it asks again. */
    public static void rest(AssistantEntity a, long now) {
        REST.put(a.getUUID(), now + 1200L);
    }

    /** [wait461] What country the site is in; told by the lie of the land where its ground is not in the world just now (reading it waited for it). */
    private static net.minecraft.core.Holder<net.minecraft.world.level.biome.Biome> country(ServerLevel level, Works w) {
        BlockPos at = new BlockPos(w.sx, w.top, w.sz);
        return Arrived.at(level, at) ? Arrived.biome(level, at) : level.getUncachedNoiseBiome(at.getX() >> 2, at.getY() >> 2, at.getZ() >> 2);
    }

    /** Is the site's ground a mountain's, or the badlands' (where emeralds lie, and more gold)? */
    static boolean mountain(ServerLevel level, Works w) {
        return country(level, w).is(BiomeTags.IS_MOUNTAIN);
    }

    static boolean badlands(ServerLevel level, Works w) {
        return country(level, w).is(BiomeTags.IS_BADLANDS);
    }

    // ------------------------------------------------------------------ the books

    /** The works in a few lines: the shaft, each level and its drifts, the miners on each, the ore this week. */
    public static List<String> report(ServerLevel level, UUID village) {
        List<String> out = new ArrayList<>();
        Works w = works(level, village);
        if (w == null) return out;
        List<Lvl> plan = plan(level, w);
        int deepest = w.sunk == 0 ? w.top : w.top - drop(w.sunk - 1);
        int open = 0;
        for (Lvl l : plan) if (w.sunk > l.corner()) open++;
        out.add("The works: the main shaft at " + w.sx + ", " + w.sz + ", sunk " + (w.top - deepest) + " blocks to Y" + deepest + " (" + w.sunk
            + " steps); " + open + " of " + plan.size() + " levels open" + (w.head ? "; the headframe over it" : "") + ".");
        String pace = level == null ? null : IronPace.report(level, village);                       // [econ32d] why the works moved on
        if (pace != null) out.add(pace);
        if (Rubble.left(village) > 0) out.add("Waste rock left in the workings since the world was opened: " + Rubble.left(village) + " pieces (the stores hold more than the town has call for).");   // [rubble440]
        String cage = MineLift.report(village);                                                      // [econ32c]
        if (cage != null) out.add(cage);
        String cache = MineCache.report(village);
        if (cache != null) out.add(cache);
        if (MineSites.oldMines(village) > 0 || MineSites.pending(village) != null)                     // [econ32]
            out.add("Old mines worked out and left: " + MineSites.oldMines(village)
                + (MineSites.pending(village) != null ? "; a new mine wanted for the " + MineSites.pending(village) : "") + ".");
        Map<String, Claim> claims = CLAIMS.getOrDefault(village, Map.of());
        long now = level.getGameTime();
        for (Lvl l : plan) {
            int drifts = 0, cells = 0, branches = 0;
            for (Drift d : w.drifts) {
                if (d.level != l.id()) continue;
                drifts++;
                cells += d.path.length();
                for (int[] b : d.branches) { cells += b[2]; if (b[2] > 0) branches++; }
            }
            List<String> on = new ArrayList<>();
            for (Claim c : claims.values()) {
                if (c.level() != l.id() || c.until() <= now) continue;
                for (AssistantEntity a : Villages.folkOf(village)) if (a.getUUID().equals(c.by())) on.add(a.displayNameCap() + " " + c.words());
            }
            boolean reached = w.sunk > l.corner();
            out.add(cap(l.name()) + " (Y" + l.y() + "): " + (!reached ? "the shaft not down to it yet"
                : (w.rooms & (1 << l.id())) == 0 ? "the landing being cut" : drifts + " drifts, " + branches + " branches, " + cells + " blocks of tunnel")
                + "; ore this week " + w.oreWeek[l.id()] + " (" + w.oreAll[l.id()] + " in all)" + (MineLevels.spent(w, l.id()) ? "; worked out" : "")   // [growth24]
                + (on.isEmpty() ? "" : "; " + String.join("; ", on)) + ".");
            int shown = 0;
            for (Drift d : w.drifts) {
                if (d.level != l.id() || shown++ >= 6) continue;
                out.add("  " + who(w, d) + " drift " + Direction.from2DDataValue(d.heading).getName() + ", " + d.path.length() + " long"
                    + (d.turns > 0 ? ", turned " + d.turns + (d.turns == 1 ? " time" : " times") : "") + ", " + d.branches.stream().filter(b -> b[2] > 0).count()
                    + " branches" + (d.closed == '-' ? "" : ", " + ended(d.closed)));
            }
        }
        for (Claim c : claims.values()) {
            if (c.level() != -1 || c.until() <= now) continue;
            for (AssistantEntity a : Villages.folkOf(village)) if (a.getUUID().equals(c.by())) out.add(a.displayNameCap() + " is sinking the main shaft.");
        }
        out.addAll(MineDemand.lines(level, w, plan));
        for (String e : lately(village, 4)) out.add("Lately: " + e.substring(e.indexOf(' ') + 1));
        out.addAll(OreFlow.lines(village, level.getDayTime() / 24000L));   // [growth22] the metal in and out, by whom
        String shifts = com.jrpetty.mcassistant.entity.goal.WorksGoal.shiftsLine();   // [growth22] the shifts' books
        if (shifts != null) out.add(shifts);
        return out;
    }

    private static String ended(char c) {
        return switch (c) {
            case 'w' -> "stopped at water";
            case 'l' -> "stopped at lava";
            case 'c' -> "stopped at a cave";
            case 'j' -> "through into another tunnel";
            case 'r' -> "stopped at bedrock";
            case 'm' -> "stopped at something built";
            case 'd' -> "stopped two blocks short of the hillside";   // [growth22]
            default -> "at the edge of the mine's ground";
        };
    }

    /** The status's few words: "the works: shaft to Y.., 3 levels open, 7 drifts". */
    @Nullable
    public static String line(ServerLevel level, UUID village) {
        Works w = works(level, village);
        if (w == null) return null;
        List<Lvl> plan = plan(level, w);
        int open = 0;
        for (Lvl l : plan) if (w.sunk > l.corner()) open++;
        int deepest = w.sunk == 0 ? w.top : w.top - drop(w.sunk - 1);
        return "the works: the shaft to Y" + deepest + ", " + open + " of " + plan.size() + " levels open, " + w.drifts.size() + " drifts";
    }

    private static String cap(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    // ------------------------------------------------------------------ tests

    /** Tests: the way a new drift is started first, by village. */
    private static final Map<UUID, Direction> PIN = new ConcurrentHashMap<>();

    public static void pinForTests(UUID village, @Nullable Direction d) {
        if (d == null) PIN.remove(village); else PIN.put(village, d);
    }

    /** Tests: branches cut by a miner in another's drift. */
    public static volatile int JOINS;

    public static void forgetForTests(UUID village) {
        CACHE.remove(village);
        DUG.remove(village);
        CLAIMS.remove(village);
        WOOD.remove(village);
        Ledger.forget(village, NOTE);
        MineDemand.forgetForTests(village);
    }

    /** Tests: forget what was read (a save and a load). */
    public static void forgetCache() {
        CACHE.clear();
        CLAIMS.clear();
        LAST.clear();
        REST.clear();
    }

    /** Tests: lay the works out with its top here (the shaft's first landing's feet). */
    public static void layOutForTests(ServerLevel level, UUID village, int top) {
        BlockPos site = TownMine.siteOf(village);
        if (site == null) return;
        Works w = new Works(village);
        w.sx = site.getX();
        w.sz = site.getZ();
        w.top = top;
        save(w);
    }

    /** Tests: the shaft sunk (cut and dressed, for nothing) down to this many steps. */
    public static void sinkForTests(ServerLevel level, UUID village, int steps, @Nullable AssistantEntity a) {
        Works w = works(level, village);
        if (w == null) return;
        for (int i = w.sunk; i < steps; i++) {
            for (BlockPos c : stepCells(w, i)) {
                for (int h = 0; h < ShaftStair.HEAD; h++) level.setBlock(c.above(h), Blocks.AIR.defaultBlockState(), 2);
                if (!level.getBlockState(c.below()).isSolid()) level.setBlock(c.below(), Blocks.STONE.defaultBlockState(), 2);
            }
            if (a != null) dressStep(level, w, a, i);
        }
        w.sunk = Math.max(w.sunk, steps);
        save(w);
    }

    /** [econ32d] Tests: so much ore taken out of this level, in all. */
    public static void oreForTests(ServerLevel level, UUID village, int id, int n) {
        Works w = works(level, village);
        if (w == null || id < 0 || id >= w.oreAll.length) return;
        w.oreAll[id] += n;
        save(w);
    }

    /** [econ32c] Tests: the headframe taken as up (an old mine's, from before the cage). */
    public static void headForTests(ServerLevel level, UUID village) {
        Works w = works(level, village);
        if (w == null) return;
        w.head = true;
        save(w);
    }

    /** Tests: the landing of this level cut and furnished, for nothing. */
    public static void roomForTests(ServerLevel level, UUID village, int id) {
        Works w = works(level, village);
        Lvl l = w == null ? null : lvl(plan(level, w), id);
        if (l == null) return;
        for (BlockPos c : roomCells(w, l)) for (int h = 0; h < 3; h++) level.setBlock(c.above(h), Blocks.AIR.defaultBlockState(), 2);
        w.rooms |= 1 << id;
        furnish(level, w, l);
        save(w);
    }

    /** [caves437] Tests: a drift cut this way from the landing's wall, so many cells, that ended at a cave. Its last cell. */
    @Nullable
    public static BlockPos caveDriftForTests(ServerLevel level, UUID village, int id, Direction way, int cells) {
        Works w = works(level, village);
        Lvl l = w == null ? null : lvl(plan(level, w), id);
        if (l == null) return null;
        BlockPos r = roomMiddle(w, l);
        Drift d = new Drift();
        d.id = w.nextId++;
        d.level = id;
        d.ox = r.getX() + 2 * way.getStepX();
        d.oz = r.getZ() + 2 * way.getStepZ();
        d.heading = way.get2DDataValue();
        for (int i = 0; i < cells; i++) d.path.append(letter(way));
        d.closed = 'c';
        w.drifts.add(d);
        for (BlockPos c : d.cells(l.y())) for (int h = 0; h < 2; h++) level.setBlock(c.above(h), Blocks.AIR.defaultBlockState(), 2);
        save(w);
        return d.cell(cells - 1, l.y());
    }

    /** [plug483] Tests: every drift of the works with its face open again, and nothing looked along yet. */
    public static void openFacesForTests(ServerLevel level, UUID village) {
        Works w = works(level, village);
        if (w == null) return;
        for (Drift d : w.drifts) d.closed = '-';
        LOOKED_ALONG.clear();
        save(w);
    }

    /** Tests: the levels planned, as "id:name:y". */
    public static List<String> planForTests(ServerLevel level, UUID village) {
        Works w = works(level, village);
        List<String> out = new ArrayList<>();
        if (w == null) return out;
        for (Lvl l : plan(level, w)) out.add(l.id() + ":" + l.name() + ":" + l.y());
        return out;
    }

    /** Tests: the level this miner is sent to now (shared out afresh). */
    public static int levelForTests(ServerLevel level, VillageFolkEntity f) {
        Works w = works(level, f.ownerId());
        if (w == null) return -1;
        MineDemand.reshare(w.village);
        return MineDemand.levelFor(level, w, plan(level, w), f).id();
    }

    /** Tests: the y of a level, or Integer.MIN_VALUE. */
    public static int levelY(ServerLevel level, UUID village, int id) {
        Works w = works(level, village);
        Lvl l = w == null ? null : lvl(plan(level, w), id);
        return l == null ? Integer.MIN_VALUE : l.y();
    }

    /** Tests: each drift as {id, level, by-hash, length, turns, bends, branches cut, closed char}, and its cells. */
    public static List<int[]> driftsForTests(ServerLevel level, UUID village) {
        Works w = works(level, village);
        List<int[]> out = new ArrayList<>();
        if (w == null) return out;
        for (Drift d : w.drifts) {
            int b = 0;
            for (int[] x : d.branches) if (x[2] > 0) b++;
            out.add(new int[]{ d.id, d.level, d.by == null ? 0 : d.by.hashCode(), d.path.length(), d.turns, d.bends, b, d.closed });
        }
        return out;
    }

    /** [lag442] What the works' tunnels come to, in a number: another whenever a cell more is cut or a level opened. */
    static long tunnelSign(ServerLevel level, Works w) {
        long h = w.sx * 31L + w.sz;
        h = h * 31 + w.rooms;
        for (Lvl l : plan(level, w)) h = (h * 31 + l.id()) * 31 + l.y();
        for (Drift d : w.drifts) {
            h = (h * 31 + d.id) * 31 + d.path.length();
            h = h * 31 + d.level;
            for (int[] b : d.branches) h = ((h * 31 + b[0]) * 31 + b[1]) * 31 + b[2];
        }
        return h;
    }

    /**
     * [tp47] Every cell of tunnel the works have cut on every level opened (drifts, their branches, the landing rooms), at its
     * floor height, with how high it is cut (two, a room three): the works' own ground, for keeping them dry (ShaftStair.drain).
     */
    static Map<Long, Integer> tunnels(ServerLevel level, Works w) {
        Map<Long, Integer> out = new HashMap<>();
        List<Lvl> plan = plan(level, w);
        for (Lvl l : plan) {
            if ((w.rooms & (1 << l.id())) != 0) for (BlockPos c : roomCells(w, l)) out.put(c.asLong(), 3);
        }
        for (Drift d : w.drifts) {
            Lvl l = lvl(plan, d.level);
            if (l == null) continue;
            List<BlockPos> cells = d.cells(l.y());
            for (BlockPos c : cells) out.putIfAbsent(c.asLong(), 2);
            for (int[] b : d.branches) {
                if (b[0] >= cells.size()) continue;
                Direction along = dirOf(d.path.charAt(b[0]));
                Direction o = b[1] > 0 ? along.getClockWise() : along.getCounterClockWise();
                for (int j = 1; j <= b[2]; j++) out.putIfAbsent(cells.get(b[0]).relative(o, j).asLong(), 2);
            }
        }
        return out;
    }

    /** Tests: every cell of tunnel the works has cut on a level (drifts and branches), as positions at its floor height. */
    public static List<BlockPos> cellsForTests(ServerLevel level, UUID village, int id) {
        Works w = works(level, village);
        Lvl l = w == null ? null : lvl(plan(level, w), id);
        List<BlockPos> out = new ArrayList<>();
        if (l == null) return out;
        for (Drift d : w.drifts) {
            if (d.level != id) continue;
            List<BlockPos> cells = d.cells(l.y());
            out.addAll(cells);
            for (int[] b : d.branches) {
                if (b[0] >= cells.size()) continue;
                Direction along = dirOf(d.path.charAt(b[0]));
                Direction o = b[1] > 0 ? along.getClockWise() : along.getCounterClockWise();
                for (int j = 1; j <= b[2]; j++) out.add(cells.get(b[0]).relative(o, j));
            }
        }
        return out;
    }

    /** Tests: the shaft's steps cut, its top, its middle. */
    public static int[] shaftForTests(ServerLevel level, UUID village) {
        Works w = works(level, village);
        return w == null ? new int[]{ -1, 0, 0, 0 } : new int[]{ w.sunk, w.top, w.sx, w.sz, w.head ? 1 : 0, w.rooms };
    }

    /** Tests: each drift's path, as its letters. */
    public static List<String> pathsForTests(ServerLevel level, UUID village) {
        Works w = works(level, village);
        List<String> out = new ArrayList<>();
        if (w != null) for (Drift d : w.drifts) out.add(d.id + ":" + d.path + (d.blocked ? " blocked " + d.why : "") + " closed " + d.closed);
        return out;
    }

    /** Tests: a step's cells. */
    public static List<BlockPos> stepForTests(ServerLevel level, UUID village, int i) {
        Works w = works(level, village);
        return w == null ? List.of() : stepCells(w, i);
    }
}
