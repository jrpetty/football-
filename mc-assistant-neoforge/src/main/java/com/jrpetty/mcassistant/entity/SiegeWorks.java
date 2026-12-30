package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.McAssistantMod;
import com.jrpetty.mcassistant.entity.siege.SiegeApi;
import com.jrpetty.mcassistant.entity.siege.SiegeEngineEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [battle] A siege's works: the tower, the ladders, the mine, the engines and the ram; and the defenders' answers, the oil,
 * the arrow slits and the sally.
 *
 * <p><b>The wall.</b> Found by walking in from the besiegers' camp toward the town's heart till the ground stands four
 * blocks high and more (the town wall, or any wall): its outer face, the top of its parapet and its walkway behind, and
 * the crenels (the gaps in the parapet a man climbs through), which is where a ladder or a tower goes.
 *
 * <p><b>The siege tower.</b> Built out of sight of the wall (twenty-odd blocks out) by the engineers: a frame of spruce on
 * four dark oak wheels, three blocks square and as tall as the walkway, braced, floored half way and at the top, its face
 * to the wall hung with wet hides against fire arrows, the army's banner at its top and a drawbridge standing up at its
 * front. Then it is rolled at a walk (a block a second) up to the wall, the engineers pushing behind, its wheels turning,
 * its timbers creaking; a pace from the wall it stops, and the drawbridge comes down onto the parapet with a crash. A
 * ladder inside goes up to its top floor, and the bridge reaches the crenel: the assault goes up it and onto the walk.
 *
 * <p><b>Scaling ladders.</b> Carried up by two engineers each, laid at the foot of the wall, then swung up against it,
 * their hooks over the battlements; then climbed, rung by rung (the game's own climbing), and over the crenel.
 *
 * <p><b>The mine.</b> Sappers dig in from a pit a few blocks out, a gallery two high under the wall, propped with timber as
 * they go; under the wall they fire the props, and the stretch of wall over the gallery comes down into it, a scatter of
 * rubble and a cloud of dust, the stones each side cracked: a breach. Every block of it written down (WarDamage) and put
 * back after the peace.
 *
 * <p><b>Engines and the ram.</b> The town's siege train (entity/siege/SiegeApi.siegeTrain): every engine its carpenters
 * have built for the war, brought out of its stores when the camp is pitched, drawn up before the gate, crewed out of the
 * army's line (the militia first), the throwers firing at will on the wall either side of the gate, the ram pushed to the
 * gate and swung till it gives (then the assault goes in through it: Battles.Battle.batter hears it). On a fire-at order
 * the engines are laid on the Captain's mark. A town with no engines built has the old ram of three logs
 * (Battlefields.ram) and the works.
 *
 * <p><b>The defenders.</b> Oil boiled over the gate is poured through the murder holes on anybody at the gate (a cauldron
 * tipped, a cloud of steam, scalded and set alight); the archers on the wall shoot out of the crenels and the arrow slits,
 * a flash at each slit as it looses; a strong garrison sallies out at the engineers and goes back in.
 *
 * <p><b>Safety.</b> Nothing is broken where the wars may not break it (WarSafety): with siege damage off or the town a
 * player's, no mine is dug and no wall comes down, and the ladders and the tower stand on their own ground only.
 */
@EventBusSubscriber(modid = McAssistantMod.MODID)
public final class SiegeWorks {

    private SiegeWorks() {}

    /** How far out the tower is built; its pace (blocks a tick); the gallery's dig (ticks a block). */
    static final double TOWER_START = 20.0, TOWER_PACE = 0.05;
    static final int DIG_EVERY = 500;
    /** A wall is this high (blocks over the ground outside it) and more. */
    static final int WALL_LEAST = 4;
    /** The ladder's swing up, in steps (each eased over a few ticks). */
    static final int RAISE_STEPS = 6, RAISE_TICKS = 5;

    // ------------------------------------------------------------------ the wall

    /**
     * A wall's face where a work goes: the face column (its outer column, at a crenel where there is one), the way in, the
     * ground outside, the top of the parapet and the floor of the walk (the level a man stands at on the walk).
     */
    public record Face(BlockPos column, Direction in, int ground, int top, int walk) {
        /** The cell outside the face, so many out. */
        public BlockPos out(int n) { return new BlockPos(column.getX(), ground, column.getZ()).relative(in.getOpposite(), n); }
        /** A spot on the walk behind the parapet. */
        public BlockPos onWalk() { return new BlockPos(column.getX(), walk, column.getZ()).relative(in, 1); }
        /** How high the climb (blocks). */
        public int height() { return walk - ground; }
    }

    /** Walk in from {@code from} toward {@code toward} along the nearer axis; the first column standing four high over the ground. */
    @Nullable
    public static Face findFace(ServerLevel level, BlockPos from, BlockPos toward) {
        double dx = toward.getX() - from.getX(), dz = toward.getZ() - from.getZ();
        Direction in = Math.abs(dx) > Math.abs(dz) ? (dx > 0 ? Direction.EAST : Direction.WEST) : (dz > 0 ? Direction.SOUTH : Direction.NORTH);
        int steps = (int) Math.min(120, Math.abs(in.getAxis() == Direction.Axis.X ? dx : dz));
        BlockPos p = from;
        int lastGround = ground(level, p);
        for (int i = 0; i < steps; i++) {
            BlockPos q = p.relative(in);
            if (!Arrived.at(level, q)) return null;
            int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, q.getX(), q.getZ()) - 1;
            if (top - lastGround + 1 >= WALL_LEAST && solidRun(level, q.getX(), lastGround, q.getZ(), WALL_LEAST)) {
                return faceAt(level, new BlockPos(q.getX(), lastGround, q.getZ()), in, lastGround);
            }
            lastGround = top + 1;
            p = q;
        }
        return null;
    }

    /** The face at this column, looking for a crenel within a few blocks either way along the wall. */
    @Nullable
    static Face faceAt(ServerLevel level, BlockPos col, Direction in, int ground) {
        Direction along = in.getClockWise();
        Face best = null;
        for (int k = 0; k <= 4; k++) {
            for (int sgn : new int[]{ 1, -1 }) {
                BlockPos c = col.relative(along, k * sgn);
                Face f = measure(level, c, in, ground);
                if (f == null) continue;
                boolean crenel = f.top < f.walk;                                  // the parapet open here: its top under the walk
                if (crenel) return f;
                if (best == null) best = f;
                if (k == 0) break;
            }
        }
        return best;
    }

    @Nullable
    static Face measure(ServerLevel level, BlockPos col, Direction in, int ground) {
        int x = col.getX(), z = col.getZ();
        int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
        if (top - ground + 1 < WALL_LEAST - 1) return null;
        // The walk: the inner columns' top, lower than the parapet's (else the top itself).
        int walk = top + 1;
        for (int k = 1; k <= 3; k++) {
            BlockPos q = col.relative(in, k);
            int t = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, q.getX(), q.getZ()) - 1;
            if (t - ground + 1 >= WALL_LEAST - 1) { walk = t + 1; break; }
        }
        return new Face(new BlockPos(x, top, z), in, ground, top, walk);
    }

    static boolean solidRun(ServerLevel level, int x, int y, int z, int n) {
        for (int i = 0; i < n; i++) if (!level.getBlockState(new BlockPos(x, y + i, z)).isSolid()) return false;
        return true;
    }

    static int ground(ServerLevel level, BlockPos p) {
        return level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, p.getX(), p.getZ());
    }

    // ------------------------------------------------------------------ a siege

    /** One siege's works. */
    public static final class Siege {
        /** Breaches the engines have knocked in the wall: each its foot outside and its way through, inside. */
        final List<BlockPos[]> breaches = new ArrayList<>();
        /** The level its works are in (for what the engines' landings, heard without one, do). */
        @Nullable ServerLevel level;
        final UUID attacker, defender;
        @Nullable Tower tower;
        final List<Ladder> ladders = new ArrayList<>();
        @Nullable Mine mine;
        @Nullable BlockPos gate, murder;
        Direction gateOut = Direction.NORTH;
        long lastOil = -1000, lastSlit = -1000, sallyAt = -1;
        final List<UUID> engines = new ArrayList<>();
        /** [siege408] The garrison has brought out its own engines (or found it had none it could). */
        boolean garrisoned;
        int breachPercent, engineBroken;
        /** [siege] A breach the engines wore through the wall (WallSections): the way in, from outside to inside, and its side. */
        @Nullable BlockPos wallFoot, wallTop;
        String wallSide = "";
        String status = "";

        Siege(UUID attacker, UUID defender) {
            this.attacker = attacker;
            this.defender = defender;
        }

        public List<BlockPos[]> breaches() { return breaches; }
        @Nullable public Tower tower() { return tower; }
        public List<Ladder> ladders() { return ladders; }
        @Nullable public Mine mine() { return mine; }
        public int breach() { return breachPercent; }
        public String status() { return status; }
        public UUID defender() { return defender; }
        public List<UUID> engines() { return engines; }
        public int engineBroken() { return engineBroken; }
        @Nullable public BlockPos wallBreach() { return wallTop; }
    }

    private static final Map<UUID, Siege> SIEGES = new ConcurrentHashMap<>();

    public static void resetForTests(ServerLevel level) {
        for (Siege s : SIEGES.values()) clear(level, s);
        SIEGES.clear();
        CLIMBERS.clear();
        GATE_GIVEN.clear();
        sidesBreaches = false;
        heard++;
        listening = false;
    }

    /** Tests: the siege train brought up before this gate, as a siege camp does. What was brought. */
    public static List<SiegeEngineEntity> trainForTests(ServerLevel level, Siege s, Armies.Army a, BlockPos camp, BlockPos gate, Direction out) {
        s.level = level;
        s.gate = gate;
        s.gateOut = out;
        return deployEngines(level, s, a, camp, gate);
    }

    /** Every siege laid now. */
    public static List<Siege> all() {
        return new ArrayList<>(SIEGES.values());
    }

    /** The siege this town is laying (as the attacker), or null. */
    @Nullable
    public static Siege of(UUID attacker) {
        return SIEGES.get(attacker);
    }

    /** Is this town under siege works now? */
    public static boolean besieged(UUID defender) {
        for (Siege s : SIEGES.values()) if (s.defender.equals(defender)) return true;
        return false;
    }

    @Nullable
    public static Siege against(UUID defender) {
        for (Siege s : SIEGES.values()) if (s.defender.equals(defender)) return s;
        return null;
    }

    /** Begin (or carry on) a siege's works. */
    public static Siege begin(UUID attacker, UUID defender) {
        listen();                                                          // [siege] a siege laid hears the engines' breaches
        return SIEGES.computeIfAbsent(attacker, k -> new Siege(attacker, defender));
    }

    /** The siege over: the props down, the siege's own blocks (ladders, the platform) taken up. */
    public static void end(ServerLevel level, UUID attacker) {
        Siege s = SIEGES.remove(attacker);
        if (s != null) clear(level, s);
        sweep(level, attacker);
    }

    /** [siege408] Where a siege's own timber stands in the world (its tower's climb, its ladders), so a restart leaves none behind. */
    static final String BLOCKS = "siege.blocks";

    static void standing(UUID attacker, Iterable<BlockPos> more) {
        StringBuilder sb = new StringBuilder();
        String was = com.jrpetty.mcassistant.village.Ledger.note(attacker, BLOCKS);
        if (was != null) sb.append(was);
        for (BlockPos p : more) sb.append(sb.isEmpty() ? "" : ",").append(p.asLong());
        com.jrpetty.mcassistant.village.Ledger.note(attacker, BLOCKS, sb.toString());
    }

    /** What is left standing of a siege's timber taken up (ground asleep: when it wakes, the next time this is asked). */
    static void sweep(ServerLevel level, UUID attacker) {
        String was = com.jrpetty.mcassistant.village.Ledger.note(attacker, BLOCKS);
        if (was == null || was.isEmpty()) return;
        List<String> left = new ArrayList<>();
        for (String one : was.split(",")) {
            BlockPos p = BlockPos.of(WarBooks.num(one, 0));
            if (!Arrived.at(level, p)) { left.add(one); continue; }
            BlockState st = level.getBlockState(p);
            if (st.is(Blocks.SPRUCE_PLANKS) || st.is(Blocks.LADDER)) level.setBlock(p, Blocks.AIR.defaultBlockState(), 3);
        }
        if (left.isEmpty()) com.jrpetty.mcassistant.village.Ledger.forget(attacker, BLOCKS);
        else com.jrpetty.mcassistant.village.Ledger.note(attacker, BLOCKS, String.join(",", left));
    }

    static void clear(ServerLevel level, Siege s) {
        // [siege408] The timber of the works back on the army's wagons, less what was broken of it.
        Campaigns.Campaign c = Campaigns.ofTown(s.attacker);
        Armies.Army a = c != null && c.a.equals(s.attacker) && c.b.equals(s.defender) ? c.armies[0] : null;
        int logs = 0;
        if (s.tower != null) logs += s.tower.dismantle(level);
        for (Ladder l : s.ladders) logs += l.dismantle(level);
        if (a != null && logs > 0) a.supply.merge(net.minecraft.world.item.Items.OAK_LOG, logs, Integer::sum);
        // Its engines are packed up by their crews (SiegeTrain: Campaigns.goHome); any that belong to no campaign, here.
        if (a == null) for (SiegeEngineEntity en : SiegeApi.engines(level, s.attacker, null)) {
            if (!en.isRemoved() && (s.engines.contains(en.getUUID()) || key(s).equals(en.battle()))) SiegeApi.pickUp(en);   // after a restart too
        }
        s.engines.clear();
        GATE_GIVEN.remove(s.attacker);
    }

    static String key(Siege s) {
        return com.jrpetty.mcassistant.village.Ledger.pair(s.attacker, s.defender);
    }

    /**
     * A second of the campaign's siege camp (Campaigns.camping): the works begun when the camp is pitched (the tower and
     * two ladders either side of the gate, the mine further along, the engines by the camp), the engineers set to them.
     */
    static void camp(ServerLevel level, Campaigns.Campaign c) {
        Villages.Village v = c.town(1);
        Armies.Army a = c.armies[0];
        if (v == null || a == null) return;
        Siege s = SIEGES.get(c.a);
        if (s != null) s.level = level;
        if (s == null) {
            s = begin(c.a, c.b);
            s.level = level;
            s.gate = c.gate;
            s.gateOut = c.gateOut;
            BlockPos campAt = c.head(0);
            Direction along = c.gateOut.getClockWise();
            BlockPos gate = c.gate == null ? v.centre() : c.gate;
            Face tf = findFace(level, campAt.relative(along, 10), gate.relative(along, 10));
            ItemStack flag = Campaigns.bannerOf(level, a);
            if (flag == null) flag = Companies.banner(level, WarDress.fieldOf(a), Companies.Kind.ENGINEERS);
            sweep(level, c.a);                                                // [siege408] what a siege before a restart left standing
            if (tf != null && a.use(net.minecraft.world.item.Items.OAK_LOG, SiegeTrain.TOWER_LOGS)) {   // [siege408] cut out of the timber it brought
                s.tower = Tower.build(level, a.town, tf, flag);
                s.tower.logs = SiegeTrain.TOWER_LOGS;
            }
            Face lf = findFace(level, campAt.relative(along, -9), gate.relative(along, -9));
            if (lf != null && a.use(net.minecraft.world.item.Items.OAK_LOG, SiegeTrain.LADDER_LOGS)) {
                Ladder l = new Ladder(lf);
                l.town = a.town;
                l.logs = SiegeTrain.LADDER_LOGS;
                s.ladders.add(l);
            }
            if (WarSafety.whyNot(c.b) == null) {
                Face mf = findFace(level, campAt.relative(along, -18), gate.relative(along, -18));
                if (mf != null) s.mine = new Mine(mf);
            }
            if (c.gate != null) s.murder = c.gate.above(Math.max(3, s.tower == null ? 4 : s.tower.face.height())).relative(c.gateOut.getOpposite());
            listen();                                                         // [siege408] the engines themselves come off their wagons one by one (SiegeTrain)
            for (Companies.Company co : Companies.of(a.town)) {
                if (co.kind == Companies.Kind.ENGINEERS) Companies.order(level, co, Companies.Order.DEPLOY, null, null, "the Captain");
            }
            Villages.tell(c.a, level.getDayTime() / 24000L, "our engineers began the siege works before " + Villages.name(c.b) + ": "
                + String.join(", ", worksWords(s)));
            WarCommand.note(c.b, "siege", "the enemy's engineers began their works before the wall");
        }
        SiegeTrain.camp(level, c, s);
        defend(level, s, level.getGameTime());
    }

    static List<String> worksWords(Siege s) {
        List<String> out = new ArrayList<>();
        if (s.tower != null) out.add("a siege tower");
        if (!s.ladders.isEmpty()) out.add(s.ladders.size() == 1 ? "a scaling ladder" : s.ladders.size() + " scaling ladders");
        if (s.mine != null) out.add("a mine under the wall");
        if (!s.engines.isEmpty()) out.add(s.engines.size() == 1 ? "an engine" : s.engines.size() + " engines");
        if (out.isEmpty()) out.add("a blockade");
        return out;
    }

    /** [siege408] The same for the HUD, its engines by what they are at ("the trebuchet at work"), the first few of them. */
    static String worksNow(ServerLevel level, Siege s) {
        Campaigns.Campaign c = Campaigns.ofTown(s.attacker);
        String train = c == null || !c.a.equals(s.attacker) ? "" : SiegeTrain.status(level, c);
        List<String> out = worksWords(s);
        if (!train.isEmpty()) {
            out.removeIf(w -> w.endsWith("engine") || w.endsWith("engines") || w.equals("a blockade"));
            String[] each = train.split(", ");
            for (int i = 0; i < Math.min(3, each.length); i++) out.add(i, each[i]);
            if (each.length > 3) out.add(3, (each.length - 3) + " more");
        }
        return String.join(", ", out);
    }

    /**
     * The town's siege train, brought up when the camp is pitched (SiegeApi.siegeTrain): every engine it has in its
     * armoury and stores (up to the server's cap a battle), drawn up before the gate, crewed out of the army's line, the
     * throwers firing at will on the wall either side of the gate, the ram set on the gate. None built: none brought.
     */
    static List<SiegeEngineEntity> deployEngines(ServerLevel level, Siege s, Armies.Army a, BlockPos camp, BlockPos gate) {
        listen();
        List<SiegeEngineEntity> train = SiegeApi.siegeTrain(level, a.town, gate, s.gateOut, trainHands(level, a), key(s));
        for (SiegeEngineEntity e : train) s.engines.add(e.getUUID());
        if (!train.isEmpty()) {
            List<String> names = new ArrayList<>();
            for (SiegeEngineEntity e : train) names.add(e.kind().title.toLowerCase(java.util.Locale.ROOT));
            Villages.tell(s.attacker, level.getDayTime() / 24000L, "our siege train came up before " + Villages.name(s.defender) + "'s gate: " + String.join(", ", names));
            WarCommand.note(s.attacker, "siege", "the siege train drawn up before the gate: " + String.join(", ", names));
            WarCommand.note(s.defender, "siege", "the enemy's engines drawn up before the gate: " + String.join(", ", names));
        }
        return train;
    }

    /** With fewer of the line than this free, the engineers crew the engines too. */
    static final int FEW_HANDS = 8;

    /** The hands for the engines: the army's line, the militia first, a small army's engineers last (else they are at the works); never its captains, archers, horse or medics. */
    static List<VillageFolkEntity> trainHands(ServerLevel level, Armies.Army a) {
        Set<UUID> kept = new HashSet<>(), militia = new HashSet<>(), engineers = new HashSet<>();
        for (Companies.Company co : Companies.of(a.town)) {
            switch (co.kind) {
                case ENGINEERS -> engineers.addAll(co.men);
                case ARCHERS, CAVALRY, MEDICS -> kept.addAll(co.men);
                case MILITIA -> militia.addAll(co.men);
                default -> { }
            }
        }
        List<VillageFolkEntity> first = new ArrayList<>(), then = new ArrayList<>(), last = new ArrayList<>();
        for (Armies.Fighter f : a.fighters) {
            if (f.down() || f.order == Armies.Order.CAPTIVE || f.rank != Armies.Rank.NONE || kept.contains(f.id)) continue;
            if (!(level.getEntity(f.id) instanceof VillageFolkEntity e) || !e.isAlive() || SiegeApi.isCrew(e)) continue;
            (militia.contains(f.id) ? first : engineers.contains(f.id) ? last : then).add(e);
        }
        first.addAll(then);
        for (VillageFolkEntity e : last) if (first.size() < FEW_HANDS) first.add(e);   // [siege408] a small army's engineers lend a hand at its engines
        return first.size() > TRAIN_HANDS ? new ArrayList<>(first.subList(0, TRAIN_HANDS)) : first;
    }

    /** Tests: how many of the army's line could be set on the engines now. */
    public static int trainHandsForTests(ServerLevel level, Armies.Army a) {
        return trainHands(level, a).size();
    }

    /** The most of an army's line set on the engines (the rest keep the ranks). */
    static final int TRAIN_HANDS = 14;

    /** The engines of this siege still in the field (live, not broken). */
    public static List<SiegeEngineEntity> engines(ServerLevel level, Siege s) {
        List<SiegeEngineEntity> out = new ArrayList<>();
        for (SiegeEngineEntity e : SiegeApi.engines(level, s.attacker, null)) {        // the siege side's own roll (a far engine is on it too)
            if (s.engines.contains(e.getUUID()) && !e.isRemoved() && SiegeApi.state(e) != SiegeEngineEntity.State.BROKEN) out.add(e);
        }
        return out;
    }

    /** The siege's ram at work on the gate (live, not broken, the gate not yet given)? */
    public static boolean ramAtWork(ServerLevel level, UUID attacker) {
        Siege s = SIEGES.get(attacker);
        if (s == null || GATE_GIVEN.contains(attacker)) return false;
        for (SiegeEngineEntity e : engines(level, s)) if (e.kind() == com.jrpetty.mcassistant.village.SiegeSpec.Engine.RAM && !SiegeApi.gateDown(e)
            && !SiegeApi.stuck(e)) return true;                                                             // [siege408] one stuck on the way is no ram at the gate
        return false;
    }

    /** Has the siege's ram broken the gate? */
    public static boolean ramGaveGate(UUID attacker) {
        return GATE_GIVEN.contains(attacker);
    }

    private static final Set<UUID> GATE_GIVEN = ConcurrentHashMap.newKeySet();
    private static volatile boolean listening;
    /** Bumped by the tests' reset (the siege side's reset drops its listeners): a listener of an older one says nothing. */
    private static volatile int heard;
    private static final Map<UUID, Long> LAST_IMPACT_NOTE = new ConcurrentHashMap<>();

    /** Heard once: the siege engines' landings (the companies near shaken, the war's news) and a ram's gate giving. */
    static void listen() {
        if (listening) return;
        synchronized (SiegeWorks.class) {
            if (listening) return;
            listening = true;
        }
        int gen = heard;
        SiegeApi.onGateBroken(e -> {
            if (gen != heard) return;
            for (Siege s : SIEGES.values()) {
                if (!s.engines.contains(e.getUUID()) && !(e.town() != null && e.town().equals(s.attacker))) continue;
                if (!GATE_GIVEN.add(s.attacker)) continue;
                WarCommand.note(s.attacker, "siege", "our ram broke in the gate");
                WarCommand.note(s.defender, "siege", "the enemy's ram broke in the gate");
                if (e.level() instanceof ServerLevel level) Villages.tell(s.attacker, level.getDayTime() / 24000L, "our ram broke in " + Villages.name(s.defender) + "'s gate");
            }
        });
        SiegeApi.onBreach(b -> {                                                   // [siege] the engines wore through the wall, or shot the gate down
            if (gen != heard || b.town() == null) return;
            if (!b.gate()) breachedWay(b.level(), b.attacker(), b.foot(), b.top(), true);   // [siege] the way in, once (climbs, the map); the news is the siege side's
            for (Siege s : SIEGES.values()) {
                if (!s.defender.equals(b.town()) || b.attacker() != null && !b.attacker().equals(s.attacker)) continue;
                if (b.gate()) {
                    GATE_GIVEN.add(s.attacker);
                } else if (s.wallTop == null) {
                    s.wallFoot = b.foot();
                    s.wallTop = b.top();
                    s.wallSide = b.side();
                }
            }
        });
        SiegeApi.onImpact(i -> {
            if (gen != heard) return;
            Siege s = i.town() == null ? null : SIEGES.get(i.town());
            Companies.shakeNear(i.at().getX() + 0.5, i.at().getZ() + 0.5, 6, i.struck() > 0 ? 12 : 6);
            if (s == null || i.broken() <= 0) return;
            s.engineBroken += i.broken();
            if (s.level != null) breachAt(s.level, s, i.at());
            long now = System.currentTimeMillis();
            Long last = LAST_IMPACT_NOTE.get(s.attacker);
            if (last != null && now - last < 15000) return;                     // the news once in a while, not a line a stone
            LAST_IMPACT_NOTE.put(s.attacker, now);
            String what = i.engine().title.toLowerCase(java.util.Locale.ROOT);
            String down = s.engineBroken == 1 ? "a block down so far" : s.engineBroken + " blocks down so far";
            WarCommand.note(s.defender, "siege", "the enemy's " + what + " struck the wall: " + down);
            WarCommand.note(s.attacker, "siege", "our " + what + " struck the wall: " + down);
        });
    }

    /** The most breaches a siege keeps (one more is no more way in). */
    static final int BREACHES = 4;

    /**
     * A landing on the wall: is there a breach now? The wall's column there knocked down to within a block of the ground
     * outside, with the wall standing either side of it along the wall (a gap in a wall, not a house's roof or the open
     * field), within sixty blocks of the gate. If so it is a way in (climbs): its foot two out, its way through three in.
     * Also the siege side's breach, if it tells of one (breached).
     */
    static void breachAt(ServerLevel level, Siege s, BlockPos at) {
        if (sidesBreaches || s.gate == null || s.breaches.size() >= BREACHES || at.distSqr(s.gate) > 60 * 60) return;
        Direction out = s.gateOut, along = out.getClockWise();
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            BlockPos col = at.offset(dx, 0, dz);
            int outside = ground(level, col.relative(out, 4));
            int here = ground(level, col);
            if (here > outside + 1) continue;                                    // still standing here
            boolean walled = false;
            for (int k = 1; k <= 4 && !walled; k++) {
                for (int sgn : new int[]{ 1, -1 }) {
                    BlockPos side = col.relative(along, k * sgn);
                    if (ground(level, side) - outside >= WALL_LEAST - 1) { walled = true; break; }
                }
            }
            if (!walled) continue;
            boolean known = false;
            for (BlockPos[] b : s.breaches) if (b[1].distSqr(col) < 9) known = true;
            for (BlockPos[] b : s.breaches) if (b[0].distSqr(col.relative(out, 2)) < 9) known = true;
            if (known) return;
            breached(level, s, col.atY(here), out);
            return;
        }
    }

    /**
     * A breach in the wall at {@code col} (its ground level), the wall's outside toward {@code out}: written down as a way in,
     * told on both sides' news. The siege side's own breach event comes in here as well (SiegeApi: wherever it tells of one).
     */
    public static void breached(ServerLevel level, Siege s, BlockPos col, Direction out) {
        BlockPos foot = col.relative(out, 2), through = col.relative(out.getOpposite(), 3);
        foot = foot.atY(ground(level, foot));
        through = through.atY(ground(level, through));
        s.breaches.add(new BlockPos[]{ foot, through });
        WarCommand.note(s.attacker, "siege", "a breach in the wall at " + col.getX() + ", " + col.getZ() + ": a way in");
        WarCommand.note(s.defender, "siege", "the wall is breached at " + col.getX() + ", " + col.getZ());
        Villages.tell(s.defender, level.getDayTime() / 24000L, "the enemy's engines broke a breach in the wall");
        level.playSound(null, col, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 2.0F, 0.6F);
    }

    /** The same, for a breach anywhere: the siege laid against whoever's wall that is, if any (the siege side's event). */
    public static boolean breached(ServerLevel level, BlockPos col, @Nullable UUID attacker) {
        for (Siege s : SIEGES.values()) {
            if (attacker != null && !s.attacker.equals(attacker)) continue;
            if (s.gate == null || s.gate.distSqr(col) > 80 * 80) continue;
            for (BlockPos[] b : s.breaches) if (b[0].distSqr(col.relative(s.gateOut, 2)) < 9) return false;
            if (s.breaches.size() >= BREACHES) return false;
            breached(level, s, col.atY(ground(level, col)), s.gateOut);
            return true;
        }
        return false;
    }

    /**
     * The siege side's own breach (its wall sections giving way: SiegeApi.onBreach, once it is in): the way in exactly as it
     * measured it, foot outside and top inside, on the siege laid by {@code attacker}. Once that event is heard, the
     * landing-by-landing guess above stands down (breachAt), so one breach is never written twice. Whether it was new.
     */
    public static boolean breachedWay(ServerLevel level, @Nullable UUID attacker, BlockPos foot, BlockPos top) {
        return breachedWay(level, attacker, foot, top, false);
    }

    /**
     * [siege] As above; {@code quiet}: the siege side has told the war's news and the chronicle of this breach itself
     * ("a breach in the east wall!"), so the way in is written down, put on the map and among the climbs, without a
     * second line.
     */
    public static boolean breachedWay(ServerLevel level, @Nullable UUID attacker, BlockPos foot, BlockPos top, boolean quiet) {
        sidesBreaches = true;
        for (Siege s : SIEGES.values()) {
            if (attacker != null ? !s.attacker.equals(attacker) : s.gate == null || s.gate.distSqr(foot) > 80 * 80) continue;
            for (BlockPos[] b : s.breaches) if (b[0].distSqr(foot) < 9 || b[1].distSqr(top) < 9) return false;
            if (s.breaches.size() >= BREACHES) return false;
            s.breaches.add(new BlockPos[]{ foot.immutable(), top.immutable() });
            if (quiet) return true;
            WarCommand.note(s.attacker, "siege", "a breach in the wall at " + foot.getX() + ", " + foot.getZ() + ": a way in");
            WarCommand.note(s.defender, "siege", "the wall is breached at " + foot.getX() + ", " + foot.getZ());
            Villages.tell(s.defender, level.getDayTime() / 24000L, "the enemy's engines broke a breach in the wall");
            return true;
        }
        return false;
    }

    /** Has the siege side told of breaches itself (then it, not the landings, says where the wall gave)? */
    private static volatile boolean sidesBreaches;

    /** Tests: a breach written down here (as the engines' landing would). */
    public static void breachForTests(ServerLevel level, Siege s, BlockPos at, BlockPos gate, Direction out) {
        s.level = level;
        s.gate = gate;
        s.gateOut = out;
        breachAt(level, s, at);
    }

    // ------------------------------------------------------------------ the engineers' beat

    /** An engineer company's beat on DEPLOY (or FIRE_AT): the works in hand, the nearest first. */
    static void companyBeat(ServerLevel level, Companies.Company c, long now) {
        companyBeatNow(level, c, now);
    }

    /** The engines laid on the company's mark, once an order, firing at will; an engine with nobody at it crewed by the engineers. */
    static void fireAt(ServerLevel level, Companies.Company c, List<SiegeEngineEntity> engines, List<UUID> hands) {
        if (c.target == null || c.lastVolley == c.orderedAt) return;
        c.lastVolley = c.orderedAt;
        Vec3 mark = Vec3.atCenterOf(c.target);
        List<UUID> spare = new ArrayList<>(hands);
        int laid = 0;
        for (SiegeEngineEntity e : engines) {
            if (e.kind() == com.jrpetty.mcassistant.village.SiegeSpec.Engine.RAM) continue;
            if (SiegeApi.crewOf(e).isEmpty() && !spare.isEmpty()) {
                List<VillageFolkEntity> two = new ArrayList<>();
                while (two.size() < 2 && !spare.isEmpty()) if (level.getEntity(spare.remove(0)) instanceof VillageFolkEntity f) two.add(f);
                SiegeApi.crew(e, two);
            }
            if (!SiegeApi.aim(e, mark)) {
                // [tow] Out of its reach: its crew haul it to where it throws best at the mark (a horse of the town's, or by hand).
                Vec3 stand = SiegeApi.hauling(e) ? null : SiegeApi.standFor(e, mark);
                if (stand != null) {
                    SiegeApi.haul(e, stand);
                    SiegeApi.target(e, mark);
                    SiegeApi.fireAtWill(e);
                }
                continue;
            }
            SiegeApi.target(e, mark);
            SiegeApi.fireAtWill(e);
            laid++;
        }
        String why = SiegeApi.whyNotStrike(level, c.target, c.town, null);
        WarCommand.note(c.town, "orders", laid == 0 ? "the engineers: no engine in reach of the mark" : "the engineers: " + laid + (laid == 1 ? " engine" : " engines")
            + " laid on the mark" + (why == null ? "" : " (the shot will break nothing there: " + why + ")"));
    }

    static void companyBeatNow(ServerLevel level, Companies.Company c, long now) {
        Siege s = SIEGES.get(c.town);
        if (s == null || c.kind != Companies.Kind.ENGINEERS) {
            c.order = Companies.Order.HOLD;
            return;
        }
        List<UUID> hands = new ArrayList<>();
        for (UUID m : c.men) {
            Armies.Fighter f = Armies.fighter(m);
            if (f != null && !f.down()) hands.add(m);
        }
        if (c.order == Companies.Order.FIRE_AT) fireAt(level, c, engines(level, s), hands);   // [siege408] and then on with the works, those not at an engine
        hands.removeIf(m -> level.getEntity(m) instanceof VillageFolkEntity f && SiegeApi.isCrew(f));
        int k = 0;
        if (s.tower != null && !s.tower.docked()) {
            List<UUID> push = hands.subList(0, Math.min(hands.size(), Math.max(2, hands.size() / 2)));
            s.tower.push(level, push);
            k = push.size();
        }
        for (Ladder l : s.ladders) {
            if (l.up() || k >= hands.size()) continue;
            l.carry(level, hands.subList(k, Math.min(hands.size(), k + 2)), now);
            k += 2;
        }
        if (s.mine != null && !s.mine.fired && k < hands.size()) {
            s.mine.dig(level, s, hands.subList(k, hands.size()), now);
        }
        s.status = status(s);
    }

    static String status(Siege s) {
        List<String> out = new ArrayList<>();
        if (s.tower != null) out.add(s.tower.docked() ? "the tower at the wall" : "the tower " + (int) Math.ceil(s.tower.s) + " blocks out");
        for (Ladder l : s.ladders) out.add(l.up() ? "a ladder up" : "a ladder carried up");
        if (s.mine != null) out.add(s.mine.fired ? "a breach (" + s.breachPercent + "%)" : "the mine " + s.mine.dug + " blocks in");
        if (s.wallTop != null) out.add("a breach in the " + s.wallSide + " wall");                          // [siege]
        return String.join(", ", out);
    }

    /** Climb points ready for an assault: the tower's ladder foot and top, each raised ladder's. {foot, top} pairs. */
    public static List<BlockPos[]> climbs(Siege s) {
        List<BlockPos[]> out = new ArrayList<>(s.breaches);                // [battle] a breach the engines knocked in: walked through
        if (s.tower != null && s.tower.bridgeDown) out.add(new BlockPos[]{ s.tower.ladderFoot(), s.tower.face.onWalk() });
        for (Ladder l : s.ladders) if (l.up()) out.add(new BlockPos[]{ l.face.out(2), l.face.onWalk() });
        if (s.mine != null && s.mine.fired && s.mine.breachTop != null) out.add(new BlockPos[]{ s.mine.face.out(2), s.mine.breachTop });
        return out;
    }

    /**
     * Send a company up the works: each man to the foot of a ladder (the tower's or a scaling ladder) and up it, over the
     * crenel and onto the walk. How many were sent.
     */
    public static int assault(ServerLevel level, Siege s, Companies.Company c) {
        List<BlockPos[]> ways = climbs(s);
        if (ways.isEmpty()) return 0;
        c.commanded = true;
        c.order = Companies.Order.DEPLOY;
        int k = 0;
        for (UUID m : c.men) {
            Armies.Fighter f = Armies.fighter(m);
            if (f == null || f.down()) continue;
            BlockPos[] w = ways.get(k % ways.size());
            CLIMBERS.put(m, new Climb(w[0], w[1], k / ways.size()));
            k++;
        }
        Companies.shoutIn(level, c, CLIMB_LINES);
        return k;
    }

    static final String[] CLIMB_LINES = { "Up! Up the ladders!", "Over the wall, lads!", "Climb! Don't look down!", "First man up gets a drink!",
        "Up and over! Go!", "Keep climbing, they can't drop all of us!" };

    /** A man on his way up: the foot, the top, and his place in the queue at the foot. */
    record Climb(BlockPos foot, BlockPos top, int queue) {}

    private static final Map<UUID, Climb> CLIMBERS = new ConcurrentHashMap<>();

    /** Each climber a step: to the foot (queued behind the one before), then up, then over onto the walk. */
    static void climbers(ServerLevel level) {
        for (Map.Entry<UUID, Climb> e : CLIMBERS.entrySet()) {
            Armies.Fighter f = Armies.fighter(e.getKey());
            if (f == null || f.down()) {
                CLIMBERS.remove(e.getKey());
                continue;
            }
            if (!(level.getEntity(e.getKey()) instanceof VillageFolkEntity g)) continue;   // in another level, or its ground asleep
            Climb c = e.getValue();
            BlockPos foot = c.foot, top = c.top;
            double fx = foot.getX() + 0.5 - g.getX(), fz = foot.getZ() + 0.5 - g.getZ();
            if (g.getY() >= top.getY() - 0.3) {                               // up: onto the walk, and on along it
                f.climb = false;
                f.order = Armies.Order.PLACE;
                f.place(level, top.getX() + 0.5, top.getZ() + 0.5, f.yaw);
                f.ty = top.getY();
                continue;
            }
            if (!f.climb && fx * fx + fz * fz > 1.4) {
                Direction back = Direction.getNearest(foot.getX() - top.getX(), 0, foot.getZ() - top.getZ());
                BlockPos wait = foot.relative(back, c.queue);
                f.place(level, wait.getX() + 0.5, wait.getZ() + 0.5, Armies.yawTo(top.getX() - foot.getX(), top.getZ() - foot.getZ()));
                f.climb = false;
                if (c.queue > 0 && fx * fx + fz * fz < (c.queue + 1.5) * (c.queue + 1.5)) {
                    // the man before him gone up: one nearer
                    boolean ahead = false;
                    for (Map.Entry<UUID, Climb> o : CLIMBERS.entrySet()) {
                        if (o.getValue().foot.equals(foot) && o.getValue().queue == c.queue - 1 && level.getEntity(o.getKey()) instanceof VillageFolkEntity og
                            && og.getY() < top.getY() - 0.3) ahead = true;
                    }
                    if (!ahead) CLIMBERS.put(e.getKey(), new Climb(foot, top, c.queue - 1));
                }
                continue;
            }
            f.climb = true;                                                   // at the foot: up, pressed into the rungs
            f.order = Armies.Order.PLACE;
            f.tx = top.getX() + 0.5;
            f.tz = top.getZ() + 0.5;
            f.ty = top.getY();
            f.placed = true;
            if (g.onClimbable() && level.getGameTime() % 8 == 0) level.playSound(null, g.blockPosition(), SoundEvents.LADDER_STEP, SoundSource.NEUTRAL, 0.6F, 1.0F);
        }
    }

    /** Is any of this company on its way up the works (the climb, not its company, places it)? */
    static boolean climbing(Companies.Company c) {
        if (CLIMBERS.isEmpty()) return false;
        for (UUID m : c.men) if (CLIMBERS.containsKey(m)) return true;
        return false;
    }

    /** How many of this company are up on the wall now. */
    public static int onTheWall(ServerLevel level, Siege s, Companies.Company c) {
        int n = 0;
        for (UUID m : c.men) {
            if (!(level.getEntity(m) instanceof VillageFolkEntity g)) continue;
            for (BlockPos[] w : climbs(s)) {
                if (g.getY() >= w[1].getY() - 0.5 && g.distanceToSqr(w[1].getX() + 0.5, w[1].getY(), w[1].getZ() + 0.5) < 6 * 6) { n++; break; }
            }
        }
        return n;
    }

    // ------------------------------------------------------------------ the beat of the works

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        if (SIEGES.isEmpty() && CLIMBERS.isEmpty()) return;
        long tick = event.getServer().getTickCount();
        com.jrpetty.mcassistant.Guard.run("siege works", () -> {
            for (Siege s : SIEGES.values()) {
                Villages.Village v = Villages.get(s.attacker);
                ServerLevel level = v == null ? null : event.getServer().getLevel(v.dim());
                if (level == null) continue;
                if (s.tower != null) s.tower.tick(level, tick);
                for (Ladder l : s.ladders) l.tick(level, tick);
                if (tick % 10 == 0) defend(level, s, level.getGameTime());
            }
            if (!CLIMBERS.isEmpty()) for (ServerLevel level : event.getServer().getAllLevels()) climbers(level);
        });
    }

    // ------------------------------------------------------------------ the siege tower

    /** A siege tower: its props, where it is along its way to the wall, and its real blocks once it is there. */
    public static final class Tower {
        final Face face;
        final UUID town;
        final List<UUID> props = new ArrayList<>();
        final List<float[]> wheels = new ArrayList<>();
        final List<UUID> wheelIds = new ArrayList<>();
        UUID bridge;
        BlockState bridgeState = Blocks.SPRUCE_PLANKS.defaultBlockState();
        double s = TOWER_START, roll, rollY = Double.NaN;
        int height;
        boolean bridgeDown, pushed;
        /** [siege408] The army's logs in it. */
        int logs;
        long dockedAt = -1;
        final List<BlockPos> real = new ArrayList<>();

        Tower(Face face, UUID town) {
            this.face = face;
            this.town = town;
            this.height = Math.max(3, face.height());
        }

        public boolean docked() { return s <= 0.001; }
        public boolean bridgeDown() { return bridgeDown; }
        public double distance() { return s; }
        public Face face() { return face; }

        /** The tower's middle (its origin) now: three out from the face at the dock, more on its way. */
        double[] origin() {
            Direction out = face.in.getOpposite();
            double d = 3 + s;
            return new double[]{ face.column.getX() + 0.5 + out.getStepX() * d, face.column.getZ() + 0.5 + out.getStepZ() * d };
        }

        float yaw() {
            return Armies.yawTo(face.in.getStepX(), face.in.getStepZ());
        }

        /** The ground under its wheels: the highest of the four corners' (it stands on, not in, a slope). */
        double groundUnder(ServerLevel level, double[] o) {
            Direction across = face.in.getClockWise();
            int best = Integer.MIN_VALUE;
            for (int a : new int[]{ -1, 1 }) for (int d : new int[]{ -1, 1 }) {
                int x = (int) Math.floor(o[0] + across.getStepX() * a * 1.3 + face.in.getStepX() * d * 1.3);
                int z = (int) Math.floor(o[1] + across.getStepZ() * a * 1.3 + face.in.getStepZ() * d * 1.3);
                best = Math.max(best, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z));
            }
            return best == Integer.MIN_VALUE ? face.ground : best;
        }

        BlockPos ladderFoot() {
            return face.out(5);
        }

        /** Build the tower's props, out from the wall. */
        static Tower build(ServerLevel level, UUID town, Face face, @Nullable ItemStack banner) {
            Tower t = new Tower(face, town);
            double[] o = t.origin();
            double y = t.groundUnder(level, o);
            float yaw = t.yaw();
            int h = t.height;
            BlockState post = Blocks.SPRUCE_LOG.defaultBlockState(), plank = Blocks.SPRUCE_PLANKS.defaultBlockState();
            BlockState dark = Blocks.DARK_OAK_PLANKS.defaultBlockState(), brace = Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState();
            BlockState hide = Blocks.BROWN_WOOL.defaultBlockState(), wheel = Blocks.DARK_OAK_LOG.defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.X);
            // The chassis and the wheels.
            t.add(level, o, y, yaw, dark, SiegeProps.v(-1.6, 0.55, -1.7), SiegeProps.none(), SiegeProps.v(3.2, 0.35, 3.4));
            for (int sx : new int[]{ -1, 1 }) for (int sz : new int[]{ -1, 1 }) {
                float[] w = { (float) (sx * 1.72), 0.55F, (float) (sz * 1.1) };
                t.wheels.add(w);
                t.wheelIds.add(t.add(level, o, y, yaw, wheel, wheelTr(w, 0), SiegeProps.aboutX(0), SiegeProps.v(0.28, 1.1, 1.1)));
            }
            // The four posts.
            for (int sx : new int[]{ -1, 1 }) for (int sz : new int[]{ -1, 1 }) {
                t.add(level, o, y, yaw, post, SiegeProps.v(sx * 1.3 - 0.18, 0.9, sz * 1.3 - 0.18), SiegeProps.none(), SiegeProps.v(0.36, h + 1.3, 0.36));
            }
            // The sides, braced crosswise.
            for (int sx : new int[]{ -1, 1 }) {
                t.add(level, o, y, yaw, plank, SiegeProps.v(sx * 1.42 - 0.07, 0.9, -1.25), SiegeProps.none(), SiegeProps.v(0.14, h - 0.2, 2.5));
                double diag = Math.sqrt(2.4 * 2.4 + (h - 0.4) * (h - 0.4));
                float ang = (float) Math.toDegrees(Math.atan2(2.4, h - 0.4));
                t.add(level, o, y, yaw, brace, SiegeProps.v(sx * 1.52 - 0.08, 1.0, -1.2), SiegeProps.aboutX(ang), SiegeProps.v(0.16, diag, 0.16));
                t.add(level, o, y, yaw, brace, SiegeProps.v(sx * 1.52 - 0.08, 1.0, 1.2), SiegeProps.aboutX(-ang), SiegeProps.v(0.16, diag, 0.16));
            }
            // The face to the wall, hung with wet hides; the floors.
            t.add(level, o, y, yaw, hide, SiegeProps.v(-1.35, 1.0, 1.36), SiegeProps.none(), SiegeProps.v(2.7, h - 0.4, 0.16));
            t.add(level, o, y, yaw, plank, SiegeProps.v(-1.35, 0.9 + h / 2.0, -1.35), SiegeProps.none(), SiegeProps.v(2.7, 0.16, 2.7));
            t.add(level, o, y, yaw, plank, SiegeProps.v(-1.4, h - 0.18, -1.4), SiegeProps.none(), SiegeProps.v(2.8, 0.2, 2.8));
            // The rail round its top, and the ladder up its back.
            for (int sx : new int[]{ -1, 1 }) {
                t.add(level, o, y, yaw, Blocks.SPRUCE_FENCE.defaultBlockState(), SiegeProps.v(sx * 1.3 - 0.5, h, -1.6), SiegeProps.none(), SiegeProps.v(1.0, 1.0, 1.0));
            }
            BlockState ladder = Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.NORTH);
            for (int k = 0; k < h; k++) t.add(level, o, y, yaw, ladder, SiegeProps.v(-0.5, 0.9 + k, -2.2), SiegeProps.none(), SiegeProps.v(1.0, 1.0, 1.0));
            // The drawbridge, standing up at its front.
            t.bridge = t.add(level, o, y, yaw, t.bridgeState, bridgeTr(h, -90), SiegeProps.aboutX(-90), SiegeProps.v(2.6, 0.18, 2.3));
            if (banner != null && !banner.isEmpty()) {
                SiegeProps.Item flag = SiegeProps.item(level, o[0], y, o[1], yaw, banner.copyWithCount(1), SiegeProps.v(0, h + 1.9, -1.2), SiegeProps.none(),
                    SiegeProps.v(1.6, 1.6, 1.6));
                t.props.add(flag.getUUID());
            }
            level.playSound(null, BlockPos.containing(o[0], y, o[1]), SoundEvents.WOOD_PLACE, SoundSource.NEUTRAL, 2.0F, 0.7F);
            return t;
        }

        UUID add(ServerLevel level, double[] o, double y, float yaw, BlockState st, org.joml.Vector3f tr, org.joml.Quaternionf q, org.joml.Vector3f sc) {
            SiegeProps.Block b = SiegeProps.block(level, o[0], y, o[1], yaw, st, tr, q, sc);
            props.add(b.getUUID());
            return b.getUUID();
        }

        static org.joml.Vector3f wheelTr(float[] w, float deg) {
            // Turned about its own middle: centre - R * (scaled half-size).
            org.joml.Vector3f c = new org.joml.Vector3f(0.14F, 0.55F, 0.55F);
            new org.joml.Quaternionf().rotateX((float) Math.toRadians(deg)).transform(c);
            return new org.joml.Vector3f(w[0] - c.x, w[1] - c.y, w[2] - c.z);
        }

        static org.joml.Vector3f bridgeTr(int h, float deg) {
            // Hinged at its near edge, at the top of the tower's face.
            return new org.joml.Vector3f(-1.3F, (float) h, 1.45F);
        }

        /** The engineers behind it, pushing: their places at its back; it rolls while they are there. */
        void push(ServerLevel level, List<UUID> hands) {
            double[] o = origin();
            Direction out = face.in.getOpposite();
            Direction across = face.in.getClockWise();
            int near = 0;
            for (int i = 0; i < hands.size(); i++) {
                Armies.Fighter f = Armies.fighter(hands.get(i));
                if (f == null) continue;
                double side = (i - (hands.size() - 1) / 2.0) * 1.1;
                double px = o[0] + out.getStepX() * 2.6 + across.getStepX() * side, pz = o[1] + out.getStepZ() * 2.6 + across.getStepZ() * side;
                f.place(level, px, pz, yaw());
                f.speed = 0.6;
                if (level.getEntity(f.id) instanceof VillageFolkEntity e && e.distanceToSqr(px, e.getY(), pz) < 3.5 * 3.5) near++;
            }
            pushed = near > 0;
        }

        /** A tick of the tower: rolled on while it is pushed, its wheels turning; at the wall, the bridge down. */
        void tick(ServerLevel level, long tick) {
            if (docked()) {
                if (!bridgeDown && dockedAt >= 0 && level.getGameTime() - dockedAt >= 20) dropBridge(level);
                return;
            }
            if (!pushed && !forTests) return;
            if (tick % 2 != 0) return;
            double step = TOWER_PACE * 2 * (Campaigns.hurried() ? 1.5 : 1);
            s = Math.max(0, s - step);
            roll += step / 0.55 * (180.0 / Math.PI);
            double[] o = origin();
            double want = groundUnder(level, o);
            rollY = Double.isNaN(rollY) ? want : rollY + Math.max(-0.12, Math.min(0.12, want - rollY));   // up and down a slope, not in a jump
            double y = rollY;
            boolean relight = tick % 20 == 0;
            for (UUID id : props) {
                Entity e = level.getEntity(id);
                if (e != null) e.setPos(o[0], y, o[1]);
                if (relight && e instanceof SiegeProps.Block b) SiegeProps.lightAt(level, b, BlockPos.containing(o[0], y, o[1]));
            }
            for (int k = 0; k < wheelIds.size(); k++) {
                if (level.getEntity(wheelIds.get(k)) instanceof SiegeProps.Block b) {
                    float deg = (float) roll;
                    b.pose(b.state, wheelTr(wheels.get(k), deg), SiegeProps.aboutX(deg), SiegeProps.v(0.28, 1.1, 1.1), 2);
                }
            }
            BlockPos at = BlockPos.containing(o[0], y, o[1]);
            if (tick % 30 == 0) level.playSound(null, at, SoundEvents.WOODEN_DOOR_OPEN, SoundSource.NEUTRAL, 1.6F, 0.45F + level.getRandom().nextFloat() * 0.1F);
            if (tick % 46 == 0) level.playSound(null, at, SoundEvents.LADDER_STEP, SoundSource.NEUTRAL, 1.4F, 0.5F);
            if (tick % 6 == 0) {
                BlockState under = level.getBlockState(at.below());
                level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, under), o[0], y + 0.1, o[1], 4, 1.4, 0.05, 1.4, 0.05);
            }
            if (docked()) {
                dockedAt = level.getGameTime();
                level.playSound(null, at, SoundEvents.WOOD_BREAK, SoundSource.NEUTRAL, 2.0F, 0.5F);
            }
        }

        /** The drawbridge down onto the parapet with a crash; the real ladder and platform laid for the climb. */
        void dropBridge(ServerLevel level) {
            bridgeDown = true;
            if (level.getEntity(bridge) instanceof SiegeProps.Block b) b.pose(bridgeState, bridgeTr(height, 6), SiegeProps.aboutX(6), SiegeProps.v(2.6, 0.18, 2.3), 14);
            BlockPos land = new BlockPos(face.column.getX(), face.walk, face.column.getZ());
            level.playSound(null, land, SoundEvents.ANVIL_LAND, SoundSource.NEUTRAL, 0.6F, 0.5F);
            level.playSound(null, land, SoundEvents.WOODEN_TRAPDOOR_CLOSE, SoundSource.NEUTRAL, 2.0F, 0.5F);
            level.sendParticles(ParticleTypes.CLOUD, land.getX() + 0.5, land.getY() + 0.2, land.getZ() + 0.5, 12, 1.0, 0.2, 1.0, 0.02);
            layRealBlocks(level);
            standing(town, real);
            WarCommand.note(town, "tower", "the siege tower reached the wall and dropped its bridge");
        }

        /** The climb in real blocks: a post up the tower's middle, the ladder on its back, the top floor, the bridge's planks. */
        void layRealBlocks(ServerLevel level) {
            Direction out = face.in.getOpposite();
            BlockPos centre = new BlockPos(face.column.getX(), face.ground, face.column.getZ()).relative(out, 3);
            BlockPos ladderCol = centre.relative(out, 1);
            int top = face.walk - 1;
            BlockState plank = Blocks.SPRUCE_PLANKS.defaultBlockState();
            BlockState ladder = Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, out);
            for (int y = face.ground; y <= top; y++) {
                lay(level, new BlockPos(centre.getX(), y, centre.getZ()), plank);
                lay(level, new BlockPos(ladderCol.getX(), y, ladderCol.getZ()), ladder);
            }
            Direction across = face.in.getClockWise();
            for (int a = -1; a <= 1; a++) {
                for (int d = -1; d <= 2; d++) {
                    BlockPos p = new BlockPos(centre.getX(), top, centre.getZ()).relative(across, a).relative(face.in, d);
                    if (p.equals(new BlockPos(ladderCol.getX(), top, ladderCol.getZ()))) continue;
                    if (level.getBlockState(p).isAir()) lay(level, p, plank);
                }
            }
        }

        void lay(ServerLevel level, BlockPos p, BlockState st) {
            BlockState was = level.getBlockState(p);
            if (!was.isAir() && !was.canBeReplaced()) return;
            if (WarSafety.inZone(p)) return;
            level.setBlock(p, st, 3);
            real.add(p.immutable());
        }

        /** Taken down: the logs in it back (less for what was broken off it). */
        int dismantle(ServerLevel level) {
            for (UUID id : props) SiegeProps.remove(level, id);
            props.clear();
            int laid = real.size(), left = 0;
            for (int i = real.size() - 1; i >= 0; i--) {
                BlockPos p = real.get(i);
                BlockState st = level.getBlockState(p);
                if (!st.is(Blocks.SPRUCE_PLANKS) && !st.is(Blocks.LADDER)) continue;
                level.setBlock(p, Blocks.AIR.defaultBlockState(), 3);
                left++;
            }
            real.clear();
            int back = laid == 0 ? logs : logs * left / laid;
            logs = 0;
            return back;
        }

        /** Tests: rolled on as if pushed. */
        boolean forTests;
    }

    // ------------------------------------------------------------------ scaling ladders

    /** A scaling ladder: carried, laid, swung up, hooked on; then real rungs up the face. */
    public static final class Ladder {
        final Face face;
        final List<UUID> props = new ArrayList<>();
        final List<BlockPos> real = new ArrayList<>();
        int step = -1;
        long nextAt;
        boolean up;
        /** [siege408] The army's logs in it, and whose it is. */
        int logs;
        @Nullable UUID town;

        Ladder(Face face) {
            this.face = face;
        }

        public boolean up() { return up; }
        public Face face() { return face; }

        /** Two engineers carry it to the foot; there, it is laid and raised. */
        void carry(ServerLevel level, List<UUID> hands, long now) {
            BlockPos foot = face.out(2);
            int there = 0;
            for (int i = 0; i < hands.size(); i++) {
                Armies.Fighter f = Armies.fighter(hands.get(i));
                if (f == null) continue;
                Direction across = face.in.getClockWise();
                BlockPos p = foot.relative(across, i == 0 ? -1 : 1);
                f.place(level, p.getX() + 0.5, p.getZ() + 0.5, Armies.yawTo(face.in.getStepX(), face.in.getStepZ()));
                if (level.getEntity(f.id) instanceof VillageFolkEntity e && e.distanceToSqr(p.getX() + 0.5, e.getY(), p.getZ() + 0.5) < 9.0) there++;
            }
            if (step < 0 && (there > 0 || forTests)) begin(level, now);
        }

        /** Laid on the ground, its foot at the wall: the props. */
        void begin(ServerLevel level, long now) {
            step = 0;
            nextAt = now;
            BlockState rung = Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.NORTH);
            BlockPos foot = face.out(1);
            float yaw = Armies.yawTo(face.in.getStepX(), face.in.getStepZ());
            int h = face.height() + 1;
            for (int k = 0; k < h; k++) {
                SiegeProps.Block b = SiegeProps.block(level, foot.getX() + 0.5, face.ground, foot.getZ() + 0.5, yaw, rung, segTr(k, 90), SiegeProps.aboutX(-90),
                    SiegeProps.v(1, 1, 1));
                props.add(b.getUUID());
            }
            BlockState hook = Blocks.TRIPWIRE_HOOK.defaultBlockState();
            SiegeProps.Block hb = SiegeProps.block(level, foot.getX() + 0.5, face.ground, foot.getZ() + 0.5, yaw, hook, segTr(h, 90), SiegeProps.aboutX(-90), SiegeProps.v(1, 1, 1));
            props.add(hb.getUUID());
            level.playSound(null, foot, SoundEvents.WOOD_PLACE, SoundSource.NEUTRAL, 1.5F, 0.8F);
        }

        /** A rung's pose with the ladder swung back {@code deg} degrees from upright (90: lying flat, away from the wall). */
        static org.joml.Vector3f segTr(int k, float deg) {
            // The ladder's foot at the wall's foot; each segment k up its length, turned about the foot.
            org.joml.Vector3f p = new org.joml.Vector3f(-0.5F, (float) k, -0.5F);
            new org.joml.Quaternionf().rotateX((float) Math.toRadians(-deg)).transform(p);
            return p;
        }

        void tick(ServerLevel level, long tick) {
            if (step < 0 || up) return;
            long now = level.getGameTime();
            if (now < nextAt) return;
            step++;
            nextAt = now + RAISE_TICKS;
            float deg = Math.max(0, 90 - step * (90f / RAISE_STEPS));
            for (int k = 0; k < props.size(); k++) {
                if (level.getEntity(props.get(k)) instanceof SiegeProps.Block b) b.pose(b.state, segTr(k, deg), SiegeProps.aboutX(-deg), SiegeProps.v(1, 1, 1), RAISE_TICKS);
            }
            BlockPos foot = face.out(1);
            if (step == 1) level.playSound(null, foot, SoundEvents.WOODEN_TRAPDOOR_OPEN, SoundSource.NEUTRAL, 1.5F, 0.6F);
            if (deg <= 0) {
                up = true;
                level.playSound(null, foot.above(face.height()), SoundEvents.CHAIN_PLACE, SoundSource.NEUTRAL, 2.0F, 0.7F);
                level.playSound(null, foot.above(face.height()), SoundEvents.WOOD_HIT, SoundSource.NEUTRAL, 2.0F, 0.6F);
                level.sendParticles(ParticleTypes.CRIT, foot.getX() + 0.5, face.walk + 0.2, foot.getZ() + 0.5, 6, 0.3, 0.1, 0.3, 0.1);
                // Real rungs up the face; the props of the ladder itself go (the hook stays over the battlements).
                Direction out = face.in.getOpposite();
                BlockState rung = Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, out);
                for (int y = face.ground; y <= face.walk - 1; y++) {
                    BlockPos p = new BlockPos(foot.getX(), y, foot.getZ());
                    BlockState was = level.getBlockState(p);
                    if ((was.isAir() || was.canBeReplaced()) && !WarSafety.inZone(p)) {
                        level.setBlock(p, rung, 3);
                        real.add(p.immutable());
                    }
                }
                for (int k = 0; k < props.size() - 1; k++) SiegeProps.remove(level, props.get(k));
                UUID hook = props.get(props.size() - 1);
                props.clear();
                props.add(hook);
                if (town != null) standing(town, real);
            }
        }

        int dismantle(ServerLevel level) {
            for (UUID id : props) SiegeProps.remove(level, id);
            props.clear();
            for (BlockPos p : real) if (level.getBlockState(p).is(Blocks.LADDER)) level.setBlock(p, Blocks.AIR.defaultBlockState(), 3);
            real.clear();
            int back = logs;
            logs = 0;
            return back;
        }

        /** Tests: raised whether or not anybody carries it. */
        boolean forTests;
    }

    // ------------------------------------------------------------------ the mine

    /** A sappers' gallery under the wall, and the breach when it is fired. */
    public static final class Mine {
        final Face face;
        int dug;
        boolean fired;
        long lastDig;
        @Nullable BlockPos breachTop;
        final int length;

        Mine(Face face) {
            this.face = face;
            this.length = 6 + 3;                                              // from its pit six out, under the wall's three
        }

        public boolean fired() { return fired; }
        public int dug() { return dug; }
        public Face face() { return face; }

        /** The gallery's next block (its floor and its roof), from the pit in under the wall. */
        BlockPos at(int k) {
            return new BlockPos(face.column.getX(), face.ground - 2, face.column.getZ()).relative(face.in, k - 6);
        }

        /** The sappers at the face of the gallery: a block every half a minute ([siege408] it was every second, the wall down in ten: a siege over before an engine was off its wagon); propped as they go; under the wall, fired. */
        void dig(ServerLevel level, Siege s, List<UUID> hands, long now) {
            if (fired) return;
            BlockPos head = at(Math.max(0, dug - 1));
            for (int i = 0; i < hands.size(); i++) {
                Armies.Fighter f = Armies.fighter(hands.get(i));
                if (f == null) continue;
                BlockPos p = dug < 2 ? at(0).relative(face.in.getOpposite(), 1 + i).above(2) : head.relative(face.in.getOpposite(), i);
                f.place(level, p.getX() + 0.5, p.getZ() + 0.5, Armies.yawTo(face.in.getStepX(), face.in.getStepZ()));
                f.ty = p.getY();
            }
            if (now - lastDig < DIG_EVERY / (Campaigns.hurried() ? 4 : 1) && !forTests) return;
            lastDig = now;
            if (dug == 0) {                                                   // the pit: down two from the ground, a step in
                for (int y = 0; y < 2; y++) dig(level, s, at(0).relative(face.in.getOpposite()).above(y + 1));
            }
            BlockPos p = at(dug);
            dig(level, s, p);
            dig(level, s, p.above());
            if (dug % 2 == 1) {
                // A prop at the gallery's side: a spruce post, like the game's mineshafts.
                BlockPos post = p.relative(face.in.getClockWise());
                BlockState was = level.getBlockState(post);
                if (was.isAir()) WarDamage.set(level, s.defender, post, Blocks.SPRUCE_FENCE.defaultBlockState());
            }
            dug++;
            if (dug >= length) fire(level, s);
        }

        void dig(ServerLevel level, Siege s, BlockPos p) {
            BlockState st = level.getBlockState(p);
            if (st.isAir()) return;
            if (!WarDamage.set(level, s.defender, p, Blocks.AIR.defaultBlockState())) return;
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, st), p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5, 10, 0.3, 0.3, 0.3, 0.05);
            level.playSound(null, p, st.getSoundType().getBreakSound(), SoundSource.BLOCKS, 1.0F, 0.8F);
        }

        /** The props fired: the wall over the gallery comes down into it, the stones each side cracked; a breach. */
        void fire(ServerLevel level, Siege s) {
            fired = true;
            Direction along = face.in.getClockWise();
            BlockPos base = new BlockPos(face.column.getX(), face.ground, face.column.getZ());
            int fell = 0, stood = 0;
            for (int a = -2; a <= 2; a++) {
                for (int d = 0; d < 3; d++) {
                    BlockPos col = base.relative(along, a).relative(face.in, d);
                    int topY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, col.getX(), col.getZ()) - 1;
                    // Down into the gallery: the column over it hollowed under, so it falls.
                    for (int y = face.ground - 1; y >= face.ground - 2; y--) {
                        BlockPos under = new BlockPos(col.getX(), y, col.getZ());
                        if (!level.getBlockState(under).isAir()) WarDamage.set(level, s.defender, under, Blocks.AIR.defaultBlockState());
                    }
                    for (int y = face.ground; y <= topY; y++) {
                        BlockPos p = new BlockPos(col.getX(), y, col.getZ());
                        BlockState st = level.getBlockState(p);
                        if (st.isAir()) continue;
                        stood++;
                        boolean edge = Math.abs(a) == 2;
                        if (edge && level.getRandom().nextInt(3) > 0) {
                            crack(level, s, p, st);
                            continue;
                        }
                        if (!WarSafety.mayBreak(level, s.defender, p)) continue;
                        WarDamage.note(level, s.defender, p);
                        BlockState falls = rubble(st, level.getRandom().nextInt(4) == 0);
                        level.setBlock(p, falls, 2);
                        FallingBlockEntity fb = FallingBlockEntity.fall(level, p, falls);
                        fb.dropItem = false;
                        // The higher it stood, the further out it is thrown: a slope of rubble out from the breach.
                        double outward = 0.12 + 0.07 * (y - face.ground) + level.getRandom().nextDouble() * 0.08;
                        fb.setDeltaMovement((level.getRandom().nextDouble() - 0.5) * 0.2 - face.in.getStepX() * outward, 0.15 + level.getRandom().nextDouble() * 0.15,
                            (level.getRandom().nextDouble() - 0.5) * 0.2 - face.in.getStepZ() * outward);
                        fell++;
                    }
                }
            }
            // Where it lands is the siege's too: the fall's ground written down so the mending takes it up again.
            for (int a = -4; a <= 4; a++) for (int d = -9; d < 4; d++) for (int y = face.ground - 2; y <= face.ground + 3; y++) {
                BlockPos p = base.relative(along, a).relative(face.in, d).atY(y);
                if (level.getBlockState(p).isAir()) WarDamage.note(level, s.defender, p);
            }
            BlockPos mid = base.above(Math.max(1, face.height() / 2));
            level.playSound(null, mid, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 4.0F, 0.6F);
            level.playSound(null, mid, SoundEvents.STONE_BREAK, SoundSource.BLOCKS, 3.0F, 0.5F);
            level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, mid.getX() + 0.5, mid.getY(), mid.getZ() + 0.5, 1, 0, 0, 0, 0);
            level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, mid.getX() + 0.5, mid.getY(), mid.getZ() + 0.5, 60, 2.5, 2.0, 2.5, 0.03);
            level.sendParticles(ParticleTypes.CLOUD, mid.getX() + 0.5, base.getY() + 0.5, mid.getZ() + 0.5, 40, 3.0, 0.5, 3.0, 0.08);
            s.breachPercent = stood == 0 ? 0 : Math.min(100, fell * 100 / Math.max(1, stood));
            breachTop = base.relative(face.in, 3).atY(face.ground);
            Companies.shakeNear(level, base.getX(), base.getZ(), 24, 15);
            WarCommand.note(s.defender, "breach", "the sappers' mine brought down the wall: a breach (" + s.breachPercent + "%)");
            WarCommand.note(s.attacker, "breach", "our mine brought down " + Villages.name(s.defender) + "'s wall");
            Villages.tell(s.defender, level.getDayTime() / 24000L, "the enemy's sappers mined under our wall and brought a stretch of it down");
        }

        /** Tests: dug at once. */
        boolean forTests;
    }

    /** A block come down as rubble: stone as cobblestone (some as gravel), bricks as cracked or cobble. */
    static BlockState rubble(BlockState st, boolean gravel) {
        if (gravel) return Blocks.GRAVEL.defaultBlockState();
        if (st.is(Blocks.STONE_BRICKS) || st.is(Blocks.MOSSY_STONE_BRICKS) || st.is(Blocks.CRACKED_STONE_BRICKS)) return Blocks.COBBLESTONE.defaultBlockState();
        if (st.is(Blocks.DEEPSLATE_BRICKS) || st.is(Blocks.DEEPSLATE_TILES) || st.is(Blocks.POLISHED_DEEPSLATE)) return Blocks.COBBLED_DEEPSLATE.defaultBlockState();
        if (st.getBlock() instanceof net.minecraft.world.level.block.SlabBlock || st.getBlock() instanceof net.minecraft.world.level.block.StairBlock
            || st.getBlock() instanceof net.minecraft.world.level.block.WallBlock || !st.isCollisionShapeFullBlock(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, BlockPos.ZERO)) {
            return Blocks.COBBLESTONE.defaultBlockState();
        }
        return st;
    }

    /** A stone beside the breach cracked (stone bricks as cracked ones, cobble as mossy). */
    static void crack(ServerLevel level, Siege s, BlockPos p, BlockState st) {
        BlockState to = st.is(Blocks.STONE_BRICKS) ? Blocks.CRACKED_STONE_BRICKS.defaultBlockState()
            : st.is(Blocks.DEEPSLATE_BRICKS) ? Blocks.CRACKED_DEEPSLATE_BRICKS.defaultBlockState()
            : st.is(Blocks.COBBLESTONE) ? Blocks.MOSSY_COBBLESTONE.defaultBlockState() : null;
        if (to != null) WarDamage.set(level, s.defender, p, to);
    }

    // ------------------------------------------------------------------ the defenders

    /** The defenders' answer, every half second: oil on whoever is at the gate; the arrow slits loosing at the works. */
    static void defend(ServerLevel level, Siege s, long now) {
        oil(level, s, now);
        slits(level, s, now);
    }

    /** Boiling oil through the murder hole over the gate, on any enemy at it: a cauldron tipped, steam, scalds and flame. */
    static void oil(ServerLevel level, Siege s, long now) {
        if (s.murder == null || s.gate == null || now - s.lastOil < 160) return;
        BlockPos below = s.gate.relative(s.gateOut, 1);
        AABB box = new AABB(below).inflate(2.0, 3.0, 2.0);
        List<VillageFolkEntity> under = level.getEntitiesOfClass(VillageFolkEntity.class, box, e -> {
            Armies.Fighter f = Armies.fighter(e.getUUID());
            return f != null && !f.down() && f.army != null && f.army.town.equals(s.attacker);
        });
        if (under.isEmpty()) return;
        s.lastOil = now;
        // [siege408] The pot is kept boiling on the town's own coal: a lump a pour, and none poured with none to burn.
        Villages.Village dv = Villages.get(s.defender);
        if (dv != null && !TownWork.take(level, dv, x -> x.is(net.minecraft.world.item.Items.COAL) || x.is(net.minecraft.world.item.Items.CHARCOAL), 1)) return;
        pour(level, s.murder, below, s.gateOut);
        for (VillageFolkEntity e : under) {
            e.igniteForSeconds(3.0F);
            e.hurt(level.damageSources().hotFloor(), 3.0F);
        }
        WarCommand.note(s.defender, "oil", "boiling oil poured on the enemy at the gate");
    }

    /** The oil's picture: the cauldron tipping over the hole, the stream and the cloud of steam below. */
    public static void pour(ServerLevel level, BlockPos hole, BlockPos below, Direction out) {
        float yaw = Armies.yawTo(out.getStepX(), out.getStepZ());
        SiegeProps.Block pot = SiegeProps.block(level, hole.getX() + 0.5, hole.getY(), hole.getZ() + 0.5, yaw, Blocks.LAVA_CAULDRON.defaultBlockState(),
            SiegeProps.v(-0.5, 0, -0.5), SiegeProps.none(), SiegeProps.v(1, 1, 1));
        pot.pose(pot.state, SiegeProps.v(-0.5, 0.3, 0.2), SiegeProps.aboutX(55), SiegeProps.v(1, 1, 1), 10);
        POTS.put(pot.getUUID(), level.getGameTime() + 60);
        for (int y = hole.getY(); y > below.getY(); y--) {
            level.sendParticles(ParticleTypes.FALLING_LAVA, hole.getX() + 0.5, y + 0.5, hole.getZ() + 0.5, 3, 0.2, 0.4, 0.2, 0.0);
            level.sendParticles(ParticleTypes.DRIPPING_DRIPSTONE_LAVA, hole.getX() + 0.5, y + 0.5, hole.getZ() + 0.5, 2, 0.25, 0.4, 0.25, 0.0);
        }
        level.sendParticles(ParticleTypes.CLOUD, below.getX() + 0.5, below.getY() + 0.6, below.getZ() + 0.5, 30, 1.2, 0.6, 1.2, 0.05);
        level.sendParticles(ParticleTypes.WHITE_SMOKE, below.getX() + 0.5, below.getY() + 1.0, below.getZ() + 0.5, 25, 1.0, 1.2, 1.0, 0.04);
        level.sendParticles(ParticleTypes.LAVA, below.getX() + 0.5, below.getY() + 0.3, below.getZ() + 0.5, 6, 0.8, 0.1, 0.8, 0.0);
        level.playSound(null, below, SoundEvents.LAVA_EXTINGUISH, SoundSource.BLOCKS, 2.0F, 0.7F);
        level.playSound(null, below, SoundEvents.BUCKET_EMPTY_LAVA, SoundSource.BLOCKS, 2.0F, 0.8F);
    }

    private static final Map<UUID, Long> POTS = new ConcurrentHashMap<>();

    /** The arrow slits and crenels: a defender's archers loosing flat at the nearest of the works' men, a flash at each slit. */
    static void slits(ServerLevel level, Siege s, long now) {
        for (Map.Entry<UUID, Long> e : POTS.entrySet()) if (now >= e.getValue()) { SiegeProps.remove(level, e.getKey()); POTS.remove(e.getKey()); }
        if (now - s.lastSlit < 50) return;
        s.lastSlit = now;
        List<Companies.Company> mine = Companies.of(s.defender);
        for (Companies.Company c : mine) {
            if (c.kind != Companies.Kind.ARCHERS || c.spirit == Companies.Spirit.ROUTED) continue;
            Companies.Company foe = Companies.nearestEnemy(c);
            if (foe == null) continue;
            List<VillageFolkEntity> archers = Barrages.archers(level, c);
            int n = 0;
            for (VillageFolkEntity a : archers) {
                if (n >= 6) break;
                double tx = foe.x + (level.getRandom().nextDouble() - 0.5) * 3, tz = foe.z + (level.getRandom().nextDouble() - 0.5) * 3;
                double ty = Barrages.ground(level, tx, tz, (int) a.getY());
                if (Barrages.loose(level, a, tx, ty, tz, 20.0, false)) {
                    level.sendParticles(ParticleTypes.END_ROD, a.getX(), a.getEyeY(), a.getZ(), 2, 0.1, 0.1, 0.1, 0.01);
                    level.sendParticles(ParticleTypes.CRIT, a.getX(), a.getEyeY(), a.getZ(), 5, 0.2, 0.2, 0.2, 0.1);
                    n++;
                }
            }
        }
    }

    // ------------------------------------------------------------------ the sally

    /** A garrison strong enough sallies out at the engineers, and goes back in a while after. Whether it went. */
    public static boolean sally(ServerLevel level, Siege s, Companies.Company c, BlockPos at) {
        if (c.spirit == Companies.Spirit.ROUTED || !c.kind.melee()) return false;
        Companies.order(level, c, Companies.Order.CHARGE, at, null, "the garrison");
        s.sallyAt = level.getGameTime();
        WarCommand.note(s.defender, "sally", c.name() + " sallied out at the siege works");
        return true;
    }

    // ------------------------------------------------------------------ tests

    /** Tests: a siege's works laid against this face: a tower, a ladder, a mine as asked; rolled and raised as if pushed. */
    public static Siege worksForTests(ServerLevel level, UUID attacker, UUID defender, @Nullable Face tower, @Nullable Face ladder, @Nullable Face mine) {
        Siege s = begin(attacker, defender);
        if (tower != null) { s.tower = Tower.build(level, attacker, tower, null); s.tower.forTests = true; }
        if (ladder != null) { Ladder l = new Ladder(ladder); l.forTests = true; s.ladders.add(l); }
        if (mine != null) { s.mine = new Mine(mine); s.mine.forTests = true; }
        return s;
    }

    /** Tests: each climber where it is and what it is about. */
    public static String climbersForTests(ServerLevel level) {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<UUID, Climb> e : CLIMBERS.entrySet()) {
            Armies.Fighter f = Armies.fighter(e.getKey());
            Entity g = level.getEntity(e.getKey());
            if (f == null || g == null) { sb.append("[gone] "); continue; }
            sb.append(String.format(java.util.Locale.ROOT, "[%.1f,%.1f,%.1f climb=%s q=%d to %.1f,%.1f,%.1f foot %s top %s nav=%s] ", g.getX() % 1000, g.getY(), g.getZ() % 1000,
                f.climb, e.getValue().queue(), f.tx % 1000, f.ty, f.tz % 1000, e.getValue().foot().toShortString(), e.getValue().top().toShortString(),
                g instanceof VillageFolkEntity v && v.getNavigation().isInProgress()));
        }
        return sb.toString();
    }

    /** Tests: the ladders begun at once (laid, to swing up). */
    public static void raiseForTests(ServerLevel level, Siege s) {
        for (Ladder l : s.ladders) if (l.step < 0) l.begin(level, level.getGameTime());
    }

    /** Tests: a block of the mine dug (and the wall fired when it is under it). */
    public static void digForTests(ServerLevel level, Siege s) {
        if (s.mine != null) s.mine.dig(level, s, List.of(), level.getGameTime());
    }

    /** Tests: the tower rolled to the wall at once (as it would be in a minute). */
    public static void dockForTests(ServerLevel level, Siege s) {
        if (s.tower == null) return;
        s.tower.s = 0.01;
        s.tower.tick(level, 0);
        s.tower.tick(level, 2);
    }
}
