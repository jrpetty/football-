package com.jrpetty.mcassistant.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Blocks;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [upbank422] A stair cut up a bank the town's folk get down and cannot get up again.
 *
 * <p>A town on a height over a lake: its west street came out at the top of a bank eighteen blocks high and eight across. Down it is a
 * drop of two here and three there, which a folk takes; up it is a wall. By the ninth day fifty of the ninety-three were at the
 * water's edge with their loads, swimming, climbing out and falling in again, and the storehouse stood over their heads.
 *
 * <p>So, where folk are kept down below the town, a few for a minute or two or one for five: the ground between the square and there is
 * gone over as a folk walks it (WayThrough), up and down a step at a time, round by where the bank is easiest. If there is a way already
 * the place is left be; if there is none, the least that would make one is cut out of the bank by a hand, from the top down, what comes
 * out going into the stores, and the steps are set with the stores' stone. Never through a player's blocks, a building, a field or the
 * mine, and never with water behind it.
 *
 * <p>[streetup423] And with nobody kept down there, the same for a street that stops at a cliff, when the town's houses wait on the lots past
 * it (StreetLinks).
 *
 * <p>[home431] And before those, a building somebody uses whose door nobody can walk to: a house on a terrace, its way in a ledge along two
 * walls that ended in the air three blocks from the ground, was let to one household after another for ten days, and each of them was
 * found at its back wall of a night and set down beside its bed. A few buildings are looked at in turn, all day.
 */
public final class BankStair {

    private BankStair() {}

    private static final Logger LOG = LoggerFactory.getLogger(BankStair.class);

    static final String WORKS = "bankstair";
    /** So far below the square and it is down below the town. */
    static final int DEEP = 5;
    /** How far from the square one is looked for; how near together they are at one place. */
    static final int REACH = 112, BESIDE = 10;
    /** Looks (ten seconds each) it takes, all the folk at the place together; and the most that one alone counts for. */
    static final int ENOUGH = 30;
    private static final long AGAIN = 24000L;
    private static volatile long lookEvery = 200L;
    /** Blocks cut, and steps set, at a go. */
    private static final int CUTS = 2, SETS = 1;
    private static final int MARGIN = 32, AT_FOOT = 1;

    private static final class Town {
        /** Looks in a row each folk has been down there. */
        Map<UUID, Integer> below = new HashMap<>();
        /** Places looked at, and when. */
        final Map<Long, Long> seen = new HashMap<>();
        @Nullable WayThrough.Search search;
        @Nullable BlockPos foot;
        int folk;
        @Nullable List<BlockPos> path;
        final List<WayThrough.Edit> cuts = new ArrayList<>();
        /** The steps to set with stone once it is cut: places along the path that a step up comes after. */
        final List<Integer> steps = new ArrayList<>();
        List<Integer> steps0 = List.of();
        int toCut, set, again;
        long next, nextLink;
        /** [streetup423] It is for the streets past a cliff (the lots for a house along them), not for folk kept down below: nought if so. */
        int lots;
        /** [home431] It is for this building's door; null if it is not for a door. */
        @Nullable String home;
        int homeAt;
    }

    private static final Map<UUID, Town> TOWNS = new ConcurrentHashMap<>();
    private static final Map<UUID, Integer> CUT = new ConcurrentHashMap<>();

    public static void resetForTests() {
        TOWNS.clear();
        CUT.clear();
        StreetLinks.resetForTests();
        lookEvery = 200L;
        linkEvery = LINKS;
        onlyHome = null;
    }

    /** Tests: a look every so many ticks. */
    public static void lookEveryForTests(long ticks) { lookEvery = ticks; }

    /** Tests: how many stairs this town has cut. */
    public static int cutForTests(UUID village) { return CUT.getOrDefault(village, 0); }

    /** Tests: may this be cut for a stair, and if not, what is there. */
    public static String mayCutForTests(ServerLevel level, UUID village, BlockPos p) {
        Villages.Village v = Villages.get(village);
        return WayThrough.why(level, v, p);
    }

    /** Tests: the way cut or being cut, from the square to its foot; empty if there is none. */
    public static List<BlockPos> pathForTests(UUID village) {
        Town t = TOWNS.get(village);
        return t == null || t.path == null ? List.of() : List.copyOf(t.path);
    }

    /** Once a second for each town whose heart is in (Transport). */
    static void tick(ServerLevel level, Villages.Village v) {
        Town t = TOWNS.computeIfAbsent(v.id(), k -> new Town());
        if (t.search != null) {
            if (WayThrough.go(level, v, t.search, WayThrough.A_GO)) answered(level, v, t);
            return;
        }
        if (!t.cuts.isEmpty()) { cut(level, v, t); return; }
        if (!t.steps.isEmpty()) { set(level, v, t); return; }
        long now = level.getGameTime();
        if (t.next > 0 && now < t.next && t.next - now <= lookEvery) return;
        t.next = now + lookEvery;
        if (tidy(level, v.id())) return;                                     // [claims439]
        look(level, v, t, now);
    }

    /** Who is down below, for how long, and is there a place with enough of them to look for a way up from? */
    private static void look(ServerLevel level, Villages.Village v, Town t, long now) {
        BlockPos heart = v.centre();
        Map<UUID, Integer> below = new HashMap<>();
        List<AssistantEntity> down = new ArrayList<>();
        for (AssistantEntity f : Villages.folkOf(v.id())) {
            if (!f.isAlive() || f.level() != level || f.isPassenger() || f.getY() > heart.getY() - DEEP) continue;
            if (Math.max(Math.abs(f.getBlockX() - heart.getX()), Math.abs(f.getBlockZ() - heart.getZ())) > REACH || MineWorks.below(f)) continue;
            below.put(f.getUUID(), Math.min(ENOUGH, t.below.getOrDefault(f.getUUID(), 0) + 1));
            down.add(f);
        }
        t.below = below;
        t.seen.values().removeIf(at -> now - at > AGAIN || now < at);
        AssistantEntity at = null;
        int most = 0, folk = 0;
        for (AssistantEntity f : down) {
            BlockPos p = f.blockPosition();
            if (seen(t, p)) continue;
            int looks = 0, n = 0;
            for (AssistantEntity o : down) {
                if (o.blockPosition().distSqr(p) > BESIDE * BESIDE) continue;
                looks += below.get(o.getUUID());
                n++;
            }
            // (One with dry feet before one in the water, of those with as many about them.)
            if (looks * 2 + (f.isInWater() ? 0 : 1) <= most) continue;
            most = looks * 2 + (f.isInWater() ? 0 : 1);
            at = f;
            folk = n;
        }
        if (at == null || most < ENOUGH * 2) {
            if (!homes(level, v, t, now)) streets(level, v, t, now);
            return;
        }
        t.lots = 0;
        t.home = null;
        BlockPos p = at.blockPosition();
        t.seen.put(p.asLong(), now);
        BlockPos foot = stands(level, p) ? p : StepOutOfWater.nearestBank(level, p, 12, 3);
        if (foot == null) return;
        t.seen.put(foot.asLong(), now);
        t.foot = foot;
        t.folk = folk;
        t.search = WayThrough.begin(level, v, heart, foot, MARGIN, AT_FOOT, true);
        LOG.info("[MCA-BANKSTAIR] {}: {} folk kept down below the town at {}: {}", Villages.name(v.id()), folk, foot.toShortString(),
            t.search == null ? "nowhere to start from at the square" : "looking for a way up");
    }

    /** [streetup423] Nobody is kept down below. Are there streets past a cliff, and lots on them the town's houses are waiting for? */
    private static void streets(ServerLevel level, Villages.Village v, Town t, long now) {
        if (t.nextLink > 0 && now < t.nextLink && t.nextLink - now <= linkEvery || !StreetLinks.wanted(v.id())) return;
        t.nextLink = now + linkEvery;
        t.home = null;
        StreetLinks.Part p = StreetLinks.best(level, v, q -> seen(t, q));
        if (p == null) return;
        t.seen.put(p.at().asLong(), now);
        t.foot = p.at();
        t.folk = 0;
        t.lots = p.lots();
        t.search = stands(level, p.at()) ? WayThrough.begin(level, v, v.centre(), p.at(), MARGIN, AT_FOOT, true) : null;
        LOG.info("[MCA-BANKSTAIR] {}: {} lots for a house along {} cells of street nobody can walk to, by {}: {}", Villages.name(v.id()), p.lots(), p.cells(),
            p.at().toShortString(), t.search == null ? "nowhere to start from" : "looking for a way");
    }

    /** Buildings looked at in a look. */
    private static final int HOMES = 4;
    /** Tests: only this one is looked at. */
    private static volatile BlockPos onlyHome;

    public static void homeForTests(@Nullable BlockPos anchor) { onlyHome = anchor; }

    /** [home431] The next few buildings: is there one whose doorstep the town cannot walk to? True if a way to it is being looked for. */
    private static boolean homes(ServerLevel level, Villages.Village v, Town t, long now) {
        List<com.jrpetty.mcassistant.village.Ledger.Building> all = com.jrpetty.mcassistant.village.Ledger.buildings(v.id());
        BlockPos only = onlyHome;
        if (only != null) all = all.stream().filter(b -> b.anchor().equals(only)).toList();
        if (all.isEmpty() || Raids.underAlarm(v.id())) return false;
        Reach ground = only != null ? Reach.again(level, v.id(), v.centre()) : Reach.of(level, v.id(), v.centre());
        if (ground == null) return false;
        for (int n = 0; n < Math.min(HOMES, all.size()); n++) {
            com.jrpetty.mcassistant.village.Ledger.Building b = all.get(Math.floorMod(t.homeAt++, all.size()));
            BlockPos a = b.anchor();
            if (!Arrived.at(level, a) || Math.max(Math.abs(a.getX() - v.centre().getX()), Math.abs(a.getZ() - v.centre().getZ())) > REACH * 3 / 2) continue;
            BlockPos step = null;
            boolean walked = false;
            for (DoorWays.Door d : DoorWays.doorsOf(level, b)) {
                BlockPos out = d.pos().relative(d.out());
                if (ground.stands(out)) { walked = true; break; }
                if (step == null && stands(level, out)) step = out;
            }
            if (walked || step == null || seen(t, step)) continue;
            t.seen.put(step.asLong(), now);
            t.foot = step;
            t.folk = 0;
            t.lots = 0;
            t.home = b.structure().replaceAll("[+].*", "").replace('_', ' ');
            t.search = WayThrough.begin(level, v, v.centre(), step, MARGIN, 0, true, true);
            LOG.info("[MCA-BANKSTAIR] {}: nobody can walk to the door of the {} at {}: {}", Villages.name(v.id()), t.home, step.toShortString(),
                t.search == null ? "nowhere to start from at the square" : "looking for a way");
            return t.search != null;
        }
        return false;
    }

    private static final long LINKS = 1200L;
    private static volatile long linkEvery = LINKS;

    /** Tests: the town's houses wait on its streets, and those are looked at every so many ticks. */
    public static void streetsForTests(UUID village, long every) {
        StreetLinks.wantedForTests(village);
        linkEvery = every;
    }

    /** Tests: the lots that would take a house whose street is walked to, and those whose street is not. */
    public static int[] lotsForTests(ServerLevel level, UUID village) {
        Villages.Village v = Villages.get(village);
        CityPlan.forget(village);
        int[] n = new int[2];
        for (com.jrpetty.mcassistant.village.TownPlan.Lot lot : Quarters.candidates(village, "house"))
            if (Villages.takesAHouse(level, v, lot)) n[CityPlan.reaches(level, v, lot) ? 0 : 1]++;
        return n;
    }

    /** What it is for, in the log. */
    private static String who(Town t) {
        return t.home != null ? "the door of the " + t.home : t.lots > 0 ? t.lots + " lots for a house past the cliff" : t.folk + " folk below the town";
    }

    private static boolean seen(Town t, BlockPos p) {
        for (long l : t.seen.keySet()) if (BlockPos.of(l).distSqr(p) <= BESIDE * BESIDE) return true;
        return false;
    }

    private static boolean stands(ServerLevel level, BlockPos p) {
        return Footways.passable(level, p) && Footways.passable(level, p.above()) && Footways.floor(level, p.below())
            && !level.getFluidState(p).is(FluidTags.WATER) && level.getFluidState(p.below()).isEmpty();
    }

    /** The ground gone over: nothing to do, no way to be made, or a stair to cut. */
    private static void answered(ServerLevel level, Villages.Village v, Town t) {
        WayThrough.Search s = t.search;
        t.search = null;
        t.path = null;
        if (s == null || t.foot == null) return;
        String name = Villages.name(v.id());
        if (s.path == null) {
            LOG.info("[MCA-BANKSTAIR] {}: {} at {} and no way there to be made ({} places looked at)", name, who(t), t.foot.toShortString(), s.looked);
            t.nextLink = 0;                                                  // [streetup423] another part of the streets, at the next look
            return;
        }
        for (WayThrough.Edit e : s.edits) if (WayThrough.wanted(level, e)) t.cuts.add(e);
        if (t.cuts.isEmpty()) {                                              // a way there already: they are only down there
            if (t.lots > 0) {
                StreetLinks.keep(level, v, s.path);                          // [streetup423] over the open ground, off the street
                LOG.info("[MCA-BANKSTAIR] {}: {} at {}: a way there over the open ground, {} steps", name, who(t), t.foot.toShortString(), s.path.size());
                t.nextLink = 0;
            }
            if (t.again > 0) {                                               // the stair was cut, and what shut it (a street half levelled) is done with
                t.again = 0;
                t.path = s.path;
                LOG.info("[MCA-BANKSTAIR] {}: the stair up the bank at {} is open now", name, t.foot.toShortString());
                CUT.merge(v.id(), 1, Integer::sum);
            }
            return;
        }
        t.path = s.path;
        t.toCut = t.cuts.size();
        t.set = 0;
        steps(t);
        t.steps0 = List.copyOf(t.steps);
        LOG.info("[MCA-BANKSTAIR] {}: {} at {}: a stair of {} steps to cut, {} blocks, from {} ({} places looked at)", name, who(t),
            t.foot.toShortString(), t.steps.size(), t.toCut, t.cuts.get(0).pos().toShortString(), s.looked);
        if (t.home != null) Villages.tell(v.id(), level.getDayTime() / 24000L, "nobody can walk to the door of the " + t.home + " at " + t.foot.getX() + ", "
            + t.foot.getZ() + ": steps are to be made up to it");
        else if (t.lots > 0) Villages.tell(v.id(), level.getDayTime() / 24000L, "the street stops at a cliff by " + t.foot.getX() + ", " + t.foot.getZ()
            + ": a stair is to be cut round it, for the houses there's room for beyond");
        else Villages.tell(v.id(), level.getDayTime() / 24000L, "folk are getting down the bank at " + t.foot.getX() + ", " + t.foot.getZ()
            + " and can't get back up: a stair is to be cut");
    }

    /** The steps of the stretch that is cut: where the way goes up or down a block in it. */
    private static void steps(Town t) {
        t.steps.clear();
        Set<Long> about = new HashSet<>();
        for (WayThrough.Edit e : t.cuts) for (int dy = -2; dy <= 1; dy++) about.add(e.pos().above(dy).asLong());
        int first = -1, last = -1;
        for (int i = 0; i < t.path.size(); i++) if (about.contains(t.path.get(i).asLong())) { if (first < 0) first = i; last = i; }
        if (first < 0) return;
        for (int i = Math.max(0, first - 1); i < Math.min(t.path.size() - 1, last + 1); i++) {
            if (t.path.get(i).getY() != t.path.get(i + 1).getY()) t.steps.add(i);
        }
    }

    /** A hand at the bank, from the top of it down. */
    private static void cut(ServerLevel level, Villages.Village v, Town t) {
        while (!t.cuts.isEmpty() && !WayThrough.wanted(level, t.cuts.get(0))) t.cuts.remove(0);
        if (t.cuts.isEmpty() || t.path == null) return;
        if (!TownJobs.atWork(level, v, WORKS, by(t, t.cuts.get(0).pos()), t.home != null ? "making the way to a door" : "cutting a stair up the bank", AssistantEntity.StationTask.MINE)) return;
        for (int n = 0; n < CUTS && !t.cuts.isEmpty(); n++) {
            WayThrough.Edit e = t.cuts.get(0);
            if (WayThrough.wanted(level, e) && !WayThrough.done(level, v, e, true, t.home != null) && e.lay()) return;       // waiting for a block to lay in it
            t.cuts.remove(0);
            TownJobs.had(level, v.id());                                       // [hang427] something came of it: its hand is not sent home
        }
        if (t.cuts.isEmpty() && t.steps.isEmpty()) finished(level, v, t);
    }

    /** The steps set with the stores' stone, one by one; one there is no stone for is left as it was cut. */
    private static void set(ServerLevel level, Villages.Village v, Town t) {
        if (t.path == null) { t.steps.clear(); return; }
        for (int n = 0; n < SETS && !t.steps.isEmpty(); n++) {
            int i = t.steps.get(0);
            BlockPos a = t.path.get(i), b = t.path.get(i + 1);
            BlockPos high = a.getY() > b.getY() ? a : b, low = high == a ? b : a;
            Direction up = Direction.fromDelta(high.getX() - low.getX(), 0, high.getZ() - low.getZ());
            if (up != null && TownBlocks.allows(level, v, high.below(), TownBlocks.Why.ROAD) && !PlayerBlocks.placed(level, high.below())) {
                if (!TownJobs.atWork(level, v, WORKS, a, t.home != null ? "setting the steps up to a door" : "setting the steps of the stair up the bank", AssistantEntity.StationTask.MINE)) return;
                if (StepKit.set(level, v, high.below(), up, Blocks.COBBLESTONE_STAIRS, false)) { t.set++; TownJobs.had(level, v.id()); }
            }
            t.steps.remove(0);
        }
        if (t.steps.isEmpty()) finished(level, v, t);
    }

    private static void finished(ServerLevel level, Villages.Village v, Town t) {
        boolean open = !Boolean.FALSE.equals(WayThrough.open(level, t.path));
        String name = Villages.name(v.id());
        LOG.info("[MCA-BANKSTAIR] {}: the stair up the bank at {} is cut: {} blocks out, {} steps of stone{}", name,
            t.foot == null ? "?" : t.foot.toShortString(), t.toCut, t.set, open ? "" : "; and it is still shut at " + shutAt(level, t));
        claim(v.id(), t);
        if (!open) {
            // Something moved under it meanwhile (a street's levelling, a house): gone over again as it is now, a time or two.
            if (++t.again <= 3 && t.foot != null) {
                t.seen.keySet().removeIf(l -> BlockPos.of(l).distSqr(t.foot) <= BESIDE * BESIDE);
                t.next = 0;
            }
            return;
        }
        t.again = 0;
        if (t.lots > 0) {                                                    // [streetup423] and its streets walked to from now on
            StreetLinks.keep(level, v, t.path);
            t.nextLink = 0;
        }
        CUT.merge(v.id(), 1, Integer::sum);
        if (t.home != null && t.foot != null) Villages.tell(v.id(), level.getDayTime() / 24000L, "there are steps up to the door of the " + t.home + " at " + t.foot.getX() + ", " + t.foot.getZ() + " now");
        else Villages.tell(v.id(), level.getDayTime() / 24000L, "there's a stair up the bank now" + (t.foot == null ? "" : " at " + t.foot.getX() + ", " + t.foot.getZ()));
    }

    private static final String CLAIM = "bank stair";

    /**
     * [claims439] The stair's own ground kept from the town's builders, each step of it and the one it comes up from, and no more. It was a box round
     * every four steps, and four steps of a stair that goes along a bank are twenty blocks of it each way; and another lot of boxes each time the
     * stair was gone over. A city had two hundred and twelve of them, four thousand blocks of ground by its square where no tree was planted
     * and no bare earth turfed.
     */
    private static void claim(UUID id, Town t) {
        List<SiteClaims.Claim> own = new ArrayList<>();
        for (int i : t.steps0) {
            BlockPos a = t.path.get(i), b = t.path.get(Math.min(t.path.size() - 1, i + 1));
            own.add(new SiteClaims.Claim(CLAIM, Math.min(a.getX(), b.getX()), Math.min(a.getZ(), b.getZ()), Math.max(a.getX(), b.getX()), Math.max(a.getZ(), b.getZ())));
        }
        SiteClaims.claimAll(id, own);
    }

    /** [claims439] The boxes claimed before, each cut down to the steps that stand in it; one with land not there yet waits. Once for each. */
    static boolean tidy(ServerLevel level, UUID id) {
        List<SiteClaims.Claim> old = new ArrayList<>(), steps = new ArrayList<>();
        for (SiteClaims.Claim c : SiteClaims.own(id)) {
            if (!c.kind().startsWith(CLAIM + " ")) continue;
            boolean here = true;
            for (int x = c.x0() >> 4; here && x <= c.x1() >> 4; x++) for (int z = c.z0() >> 4; here && z <= c.z1() >> 4; z++) here = Arrived.here(level, x, z);
            if (!here) continue;
            old.add(c);
            for (int x = c.x0(); x <= c.x1(); x++) {
                for (int z = c.z0(); z <= c.z1(); z++) {
                    int top = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
                    for (int y = top; y >= top - 3; y--) {
                        if (!(level.getBlockState(new BlockPos(x, y, z)).getBlock() instanceof net.minecraft.world.level.block.StairBlock)) continue;
                        steps.add(new SiteClaims.Claim(CLAIM, x, z, x, z));
                        break;
                    }
                }
            }
            if (old.size() >= 40) break;                                     // (the rest at the next look)
        }
        if (old.isEmpty()) return false;
        SiteClaims.releaseAll(id, old);
        SiteClaims.claimAll(id, steps);
        LOG.info("[MCA-BANKSTAIR] {}: {} old claims let go for the {} steps that stand there", Villages.name(id), old.size(), steps.size());
        return true;
    }

    private static String shutAt(ServerLevel level, Town t) {
        for (int i = 0; i < t.path.size(); i++) {
            BlockPos p = t.path.get(i);
            if (Footways.passable(level, p) && Footways.passable(level, p.above()) && Footways.floor(level, p.below())) continue;
            return p.toShortString() + " (step " + i + " of " + t.path.size() + "; on " + name(level, p.below()) + ", feet in " + name(level, p) + ", head in "
                + name(level, p.above()) + "; from " + t.path.get(Math.max(0, i - 1)).toShortString() + ")";
        }
        return "nowhere to be seen";
    }

    private static String name(ServerLevel level, BlockPos p) {
        return net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(level.getBlockState(p).getBlock()).getPath();
    }

    /** Where to stand to get at this: on the way, a step short of it, on the side already open. */
    private static BlockPos by(Town t, BlockPos at) {
        int i = 0;
        while (i < t.path.size() - 1 && t.path.get(i).distManhattan(at) > 2) i++;
        return t.path.get(Math.max(0, i - 1));
    }
}
