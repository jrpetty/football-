package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.McAssistantMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [suspects] Where each player has been lately, cheaply: once a second, its spot and the town it was in, for the last
 * few minutes only. A crime takes what it needs from it at the hour (who was in town, and where: Mystery.stood), so
 * nothing older is kept here; the case keeps its own copy, with the world.
 *
 * <p>Also the few seconds after a player's deed: where it walked (the boot prints it leaves are laid along its real
 * steps, PlayerCases.walked), and a blade rinsed in water (a weapon's blood washed off: the search finds a clean blade).
 */
@EventBusSubscriber(modid = McAssistantMod.MODID)
public final class PlayerTrail {

    private PlayerTrail() {}

    /** A sample: game time, day time, the spot (packed), the world, the town (null: out of town). */
    record Mark(long game, long day, long pos, ResourceKey<Level> dim, @Nullable UUID town) {}

    /** A deed's aftermath being followed: the case, since when, and the steps. */
    static final class Walk {
        final int caseId;
        final long from;
        final List<BlockPos> steps = new ArrayList<>();

        Walk(int caseId, long from) {
            this.caseId = caseId;
            this.from = from;
        }
    }

    /** Samples once a second; three minutes kept (by game time). */
    static final int EVERY = 20;
    static final long KEEP = 3600, WALK = 300;

    static final Map<UUID, Deque<Mark>> TRAILS = new ConcurrentHashMap<>();
    static final Map<UUID, Walk> WALKS = new ConcurrentHashMap<>();

    static void resetForTests() {
        TRAILS.clear();
        WALKS.clear();
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post e) {
        if (e.getServer().getTickCount() % EVERY != 3) return;
        com.jrpetty.mcassistant.Guard.run("the players' trail", () -> {
            for (ServerPlayer p : e.getServer().getPlayerList().getPlayers()) sample(p);
        });
    }

    /** One sample of a player (the round's, and the tests'). */
    static void sample(ServerPlayer p) {
        if (p.isSpectator() || !p.isAlive()) return;
        ServerLevel level = p.serverLevel();
        long game = level.getGameTime();
        UUID town = townAt(level, p.blockPosition());
        Deque<Mark> d = TRAILS.computeIfAbsent(p.getUUID(), k -> new ArrayDeque<>());
        d.addLast(new Mark(game, level.getDayTime(), p.blockPosition().asLong(), level.dimension(), town));
        while (!d.isEmpty() && (game - d.peekFirst().game() > KEEP || d.peekFirst().game() > game)) d.removeFirst();
        Walk w = WALKS.get(p.getUUID());
        if (w != null) {
            BlockPos at = p.blockPosition();
            if (w.steps.isEmpty() || w.steps.get(w.steps.size() - 1).distSqr(at) >= 2) w.steps.add(at.immutable());
            if (game - w.from >= WALK || game < w.from || w.steps.size() > 40) finishWalk(level, p.getUUID());
        }
        rinse(p);
    }

    /** The town a spot is in (within its reach and a little), or null. */
    @Nullable
    static UUID townAt(ServerLevel level, BlockPos at) {
        Villages.Village v = Villages.nearest(level, at, Villages.VILLAGE_RANGE);
        if (v == null || !v.dim().equals(level.dimension())) return null;
        int reach = Villages.townReach(v.id()) + 16;
        return Math.max(Math.abs(at.getX() - v.centre().getX()), Math.abs(at.getZ() - v.centre().getZ())) <= reach ? v.id() : null;
    }

    /** The players in this town at any time since then (game time), now included. */
    static List<UUID> present(ServerLevel level, UUID town, long since) {
        List<UUID> out = new ArrayList<>();
        for (Map.Entry<UUID, Deque<Mark>> e : TRAILS.entrySet()) {
            for (Mark k : e.getValue()) {
                if (k.game() >= since && town.equals(k.town()) && k.dim().equals(level.dimension())) { out.add(e.getKey()); break; }
            }
        }
        for (ServerPlayer p : level.players()) {
            if (!out.contains(p.getUUID()) && !p.isSpectator() && town.equals(townAt(level, p.blockPosition()))) out.add(p.getUUID());
        }
        return out;
    }

    // ------------------------------------------------------------------ the steps after a deed

    /** Follow the next few seconds of this player's steps for this case (its prints are laid along them). */
    static void follow(ServerPlayer p, int caseId) {
        Walk w = new Walk(caseId, p.serverLevel().getGameTime());
        w.steps.add(p.blockPosition().immutable());
        WALKS.put(p.getUUID(), w);
    }

    /** The walk is over (its while is up, or the tests say so): the prints laid. */
    static void finishWalk(ServerLevel level, UUID player) {
        Walk w = WALKS.remove(player);
        if (w == null) return;
        Mystery m = Detective.get(w.caseId);
        if (m != null) PlayerCases.walked(level, m, w.steps);
    }

    /** Tests: one sample of this player now; its walk after a deed finished now. */
    public static void sampleForTests(ServerPlayer p) { sample(p); }

    public static void walkedForTests(ServerLevel level, ServerPlayer p) { finishWalk(level, p.getUUID()); }

    // ------------------------------------------------------------------ a blade washed

    static final String[] RINSED = {
        "You rinse the blade off. It comes up clean enough.",
        "A swill in the water, and the worst of it is gone.",
        "You wash the blade. Nobody's going to see anything on it now.",
        "The water takes it off. The blade looks like any other.",
        "A quick rinse. Clean, or near enough.",
        "You wipe the blade under the water. That's that, then.",
    };

    /** In water with a case's weapon in hand: its blood washed off (no longer the case's mark). */
    static void rinse(ServerPlayer p) {
        if (!p.isInWater()) return;
        ItemStack held = p.getItemInHand(InteractionHand.MAIN_HAND);
        int id = Misdeeds.caseOf(held);
        if (id <= 0) return;
        Mystery m = Detective.get(id);
        if (m == null || !m.isPlayer(p.getUUID()) || !m.kind.violent()) return;
        net.minecraft.nbt.CompoundTag t = held.get(DataComponents.CUSTOM_DATA).copyTag();
        t.remove(Misdeeds.MARK);
        if (t.isEmpty()) held.remove(DataComponents.CUSTOM_DATA);
        else held.set(DataComponents.CUSTOM_DATA, net.minecraft.world.item.component.CustomData.of(t));
        p.displayClientMessage(Component.literal(com.jrpetty.mcassistant.detective.Lines.pick(new java.util.Random(p.tickCount), RINSED))
            .withStyle(net.minecraft.ChatFormatting.GRAY, net.minecraft.ChatFormatting.ITALIC), true);
    }
}
