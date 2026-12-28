package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.McAssistantMod;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.TagParser;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [battle] What a siege broke, and its mending. Every block the wars change (a sapper's mine, a wall brought down into
 * it, a ladder or a tower's platform set against a wall) is written down here with what stood there before, on the books
 * of the town it belongs to (Ledger "war.damage", kept with the world). The siege's own blocks (ladders, platforms) come
 * down when the siege is over. The town's own (its wall, the ground under it) are put back once it is at peace with
 * everybody, by a mason of the town's who walks to the wall and sets them course by course, the lowest first ([siege]
 * WallMasons: nothing is mended out of sight), each paid for out of its stores as a fire's damage is (Rebuilding.pay: the
 * block itself, else what it is made of; short of it, the work waits and says what for). What it cost goes into the
 * town's war books (PastWars).
 */
@EventBusSubscriber(modid = McAssistantMod.MODID)
public final class WarDamage {

    private WarDamage() {}

    /** Blocks put back a round, and how often (ticks). */
    static final int A_ROUND = 3, EVERY = 40;

    /** Damage by town: position to what stood there, in the order it was broken. Saved to the town's books as it changes. */
    private static final Map<UUID, LinkedHashMap<Long, BlockState>> BROKEN = new ConcurrentHashMap<>();
    private static final Map<UUID, Integer> MENDED = new ConcurrentHashMap<>();
    private static volatile boolean loaded;

    public static void resetForTests() {
        BROKEN.clear();
        MENDED.clear();
        loaded = true;
    }

    /** Write down what stands here now, before the wars change it (the first change only: what stood before the war). */
    public static void note(ServerLevel level, UUID town, BlockPos p) {
        load();
        LinkedHashMap<Long, BlockState> m = BROKEN.computeIfAbsent(town, k -> new LinkedHashMap<>());
        m.putIfAbsent(p.asLong(), level.getBlockState(p));
        dirty.add(town);
    }

    /** Change a block for the wars: written down first; only where the wars may (WarSafety). Whether it changed. */
    public static boolean set(ServerLevel level, UUID town, BlockPos p, BlockState st) {
        if (!WarSafety.mayBreak(level, town, p)) return false;
        note(level, town, p);
        return level.setBlock(p, st, 3);
    }

    /** How many of the town's blocks wait to be put back. */
    public static int waiting(UUID town) {
        load();
        Map<Long, BlockState> m = BROKEN.get(town);
        return m == null ? 0 : m.size();
    }

    /** How many the town has put back since the war. */
    public static int mended(UUID town) {
        return MENDED.getOrDefault(town, 0);
    }

    private static final java.util.Set<UUID> dirty = ConcurrentHashMap.newKeySet();

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        if (event.getServer().getTickCount() % EVERY != 0) return;
        com.jrpetty.mcassistant.Guard.run("war damage", () -> {
            load();
            for (UUID t : new ArrayList<>(dirty)) { save(t); dirty.remove(t); }
            // [siege] The mending itself is a mason's, walking to the wall and setting each block: WallMasons.
        });
    }

    /** [siege] Does this block still wait to be put back? */
    public static boolean pending(UUID town, BlockPos p) {
        load();
        Map<Long, BlockState> m = BROKEN.get(town);
        return m != null && m.containsKey(p.asLong());
    }

    /** [siege] The towns with blocks waiting to be put back. */
    public static List<UUID> towns() {
        load();
        List<UUID> out = new ArrayList<>();
        for (Map.Entry<UUID, LinkedHashMap<Long, BlockState>> e : BROKEN.entrySet()) if (!e.getValue().isEmpty()) out.add(e.getKey());
        return out;
    }

    /**
     * [siege] The next block for the town's mason: the lowest course first, along it from where the mason last set one
     * (blocks already standing as they stood struck off as it goes). Null when none waits (that is loaded).
     */
    @javax.annotation.Nullable
    public static BlockPos next(ServerLevel level, UUID town, @javax.annotation.Nullable BlockPos near) {
        load();
        LinkedHashMap<Long, BlockState> m = BROKEN.get(town);
        if (m == null) return null;
        BlockPos best = null;
        double bestScore = Double.MAX_VALUE;
        for (java.util.Iterator<Map.Entry<Long, BlockState>> it = m.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<Long, BlockState> e = it.next();
            BlockPos p = BlockPos.of(e.getKey());
            if (!Arrived.at(level, p)) continue;
            if (level.getBlockState(p).equals(e.getValue())) { it.remove(); dirty.add(town); continue; }
            double score = p.getY() * 10000.0 + (near == null ? 0 : near.distSqr(p));
            if (score < bestScore) { bestScore = score; best = p; }
        }
        return best;
    }

    /**
     * [siege] Put back this one block (the town's mason at it): paid out of the stores, set as it stood, with the dust
     * and the sound. Null when it is back (or nothing waits there); else what the work waits for.
     */
    @javax.annotation.Nullable
    public static String mendAt(ServerLevel level, UUID town, BlockPos p) {
        load();
        LinkedHashMap<Long, BlockState> m = BROKEN.get(town);
        Villages.Village v = Villages.get(town);
        if (m == null || v == null) return null;
        BlockState was = m.get(p.asLong());
        if (was == null) return null;
        BlockState now = level.getBlockState(p);
        if (!now.equals(was)) {
            if (!was.isAir()) {
                String short_ = Rebuilding.pay(level, v, was);
                if (short_ != null) {
                    Ledger.note(v.id(), "war.damage.waits", short_);
                    return short_;
                }
            } else if (!now.isAir()) {
                level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, now), p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5, 8, 0.3, 0.3, 0.3, 0.05);
                level.playSound(null, p, now.getSoundType().getBreakSound(), SoundSource.BLOCKS, 0.8F, 0.9F);
            }
            level.setBlock(p, was, 2 | 16);                                      // as it stood: no neighbour knocks a half-mended door down
            if (!was.isAir()) {
                level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, was), p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5, 6, 0.3, 0.3, 0.3, 0.05);
                level.playSound(null, p, was.getSoundType().getPlaceSound(), SoundSource.BLOCKS, 1.0F, 0.9F);
            }
            MENDED.merge(v.id(), 1, Integer::sum);
        }
        m.remove(p.asLong());
        dirty.add(v.id());
        if (m.isEmpty()) {
            Villages.tell(v.id(), level.getDayTime() / 24000L, "the last of the siege's damage was put right: " + mended(v.id()) + " blocks of wall and ground mended");
            PastWars.mended(v.id(), mended(v.id()));
        }
        return null;
    }

    /** Put back up to {@code most} blocks, lowest first, paid out of the stores. How many. */
    static int mend(ServerLevel level, Villages.Village v, LinkedHashMap<Long, BlockState> m, int most) {
        List<Long> order = new ArrayList<>(m.keySet());
        order.sort((a, b) -> Integer.compare(BlockPos.of(a).getY(), BlockPos.of(b).getY()));
        int n = 0;
        for (Long k : order) {
            if (n >= most) break;
            BlockPos p = BlockPos.of(k);
            if (!Arrived.at(level, p)) continue;
            BlockState was = m.get(k), now = level.getBlockState(p);
            if (now.equals(was)) { m.remove(k); continue; }
            // Stone and earth are the breach's own rubble gathered back up; anything else is paid for out of the stores.
            boolean rubble = was.is(net.minecraft.tags.BlockTags.MINEABLE_WITH_PICKAXE) || was.is(net.minecraft.tags.BlockTags.MINEABLE_WITH_SHOVEL);
            if (!was.isAir() && !rubble) {
                String short_ = Rebuilding.pay(level, v, was);
                if (short_ != null) {
                    Ledger.note(v.id(), "war.damage.waits", short_);
                    continue;
                }
            }
            level.setBlock(p, was, 2 | 16);                                      // as it stood: no neighbour knocks a half-mended door down
            if (!was.isAir()) {
                level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, was), p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5, 6, 0.3, 0.3, 0.3, 0.05);
                level.playSound(null, p, was.getSoundType().getPlaceSound(), SoundSource.BLOCKS, 0.8F, 0.9F);
            }
            m.remove(k);
            MENDED.merge(v.id(), 1, Integer::sum);
            n++;
        }
        if (m.isEmpty() && n > 0) {
            Villages.tell(v.id(), level.getDayTime() / 24000L, "the last of the siege's damage was put right: " + mended(v.id()) + " blocks of wall and ground mended");
            PastWars.mended(v.id(), mended(v.id()));
        }
        dirty.add(v.id());
        return n;
    }

    /** Tests: mend now, as many as there are. */
    public static int mendForTests(ServerLevel level, UUID town) {
        Villages.Village v = Villages.get(town);
        LinkedHashMap<Long, BlockState> m = BROKEN.get(town);
        return v == null || m == null ? 0 : mend(level, v, m, 9999);
    }

    // ------------------------------------------------------------------ kept with the world

    static void save(UUID town) {
        Map<Long, BlockState> m = BROKEN.get(town);
        if (m == null || m.isEmpty()) {
            Ledger.forget(town, "war.damage");
            return;
        }
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<Long, BlockState> e : m.entrySet()) {
            if (sb.length() > 0) sb.append(';');
            sb.append(e.getKey()).append('=').append(NbtUtils.writeBlockState(e.getValue()));
        }
        Ledger.note(town, "war.damage", sb.toString());
    }

    static void load() {
        if (loaded) return;
        loaded = true;
        for (UUID town : Ledger.notedTowns("war.damage")) {
            String s = Ledger.note(town, "war.damage");
            if (s == null || s.isEmpty()) continue;
            LinkedHashMap<Long, BlockState> m = new LinkedHashMap<>();
            for (String one : s.split(";")) {
                int eq = one.indexOf('=');
                if (eq < 0) continue;
                try {
                    CompoundTag t = TagParser.parseTag(one.substring(eq + 1));
                    m.put(Long.parseLong(one.substring(0, eq)), NbtUtils.readBlockState(net.minecraft.core.registries.BuiltInRegistries.BLOCK.asLookup(), t));
                } catch (Exception ignored) {
                    // a block of an older game: left
                }
            }
            if (!m.isEmpty()) BROKEN.put(town, m);
        }
    }
}
