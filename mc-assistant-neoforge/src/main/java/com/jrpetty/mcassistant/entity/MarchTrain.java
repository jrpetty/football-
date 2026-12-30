package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.McAssistantMod;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.horse.Mule;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [battle] What goes with an army on the road besides its companies: the <b>scouts</b> out ahead and the <b>supply
 * train</b> behind.
 *
 * <p><b>The scouts.</b> Two of the army (its cavalry if it has any, else the quickest of its militia) go a score of blocks
 * ahead of the column's head, either side of the road, casting from side to side every few seconds; at the camp they come
 * back into the ranks.
 *
 * <p><b>The supply train.</b> A wagon for every dozen fighters (two at most; a handcart in the Wood Age, a covered wagon from
 * the Iron Age), the army's colours on its canvas, a mule in the shafts, rolling along the road behind the tail of the
 * column at the column's pace. It is the carter's, hired for the campaign: it comes with the muster and goes home with the
 * army, and is never saved with the world (a restart sends it home, and another takes its place). Nothing in it is
 * anybody's: the army's supply is still the army's (Armies.Army.supply), the wagon only shows it.
 *
 * <p>[siege408] <b>The siege train.</b> Behind those, a wagon for each siege engine the army brings (SiegeTrain), its parts
 * heaped in the bed. Before the enemy's gate each is driven off the road to where its engine is to stand, is emptied there,
 * and waits behind it; when the engine is packed up again its parts go back in the same wagon, and it falls in behind the
 * column for the road home.
 *
 * <p>Its cost: nothing with no army on the road; with one, each wagon set on the road each tick (a few numbers).
 */
@EventBusSubscriber(modid = McAssistantMod.MODID)
public final class MarchTrain {

    private MarchTrain() {}

    /** Blocks of the column between wagons; the scouts' lead on the head. */
    static final double CART_GAP = 6.5, SCOUT_LEAD = 20.0, SCOUT_WIDE = 6.0;
    /** A wagon's pace at most, blocks a tick (the column's is an eighth). */
    static final double CART_PACE = 0.16;
    /** The tag on a hired wagon and its mule (so a restart's leftovers go home). */
    static final String TAG = "mca_supply_train";

    /** A wagon of the train: where it is, and what is on it. */
    static final class Cart {
        @Nullable UUID wagon, mule;
        /** Along the road (blocks), and where it stands in the world. */
        double s, x, z;
        float yaw;
        /** [siege408] The engine on it in its parts; or the one it brought, now up; and where off the road it is bound. */
        @Nullable SiegeTrain.Load load;
        @Nullable UUID engine;
        @Nullable BlockPos stand;
        /** Its wagon was in the world a moment ago (else, one is put on the road when its ground wakes). */
        long tried = -1000;

        Cart(double s, double x, double z, float yaw) {
            this.s = s;
            this.x = x;
            this.z = z;
            this.yaw = yaw;
        }

        /** Is it where it was sent? */
        boolean there() {
            return stand != null && Math.hypot(stand.getX() + 0.5 - x, stand.getZ() + 0.5 - z) < 1.2;
        }
    }

    static final class Train {
        final UUID town;
        final List<Cart> carts = new ArrayList<>();
        final List<UUID> scouts = new ArrayList<>();
        /** The road the wagons were last on (another one: each picks it up from where it is). */
        @Nullable List<BlockPos> way;
        @Nullable Campaigns.Campaign c;
        int i;
        double tail;

        Train(UUID town) { this.town = town; }
    }

    private static final Map<UUID, Train> TRAINS = new ConcurrentHashMap<>();

    public static void resetForTests() {
        TRAINS.clear();
    }

    /** Is this fighter out scouting ahead of the column? */
    static boolean scout(UUID id) {
        if (TRAINS.isEmpty()) return false;
        for (Train t : TRAINS.values()) if (t.scouts.contains(id)) return true;
        return false;
    }

    /** The train of army i of the campaign, a second of the march: the scouts their places, the wagons their marks behind {@code tail}. */
    static void lead(ServerLevel level, Campaigns.Campaign c, int i, double tail) {
        Armies.Army a = c.armies[i];
        List<BlockPos> way = c.ways.get(i);
        if (a == null || way.isEmpty()) return;
        Train t = TRAINS.computeIfAbsent(a.town, Train::new);
        t.c = c;
        t.i = i;
        t.tail = tail;
        boolean marching = c.stage == Campaigns.Stage.MARCH || c.stage == Campaigns.Stage.SIEGE_MARCH || c.stage == Campaigns.Stage.HOME;
        if (!marching) return;
        if (t.scouts.isEmpty()) pickScouts(level, a, t);
        long now = level.getGameTime();
        int k = 0;
        for (UUID id : t.scouts) {
            Armies.Fighter f = Armies.fighter(id);
            if (f == null || f.down()) continue;
            double lead = c.along[i] + SCOUT_LEAD - k * 5;
            double[] p = along(way, lead), h = Campaigns.heading(way, Math.max(0, lead));
            double side = ((now / 160 + k) % 2 == 0 ? 1 : -1) * SCOUT_WIDE;
            f.place(level, p[0] - h[1] * side, p[1] + h[0] * side, Armies.yawTo(h[0], h[1]));
            f.speed = 1.0;
            k++;
        }
        if (t.carts.isEmpty()) hire(level, c, i, a, t);
        engines(level, c, i, a, t);
    }

    /** Two scouts: the cavalry's first, else the quickest (the lightest armed) of the militia; never an officer. */
    static void pickScouts(ServerLevel level, Armies.Army a, Train t) {
        List<Armies.Fighter> pool = new ArrayList<>();
        for (Companies.Company co : Companies.of(a.town)) {
            if (co.kind != Companies.Kind.CAVALRY) continue;
            for (UUID m : co.men) if (!m.equals(co.bearer) && Armies.fighter(m) != null) pool.add(Armies.fighter(m));
        }
        if (pool.size() < 2) {
            for (Companies.Company co : Companies.of(a.town)) {
                if (co.kind != Companies.Kind.MILITIA && co.kind != Companies.Kind.SHIELDS && co.kind != Companies.Kind.PIKES) continue;
                for (UUID m : co.men) if (!m.equals(co.bearer) && !m.equals(co.leader) && Armies.fighter(m) != null) pool.add(Armies.fighter(m));
            }
        }
        for (Armies.Fighter f : pool) {
            if (t.scouts.size() >= 2) break;
            if (f.rank == Armies.Rank.NONE && !f.down()) t.scouts.add(f.id);
        }
    }

    static WagonKind kindOf(UUID town) {
        Villages.Age age = Villages.ageOf(town);
        return age.ordinal() >= Villages.Age.IRON.ordinal() ? WagonKind.COVERED : age.ordinal() >= Villages.Age.STONE.ordinal() ? WagonKind.WAGON : WagonKind.HANDCART;
    }

    /** Where the k-th wagon belongs on the road behind the column's tail. */
    static double want(Campaigns.Campaign c, int i, Train t, int k) {
        return Math.max(0, c.along[i] - t.tail - 4 - k * CART_GAP);
    }

    /** The carter's wagons for the army, at the tail of the column. */
    static void hire(ServerLevel level, Campaigns.Campaign c, int i, Armies.Army a, Train t) {
        int n = Math.max(1, Math.min(2, (a.fighters.size() + 11) / 12));
        for (int k = 0; k < n; k++) add(c, i, t);
        if (c.stage == Campaigns.Stage.HOME) return;
        WagonKind kind = kindOf(a.town);
        Villages.tell(a.town, level.getDayTime() / 24000L, "the carter's " + (n == 1 ? kind.name().toLowerCase(java.util.Locale.ROOT).replace('_', ' ')
            : n + " wagons") + " went with the army, with its supply");
    }

    /** [siege408] A wagon for each engine in its parts (one hired for any that has none), each with its parts in the bed. */
    static void engines(ServerLevel level, Campaigns.Campaign c, int i, Armies.Army a, Train t) {
        for (SiegeTrain.Load l : a.engines) if (cartOf(t, l) == null) add(c, i, t).load = l;
        t.carts.removeIf(k -> {                                                  // an engine left behind or broken: its wagon home on its own
            if (k.engine == null && (k.load == null || a.engines.contains(k.load))) return false;
            if (k.engine != null && c.stage != Campaigns.Stage.HOME) return false;
            gone(level, k);
            return true;
        });
    }

    static Cart add(Campaigns.Campaign c, int i, Train t) {
        double s = want(c, i, t, t.carts.size());
        double[] p = along(c.ways.get(i), s), h = Campaigns.heading(c.ways.get(i), s);
        Cart k = new Cart(s, p[0], p[1], Armies.yawTo(h[0], h[1]));
        t.carts.add(k);
        return k;
    }

    @Nullable
    static Cart cartOf(Train t, SiegeTrain.Load l) {
        for (Cart k : t.carts) if (k.load == l) return k;
        return null;
    }

    /** [siege408] The wagon this engine is on (or null: none in the world for it). */
    @Nullable
    static Cart cartOf(UUID town, SiegeTrain.Load l) {
        Train t = TRAINS.get(town);
        return t == null ? null : cartOf(t, l);
    }

    /** [siege408] The wagon that brought this engine (it stands behind it), or null. */
    @Nullable
    static Cart broughtBy(UUID town, UUID engine) {
        Train t = TRAINS.get(town);
        if (t != null) for (Cart k : t.carts) if (engine.equals(k.engine)) return k;
        return null;
    }

    /** [siege408] A load come up from home to the army: a wagon on the last stretch of the road, up to the others. */
    static void arrives(Campaigns.Campaign c, int i) {
        Train t = TRAINS.get(c.armies[i] == null ? c.a : c.armies[i].town);
        if (t == null || c.ways.get(i).isEmpty() || t.carts.size() > 12) return;
        Cart k = add(c, i, t);
        k.s = Math.max(0, k.s - 60);
        double[] p = along(c.ways.get(i), k.s);
        k.x = p[0];
        k.z = p[1];
    }

    /** [siege408] What is on the wagon, as it is drawn: its engine's parts, or nothing. */
    static void show(ServerLevel level, Cart k) {
        if (k.wagon == null || !(level.getEntity(k.wagon) instanceof TradeWagon w)) return;
        w.showLoad(k.load == null ? "" : SiegeTrain.parts(k.load.kind), k.load == null ? k.engine != null ? 0 : 60 : 90);
    }

    /** The wagon (and its mule) set in the world where the cart is. */
    static void spawn(ServerLevel level, Train t, Cart k) {
        gone(level, k);
        TradeWagon w = WagonRegistry.TRADE_WAGON.get().create(level);
        if (w == null) return;
        WagonKind kind = k.load != null || k.engine != null ? WagonKind.WAGON : kindOf(t.town);   // an engine's timbers want an open bed
        w.prop = true;
        w.held = true;
        w.setKind(kind);
        Wagons.colours(w, t.town);
        w.moveTo(k.x, ground(level, k.x, k.z), k.z, k.yaw, 0.0F);
        w.setPhase(TradeWagon.Phase.ROAD);
        w.addTag(TAG);
        k.wagon = w.getUUID();                                                   // known before it joins (onJoin sends strangers home)
        if (!level.addFreshEntity(w)) {
            k.wagon = null;
            return;
        }
        show(level, k);
        Mule m = kind == WagonKind.HANDCART ? null : EntityType.MULE.create(level);
        if (m == null) return;
        m.setNoAi(true);
        m.setInvulnerable(true);
        m.setChest(true);
        m.addTag(TAG);
        m.setPersistenceRequired();
        double r = Math.toRadians(k.yaw), hx = -Math.sin(r), hz = Math.cos(r);
        m.moveTo(k.x + hx * TradeWagon.HITCH, ground(level, k.x, k.z), k.z + hz * TradeWagon.HITCH, k.yaw, 0.0F);
        k.mule = m.getUUID();
        if (!level.addFreshEntity(m)) k.mule = null;
    }

    static void gone(ServerLevel level, Cart k) {
        for (UUID id : new UUID[]{ k.wagon, k.mule }) {
            Entity e = id == null ? null : level.getEntity(id);
            if (e != null) e.discard();
        }
        k.wagon = null;
        k.mule = null;
    }

    /** The wagons on along the road (or off it to their engines' stands), each tick, behind the column's tail. */
    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        if (TRAINS.isEmpty()) return;
        com.jrpetty.mcassistant.Guard.run("march train", () -> {
            for (Train t : TRAINS.values()) {
                if (t.c == null || t.carts.isEmpty()) continue;
                Villages.Village v = Villages.get(t.town);
                ServerLevel level = v == null ? null : event.getServer().getLevel(v.dim());
                if (level == null) continue;
                List<BlockPos> way = t.c.ways.get(t.i);
                if (way.isEmpty()) continue;
                if (t.way != way) {                                              // another road: each takes it up from the nearest of it
                    if (t.way != null) for (Cart k : t.carts) k.s = nearest(way, k.x, k.z);
                    t.way = way;
                }
                for (int k = 0; k < t.carts.size(); k++) roll(level, t, t.carts.get(k), k, way);
            }
        });
    }

    static void roll(ServerLevel level, Train t, Cart cart, int k, List<BlockPos> way) {
        double[] to, h;
        double pace = CART_PACE;
        if (cart.stand != null) {
            to = new double[]{ cart.stand.getX() + 0.5, cart.stand.getZ() + 0.5 };
            h = null;
        } else {
            double want = want(t.c, t.i, t, k);
            cart.s = want - cart.s > 48 ? want : want > cart.s ? Math.min(want, cart.s + CART_PACE) : cart.s;   // far behind and unseen: caught up on the road
            to = along(way, cart.s);
            h = Campaigns.heading(way, cart.s);
        }
        double dx = to[0] - cart.x, dz = to[1] - cart.z, d = Math.hypot(dx, dz);
        Entity w = cart.wagon == null ? null : level.getEntity(cart.wagon);
        boolean seen = w != null && level.getNearestPlayer(w, 96) != null;
        if (d > 48 && !seen) {
            cart.x = to[0];
            cart.z = to[1];
        } else if (d > 1.0E-3) {
            double step = Math.min(d, d > 6 ? pace * 1.5 : pace * 1.05);
            cart.x += dx / d * step;
            cart.z += dz / d * step;
            float yaw = d > 0.6 ? Armies.yawTo(dx / d, dz / d) : h == null ? cart.yaw : Armies.yawTo(h[0], h[1]);
            cart.yaw += Mth.clamp(Mth.wrapDegrees(yaw - cart.yaw), -6.0F, 6.0F);
        }
        if (!(w instanceof TradeWagon wagon)) {
            long now = level.getGameTime();
            if (now - cart.tried < 40) return;
            cart.tried = now;
            if (Arrived.at(level, BlockPos.containing(cart.x, 0, cart.z).atY(level.getSeaLevel()))) spawn(level, t, cart);
            return;
        }
        double y = ground(level, cart.x, cart.z);
        if (wagon.distanceToSqr(cart.x, y, cart.z) > 16 * 16) wagon.moveTo(cart.x, y, cart.z, cart.yaw, 0.0F);
        else {
            wagon.setPos(cart.x, y, cart.z);
            wagon.setYRot(cart.yaw);
        }
        if (cart.mule != null && level.getEntity(cart.mule) instanceof Mule m) {
            double r = Math.toRadians(cart.yaw), mx = cart.x - Math.sin(r) * TradeWagon.HITCH, mz = cart.z + Math.cos(r) * TradeWagon.HITCH;
            m.setPos(mx, ground(level, mx, mz), mz);
            m.setYRot(cart.yaw);
            m.setYHeadRot(cart.yaw);
            m.setYBodyRot(cart.yaw);
        }
    }

    /** How far along this road is nearest to here. */
    static double nearest(List<BlockPos> way, double x, double z) {
        double len = Campaigns.length(way), best = 0, bd = Double.MAX_VALUE;
        for (double s = 0; s <= len; s += 4) {
            double[] p = along(way, s);
            double d = Math.hypot(p[0] - x, p[1] - z);
            if (d < bd) { bd = d; best = s; }
        }
        return best;
    }

    /** The army home: its wagons and mules back to the carter, its scouts in. */
    static void home(ServerLevel level, UUID town) {
        Train t = TRAINS.remove(town);
        if (t != null) for (Cart k : t.carts) gone(level, k);
    }

    /** A hired wagon or mule come back into the world with no army on the road for it (a restart): gone home. */
    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent ev) {
        if (!ev.getLevel().isClientSide() && ev.getEntity() instanceof VillageFolkEntity f) com.jrpetty.mcassistant.entity.siege.SiegeApi.woken(f);
        if (ev.getLevel().isClientSide() || !ev.getEntity().getTags().contains(TAG)) return;
        UUID id = ev.getEntity().getUUID();
        for (Train t : TRAINS.values()) for (Cart k : t.carts) if (id.equals(k.wagon) || id.equals(k.mule)) return;
        if (ev.loadedFromDisk()) ev.setCanceled(true);
    }

    /** The point so far along the way, in fractions of a block (Campaigns.pointAlong's, unrounded): {x, z}. */
    static double[] along(List<BlockPos> way, double d) {
        if (way.isEmpty()) return new double[]{ 0, 0 };
        if (d <= 0) return new double[]{ way.get(0).getX() + 0.5, way.get(0).getZ() + 0.5 };
        for (int k = 1; k < way.size(); k++) {
            BlockPos p = way.get(k - 1), q = way.get(k);
            double seg = Math.sqrt(Campaigns.flat(p, q));
            if (d <= seg && seg > 0) {
                double f = d / seg;
                return new double[]{ p.getX() + 0.5 + (q.getX() - p.getX()) * f, p.getZ() + 0.5 + (q.getZ() - p.getZ()) * f };
            }
            d -= seg;
        }
        BlockPos e = way.get(way.size() - 1);
        return new double[]{ e.getX() + 0.5, e.getZ() + 0.5 };
    }

    static double ground(ServerLevel level, double x, double z) {
        int bx = Mth.floor(x), bz = Mth.floor(z);
        return Arrived.here(level, bx >> 4, bz >> 4) ? level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, bx, bz) : level.getSeaLevel();
    }

    /** Tests: the wagons with an engine's parts on them ("ram:in the world:where"), and those gone empty to stand by one put up. */
    public static List<String> engineCartsForTests(UUID town) {
        List<String> out = new ArrayList<>();
        Train t = TRAINS.get(town);
        if (t != null) for (Cart k : t.carts) {
            if (k.load == null && k.engine == null) continue;
            out.add((k.load == null ? "empty by its engine" : k.load.kind().id()) + (k.wagon != null ? ":awake" : ":asleep") + ":" + (int) k.x + "," + (int) k.z);
        }
        return out;
    }

    /** Tests: the army's wagons and scouts. */
    public static int[] trainForTests(UUID town) {
        Train t = TRAINS.get(town);
        if (t == null) return new int[]{ 0, 0 };
        int supply = 0;
        for (Cart k : t.carts) if (k.load == null && k.engine == null) supply++;
        return new int[]{ supply, t.scouts.size() };
    }
}
