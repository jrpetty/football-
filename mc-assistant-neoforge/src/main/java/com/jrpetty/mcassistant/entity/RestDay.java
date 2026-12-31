package com.jrpetty.mcassistant.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The village's day of rest, once a week on Sunday (Calendar; never its market day), once it is past its first
 * week and out of the Wood Age. Nobody but the watch works. The day goes:
 * <ul>
 * <li><b>the morning service</b> (from first light): the bell rings and everybody goes to
 *     the chapel, or gathers round the well if there is none, and the elder gives thanks
 *     for the week — the things in the village's history;</li>
 * <li><b>games on the square</b> (late morning to the afternoon): tag, chasing each other
 *     round the square, the children in it with the grown-ups; as many as a game is any
 *     good with ({@link #players}), the rest about their own Sunday (WeekendLife);</li>
 * <li><b>walking out</b> (the afternoon): couples walk the town's streets together, and the
 *     unattached walk out with whoever they are sweet on, if it is mutual — how sweethearts
 *     become partners, and partners raise children;</li>
 * <li>and the evening as any other.</li>
 * </ul>
 * A village that keeps its day of rest is the happier for it (Contentment).
 */
public final class RestDay {

    private RestDay() {}

    static final long SERVICE_FROM = 1000L, GAMES_FROM = 3600L, WALKING_FROM = 8000L, EVENING = 12000L;

    private static final Map<UUID, Long> KEPT = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> RUNG = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> SERMON = new ConcurrentHashMap<>();

    public static void resetForTests() {
        KEPT.clear();
        RUNG.clear();
        SERMON.clear();
        PLAYERS.clear();
        SWEET.clear();
        ROUTES.clear();
        WARMED.clear();
    }

    /** Is today this village's day of rest? */
    public static boolean today(@Nullable UUID village, long day) {
        if (MayorDesk.holiday(village, day)) return true;                // [mayor] a holiday the town's leader declared
        // [policylab] the holiday entitlement; [chores101] but not one called off that morning for want of food
        if (Policies.holiday(village, day)) { if (!calledOff(village, day)) return true; }
        if (village == null || !Calendar.isRestDay(day)) return false;   // [featlife] Sunday (Calendar)
        if (Villages.ageOf(village).ordinal() < Villages.Age.STONE.ordinal()) return false;
        if (!LawBook.restKept(village, day)) return false;             // [identity] kept loosely: every other week
        long founded = com.jrpetty.mcassistant.village.Chronicle.foundedOn(village);
        return founded < 0 || day - founded >= 7;
    }

    // [chores101] The holidays a council votes its town come round by the calendar, and one came round with a week's food in the
    // stores and seventy meals a day coming in: the whole town at its games. Its leader calls it off (Leader.morning).

    private static final String OFF = "rest.off";

    /** Was this day's holiday called off? */
    public static boolean calledOff(@Nullable UUID village, long day) {
        return village != null && Long.toString(day).equals(com.jrpetty.mcassistant.village.Ledger.note(village, OFF));
    }

    /** The leader's morning, the town short of food: a holiday the council's entitlement gives it today is called off. True if it was. */
    static boolean callOff(UUID village, long day) {
        if (!Policies.holiday(village, day) || calledOff(village, day) || MayorDesk.holiday(village, day)) return false;
        com.jrpetty.mcassistant.village.Ledger.note(village, OFF, Long.toString(day));
        return true;
    }

    public static boolean callOffForTests(UUID village, long day) { return callOff(village, day); }

    /** Did the village keep a day of rest in the last week? */
    public static boolean keptThisWeek(UUID village, long day) {
        Long k = KEPT.get(village);
        return k != null && day - k < 7;
    }

    /** Was the last day of rest kept yesterday or today? */
    public static boolean justRested(UUID village, long day) {
        Long k = KEPT.get(village);
        return k != null && day - k <= 1;
    }

    /** [hands102] Is it Sunday, and the hour of the service? */
    static boolean serviceNow(UUID village, long dayTime) {
        long day = dayTime / 24000L, t = dayTime % 24000L;
        return Calendar.isRestDay(day) && t >= SERVICE_FROM && t < LawBook.gamesFrom(village, GAMES_FROM) && today(village, day);
    }

    /** What the day is doing now, in a few words (talk). */
    @Nullable
    public static String now(UUID village, long dayTime) {
        long day = dayTime / 24000L, t = dayTime % 24000L;
        if (!today(village, day)) return null;
        if (t >= SERVICE_FROM && t < GAMES_FROM) return Calendar.isRestDay(day) ? "the morning service" : "a holiday";   // [chores101]
        if (t >= GAMES_FROM && t < WALKING_FROM) return "games on the square";
        if (t >= WALKING_FROM && t < EVENING) return "walking out";
        return null;
    }

    /**
     * A folk's day of rest, while it would otherwise be at work. Returns true while it has
     * something to be doing (the service, the games, walking out).
     */
    public static boolean spend(VillageFolkEntity f) {
        UUID village = f.ownerId();
        BlockPos heart = f.villageCentre();
        if (village == null || heart == null || !(f.level() instanceof ServerLevel level)) return false;
        long day = level.getDayTime() / 24000L, t = level.getDayTime() % 24000L;
        if (!today(village, day) || t < SERVICE_FROM || t >= EVENING) return false;
        KEPT.put(village, day);
        // [chores101] The service is Sunday's: a holiday in the week has no church in it (folk went "to the Sunday service" of a Tuesday).
        if (!Calendar.isRestDay(day) && t < GAMES_FROM) return false;
        if (Calendar.isRestDay(day) && t < LawBook.gamesFrom(village, GAMES_FROM)) return service(f, level, village, heart, day);   // [identity] a strict day, a longer service
        if (t < WALKING_FROM && Militia.drill(f)) return true;      // [war-prep] the militia drills instead of the games
        if (t < WALKING_FROM) return players(level, village, day).contains(f.getUUID()) && games(f, level, heart);
        return walkingOut(f, level, day, t);
    }

    // ------------------------------------------------------------------ the service

    static boolean service(VillageFolkEntity f, ServerLevel level, UUID village, BlockPos heart, long day) {
        Villages.Village v = Villages.get(village);
        if (v != null && RUNG.getOrDefault(village, -1L) < day) {
            RUNG.put(village, day);
            Watch.ring(level, v);
        }
        BlockPos chapel = Villages.builtAt(village, "chapel");
        com.jrpetty.mcassistant.village.Ledger.Building b = null;
        if (chapel != null) {
            for (var x : com.jrpetty.mcassistant.village.Ledger.buildings(village)) if (x.structure().equals("chapel")) { b = x; break; }
        }
        BlockPos spot, altar;
        int h = f.getUUID().hashCode();
        if (b != null) {
            // In the nave, in the pews, facing the altar at the back.
            Direction back = b.facing(), right = back.getClockWise();
            spot = b.anchor().relative(right, Math.floorMod(h, 5) - 2).relative(back, Math.floorMod(h >> 4, 6) - 3);
            altar = b.anchor().relative(back, 6);
        } else {
            // Round the well.
            double a = Math.floorMod(h, 360) * Math.PI / 180.0;
            spot = heart.offset((int) Math.round(Math.cos(a) * 4), 0, (int) Math.round(Math.sin(a) * 4));
            altar = heart;
        }
        if (!Church.atService(f, level, village, day, altar, b != null ? b.facing() : null)) return Church.stayAway(f);   // [featlife] the devout go; not all
        BlockPos front = b != null ? altar.relative(b.facing().getOpposite()) : heart.relative(Direction.NORTH);
        if (Church.preach(f, level, village, day, front, b != null ? b.anchor() : heart.offset(0, 0, 4))) return true;   // [featlife] the chaplain at the front
        if (!arrive(f, spot)) return true;
        f.hobbyNow = b != null ? "at the morning service in the chapel" : "at the morning service by the well";
        f.getLookControl().setLookAt(altar.getX() + 0.5, altar.getY() + 1.5, altar.getZ() + 0.5);
        // The elder gives thanks for the week: what happened in it.
        if (f.isElder() && Church.chaplain(village) == null && level.getGameTime() - SERMON.getOrDefault(village, -100000L) >= 160L) {
            SERMON.put(village, level.getGameTime());
            FolkTalk.speak(f, sermon(village, day, f.getRandom()));
        }
        return true;
    }

    static String sermon(UUID village, long day, RandomSource r) {
        java.util.List<com.jrpetty.mcassistant.village.Chronicle.Entry> week = new java.util.ArrayList<>();
        for (var e : com.jrpetty.mcassistant.village.Chronicle.of(village)) if (day - e.day() <= 7) week.add(e);
        if (week.isEmpty()) return FolkTalk.pick(r, "We give thanks for a quiet week.", "Another week, and all of us still here.");
        String what = week.get(r.nextInt(week.size())).text();
        return FolkTalk.pick(r, "We give thanks: ", "Let us remember: ", "This week ") + what + ".";
    }

    // ------------------------------------------------------------------ the games

    // [sunday426] Everybody in the place was sent to play tag on seventeen blocks of the square from the end of the service to the
    // afternoon: right for a hamlet of ten, and two hundred of a town of three hundred shoulder to shoulder round the well till noon.
    // So many play now, picked afresh each Sunday: the children first, the sociable before the shy.

    /** Who is in this Sunday's games, by town: the day they were picked for, and they. */
    private static final Map<UUID, Players> PLAYERS = new ConcurrentHashMap<>();

    private record Players(long day, java.util.Set<UUID> folk) {}

    static java.util.Set<UUID> players(ServerLevel level, UUID village, long day) {
        Players was = PLAYERS.get(village);
        if (was != null && was.day == day) return was.folk;
        java.util.List<VillageFolkEntity> all = new java.util.ArrayList<>();
        for (AssistantEntity a : Villages.folkOf(village)) if (a instanceof VillageFolkEntity f && f.isAlive() && !f.isShowcase() && !f.isOld()) all.add(f);
        Map<UUID, Integer> keen = new java.util.HashMap<>();
        for (VillageFolkEntity f : all) {
            keen.put(f.getUUID(), (f.isBaby() ? 60 : 0) + (f.life().has(Social.Trait.SOCIABLE) ? 30 : 0) + (f.life().has(Social.Trait.CHEERFUL) ? 20 : 0)
                - (f.life().has(Social.Trait.SHY) ? 40 : 0) + (int) Math.floorMod(f.getUUID().getLeastSignificantBits() * 31L + day * 7919L, 60L));
        }
        all.sort(java.util.Comparator.comparingInt((VillageFolkEntity f) -> -keen.get(f.getUUID())).thenComparing(VillageFolkEntity::getUUID));
        java.util.Set<UUID> in = new java.util.HashSet<>();
        for (VillageFolkEntity f : all) if (in.size() < com.jrpetty.mcassistant.village.VillageMath.sundayPlayers(all.size())) in.add(f.getUUID());
        PLAYERS.put(village, new Players(day, in));
        return in;
    }

    static boolean games(VillageFolkEntity f, ServerLevel level, BlockPos heart) {
        f.hobbyNow = "playing tag on the square";
        if (f.getNavigation().isDone() || f.tickCount - f.hobbyTick > 80) {
            RandomSource r = f.getRandom();
            BlockPos to = f.surfaceAt(heart.getX() + r.nextInt(17) - 8, heart.getZ() + r.nextInt(17) - 8);
            if (to != null) f.walkTo(to, 1.25D);
            f.hobbyTick = f.tickCount;
            if (r.nextInt(3) == 0) f.getJumpControl().jump();
            if (r.nextInt(8) == 0) {
                FolkTalk.speak(f, FolkTalk.pick(r, "Tag, you're it!", "Can't catch me!", "Ha! Missed!", "No fair, I wasn't ready!"));
                level.playSound(null, f.blockPosition(), SoundEvents.VILLAGER_CELEBRATE, SoundSource.NEUTRAL, 0.5F, 1.2F);
            }
        }
        f.lastLeisureTick = f.tickCount;
        return true;
    }

    // ------------------------------------------------------------------ walking out

    // [sunday426] Each went after the one it was fondest of, who was after another: a town's singles in one long chain, wound up in the
    // middle of the square with nobody's hand held. A pair now is two who would each pick the other; one leads and the other keeps at
    // its side, along the streets and by the park (the square is not a walk), half the pairs early and half late.

    /** The one a folk would walk out with, looked for once a minute: {game time, who (null: nobody)}. */
    private record Sweet(long at, @Nullable UUID who) {}
    private static final Map<UUID, Sweet> SWEET = new ConcurrentHashMap<>();
    /** The walk of the one that leads, by it: the corners still to come. */
    private static final Map<UUID, java.util.ArrayDeque<BlockPos>> ROUTES = new ConcurrentHashMap<>();
    /** When each last grew the fonder for it (its own ticks). */
    private static final Map<UUID, Integer> WARMED = new ConcurrentHashMap<>();

    /** Who it walks out with today: the one it picks, if that one picks it. Null: nobody. */
    @Nullable
    static VillageFolkEntity walksWith(VillageFolkEntity f, ServerLevel level) {
        UUID who = picks(f, level);
        if (who == null || !(level.getEntity(who) instanceof VillageFolkEntity o) || !o.isAlive() || o.isSleeping()) return null;
        return f.getUUID().equals(picks(o, level)) ? o : null;
    }

    @Nullable
    private static UUID picks(VillageFolkEntity f, ServerLevel level) {
        long now = level.getGameTime();
        Sweet was = SWEET.get(f.getUUID());
        if (was != null && now - was.at < 1200L && now >= was.at) return was.who;
        VillageFolkEntity o = sweetheart(f, level);
        SWEET.put(f.getUUID(), new Sweet(now, o == null ? null : o.getUUID()));
        return o == null ? null : o.getUUID();
    }

    /** The half of the afternoon this pair walks in: early, or late, turn about. */
    static boolean theirHour(UUID a, UUID b, long day, long t) {
        boolean early = Math.floorMod(a.getLeastSignificantBits() + b.getLeastSignificantBits() + day / 7, 2L) == 0L;
        return early == t < (WALKING_FROM + EVENING) / 2;
    }

    static boolean walkingOut(VillageFolkEntity f, ServerLevel level, long day, long t) {
        VillageFolkEntity other = walksWith(f, level);
        if (other == null || !theirHour(f.getUUID(), other.getUUID(), day, t)) {
            ROUTES.remove(f.getUUID());
            return false;
        }
        f.hobbyNow = f.life().partner() != null ? "walking out with " + other.displayNameCap()
            : "walking out with " + other.displayNameCap() + ", who I'm sweet on";
        f.lastLeisureTick = f.tickCount;
        boolean leads = f.getUUID().compareTo(other.getUUID()) < 0, together = f.distanceToSqr(other) <= 9.0;
        if (!leads) {
            // At its side: after the other, wherever that goes.
            if (!together) {
                if (f.getNavigation().isDone() || f.tickCount - f.hobbyTick > 40) {
                    f.walkTo(other.blockPosition(), 0.8D);
                    f.hobbyTick = f.tickCount;
                }
                return true;
            }
        } else {
            java.util.ArrayDeque<BlockPos> route = ROUTES.get(f.getUUID());
            Villages.Village v = Villages.get(f.ownerId());
            if ((route == null || route.isEmpty()) && v != null) {
                route = new java.util.ArrayDeque<>(Outings.route(level, v, f, 6));
                BlockPos park = route.isEmpty() ? Park.strollSpot(f) : null;
                if (park != null) route.add(park);
                ROUTES.put(f.getUUID(), route);
            }
            // The one that leads waits for the other to come up with it, a while; then on to the next corner.
            boolean waits = f.distanceToSqr(other) > 7.0 * 7.0 && f.tickCount - f.hobbyTick < 300;
            if (waits) {
                if (!f.getNavigation().isDone() && f.distanceToSqr(other) > 12.0 * 12.0) f.getNavigation().stop();
            } else if (route != null && !route.isEmpty()) {
                BlockPos next = route.peek();
                if (f.blockPosition().distSqr(next) <= 6.0) {
                    route.poll();
                    f.hobbyTick = f.tickCount;
                } else if (f.getNavigation().isDone()) {
                    f.walkTo(next, 0.6D);
                    if (f.tickCount - f.hobbyTick > 600) route.poll();        // a corner it cannot get to: the next
                    if (f.tickCount - f.hobbyTick > 600) f.hobbyTick = f.tickCount;
                }
            }
        }
        if (!together) return true;
        // Together: a slow stroll, side by side, and fondness grows.
        f.getLookControl().setLookAt(other, 30.0F, 30.0F);
        RandomSource r = f.getRandom();
        int last = WARMED.getOrDefault(f.getUUID(), -1000);
        if (f.tickCount - last >= 120 || f.tickCount < last) {
            WARMED.put(f.getUUID(), f.tickCount);
            f.life().feel(other.getUUID(), other.displayNameCap(), 5);
            level.sendParticles(ParticleTypes.HEART, f.getX(), f.getEyeY() + 0.4, f.getZ(), 1, 0.2, 0.1, 0.2, 0.0);
            if (r.nextInt(6) == 0) {
                FolkTalk.speak(f, FolkTalk.pick(r, "Lovely day for it.", "I'm glad we did this.",
                    "Shall we walk down to the fields?", "You look well today.", "Nobody after either of us for an hour. Bliss.",
                    "The long way round, I think.", "My feet hurt. Keep going."));
            }
        }
        return true;
    }

    /** Its partner, or else the single folk it is fondest of who is fond of it too. */
    @Nullable
    static VillageFolkEntity sweetheart(VillageFolkEntity f, ServerLevel level) {
        if (f.isBaby()) return null;
        UUID partner = f.life().partner();
        if (partner != null) {
            return level.getEntity(partner) instanceof VillageFolkEntity p && p.isAlive() && !p.isSleeping() ? p : null;
        }
        VillageFolkEntity best = null;
        int warmest = Social.FRIEND - 1;
        for (AssistantEntity a : Villages.folkOf(f.ownerId())) {
            if (!(a instanceof VillageFolkEntity o) || o == f || o.isBaby() || o.life().partner() != null) continue;
            if (f.life().parents().contains(o.displayNameCap()) || o.life().parents().contains(f.displayNameCap())) continue;
            int mine = f.life().affinity(o.getUUID()), theirs = o.life().affinity(f.getUUID());
            int w = Math.min(mine, theirs);
            if (w > warmest) { warmest = w; best = o; }
        }
        return best;
    }

    /** Walk to a spot; true once there. */
    static boolean arrive(VillageFolkEntity f, BlockPos spot) {
        BlockPos ground = f.surfaceAt(spot.getX(), spot.getZ());
        BlockPos to = ground != null && Math.abs(ground.getY() - spot.getY()) <= 2 ? ground : spot;
        if (f.blockPosition().distSqr(to) > 4.0) {
            if (f.getNavigation().isDone() || f.tickCount - f.hobbyTick > 100) {
                f.walkTo(to, 0.9D);
                f.hobbyTick = f.tickCount;
            }
            return false;
        }
        f.getNavigation().stop();
        return true;
    }
}
