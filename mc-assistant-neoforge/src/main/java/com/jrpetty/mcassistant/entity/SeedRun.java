package com.jrpetty.mcassistant.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [seed454] A farmer with a bare field and nothing to sow in it goes out and cuts the wild grass for seed, as anybody would
 * on their first morning, and asks the folk it meets for a potato or a carrot to put in the ground.
 *
 * <p>A new town of thirty had thirteen farmers, and eleven of them had never had a seed: they cut the grass on their own
 * nine by nine, found two or three in it, and were sent to the woods with the rest. By its third day the stores held
 * eighteen hundred logs and nothing to eat, every pack in town had a couple of potatoes in it, and the fields were bare.
 *
 * <p>Seed comes of cut grass and nothing else: one blade in eight or so, by the game's own loot.
 */
public final class SeedRun {
    private SeedRun() {}

    /** How far out it looks for grass, in chunks; how many blades make a patch worth the walk; how many chunks a look takes in. */
    static final int CHUNKS = 5, PATCH = 5, CHUNKS_A_LOOK = 12;
    /** Seed enough for one trip, the most blades cut on it, and the longest it lasts. */
    static final int ENOUGH = 16, BLADES = 160;
    static final long LONGEST = 5000L, GIVE_UP = 500L;
    /** Ticks between two blades, and between a trip that came to nothing and the next look. */
    static final int STROKE = 7;
    static final long AGAIN = 1200L;
    /** Grass this near the square is the town's own. */
    static final int SQUARE = 20;
    /** How far it will go to bring in a field somebody left. */
    static final double FIELD_WALK = 180.0;
    /** A tenth of a day at it with a handful to show: home with that, so there is daylight left to sow it in. */
    static final long ENOUGH_OF_IT = 2400L;
    /** Seed in hand that makes a trip a good one: no other that day. */
    static final int HANDFUL = 6;
    /** A farmer with seed in its pack and a bare field has the morning to sow it, till this hour, before the town's work may call it. */
    static final int SOWN_BY = 7000;
    /** Out of the town's fields by this hour, to sow what it has by daylight. */
    static final int HOME_BY = 10800;

    private static final List<int[]> SPIRAL = spiral();

    private static final class Run {
        final long since;
        final List<BlockPos> blades = new ArrayList<>();
        long chunk = Long.MIN_VALUE;
        int cut, looked, reaped;
        /** Is it after seed, or only after what is ripe on the fields others have left? */
        final boolean seeds;
        double best = Double.MAX_VALUE;
        long progress, struck;

        Run(long now, boolean seeds) {
            this.since = now;
            this.progress = now;
            this.seeds = seeds;
        }
    }

    private static final Map<UUID, Run> RUNS = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> NEXT = new ConcurrentHashMap<>();
    /** Patches somebody is at, or has cut over, and till when. */
    private static final Map<Long, Long> TAKEN = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> ASKED = new ConcurrentHashMap<>();
    /** Tests: no walking. */
    public static boolean INSTANT = false;

    public static void resetForTests() {
        RUNS.clear();
        NEXT.clear();
        TAKEN.clear();
        ASKED.clear();
        INSTANT = false;
    }

    /** Is it out after seed? Off the leash of its plot then, and not called to the town's work. */
    static boolean out(VillageFolkEntity f) {
        Run r = RUNS.get(f.getUUID());
        if (r == null) return false;
        long now = f.level().getGameTime();
        if (now < r.since || now - r.since > LONGEST + 400L || f.stationTask() != AssistantEntity.StationTask.FARM) {
            RUNS.remove(f.getUUID());
            return false;
        }
        return true;
    }

    /**
     * A farmer of a hungry town with seed in its pack and ground for it, of a morning: to its field first. (Seven of a new town's
     * seventeen farmers went to bed on their first night with the seed they came with still in their packs, a day's levelling done.)
     */
    static boolean sowing(VillageFolkEntity f) {
        return f.stationTask() == AssistantEntity.StationTask.FARM && f.ownerId() != null && f.workZone() != null && !f.isHired()
            && f.onShift() && VillageFolkEntity.shortOfFood(f.ownerId())
            && (Math.floorMod(f.level().getDayTime(), 24000L) < SOWN_BY && f.fieldRoom() && seed(f) >= 3 || LeftFields.ripeWaiting(f));
    }

    /** What a farmer can sow, in its pack or the satchel at its hip. */
    static int seed(VillageFolkEntity f) {
        return f.countCarried(AssistantEntity.FARM_SEEDS) + FieldTools.satchelSeed(f);
    }

    /**
     * A turn of a farmer's day with nothing ripe, nothing to sow and no grass left on its own field: out after some. True
     * while it is at it. {@code bare}: there is ground on its field waiting for seed.
     */
    static boolean work(VillageFolkEntity f, ServerLevel level, boolean bare) {
        Run r = out(f) ? RUNS.get(f.getUUID()) : null;
        long now = level.getGameTime();
        int hour = (int) Math.floorMod(level.getDayTime(), 24000L);
        UUID id = f.ownerId();
        Villages.Village v = id == null ? null : Villages.get(id);
        boolean stop = v == null || f.isHired() || hour > HOME_BY || !Clock.day(level) || Raids.underAlarm(id) || f.isPackFull();
        if (r == null) {
            if (stop || hour > HOME_BY - 1500) return false;
            boolean hungry = VillageFolkEntity.shortOfFood(id);
            bare = bare && seed(f) == 0;
            if (!bare && !hungry) return false;
            if (now < NEXT.getOrDefault(f.getUUID(), 0L) && NEXT.get(f.getUUID()) - now <= 24000L) return false;
            r = new Run(now, bare);
            if (!look(level, v, f, r, now)) {
                NEXT.put(f.getUUID(), now + AGAIN);
                return false;
            }
            RUNS.put(f.getUUID(), r);
            boolean field = ripe(level.getBlockState(r.blades.get(0)));
            if (field) FolkTalk.speak(f, FolkTalk.pick(f.getRandom(),
                "There's a field out there ripe and nobody on it. I'll bring it in.",
                "Somebody's left good wheat standing. It won't stand for long.",
                "That field's nobody's now. The dinner on it's everybody's.",
                "Whoever had that plot has moved on. Their potatoes haven't.",
                "My own's not ready. That one is, and there's nobody at it.",
                "Waste not. I'm off to clear a field someone forgot."));
            else if (f.getRandom().nextInt(3) == 0) FolkTalk.speak(f, FolkTalk.pick(f.getRandom(),
                "A whole field and not a seed to put in it. I'm off to cut some grass.",
                "There's seed in the long grass, if you've the patience. I've nothing else on.",
                "Cutting grass for seed. My old man would be thrilled.",
                "Can't grow bread out of good intentions. Going out for seed.",
                "One blade in eight has a seed in it. I've counted. It was a long day.",
                "Off to rob the meadow. It had it coming.",
                "You can't eat a bare field. Well. You can, but only the once."));
            f.brain(field ? "its own field's not ready: off to bring in one somebody left" : "no seed for its field: out cutting the wild grass for some");
        }
        if (stop || now - r.since > LONGEST || r.seeds && r.reaped == 0 && (seed(f) >= ENOUGH || seed(f) >= HANDFUL && now - r.since > ENOUGH_OF_IT) || r.cut >= BLADES) {
            finish(f, r, now);
            return false;
        }
        r.blades.removeIf(p -> !grass(level.getBlockState(p)) && !ripe(level.getBlockState(p)));
        if (r.blades.isEmpty() && !look(level, v, f, r, now)) {
            finish(f, r, now);
            return false;
        }
        BlockPos at = f.blockPosition(), next = null;
        double near = Double.MAX_VALUE;
        for (BlockPos p : r.blades) {
            double d = p.distSqr(at);
            if (d < near) { near = d; next = p; }
        }
        if (next == null) return true;
        if (near > 3.0 * 3.0) {
            if (INSTANT) {
                f.teleportTo(next.getX() + 0.5, next.getY(), next.getZ() + 0.5);
                return true;
            }
            if (near < r.best - 1.0) {
                r.best = near;
                r.progress = now;
            } else if (now - r.progress > GIVE_UP && !(f.getNavigation() instanceof FolkNavigation n && n.travelling())) {
                r.blades.clear();                                          // no getting to these: the next patch
                r.best = Double.MAX_VALUE;
                r.progress = now;
                return true;
            }
            Incidents.walk(f, next, 1.0D);
            f.brain(ripe(level.getBlockState(next)) ? "off to the field somebody left at " + next.toShortString() : "out after seed: to the long grass at " + next.toShortString());
            return true;
        }
        r.best = Double.MAX_VALUE;
        r.progress = now;
        // As many strokes as there has been time for since the last look (the station's round is every second or so).
        int strokes = INSTANT ? 8 : (int) Math.min(3, Math.max(1, (now - r.struck) / STROKE));
        if (!INSTANT && now - r.struck < STROKE) return true;
        r.struck = now;
        r.blades.sort(Comparator.comparingDouble(p -> p.distSqr(at)));
        for (int i = 0; i < strokes && !r.blades.isEmpty(); i++) {
            BlockPos p = r.blades.get(0);
            if (p.distSqr(at) > 3.5 * 3.5) break;
            r.blades.remove(0);
            f.getLookControl().setLookAt(p.getX() + 0.5, p.getY() + 0.3, p.getZ() + 0.5);
            f.swing(InteractionHand.MAIN_HAND);
            BlockState st = level.getBlockState(p);
            if (!level.destroyBlock(p, true, f)) continue;
            sweep(level, f, p);
            if (!ripe(st)) { r.cut++; continue; }
            r.reaped++;
            sowBack(level, f, p, st);
        }
        f.brain(r.reaped > 0 ? "bringing in a field somebody left: " + r.reaped + " so far" : "cutting wild grass for seed: " + seed(f) + " so far");
        return true;
    }

    static boolean ripe(BlockState st) {
        return st.getBlock() instanceof CropBlock c && c.isMaxAge(st);
    }

    /** One of its own seed back in the ground it has just cut. */
    private static void sowBack(ServerLevel level, VillageFolkEntity f, BlockPos at, BlockState was) {
        net.minecraft.world.item.Item seed = was.is(Blocks.WHEAT) ? Items.WHEAT_SEEDS : was.is(Blocks.POTATOES) ? Items.POTATO
            : was.is(Blocks.CARROTS) ? Items.CARROT : was.is(Blocks.BEETROOTS) ? Items.BEETROOT_SEEDS : null;
        if (seed == null || !level.getBlockState(at.below()).is(Blocks.FARMLAND) || !level.getBlockState(at).isAir()) return;
        if (f.removeMatching(s -> s.is(seed), 1) == 1) level.setBlockAndUpdate(at, was.getBlock().defaultBlockState());
    }

    private static void finish(VillageFolkEntity f, Run r, long now) {
        RUNS.remove(f.getUUID());
        if (r.reaped > 0) {
            NEXT.put(f.getUUID(), now + 400L);
            f.brain("brought in " + r.reaped + " ripe crops off a field somebody left");
            return;
        }
        int got = seed(f);
        // A good handful is the day's: the rest of it is for sowing, and for whatever else the town wants done.
        NEXT.put(f.getUUID(), now + (got >= HANDFUL ? 24000L - Math.floorMod(f.level().getDayTime(), 24000L) : got > 0 ? 400L : AGAIN));
        f.brain(got > 0 ? "back to its field with " + got + " seed, out of " + r.cut + " blades of grass"
            : "no seed in the grass today, " + r.cut + " blades of it");
    }

    private static void sweep(ServerLevel level, VillageFolkEntity f, BlockPos at) {
        for (ItemEntity drop : level.getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(1.5),
                d -> d.isAlive() && (AssistantEntity.FARM_SEEDS.test(d.getItem()) || crop(d.getItem())))) {
            ItemStack lot = drop.getItem().copy(), left = f.insertItem(drop.getItem());
            if (!lot.is(Items.WHEAT_SEEDS)) Economy.gathered(f, lot, lot.getCount() - left.getCount());
            if (left.isEmpty()) drop.discard();
            else drop.setItem(left);
        }
    }

    private static boolean crop(ItemStack s) {
        return s.is(Items.WHEAT) || s.is(Items.BEETROOT) || s.is(Items.POISONOUS_POTATO);
    }

    static boolean grass(BlockState st) {
        return st.is(Blocks.SHORT_GRASS) || st.is(Blocks.TALL_GRASS) || st.is(Blocks.FERN) || st.is(Blocks.LARGE_FERN);
    }

    /** The nearest patch of wild grass nobody is at, that the town can walk to. False with none found yet or none to be had. */
    private static boolean look(ServerLevel level, Villages.Village v, VillageFolkEntity f, Run r, long now) {
        // [left454] What is ripe on a field somebody left, first: it is dinner, and seed besides.
        List<BlockPos> ripe = r.cut > 0 ? List.of() : LeftFields.ripe(level, v.id(), f.blockPosition(), FIELD_WALK);
        if (!ripe.isEmpty() && TAKEN.getOrDefault(ripe.get(0).asLong(), 0L) < now) {
            TAKEN.put(ripe.get(0).asLong(), now + 1200L);
            r.blades.clear();
            r.blades.addAll(ripe);
            r.best = Double.MAX_VALUE;
            r.progress = now;
            return true;
        }
        if (!r.seeds || r.reaped > 0) return false;
        int cx = f.getBlockX() >> 4, cz = f.getBlockZ() >> 4;
        Reach walk = Reach.last(v.id());
        TAKEN.values().removeIf(t -> t < now || t - now > 24000L);
        for (int i = 0; i < SPIRAL.size(); i++) {
            int[] o = SPIRAL.get(i);
            LevelChunk c = level.getChunkSource().getChunkNow(cx + o[0], cz + o[1]);
            if (c == null || TAKEN.containsKey(c.getPos().toLong())) continue;
            List<BlockPos> found = patch(level, c, v, walk);
            if (found.size() < PATCH) {
                if (!found.isEmpty() || i > CHUNKS_A_LOOK) TAKEN.put(c.getPos().toLong(), now + 6000L);   // not worth another look for a while
                if (i > r.looked + CHUNKS_A_LOOK * 4) break;
                continue;
            }
            TAKEN.put(c.getPos().toLong(), now + 12000L);
            r.blades.clear();
            r.blades.addAll(found);
            r.best = Double.MAX_VALUE;
            r.progress = now;
            return true;
        }
        return false;
    }

    private static List<BlockPos> patch(ServerLevel level, LevelChunk c, Villages.Village v, @Nullable Reach walk) {
        List<BlockPos> out = new ArrayList<>();
        int x0 = c.getPos().getMinBlockX(), z0 = c.getPos().getMinBlockZ();
        if (walk != null && walk.covers(x0 + 8, z0 + 8) && !walk.reaches(x0 + 8, z0 + 8, 8)) return out;
        for (int x = x0; x < x0 + 16; x++) {
            for (int z = z0; z < z0 + 16; z++) {
                if (Math.abs(x - v.centre().getX()) <= SQUARE && Math.abs(z - v.centre().getZ()) <= SQUARE) continue;
                BlockPos p = new BlockPos(x, c.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x & 15, z & 15) + 1, z);
                if (!grass(c.getBlockState(p))) continue;
                if (walk != null && walk.covers(x, z) && !walk.reaches(x, z, 1)) continue;
                out.add(p);
            }
        }
        if (out.size() >= PATCH) {
            // A garden's or a green's grass is somebody's; and so is what a player put down.
            out.removeIf(p -> TownBlocks.buildingAt(level, v, p) != null || PlayerBlocks.placed(level, p));
        }
        return out;
    }

    /**
     * A farmer with nothing to sow asks the folk beside it for what they have in their packs: a potato or a carrot in the
     * ground is three by the week's end, and in the pot it is half a dinner. Nobody gives its last bite.
     */
    static void askRound(VillageFolkEntity f, ServerLevel level) {
        if (f.stationTask() != AssistantEntity.StationTask.FARM || f.ownerId() == null || f.isSleeping() || f.isHired() || seed(f) >= 4) return;
        long now = level.getGameTime();
        Long last = ASKED.get(f.getUUID());
        if (last != null && now >= last && now - last < 400L) return;
        ASKED.put(f.getUUID(), now);
        for (VillageFolkEntity o : level.getEntitiesOfClass(VillageFolkEntity.class, f.getBoundingBox().inflate(9.0),
                x -> x != f && x.isAlive() && !x.isBaby() && !x.isHired() && f.ownerId().equals(x.ownerId())
                    && x.stationTask() != AssistantEntity.StationTask.FARM)) {
            int roots = o.countCarried(SeedRun::root), other = o.countMatching(s -> s.get(net.minecraft.core.component.DataComponents.FOOD) != null) - roots;
            int spare = Math.min(4, other > 0 ? roots : roots - 1);
            if (spare <= 0) continue;
            int got = 0;
            for (net.minecraft.world.item.Item kind : new net.minecraft.world.item.Item[]{ Items.POTATO, Items.CARROT }) {
                int n = o.removeMatching(s -> s.is(kind), spare - got);
                if (n <= 0) continue;
                ItemStack left = f.insertItem(kind.getDefaultInstance().copyWithCount(n));
                if (!left.isEmpty()) o.insertItem(left);
                got += n - left.getCount();
                if (got >= spare) break;
            }
            if (got <= 0) continue;
            o.swing(InteractionHand.MAIN_HAND);
            f.brain("asked " + o.displayNameCap() + " for something to sow: " + got + " out of its pack");
            FolkTalk.speak(f, FolkTalk.pick(f.getRandom(),
                "Don't eat that. Give it here. It's going in the ground.",
                "That's not dinner, that's next week's dinner. Hand it over.",
                "I'll swap you that potato for three later. I'm good for it.",
                "Half the field's bare and you're walking about with my seed in your pocket.",
                "One for the pot, or one for the ground. The ground pays better.",
                "I'll have that off you. You'll thank me when there's soup."));
            return;
        }
    }

    private static boolean root(ItemStack s) {
        return s.is(Items.POTATO) || s.is(Items.CARROT);
    }

    /** Tests: a farmer's turn. */
    public static boolean workForTests(VillageFolkEntity f, ServerLevel level) { return work(f, level, true); }
    public static void askForTests(VillageFolkEntity f, ServerLevel level) { ASKED.remove(f.getUUID()); askRound(f, level); }
    public static int seedForTests(VillageFolkEntity f) { return seed(f); }
    public static boolean outForTests(VillageFolkEntity f) { return out(f); }

    private static List<int[]> spiral() {
        List<int[]> out = new ArrayList<>();
        for (int dx = -CHUNKS; dx <= CHUNKS; dx++) for (int dz = -CHUNKS; dz <= CHUNKS; dz++) out.add(new int[]{ dx, dz });
        out.sort(Comparator.comparingInt(o -> o[0] * o[0] + o[1] * o[1]));
        return List.copyOf(out);
    }
}
