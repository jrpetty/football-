package com.jrpetty.mcassistant.entity;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import javax.annotation.Nullable;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import com.jrpetty.mcassistant.Guard;
import com.jrpetty.mcassistant.McAssistantMod;

/**
 * [fell114] What a player dropped when they died near a town, gathered up by somebody there and brought back to them.
 * <ul>
 * <li><b>Who goes.</b> A guard on duty, for anybody the town has nothing against; else somebody who thinks well of them: in its own time if it
 *     likes them, away from its work if it counts them a friend. The nearest and fondest of those who can get there. With a monster by the
 *     heap, a guard or nobody till it is gone. Nobody goes if the player is already back there.</li>
 * <li><b>What it does.</b> It gathers every stack that is theirs within a few steps of where they fell, in a bundle of its own (never its pack:
 *     nothing of it is banked, eaten, sold or worn), and takes it to them wherever they are about the town. What they wore they are wearing
 *     again, the rest is in their pack, or at their feet if it is full.</li>
 * <li><b>If they are not about</b>, it keeps the bundle by it and brings it when they are; after half a day, to the town's Lost and Found if it
 *     has one. The bundle is saved with the folk, and falls where it does if it dies.</li>
 * </ul>
 * A player who has died is told who has gone for their things. Asked after their things, whoever has them hands them over.
 */
@EventBusSubscriber(modid = McAssistantMod.MODID)
public final class WhatFell {

    private WhatFell() {}

    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();

    /** How well it must think of them to go in its own time, and to leave its work for it. */
    static final int LIKES = 10, FRIEND = 20;
    /** How far anybody goes for it, from a town how far off, and how far from the spot things lie. */
    static final int REACH = 110, NEAR_TOWN = 170, ROUND = 14;
    /** Things lie five minutes: later than this nobody sets out. */
    static final long LASTS = 5000L;
    /** The player this near the spot is seeing to it themselves. */
    static final double THERE = 20.0;
    /** The longest anybody is about gathering, or walking after the player at one go; and how long it lets it be then. */
    static final long LONGEST = 3600L, REST = 1200L;
    /** Kept this long with its owner nowhere about: to the Lost and Found. */
    static final long KEEPS = 12000L;
    /** The bundle, in what is saved with the folk. */
    private static final String KEPT = "mca_fell";

    /** A death near a town, and what lies where it was. */
    private static final class Loss {
        final UUID player, village;
        final String name;
        final ResourceKey<Level> dim;
        final BlockPos at;
        final long since;
        @Nullable UUID taker;
        boolean told;

        Loss(UUID player, String name, UUID village, ResourceKey<Level> dim, BlockPos at, long since) {
            this.player = player;
            this.name = name;
            this.village = village;
            this.dim = dim;
            this.at = at;
            this.since = since;
        }
    }

    /** One on its way there, or gathering. */
    private static final class Fetch {
        final Loss loss;
        final long begun;
        final Set<Integer> left = new HashSet<>();
        int to = -1, walked = -1000;
        long nearer;
        double best = Double.MAX_VALUE;

        Fetch(Loss loss, long now) {
            this.loss = loss;
            this.begun = this.nearer = now;
        }
    }

    /** One walking after the player with their things. */
    private static final class Bring {
        long begun, rest;
        int walked = -1000;
    }

    private static final List<Loss> LOSSES = new CopyOnWriteArrayList<>();
    private static final Map<UUID, Fetch> FETCH = new ConcurrentHashMap<>();
    private static final Map<UUID, Bring> BRING = new ConcurrentHashMap<>();
    /** When each was last about it (its own day waits while it is). */
    private static final Map<UUID, Integer> HELD = new ConcurrentHashMap<>();

    public static void resetForTests() {
        LOSSES.clear();
        FETCH.clear();
        BRING.clear();
        HELD.clear();
    }

    @SubscribeEvent
    public static void onStopped(net.neoforged.neoforge.event.server.ServerStoppedEvent e) {
        resetForTests();
    }

    // ------------------------------------------------------------------ a death

    /** (After whatever else has a say in it: a body that holds its things has cancelled this.) */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDrops(LivingDropsEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || e.getDrops().isEmpty()) return;
        Guard.run("what a player dropped", () -> {
            Villages.Village v = Villages.nearest(p.serverLevel(), p.blockPosition(), NEAR_TOWN);
            if (v == null) return;
            // (An assistant of their own near by sees to it: GraveWatch.)
            for (AssistantEntity own : AssistantEntity.allFor(p.getUUID())) if (own.level() == p.level() && own.distanceToSqr(p) < 128.0 * 128.0) return;
            LOSSES.add(new Loss(p.getUUID(), p.getName().getString(), v.id(), p.serverLevel().dimension(), p.blockPosition().immutable(), p.serverLevel().getGameTime()));
            LOG.info("[MCA-FELL] {} died at {}, by {}: {} stacks lying", p.getName().getString(), p.blockPosition().toShortString(), Villages.name(v.id()), e.getDrops().size());
        });
    }

    /** Back on their feet: who has gone for their things. */
    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent e) {
        if (e.isEndConquered() || !(e.getEntity() instanceof ServerPlayer p)) return;
        for (Loss l : LOSSES) if (l.player.equals(p.getUUID()) && l.taker != null) tell(p, l);
    }

    private static void tell(ServerPlayer p, Loss l) {
        if (l.told || !(p.serverLevel().getServer().getLevel(l.dim) instanceof ServerLevel level) || !(level.getEntity(l.taker) instanceof VillageFolkEntity f)) return;
        l.told = true;
        p.sendSystemMessage(Component.literal(f.displayNameCap() + " has gone for what you dropped, and will bring it to you.").withStyle(ChatFormatting.YELLOW));
    }

    /** The folk with somebody's things has died: they fall where it did, still whose they were, and somebody may come for them. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onFolkDeath(LivingDeathEvent e) {
        if (e.isCanceled() || !(e.getEntity() instanceof VillageFolkEntity f) || !(f.level() instanceof ServerLevel level) || !has(f)) return;
        Guard.run("a dead folk's bundle", () -> {
            CompoundTag k = f.getPersistentData().getCompound(KEPT);
            UUID who = k.getUUID("Who");
            for (ItemStack s : unpack(level, k)) put(level, f.blockPosition(), s, who);
            f.getPersistentData().remove(KEPT);
            if (f.ownerId() != null) LOSSES.add(new Loss(who, k.getString("Name"), f.ownerId(), level.dimension(), f.blockPosition().immutable(), level.getGameTime()));
        });
    }

    /** Set down on the ground, written with whose it is. */
    private static void put(ServerLevel level, BlockPos at, ItemStack s, UUID who) {
        ItemEntity it = new ItemEntity(level, at.getX() + 0.5, at.getY() + 0.3, at.getZ() + 0.5, s);
        it.addTag(Sweepers.PLAYERS);
        it.addTag(PlayerServices.OWNER_TAG + who);
        level.addFreshEntity(it);
    }

    // ------------------------------------------------------------------ who goes

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post e) {
        MinecraftServer server = e.getServer();
        if (LOSSES.isEmpty() || server.getTickCount() % 20 != 13) return;
        for (Loss l : LOSSES) Guard.run("what a player dropped", () -> look(server, l));
    }

    private static void look(MinecraftServer server, Loss l) {
        ServerLevel level = server.getLevel(l.dim);
        Villages.Village v = Villages.get(l.village);
        long now = level == null ? 0 : level.getGameTime();
        if (level == null || v == null || now < l.since) {
            LOSSES.remove(l);
            return;
        }
        if (!Arrived.here(level, l.at)) return;                                  // out of the world, and nothing there ages
        if (l.taker != null) {
            Fetch x = FETCH.get(l.taker);
            if (x != null && x.loss == l && level.getEntity(l.taker) instanceof VillageFolkEntity f && f.isAlive()) return;
            l.taker = null;
        }
        if (now - l.since < 40) return;
        if (now - l.since > LASTS || lying(level, l, Set.of()).isEmpty()) {
            LOSSES.remove(l);
            return;
        }
        if (back(level, l) != null) return;
        VillageFolkEntity f = who(level, v, l);
        if (f == null) return;
        l.taker = f.getUUID();
        FETCH.put(f.getUUID(), new Fetch(l, now));
        if (f.peekJob() != null) f.clearQueue();
        f.getNavigation().stop();
        RandomSource r = f.getRandom();
        FolkTalk.speak(f, f.stationTask() == AssistantEntity.StationTask.GUARD
            ? FolkTalk.pick(r, "Man down. I'll see to their things.", "Stand back, all of you. That's " + l.name + "'s.", "I'll go. Nobody touches anything till I've been.",
                l.name + " again. I'll fetch it.", "Right. Everything accounted for, before it walks off.", "I've got this. Somebody mind the gate.")
            : FolkTalk.pick(r, "That was " + l.name + ". I'll go and get their things.", "Somebody should fetch " + l.name + "'s things. Me, then.", "I'm not leaving it all lying there.",
                "Hold this. No, never mind. I'll be back.", l.name + "'s things are all over the ground. I'm going.", "They'll want that back. I would."));
        f.brain("off to fetch what " + l.name + " dropped, at " + l.at.toShortString());
        LOG.info("[MCA-FELL] {} goes for {}'s things at {}, {} blocks off", f.displayNameCap(), l.name, l.at.toShortString(), Math.round(Math.sqrt(l.at.distSqr(f.blockPosition()))));
        if (level.getPlayerByUUID(l.player) instanceof ServerPlayer p && p.isAlive()) tell(p, l);
    }

    /** The player, if they are back where it lies. */
    @Nullable
    private static ServerPlayer back(ServerLevel level, Loss l) {
        return level.getPlayerByUUID(l.player) instanceof ServerPlayer p && p.isAlive() && !p.isSpectator() && p.blockPosition().closerThan(l.at, THERE) ? p : null;
    }

    /** What lies there of theirs. */
    private static List<ItemEntity> lying(ServerLevel level, Loss l, Set<Integer> but) {
        return level.getEntitiesOfClass(ItemEntity.class, new AABB(l.at).inflate(ROUND, 10.0, ROUND),
            e -> e.isAlive() && !e.getItem().isEmpty() && !but.contains(e.getId()) && Sweepers.playersOwn(e) && l.player.equals(PlayerServices.ownerOf(e)));
    }

    @Nullable
    private static VillageFolkEntity who(ServerLevel level, Villages.Village v, Loss l) {
        boolean danger = !level.getEntitiesOfClass(Monster.class, new AABB(l.at).inflate(10.0, 5.0, 10.0), Monster::isAlive).isEmpty();
        Reach walk = Reach.last(v.id());
        boolean off = walk != null && !walk.reaches(l.at, 4);
        boolean deep = l.at.getY() < v.centre().getY() - 14;
        VillageFolkEntity best = null;
        double least = Double.MAX_VALUE;
        for (AssistantEntity a : Villages.folkOf(v.id())) {
            if (!(a instanceof VillageFolkEntity f) || !able(f, level)) continue;
            double d = Math.sqrt(l.at.distSqr(f.blockPosition()));
            if (d > REACH) continue;
            int likes = f.persona().affinity(l.player);
            boolean own = f.offWorkNow(), guard = f.stationTask() == AssistantEntity.StationTask.GUARD && !own;
            if (guard ? likes < 0 : likes < (own ? LIKES : FRIEND) || danger) continue;
            // Down a mine, or somewhere the town has no way to on foot: one who is down there, or close by, or nobody.
            if (deep && f.stationTask() != AssistantEntity.StationTask.MINE && d > 40.0 || off && d > 48.0) continue;
            double s = d - likes * 0.5 + (own || guard ? 0.0 : 15.0);
            if (s < least) {
                least = s;
                best = f;
            }
        }
        return best;
    }

    private static boolean able(VillageFolkEntity f, ServerLevel level) {
        return f.isAlive() && f.level() == level && !f.isBaby() && !f.isShowcase() && !f.isHired() && !f.isSleeping() && f.getTarget() == null && !f.calledAway()
            && !Raids.underAlarm(f.ownerId()) && f.talkPartner() == null && f.companionPlayer() == null && f.guidePlayer() == null && f.trip() == null && f.expedition() == null
            && !Families.busy(f) && !f.health().ill() && !FETCH.containsKey(f.getUUID()) && !has(f);
    }

    // ------------------------------------------------------------------ there, and back

    /** Has it somebody's things by it? */
    static boolean has(VillageFolkEntity f) {
        return f.getPersistentData().contains(KEPT, Tag.TAG_COMPOUND);
    }

    /** Between its looks: still about it? (VillageFolkEntity.calledAway) */
    public static boolean busy(VillageFolkEntity f) {
        Integer t = HELD.get(f.getUUID());
        return t != null && f.tickCount >= t && f.tickCount - t <= 8;
    }

    /** From the folk's tick, one in four: gathering what somebody dropped, or taking it to them. True while it is. */
    public static boolean hold(VillageFolkEntity f, ServerLevel level) {
        Fetch x = FETCH.get(f.getUUID());
        boolean it = x != null ? gather(level, f, x) : has(f) && bring(level, f);
        if (it) {
            HELD.put(f.getUUID(), f.tickCount);
            f.lastLeisureTick = f.tickCount;
        } else {
            HELD.remove(f.getUUID());
        }
        return it;
    }

    private static boolean gather(ServerLevel level, VillageFolkEntity f, Fetch x) {
        long now = level.getGameTime();
        Loss l = x.loss;
        if (!f.isAlive() || f.isSleeping() || f.ownerId() == null || Raids.underAlarm(f.ownerId()) || Health.laidUp(f) || now - x.begun > LONGEST || now < x.begun) {
            done(f, x, "called away, or it took too long");
            return false;
        }
        if (f.getTarget() != null) return false;                                 // something to see to first
        ServerPlayer p = back(level, l);
        if (p != null) {
            done(f, x, null);
            if (!has(f) && f.distanceToSqr(p) < 30 * 30) {
                FolkTalk.speak(f, FolkTalk.pick(f.getRandom(), "You're quick. I was coming for that.", "Oh, you're up. It's all there. I didn't look.", "There you are. I'd have got it for you.",
                    "I was on my way for those. You look better than I expected.", "All yours. I'll go back to what I was doing.", "I ran, you know. Nobody ever sees me run."));
            }
            return has(f);
        }
        List<ItemEntity> lie = lying(level, l, x.left);
        if (lie.isEmpty()) {
            done(f, x, null);
            LOSSES.remove(l);
            return has(f);
        }
        lie.sort(Comparator.comparingDouble(e -> e.distanceToSqr(f)));
        ItemEntity near = lie.get(0);
        f.hobbyNow = "gathering up what " + l.name + " dropped";
        if (within(f, near)) {
            f.getNavigation().stop();
            f.getLookControl().setLookAt(near.getX(), near.getY(), near.getZ());
            f.swing(InteractionHand.MAIN_HAND);
            int n = 0;
            for (ItemEntity e : lie) {
                if (!within(f, e) || ++n > 6) continue;                          // an armful at a time
                keep(level, f, l, e.getItem());
                f.take(e, e.getItem().getCount());
                e.discard();
            }
            level.playSound(null, f.blockPosition(), SoundEvents.ITEM_PICKUP, SoundSource.NEUTRAL, 0.3F, 0.9F + f.getRandom().nextFloat() * 0.3F);
            x.to = -1;
            return true;
        }
        if (x.to != near.getId()) {
            x.to = near.getId();
            x.best = Double.MAX_VALUE;
            x.nearer = now;
        }
        double d = f.distanceTo(near);
        if (d < x.best - 0.75) {
            x.best = d;
            x.nearer = now;
        } else if (now - x.nearer > 400L) {
            x.left.add(near.getId());                                            // no way to that one
            return true;
        }
        if (f.getNavigation().isDone() || f.tickCount - x.walked > 40 || f.tickCount < x.walked) {
            f.walkTo(near.blockPosition(), 1.1D);
            x.walked = f.tickCount;
        }
        return true;
    }

    private static boolean within(VillageFolkEntity f, ItemEntity e) {
        double dx = e.getX() - f.getX(), dz = e.getZ() - f.getZ();
        return dx * dx + dz * dz < 2.6 * 2.6 && Math.abs(e.getY() - f.getY()) < 3.0;
    }

    private static void done(VillageFolkEntity f, Fetch x, @Nullable String why) {
        FETCH.remove(f.getUUID(), x);
        x.loss.taker = null;
        if (why != null) LOG.info("[MCA-FELL] {} let {}'s things be: {}", f.displayNameCap(), x.loss.name, why);
    }

    /** One stack into the bundle. */
    private static void keep(ServerLevel level, VillageFolkEntity f, Loss l, ItemStack s) {
        CompoundTag k = f.getPersistentData().getCompound(KEPT);
        if (!k.hasUUID("Who")) {
            k.putUUID("Who", l.player);
            k.putString("Name", l.name);
            k.putLong("Since", level.getGameTime());
        }
        ListTag lots = k.getList("Lots", Tag.TAG_COMPOUND);
        lots.add(s.save(level.registryAccess()));
        k.put("Lots", lots);
        f.getPersistentData().put(KEPT, k);
    }

    private static List<ItemStack> unpack(ServerLevel level, CompoundTag k) {
        List<ItemStack> out = new ArrayList<>();
        for (Tag t : k.getList("Lots", Tag.TAG_COMPOUND)) {
            ItemStack s = ItemStack.parse(level.registryAccess(), t).orElse(ItemStack.EMPTY);
            if (!s.isEmpty()) out.add(s);
        }
        return out;
    }

    private static boolean bring(ServerLevel level, VillageFolkEntity f) {
        if (!f.isAlive() || f.isSleeping() || f.getTarget() != null || Raids.underAlarm(f.ownerId()) || Health.laidUp(f)) return false;
        CompoundTag k = f.getPersistentData().getCompound(KEPT);
        String name = k.getString("Name");
        long now = level.getGameTime();
        Bring b = BRING.computeIfAbsent(f.getUUID(), id -> new Bring());
        if (now < b.rest && b.rest - now <= REST) return false;
        ServerPlayer p = level.getPlayerByUUID(k.getUUID("Who")) instanceof ServerPlayer one && one.isAlive() && !one.isSpectator() ? one : null;
        BlockPos to = null;
        if (p != null && p.distanceToSqr(f) < 200.0 * 200.0) {
            if (p.distanceToSqr(f) < 3.4 * 3.4) {
                hand(level, f, p, true);
                return true;
            }
            to = p.blockPosition();
        } else if (f.ownerId() != null && (now - k.getLong("Since") > KEEPS || now < k.getLong("Since"))) {
            // They are nowhere about: where the town keeps what is lost.
            Villages.Village v = Villages.get(f.ownerId());
            to = v == null || !PlayerServices.lostAndFoundOpen(level, v) ? null : PlayerServices.setUpLostAndFound(level, v, f);
            if (to == null) {
                b.rest = now + REST;
                return false;
            }
            if (to.closerThan(f.blockPosition(), 3.4)) {
                List<ItemStack> lots = new ArrayList<>();
                for (ItemStack s : unpack(level, k)) lots.add(PlayerServices.markLost(level, s, k.getUUID("Who")));
                over(f);
                f.swing(InteractionHand.MAIN_HAND);
                int in = PlayerServices.intoLostAndFound(level, v.id(), f, lots);
                LOG.info("[MCA-FELL] {} put {}'s things in the Lost and Found: {}", f.displayNameCap(), name, in);
                return true;
            }
        }
        if (to == null) {
            b.begun = 0;
            return false;
        }
        if (b.begun == 0 || now < b.begun) b.begun = now;
        if (now - b.begun > LONGEST) {                                           // it cannot get to them just now: a while about its own day, and then again
            b.begun = 0;
            b.rest = now + REST;
            return false;
        }
        f.hobbyNow = "taking " + name + "'s things back to them";
        if (f.getNavigation().isDone() || f.tickCount - b.walked > 40 || f.tickCount < b.walked) {
            f.walkTo(to, 1.1D);
            b.walked = f.tickCount;
        }
        return true;
    }

    private static void over(VillageFolkEntity f) {
        f.getPersistentData().remove(KEPT);
        BRING.remove(f.getUUID());
    }

    /** Into their hands: worn where it is a thing to wear and nothing is worn there, the rest in the pack, what will not go in at their feet. */
    static String hand(ServerLevel level, VillageFolkEntity f, ServerPlayer p, boolean aloud) {
        List<ItemStack> lots = unpack(level, f.getPersistentData().getCompound(KEPT));
        over(f);
        List<ItemStack> had = new ArrayList<>();
        for (ItemStack s : lots) had.add(s.copy());
        f.getNavigation().stop();
        f.getLookControl().setLookAt(p, 30.0F, 30.0F);
        f.swing(InteractionHand.MAIN_HAND);
        int feet = 0;
        for (ItemStack s : lots) {
            EquipmentSlot slot = p.getEquipmentSlotForItem(s);
            if (slot.isArmor() && s.getCount() == 1 && p.getItemBySlot(slot).isEmpty()) {
                p.setItemSlot(slot, s);
                continue;
            }
            if (!p.getInventory().add(s) || !s.isEmpty()) {
                if (s.isEmpty()) continue;
                put(level, p.blockPosition(), s, p.getUUID());
                feet++;
            }
        }
        level.playSound(null, p.blockPosition(), SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.5F, 1.0F);
        String real = p.getName().getString();
        long day = level.getDayTime() / 24000L;
        f.persona().feelFor(p.getUUID(), real, 4);
        f.persona().remember(day, "I gathered up " + real + "'s things when they fell, and took them back", 5);
        LifeLog.note(f, day, "Gathered up what " + real + " dropped, and took it back to them", null);
        if (f.ownerId() != null) Standing.stir(f.ownerId(), p.getUUID());
        level.sendParticles(net.minecraft.core.particles.ParticleTypes.HAPPY_VILLAGER, f.getX(), f.getEyeY() + 0.4, f.getZ(), 4, 0.4, 0.3, 0.4, 0.0);
        p.sendSystemMessage(Component.literal(f.displayNameCap() + " gave you back what you dropped: " + Storekeeping.list(had) + "."
            + (feet > 0 ? " What you had no room for is at your feet." : "")).withStyle(ChatFormatting.YELLOW));
        LOG.info("[MCA-FELL] {} gave {} back {} stacks", f.displayNameCap(), real, had.size());
        String said = remark(f, Belonging.first(p), had);
        if (aloud) FolkTalk.speak(f, said);
        return said;
    }

    /** What it makes of what they carry about with them. */
    private static String remark(VillageFolkEntity f, String you, List<ItemStack> had) {
        RandomSource r = f.getRandom();
        int gems = 0, rubble = 0, bread = 0;
        for (ItemStack s : had) {
            if (s.is(Items.DIAMOND) || s.is(Items.EMERALD) || s.is(Items.NETHERITE_INGOT)) gems += s.getCount();
            if (s.is(Items.COBBLESTONE) || s.is(Items.DIRT) || s.is(Items.COBBLED_DEEPSLATE) || s.is(Items.GRAVEL)) rubble += s.getCount();
            if (s.is(Items.ROTTEN_FLESH)) bread += s.getCount();
        }
        if (gems > 0 && r.nextBoolean()) {
            return FolkTalk.pick(r, "The gems are all there. I counted them twice, so nobody could say I hadn't.", "You walk about with this on you, " + you + "? On purpose?",
                "I've never held so much money. Take it, quickly.", "It's all there. I'd like it noted that it's all there.", "I put the shiny ones at the bottom. Folk look.",
                "Here. I didn't even think about it. Well, I thought about it.");
        }
        if (bread > 0 && r.nextBoolean()) {
            return FolkTalk.pick(r, "I brought the rotten meat too. I didn't like to ask.", "There's something off in there. I think you knew that.", "Everything's back, and some of it smells.",
                "You'll want to wash the rest of it.", "I held one bit of it at arm's length. You'll know which.", "I didn't throw any of it away. It wasn't easy.");
        }
        if (rubble >= 64 && r.nextBoolean()) {
            return FolkTalk.pick(r, "Most of it's rubble, " + you + ". I carried it anyway.", "You died holding that much stone. I'm not saying it's connected.", "My arms ache. It was largely dirt.",
                "I didn't know which stones mattered, so I brought them all.", "There's a hole somewhere missing all this.", "I could have left the stone. I didn't. Remember that.");
        }
        return FolkTalk.pick(r, "Here. I think that's all of it.", "You dropped a few things, " + you + ". All of them, in fact.", "I got it before the sweeper did.",
            "It's all here. I didn't look. I looked a bit.", "Try to keep hold of it this time.", "Yours, I believe. Sit down before you put it away.",
            "That's everything I could find. You'd scattered it nicely.", "Don't thank me. Well, you can.");
    }

    // ------------------------------------------------------------------ asked after

    /** "I dropped my things": handed over if this one has them; told who has, or has gone for them. Null if nobody has. */
    @Nullable
    static String asked(VillageFolkEntity f, Player who) {
        if (!(who instanceof ServerPlayer p) || !(f.level() instanceof ServerLevel level)) return null;
        if (has(f) && p.getUUID().equals(f.getPersistentData().getCompound(KEPT).getUUID("Who"))) return hand(level, f, p, false);
        for (Loss l : LOSSES) {
            if (!l.player.equals(p.getUUID()) || l.taker == null || !(level.getEntity(l.taker) instanceof VillageFolkEntity o)) continue;
            return o == f ? FolkTalk.pick(f.getRandom(), "I'm on my way for them now. Let me past.", "I'm going, I'm going. You're in the road.", "That's where I'm off to.",
                    "Give me a minute. I've only the two legs.", "I was just setting out. Wait here.", "Not yet. I can't get there while I'm standing here.")
                : FolkTalk.pick(f.getRandom(), o.displayNameCap() + "'s gone for them.", o.displayNameCap() + " set off a moment ago. They'll find you.", "Ask " + o.displayNameCap() + ". They went running.",
                    "They're being fetched. " + o.displayNameCap() + "'s on it.", o.displayNameCap() + " has it in hand. Sit still.", "Stay put. " + o.displayNameCap() + "'s bringing them.");
        }
        if (f.ownerId() != null) {
            for (AssistantEntity a : Villages.folkOf(f.ownerId())) {
                if (!(a instanceof VillageFolkEntity o) || o == f || !has(o) || !p.getUUID().equals(o.getPersistentData().getCompound(KEPT).getUUID("Who"))) continue;
                BlockPos at = o.blockPosition();
                return o.displayNameCap() + " has them, over at " + at.getX() + ", " + at.getZ() + ". They're looking for you.";
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ for the tests

    /** {who has gone for it (or ""), how many stacks each folk with a bundle has in all}. */
    public static String forTests(UUID player) {
        for (Loss l : LOSSES) if (l.player.equals(player)) return l.taker == null ? "nobody yet" : l.taker.toString();
        return "";
    }

    public static int bundleForTests(VillageFolkEntity f) {
        return has(f) ? f.getPersistentData().getCompound(KEPT).getList("Lots", Tag.TAG_COMPOUND).size() : 0;
    }
}
