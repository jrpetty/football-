package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.block.DrinkingFountainBlock;
import com.jrpetty.mcassistant.block.NoticePillarBlock;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [social] Outings: what a folk does with the time that is its own (its evening, its break, its day off) when it goes out
 * rather than staying in. Each outing is chosen by the folk as it is (its traits, its years, its friends and its partner,
 * its purse and how sure it feels of the weeks ahead: Confidence), by the hour, the weather and the season, and by what
 * the town has to go out to; and it is over in an hour or two, and then home (bed is bed).
 * <ul>
 * <li><b>A stroll</b>: a real walk along the streets, from waypoint to waypoint, by the park and the water where the town
 *     has them; a word with whoever is passed, a drink at a drinking fountain on a warm day, a look at the notice pillar.</li>
 * <li><b>The shops</b>: round the shop fronts and the stalls, looking in; something bought at the shop out of its own
 *     purse at the town's price (Cafe.folkShops), once, if it sees something and can spare it.</li>
 * <li><b>A drink</b> at the tavern of a late afternoon or a day off: served at the bar in its turn (ServiceQueue), paid
 *     out of its purse into the till at the town's price, the bottle back to the stores; then a seat out on the terrace,
 *     with a friend if one is about. A second drink makes it merry; nobody falls over.</li>
 * <li><b>A bite</b> at the café: served at the counter (Cafe.folkBuys), then a café table outside in good weather.</li>
 * <li><b>Friends</b>: it asks a friend to meet it on a bench or at a picnic table, and they sit and talk (about their
 *     lives, the town, what they themselves saw), and like each other the better for it.</li>
 * <li><b>The family</b>: parents take their children to the park; the children run about near them.</li>
 * <li><b>A couple</b> walk out together, side by side, and sit a while.</li>
 * <li><b>The old</b> sit on a bench in the sun.</li>
 * <li><b>The young</b> (thirteen and over) hang about together at the edge of the green, of a late afternoon.</li>
 * </ul>
 * Of an evening the outing is chosen before the tavern's own evening (VillageFolkEntity.eveningSocial): a folk whose night
 * it is for the tavern goes most likely for a drink, as an outing (a seat on the terrace, a friend), a walk or a bench some
 * nights; a regular, and everybody on a night the bard or a busker plays, is left to the tavern's evening.
 * Rain sends everybody under a roof (the tavern, the café, home). None of it is on the square, which is for market days and
 * the town's gatherings: the outings go out across the town to its streets, parks, terraces, shops and waterfront. A folk
 * stood about the square with nothing on is offered one before it is sent home or elsewhere (Square.tick:
 * {@link #fromSquare}), and its socialising tries one before Square's places to be.
 *
 * <p><b>The player</b> sits on a bench or a café chair (Seating), and a folk who likes it, with time on its hands, comes
 * and sits beside it and talks. Asked "Fancy a drink? My treat." or "Let's get a bite at the café, my treat." (the talk
 * menu), a friend walks with the player to the tavern or the café and sits; the player pays for it, in coin, at the bar,
 * and the folk is the warmer to it after.
 *
 * <p>The coin spent is the folk's own, at the town's real prices, into the till and the books (the census moves not a
 * penny it should not). Where an economic era has no coin (EconomyEra, when there is one) the hook {@link #coinTrade} says
 * so and nothing is bought.
 */
public final class Outings {

    private Outings() {}

    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();

    /** The kinds of outing, with what it is doing and the line its day's card gets. */
    public enum Kind {
        STROLL("out for a stroll"),
        SHOPS("looking round the shops"),
        DRINK("out for a drink"),
        BITE("out for a bite"),
        FRIENDS("sat out with a friend"),
        FAMILY("at the park with the children"),
        COUPLE("out walking together"),
        SUN("sitting in the sun"),
        SIT("sat out a while"),
        TEENS("hanging about at the edge of the green"),
        BESIDE("sat beside a friend"),
        TREAT("out on a treat"),
        FIRESIDE("sat round the camp fire");                           // [seen415] the folk in the tents, of an evening

        public final String doing;

        Kind(String doing) {
            this.doing = doing;
        }
    }

    /** A folk's outing: its kind, its places, its company and its clock. */
    static final class Plan {
        final Kind kind;
        final long day;
        final int started;
        int until;
        final List<BlockPos> route = new ArrayList<>();
        int leg;
        /** Rounds of a stroll walked past its first (an evening's walk goes on round a few more corners, once). */
        int loops;
        @Nullable BlockPos at;
        @Nullable Seating.Spot seat;
        @Nullable UUID with;
        String withName = "";
        @Nullable UUID player;
        boolean leader = true;
        int stage;
        /** [rest431] Times it has sat down on the way. */
        int rests;
        int drinks;
        boolean bought;
        int walkTick = -1000, legStart, pauseUntil, talkTick, driven;
        String where = "";

        Plan(Kind kind, long day, int now, int length) {
            this.kind = kind;
            this.day = day;
            this.started = now;
            this.until = now + length;
            this.legStart = now;
            this.driven = now;
        }

        String doing() {
            return switch (kind) {
                case FRIENDS, BESIDE -> withName.isEmpty() ? kind.doing : "sat out with " + withName;
                case COUPLE -> withName.isEmpty() ? kind.doing : "out walking with " + withName;
                case TREAT -> withName.isEmpty() ? kind.doing : "out with " + withName + ", on them";
                case DRINK -> drinks >= 2 ? "out for a drink, and merry with it" : kind.doing;
                default -> kind.doing;
            };
        }

        boolean outdoors() {
            return kind == Kind.STROLL || kind == Kind.SHOPS || kind == Kind.FRIENDS || kind == Kind.FAMILY || kind == Kind.COUPLE
                || kind == Kind.SUN || kind == Kind.SIT || kind == Kind.TEENS || kind == Kind.FIRESIDE;
        }
    }

    /** A friend's word to meet: who asked, where to sit, till when. */
    record Invite(UUID host, String hostName, Seating.Spot seat, long until, Kind kind) {}

    /** A player's treat: who is paying, where to (the tavern or the café), and whether it is paid yet. */
    static final class Treat {
        final UUID player;
        final String playerName;
        final boolean drink;
        final long until;
        boolean paid;

        Treat(UUID player, String playerName, boolean drink, long until) {
            this.player = player;
            this.playerName = playerName;
            this.drink = drink;
            this.until = until;
        }
    }

    private static final Map<UUID, Plan> PLANS = new ConcurrentHashMap<>();
    /** The slot (day * 4 + which part of it) each folk last chose an outing for, going or not. */
    private static final Map<UUID, Long> DECIDED = new ConcurrentHashMap<>();
    private static final Map<UUID, Invite> INVITES = new ConcurrentHashMap<>();
    private static final Map<UUID, Treat> TREATS = new ConcurrentHashMap<>();
    /** Each town's outings today, by kind, and the coin spent on them: {day, counts}. */
    private static final Map<UUID, long[]> TODAY = new ConcurrentHashMap<>();
    /** Each town's outings yesterday, by kind (the Living page, Attractiveness). */
    private static final Map<UUID, long[]> YESTERDAY = new ConcurrentHashMap<>();
    /** Tests: the outing to take at the next choice. */
    private static final Map<UUID, Kind> FORCED = new ConcurrentHashMap<>();
    /** Why folk chose no outing, a tally (the tests'). */
    private static final Map<String, Integer> NOT = new ConcurrentHashMap<>();

    private static volatile boolean live = true;

    public static void resetForTests() {
        PLANS.clear();
        DECIDED.clear();
        INVITES.clear();
        TREATS.clear();
        TODAY.clear();
        YESTERDAY.clear();
        FORCED.clear();
        NOT.clear();
    }

    /** Tests: the outings stood down (the other features' tests see the town's evenings as they were) or up. */
    public static void standDownForTests(boolean down) {
        live = !down;
    }

    public static boolean live() {
        return live;
    }

    /**
     * The economic era's say (EconomyEra): may folk buy with coin here? From the coin era on, on the market's road. In the
     * commons, barter and on the collective road the drink, the bite and the shop's treat are had in kind instead
     * (Barter.payTreat: shared, swapped for, rationed on the work points).
     */
    static boolean coinTrade(UUID village) {
        return EconomyEra.market(village);
    }

    /** Can it have a treat out: coin enough in its purse where coin is the way, else always (in kind: shared, swapped, rationed). */
    static boolean canTreat(VillageFolkEntity f, UUID village, int coins) {
        return coinTrade(village) ? f.purse() >= coins : true;
    }

    // ------------------------------------------------------------------ what it is doing

    /** Its outing now, if it is on one. */
    @Nullable
    public static Kind now(VillageFolkEntity f) {
        Plan p = PLANS.get(f.getUUID());
        return p == null ? null : p.kind;
    }

    /** On an outing now (its next look carries on with it before anything else it would do with its time). */
    static boolean underWay(VillageFolkEntity f) {
        Plan p = PLANS.get(f.getUUID());
        return p != null && f.tickCount <= p.until;
    }

    /** What its outing has it doing, in words, or null. */
    @Nullable
    public static String doing(VillageFolkEntity f) {
        Plan p = PLANS.get(f.getUUID());
        return p == null ? null : p.doing();
    }

    /** Each kind of outing taken in the town today, how many. */
    public static Map<Kind, Integer> today(UUID village) {
        return counts(TODAY.get(village));
    }

    /** Each kind of outing taken in the town yesterday (today's, on the first day). */
    public static Map<Kind, Integer> yesterday(UUID village) {
        long[] y = YESTERDAY.get(village);
        return counts(y != null ? y : TODAY.get(village));
    }

    /** The coin the town's folk spent on their outings today. */
    public static int spentToday(UUID village) {
        long[] t = TODAY.get(village);
        return t == null ? 0 : (int) t[Kind.values().length + 1];
    }

    private static Map<Kind, Integer> counts(@Nullable long[] t) {
        Map<Kind, Integer> out = new EnumMap<>(Kind.class);
        if (t == null) return out;
        for (Kind k : Kind.values()) if (t[k.ordinal() + 1] > 0) out.put(k, (int) t[k.ordinal() + 1]);
        return out;
    }

    private static long[] book(UUID village, long day) {
        long[] t = TODAY.get(village);
        if (t == null || t[0] != day) {
            if (t != null) YESTERDAY.put(village, t);
            t = new long[Kind.values().length + 2];
            t[0] = day;
            TODAY.put(village, t);
        }
        return t;
    }

    private static void counted(UUID village, long day, Kind k) {
        book(village, day)[k.ordinal() + 1]++;
    }

    private static void spent(UUID village, long day, int coins) {
        if (coins > 0) book(village, day)[Kind.values().length + 1] += coins;
    }

    // ------------------------------------------------------------------ when

    /** Busy with something the town has it at (a gathering, the town's work, the bell, a dinner, an errand, ill). */
    static boolean busy(VillageFolkEntity f) {
        return f.isSleeping() || f.ownerId() == null || f.isShowcase() || Assemblies.attending(f) || TownJobs.busy(f) || School.teaching(f)
            || TownCalendar.busy(f) || Culture.busy(f) || Raids.underAlarm(f.ownerId()) || Diners.dining(f) || Health.laidUp(f)
            || ShoppingTrips.underWay(f) || Visitors.is(f) || f.isPassenger();
    }

    /** Which part of its day this is, for choosing once in each: its break, the morning or afternoon of a day off, the evening. */
    static int slot(VillageFolkEntity f, long t) {
        if (t >= 12000L) return 3;
        if (f.onItsBreak()) return 0;
        return t < WeekendLife.NOON ? 1 : 2;
    }

    /**
     * An evening out (VillageFolkEntity.eveningSocial, after the tavern's own evening): one chosen once an evening, and
     * gone on. True while it is about it.
     */
    static boolean evening(VillageFolkEntity f, long t) {
        if (!live || f.isBaby() || !(f.level() instanceof ServerLevel level)) return false;
        return go(f, level, t);
    }

    /**
     * Its own time (VillageFolkEntity.socialise: a break, a day off, what is left of an evening): an outing under way is
     * carried on; else one chosen once in each part of its day. True while it is about it.
     */
    static boolean free(VillageFolkEntity f, ServerLevel level) {
        if (!live || f.isBaby()) return false;
        return go(f, level, level.getDayTime() % 24000L);
    }

    /**
     * [lifefix] Its break (VillageFolkEntity.resting), about one day in three: a bite at the café, bought at the counter out
     * of its own purse (in kind where there is no coin) and eaten at a café table on the terrace, if the café is open and a
     * short walk off. Its break over, it is back to work (Seating.rise). True while it is about it.
     */
    static boolean lunch(VillageFolkEntity f, ServerLevel level) {
        if (!live || f.isBaby()) return false;
        Plan p = PLANS.get(f.getUUID());
        if (p != null) return p.kind == Kind.BITE && go(f, level, level.getDayTime() % 24000L);
        Villages.Village v = f.ownerId() == null ? null : Villages.get(f.ownerId());
        if (v == null || busy(f) || level.isRaining()) return false;
        BlockPos cafe = Villages.builtAt(v.id(), "cafe");
        if (cafe == null || !Cafe.open(v.id(), "cafe") || cafe.distSqr(f.blockPosition()) > LUNCH_WALK * LUNCH_WALK) return false;
        long day = level.getDayTime() / 24000L, key = day * 4;
        if (Math.floorMod(day * 13 + f.getUUID().hashCode(), 3) != 0 || Long.valueOf(key).equals(DECIDED.get(f.getUUID()))) return false;
        if (!canTreat(f, v.id(), 2) || Confidence.holdsBack(f, Confidence.Spend.CAFE) || TaxBook.holdsBack(f)) return false;
        DECIDED.put(f.getUUID(), key);
        Plan lunch = new Plan(Kind.BITE, day, f.tickCount, (int) Math.max(600L, f.breakLength()));
        lunch.at = cafe;
        lunch.where = "the café";
        start(f, level, v, lunch);
        return drive(f, level, v, lunch, level.getDayTime() % 24000L);
    }

    /** [lifefix] How far a folk goes on its break for a bite at the café (blocks). */
    static final int LUNCH_WALK = 64;

    /**
     * [square6] A folk stood about the square with nothing on, about to be sent elsewhere (Square.tick): an outing instead,
     * if it fancies one this part of its day (chosen once in each, as ever) and is not bedtime. True when one is begun:
     * its socialising carries it on from there (VillageFolkEntity.socialise: an outing under way first).
     */
    static boolean fromSquare(ServerLevel level, VillageFolkEntity f) {
        if (!live || f.isBaby() || PLANS.containsKey(f.getUUID())) return false;
        long t = level.getDayTime() % 24000L;
        if (t >= f.bedtimeTick() - 600L) return false;
        return go(f, level, t) && PLANS.containsKey(f.getUUID());
    }

    /** [square6] A seat to go and sit on, for Square's places to be: its spot, and the friend sat beside it (or null). */
    public record SeatOut(Seating.Spot spot, @Nullable UUID friend, String friendName) {
        public BlockPos at() {
            return spot.pos();
        }
    }

    /**
     * [square6] A seat of the town's for a folk with nothing on to go and sit on a while (Square.choose weighs it with its
     * other places to be): the seat beside a friend already sat out on one, else a free bench, picnic table or, the café
     * open, a café chair on its terrace, off the square, within a walk. Null: none, or rain, or it is already out.
     */
    @Nullable
    public static SeatOut seatOut(ServerLevel level, VillageFolkEntity f) {
        if (!live || f.isBaby() || PLANS.containsKey(f.getUUID()) || level.isRaining() || busy(f)) return null;
        Villages.Village v = f.ownerId() == null ? null : Villages.get(f.ownerId());
        if (v == null) return null;
        for (Map.Entry<UUID, Social.Bond> e : f.life().bonds.entrySet()) {
            if (e.getValue().affinity < Social.FRIEND || e.getKey().equals(f.life().partner())) continue;
            if (!(level.getEntity(e.getKey()) instanceof VillageFolkEntity g) || !g.isAlive() || g.distanceToSqr(f) > 48.0 * 48.0) continue;
            Seating.Spot at = Seating.spotOf(g);
            if (at == null || !offSquare(v, at.pos())) continue;
            for (Seating.Spot b : Seating.beside(level, at)) if (!Seating.taken(level, b, f)) return new SeatOut(b, g.getUUID(), g.displayNameCap());
        }
        BlockPos cafe = Villages.builtAt(v.id(), "cafe");
        boolean cafeOpen = cafe != null && Cafe.open(v.id(), "cafe");
        for (Seating.Spot s : StreetAmenities.freeSeats(level, v, f.blockPosition(), 40, f)) {
            if (!offSquare(v, s.pos())) continue;
            if (level.getBlockState(s.pos()).getBlock() instanceof com.jrpetty.mcassistant.block.CafeChairBlock && !cafeOpen) continue;
            return new SeatOut(s, null, "");
        }
        return null;
    }

    /** [square6] Off to sit on that seat (Square.choose picked it): an outing of its own, seen through as any. True if begun. */
    public static boolean sitOut(ServerLevel level, VillageFolkEntity f, SeatOut s) {
        if (!live || f.isBaby() || busy(f) || PLANS.containsKey(f.getUUID()) || Seating.taken(level, s.spot(), f)) return false;
        Villages.Village v = f.ownerId() == null ? null : Villages.get(f.ownerId());
        if (v == null) return false;
        Plan p = new Plan(s.friend() != null ? Kind.FRIENDS : Kind.SIT, level.getDayTime() / 24000L, f.tickCount, 1200 + f.getRandom().nextInt(900));
        p.seat = s.spot();
        p.where = Seating.on(level, s.spot());
        p.leader = false;
        if (s.friend() != null) {
            p.with = s.friend();
            p.withName = s.friendName();
        }
        start(f, level, v, p);
        // [lifefix] Off to it now, the seat claimed: begun and then left to whatever part of its brain came next, half these
        // were let go two hundred ticks later never having taken a step (Outings.round), the seat never sat on.
        drive(f, level, v, p, level.getDayTime() % 24000L);
        return true;
    }

    private static boolean go(VillageFolkEntity f, ServerLevel level, long t) {
        UUID village = f.ownerId();
        Villages.Village v = village == null ? null : Villages.get(village);
        if (v == null || busy(f)) {
            Plan was = PLANS.remove(f.getUUID());
            if (was != null) end(f, was, false);
            return false;
        }
        Plan p = PLANS.get(f.getUUID());
        long day = level.getDayTime() / 24000L;
        if (p != null && (p.day != day && t > 2000L || f.tickCount > p.until)) {
            end(f, p, true);
            p = null;
        }
        if (p == null) p = choose(f, level, v, t, day);
        if (p == null) return false;
        return drive(f, level, v, p, t);
    }

    // ------------------------------------------------------------------ choosing

    /** An outing for this part of its day, or null (it stays in, or keeps to its own ways: Leisure, Park, home). */
    @Nullable
    static Plan choose(VillageFolkEntity f, ServerLevel level, Villages.Village v, long t, long day) {
        UUID id = f.getUUID();
        // A friend's word first: it goes and sits with the one who asked, if it can.
        Invite inv = INVITES.remove(id);
        if (inv != null && level.getGameTime() <= inv.until() && !Seating.taken(level, inv.seat(), f)) {
            Plan p = new Plan(inv.kind(), day, f.tickCount, 1600);
            p.seat = inv.seat();
            p.with = inv.host();
            p.withName = inv.hostName();
            p.leader = false;
            p.where = Seating.on(level, inv.seat());
            return start(f, level, v, p);
        }
        Treat treat = TREATS.get(id);
        if (treat != null) {
            if (level.getGameTime() > treat.until) TREATS.remove(id);
            else return start(f, level, v, treatPlan(f, level, v, treat, day));
        }
        long key = day * 4 + slot(f, t);
        Kind forced = FORCED.remove(id);
        // [camp419] The founders' evenings, before there is a house or a tavern in the place: the fire, for whoever is home, as long as there
        // is a place at it. (Half of sixty were told it was a night in, with nowhere to be in, and stood about between the beds.)
        if (forced == null && t >= 12000L && t < f.bedtimeTick() - 300L && !level.isRaining() && Square.camping(level, v.id())
                && Tents.fire(level, v.id()) != null && Tents.sleepsByTheFire(level, v, f)) {
            BlockPos fire = Tents.fire(level, v.id());
            if (fire.distSqr(f.blockPosition()) > 32.0 * 32.0 || Math.abs(fire.getY() - f.getBlockY()) > 5) return null;     // not home yet
            forced = Kind.FIRESIDE;
        }
        if (forced == null) {
            Long was = DECIDED.put(id, key);
            if (was != null && was == key) return null;
        }
        RandomSource r = f.getRandom();
        boolean rain = level.isRaining();
        Seasons.Season season = Seasons.season(v.id(), day);
        boolean cold = season == Seasons.Season.WINTER;
        boolean evening = t >= 12000L, dark = t >= 14000L;              // [lifefix] the first hour of the night still out: the lamps are lit
        // Whether it goes out at all: most free folk in a town with somewhere to go, fewer in a bare one; the sociable and
        // easygoing more, the shy and the hard-working less; fewer in winter and after dark.
        int chance = 60 + Math.min(30, StreetAmenities.placed(v.id()) * 2 + amenities(v.id()) * 6);
        if (f.life().has(Social.Trait.SOCIABLE)) chance += 12;
        if (f.life().has(Social.Trait.EASYGOING)) chance += 8;
        if (f.life().has(Social.Trait.SHY)) chance -= 12;
        if (f.life().has(Social.Trait.HARDWORKING)) chance -= 8;
        if (cold) chance -= 15;
        if (dark) chance -= 20;
        // The tavern's own nights (Tavern.evening, which comes after an evening out is chosen): a regular's every evening, and
        // the whole town's when the bard or a busker is playing there.
        // [lifefix] A night with music at the tavern takes half the town there, not all of it: every night had a busker in a
        // real town of forty, and not one folk sat out on a bench or a café chair of an evening. The other half keep to their
        // own evenings out: a bench, a stroll, a bite, a friend.
        boolean music = evening && Tavern.of(v.id()) != null && LawBook.tavernOpen(v.id(), t)
            && (Bard.playing(level, v.id()) || Buskers.tavernTonight(level, v.id()));
        if (forced == null && evening && Tavern.of(v.id()) != null && LawBook.tavernOpen(v.id(), t)
                && (Habits.regular(f) || music && Math.floorMod(day * 31 + f.getUUID().hashCode(), 2) != 0)) return not("the tavern's night");
        if (forced == null && r.nextInt(100) >= chance) return not("stays in");
        // Its own pastime's night (Leisure: the angler, the gardener, the reader...) is kept: the outing is for another.
        if (forced == null && evening && Leisure.hobbyNight(f, day)) return not("its pastime's night");
        Map<Kind, Integer> w = new EnumMap<>(Kind.class);
        UUID village = v.id();
        boolean money = canTreat(f, village, 3);                       // [eras] or in kind, where there is no coin
        VillageFolkEntity friend = friendFree(f, level);
        VillageFolkEntity partner = partnerFree(f, level);
        List<VillageFolkEntity> kids = childrenFree(f, level, t);
        Ledger.Building tavern = Tavern.of(village);
        BlockPos cafe = Villages.builtAt(village, "cafe");
        boolean outdoorOk = !rain && !dark;
        if (outdoorOk) {
            w.put(Kind.STROLL, 3 + (f.persona().rolled() && f.persona().hobby() == Persona.Hobby.WALKING ? 4 : 0)
                + (f.life().has(Social.Trait.CURIOUS) ? 2 : 0));
            // [lifefix] Supper over on a fine night: a friend and a bench, the evening's likeliest.
            if (friend != null) w.put(Kind.FRIENDS, 4 + (evening ? 4 : 0) + (f.life().has(Social.Trait.SOCIABLE) ? 3 : 0) - (f.life().has(Social.Trait.SHY) ? 2 : 0));
            if (partner != null) w.put(Kind.COUPLE, 4);
            if (!kids.isEmpty() && t < 12500L) w.put(Kind.FAMILY, 7);
            if (f.isOld() && t < 11500L && !cold) w.put(Kind.SUN, 9);
            if (money && t < 12500L && (Villages.builtAt(village, "shop") != null || Market.marketDay(village, day))) {
                w.put(Kind.SHOPS, 2 + (Values.top(f) == Values.Value.WEALTH ? 3 : 0));
            }
            // [lifefix] A while sat out on a bench, a picnic table or in the gazebo, near home or the park: the quiet evening.
            if (!sitOutSeats(level, v, f).isEmpty()) {
                w.put(Kind.SIT, 4 + (evening ? 3 : 0) + (f.isOld() ? 3 : 0) + (f.life().has(Social.Trait.SHY) ? 2 : 0) + (f.life().has(Social.Trait.EASYGOING) ? 2 : 0)
                    + (f.persona().rolled() && f.persona().hobby() == Persona.Hobby.READING ? 2 : 0));
            }
        }
        if (money && tavern != null && t >= 9000L && LawBook.tavernOpen(village, t) && !LawBook.dry(village)
                && !Appropriations.tavernShut(village, day)) {
            // Its night for the tavern (Tavern.goingTonight): the tavern most likely, a walk or a bench with a friend instead some
            // nights (and the tavern after, Tavern.evening, once that is done).
            w.put(Kind.DRINK, 3 + (f.life().has(Social.Trait.SOCIABLE) ? 2 : 0) + (f.life().has(Social.Trait.EASYGOING) ? 2 : 0) + (rain ? 3 : 0)
                + (evening && Tavern.goingTonight(f, day) ? 6 : 0));                  // [lifefix] the music's crowd went already: not these
        }
        if (canTreat(f, village, 2) && cafe != null && Cafe.open(village, "cafe") && t < 14000L) {
            w.put(Kind.BITE, 3 + (rain ? 3 : 0) + (evening && !rain ? 3 : 0));    // [lifefix] of an evening, a drink at a café table
        }
        // [seen415] No house of its own to go home to: the fire by the tents, dark or not, with whoever else sleeps out there. [camp419] Or the founders' own.
        if (!rain && evening && Tents.fire(level, village) != null && Tents.sleepsByTheFire(level, v, f)) {
            w.put(Kind.FIRESIDE, 10);
        }
        if (forced != null) {
            w.clear();
            w.put(forced, 1);
        }
        if (w.isEmpty()) return not("nowhere to go");
        int total = 0;
        for (int x : w.values()) total += Math.max(0, x);
        if (total <= 0) return null;
        int roll = r.nextInt(total);
        Kind pick = null;
        for (Map.Entry<Kind, Integer> e : w.entrySet()) {
            roll -= Math.max(0, e.getValue());
            if (roll < 0) { pick = e.getKey(); break; }
        }
        if (pick == null) return null;
        int length = (evening ? 1600 : f.onItsBreak() ? (int) Math.max(600, f.breakLength()) : 2400) + r.nextInt(600);
        Plan p = new Plan(pick, day, f.tickCount, length);
        switch (pick) {
            case STROLL -> {
                p.route.addAll(route(level, v, f, 4 + r.nextInt(3)));
                if (p.route.isEmpty()) return not("no way round");
            }
            case SHOPS -> {
                p.route.addAll(shopFronts(level, v, f));
                if (p.route.isEmpty()) return not("no shop fronts");
            }
            case DRINK -> {
                if (tavern == null) return null;
                p.at = tavern.anchor();
                p.where = "the tavern";
            }
            case BITE -> {
                p.at = cafe;
                p.where = "the café";
            }
            case FRIENDS -> {
                if (friend == null || !meet(f, level, v, p, friend, Kind.FRIENDS)) return not("no bench for two");
            }
            case COUPLE -> {
                if (partner == null) return null;
                p.route.addAll(route(level, v, f, 3));
                if (p.route.isEmpty()) return not("no way round");
                p.with = partner.getUUID();
                p.withName = partner.displayNameCap();
                Plan q = new Plan(Kind.COUPLE, day, partner.tickCount, length);
                q.with = f.getUUID();
                q.withName = f.displayNameCap();
                q.leader = false;
                if (!busy(partner) && !PLANS.containsKey(partner.getUUID())) PLANS.put(partner.getUUID(), q);
            }
            case FAMILY -> {
                BlockPos park = parkSpot(level, v, f.blockPosition());
                if (park == null) return not("no park");
                p.at = park;
                p.where = "the park";
                for (VillageFolkEntity k : kids) {
                    Plan q = new Plan(Kind.FAMILY, day, k.tickCount, length);
                    q.with = f.getUUID();
                    q.withName = f.displayNameCap();
                    q.leader = false;
                    PLANS.put(k.getUUID(), q);
                }
            }
            case FIRESIDE -> {
                p.at = fireside(level, v, f);
                if (p.at == null) return not("no room by the fire");
                p.where = "by the fire";
                p.until = f.tickCount + 2400 + r.nextInt(1600);
            }
            case SUN -> {
                List<Seating.Spot> seats = sunnySeats(level, v, f);
                if (seats.isEmpty()) return not("no sunny seat");
                p.seat = seats.get(0);
                p.where = Seating.on(level, p.seat);
                p.until = f.tickCount + 2400 + r.nextInt(1200);
            }
            case SIT -> {
                List<Seating.Spot> seats = sitOutSeats(level, v, f);
                if (seats.isEmpty()) return not("no seat to sit out on");
                // One of the few nearest, not always the nearest: the town's seats shared out, not one bench for everybody.
                p.seat = seats.get(r.nextInt(Math.min(4, seats.size())));
                p.where = Seating.on(level, p.seat);
                p.until = f.tickCount + LINGER_MIN + r.nextInt(LINGER_MAX - LINGER_MIN);
            }
            default -> { return null; }
        }
        return start(f, level, v, p);
    }

    /** Why a folk chose no outing, counted (the tests read the tally: whyNotForTests). */
    @Nullable
    private static Plan not(String why) {
        NOT.merge(why, 1, Integer::sum);
        return null;
    }

    private static Plan start(VillageFolkEntity f, ServerLevel level, Villages.Village v, Plan p) {
        PLANS.put(f.getUUID(), p);
        counted(v.id(), p.day, p.kind);
        f.brain("off out: " + p.doing() + (p.where.isEmpty() ? "" : ", " + p.where));
        return p;
    }

    /** How many of the places folk go out to the town has: a park, the café, the tavern, a pitch, a market. */
    static int amenities(UUID village) {
        int n = Park.parks(village).size();
        if (Villages.builtAt(village, "cafe") != null) n++;
        if (Tavern.of(village) != null) n++;
        if (Villages.builtAt(village, "restaurant") != null) n++;
        if (Villages.builtAt(village, "pitch") != null) n++;
        return n;
    }

    // ------------------------------------------------------------------ company

    /** A friend of its (a friend or better, not its partner) who is free just now and not far off, or null. */
    @Nullable
    static VillageFolkEntity friendFree(VillageFolkEntity f, ServerLevel level) {
        VillageFolkEntity best = null;
        int warmest = Social.FRIEND - 1;
        for (Social.Bond b : f.life().friends()) {
            if (b.affinity <= warmest) continue;
            UUID who = null;
            for (Map.Entry<UUID, Social.Bond> e : f.life().bonds.entrySet()) if (e.getValue() == b) { who = e.getKey(); break; }
            if (who == null || who.equals(f.life().partner())) continue;
            if (!(level.getEntity(who) instanceof VillageFolkEntity g) || !g.isAlive() || g.isBaby() || busy(g) || g.distanceToSqr(f) > 64.0 * 64.0) continue;
            if (!g.offWorkNow() && level.getDayTime() % 24000L < 12000L && !WeekendLife.free(g)) continue;
            if (PLANS.containsKey(who)) continue;
            best = g;
            warmest = b.affinity;
        }
        return best;
    }

    @Nullable
    static VillageFolkEntity partnerFree(VillageFolkEntity f, ServerLevel level) {
        UUID p = f.life().partner();
        if (p == null || !(level.getEntity(p) instanceof VillageFolkEntity g) || !g.isAlive() || busy(g) || PLANS.containsKey(p)) return null;
        if (!g.offWorkNow() && level.getDayTime() % 24000L < 12000L && !WeekendLife.free(g)) return null;
        return g.distanceToSqr(f) < 48.0 * 48.0 ? g : null;
    }

    /** Its children, out of school and awake, near enough to take along. */
    static List<VillageFolkEntity> childrenFree(VillageFolkEntity f, ServerLevel level, long t) {
        List<VillageFolkEntity> out = new ArrayList<>();
        if (t < 6000L || t >= 12500L) return out;
        for (VillageFolkEntity c : Lineage.children(f)) {
            if (!c.isBaby() || c.isSleeping() || !c.isAlive() || PLANS.containsKey(c.getUUID()) || c.distanceToSqr(f) > 48.0 * 48.0) continue;
            if (c.ownerId() != null && School.stands(c.ownerId()) && School.lessonTime(level, c.ownerId())) continue;   // at school
            out.add(c);
        }
        return out;
    }

    /**
     * A place for two to sit together, near enough to the asker: a seat with a free one beside it (a bench's row, a
     * picnic table, a café table's chairs), off the square. The asker takes one, and the friend is asked to the other.
     */
    static boolean meet(VillageFolkEntity f, ServerLevel level, Villages.Village v, Plan p, VillageFolkEntity friend, Kind kind) {
        BlockPos mid = new BlockPos((f.getBlockX() + friend.getBlockX()) / 2, f.getBlockY(), (f.getBlockZ() + friend.getBlockZ()) / 2);
        for (Seating.Spot s : StreetAmenities.freeSeats(level, v, mid, 48, f)) {
            if (offSquare(v, s.pos())) {
                for (Seating.Spot b : Seating.beside(level, s)) {
                    if (Seating.taken(level, b, friend) || !Seating.dry(level, b.pos())) continue;
                    p.seat = s;
                    p.with = friend.getUUID();
                    p.withName = friend.displayNameCap();
                    p.where = Seating.on(level, s);
                    INVITES.put(friend.getUUID(), new Invite(f.getUUID(), f.displayNameCap(), b, level.getGameTime() + 1200L, kind));
                    return true;
                }
            }
        }
        return false;
    }

    static boolean offSquare(Villages.Village v, BlockPos p) {
        return !Footways.square(v, p.getX(), p.getZ());
    }

    // ------------------------------------------------------------------ places

    /**
     * A walk along the town's streets: so many waypoints on its streets and avenues (never across the square), each a
     * fair step from the last, by the park and the water where there are some.
     */
    static List<BlockPos> route(ServerLevel level, Villages.Village v, VillageFolkEntity f, int n) {
        RandomSource r = f.getRandom();
        BlockPos c = v.centre();
        int reach = Math.max(24, Math.min(64, TownPlan_reach(v)));
        List<BlockPos> picks = new ArrayList<>();
        for (int i = 0; i < 60 && picks.size() < n * 3; i++) {
            int dx = r.nextInt(2 * reach + 1) - reach, dz = r.nextInt(2 * reach + 1) - reach;
            if (!Layouts.street(v, dx, dz)) continue;
            BlockPos g = f.surfaceAt(c.getX() + dx, c.getZ() + dz);
            if (g == null || Math.abs(g.getY() - c.getY()) > 12 || !level.getFluidState(g).isEmpty() || !level.getFluidState(g.below()).isEmpty()) continue;
            if (!offSquare(v, g)) continue;                                // the streets, not the square: that is the market's
            picks.add(g);
        }
        BlockPos park = parkSpot(level, v, f.blockPosition());
        if (park != null && r.nextBoolean()) picks.add(park);
        BlockPos water = StreetAmenities.waterfront(level, v);
        if (water != null && r.nextInt(3) == 0) picks.add(water);
        List<BlockPos> out = new ArrayList<>();
        BlockPos from = f.blockPosition();
        while (out.size() < n && !picks.isEmpty()) {
            BlockPos best = null;
            double bd = Double.MAX_VALUE;
            for (BlockPos q : picks) {
                double d = q.distSqr(from);
                if (d < 8 * 8) continue;
                double score = Math.abs(Math.sqrt(d) - 18.0);
                // A leg that would cut across the square goes round by another street instead.
                if (!offSquare(v, new BlockPos((q.getX() + from.getX()) / 2, q.getY(), (q.getZ() + from.getZ()) / 2))) score += 30.0;
                if (score < bd) { bd = score; best = q; }
            }
            if (best == null) break;
            picks.remove(best);
            out.add(best);
            from = best;
        }
        byABench(level, v, f, out);
        return out;
    }

    /** [rest431] A walk takes in a free bench, where there is one a street or so off the way: the corners picked blind never came by one. */
    private static void byABench(ServerLevel level, Villages.Village v, VillageFolkEntity f, List<BlockPos> route) {
        BlockPos bench = null;
        int after = 0;
        double bd = Double.MAX_VALUE;
        for (int i = 0; i < route.size(); i++) {
            for (Seating.Spot s : StreetAmenities.freeSeats(level, v, route.get(i), 28, f)) {
                if (!offSquare(v, s.pos())) continue;
                double d = Math.sqrt(s.pos().distSqr(route.get(i))) + i * 10;       // early in the walk: few of them are walked to the end
                if (d < bd) { bd = d; bench = s.pos(); after = i; }
                break;                                                        // (the nearest first)
            }
        }
        if (bench != null) route.add(after + 1, bench);
    }

    private static int TownPlan_reach(Villages.Village v) {
        return com.jrpetty.mcassistant.village.TownPlan.reach(Math.max(1, CityGrowth.rings(v.id())));
    }

    /** The shop fronts and stalls to look round: the shop, the town's other premises, the market's stalls on market day. */
    static List<BlockPos> shopFronts(ServerLevel level, Villages.Village v, VillageFolkEntity f) {
        List<BlockPos> out = new ArrayList<>();
        for (Ledger.Building b : Ledger.buildings(v.id())) {
            if (!BuildPicker.PREMISES.contains(b.structure()) || b.structure().equals("tavern") || b.structure().equals("storage")) continue;
            if (!Arrived.at(level, b.anchor())) continue;
            out.add(Neighbourly.doorSpot(level, v.id(), b.anchor()));
        }
        java.util.Collections.shuffle(out, new java.util.Random(f.getUUID().getLeastSignificantBits() ^ level.getDayTime()));
        while (out.size() > 4) out.remove(out.size() - 1);
        // On market day, the stalls too (the market is the day's event: the square is for it).
        if (Market.marketDay(v.id(), level.getDayTime() / 24000L)) {
            BlockPos stall = Stalls.frontOfOne(v.id(), f.getRandom());
            if (stall != null) out.add(stall);
        }
                // The shop itself, if there is one, so there is something to buy.
        BlockPos shop = Villages.builtAt(v.id(), "shop");
        if (shop != null) {
            BlockPos door = Neighbourly.doorSpot(level, v.id(), shop);
            if (!out.contains(door)) out.add(0, door);
        }
        return out;
    }

    /** The middle of the nearest park or green, or null. */
    @Nullable
    static BlockPos parkSpot(ServerLevel level, Villages.Village v, BlockPos from) {
        Ledger.Building best = null;
        double bd = Double.MAX_VALUE;
        for (Ledger.Building b : Ledger.buildings(v.id())) {
            if (!Park.isGreen(b.structure()) || !Arrived.at(level, b.anchor())) continue;
            double d = b.anchor().distSqr(from);
            if (d < bd) { bd = d; best = b; }
        }
        return best == null ? null : best.anchor();
    }

    /** [lifefix] How long a folk sits out on the furniture (ticks): a minute to four. */
    static final int LINGER_MIN = 1200, LINGER_MAX = 4800;

    /**
     * [lifefix] Seats to sit out on a while: the town's benches, picnic tables and the gazebo's bench (StreetAmenities), off the
     * square, near its home or where it is, nearest first. Not a café chair: that is had with a bite bought at the café.
     */
    static List<Seating.Spot> sitOutSeats(ServerLevel level, Villages.Village v, VillageFolkEntity f) {
        BlockPos home = f.bedPos() != null && f.bedPos().distSqr(f.blockPosition()) < 64 * 64 ? f.bedPos() : f.blockPosition();
        List<Seating.Spot> out = new ArrayList<>();
        for (Seating.Spot s : StreetAmenities.freeSeats(level, v, home, 40, f)) {
            if (!offSquare(v, s.pos()) || level.getBlockState(s.pos()).getBlock() instanceof com.jrpetty.mcassistant.block.CafeChairBlock) continue;
            out.add(s);
        }
        return out;
    }

    /** Seats out in the open, in the sun, near its home or the park: the old's. */
    static List<Seating.Spot> sunnySeats(ServerLevel level, Villages.Village v, VillageFolkEntity f) {
        BlockPos home = f.bedPos() != null ? f.bedPos() : f.blockPosition();
        List<Seating.Spot> out = new ArrayList<>();
        for (Seating.Spot s : StreetAmenities.freeSeats(level, v, home, 40, f)) {
            if (offSquare(v, s.pos()) && level.canSeeSky(s.pos().above())) out.add(s);
        }
        return out;
    }

    // ------------------------------------------------------------------ going

    private static boolean drive(VillageFolkEntity f, ServerLevel level, Villages.Village v, Plan p, long t) {
        if (p.outdoors() && level.isRaining() && p.kind != Kind.TEENS) {
            if (f.getRandom().nextInt(3) == 0) FolkTalk.speak(f, OutingLines.rain(f.getRandom()));
            end(f, p, true);
            return false;
        }
        p.driven = f.tickCount;
        f.hobbyNow = p.doing();
        f.lastLeisureTick = f.tickCount;
        return switch (p.kind) {
            case STROLL, SHOPS -> stroll(f, level, v, p);
            case DRINK, BITE -> venue(f, level, v, p, p.kind == Kind.DRINK);
            case FRIENDS, BESIDE -> friends(f, level, v, p);
            case COUPLE -> couple(f, level, v, p);
            case FAMILY -> family(f, level, v, p);
            case SUN, SIT -> sun(f, level, v, p);
            case TREAT -> treat(f, level, v, p);
            case FIRESIDE -> byTheFire(f, level, v, p);
            case TEENS -> false;
        };
    }

    /** Walked toward a spot: true once within {@code near} of it (or the leg has gone on too long: given up). */
    static boolean walk(VillageFolkEntity f, Plan p, BlockPos to, double speed, double near) {
        if (f.position().distanceToSqr(to.getX() + 0.5, to.getY(), to.getZ() + 0.5) <= near * near) return true;
        if (f.tickCount - p.legStart > 900) return true;
        if (f.getNavigation().isDone() || f.tickCount - p.walkTick > 80) {
            f.walkTo(roundTheSquare(f, to), speed);
            p.walkTick = f.tickCount;
        }
        return false;
    }

    /**
     * Where to make for next on the way there without cutting across the square (the market's and the gatherings', not a
     * short cut): the corner of the ring street round it to go by, while the straight way would cross it; the place itself
     * once it would not. A folk already on the square, or going to it, goes straight.
     */
    static BlockPos roundTheSquare(VillageFolkEntity f, BlockPos to) {
        UUID id = f.ownerId();
        Villages.Village v = id == null ? null : Villages.get(id);
        if (v == null) return to;
        BlockPos c = v.centre();
        int fx = f.getBlockX() - c.getX(), fz = f.getBlockZ() - c.getZ(), tx = to.getX() - c.getX(), tz = to.getZ() - c.getZ();
        if (com.jrpetty.mcassistant.village.TownPlan.isSquare(fx, fz) || com.jrpetty.mcassistant.village.TownPlan.isSquare(tx, tz)
                || !crossesSquare(fx, fz, tx, tz)) return to;
        int ring = com.jrpetty.mcassistant.village.TownPlan.RING;
        int bx = 0, bz = 0;
        double bd = Double.MAX_VALUE;
        for (int sx = -1; sx <= 1; sx += 2) {
            for (int sz = -1; sz <= 1; sz += 2) {
                int kx = sx * ring, kz = sz * ring;
                if (Math.abs(kx - fx) <= 2 && Math.abs(kz - fz) <= 2) continue;          // there already: on from it
                if (crossesSquare(fx, fz, kx, kz)) continue;                             // not to be had without crossing either
                double d = Math.hypot(kx - fx, kz - fz) + Math.hypot(tx - kx, tz - kz);
                if (d < bd) { bd = d; bx = kx; bz = kz; }
            }
        }
        if (bd == Double.MAX_VALUE) return to;
        BlockPos g = f.surfaceAt(c.getX() + bx, c.getZ() + bz);
        return g == null ? to : g;
    }

    /** Does the straight way between these two (from the heart) cross the square? */
    static boolean crossesSquare(int ax, int az, int bx, int bz) {
        int n = Math.max(Math.abs(bx - ax), Math.abs(bz - az));
        for (int i = 1; i < n; i++) {
            if (com.jrpetty.mcassistant.village.TownPlan.isSquare(ax + (bx - ax) * i / n, az + (bz - az) * i / n)) return true;
        }
        return false;
    }

    private static void nextLeg(VillageFolkEntity f, Plan p) {
        p.leg++;
        p.legStart = f.tickCount;
        p.walkTick = -1000;
    }

    /** Along its route, a pause at each waypoint: a word with whoever is by, the fountain, the pillar, a shop window. */
    private static boolean stroll(VillageFolkEntity f, ServerLevel level, Villages.Village v, Plan p) {
        if (Seating.sitting(f)) {                                     // a sit on a bench on the way, or at the end of the walk
            p.legStart = f.tickCount;
            return true;
        }
        if (p.leg >= p.route.size()) {
            // The walk done: a sit on a bench near by, some days (every evening, and till the evening's out is over), else
            // home; of an evening with time in hand and no seat free, a few more corners first, once.
            boolean evening = level.getDayTime() % 24000L >= 12000L;
            if (p.stage == 0 && (evening || f.getRandom().nextBoolean())) {
                p.stage = 1;
                for (Seating.Spot s : StreetAmenities.freeSeats(level, v, f.blockPosition(), evening ? 24 : 16, f)) {
                    if (offSquare(v, s.pos()) && Seating.sit(f, level, s, evening ? p.until : Math.min(p.until, f.tickCount + 700), "after its walk")) return true;
                }
            }
            if (evening && p.kind == Kind.STROLL && p.loops == 0 && p.until - f.tickCount > 800) {
                List<BlockPos> more = route(level, v, f, 3);
                if (!more.isEmpty()) {
                    p.route.addAll(more);
                    p.loops++;
                    p.stage = 0;
                    p.legStart = f.tickCount;
                    p.walkTick = -1000;
                    return true;
                }
            }
            end(f, p, true);
            return false;
        }
        if (f.tickCount < p.pauseUntil) {
            f.getNavigation().stop();
            return true;
        }
        BlockPos to = p.route.get(p.leg);
        if (!walk(f, p, to, p.kind == Kind.SHOPS ? 0.7D : 0.6D, 2.0)) return true;
        // At a waypoint.
        RandomSource r = f.getRandom();
        p.pauseUntil = f.tickCount + 40 + r.nextInt(80);
        if (p.kind == Kind.SHOPS) window(f, level, v, p);
        else waypoint(f, level, v, p);
        nextLeg(f, p);
        return true;
    }

    /** What a stroller does at a waypoint: a greeting, a drink at a fountain, a read of the pillar. */
    private static void waypoint(VillageFolkEntity f, ServerLevel level, Villages.Village v, Plan p) {
        RandomSource r = f.getRandom();
        BlockPos at = f.blockPosition();
        // [rest431] A free seat by the way and time in hand: a while on it, and on. (Only a walk that was done with an hour of the evening
        // left ended on a bench: of twelve folk out of an evening among six benches, one sat down.)
        boolean evening = level.getDayTime() % 24000L >= 12000L;
        if (p.rests < 2 && p.until - f.tickCount > 260 && (f.isOld() || r.nextInt(4) < (evening ? 3 : 1))) {
            for (Seating.Spot s : StreetAmenities.freeSeats(level, v, at, 12, f)) {
                if (!offSquare(v, s.pos()) || !Seating.sit(f, level, s, Math.min(p.until - 40, f.tickCount + 400 + r.nextInt(500)), "on its walk")) continue;
                p.rests++;
                return;
            }
        }
        for (BlockPos q : BlockPos.betweenClosed(at.offset(-5, -1, -5), at.offset(5, 2, 5))) {
            BlockState st = level.getBlockState(q);
            if (st.getBlock() instanceof DrinkingFountainBlock && (warm(level, v) || r.nextInt(3) == 0)) {
                f.getLookControl().setLookAt(q.getX() + 0.5, q.getY() + 0.8, q.getZ() + 0.5);
                DrinkingFountainBlock.sip(level, q.immutable());
                if (r.nextInt(3) == 0) FolkTalk.speak(f, fountainLine(r));
                return;
            }
            if (st.getBlock() instanceof NoticePillarBlock) {
                f.getLookControl().setLookAt(q.getX() + 0.5, q.getY() + 1.2, q.getZ() + 0.5);
                p.pauseUntil += 60;
                List<String> bills = StreetAmenities.bills(level, v);
                if (!bills.isEmpty() && r.nextInt(2) == 0) FolkTalk.speak(f, OutingLines.pillar(r, bills.get(r.nextInt(bills.size()))));
                return;
            }
        }
        for (VillageFolkEntity g : level.getEntitiesOfClass(VillageFolkEntity.class, f.getBoundingBox().inflate(5.0),
                g -> g != f && g.isAlive() && !g.isSleeping() && !g.isBaby())) {
            if (r.nextInt(3) != 0) break;
            f.getLookControl().setLookAt(g, 30.0F, 30.0F);
            FolkTalk.speak(f, OutingLines.passing(r, g.displayNameCap(), level.getDayTime() % 24000L));
            if (f.life().affinity(g.getUUID()) >= Friends.ACQUAINTANCE) Friends.chatted(f, g, 1);
            break;
        }
    }

    /** At a shop front: a look in the window, and at the shop, maybe something bought (once an outing). */
    private static void window(VillageFolkEntity f, ServerLevel level, Villages.Village v, Plan p) {
        RandomSource r = f.getRandom();
        p.pauseUntil += 40;
        BlockPos shop = Villages.builtAt(v.id(), "shop");
        boolean atShop = shop != null && f.blockPosition().distSqr(shop) <= 12 * 12;
        if (!p.bought && atShop && Cafe.open(v.id(), "shop") && canTreat(f, v.id(), 3)
                && !Confidence.holdsBack(f, Confidence.Spend.MARKET) && !TaxBook.holdsBack(f) && r.nextInt(3) != 0) {
            p.bought = true;
            int before = f.purse();
            boolean coin = coinTrade(v.id());                         // [eras] in kind where there is no coin
            String got = coin ? Cafe.folkShops(level, v, f, false) : Cafe.folkShopsInKind(level, v, f);
            if (got != null) {
                spent(v.id(), p.day, before - f.purse());
                FolkTalk.speak(f, coin ? OutingLines.bought(r, got) : Barter.treatWords(r, v.id(), got));
                f.persona().remember(p.day, "I bought " + got + " looking round the shops", 1);
                return;
            }
        }
        // A market day's stall (the stalls stand on the square: the market is the day's event).
        if (!p.bought && Market.marketDay(v.id(), p.day) && Footways.square(v, f.getBlockX(), f.getBlockZ()) && canTreat(f, v.id(), 2)
                && !Confidence.holdsBack(f, Confidence.Spend.MARKET) && r.nextInt(2) == 0) {
            p.bought = true;
            int before = f.purse();
            String got = Stalls.buy(level, v, f, p.day);                // [eras] a swap, a share or a ration where there is no coin
            if (got != null) {
                spent(v.id(), p.day, before - f.purse());
                FolkTalk.speak(f, coinTrade(v.id()) ? OutingLines.bought(r, got) : Barter.treatWords(r, v.id(), got));
                return;
            }
        }
        if (r.nextInt(3) == 0) FolkTalk.speak(f, OutingLines.window(r));
    }

    /** Warm out: summer, or a clear spring day. */
    static boolean warm(ServerLevel level, Villages.Village v) {
        Seasons.Season s = Seasons.season(v.id(), level.getDayTime() / 24000L);
        return !level.isRaining() && (s == Seasons.Season.SUMMER || s == Seasons.Season.SPRING);
    }

    /**
     * The tavern or the café: in at the door, served in its turn, paid for; then a seat out on the terrace in good weather
     * (or within, in the wet), and an hour of it. Another drink, maybe.
     */
    private static boolean venue(VillageFolkEntity f, ServerLevel level, Villages.Village v, Plan p, boolean drink) {
        if (p.at == null) { end(f, p, false); return false; }
        if (p.stage == 0) {
            if (!walk(f, p, p.at, 0.8D, 3.5)) return true;
            p.stage = 1;
        }
        if (p.stage == 1) {
            ServiceQueue.Turn turn = ServiceQueue.turn(f, level, drink ? ServiceRole.TAVERN : ServiceRole.CAFE, drink ? "a drink" : "");
            if (turn == ServiceQueue.Turn.BUSY) return true;
            if (turn == ServiceQueue.Turn.CLOSED) { end(f, p, true); return false; }
            int before = f.purse();
            boolean had = drink ? buyDrink(f, level, v, p) : buyBite(f, level, v, p);
            spent(v.id(), p.day, before - f.purse());
            if (!had) {
                if (f.getRandom().nextInt(2) == 0) FolkTalk.speak(f, OutingLines.without(f.getRandom(), drink));
            }
            p.stage = 2;
            p.talkTick = f.tickCount;
            // A seat: out on the terrace if it is dry, a friend's seat beside it if one is there.
            for (Seating.Spot s : StreetAmenities.freeSeats(level, v, p.at, 10, f)) {
                if (!offSquare(v, s.pos())) continue;
                if (Seating.sit(f, level, s, p.until, drink ? "with a drink" : "with a bite")) {
                    p.seat = s;
                    break;
                }
            }
            return true;
        }
        // There: sat with it, or standing by the bar.
        if (p.seat == null && f.position().distanceToSqr(p.at.getX() + 0.5, p.at.getY(), p.at.getZ() + 0.5) > 4.0 * 4.0) {
            walk(f, p, p.at, 0.7D, 2.5);
        } else if (p.seat != null && !Seating.sitting(f)) {
            end(f, p, true);
            return false;
        }
        RandomSource r = f.getRandom();
        if (!drink && f.tickCount - p.talkTick < 400 && f.tickCount % 40 == 0) {
            level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, new ItemStack(Items.BREAD)), f.getX(), f.getEyeY() - 0.2, f.getZ(), 3, 0.1, 0.05, 0.1, 0.02);
            f.playSound(SoundEvents.GENERIC_EAT, 0.4F, 1.0F);
        }
        if (f.tickCount - p.talkTick > 300 + r.nextInt(200)) {
            p.talkTick = f.tickCount;
            List<Entity> by = Seating.besideMe(level, f);
            if (!by.isEmpty() && by.get(0) instanceof VillageFolkEntity g) converse(f, g, level, v, p);
            else if (drink && p.drinks >= 2) FolkTalk.speak(f, OutingLines.merry(r));
            else if (r.nextInt(3) == 0) FolkTalk.speak(f, drink ? OutingLines.drinkAlone(r) : OutingLines.biteAlone(r));
            // Another, if it can spare it and it is that sort.
            int most = f.life().has(Social.Trait.EASYGOING) || f.life().has(Social.Trait.SOCIABLE) ? 3 : 2;
            if (drink && p.drinks < most && f.purse() >= 3 && r.nextInt(3) == 0 && !Confidence.holdsBack(f, Confidence.Spend.TAVERN)) {
                int before = f.purse();
                if (buyDrink(f, level, v, p)) spent(v.id(), p.day, before - f.purse());
            }
        }
        return true;
    }

    /**
     * A drink at the bar, paid for: one of the café's drinks out of the stores at the town's price, out of its purse into
     * the till (Tavern.till: the treasury and the tavern's takings), the bottle back to the stores; the master brewer's
     * stout or the brewer's mead the first time of an evening, as the tavern pours them (Tavern.drink).
     */
    static boolean buyDrink(VillageFolkEntity f, ServerLevel level, Villages.Village v, Plan p) {
        if (LawBook.dry(v.id())) return false;
        if (p.drinks == 0 && Confidence.holdsBack(f, Confidence.Spend.TAVERN)) return false;   // [wpb] wary: it nurses the evening
        ItemStack d = Tavern.pour(level, v, f.getRandom());
        if (d.isEmpty()) {
            Cafe.Drink usual = Cafe.DRINKS.get(Math.floorMod(f.getUUID().hashCode(), Cafe.DRINKS.size()));
            Stockroom.missed(level, v.id(), Stockroom.Seller.TAVERN, Cafe.drink(usual));
            return false;
        }
        if (!coinTrade(v.id())) {
            // [eras] No coin over the bar: the commons pours it, barter takes something of its own for it, the plan rations it.
            if (Barter.payTreat(level, v, f, d) == null) {
                Crafts.store(level, v, d);
                return false;
            }
        } else {
        int price = Math.max(1, Stockroom.asked(level, v.id(), d, 1, 1));
        if (!f.spend(price)) {
            Crafts.store(level, v, d);
            return false;
        }
        Ledger.addCoins(v.id(), price);                               // into the till, as the bar's own (Tavern.drink)
        Economy.spentInTown(v.id(), price);
        Stockroom.sold(level, v.id(), Stockroom.Seller.TAVERN, d, 1, price);
        Tavern.book(v.id(), "tavern.takings", price);
        }
        Cafe.Drink kind = Cafe.drinkFor(Cafe.drinkOf(d) == null ? "" : Cafe.drinkOf(d));
        if (kind != null) f.addEffect(new MobEffectInstance(kind.effect(), kind.ticks(), 0));
        empties(level, v, f, new ItemStack(Items.GLASS_BOTTLE));
        f.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
        p.drinks++;
        p.bought = true;
        if (p.drinks == 1) FolkTalk.speak(f, OutingLines.firstDrink(f.getRandom(), d.getHoverName().getString()));
        f.persona().remember(p.day, "I had " + d.getHoverName().getString().toLowerCase(Locale.ROOT) + " at the tavern", 1);
        return true;
    }

    /** A bite at the café's counter, paid for (Cafe.folkBuys: the town's price, into the books). */
    static boolean buyBite(VillageFolkEntity f, ServerLevel level, Villages.Village v, Plan p) {
        if (Confidence.holdsBack(f, Confidence.Spend.CAFE) || TaxBook.holdsBack(f)) return false;
        String had = coinTrade(v.id()) ? Cafe.folkBuys(level, v, f) : Cafe.folkHasInKind(level, v, f);   // [eras] in kind where there is no coin
        if (had == null) return false;
        p.bought = true;
        FolkTalk.speak(f, coinTrade(v.id()) ? OutingLines.bite(f.getRandom(), had) : Barter.treatWords(f.getRandom(), v.id(), had));
        f.persona().remember(p.day, "I had " + had.toLowerCase(Locale.ROOT) + " at the café", 1);
        return true;
    }

    /** An empty (a bottle, a bowl) into the litter bin near by if there is one with room, else back to the stores as ever. */
    static void empties(ServerLevel level, Villages.Village v, VillageFolkEntity f, ItemStack empty) {
        if (!StreetAmenities.toBin(level, f.blockPosition(), empty)) Crafts.store(level, v, empty);
    }

    /** Friends sat together: the asker waits for the other, then they talk, turn about, and like each other the better. */
    private static boolean friends(VillageFolkEntity f, ServerLevel level, Villages.Village v, Plan p) {
        if (p.seat == null) { end(f, p, false); return false; }
        if (!Seating.sitting(f)) {
            if (p.stage > 0) { end(f, p, true); return false; }       // got up (called away): the outing is over
            if (!Seating.sit(f, level, p.seat, p.until, p.withName.isEmpty() ? "on a bench" : "with " + p.withName)) {
                end(f, p, false);
                return false;
            }
            p.stage = 1;
            p.talkTick = f.tickCount;
            return true;
        }
        if (!Seating.seated(f)) return true;
        if (p.stage == 1) {
            p.stage = 2;
            if (!p.leader && f.getRandom().nextInt(2) == 0) FolkTalk.speak(f, OutingLines.arrive(f.getRandom(), p.withName));
        }
        if (p.kind == Kind.BESIDE && p.player != null) return besidePlayer(f, level, v, p);
        if (f.tickCount - p.talkTick < 280 + f.getRandom().nextInt(160)) return true;
        p.talkTick = f.tickCount;
        List<Entity> by = Seating.besideMe(level, f);
        VillageFolkEntity mate = null;
        for (Entity e : by) if (e instanceof VillageFolkEntity g && (p.with == null || g.getUUID().equals(p.with))) { mate = g; break; }
        if (mate == null) for (Entity e : by) if (e instanceof VillageFolkEntity g) { mate = g; break; }
        if (mate != null) converse(f, mate, level, v, p);
        else if (f.tickCount - p.started > 1400 && p.leader) {
            // Stood up: the friend never came.
            if (!p.withName.isEmpty()) FolkTalk.speak(f, OutingLines.stoodUp(f.getRandom(), p.withName));
            end(f, p, true);
            return false;
        }
        return true;
    }

    /** A turn of talk between two sat together: one speaks, the other answers; both the warmer for it. */
    static void converse(VillageFolkEntity a, VillageFolkEntity b, ServerLevel level, Villages.Village v, Plan p) {
        if (a.getUUID().compareTo(b.getUUID()) > 0 && PLANS.containsKey(b.getUUID())) return;   // the other leads the talk
        RandomSource r = a.getRandom();
        Friends.chatted(a, b, Friends.CHAT);
        if (level.getNearestPlayer(a, 32.0) == null) return;          // nobody near to hear it: the warmth, not the words
        String[] t = OutingLines.talk(a, b, level, v, r);
        a.getLookControl().setLookAt(b, 30.0F, 30.0F);
        b.getLookControl().setLookAt(a, 30.0F, 30.0F);
        FolkTalk.speak(a, t[0]);
        b.sayLater(t[1], 50 + r.nextInt(20));
        if (r.nextInt(4) == 0) Manner.laugh(b);
    }

    /** A couple walking out: the one leads the walk, the other at its side; at the end, a sit together. */
    private static boolean couple(VillageFolkEntity f, ServerLevel level, Villages.Village v, Plan p) {
        if (!p.leader) {
            Plan q = p.with == null ? null : PLANS.get(p.with);
            if (q == null || !(level.getEntity(p.with) instanceof VillageFolkEntity lead)) { end(f, p, true); return false; }
            if (q.seat != null && Seating.sitting(lead)) {
                for (Seating.Spot b : Seating.beside(level, q.seat)) {
                    if (!Seating.taken(level, b, f) && Seating.sit(f, level, b, q.until, "with " + lead.displayNameCap())) return true;
                }
            }
            if (Seating.sitting(f)) return true;
            if (f.distanceToSqr(lead) > 2.5 * 2.5) {
                if (f.getNavigation().isDone() || f.tickCount - p.walkTick > 30) {
                    f.getNavigation().moveTo(lead, 0.75D);
                    p.walkTick = f.tickCount;
                }
            } else {
                f.getNavigation().stop();
                f.getLookControl().setLookAt(lead, 20.0F, 20.0F);
            }
            return true;
        }
        if (Seating.sitting(f)) {
            if (f.tickCount - p.talkTick > 400 && level.getEntity(p.with) instanceof VillageFolkEntity g && Seating.seated(g)) {
                p.talkTick = f.tickCount;
                converse(f, g, level, v, p);
            }
            return true;
        }
        if (p.leg >= p.route.size()) {
            if (p.stage == 0) {
                p.stage = 1;
                for (Seating.Spot s : StreetAmenities.freeSeats(level, v, f.blockPosition(), 20, f)) {
                    if (!offSquare(v, s.pos())) continue;
                    boolean pair = false;
                    for (Seating.Spot b : Seating.beside(level, s)) if (!Seating.taken(level, b, f)) { pair = true; break; }
                    if (pair && Seating.sit(f, level, s, Math.min(p.until, f.tickCount + 900), "with " + p.withName)) {
                        p.seat = s;
                        p.talkTick = f.tickCount;
                        return true;
                    }
                }
            }
            end(f, p, true);
            return false;
        }
        // Waits for the other to catch up before each leg.
        if (level.getEntity(p.with) instanceof VillageFolkEntity other && other.distanceToSqr(f) > 6.0 * 6.0 && f.tickCount - p.legStart < 400) {
            f.getNavigation().stop();
            return true;
        }
        if (!walk(f, p, p.route.get(p.leg), 0.55D, 2.0)) return true;
        if (f.getRandom().nextInt(3) == 0 && level.getEntity(p.with) instanceof VillageFolkEntity g) converse(f, g, level, v, p);
        nextLeg(f, p);
        return true;
    }

    /** The parent at the park: there with the children, sat by them or standing watching. */
    private static boolean family(VillageFolkEntity f, ServerLevel level, Villages.Village v, Plan p) {
        if (p.at == null) { end(f, p, false); return false; }
        if (p.stage == 0) {
            if (!walk(f, p, p.at, 0.6D, 6.0)) return true;
            p.stage = 1;
            for (Seating.Spot s : StreetAmenities.freeSeats(level, v, p.at, 14, f)) {
                if (offSquare(v, s.pos()) && Seating.sit(f, level, s, p.until, "watching the children")) { p.seat = s; break; }
            }
        }
        if (p.seat == null) f.getNavigation().stop();
        if (f.tickCount - p.talkTick > 500) {
            p.talkTick = f.tickCount;
            if (f.getRandom().nextInt(3) == 0) FolkTalk.speak(f, OutingLines.parent(f.getRandom()));
        }
        return true;
    }

    /** An old folk in the sun: sat a long while, a word now and then, a doze. */
    private static boolean sun(VillageFolkEntity f, ServerLevel level, Villages.Village v, Plan p) {
        if (p.seat == null) { end(f, p, false); return false; }
        if (!Seating.sitting(f)) {
            if (p.stage > 0 || !Seating.sit(f, level, p.seat, p.until, p.kind == Kind.SUN ? "in the sun" : "sat out")) { end(f, p, true); return false; }
            p.stage = 1;
            p.talkTick = f.tickCount;
            return true;
        }
        if (Seating.seated(f) && f.tickCount - p.talkTick > 600) {
            p.talkTick = f.tickCount;
            List<Entity> by = Seating.besideMe(level, f);
            if (!by.isEmpty() && by.get(0) instanceof VillageFolkEntity g) converse(f, g, level, v, p);
            else if (f.getRandom().nextInt(2) == 0) FolkTalk.speak(f, p.kind == Kind.SUN ? OutingLines.sun(f.getRandom()) : OutingLines.sitOut(f.getRandom()));
        }
        return true;
    }

    // ------------------------------------------------------------------ [seen415] round the fire

    /** A place by the camp fire nobody else is sat at or making for. */
    @Nullable
    private static BlockPos fireside(ServerLevel level, Villages.Village v, VillageFolkEntity f) {
        BlockPos fire = Tents.fire(level, v.id());
        if (fire == null) return null;
        java.util.Set<BlockPos> taken = new java.util.HashSet<>();
        for (Map.Entry<UUID, Plan> e : PLANS.entrySet()) {
            if (e.getValue().kind == Kind.FIRESIDE && e.getValue().at != null && !e.getKey().equals(f.getUUID())) taken.add(e.getValue().at);
        }
        return Tents.byTheFire(level, fire, taken, Math.floorMod(f.getUUID().hashCode(), 8));
    }

    /** Sat by the fire (VillageFolkEntity.isImmobile, travel: still). */
    public static boolean heldStill(VillageFolkEntity f) {
        Plan p = PLANS.get(f.getUUID());
        return p != null && p.kind == Kind.FIRESIDE && p.stage > 0;
    }

    /**
     * On its way to the fire or sat at it: held to it (VillageFolkEntity.aiStep, before the rest of its brain, as a sitter on a
     * bench is: Seating.hold) till its time is up, it rains, it is bedtime, or it is called away. True while it is.
     */
    public static boolean hold(VillageFolkEntity f) {
        Plan p = PLANS.get(f.getUUID());
        if (p == null || p.kind != Kind.FIRESIDE || !(f.level() instanceof ServerLevel level)) return false;
        boolean beat = (f.tickCount + f.getId()) % 20 == 0;
        boolean away = f.ownerId() == null || f.tickCount > p.until || !f.isAlive() || f.isSleeping() || f.isPassenger() || f.getTarget() != null || f.hurtTime > 0
            || Raids.underAlarm(f.ownerId()) || f.companionPlayer() != null || f.guidePlayer() != null || f.isHired();
        if (!away && beat) {
            long t = level.getDayTime() % 24000L;
            away = busy(f) || level.isRaining() || t < 12000L || t >= f.bedtimeTick();
        }
        Villages.Village v = away ? null : Villages.get(f.ownerId());
        if (v == null) {
            end(f, p, p.stage > 0);
            return false;
        }
        f.lastLeisureTick = f.tickCount;
        f.hobbyNow = p.doing();
        if (beat || p.stage == 0 && f.tickCount % 5 == 0) byTheFire(f, level, v, p);
        if (PLANS.get(f.getUUID()) != p) return false;
        if (p.stage > 0) {
            f.getNavigation().stop();
            f.setDeltaMovement(0.0, Math.min(0.0, f.getDeltaMovement().y), 0.0);
        }
        return true;
    }

    /** Sat on the ground by the fire, looking into it: a word now and then with whoever is there, a player who comes up included. */
    private static boolean byTheFire(VillageFolkEntity f, ServerLevel level, Villages.Village v, Plan p) {
        BlockPos fire = Tents.fire(level, v.id());
        if (fire == null || p.at == null) { end(f, p, p.stage > 0); return false; }
        if (p.stage == 0) {
            net.minecraft.world.phys.Vec3 spot = net.minecraft.world.phys.Vec3.atBottomCenterOf(p.at);
            double off = f.position().distanceToSqr(spot);
            if (f.tickCount - p.legStart > 900) { end(f, p, false); return false; }
            if (off > 4.0) {
                walk(f, p, p.at, 0.8, 0.9);
                return true;
            }
            // The last step or two straight at it: a walk is over a pace short of where it was going.
            if (p.pauseUntil == 0) p.pauseUntil = f.tickCount + 60;
            if (off > 0.25 && f.tickCount < p.pauseUntil) {
                Seats.stepTo(f, spot);
                return true;
            }
            p.stage = 1;
            p.talkTick = f.tickCount - 200;
            f.getNavigation().stop();
        }
        FolkAction.keep(f, FolkAction.Act.SIT_GROUND, 40);
        f.setYBodyRot((float) (net.minecraft.util.Mth.atan2(fire.getZ() + 0.5 - f.getZ(), fire.getX() + 0.5 - f.getX()) * net.minecraft.util.Mth.RAD_TO_DEG) - 90.0F);
        if (f.tickCount - p.talkTick < 100) return true;                 // its head where the talk is
        f.getLookControl().setLookAt(fire.getX() + 0.5, fire.getY() + 0.4, fire.getZ() + 0.5, 20.0F, 20.0F);
        if (f.tickCount - p.talkTick < 400 + Math.floorMod(f.getUUID().hashCode(), 200)) return true;
        p.talkTick = f.tickCount;
        Player by = level.getNearestPlayer(f, 5.0);
        if (by != null && !by.isSpectator() && f.getRandom().nextInt(2) == 0) {
            f.getLookControl().setLookAt(by, 30.0F, 30.0F);
            if (p.player == null) {
                p.player = by.getUUID();
                f.persona().feelFor(by.getUUID(), by.getGameProfile().getName(), 1);
                FolkTalk.speak(f, Tents.founders(v.id()) ? OutingLines.joinTheFounders(f.getRandom()) : OutingLines.joinTheFire(f.getRandom()));
            } else FolkTalk.speak(f, OutingLines.toPlayer(f, by, level, v, f.getRandom()));
            return true;
        }
        List<VillageFolkEntity> mates = new ArrayList<>();
        for (Map.Entry<UUID, Plan> e : PLANS.entrySet()) {
            if (e.getValue().kind == Kind.FIRESIDE && e.getValue().stage > 0 && !e.getKey().equals(f.getUUID())
                && level.getEntity(e.getKey()) instanceof VillageFolkEntity g && g.distanceToSqr(f) < 49.0) mates.add(g);
        }
        if (!mates.isEmpty() && f.getRandom().nextInt(3) > 0) converse(f, mates.get(f.getRandom().nextInt(mates.size())), level, v, p);
        else if (level.getNearestPlayer(f, 24.0) != null) FolkTalk.speak(f, Tents.founders(v.id()) ? OutingLines.foundersFire(f.getRandom()) : OutingLines.fireside(f.getRandom()));
        return true;
    }

    // ------------------------------------------------------------------ the children

    /**
     * A child's afternoon (VillageFolkEntity, before the park's play): on its parent's outing to the park, it goes along
     * and runs about near it; the young (thirteen and over) hang about together at the edge of the green of a late
     * afternoon, some days. True while it is about it.
     */
    static boolean child(VillageFolkEntity kid, ServerLevel level) {
        if (!live || !kid.isBaby() || kid.isSleeping()) return false;
        Plan p = PLANS.get(kid.getUUID());
        long t = level.getDayTime() % 24000L, day = level.getDayTime() / 24000L;
        if (p != null && (kid.tickCount > p.until || p.day != day)) {
            PLANS.remove(kid.getUUID());
            p = null;
        }
        if (p == null) p = teens(kid, level, t, day);
        if (p == null) return false;
        p.driven = kid.tickCount;
        kid.hobbyNow = p.doing();
        if (p.kind == Kind.FAMILY) {
            if (!(level.getEntity(p.with) instanceof VillageFolkEntity parent) || !PLANS.containsKey(p.with)) {
                PLANS.remove(kid.getUUID());
                return false;
            }
            if (kid.distanceToSqr(parent) > 7.0 * 7.0) {
                if (kid.getNavigation().isDone() || kid.tickCount - p.walkTick > 30) {
                    kid.getNavigation().moveTo(parent, 1.0D);
                    p.walkTick = kid.tickCount;
                }
            } else if (kid.getNavigation().isDone() && kid.getRandom().nextInt(10) == 0) {
                BlockPos run = kid.surfaceAt(parent.getBlockX() + kid.getRandom().nextInt(9) - 4, parent.getBlockZ() + kid.getRandom().nextInt(9) - 4);
                if (run != null) kid.walkTo(run, 1.1D);
                if (kid.getRandom().nextInt(8) == 0) FolkTalk.speak(kid, OutingLines.child(kid.getRandom()));
            }
            return true;
        }
        // The young at the edge of the green.
        if (p.at == null || t >= 12800L || level.isRaining()) {
            PLANS.remove(kid.getUUID());
            return false;
        }
        int h = Math.floorMod(kid.getUUID().hashCode(), 9);
        BlockPos spot = p.at.offset(h % 3 - 1, 0, h / 3 - 1);
        if (kid.blockPosition().distSqr(spot) > 2.0 * 2.0) {
            if (kid.getNavigation().isDone() || kid.tickCount - p.walkTick > 60) {
                kid.walkTo(spot, 0.8D);
                p.walkTick = kid.tickCount;
            }
            return true;
        }
        kid.getNavigation().stop();
        if (kid.tickCount - p.talkTick > 400 + kid.getRandom().nextInt(300)) {
            p.talkTick = kid.tickCount;
            for (VillageFolkEntity o : level.getEntitiesOfClass(VillageFolkEntity.class, kid.getBoundingBox().inflate(4.0),
                    o -> o != kid && o.isBaby() && o.ageYears() >= 13)) {
                kid.getLookControl().setLookAt(o, 30.0F, 30.0F);
                String[] t2 = OutingLines.teens(kid.getRandom());
                FolkTalk.speak(kid, t2[0]);
                o.sayLater(t2[1], 50);
                Friends.chatted(kid, o, Friends.CHAT);
                break;
            }
        }
        return true;
    }

    /** A late afternoon at the edge of the green, for the young, two days in three: the same spot for all of the town's. */
    @Nullable
    private static Plan teens(VillageFolkEntity kid, ServerLevel level, long t, long day) {
        if (kid.ageYears() < 13 || t < 9000L || t >= 12500L || level.isRaining()
                || kid.ownerId() != null && School.stands(kid.ownerId()) && School.lessonTime(level, kid.ownerId())) return null;
        Long was = DECIDED.put(kid.getUUID(), day * 4 + 2);
        if (was != null && was == day * 4 + 2) return null;
        if (Math.floorMod(day * 13 + kid.getUUID().hashCode(), 3) == 0) return null;
        Villages.Village v = Villages.get(kid.ownerId());
        if (v == null) return null;
        BlockPos edge = StreetAmenities.edgeOfGreen(level, v);
        if (edge == null) return null;
        Plan p = new Plan(Kind.TEENS, day, kid.tickCount, 1800 + kid.getRandom().nextInt(600));
        p.at = edge;
        p.where = "the edge of the green";
        PLANS.put(kid.getUUID(), p);
        counted(v.id(), day, Kind.TEENS);
        return p;
    }

    // ------------------------------------------------------------------ the player

    /**
     * A player sat down on the furniture (Seating.playerSits): the folk near by who likes it best and has time on its hands
     * comes and sits beside it, if a seat beside is free.
     */
    static void playerSat(ServerLevel level, Player p, Seating.Spot spot) {
        if (!live) return;
        Villages.Village v = Villages.nearest(level, spot.pos(), 96);
        if (v == null) return;
        List<Seating.Spot> beside = Seating.beside(level, spot), free = new ArrayList<>();
        for (Seating.Spot b : beside) if (!Seating.taken(level, b, null)) free.add(b);
        VillageFolkEntity best = null;
        Seating.Spot already = null;
        int warmest = Friends.FRIEND - 1;
        for (VillageFolkEntity f : level.getEntitiesOfClass(VillageFolkEntity.class, new net.minecraft.world.phys.AABB(spot.pos()).inflate(24.0),
                f -> f.isAlive() && !f.isBaby() && v.id().equals(f.ownerId()))) {
            int a = f.persona().affinity(p.getUUID());
            if (a <= warmest || busy(f) || !timeOnItsHands(f, level)) continue;
            Plan was = PLANS.get(f.getUUID());
            if (was != null && was.kind != Kind.STROLL && was.kind != Kind.SUN && was.kind != Kind.SIT) continue;
            // [lifefix] Sat (or sitting down) beside it already on a sit of its own: it stays, for the player's company.
            Seating.Spot mine = Seating.spotOf(f);
            boolean there = mine != null && beside.contains(mine);
            if (!there && free.isEmpty()) continue;
            best = f;
            warmest = a;
            already = there ? mine : null;
        }
        if (best == null) return;
        Plan was = PLANS.remove(best.getUUID());
        if (was != null && already == null) end(best, was, false);
        long day = level.getDayTime() / 24000L;
        Plan q = new Plan(Kind.BESIDE, day, best.tickCount, 1800);
        q.seat = already != null ? already : free.get(0);
        q.player = p.getUUID();
        q.with = p.getUUID();
        q.withName = p.getName().getString();
        q.leader = false;
        q.where = Seating.on(level, q.seat);
        PLANS.put(best.getUUID(), q);
        counted(v.id(), day, Kind.BESIDE);
        best.brain("going to sit with " + q.withName);
        LOG.info("[MCA-OUTINGS] {}: {} goes to sit beside {} {}", Villages.name(v.id()), best.displayNameCap(), q.withName, q.where);
    }

    /** Off work, or its evening, or a day off. */
    static boolean timeOnItsHands(VillageFolkEntity f, ServerLevel level) {
        return f.offWorkNow() || level.getDayTime() % 24000L >= 12000L || WeekendLife.free(f);
    }

    /** Beside a player: a word to it now and then, while the player stays sat; the warmer to it for the company. */
    private static boolean besidePlayer(VillageFolkEntity f, ServerLevel level, Villages.Village v, Plan p) {
        Player pl = level.getPlayerByUUID(p.player);
        Seating.Spot theirs = pl == null ? null : Seating.playerSpot(level, pl);
        if (theirs == null || f.distanceToSqr(pl) > 4.0 * 4.0) {
            if (pl != null && f.tickCount - p.started > 200 && f.getRandom().nextInt(2) == 0) FolkTalk.speak(f, OutingLines.playerLeft(f.getRandom()));
            end(f, p, true);
            return false;
        }
        f.getLookControl().setLookAt(pl, 30.0F, 30.0F);
        if (f.tickCount - p.talkTick < 300) return true;
        p.talkTick = f.tickCount;
        f.persona().feelFor(pl.getUUID(), pl.getName().getString(), 1);
        FolkTalk.speak(f, OutingLines.toPlayer(f, pl, level, v, f.getRandom()));
        return true;
    }

    /**
     * What a player says, heard here first (FolkTalk): "Fancy a drink? My treat." or "Let's get a bite at the café, my
     * treat." The folk's answer, or null if it was not that.
     */
    @Nullable
    static String talk(VillageFolkEntity f, Player p, String text) {
        if (text == null || text.isEmpty()) return null;
        String t = text.toLowerCase(Locale.ROOT);
        boolean drink = t.contains("fancy a drink") || t.contains("buy you a drink") || t.contains("drink? my treat") || t.contains("drink on me");
        boolean bite = t.contains("get a bite") || t.contains("buy you a meal") || t.contains("bite at the caf") || t.contains("lunch on me")
            || t.contains("meal on me");
        if (!drink && !bite) return null;
        if (!(f.level() instanceof ServerLevel level) || f.isBaby()) return "I'm a bit young for that.";
        Villages.Village v = Villages.get(f.ownerId());
        if (v == null) return "I've nowhere here to take you.";
        UUID village = v.id();
        long day = level.getDayTime() / 24000L, now = level.getGameTime(), t24 = level.getDayTime() % 24000L;
        RandomSource r = f.getRandom();
        if (drink) {
            if (Tavern.of(village) == null) return "There's no tavern here. One day, maybe.";
            if (LawBook.dry(village)) return "The town's dry by law. I'd only get us both fined.";
            if (!LawBook.tavernOpen(village, t24) || Appropriations.tavernShut(village, day)) return "The tavern's shut just now. Another time.";
        } else {
            if (Villages.builtAt(village, "cafe") == null) return "There's no café here yet.";
            if (!Cafe.open(village, "cafe")) return "The café's got nobody behind the counter just now.";
        }
        if (!coinTrade(village)) return EconomyEra.collective(village) ? "Coin's for trade abroad here. The plan rations the rest."   // [eras]
            : "Nobody here takes coin for that. Not yet, anyway.";
        if (busy(f) || !timeOnItsHands(f, level)) return OutingLines.busyNow(r);
        if (f.persona().affinity(p.getUUID()) < Friends.ACQUAINTANCE) return OutingLines.strangerTreat(r);
        if (Market.coinsHeld(p) < 2) return "That's kind, but you've not the coin on you. Next time.";
        Plan was = PLANS.remove(f.getUUID());
        if (was != null) end(f, was, false);
        TREATS.put(f.getUUID(), new Treat(p.getUUID(), p.getName().getString(), drink, now + 3600L));
        DECIDED.remove(f.getUUID());
        return OutingLines.acceptTreat(r, drink);
    }

    private static Plan treatPlan(VillageFolkEntity f, ServerLevel level, Villages.Village v, Treat t, long day) {
        Plan p = new Plan(Kind.TREAT, day, f.tickCount, 3000);
        p.player = t.player;
        p.with = t.player;
        p.withName = t.playerName;
        p.at = t.drink ? (Tavern.of(v.id()) == null ? null : Tavern.of(v.id()).anchor()) : Villages.builtAt(v.id(), "cafe");
        p.where = t.drink ? "the tavern" : "the café";
        p.leader = false;
        return p;
    }

    /**
     * The treat: to the place, a seat there, and waiting for the player; once it is by, the player pays at the counter for
     * the folk's drink or bite (and its own) out of its coin, at the town's price, and the folk has it there and then.
     */
    private static boolean treat(VillageFolkEntity f, ServerLevel level, Villages.Village v, Plan p) {
        Treat t = TREATS.get(f.getUUID());
        if (t == null || p.at == null) { end(f, p, false); return false; }
        Player pl = level.getPlayerByUUID(t.player);
        if (p.stage == 0) {
            if (!walk(f, p, p.at, 0.8D, 3.5)) return true;
            p.stage = 1;
            for (Seating.Spot s : StreetAmenities.freeSeats(level, v, p.at, 10, f)) {
                if (!offSquare(v, s.pos())) continue;
                boolean pair = false;
                for (Seating.Spot b : Seating.beside(level, s)) if (!Seating.taken(level, b, f)) { pair = true; break; }
                if (pair && Seating.sit(f, level, s, p.until, "waiting for " + t.playerName)) { p.seat = s; break; }
            }
            p.talkTick = f.tickCount;
        }
        if (!t.paid) {
            if (pl != null && pl.distanceToSqr(f) <= 6.0 * 6.0 && pl instanceof ServerPlayer sp) {
                String said = pay(level, v, sp, f, t);
                FolkTalk.speak(f, said);
                if (!t.paid) {
                    TREATS.remove(f.getUUID());
                    end(f, p, true);
                    return false;
                }
                p.talkTick = f.tickCount;
                p.until = Math.max(p.until, f.tickCount + 1500);
            } else if (level.getGameTime() > t.until || f.tickCount - p.started > 2600) {
                FolkTalk.speak(f, OutingLines.treatNoShow(f.getRandom(), t.playerName));
                f.persona().feelFor(t.player, t.playerName, -2);
                TREATS.remove(f.getUUID());
                end(f, p, true);
                return false;
            }
            return true;
        }
        if (pl == null || pl.distanceToSqr(f) > 10.0 * 10.0) {
            TREATS.remove(f.getUUID());
            end(f, p, true);
            return false;
        }
        f.getLookControl().setLookAt(pl, 30.0F, 30.0F);
        if (f.tickCount - p.talkTick > 360) {
            p.talkTick = f.tickCount;
            FolkTalk.speak(f, OutingLines.toPlayer(f, pl, level, v, f.getRandom()));
        }
        return true;
    }

    /**
     * The player pays for the treat at the counter: the folk's drink (the café's, out of the stores) or bite (the café's
     * menu), and one for the player, at the town's price for the pair, out of its coin into the till; the folk has its
     * one there and then. What the folk says.
     */
    static String pay(ServerLevel level, Villages.Village v, ServerPlayer p, VillageFolkEntity f, Treat t) {
        UUID village = v.id();
        List<ItemStack> goods = t.drink ? Cafe.drinksInStores(level, village) : Cafe.menuGoods(level, village);
        if (goods.isEmpty()) return t.drink ? "The casks are dry. Never mind: the company's the thing." : "Nothing on the counter. Never mind.";
        ItemStack one = goods.get(f.getRandom().nextInt(goods.size())).copyWithCount(1);
        boolean two = Market.stock(level, village, s -> ItemStack.isSameItemSameComponents(s, one)) >= 2;
        ShopDesk.Quote q = ShopDesk.quote(level, village, p, List.of(one), List.of(two ? 2 : 1));
        int price = Math.max(1, q.total());
        if (Market.coinsHeld(p) < price) return "That's " + price + " for the pair, and you've " + Market.coinsHeld(p) + ". My shout, then. Next time.";
        if (!TownWork.take(level, v, s -> ItemStack.isSameItemSameComponents(s, one), two ? 2 : 1)) return "They've just run out. Typical.";
        Market.payOut(p, price);
        Tavern.till(village, price);
        CoinCensus.playerIn(village, price, p, PlayerFinance.Cat.FOOD, t.drink ? "a drink for a friend" : "a meal for a friend");
        Stockroom.sold(level, village, t.drink ? Stockroom.Seller.TAVERN : Stockroom.Seller.CAFE, one, two ? 2 : 1, price);
        if (two && !p.getInventory().add(one.copy())) p.drop(one.copy(), false);
        // The folk's own, had there and then.
        Cafe.Drink kind = Cafe.drinkFor(Cafe.drinkOf(one) == null ? "" : Cafe.drinkOf(one));
        if (kind != null) {
            f.addEffect(new MobEffectInstance(kind.effect(), kind.ticks(), 0));
            empties(level, v, f, new ItemStack(Items.GLASS_BOTTLE));
        } else {
            f.heal(2.0F);
        }
        f.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
        t.paid = true;
        f.persona().feelFor(p.getUUID(), p.getName().getString(), Friends.PLAYER_DINNER / 2 + 2);
        f.persona().remember(level.getDayTime() / 24000L, p.getName().getString() + " stood me " + one.getHoverName().getString().toLowerCase(Locale.ROOT)
            + " at " + (t.drink ? "the tavern" : "the café"), 4);
        p.displayClientMessage(Component.literal("You paid " + price + (price == 1 ? " coin" : " coins") + " for " + (two ? "two: " : "")
            + one.getHoverName().getString() + "."), true);
        counted(village, level.getDayTime() / 24000L, Kind.TREAT);
        return OutingLines.thanks(f.getRandom(), one.getHoverName().getString(), p.getName().getString());
    }

    // ------------------------------------------------------------------ ending

    /** The outing over: up off its seat, the invitation it gave let go, and a line on its card. */
    static void end(VillageFolkEntity f, Plan p, boolean done) {
        PLANS.remove(f.getUUID(), p);
        if (Seating.sitting(f)) Seating.stand(f);
        if (p.leader && p.with != null) {
            Invite inv = INVITES.get(p.with);
            if (inv != null && inv.host().equals(f.getUUID())) INVITES.remove(p.with);
        }
        if (p.kind == Kind.TREAT) TREATS.remove(f.getUUID());
        if (p.kind == Kind.FIRESIDE && p.stage > 0) FolkAction.stop(f);
        if (done && p.kind != Kind.TEENS && f.persona().rolled() && f.tickCount - p.started > 400) {
            String line = switch (p.kind) {
                case STROLL -> "I took a walk round the town";
                case SHOPS -> "I looked round the shops";
                case DRINK -> p.drinks > 0 ? "I had a drink at the tavern" : "";
                case BITE -> p.bought ? "I had a bite at the café" : "";
                case FRIENDS -> p.withName.isEmpty() ? "" : "I sat out with " + p.withName;
                case COUPLE -> p.withName.isEmpty() ? "" : "I walked out with " + p.withName;
                case FAMILY -> "I took the children to the park";
                case SUN -> "I sat in the sun a while";
                case SIT -> "I sat out a while " + p.where;
                case FIRESIDE -> "I sat round the camp fire";
                default -> "";
            };
            if (!line.isEmpty()) f.persona().remember(p.day, line, 1);
        }
    }

    /**
     * Each second (StreetAmenities's round): outings nobody has carried on for a while (the folk called to something
     * else, or gone home at its hour) let go, and the children of a parent whose outing is over sent back to their play.
     */
    static void round(ServerLevel level, Villages.Village v) {
        for (Map.Entry<UUID, Plan> e : new ArrayList<>(PLANS.entrySet())) {
            if (!(level.getEntity(e.getKey()) instanceof VillageFolkEntity f)) {
                if (Turns.now(level.getGameTime(), 1200, 20)) PLANS.remove(e.getKey());
                continue;
            }
            if (!v.id().equals(f.ownerId())) continue;
            Plan p = e.getValue();
            if (f.tickCount - p.driven > 200 || f.tickCount > p.until + 100) end(f, p, f.tickCount > p.until);
        }
    }

    // ------------------------------------------------------------------ words

    /** A word at the drinking fountain. */
    public static String fountainLine(RandomSource r) {
        return OutingLines.fountain(r);
    }

    // ------------------------------------------------------------------ the tests

    /** For the tests: this folk's next choice is this outing. */
    public static void forceForTests(VillageFolkEntity f, @Nullable Kind k) {
        if (k == null) FORCED.remove(f.getUUID());
        else FORCED.put(f.getUUID(), k);
        DECIDED.remove(f.getUUID());
        Plan was = PLANS.remove(f.getUUID());
        if (was != null) end(f, was, false);
    }

    /** For the tests: its outing driven now, as its evening or its free time would (true while it is about it). */
    public static boolean goForTests(VillageFolkEntity f) {
        return f.level() instanceof ServerLevel level && go(f, level, level.getDayTime() % 24000L);
    }

    /** For the tests: the friend it asked to meet it, and the seat it took. */
    @Nullable
    public static Seating.Spot seatForTests(VillageFolkEntity f) {
        Plan p = PLANS.get(f.getUUID());
        return p == null ? null : p.seat;
    }

    /** For the tests: has it chosen (an outing or none) this evening already? */
    public static boolean choseTonightForTests(VillageFolkEntity f, long day) {
        Long k = DECIDED.get(f.getUUID());
        return k != null && k == day * 4 + 3;
    }

    /** For the tests: busy with what the town has it at, so no outing is chosen (Outings.busy). */
    public static boolean busyForTests(VillageFolkEntity f) {
        return busy(f);
    }

    /** For the tests: why folk chose no outing, how many times each. */
    public static Map<String, Integer> whyNotForTests() {
        return new TreeMap<>(NOT);
    }

    /** For the tests: what a player says to it, heard as FolkTalk hears it (null if it was not a treat). */
    @Nullable
    public static String talkForTests(VillageFolkEntity f, Player p, String text) {
        return talk(f, p, text);
    }

        /** For the tests: the drinks it has had on this outing. */
    public static int drinksForTests(VillageFolkEntity f) {
        Plan p = PLANS.get(f.getUUID());
        return p == null ? 0 : p.drinks;
    }
}
