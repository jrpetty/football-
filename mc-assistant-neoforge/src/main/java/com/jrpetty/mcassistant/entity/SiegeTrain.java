package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.entity.siege.SiegeApi;
import com.jrpetty.mcassistant.entity.siege.SiegeEngineEntity;
import com.jrpetty.mcassistant.entity.siege.SiegeRegistry;
import com.jrpetty.mcassistant.village.Ledger;
import com.jrpetty.mcassistant.village.SiegeSpec;
import com.jrpetty.mcassistant.village.SiegeSpec.Ammo;
import com.jrpetty.mcassistant.village.SiegeSpec.Engine;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * [siege408] The army's siege train: its engines from the armoury to the enemy's wall and home again.
 *
 * <p><b>Loaded.</b> When an army musters to take a town, the engines in the armoury and the stores that it has hands for are
 * taken out in their parts, with a dozen shot for each and a cannon's powder, and go on the army's own wagons, one to an
 * engine (MarchTrain draws them, the parts heaped in the bed). They are the army's supply from then on: saved with the
 * campaign, and nobody's stores at home are touched for them again.
 *
 * <p><b>Unpacked.</b> Before the gate each engine's wagon is driven to a place its engine can work from: level, dry, clear
 * ground at the range it throws best at, with nothing standing between it and the wall. There the parts are laid out and its
 * crew, told off out of the ranks (the militia first), put it together; the ram goes on to the gate, the throwers are laid on
 * the wall. The storm waits for them while they are getting somewhere. A crewman lost is made up out of the ranks. Out of
 * shot, the Captain sends home for more, and it comes up by wagon when the road has had its time.
 *
 * <p><b>Packed.</b> The siege over, every engine is unloaded, taken apart by its crew and put back on the wagon that brought
 * it, with whatever shot is left, and it all goes home with the army and back into the stores, each engine as knocked about
 * as it got. An army that breaks and runs has no time for that: what it left standing is the defenders', whose folk take it
 * to pieces and bring it in; one that runs from a field battle leaves its baggage to the victors.
 *
 * <p><b>The defenders</b> bring out their own: a mangonel or a trebuchet on open ground inside the wall, laid on the enemy's
 * engines, a ballista or a cannon looking down the road at the gate.
 *
 * <p><b>Out of sight</b> nothing is unpacked: the train tells in the reckoning of the assault (paper), and spends its shot.
 */
public final class SiegeTrain {

    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();

    private SiegeTrain() {}

    /** An engine in its parts on a wagon. */
    public static final class Load {
        final Engine kind;
        float health;
        /** Where it is to be put up (once a place is found), and when its wagon was sent there. */
        @Nullable BlockPos stand;
        long sentAt = -1, soughtAt = -1000;

        Load(Engine kind, float health) {
            this.kind = kind;
            this.health = health;
        }

        String code() {
            return CODE + kind.id() + "*" + Math.round(health);
        }

        public Engine kind() { return kind; }
        public float health() { return health; }
    }

    /** How an engine in its parts is written among the army's supply (Armies.Army.supplyCode). */
    static final String CODE = "siege:";
    /** Shot carried for each thrower, and the powder for each ball. */
    static final int SHOT_EACH = 14, POTS_EACH = 4, POWDER_A_BALL = 3;
    /** The longest the storm is put off for the engines (ticks), and how long a wagon may take to its engine's place. */
    static final long BOMBARD_MOST = 8000L, WAGON_MOST = 700L;
    /** How long the packing up may take before what is left is left. */
    static final long PACK_MOST = 1600L;
    /** Hands told off to the garrison's engines at most. */
    static final int GARRISON_HANDS = 8;
    /** What the siege works are cut out of (logs), carried with the army: a tower, a ladder. */
    static final int TOWER_LOGS = 10, LADDER_LOGS = 2;

    // ------------------------------------------------------------------ loaded

    /** The order engines are brought (and crewed) in: the ram for the gate, then the throwers by what they are worth. */
    static final Engine[] ORDER = { Engine.RAM, Engine.TREBUCHET, Engine.CANNON, Engine.MANGONEL, Engine.BALLISTA, Engine.BALLISTA, Engine.CANNON };

    static int rank(Engine k) {
        for (int i = 0; i < ORDER.length; i++) if (ORDER[i] == k) return i;
        return ORDER.length;
    }

    /** The engines, their shot and their powder out of the armoury and the stores onto the army's wagons, as many as it has hands for. */
    static void load(ServerLevel level, Villages.Village v, Armies.Army a) {
        int hands = Math.min(SiegeWorks.TRAIN_HANDS, hands(a));
        List<Engine> kinds = new ArrayList<>();
        Map<Engine, Integer> left = new LinkedHashMap<>();
        for (Engine k : ORDER) {
            left.computeIfAbsent(k, x -> SiegeTown.stock(level, v.id(), s -> s.is(SiegeRegistry.engineItem(x))));
            if (left.get(k) <= 0 || kinds.size() >= SiegeApi.maxEnginesPerBattle()) continue;
            left.merge(k, -1, Integer::sum);
            kinds.add(k);
        }
        int[] share = SiegeApi.shares(kinds, hands);
        List<Engine> aboard = new ArrayList<>();
        for (int i = 0; i < kinds.size(); i++) {
            if (share[i] == 0) continue;
            Engine k = kinds.get(i);
            ItemStack parts = SiegeTown.takeOne(level, v.id(), s -> s.is(SiegeRegistry.engineItem(k)));
            if (parts.isEmpty()) continue;
            a.engines.add(new Load(k, SiegeEngineEntity.soundness(k, parts)));
            aboard.add(k);
        }
        if (aboard.isEmpty()) return;
        int shot = 0;
        for (Engine k : aboard) {
            if (!k.throwsShot()) continue;
            int n = aboard(level, v, a, SiegeRegistry.ammoItem(k.usual()), SHOT_EACH);
            shot += n;
            if (k.takes(Ammo.FIRE_POT)) shot += aboard(level, v, a, SiegeRegistry.ammoItem(Ammo.FIRE_POT), POTS_EACH);
            if (k == Engine.CANNON) aboard(level, v, a, Items.GUNPOWDER, n * POWDER_A_BALL);
        }
        Villages.tell(v.id(), level.getDayTime() / 24000L, "the siege train was loaded: " + words(aboard) + " in " + (aboard.size() == 1 ? "its" : "their") + " parts on "
            + (aboard.size() == 1 ? "a wagon" : aboard.size() + " wagons") + (shot > 0 ? ", with " + shot + " shot" : ""));
    }

    /** Up to {@code n} of it out of the armoury and the stores into the army's supply. How many. */
    static int aboard(ServerLevel level, Villages.Village v, Armies.Army a, Item it, int n) {
        int got = Math.min(n, SiegeTown.stock(level, v.id(), s -> s.is(it)));
        if (got <= 0 || !SiegeTown.take(level, v.id(), s -> s.is(it), got)) return 0;
        a.supply.merge(it, got, Integer::sum);
        return got;
    }

    /** The hands an army could spare its engines: its line and its reserve, no officer. */
    static int hands(Armies.Army a) {
        int n = 0;
        for (Armies.Fighter f : a.fighters) {
            if (!f.down() && f.rank == Armies.Rank.NONE && (f.role == com.jrpetty.mcassistant.village.BattleModel.Role.LINE || f.role == com.jrpetty.mcassistant.village.BattleModel.Role.RESERVE)) n++;
        }
        return n;
    }

    /** "a battering ram, a trebuchet and two ballistas". */
    static String words(List<Engine> kinds) {
        Map<Engine, Integer> by = new LinkedHashMap<>();
        for (Engine k : kinds) by.merge(k, 1, Integer::sum);
        List<String> out = new ArrayList<>();
        by.forEach((k, n) -> {
            String t = k.title.toLowerCase(Locale.ROOT);
            out.add(n == 1 ? "a " + t : (n == 2 ? "two " : n == 3 ? "three " : n + " ") + t + "s");
        });
        return out.size() < 2 ? String.join("", out) : String.join(", ", out.subList(0, out.size() - 1)) + " and " + out.get(out.size() - 1);
    }

    /** An engine's parts as a wagon's load is drawn ("item*count;..."). */
    static String parts(Engine k) {
        List<String> out = new ArrayList<>();
        for (SiegeSpec.Line<SiegeSpec.Part> l : k.bill()) out.add(BuiltInRegistries.ITEM.getKey(SiegeRegistry.partItem(l.what())) + "*" + 12 * l.n());
        return String.join(";", out.subList(0, Math.min(6, out.size())));
    }

    /** An engine written among the supply, read back (or null: something else). */
    @Nullable
    static Load read(String one) {
        if (!one.startsWith(CODE)) return null;
        String[] p = one.substring(CODE.length()).split("\\*");
        for (Engine k : Engine.values()) if (k.id().equals(p[0])) return new Load(k, p.length > 1 ? Math.max(1, Math.min(k.health, WarBooks.num(p[1], Math.round(k.health)))) : k.health);
        return null;
    }

    /** Home: every engine out of the wagons into the stores, and whatever was still on its way up brought back. */
    static void unload(ServerLevel level, Armies.Army a) {
        List<Engine> kinds = new ArrayList<>();
        for (Load l : a.engines) {
            SiegeTown.store(level, a.town, SiegeEngineEntity.asItem(l.kind, l.health));
            kinds.add(l.kind);
        }
        a.engines.clear();
        coming(a.town).forEach((it, n) -> put(level, a.town, it, n));
        Ledger.forget(a.town, COMING);
        if (!kinds.isEmpty()) Villages.tell(a.town, level.getDayTime() / 24000L, "the siege train came home, " + words(kinds) + " back in the stores");
    }

    static void put(ServerLevel level, UUID town, Item it, int n) {
        while (n > 0) {
            int k = Math.min(n, it.getDefaultMaxStackSize());
            SiegeTown.store(level, town, new ItemStack(it, k));
            n -= k;
        }
    }

    // ------------------------------------------------------------------ who draws on whose wagons

    /** The army this town's engines at this battle draw on: the one besieging, from home (null: the town's own stores). */
    @Nullable
    static Armies.Army armyOf(@Nullable UUID town, @Nullable String battle) {
        if (town == null || battle == null) return null;
        Campaigns.Campaign c = Campaigns.ofTown(town);
        return c != null && c.a.equals(town) && battle.equals(Ledger.pair(c.a, c.b)) ? c.armies[0] : null;
    }

    static String key(Campaigns.Campaign c) {
        return Ledger.pair(c.a, c.b);
    }

    /** This side's engines in the field at this siege, awake. */
    static List<SiegeEngineEntity> fielded(ServerLevel level, Campaigns.Campaign c, UUID town) {
        List<SiegeEngineEntity> out = SiegeApi.engines(level, town, key(c));
        out.removeIf(e -> e.isRemoved() || e.state() == SiegeEngineEntity.State.BROKEN);
        out.sort(Comparator.comparingInt((SiegeEngineEntity e) -> rank(e.kind())).thenComparing(e -> e.getUUID()));
        return out;
    }

    /** Has the besieger a ram in the field or on its wagons (so none need be made of logs)? */
    static boolean hasRam(ServerLevel level, Campaigns.Campaign c) {
        Armies.Army a = c.armies[0];
        if (a != null) for (Load l : a.engines) if (l.kind == Engine.RAM) return true;
        for (SiegeEngineEntity e : SiegeApi.engines(level, c.a, key(c))) if (e.kind() == Engine.RAM) return true;
        return false;
    }

    // ------------------------------------------------------------------ before the gate

    /**
     * Where the siege is laid: the gate, or a walled town's open gateway (the camp is 28 out from it, Campaigns.siegeCamp).
     * Null for a town with neither gate nor wall: there is nothing there for an engine to break.
     */
    @Nullable
    static BlockPos front(Campaigns.Campaign c) {
        if (c.gate != null) return c.gate;
        if (!Campaigns.walled(c.b) || c.ways.get(0).isEmpty()) return null;
        List<BlockPos> way = c.ways.get(0);
        return way.get(way.size() - 1).relative(c.gateOut.getOpposite(), 28);
    }

    /** A second of the siege camp: the next engine unpacked, the crews made up, shot sent for, the garrison's own at theirs. */
    static void camp(ServerLevel level, Campaigns.Campaign c, SiegeWorks.Siege s) {
        Armies.Army a = c.armies[0];
        if (a == null) return;
        BlockPos gate = front(c);
        boolean seen = gate != null && Campaigns.watched(level, gate) && Arrived.at(level, gate);
        if (!a.engines.isEmpty() && level.getGameTime() % 400 < 20) LOG.info("[MCA-WAR] {} before {}: gate {}, in sight {}, {} engines on the wagons, {} hands for them",
            Villages.name(c.a), Villages.name(c.b), gate == null ? "none" : gate.toShortString(), seen, a.engines.size(), SiegeWorks.trainHands(level, a).size());
        for (SiegeEngineEntity e : fielded(level, c, c.a)) if (!s.engines.contains(e.getUUID())) s.engines.add(e.getUUID());   // after a restart, its own again
        if (seen) {
            unpack(level, c, s, a, gate);
            // The gate in: the ram's crew take it apart there and then and have it off the road before the storm goes through.
            for (SiegeEngineEntity e : fielded(level, c, c.a)) if (e.kind() == Engine.RAM && e.gateDown()) SiegeApi.packUp(e);
            crew(level, a, fielded(level, c, c.a), SiegeWorks.TRAIN_HANDS);
            if (!s.garrisoned) garrison(level, c, s, gate);
            if (c.armies[1] != null) {
                List<SiegeEngineEntity> theirs = fielded(level, c, c.b);
                crew(level, c.armies[1], theirs, GARRISON_HANDS);
                if (level.getGameTime() % 200 < 20) for (SiegeEngineEntity e : theirs) counter(level, c, s, e);
            }
        }
        resupply(level, c, a);
    }

    /** Each engine on its wagons: a place found for it, its wagon sent there, and its parts laid out when it is. */
    static void unpack(ServerLevel level, Campaigns.Campaign c, SiegeWorks.Siege s, Armies.Army a, BlockPos gate) {
        if (a.engines.isEmpty()) return;
        long now = level.getGameTime();
        List<SiegeEngineEntity> up = fielded(level, c, c.a);
        List<Engine> kinds = new ArrayList<>();
        for (SiegeEngineEntity e : up) kinds.add(e.kind());
        List<Load> loads = new ArrayList<>(a.engines);
        loads.removeIf(l -> l.kind == Engine.RAM && (c.gate == null || SiegeWorks.ramGaveGate(c.a)));   // no gate to swing it at, or it is in already
        loads.sort(Comparator.comparingInt(l -> rank(l.kind)));
        for (Load l : loads) kinds.add(l.kind);
        int busy = 0;
        for (SiegeEngineEntity e : up) busy += e.crew().size();
        int[] share = SiegeApi.shares(kinds, Math.min(SiegeWorks.TRAIN_HANDS, busy + SiegeWorks.trainHands(level, a).size()));
        for (int i = 0; i < loads.size(); i++) {
            Load l = loads.get(i);
            if (share[up.size() + i] == 0 || up.size() >= SiegeApi.maxEnginesPerBattle()) continue;    // no hands for it: it stays on its wagon
            if (l.stand == null) {
                if (now - l.soughtAt < 400) continue;
                l.soughtAt = now;
                l.stand = stand(level, c, s, a, l.kind, gate);
                if (l.stand == null) {
                    WarCommand.note(c.a, "siege", "no ground before the gate for the " + l.kind.title.toLowerCase(Locale.ROOT) + ": it waits on its wagon");
                    LOG.info("[MCA-WAR] {}: no ground before {}'s gate at {} for the {}", Villages.name(c.a), Villages.name(c.b), gate.toShortString(), l.kind.id());
                    continue;
                }
                l.sentAt = now;
                MarchTrain.Cart k = MarchTrain.cartOf(a.town, l);
                if (k != null) k.stand = l.stand;
            }
            MarchTrain.Cart k = MarchTrain.cartOf(a.town, l);
            if (k != null && !k.there() && now - l.sentAt < WAGON_MOST && !Campaigns.hurried()) continue;
            a.engines.remove(l);
            SiegeEngineEntity e = SiegeApi.unpack(level, a.town, l.kind, l.health, l.stand, s.gateOut.getOpposite().toYRot(), key(c));
            s.engines.add(e.getUUID());
            if (k != null) {                                                        // its wagon stands behind it, empty, till it is wanted
                k.load = null;
                k.engine = e.getUUID();
                k.stand = l.stand.relative(s.gateOut, l.kind == Engine.TREBUCHET ? 10 : 7);
                MarchTrain.show(level, k);
            }
            lay(e, gate, s.gateOut);
            String what = l.kind.title.toLowerCase(Locale.ROOT);
            LOG.info("[MCA-WAR] {} unpacks a {} at {} before {}'s gate at {} ({} hands free)", Villages.name(c.a), l.kind.id(), l.stand.toShortString(),
                Villages.name(c.b), gate.toShortString(), SiegeWorks.trainHands(level, a).size());
            WarCommand.note(c.a, "siege", "the " + what + " was unloaded before the gate; its crew are putting it together");
            WarCommand.note(c.b, "siege", "the enemy are putting up a " + what + " before the gate");
            up = fielded(level, c, c.a);
            return;                                                                 // one a second
        }
    }

    /** Laid on its work: the ram on the gate, a thrower on the wall to one side of it. */
    static void lay(SiegeEngineEntity e, BlockPos gate, Direction out) {
        if (e.kind() == Engine.RAM) {
            SiegeApi.ram(e, gate);
            return;
        }
        SiegeApi.target(e, Vec3.atCenterOf(mark(gate, out, e.blockPosition())));
        SiegeApi.fireAtWill(e);
    }

    /** The wall a few blocks to the engine's own side of the gate, at its middle height. */
    static BlockPos mark(BlockPos gate, Direction out, BlockPos from) {
        Direction across = out.getClockWise();
        int side = (from.getX() - gate.getX()) * across.getStepX() + (from.getZ() - gate.getZ()) * across.getStepZ();
        return gate.relative(across, side >= 0 ? 4 : -4).above(2);
    }

    /**
     * Where this engine can work from, out from the gate: at the range it throws best at if it can (then nearer and further,
     * to one side and the other), on level, dry, open ground clear of the others, its shot landing where it is laid. Null: nowhere.
     */
    @Nullable
    static BlockPos stand(ServerLevel level, Campaigns.Campaign c, SiegeWorks.Siege s, Armies.Army a, Engine k, BlockPos gate) {
        Direction out = s.gateOut, across = out.getClockWise();
        List<BlockPos> taken = new ArrayList<>();
        for (SiegeEngineEntity e : fielded(level, c, c.a)) taken.add(e.blockPosition());
        for (Load l : a.engines) if (l.stand != null) taken.add(l.stand);
        if (k == Engine.RAM) {
            for (int d : new int[]{ 14, 12, 16, 18, 10, 20 }) for (int side : new int[]{ 0, 2, -2, 4, -4 }) {
                BlockPos at = ground(level, gate.relative(out, d).relative(across, side));
                if (at != null && clear(at, taken, 5) && SiegeApi.standable(level, k, at, null)) return at;
            }
            return null;
        }
        double[] r = k.reach(k.usual());
        double best = Math.max(r[0] + 2, Math.min(r[1] - 6, r[0] + (r[1] - r[0]) * 0.4));
        int tries = 0;
        for (int step : new int[]{ 0, -1, 1, -2, 2, 3, -3 }) {
            double d = best + step * Math.max(4, (r[1] - r[0]) / 8);
            if (d < Math.max(24, r[0] + 1) || d > r[1] - 3) continue;
            for (int side : new int[]{ 6, -6, 12, -12, 18, -18, 26, -26 }) {
                BlockPos at = ground(level, gate.relative(out, (int) Math.round(d)).relative(across, side));
                if (at == null || !clear(at, taken, 7) || !SiegeApi.standable(level, k, at, null)) continue;
                if (tries++ > 40) return null;
                if (SiegeApi.standable(level, k, at, Vec3.atCenterOf(mark(gate, out, at)))) return at;
            }
        }
        return null;
    }

    @Nullable
    static BlockPos ground(ServerLevel level, BlockPos p) {
        if (!Arrived.at(level, p)) return null;
        return new BlockPos(p.getX(), level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, p.getX(), p.getZ()), p.getZ());
    }

    static boolean clear(BlockPos at, List<BlockPos> taken, int apart) {
        for (BlockPos t : taken) {
            double dx = t.getX() - at.getX(), dz = t.getZ() - at.getZ();
            if (dx * dx + dz * dz < apart * apart) return false;
        }
        return true;
    }

    /**
     * The engines' crews made up out of the ranks, the ram's first: every second, so a man who falls at his post has another
     * in his place while there is one. Hands are kept back for an engine whose wagon is on its way to its ground, and one with
     * more than its share gives them up to one with less. An engine whose work is done (the gate in, or a ram stuck fast) lets
     * its hands go back to the line.
     */
    static void crew(ServerLevel level, Armies.Army a, List<SiegeEngineEntity> engines, int most) {
        List<SiegeEngineEntity> want = new ArrayList<>();
        int busy = 0;
        for (SiegeEngineEntity e : engines) {
            if (e.kind() == Engine.RAM && e.state() != SiegeEngineEntity.State.PACKING && (e.gateDown() || SiegeApi.stuck(e))) {
                if (!e.crew().isEmpty()) SiegeApi.release(e);
                continue;
            }
            want.add(e);
            busy += e.crew().size();
        }
        if (want.isEmpty()) return;
        List<VillageFolkEntity> hands = SiegeWorks.trainHands(level, a);
        List<Engine> kinds = new ArrayList<>();
        for (SiegeEngineEntity e : want) kinds.add(e.kind());
        for (Load l : a.engines) if (l.stand != null) kinds.add(l.kind);
        int[] share = SiegeApi.shares(kinds, Math.min(most, busy + hands.size()));
        boolean short_ = false;
        for (int i = 0; i < want.size(); i++) short_ |= want.get(i).crew().size() < share[i];
        if (short_ && hands.isEmpty()) {
            for (int i = 0; i < want.size(); i++) {
                List<UUID> on = new ArrayList<>(want.get(i).crew());
                for (int k = on.size() - 1; k >= share[i]; k--) {
                    if (!(level.getEntity(on.get(k)) instanceof VillageFolkEntity f)) continue;
                    SiegeApi.release(f);
                    hands.add(f);
                }
            }
        }
        if (hands.isEmpty()) return;
        for (int i = 0; i < want.size(); i++) {
            SiegeEngineEntity e = want.get(i);
            List<VillageFolkEntity> on = new ArrayList<>();
            while (e.crew().size() + on.size() < share[i] && !hands.isEmpty()) {
                VillageFolkEntity near = Collections.min(hands, Comparator.comparingDouble(f -> f.distanceToSqr(e)));
                hands.remove(near);
                on.add(near);
            }
            if (!on.isEmpty()) SiegeApi.crew(e, on);
        }
    }

    /**
     * Does the storm wait on the engines? While they are being put up or have shot to throw (or the ram is on its way), there is
     * no way in yet, and it has not gone on too long; never against the order to storm.
     */
    static boolean holdsStorm(ServerLevel level, Campaigns.Campaign c) {
        SiegeWorks.Siege s = SiegeWorks.of(c.a);
        if (s == null || WarOrders.of(c.a).siege() == WarOrders.Order.STORM) return false;
        if (level.getGameTime() - c.stageAt >= Campaigns.soon(BOMBARD_MOST)) return false;
        if (wayIn(c)) return false;
        BlockPos gate = front(c);
        if (gate == null || !Campaigns.watched(level, gate)) return false;
        for (SiegeEngineEntity e : fielded(level, c, c.a)) {
            if (e.state() == SiegeEngineEntity.State.BUILDING) return true;
            if (e.kind() == Engine.RAM ? !e.gateDown() && !SiegeApi.stuck(e) : SiegeApi.ammo(e) > 0 && e.target() != null) return true;
        }
        if (c.armies[0] != null) for (Load l : c.armies[0].engines) if (l.stand != null) return true;
        return false;
    }

    /** Is there a way into the town: its gate in, or a breach, a ladder or the tower at its wall? */
    static boolean wayIn(Campaigns.Campaign c) {
        SiegeWorks.Siege s = SiegeWorks.of(c.a);
        return s != null && (SiegeWorks.ramGaveGate(c.a) || !SiegeWorks.climbs(s).isEmpty());
    }

    /** The storm gone in: the throwers cease, for their own men are at the wall now. */
    static void storm(ServerLevel level, Campaigns.Campaign c) {
        if (c.battle == null || !c.battle.gateDown) return;
        for (SiegeEngineEntity e : fielded(level, c, c.a)) {
            if (e.kind() == Engine.RAM || e.order() == SiegeEngineEntity.Order.CEASE || e.state() == SiegeEngineEntity.State.PACKING) continue;
            SiegeApi.cease(e);
        }
        SiegeWorks.Siege s = SiegeWorks.of(c.a);
        if (s != null) for (SiegeEngineEntity e : fielded(level, c, c.b)) counter(level, c, s, e);             // the garrison's on the gate as they come through
        if (c.armies[0] != null) crew(level, c.armies[0], fielded(level, c, c.a), SiegeWorks.TRAIN_HANDS);     // the ram's hands into the line
    }

    // ------------------------------------------------------------------ more shot from home

    /** The load on its way up to the army: "the tick it comes|id*n,id*n". */
    static final String COMING = "siege.coming";

    static Map<Item, Integer> coming(UUID town) {
        Map<Item, Integer> out = new LinkedHashMap<>();
        String note = Ledger.note(town, COMING);
        if (note == null || !note.contains("|")) return out;
        for (String one : note.substring(note.indexOf('|') + 1).split(",")) {
            String[] p = one.split("\\*");
            ResourceLocation id = p.length < 2 ? null : ResourceLocation.tryParse(p[0]);
            if (id != null && BuiltInRegistries.ITEM.containsKey(id)) out.merge(BuiltInRegistries.ITEM.get(id), (int) WarBooks.num(p[1], 0), Integer::sum);
        }
        return out;
    }

    /** Short of shot, a wagon sent for more out of the stores at home: it comes when it has had time on the road. */
    static void resupply(ServerLevel level, Campaigns.Campaign c, Armies.Army a) {
        long now = level.getGameTime(), day = level.getDayTime() / 24000L;
        String note = Ledger.note(c.a, COMING);
        if (note != null && !note.isEmpty()) {
            long at = WarBooks.num(note.substring(0, Math.max(0, note.indexOf('|'))), 0);
            if (now < at) return;
            Map<Item, Integer> load = coming(c.a);
            load.forEach((it, n) -> a.supply.merge(it, n, Integer::sum));
            Ledger.forget(c.a, COMING);
            MarchTrain.arrives(c, 0);
            Villages.tell(c.a, day, "a wagon came up to the army with " + shotWords(load));
            WarCommand.note(c.a, "siege", "more shot came up from home: " + shotWords(load));
            return;
        }
        if (now % 600 >= 20) return;
        Map<Item, Integer> load = new LinkedHashMap<>();
        for (SiegeEngineEntity e : fielded(level, c, c.a)) {
            if (!e.kind().throwsShot() || SiegeApi.ammo(e) > 3) continue;
            Item it = SiegeRegistry.ammoItem(e.kind().usual());
            if (a.carried(it) > 0 || load.containsKey(it)) continue;
            int n = Math.min(SHOT_EACH, SiegeTown.stock(level, c.a, s -> s.is(it)));
            if (n <= 0 || !SiegeTown.take(level, c.a, s -> s.is(it), n)) continue;
            load.put(it, n);
            if (e.kind() != Engine.CANNON) continue;
            int p = Math.min(n * POWDER_A_BALL, SiegeTown.stock(level, c.a, s -> s.is(Items.GUNPOWDER)));
            if (p > 0 && SiegeTown.take(level, c.a, s -> s.is(Items.GUNPOWDER), p)) load.put(Items.GUNPOWDER, p);
        }
        if (load.isEmpty()) return;
        Villages.Village home = c.town(0);
        double far = home == null || c.ways.get(0).isEmpty() ? 0 : Math.sqrt(home.centre().distSqr(c.head(0)));
        long at = now + Campaigns.soon(Math.max(600L, (long) (far / Campaigns.PACE)));
        List<String> code = new ArrayList<>();
        load.forEach((it, n) -> code.add(BuiltInRegistries.ITEM.getKey(it) + "*" + n));
        Ledger.note(c.a, COMING, at + "|" + String.join(",", code));
        Villages.tell(c.a, day, "the army sent home for shot, and a wagon went out with " + shotWords(load));
    }

    static String shotWords(Map<Item, Integer> load) {
        List<String> out = new ArrayList<>();
        load.forEach((it, n) -> out.add(n + " " + new ItemStack(it).getHoverName().getString().toLowerCase(Locale.ROOT) + (n == 1 || it == Items.GUNPOWDER ? "" : "s")));
        return String.join(" and ", out);
    }

    // ------------------------------------------------------------------ the garrison's own

    /** The defenders' engines out of their armoury and put up inside the wall, once, as there is room and hands for them. */
    static void garrison(ServerLevel level, Campaigns.Campaign c, SiegeWorks.Siege s, BlockPos gate) {
        Armies.Army d = c.armies[1];
        if (d == null) return;
        s.garrisoned = true;
        int hands = Math.min(GARRISON_HANDS, SiegeWorks.trainHands(level, d).size());
        List<BlockPos> taken = new ArrayList<>();
        List<Engine> up = new ArrayList<>();
        for (Engine k : new Engine[]{ Engine.MANGONEL, Engine.BALLISTA, Engine.TREBUCHET, Engine.CANNON }) {
            if (hands < 2 || up.size() >= SiegeApi.maxEnginesPerBattle()) break;
            if (SiegeTown.stock(level, c.b, x -> x.is(SiegeRegistry.engineItem(k))) <= 0) continue;
            BlockPos at = inside(level, c, s, k, gate, taken);
            if (at == null) continue;
            Direction out = s.gateOut;
            SiegeEngineEntity e = SiegeApi.deploy(level, c.b, SiegeApi.Engine.valueOf(k.name()), at, out.toYRot(), key(c));
            if (e == null) continue;
            taken.add(at);
            up.add(k);
            hands -= 2;
            counter(level, c, s, e);
        }
        if (up.isEmpty()) return;
        Villages.tell(c.b, level.getDayTime() / 24000L, "we brought our own engines out against them: " + words(up) + " inside the wall");
        WarCommand.note(c.b, "siege", "our own engines put up inside the wall: " + words(up));
    }

    /**
     * Room for one of the garrison's inside the wall: a lobbed shot's anywhere open that it can drop on the enemy's camp from,
     * a flat one's on the road in from the gate, looking out through it.
     */
    @Nullable
    static BlockPos inside(ServerLevel level, Campaigns.Campaign c, SiegeWorks.Siege s, Engine k, BlockPos gate, List<BlockPos> taken) {
        Direction out = s.gateOut, in = out.getOpposite(), across = out.getClockWise();
        boolean flat = k == Engine.BALLISTA || k == Engine.CANNON;
        Vec3 camp = Vec3.atBottomCenterOf(c.head(0));
        double[] r = k.reach(k.usual());
        int tries = 0;
        for (int d = flat ? 14 : 10; d <= (flat ? 34 : 70); d += flat ? 3 : 6) {
            for (int side : flat ? new int[]{ 0, 1, -1 } : new int[]{ 0, 8, -8, 16, -16, 24, -24, 32, -32 }) {
                BlockPos at = ground(level, gate.relative(in, d).relative(across, side));
                if (at == null || Math.abs(at.getY() - gate.getY()) > 6 || !clear(at, taken, 6) || !SiegeApi.standable(level, k, at, null)) continue;
                if (flat) return at;
                if (tries++ > 30) return null;
                double far = Math.sqrt(at.distToCenterSqr(camp.x, at.getY(), camp.z));
                Vec3 mark = far < r[0] + 1 || far > r[1] - 1 ? Vec3.atBottomCenterOf(ground(level, at.relative(out, (int) Math.round((r[0] + r[1]) / 2))) == null
                    ? at : ground(level, at.relative(out, (int) Math.round((r[0] + r[1]) / 2)))) : camp;
                if (SiegeApi.standable(level, k, at, mark)) return at;
            }
        }
        return null;
    }

    /** One of the garrison's laid on what it can reach that matters most: their engines, the tower, then the camp; a flat one on the gate. */
    static void counter(ServerLevel level, Campaigns.Campaign c, SiegeWorks.Siege s, SiegeEngineEntity e) {
        if (e.state() == SiegeEngineEntity.State.PACKING || !e.kind().throwsShot()) return;
        BlockPos gate = front(c);
        if (gate == null) return;
        if (e.kind() == Engine.BALLISTA || e.kind() == Engine.CANNON) {
            // Down the road through the gate: it holds its shot till the gate is in, then looses at whoever comes through.
            boolean open = c.battle != null && c.battle.gateDown || SiegeWorks.ramGaveGate(c.a);
            SiegeApi.aim(e, Armies.yawTo(s.gateOut.getStepX(), s.gateOut.getStepZ()), 0, e.kind() == Engine.BALLISTA ? 3 : 2);
            if (open && lane(level, c, e, s.gateOut)) SiegeApi.fireAsLaid(e);
            else SiegeApi.hold(e);
            return;
        }
        List<SiegeEngineEntity> theirs = fielded(level, c, c.a);
        theirs.removeIf(x -> x.kind() == Engine.RAM || x.blockPosition().distSqr(gate) < 20 * 20);        // too near our own wall
        theirs.sort(Comparator.comparingInt(x -> rank(x.kind())));
        for (SiegeEngineEntity x : theirs) {
            if (!SiegeApi.aim(e, x.position())) continue;
            SiegeApi.target(e, x);
            SiegeApi.fireAtWill(e);
            return;
        }
        Vec3 at = c.head(0) == null ? null : Vec3.atBottomCenterOf(ground(level, c.head(0)) == null ? c.head(0) : ground(level, c.head(0)));
        if (at != null && SiegeApi.aim(e, at)) {
            SiegeApi.target(e, at);
            SiegeApi.fireAtWill(e);
        } else SiegeApi.cease(e);
    }

    /** Is there an enemy in front of a flat-shooting engine, and none of its own side in the way (out to forty blocks, three across)? */
    static boolean lane(ServerLevel level, Campaigns.Campaign c, SiegeEngineEntity e, Direction out) {
        boolean foe = false;
        net.minecraft.world.phys.AABB box = new net.minecraft.world.phys.AABB(e.position(), e.position().add(out.getStepX() * 40, 0, out.getStepZ() * 40)).inflate(1.8, 3.0, 1.8);
        for (VillageFolkEntity f : level.getEntitiesOfClass(VillageFolkEntity.class, box, x -> x.isAlive() && !e.crew().contains(x.getUUID()))) {
            Armies.Fighter x = Armies.fighter(f.getUUID());
            if (x == null || !x.town.equals(c.a) && !(x.army != null && x.army.town.equals(c.a))) return false;
            if (!x.down()) foe = true;
        }
        return foe && level.getEntitiesOfClass(net.minecraft.world.entity.player.Player.class, box, p -> !p.isSpectator() && !c.a.equals(Armies.sideOf(p))).isEmpty();
    }

    // ------------------------------------------------------------------ packed up

    /** The siege over: is there anything standing to pack up first (both sides'), with somebody to do it and somebody to see it? */
    static boolean toPack(ServerLevel level, Campaigns.Campaign c) {
        BlockPos gate = front(c);
        boolean seen = gate != null && Campaigns.watched(level, gate);
        boolean any = false;
        for (int i = 0; i < 2; i++) {
            UUID town = i == 0 ? c.a : c.b;
            for (SiegeEngineEntity e : fielded(level, c, town)) {
                if (!seen || c.armies[i] == null || c.armies[i].standing() < 2) packed(level, e);        // out of sight: it is simply done
                else {
                    SiegeApi.packUp(e);
                    any = true;
                }
            }
        }
        if (any) for (int i = 0; i < 2; i++) if (c.armies[i] != null && !fielded(level, c, i == 0 ? c.a : c.b).isEmpty()) {
            Villages.tell(i == 0 ? c.a : c.b, level.getDayTime() / 24000L, "our crews are packing up the engines");
        }
        return any;
    }

    /** A second of the packing up: the crews made up and at it. Whether it is all done (or has gone on long enough). */
    static boolean packing(ServerLevel level, Campaigns.Campaign c) {
        boolean done = true, late = level.getGameTime() >= c.nextAt;
        for (int i = 0; i < 2; i++) {
            List<SiegeEngineEntity> left = fielded(level, c, i == 0 ? c.a : c.b);
            for (SiegeEngineEntity e : new ArrayList<>(left)) {
                if (late || c.armies[i] == null) {
                    packed(level, e);
                    left.remove(e);
                } else if (e.state() != SiegeEngineEntity.State.PACKING) SiegeApi.packUp(e);
            }
            if (left.isEmpty()) continue;
            done = false;
            crew(level, c.armies[i], left, SiegeWorks.TRAIN_HANDS);
        }
        return done;
    }

    /** Down to its parts: onto the wagon that brought it, its shot with it, or into the stores of the town it is (or has become). */
    public static void packed(ServerLevel level, SiegeEngineEntity e) {
        Engine kind = e.kind();
        float health = e.health();
        UUID town = e.town(), id = e.getUUID();
        boolean stray = SiegeApi.stray(e);
        String battle = e.battle();
        List<ItemStack> all = SiegeApi.takeApart(e);
        if (town == null) {
            for (ItemStack s : all) e.spawnAtLocation(s);
            return;
        }
        Armies.Army a = armyOf(town, battle);
        if (a == null) {
            for (ItemStack s : all) SiegeTown.store(level, town, s);
            if (stray) Villages.tell(town, level.getDayTime() / 24000L, "the " + kind.title.toLowerCase(Locale.ROOT) + " left in the field was taken to pieces and brought into our stores");
            return;
        }
        Load l = new Load(kind, health);
        a.engines.add(l);
        for (ItemStack s : all) if (!s.is(SiegeRegistry.engineItem(kind))) a.supply.merge(s.getItem(), s.getCount(), Integer::sum);
        MarchTrain.Cart k = MarchTrain.broughtBy(town, id);
        if (k != null) {
            k.engine = null;
            k.load = l;
            k.stand = null;
            MarchTrain.show(level, k);
        }
    }

    // ------------------------------------------------------------------ left behind

    /** The storm broken and the besiegers running: what they had standing before the wall is the town's. */
    static void abandon(ServerLevel level, Campaigns.Campaign c) {
        List<Engine> lost = new ArrayList<>();
        for (SiegeEngineEntity e : fielded(level, c, c.a)) {
            lost.add(e.kind());
            leave(e, c.b);
        }
        Armies.Army a = c.armies[0];
        if (a != null && lost.isEmpty() && !a.engines.isEmpty()) {                 // fought out of sight: they stood before the wall all the same
            for (Load l : a.engines) {
                lost.add(l.kind);
                SiegeTown.store(level, c.b, SiegeEngineEntity.asItem(l.kind, l.health));
            }
            a.engines.clear();
            shotTo(a, (it, n) -> put(level, c.b, it, n));
        }
        if (lost.isEmpty()) return;
        long day = level.getDayTime() / 24000L;
        Villages.tell(c.a, day, "our army ran, and left " + words(lost) + " standing before " + Villages.name(c.b) + "'s wall");
        Villages.tell(c.b, day, Villages.name(c.a) + "'s army ran and left " + words(lost) + " behind: ours now");
        WarBooks.course(c.b, c.a, day, "we took " + words(lost) + " they left before our wall");
    }

    /** An army broken in the field: its baggage, engines, shot and all, goes to the side that held it. */
    static void baggage(ServerLevel level, Campaigns.Campaign c, int loser) {
        Armies.Army from = c.armies[loser], to = c.armies[1 - loser];
        if (from == null || to == null || from.engines.isEmpty()) return;
        List<Engine> lost = new ArrayList<>();
        for (Load l : from.engines) {
            Load m = new Load(l.kind, l.health);
            to.engines.add(m);
            lost.add(l.kind);
        }
        from.engines.clear();
        shotTo(from, (it, n) -> to.supply.merge(it, n, Integer::sum));
        long day = level.getDayTime() / 24000L;
        Villages.tell(from.town, day, "our siege train was lost with the field: " + words(lost));
        Villages.tell(to.town, day, "we took " + Villages.name(from.town) + "'s siege train on the field: " + words(lost));
        WarBooks.course(to.town, from.town, day, "we took their siege train on the field: " + words(lost));
    }

    private static void shotTo(Armies.Army a, java.util.function.BiConsumer<Item, Integer> to) {
        for (Ammo m : Ammo.values()) {
            int n = a.carried(SiegeRegistry.ammoItem(m));
            if (n > 0 && a.use(SiegeRegistry.ammoItem(m), n)) to.accept(SiegeRegistry.ammoItem(m), n);
        }
        int p = a.carried(Items.GUNPOWDER);
        if (p > 0 && a.use(Items.GUNPOWDER, p)) to.accept(Items.GUNPOWDER, p);
    }

    static void leave(SiegeEngineEntity e, UUID to) {
        SiegeApi.release(e);
        SiegeApi.leave(e, to);
    }

    /**
     * A town's engine's own second (called from its tick): one with no siege and no campaign to belong to any more is whoever's
     * ground it stands on, and is packed up and taken in by the folk there; and that work's hands.
     */
    public static void engine(ServerLevel level, SiegeEngineEntity e) {
        if (e.town() == null || e.owner() != null || (level.getGameTime() + e.getId()) % 40 != 0 || !Campaigns.loaded()) return;
        if (!SiegeApi.stray(e)) {
            if (e.battle() == null || e.tickCount < 400) return;
            String[] pair = e.battle().split("\\|");
            if (pair.length != 2) return;                                            // staged, or a test's own
            Campaigns.Campaign c = Campaigns.ofTown(e.town());
            if (c != null && key(c).equals(e.battle()) && c.stage != Campaigns.Stage.HOME && c.stage != Campaigns.Stage.DONE) return;
            for (SiegeWorks.Siege s : SiegeWorks.all()) if (SiegeWorks.key(s).equals(e.battle())) return;
            UUID other = e.town().toString().equals(pair[0]) ? id(pair[1]) : id(pair[0]), here = SiegeTown.ownerAt(level, e.blockPosition());
            UUID to = here != null && here.equals(other) ? other : nearer(e.blockPosition(), e.town(), other);
            if (!to.equals(e.town())) Villages.tell(to, level.getDayTime() / 24000L, Villages.name(e.town()) + "'s army left a "
                + e.kind().title.toLowerCase(Locale.ROOT) + " behind: ours now");
            leave(e, to);
            return;
        }
        if (e.state() != SiegeEngineEntity.State.PACKING) SiegeApi.packUp(e);
        if (e.crew().size() >= 3 || Clock.night(level)) return;
        List<VillageFolkEntity> near = SiegeTown.folk(level, e.town());
        near.removeIf(f -> f.isBaby() || f.isSleeping() || Armies.inLine(f) || SiegeApi.isCrew(f) || f.talkPartner() != null || f.distanceToSqr(e) > 120 * 120);
        near.sort(Comparator.comparingInt((VillageFolkEntity f) -> f.stationTask() == AssistantEntity.StationTask.GUARD ? 0 : 1).thenComparingDouble(f -> f.distanceToSqr(e)));
        if (!near.isEmpty()) SiegeApi.crew(e, near.subList(0, Math.min(3 - e.crew().size(), near.size())));
    }

    @Nullable
    private static UUID id(String s) {
        try {
            return UUID.fromString(s);
        } catch (IllegalArgumentException x) {
            return null;
        }
    }

    private static UUID nearer(BlockPos at, UUID own, @Nullable UUID other) {
        Villages.Village a = Villages.get(own), b = other == null ? null : Villages.get(other);
        if (b == null) return own;
        return a == null || b.centre().distSqr(at) < a.centre().distSqr(at) ? other : own;
    }

    // ------------------------------------------------------------------ out of sight

    /** What the train is worth in an assault nobody sees: heart out of the defenders behind their wall (the shot it throws spent). */
    static int paper(ServerLevel level, Campaigns.Campaign c) {
        Armies.Army a = c.armies[0];
        if (a == null) return 0;
        int worth = 0;
        List<Engine> kinds = new ArrayList<>();
        for (Load l : a.engines) kinds.add(l.kind);
        for (SiegeEngineEntity e : fielded(level, c, c.a)) kinds.add(e.kind());
        for (Engine k : kinds) {
            if (k == Engine.RAM) {
                worth += 6;
                continue;
            }
            Item it = SiegeRegistry.ammoItem(k.usual());
            int n = Math.min(8, a.carried(it));
            if (k == Engine.CANNON) n = Math.min(n, a.carried(Items.GUNPOWDER) / POWDER_A_BALL);
            if (n <= 0) continue;
            a.use(it, n);
            if (k == Engine.CANNON) a.use(Items.GUNPOWDER, n * POWDER_A_BALL);
            worth += switch (k) {
                case TREBUCHET, CANNON -> 7;
                case MANGONEL -> 5;
                default -> 3;
            } * n / 8;
        }
        return Math.min(22, worth);
    }

    /** Has the besieger anything to break in with, on its wagons or in the field? */
    static boolean any(ServerLevel level, Campaigns.Campaign c) {
        return c.armies[0] != null && !c.armies[0].engines.isEmpty() || !fielded(level, c, c.a).isEmpty();
    }

    // ------------------------------------------------------------------ worth waiting for

    /** Has this town the making of an engine or two in hand, and too few yet to march on a wall with? */
    static boolean making(ServerLevel level, UUID town) {
        int have = 0;
        for (Engine k : Engine.values()) have += SiegeTown.stock(level, town, s -> s.is(SiegeRegistry.engineItem(k)));
        return have < 2 && SiegeApi.making(level, town);
    }

    // ------------------------------------------------------------------ how it stands

    /** How the train stands, for the war's page: "a trebuchet at work, a ram being put together, two on the wagons". */
    static String status(ServerLevel level, Campaigns.Campaign c) {
        List<String> out = new ArrayList<>();
        for (SiegeEngineEntity e : fielded(level, c, c.a)) {
            String t = "the " + e.kind().title.toLowerCase(Locale.ROOT);
            out.add(switch (e.state()) {
                case BUILDING -> t + " being put together";
                case PACKING -> t + " being packed up";
                default -> e.kind() == Engine.RAM ? e.gateDown() ? t + "'s work done" : t + " at the gate" : SiegeApi.ammo(e) == 0 ? t + " out of shot" : t + " at work";
            });
        }
        int n = c.armies[0] == null ? 0 : c.armies[0].engines.size();
        if (n > 0) out.add(n + (n == 1 ? " engine" : " engines") + " on the wagons");
        return String.join(", ", out);
    }

    /** Tests: the engines on this army's wagons. */
    public static List<Load> loadsForTests(Armies.Army a) {
        return new ArrayList<>(a.engines);
    }

    /** Tests: this side's engines in the field at this siege. */
    public static List<SiegeEngineEntity> fieldedForTests(ServerLevel level, Campaigns.Campaign c, UUID town) {
        return fielded(level, c, town);
    }

    /** Tests: what an army carries, as it is saved. */
    public static String supplyForTests(Armies.Army a) {
        return a.supplyCode();
    }

    /** Tests: how sore the wrongs between two towns keep them, a day. */
    public static int sorenessForTests(UUID x, UUID y, long day) {
        return WarAndPeace.soreness(x, y, day);
    }

    /** Tests: how the train stands, in words. */
    public static String statusForTests(ServerLevel level, Campaigns.Campaign c) {
        return status(level, c);
    }
}
