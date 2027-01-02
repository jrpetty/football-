package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [next467] What the towns round about have built, so that no town builds on top of it.
 *
 * <p>A town looked at its own register when it picked a lot, and at the next town's wall, and never at the houses that town had put up outside its
 * wall. A daughter town set a house out on the roof of one of her mother's: level, dry, clear of everything in her own book. The couple who got it
 * stood below it every evening. And the mother took up the walls of a school she had left half built, through the end house of her daughter's terrace.
 *
 * <p>So: a lot with another town's building on it or against it is no lot ({@link #built}); and where two already stand in each other, once a day, one of them gives
 * way ({@link #look}): the one up on the other's roof, else the one further from its own town than from the other's. Its people are found another
 * house first. Then it is off the books, and the town's hands take it down, and nothing of the other's with it ({@link #holds}).
 */
public final class NextTown {
    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();

    private NextTown() {}

    /** How far apart two buildings' middles may be and still touch (the biggest drawings there are). */
    private static final int REACH = 48;
    /** How far off a town's heart may be and its buildings still be met with. */
    private static final int FAR = 700;
    /** This much higher than the other's floor, and it is up on its roof. */
    static final int ON_TOP = 3;
    /** Never given up, nor anything given up for them: they are ground, or the town itself, and no walls to run into. */
    private static final Set<String> NO_WALLS = Set.of("graveyard", "pen", "allotments", "orchard", "park", "pitch", "garden", "well", "fountain",
        "court", "ballcourt", "golemyard", "statue", "monument", "gateway", "aqueduct");
    /** Never taken down for another town's sake. */
    private static final Set<String> KEPT = Set.of("storage", "storehouse", "hall", "townhall", "shelter", "market", "smeltery", "villa", "manor");

    private static final Map<UUID, Long> LOOKED = new ConcurrentHashMap<>();

    public static void resetForTests() {
        LOOKED.clear();
        HELD.clear();
        TOLD.clear();
        WAITS.clear();
        ASKED.clear();
    }

    /** The other towns of this world near enough to be met with. */
    private static List<Villages.Village> others(Villages.Village v) {
        List<Villages.Village> out = new ArrayList<>();
        for (Villages.Village o : Villages.every()) {
            if (o.id().equals(v.id()) || !o.dim().equals(v.dim())) continue;
            if (Math.max(Math.abs(o.centre().getX() - v.centre().getX()), Math.abs(o.centre().getZ() - v.centre().getZ())) <= FAR) out.add(o);
        }
        return out;
    }

    /** The ground other towns' buildings hold (eaves and all), those standing and then those going up too, as last reckoned for each town. */
    private record Held(long at, List<int[]> standing, List<int[]> all) {}

    private static final Map<UUID, Held> HELD = new ConcurrentHashMap<>();

    private static Held held(UUID village) {
        long now = System.nanoTime();
        Held had = HELD.get(village);
        if (had != null && now - had.at() <= 5_000_000_000L) return had;
        List<int[]> standing = new ArrayList<>(), all = new ArrayList<>();
        Villages.Village v = Villages.get(village);
        if (v != null) for (Villages.Village o : others(v)) {
            for (Ledger.Building b : Ledger.buildings(o.id())) if (!Footways.skip(b.structure())) standing.add(Footways.footprint(b, true));
            for (Map.Entry<String, Villages.Site> s : Villages.sitesOf(o.id()).entrySet()) {
                if (!Footways.skip(s.getKey())) all.add(Footways.footprint(s.getKey(), s.getValue().anchor(), s.getValue().facing(), true));
            }
            // [square475] And its square: that is in no register but as the wall round it, which is passed over. A town set its bank down in the corner
            // of her mother's, and began a grand terrace four deep in the paving of her daughter's. Nor are the lots that face it anybody else's.
            standing.add(square(o, 0));
            all.add(square(o, FACING));
        }
        all.addAll(standing);
        had = new Held(now, standing, all);
        HELD.put(village, had);
        return had;
    }

    /** [square475] The lots round a square, its ring street with them. */
    private static final int FACING = 14;

    /** [square475] The ground of a town's square (and so much round it): west, east, north, south. */
    private static int[] square(Villages.Village o, int more) {
        int r = com.jrpetty.mcassistant.village.TownPlan.PLAZA + more, x = o.centre().getX(), z = o.centre().getZ();
        return new int[]{ x - r, x + r, z - r, z + r };
    }

    /** [square475] Does a building of this town's, set down so, lie on another town's square? */
    static boolean onTheirSquare(Villages.Village v, String structure, BlockPos anchor, net.minecraft.core.Direction facing) {
        if (Footways.skip(structure)) return false;
        int[] ground = null;
        for (Villages.Village o : others(v)) {
            if (!within(o.centre(), anchor)) continue;
            if (ground == null) ground = Footways.footprint(structure, anchor, facing, false);
            if (Footways.gap(ground, square(o, 0)) < 0) return true;
        }
        return false;
    }

    /** Is a building of another town's, up or going up, nearer than this to this ground (west, east, north, south)? */
    static boolean built(UUID village, int[] ground, int gap) {
        for (int[] o : held(village).all()) if (Footways.gap(ground, o) < gap) return true;
        return false;
    }

    /** Does one that stands hold any of this ground? */
    static boolean stands(UUID village, int[] ground) {
        for (int[] o : held(village).standing()) if (Footways.gap(ground, o) < 0) return true;
        return false;
    }

    /** The towns with something built by here: whose drawings say what is theirs ({@link #holds}). */
    static List<Villages.Village> by(Villages.Village v, BlockPos at) {
        List<Villages.Village> out = new ArrayList<>();
        for (Villages.Village o : others(v)) {
            for (Ledger.Building b : Ledger.buildings(o.id())) {
                if (within(b.anchor(), at)) { out.add(o); break; }
            }
        }
        return out;
    }

    private static boolean within(BlockPos a, BlockPos b) {
        return Math.abs(a.getX() - b.getX()) <= REACH && Math.abs(a.getZ() - b.getZ()) <= REACH;
    }

    /** Is this block part of a building one of them has standing? Not this town's to take down. */
    static boolean holds(Level level, List<Villages.Village> by, BlockPos p) {
        for (Villages.Village o : by) if (TownBlocks.ofADrawing(level, o, p)) return true;
        return false;
    }

    /**
     * How readily this one gives way. 2: a house, or a building its town has another of. 1: the only one of its kind, which can be built again on
     * another lot. 0: never: a player's, one a firm is in, a row of homes, one of the world's wonders.
     */
    private static int mayGo(UUID town, Ledger.Building b) {
        return mayGo(town, b, false);
    }

    /** @param own the town's own businesses may go too: the bank it had put up on the next town's square ([square475]) */
    private static int mayGo(UUID town, Ledger.Building b, boolean own) {
        String s = b.structure();
        if (KEPT.contains(s) || s.startsWith("terrace") || s.startsWith("flats") || Wonders.byStructure(s) != null || Ledger.raising(town, b.anchor())) return 0;
        for (Business f : Businesses.all(town)) if (f.at != null && f.at.distSqr(b.anchor()) <= 4.0 && !(own && f.town())) return 0;
        if (Homes.isHome(b.structure())) {
            Homes.Home h = Homes.homes(town).get(b.anchor().asLong());
            return h == null || h.tenure != Homes.Tenure.PLAYER && h.landlord == null && !Tenancy.held(b.anchor()) ? 2 : 0;
        }
        int of = 0;
        for (Ledger.Building o : Ledger.buildings(town)) if (o.structure().equals(b.structure())) of++;
        return of >= 2 ? 2 : 1;
    }

    private static double off(BlockPos a, BlockPos heart) {
        return Math.sqrt(a.atY(0).distSqr(heart.atY(0)));
    }

    /** Of two that stand in each other, does the first give way? Each town reckons it the same. */
    private static boolean yields(Villages.Village v, Ledger.Building b, Villages.Village o, Ledger.Building t) {
        int mine = mayGo(v.id(), b), theirs = mayGo(o.id(), t);
        if (mine == 0 || mine != theirs) return mine > theirs;
        int up = b.anchor().getY() - t.anchor().getY();
        if (Math.abs(up) >= ON_TOP) return up > 0;
        double a = off(b.anchor(), v.centre()) - off(b.anchor(), o.centre()), c = off(t.anchor(), o.centre()) - off(t.anchor(), v.centre());
        return a > c || a == c && v.id().compareTo(o.id()) > 0;
    }

    /** What of this town's stands in a building of another's, and is the one to give way; or null. */
    @Nullable
    static Ledger.Building inTheirs(Villages.Village v) {
        List<Villages.Village> others = others(v);
        if (others.isEmpty()) return null;
        for (Ledger.Building b : Ledger.buildings(v.id())) {
            if (Footways.skip(b.structure()) || NO_WALLS.contains(b.structure())) continue;
            if (mayGo(v.id(), b, true) > 0 && onTheirSquare(v, b.structure(), b.anchor(), b.facing())) return b;       // [square475]
            int[] ground = Footways.footprint(b, false);
            for (Villages.Village o : others) {
                for (Ledger.Building t : Ledger.buildings(o.id())) {
                    if (!within(t.anchor(), b.anchor()) || Footways.skip(t.structure()) || NO_WALLS.contains(t.structure())) continue;
                    if (Footways.gap(ground, Footways.footprint(t, false)) < 0 && yields(v, b, o, t)) return b;
                }
            }
        }
        return null;
    }

    /** [through485] So much of one drawing in the cells of another's, and it stands through it. (Less is a step or a pillar against the other's wall.) */
    private static final int THROUGH = 12;
    private static final Set<Long> TOLD = ConcurrentHashMap.newKeySet();

    /**
     * [through485] One of this town's that stands through another of its own, and is the one to give way; or null. A chapel had been built through the end
     * of a row of homes, whose lot the town had forgotten when the world was opened again: its doors in their walls and their stairs in its nave, and
     * the menders of each put back what those of the other had taken out. The one that can best be built again goes, or of two alike the later.
     */
    @Nullable
    static Ledger.Building throughOurs(Villages.Village v) {
        List<Ledger.Building> all = Ledger.buildings(v.id());
        int[][] ground = new int[all.size()][];
        Ledger.Building goes = null;
        for (int i = 0; i < ground.length; i++) {
            Ledger.Building b = all.get(i);
            if (Footways.skip(b.structure()) || NO_WALLS.contains(b.structure())) continue;
            ground[i] = Footways.footprint(b, false);
            for (int j = 0; j < i; j++) {
                Ledger.Building t = all.get(j);
                if (ground[j] == null || !within(t.anchor(), b.anchor()) || t.anchor().equals(b.anchor()) || Footways.gap(ground[i], ground[j]) >= 0) continue;
                int shared = shared(b, t);
                if (shared < THROUGH) continue;
                int mine = mayGo(v.id(), b), theirs = mayGo(v.id(), t);
                Ledger.Building one = mine == 0 && theirs == 0 ? null : mine >= theirs ? b : t;
                if (TOLD.add(b.anchor().asLong() * 31 + t.anchor().asLong())) LOG.info("[MCA-NEXTTOWN] {}: the {} at {} and the {} at {} stand through each other, {} blocks of it: {}",
                    Villages.name(v.id()), b.structure(), b.anchor().toShortString(), t.structure(), t.anchor().toShortString(), shared,
                    one == null ? "neither can go" : "the " + one.structure() + " is the one to go");
                if (goes == null) goes = one;
            }
        }
        return goes;
    }

    /** How many of the first one's blocks, over its floor, are in cells the second has blocks or rooms in (over its own). */
    private static int shared(Ledger.Building b, Ledger.Building t) {
        Set<BlockPos> theirs = new java.util.HashSet<>();
        for (com.jrpetty.mcassistant.entity.goal.BuildGoal.Placement p : com.jrpetty.mcassistant.entity.goal.BuildGoal.plan(t.structure(), t.anchor(), t.facing(), 13)) {
            if (p.pos().getY() >= t.anchor().getY()) theirs.add(p.pos());
        }
        int n = 0;
        for (com.jrpetty.mcassistant.entity.goal.BuildGoal.Placement p : com.jrpetty.mcassistant.entity.goal.BuildGoal.plan(b.structure(), b.anchor(), b.facing(), 13)) {
            if (p.part() != com.jrpetty.mcassistant.entity.goal.BuildGoal.Part.CLEAR && p.pos().getY() >= b.anchor().getY() && theirs.contains(p.pos())) n++;
        }
        return n;
    }

    /** What was found to give way and has not yet: its household waits for an empty house. */
    private static final Map<UUID, Ledger.Building> WAITS = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> ASKED = new ConcurrentHashMap<>();

    /** [next468] Is this house to come down? Then nobody takes it, rents it or buys it: one was let again within the hour its household left it, twice over. */
    static boolean comingDown(BlockPos anchor) {
        if (WAITS.isEmpty()) return false;
        for (Ledger.Building b : WAITS.values()) if (b.anchor().equals(anchor)) return true;
        return false;
    }

    /** Once a day: one of this town's buildings that stands in another town's gives way, its people housed first. */
    static void look(ServerLevel level, Villages.Village v) {
        long day = level.getDayTime() / 24000L, now = level.getGameTime();
        Long last = LOOKED.put(v.id(), day);
        if (last == null || last != day) {
            Ledger.Building b = inTheirs(v);
            if (b == null) b = throughOurs(v);                                       // [through485]
            if (b == null) WAITS.remove(v.id());
            else WAITS.put(v.id(), b);
            ASKED.remove(v.id());
        }
        Ledger.Building b = WAITS.get(v.id());
        if (b == null) return;
        Long asked = ASKED.get(v.id());
        if (asked != null && now < asked + 600L && now > asked - 12000L) return;
        ASKED.put(v.id(), now);
        if (giveWay(level, v, b, day)) WAITS.remove(v.id());
    }

    /** Off the books, and down by hand. False while the household in it has nowhere to go to. */
    private static boolean giveWay(ServerLevel level, Villages.Village v, Ledger.Building b, long day) {
        UUID id = v.id();
        if (Homes.isHome(b.structure())) {
            Homes.Home h = Homes.homes(id).get(b.anchor().asLong());
            if (h != null && !h.members.isEmpty()) {
                List<VillageFolkEntity> who = new ArrayList<>();
                for (UUID m : h.members) if (level.getEntity(m) instanceof VillageFolkEntity f && f.isAlive()) who.add(f);
                if (who.size() < h.members.size()) return false;                 // (some of them not in the world just now: another day)
                Homes.Home to = Homes.vacancyFor(level, id, who);
                // Every empty house in town waiting for beds: one of those, and theirs come down with the house and are made up there.
                if (to == null || to == h) to = Homes.bareFor(level, id, b.anchor());
                if (to == null || to == h) {
                    LOG.info("[MCA-NEXTTOWN] {}: no house yet for the household of the {} at {}", Villages.name(id), b.structure(), b.anchor().toShortString());
                    return false;
                }
                boolean own = h.tenure == Homes.Tenure.OWNED;
                Homes.moveIn(level, v, to, who, day, true);
                if (own) { to.tenure = Homes.Tenure.OWNED; to.price = h.price; Homes.save(id, to); }
                LOG.info("[MCA-NEXTTOWN] {}: the household of the {} at {} moves to {}", Villages.name(id), b.structure(), b.anchor().toShortString(), to.anchor.toShortString());
                ASKED.put(id, level.getGameTime() + 6000L);                      // (down in a while, when their things are out of it)
                return false;
            }
            Homes.homes(id).remove(b.anchor().asLong());
            Ledger.note(id, "home/" + b.anchor().asLong(), "");
        }
        boolean square = onTheirSquare(v, b.structure(), b.anchor(), b.facing()), ours = !square && !b.equals(inTheirs(v));
        Ledger.unbuilt(id, b.anchor(), b.structure());
        Villages.unbuilt(id, b.structure(), b.anchor());
        Restore.abandoned(id, b, level.getGameTime());
        LOG.info("[MCA-NEXTTOWN] {}: the {} at {} stands {}: given up, and taken down", Villages.name(id), b.structure(), b.anchor().toShortString(),
            square ? "on another town's square" : ours ? "through another of the town's own" : "in another town's building");
        Villages.tell(id, day, (Homes.isHome(b.structure()) ? "a house" : Villages.spoken(b.structure())) + (square ? " put up on the next town's square" : ours ? " built through another of the town's" : " built into one of the next town's") + " was given up, to be taken down");
        return true;
    }

    /** Tests: what gives way in this town now, or null; and the day's look made afresh. */
    @Nullable
    public static BlockPos inTheirsForTests(UUID village) {
        Villages.Village v = Villages.get(village);
        Ledger.Building b = v == null ? null : inTheirs(v);
        return b == null ? null : b.anchor();
    }

    /** Tests: what gives way in this town for standing through another of its own, or null. */
    @Nullable
    public static BlockPos throughOursForTests(UUID village) {
        Villages.Village v = Villages.get(village);
        Ledger.Building b = v == null ? null : throughOurs(v);
        return b == null ? null : b.anchor();
    }

    public static void lookForTests(ServerLevel level, UUID village) {
        LOOKED.remove(village);
        ASKED.remove(village);
        Villages.Village v = Villages.get(village);
        if (v != null) look(level, v);
    }

    /** Tests: would this ground be turned down for a building of another town's on it? */
    public static boolean builtForTests(UUID village, int[] ground) {
        HELD.remove(village);
        return built(village, ground, Footways.GAP);
    }
}
