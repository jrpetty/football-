package com.jrpetty.mcassistant.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.saveddata.SavedData;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The stairs down into the mines, kept with the world: every staircase a miner has cut, step by
 * step from its head, and the block each step stands on.
 *
 * <p>A miner only ever knew the steps of the run it was on. Run after run, and miner after miner, the
 * steps of the others were just stone: a gallery or a vein cut under them, a hand sent for stone took
 * the nearest there was (the steps at the head of the stairs, first of all), and the next miner down
 * came back up to a two-block drop it could not climb, and stood at the bottom of its own mine for
 * good. Now the floor of every step is known, and nobody cutting stone takes one (GatherGoal, MineGoal);
 * a miner on its way up mends whatever step is missing all the same (MineGoal.mend); and a folk lost
 * underground with no way it can walk takes the nearest stairs up, or cuts its own (MineGoal, "out").
 */
public final class MineStairs extends com.jrpetty.mcassistant.SavedBook {

    private static final String ID = "mc_assistant_mine_stairs";
    /** Steps a staircase keeps, head first (a mine to the bottom of the world spirals a long way). */
    public static final int MOST_STEPS = 1024;
    /** Staircases a world keeps; the oldest let go first. */
    public static final int MOST_STAIRS = 400;

    /** Each staircase by its key (the plot it serves, or where it came out), head first. */
    private final LinkedHashMap<Long, List<Long>> stairs = new LinkedHashMap<>();
    /** How many staircases stand a step on each block: the floors nobody may break. */
    private final HashMap<Long, Integer> floors = new HashMap<>();
    /** [mines] When each staircase was last walked, up or down (game time): the ways nobody uses are let go. */
    private final HashMap<Long, Long> used = new HashMap<>();
    /** [mine7] Whose folk cut each staircase (the village), where known: the town fills in only its own. */
    private final HashMap<Long, UUID> owners = new HashMap<>();

    /** [mines] The kinds of way a key names, by its y: a mine's main stairs (a plot's), stairs a folk cut to get out,
     *  footholds kept as a way down. Only the main stairs are kept for good. */
    public enum Kind { MAIN, OUT, KEPT }

    /** [mines] A way out or a kept way down nobody has walked for this long (five days) is let go. */
    public static final long UNUSED = 5L * 24000L;

    private MineStairs() {}

    @Nullable private static MineStairs cached;
    @Nullable private static ServerLevel cachedFor;

    static MineStairs of(ServerLevel level) {
        if (cachedFor == level && cached != null) return cached;
        MineStairs s = level.getDataStorage().computeIfAbsent(new SavedData.Factory<>(MineStairs::new, MineStairs::load, null), ID);
        cached = s;
        cachedFor = level;
        return s;
    }

    /** The key of a plot's stairs: its middle, X and Z. */
    public static long plotKey(BlockPos centre) {
        return BlockPos.asLong(centre.getX(), 0, centre.getZ());
    }

    // ------------------------------------------------------------------ steps

    /**
     * The index-th step (head first) of the staircase at this key is here. The same stairs walked down
     * again leave it as it was; a run whose stairs part from the old ones at some step keeps its own
     * from there on, and the old ones below that step are let go.
     */
    public static void step(ServerLevel level, long key, int index, BlockPos feet) {
        MineStairs m = of(level);
        List<Long> list = m.stairs.computeIfAbsent(key, k -> new ArrayList<>());
        long at = feet.asLong();
        if (index < list.size()) {
            if (list.get(index) == at) return;
            while (list.size() > index) m.unfloor(list.remove(list.size() - 1));
        }
        if (list.size() >= MOST_STEPS) return;
        list.add(at);
        m.floor(at);
        m.trim();
        m.setDirty();
    }

    /** A whole staircase, head first, under this key (a way out a folk cut for itself). */
    public static void record(ServerLevel level, long key, List<BlockPos> headFirst) {
        MineStairs m = of(level);
        List<Long> old = m.stairs.remove(key);
        if (old != null) for (long s : old) m.unfloor(s);
        List<Long> list = new ArrayList<>();
        for (BlockPos p : headFirst) {
            if (list.size() >= MOST_STEPS) break;
            list.add(p.asLong());
            m.floor(p.asLong());
        }
        m.stairs.put(key, list);
        m.used.put(key, level.getGameTime());   // [mines]
        m.trim();
        m.setDirty();
    }

    /** Is this block the floor of a step on somebody's stairs? Nobody cutting stone takes it. */
    public static boolean isFloor(Level level, BlockPos pos) {
        if (!(level instanceof ServerLevel server)) return false;
        MineStairs m = of(server);
        return !m.floors.isEmpty() && m.floors.containsKey(pos.asLong());
    }

    /** A staircase near here (its key), head first to the step of it nearest this spot. */
    public record Near(long key, List<BlockPos> steps, int index, double distance) {}

    /** The staircase with a step nearest this spot, within so many blocks; null when there is none. */
    @Nullable
    public static Near nearest(ServerLevel level, BlockPos at, int within) {
        List<Near> all = near(level, at, within, 1);
        return all.isEmpty() ? null : all.get(0);
    }

    /**
     * [mines] The known ways up near this spot, nearest first, one to a staircase and at most so many: each staircase's
     * step nearest the spot, within so many blocks. A folk going up tries them in turn (path-checked) before it cuts
     * a way of its own.
     */
    public static List<Near> near(ServerLevel level, BlockPos at, int within, int most) {
        MineStairs m = of(level);
        double limit = (double) within * within;
        List<Near> out = new ArrayList<>();
        for (Map.Entry<Long, List<Long>> e : m.stairs.entrySet()) {
            List<Long> list = e.getValue();
            double best = limit;
            int index = -1;
            for (int i = 0; i < list.size(); i++) {
                double d = BlockPos.of(list.get(i)).distSqr(at);
                if (d <= best) { best = d; index = i; }
            }
            if (index < 0) continue;
            List<BlockPos> steps = new ArrayList<>(index + 1);
            for (int i = 0; i <= index; i++) steps.add(BlockPos.of(list.get(i)));
            out.add(new Near(e.getKey(), steps, index, Math.sqrt(best)));
        }
        out.sort(java.util.Comparator.comparingDouble(Near::distance));
        return out.size() > most ? new ArrayList<>(out.subList(0, most)) : out;
    }

    /** [mines] The whole staircase at this key, head first (empty when there is none). */
    public static List<BlockPos> steps(ServerLevel level, long key) {
        List<Long> list = of(level).stairs.get(key);
        List<BlockPos> out = new ArrayList<>(list == null ? 0 : list.size());
        if (list != null) for (long s : list) out.add(BlockPos.of(s));
        return out;
    }

    /** [mines] The staircase at this key was walked just now: kept on. */
    public static void used(ServerLevel level, long key) {
        MineStairs m = of(level);
        if (!m.stairs.containsKey(key)) return;
        m.used.put(key, level.getGameTime());
        m.setDirty();
    }

    /** [mines] What kind of way this key names. */
    public static Kind kindOf(long key) {
        int y = BlockPos.getY(key);
        return y == 1 ? Kind.OUT : y == 2 ? Kind.KEPT : Kind.MAIN;
    }

    /** [mines] The key a way out cut by a folk is kept under: where it came out. */
    public static long outKey(BlockPos top) {
        return BlockPos.asLong(top.getX(), 1, top.getZ());
    }

    /** [mines] Footholds kept as a way down (Footholds.keep), top first, booked as a route under where they stand. */
    static void keptRoute(ServerLevel level, List<BlockPos> topFirst) {
        if (topFirst.isEmpty()) return;
        BlockPos top = topFirst.get(0);
        long key = BlockPos.asLong(top.getX(), 2, top.getZ());
        record(level, key, topFirst);
    }

    /**
     * [mines] The ways nobody has walked for UNUSED let go (the town's tidy round of its routes): a way out forgotten
     * (its steps no longer spared), kept footholds handed back to be taken down. A mine's main stairs are never let go.
     */
    static void forgetUnused(ServerLevel level, long now) {
        MineStairs m = of(level);
        List<Long> gone = new ArrayList<>();
        for (Long key : m.stairs.keySet()) {
            if (kindOf(key) == Kind.MAIN) continue;
            Long at = m.used.get(key);
            if (at == null || at > now) { m.used.put(key, now); m.setDirty(); continue; }   // an older save: from now
            if (now - at > UNUSED) gone.add(key);
        }
        for (long key : gone) {
            List<Long> list = m.stairs.remove(key);
            m.used.remove(key);
            m.owners.remove(key);   // [mine7]
            if (list == null) continue;
            for (long s : list) m.unfloor(s);
            if (kindOf(key) == Kind.KEPT) {
                List<BlockPos> steps = new ArrayList<>(list.size());
                for (long s : list) steps.add(BlockPos.of(s));
                Footholds.unkeep(level, steps);
            }
            m.setDirty();
        }
    }

    /** [mine7] This staircase was cut by a folk of this village. */
    public static void own(ServerLevel level, long key, @Nullable UUID village) {
        if (village == null) return;
        MineStairs m = of(level);
        if (village.equals(m.owners.get(key))) return;
        m.owners.put(key, village);
        m.setDirty();
    }

    /** [mine7] Marked as cut by this village's folk, if there are stairs at this key and nobody's mark on them yet. */
    public static void ownIfUnmarked(ServerLevel level, long key, @Nullable UUID village) {
        MineStairs m = of(level);
        if (village == null || !m.stairs.containsKey(key) || m.owners.containsKey(key)) return;
        m.owners.put(key, village);
        m.setDirty();
    }

    /** [mine7] The village whose folk cut this staircase, or null (not known: an older world's, or a player's helper). */
    @Nullable
    public static UUID owner(ServerLevel level, long key) {
        return of(level).owners.get(key);
    }

    /** [mine7] Every staircase's key, oldest first. */
    public static List<Long> keys(ServerLevel level) {
        return new ArrayList<>(of(level).stairs.keySet());
    }

    /** [mine7] A staircase let go for good (filled in): its steps no longer spared, its record gone. */
    public static void forget(ServerLevel level, long key) {
        MineStairs m = of(level);
        List<Long> list = m.stairs.remove(key);
        if (list != null) for (long s : list) m.unfloor(s);
        m.used.remove(key);
        m.owners.remove(key);
        m.setDirty();
    }

    /** [mine-safety] The head of the staircase at this key (its first step, at the top), or null. */
    @Nullable
    public static BlockPos head(ServerLevel level, long key) {
        List<Long> list = of(level).stairs.get(key);
        return list == null || list.isEmpty() ? null : BlockPos.of(list.get(0));
    }

    /** [mine-safety] The first few steps of every staircase, head first (MineSafety fences their tops). */
    public static List<List<BlockPos>> tops(ServerLevel level, int steps) {
        List<List<BlockPos>> out = new ArrayList<>();
        for (List<Long> list : of(level).stairs.values()) {
            if (list.isEmpty()) continue;
            List<BlockPos> top = new ArrayList<>(Math.min(steps, list.size()));
            for (int i = 0; i < list.size() && i < steps; i++) top.add(BlockPos.of(list.get(i)));
            out.add(top);
        }
        return out;
    }

    private void floor(long step) {
        floors.merge(BlockPos.of(step).below().asLong(), 1, Integer::sum);
    }

    private void unfloor(long step) {
        long f = BlockPos.of(step).below().asLong();
        Integer n = floors.get(f);
        if (n == null) return;
        if (n <= 1) floors.remove(f); else floors.put(f, n - 1);
    }

    private void trim() {
        while (stairs.size() > MOST_STAIRS) {
            Long oldest = stairs.keySet().iterator().next();
            for (long s : stairs.remove(oldest)) unfloor(s);
            used.remove(oldest);   // [mines]
            owners.remove(oldest); // [mine7]
        }
    }

    // ------------------------------------------------------------- underground

    /** Ground a folk may cut its way through to get out: rock, earth, sand and gravel, ore, and the
     *  cobblestone a miner lays itself. Never what somebody built or put there, and never bedrock. */
    public static boolean ground(BlockState s) {
        if (s.hasBlockEntity() || s.is(Blocks.BEDROCK)) return false;
        return s.is(BlockTags.BASE_STONE_OVERWORLD) || s.is(BlockTags.DIRT) || s.is(BlockTags.SAND)
            || s.is(Blocks.GRAVEL) || s.is(Blocks.CLAY) || s.is(Blocks.COBBLESTONE) || s.is(Blocks.COBBLED_DEEPSLATE)
            || s.is(Blocks.MOSSY_COBBLESTONE) || s.is(Blocks.SANDSTONE) || s.is(Blocks.RED_SANDSTONE)
            || s.is(Blocks.CALCITE) || s.is(Blocks.DRIPSTONE_BLOCK) || s.is(Blocks.SMOOTH_BASALT)
            || s.is(BlockTags.TERRACOTTA) || s.is(Blocks.SNOW_BLOCK) || s.is(Blocks.POWDER_SNOW)
            || s.is(BlockTags.COAL_ORES) || s.is(BlockTags.IRON_ORES) || s.is(BlockTags.COPPER_ORES)
            || s.is(BlockTags.GOLD_ORES) || s.is(BlockTags.REDSTONE_ORES) || s.is(BlockTags.LAPIS_ORES)
            || s.is(BlockTags.DIAMOND_ORES) || s.is(BlockTags.EMERALD_ORES)
            || s.is(Blocks.NETHERRACK) || s.is(Blocks.BLACKSTONE) || s.is(Blocks.BASALT) || s.is(Blocks.SOUL_SOIL);
    }

    /** Out in the open: nothing over this spot but sky (or leaves). */
    public static boolean open(Level level, BlockPos feet) {
        return feet.getY() >= level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, feet.getX(), feet.getZ()) - 1;
    }

    /** Rock and earth as the world made them: what a cave's roof is made of, and never a building's
     *  floor (cobblestone, sandstone and terracotta are what towns build with). */
    private static boolean natural(BlockState s) {
        return s.is(BlockTags.BASE_STONE_OVERWORLD) || s.is(Blocks.DIRT) || s.is(Blocks.COARSE_DIRT)
            || s.is(Blocks.ROOTED_DIRT) || s.is(Blocks.GRASS_BLOCK) || s.is(BlockTags.SAND) || s.is(Blocks.GRAVEL)
            || s.is(Blocks.CLAY) || s.is(BlockTags.COAL_ORES) || s.is(BlockTags.IRON_ORES) || s.is(BlockTags.COPPER_ORES)
            || s.is(BlockTags.GOLD_ORES) || s.is(BlockTags.REDSTONE_ORES) || s.is(BlockTags.LAPIS_ORES)
            || s.is(BlockTags.DIAMOND_ORES) || s.is(BlockTags.EMERALD_ORES) || s.is(Blocks.NETHERRACK);
    }

    /**
     * Underground: three or more blocks of rock or earth over its head before the open sky. A house's
     * roof is not rock, nor a market's awning, nor the floors of a block of flats; a cave, a mine or
     * a hole it fell down is.
     */
    public static boolean underground(Level level, BlockPos feet) {
        if (open(level, feet)) return false;
        int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, feet.getX(), feet.getZ());
        int rock = 0;
        BlockPos.MutableBlockPos p = feet.mutable();
        for (int y = feet.getY() + 2; y < top && y < feet.getY() + 64; y++) {
            if (natural(level.getBlockState(p.setY(y))) && ++rock >= 3) return true;
        }
        return false;
    }

    // ---------------------------------------------------------- lost below

    /** Looks in a row each folk has been underground with no way up it could walk. */
    private static final Map<UUID, Integer> BELOW = new ConcurrentHashMap<>();
    /** [lost447] Where each folk underground stood at its last look, and how many looks in a row it had got on since the one before. */
    private static final Map<UUID, long[]> ON_ITS_WAY = new ConcurrentHashMap<>();
    /** Times each has been sent up since it was last out in the open. */
    private static final Map<UUID, Integer> SENT = new ConcurrentHashMap<>();

    /**
     * Once in five seconds (VillageFolkEntity.aiStep): a folk underground and not on a mine run of its
     * own, that has been down there a while and can find no way it can walk up to its town, is sent up
     * (a mine job "out": the nearest stairs, mended as it climbs, or stairs of its own). A mine run
     * that was cut short (the morning bell, a fight, its day's work called off) left its miner at the
     * bottom with every way home a walk the pathfinder could not see the end of.
     */
    public static void lookForAWayUp(VillageFolkEntity f, ServerLevel level) {
        UUID id = f.getUUID();
        Job j = f.peekJob();
        if (j != null && j.type() == Job.Type.MINE) {                                // its own run sees it home
            BELOW.remove(id);
            // [mine-safety] Its way up first in the queue, and another goal still with its legs (a deposit to
            // stores it cannot walk to): that one lets go, and the climb begins.
            if (OUT.equals(j.arg()) && !f.running(com.jrpetty.mcassistant.entity.goal.MineGoal.class)
                && !f.running(com.jrpetty.mcassistant.entity.goal.WorksGoal.class)) f.interject(null);   // [mine8] walking up out of the works
            return;
        }
        if (CaveDwellers.caving(f)) { BELOW.remove(id); return; }       // [caves] down there on purpose: its own marks see it home
        // [quarry452] At the quarry's work, or climbing out of it by its stair: not lost. (Forty and more blocks down the shaft of a city's quarry its
        // haulers were called off their stone for "the surface", and cut stairs of their own up through the quarry's wall.)
        if (Quarry.busy(f)) { BELOW.remove(id); return; }
        // [econ32b] Indoors in one of the town's buildings (a smelter at its furnaces under the smeltery's roof) is not lost
        // underground: the long run's smelters were sent "up" out of the smeltery every few minutes.
        if (f.ownerId() != null && f.villageCentre() != null && indoors(level, f.ownerId(), f.villageCentre(), f.blockPosition())
                && (f.stationTask() != AssistantEntity.StationTask.MINE || !MineWorks.below(f))) {   // [econ32c] a miner at home too
            BELOW.remove(id);
            return;
        }
        if (!f.isAlive() || f.isPassenger() || f.isSleeping()) return;
        if (MineWorks.carryOn(f)) { BELOW.remove(id); return; }
        BlockPos feet = f.blockPosition();
        // [mine-safety] Or deep in the town's mine with the sky over it (the open top of a pit, a gallery out
        // into a hillside): below ground all the same (MineSafety.below).
        if (!underground(level, feet) && !MineSafety.below(level, f.ownerId(), feet)) {
            BELOW.remove(id);
            SENT.remove(id);
            ON_ITS_WAY.remove(id);
            return;
        }
        // [lost447] On its way somewhere and getting there: under a ledge or through a cave on the walk home it was turned back in mid-stride
        // for "the surface", a hundred and fifty times in a night of a city over a river's cliffs. Two minutes of it at the most.
        long[] way = ON_ITS_WAY.get(id);
        // [lost453] Or travelling out of everybody's sight: it stands where it set out till it is there (FolkNavigation). Half a city's water was fetched
        // from a river under a cliff, and whoever set out from under the ledge was "lost" before it had gone a step: twelve homes dry of an evening.
        boolean going = way != null && !f.getNavigation().isDone() && feet.distSqr(BlockPos.of(way[0])) >= 9
            || f.getNavigation() instanceof FolkNavigation n && n.travelling();
        ON_ITS_WAY.put(id, new long[]{ feet.asLong(), way == null ? 0 : going ? way[1] + 1 : Math.max(0, way[1] - 1) });
        if (going && (way == null || way[1] < 24)) return;
        int looks = BELOW.merge(id, 1, Integer::sum);
        if (looks < 3) return;                           // a few seconds through a cave mouth is not being lost
        BlockPos home = f.villageCentre();
        if (home != null) {
            BlockPos up = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, home);
            if (leadsUp(f, f.getNavigation().createPath(up, 3))) {
                BELOW.put(id, -6);                       // it can walk up: left to it, and not looked at again for a while
                return;
            }
        }
        // [homes79] Home further off than one search goes (a woodcutter's plot a hundred and sixty out): under a ledge or in a gully
        // there it can walk out of, it is not lost, though no way home was found. The open ground a dozen blocks round it, then.
        // [bank420] Nor nearer home, out of the works: a fisher on the river's bank under the cliff the town stands on was sent for the
        // mine's shaft a hundred and forty blocks away, four times in an afternoon.
        if (home == null || !MineWorks.below(f) || Math.max(Math.abs(home.getX() - feet.getX()), Math.abs(home.getZ() - feet.getZ())) > 72) {
            for (net.minecraft.core.Direction d : net.minecraft.core.Direction.Plane.HORIZONTAL) {
                BlockPos out = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, feet.relative(d, 12));
                if (Math.abs(out.getY() - feet.getY()) > 10) continue;
                if (leadsUp(f, f.getNavigation().createPath(out, 2))) {
                    BELOW.put(id, -6);
                    return;
                }
            }
        }
        int sent = SENT.merge(id, 1, Integer::sum);
        if (HandUp.give(level, f, sent)) {                // [work97] sent up again and again from the one hole
            BELOW.remove(id);
            SENT.remove(id);
            return;
        }
        if (sent > 4 && sent % 12 != 0) return;           // tried and failed: once a minute after that
        MineWhy.note(f, "lost underground (sent " + sent + ")");   // [econ32b]
        f.interject(Job.mine(feet.getY(), OUT));         // [mine-safety] now: not behind whatever goal has its legs
        f.brain("lost underground: making for the surface");
    }

    /**
     * [work97] Is this a way it can walk from where it stands? Asked for the way to where it is going already, the game hands back
     * the walk it is on: one that was on its way home when the ground went from under it had "a way home" for as long as it stood
     * in the hole.
     */
    private static boolean leadsUp(VillageFolkEntity f, Path way) {
        if (way == null || !way.canReach()) return false;
        if (way != f.getNavigation().getPath()) return true;
        return !way.isDone() && way.getNextNodePos().distSqr(f.blockPosition()) <= 3 * 3;
    }

    /**
     * [econ32b] In one of the town's buildings (its footprint), or on the square with no rock over its head: not lost. A
     * pocket in the rock under the square is still a hole to be got out of.
     */
    static boolean indoors(ServerLevel level, UUID village, BlockPos heart, BlockPos feet) {
        int[][] g = TownMine.builtGround(village, heart, level.getGameTime());
        for (int i = 0; i < g.length; i++) {
            if (!TownMine.underTheTown(new int[][]{ g[i] }, feet, 0)) continue;
            if (i > 0 || !underground(level, feet)) return true;      // the first is the square round the heart
        }
        return false;
    }

    /** [work97] Does a stair of the mine's run within so many blocks of here? */
    static boolean stairsNear(ServerLevel level, BlockPos at, int r) {
        MineStairs m = of(level);
        for (BlockPos p : BlockPos.betweenClosed(at.offset(-r, -r, -r), at.offset(r, r, r))) if (m.floors.containsKey(p.asLong())) return true;
        return false;
    }

    /** The mine job's word for "get out from down here". */
    public static final String OUT = "out";

    // ------------------------------------------------------------ kept with the world

    public static MineStairs load(CompoundTag tag, HolderLookup.Provider registries) {
        MineStairs m = new MineStairs();
        for (Tag t : tag.getList("Stairs", Tag.TAG_COMPOUND)) {
            CompoundTag one = (CompoundTag) t;
            List<Long> list = new ArrayList<>();
            for (long s : one.getLongArray("Steps")) {
                list.add(s);
                m.floor(s);
            }
            m.stairs.put(one.getLong("Key"), list);
            if (one.contains("Used")) m.used.put(one.getLong("Key"), one.getLong("Used"));   // [mines]
            if (one.hasUUID("Village")) m.owners.put(one.getLong("Key"), one.getUUID("Village"));   // [mine7]
        }
        return m;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag all = new ListTag();
        for (Map.Entry<Long, List<Long>> e : stairs.entrySet()) {
            CompoundTag one = new CompoundTag();
            one.putLong("Key", e.getKey());
            long[] steps = new long[e.getValue().size()];
            for (int i = 0; i < steps.length; i++) steps[i] = e.getValue().get(i);
            one.putLongArray("Steps", steps);
            Long at = used.get(e.getKey());
            if (at != null) one.putLong("Used", at);   // [mines]
            UUID by = owners.get(e.getKey());
            if (by != null) one.putUUID("Village", by);   // [mine7]
            all.add(one);
        }
        tag.put("Stairs", all);
        return tag;
    }

    public static void resetForTests(ServerLevel level) {
        MineStairs m = of(level);
        m.stairs.clear();
        m.floors.clear();
        m.used.clear();   // [mines]
        m.owners.clear(); // [mine7]
        m.setDirty();
        ON_ITS_WAY.clear();
        BELOW.clear();
        SENT.clear();
    }

    /** Tests: the steps of the staircase at this key, head first. */
    public static List<BlockPos> stairsForTests(ServerLevel level, long key) {
        List<BlockPos> out = new ArrayList<>();
        List<Long> list = of(level).stairs.get(key);
        if (list != null) for (long s : list) out.add(BlockPos.of(s));
        return out;
    }

    /** [mine7] Tests: the stairs written out and read back in, as on a save and a load (the world's copy replaced). */
    public static void reloadForTests(ServerLevel level) {
        MineStairs m = of(level);
        CompoundTag tag = m.save(new CompoundTag(), level.registryAccess());
        MineStairs back = load(tag, level.registryAccess());
        level.getDataStorage().set(ID, back);
        cached = back;
        cachedFor = level;
    }

    /** Tests: every staircase's key. */
    public static List<Long> keysForTests(ServerLevel level) {
        return new ArrayList<>(of(level).stairs.keySet());
    }
}
