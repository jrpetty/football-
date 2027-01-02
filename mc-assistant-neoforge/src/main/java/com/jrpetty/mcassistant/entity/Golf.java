package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.block.GolfHoleBlock;
import com.jrpetty.mcassistant.item.SportsItems;
import com.jrpetty.mcassistant.sport.Aim;
import com.jrpetty.mcassistant.sport.BallPhysics;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [sports6] Golf: a wealthy town's later luxury, on the land round it (SportVenues: seventy folk, iron, four of them
 * wealthy and two hundred and fifty coins put by). Its course grows a hole at a time: three holes, six at a hundred folk,
 * nine at a hundred and thirty, each on level ground claimed beyond the streets, laid out of the stores: a tee, a mown
 * fairway seven wide through the rough, bunkers of the stores' sand by the green and in the drive's landing, a pond to
 * carry on every third hole, and a green round the cup (the smith's golf hole) with its flag.
 *
 * <p><b>The folk's round.</b> On the morning of the rest day two to four of its golfers (the wealthy first: they have the
 * clubs and the time) take a ball each out of the stores and play the course: from the tee, each in turn the one furthest
 * from the hole, walking to their own ball, taking the club for the distance (Aim.clubFor: the driver off the tee, an iron,
 * the wedge from close in or out of the sand, the putter on the green), swinging at the power the distance wants (Aim) off
 * true by their hand at the game, till it drops; a ball in the water is a stroke and a drop by where it went in; eight
 * strokes and a golfer picks up. The scores into the chronicle and the course's book; a hole in one talked about for a week.
 *
 * <p><b>The player's round.</b> Any ball of yours struck with a club counts your strokes; holed, the hole goes on your
 * scorecard (its par by its length: three to sixty blocks, four to a hundred and thirty, five beyond), the card shown at
 * the top of your screen (client/GolfCardHud) and said in a line; a hole in one is an advancement.
 *
 * <p><b>Wind and slope.</b> The ball flies in the town's wind out under the sky (BallWorld: Wind) and rolls by the lie of
 * the land (BallPhysics): a good golfer aims off for the one, and on the green reads the other (a folk's putt is aimed a
 * little uphill of the cup by its eye for the slope).
 */
public final class Golf {

    private Golf() {}

    public static final String HOLE = "golfhole";
    /** The holes' lengths in their order (pars 3, 4, 3, 4, 3, 4, 3, 4, 3: thirty-one for nine). */
    public static final int[] LENGTHS = { 42, 96, 55, 110, 38, 88, 60, 120, 48 };
    static final int MAX_STROKES = 8, GREEN = 4;

    /** A hole: its number, tee, cup, the way it plays and its par. */
    public static final class Hole {
        public final int n;
        public final BlockPos tee, cup;
        public final Direction facing;
        public final int par, length;

        Hole(int n, BlockPos tee, Direction facing, int length) {
            this.n = n;
            this.tee = tee;
            this.facing = facing;
            this.length = length;
            this.cup = tee.relative(facing, length);
            this.par = par(length);
        }
    }

    /** A course: its holes in order, and its greens (by column) for the ball's roll. */
    public static final class Course {
        public final UUID village;
        public final List<Hole> holes = new ArrayList<>();

        Course(UUID village) {
            this.village = village;
        }

        public int par() {
            int p = 0;
            for (Hole h : holes) p += h.par;
            return p;
        }
    }

    public static int par(double length) {
        return length <= 60 ? 3 : length <= 130 ? 4 : 5;
    }

    /** Folk's rounds by town; each player's card. */
    private static final Map<UUID, Round> ROUNDS = new ConcurrentHashMap<>();
    private static final Map<UUID, Round> GOLFERS = new ConcurrentHashMap<>();
    private static final Map<UUID, Card> CARDS = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> DAY = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> TENDED = new ConcurrentHashMap<>();
    private static final Map<UUID, String> LAST = new ConcurrentHashMap<>();
    /** Green columns (x/z keys), every course's: the grass of a green rolls as a green. */
    private static final java.util.Set<Long> GREENS = ConcurrentHashMap.newKeySet();
    /** [sportfix] The fairways' mown bands of moss (x/z keys): moss there rolls as the turf it stands for, not as a green. */
    private static final java.util.Set<Long> FAIRWAYS = ConcurrentHashMap.newKeySet();

    public static void resetForTests() {
        ROUNDS.clear();
        GOLFERS.clear();
        CARDS.clear();
        DAY.clear();
        TENDED.clear();
        LAST.clear();
        GREENS.clear();
        FAIRWAYS.clear();
    }

    /** Is this column part of a green (the ball rolls on it as on a green)? */
    public static boolean greenAt(int x, int z) {
        return !GREENS.isEmpty() && GREENS.contains(SportVenues.Plan.key(x, z));
    }

    /** [sportfix] Is this column one of a fairway's mown bands (its moss rolls as turf)? */
    public static boolean fairwayAt(int x, int z) {
        return !FAIRWAYS.isEmpty() && FAIRWAYS.contains(SportVenues.Plan.key(x, z));
    }

    static void greens(Hole h) {
        for (int dx = -GREEN; dx <= GREEN; dx++) for (int dz = -GREEN; dz <= GREEN; dz++) {
            if (dx * dx + dz * dz <= GREEN * GREEN + 1) GREENS.add(SportVenues.Plan.key(h.cup.getX() + dx, h.cup.getZ() + dz));
        }
        for (int w = BANDS_FROM; w <= bandsTo(h); w++) {
            if (!band(w)) continue;
            for (int u = -FAIRWAY; u <= FAIRWAY; u++) {
                BlockPos c = SportVenues.at(h.tee, h.facing, u, w);
                FAIRWAYS.add(SportVenues.Plan.key(c.getX(), c.getZ()));
            }
        }
    }

    /** [sportfix] The fairway's half width, and where its mown bands run from and to (along the hole from its tee). */
    static final int FAIRWAY = 3, BANDS_FROM = 3, BAND = 3;

    static int bandsTo(Hole h) {
        return h.length - GREEN - 2;
    }

    /** [sportfix] Is this row of the fairway (so far along from the tee) one of its darker mown bands? */
    static boolean band(int w) {
        return Math.floorMod((w - BANDS_FROM) / BAND, 2) == 0;
    }

    /** The town's course (its holes booked in its ledger, in order), or null with none. */
    @Nullable
    public static Course course(@Nullable UUID village) {
        if (village == null) return null;
        Course c = null;
        for (Ledger.Building b : Ledger.buildings(village)) {
            if (!b.structure().equals(HOLE)) continue;
            if (c == null) c = new Course(village);
            int n = c.holes.size();
            Hole h = new Hole(n + 1, b.anchor(), b.facing(), LENGTHS[n % LENGTHS.length]);
            c.holes.add(h);
            greens(h);
        }
        return c;
    }

    /** How many holes the town wants: three at seventy, six at a hundred, nine at a hundred and thirty (iron, wealthy, coin). */
    public static int holesWanted(UUID village, int folk) {
        if (folk < SportVenues.GOLF_FOLK || Villages.ageOf(village).ordinal() < Villages.Age.IRON.ordinal()) return 0;
        // [eras] Coin put by, or the stores' goods to spare where coin is not the measure (EconomyEra.means). The collective
        // lays a people's course on the plan, wanting no wealthy few; elsewhere the well-off (in the commons, as well off as the stores).
        if (!EconomyEra.means(village, SportVenues.GOLF_COINS) && course(village) == null) return 0;
        int wealthy = 0;
        for (AssistantEntity a : Villages.folkOf(village)) if (a instanceof VillageFolkEntity f && Wealth.tier(f) == Wealth.Tier.WEALTHY) wealthy++;
        if (wealthy < SportVenues.GOLF_WEALTHY && !EconomyEra.collective(village)) return 0;
        return folk >= 130 ? 9 : folk >= 100 ? 6 : 3;
    }

    // ------------------------------------------------------------------ a hole's plan

    /**
     * A hole: a three-by-three tee with its two markers; the fairway seven wide from the tee to the green, mown in bands (moss
     * and grass by turns, so it reads from the tee as a fairway and not a field); a green of moss round the cup, the hole and
     * its flag; a bunker by the green and, on a long hole, one in the landing; and on every third hole a pond across the
     * fairway to carry. [sportfix] The moss is the stores' (a town with none keeps its fairway and green in mown grass, which
     * serves: SportVenues.serves), the kit's for nothing; {@code moss} is kept for the callers and changes nothing now: the
     * plan is the same for the kit and the town, so the town's keepers never take the kit's green up again.
     */
    public static SportVenues.Plan plan(Hole h, boolean moss) {
        SportVenues.Plan p = new SportVenues.Plan("hole " + h.n + " of the golf course", h.tee.getY());
        p.clear = 3;
        Direction f = h.facing;
        net.minecraft.world.level.block.state.BlockState grass = Blocks.GRASS_BLOCK.defaultBlockState(),
            green = Blocks.MOSS_BLOCK.defaultBlockState(), sand = Blocks.SAND.defaultBlockState();
        for (int w = -2; w <= h.length + GREEN + 2; w++) {
            int half = w <= 2 ? 2 : w >= h.length - GREEN - 1 ? GREEN + 1 : FAIRWAY;
            boolean banded = w >= BANDS_FROM && w <= bandsTo(h) && band(w);
            for (int u = -half; u <= half; u++) {
                BlockPos c = SportVenues.at(h.tee, f, u, w);
                p.column(c.getX(), c.getZ(), banded ? green : grass);
            }
        }
        for (int dx = -GREEN; dx <= GREEN; dx++) for (int dz = -GREEN; dz <= GREEN; dz++) {
            if (dx * dx + dz * dz <= GREEN * GREEN + 1) p.column(h.cup.getX() + dx, h.cup.getZ() + dz, green);
        }
        // A bunker by the green, on the side the number falls; one in a long hole's landing.
        int side = h.n % 2 == 0 ? 1 : -1;
        for (int u = 0; u < 3; u++) for (int w = -1; w <= 1; w++) {
            BlockPos c = SportVenues.at(h.cup, f, side * (GREEN + 1 + u), w);
            p.column(c.getX(), c.getZ(), sand);
        }
        if (h.length > 70) {
            int land = (int) (h.length * 0.62);
            for (int u = 1; u <= 3; u++) for (int w = 0; w < 3; w++) {
                BlockPos c = SportVenues.at(h.tee, f, -side * u, land + w);
                p.column(c.getX(), c.getZ(), sand);
            }
        }
        if (h.n % 3 == 2) {
            int pond = (int) (h.length * 0.35);
            for (int u = -3; u <= 3; u++) for (int w = 0; w < 3; w++) {
                BlockPos c = SportVenues.at(h.tee, f, u, pond + w);
                p.column(c.getX(), c.getZ(), grass);
                p.water.add(SportVenues.Plan.key(c.getX(), c.getZ()));
            }
        }
        // The cup, set into the green, and its flag; the tee's markers.
        p.cell(h.cup.below(), SportsItems.GOLF_HOLE.get().defaultBlockState(), SportVenues.LINES);
        p.cell(h.cup, SportsItems.GOLF_FLAG.get().defaultBlockState(), SportVenues.FITTINGS);
        p.cell(SportVenues.at(h.tee, f, -2, 0), Blocks.WHITE_CARPET.defaultBlockState(), SportVenues.FITTINGS);
        p.cell(SportVenues.at(h.tee, f, 2, 0), Blocks.WHITE_CARPET.defaultBlockState(), SportVenues.FITTINGS);
        return p;
    }

    // ------------------------------------------------------------------ the course laid

    /**
     * Every quarter of a minute (SportVenues.tend): a new hole claimed when the town wants more than it has (the next hole's
     * tee near the last green, its way along the levellest ground), and a little more of each laid.
     */
    static void tend(ServerLevel level, Villages.Village v) {
        Course c = course(v.id());
        int have = c == null ? 0 : c.holes.size();
        int want = holesWanted(v.id(), Villages.headcount(v.id()));
        if (want > have) {
            Hole next = nextHole(level, v, c);
            if (next != null) {
                Ledger.built(v.id(), HOLE, next.tee, next.facing);
                SportVenues.keepClaims(v);
                Villages.tell(v.id(), level.getDayTime() / 24000L, "the town laid out hole " + next.n + " of its golf course, a par " + next.par
                    + " of " + next.length + " blocks");
                return;
            }
        }
        if (c == null || ROUNDS.containsKey(v.id())) return;
        for (Hole h : c.holes) {
            if (!Land.areaLoaded(level, h.cup, 8) || !Land.areaLoaded(level, h.tee, 8)) continue;
            String did = SportVenues.lay(level, v, plan(h, false), "hole " + h.n + " of the golf course", 8);
            if (did != null) return;
        }
    }

    /** The next hole's ground: from near the last green (or claimed land), the way along it that is the levellest. */
    @Nullable
    static Hole nextHole(ServerLevel level, Villages.Village v, @Nullable Course c) {
        int n = c == null ? 0 : c.holes.size();
        int len = LENGTHS[n % LENGTHS.length];
        BlockPos from;
        if (c == null) {
            Object[] site = SportVenues.claim(level, v, 6, len / 2 + 6, 70, 170);
            if (site == null) return null;
            BlockPos mid = (BlockPos) site[0];
            Direction f = (Direction) site[1];
            from = mid.relative(f.getOpposite(), len / 2);
            int y = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, from.getX(), from.getZ());
            return new Hole(1, new BlockPos(from.getX(), y, from.getZ()), f, len);
        }
        Hole last = c.holes.get(c.holes.size() - 1);
        Hole best = null;
        double bestScore = Double.MAX_VALUE;
        for (Direction f : Direction.Plane.HORIZONTAL) {
            if (f == last.facing.getOpposite()) continue;
            BlockPos tee0 = last.cup.relative(f, GREEN + 6).relative(f.getClockWise(), 9);
            int y = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, tee0.getX(), tee0.getZ());
            BlockPos mid = new BlockPos(tee0.getX(), y, tee0.getZ()).relative(f, len / 2);
            if (!Land.areaLoaded(level, mid, len / 2 + 8)) continue;
            double score = SportVenues.levelness(level, mid.getX(), mid.getZ(), f, 6, len / 2 + 6);
            if (Double.isNaN(score) || !SportVenues.clearOfTown(v, mid.getX(), mid.getZ(), len / 2)
                || !SportVenues.unclaimed(v, mid.getX(), mid.getZ(), f, 6, len / 2 + 2, SportVenues.CLAIM_GOLF)) continue;   // the course's own holes run on from each other
            boolean crosses = false;
            for (Hole h : c.holes) {
                if (h.cup.distSqr(mid) < (len / 2.0 + 8) * (len / 2.0 + 8) && h != last) crosses = true;
            }
            if (crosses) continue;
            if (score < bestScore) {
                bestScore = score;
                best = new Hole(n + 1, new BlockPos(tee0.getX(), y, tee0.getZ()), f, len);
            }
        }
        return best;
    }

    /** The course in a line (the books). */
    public static String status(ServerLevel level, UUID village) {
        Course c = course(village);
        if (c == null) return "No golf course yet (a wealthy Iron Age town of " + SportVenues.GOLF_FOLK + " lays one out).";
        List<String> book = SportTeams.golfMap().getOrDefault(village, List.of());
        // [sportfix] The holes laid and in play, and any the town is still laying out (a claimed hole read as one too many).
        int laid = 0, par = 0;
        for (Hole h : c.holes) {
            if (Arrived.at(level, h.cup) && !ready(level, h)) continue;
            laid++;
            par += h.par;
        }
        int going = c.holes.size() - laid;
        return "The golf course: " + laid + (laid == 1 ? " hole" : " holes") + ", par " + par + (going > 0 ? ", " + going + " more being laid out" : "")
            + (book.isEmpty() ? "" : "; best: " + book.get(0)) + ".";
    }

    // ------------------------------------------------------------------ the folk's round

    /** One golfer in a round: its ball, its strokes on each hole, and whether it is done with this one. */
    static final class Golfer {
        final UUID id;
        @Nullable UUID ball;
        final List<Integer> strokes = new ArrayList<>();
        int now;
        boolean holed;
        long swingAt = -1;
        @Nullable Aim.Club club;
        double power, heading;

        Golfer(UUID id) {
            this.id = id;
        }
    }

    static final class Round {
        final UUID village;
        final Course course;
        final List<Golfer> golfers = new ArrayList<>();
        int hole;
        long started, lastStroke;
        @Nullable Golfer turn, turnFor;
        long turnSince;
        /** [sportfix] When the one to play got to its ball and stood to it (lining the shot up), or -1 while it walks there. */
        long addressAt = -1;
        final Map<UUID, Long> pathAt = new HashMap<>();

        Round(UUID village, Course course, long started) {
            this.village = village;
            this.course = course;
            this.started = started;
        }

        Hole hole() { return course.holes.get(Math.min(hole, course.holes.size() - 1)); }
    }

    /** The rest day's round, in the morning (Sport's programme): two to four golfers, the wealthy first. */
    static void fixture(ServerLevel level, Villages.Village v, long day, long t) {
        if (t < 1500 || t > 3500 || ROUNDS.containsKey(v.id()) || DAY.getOrDefault(v.id(), -1L) >= day) return;
        Course c = course(v.id());
        if (c == null || c.holes.isEmpty() || !ready(level, c.holes.get(0))) return;
        DAY.put(v.id(), day);
        List<VillageFolkEntity> pool = new ArrayList<>();
        for (AssistantEntity a : Villages.folkOf(v.id())) {
            if (a instanceof VillageFolkEntity f && Football.canPlay(f) && !Football.busy(f) && Wealth.tier(f).ordinal() >= Wealth.Tier.COMFORTABLE.ordinal()) pool.add(f);
        }
        pool.sort(java.util.Comparator.comparingInt((VillageFolkEntity f) -> -Wealth.tier(f).ordinal()).thenComparingInt(f -> Football.turn(f.getUUID(), day)));
        if (pool.size() < 2) return;
        start(level, v, c, pool.subList(0, Math.min(4, pool.size())));
    }

    /** Is a hole ready to play (its cup in)? */
    static boolean ready(ServerLevel level, Hole h) {
        return Arrived.at(level, h.cup) && level.getBlockState(h.cup.below()).getBlock() instanceof GolfHoleBlock;
    }

    /** A round begun: a ball each out of the stores, down on the first tee. Null with too few balls. */
    @Nullable
    static Round start(ServerLevel level, Villages.Village v, Course c, List<VillageFolkEntity> who) {
        Round r = new Round(v.id(), c, level.getGameTime());
        // [sportfix] A ball lying on the first tee (its kit's) is the first golfer's: not one more out of the stores beside it.
        BlockPos t0 = c.holes.get(0).tee;
        GolfBallEntity lying = SportVenues.kitBall(level, GolfBallEntity.class, new net.minecraft.world.phys.AABB(t0).inflate(4, 2, 4));
        for (VillageFolkEntity f : who) {
            Golfer g = new Golfer(f.getUUID());
            Vec3 tee = teeSpot(c.holes.get(0), r.golfers.size());
            GolfBallEntity b;
            ItemStack ball;
            if (lying != null) {
                lying.removeTag(SportVenues.KIT_BALL);
                lying.setGolfer(f.getUUID());
                lying.setTown(v.id());
                lying.moveTo(tee.x, tee.y + 0.01, tee.z);
                lying.setDeltaMovement(Vec3.ZERO);
                b = lying;
                ball = lying.getItem().copy();
                lying = null;
            } else {
                ball = Crafts.takeOne(level, v, st -> st.is(SportsItems.GOLF_BALL.get()));
                if (ball.isEmpty()) break;
                b = GolfBallEntity.setDown(level, tee.x, tee.y + 0.01, tee.z, ball, f.getUUID(), v.id());
            }
            if (b == null) {
                Crafts.store(level, v, ball);
                break;
            }
            g.ball = b.getUUID();
            r.golfers.add(g);
            GOLFERS.put(f.getUUID(), r);
            SportHands.putBy(f, false);                                  // [sportfix] its tool put by: the club in its hands at the swing
            f.clearQueue();
            f.getNavigation().stop();
        }
        if (r.golfers.size() < (who.size() == 1 ? 1 : 2)) {
            for (Golfer g : r.golfers) {
                GOLFERS.remove(g.id);
                VillageFolkEntity back = Football.live(level, g.id);
                if (back != null) SportHands.handBack(back);             // [sportfix]
                GolfBallEntity b = ballOf(level, g);
                if (b != null) { Crafts.store(level, v, b.getItem().copy()); b.discard(); }
            }
            Villages.tell(v.id(), level.getDayTime() / 24000L, "no golf today: too few golf balls in the stores");
            return null;
        }
        for (Golfer g : r.golfers) g.strokes.add(0);
        ROUNDS.put(v.id(), r);
        return r;
    }

    static Vec3 teeSpot(Hole h, int i) {
        BlockPos t = SportVenues.at(h.tee, h.facing, i - 1, 0);
        return new Vec3(t.getX() + 0.5, h.tee.getY(), t.getZ() + 0.5);
    }

    @Nullable
    static GolfBallEntity ballOf(ServerLevel level, Golfer g) {
        return g.ball != null && level.getEntity(g.ball) instanceof GolfBallEntity b && b.isAlive() ? b : null;
    }

    static void tick(ServerLevel level) {
        if (ROUNDS.isEmpty()) return;
        for (Round r : new ArrayList<>(ROUNDS.values())) {
            if (!Arrived.at(level, r.hole().tee)) continue;
            try {
                step(level, r);
            } catch (RuntimeException e) {
                end(level, r, "a muddle");
                throw e;
            }
        }
    }

    /** The round's tick: whose turn it is (furthest from the hole, every ball at rest), and that one's swing. */
    static void step(ServerLevel level, Round r) {
        long now = level.getGameTime();
        if (Villages.get(r.village) == null || Weather.stormy(level) || Raids.underAlarm(r.village)) { end(level, r, "stopped"); return; }
        if (now - r.started > 24000) { end(level, r, "it grew too late"); return; }
        Hole h = r.hole();
        for (Golfer g : r.golfers) {
            GolfBallEntity b = ballOf(level, g);
            if (b != null) b.inUse(now);
            if (b == null && !g.holed) {
                g.holed = true;                                          // a ball lost for good: picked up
                g.strokes.set(r.hole, MAX_STROKES);
            }
        }
        // A swing under way: the ball struck at the bottom of it.
        if (r.turn != null && r.turn.swingAt > 0) {
            Golfer g = r.turn;
            VillageFolkEntity f = Football.live(level, g.id);
            GolfBallEntity b = ballOf(level, g);
            if (f == null || b == null) { r.turn = null; return; }
            if (now >= g.swingAt) {
                if (strokesForTests.size() < 80) {
                    Vec3 cupAt = GolfHoleBlock.cup(r.hole().cup.below());
                    strokesForTests.add(String.format(java.util.Locale.ROOT, "%s %s %.2f from %.1f,%.2f,%.1f off the cup on %s", f.displayNameCap(), g.club.word, g.power,
                        b.getX() - cupAt.x, b.getY() - cupAt.y, b.getZ() - cupAt.z, lieOf(level, b)));
                }
                b.struck(g.club, g.power, g.heading, 0.0, f);
                g.strokes.set(r.hole, g.strokes.get(r.hole) + 1);
                g.swingAt = -1;
                r.lastStroke = now;
                r.turnFor = null;                                        // [sportfix] its next shot walked to afresh, not teleported to
                SportSkills.gain(f, SportSkills.GOLF, 1);
                if (g.strokes.get(r.hole) >= MAX_STROKES && !g.holed) {
                    g.holed = true;
                    FolkTalk.speak(f, FolkTalk.pick(level.getRandom(), "I'll pick that up.", "That's enough of that hole.", "Put me down for an eight.",
                        "I'm done here.", "Let's not talk about it.", "Next hole. Please."));
                }
            }
            return;
        }
        // Everybody's ball at rest?
        for (Golfer g : r.golfers) {
            GolfBallEntity b = ballOf(level, g);
            if (b != null && !g.holed && !b.resting() && now - r.lastStroke < 400) return;
        }
        if (now - r.lastStroke < SETTLE) return;
        // The hole done: on to the next, or the round over.
        boolean all = true;
        for (Golfer g : r.golfers) all &= g.holed;
        if (all) {
            nextHole(level, r);
            return;
        }
        // Whose turn: furthest from the cup.
        Golfer next = null;
        double far = -1;
        Vec3 cup = GolfHoleBlock.cup(h.cup.below());
        for (Golfer g : r.golfers) {
            GolfBallEntity b = ballOf(level, g);
            if (g.holed || b == null) continue;
            double d = b.position().distanceToSqr(cup);
            if (d > far) { far = d; next = g; }
        }
        r.turn = next;
        if (next == null) return;
        VillageFolkEntity f = Football.live(level, next.id);
        GolfBallEntity b = ballOf(level, next);
        if (f == null || b == null) return;
        // At its ball: behind it, the hole ahead.
        Vec3 bp = b.position();
        Vec3 toCup = new Vec3(cup.x - bp.x, 0, cup.z - bp.z);
        double dist = toCup.length();
        Vec3 stand = bp.subtract(toCup.normalize().scale(0.9)).add(new Vec3(-toCup.z, 0, toCup.x).normalize().scale(0.45));
        if (r.turnFor != next) {
            r.turnFor = next;
            r.turnSince = now;
            r.addressAt = -1;
        }
        if (f.position().distanceToSqr(stand) > 2.25) {
            if (now - r.turnSince < WALK_FOR) return;            // still walking there (hold)
            f.teleportTo(stand.x, stand.y, stand.z);             // a long walk round something: there at last
        }
        f.getNavigation().stop();
        f.getLookControl().setLookAt(cup.x, cup.y, cup.z);
        BallPhysics.Surface lie = lieOf(level, b);
        Aim.Club club = Aim.clubFor(dist, lie);
        // [sportfix] Stood to the ball, it lines the shot up before it swings: a look down the fairway, a long look at a putt
        // (its line read from behind the ball). A round was over in forty seconds, the balls struck the moment they stopped.
        if (r.addressAt < 0) r.addressAt = now;
        if (now - r.addressAt < (club == Aim.Club.PUTTER ? LINE_UP_PUTT + Math.min(40, (long) (dist * 6)) : LINE_UP)) return;
        r.addressAt = -1;
        double sp = SportSkills.spread(f, SportSkills.GOLF);
        RandomSource rnd = level.getRandom();
        double power, heading = Math.atan2(toCup.z, toCup.x);
        if (club == Aim.Club.PUTTER) {
            // Read the green: aimed a touch up the slope; the weight to finish a little past.
            power = Aim.puttPower(dist, 0.4 + rnd.nextDouble() * 0.4) * (1.0 + rnd.nextGaussian() * 0.06 * sp);
            heading += readBreak(level, b, toCup, dist) + rnd.nextGaussian() * Math.toRadians(1.2) * sp;
        } else {
            power = Aim.powerFor(club, dist * (lie == BallPhysics.Surface.SAND ? 1.25 : lie == BallPhysics.Surface.ROUGH ? 1.12 : 1.0), BallPhysics.Surface.TURF);
            power *= 1.0 + rnd.nextGaussian() * 0.07 * sp;
            heading += rnd.nextGaussian() * Math.toRadians(3.0) * sp;
            heading -= windAllowance(level, toCup, dist);
        }
        next.club = club;
        next.power = Mth.clamp(power, 0.02, 1.0);
        next.heading = heading;
        next.swingAt = now + (club == Aim.Club.PUTTER ? 12 : 20);
        FolkAction.play(f, club == Aim.Club.PUTTER ? FolkAction.Act.PUTT : FolkAction.Act.GOLF_SWING, club == Aim.Club.PUTTER ? 26 : 36);
    }

    /** What the ball lies on (the green's grass a green). */
    static BallPhysics.Surface lieOf(ServerLevel level, GolfBallEntity b) {
        BlockPos under = BlockPos.containing(b.getX(), b.getY() - 0.05, b.getZ());
        if (greenAt(under.getX(), under.getZ())) return BallPhysics.Surface.GREEN;
        return new BallWorld(level).surface(level.getBlockState(under), under.getX(), under.getY(), under.getZ());
    }

    /** A putt's aim off the line for the slope across it (radians, to the left for +): its eye for the lie of the green. */
    static double readBreak(ServerLevel level, GolfBallEntity b, Vec3 toCup, double dist) {
        BallWorld w = new BallWorld(level);
        BlockPos at = b.blockPosition();
        double h0 = w.top(at.getX(), at.getZ(), b.getY()), hl, hr;
        Vec3 left = new Vec3(toCup.z, 0, -toCup.x).normalize();
        BlockPos l = BlockPos.containing(b.position().add(left.scale(1.5))), rr = BlockPos.containing(b.position().subtract(left.scale(1.5)));
        hl = w.top(l.getX(), l.getZ(), b.getY());
        hr = w.top(rr.getX(), rr.getZ(), b.getY());
        if (Double.isNaN(h0) || Double.isNaN(hl) || Double.isNaN(hr)) return 0;
        double slope = (hl - hr) / 3.0;                              // rising to the left: aim left
        return Mth.clamp(slope * 2.2 * Math.min(1.0, dist / 6.0), -0.4, 0.4);
    }

    /** The wind across the shot: aimed into it by a little (radians, to the left for +). */
    static double windAllowance(ServerLevel level, Vec3 toCup, double dist) {
        double toward = Math.toRadians(Wind.toward(level)), s = Wind.strength(level) * 0.12;
        Vec3 wind = new Vec3(Math.cos(toward) * s, 0, Math.sin(toward) * s);
        Vec3 left = new Vec3(toCup.z, 0, -toCup.x).normalize();
        double cross = wind.dot(left);
        return Mth.clamp(cross * dist * 0.015, -0.2, 0.2);
    }

    /** Tests: balls holed anywhere; the folk's strokes as struck (who, the club, its power, from where, on what). */
    public static volatile int holedForTests;
    public static final List<String> strokesForTests = new java.util.concurrent.CopyOnWriteArrayList<>();

    /** Holed (GolfBallEntity): the golfer done with this hole; a hole in one celebrated; a player's card marked. */
    static void holed(ServerLevel level, GolfBallEntity ball, BlockPos holePos) {
        holedForTests++;
        UUID who = ball.golfer();
        if (who == null) return;
        Round r = GOLFERS.get(who);
        if (r != null) {
            for (Golfer g : r.golfers) {
                if (!g.id.equals(who) || g.holed) continue;
                g.holed = true;
                int n = g.strokes.get(r.hole);
                VillageFolkEntity f = Football.live(level, g.id);
                if (f != null) {
                    int par = r.hole().par;
                    String said = n == 1 ? FolkTalk.pick(level.getRandom(), "IN ONE! IN ONE!", "Did that just go in?", "A hole in one! Somebody write it down!",
                        "In one. I'll never do that again.", "Get the drinks in!", "Was anybody watching? Please say somebody was watching.")
                        : n < par ? FolkTalk.pick(level.getRandom(), "Under par!", "A birdie, if you please.", "That's how it's done.", "Lovely.")
                        : n == par ? FolkTalk.pick(level.getRandom(), "Par. I'll take that.", "Steady.", "Par's par.", "Workmanlike.")
                        : FolkTalk.pick(level.getRandom(), "Got there in the end.", "Don't count them.", "The course is playing long today.", "Hm.");
                    FolkTalk.speak(f, said);
                    if (n == 1) {
                        FolkAction.play(f, FolkAction.Act.CELEBRATE, 44);
                        long day = level.getDayTime() / 24000L;
                        SportSkills.aceDay(f.getUUID(), day);
                        f.persona().remember(day, "I got a hole in one on the golf course", 4);
                        Villages.tell(r.village, day, f.displayNameCap() + " holed in one at the " + TownCalendar.ordinal(r.hole + 1) + " hole of the golf course");
                        book(r.village, f.displayNameCap() + " holed in one at hole " + (r.hole + 1) + " on day " + day);
                    } else if (n < par) FolkAction.play(f, FolkAction.Act.CHEER, 30);
                    SportSkills.gain(f, SportSkills.GOLF, Math.max(1, 6 - n));
                }
            }
        }
        if (level.getPlayerByUUID(who) instanceof ServerPlayer p) playerHoled(level, p, ball, holePos);
    }

    /** In the water: a stroke and a drop by where it went in (back toward where it was struck from). */
    static void inWater(ServerLevel level, GolfBallEntity ball) {
        UUID who = ball.golfer();
        Vec3 lie = ball.lastLie();
        if (lie == null) return;
        Vec3 in = ball.position();
        Vec3 back = new Vec3(lie.x - in.x, 0, lie.z - in.z);
        Vec3 drop = back.lengthSqr() < 1 ? lie : in.add(back.normalize().scale(4.0));
        BlockPos floor = Watch.floorAt(level, (int) Math.floor(drop.x), (int) Math.floor(drop.z), (int) lie.y);
        Vec3 at = floor == null ? lie : new Vec3(floor.getX() + 0.5, floor.getY(), floor.getZ() + 0.5);
        ball.setPos(at.x, at.y + 0.01, at.z);
        ball.setDeltaMovement(Vec3.ZERO);
        Round r = who == null ? null : GOLFERS.get(who);
        if (r != null) for (Golfer g : r.golfers) if (g.id.equals(who)) g.strokes.set(r.hole, g.strokes.get(r.hole) + 1);
        Card c = who == null ? null : CARDS.get(who);
        if (c != null) c.strokes++;
        if (who != null && level.getPlayerByUUID(who) instanceof ServerPlayer p) {
            p.displayClientMessage(Component.literal("In the water: a stroke, and a drop."), true);
            sendCard(p);
        }
    }

    static void nextHole(ServerLevel level, Round r) {
        r.hole++;
        // [sportfix] Only the holes laid and their cups in: a hole the town has claimed but not yet laid is no hole to play.
        if (r.hole >= r.course.holes.size() || !ready(level, r.course.holes.get(r.hole))) {
            end(level, r, null);
            return;
        }
        Hole h = r.hole();
        // [sportfix] A kit's ball left on this tee: taken in to the stores as the golfers come to it, not left lying by theirs.
        GolfBallEntity left = SportVenues.kitBall(level, GolfBallEntity.class, new net.minecraft.world.phys.AABB(h.tee).inflate(4, 2, 4));
        Villages.Village home = Villages.get(r.village);
        if (left != null && home != null) {
            Crafts.store(level, home, left.getItem().copy());
            left.discard();
        }
        int i = 0;
        for (Golfer g : r.golfers) {
            g.holed = false;
            g.strokes.add(0);
            GolfBallEntity b = ballOf(level, g);
            if (b != null) {
                Vec3 t = teeSpot(h, i);
                b.setPos(t.x, t.y + 0.01, t.z);
                b.setDeltaMovement(Vec3.ZERO);
            }
            i++;
        }
        r.turn = null;
        r.addressAt = -1;
        r.lastStroke = level.getGameTime();
    }

    /** Each golfer, in its own tick: to its ball when it is to play, else near it, out of the way. */
    static boolean hold(VillageFolkEntity f, ServerLevel level) {
        Round r = GOLFERS.get(f.getUUID());
        if (r == null) return false;
        Golfer me = null;
        for (Golfer g : r.golfers) if (g.id.equals(f.getUUID())) me = g;
        if (me == null) return false;
        f.hobbyNow = "playing golf, the " + TownCalendar.ordinal(r.hole + 1) + " hole";
        SportHands.keepClear(f);                                         // [sportfix]
        f.lastLeisureTick = f.tickCount;
        GolfBallEntity b = ballOf(level, me);
        Vec3 cup = GolfHoleBlock.cup(r.hole().cup.below());
        int i = r.golfers.indexOf(me);
        Vec3 to;
        if (me.holed || b == null) {
            to = aside(r, i, cup);                                   // [sportfix] off the green, each in a place of its own
        } else {
            Vec3 bp = b.position();
            Vec3 toCup = new Vec3(cup.x - bp.x, 0, cup.z - bp.z);
            if (toCup.lengthSqr() < 1.0E-4) toCup = new Vec3(1, 0, 0);
            Vec3 side = new Vec3(-toCup.z, 0, toCup.x).normalize();
            if (r.turn == me) to = bp.subtract(toCup.normalize().scale(0.9)).add(side.scale(0.45));
            else if (toCup.length() < GREEN + 1.5) to = aside(r, i, cup);   // [sportfix] its turn to wait: off the green, out of the line
            else to = bp.add(side.scale(i % 2 == 0 ? 2.5 : -2.5)).subtract(toCup.normalize().scale(1.5));
        }
        if (r.turn != me) to = apart(level, r, me, to);                    // [sportfix] the one to play keeps its place; the rest stand off
        long now = level.getGameTime();
        if (r.turn == me && me.swingAt > 0) {
            f.getNavigation().stop();
            return true;
        }
        if (f.position().distanceToSqr(to) > 0.5 && (now - r.pathAt.getOrDefault(f.getUUID(), -1000L) > 20 || f.getNavigation().isDone() || Sport.ledAway(f, to))) {
            Sport.walk(f, to, 0.85);                                     // [sportfix] a stroll, not a run, between the shots
            r.pathAt.put(f.getUUID(), now);
        }
        if (b != null) f.getLookControl().setLookAt(b, 30.0F, 30.0F);
        return true;
    }

    /** [sportfix] The pace of a round: a beat after the balls stop, the time to line up a shot and a putt, the longest walk to a ball. */
    static final long SETTLE = 50, LINE_UP = 40, LINE_UP_PUTT = 50, WALK_FOR = 600;

    /**
     * [sportfix] Where a golfer waits off the green (holed, or a putt to wait for): a place of its own just off the green, to
     * one side of the way the hole plays, so none stands on another or in a putt's line. Two had ended up stood inside each
     * other on the cup.
     */
    static Vec3 aside(Round r, int i, Vec3 cup) {
        Direction f = r.hole().facing;
        double base = Math.atan2(f.getStepZ(), f.getStepX());               // the way the hole plays
        double[] off = { 100, -100, 70, -70 };
        double a = base + Math.toRadians(off[i % 4]);
        double rr = GREEN + 1.5 + (i / 4) * 1.5;
        return new Vec3(cup.x + Math.cos(a) * rr, cup.y, cup.z + Math.sin(a) * rr);
    }

    /** [sportfix] A spot moved off any other golfer of the round it would put this one on (a body's width and a half apart). */
    static Vec3 apart(ServerLevel level, Round r, Golfer me, Vec3 to) {
        for (Golfer o : r.golfers) {
            if (o == me) continue;
            VillageFolkEntity of = Football.live(level, o.id);
            if (of == null) continue;
            double dx = to.x - of.getX(), dz = to.z - of.getZ(), d = Math.hypot(dx, dz);
            if (d >= 1.4) continue;
            if (d < 1.0E-3) { dx = 1; dz = 0; d = 1; }
            to = new Vec3(of.getX() + dx / d * 1.5, to.y, of.getZ() + dz / d * 1.5);
        }
        return to;
    }

    static boolean busy(VillageFolkEntity f) {
        return GOLFERS.containsKey(f.getUUID());
    }

    static void end(ServerLevel level, Round r, @Nullable String why) {
        if (ROUNDS.remove(r.village) == null) return;
        Villages.Village v = Villages.get(r.village);
        long day = level.getDayTime() / 24000L;
        List<String> scores = new ArrayList<>();
        int holes = Math.min(r.course.holes.size(), r.hole + (why == null ? 0 : 1));
        int par = 0;
        for (int i = 0; i < holes && i < r.course.holes.size(); i++) par += r.course.holes.get(i).par;
        final int roundPar = par;
        String best = null;
        int bestScore = Integer.MAX_VALUE;
        for (Golfer g : r.golfers) {
            GOLFERS.remove(g.id);
            VillageFolkEntity back = Football.live(level, g.id);
            if (back != null) SportHands.handBack(back);                 // [sportfix]
            GolfBallEntity b = ballOf(level, g);
            if (b != null) {
                if (v != null) Crafts.store(level, v, b.getItem().copy());
                b.discard();
            }
            int total = 0;
            for (int i = 0; i < Math.min(holes, g.strokes.size()); i++) total += g.strokes.get(i);
            VillageFolkEntity f = Football.live(level, g.id);
            String name = f == null ? "a golfer" : f.displayNameCap();
            scores.add(name + " " + total + " (" + toPar(total - roundPar) + ")");      // [sportfix] the score against par, said
            if (total > 0 && total < bestScore) { bestScore = total; best = name; }
            if (f != null && holes > 0) {
                f.persona().remember(day, "I went round the golf course in " + total + " (par " + par + ")", 2);
                SportSkills.gain(f, SportSkills.GOLF, 4);
            }
        }
        if (v == null || holes == 0) return;
        String line = roundLine(holes, par, holes == 1 ? r.course.holes.get(0).n : 0, scores, day) + (why == null ? "" : " (stopped: " + why + ")");
        LAST.put(r.village, line);
        Villages.tell(r.village, day, line);
        Pastimes.news(r.village, day, "football:" + line);
        if (best != null && why == null) {
            // [sportfix] The course's book: "Juniper 6 over 2" read as six over par at the second; now what it was, plainly.
            book(r.village, holes == 1 ? best + " took " + bestScore + " at the par-" + par + " " + TownCalendar.ordinal(r.course.holes.get(0).n)
                + " (" + toPar(bestScore - par) + "), day " + day
                : best + " went round " + holes + " holes in " + bestScore + " (par " + par + ", " + toPar(bestScore - par) + "), day " + day);
        }
    }

    /** [sportfix] A score against par as golfers say it: "level par", "+2", "-1". */
    static String toPar(int over) {
        return over == 0 ? "level par" : over > 0 ? "+" + over : Integer.toString(over);
    }

    /**
     * [sportfix] The round in the chronicle and the gazette: the hole or the holes, the par, each golfer's strokes and its
     * score against par, said one of six ways (by the day). "Juniper 6 over 2" was taken for six over par at the second.
     */
    static String roundLine(int holes, int par, int holeNo, List<String> scores, long day) {
        String who = String.join(", ", scores);
        int k = (int) Math.floorMod(day * 31 + holes * 7 + who.length(), 6L);
        if (holes == 1) {
            String ord = TownCalendar.ordinal(holeNo);
            return switch (k) {
                case 0 -> "golf at the par-" + par + " " + ord + ": " + who;
                case 1 -> "a hole of golf, the par-" + par + " " + ord + ": " + who;
                case 2 -> "the golfers played the par-" + par + " " + ord + ": " + who;
                case 3 -> "one hole of golf, the " + ord + " (par " + par + "): " + who;
                case 4 -> "golf on the " + ord + " hole, a par " + par + ": " + who;
                default -> "the par-" + par + " " + ord + " hole of the golf course played: " + who;
            };
        }
        return switch (k) {
            case 0 -> "a round of golf over " + holes + " holes (par " + par + "): " + who;
            case 1 -> holes + " holes of golf, par " + par + ": " + who;
            case 2 -> "the golfers went round " + holes + " holes (par " + par + "): " + who;
            case 3 -> "golf, " + holes + " holes at par " + par + ": " + who;
            case 4 -> "a round on the golf course, " + holes + " holes, par " + par + ": " + who;
            default -> "the golf course played over " + holes + " holes (par " + par + "): " + who;
        };
    }

    static void book(UUID village, String line) {
        List<String> l = SportTeams.golfMap().computeIfAbsent(village, k -> new ArrayList<>());
        l.add(0, line);
        while (l.size() > 8) l.remove(l.size() - 1);
        SportTeams.changed();
    }

    // ------------------------------------------------------------------ the player's card

    /** A player's card: the holes it has played this round (where, par, strokes), and this hole's strokes and tee. */
    static final class Card {
        final List<int[]> holes = new ArrayList<>();
        int strokes;
        @Nullable Vec3 tee;
        long last;
    }

    /** A player's stroke (GolfBallEntity.playerSwing). */
    static void playerStroke(ServerLevel level, GolfBallEntity ball, ServerPlayer p, Aim.Club club) {
        Card c = CARDS.computeIfAbsent(p.getUUID(), k -> new Card());
        if (level.getGameTime() - c.last > 12000) { c.holes.clear(); c.strokes = 0; c.tee = null; }
        if (c.strokes == 0 || c.tee == null) c.tee = ball.position();
        c.strokes++;
        c.last = level.getGameTime();
        sendCard(p);
    }

    static void playerHoled(ServerLevel level, ServerPlayer p, GolfBallEntity ball, BlockPos holePos) {
        Card c = CARDS.computeIfAbsent(p.getUUID(), k -> new Card());
        double len = c.tee == null ? 40 : Math.hypot(c.tee.x - (holePos.getX() + 0.5), c.tee.z - (holePos.getZ() + 0.5));
        int par = par(len);
        c.holes.add(new int[]{ par, Math.max(1, c.strokes), (int) Math.round(len) });
        String words = c.strokes == 1 ? "a hole in one" : scoreWord(c.strokes - par);
        p.sendSystemMessage(Component.literal("Holed in " + c.strokes + (c.strokes == 1 ? " stroke" : " strokes") + " on a par " + par + ": " + words + ".")
            .withStyle(c.strokes <= par ? net.minecraft.ChatFormatting.GOLD : net.minecraft.ChatFormatting.GRAY));
        if (c.strokes == 1) {
            PlayerSport.grant(p, PlayerSport.HOLE_IN_ONE);
            PlayerSport.moved(p, FolkAction.Act.CELEBRATE, 40);
        }
        if (c.holes.size() >= 3) PlayerSport.grant(p, PlayerSport.ROUND);
        c.strokes = 0;
        c.tee = null;
        c.last = level.getGameTime();
        sendCard(p);
    }

    static String scoreWord(int over) {
        return switch (over) {
            case -3 -> "an albatross";
            case -2 -> "an eagle";
            case -1 -> "a birdie";
            case 0 -> "par";
            case 1 -> "a bogey";
            case 2 -> "a double bogey";
            default -> over < 0 ? "remarkable" : over + " over";
        };
    }

    /** The card to the player's screen: "par,strokes,length;..." of the holes played, then this hole's strokes. */
    static void sendCard(ServerPlayer p) {
        Card c = CARDS.get(p.getUUID());
        if (c == null) return;
        StringBuilder b = new StringBuilder();
        for (int[] h : c.holes) b.append(h[0]).append(',').append(h[1]).append(',').append(h[2]).append(';');
        b.append("now,").append(c.strokes);
        if (p.connection == null || !p.connection.hasChannel(com.jrpetty.mcassistant.net.GolfCardPayload.TYPE)) return;
        net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(p, new com.jrpetty.mcassistant.net.GolfCardPayload(b.toString()));
    }

    // ------------------------------------------------------------------ tests

    /** Tests: a round begun now with these golfers on the town's course (null if it could not be). */
    @Nullable
    public static String startForTests(ServerLevel level, Villages.Village v, List<VillageFolkEntity> who) {
        Course c = course(v.id());
        if (c == null) return null;
        Round r = start(level, v, c, who);
        return r == null ? null : r.golfers.size() + " golfers on " + c.holes.size() + " holes";
    }

    /** Tests: {hole, each golfer's strokes on this hole, holed flags as 1/0...}, or null. */
    @Nullable
    public static int[] roundForTests(UUID village) {
        Round r = ROUNDS.get(village);
        if (r == null) return null;
        int[] out = new int[1 + r.golfers.size() * 2];
        out[0] = r.hole;
        for (int i = 0; i < r.golfers.size(); i++) {
            Golfer g = r.golfers.get(i);
            out[1 + i * 2] = g.strokes.get(Math.min(r.hole, g.strokes.size() - 1));
            out[2 + i * 2] = g.holed ? 1 : 0;
        }
        return out;
    }

    @Nullable
    public static String lastForTests(UUID village) {
        return LAST.get(village);
    }

    /** Tests: the town's course booked: a hole at this tee, this way. */
    public static Hole bookForTests(UUID village, BlockPos tee, Direction facing) {
        Ledger.built(village, HOLE, tee, facing);
        Course c = course(village);
        return c.holes.get(c.holes.size() - 1);
    }

    /** Tests: a player's card as sent. */
    @Nullable
    public static String cardForTests(UUID player) {
        Card c = CARDS.get(player);
        if (c == null) return null;
        StringBuilder b = new StringBuilder();
        for (int[] h : c.holes) b.append(h[0]).append(',').append(h[1]).append(';');
        return b.append("now,").append(c.strokes).toString();
    }

}
