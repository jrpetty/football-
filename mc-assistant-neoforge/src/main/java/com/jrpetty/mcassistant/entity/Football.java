package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.entity.AssistantEntity.StationTask;
import com.jrpetty.mcassistant.village.Districts;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Football on the day of rest [batchC]. A town with a pitch (Pitch) plays a match on it every rest day, in
 * the early afternoon, after the midday meal.
 *
 * <p><b>The sides.</b> A town's teams are its ends: the side of the square a folk's home is on (the North
 * End, the East End...; one with no bed of its own goes by its name). Each rest day the two ends that have
 * met least this season, and can each turn out two players, play a league match (League), up to five a
 * side, a different five from week to week; with fewer than two ends able to, whoever is free is split evenly
 * into the Greens and the Golds for a match that is just for the fun of it. The watch does not play (it is
 * on duty), nor the old, the children, or anybody away or on the road. With three or more a side, one of
 * them keeps goal.
 *
 * <p><b>The ball</b> is a real one: [leisure] the town's leather football out of the stores (FootballEntity: it rolls,
 * bounces off the posts and slows on the grass, and a player who runs into it dribbles it), or, with none made yet, a
 * slime ball, or a scrap of leather if the town has no slime, lying on the grass as any dropped thing lies (nobody picks
 * it up while the match is on); back in the stores at the final whistle. No ball, no match. A player at the match can
 * kick the leather ball too: a goal is the goal of whoever touched it last, the player's own name in the score.
 *
 * <p><b>The match.</b> The players walk out onto the pitch, each to its place in its own half, and the home
 * side kicks off. They run at the ball and kick it, toward the other side's goal, a little this way or that:
 * a pass up the field from far out, a shot from close in, a long clearance from the goalkeeper, who keeps to
 * its goal and follows the ball across it. A goal is the ball over the goal line between the posts and under
 * the bar; the side that let it in kicks off again from the centre spot. A ball over a touchline or a goal
 * line anywhere else is put back on the field where it went off. Two and a half minutes from kick-off the
 * match is over: the result into the chronicle and the board (the goals by who scored them), into the league,
 * and into the players' own memories. The bell or a thunderstorm stops it there and then.
 *
 * <p><b>The crowd.</b> Folk off on their rest day who have nobody to walk out with, the children, and the
 * players' own families come and stand along the sides, on the benches, and cheer their end on.
 *
 * <p>[sports6] <b>Two pitches.</b> The town's first pitch is a five-a-side cage (Pitch: boards round it, the ball off them
 * and on); a big town's full-size pitch (FullPitch) has its touchlines, its penalty boxes and its corner flags, and plays
 * eleven a side when the town can turn out that many. The match on either is played by FootballPlay: positions in a
 * formation, passes weighted to a teammate's run, close dribbling, shots at the corners with power and curl, tackles,
 * interceptions, marking, a keeper who dives, catches and parries, every restart (the kick-off, throw-ins, corners, goal
 * kicks, free kicks and penalties, offside on the big pitch), a referee, two halves, and the score on a bar over the
 * heads of the watching players. Each side wears its colours (SportTeams.dress); each player's hand at the game grows
 * with play (SportSkills); a player's own team can play any side (SportTeams, {@link #teamMatch}).
 */
public final class Football {

    private Football() {}

    /** A match from kick-off to the final whistle: two and a half minutes. */
    static final int LENGTH = 3000;
    /** How long the sides have to come out onto the pitch before the match goes on with whoever is there. */
    static final int GATHER = 700;
    /** Players a side: no more than five, and two at least. */
    public static final int MOST = 5, LEAST = 2;
    /** The rest day's match: the sides gather from one o'clock, the midday meal eaten; none starts after half past two; all are
     *  over by half past five, before the dusk bell. */
    static final long FROM = 7000L, LAST_KICK_OFF = 8500L, CLOSE = 11500L;
    /** A ball this near a player's feet (across the ground) is a ball it can kick. */
    static final double REACH = 1.4;

    /** One side. */
    static final class Side {
        final String name;
        final UUID town;
        final List<UUID> players = new ArrayList<>();
        @Nullable UUID keeper;
        /** +1: it attacks the goal at the back of the lot; -1: the one at the front. */
        int attack;
        int goals;
        final List<String> scorers = new ArrayList<>();
        /** [sports6] Its colours, and the team it is (a town's end, a player's team), if it is one. */
        int colour = 0x8A8A8A;
        @Nullable SportTeams.Team team;

        Side(String name, UUID town) {
            this.name = name;
            this.town = town;
            this.colour = SportTeams.endColour(name);
        }

        boolean has(UUID u) { return players.contains(u); }
    }

    static final int GATHERING = 0, PLAYING = 1;

    /** A match on a town's pitch. */
    static final class Match {
        final UUID village;
        final ResourceKey<Level> dim;
        final Ledger.Building pitch;
        final Side home, away;
        /** It counts in the league table. */
        final boolean league;
        /** Two towns' sides (Friendlies): the visitors' tour. */
        @Nullable final Friendlies.Tour tour;
        int stage = GATHERING;
        long gatherFrom, kickOff = -1, endAt;
        @Nullable UUID ball;
        ItemStack ballStack = ItemStack.EMPTY;
        /** [sportfix] The ball lying on the pitch already (a venue kit's) taken up for the match, put on the spot at kick-off. */
        @Nullable UUID adopted;
        long pauseUntil, lastKick = -1000;
        /** Who may kick in the pause: the side kicking off (its attack), or 0 for nobody. */
        int kickOffBy;
        @Nullable UUID lastTouch;
        final Map<UUID, Long> lastKickBy = new HashMap<>();
        final Map<UUID, Long> pathAt = new HashMap<>();
        final Map<UUID, Boolean> watching = new HashMap<>();
        final Map<UUID, Long> spoke = new HashMap<>();
        int kicks, missing;
        /** [sports6] The pitch's lines and goals (the cage or the full-size). */
        final Ground ground;
        /** [sports6] The play: what is going on (FootballPlay's phases), whose restart and where, who has the ball. */
        int phase, half = 1, restartBy;
        long phaseAt, halfAt, quietUntil;
        double restartU, restartW;
        @Nullable UUID taker, possessor, passTo, referee, keeperHolding, lastPasser;
        @Nullable Side possSide, lastTouchSide;
        boolean passOffside, halfTimeDone;
        /** [sports6] Where each player is told to be and how fast it goes (FootballPlay), and its last touch of the ball. */
        final Map<UUID, double[]> intent = new HashMap<>();
        final Map<UUID, Long> touchAt = new HashMap<>();
        /** [sports6] The game's tally: shots, saves, passes, tackles, fouls, corners, offsides, and each scorer's goals. */
        int shots, saves, passes, tackles, fouls, corners, offsides;
        final Map<UUID, Integer> goalsBy = new HashMap<>();
        /** [sports6] Restarts by kind (FootballPlay's phases): kick-offs, throw-ins, corners, goal kicks, free kicks, penalties. */
        final int[] restarts = new int[9];
        @Nullable net.minecraft.server.level.ServerBossEvent bar;
        final java.util.Set<UUID> barSeen = new java.util.HashSet<>();

        Match(UUID village, ResourceKey<Level> dim, Ledger.Building pitch, Side home, Side away, boolean league, @Nullable Friendlies.Tour tour) {
            this.village = village;
            this.dim = dim;
            this.pitch = pitch;
            this.home = home;
            this.away = away;
            this.league = league;
            this.tour = tour;
            this.ground = Ground.of(pitch);
        }

        Side other(Side s) {
            return s == home ? away : home;
        }

        @Nullable
        Side sideOf(UUID u) {
            return home.has(u) ? home : away.has(u) ? away : null;
        }

        String score() {
            return home.name + " " + home.goals + ", " + away.name + " " + away.goals;
        }
    }

    /**
     * [sports6] A pitch's lines and goals, reckoned across it ({@code u}) and along it ({@code w}) from the centre spot
     * (Pitch.point/local): half its width and length inside the lines, the goal mouth (the ball's middle must be within
     * this of the middle, between the posts) and the bar's height, the penalty box and the goal area, the penalty spot,
     * and whether it is caged (boards: the five-a-side, no throw-ins) or full (throw-ins, corners, offside).
     */
    public static final class Ground {
        public final Ledger.Building b;
        public final int halfWide, halfLong, bar;
        public final double mouth, spot;
        public final int boxWide, boxDeep, areaWide, areaDeep;
        public final boolean boards, full;

        Ground(Ledger.Building b, int halfWide, int halfLong, double mouth, int bar, int boxWide, int boxDeep, int areaWide, int areaDeep,
               double spot, boolean boards, boolean full) {
            this.b = b;
            this.halfWide = halfWide;
            this.halfLong = halfLong;
            this.mouth = mouth;
            this.bar = bar;
            this.boxWide = boxWide;
            this.boxDeep = boxDeep;
            this.areaWide = areaWide;
            this.areaDeep = areaDeep;
            this.spot = spot;
            this.boards = boards;
            this.full = full;
        }

        /** The ground of a built pitch: the full-size one's or the cage's. */
        public static Ground of(Ledger.Building b) {
            if (FullPitch.STRUCTURE.equals(b.structure())) {
                return new Ground(b, FullPitch.HALF_WIDE, FullPitch.HALF_LONG, FullPitch.MOUTH, FullPitch.BAR, FullPitch.BOX_WIDE, FullPitch.BOX_DEEP,
                    FullPitch.AREA_WIDE, FullPitch.AREA_DEEP, FullPitch.SPOT, false, true);
            }
            return new Ground(b, Pitch.HALF_WIDE, Pitch.HALF_LONG, Pitch.MOUTH, Pitch.BAR, 3, 3, 2, 1, 4.0, true, false);
        }

        /** Is (u, w) in the penalty box at the end {@code end} (+1 the back goal, -1 the front)? */
        public boolean inBox(double u, double w, int end) {
            return Math.abs(u) <= boxWide + 0.5 && w * end >= halfLong - boxDeep - 0.5 && w * end <= halfLong + 0.5;
        }

        /** The players a side at most (five in the cage, eleven on the full pitch). */
        public int most() {
            return full ? 11 : MOST;
        }
    }

    /** The match on each town's pitch, by the town. */
    private static final Map<UUID, Match> MATCHES = new ConcurrentHashMap<>();
    /** Each player's match. */
    private static final Map<UUID, Match> PLAYERS = new ConcurrentHashMap<>();
    /** The day each town last had its match (or tried to). */
    private static final Map<UUID, Long> DAY = new ConcurrentHashMap<>();
    /** Tests: the last few matches' results, by town. */
    private static final Map<UUID, String> LAST = new ConcurrentHashMap<>();
    private static volatile boolean quick;

    public static void resetForTests() {
        MATCHES.clear();
        PLAYERS.clear();
        DAY.clear();
        LAST.clear();
        quick = false;
    }

    /** Tests: a match of half a minute. */
    public static void quickForTests(boolean on) {
        quick = on;
    }

    /** [sports6] Every match on now. */
    static java.util.Collection<Match> matches() {
        return MATCHES.values();
    }

    /** Is a match on this town's pitch now? */
    public static boolean on(@Nullable UUID village) {
        return village != null && MATCHES.containsKey(village);
    }

    /** [sports6] Somewhere along the touchline of the match on in this town (for a folk with time to watch), or null. */
    @Nullable
    static Vec3 touchline(@Nullable UUID village, net.minecraft.util.RandomSource r) {
        Match m = village == null ? null : MATCHES.get(village);
        if (m == null) return null;
        Ground g = m.ground;
        return Pitch.point(m.pitch, (r.nextBoolean() ? -1 : 1) * (g.halfWide + (g.boards ? 1.5 : 3.0)), (r.nextDouble() * 2 - 1) * (g.halfLong - 1));
    }

    /** Is this folk in a match (playing; watching does not count)? */
    static boolean busy(VillageFolkEntity f) {
        return PLAYERS.containsKey(f.getUUID());
    }

    /** Is this folk in the crowd at a match in its town? */
    static boolean watching(VillageFolkEntity f) {
        Match m = f.ownerId() == null ? null : MATCHES.get(f.ownerId());
        return m != null && Boolean.TRUE.equals(m.watching.get(f.getUUID()));
    }

    // ------------------------------------------------------------------ the sides

    /** The end of the town a folk's home is in: "the North End". One with no bed of its own goes by its name. */
    @Nullable
    public static String teamOf(VillageFolkEntity f) {
        BlockPos heart = f.villageCentre();
        if (heart == null || f.ownerId() == null) return null;
        BlockPos home = f.bedPos();
        int side;
        if (home != null && (home.getX() != heart.getX() || home.getZ() != heart.getZ())) {
            side = Districts.sideOf(home.getX() - heart.getX(), home.getZ() - heart.getZ(), null);
        } else {
            side = Math.floorMod(f.getUUID().hashCode() >> 2, 4);
        }
        return "the " + League.capital(Districts.sideWord(side)) + " End";
    }

    /** Free to play: grown, not old, not the watch, at home and not about anything else. */
    static boolean canPlay(VillageFolkEntity f) {
        return f.isAlive() && !f.isBaby() && !f.isOld() && !f.isShowcase() && !f.isHired() && !f.isSleeping()
            && f.trip() == null && f.expedition() == null && !Nether.away(f) && !Drover.busy(f)
            && f.stationTask() != StationTask.GUARD && f.getTarget() == null && !Sport.busyElsewhere(f, "football")
            && f.talkPartner() == null && !Visitors.is(f);                // [sportfix] a visitor passing through plays for nobody here
    }

    /** A day's turn for a folk, the same all day: who of an end plays this week, and in what order. */
    static int turn(UUID u, long day) {
        return Math.floorMod((int) (day * 7919L) ^ u.hashCode(), 1 << 20);
    }

    /** Up to MOST of these, a different few each week. */
    static List<VillageFolkEntity> pick(List<VillageFolkEntity> pool, long day, int most) {
        List<VillageFolkEntity> out = new ArrayList<>(pool);
        out.sort(Comparator.comparingInt(f -> turn(f.getUUID(), day)));
        return out.size() > most ? new ArrayList<>(out.subList(0, most)) : out;
    }

    /**
     * The rest day's match (Sport's programme, from one o'clock): the two ends that have met least, or the Greens and
     * the Golds; a match is started, or why not. Once a day.
     */
    @Nullable
    static String fixture(ServerLevel level, Villages.Village v, long day) {
        Ledger.Building pitch = venue(level, v.id());
        if (pitch == null || MATCHES.containsKey(v.id())) return null;
        if (DAY.getOrDefault(v.id(), -1L) >= day) return null;
        if (!Land.areaLoaded(level, pitch.anchor(), 14)) return null;
        if (Friendlies.expected(v.id())) return null;              // a side is coming from a neighbour: their match
        DAY.put(v.id(), day);
        if (Weather.stormy(level)) {
            Villages.tell(v.id(), day, "the football was rained off: a thunderstorm");
            return "rained off";
        }
        Map<String, List<VillageFolkEntity>> ends = new LinkedHashMap<>();
        List<VillageFolkEntity> all = new ArrayList<>();
        Map<String, Integer> off = new java.util.TreeMap<>();
        turnOut(v, pitch, ends, all, off);
        // [sportfix] Too few near the big pitch: the cage, if the town has one and more of its folk are near that.
        Ledger.Building cage = Pitch.of(v.id());
        if (all.size() < 2 * LEAST && cage != null && pitch != cage && Land.areaLoaded(level, cage.anchor(), 14)) {
            Map<String, List<VillageFolkEntity>> e2 = new LinkedHashMap<>();
            List<VillageFolkEntity> a2 = new ArrayList<>();
            Map<String, Integer> o2 = new java.util.TreeMap<>();
            turnOut(v, cage, e2, a2, o2);
            if (a2.size() > all.size()) { pitch = cage; ends = e2; all = a2; off = o2; }
        }
        List<String> able = new ArrayList<>();
        for (Map.Entry<String, List<VillageFolkEntity>> e : ends.entrySet()) if (e.getValue().size() >= LEAST) able.add(e.getKey());
        able.sort(String::compareTo);
        Side home, away;
        boolean league;
        if (able.size() >= 2) {
            String[] best = null;
            int bestScore = Integer.MAX_VALUE;
            for (int i = 0; i < able.size(); i++) {
                for (int j = i + 1; j < able.size(); j++) {
                    String a = able.get(i), b = able.get(j);
                    int played = 0;
                    for (League.Row r : League.table(v.id())) if (r.team.equals(a) || r.team.equals(b)) played += r.played;
                    int score = League.met(v.id(), a, b) * 1000 + played * 10 + Math.floorMod((int) day + i * 3 + j, 7);
                    if (score < bestScore) { bestScore = score; best = new String[]{ a, b }; }
                }
            }
            home = new Side(best[0], v.id());
            away = new Side(best[1], v.id());
            int most = Ground.of(pitch).most();
            for (VillageFolkEntity f : pick(ends.get(best[0]), day, most)) home.players.add(f.getUUID());
            for (VillageFolkEntity f : pick(ends.get(best[1]), day, most)) away.players.add(f.getUUID());
            league = true;
        } else {
            if (all.size() < 2 * LEAST) {
                // [sportfix] Why, in a word or two each, so a town with no side to put out is not a mystery ("too few to play: 0").
                StringBuilder why = new StringBuilder();
                for (Map.Entry<String, Integer> e : off.entrySet()) why.append(why.length() == 0 ? "" : ", ").append(e.getValue()).append(' ').append(e.getKey());
                return "too few to play: " + all.size() + (why.length() == 0 ? "" : " (the rest: " + why + ")");
            }
            List<VillageFolkEntity> turnOut = pick(all, day, 2 * Ground.of(pitch).most());
            home = new Side("the Greens", v.id());
            away = new Side("the Golds", v.id());
            for (int i = 0; i < turnOut.size(); i++) (i % 2 == 0 ? home : away).players.add(turnOut.get(i).getUUID());
            league = false;
        }
        Match m = start(level, v, pitch, home, away, league, null);
        return m == null ? "no ball in the stores" : "the sides are out: " + home.name + " and " + away.name;
    }

    /** [sportfix] How far from a pitch a folk can be and still walk out to it before the match goes on without it. */
    static final double TURN_OUT = 160.0;

    /**
     * [sportfix] Who of the town can turn out on this pitch, by end ({@code ends}, and all of them in {@code all}); and of the
     * rest, how many are kept off by what ({@code off}: asleep, the watch, too young...), for the books when no side can be
     * raised.
     */
    static void turnOut(Villages.Village v, Ledger.Building pitch, Map<String, List<VillageFolkEntity>> ends, List<VillageFolkEntity> all,
                        Map<String, Integer> off) {
        Vec3 c = Pitch.point(pitch, 0, 0);
        for (AssistantEntity a : Villages.folkOf(v.id())) {
            if (!(a instanceof VillageFolkEntity f)) continue;
            String end = canPlay(f) ? teamOf(f) : null;
            if (end != null && f.distanceToSqr(c) <= TURN_OUT * TURN_OUT) {
                ends.computeIfAbsent(end, k -> new ArrayList<>()).add(f);
                all.add(f);
                continue;
            }
            String why = f.isBaby() ? "too young" : f.isOld() ? "too old" : f.isSleeping() ? "asleep" : f.stationTask() == StationTask.GUARD ? "on watch"
                : f.trip() != null || f.expedition() != null || Nether.away(f) ? "away" : f.isHired() ? "hired" : Sport.busyElsewhere(f, "football") ? "at another game"
                : f.getTarget() != null ? "fighting" : end == null && canPlay(f) ? "of no end" : canPlay(f) ? "too far off" : "busy";
            off.merge(why, 1, Integer::sum);
        }
    }

    /**
     * [sports6] Where the town plays: its full-size pitch once it has one with its goals up and enough fit folk to fill
     * it (seven a side or more), else its five-a-side cage. Null with neither.
     */
    @Nullable
    static Ledger.Building venue(ServerLevel level, UUID village) {
        Ledger.Building full = FullPitch.of(village), cage = Pitch.of(village);
        if (full != null && FullPitch.ready(level, full)) {
            int fit = 0;
            for (AssistantEntity a : Villages.folkOf(village)) if (a instanceof VillageFolkEntity f && canPlay(f)) fit++;
            if (fit >= 14 || cage == null) return full;
        }
        return cage != null ? cage : full;
    }

    /**
     * [sports6] A player's team against another side (a town's end, another team), now, on the town's pitch: each side's
     * starters, its colours. Why not, or null once it is on.
     */
    @Nullable
    static String teamMatch(ServerLevel level, Villages.Village v, SportTeams.Team a, SportTeams.Team b) {
        Ledger.Building pitch = venue(level, v.id());
        if (pitch == null) return "The town has no pitch yet.";
        if (MATCHES.containsKey(v.id())) return "There's a match on the pitch already.";
        if (!Land.areaLoaded(level, pitch.anchor(), 14)) return "The pitch is too far off.";
        Vec3 c = Pitch.point(pitch, 0, 0);
        int most = Ground.of(pitch).most();
        Side home = new Side(a.name, v.id()), away = new Side(b.name, v.id());
        home.team = a;
        away.team = b;
        home.colour = a.colour;
        away.colour = b.colour;
        for (net.minecraft.world.entity.LivingEntity e : SportTeams.starters(level, a, c, most)) home.players.add(e.getUUID());
        if (b.owner == null && b.town != null) {
            // A town's end: its own folk turn out, as many as the visitors bring.
            List<VillageFolkEntity> pool = new ArrayList<>();
            for (AssistantEntity x : Villages.folkOf(v.id())) {
                if (x instanceof VillageFolkEntity f && canPlay(f) && b.name.equals(teamOf(f)) && !home.has(f.getUUID())) pool.add(f);
            }
            for (VillageFolkEntity f : pick(pool, level.getDayTime() / 24000L, Math.max(LEAST, Math.min(most, home.players.size())))) away.players.add(f.getUUID());
        } else {
            for (net.minecraft.world.entity.LivingEntity e : SportTeams.starters(level, b, c, most)) if (!home.has(e.getUUID())) away.players.add(e.getUUID());
        }
        if (home.players.size() < 1 || away.players.size() < 1) return "One side can't raise a team: ask some friends to play (the team sheet).";
        for (Side s : new Side[]{ home, away }) if (s.team != null) lineUp(s);
        Match m = start(level, v, pitch, home, away, false, null);
        return m == null ? "No ball in the stores: a leather football, a slime ball or a bit of leather." : null;
    }

    /** [sports6] A player on to the side a man short in the match on now (its name), or null with none on. */
    @Nullable
    static String addPlayer(ServerLevel level, UUID village, net.minecraft.world.entity.player.Player p) {
        Match m = MATCHES.get(village);
        if (m == null) return null;
        Side s = m.sideOf(p.getUUID());
        if (s == null) {
            s = m.home.players.size() <= m.away.players.size() ? m.home : m.away;
            s.players.add(p.getUUID());
            PLAYERS.put(p.getUUID(), m);
        }
        return s.name;
    }

    /**
     * [sports6] A team's side in the order its captain picked: the defence first, then midfield and attack (the formation's
     * lines, FootballPlay.slot), the keeper last and in goal.
     */
    static void lineUp(Side s) {
        List<String> order = List.of("Defence", "", "Midfield", "Attack", "Keeper");
        s.players.sort(Comparator.comparingInt(u -> {
            SportTeams.Member m = s.team.member(u);
            int i = m == null ? 1 : order.indexOf(m.position);
            return i < 0 ? 1 : i;
        }));
        for (UUID u : s.players) {
            SportTeams.Member m = s.team.member(u);
            if (m != null && "Keeper".equals(m.position)) s.keeper = u;
        }
    }

    /** [sports6] Is this folk in a match, so the ball's touches are its own play's (FootballPlay), not a body against it? */
    static boolean dribbler(VillageFolkEntity f) {
        return PLAYERS.containsKey(f.getUUID());
    }

    /** [sports6] A player's kick: in a match on its town's pitch, its side's touch (the referee's play goes on from it). */
    static void playerTouched(ServerLevel level, FootballEntity ball, net.minecraft.world.entity.player.Player p) {
        Match m = PLAYERS.get(p.getUUID());
        if (m == null || m.ball == null || !m.ball.equals(ball.getUUID())) return;
        FootballPlay.touched(level, m, p);
    }

    /** The ball out of the stores: [leisure] the leather football, else a slime ball, else a scrap of leather. Empty with none. */
    static ItemStack takeBall(ServerLevel level, Villages.Village v) {
        ItemStack s = Crafts.takeOne(level, v, Kickabout::isFootball);
        if (s.isEmpty()) s = Crafts.takeOne(level, v, st -> st.is(Items.SLIME_BALL));
        return s.isEmpty() ? Crafts.takeOne(level, v, st -> st.is(Items.LEATHER)) : s;
    }

    /** [leisure] The ball's own stack: what goes back into the stores at the final whistle. */
    static ItemStack stackOf(Entity ball) {
        return ball instanceof FootballEntity fb ? fb.getItem() : ball instanceof ItemEntity ie ? ie.getItem() : ItemStack.EMPTY;
    }

    /** A match begun: the ball out of the stores, the players called out to the pitch. Null with no ball. */
    @Nullable
    static Match start(ServerLevel level, Villages.Village v, Ledger.Building pitch, Side home, Side away, boolean league,
                       @Nullable Friendlies.Tour tour) {
        // [sportfix] A ball lying on the pitch (its kit's) is the match ball: never a second one out of the stores beside it.
        Ground ground = Ground.of(pitch);
        FootballEntity lying = SportVenues.kitBall(level, FootballEntity.class, SportVenues.box(pitch, ground.halfWide + 3, ground.halfLong + 4));
        ItemStack ball = lying != null ? lying.getItem().copy() : takeBall(level, v);
        long day = level.getDayTime() / 24000L;
        if (ball.isEmpty()) {
            Villages.tell(v.id(), day, "no football today: not a leather football, a slime ball or a bit of leather in the stores for a ball");
            return null;
        }
        home.attack = 1;
        away.attack = -1;
        for (Side s : new Side[]{ home, away }) if (s.players.size() >= 3 && s.keeper == null) s.keeper = s.players.get(s.players.size() - 1);
        if (home.colour == away.colour) away.colour = SportTeams.endColour(home.name.contains("Green") ? "gold" : "green");
        Match m = new Match(v.id(), level.dimension(), pitch, home, away, league, tour);
        FootballPlay.begin(level, m);
        m.ballStack = ball;
        m.adopted = lying == null ? null : lying.getUUID();
        m.gatherFrom = level.getGameTime();
        MATCHES.put(v.id(), m);
        for (Side s : new Side[]{ home, away }) {
            for (UUID u : s.players) {
                PLAYERS.put(u, m);
                VillageFolkEntity f = live(level, u);
                if (f == null) continue;
                f.clearQueue();
                f.getNavigation().stop();
                SportTeams.dress(f, s.colour, s.players.indexOf(u) + 1);          // [sports6] in its side's colours
                SportHands.putBy(f, true);                                      // [sportfix] its tool put by, its hat off: the bib shows
            }
        }
        VillageFolkEntity first = live(level, home.players.isEmpty() ? null : home.players.get(0));
        if (first != null) {
            FolkTalk.speak(first, FolkTalk.pick(level.getRandom(), "Match day! Come on, " + home.name + "!",
                "Football on the pitch! Who's coming to watch?", "Boots on. " + League.capital(away.name) + " won't know what hit them."));
        }
        return m;
    }

    @Nullable
    static VillageFolkEntity live(ServerLevel level, @Nullable UUID u) {
        return u != null && level.getEntity(u) instanceof VillageFolkEntity f && f.isAlive() ? f : null;
    }

    /** The match's ball: the leather football ([leisure] FootballEntity), or a slime ball or leather lying on the grass. */
    @Nullable
    static Entity ball(ServerLevel level, Match m) {
        Entity e = m.ball == null ? null : level.getEntity(m.ball);
        return e != null && e.isAlive() && (e instanceof FootballEntity || e instanceof ItemEntity) ? e : null;
    }

    // ------------------------------------------------------------------ the referee: every tick

    /** Every tick, every match on in this level: kick-off, the ball's kicks, goals, the final whistle. */
    static void tick(ServerLevel level) {
        if (MATCHES.isEmpty()) return;
        for (Match m : new ArrayList<>(MATCHES.values())) {
            if (!m.dim.equals(level.dimension())) continue;
            try {
                step(level, m);
            } catch (RuntimeException e) {
                end(level, m, "a muddle");
                throw e;
            }
        }
    }

    static void step(ServerLevel level, Match m) {
        long now = level.getGameTime(), t = Math.floorMod(level.getDayTime(), 24000L);
        if (Villages.get(m.village) == null) { end(level, m, "the town is gone"); return; }
        if (Raids.underAlarm(m.village)) { end(level, m, "the bell rang"); return; }
        if (Weather.stormy(level)) { end(level, m, "a thunderstorm"); return; }
        if (t >= CLOSE && m.tour == null || t >= CLOSE + 500L) { end(level, m, m.stage == PLAYING ? null : "it grew too late"); return; }
        if (m.stage == GATHERING) {
            int[] on = { 0, 0 };
            boolean all = true;
            for (Side s : new Side[]{ m.home, m.away }) {
                int i = 0;
                for (UUID u : s.players) {
                    net.minecraft.world.entity.LivingEntity f = FootballPlay.body(level, u);
                    if (f != null && FootballPlay.onField(m, f.position())) on[s == m.home ? 0 : 1]++;
                    if (f == null || f instanceof VillageFolkEntity && f.position().distanceToSqr(startSpot(m, s, i)) > 6.0) all = false;
                    i++;
                }
            }
            boolean waited = now - m.gatherFrom >= GATHER;
            if (all || waited) {
                if (on[0] >= 1 && on[1] >= 1 && on[0] + on[1] >= 2 * LEAST - 1) kickOff(level, m);
                else end(level, m, "too few came out to play");
            }
            return;
        }
        Entity ball = ball(level, m);
        if (ball == null) {
            if (m.keeperHolding == null && ++m.missing > 40) end(level, m, "the ball was lost");
            return;
        }
        m.missing = 0;
        if (now >= m.endAt) { end(level, m, null); return; }
        FootballPlay.step(level, m, ball, now);
    }

    /**
     * What the referee makes of the ball here: +1 a goal at the back end (wholly over the goal line between the posts
     * and under the bar), -1 a goal at the front end, 2 out of play over a line, 0 in play. (The cage's own: the tests.)
     */
    public static int judge(Ledger.Building pitch, Vec3 ball) {
        return judge(Ground.of(pitch), ball);
    }

    /**
     * [sports6] As above, on either pitch: wholly over a line is out. (In the cage the boards stand on the lines, so a ball
     * is only ever out there over the boards: off them it stays in play.)
     */
    public static int judge(Ground g, Vec3 ball) {
        double[] uw = Pitch.local(g.b, ball);
        double u = uw[0], w = uw[1], h = ball.y - g.b.anchor().getY();
        double over = g.halfLong + 0.5 + FootballEntity.RADIUS;
        if (Math.abs(w) > over) {
            if (Math.abs(u) < g.mouth && h < g.bar && Math.abs(w) < g.halfLong + 2.6) return w > 0 ? 1 : -1;
            return 2;
        }
        if (Math.abs(u) > g.halfWide + 0.5 + FootballEntity.RADIUS) return 2;
        if (h < -1.5 || h > (g.boards ? 3.5 : 8)) return 2;
        return 0;
    }

    /** The ball set down on the field, still. */
    static void place(Match m, Entity ball, double u, double w) {
        Vec3 p = Pitch.point(m.pitch, u, w);
        ball.moveTo(p.x, p.y + 0.1, p.z);
        ball.setDeltaMovement(Vec3.ZERO);
        ball.hasImpulse = true;
    }

    /** The kick-off: the ball on the centre spot, the home side to play it. */
    static void kickOff(ServerLevel level, Match m) {
        long now = level.getGameTime();
        Vec3 c = Pitch.point(m.pitch, 0, 0);
        FootballEntity lying = m.adopted != null && level.getEntity(m.adopted) instanceof FootballEntity f0 && f0.isAlive() && !f0.held() ? f0 : null;
        if (lying != null) {
            // [sportfix] The ball that was lying on the pitch, put on the centre spot: now the town's.
            lying.removeTag(SportVenues.KIT_BALL);
            lying.setTown(m.village);
            lying.moveTo(c.x, c.y + 0.1, c.z);
            lying.setDeltaMovement(Vec3.ZERO);
            lying.addTag(Sport.BALL);
            m.ball = lying.getUUID();
        } else if (Kickabout.isFootball(m.ballStack)) {
            // [leisure] The town's leather football: a real ball on the centre spot, the town's (it goes home by itself if a
            // match is ever left without its whistle).
            FootballEntity fb = FootballEntity.setDown(level, c.x, c.y + 0.1, c.z, m.ballStack.copy(), m.village);
            if (fb == null) {
                end(level, m, "the ball would not go down");
                return;
            }
            fb.addTag(Sport.BALL);
            m.ball = fb.getUUID();
        } else {
            ItemEntity ball = new ItemEntity(level, c.x, c.y + 0.1, c.z, m.ballStack.copy(), 0, 0, 0);
            ball.setNeverPickUp();
            ball.setUnlimitedLifetime();
            ball.addTag(Sport.BALL);
            // Spoken for (Sweepers.playersOwn): nobody sweeps it up, or pockets it on an idle look round, mid-match.
            ball.setTarget(m.village);
            level.addFreshEntity(ball);
            m.ball = ball.getUUID();
        }
        m.stage = PLAYING;
        m.kickOff = now;
        m.endAt = now + (quick ? 600 : LENGTH);
        m.halfAt = m.kickOff + (m.endAt - m.kickOff) / 2;
        m.lastKick = now;
        FootballPlay.restart(level, m, FootballPlay.KICKOFF, m.home, 0, 0);
        level.playSound(null, BlockPos.containing(c), SoundEvents.NOTE_BLOCK_FLUTE.value(), SoundSource.NEUTRAL, 1.0F, 1.6F);
        VillageFolkEntity f = live(level, m.home.players.isEmpty() ? null : m.home.players.get(0));
        if (f != null) FolkTalk.speak(f, FolkTalk.pick(level.getRandom(), "Kick-off!", "Here we go!", "Off we go, then!", "Right. Let's have them.",
            "Heads up, everybody.", "Keep it on the floor, lads."));
    }

    /** Words said, no more than one line every ten seconds a folk. */
    static void say(ServerLevel level, Match m, VillageFolkEntity f, String text) {
        long now = level.getGameTime();
        if (now - m.spoke.getOrDefault(f.getUUID(), -1000L) < 200) return;
        m.spoke.put(f.getUUID(), now);
        FolkTalk.speak(f, text);
    }

    /** The final whistle (reason null), or the match stopped (why): the ball back in the stores, the result told. */
    static void end(ServerLevel level, Match m, @Nullable String why) {
        if (MATCHES.remove(m.village) == null) return;
        for (Side s : new Side[]{ m.home, m.away }) {
            for (UUID u : s.players) {
                PLAYERS.remove(u, m);
                VillageFolkEntity f = live(level, u);
                SportTeams.undress(f);                                       // [sports6] its own clothes again
                if (f != null) SportHands.handBack(f);                       // [sportfix] its tool and its hat back
            }
        }
        FootballPlay.finish(level, m);                                        // [sports6] the bar down, the referee home
        Villages.Village v = Villages.get(m.village);
        long day = level.getDayTime() / 24000L;
        Entity ball = ball(level, m);
        if (ball != null) {
            ItemStack back = stackOf(ball).copy();
            ball.discard();
            if (v != null && !back.isEmpty()) Crafts.store(level, v, back);
        } else if (m.stage == GATHERING && v != null && !(m.adopted != null && level.getEntity(m.adopted) instanceof FootballEntity f0 && f0.isAlive())) {
            Crafts.store(level, v, m.ballStack);                            // never kicked: still in hand, back it goes
        }
        if (v == null) return;
        boolean played = m.stage == PLAYING && (why == null || level.getGameTime() - m.kickOff >= (quick ? 300 : LENGTH / 2));
        String result = resultLine(m);
        if (!played) {
            String line = "the football on the pitch was called off" + (why == null ? "" : ": " + why);
            if (m.tour == null) Villages.tell(m.village, day, line);
            if (m.tour != null) Friendlies.calledOff(level, m.tour, why == null ? "the match never got going" : why);
            LAST.put(m.village, line);
            return;
        }
        String full = result + (why == null ? "" : " (stopped early: " + why + ")");
        LAST.put(m.village, full);
        Pastimes.news(m.village, day, "football:" + full);             // [leisure] the gazette's "Home and play"
        if (m.tour != null) {
            Friendlies.over(level, m.tour, m.home.goals, m.away.goals, full);
        } else {
            Villages.tell(m.village, day, full);
            League.played(level, v, day, m.home.name, m.away.name, m.home.goals, m.away.goals, m.league);
        }
        // [sports6] Each team's record, each player's hand at the game and its spirits.
        for (Side s : new Side[]{ m.home, m.away }) {
            Side o = m.other(s);
            SportTeams.Team t = s.team != null ? s.team : m.tour == null && m.league ? SportTeams.townTeam(m.village, s.name) : null;
            SportTeams.result(t, s.goals, o.goals, "Day " + day + ": " + s.goals + "-" + o.goals + " against " + o.name);
            for (UUID u : s.players) {
                SportSkills.played(u, day, s.goals, o.goals);
                SportSkills.gain(u, SportSkills.FOOTBALL, 6);
            }
        }
        // The players' own memories of it.
        for (Side s : new Side[]{ m.home, m.away }) {
            Side other = s == m.home ? m.away : m.home;
            String how = s.goals > other.goals ? "we beat " + other.name + " at football, " + s.goals + "-" + other.goals
                : s.goals < other.goals ? other.name + " beat us at football, " + other.goals + "-" + s.goals
                : "we drew with " + other.name + " at football, " + s.goals + " all";
            for (UUID u : s.players) {
                VillageFolkEntity f = live(level, u);
                if (f == null) continue;
                f.persona().remember(day, how, s.goals > other.goals ? 3 : 2);
                if (s.goals > other.goals && level.getRandom().nextInt(2) == 0) FolkTalk.speak(f, FolkTalk.pick(level.getRandom(),
                    "We won! We won!", "Get in! Champions!", "Good game, all."));
            }
        }
    }

    /** "the North End beat the South End 3-1 on the football pitch (Bramble 2, Holt)" */
    static String resultLine(Match m) {
        Side h = m.home, a = m.away;
        String where = m.tour != null ? "" : " on the football pitch";
        String line = h.goals > a.goals ? h.name + " beat " + a.name + " " + h.goals + "-" + a.goals + where
            : a.goals > h.goals ? a.name + " beat " + h.name + " " + a.goals + "-" + h.goals + where
            : h.name + " and " + a.name + " drew " + h.goals + "-" + a.goals + where;
        List<String> goals = new ArrayList<>();
        for (Side s : new Side[]{ h, a }) goals.addAll(tally(s.scorers));
        return goals.isEmpty() ? line : line + " (" + String.join(", ", goals) + ")";
    }

    /** "Bramble 2", "Holt" */
    static List<String> tally(List<String> scorers) {
        Map<String, Integer> n = new LinkedHashMap<>();
        for (String s : scorers) n.merge(s, 1, Integer::sum);
        List<String> out = new ArrayList<>();
        for (Map.Entry<String, Integer> e : n.entrySet()) out.add(e.getValue() > 1 ? e.getKey() + " " + e.getValue() : e.getKey());
        return out;
    }

    // ------------------------------------------------------------------ the players and the crowd: each folk's own look

    /**
     * A folk in a match: to its place, at the ball, in goal; or, off on its rest day with a match on in its
     * town, to the side of the pitch to watch. True while it is about either (its own day waits).
     */
    static boolean hold(VillageFolkEntity f, ServerLevel level) {
        Match m = PLAYERS.get(f.getUUID());
        if (m != null) {
            if (!m.dim.equals(level.dimension())) return false;
            play(f, level, m);
            return true;
        }
        UUID village = f.ownerId();
        m = village == null ? null : MATCHES.get(village);
        if (m == null || !m.dim.equals(level.dimension())) return false;
        Boolean w = m.watching.get(f.getUUID());
        if (w == null) {
            w = watches(f, level, m);
            m.watching.put(f.getUUID(), w);
        }
        if (!w || f.isSleeping() || f.getTarget() != null || Sport.busyElsewhere(f, "football")) return false;
        watch(f, level, m);
        return true;
    }

    /** Does this folk come and watch: off on its rest day, kin to a player, a child, or with nobody to walk out with. */
    static boolean watches(VillageFolkEntity f, ServerLevel level, Match m) {
        if (!f.isAlive() || f.isShowcase() || f.isHired() || f.trip() != null || f.expedition() != null) return false;
        if (f.stationTask() == StationTask.GUARD && !f.isBaby()) return false;
        UUID village = f.ownerId();
        if (village == null || RestDay.now(village, level.getDayTime()) == null) return false;
        if (f.distanceToSqr(Pitch.point(m.pitch, 0, 0)) > 96.0 * 96.0) return false;
        if (f.isBaby()) return true;
        for (Side s : new Side[]{ m.home, m.away }) {
            for (UUID u : s.players) {
                VillageFolkEntity p = live(level, u);
                if (p == null) continue;
                if (u.equals(f.life().partner()) || f.parentIds().contains(u) || p.parentIds().contains(f.getUUID())) return true;
            }
        }
        return RestDay.sweetheart(f, level) == null;
    }

    /** Whose side a folk in the crowd is on: its own end's, if it is playing, else its kin's, else the home side. */
    static String cheersFor(VillageFolkEntity f, Match m) {
        String end = teamOf(f);
        if (end != null && (end.equals(m.home.name) || end.equals(m.away.name))) return end;
        if (f.ownerId() != null && m.away.town.equals(f.ownerId()) && !m.home.town.equals(m.away.town)) return m.away.name;
        for (Side s : new Side[]{ m.home, m.away }) {
            for (UUID u : s.players) if (u.equals(f.life().partner()) || f.parentIds().contains(u)) return s.name;
        }
        return m.home.name;
    }

    /** Where a player stands at the kick-off: in its own half, in its place in the formation; the keeper on its goal line. */
    static Vec3 startSpot(Match m, Side s, int i) {
        return FootballPlay.startSpot(m, s, i);
    }

    static void play(VillageFolkEntity f, ServerLevel level, Match m) {
        FootballPlay.player(f, level, m);
    }

    static void watch(VillageFolkEntity f, ServerLevel level, Match m) {
        f.hobbyNow = "watching the football match";
        f.lastLeisureTick = f.tickCount;
        int h = f.getUUID().hashCode();
        Ground g = m.ground;
        double u = (Math.floorMod(h, 2) == 0 ? -1 : 1) * (g.halfWide + (g.boards ? 1.0 : 2.5));
        double w = Math.floorMod(h >> 3, 2 * g.halfLong - 1) - (g.halfLong - 1);
        Vec3 spot = Pitch.point(m.pitch, u, w);
        long now = level.getGameTime();
        if (f.position().distanceToSqr(spot.x, f.getY(), spot.z) > 2.0) {
            if (f.getNavigation().isDone() || now - m.pathAt.getOrDefault(f.getUUID(), -1000L) > 100) {
                f.getNavigation().moveTo(spot.x, spot.y, spot.z, 0.9);
                m.pathAt.put(f.getUUID(), now);
            }
            return;
        }
        f.getNavigation().stop();
        Entity ball = ball(level, m);
        if (ball != null) f.getLookControl().setLookAt(ball, 30.0F, 30.0F);
        if (m.stage == PLAYING && level.getRandom().nextInt(700) == 0) {
            String side = cheersFor(f, m);
            say(level, m, f, f.isBaby() ? FolkTalk.pick(level.getRandom(), "Go on! Go on!", "Kick it!", "Yay!", "Shoot! Shoot!", "Run!", "I can see my dad!")
                : FolkTalk.pick(level.getRandom(), "Come on, " + side + "!", "Get stuck in!", "Oh, so close!", "Ref!", "Shoot!",
                    "My grandmother could have had that.", "Pass it, for goodness' sake.", "Is the referee watching the same game?",
                    "Keep your shape!", "Off the floor, " + side + "!"));
        }
    }

    // ------------------------------------------------------------------ where the player sees it

    /** The match on now, in a line (the board), or null. */
    @Nullable
    static String now(UUID village) {
        Match m = MATCHES.get(village);
        if (m == null) return null;
        return m.stage == GATHERING ? "football on the pitch: " + m.home.name + " against " + m.away.name + ", the sides coming out"
            : "football on the pitch: " + m.score();
    }

    // ------------------------------------------------------------------ tests

    /** Tests: a match begun now on the town's pitch between these two sides (null if the stores have no ball). */
    @Nullable
    public static String startForTests(ServerLevel level, Villages.Village v, List<VillageFolkEntity> home, String homeName,
                                       List<VillageFolkEntity> away, String awayName, boolean league) {
        Ledger.Building pitch = Pitch.of(v.id());
        if (pitch == null) return null;
        Side h = new Side(homeName, v.id()), a = new Side(awayName, v.id());
        for (VillageFolkEntity f : home) h.players.add(f.getUUID());
        for (VillageFolkEntity f : away) a.players.add(f.getUUID());
        Match m = start(level, v, pitch, h, a, league, null);
        return m == null ? null : m.home.name + " v " + m.away.name;
    }

    /** Tests: the rest day's fixture, as the programme makes it. */
    @Nullable
    public static String fixtureForTests(ServerLevel level, Villages.Village v, long day) {
        DAY.remove(v.id());
        return fixture(level, v, day);
    }

    /** Tests: kick off now, whoever is out (true once the match is under way, now or already). */
    public static boolean kickOffForTests(ServerLevel level, UUID village) {
        Match m = MATCHES.get(village);
        if (m == null) return false;
        if (m.stage == GATHERING) kickOff(level, m);
        return m.stage == PLAYING;
    }

    /** Tests: the match's ball if it is a slime ball or leather lying on the grass (null for the leather football). */
    @Nullable
    public static ItemEntity ballForTests(ServerLevel level, UUID village) {
        Match m = MATCHES.get(village);
        return m != null && ball(level, m) instanceof ItemEntity e ? e : null;
    }

    /** Tests: [leisure] the match's ball, whatever it is (the leather football, or a slime ball). */
    @Nullable
    public static Entity ballEntityForTests(ServerLevel level, UUID village) {
        Match m = MATCHES.get(village);
        return m == null ? null : ball(level, m);
    }

    /** Tests: {home goals, away goals, kicks}, or null with no match. */
    @Nullable
    public static int[] scoreForTests(UUID village) {
        Match m = MATCHES.get(village);
        return m == null ? null : new int[]{ m.home.goals, m.away.goals, m.kicks };
    }

    /** Tests: [sports6] a match begun now on this pitch (the cage or the full-size) between these sides. */
    @Nullable
    public static String startOnForTests(ServerLevel level, Villages.Village v, Ledger.Building pitch, List<VillageFolkEntity> home, String homeName,
                                         List<VillageFolkEntity> away, String awayName) {
        Side h = new Side(homeName, v.id()), a = new Side(awayName, v.id());
        for (VillageFolkEntity f : home) h.players.add(f.getUUID());
        for (VillageFolkEntity f : away) a.players.add(f.getUUID());
        Match m = start(level, v, pitch, h, a, true, null);
        return m == null ? null : m.home.name + " v " + m.away.name;
    }

    /** Tests: [sports6] {kicks, passes, shots, saves, tackles, fouls, corners, offsides, kick-offs, throw-ins, goal kicks, free kicks,
     *  penalties, half}, or null with no match. */
    @Nullable
    public static int[] statsForTests(UUID village) {
        Match m = MATCHES.get(village);
        if (m == null) return null;
        return new int[]{ m.kicks, m.passes, m.shots, m.saves, m.tackles, m.fouls, m.corners, m.offsides, m.restarts[FootballPlay.KICKOFF],
            m.restarts[FootballPlay.THROW_IN], m.restarts[FootballPlay.GOAL_KICK], m.restarts[FootballPlay.FREE_KICK], m.restarts[FootballPlay.PENALTY], m.half };
    }

    /** Tests: [sports6] the play's phase in a word ("play", "corner"...), or null. */
    @Nullable
    public static String phaseForTests(UUID village) {
        Match m = MATCHES.get(village);
        return m == null ? null : m.stage == GATHERING ? "gathering" : FootballPlay.phaseWord(m);
    }

    /** Tests: [sports6] who is to take the restart, how far off its spot, and what it is about. */
    @Nullable
    public static String takerForTests(ServerLevel level, UUID village) {
        Match m = MATCHES.get(village);
        if (m == null || m.stage == GATHERING) return null;
        net.minecraft.world.entity.LivingEntity t = FootballPlay.body(level, m.taker);
        if (t == null) return "nobody";
        Vec3 spot = FootballPlay.at(m, m.restartU, m.restartW);
        String doing = t instanceof VillageFolkEntity f ? f.hobbyNow + "; nav done " + f.getNavigation().isDone() + "; target " + f.getTarget()
            + "; act " + FolkAction.now(f) + "; held " + PLAYERS.containsKey(f.getUUID()) : "a player";
        return t.getName().getString() + " " + String.format(java.util.Locale.ROOT, "%.2f", FootballPlay.flat(t.position(), spot)) + " off the spot, "
            + (level.getGameTime() - m.phaseAt) + " ticks; " + doing;
    }

    /** Tests: the referee looks at the ball now. */
    public static void refereeForTests(ServerLevel level, UUID village) {
        Match m = MATCHES.get(village);
        if (m != null) step(level, m);
    }

    /** Tests: the final whistle now. */
    public static void endForTests(ServerLevel level, UUID village) {
        Match m = MATCHES.get(village);
        if (m != null) end(level, m, null);
    }

    /** Tests: the last match's result, as told. */
    @Nullable
    public static String lastForTests(UUID village) {
        return LAST.get(village);
    }
}
