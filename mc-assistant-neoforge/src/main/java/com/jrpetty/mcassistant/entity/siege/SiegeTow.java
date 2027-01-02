package com.jrpetty.mcassistant.entity.siege;

import com.jrpetty.mcassistant.McAssistantMod;
import com.jrpetty.mcassistant.entity.SiegeTown;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.jrpetty.mcassistant.village.SiegeSpec.Engine;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.animal.horse.Llama;
import net.minecraft.world.entity.decoration.LeashFenceKnotEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * [tow] Moving an engine: on a lead, behind horses, or dragged by its own crew.
 *
 * <p>A lead (the game's own, its rope drawn by the game) ties an engine to whoever hauls it: a player on foot (who walks
 * at the engine's pace while he hauls it: a trebuchet barely creeps, a ballista or a ram at half a walk), a horse, a mule
 * or a donkey (led on its own lead or ridden: two or three times a man's pull, and a trebuchet wants two), or a fence post
 * (tied up where it stands). It rolls along behind at its trail, turns to follow, steps up a block but never two, rolls
 * down a slope, stops at water deeper than its wheels and never floats; a horse that jumps leaves it on the ground. Past
 * ten blocks the rope parts, as any lead. Hitched it can't be wound or shot; set down, its crew set it up first
 * ({@link Engine#setTicks}).
 *
 * <p>A town's crew bring theirs up the same way ({@link #haul}): a horse of the town's own out of its stables, walked to the
 * engine and hitched, or, with none to spare, the crew drag it themselves, slowly. Nothing is conjured.
 *
 * <p>Who may tie it: its own side (as may take it down), or anybody at all when no crew stand guard over it: an enemy's
 * engine left unwatched may be towed off.
 */
public final class SiegeTow {

    private SiegeTow() {}

    /** The weight on whoever hauls it (a walk's share), let go when it is unhitched. */
    static final ResourceLocation SLOW = ResourceLocation.fromNamespaceAndPath(McAssistantMod.MODID, "siege_tow");
    /** A man's walk, and a ridden horse's going for each point of its speed, in blocks a tick. */
    static final double WALK = 0.216, HORSE_GOING = 2.15;
    /** How near a crew hand must be to put its shoulder to a drag; how near a fetched horse before it is hitched. */
    static final double HAND_NEAR = 6.0, HITCH_NEAR = 5.0;
    /** A haul that comes no nearer in this long is given up (stuck on a wall, a river). */
    static final int STUCK = 400;

    // ------------------------------------------------------------------ who hauls it

    /** Whoever moves it now (a player, a horse, any body on its lead; not a fence post), or null. */
    @Nullable
    static Entity hauler(SiegeEngineEntity e) {
        Entity h = e.getLeashHolder();
        return h == null || h instanceof LeashFenceKnotEntity || h.level() != e.level() || !h.isAlive() ? null : h;
    }

    /** Is it hitched to something that moves it? */
    public static boolean hitched(SiegeEngineEntity e) {
        return hauler(e) != null;
    }

    /** Hitched, or being set up again where it was set down: no winding, no shooting. */
    static boolean held(SiegeEngineEntity e, long now) {
        return hauler(e) != null || now < e.setUntil || e.haulTo != null;
    }

    /** Why it can't be wound or shot for being moved, or null. */
    @Nullable
    static String whyHeld(SiegeEngineEntity e) {
        if (hauler(e) != null) return "it is hitched: untie it and let its crew set it up first";
        if (e.haulTo != null) return "its crew are hauling it to its new place";
        long left = e.setUntil - e.level().getGameTime();
        return left > 0 ? "its crew are setting it up where it was set down (" + Math.max(1, (left + 19) / 20) + "s)" : null;
    }

    static boolean draught(Entity x) {
        return x instanceof AbstractHorse h && !(h instanceof Llama) && h.isAlive() && !h.isBaby();
    }

    /** Its team: the horse it is hitched to and every horse yoked beside it (on that horse's lead or the engine's). */
    static List<AbstractHorse> team(SiegeEngineEntity e) {
        List<AbstractHorse> out = new ArrayList<>();
        Entity h = hauler(e);
        if (h instanceof AbstractHorse lead && draught(lead)) out.add(lead);
        for (AbstractHorse x : e.level().getEntitiesOfClass(AbstractHorse.class, e.getBoundingBox().inflate(12),
                x -> x != h && draught(x) && (x.getLeashHolder() == e || h != null && x.getLeashHolder() == h))) out.add(x);
        return out;
    }

    /** Blocks a tick it goes for whoever hauls it: horses by their number against its weight; anybody else by hand. */
    static double pull(SiegeEngineEntity e, Entity h) {
        Engine k = e.kind();
        if (h instanceof AbstractHorse) return k.pull(e.towHorses);
        return k.handPull();
    }

    /** Where it trails behind whoever hauls it: its front a block and a half off them. */
    static double trail(SiegeEngineEntity e) {
        return SiegeEngineEntity.footprint(e.kind())[2] + 1.5;
    }

    // ------------------------------------------------------------------ a tick

    /** A tick of its moving: hauled, set down, or dragged by its crew. True if it was moved (its own fall is then done). */
    static boolean tick(ServerLevel level, SiegeEngineEntity e) {
        long now = level.getGameTime();
        Entity h = hauler(e);
        if (e.hauled && h == null) setDown(e, now);
        e.hauled = h != null;
        if (h == null) {
            letGo(e);
            return haul(level, e, now);
        }
        if (now % 10 == 0 || e.towHorses < 0) e.towHorses = h instanceof AbstractHorse ? team(e).size() : 0;
        double pull = pull(e, h);
        burden(level, e, h, pull);
        if (e.haulTo != null && h instanceof AbstractHorse horse) drive(level, e, horse, now);
        roll(level, e, h.getX(), h.getZ(), trail(e), pull);
        // A body that runs on ahead (a horse led off by its nose) is held back by the weight behind it.
        double d = Math.hypot(h.getX() - e.getX(), h.getZ() - e.getZ());
        if (h instanceof Mob m && m.getControllingPassenger() == null && d > trail(e) + 2.5) {
            Vec3 out = new Vec3(h.getX() - e.getX(), 0, h.getZ() - e.getZ()).normalize();
            Vec3 v = m.getDeltaMovement();
            double away = v.x * out.x + v.z * out.z;
            if (away > 0) m.setDeltaMovement(v.x - out.x * away * 0.9, v.y, v.z - out.z * away * 0.9);
        }
        if (now % 40 == 0) {
            int horses = e.towHorses;
            e.status = horses > 0 ? "Hauled by " + horses + (horses == 1 ? " horse" : " horses") + (horses < e.kind().horses() ? " (it wants " + e.kind().horses() + ")" : "") + "."
                : "Hauled on a lead by " + h.getName().getString() + ".";
        }
        return true;
    }

    /** Set down where it was hauled: its crew set it up again before it may be wound or shot. */
    static void setDown(SiegeEngineEntity e, long now) {
        e.setUntil = now + e.kind().setTicks();
        e.status = "Set down: its crew set it up (" + (e.kind().setTicks() + 19) / 20 + "s).";
        e.level().playSound(null, e.getX(), e.getY(), e.getZ(), SoundEvents.WOOD_PLACE, SoundSource.BLOCKS, 1.0F, 0.6F);
    }

    /**
     * It rolls toward (tx, tz) till its trail, at most {@code most} blocks a tick: stepping up a block, falling down a
     * slope, held by blocks, stopped by deep water, turning its front to the way it goes. Its own fall always.
     */
    static void roll(ServerLevel level, SiegeEngineEntity e, double tx, double tz, double trail, double most) {
        double dx = tx - e.getX(), dz = tz - e.getZ(), d = Math.sqrt(dx * dx + dz * dz);
        double speed = d <= trail ? 0 : Math.min(most, (d - trail) * 0.5);
        double ux = d < 1e-6 ? 0 : dx / d, uz = d < 1e-6 ? 0 : dz / d;
        if (speed > 0 && deep(level, e, ux, uz)) {
            speed = 0;
            if (level.getGameTime() % 40 == 0) e.status = "It won't go into water that deep: it would sink.";
        }
        Vec3 v = e.getDeltaMovement();
        double vy = e.onGround() ? -0.08 : Math.max(-1.5, v.y - 0.08);
        double x0 = e.getX(), z0 = e.getZ();
        e.setDeltaMovement(ux * speed, vy, uz * speed);
        e.move(MoverType.SELF, e.getDeltaMovement());
        if (e.onGround()) e.setDeltaMovement(0, 0, 0);
        double went = Math.hypot(e.getX() - x0, e.getZ() - z0);
        if (speed > 0.002 && went > 0.001) {
            float want = (float) (Mth.atan2(-ux, uz) * Mth.RAD_TO_DEG);
            float yaw = Mth.approachDegrees(e.getYRot(), want, e.kind() == Engine.TREBUCHET ? 2.5F : 5.0F);
            e.setYRot(yaw);
            e.setAimYaw(yaw);
            if (level.getGameTime() % 9 == 0) level.playSound(null, e.getX(), e.getY(), e.getZ(), SoundEvents.WOOD_STEP, SoundSource.BLOCKS, 0.7F, 0.5F);
        }
    }

    /** Water deeper than its wheels just before it (two blocks of it, one over the other)? */
    static boolean deep(ServerLevel level, SiegeEngineEntity e, double ux, double uz) {
        double f = SiegeEngineEntity.footprint(e.kind())[2] + 0.5;
        BlockPos at = BlockPos.containing(e.getX() + ux * f, e.getY() + 0.2, e.getZ() + uz * f);
        return level.getFluidState(at).is(FluidTags.WATER)
            && (level.getFluidState(at.above()).is(FluidTags.WATER) || level.getFluidState(at.below()).is(FluidTags.WATER));
    }

    /**
     * The weight felt by whoever drives it: a man on its lead walks at its pace, so does a man leading the horse that hauls
     * it, and a ridden horse goes no faster than its load lets it.
     */
    static void burden(ServerLevel level, SiegeEngineEntity e, Entity h, double pull) {
        List<UUID> now = new ArrayList<>(2);
        if (h instanceof Player p) {
            slow(p, pull / WALK);
            now.add(p.getUUID());
        } else if (h instanceof AbstractHorse horse) {
            if (horse.getControllingPassenger() != null) {
                AttributeInstance a = horse.getAttribute(Attributes.MOVEMENT_SPEED);
                double going = a == null ? 0.2 : Math.max(0.05, a.getBaseValue()) * HORSE_GOING;
                slow(horse, pull / going);
                now.add(horse.getUUID());
            } else if (horse.getLeashHolder() instanceof Player p) {
                slow(p, pull / WALK);
                now.add(p.getUUID());
            }
        }
        for (UUID u : e.slowed) if (!now.contains(u) && level.getEntity(u) instanceof LivingEntity l) unslow(l);
        e.slowed.clear();
        e.slowed.addAll(now);
    }

    static void slow(LivingEntity l, double share) {
        AttributeInstance a = l.getAttribute(Attributes.MOVEMENT_SPEED);
        if (a == null) return;
        double m = Mth.clamp(share, 0.08, 1.0) - 1.0;
        AttributeModifier was = a.getModifier(SLOW);
        if (was == null || Math.abs(was.amount() - m) > 0.01) a.addOrUpdateTransientModifier(new AttributeModifier(SLOW, m, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
    }

    static void unslow(LivingEntity l) {
        AttributeInstance a = l.getAttribute(Attributes.MOVEMENT_SPEED);
        if (a != null) a.removeModifier(SLOW);
    }

    /** Its weight off whoever felt it (unhitched, broken, taken down, unloaded). */
    static void letGo(SiegeEngineEntity e) {
        if (e.slowed.isEmpty() || !(e.level() instanceof ServerLevel level)) return;
        for (UUID u : e.slowed) if (level.getEntity(u) instanceof LivingEntity l) unslow(l);
        e.slowed.clear();
    }

    // ------------------------------------------------------------------ a town's haul

    /** [SiegeApi.haul] Its town's crew bring it here (a horse of the town's if one can be spared, else by hand). */
    static void haulTo(SiegeEngineEntity e, @Nullable Vec3 to) {
        e.haulTo = to;
        e.haulSince = e.level().getGameTime();
        e.haulBest = Double.MAX_VALUE;
        e.fetching = null;
        if (to != null) e.status = "To be hauled " + (int) Math.round(Math.hypot(to.x - e.getX(), to.z - e.getZ())) + " blocks to its new place.";
    }

    /** Come no nearer for a long while (or arrived)? Then it stays where it is. */
    static boolean stuckOrThere(SiegeEngineEntity e, long now) {
        Vec3 to = e.haulTo;
        double d = Math.hypot(to.x - e.getX(), to.z - e.getZ());
        if (d < 1.5) {
            e.status = e.kind().title + " hauled into its place.";
            return true;
        }
        if (d < e.haulBest - 0.5) {
            e.haulBest = d;
            e.haulSince = now;
        } else if (now - e.haulSince > STUCK) {
            e.status = "Stuck on the way, " + (int) d + " blocks short: it is set up where it stands.";
            return true;
        }
        return false;
    }

    /** Hauled by a horse of its town's (nobody riding or leading it): the horse driven to the place, unhitched there. */
    static void drive(ServerLevel level, SiegeEngineEntity e, AbstractHorse horse, long now) {
        if (horse.getControllingPassenger() != null || horse.getLeashHolder() instanceof Player) {
            e.haulTo = null;                                                       // a player took the horse: the town's haul is off
            return;
        }
        if (stuckOrThere(e, now)) {
            e.haulTo = null;
            horse.getNavigation().stop();
            e.dropLeash(true, false);
            return;
        }
        if (now % 20 == 0 || horse.getNavigation().isDone()) {
            Vec3 to = e.haulTo;
            Vec3 ahead = new Vec3(to.x - e.getX(), 0, to.z - e.getZ()).normalize().scale(trail(e));
            horse.getNavigation().moveTo(to.x + ahead.x, to.y, to.z + ahead.z, 0.9);
        }
    }

    /**
     * Not hitched, but its town's crew to bring it somewhere: a horse of the town's fetched and hitched if one can be spared;
     * else the hands near it drag it, slowly (half again slower than a man on a lead, slower still short-handed).
     */
    static boolean haul(ServerLevel level, SiegeEngineEntity e, long now) {
        if (e.haulTo == null || e.state() == SiegeEngineEntity.State.BUILDING || e.state() == SiegeEngineEntity.State.PACKING || e.state() == SiegeEngineEntity.State.FIRING) return false;
        if (stuckOrThere(e, now)) {
            e.haulTo = null;
            e.fetching = null;
            setDown(e, now);
            return false;
        }
        if (e.fetching == null && now % 40 == e.getId() % 40) {
            AbstractHorse h = SiegeTown.draught(level, e.town, e.blockPosition(), 32);
            if (h != null) e.fetching = h.getUUID();
        }
        if (e.fetching != null) {
            if (level.getEntity(e.fetching) instanceof AbstractHorse h && h.isAlive() && !h.isLeashed() && !h.isVehicle()) {
                if (h.distanceTo(e) - SiegeEngineEntity.footprint(e.kind())[2] < HITCH_NEAR) {
                    h.getNavigation().stop();
                    e.setLeashedTo(h, true);
                    e.fetching = null;
                    e.status = "A horse of the town's hitched to haul it.";
                    level.playSound(null, e.getX(), e.getY(), e.getZ(), SoundEvents.LEASH_KNOT_PLACE, SoundSource.NEUTRAL, 1.0F, 1.0F);
                    return false;
                }
                if (now % 20 == 0) {
                    Vec3 front = e.position().add(new Vec3(-Math.sin(Math.toRadians(e.getYRot())), 0, Math.cos(Math.toRadians(e.getYRot()))).scale(trail(e)));
                    h.getNavigation().moveTo(front.x, e.getY(), front.z, 1.0);
                }
            } else {
                e.fetching = null;
            }
        }
        int hands = e.stagedHands > 0 && now < e.stagedUntil ? e.stagedHands : 0;
        for (UUID u : e.crew) if (level.getEntity(u) instanceof VillageFolkEntity f && f.isAlive() && f.distanceTo(e) < HAND_NEAR + SiegeEngineEntity.footprint(e.kind())[1]) hands++;
        if (hands <= 0) {
            if (now % 40 == 0) e.status = "Waiting for hands to haul it.";
            return false;
        }
        double pull = e.kind().handPull() * 0.7 * Math.min(1.0, hands / (double) e.kind().crew);
        roll(level, e, e.haulTo.x, e.haulTo.z, 0, pull);
        if (now % 40 == 0) e.status = "Dragged by its crew (" + hands + " hands), " + (int) Math.hypot(e.haulTo.x - e.getX(), e.haulTo.z - e.getZ()) + " blocks to go.";
        return true;
    }

    // ------------------------------------------------------------------ by hand: a lead, a horse

    /** Why this player may not tie it, or null: its own side always; anybody when no crew stand guard over it. */
    @Nullable
    static String whyNot(ServerPlayer p, SiegeEngineEntity e) {
        if (!e.canBeLeashed()) return "it is still going up";
        if (SiegeEngines.mayTakeDown(p, e)) return null;
        for (UUID u : e.crew) {
            if (p.serverLevel().getEntity(u) instanceof VillageFolkEntity f && f.isAlive() && f.distanceTo(e) < 10) return "its crew stand guard over it: drive them off first";
        }
        return null;
    }

    static void say(ServerPlayer p, String text, ChatFormatting style) {
        p.displayClientMessage(Component.literal(text).withStyle(style), true);
    }

    /**
     * A player uses the engine: its rope in his hand, it is untied; hauled by a horse he leads or rides, it is unhitched;
     * horses on his lead (or the horse he rides, with a lead in hand) are hitched to it, the first in the traces and the rest
     * yoked beside it; a lead in hand ties it to him. False if none of it was for him (the drill and the aim screen then).
     */
    static boolean used(ServerPlayer p, SiegeEngineEntity e, InteractionHand hand) {
        ServerLevel level = p.serverLevel();
        ItemStack held = p.getItemInHand(hand);
        Entity holder = e.getLeashHolder();
        String what = e.kind().title.toLowerCase(Locale.ROOT);
        if (holder == p) {
            if (hand != InteractionHand.MAIN_HAND) return true;
            e.dropLeash(true, !p.hasInfiniteMaterials());
            say(p, "The " + what + " untied: its crew set it up again before it shoots.", ChatFormatting.GREEN);
            return true;
        }
        List<AbstractHorse> led = level.getEntitiesOfClass(AbstractHorse.class, p.getBoundingBox().inflate(10),
            x -> draught(x) && x.getLeashHolder() == p && x != holder);
        AbstractHorse ridden = p.getVehicle() instanceof AbstractHorse rh && draught(rh) ? rh : null;
        if (holder instanceof AbstractHorse lead && (lead.getLeashHolder() == p || lead.getControllingPassenger() == p) && led.isEmpty()) {
            if (hand != InteractionHand.MAIN_HAND) return true;
            List<AbstractHorse> team = team(e);
            e.dropLeash(true, e.hitchLead && !p.hasInfiniteMaterials());
            e.hitchLead = false;
            for (AbstractHorse x : team) if (x != lead && (x.getLeashHolder() == lead || x.getLeashHolder() == e)) x.setLeashedTo(p, true);
            say(p, "The " + what + " unhitched: its crew set it up again before it shoots.", ChatFormatting.GREEN);
            level.playSound(null, e.getX(), e.getY(), e.getZ(), SoundEvents.LEASH_KNOT_BREAK, SoundSource.NEUTRAL, 0.8F, 1.0F);
            return true;
        }
        if (!led.isEmpty() || ridden != null && holder == null) {
            String no = whyNot(p, e);
            if (no != null) {
                say(p, "You can't hitch the " + what + ": " + no + ".", ChatFormatting.RED);
                return true;
            }
            if (holder != null && !(holder instanceof AbstractHorse) && !(holder instanceof LeashFenceKnotEntity)) {
                say(p, "Somebody else has the " + what + " on a lead.", ChatFormatting.RED);
                return true;
            }
            if (holder instanceof LeashFenceKnotEntity) e.dropLeash(true, true);
            if (led.isEmpty()) {
                if (!held.is(Items.LEAD) && !p.hasInfiniteMaterials()) {
                    say(p, "Hold a lead to hitch your horse to the " + what + ".", ChatFormatting.YELLOW);
                    return true;
                }
                if (!p.hasInfiniteMaterials()) held.shrink(1);
                e.hitchLead = !p.hasInfiniteMaterials();
                e.setLeashedTo(ridden, true);
            } else {
                AbstractHorse lead = holder instanceof AbstractHorse l ? l : null;
                for (AbstractHorse x : led) {
                    if (lead == null) {
                        e.setLeashedTo(x, true);                                    // in the traces: led on, it hauls the engine
                        lead = x;
                    } else {
                        x.setLeashedTo(lead, true);                                 // yoked beside the lead horse
                    }
                }
            }
            e.towHorses = -1;
            int n = team(e).size(), want = e.kind().horses();
            say(p, "Hitched: " + n + (n == 1 ? " horse" : " horses") + " to the " + what + (n < want ? " (it wants " + want + ")" : "") + ". Lead on.", ChatFormatting.GREEN);
            level.playSound(null, e.getX(), e.getY(), e.getZ(), SoundEvents.LEASH_KNOT_PLACE, SoundSource.NEUTRAL, 1.0F, 1.0F);
            return true;
        }
        if (held.is(Items.LEAD)) {
            if (holder instanceof AbstractHorse) {
                say(p, "The " + what + " is hitched to a horse: lead the horse.", ChatFormatting.YELLOW);
                return true;
            }
            if (holder != null && !(holder instanceof LeashFenceKnotEntity)) {
                say(p, "Somebody else has the " + what + " on a lead.", ChatFormatting.RED);
                return true;
            }
            String no = whyNot(p, e);
            if (no != null) {
                say(p, "You can't tie the " + what + ": " + no + ".", ChatFormatting.RED);
                return true;
            }
            if (holder instanceof LeashFenceKnotEntity) e.dropLeash(true, true);
            e.setLeashedTo(p, true);
            if (!p.hasInfiniteMaterials()) held.shrink(1);
            say(p, "Tied: walk and the " + what + " follows, slowly. Hitch horses to haul it faster; use it again to untie.", ChatFormatting.GREEN);
            level.playSound(null, e.getX(), e.getY(), e.getZ(), SoundEvents.LEASH_KNOT_PLACE, SoundSource.NEUTRAL, 1.0F, 1.0F);
            return true;
        }
        return false;
    }

    // ------------------------------------------------------------------ tests

    /** Tests: tied to this body (a player, a horse, a post) as a lead would tie it. */
    public static void tieForTests(SiegeEngineEntity e, Entity to) {
        e.setLeashedTo(to, true);
        e.towHorses = -1;
    }

    /** Tests: this horse yoked beside the one it is hitched to. */
    public static void yokeForTests(SiegeEngineEntity e, AbstractHorse h) {
        Entity lead = e.getLeashHolder();
        h.setLeashedTo(lead != null ? lead : e, true);
        e.towHorses = -1;
    }
}
