package com.jrpetty.mcassistant.entity.siege;

import com.jrpetty.mcassistant.entity.SiegeTown;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.jrpetty.mcassistant.village.SiegeSpec.Engine;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.Collection;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [siege] An engine's folk crew: who is on it, where each stands, and what each does there, a tick at a time.
 *
 * <p>A folk set on an engine (by its army, war-battle's command, or a player commander through SiegeApi) is the engine's
 * till it is stood down: its own day waits (VillageFolkEntity asks {@link #hold} before anything else). It walks to its post
 * by the path (never a jump: Blink), faces its work and does it where everybody can see: the trebuchet's two at the winch
 * wheels heave round, its loader carries a stone from the pile and lays it in the sling, its spotter watches the fall of
 * shot; a mangonel's and a ballista's crew at the windlass; a cannon's at the rammer, the powder and the linstock; a ram's
 * along its sides, swinging in step. When a shot lands near they duck. A hand that falls or runs is struck off and the
 * engine works short till another of its town's folk near by takes the post.
 */
public final class SiegeCrews {

    private SiegeCrews() {}

    /** A crew member's post: its engine, its place round it, its own hand's item put by while it carries shot. */
    static final class Post {
        final UUID engine;
        int slot;
        boolean there;
        long duckUntil;
        ItemStack kept = ItemStack.EMPTY;
        boolean carrying;
        /** [loading] What it is at in the drill: the step itself, getting the next ready, or standing by. */
        Role role = Role.STANDBY;
        /** [blocked493] Since when it has been on its way to its place, 0 once there. */
        long since;

        Post(UUID engine, int slot) {
            this.engine = engine;
            this.slot = slot;
        }
    }

    /** [loading] A hand's part in the drill. */
    enum Role { STEP, PREP, STANDBY }

    static final Map<UUID, Post> POSTS = new ConcurrentHashMap<>();
    /** A hand further off than this is struck off (it has fled, or is lost); nearer, it is on its way. */
    static final double FAR = 256;

    static void resetForTests() {
        POSTS.clear();
    }

    /** Is this folk on an engine's crew? */
    public static boolean isCrew(UUID folk) {
        return POSTS.containsKey(folk);
    }

    /** At its post now? */
    static boolean atPost(UUID folk) {
        Post p = POSTS.get(folk);
        return p != null && p.there;
    }

    /** The engine this folk is on, or null. */
    @Nullable
    public static UUID engineOf(UUID folk) {
        Post p = POSTS.get(folk);
        return p == null ? null : p.engine;
    }

    /** Set these folk on the engine (as well as any it has, up to twice what it wants). */
    static int assign(SiegeEngineEntity e, Collection<VillageFolkEntity> folk) {
        int n = 0;
        for (VillageFolkEntity f : folk) {
            if (f == null || !f.isAlive() || e.crew.size() >= e.kind().crew * 2) continue;
            Post was = POSTS.get(f.getUUID());
            if (was != null && was.engine.equals(e.getUUID())) continue;
            if (was != null) release(f);
            POSTS.put(f.getUUID(), new Post(e.getUUID(), e.crew.size()));
            e.crew.add(f.getUUID());
            f.getNavigation().stop();
            n++;
        }
        return n;
    }

    /** Stand this folk down: its post given up, its own hand's item back. */
    static void release(VillageFolkEntity f) {
        Post p = POSTS.remove(f.getUUID());
        if (p == null) return;
        restoreHand(f, p);
        if (f.getPose() == Pose.CROUCHING) f.setPose(Pose.STANDING);
        SiegeEngineEntity e = SiegeEngines.LIVE.get(p.engine);
        if (e != null) e.crew.remove(f.getUUID());
    }

    /** Stand the whole crew down (the engine taken down or broken). */
    static void releaseAll(SiegeEngineEntity e) {
        if (e.level() instanceof ServerLevel level) {
            for (UUID u : e.crew) {
                Post p = POSTS.remove(u);
                if (p != null && level.getEntity(u) instanceof VillageFolkEntity f) {
                    restoreHand(f, p);
                    if (f.getPose() == Pose.CROUCHING) f.setPose(Pose.STANDING);
                }
            }
        }
        e.crew.clear();
    }

    static void restoreHand(VillageFolkEntity f, Post p) {
        if (p.carrying) {
            f.setItemSlot(EquipmentSlot.MAINHAND, p.kept);
            p.kept = ItemStack.EMPTY;
            p.carrying = false;
            f.getPersistentData().remove(PUT_BY);
        }
    }

    /** [siege408] What a hand at an engine put by to take up its rammer or its ball, kept with it over a save. */
    private static final String PUT_BY = "mcaSiegeHand";

    /** Back in the world with an engine's ball or rammer in its hand and no post: that is the engine's, and its own weapon is taken up again. */
    static void woken(VillageFolkEntity f) {
        if (!f.getPersistentData().contains(PUT_BY) || POSTS.containsKey(f.getUUID())) return;
        net.minecraft.nbt.CompoundTag t = f.getPersistentData().getCompound(PUT_BY);
        f.getPersistentData().remove(PUT_BY);
        f.setItemSlot(EquipmentSlot.MAINHAND, t.isEmpty() ? ItemStack.EMPTY : ItemStack.parseOptional(f.registryAccess(), t));
    }

    /**
     * [loading] The crew at the drill now: {hands at the step's place doing it, hands at the store getting the next one
     * ready}. Only those there count; those on their way do not yet.
     */
    static int[] atWork(SiegeEngineEntity e) {
        int[] n = new int[2];
        for (UUID u : e.crew) {
            Post p = POSTS.get(u);
            if (p == null || !p.there || !p.engine.equals(e.getUUID())) continue;
            if (p.role == Role.STEP) n[0]++;
            else if (p.role == Role.PREP) n[1]++;
        }
        return n;
    }

    /** [loading] Where a hand stands to get this step ready (by the pile or the keg), right and forward of the middle. */
    static double[] prepSpot(SiegeLoading.Step next) {
        return switch (next) {
            case CHARGE -> new double[]{ 1.2, -0.25 };
            case BALL -> new double[]{ -1.25, -0.35 };
            case LOAD_SLING -> new double[]{ 2.4, -2.8 };
            case LOAD_CUP -> new double[]{ 1.3, -2.6 };
            case NOCK -> new double[]{ 1.5, -1.9 };
            default -> new double[]{ 0, -2.5 };
        };
    }

    /** [loading] This hand's part and place in the drill now (its slot among the crew), and where it stands for it. */
    static double[] role(SiegeEngineEntity e, Post p) {
        SiegeLoading.Step s = e.state() == SiegeEngineEntity.State.WINDING ? e.step() : null;
        if (s != null) {
            if (p.slot < s.most) {
                p.role = Role.STEP;
                return s.spots[p.slot % s.spots.length];
            }
            SiegeLoading.Step next = SiegeLoading.after(e.kind(), s);
            if (next != null && next.prep && p.slot < s.most + next.most && e.pre < SiegeLoading.PREP_MOST) {
                p.role = Role.PREP;
                return prepSpot(next);
            }
        }
        p.role = Role.STANDBY;
        return post(e.kind(), p.slot);
    }

    /** How many of the engine's crew stand at their posts now. */
    static int atPosts(ServerLevel level, SiegeEngineEntity e) {
        int n = 0;
        for (UUID u : e.crew) if (atPost(u)) n++;
        return n;
    }

    /**
     * Once a second for each engine: the fallen and the fled struck off (the engine slows), the posts renumbered, and a
     * town's engine short of hands takes on the nearest of its own folk standing idle by.
     */
    static void muster(ServerLevel level, SiegeEngineEntity e) {
        boolean lost = false;
        for (Iterator<UUID> it = e.crew.iterator(); it.hasNext(); ) {
            UUID u = it.next();
            if (level.getEntity(u) instanceof VillageFolkEntity f && f.isAlive() && f.distanceToSqr(e) < FAR * FAR) {
                // Back at its post after a restart (the posts are kept with the engine's crew list, not apart).
                Post was = POSTS.get(u);
                if (was == null) POSTS.put(u, new Post(e.getUUID(), 0));
                if (was == null || was.engine.equals(e.getUUID())) continue;
            }
            it.remove();
            POSTS.remove(u);
            lost = true;
        }
        if (lost) e.status = "A hand is lost: the crew works short (" + e.crew.size() + " of " + e.kind().crew + ").";
        int i = 0;
        for (UUID u : e.crew) {
            Post p = POSTS.get(u);
            if (p != null) p.slot = i++;
        }
        if (e.town == null || e.crew.isEmpty() || e.crew.size() >= e.kind().crew) return;
        // Another takes over: one of the town's own, near by, not on another engine, grown.
        VillageFolkEntity best = null;
        double bd = 24 * 24;
        for (VillageFolkEntity f : level.getEntitiesOfClass(VillageFolkEntity.class, e.getBoundingBox().inflate(24),
                f -> e.town.equals(f.ownerId()) && f.isAlive() && !f.isBaby() && !POSTS.containsKey(f.getUUID())
                    && com.jrpetty.mcassistant.entity.SiegeTown.mayCrew(f))) {
            double d = f.distanceToSqr(e);
            if (d < bd) {
                bd = d;
                best = f;
            }
        }
        if (best != null) {
            assign(e, java.util.List.of(best));
            e.status = best.getName().getString() + " takes a place on the crew.";
        }
    }

    /** A shot landed here: the crews near enough duck. */
    static void duck(ServerLevel level, Vec3 at) {
        long now = level.getGameTime();
        for (Map.Entry<UUID, Post> en : POSTS.entrySet()) {
            if (level.getEntity(en.getKey()) instanceof VillageFolkEntity f && f.distanceToSqr(at) < 14 * 14) en.getValue().duckUntil = now + 30;
        }
    }

    /** Where post {@code slot} stands round an engine of this kind (offsets right, forward of its middle, as it faces). */
    static double[] post(Engine k, int slot) {
        double[][] at = switch (k) {
            case TREBUCHET -> new double[][]{ { -1.95, -2.45 }, { 1.95, -2.45 }, { -1.95, -3.2 }, { 1.95, -3.2 }, { 1.0, -5.2 }, { -2.9, 2.8 }, { 2.9, 2.8 }, { -1.0, -5.4 } };
            case MANGONEL -> new double[][]{ { 0.95, -1.7 }, { -0.95, -1.7 }, { 0.0, -2.35 }, { -1.8, 0.6 }, { 1.8, 0.6 }, { 0.8, -2.6 } };
            case BALLISTA -> new double[][]{ { -0.8, -2.0 }, { 0.8, -2.0 }, { -1.6, 0.3 }, { 1.6, 0.3 } };
            case CANNON -> new double[][]{ { 1.3, 0.9 }, { -1.3, -0.4 }, { 0.8, -1.9 }, { -1.3, 1.0 }, { 1.4, -1.2 }, { 0, -2.4 } };
            case RAM -> new double[][]{ { -1.25, 0.9 }, { 1.25, 0.9 }, { -1.25, -0.6 }, { 1.25, -0.6 }, { -1.25, -2.0 }, { 1.25, -2.0 }, { 0, -2.6 }, { 0, -3.4 } };
        };
        double[] a = at[Math.floorMod(slot, at.length)];
        return a;
    }

    /** That post in the world, for an engine at its bearing. */
    static Vec3 postAt(SiegeEngineEntity e, int slot) {
        return spotAt(e, post(e.kind(), slot));
    }

    /** A place round the engine (right, forward of its middle) in the world. */
    static Vec3 spotAt(SiegeEngineEntity e, double[] o) {
        double r = Math.toRadians(e.getYRot());
        double fx = -Math.sin(r), fz = Math.cos(r);       // forward
        double rx = -fz, rz = fx;                          // right of the way it faces
        return new Vec3(e.getX() + rx * o[0] + fx * o[1], e.getY(), e.getZ() + rz * o[0] + fz * o[1]);
    }

    /**
     * [VillageFolkEntity.aiStep] A crew member's tick: to its post and at its work. True while it is on a crew (its own day
     * waits); false when it is not (or its engine is gone, when it is stood down).
     */
    public static boolean hold(VillageFolkEntity f, ServerLevel level) {
        if (POSTS.isEmpty()) return false;
        Post p = POSTS.get(f.getUUID());
        if (p == null) return false;
        SiegeEngineEntity e = SiegeEngines.LIVE.get(p.engine);
        if (e == null || e.isRemoved() || e.level() != level) {
            release(f);
            return false;
        }
        try {
            step(f, e, p, level);
        } catch (RuntimeException x) {
            com.jrpetty.mcassistant.Guard.struck("a siege crew's step", f.getName().getString(), x);
            release(f);
            return false;
        }
        return true;
    }

    /** [blocked493] From so far off its place a hand can still do its part, if it can get no nearer. */
    private static final double REACH = 2.0;

    /** [blocked493] A hand that cannot get to its place goes to the end of the crew, and those who can move up. False if nobody behind it is at a post. */
    private static boolean handsOn(SiegeEngineEntity e, UUID who, Post p) {
        if (p.role == Role.STANDBY) return false;
        boolean free = false;
        for (UUID u : e.crew) {
            Post o = POSTS.get(u);
            if (o != null && o.there && o.slot > p.slot) free = true;
        }
        if (!free || !e.crew.remove(who)) return false;
        e.crew.add(who);
        int i = 0;
        for (UUID u : e.crew) if (POSTS.get(u) instanceof Post o) o.slot = i++;
        return true;
    }

    static void step(VillageFolkEntity f, SiegeEngineEntity e, Post p, ServerLevel level) {
        long now = level.getGameTime();
        // [hurt] Whoever strikes the engine is driven off by its crew: what they carried put down, at him with their own.
        net.minecraft.world.entity.LivingEntity foe = SiegeEngines.foe(level, e);
        if (foe != null) {
            restoreHand(f, p);
            if (f.getPose() == Pose.CROUCHING) f.setPose(Pose.STANDING);
            p.there = false;
            if (f.distanceTo(foe) > 2.2) {
                if ((f.tickCount + p.slot) % 10 == 0 || f.getNavigation().isDone()) f.getNavigation().moveTo(foe, 1.2);
            } else if ((now + p.slot * 5) % 20 == 0) {
                f.getNavigation().stop();
                f.getLookControl().setLookAt(foe);
                f.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
                f.doHurtTarget(foe);
            }
            return;
        }
        Vec3 at = spotAt(e, role(e, p));                                     // [loading] where its part in the drill is done
        // A ram's crew walks with it: its posts move as it is pushed.
        double dx = at.x - f.getX(), dz = at.z - f.getZ(), d2 = dx * dx + dz * dz;
        boolean ram = e.kind() == Engine.RAM, close = d2 <= (ram ? 4.0 : 1.0);
        // [blocked493] Something in its way a step from its place (another hand, a crate, the engine's own timbers): near enough to reach, it works from
        // where it is; further, its part goes to a hand who is there. It pushed at it for ever, and the whole engine waited: a garrison's mangonel stood
        // a war out with its skein twisted and nobody to latch the arm, three hands beside it.
        if (close) p.since = 0;
        else if (p.since == 0) p.since = now;
        boolean stays = !ram && !close && d2 <= REACH * REACH && now - p.since > 60;
        if (stays) close = true;
        else if (!close && d2 < 64 && now - p.since > 100 && handsOn(e, f.getUUID(), p)) p.since = now;
        if (d2 > 1.0 && !stays) {
            if (d2 < 6.0) {
                f.getNavigation().stop();
                f.getMoveControl().setWantedPosition(at.x, e.getY(), at.z, e.kind() == Engine.RAM ? 0.7 : 0.9);
            } else if (d2 > 32 * 32) {
                // A long way off: the road a leg at a time (a path finder looks only so far ahead).
                if ((f.tickCount + p.slot) % 20 == 0 || f.getNavigation().isDone()) {
                    double d = Math.sqrt(d2);
                    f.getNavigation().moveTo(f.getX() + dx / d * 24, f.getY(), f.getZ() + dz / d * 24, 1.1);
                }
            } else if ((f.tickCount + p.slot) % 10 == 0 || f.getNavigation().isDone()) {
                f.getNavigation().moveTo(at.x, e.getY(), at.z, d2 > 100 ? 1.1 : 1.0);
            }
        } else if (!f.getNavigation().isDone()) {
            f.getNavigation().stop();
        }
        p.there = close;
        if (!close) return;
        // Facing the engine (a ram's crew faces the way it goes, as it pushes).
        // [loading] At the muzzle, facing the bore; elsewhere, the engine.
        Vec3 look = p.role == Role.STEP && e.step() != null && e.step().part == SiegeLoading.Part.MUZZLE ? e.muzzle() : e.position();
        float face = e.kind() == Engine.RAM ? e.getYRot()
            : (float) (Mth.atan2(-(look.x - f.getX()), look.z - f.getZ()) * Mth.RAD_TO_DEG);
        f.setYRot(face);
        f.setYHeadRot(face);
        f.yBodyRot = face;
        // Ducking when a shot lands near (or the cannon goes off: hands to the ears, down on a knee).
        boolean cannonBlast = e.kind() == Engine.CANNON && e.state() == SiegeEngineEntity.State.FIRING
            && e.now() - e.firedAt() > SiegeEngineEntity.releaseDelay(Engine.CANNON) - 12 && e.now() - e.firedAt() < SiegeEngineEntity.releaseDelay(Engine.CANNON) + 15;
        boolean duck = now < p.duckUntil || cannonBlast && p.slot != 0;
        Pose want = duck ? Pose.CROUCHING : Pose.STANDING;
        if (f.getPose() != want) f.setPose(want);
        if (duck) return;
        if ((now + p.slot * 7) % 20 != 0) return;
        String act = work(e, p, f);
        if (act != null) SiegeTown.act(f, act, 22);
    }

    /** What this hand does now (its body's action), and what it carries for it (the staff, the powder, the ball, the linstock). */
    @Nullable
    static String work(SiegeEngineEntity e, Post p, VillageFolkEntity f) {
        Engine k = e.kind();
        SiegeEngineEntity.State s = e.state();
        SiegeLoading.Step st = s == SiegeEngineEntity.State.WINDING ? e.step() : null;
        ItemStack want = ItemStack.EMPTY;
        String act;
        if (st != null && p.role == Role.STEP) {
            want = handItem(e, st);
            act = st.act;
        } else if (st != null && p.role == Role.PREP) {
            SiegeLoading.Step next = SiegeLoading.after(k, st);
            if (next != null) want = handItem(e, next);
            act = "carry";
        } else {
            if (k == Engine.CANNON && s == SiegeEngineEntity.State.READY && p.slot == 0) want = new ItemStack(net.minecraft.world.item.Items.TORCH);
            act = switch (s) {
                case BUILDING, PACKING -> "hammer";
                case WINDING -> "watch";
                case READY -> switch (k) {
                    case RAM -> e.gate != null && !e.gateDown ? "thrust" : "watch";
                    case CANNON -> p.slot == 0 ? "fuse" : "watch";
                    default -> p.slot == 1 ? "point" : "watch";
                };
                case FIRING -> k == Engine.CANNON ? (p.slot == 0 ? "fuse" : "watch") : p.slot >= 1 ? "cheer" : "watch";
                default -> null;
            };
        }
        hold(f, p, want);
        return act;
    }

    /** What a hand at this step holds: the sponge staff and the rammer, the ladle's powder, the wad, the shot. */
    static ItemStack handItem(SiegeEngineEntity e, SiegeLoading.Step st) {
        return switch (st) {
            case SWAB, RAM_HOME -> new ItemStack(net.minecraft.world.item.Items.STICK);
            case CHARGE, PRIME -> new ItemStack(net.minecraft.world.item.Items.GUNPOWDER);
            case WAD -> new ItemStack(net.minecraft.world.item.Items.PAPER);
            case BALL, LOAD_SLING, LOAD_CUP, NOCK -> new ItemStack(SiegeRegistry.ammoItem(e.loadingShot != null ? e.loadingShot
                : SiegeLoading.pick(e) != null ? SiegeLoading.pick(e) : e.kind().usual()));
            default -> ItemStack.EMPTY;
        };
    }

    /** A hand takes this in its main hand (its own put by), or puts it down and takes its own back. */
    static void hold(VillageFolkEntity f, Post p, ItemStack want) {
        if (want.isEmpty()) {
            if (p.carrying) restoreHand(f, p);
            return;
        }
        if (!p.carrying) {
            p.kept = f.getMainHandItem().copy();
            p.carrying = true;
            f.getPersistentData().put(PUT_BY, p.kept.isEmpty() ? new net.minecraft.nbt.CompoundTag() : (net.minecraft.nbt.CompoundTag) p.kept.saveOptional(f.registryAccess()));
        }
        if (!ItemStack.isSameItem(f.getMainHandItem(), want)) f.setItemSlot(EquipmentSlot.MAINHAND, want);
    }
}
