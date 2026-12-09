package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [transport] The stone bridge that replaces the ferry.
 * <ul>
 * <li><b>When.</b> Once the ferry has run a few days and the town has the stone to spare for a bridge (the builders'
 *     own stone kept back), the crossing is put to the town (the seam: {@link #pollBy}). A town with voters enough for
 *     a referendum puts it to all its folk as a great work (Referendums, BigWorks), drawn at the ferry's crossing, and
 *     builds it together on the works day and after; the great work opened, the ferry retires. A smaller town leaves it
 *     to its council, and builds it as below. Each councillor weighs it: one whose work is over the water is for it, a
 *     hard worker likes it, the elder likes it with money in the treasury, a grumbler grudges the stone, and the
 *     ferryman votes to keep its ferry. Voted down, it is put again a week on. A great-work bridge the town built of
 *     its own accord near the ferry retires it too.</li>
 * <li><b>The bridge.</b> Beside the ferry's crossing (so the ferry runs while it goes up), from bank to bank: piers of
 *     stone from the river bed, an arch between each pair (its shoulders upside-down stairs), as many arches as the
 *     water is wide (one to every five blocks), a deck five wide two above the water, a wall either side and a lantern
 *     on the wall every six, and stairs down to the ground at each end. All of it the town's real stone out of the
 *     stores (stone bricks if the masons have made them, cobblestone else, and the lanterns the smith's), laid a
 *     dozen blocks a visit by a hand at the town's works.</li>
 * <li><b>Then.</b> The bridge open, the ferry rows its last crossing (Ferries.retire): the boat back into the stores,
 *     the ferryman to another trade. The chronicle tells it all.</li>
 * </ul>
 */
public final class Bridges {

    private Bridges() {}

    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();

    /** Where the bridge is: not asked, put to the town, voted, being built, open; or voted down for now. */
    public enum Stage { NONE, ASKED, BUILDING, OPEN, REJECTED }

    /** What the town said. */
    public enum Verdict { PENDING, FOR, AGAINST }

    /**
     * How a big work is put to the town. The council's vote is the default; the referendums (civic), once merged, put
     * the question to everybody instead by passing their own here. Asked once a visit until it says FOR or AGAINST.
     */
    public interface Poll {
        Verdict ask(ServerLevel level, Villages.Village v, String key, String question);
    }

    private static volatile Poll poll = Bridges::byTheTown;

    /** The referendum the ferry's bridge was put to (its question's id), while it is open or its great work is building. */
    static final String WORKS_NOTE = "ferry/works";
    /** A great-work bridge this near the ferry's crossing does its work. */
    static final int NEAR_WORKS = 32;

    /** The ferry runs this many days before a bridge is asked for, and a no is asked again after this many. */
    static final long FERRY_DAYS = 2, ASK_AGAIN = 7;
    /** Blocks a visit. */
    static final int STEPS = 12;
    /** How far to the side of the ferry's crossing the bridge goes, tried in turn. */
    private static final int[] OFFSETS = { 5, -5, 7, -7, 4, -4, 9, -9 };

    /** The bridges' blocks, worked out once each, by village. */
    private static final Map<UUID, List<Place>> PLANS = new ConcurrentHashMap<>();
    /** Tests: the vote said this. */
    private static volatile Verdict forced;

    public static void resetForTests() {
        PLANS.clear();
        forced = null;
        poll = Bridges::byTheTown;
    }

    // ------------------------------------------------------------------ the town's day

    /** Every few seconds with the ferry (Ferries.work): the bridge asked for, voted, built and opened. */
    static void tick(ServerLevel level, Villages.Village v, Ferries.Crossing c) {
        long day = level.getDayTime() / 24000L;
        // A great-work bridge standing by the crossing (the town's vote on the ferry's, or one of its own accord): the
        // ferry's work is done.
        if (c.state == Ferries.State.RUNNING && (c.bridge != Stage.BUILDING || byTheWorks(v.id()))) {
            CompoundTag done = worksBridgeNear(v.id(), c);
            if (done != null) {
                openedByTheWorks(level, v, c, done);
                return;
            }
        }
        switch (c.bridge) {
            case NONE, REJECTED -> {
                if (c.state != Ferries.State.RUNNING) return;
                if (c.bridge == Stage.REJECTED && day - c.lastAsked < ASK_AGAIN) return;
                if (day - c.startedDay < FERRY_DAYS || !richEnough(level, v, c)) return;
                if (!site(level, c)) return;
                c.bridge = Stage.ASKED;
                c.lastAsked = day;
                Ferries.save(v.id(), c);
                ask(level, v, c);
            }
            case ASKED -> ask(level, v, c);
            case BUILDING -> {
                if (byTheWorks(v.id())) watchTheWorks(level, v, c);
                else build(level, v, c, CityTree.worksSteps(v.id(), "bridges", STEPS), false);   // [perks] Turnpikes
            }
            case OPEN -> {
                if (c.state != Ferries.State.RETIRED) Ferries.retire(level, v, c);
            }
        }
    }

    /** Has the town the stone for the bridge, over what its builders keep back? */
    static boolean richEnough(ServerLevel level, Villages.Village v, Ferries.Crossing c) {
        if (Villages.ageOf(v.id()).ordinal() < Villages.Age.STONE.ordinal()) return false;
        int need = c.bridgeA == null ? (c.width + 6) * 9 + 40 : plan(level, c).size();
        return stone(level, v.id()) >= need + Math.max(Masonry.BUILDERS_STONE, Villages.stoneHeldBack(v.id()));
    }

    /** The stores' stone that will do for a bridge: stone bricks, cobblestone and stone. */
    static int stone(ServerLevel level, UUID village) {
        return Market.stock(level, village, s -> s.is(Items.STONE_BRICKS) || s.is(Items.COBBLESTONE) || s.is(Items.STONE));
    }

    private static void ask(ServerLevel level, Villages.Village v, Ferries.Crossing c) {
        String question = "build a stone bridge over the water to " + c.toWhat + " at " + c.where() + ", in place of the ferry";
        Verdict said = forced != null ? forced : poll.ask(level, v, "bridge/" + c.where(), question);
        if (forced != null) {
            c.vote = said == Verdict.FOR ? "it was agreed" : "it was voted down";
            forced = null;
        }
        long day = level.getDayTime() / 24000L;
        switch (said) {
            case PENDING -> { }
            case FOR -> {
                c.bridge = Stage.BUILDING;
                c.votedDay = day;
                Ferries.save(v.id(), c);
                Villages.tell(v.id(), day, "the town resolved to " + question + " (" + c.vote + "); the ferry runs till it is open");
                LOG.info("[MCA-BRIDGE] {}: the bridge at {} voted ({})", Villages.name(v.id()), c.where(), c.vote);
            }
            case AGAINST -> {
                c.bridge = Stage.REJECTED;
                c.lastAsked = day;
                Ferries.save(v.id(), c);
                Villages.tell(v.id(), day, "a stone bridge in place of the ferry was voted down (" + c.vote + "); the ferry runs on");
            }
        }
    }

    /**
     * The council's vote on the bridge, each councillor for or against as it sees it: its own work over the water (for),
     * a hard worker (for), the elder with the treasury full (for), a grumbler (against the stone), the ferryman (against:
     * it is its trade). A tie is a no. Said at once, and the words kept for the chronicle.
     */
    static Verdict council(ServerLevel level, Villages.Village v, String key, String question) {
        Ferries.Crossing c = Ferries.crossing(v.id());
        List<VillageFolkEntity> members = Council.members(v.id());
        if (c == null || members.isEmpty()) return Verdict.PENDING;
        int yes = 0, no = 0;
        List<String> against = new ArrayList<>();
        int home = c.side(v.centre());
        boolean rich = Ledger.coins(v.id()) >= 40;
        for (VillageFolkEntity m : members) {
            int s = 0;
            WorkZone z = m.workZone();
            if (z != null && c.side(z.center()) != home && c.near(z.center(), 96)) s += 3;
            if (m.life().has(Social.Trait.HARDWORKING)) s += 2;
            if (m.life().has(Social.Trait.CURIOUS)) s += 1;
            if (m.isElder() && rich) s += 2;
            if (m.life().has(Social.Trait.GRUMPY)) s -= 2;
            if (m.stationTask() == AssistantEntity.StationTask.FERRY) s -= 5;
            if (c.crossings >= 30) s += 1;
            s += Math.floorMod(m.getUUID().hashCode() >> 5, 3) - 1;        // a little of its own mind
            if (s > 0) yes++;
            else {
                no++;
                against.add(m.displayNameCap() + (m.stationTask() == AssistantEntity.StationTask.FERRY ? " the ferryman" : ""));
            }
        }
        c.vote = "the council voted " + yes + " to " + no + (against.isEmpty() ? "" : ", " + String.join(" and ", against) + " against");
        return yes > no ? Verdict.FOR : Verdict.AGAINST;
    }

    // ------------------------------------------------------------------ the referendum and the great works

    /**
     * The bridge put to the town: to all its folk in a referendum, as a great work drawn at the ferry's crossing, where
     * it has voters enough for one (BigWorks.GROWN_AT_LEAST); else to the council. Pending while the question is open
     * (or cannot be put yet: another great work in hand, or another question on the works before the town).
     */
    static Verdict byTheTown(ServerLevel level, Villages.Village v, String key, String question) {
        UUID id = v.id();
        Ferries.Crossing c = Ferries.crossing(id);
        if (c == null) return Verdict.PENDING;
        long day = level.getDayTime() / 24000L;
        String held = Ledger.note(id, WORKS_NOTE);
        if (held == null || held.isEmpty()) {
            if (Elections.voters(id).size() < BigWorks.GROWN_AT_LEAST) return council(level, v, key, question);
            if (BigWorks.underWay(id) || Referendums.waitsUntil(id, BigWorks.Work.BRIDGE) > day) return Verdict.PENDING;
            for (CompoundTag q : Referendums.open(id)) if (Referendums.WORKS.equals(q.getString("kind"))) return Verdict.PENDING;
            WorksPlans.Plan plan = worksPlan(level, c);
            BigWorks.Proposal p = plan == null ? null : BigWorks.propose(level, v, plan);
            if (p == null) return council(level, v, key, question);         // no stone the great works would build in
            CompoundTag q = Referendums.callWorks(level, v, p, day, day + Referendums.CAMPAIGN);
            Ledger.note(id, WORKS_NOTE, Integer.toString(q.getInt("id")));
            c.vote = "put to the whole town, the vote on day " + (day + Referendums.CAMPAIGN + 1);
            return Verdict.PENDING;
        }
        CompoundTag q;
        try {
            q = Referendums.question(id, Integer.parseInt(held));
        } catch (NumberFormatException e) {
            q = null;
        }
        if (q == null) {                                                   // the question lost from the books: put again
            Ledger.note(id, WORKS_NOTE, "");
            return Verdict.PENDING;
        }
        if (!q.getBoolean("counted")) return Verdict.PENDING;
        c.vote = "the town voted " + q.getInt("ayes") + " to " + q.getInt("nays");
        if (q.getBoolean("carried")) return Verdict.FOR;                  // the great works build it (Referendums.decide)
        Ledger.note(id, WORKS_NOTE, "");
        return Verdict.AGAINST;
    }

    /** Is the ferry's bridge the town's great work (voted in a referendum), not the builders' own? */
    static boolean byTheWorks(UUID village) {
        String held = Ledger.note(village, WORKS_NOTE);
        return held != null && !held.isEmpty();
    }

    /** The ferry's bridge drawn as a great work (WorksPlans.bridge) at the place found beside the crossing. */
    @Nullable
    static WorksPlans.Plan worksPlan(ServerLevel level, Ferries.Crossing c) {
        if (c.bridgeA == null || c.bridgeB == null) return null;
        int span = (int) Math.round(Math.sqrt(c.bridgeA.atY(0).distSqr(c.bridgeB.atY(0))));
        if (span < 2) return null;
        int rank = "its fields".equals(c.toWhat) ? 3 : "its mine".equals(c.toWhat) ? 1 : 2;
        WorksPlans.Crossing w = new WorksPlans.Crossing(c.bridgeA.getX(), c.bridgeA.getZ(), c.way, 1, span - 1, c.surface, rank,
            "over the water to " + c.toWhat + ", in place of the ferry");
        return WorksPlans.bridge(level, w);
    }

    /** The great work under way: built and opened, the ferry retires; gone without a bridge, the town may be asked again. */
    private static void watchTheWorks(ServerLevel level, Villages.Village v, Ferries.Crossing c) {
        if (BigWorks.underWay(v.id())) return;                             // building, or waiting to be opened
        if (worksBridgeNear(v.id(), c) != null) return;                    // opened: seen to at the top of tick
        Ledger.note(v.id(), WORKS_NOTE, "");
        c.bridge = Stage.NONE;
        Ferries.save(v.id(), c);
    }

    /** A great-work bridge the town has opened near the ferry's crossing, or null. */
    @Nullable
    static CompoundTag worksBridgeNear(UUID village, Ferries.Crossing c) {
        net.minecraft.world.phys.Vec3 mid = c.middle();
        for (Tag t : CivicRecord.list(CivicRecord.town(village), "worksDone")) {
            if (!(t instanceof CompoundTag w) || !BigWorks.Work.BRIDGE.name().equals(w.getString("kind"))) continue;
            BlockPos site = BlockPos.of(w.getLong("site"));
            double dx = site.getX() + 0.5 - mid.x, dz = site.getZ() + 0.5 - mid.z;
            if (dx * dx + dz * dz <= NEAR_WORKS * NEAR_WORKS) return w;
        }
        return null;
    }

    /** The great work's bridge open by the crossing: the ferry rows its last. */
    private static void openedByTheWorks(ServerLevel level, Villages.Village v, Ferries.Crossing c, CompoundTag done) {
        long day = level.getDayTime() / 24000L;
        c.bridge = Stage.OPEN;
        c.bridgeOpenedDay = done.contains("day") ? done.getLong("day") : day;
        if (c.vote.isEmpty()) c.vote = "built by the whole town";
        Ledger.note(v.id(), WORKS_NOTE, "");
        Villages.tell(v.id(), day, "the town's new stone bridge stands open by the ferry, and nobody needs the ferry over the water to "
            + c.toWhat + " any more");
        LOG.info("[MCA-BRIDGE] {}: the great work's bridge opened by the ferry at {}", Villages.name(v.id()), c.where());
        Ferries.save(v.id(), c);
        Ferries.retire(level, v, c);
    }

    // ------------------------------------------------------------------ where it goes

    /** Find the bridge's place beside the ferry: a straight crossing a few blocks along the river, with banks both sides. */
    static boolean site(ServerLevel level, Ferries.Crossing c) {
        if (c.bridgeA != null) return true;
        Vec mid = new Vec(c);
        Direction side = c.way.getClockWise();
        for (int off : OFFSETS) {
            int x = mid.x + side.getStepX() * off, z = mid.z + side.getStepZ() * off;
            Ferries.Crossing m = Ferries.measure(level, x, z, c.way);
            if (m == null || m.surface != c.surface) continue;
            c.bridgeA = m.bankA;
            c.bridgeB = m.bankB;
            c.bridgeSide = off;
            return true;
        }
        return false;
    }

    private record Vec(int x, int z) {
        Vec(Ferries.Crossing c) {
            this((c.bankA.getX() + c.bankB.getX()) / 2, (c.bankA.getZ() + c.bankB.getZ()) / 2);
        }
    }

    /** One block of the bridge: where, and what (a kind of stone work, a stair's way). */
    record Place(BlockPos pos, char what, Direction facing) {}

    /** The stone work: P a pier block, D deck, A an abutment, S an arch's shoulder (an upside-down stair), W the wall, R a ramp's stair, L a lantern. */
    static List<Place> plan(ServerLevel level, Ferries.Crossing c) {
        List<Place> out = new ArrayList<>();
        if (c.bridgeA == null || c.bridgeB == null) return out;
        Direction way = c.way, side = way.getClockWise();
        int deck = c.surface + 2;
        int span = (int) Math.round(Math.sqrt(c.bridgeA.atY(0).distSqr(c.bridgeB.atY(0))));    // bank to bank
        int water = span - 1;
        int arches = Math.max(1, (int) Math.round(water / 5.0));
        List<Integer> supports = new ArrayList<>();
        supports.add(0);
        for (int j = 1; j < arches; j++) {
            int p = (int) Math.round(j * (water + 1) / (double) arches);
            if (p > 1 && p < water && !supports.contains(p)) supports.add(p);
        }
        supports.add(span);
        BlockPos a = c.bridgeA.atY(deck);
        // The piers, from the bed up.
        for (int s = 1; s < supports.size() - 1; s++) {
            int p = supports.get(s);
            for (int l = -2; l <= 2; l++) {
                BlockPos top = a.relative(way, p).relative(side, l).below();
                int bed = bedBelow(level, top, c.surface);
                for (int y = bed; y <= top.getY(); y++) out.add(new Place(new BlockPos(top.getX(), y, top.getZ()), 'P', way));
            }
        }
        // The abutments at the banks, under the deck's ends.
        for (int end : new int[]{ 0, span }) {
            for (int l = -2; l <= 2; l++) {
                BlockPos under = a.relative(way, end).relative(side, l).below();
                for (int d = 0; d < 3; d++) {
                    BlockPos q = under.below(d);
                    BlockState st = level.getBlockState(q);
                    if (!st.isAir() && st.getFluidState().isEmpty() && !st.canBeReplaced() && !st.is(net.minecraft.tags.BlockTags.STONE_BRICKS)) break;
                    out.add(new Place(q, 'A', way));
                }
            }
        }
        // The arches' shoulders.
        for (int s = 0; s + 1 < supports.size(); s++) {
            int s0 = supports.get(s), s1 = supports.get(s + 1);
            if (s1 - s0 < 3) continue;
            for (int l = -2; l <= 2; l++) {
                out.add(new Place(a.relative(way, s0 + 1).relative(side, l).below(), 'S', way.getOpposite()));
                out.add(new Place(a.relative(way, s1 - 1).relative(side, l).below(), 'S', way));
            }
        }
        // The deck, the walls and the lanterns on them.
        for (int p = 0; p <= span; p++) {
            for (int l = -2; l <= 2; l++) out.add(new Place(a.relative(way, p).relative(side, l), 'D', way));
        }
        for (int p = 0; p <= span; p++) {
            for (int l : new int[]{ -2, 2 }) out.add(new Place(a.relative(way, p).relative(side, l).above(), 'W', way));
        }
        // [bridges18] A lantern at each end of both walls and at even spacing between, the same either side of the middle.
        List<Integer> lamps = new ArrayList<>(BridgeKit.lamps(0, span));
        lamps.add(0);
        lamps.add(span);
        for (int p : lamps) {
            for (int l : new int[]{ -2, 2 }) out.add(new Place(a.relative(way, p).relative(side, l).above(2), 'L', way));
        }
        // The stairs down to the ground at each end.
        for (int end = 0; end <= 1; end++) {
            Direction out_ = end == 0 ? way.getOpposite() : way;
            BlockPos edge = end == 0 ? a : a.relative(way, span);
            int y = deck;
            for (int k = 1; k <= 4; k++) {
                BlockPos col = edge.relative(out_, k);
                Roads.Ground g = Roads.ground(level, col.getX(), col.getZ());
                if (g == null || g.water() || g.y() >= y) break;
                for (int l = -1; l <= 1; l++) {
                    BlockPos stair = col.relative(side, l).atY(y);
                    for (int f = g.y() + 1; f < y; f++) out.add(new Place(stair.atY(f), 'A', way));
                    out.add(new Place(stair, 'R', out_.getOpposite()));
                }
                y--;
            }
        }
        return out;
    }

    /** How deep the bed is under this column of water: the first solid block below the surface (or the deck's own pier). */
    private static int bedBelow(ServerLevel level, BlockPos top, int surface) {
        int y = surface;
        for (int d = 0; d < 24; d++) {
            BlockPos p = new BlockPos(top.getX(), y - 1, top.getZ());
            BlockState st = level.getBlockState(p);
            boolean open = st.isAir() || !st.getFluidState().isEmpty() || st.canBeReplaced() || st.is(net.minecraft.tags.BlockTags.STONE_BRICKS)
                || st.is(Blocks.COBBLESTONE) || st.is(net.minecraft.tags.BlockTags.FENCES);
            if (!open) break;
            y--;
        }
        return y;
    }

    // ------------------------------------------------------------------ building it

    /**
     * Up to so many more of the bridge's blocks, each out of the stores (stone bricks, else cobblestone, else stone; a
     * stair or a length of wall cut from a block; a lantern the smith's), by a hand at the works unless {@code free}.
     * The last of it laid, the bridge opens and the ferry retires. Returns blocks laid.
     */
    static int build(ServerLevel level, Villages.Village v, Ferries.Crossing c, int steps, boolean free) {
        List<Place> plan = PLANS.computeIfAbsent(v.id(), k -> plan(level, c));
        if (plan.isEmpty()) return 0;
        chooseStone(level, v, plan.size(), free);                     // [bridges18] the bridge's one stone, chosen once
        int laid = 0;
        int i = Math.max(0, Math.min(c.bridgeDone, plan.size()));
        while (i < plan.size() && laid < steps) {
            Place p = plan.get(i);
            if (!level.isLoaded(p.pos())) break;
            if (done(level, p, bricks(level, v))) { i++; continue; }
            if (!free && !TownJobs.atWork(level, v, "bridge", p.pos(), "building the stone bridge", AssistantEntity.StationTask.MINE)) break;
            BlockState st = paid(level, v, p, free);
            if (st == null && p.what() == 'L') { i++; continue; }    // no lantern to hand: the wall goes without
            if (st == null) break;                                   // the stores short: it waits there
            BlockState was = level.getBlockState(p.pos());
            if (!was.isAir() && was.getFluidState().isEmpty() && Railways.natural(was) && !free) {
                Item back = was.is(Blocks.STONE) ? Items.COBBLESTONE : was.getBlock().asItem();
                if (back != Items.AIR && !was.canBeReplaced()) Crafts.giveBack(level, v, back, 1);
            }
            level.setBlock(p.pos(), st, 3);
            laid++;
            i++;
        }
        boolean changed = i != c.bridgeDone;
        c.bridgeDone = i;
        if (i >= plan.size()) {
            boolean all = true;
            for (Place p : plan) if (p.what() != 'L' && level.isLoaded(p.pos()) && !done(level, p, bricks(level, v))) { all = false; c.bridgeDone = 0; break; }
            if (all) {
                open(level, v, c, plan);
                return laid;
            }
        }
        if (changed) Ferries.save(v.id(), c);
        return laid;
    }

    /** [bridges18] The note of the stone the bridge is built in: one stone for all of it, never a patchwork of what came to hand. */
    static final String STONE = "b18.ferrystone";

    /** The bridge's stone: stone bricks, unless it was put down to cobblestone when it was begun. */
    static boolean bricks(ServerLevel level, Villages.Village v) {
        return !"cobblestone".equals(Ledger.note(v.id(), STONE));
    }

    /** Chosen once from the stores: stone bricks if they hold enough for most of it (the masons make the rest), else cobblestone. */
    private static void chooseStone(ServerLevel level, Villages.Village v, int blocks, boolean free) {
        String s = Ledger.note(v.id(), STONE);
        if (s != null && !s.isEmpty()) return;
        boolean enough = free || Market.stock(level, v.id(), x -> x.is(Items.STONE_BRICKS)) >= blocks * 3 / 4;
        Ledger.note(v.id(), STONE, enough ? "stone bricks" : "cobblestone");
    }

    /** Is this block of the bridge there already? */
    static boolean done(ServerLevel level, Place p, boolean bricks) {
        BlockState st = level.getBlockState(p.pos());
        return switch (p.what()) {
            case 'S', 'R' -> st.is(bricks ? Blocks.STONE_BRICK_STAIRS : Blocks.COBBLESTONE_STAIRS);
            case 'W' -> st.is(bricks ? Blocks.STONE_BRICK_WALL : Blocks.COBBLESTONE_WALL);
            case 'L' -> st.getBlock() instanceof net.minecraft.world.level.block.LanternBlock;
            default -> bricks ? st.is(Blocks.STONE_BRICKS) || st.is(Blocks.CHISELED_STONE_BRICKS) || st.is(Blocks.MOSSY_STONE_BRICKS)
                || st.is(Blocks.CRACKED_STONE_BRICKS) : st.is(Blocks.COBBLESTONE) || st.is(Blocks.MOSSY_COBBLESTONE);
        };
    }

    /** The block for this place, paid for out of the stores; null if they cannot run to it. */
    @Nullable
    private static BlockState paid(ServerLevel level, Villages.Village v, Place p, boolean free) {
        if (p.what() == 'L') {
            if (free) return Blocks.LANTERN.defaultBlockState();
            Block light = Masonry.light(level, v);
            if (light instanceof net.minecraft.world.level.block.LanternBlock) return light.defaultBlockState();
            if (light != null) Masonry.unlight(level, v, light);
            return null;
        }
        // [bridges18] Only the bridge's own stone: the stores short of it, the bridge waits for it.
        boolean bricks = bricks(level, v);
        if (!free && take(level, v, bricks) == null) return null;
        return state(p, bricks);
    }

    /** The block a place of the bridge takes, in its stone (a lantern for a light). */
    static BlockState state(Place p, boolean bricks) {
        return switch (p.what()) {
            case 'S', 'R' -> (bricks ? Blocks.STONE_BRICK_STAIRS : Blocks.COBBLESTONE_STAIRS).defaultBlockState()
                .setValue(StairBlock.FACING, p.facing()).setValue(StairBlock.HALF, p.what() == 'S' ? Half.TOP : Half.BOTTOM);
            case 'W' -> (bricks ? Blocks.STONE_BRICK_WALL : Blocks.COBBLESTONE_WALL).defaultBlockState();
            case 'L' -> Blocks.LANTERN.defaultBlockState();
            default -> (bricks ? Blocks.STONE_BRICKS : Blocks.COBBLESTONE).defaultBlockState();
        };
    }

    /** A block of the bridge's stone taken from the stores: stone bricks; or cobblestone (a block of stone does for one). */
    @Nullable
    private static Item take(ServerLevel level, Villages.Village v, boolean bricks) {
        for (Item it : bricks ? new Item[]{ Items.STONE_BRICKS } : new Item[]{ Items.COBBLESTONE, Items.STONE }) {
            if (TownWork.take(level, v, s -> s.is(it), 1)) return it;
        }
        return null;
    }

    /** Open: the walls joined up, the ferry retired, the chronicle told. */
    private static void open(ServerLevel level, Villages.Village v, Ferries.Crossing c, List<Place> plan) {
        for (Place p : plan) {
            if (p.what() != 'W') continue;
            BlockState st = level.getBlockState(p.pos());
            BlockState joined = Block.updateFromNeighbourShapes(st, level, p.pos());
            if (joined != st) level.setBlock(p.pos(), joined, 2);
        }
        long day = level.getDayTime() / 24000L;
        c.bridge = Stage.OPEN;
        c.bridgeOpenedDay = day;
        int arches = 0;
        for (Place p : plan) if (p.what() == 'S') arches++;
        arches = Math.max(1, arches / 10);
        Villages.tell(v.id(), day, "the stone bridge over the water to " + c.toWhat + " was opened: " + arches
            + (arches == 1 ? " arch, " : " arches, ") + plan.size() + " blocks of the town's own stone, voted on day " + c.votedDay);
        LOG.info("[MCA-BRIDGE] {}: the bridge at {} opened ({} blocks)", Villages.name(v.id()), c.where(), plan.size());
        Ferries.save(v.id(), c);
        Ferries.retire(level, v, c);
        PLANS.remove(v.id());
        Ledger.forget(v.id(), STONE);                                 // [bridges18] the next bridge chooses its own stone
    }

    // ------------------------------------------------------------------ the books, the tests, the showcase

    /** The bridge in a line, or null if there is none to speak of. */
    @Nullable
    public static String report(ServerLevel level, UUID village) {
        Ferries.Crossing c = Ferries.crossing(village);
        if (c == null) return null;
        return switch (c.bridge) {
            case NONE -> null;
            case ASKED -> "A stone bridge in place of the ferry is before the town.";
            case REJECTED -> "A stone bridge was voted down (" + c.vote + "); to be put again.";
            case BUILDING -> {
                CompoundTag w = byTheWorks(village) ? BigWorks.current(village) : null;
                if (w != null) {
                    yield "The stone bridge is going up as the town's great work (" + c.vote + ", day " + c.votedDay + "): "
                        + w.getInt("next") + " of " + BigWorks.pieces(village, w).size() + " pieces laid.";
                }
                int all = PLANS.containsKey(village) ? PLANS.get(village).size() : 0;
                yield "The stone bridge is going up (" + c.vote + ", day " + c.votedDay + "): " + c.bridgeDone
                    + (all > 0 ? " of " + all : "") + " blocks of stone laid.";
            }
            case OPEN -> "The stone bridge at " + c.where() + " is open since day " + c.bridgeOpenedDay + ".";
        };
    }

    /** Tests: the bridge voted (or not) now, its site found. */
    public static boolean voteForTests(ServerLevel level, Villages.Village v, Verdict said) {
        Ferries.Crossing c = Ferries.crossing(v.id());
        if (c == null || !site(level, c)) return false;
        forced = said;
        c.bridge = Stage.ASKED;
        ask(level, v, c);
        return c.bridge == Stage.BUILDING;
    }

    /** Tests: the bridge put to the town now as the town would put it (not waiting on the ferry's days); its stage after. */
    public static Stage askForTests(ServerLevel level, Villages.Village v) {
        Ferries.Crossing c = Ferries.crossing(v.id());
        if (c == null || !site(level, c)) return Stage.NONE;
        forced = null;
        c.bridge = Stage.ASKED;
        c.lastAsked = level.getDayTime() / 24000L;
        ask(level, v, c);
        return c.bridge;
    }

    /** Tests: one look at the bridge, as the ferry's round takes it (Ferries.work); its stage after. */
    public static Stage tickForTests(ServerLevel level, Villages.Village v) {
        Ferries.Crossing c = Ferries.crossing(v.id());
        if (c == null) return Stage.NONE;
        tick(level, v, c);
        return c.bridge;
    }

    /** Tests: the council's own vote on the bridge, now (who said what is in the books). */
    public static Verdict councilForTests(ServerLevel level, Villages.Village v) {
        return council(level, v, "bridge", "a bridge");
    }

    /** Tests: build as much of the bridge as the stores run to. */
    public static int buildForTests(ServerLevel level, Villages.Village v, int steps) {
        Ferries.Crossing c = Ferries.crossing(v.id());
        return c == null ? 0 : build(level, v, c, steps, false);
    }

    /** Tests: the bridge's blocks. */
    public static int planSizeForTests(ServerLevel level, Villages.Village v) {
        Ferries.Crossing c = Ferries.crossing(v.id());
        return c == null ? 0 : PLANS.computeIfAbsent(v.id(), k -> plan(level, c)).size();
    }

    /** The showcase: the bridge built at once, for nothing. */
    public static void buildFreeForStage(ServerLevel level, Villages.Village v) {
        Ferries.Crossing c = Ferries.crossing(v.id());
        if (c == null || !site(level, c)) return;
        c.bridge = Stage.BUILDING;
        c.vote = "agreed for the pictures";
        build(level, v, c, 100000, true);
    }
}
