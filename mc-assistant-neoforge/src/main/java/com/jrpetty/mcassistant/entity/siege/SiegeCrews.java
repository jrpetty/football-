package com.jrpetty.mcassistant.entity.siege;

import com.jrpetty.mcassistant.entity.SiegeTown;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.jrpetty.mcassistant.village.SiegeSpec.Ammo;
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

        Post(UUID engine, int slot) {
            this.engine = engine;
            this.slot = slot;
        }
    }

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
        }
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
                f -> e.town.equals(f.ownerId()) && f.isAlive() && !f.isBaby() && !POSTS.containsKey(f.getUUID()))) {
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
            case TREBUCHET -> new double[][]{ { -1.95, -2.45 }, { 1.95, -2.45 }, { 1.0, -5.2 }, { -2.9, 2.8 }, { 2.9, 2.8 }, { -1.0, -5.4 }, { 3.2, -3.4 }, { -3.2, -3.4 } };
            case MANGONEL -> new double[][]{ { -1.6, -1.3 }, { 1.6, -1.3 }, { 0.0, -2.4 }, { -1.8, 0.6 }, { 1.8, 0.6 }, { 0.8, -2.6 } };
            case BALLISTA -> new double[][]{ { -0.8, -2.0 }, { 0.8, -2.0 }, { -1.6, 0.3 }, { 1.6, 0.3 } };
            case CANNON -> new double[][]{ { 1.3, 0.9 }, { -1.3, -0.4 }, { 0.8, -1.9 }, { -1.3, 1.0 }, { 1.4, -1.2 }, { 0, -2.4 } };
            case RAM -> new double[][]{ { -1.25, 0.9 }, { 1.25, 0.9 }, { -1.25, -0.6 }, { 1.25, -0.6 }, { -1.25, -2.0 }, { 1.25, -2.0 }, { 0, -2.6 }, { 0, -3.4 } };
        };
        double[] a = at[Math.floorMod(slot, at.length)];
        return a;
    }

    /** That post in the world, for an engine at its bearing. */
    static Vec3 postAt(SiegeEngineEntity e, int slot) {
        double[] o = post(e.kind(), slot);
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

    static void step(VillageFolkEntity f, SiegeEngineEntity e, Post p, ServerLevel level) {
        long now = level.getGameTime();
        Vec3 at = postAt(e, p.slot);
        // A ram's crew walks with it: its posts move as it is pushed.
        double dx = at.x - f.getX(), dz = at.z - f.getZ(), d2 = dx * dx + dz * dz;
        boolean close = d2 <= (e.kind() == Engine.RAM ? 4.0 : 1.0);
        if (d2 > 1.0) {
            if (d2 < 6.0) {
                f.getNavigation().stop();
                f.getMoveControl().setWantedPosition(at.x, e.getY(), at.z, e.kind() == Engine.RAM ? 0.7 : 0.6);
            } else if (d2 > 32 * 32) {
                // A long way off: the road a leg at a time (a path finder looks only so far ahead).
                if ((f.tickCount + p.slot) % 20 == 0 || f.getNavigation().isDone()) {
                    double d = Math.sqrt(d2);
                    f.getNavigation().moveTo(f.getX() + dx / d * 24, f.getY(), f.getZ() + dz / d * 24, 1.1);
                }
            } else if ((f.tickCount + p.slot) % 10 == 0 || f.getNavigation().isDone()) {
                f.getNavigation().moveTo(at.x, e.getY(), at.z, d2 > 100 ? 1.1 : 0.8);
            }
        } else if (!f.getNavigation().isDone()) {
            f.getNavigation().stop();
        }
        p.there = close;
        if (!close) return;
        // Facing the engine (a ram's crew faces the way it goes, as it pushes).
        float face = e.kind() == Engine.RAM ? e.getYRot()
            : (float) (Mth.atan2(-(e.getX() - f.getX()), e.getZ() - f.getZ()) * Mth.RAD_TO_DEG);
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

    /** What this hand does now (its body's action), and what it carries. */
    @Nullable
    static String work(SiegeEngineEntity e, Post p, VillageFolkEntity f) {
        Engine k = e.kind();
        SiegeEngineEntity.State s = e.state();
        boolean loader = k.throwsShot() && p.slot == 2;
        // The loader carries a shot from the pile while there is one to load; puts it down once it is in.
        boolean wantsShot = loader && e.loaded() == null && (s == SiegeEngineEntity.State.WINDING || s == SiegeEngineEntity.State.READY) && e.pileShown() % 256 > 0;
        if (wantsShot && !p.carrying) {
            Ammo a = e.next;
            p.kept = f.getMainHandItem().copy();
            f.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(SiegeRegistry.ammoItem(k.takes(a) ? a : k.usual())));
            p.carrying = true;
        } else if (!wantsShot && p.carrying) {
            restoreHand(f, p);
        }
        return switch (s) {
            case BUILDING -> "hammer";
            case WINDING -> switch (k) {
                case TREBUCHET, MANGONEL, BALLISTA -> loader ? (p.carrying ? "carry" : "watch") : p.slot >= 3 ? "point" : "row";
                case CANNON -> p.slot == 0 ? "thrust" : p.slot == 1 ? "carry" : "watch";
                case RAM -> "thrust";
            };
            case READY -> switch (k) {
                case RAM -> e.gate != null && !e.gateDown ? "thrust" : "watch";
                case CANNON -> p.slot == 2 ? "fuse" : "watch";
                default -> p.carrying ? "carry" : p.slot == 3 ? "point" : "watch";
            };
            case FIRING -> k == Engine.CANNON ? (p.slot == 2 ? "fuse" : "watch") : p.slot >= 2 ? "cheer" : "watch";
            default -> null;
        };
    }
}
