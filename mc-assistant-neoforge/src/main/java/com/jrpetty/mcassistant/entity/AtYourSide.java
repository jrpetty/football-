package com.jrpetty.mcassistant.entity;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import javax.annotation.Nullable;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Silverfish;
import net.minecraft.world.entity.monster.Spider;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import com.jrpetty.mcassistant.Guard;
import com.jrpetty.mcassistant.McAssistantMod;
import com.jrpetty.mcassistant.entity.AssistantEntity.StationTask;

/**
 * [side114] A monster on a player, and what the town's folk do about it. The watch ranked its monsters by the folk they were after, and one
 * that had a player against a wall counted for nothing till it came near somebody else.
 * <ul>
 * <li><b>The watch.</b> A monster that is after a player is the watch's first business, as one after a folk is, and out past the town's edge
 *     too ({@link #onPlayers}, for WatchClears.tick): the fields, the road in, the wood the player is cutting.</li>
 * <li><b>A friend.</b> One near by with a sword or an axe on it, sound, not afraid of monsters, and fond enough of the player, wades in: the
 *     shambling and crawling kinds only (a creeper, a bow or a band is the watch's), two friends at most, and off again when it is hurt.</li>
 * <li><b>Anybody.</b> A creeper coming up behind a player who has not seen it is shouted at.</li>
 * </ul>
 */
@EventBusSubscriber(modid = McAssistantMod.MODID)
public final class AtYourSide {

    private AtYourSide() {}

    /** Past the town's reach the watch still comes to a player, and how near them a monster has to be. */
    static final int OUT = 48;
    static final double ON_THEM = 20.0;
    /** How near a friend has to be to wade in; how fond, and how fond to do it whatever its nerve. */
    static final double NEAR = 16.0;
    static final int FRIEND = 20, DEAR = 45;
    static final long LONGEST = 900L;

    private record Stand(UUID monster, UUID player, String name, long since) {}

    /** By folk: beside whom it stands, and against what. */
    private static final Map<UUID, Stand> STANDS = new ConcurrentHashMap<>();
    /** By folk: not again till. By player: the last shout. */
    private static final Map<UUID, Long> REST = new ConcurrentHashMap<>(), SHOUTED = new ConcurrentHashMap<>();

    public static void resetForTests() {
        STANDS.clear();
        REST.clear();
        SHOUTED.clear();
    }

    @SubscribeEvent
    public static void onStopped(net.neoforged.neoforge.event.server.ServerStoppedEvent e) {
        resetForTests();
    }

    // ------------------------------------------------------------------ what is after them

    /** Is this monster after a player (one the town has not turned out)? */
    @Nullable
    static ServerPlayer after(Mob m, @Nullable UUID village) {
        LivingEntity t = m.getTarget();
        if (!(t instanceof ServerPlayer p) || !p.isAlive() || p.isSpectator() || p.getAbilities().invulnerable || Laws.outlaw(village, p)) return null;
        return p.distanceToSqr(m) < ON_THEM * ON_THEM ? p : null;
    }

    /** Out past the watch's own ground: the monsters on a player in the fields, on the road in, in the wood. */
    static List<Mob> onPlayers(ServerLevel level, Villages.Village v) {
        List<Mob> out = new ArrayList<>();
        int own = Villages.townReach(v.id()) + WatchClears.EDGE, reach = Villages.townReach(v.id()) + OUT;
        for (ServerPlayer p : level.players()) {
            double off = Math.max(Math.abs(p.getX() - v.centre().getX()), Math.abs(p.getZ() - v.centre().getZ()));
            if (off > reach || off < own - ON_THEM || !p.isAlive() || p.isSpectator() || p.getAbilities().invulnerable) continue;
            for (Mob m : level.getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(ON_THEM, 8.0, ON_THEM),
                    m -> m.getTarget() == p && WatchClears.monster(m) && WatchClears.upAbout(level, v.centre(), m))) {
                double far = Math.max(Math.abs(m.getX() - v.centre().getX()), Math.abs(m.getZ() - v.centre().getZ()));
                if (far > own && after(m, v.id()) != null) out.add(m);
            }
        }
        return out;
    }

    // ------------------------------------------------------------------ the friends about

    @SubscribeEvent
    public static void onTick(PlayerTickEvent.Post e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || p.tickCount % 10 != 6 || !p.isAlive() || p.isSpectator() || p.getAbilities().invulnerable) return;
        Guard.run("a monster on a player", () -> look(p.serverLevel(), p));
    }

    private static void look(ServerLevel level, ServerPlayer p) {
        List<Mob> on = level.getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(12.0, 5.0, 12.0), m -> m.getTarget() == p && WatchClears.monster(m));
        if (on.isEmpty()) return;
        long now = level.getGameTime();
        Mob near = null;
        boolean beyond = false;
        for (Mob m : on) {
            if (m instanceof Creeper c) behind(level, p, c, now);
            boolean can = m instanceof Zombie || m instanceof Spider || m instanceof Silverfish;
            if (!can) beyond = true;
            else if (near == null || m.distanceToSqr(p) < near.distanceToSqr(p)) near = m;
        }
        if (near == null || beyond || on.size() > 3) return;
        int with = 0;
        for (Stand s : STANDS.values()) if (s.player().equals(p.getUUID())) with++;
        if (with >= Math.min(2, on.size() + 1)) return;
        VillageFolkEntity best = null;
        double least = NEAR * NEAR;
        for (VillageFolkEntity f : level.getEntitiesOfClass(VillageFolkEntity.class, p.getBoundingBox().inflate(NEAR, 6.0, NEAR))) {
            double d = f.distanceToSqr(near);
            if (d < least && wades(f, p, now) && f.hasLineOfSight(near)) {
                least = d;
                best = f;
            }
        }
        if (best == null) return;
        VillageFolkEntity f = best;
        STANDS.put(f.getUUID(), new Stand(near.getUUID(), p.getUUID(), WatchClears.name(near), now));
        if (f.peekJob() != null) f.clearQueue();
        f.setTarget(near);
        f.equipBestWeapon();
        String it = WatchClears.name(near), you = Belonging.first(p);
        RandomSource r = f.getRandom();
        FolkTalk.speak(f, FolkTalk.pick(r, "Oi! Leave them be!", "Hold on, " + you + ", I'm coming!", "I've got this side. Don't hit me.", "Get off them, you great rotten thing!",
            "Two against one, " + it + ". I like that better.", "Move over, " + you + ". Let me have a go.", "I only came out for some air.", "Right. I've been meaning to use this."));
        f.brain("wading in beside " + p.getName().getString() + ", against " + WatchClears.a(it));
    }

    /** Would this one, for them? */
    private static boolean wades(VillageFolkEntity f, ServerPlayer p, long now) {
        if (!f.isAlive() || f.isBaby() || f.isShowcase() || f.isSleeping() || f.isHired() || f.stationTask() == StationTask.GUARD || f.getTarget() != null) return false;
        if (Raids.underAlarm(f.ownerId())) return false;                         // the bell: a band is the watch's, and the rest are wanted indoors
        if (STANDS.containsKey(f.getUUID()) || f.talkPartner() != null || f.companionPlayer() != null || f.trip() != null) return false;
        Long rest = REST.get(f.getUUID());
        if (rest != null && now < rest && rest - now <= 2400L) return false;
        int likes = f.persona().affinity(p.getUUID());
        if (likes < FRIEND || f.health().ill() || Health.laidUp(f) || f.getHealth() < f.getMaxHealth() * 0.7F) return false;
        if (f.countCarried(AtYourSide::weapon) == 0 && !weapon(f.getMainHandItem())) return false;
        if (Fears.dreads(f, Fears.Fear.MONSTERS)) return false;
        // Fond of them, it depends on the folk; dear to it, it does not stop to think.
        return likes >= DEAR || Quirks.answersCries(f) || !f.life().has(Social.Trait.SHY) && Temperament.draw(f.getUUID()) < 0.6;
    }

    private static boolean weapon(net.minecraft.world.item.ItemStack s) {
        return s.is(net.minecraft.tags.ItemTags.SWORDS) || s.is(net.minecraft.tags.ItemTags.AXES);
    }

    /** Standing beside a player in a fight just now (WatchClears: it does not run indoors from this one). */
    public static boolean busy(VillageFolkEntity f) {
        return STANDS.containsKey(f.getUUID());
    }

    /** From the folk's tick, before it looks for somewhere to hide: the fight, till it is done or it is hurt. True while it is in it. */
    static boolean hold(VillageFolkEntity f, ServerLevel level) {
        Stand s = STANDS.get(f.getUUID());
        if (s == null) return false;
        if (f.tickCount % 5 != 1) return true;
        long now = level.getGameTime();
        Mob m = level.getEntity(s.monster()) instanceof Mob it && it.isAlive() ? it : null;
        ServerPlayer p = level.getPlayerByUUID(s.player()) instanceof ServerPlayer one && one.isAlive() ? one : null;
        if (m == null) {
            over(f, now);
            if (p != null && f.isAlive()) won(f, level, p, s.name());
            return false;
        }
        if (!f.isAlive() || f.getHealth() < f.getMaxHealth() * 0.45F || f.shouldDisengage() || now - s.since() > LONGEST || now < s.since()
                || p == null || p.distanceToSqr(f) > 28.0 * 28.0) {
            over(f, now);
            if (p != null && f.isAlive() && p.distanceToSqr(f) < 20.0 * 20.0) {
                FolkTalk.speak(f, FolkTalk.pick(f.getRandom(), "That's me done. It's all yours!", "I'm hurt. I'm getting the watch!", "I've had enough of it. Run!", "It bit me! It actually bit me!",
                    "You finish it. I'll be over there.", "I'm no use to you dead. Sorry!"));
            }
            return false;
        }
        if (f.getTarget() != m) f.setTarget(m);
        return true;
    }

    private static void over(VillageFolkEntity f, long now) {
        STANDS.remove(f.getUUID());
        REST.put(f.getUUID(), now + 200L);
        if (REST.size() > 512) REST.values().removeIf(t -> t < now);
        f.setTarget(null);
        f.getNavigation().stop();
    }

    private static void won(VillageFolkEntity f, ServerLevel level, ServerPlayer p, String it) {
        if (p.distanceToSqr(f) > 24.0 * 24.0) return;
        String real = p.getName().getString(), you = Belonging.first(p);
        long day = level.getDayTime() / 24000L;
        f.getLookControl().setLookAt(p, 30.0F, 30.0F);
        FolkTalk.speak(f, FolkTalk.pick(f.getRandom(), "Well. That's that.", "We make a decent pair, " + you + ".", "Is it dead? Hit it again.", "I'd like to go home now.",
            "You had it. I just like to be included.", "I've got some of it on me.", "Don't tell them at home how close that was.", "Next time, " + you + ", stand somewhere quieter."));
        f.persona().feelFor(p.getUUID(), real, 2);
        f.persona().remember(day, "I stood beside " + real + " against " + WatchClears.a(it), 4);
        LifeLog.note(f, day, "Stood beside " + real + " against " + WatchClears.a(it), null);
        if (f.ownerId() != null) Standing.stir(f.ownerId(), p.getUUID());
    }

    /** A creeper behind them, and they have not seen it: somebody who has shouts. */
    private static void behind(ServerLevel level, ServerPlayer p, Creeper c, long now) {
        double d = p.distanceToSqr(c);
        if (d > 9.0 * 9.0) return;
        Long last = SHOUTED.get(p.getUUID());
        if (last != null && now - last < 160L && now >= last) return;
        Vec3 look = p.getViewVector(1.0F), to = c.position().subtract(p.position());
        double flat = Math.sqrt(to.x * to.x + to.z * to.z), ahead = Math.sqrt(look.x * look.x + look.z * look.z);
        if (flat > 0.1 && ahead > 0.1 && (look.x * to.x + look.z * to.z) / (flat * ahead) > 0.35) return;      // they are looking at it
        for (VillageFolkEntity f : level.getEntitiesOfClass(VillageFolkEntity.class, new AABB(p.blockPosition()).inflate(14.0, 6.0, 14.0))) {
            if (!f.isAlive() || f.isSleeping() || f.isShowcase() || f.persona().affinity(p.getUUID()) < 0 || !f.hasLineOfSight(c)) continue;
            SHOUTED.put(p.getUUID(), now);
            f.getLookControl().setLookAt(c, 30.0F, 30.0F);
            FolkTalk.speak(f, FolkTalk.pick(f.getRandom(), "Behind you!", "Creeper! Behind you!", "Don't turn round. No, do. Do turn round!", "Move! There's a creeper right behind you!",
                "Run, " + Belonging.first(p) + "! Creeper!", "It's green and it's right behind you!"));
            return;
        }
    }

    /** What a guard says going to a player's help. */
    static String coming(VillageFolkEntity g, ServerPlayer p, String what) {
        String you = Belonging.first(p);
        return FolkTalk.pick(g.getRandom(), "Hold on, " + you + "! Watch coming!", "Get behind me, " + you + ". The " + what + "'s mine.", "Back off, " + you + ", I'll take it from here.",
            "Keep it busy, " + you + "! I'm on my way!", "That's " + you + " it's after. Not on my shift.", "Leave the " + what + " to me, " + you + ".");
    }

    // ------------------------------------------------------------------ for the tests

    public static void lookForTests(ServerLevel level, ServerPlayer p) {
        look(level, p);
    }

    /** Beside whom this folk stands ("" for nobody). */
    public static String forTests(VillageFolkEntity f) {
        Stand s = STANDS.get(f.getUUID());
        return s == null ? "" : s.player() + " against " + s.name();
    }
}
