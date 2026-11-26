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
 * everybody: a few blocks every couple of seconds, the lowest first, each paid for out of its stores as a fire's damage is
 * (Rebuilding.pay: the block itself, else what it is made of; short of it, the work waits and says what for), with the
 * sound and the dust of the mason's work. What it cost goes into the town's war books (PastWars).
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
            for (Map.Entry<UUID, LinkedHashMap<Long, BlockState>> e : BROKEN.entrySet()) {
                if (e.getValue().isEmpty() || !Wars.enemies(e.getKey()).isEmpty()) continue;
                if (SiegeWorks.besieged(e.getKey())) continue;
                Villages.Village v = Villages.get(e.getKey());
                ServerLevel level = v == null ? null : event.getServer().getLevel(v.dim());
                if (level != null) mend(level, v, e.getValue(), A_ROUND);
            }
        });
    }

    /** Put back up to {@code most} blocks, lowest first, paid out of the stores. How many. */
    static int mend(ServerLevel level, Villages.Village v, LinkedHashMap<Long, BlockState> m, int most) {
        List<Long> order = new ArrayList<>(m.keySet());
        order.sort((a, b) -> Integer.compare(BlockPos.of(a).getY(), BlockPos.of(b).getY()));
        int n = 0;
        for (Long k : order) {
            if (n >= most) break;
            BlockPos p = BlockPos.of(k);
            if (!level.isLoaded(p)) continue;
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
