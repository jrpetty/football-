package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.block.HoopBlock;
import com.jrpetty.mcassistant.item.SportsItems;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.BossEvent;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [sports6] Basketball on the town's court (SportVenues.court: a hard floor, the lines, a hoop at each end). A pick-up game
 * most evenings after work and late on the morning of the rest day, two to five a side out of whoever is off and fit, in
 * their colours; and any team's match against another (SportTeams).
 *
 * <p><b>The play.</b> A jump ball at the middle to start. The one with the ball dribbles it (the ball down to the floor and
 * back to its hand, BasketballEntity.carried, in time with its arm: the BOUNCE act) up to the top of the arc and works it
 * round; its side spreads into a set (the wings, a corner, the low post, a cut through the key now and then: SET); the other
 * side guards man for man, goal-side, tight on the ball and sagging off the far side. Worked and open in range it takes a
 * jump shot (the arc solved for the rim, BallPhysics, off by its hand at the game); through a gap it drives for a lay-up, and
 * one who is good enough dunks it; pressed and with a man free it passes (a chest pass). A shot can be blocked, a dribble stolen; a miss off
 * the rim or the board is anybody's (the rebound). A basket is two, three from beyond the arc; after it the other side takes
 * it in from under its own hoop. A foul (now and then a steal that is a slap at the arm) is two free throws. Twenty-four
 * seconds to shoot (the shot clock, running on through the passes), or the ball goes over.
 */
public final class Basketball {

    private Basketball() {}

    public static final int HALF_WIDE = 4, HALF_LONG = 8;
    /** The arc: shots from further than this from the hoop are threes. */
    public static final double THREE = 4.5;
    /** [sportfix] Four minutes a game (two in quick tests' terms: QUICK), the ball worked for a shot as a side would. */
    static final int LENGTH = 4800, QUICK = 1800, SHOT_CLOCK = 360, MOST = 5, LEAST = 2;
    /**
     * [sportfix] The pace of a possession: a look at the game with the ball every LOOK ticks (and none in the first CATCH
     * after it is caught), the ball brought up and worked round for WORK ticks before a jump shot is the first thought, a
     * drive at the rim lasting DRIVE. All six had been in one knot under a hoop, a lay-up every three seconds (10-8 in half a
     * minute): the ball-handler drove at the rim the moment it had the ball, and everybody ran at a loose ball.
     */
    static final int LOOK = 14, CATCH = 12, WORK = 60, DRIVE = 40;
    /**
     * [sportfix] The set the side with the ball spreads into, across the court (u) and along it toward the hoop it attacks (w,
     * the hoop at eight): the top of the arc, the two wings, a corner, the low post.
     */
    static final double[][] SET = { { 0, 2.6 }, { 3.5, 4.4 }, { -3.5, 4.4 }, { 3.5, 7.3 }, { -1.9, 6.4 } };
    static final int JUMP = 0, PLAY = 1, INBOUND = 2, FREE_THROW = 3;

    static final class Side {
        final String name;
        final List<UUID> players = new ArrayList<>();
        int attack, points, colour;
        @Nullable SportTeams.Team team;

        Side(String name, int colour) {
            this.name = name;
            this.colour = colour;
        }

        boolean has(UUID u) { return players.contains(u); }
    }

    static final class Game {
        final UUID village;
        final Ledger.Building court;
        final Side home, away;
        final long start;
        long endAt, phaseAt, possAt, lastShot;
        int phase = JUMP, throwsLeft;
        @Nullable UUID ball, handler, shooter, passTo;
        /** [sportfix] Who is driving at the rim and till when, and when the man with the ball got it. */
        @Nullable UUID driver;
        long driveUntil, caughtAt;
        /** [sportfix] The tests' tally of the ball-handler's looks: at the rim, clock, bringing up, driving, working, shot, drive,
         *  pass, held; then ticks in each phase (jump, play, inbound, free throws), and shot clocks run out. */
        final int[] looks = new int[15];
        @Nullable Side possSide, inbounds;
        final Map<UUID, Long> lastTry = new HashMap<>();
        final Map<UUID, Long> pathAt = new HashMap<>();
        /** [sportfix] Where each player was last told to go (the tests' and the books' look at the spacing). */
        final Map<UUID, Vec3> aims = new HashMap<>();
        int shots, baskets, threes, steals, blocks, rebounds, fouls, dunks, freeThrows, passes;
        /** When the last free throw left the hand (its basket is one point, whatever the play has gone on to). */
        long ftAt = -1, passAt = -1;
        @Nullable ServerBossEvent bar;
        final java.util.Set<UUID> barSeen = new java.util.HashSet<>();
        final Map<UUID, Long> spoke = new HashMap<>();

        Game(UUID village, Ledger.Building court, Side home, Side away, long start) {
            this.village = village;
            this.court = court;
            this.home = home;
            this.away = away;
            this.start = start;
        }

        @Nullable
        Side sideOf(UUID u) {
            return home.has(u) ? home : away.has(u) ? away : null;
        }

        Side other(Side s) { return s == home ? away : home; }

        String score() { return home.name + " " + home.points + ", " + away.name + " " + away.points; }
    }

    private static final Map<UUID, Game> GAMES = new ConcurrentHashMap<>();
    private static final Map<UUID, Game> PLAYERS = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> DAY = new ConcurrentHashMap<>();
    private static final Map<UUID, String> LAST = new ConcurrentHashMap<>();
    private static volatile boolean quick;

    public static void resetForTests() {
        GAMES.clear();
        PLAYERS.clear();
        DAY.clear();
        LAST.clear();
        quick = false;
    }

    public static void quickForTests(boolean on) {
        quick = on;
    }

    public static boolean on(@Nullable UUID village) {
        return village != null && GAMES.containsKey(village);
    }

    /** [sports6] Somewhere by the side of the court with a game on in this town, or null. */
    @Nullable
    static BlockPos courtside(@Nullable UUID village, net.minecraft.util.RandomSource r) {
        Game g = village == null ? null : GAMES.get(village);
        if (g == null) return null;
        return SportVenues.at(g.court.anchor(), g.court.facing(), (r.nextBoolean() ? -1 : 1) * (HALF_WIDE + 2), r.nextInt(2 * HALF_LONG - 1) - (HALF_LONG - 1));
    }

    static boolean busy(VillageFolkEntity f) {
        return PLAYERS.containsKey(f.getUUID());
    }

    static Collection<Game> games() {
        return GAMES.values();
    }

    // ------------------------------------------------------------------ the court's reckoning

    static Vec3 at(Game g, double u, double w) {
        return Pitch.point(g.court, u, w);
    }

    static double[] uw(Game g, Vec3 p) {
        return Pitch.local(g.court, p);
    }

    /** The middle of the rim a side attacks, and its hoop block. */
    @Nullable
    static Vec3 rim(ServerLevel level, Game g, int end) {
        BlockPos hoop = hoopAt(g.court, end);
        BlockState s = level.getBlockState(hoop);
        return s.getBlock() instanceof HoopBlock ? HoopBlock.rim(s, hoop) : null;
    }

    static BlockPos hoopAt(Ledger.Building court, int end) {
        return SportVenues.at(court.anchor(), court.facing(), 0, end * HALF_LONG).above(3);
    }

    /** The court's hoops both up (a court to play on)? */
    public static boolean ready(ServerLevel level, Ledger.Building court) {
        return Arrived.at(level, court.anchor()) && level.getBlockState(hoopAt(court, 1)).getBlock() instanceof HoopBlock
            && level.getBlockState(hoopAt(court, -1)).getBlock() instanceof HoopBlock;
    }

    /** A folk's handling of the ball (its chance, in a hundred, of keeping it from a snatch). */
    static int handling(VillageFolkEntity f) {
        return Mth.clamp(55 + SportSkills.level(f.getUUID(), SportSkills.BASKETBALL), 0, 95);
    }

    // ------------------------------------------------------------------ the programme

    /** The court's pick-up game, when it is time (Sport's programme): an evening after work, or the rest day's late morning. */
    static void fixture(ServerLevel level, Villages.Village v, long day, long t) {
        Ledger.Building court = SportVenues.court(v.id());
        if (court == null || GAMES.containsKey(v.id()) || DAY.getOrDefault(v.id(), -1L) >= day) return;
        boolean rest = RestDay.today(v.id(), day);
        boolean time = rest ? t >= 4800 && t < 6200 : t >= 9800 && t < 10800 && Math.floorMod(day, 2L) == 0;
        if (!time || !Land.areaLoaded(level, court.anchor(), 12) || !ready(level, court) || Weather.stormy(level) || level.isRaining()) return;
        DAY.put(v.id(), day);
        List<VillageFolkEntity> free = new ArrayList<>();
        Vec3 c = Pitch.point(court, 0, 0);
        for (AssistantEntity a : Villages.folkOf(v.id())) {
            if (!(a instanceof VillageFolkEntity f) || !Football.canPlay(f) || !rest && !f.offWorkNow() || Football.busy(f)) continue;
            if (f.distanceToSqr(c) > 96.0 * 96.0) continue;
            free.add(f);
        }
        if (free.size() < 2 * LEAST) return;
        List<VillageFolkEntity> picked = Football.pick(free, day * 3 + 1, 2 * Math.min(MOST, rest ? 5 : 3));
        Side home = new Side("the Hoops", 0xE07020), away = new Side("the Rims", 0x2050C0);
        for (int i = 0; i < picked.size(); i++) (i % 2 == 0 ? home : away).players.add(picked.get(i).getUUID());
        start(level, v, court, home, away);
    }

    /** A team's game against another, now (SportTeams.challenge). Why not, or null once it is on. */
    @Nullable
    static String teamMatch(ServerLevel level, Villages.Village v, SportTeams.Team a, SportTeams.Team b) {
        Ledger.Building court = SportVenues.court(v.id());
        if (court == null) return "The town has no basketball court yet.";
        if (GAMES.containsKey(v.id())) return "There's a game on the court already.";
        if (!ready(level, court)) return "The court's hoops aren't up yet.";
        Vec3 c = Pitch.point(court, 0, 0);
        Side home = new Side(a.name, a.colour), away = new Side(b.name, b.colour);
        home.team = a;
        away.team = b;
        for (LivingEntity e : SportTeams.starters(level, a, c, MOST)) home.players.add(e.getUUID());
        if (b.owner == null) {
            List<VillageFolkEntity> pool = new ArrayList<>();
            for (AssistantEntity x : Villages.folkOf(v.id())) {
                if (x instanceof VillageFolkEntity f && Football.canPlay(f) && b.name.equals(Football.teamOf(f)) && !home.has(f.getUUID())) pool.add(f);
            }
            for (VillageFolkEntity f : Football.pick(pool, level.getDayTime() / 24000L, Math.max(LEAST, Math.min(MOST, home.players.size())))) away.players.add(f.getUUID());
        } else {
            for (LivingEntity e : SportTeams.starters(level, b, c, MOST)) if (!home.has(e.getUUID())) away.players.add(e.getUUID());
        }
        if (home.players.isEmpty() || away.players.isEmpty()) return "One side can't raise a team.";
        return start(level, v, court, home, away) == null ? "No basketball in the stores." : null;
    }

    /** A game begun: the town's basketball out of the stores and up at the middle for the jump. Null with no ball. */
    @Nullable
    static Game start(ServerLevel level, Villages.Village v, Ledger.Building court, Side home, Side away) {
        // [sportfix] The ball lying on the court (its kit's) is the game's: not a second one out of the stores beside it.
        BasketballEntity lying = SportVenues.kitBall(level, BasketballEntity.class, SportVenues.box(court, HALF_WIDE + 2, HALF_LONG + 3));
        ItemStack stack = lying != null ? lying.getItem().copy() : Crafts.takeOne(level, v, st -> st.is(SportsItems.BASKETBALL.get()));
        if (stack.isEmpty()) {
            Villages.tell(v.id(), level.getDayTime() / 24000L, "no basketball today: not a basketball in the stores");
            return null;
        }
        long now = level.getGameTime();
        Game g = new Game(v.id(), court, home, away, now);
        home.attack = 1;
        away.attack = -1;
        Vec3 c = at(g, 0, 0);
        BasketballEntity ball;
        if (lying != null) {
            lying.removeTag(SportVenues.KIT_BALL);
            lying.setTown(v.id());
            lying.moveTo(c.x, c.y + 2.2, c.z);
            ball = lying;
        } else ball = BasketballEntity.setDown(level, c.x, c.y + 2.2, c.z, stack, v.id());
        if (ball == null) {
            Crafts.store(level, v, stack);
            return null;
        }
        g.ball = ball.getUUID();
        ball.strike(new Vec3(0, 0.32, 0), Vec3.ZERO, null);
        g.endAt = now + (quick ? QUICK : LENGTH);
        g.phaseAt = now;
        g.bar = new ServerBossEvent(Component.literal(home.name + " v " + away.name), BossEvent.BossBarColor.YELLOW, BossEvent.BossBarOverlay.PROGRESS);
        GAMES.put(v.id(), g);
        for (Side s : new Side[]{ home, away }) {
            for (UUID u : s.players) {
                PLAYERS.put(u, g);
                VillageFolkEntity f = Football.live(level, u);
                if (f == null) continue;
                f.clearQueue();
                f.getNavigation().stop();
                SportTeams.dress(f, s.colour, s.players.indexOf(u) + 4);
                SportHands.putBy(f, true);                                   // [sportfix] its tool put by, its hat off: the ball in its hands
            }
        }
        level.playSound(null, BlockPos.containing(c), SoundEvents.NOTE_BLOCK_FLUTE.value(), SoundSource.NEUTRAL, 1.0F, 1.7F);
        return g;
    }

    @Nullable
    static BasketballEntity ball(ServerLevel level, Game g) {
        return g.ball != null && level.getEntity(g.ball) instanceof BasketballEntity b && b.isAlive() ? b : null;
    }

    // ------------------------------------------------------------------ every tick

    static void tick(ServerLevel level) {
        if (GAMES.isEmpty()) return;
        for (Game g : new ArrayList<>(GAMES.values())) {
            if (!Arrived.at(level, g.court.anchor())) {
                // [sportfix] Its time up even with the court out of sight: never a game that holds its players for ever.
                if (level.getGameTime() >= g.endAt) end(level, g, "nobody was near to see it out");
                continue;
            }
            try {
                step(level, g);
            } catch (RuntimeException e) {
                end(level, g, "a muddle");
                throw e;
            }
        }
    }

    static void step(ServerLevel level, Game g) {
        long now = level.getGameTime();
        if (Villages.get(g.village) == null) { end(level, g, "the town is gone"); return; }
        if (Raids.underAlarm(g.village) || Weather.stormy(level)) { end(level, g, "stopped"); return; }
        BasketballEntity ball = ball(level, g);
        if (ball == null) { end(level, g, "the ball was lost"); return; }
        ball.inUse(now);
        if (now >= g.endAt) { end(level, g, null); return; }
        if (now % 10 == 0) bar(level, g, now);
        g.looks[9 + Math.min(3, g.phase)]++;
        Entity holder = ball.holder();
        if (holder != null) {
            if (!holder.getUUID().equals(g.handler)) {
                g.handler = holder.getUUID();
                Side was = g.possSide;
                g.possSide = g.sideOf(g.handler);
                if (g.possSide != was) g.possAt = now;                       // [sportfix] the shot clock runs on through a pass
                g.caughtAt = now;
            }
        } else if (g.handler != null && ball.lastKicker() != null && !ball.lastKicker().equals(g.handler)) {
            g.handler = null;
        }
        // Out over a line: the other side takes it in from the sideline.
        double[] b = uw(g, ball.position());
        if (holder == null && (Math.abs(b[0]) > HALF_WIDE + 1.2 || Math.abs(b[1]) > HALF_LONG + 1.5 || ball.getY() < g.court.anchor().getY() - 2)) {
            Side last = ball.lastKicker() == null ? null : g.sideOf(ball.lastKicker());
            inbound(level, g, ball, last == null ? g.home : g.other(last), Mth.clamp(b[0], -HALF_WIDE, HALF_WIDE), Mth.clamp(b[1], -HALF_LONG + 1, HALF_LONG - 1));
            return;
        }
        // Lodged up out of anybody's reach (sat on the board's top, on the post): a held ball, the other side's from the line.
        if (holder == null && ball.resting() && ball.getY() - g.court.anchor().getY() > 2.0) {
            Side last = ball.lastKicker() == null ? null : g.sideOf(ball.lastKicker());
            whistle(level, g);
            inbound(level, g, ball, last == null ? g.home : g.other(last), Mth.clamp(b[0], -HALF_WIDE, HALF_WIDE), Mth.clamp(b[1], -HALF_LONG + 1, HALF_LONG - 1));
            return;
        }
        switch (g.phase) {
            case JUMP -> {
                if (holder != null || now - g.phaseAt > 200) g.phase = PLAY;
                loose(level, g, ball, now);
            }
            case INBOUND -> {
                if (holder != null && g.inbounds != null && g.inbounds.has(holder.getUUID()) && now - g.phaseAt > 20 && holder instanceof VillageFolkEntity f) {
                    if (!pass(level, g, ball, f, g.inbounds, now)) g.phase = PLAY;
                    g.phase = PLAY;
                } else if (holder == null) {
                    loose(level, g, ball, now);
                    if (now - g.phaseAt > 120) g.phase = PLAY;
                }
            }
            case FREE_THROW -> freeThrows(level, g, ball, now);
            default -> {
                if (holder == null) loose(level, g, ball, now);
                else if (holder instanceof VillageFolkEntity f) handle(level, g, ball, f, now);
                defence(level, g, ball, now);
                if (holder != null && g.possSide != null && now - g.possAt > SHOT_CLOCK) {
                    g.looks[13]++;
                    whistle(level, g);
                    inbound(level, g, ball, g.other(g.possSide), 0, 0);
                }
            }
        }
    }

    /**
     * A loose ball (a rebound, a tip, a pass in the air): the man it was passed to takes it if it reaches him (a defender
     * nearer the ball now and then cuts it out); else whoever is nearest it, of either side, within reach and low enough.
     */
    static void loose(ServerLevel level, Game g, BasketballEntity ball, long now) {
        if (now - ball.lastKickAt() < 6) return;
        Vec3 bc = ball.centre();
        VillageFolkEntity best = null, meant = null;
        double bd = 0.9 * 0.9, md = 0;
        for (Side s : new Side[]{ g.home, g.away }) {
            for (UUID u : s.players) {
                VillageFolkEntity f = Football.live(level, u);
                if (f == null) continue;
                double dx = f.getX() - bc.x, dz = f.getZ() - bc.z, h = bc.y - f.getY(), d2 = dx * dx + dz * dz;
                if (d2 >= 0.9 * 0.9 || h >= 2.6 || h <= -0.5) continue;
                if (u.equals(g.passTo) && ball.shotAt() == g.passAt) { meant = f; md = d2; }   // the pass still in the air
                if (d2 < bd) { bd = d2; best = f; }
            }
        }
        VillageFolkEntity f = meant != null && (best == meant || bd > md * 0.5 || level.getRandom().nextInt(4) != 0) ? meant : best;
        if (f == null) return;
        Side s = g.sideOf(f.getUUID());
        if (bc.y - f.getY() > 1.6) f.getJumpControl().jump();
        ball.hold(f);
        if (ball.shotAt() == g.lastShot && now - g.lastShot < 80) {        // off a shot (not a pass gone astray)
            g.rebounds++;
            SportSkills.gain(f, SportSkills.BASKETBALL, 1);
        }
        g.passTo = null;
        g.handler = f.getUUID();
        if (g.possSide != s) g.possAt = now;                              // [sportfix] a new possession only if it changed hands
        g.possSide = s;
        g.caughtAt = now;
    }

    /**
     * The one with the ball, a look every LOOK ticks: up the court first (a pass ahead now and then); worked round the top and
     * the wings for a while, the ball moved on; then, open in range, the jump shot; close and guarded, a shot over the hand
     * now and then; a gap to the rim, a drive and the lay-up (or a dunk); else the ball moved on to a man more open. The
     * shot clock running down, it shoots. (A possession of some seconds, as a side plays it: not a lay-up every three.)
     */
    static void handle(ServerLevel level, Game g, BasketballEntity ball, VillageFolkEntity f, long now) {
        Side s = g.sideOf(f.getUUID());
        if (s == null) return;
        if (BasketballEntity.moving(f)) FolkAction.keep(f, FolkAction.Act.BOUNCE, 6);
        // [sportfix] A look at the game every LOOK ticks, none in the first moments after the catch.
        if (now - g.lastTry.getOrDefault(f.getUUID(), -1000L) < LOOK || now - g.caughtAt < CATCH) return;
        g.lastTry.put(f.getUUID(), now);
        Vec3 rim = rim(level, g, s.attack);
        if (rim == null) return;
        RandomSource r = level.getRandom();
        double d = Math.hypot(rim.x - f.getX(), rim.z - f.getZ());
        int[] k = g.looks;
        double press = nearestOpponent(level, g, s, f.position());
        int lvl = SportSkills.level(f.getUUID(), SportSkills.BASKETBALL);
        long worked = now - g.possAt;
        boolean clock = worked > SHOT_CLOCK - 70;
        boolean driving = f.getUUID().equals(g.driver) && now < g.driveUntil;
        boolean back = uw(g, f.position())[1] * s.attack < 0.5;           // still in its own half: bringing it up
        int roll = r.nextInt(100);
        if (d < 2.4 && (driving || press > 1.0 || roll < 35)) {           // at the rim: the lay-up (a floater off the far side of it)
            k[0]++;
            g.driver = null;
            if (lvl >= 25 && d < 1.7 && r.nextInt(3) == 0) dunk(level, g, ball, f, s, rim, now);
            else layup(level, g, ball, f, s, rim, now, press);
            return;
        }
        if (clock) {                                                      // the shot clock running down: up with it
            k[1]++;
            if (d < 7.5 || !pass(level, g, ball, f, s, now)) shoot(level, g, ball, f, s, rim, now, press);
            return;
        }
        if (back) {                                                       // up the court: a pass ahead now and then
            k[2]++;
            if (roll < 8) pass(level, g, ball, f, s, now);
            return;
        }
        if (driving) { k[3]++; return; }                                  // on its way in to the rim
        if (worked < WORK) {                                              // worked round the top and the wings first
            k[4]++;
            if (roll < 28) pass(level, g, ball, f, s, now);
            return;
        }
        // [sportfix] In range, a shot as often as the defence allows: open, more; a hand in the face, less (no hard line, or a
        // man marked at arm's length never shot at all and the sides passed it about till the clock ran out).
        // A drive at the rim: often through a gap, now and then at the man in the way all the same (the lay-up is the easy
        // basket; a novice makes few jump shots).
        int shot = d < 6.2 ? shotChance(d, press) : 0;
        if (roll < shot) { k[5]++; shoot(level, g, ball, f, s, rim, now, press); }
        else if (roll < shot + (laneOpen(level, g, s, f, rim) ? 26 : 10)) {
            k[6]++;
            g.driver = f.getUUID();
            g.driveUntil = now + DRIVE;
        } else if (roll < 60) { k[7]++; pass(level, g, ball, f, s, now); }
        else k[8]++;
    }

    /** [sportfix] In a hundred, a jump shot taken at a look: from inside the arc more than beyond it; open, more; tight, less. */
    static int shotChance(double d, double press) {
        int base = d > THREE ? 9 : 15;
        return press > 1.5 ? base * 17 / 10 : press < 0.9 ? base / 2 : base;
    }

    /** [sportfix] Nobody of the other side in the way to the rim (within a body of the line, short of the hoop)? */
    static boolean laneOpen(ServerLevel level, Game g, Side s, VillageFolkEntity f, Vec3 rim) {
        Vec3 a = new Vec3(f.getX(), 0, f.getZ()), b = new Vec3(rim.x, 0, rim.z), ab = b.subtract(a);
        double len = ab.length();
        if (len < 1.0E-3) return true;
        for (UUID u : g.other(s).players) {
            LivingEntity e = FootballPlay.body(level, u);
            if (e == null) continue;
            Vec3 p = new Vec3(e.getX(), 0, e.getZ()).subtract(a);
            double along = p.dot(ab) / len;
            if (along < 0 || along > len) continue;
            if (p.subtract(ab.scale(along / len)).length() < 1.1) return false;
        }
        return true;
    }

    /** How much a defender's hand puts a shooter off: a hand in the face, half as much again; close by, a quarter. */
    static double contested(double press) {
        return press < 0.8 ? 1.6 : press < 1.2 ? 1.25 : 1.0;
    }

    static double nearestOpponent(ServerLevel level, Game g, Side s, Vec3 at) {
        double best = 99;
        for (UUID u : g.other(s).players) {
            LivingEntity e = FootballPlay.body(level, u);
            if (e != null) best = Math.min(best, Math.hypot(e.getX() - at.x, e.getZ() - at.z));
        }
        return best;
    }

    /** A jump shot: up off the floor, the ball let go at the top on the arc solved for the rim; maybe blocked. */
    static void shoot(ServerLevel level, Game g, BasketballEntity ball, VillageFolkEntity f, Side s, Vec3 rim, long now, double press) {
        FolkAction.play(f, FolkAction.Act.JUMP_SHOT, 22);
        f.getJumpControl().jump();
        f.getLookControl().setLookAt(rim);
        double error = SportSkills.spread(f, SportSkills.BASKETBALL) * contested(press);
        ball.setPos(f.getX(), f.getY() + 2.15 - BallPhysicsRadius(), f.getZ());
        if (blocked(level, g, ball, f, s, now)) return;
        ball.folkShoot(f, rim, error);
        g.shots++;
        g.shooter = f.getUUID();
        g.lastShot = now;
        g.handler = null;
        if (level.getRandom().nextInt(5) == 0) say(level, g, f, FolkTalk.pick(level.getRandom(), "Bang!", "Cash!", "Watch this.", "From downtown!",
            "Nothing but net.", "Count it."));
    }

    static double BallPhysicsRadius() {
        return com.jrpetty.mcassistant.sport.BallPhysics.BASKETBALL.radius;
    }

    /** A lay-up: in under the rim, off one foot, laid up soft off the board. */
    static void layup(ServerLevel level, Game g, BasketballEntity ball, VillageFolkEntity f, Side s, Vec3 rim, long now, double press) {
        FolkAction.play(f, FolkAction.Act.LAYUP, 20);
        f.getJumpControl().jump();
        // Off one foot a stride out in front of the rim (never from under it: the ball would meet the rim from below), the
        // ball up at the top of the reach and laid in soft.
        Vec3 out = at(g, 0, 0).subtract(rim), side = new Vec3(f.getX() - rim.x, 0, f.getZ() - rim.z);
        out = new Vec3(out.x, 0, out.z).normalize();
        Vec3 from = side.length() >= 1.1 && side.normalize().dot(out) > 0.3 ? side : out.scale(1.15).add(side.subtract(out.scale(side.dot(out))).scale(0.5));
        if (from.length() < 1.1) from = from.normalize().scale(1.15);
        ball.setPos(rim.x + from.x, f.getY() + 2.7 - BallPhysicsRadius(), rim.z + from.z);
        if (blocked(level, g, ball, f, s, now)) return;
        ball.folkShoot(f, rim, SportSkills.spread(f, SportSkills.BASKETBALL) * 0.6 * contested(press));
        g.shots++;
        g.shooter = f.getUUID();
        g.lastShot = now;
    }

    /** A dunk: up at the rim and the ball thrown down through it. */
    static void dunk(ServerLevel level, Game g, BasketballEntity ball, VillageFolkEntity f, Side s, Vec3 rim, long now) {
        FolkAction.play(f, FolkAction.Act.LAYUP, 20);
        f.getJumpControl().jump();
        ball.hold(null);
        ball.setPos(rim.x, rim.y + 0.35, rim.z);
        ball.release(new Vec3(0, -0.35, 0), 0.0, f);
        g.dunks++;
        g.shots++;
        g.shooter = f.getUUID();
        g.lastShot = now;
        say(level, g, f, FolkTalk.pick(level.getRandom(), "SLAM!", "Get that out of here!", "Posterised.", "Too easy.", "Hang time!", "Boom."));
    }

    /** Is a shot blocked by a defender up close? Then it is knocked away, loose. */
    static boolean blocked(ServerLevel level, Game g, BasketballEntity ball, VillageFolkEntity f, Side s, long now) {
        RandomSource r = level.getRandom();
        for (UUID u : g.other(s).players) {
            VillageFolkEntity d = Football.live(level, u);
            if (d == null || d.distanceToSqr(f) > 1.3 * 1.3) continue;
            double p = 0.08 + (SportSkills.level(u, SportSkills.BASKETBALL) - SportSkills.level(f.getUUID(), SportSkills.BASKETBALL)) * 0.003;
            if (r.nextDouble() < p) {
                FolkAction.play(d, FolkAction.Act.JUMP_SHOT, 20);
                d.getJumpControl().jump();
                Vec3 away = new Vec3(r.nextDouble() - 0.5, 0, r.nextDouble() - 0.5).normalize().scale(0.3);
                ball.release(new Vec3(away.x, 0.15, away.z), 0.0, d);
                g.blocks++;
                g.handler = null;
                say(level, g, d, FolkTalk.pick(r, "Not in my house!", "Get that weak stuff out of here!", "Rejected.", "No you don't.", "Denied!", "Back to sender."));
                SportSkills.gain(d, SportSkills.BASKETBALL, 2);
                return true;
            }
        }
        return false;
    }

    /** A chest pass to the open man (a player on its side first), or false with nobody open. */
    static boolean pass(ServerLevel level, Game g, BasketballEntity ball, VillageFolkEntity f, Side s, long now) {
        LivingEntity best = null;
        double bestScore = -9;
        Vec3 rim = rim(level, g, s.attack);
        for (UUID u : s.players) {
            if (u.equals(f.getUUID())) continue;
            LivingEntity t = FootballPlay.body(level, u);
            if (t == null) continue;
            double open = nearestOpponent(level, g, s, t.position());
            double toRim = rim == null ? 0 : Math.hypot(rim.x - t.getX(), rim.z - t.getZ());
            double d = t.distanceTo(f);
            if (d < 1.5 || d > 9) continue;
            double score = open * 1.2 - toRim * 0.3 + (t instanceof Player ? 1.5 : 0) + level.getRandom().nextDouble() * 0.6;
            if (score > bestScore) { bestScore = score; best = t; }
        }
        if (best == null) return false;
        g.passes++;
        g.passTo = best.getUUID();
        g.passAt = now;
        FolkAction.play(f, FolkAction.Act.CHEST_PASS, 12);
        Vec3 from = ball.centre();
        Vec3 to = best.position().add(0, best.getBbHeight() * 0.6, 0).add(best.getDeltaMovement().scale(6));
        Vec3 dir = to.subtract(from);
        double d = dir.horizontalDistance();
        double speed = Math.min(0.75, 0.32 + d * 0.05);
        double t = d / speed;
        double vy = (to.y - from.y) / t + 0.5 * com.jrpetty.mcassistant.sport.BallPhysics.G * t;
        Vec3 flat = new Vec3(dir.x, 0, dir.z).normalize().scale(speed);
        ball.release(new Vec3(flat.x, vy, flat.z), 0.3, f);
        g.handler = null;
        return true;
    }

    /** The defence: each man goal-side of his, the nearest pressing the ball; a steal tried now and then. */
    static void defence(ServerLevel level, Game g, BasketballEntity ball, long now) {
        Entity holder = ball.holder();
        if (!(holder instanceof LivingEntity h) || g.possSide == null) return;
        Side def = g.other(g.possSide);
        RandomSource r = level.getRandom();
        for (UUID u : def.players) {
            VillageFolkEntity d = Football.live(level, u);
            if (d == null || d.distanceToSqr(h) > 1.1 * 1.1) continue;
            if (now - g.lastTry.getOrDefault(u, -1000L) < 24) continue;
            g.lastTry.put(u, now);
            int theirs = h instanceof VillageFolkEntity hf ? handling(hf) : 70;
            int snatch = Mth.clamp(5 + (SportSkills.level(u, SportSkills.BASKETBALL) + 55 - theirs) / 5, 1, 12);   // in a hundred, a try
            if (r.nextInt(100) < snatch) {
                Vec3 away = new Vec3(d.getX() - h.getX(), 0, d.getZ() - h.getZ()).normalize().scale(0.18);
                ball.release(new Vec3(away.x, 0.08, away.z), 0.0, d);
                g.steals++;
                g.handler = null;
                SportSkills.gain(d, SportSkills.BASKETBALL, 2);
                if (r.nextInt(6) == 0) {
                    // A slap at the arm: a foul, two free throws.
                    g.fouls++;
                    freeThrowsFor(level, g, g.possSide, ball, h);
                }
                return;
            }
        }
    }

    // ------------------------------------------------------------------ baskets, free throws, inbounds

    /** Tests: baskets anywhere, game or none. */
    public static volatile int basketsForTests;

    /** Down through a hoop (BasketballEntity): two, three from beyond the arc, one from the line. */
    static void basket(ServerLevel level, BasketballEntity ball, @Nullable BlockPos hoop) {
        basketsForTests++;
        UUID village = ball.town();
        Game g = village == null ? null : GAMES.get(village);
        Entity by = ball.shotBy() == null ? null : level.getEntity(ball.shotBy());
        level.sendParticles(ParticleTypes.HAPPY_VILLAGER, ball.getX(), ball.getY(), ball.getZ(), 10, 0.3, 0.2, 0.3, 0.0);
        if (by instanceof ServerPlayer sp) {
            PlayerSport.grant(sp, PlayerSport.FIRST_BASKET);
            Vec3 from = ball.shotFrom();
            if (from != null && hoop != null && Math.hypot(from.x - (hoop.getX() + 0.5), from.z - (hoop.getZ() + 0.5)) < 1.6 && !sp.onGround()) {
                PlayerSport.grant(sp, PlayerSport.SLAM_DUNK);
                sp.displayClientMessage(Component.literal("SLAM DUNK!").withStyle(net.minecraft.ChatFormatting.GOLD), true);
            }
        }
        if (g == null || !ball.getUUID().equals(g.ball) || hoop == null) {
            if (by instanceof ServerPlayer sp) sp.displayClientMessage(Component.literal("Swish."), true);
            return;
        }
        // Whose: the side attacking this hoop.
        int end = uw(g, Vec3.atCenterOf(hoop))[1] > 0 ? 1 : -1;
        Side scored = g.home.attack == end ? g.home : g.away;
        int pts = 2;
        Vec3 from = ball.shotFrom();
        boolean freeThrow = g.ftAt >= 0 && ball.shotAt() == g.ftAt;
        if (freeThrow) pts = 1;
        else if (from != null && Math.hypot(from.x - (hoop.getX() + 0.5), from.z - (hoop.getZ() + 0.5)) > THREE) pts = 3;
        scored.points += pts;
        g.baskets++;
        if (pts == 3) g.threes++;
        level.playSound(null, hoop, SoundEvents.VILLAGER_CELEBRATE, SoundSource.NEUTRAL, 0.7F, 1.2F);
        if (by instanceof VillageFolkEntity f) {
            SportSkills.gain(f, SportSkills.BASKETBALL, pts + 1);
            if (pts == 3 || level.getRandom().nextInt(3) == 0) {
                FolkAction.play(f, FolkAction.Act.CELEBRATE, 30);
                say(level, g, f, FolkTalk.pick(level.getRandom(), pts == 3 ? "Three!" : "Bucket!", "And one!", "Money.", "Splash.", "Who's guarding me?", "Easy two."));
            }
        } else if (by instanceof ServerPlayer sp) {
            sp.displayClientMessage(Component.literal((pts == 3 ? "THREE! " : pts == 1 ? "Free throw: " : "Basket! ") + g.score()).withStyle(net.minecraft.ChatFormatting.GOLD), true);
        }
        if (g.phase == FREE_THROW) return;
        if (freeThrow && g.throwsLeft > 0) return;
        inbound(level, g, ball, g.other(scored), 0, -g.other(scored).attack * (HALF_LONG - 0.8));
    }

    static void inbound(ServerLevel level, Game g, BasketballEntity ball, Side to, double u, double w) {
        g.phase = INBOUND;
        g.phaseAt = level.getGameTime();
        g.inbounds = to;
        g.handler = null;
        LivingEntity taker = null;
        double bd = Double.MAX_VALUE;
        Vec3 spot = at(g, u, w);
        for (UUID p : to.players) {
            LivingEntity e = FootballPlay.body(level, p);
            if (e != null && e.distanceToSqr(spot) < bd) { bd = e.distanceToSqr(spot); taker = e; }
        }
        if (ball.held()) ball.hold(null);
        ball.setPos(spot.x, spot.y + 0.2, spot.z);
        ball.setDeltaMovement(Vec3.ZERO);
        if (taker instanceof VillageFolkEntity f) {
            f.teleportTo(spot.x, spot.y, spot.z);
            ball.hold(f);
            g.handler = f.getUUID();
            g.possSide = to;
            g.possAt = g.phaseAt;
            g.caughtAt = g.phaseAt;
        }
    }

    static void freeThrowsFor(ServerLevel level, Game g, Side to, BasketballEntity ball, LivingEntity shooter) {
        g.phase = FREE_THROW;
        g.phaseAt = level.getGameTime();
        g.throwsLeft = 2;
        g.possSide = to;
        g.shooter = shooter.getUUID();
        whistle(level, g);
    }

    /** Two free throws from the line, set shots, nobody near; then play on. */
    static void freeThrows(ServerLevel level, Game g, BasketballEntity ball, long now) {
        LivingEntity s = FootballPlay.body(level, g.shooter);
        Side side = g.possSide;
        if (s == null || side == null || g.throwsLeft <= 0) {
            g.phase = PLAY;
            return;
        }
        if (now - g.phaseAt < 50) return;
        g.phaseAt = now;
        Vec3 line = at(g, 0, side.attack * (HALF_LONG - 4.5));
        s.teleportTo(line.x, line.y, line.z);
        if (ball.held()) ball.hold(null);
        Vec3 rim = rim(level, g, side.attack);
        if (rim == null || !(s instanceof VillageFolkEntity f)) {
            g.phase = PLAY;
            return;
        }
        ball.setPos(f.getX(), f.getY() + 2.0, f.getZ());
        FolkAction.play(f, FolkAction.Act.JUMP_SHOT, 22);
        ball.folkShoot(f, rim, SportSkills.spread(f, SportSkills.BASKETBALL) * 0.8);
        g.ftAt = ball.shotAt();
        g.freeThrows++;
        g.throwsLeft--;
        if (g.throwsLeft == 0) {
            g.phase = PLAY;
            g.handler = null;
        }
    }

    static void whistle(ServerLevel level, Game g) {
        level.playSound(null, BlockPos.containing(at(g, 0, 0)), SoundEvents.NOTE_BLOCK_FLUTE.value(), SoundSource.NEUTRAL, 1.2F, 2.0F);
    }

    /** A player on to the side a man short in the game on now (its name), or null with none on. */
    @Nullable
    static String addPlayer(ServerLevel level, UUID village, Player p) {
        Game g = GAMES.get(village);
        if (g == null) return null;
        Side s = g.sideOf(p.getUUID());
        if (s == null) {
            s = g.home.players.size() <= g.away.players.size() ? g.home : g.away;
            s.players.add(p.getUUID());
            PLAYERS.put(p.getUUID(), g);
        }
        return s.name;
    }

    /** A player's shot at a game: its side's. */
    static void playerShot(ServerLevel level, BasketballEntity ball, ServerPlayer p) {
        Game g = ball.town() == null ? null : GAMES.get(ball.town());
        if (g == null) return;
        g.shots++;
        g.handler = null;
        g.lastShot = level.getGameTime();
    }

    /** A player took up the ball: its side's possession, if it plays. */
    static void playerTook(ServerLevel level, BasketballEntity ball, ServerPlayer p) {
        Game g = ball.town() == null ? null : GAMES.get(ball.town());
        if (g == null) return;
        g.handler = p.getUUID();
        g.possSide = g.sideOf(p.getUUID());
        g.possAt = level.getGameTime();
        g.caughtAt = g.possAt;
        if (g.phase != FREE_THROW) g.phase = PLAY;
    }

    // ------------------------------------------------------------------ where everybody goes (each folk's own tick)

    static boolean hold(VillageFolkEntity f, ServerLevel level) {
        Game g = PLAYERS.get(f.getUUID());
        if (g == null) return false;
        if (!Arrived.at(level, g.court.anchor())) {
            // [sportfix] The court's corner out of sight for a moment: still a player, kept to the court, not off to its own day
            // (half a side had wandered back to town mid-game and the rest played on in a knot).
            Vec3 c = Pitch.point(g.court, 0, 0);
            if (f.distanceToSqr(c) > 64 && f.getNavigation().isDone()) Sport.walk(f, c, 1.0);
            return true;
        }
        Side s = g.sideOf(f.getUUID());
        if (s == null) return false;
        f.hobbyNow = "playing basketball for " + s.name;
        SportHands.keepClear(f);                                             // [sportfix]
        f.lastLeisureTick = f.tickCount;
        BasketballEntity ball = ball(level, g);
        if (ball == null) return true;
        long now = level.getGameTime();
        Vec3 to;
        double speed = 1.1;
        Entity holder = ball.holder();
        Vec3 rim = rim(level, g, s.attack), own = rim(level, g, -s.attack);
        int i = s.players.indexOf(f.getUUID());
        if (holder == f) {
            // [sportfix] Brought up the court to the top of the arc, then worked round it (a sway along the top, dribbling), and in
            // at the rim only on a drive (handle: a gap in the defence).
            double[] q = uw(g, f.position());
            if (f.getUUID().equals(g.driver) && now < g.driveUntil && rim != null) {
                to = new Vec3(rim.x, f.getY(), rim.z).add(f.position().subtract(rim.x, f.getY(), rim.z).normalize().scale(1.0));
                speed = 1.3;
            } else if (q[1] * s.attack < 0.5) {
                to = at(g, Mth.clamp(q[0], -2.0, 2.0), s.attack * SET[0][1]);
                speed = 1.15;
            } else {
                to = at(g, Math.sin((now + i * 40) / 32.0) * 2.2, s.attack * (SET[0][1] + 0.4 + Math.cos((now + i * 40) / 45.0) * 0.6));
                speed = 0.75;
            }
        } else if (g.phase == INBOUND && g.inbounds == s) {
            // Taking it in from under its own hoop: out to an outlet near it, to be found.
            to = at(g, (i % 3 - 1) * 2.6, -s.attack * (HALF_LONG - 3.5 - (i % 2) * 1.5));
            speed = 1.2;
        } else if (g.phase == INBOUND) {
            // It just scored: back down the court to defend its own end.
            to = at(g, (i % 3 - 1) * 2.0, -s.attack * (HALF_LONG - 3.0 - (i % 2) * 1.2));
            speed = 1.2;
        } else if (holder == null) {
            // [sportfix] A loose ball: the nearest of each side goes for it; the rest hold their places (boxing out round the
            // key at the end it is at, or back on defence), not all six in a heap on it.
            if (chaser(level, g, s, ball) == f) {
                to = ball.position().add(ball.getDeltaMovement().scale(5));
                speed = 1.3;
            } else {
                int end = uw(g, ball.position())[1] >= 0 ? 1 : -1;
                double[][] box = { { -2.6, 6.0 }, { 2.6, 6.0 }, { 0, 3.4 }, { -3.4, 4.2 }, { 3.4, 4.2 } };
                double[] sp = box[Math.floorMod(i + (s.attack == end ? 0 : 2), box.length)];
                to = at(g, sp[0] * (s.attack == end ? 1 : -1), end * (s.attack == end ? sp[1] : sp[1] - 0.8));
                speed = 1.1;
            }
        } else if (g.possSide == s) {
            to = setSpot(g, s, f, holder, now);                              // [sportfix] spread into the set, a cut now and then
            speed = 1.15;
        } else {
            // Man to man, goal-side: tight on the ball, a step off a man without it, sagging into the key from the far side.
            Side o = g.other(s);
            LivingEntity man = FootballPlay.body(level, o.players.isEmpty() ? null : o.players.get(Math.max(0, i) % o.players.size()));
            if (man == null || own == null) to = at(g, 0, -s.attack * 4);
            else {
                Vec3 m = man.position();
                boolean onBall = man == holder;
                double[] q;
                if (onBall) {
                    Vec3 toHoop = new Vec3(own.x - m.x, 0, own.z - m.z).normalize();
                    to = m.add(toHoop.scale(1.3));
                } else {
                    // [sportfix] Off the ball: a step and a half back toward its own baseline from its man, kept out on his side
                    // of the court (drawn a little in to the key only when he is far from the ball), not all in the lane.
                    double[] mq = uw(g, m);
                    double in = man.distanceTo(holder) > 5.0 ? 0.6 : 0.85;
                    to = at(g, mq[0] * in, mq[1] - s.attack * 1.6);
                }
                q = uw(g, to);
                // Picked up at half court, not pressed the length of it; [room453] and each back down a lane of its own (they had all run the
                // middle of the court behind their men, out of the crowd under the one hoop and into another at the half line).
                if (q[1] * s.attack > 1.0) to = at(g, (i % 3 - 1) * 3.0, s.attack * (i % 3 == 1 ? -0.6 : 0.6));
                q = uw(g, to);                                                // [sportfix] and never off the court after its man
                to = at(g, Mth.clamp(q[0], -HALF_WIDE - 0.5, HALF_WIDE + 0.5), Mth.clamp(q[1], -HALF_LONG, HALF_LONG));
            }
            speed = 1.15;
        }
        if (holder != f) f.getLookControl().setLookAt(ball, 30.0F, 30.0F);
        else if (rim != null) f.getLookControl().setLookAt(rim.x, rim.y, rim.z);
        g.aims.put(f.getUUID(), to);
        double d = f.position().distanceToSqr(to.x, f.getY(), to.z);
        if (d > 0.25 && (now - g.pathAt.getOrDefault(f.getUUID(), -1000L) >= 6 || f.getNavigation().isDone() || Sport.ledAway(f, to))) {
            Sport.walk(f, to, speed);                                        // [sportfix] in stretches from far off
            g.pathAt.put(f.getUUID(), now);
        } else if (d <= 0.25) {
            f.getNavigation().stop();
        }
        return true;
    }

    /** [sportfix] The one of this side nearest a loose ball (it goes for it; its teammates keep their places). */
    @Nullable
    static VillageFolkEntity chaser(ServerLevel level, Game g, Side s, BasketballEntity ball) {
        VillageFolkEntity best = null;
        double bd = Double.MAX_VALUE;
        for (UUID u : s.players) {
            VillageFolkEntity f = Football.live(level, u);
            if (f == null) continue;
            double d = f.distanceToSqr(ball);
            if (u.equals(g.passTo)) d *= 0.25;                                   // the man it was thrown to
            if (d < bd) { bd = d; best = f; }
        }
        return best;
    }

    /**
     * [sportfix] Where a man of the side with the ball stands: its place in the set (the spot nearest the ball left to the man
     * who has it), and now and then, one at a time, a cut through the key to the rim and back out.
     */
    static Vec3 setSpot(Game g, Side s, VillageFolkEntity f, Entity holder, long now) {
        int n = Math.max(2, Math.min(SET.length, s.players.size()));
        List<double[]> spots = new ArrayList<>(java.util.Arrays.asList(SET).subList(0, n));
        double[] hq = uw(g, holder.position());
        int skip = 0;
        double sd = Double.MAX_VALUE;
        for (int k = 0; k < spots.size(); k++) {
            double du = spots.get(k)[0] - hq[0], dw = spots.get(k)[1] - hq[1] * s.attack, d = du * du + dw * dw;
            if (d < sd) { sd = d; skip = k; }
        }
        spots.remove(skip);
        int k = 0;
        for (UUID u : s.players) {
            if (u.equals(holder.getUUID())) continue;
            if (u.equals(f.getUUID())) break;
            k++;
        }
        double[] sp = spots.get(Math.floorMod(k, spots.size()));
        int others = s.players.size() - 1;
        // [room453] With the ball going to the rim the lane is his: whoever stands near it clears out to the corner, and nobody cuts into it.
        boolean drive = holder.getUUID().equals(g.driver) && now < g.driveUntil;
        if (drive) {
            if (sp[1] > 4.0) sp = new double[]{ sp[0] >= 0 ? 4.0 : -4.0, 5.6 };
        } else if (others > 0 && Math.floorMod(now / 150, others) == k && now % 150 < 45) sp = new double[]{ sp[0] >= 0 ? 1.0 : -1.0, 6.6 };
        return at(g, sp[0], s.attack * sp[1]);
    }

    static void say(ServerLevel level, Game g, VillageFolkEntity f, String text) {
        long now = level.getGameTime();
        if (now - g.spoke.getOrDefault(f.getUUID(), -1000L) < 160) return;
        g.spoke.put(f.getUUID(), now);
        FolkTalk.speak(f, text);
    }

    static void bar(ServerLevel level, Game g, long now) {
        if (g.bar == null) return;
        double played = Mth.clamp((now - g.start) / (double) Math.max(1, g.endAt - g.start), 0, 1);
        long clock = g.possSide == null ? 24 : Math.max(0, (SHOT_CLOCK - (now - g.possAt)) / 15);
        g.bar.setName(Component.literal(g.home.name + " " + g.home.points + " – " + g.away.points + " " + g.away.name + "  ·  shot clock " + clock));
        g.bar.setProgress((float) played);
        if (now % 20 != 0) return;
        Vec3 c = at(g, 0, 0);
        for (ServerPlayer p : level.players()) {
            boolean in = p.distanceToSqr(c) < 32 * 32;
            if (in && g.barSeen.add(p.getUUID())) g.bar.addPlayer(p);
            else if (!in && g.barSeen.remove(p.getUUID())) g.bar.removePlayer(p);
        }
    }

    // ------------------------------------------------------------------ the final whistle

    static void end(ServerLevel level, Game g, @Nullable String why) {
        if (GAMES.remove(g.village) == null) return;
        if (g.bar != null) g.bar.removeAllPlayers();
        for (Side s : new Side[]{ g.home, g.away }) for (UUID u : s.players) {
            PLAYERS.remove(u, g);
            VillageFolkEntity pf = Football.live(level, u);
            SportTeams.undress(pf);
            if (pf != null) SportHands.handBack(pf);                         // [sportfix]
        }
        BasketballEntity ball = ball(level, g);
        Villages.Village v = Villages.get(g.village);
        if (ball != null) {
            ItemStack back = ball.getItem().copy();
            ball.discard();
            if (v != null) Crafts.store(level, v, back);
        }
        if (v == null) return;
        long day = level.getDayTime() / 24000L;
        Side h = g.home, a = g.away;
        String line = (h.points > a.points ? h.name + " beat " + a.name + " " + h.points + "-" + a.points
            : a.points > h.points ? a.name + " beat " + h.name + " " + a.points + "-" + h.points : h.name + " and " + a.name + " tied " + h.points + " all")
            + " on the basketball court" + (g.threes > 0 ? " (" + g.threes + (g.threes == 1 ? " three" : " threes") + ")" : "")
            + (why == null ? "" : " (stopped early: " + why + ")");
        LAST.put(g.village, line);
        if (g.baskets > 0 || why == null) {
            Villages.tell(g.village, day, line);
            Pastimes.news(g.village, day, "football:" + line);
        }
        for (Side s : new Side[]{ h, a }) {
            Side o = g.other(s);
            SportTeams.result(s.team, s.points, o.points, "Day " + day + ": " + s.points + "-" + o.points + " against " + o.name + " (basketball)");
            for (UUID u : s.players) {
                SportSkills.played(u, day, s.points, o.points);
                SportSkills.gain(u, SportSkills.BASKETBALL, 5);
                VillageFolkEntity f = Football.live(level, u);
                if (f != null) f.persona().remember(day, s.points > o.points ? "we won at basketball, " + s.points + "-" + o.points
                    : "we lost at basketball, " + s.points + "-" + o.points, 2);
            }
        }
    }

    /** The game on now, in a line (the board), or null. */
    @Nullable
    static String now(UUID village) {
        Game g = GAMES.get(village);
        return g == null ? null : "basketball on the court: " + g.score();
    }

    /** The court, in a line (the books). */
    public static String status(ServerLevel level, UUID village) {
        Ledger.Building c = SportVenues.court(village);
        if (c == null) return "No basketball court yet (a town in stone of " + SportVenues.COURT_FOLK + " with " + EconomyEra.meansWords(village, SportVenues.COURT_COINS) + " builds one).";
        if (!Arrived.at(level, c.anchor())) return "The basketball court: out of sight just now.";
        int[] p = SportVenues.progress(level, SportVenues.court(c.anchor(), c.facing()));
        return "The basketball court: " + (p[0] >= p[1] ? "finished" : p[0] * 100 / Math.max(1, p[1]) + "% laid") + (ready(level, c) ? ", its hoops up." : ".");
    }

    // ------------------------------------------------------------------ tests

    @Nullable
    public static String startForTests(ServerLevel level, Villages.Village v, List<VillageFolkEntity> home, List<VillageFolkEntity> away) {
        Ledger.Building court = SportVenues.court(v.id());
        if (court == null) return null;
        Side h = new Side("the Hoops", 0xE07020), a = new Side("the Rims", 0x2050C0);
        for (VillageFolkEntity f : home) h.players.add(f.getUUID());
        for (VillageFolkEntity f : away) a.players.add(f.getUUID());
        Game g = start(level, v, court, h, a);
        return g == null ? null : h.name + " v " + a.name;
    }

    /** Tests: {home points, away points, shots, baskets}, or null with none on. */
    @Nullable
    public static int[] scoreForTests(UUID village) {
        Game g = GAMES.get(village);
        return g == null ? null : new int[]{ g.home.points, g.away.points, g.shots, g.baskets };
    }

    /** Tests: the game's tallies in a line, and each player's whereabouts and doings (nobody pulled off the court). */
    @Nullable
    public static String playForTests(ServerLevel level, UUID village) {
        Game g = GAMES.get(village);
        if (g == null) return null;
        StringBuilder b = new StringBuilder(String.format(java.util.Locale.ROOT, "phase %d; passes %d, steals %d, blocks %d, rebounds %d, fouls %d, free throws %d",
            g.phase, g.passes, g.steals, g.blocks, g.rebounds, g.fouls, g.freeThrows));
        b.append("; looks ").append(java.util.Arrays.toString(g.looks));
        for (Side s : new Side[]{ g.home, g.away }) {
            for (UUID u : s.players) {
                LivingEntity e = FootballPlay.body(level, u);
                if (e == null) { b.append("; (gone)"); continue; }
                double[] q = uw(g, e.position());
                b.append(String.format(java.util.Locale.ROOT, "; %s %.1f,%.1f", e.getName().getString(), q[0], q[1]));
                Vec3 aim = g.aims.get(u);
                if (aim != null) {
                    double[] a = uw(g, aim);
                    b.append(String.format(java.util.Locale.ROOT, ">%.1f,%.1f", a[0], a[1]));
                }
                if (e instanceof VillageFolkEntity f) b.append(' ').append(FolkAction.now(f))
                    .append(f.hobbyNow != null && f.hobbyNow.startsWith("playing basketball") ? "" : " [" + f.hobbyNow + "]");
            }
        }
        return b.toString();
    }

    @Nullable
    public static BasketballEntity ballForTests(ServerLevel level, UUID village) {
        Game g = GAMES.get(village);
        return g == null ? null : ball(level, g);
    }

    public static void endForTests(ServerLevel level, UUID village) {
        Game g = GAMES.get(village);
        if (g != null) end(level, g, null);
    }

    @Nullable
    public static String lastForTests(UUID village) {
        return LAST.get(village);
    }

    /** Tests: the rim a side's end attacks (+1 the back), or null. */
    @Nullable
    public static Vec3 rimForTests(ServerLevel level, Ledger.Building court, int end) {
        BlockPos hoop = hoopAt(court, end);
        BlockState s = level.getBlockState(hoop);
        return s.getBlock() instanceof HoopBlock ? HoopBlock.rim(s, hoop) : null;
    }

}
