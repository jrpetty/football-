package com.jrpetty.mcassistant.entity.siege;

import com.jrpetty.mcassistant.McAssistantMod;
import com.jrpetty.mcassistant.entity.SiegeTown;
import com.jrpetty.mcassistant.entity.Wars;
import com.jrpetty.mcassistant.village.SiegeSpec;
import it.unimi.dsi.fastutil.longs.Long2FloatOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.UUID;

/**
 * [siege] The wear on the blocks a siege has struck, kept with the world: how much each has taken of what it can take
 * (SiegeSpec.blockHealth). A block half gone shows it: dressed stone cracks (stone bricks to cracked stone bricks, the
 * deepslate and nether bricks and tiles likewise; smooth stone to cobble), and anything else wears the game's own cracks,
 * deeper the more it has taken, shown to everyone near (and shown again before they fade). At all of it the block gives.
 *
 * <p>After the war a town mends its own, where everybody can see it: a cracked stone of a town's is written down as it
 * stood (WarDamage) when it cracks, and the town's mason walks to the wall and sets a whole one back out of the stores
 * (WallMasons), with the breaches and whatever else the war knocked down. Nothing is mended out of sight.
 */
@EventBusSubscriber(modid = McAssistantMod.MODID)
public final class SiegeDamage extends com.jrpetty.mcassistant.SavedBook {

    private static final String ID = "mc_assistant_siege_damage";
    /** The most worn blocks remembered in a level (the oldest forgotten first). */
    static final int MOST = 20_000;
    /** How often the cracks are shown again (they fade on a client after twenty seconds), and how near a player must be. */
    static final int REFRESH = 300, NEAR = 96;
    /** The game's cracks on a town's stone (not cracked through) are pointed up this long after the last shot, once its mason is done. */
    static final long FORGET_AFTER = 6000;

    private final Long2FloatOpenHashMap worn = new Long2FloatOpenHashMap();
    private final Long2IntOpenHashMap block = new Long2IntOpenHashMap();
    private final Long2LongOpenHashMap when = new Long2LongOpenHashMap();

    static SiegeDamage of(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(new SavedData.Factory<>(SiegeDamage::new, SiegeDamage::load, null), ID);
    }

    /** The cracked look of a dressed stone, or null. */
    @Nullable
    static Block cracked(BlockState st) {
        if (st.is(Blocks.STONE_BRICKS)) return Blocks.CRACKED_STONE_BRICKS;
        if (st.is(Blocks.DEEPSLATE_BRICKS)) return Blocks.CRACKED_DEEPSLATE_BRICKS;
        if (st.is(Blocks.DEEPSLATE_TILES)) return Blocks.CRACKED_DEEPSLATE_TILES;
        if (st.is(Blocks.NETHER_BRICKS)) return Blocks.CRACKED_NETHER_BRICKS;
        if (st.is(Blocks.POLISHED_BLACKSTONE_BRICKS)) return Blocks.CRACKED_POLISHED_BLACKSTONE_BRICKS;
        if (st.is(Blocks.STONE) || st.is(Blocks.SMOOTH_STONE)) return Blocks.COBBLESTONE;
        return null;
    }

    /** The whole block a cracked one was (for the mending), or null. */
    @Nullable
    static Block whole(BlockState st) {
        if (st.is(Blocks.CRACKED_STONE_BRICKS)) return Blocks.STONE_BRICKS;
        if (st.is(Blocks.CRACKED_DEEPSLATE_BRICKS)) return Blocks.DEEPSLATE_BRICKS;
        if (st.is(Blocks.CRACKED_DEEPSLATE_TILES)) return Blocks.DEEPSLATE_TILES;
        if (st.is(Blocks.CRACKED_NETHER_BRICKS)) return Blocks.NETHER_BRICKS;
        if (st.is(Blocks.CRACKED_POLISHED_BLACKSTONE_BRICKS)) return Blocks.POLISHED_BLACKSTONE_BRICKS;
        return null;
    }

    /** What this block can take (infinite: it never gives). */
    public static double health(ServerLevel level, BlockPos p, BlockState st) {
        if (st.isAir() || !st.getFluidState().isEmpty() && st.getBlock() instanceof net.minecraft.world.level.block.LiquidBlock) return 0;
        float hard = st.getDestroySpeed(level, p);
        float res = st.getBlock().getExplosionResistance();
        boolean wood = st.is(BlockTags.MINEABLE_WITH_AXE) || st.is(BlockTags.LOGS) || st.is(BlockTags.PLANKS);
        boolean stone = st.is(BlockTags.MINEABLE_WITH_PICKAXE);
        boolean gate = st.getBlock() instanceof DoorBlock || st.getBlock() instanceof FenceGateBlock || st.getBlock() instanceof TrapDoorBlock;
        boolean soft = hard <= 0.6F || st.is(BlockTags.LEAVES) || st.is(BlockTags.WOOL) || st.canBeReplaced();
        if (st.is(Blocks.BEDROCK) || st.is(Blocks.BARRIER) || st.is(Blocks.END_PORTAL_FRAME) || st.hasBlockEntity() && !gate && st.is(Blocks.SPAWNER)) {
            return Double.POSITIVE_INFINITY;
        }
        return SiegeSpec.blockHealth(hard, res, wood, stone, gate, soft);
    }

    /** What this block has taken so far (0 if nothing, or it has changed since). */
    public static float taken(ServerLevel level, BlockPos p) {
        SiegeDamage d = of(level);
        long k = p.asLong();
        if (!d.worn.containsKey(k)) return 0;
        if (d.block.get(k) != Block.getId(level.getBlockState(p))) return 0;
        return d.worn.get(k);
    }

    /**
     * Strike this block for {@code hurt}: true if it gives (the caller breaks it). Short of that, it cracks at half (a
     * dressed stone swaps to its cracked look) and wears the game's cracks for the rest.
     */
    static boolean strike(ServerLevel level, BlockPos p, double hurt) {
        BlockState st = level.getBlockState(p);
        double hp = health(level, p, st);
        if (hurt <= 0 || hp <= 0 || Double.isInfinite(hp)) return false;
        float was = taken(level, p);
        float now = (float) (was + hurt);
        if (now >= hp) {
            forget(level, p);
            return true;
        }
        wearTo(level, p, st, hp, was, now);
        return false;
    }

    /**
     * [walls] Worn down to at least this share of what it can take, never past it, never broken: the cracks a wall's
     * stretch shows as the whole of it wears (WallSections). A dressed stone past half swaps to its cracked look.
     */
    static void settle(ServerLevel level, BlockPos p, double share) {
        BlockState st = level.getBlockState(p);
        double hp = health(level, p, st);
        if (share <= 0 || hp <= 0 || Double.isInfinite(hp)) return;
        float was = taken(level, p);
        float now = (float) Math.min(hp * 0.95, Math.max(was, hp * share));
        if (now <= was) return;
        wearTo(level, p, st, hp, was, now);
    }

    private static void wearTo(ServerLevel level, BlockPos p, BlockState st, double hp, float was, float now) {
        SiegeDamage d = of(level);
        long k = p.asLong();
        if (was < hp * 0.5 && now >= hp * 0.5) {
            Block c = cracked(st);
            if (c != null) {
                // The town's own stone written down as it stood, for its mason to set a whole one back (WallMasons).
                UUID town = WallSections.whose(level, p, null).town();       // the town at war whose wall it is, else its owner
                if (town != null) com.jrpetty.mcassistant.entity.WarDamage.note(level, town, p);
                BlockState to = c.defaultBlockState();
                level.setBlock(p, to, 3);
                st = to;
            }
        }
        d.worn.put(k, now);
        d.block.put(k, Block.getId(st));
        d.when.put(k, level.getGameTime());
        while (d.worn.size() > MOST) {
            long oldest = d.when.long2LongEntrySet().stream().min(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(k);
            d.drop(oldest);
        }
        d.setDirty();
        show(level, p, now / hp);
    }

    /** The block is gone (or mended): its wear and its cracks forgotten. */
    static void forget(ServerLevel level, BlockPos p) {
        SiegeDamage d = of(level);
        if (d.worn.containsKey(p.asLong())) {
            d.drop(p.asLong());
            d.setDirty();
        }
        level.destroyBlockProgress(crackId(p), p, -1);
    }

    private void drop(long k) {
        worn.remove(k);
        block.remove(k);
        when.remove(k);
    }

    /** The cracks' owner for this block (one per block, so each keeps its own). */
    static int crackId(BlockPos p) {
        return 0x5E000000 | (int) (p.asLong() * 2654435761L >>> 40) & 0xFFFFFF;
    }

    static void show(ServerLevel level, BlockPos p, double frac) {
        int stage = (int) Math.min(9, Math.max(0, Math.floor(frac * 10.0)));
        level.destroyBlockProgress(crackId(p), p, stage);
    }

    /** Tests and the aim screen: how many blocks are worn now. */
    public static int count(ServerLevel level) {
        return of(level).worn.size();
    }

    public static void resetForTests(ServerLevel level) {
        SiegeDamage d = of(level);
        d.worn.clear();
        d.block.clear();
        d.when.clear();
        d.setDirty();
    }

    // ------------------------------------------------------------------ shown again, and mended

    @SubscribeEvent
    public static void onLevelTick(LevelTickEvent.Post e) {
        if (!(e.getLevel() instanceof ServerLevel level)) return;
        long now = level.getGameTime();
        if (now % 20 != 7) return;
        SiegeDamage d = level.getDataStorage().get(new SavedData.Factory<>(SiegeDamage::new, SiegeDamage::load, null), ID);
        if (d == null || d.worn.isEmpty()) return;
        com.jrpetty.mcassistant.Guard.run("siege damage", () -> d.keep(level, now));
    }

    private void keep(ServerLevel level, long now) {
        boolean refresh = now % REFRESH < 20;
        for (long k : worn.keySet().toLongArray()) {
            BlockPos p = BlockPos.of(k);
            if (!com.jrpetty.mcassistant.entity.Arrived.at(level, p)) continue;
            BlockState st = level.getBlockState(p);
            if (block.get(k) != Block.getId(st)) {
                // Changed since (broken, or a mason set a whole stone in its place): its wear goes with it.
                drop(k);
                setDirty();
                level.destroyBlockProgress(crackId(p), p, -1);
                continue;
            }
            // A stone the town's mason has been over (WallMasons) and the town at peace a good while: its cracks pointed up.
            if (now - when.get(k) > FORGET_AFTER && !atWar(level, p)) {
                drop(k);
                setDirty();
                level.destroyBlockProgress(crackId(p), p, -1);
                continue;
            }
            if (refresh && near(level, p)) show(level, p, worn.get(k) / Math.max(0.01, health(level, p, st)));
        }
    }

    /** Is the town this block belongs to at war (or is it nobody's)? */
    static boolean atWar(ServerLevel level, BlockPos p) {
        UUID town = SiegeTown.ownerAt(level, p);
        return town == null || !Wars.enemies(town).isEmpty() || com.jrpetty.mcassistant.entity.WarDamage.waiting(town) > 0;
    }

    static boolean near(ServerLevel level, BlockPos p) {
        for (ServerPlayer pl : level.players()) if (pl.blockPosition().closerThan(p, NEAR)) return true;
        return false;
    }

    // ------------------------------------------------------------------ kept with the world

    static SiegeDamage load(CompoundTag t, HolderLookup.Provider registries) {
        SiegeDamage d = new SiegeDamage();
        long[] ks = t.getLongArray("k");
        int[] bs = t.getIntArray("b");
        long[] ws = t.getLongArray("w");
        int[] fs = t.getIntArray("f");
        for (int i = 0; i < ks.length && i < bs.length && i < ws.length && i < fs.length; i++) {
            d.worn.put(ks[i], Float.intBitsToFloat(fs[i]));
            d.block.put(ks[i], bs[i]);
            d.when.put(ks[i], ws[i]);
        }
        return d;
    }

    @Override
    public CompoundTag save(CompoundTag t, HolderLookup.Provider registries) {
        long[] ks = worn.keySet().toLongArray();
        int[] bs = new int[ks.length], fs = new int[ks.length];
        long[] ws = new long[ks.length];
        for (int i = 0; i < ks.length; i++) {
            bs[i] = block.get(ks[i]);
            fs[i] = Float.floatToIntBits(worn.get(ks[i]));
            ws[i] = when.get(ks[i]);
        }
        t.putLongArray("k", ks);
        t.putIntArray("b", bs);
        t.putLongArray("w", ws);
        t.putIntArray("f", fs);
        return t;
    }
}
