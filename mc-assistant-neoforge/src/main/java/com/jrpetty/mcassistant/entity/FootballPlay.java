package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.entity.Football.Ground;
import com.jrpetty.mcassistant.entity.Football.Match;
import com.jrpetty.mcassistant.entity.Football.Side;
import com.jrpetty.mcassistant.sport.Aim;
import com.jrpetty.mcassistant.sport.BallPhysics;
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
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * [sports6] The football match itself, on either pitch (Football keeps the fixtures, the sides, the crowd and the books):
 * the referee's whistle, the shape of each side, and every touch.
 *
 * <p><b>The shape.</b> Each side lines up in a formation for its numbers (a keeper, then defence, midfield and attack: two-one-one
 * in the cage, four-four-two with eleven), and keeps it as the ball moves: pushed up the field with the ball, dropped back and
 * narrowed without it. The nearest to a loose ball goes for it; the side without the ball presses the man on it with one and
 * marks the rest goal-side; the forwards run into space, onside on the big pitch.
 *
 * <p><b>On the ball.</b> A player on the ball decides: a shot when it is in range (at the corner away from the keeper, low or
 * high, struck hard, curled in with sidespin), a pass when a teammate is better placed and open (along the ground, weighted
 * to arrive where the runner will be, or chipped over a defender in the way), a dribble when there is room (the ball pushed
 * on ahead in small touches, away from the nearest man), a clearance when it is pressed in its own third. Each is struck
 * through the ball's own physics, off true by the player's hand at the game (SportSkills: a novice's spread, a master's).
 *
 * <p><b>Against it.</b> A defender alongside the man on the ball tackles (won by the better player more often than not;
 * mistimed, sometimes a foul); anybody in the way of a pass or a loose ball takes it; a ball at head height is headed. The
 * keeper reads a shot coming, steps across, dives at full stretch, and catches it or parries it away, or is beaten.
 *
 * <p><b>The whistle.</b> A goal (the ball wholly over the line between the posts and under the bar) and the kick-off again;
 * on the big pitch, a throw-in over a touchline, a corner or a goal kick over a goal line, offside for a forward ahead of
 * the last defender when the pass was played; in the cage the ball comes off the boards and a ball over them is kicked in;
 * a foul is a free kick, in the box a penalty. A referee (a folk of the town not playing) follows the play and points.
 * Two halves, the ends changed at half time; the score and the minute on a bar over the watching players' heads.
 */
final class FootballPlay {

    private FootballPlay() {}

    static final int PLAY = 0, KICKOFF = 1, THROW_IN = 2, CORNER = 3, GOAL_KICK = 4, FREE_KICK = 5, PENALTY = 6, KEEPER = 7, HALF_TIME = 8;
    static final String[] PHASES = { "play", "kick-off", "throw-in", "corner", "goal kick", "free kick", "penalty", "keeper's ball", "half time" };
    /** A ball this near a player's feet (across the ground) is a ball it can strike; this near and slow, its to keep. */
    static final double REACH = 1.15, CONTROL = 1.0;
    static final BallPhysics.Ball BALL = BallPhysics.FOOTBALL;

    // ------------------------------------------------------------------ the field's own reckoning

    static Vec3 at(Match m, double u, double w) {
        return Pitch.point(m.ground.b, u, w);
    }

    static double[] uw(Match m, Vec3 p) {
        return Pitch.local(m.ground.b, p);
    }

    /** A way across and along the field, as a way in the world. */
    static Vec3 world(Match m, double du, double dw) {
        Direction r = m.ground.b.facing().getClockWise(), f = m.ground.b.facing();
        return new Vec3(r.getStepX() * du + f.getStepX() * dw, 0, r.getStepZ() * du + f.getStepZ() * dw);
    }

    /** A way in the world, as a way across and along the field. */
    static double[] local(Match m, Vec3 v) {
        Direction r = m.ground.b.facing().getClockWise(), f = m.ground.b.facing();
        return new double[]{ v.x * r.getStepX() + v.z * r.getStepZ(), v.x * f.getStepX() + v.z * f.getStepZ() };
    }

    static boolean onField(Match m, Vec3 p) {
        double[] q = uw(m, p);
        return Math.abs(q[0]) <= m.ground.halfWide + 1.5 && Math.abs(q[1]) <= m.ground.halfLong + 2.5 && Math.abs(p.y - m.ground.b.anchor().getY()) <= 3;
    }

    /** Anybody on a side: a folk or a player. */
    @Nullable
    static LivingEntity body(ServerLevel level, @Nullable UUID u) {
        if (u == null) return null;
        Entity e = level.getEntity(u);
        return e instanceof LivingEntity le && le.isAlive() && !(le instanceof Player p && p.isSpectator()) ? le : null;
    }

    static int skill(LivingEntity e) {
        return SportSkills.level(e, SportSkills.FOOTBALL);
    }

    static double floorY(Match m) {
        return m.ground.b.anchor().getY();
    }

    // ------------------------------------------------------------------ begun, finished

    /** The match begun: a referee called out of the town's folk who are not playing, and the bar for the watchers. */
    static void begin(ServerLevel level, Match m) {
        VillageFolkEntity best = null;
        double bd = 80.0 * 80.0;
        Vec3 c = at(m, 0, 0);
        for (AssistantEntity a : Villages.folkOf(m.village)) {
            if (!(a instanceof VillageFolkEntity f) || m.sideOf(f.getUUID()) != null || !Football.canPlay(f)) continue;
            double d = f.distanceToSqr(c);
            if (d < bd) { bd = d; best = f; }
        }
        m.referee = best == null ? null : best.getUUID();
        if (best != null) SportHands.putBy(best, false);              // [sportfix] the whistle in its hand, not its pickaxe
        m.bar = new ServerBossEvent(Component.literal(m.home.name + " v " + m.away.name), BossEvent.BossBarColor.GREEN, BossEvent.BossBarOverlay.NOTCHED_10);
        m.bar.setProgress(0.0F);
    }

    static void finish(ServerLevel level, Match m) {
        if (m.bar != null) {
            m.bar.removeAllPlayers();
            m.bar.setVisible(false);
        }
        VillageFolkEntity ref = Football.live(level, m.referee);
        if (ref != null) ref.getNavigation().stop();
        if (ref != null) SportHands.handBack(ref);                    // [sportfix]
        Entity ball = Football.ball(level, m);
        if (ball instanceof FootballEntity fb && fb.held()) fb.hold(null);
    }

    /** Is this folk the match's referee (it goes where the play goes)? */
    static boolean referee(VillageFolkEntity f) {
        for (Match m : Football.matches()) if (f.getUUID().equals(m.referee)) return true;
        return false;
    }

    // ------------------------------------------------------------------ the whistle

    /** A restart: the ball set down at its spot (across, along) for that side to take, the whistle, the referee's arm. */
    static void restart(ServerLevel level, Match m, int phase, Side by, double u, double w) {
        m.phase = phase;
        m.restarts[phase]++;
        m.restartBy = by.attack;
        m.restartU = u;
        m.restartW = w;
        m.phaseAt = level.getGameTime();
        m.possessor = null;
        m.passTo = null;
        m.passOffside = false;
        m.taker = takerFor(level, m, phase, by, u, w);
        Entity ball = Football.ball(level, m);
        if (ball instanceof FootballEntity fb && fb.held()) fb.hold(null);
        if (ball != null && phase != HALF_TIME) Football.place(m, ball, u, w);
        if (phase != KICKOFF || m.kicks > 0) whistle(level, m, phase == KICKOFF ? 1 : 2);
        VillageFolkEntity ref = Football.live(level, m.referee);
        if (ref != null && phase != KICKOFF && phase != HALF_TIME) {
            FolkAction.play(ref, FolkAction.Act.POINT, 36);
            ref.getLookControl().setLookAt(at(m, u, w));
        }
    }

    static void whistle(ServerLevel level, Match m, int blasts) {
        Vec3 c = at(m, 0, 0);
        level.playSound(null, BlockPos.containing(c), SoundEvents.NOTE_BLOCK_FLUTE.value(), SoundSource.NEUTRAL, 1.4F, blasts > 1 ? 2.0F : 1.8F);
    }

    /** Who takes it: the keeper a goal kick, the side's best a penalty or a free kick in range, else the nearest of the side. */
    @Nullable
    static UUID takerFor(ServerLevel level, Match m, int phase, Side by, double u, double w) {
        if (phase == GOAL_KICK && by.keeper != null && body(level, by.keeper) != null) return by.keeper;
        Vec3 spot = at(m, u, w);
        UUID best = null;
        double bd = Double.MAX_VALUE;
        int bestSkill = -1;
        for (UUID p : by.players) {
            LivingEntity e = body(level, p);
            if (e == null || p.equals(by.keeper) && phase != GOAL_KICK) continue;
            if (phase == PENALTY) {
                int s = skill(e);
                if (s > bestSkill) { bestSkill = s; best = p; }
                continue;
            }
            double d = e.distanceToSqr(spot);
            if (d < bd) { bd = d; best = p; }
        }
        return best;
    }

    static Side sideBy(Match m, int attack) {
        return m.home.attack == attack ? m.home : m.away;
    }

    // ------------------------------------------------------------------ every tick

    static void step(ServerLevel level, Match m, Entity ball, long now) {
        FootballEntity fb = ball instanceof FootballEntity f ? f : null;
        if (fb != null) {
            fb.inUse(now);
            // A touch by somebody the play does not move (a player): theirs, and play on from it.
            if (fb.lastKicker() != null && fb.lastKickAt() > m.lastKick) {
                m.lastTouch = fb.lastKicker();
                m.lastKick = fb.lastKickAt();
                Side s = m.sideOf(m.lastTouch);
                if (s != null) m.lastTouchSide = s;
                if (m.phase != PLAY && m.phase != HALF_TIME && m.phase != KEEPER) m.phase = PLAY;
            }
        }
        if (now % 10 == 0) bar(level, m, now);
        if (!m.halfTimeDone && now >= m.halfAt && m.phase == PLAY && m.endAt - m.kickOff >= 1200) {
            m.halfTimeDone = true;
            m.phase = HALF_TIME;
            m.phaseAt = now;
            whistle(level, m, 2);
            if (fb != null && fb.held()) fb.hold(null);
            Football.place(m, ball, 0, 0);
            Villages.tell(m.village, level.getDayTime() / 24000L, "half time on the pitch: " + m.score());
        }
        if (now % 5 == 0) refereeMoves(level, m, ball);
        // A goal is a goal whenever it goes in (a restart taken straight in, a ball that rolls in off somebody).
        if (m.phase != PLAY && m.phase != HALF_TIME && m.phase != KEEPER) {
            int call = Football.judge(m.ground, ball.position());
            if (call == 1 || call == -1) {
                goal(level, m, ball, call);
                return;
            }
        }
        switch (m.phase) {
            case HALF_TIME -> {
                if (now - m.phaseAt > 160) {
                    m.home.attack = -m.home.attack;
                    m.away.attack = -m.away.attack;
                    m.half = 2;
                    restart(level, m, KICKOFF, m.away, 0, 0);
                }
            }
            case PLAY -> play(level, m, ball, fb, now);
            case KEEPER -> keeperBall(level, m, ball, fb, now);
            default -> restartTick(level, m, ball, fb, now);
        }
        if (now % 3 == 0) intents(level, m, ball, now);
    }

    // ------------------------------------------------------------------ open play

    static void play(ServerLevel level, Match m, Entity ball, @Nullable FootballEntity fb, long now) {
        int call = Football.judge(m.ground, ball.position());
        if (call == 1 || call == -1) {
            goal(level, m, ball, call);
            return;
        }
        if (call == 2) {
            out(level, m, ball);
            return;
        }
        saves(level, m, ball, fb, now);
        if (m.phase != PLAY) return;
        touches(level, m, ball, fb, now);
        if (m.phase != PLAY) return;
        possession(level, m, ball);
        carrier(level, m, ball, fb, now);
        tackles(level, m, ball, fb, now);
        // A ball nobody has touched for half a minute (in a corner, under a bench): a drop ball in the middle.
        if (now - m.lastKick > 600) {
            Football.place(m, ball, 0, 0);
            m.lastKick = now;
            whistle(level, m, 1);
        }
    }

    /** Who has it: the nearest to a slow ball within reach, or the one who had it while it is still at its feet. */
    static void possession(ServerLevel level, Match m, Entity ball) {
        Vec3 bp = ball.position();
        double speed = ball.getDeltaMovement().horizontalDistance();
        LivingEntity had = body(level, m.possessor);
        if (had != null && flat(had.position(), bp) < 1.8 && speed < 0.55) return;
        m.possessor = null;
        m.possSide = null;
        if (speed > 0.42) return;
        double bd = CONTROL * CONTROL;
        for (Side s : new Side[]{ m.home, m.away }) {
            for (UUID u : s.players) {
                LivingEntity e = body(level, u);
                if (e == null) continue;
                double dy = bp.y - e.getY();
                if (dy < -0.8 || dy > 1.0) continue;
                double d = flat2(e.position(), bp);
                if (d < bd) { bd = d; m.possessor = u; m.possSide = s; }
            }
        }
    }

    static double flat(Vec3 a, Vec3 b) {
        return Math.sqrt(flat2(a, b));
    }

    static double flat2(Vec3 a, Vec3 b) {
        double dx = a.x - b.x, dz = a.z - b.z;
        return dx * dx + dz * dz;
    }

    /** First touches, interceptions and headers: anybody the ball comes to, in reach. */
    static void touches(ServerLevel level, Match m, Entity ball, @Nullable FootballEntity fb, long now) {
        Vec3 v = ball.getDeltaMovement();
        double speed = v.length();
        if (speed < 0.12) return;
        Vec3 bc = ball.position().add(0, FootballEntity.RADIUS, 0);
        RandomSource r = level.getRandom();
        for (Side s : new Side[]{ m.home, m.away }) {
            for (UUID u : s.players) {
                VillageFolkEntity f = Football.live(level, u);
                if (f == null) continue;
                if (now - m.touchAt.getOrDefault(u, -1000L) < 8) continue;
                if (u.equals(m.lastTouch) && now - m.lastKick < 12) continue;
                double horiz = flat(f.position(), bc), h = bc.y - f.getY();
                if (horiz > 0.95) continue;
                if (h >= 1.15 && h <= 2.4) {
                    header(level, m, ball, fb, f, s, now);
                    return;
                }
                if (h > 1.0 || speed > 1.05) continue;
                // A pass to a man offside: the whistle as he takes it.
                if (m.passOffside && u.equals(m.passTo)) {
                    offside(level, m, f);
                    return;
                }
                boolean ours = s == m.lastTouchSide;
                if (!ours) {
                    double p = 0.8 - speed * 0.45 + skill(f) * 0.005;
                    if (r.nextDouble() > p) {
                        m.touchAt.put(u, now);
                        continue;                                    // it got past him
                    }
                    m.tackles++;
                }
                // Killed dead at its feet, a little on toward its goal.
                Vec3 on = world(m, 0, s.attack).scale(0.05);
                touchBall(level, m, ball, fb, f, s, new Vec3(v.x * 0.15 + on.x, 0, v.z * 0.15 + on.z), Vec3.ZERO, null, now);
                m.possessor = u;
                m.possSide = s;
                m.passTo = null;
                m.passOffside = false;
                SportSkills.gain(f, SportSkills.FOOTBALL, 1);
                return;
            }
        }
    }

    /** A header: at goal from close in on the attack, else away from danger or on to a teammate. */
    static void header(ServerLevel level, Match m, Entity ball, @Nullable FootballEntity fb, VillageFolkEntity f, Side s, long now) {
        double[] b = uw(m, ball.position());
        double goalW = s.attack * (m.ground.halfLong + 0.6);
        RandomSource r = level.getRandom();
        double du, dw, speed;
        boolean atGoal = Math.abs(goalW - b[1]) < (m.ground.full ? 9 : 5);
        if (atGoal) {
            du = (r.nextDouble() * 2 - 1) * (m.ground.mouth - 0.3) - b[0];
            dw = goalW - b[1];
            speed = 0.7;
        } else {
            du = (r.nextDouble() - 0.5) * 4.0;
            dw = s.attack * 6.0;
            speed = 0.55;
        }
        double len = Math.sqrt(du * du + dw * dw);
        Vec3 dir = world(m, du / len, dw / len);
        double sp = SportSkills.spread(f, SportSkills.FOOTBALL);
        dir = turn(dir, r.nextGaussian() * Math.toRadians(6) * sp);
        touchBall(level, m, ball, fb, f, s, new Vec3(dir.x * speed, atGoal ? -0.05 : 0.18, dir.z * speed), Vec3.ZERO, FolkAction.Act.HEADER, now);
        if (atGoal) m.shots++;
    }

    /** The one on the ball, if it is a folk at the ball and ready: a shot, a pass, a dribble or a clearance. */
    static void carrier(ServerLevel level, Match m, Entity ball, @Nullable FootballEntity fb, long now) {
        if (m.possessor == null || m.possSide == null) return;
        VillageFolkEntity f = Football.live(level, m.possessor);
        if (f == null) return;                                     // a player plays for itself
        Side s = m.possSide;
        if (now - m.lastKickBy.getOrDefault(f.getUUID(), -1000L) < 9) return;
        Vec3 bp = ball.position();
        if (flat(f.position(), bp) > REACH || bp.y - f.getY() > 0.9) return;
        RandomSource r = level.getRandom();
        Ground g = m.ground;
        double[] b = uw(m, bp);
        double goalW = s.attack * (g.halfLong + 0.5);
        double dGoal = Math.hypot(b[0], goalW - b[1]);
        double press = nearestOpponent(level, m, s, bp);
        boolean keeper = f.getUUID().equals(s.keeper);
        double range = g.full ? 17.0 : 6.5;
        boolean ownThird = (b[1] * s.attack) < -g.halfLong * 0.45;
        if (keeper) {
            if (!pass(level, m, ball, fb, f, s, now, true)) clear(level, m, ball, fb, f, s, now);
            return;
        }
        if (dGoal < range && (r.nextDouble() < 0.14 + (range - dGoal) / range * 0.55 || press < 1.4 && dGoal < range * 0.75 || g.inBox(b[0], b[1], s.attack))) {
            shoot(level, m, ball, fb, f, s, now, 0.82 + r.nextDouble() * 0.18);
            return;
        }
        if (ownThird && press < 2.0 && r.nextInt(3) == 0) {
            if (!pass(level, m, ball, fb, f, s, now, true)) clear(level, m, ball, fb, f, s, now);
            return;
        }
        if ((press < 2.4 || r.nextInt(9) == 0) && pass(level, m, ball, fb, f, s, now, false)) return;
        dribble(level, m, ball, fb, f, s, now);
    }

    static double nearestOpponent(ServerLevel level, Match m, Side s, Vec3 at) {
        double best = 99;
        for (UUID u : m.other(s).players) {
            LivingEntity e = body(level, u);
            if (e != null) best = Math.min(best, flat(e.position(), at));
        }
        return best;
    }

    /**
     * A shot: at a corner of the goal away from the keeper, low or high, the curl that bends it in reckoned and the drag
     * on it; off true by the shooter's hand and by how hard it is pressed.
     */
    static void shoot(ServerLevel level, Match m, Entity ball, @Nullable FootballEntity fb, LivingEntity f, Side s, long now, double power) {
        RandomSource r = level.getRandom();
        Ground g = m.ground;
        Vec3 bp = ball.position();
        double[] b = uw(m, bp);
        double goalW = s.attack * (g.halfLong + 0.5 + FootballEntity.RADIUS + 0.3);
        LivingEntity k = body(level, m.other(s).keeper);
        double ku = k == null ? 0 : uw(m, k.position())[0];
        double side = ku > 0.3 ? -1 : ku < -0.3 ? 1 : (r.nextBoolean() ? 1 : -1);
        double aimU = side * (g.mouth - 0.38 - r.nextDouble() * 0.3);
        double high = r.nextDouble() < 0.55 ? 0.35 : Math.min(g.bar - 0.55, 1.35);
        double du = aimU - b[0], dw = goalW - b[1], d = Math.hypot(du, dw);
        double vh = Math.min(1.45, 0.72 + d * (g.full ? 0.045 : 0.07)) * power;
        double t = d / vh * (1.0 + BALL.drag * d * 0.5);
        double centreY = bp.y + FootballEntity.RADIUS, aimY = floorY(m) + high;
        double vy = (aimY - centreY) / t + 0.5 * BallPhysics.G * t;
        // The curl: sidespin about the upright that bends it back in to the corner; the aim set off by the bend.
        double curl = r.nextDouble() < 0.6 ? -side * 1.3 : 0.0;
        Vec3 dir = world(m, du / d, dw / d);
        if (curl != 0) {
            double lat = 0.5 * BALL.magnus * curl * vh * t * t;          // to the left of its way, for +ω_y
            Vec3 left = new Vec3(dir.z, 0, -dir.x);
            Vec3 aim = at(m, aimU, goalW).subtract(left.scale(lat));
            Vec3 d2 = new Vec3(aim.x - bp.x, 0, aim.z - bp.z).normalize();
            dir = d2;
        }
        double sp = SportSkills.spread(f, SportSkills.FOOTBALL) * (nearestOpponent(level, m, s, bp) < 1.3 ? 1.4 : 1.0);
        dir = turn(dir, r.nextGaussian() * Math.toRadians(3.2) * sp);
        vh *= 1.0 + r.nextGaussian() * 0.05 * sp;
        vy += r.nextGaussian() * 0.025 * sp;
        Vec3 vel = new Vec3(dir.x * vh, vy, dir.z * vh);
        Vec3 spinTo = new Vec3(0, curl, 0).add(new Vec3(dir.z, 0, -dir.x).scale(vy < 0.08 ? 1.2 : -0.5));
        touchBall(level, m, ball, fb, f, s, vel, spinTo, FolkAction.Act.KICK, now);
        m.shots++;
        if (f instanceof VillageFolkEntity vf && r.nextInt(4) == 0) Football.say(level, m, vf, FolkTalk.pick(r, "Shoot!", "Have that!", "Top corner!",
            "Get in there!", "Hit it!", "Bottom left!"));
    }

    /**
     * A pass: to the teammate best placed (further on, open, not too far), weighted to meet it where it is running, along
     * the ground; chipped over a man in the way, or when asked for in the air (a keeper's, a long ball). False if nobody is on.
     */
    static boolean pass(ServerLevel level, Match m, Entity ball, @Nullable FootballEntity fb, LivingEntity f, Side s, long now, boolean longBall) {
        RandomSource r = level.getRandom();
        Vec3 bp = ball.position();
        double[] b = uw(m, bp);
        LivingEntity best = null;
        double bestScore = -1.0, bestOpen = 0;
        for (UUID u : s.players) {
            if (u.equals(f.getUUID())) continue;
            LivingEntity t = body(level, u);
            if (t == null) continue;
            double[] q = uw(m, t.position());
            double d = Math.hypot(q[0] - b[0], q[1] - b[1]);
            if (d < 2.5 || d > (longBall ? 34 : m.ground.full ? 22 : 11)) continue;
            double forward = (q[1] - b[1]) * s.attack;
            double open = laneOpen(level, m, s, bp, t.position());
            double score = forward * 0.55 + Math.min(open, 4.0) * 1.1 - Math.abs(d - (m.ground.full ? 10 : 6)) * 0.12
                + (t instanceof Player ? 1.5 : 0) + r.nextDouble() * 0.8 - (u.equals(s.keeper) ? 3.0 : 0.0);
            if (m.ground.full && offsideAt(level, m, s, q[1], b[1])) score -= 5.0;
            if (score > bestScore) { bestScore = score; best = t; bestOpen = open; }
        }
        if (best == null) return false;
        Vec3 tp = best.position(), tv = best.getDeltaMovement();
        if (best instanceof Player) tv = new Vec3(best.getX() - best.xo, 0, best.getZ() - best.zo);
        double sp = SportSkills.spread(f, SportSkills.FOOTBALL);
        boolean chip = longBall || bestOpen < 0.9;
        Vec3 vel, spinTo;
        if (chip) {
            double d = flat(tp, bp);
            double angle = Math.toRadians(longBall ? 34 : 40);
            double v = Math.sqrt(BallPhysics.G * d / Math.sin(2 * angle)) * (1.0 + BALL.drag * d * 0.45);
            double tFly = 2 * v * Math.sin(angle) / BallPhysics.G;
            Vec3 aim = tp.add(tv.scale(Math.min(tFly, 40)));
            Vec3 dir = new Vec3(aim.x - bp.x, 0, aim.z - bp.z).normalize();
            dir = turn(dir, r.nextGaussian() * Math.toRadians(3.0) * sp);
            v *= 1.0 + r.nextGaussian() * 0.04 * sp;
            vel = new Vec3(dir.x * v * Math.cos(angle), v * Math.sin(angle), dir.z * v * Math.cos(angle));
            spinTo = new Vec3(-dir.z, 0, dir.x).scale(1.5);                 // backspin: it sits down where it lands
        } else {
            double[] meet = Aim.lead(BALL, BallPhysics.Surface.TURF, bp.x, bp.z, tp.x, tp.z, tv.x, tv.z, 0.13);
            Vec3 dir = new Vec3(meet[0] - bp.x, 0, meet[1] - bp.z);
            if (dir.lengthSqr() < 1.0E-6) return false;
            dir = dir.normalize();
            dir = turn(dir, r.nextGaussian() * Math.toRadians(2.4) * sp);
            double v = meet[2] * (1.0 + r.nextGaussian() * 0.05 * sp);
            vel = new Vec3(dir.x * v, 0.0, dir.z * v);
            spinTo = new Vec3(vel.z / BALL.radius, 0, -vel.x / BALL.radius);   // rolled true off the instep
        }
        double[] q = uw(m, tp);
        m.passOffside = m.ground.full && offsideAt(level, m, s, q[1], b[1]);
        touchBall(level, m, ball, fb, f, s, vel, spinTo, chip ? FolkAction.Act.KICK : FolkAction.Act.DRIBBLE, now);
        m.passTo = best.getUUID();
        m.lastPasser = f.getUUID();
        m.passes++;
        if (f instanceof VillageFolkEntity vf && r.nextInt(6) == 0) Football.say(level, m, vf, FolkTalk.pick(r,
            "Yours!", "On you go!", best instanceof Player p ? "Take it, " + p.getName().getString() + "!" : "Man on!", "Switch it!", "Go on!", "Run!"));
        return true;
    }

    /** How clear the way is from here to there: the nearest of the other side to the line between, in blocks. */
    static double laneOpen(ServerLevel level, Match m, Side s, Vec3 from, Vec3 to) {
        double best = 9.0;
        double lx = to.x - from.x, lz = to.z - from.z, len2 = lx * lx + lz * lz;
        for (UUID u : m.other(s).players) {
            LivingEntity e = body(level, u);
            if (e == null) continue;
            double ex = e.getX() - from.x, ez = e.getZ() - from.z;
            double t = len2 < 1.0E-6 ? 0 : Mth.clamp((ex * lx + ez * lz) / len2, 0.0, 1.0);
            double dx = ex - lx * t, dz = ez - lz * t;
            best = Math.min(best, Math.sqrt(dx * dx + dz * dz));
        }
        return best;
    }

    /** Is a teammate at {@code w} offside, the ball at {@code ballW}: in the other half, beyond the ball and the second-last man? */
    static boolean offsideAt(ServerLevel level, Match m, Side s, double w, double ballW) {
        if (w * s.attack <= 0 || w * s.attack <= ballW * s.attack) return false;
        double first = -99, second = -99;
        for (UUID u : m.other(s).players) {
            LivingEntity e = body(level, u);
            if (e == null) continue;
            double ew = uw(m, e.position())[1] * s.attack;
            if (ew > first) { second = first; first = ew; } else if (ew > second) second = ew;
        }
        return w * s.attack > second + 0.3;
    }

    /** A dribble: the ball pushed on ahead a touch, toward its goal, away from the nearest man. */
    static void dribble(ServerLevel level, Match m, Entity ball, @Nullable FootballEntity fb, VillageFolkEntity f, Side s, long now) {
        RandomSource r = level.getRandom();
        Vec3 bp = ball.position();
        double[] b = uw(m, bp);
        double goalW = s.attack * (m.ground.halfLong + 0.5);
        double du = -b[0] * 0.35, dw = goalW - b[1];
        double len = Math.hypot(du, dw);
        Vec3 dir = world(m, du / len, dw / len);
        // Away from the nearest man in front of it.
        LivingEntity near = null;
        double nd = 3.0;
        for (UUID u : m.other(s).players) {
            LivingEntity e = body(level, u);
            if (e != null && flat(e.position(), bp) < nd) { nd = flat(e.position(), bp); near = e; }
        }
        if (near != null) {
            Vec3 away = new Vec3(bp.x - near.getX(), 0, bp.z - near.getZ()).normalize();
            double side = away.x * dir.z - away.z * dir.x;               // which side of our way he is on
            dir = turn(dir, side > 0 ? -0.6 : 0.6);
        }
        // Not off the field: back toward the middle near a line.
        double[] q = uw(m, bp.add(dir.scale(2.0)));
        if (Math.abs(q[0]) > m.ground.halfWide - 0.8) dir = turn(dir, (q[0] > 0 ? 1 : -1) * (s.attack > 0 ? 0.7 : -0.7));
        dir = turn(dir, r.nextGaussian() * 0.12 * SportSkills.spread(f, SportSkills.FOOTBALL));
        double speed = 0.2 + skill(f) * 0.0012 + r.nextDouble() * 0.04;
        Vec3 vel = new Vec3(dir.x * speed, 0, dir.z * speed);
        touchBall(level, m, ball, fb, f, s, vel, new Vec3(vel.z / BALL.radius, 0, -vel.x / BALL.radius), FolkAction.Act.DRIBBLE, now);
    }

    /** A clearance: hoofed high and long up the field, toward a touchline. */
    static void clear(ServerLevel level, Match m, Entity ball, @Nullable FootballEntity fb, LivingEntity f, Side s, long now) {
        RandomSource r = level.getRandom();
        double du = (r.nextDouble() * 2 - 1) * 0.7, dw = s.attack;
        double len = Math.hypot(du, dw);
        Vec3 dir = world(m, du / len, dw / len);
        double vh = m.ground.full ? 0.95 + r.nextDouble() * 0.25 : 0.55;
        double vy = m.ground.full ? 0.45 + r.nextDouble() * 0.1 : 0.28;
        touchBall(level, m, ball, fb, f, s, new Vec3(dir.x * vh, vy, dir.z * vh), new Vec3(-dir.z, 0, dir.x).scale(1.0), FolkAction.Act.KICK, now);
        if (f instanceof VillageFolkEntity vf && r.nextInt(3) == 0) Football.say(level, m, vf, FolkTalk.pick(r, "Clear it!", "Away!", "Get rid!",
            "Row Z!", "Anywhere!", "Out of here!"));
    }

    /** The ball struck by a folk: its velocity and spin, the move on its body, the touch counted. */
    static void touchBall(ServerLevel level, Match m, Entity ball, @Nullable FootballEntity fb, LivingEntity f, Side s, Vec3 vel, Vec3 spinTo,
                          @Nullable FolkAction.Act act, long now) {
        if (fb != null) {
            if (fb.held()) fb.hold(null);
            fb.kick(vel, spinTo, f);
        } else {
            ball.setDeltaMovement(vel);
            ball.hasImpulse = true;
            level.playSound(null, ball.blockPosition(), SoundEvents.SLIME_SQUISH_SMALL, SoundSource.NEUTRAL, 0.7F, 1.0F);
        }
        f.swing(InteractionHand.MAIN_HAND);
        if (f instanceof VillageFolkEntity vf) {
            if (act != null) FolkAction.play(vf, act, act == FolkAction.Act.DRIBBLE ? 7 : act == FolkAction.Act.HEADER ? 16 : 15);
            vf.getLookControl().setLookAt(ball, 30.0F, 30.0F);
            SportSkills.gain(vf, SportSkills.FOOTBALL, 1);
        }
        m.lastTouch = f.getUUID();
        m.lastTouchSide = s;
        m.lastKick = now;
        m.lastKickBy.put(f.getUUID(), now);
        m.touchAt.put(f.getUUID(), now);
        m.kicks++;
        if (m.phase != PLAY && m.phase != HALF_TIME) m.phase = PLAY;
    }

    /** A way turned about the upright by so many radians (left for +). */
    static Vec3 turn(Vec3 d, double a) {
        double c = Math.cos(a), s = Math.sin(a);
        return new Vec3(d.x * c + d.z * s, d.y, -d.x * s + d.z * c);
    }

    // ------------------------------------------------------------------ tackles, fouls, offside

    static void tackles(ServerLevel level, Match m, Entity ball, @Nullable FootballEntity fb, long now) {
        if (m.possessor == null || m.possSide == null) return;
        LivingEntity carrier = body(level, m.possessor);
        if (carrier == null) return;
        Side def = m.other(m.possSide);
        RandomSource r = level.getRandom();
        for (UUID u : def.players) {
            VillageFolkEntity t = Football.live(level, u);
            if (t == null || u.equals(def.keeper) && !m.ground.inBox(uw(m, t.position())[0], uw(m, t.position())[1], -def.attack)) continue;
            if (flat(t.position(), carrier.position()) > 1.25 || flat(t.position(), ball.position()) > 1.5) continue;
            if (now - m.touchAt.getOrDefault(u, -1000L) < 14) continue;
            m.touchAt.put(u, now);
            double p = Mth.clamp(0.38 + (skill(t) - skill(carrier)) * 0.012, 0.12, 0.75);
            if (r.nextDouble() < p) {
                // Won: poked away toward its own side's attack.
                Vec3 dir = world(m, (r.nextDouble() - 0.5), def.attack).normalize();
                touchBall(level, m, ball, fb, t, def, new Vec3(dir.x * 0.3, 0.04, dir.z * 0.3), Vec3.ZERO, FolkAction.Act.KICK, now);
                m.tackles++;
                m.possessor = null;
                if (r.nextInt(4) == 0) Football.say(level, m, t, FolkTalk.pick(r, "Mine!", "Got it!", "Not today.", "Too slow!", "Thank you very much.", "Off you go."));
                SportSkills.gain(t, SportSkills.FOOTBALL, 2);
            } else if (r.nextDouble() < 0.16) {
                foul(level, m, t, def, carrier);
            }
            return;
        }
    }

    /** A foul: a free kick where it happened, or a penalty in the box. */
    static void foul(ServerLevel level, Match m, VillageFolkEntity by, Side bySide, LivingEntity on) {
        m.fouls++;
        Side to = m.other(bySide);
        double[] q = uw(m, on.position());
        RandomSource r = level.getRandom();
        VillageFolkEntity ref = Football.live(level, m.referee);
        if (m.ground.inBox(q[0], q[1], -bySide.attack)) {
            restart(level, m, PENALTY, to, 0, -bySide.attack * (m.ground.halfLong - m.ground.spot));
            if (ref != null) Football.say(level, m, ref, FolkTalk.pick(r, "Penalty!", "That's a penalty.", "On the spot!", "In the box: penalty.",
                "He's brought him down. Penalty.", "No question. Penalty."));
        } else {
            restart(level, m, FREE_KICK, to, Mth.clamp(q[0], -m.ground.halfWide + 0.8, m.ground.halfWide - 0.8),
                Mth.clamp(q[1], -m.ground.halfLong + 1.0, m.ground.halfLong - 1.0));
            if (ref != null) Football.say(level, m, ref, FolkTalk.pick(r, "Foul! Free kick.", "Late, that. Free kick.", "Through the back. Free kick.",
                "I saw that. Free kick.", "Play to the whistle. Free kick.", "Again? Free kick."));
        }
        Football.say(level, m, by, FolkTalk.pick(r, "I got the ball!", "He dived!", "Never!", "What? Where?", "All ball, that.", "Come off it, ref."));
    }

    static void offside(ServerLevel level, Match m, VillageFolkEntity f) {
        m.offsides++;
        Side s = m.sideOf(f.getUUID());
        if (s == null) return;
        double[] q = uw(m, f.position());
        restart(level, m, FREE_KICK, m.other(s), Mth.clamp(q[0], -m.ground.halfWide + 0.8, m.ground.halfWide - 0.8),
            Mth.clamp(q[1], -m.ground.halfLong + 1.0, m.ground.halfLong - 1.0));
        VillageFolkEntity ref = Football.live(level, m.referee);
        if (ref != null) Football.say(level, m, ref, FolkTalk.pick(level.getRandom(), "Offside!", "Flag's up. Offside.", "He was off. Free kick.",
            "Offside, by a yard.", "Too early. Offside.", "Offside. Hold your run."));
    }

    // ------------------------------------------------------------------ the keepers

    /** Each keeper's eye on a shot coming: across, a dive at full stretch, a catch or a parry, if it can get there. */
    static void saves(ServerLevel level, Match m, Entity ball, @Nullable FootballEntity fb, long now) {
        if (now < m.quietUntil) return;
        Vec3 v = ball.getDeltaMovement();
        double[] lv = local(m, v);
        double[] b = uw(m, ball.position());
        Ground g = m.ground;
        RandomSource r = level.getRandom();
        for (Side s : new Side[]{ m.home, m.away }) {
            VillageFolkEntity k = Football.live(level, s.keeper);
            if (k == null) continue;
            int end = -s.attack;
            if (lv[1] * end < 0.15) continue;                          // not coming this way, or not fast
            double line = end * (g.halfLong + 0.5);
            double t = (line - b[1]) / lv[1];
            if (t < 0 || t > 32) continue;
            double uCross = b[0] + lv[0] * t;
            double hCross = ball.getY() + v.y * t - 0.5 * BallPhysics.G * t * t - floorY(m);
            if (Math.abs(uCross) > g.mouth + 0.7 || hCross > g.bar + 0.4) continue;
            double[] kq = uw(m, k.position());
            if (Math.abs(kq[1] - line) > 4.0) continue;
            int lvl = skill(k);
            double react = 3.0 - lvl / 25.0;
            double reach = 0.9 + 1.7 * (0.6 + lvl / 125.0);
            double need = Math.abs(uCross - kq[0]);
            if (t < react || need > reach * Math.min(1.0, (t - react) / 6.0 + 0.55)) continue;
            m.quietUntil = now + 18;
            double speed = v.length();
            double p = 0.84 - speed * 0.22 - need / reach * 0.28 + lvl * 0.004;
            boolean dive = need > 0.7;
            if (dive) {
                FolkAction.play(k, FolkAction.Act.DIVE, 28);
                Vec3 lat = world(m, Math.signum(uCross - kq[0]), 0);
                k.push(lat.x * 0.45, 0.12, lat.z * 0.45);
                k.hurtMarked = true;
            }
            if (r.nextDouble() > p) {
                if (r.nextInt(3) == 0) Football.say(level, m, k, FolkTalk.pick(r, "No!", "Oh, come on!", "Too quick.", "I had it covered.", "Wasn't that wide?", "Unstoppable, that."));
                return;                                                  // beaten
            }
            m.saves++;
            SportSkills.gain(k, SportSkills.FOOTBALL, 3);
            if (fb != null && speed < 0.95 && r.nextDouble() < 0.5 + lvl * 0.008) {
                // Caught: held, then thrown or kicked out.
                fb.hold(k);
                m.keeperHolding = k.getUUID();
                m.phase = KEEPER;
                m.phaseAt = now;
                m.restartBy = s.attack;
                m.lastTouch = k.getUUID();
                m.lastTouchSide = s;
                m.lastKick = now;
                if (r.nextInt(2) == 0) Football.say(level, m, k, FolkTalk.pick(r, "Mine!", "Got it!", "Safe hands.", "Easy.", "Is that all?", "Keeper's!"));
            } else {
                // Parried: out away from the goal and wide.
                Vec3 away = world(m, Math.signum(uCross == 0 ? 1 : uCross) * (0.35 + r.nextDouble() * 0.3), s.attack * (0.3 + r.nextDouble() * 0.2));
                touchBall(level, m, ball, fb, k, s, new Vec3(away.x, 0.18 + r.nextDouble() * 0.12, away.z), Vec3.ZERO, null, now);
            }
            return;
        }
    }

    /** The keeper with the ball in its hands: a moment, then thrown to a free defender or kicked long. */
    static void keeperBall(ServerLevel level, Match m, Entity ball, @Nullable FootballEntity fb, long now) {
        VillageFolkEntity k = Football.live(level, m.keeperHolding);
        Side s = k == null ? null : m.sideOf(k.getUUID());
        if (k == null || s == null || fb == null) {
            m.keeperHolding = null;
            m.phase = PLAY;
            if (fb != null && fb.held()) fb.hold(null);
            return;
        }
        if (now - m.phaseAt < 40) return;
        m.keeperHolding = null;
        fb.hold(null);
        Vec3 hands = k.position().add(Vec3.directionFromRotation(0, k.getYRot()).scale(0.6)).add(0, 1.0, 0);
        fb.setPos(hands.x, hands.y, hands.z);
        RandomSource r = level.getRandom();
        if (r.nextBoolean() && pass(level, m, ball, fb, k, s, now, true)) {
            FolkAction.play(k, FolkAction.Act.THROW_IN, 20);
        } else {
            clear(level, m, ball, fb, k, s, now);
        }
        m.phase = PLAY;
    }

    // ------------------------------------------------------------------ goals and the ball out

    /** A goal at that end: to the side attacking it; the scorer named (an own goal if the other side touched it last). */
    static void goal(ServerLevel level, Match m, Entity ball, int end) {
        Side scored = m.home.attack == end ? m.home : m.away, let = m.other(scored);
        scored.goals++;
        VillageFolkEntity by = Football.live(level, m.lastTouch);
        Player kicker = by == null && m.lastTouch != null ? level.getPlayerByUUID(m.lastTouch) : null;
        boolean own = by != null && !scored.has(by.getUUID()) || kicker != null && !scored.has(kicker.getUUID()) && let.has(kicker.getUUID());
        String who = own ? "an own goal" : by != null ? by.displayNameCap() : kicker != null ? kicker.getName().getString() : "a scramble";
        scored.scorers.add(who);
        if (m.lastTouch != null && !own) m.goalsBy.merge(m.lastTouch, 1, Integer::sum);
        RandomSource r = level.getRandom();
        if (kicker instanceof ServerPlayer sp && !own) {
            int n = m.goalsBy.getOrDefault(sp.getUUID(), 0);
            sp.sendSystemMessage(Component.literal((n == 3 ? "HAT-TRICK! " : "GOAL! ") + "You scored for " + scored.name + ": " + m.score() + ".")
                .withStyle(net.minecraft.ChatFormatting.GOLD));
            PlayerSport.grant(sp, PlayerSport.FIRST_GOAL);
            if (n >= 3) PlayerSport.grant(sp, PlayerSport.HAT_TRICK);
            PlayerSport.moved(sp, FolkAction.Act.CELEBRATE, 40);
        }
        Vec3 g = ball.position();
        level.sendParticles(ParticleTypes.HAPPY_VILLAGER, g.x, g.y + 0.5, g.z, 24, 0.8, 0.5, 0.8, 0.1);
        level.sendParticles(ParticleTypes.FIREWORK, g.x, g.y + 1.2, g.z, 30, 0.6, 0.6, 0.6, 0.08);
        level.playSound(null, BlockPos.containing(g), SoundEvents.VILLAGER_CELEBRATE, SoundSource.NEUTRAL, 1.0F, 1.0F);
        level.playSound(null, BlockPos.containing(g), SoundEvents.FIREWORK_ROCKET_TWINKLE, SoundSource.NEUTRAL, 0.8F, 1.0F);
        if (by != null && !own) {
            FolkAction.play(by, r.nextInt(3) == 0 ? FolkAction.Act.KNEE_SLIDE : FolkAction.Act.CELEBRATE, 46);
            Football.say(level, m, by, FolkTalk.pick(r, "GOAL!", "Get in!", "Did you see that?", "In the net!", "Who else?", "Write that down!"));
            by.persona().remember(level.getDayTime() / 24000L, "I scored for " + scored.name + " against " + let.name, 3);
            SportSkills.gain(by, SportSkills.FOOTBALL, 5);
        }
        for (UUID u : scored.players) {
            VillageFolkEntity mate = Football.live(level, u);
            if (mate != null && mate != by && r.nextInt(2) == 0) FolkAction.play(mate, FolkAction.Act.CHEER, 36);
        }
        for (Map.Entry<UUID, Boolean> e : m.watching.entrySet()) {
            if (!e.getValue() || r.nextInt(3) != 0) continue;
            VillageFolkEntity w = Football.live(level, e.getKey());
            if (w != null && scored.name.equals(Football.cheersFor(w, m))) {
                Football.say(level, m, w, chant(r, scored.name));
                FolkAction.play(w, FolkAction.Act.CHEER, 36);
                w.getJumpControl().jump();
            }
            // Seen with its own eyes: something to tell (gossip is what was witnessed).
            if (w != null && !own && w.distanceToSqr(g) < 40.0 * 40.0) {
                w.persona().remember(level.getDayTime() / 24000L, "I saw " + who + " score for " + scored.name + " against " + let.name, 1);
            }
        }
        m.lastTouch = null;
        restart(level, m, KICKOFF, let, 0, 0);
        m.quietUntil = level.getGameTime() + 40;
    }

    /** The crowd's song for a goal. */
    static String chant(RandomSource r, String side) {
        String s = League.capital(side);
        return FolkTalk.pick(r, "Goal! Come on, " + side + "!", "Yes! Get in!", "What a goal!", s + "! " + s + "! " + s + "!",
            "We've only got the one song and it's this one!", "Easy! Easy!", "Is that the best you've got?", "Same again! Same again!",
            "Who needs the cup when you've got " + side + "?", "And that's why we came!");
    }

    /** Over a line: a throw-in, a corner or a goal kick on the big pitch; in the cage a kick-in. */
    static void out(ServerLevel level, Match m, Entity ball) {
        Ground g = m.ground;
        double[] b = uw(m, ball.position());
        Side last = m.lastTouchSide == null ? m.away : m.lastTouchSide;
        Side to = m.other(last);
        if (!g.full) {
            restart(level, m, THROW_IN, to, Mth.clamp(b[0], -g.halfWide + 0.8, g.halfWide - 0.8), Mth.clamp(b[1], -g.halfLong + 1.5, g.halfLong - 1.5));
            return;
        }
        if (Math.abs(b[0]) > g.halfWide + 0.5) {
            restart(level, m, THROW_IN, to, Math.signum(b[0]) * (g.halfWide + 0.3), Mth.clamp(b[1], -g.halfLong + 0.5, g.halfLong - 0.5));
            return;
        }
        int end = b[1] > 0 ? 1 : -1;
        Side defending = m.home.attack == -end ? m.home : m.away;
        if (last == defending) {
            m.corners++;
            restart(level, m, CORNER, m.other(defending), Math.signum(b[0] == 0 ? 1 : b[0]) * (g.halfWide - 0.2), end * (g.halfLong - 0.2));
        } else {
            restart(level, m, GOAL_KICK, defending, Math.signum(b[0] == 0 ? 1 : b[0]) * (g.areaWide * 0.6), end * (g.halfLong - g.areaDeep * 0.6));
        }
    }

    // ------------------------------------------------------------------ restarts taken

    static void restartTick(ServerLevel level, Match m, Entity ball, @Nullable FootballEntity fb, long now) {
        Side by = sideBy(m, m.restartBy);
        Vec3 spot = at(m, m.restartU, m.restartW);
        LivingEntity taker = body(level, m.taker);
        if (taker == null) {
            m.taker = takerFor(level, m, m.phase, by, m.restartU, m.restartW);
            taker = body(level, m.taker);
            if (taker == null) {
                m.phase = PLAY;
                return;
            }
        }
        // The ball kept on its spot till it is taken.
        if (flat(ball.position(), spot) > 0.6 && now - m.phaseAt > 5) Football.place(m, ball, m.restartU, m.restartW);
        long wait = switch (m.phase) {
            case KICKOFF -> 40;
            case PENALTY -> 60;
            case CORNER, FREE_KICK -> 34;
            default -> 24;
        };
        if (taker instanceof Player) {
            if (now - m.phaseAt > 260) m.phase = PLAY;             // a player who will not take it: play on
            return;
        }
        VillageFolkEntity f = (VillageFolkEntity) taker;
        long waited = now - m.phaseAt;
        if (waited > 200 && flat(f.position(), spot) > REACH + 0.2) {
            // Held up getting there: whoever of its side is nearest now takes it; too long, and the referee waves play on.
            if (waited > 480) { m.phase = PLAY; return; }
            if (waited % 40 == 0) m.taker = takerFor(level, m, m.phase, by, m.restartU, m.restartW);
            return;
        }
        if (waited < wait || flat(f.position(), spot) > REACH + 0.2) return;
        RandomSource r = level.getRandom();
        Ground g = m.ground;
        switch (m.phase) {
            case KICKOFF -> {
                if (!pass(level, m, ball, fb, f, by, now, false)) dribble(level, m, ball, fb, f, by, now);
            }
            case THROW_IN -> {
                if (g.boards) {
                    if (!pass(level, m, ball, fb, f, by, now, false)) dribble(level, m, ball, fb, f, by, now);
                } else {
                    // Over the head with both hands, to a teammate, from the line.
                    FolkAction.play(f, FolkAction.Act.THROW_IN, 24);
                    Vec3 head = f.position().add(0, 1.9, 0);
                    ball.setPos(head.x, head.y - FootballEntity.RADIUS, head.z);
                    if (!pass(level, m, ball, fb, f, by, now, true)) clear(level, m, ball, fb, f, by, now);
                    FolkAction.play(f, FolkAction.Act.THROW_IN, 24);
                }
            }
            case CORNER -> {
                // A cross into the box, curled in toward the penalty spot.
                int end = m.restartW > 0 ? 1 : -1;
                Vec3 aim = at(m, (r.nextDouble() * 2 - 1) * 2.5, end * (g.halfLong - g.spot * 0.85));
                Vec3 bp = ball.position();
                double d = flat(aim, bp);
                double vy = 0.4 + r.nextDouble() * 0.06, tFly = 2 * vy / BallPhysics.G;
                double vh = d / tFly * (1.0 + BALL.drag * d * 0.5);
                Vec3 dir = new Vec3(aim.x - bp.x, 0, aim.z - bp.z).normalize();
                dir = turn(dir, r.nextGaussian() * Math.toRadians(4) * SportSkills.spread(f, SportSkills.FOOTBALL));
                touchBall(level, m, ball, fb, f, by, new Vec3(dir.x * vh, vy, dir.z * vh), new Vec3(0, (m.restartU > 0 ? 1 : -1) * end * 1.1, 0),
                    FolkAction.Act.KICK, now);
                if (r.nextInt(2) == 0) Football.say(level, m, f, FolkTalk.pick(r, "Far post!", "Attack it!", "Get your heads on it!", "Near post!",
                    "Somebody get on the end of this.", "In it goes."));
            }
            case GOAL_KICK -> {
                if (!pass(level, m, ball, fb, f, by, now, true)) clear(level, m, ball, fb, f, by, now);
            }
            case FREE_KICK -> {
                double[] b = uw(m, ball.position());
                double dGoal = Math.hypot(b[0], by.attack * (g.halfLong + 0.5) - b[1]);
                if (dGoal < (g.full ? 18 : 7)) shoot(level, m, ball, fb, f, by, now, 0.9);
                else if (!pass(level, m, ball, fb, f, by, now, false)) clear(level, m, ball, fb, f, by, now);
            }
            case PENALTY -> shoot(level, m, ball, fb, f, by, now, 0.92);
            default -> m.phase = PLAY;
        }
        m.phase = PLAY;
    }

    /** A player's touch in a match (FootballEntity.playerKick): its side's, and play on. */
    static void touched(ServerLevel level, Match m, Player p) {
        Side s = m.sideOf(p.getUUID());
        m.lastTouch = p.getUUID();
        m.lastKick = level.getGameTime();
        if (s != null) m.lastTouchSide = s;
        m.possessor = null;
        if (m.phase != PLAY && m.phase != HALF_TIME && m.phase != KEEPER) m.phase = PLAY;
        SportSkills.gain(p, SportSkills.FOOTBALL, 1);
    }

    // ------------------------------------------------------------------ where everybody goes

    /** The formation's lines for so many outfield players: 0 defence, 1 midfield, 2 attack. */
    static int line(int i, int outfield) {
        int[][] shapes = {
            {}, { 2 }, { 0, 2 }, { 0, 1, 2 }, { 0, 0, 1, 2 }, { 0, 0, 1, 2, 2 }, { 0, 0, 0, 1, 1, 2 }, { 0, 0, 0, 1, 1, 2, 2 },
            { 0, 0, 0, 0, 1, 1, 2, 2 }, { 0, 0, 0, 0, 1, 1, 1, 2, 2 }, { 0, 0, 0, 0, 1, 1, 1, 1, 2, 2 }
        };
        int[] sh = shapes[Math.min(outfield, 10)];
        return i < sh.length ? sh[i] : 1;
    }

    /** A player's place in its side's shape: {across, along} with its own goal at the far end (negative along), unshifted. */
    static double[] slot(Match m, Side s, UUID u) {
        Ground g = m.ground;
        List<UUID> out = new ArrayList<>();
        for (UUID p : s.players) if (!p.equals(s.keeper)) out.add(p);
        int i = out.indexOf(u), n = out.size();
        if (i < 0) return new double[]{ 0, -(g.halfLong - 0.7) };
        int ln = line(i, n);
        int inLine = 0, lineSize = 0;
        for (int j = 0; j < n; j++) {
            if (line(j, n) != ln) continue;
            if (j < i) inLine++;
            lineSize++;
        }
        double w = ln == 0 ? -0.55 * g.halfLong : ln == 1 ? -0.15 * g.halfLong : 0.18 * g.halfLong;
        double spread = g.halfWide * 0.75;
        double u2 = lineSize <= 1 ? 0 : -spread + 2 * spread * inLine / (lineSize - 1.0);
        return new double[]{ u2, w };
    }

    /** Where a player stands at the kick-off: in its own half, in its place in the shape; the keeper on its goal line. */
    static Vec3 startSpot(Match m, Side s, int i) {
        if (i < 0 || i >= s.players.size()) return at(m, 0, -s.attack * 2);
        UUID u = s.players.get(i);
        if (u.equals(s.keeper)) return at(m, 0, -s.attack * (m.ground.halfLong - 0.7));
        double[] q = slot(m, s, u);
        double w = Math.min(q[1], -1.6);
        return at(m, q[0], w * s.attack);
    }

    /** Every few ticks: where each folk on the field is to go, and how fast. */
    static void intents(ServerLevel level, Match m, Entity ball, long now) {
        Ground g = m.ground;
        Vec3 bp = ball.position();
        double[] b = uw(m, bp);
        Vec3 bv = ball.getDeltaMovement();
        for (Side s : new Side[]{ m.home, m.away }) {
            Side o = m.other(s);
            UUID chaser = nearestOf(level, s, bp, true);
            boolean ours = m.possSide == s;
            for (UUID u : s.players) {
                VillageFolkEntity f = Football.live(level, u);
                if (f == null) continue;
                double tu, tw, speed = 1.05;
                boolean keeper = u.equals(s.keeper);
                double[] q = slot(m, s, u);
                if (m.phase == HALF_TIME || m.phase == KICKOFF && !u.equals(m.taker)) {
                    Vec3 st = startSpot(m, s, s.players.indexOf(u));
                    double[] sq = uw(m, st);
                    tu = sq[0];
                    tw = sq[1];
                    if (m.phase == KICKOFF && s.attack == m.restartBy && line(Math.max(0, s.players.indexOf(u)), s.players.size()) == 2) tw = -s.attack * 0.8;
                    speed = 0.95;
                } else if (m.phase != PLAY && m.phase != KEEPER && u.equals(m.taker)) {
                    // Up behind the ball, ready to take it.
                    double back = s.attack * 0.7;
                    tu = m.restartU;
                    tw = m.restartW - back;
                    if (m.phase == THROW_IN && g.full) { tu = m.restartU; tw = m.restartW; }
                    speed = 1.2;
                } else if (keeper) {
                    double[] kq = keeperSpot(m, s, b);
                    tu = kq[0];
                    tw = kq[1];
                    speed = 1.2;
                    if (m.phase == PLAY && m.possSide != s && g.inBox(b[0], b[1], -s.attack) && bv.length() < 0.3) {
                        tu = b[0]; tw = b[1];                            // off its line for a loose ball in the box
                        speed = 1.35;
                    }
                } else if (m.phase == PLAY && u.equals(m.possessor)) {
                    // On the ball: behind it, the way it is going.
                    double goalW = s.attack * (g.halfLong + 0.5);
                    double du = -b[0], dw = goalW - b[1], len = Math.max(0.1, Math.hypot(du, dw));
                    tu = b[0] - du / len * 0.45;
                    tw = b[1] - dw / len * 0.45;
                    speed = 1.25;
                } else if (m.phase == PLAY && u.equals(chaser) && !ours) {
                    // After the ball: where it will be.
                    Vec3 ahead = bp.add(bv.scale(Math.min(10, 2 + bv.length() * 12)));
                    double[] aq = uw(m, ahead);
                    tu = aq[0];
                    tw = aq[1];
                    speed = 1.35;
                } else if (u.equals(m.passTo) && bv.horizontalDistance() > 0.06) {
                    // A pass coming to it: on to meet it.
                    Vec3 ahead = bp.add(bv.scale(8));
                    double[] aq = uw(m, ahead);
                    tu = aq[0];
                    tw = aq[1];
                    speed = 1.25;
                } else if (ours) {
                    // In possession: the shape pushed up and spread; the forwards run on, onside.
                    tu = q[0] * 1.1 + (b[0] - q[0]) * 0.15;
                    tw = s.attack * (q[1] + g.halfLong * 0.22) + (b[1] - s.attack * q[1]) * 0.25;
                    if (line(Math.max(0, outIndex(s, u)), s.players.size() - (s.keeper != null ? 1 : 0)) == 2) {
                        tw = b[1] + s.attack * (g.full ? 7.0 : 3.0);
                        if (g.full) {
                            double lastMan = secondLast(level, m, o, s.attack);
                            if (tw * s.attack > lastMan - 0.4) tw = s.attack * (lastMan - 0.4);
                        }
                    }
                    speed = 1.1;
                } else {
                    // Without it: goal-side of the nearest man, else the shape dropped back and drawn to the ball.
                    LivingEntity mark = markFor(level, m, s, f);
                    if (mark != null) {
                        double[] mq = uw(m, mark.position());
                        double ownW = -s.attack * (g.halfLong + 0.5);
                        double du = 0 - mq[0], dw = ownW - mq[1], len = Math.max(0.1, Math.hypot(du, dw));
                        tu = mq[0] + du / len * 1.2;
                        tw = mq[1] + dw / len * 1.2;
                        speed = 1.15;
                    } else {
                        tu = q[0] * 0.85 + (b[0] - q[0]) * 0.3;
                        tw = s.attack * (q[1] - g.halfLong * 0.08) + (b[1] - s.attack * q[1]) * 0.3;
                    }
                }
                // Stand off a restart the other side is taking; stay out of the box at a penalty.
                if (m.phase == FREE_KICK || m.phase == CORNER || m.phase == GOAL_KICK || m.phase == THROW_IN) {
                    if (m.restartBy != s.attack && Math.hypot(tu - m.restartU, tw - m.restartW) < 3.0) {
                        double du = tu - m.restartU, dw = tw - m.restartW, len = Math.max(0.1, Math.hypot(du, dw));
                        tu = m.restartU + du / len * 3.0;
                        tw = m.restartW + dw / len * 3.0;
                    }
                }
                if (m.phase == PENALTY && !u.equals(m.taker) && !keeper) {
                    int pen = m.restartW > 0 ? 1 : -1;
                    if (tw * pen > g.halfLong - g.boxDeep - 1.0) tw = pen * (g.halfLong - g.boxDeep - 1.5);
                }
                if (m.phase == PENALTY && keeper && m.restartBy != s.attack) {
                    tu = 0;
                    tw = -s.attack * (g.halfLong + 0.2);
                }
                tu = Mth.clamp(tu, -g.halfWide - (g.full ? 1.0 : 0.0), g.halfWide + (g.full ? 1.0 : 0.0));
                tw = Mth.clamp(tw, -g.halfLong - 0.4, g.halfLong + 0.4);
                Vec3 to = at(m, tu, tw);
                m.intent.put(u, new double[]{ to.x, to.y, to.z, speed });
            }
        }
    }

    static int outIndex(Side s, UUID u) {
        int i = 0;
        for (UUID p : s.players) {
            if (p.equals(s.keeper)) continue;
            if (p.equals(u)) return i;
            i++;
        }
        return -1;
    }

    /** The keeper's place: on the line between the ball and the middle of its goal, a step or two off the line. */
    static double[] keeperSpot(Match m, Side s, double[] b) {
        Ground g = m.ground;
        double ownW = -s.attack * (g.halfLong + 0.3);
        double du = b[0], dw = b[1] - ownW;
        double len = Math.max(0.1, Math.hypot(du, dw));
        double off = Math.min(g.full ? 2.2 : 1.2, len / 3.0);
        double u = Mth.clamp(du / len * off, -g.mouth + 0.3, g.mouth - 0.3);
        double w = ownW + dw / len * off;
        return new double[]{ u, w };
    }

    /** The other side's second-last man (the offside line), along this attack. */
    static double secondLast(ServerLevel level, Match m, Side def, int attack) {
        double first = -99, second = -99;
        for (UUID u : def.players) {
            LivingEntity e = body(level, u);
            if (e == null) continue;
            double w = uw(m, e.position())[1] * attack;
            if (w > first) { second = first; first = w; } else if (w > second) second = w;
        }
        return Math.max(0.0, second);
    }

    /** The man for a defender to mark: the nearest of the other side's outfield players not already marked by a nearer. */
    @Nullable
    static LivingEntity markFor(ServerLevel level, Match m, Side s, VillageFolkEntity f) {
        Side o = m.other(s);
        LivingEntity best = null;
        double bd = (m.ground.full ? 12.0 : 6.0);
        for (UUID u : o.players) {
            if (u.equals(o.keeper)) continue;
            LivingEntity e = body(level, u);
            if (e == null) continue;
            double d = flat(e.position(), f.position());
            if (d >= bd) continue;
            // Is a teammate nearer to him?
            boolean taken = false;
            for (UUID t : s.players) {
                if (t.equals(f.getUUID()) || t.equals(s.keeper)) continue;
                LivingEntity te = body(level, t);
                if (te != null && flat(te.position(), e.position()) < d - 0.5) { taken = true; break; }
            }
            if (!taken) { bd = d; best = e; }
        }
        return best;
    }

    /** The nearest of a side to a point (outfield only, if asked). */
    @Nullable
    static UUID nearestOf(ServerLevel level, Side s, Vec3 p, boolean outfield) {
        UUID best = null;
        double bd = Double.MAX_VALUE;
        for (UUID u : s.players) {
            if (outfield && u.equals(s.keeper)) continue;
            LivingEntity e = body(level, u);
            if (e == null) continue;
            double d = flat2(e.position(), p);
            if (d < bd) { bd = d; best = u; }
        }
        return best;
    }

    /** A folk in the match: to where it is told, looking at the ball (Football.hold, from its own tick). */
    static void player(VillageFolkEntity f, ServerLevel level, Match m) {
        Side s = m.sideOf(f.getUUID());
        if (s == null) return;
        boolean keeper = f.getUUID().equals(s.keeper);
        SportHands.keepClear(f);                                      // [sportfix] nothing in its hands on the pitch
        f.hobbyNow = (m.tour != null ? "playing football for " + s.name + " against " + m.other(s).name
            : "playing football for " + s.name + (keeper ? ", in goal" : m.ground.full ? " on the big pitch" : " in the cage"));
        f.lastLeisureTick = f.tickCount;
        if (f.getTarget() != null) return;
        long now = level.getGameTime();
        Entity ball = Football.ball(level, m);
        Vec3 to;
        double speed;
        if (m.stage == Football.GATHERING || ball == null) {
            to = startSpot(m, s, s.players.indexOf(f.getUUID()));
            speed = 0.9;
        } else {
            double[] in = m.intent.get(f.getUUID());
            if (in == null) {
                to = startSpot(m, s, s.players.indexOf(f.getUUID()));
                speed = 1.0;
            } else {
                to = new Vec3(in[0], in[1], in[2]);
                speed = in[3];
            }
            if (!(ball instanceof FootballEntity fb && fb.holder() == f)) f.getLookControl().setLookAt(ball, 30.0F, 30.0F);
        }
        double d = f.position().distanceToSqr(to.x, f.getY(), to.z);
        if (d > 0.3 && (now - m.pathAt.getOrDefault(f.getUUID(), -1000L) >= 6 || f.getNavigation().isDone() || Sport.ledAway(f, to))) {
            Sport.walk(f, to, speed);                                // [sportfix] in stretches from far off
            m.pathAt.put(f.getUUID(), now);
        } else if (d <= 0.3) {
            f.getNavigation().stop();
        }
        if (m.stage == Football.PLAYING && level.getRandom().nextInt(1100) == 0) {
            Football.say(level, m, f, FolkTalk.pick(level.getRandom(), "Pass it!", "Man on!", "Over here!", "Come on, " + s.name + "!", "Keep it moving!",
                "Time! You've got time!", "Squeeze up!", "Mark up!"));
        }
    }

    /** The referee: a few blocks off the ball, inside the field, watching it. */
    static void refereeMoves(ServerLevel level, Match m, Entity ball) {
        VillageFolkEntity ref = Football.live(level, m.referee);
        if (ref == null) return;
        ref.hobbyNow = "refereeing the football";
        ref.lastLeisureTick = ref.tickCount;
        double[] b = uw(m, ball.position());
        Ground g = m.ground;
        double u = Mth.clamp(b[0] + (b[0] > 0 ? -4 : 4), -g.halfWide + 0.5, g.halfWide - 0.5);
        double w = Mth.clamp(b[1] - Math.signum(b[1]) * 3, -g.halfLong + 1, g.halfLong - 1);
        Vec3 to = at(m, u, w);
        if (ref.position().distanceToSqr(to) > 4.0) ref.getNavigation().moveTo(to.x, to.y, to.z, 1.05);
        ref.getLookControl().setLookAt(ball, 30.0F, 30.0F);
    }

    // ------------------------------------------------------------------ the bar over the watchers' heads

    static void bar(ServerLevel level, Match m, long now) {
        if (m.bar == null) return;
        long len = Math.max(1, m.endAt - m.kickOff);
        double played = Mth.clamp((now - m.kickOff) / (double) len, 0.0, 1.0);
        int minute = (int) Math.round(played * (m.ground.full ? 90 : 40));
        String tail = m.phase == HALF_TIME ? "half time" : minute + "'";
        m.bar.setName(Component.literal(m.home.name + " " + m.home.goals + " – " + m.away.goals + " " + m.away.name + "  ·  " + tail));
        m.bar.setProgress((float) played);
        if (now % 20 != 0) return;
        Vec3 c = at(m, 0, 0);
        double near = (m.ground.halfLong + 30) * (m.ground.halfLong + 30);
        for (ServerPlayer p : level.players()) {
            boolean in = p.distanceToSqr(c) < near;
            if (in && m.barSeen.add(p.getUUID())) m.bar.addPlayer(p);
            else if (!in && m.barSeen.remove(p.getUUID())) m.bar.removePlayer(p);
        }
    }

    // ------------------------------------------------------------------ tests

    static String phaseWord(Match m) {
        return PHASES[Math.max(0, Math.min(PHASES.length - 1, m.phase))];
    }
}
