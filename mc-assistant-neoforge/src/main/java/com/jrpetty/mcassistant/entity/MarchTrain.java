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
 * army, and is never saved with the world (a restart sends it home). Nothing in it is anybody's: the army's supply is
 * still the army's (Armies.Army.supply), the wagon only shows it.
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

    static final class Train {
        final UUID town;
        final List<UUID> carts = new ArrayList<>(), mules = new ArrayList<>(), scouts = new ArrayList<>();
        final List<Double> s = new ArrayList<>();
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
        if (t.carts.isEmpty() && c.stage != Campaigns.Stage.HOME) hire(level, c, i, a, t);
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

    /** The carter's wagons for the army, at the tail of the column. */
    static void hire(ServerLevel level, Campaigns.Campaign c, int i, Armies.Army a, Train t) {
        int n = Math.max(1, Math.min(2, (a.fighters.size() + 11) / 12));
        Villages.Age age = Villages.ageOf(a.town);
        WagonKind kind = age.ordinal() >= Villages.Age.IRON.ordinal() ? WagonKind.COVERED : age.ordinal() >= Villages.Age.STONE.ordinal() ? WagonKind.WAGON : WagonKind.HANDCART;
        for (int k = 0; k < n; k++) {
            double s = Math.max(0, c.along[i] - t.tail - 4 - k * CART_GAP);
            double[] p = along(c.ways.get(i), s), h = Campaigns.heading(c.ways.get(i), s);
            BlockPos at = BlockPos.containing(p[0], 0, p[1]);
            if (!Arrived.at(level, at)) continue;
            TradeWagon w = WagonRegistry.TRADE_WAGON.get().create(level);
            if (w == null) continue;
            w.prop = true;
            w.held = true;
            w.setKind(kind);
            Wagons.colours(w, a.town);
            float yaw = Armies.yawTo(h[0], h[1]);
            w.moveTo(p[0], ground(level, p[0], p[1]), p[1], yaw, 0.0F);
            w.setPhase(TradeWagon.Phase.ROAD);
            w.addTag(TAG);
            if (!level.addFreshEntity(w)) continue;
            t.carts.add(w.getUUID());
            t.s.add(s);
            Mule m = kind == WagonKind.HANDCART ? null : EntityType.MULE.create(level);
            if (m != null) {
                m.setNoAi(true);
                m.setInvulnerable(true);
                m.setChest(true);
                m.addTag(TAG);
                m.setPersistenceRequired();
                m.moveTo(p[0] + h[0] * TradeWagon.HITCH, ground(level, p[0], p[1]), p[1] + h[1] * TradeWagon.HITCH, yaw, 0.0F);
                if (level.addFreshEntity(m)) t.mules.add(m.getUUID());
                else t.mules.add(null);
            } else t.mules.add(null);
        }
        if (!t.carts.isEmpty()) Villages.tell(a.town, level.getDayTime() / 24000L, "the carter's " + (t.carts.size() == 1 ? kind.name().toLowerCase(java.util.Locale.ROOT).replace('_', ' ')
            : t.carts.size() + " wagons") + " went with the army, with its supply");
    }

    /** The wagons on along the road, each tick, behind the column's tail. */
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
                for (int k = 0; k < t.carts.size(); k++) {
                    Entity w = level.getEntity(t.carts.get(k));
                    if (!(w instanceof TradeWagon wagon)) continue;
                    double want = Math.max(0, t.c.along[t.i] - t.tail - 4 - k * CART_GAP), s = t.s.get(k);
                    double ns = want > s ? Math.min(want, s + CART_PACE) : s;
                    if (want - s > 48) ns = want;                                // far behind and unseen: caught up on the road
                    t.s.set(k, ns);
                    double[] p = along(way, ns), h = Campaigns.heading(way, ns);
                    float yaw = Armies.yawTo(h[0], h[1]);
                    double y = ground(level, p[0], p[1]);
                    if (ns != s && level.getNearestPlayer(w, 96) == null && want - s > 48) {
                        wagon.moveTo(p[0], y, p[1], yaw, 0.0F);
                    } else {
                        wagon.setPos(p[0], y, p[1]);
                        wagon.setYRot(yaw);
                    }
                    UUID mid = t.mules.get(k);
                    if (mid != null && level.getEntity(mid) instanceof Mule m) {
                        double mx = p[0] + h[0] * TradeWagon.HITCH, mz = p[1] + h[1] * TradeWagon.HITCH;
                        m.setPos(mx, ground(level, mx, mz), mz);
                        m.setYRot(yaw);
                        m.setYHeadRot(yaw);
                        m.setYBodyRot(yaw);
                    }
                }
            }
        });
    }

    /** The army home: its wagons and mules back to the carter, its scouts in. */
    static void home(ServerLevel level, UUID town) {
        Train t = TRAINS.remove(town);
        if (t == null) return;
        for (UUID id : t.carts) { Entity e = level.getEntity(id); if (e != null) e.discard(); }
        for (UUID id : t.mules) { if (id == null) continue; Entity e = level.getEntity(id); if (e != null) e.discard(); }
    }

    /** A hired wagon or mule come back into the world with no army on the road for it (a restart): gone home. */
    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent ev) {
        if (ev.getLevel().isClientSide() || !ev.getEntity().getTags().contains(TAG)) return;
        for (Train t : TRAINS.values()) if (t.carts.contains(ev.getEntity().getUUID()) || t.mules.contains(ev.getEntity().getUUID())) return;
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

    /** Tests: the army's wagons and scouts. */
    public static int[] trainForTests(UUID town) {
        Train t = TRAINS.get(town);
        return t == null ? new int[]{ 0, 0 } : new int[]{ t.carts.size(), t.scouts.size() };
    }
}
