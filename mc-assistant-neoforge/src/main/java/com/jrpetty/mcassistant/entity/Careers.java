package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.entity.AssistantEntity.StationTask;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [careers] A working life with a ladder in it: ranks in every trade, earned and given, paid for, and sometimes lost.
 *
 * <p><b>The ladders.</b> Each trade is on one of five tracks ({@link Track}): the crafts (apprentice, journeyman, master,
 * and the town's guildmaster of the trade, one a trade: PlayerTrades' master, its interview's); the works, the mines, the
 * woods, the furnaces, the carts (hand, senior hand, foreman, overseer); the watch (watchman, sergeant, captain, and the
 * town's constable: WatchRanks, the roster's captain and Inquiry's constable, read off them, never drawn twice); the shop,
 * the bank and the stores (assistant, clerk, manager); the fields, the herds and the boats (labourer, farmhand, head farmer;
 * a fisher's deckhand and skipper). The title rides with the folk's name wherever its trade is shown: the name tag (a
 * senior post's badge), its card and profile, the board's Careers page, the talk menu.
 *
 * <p><b>Earning a step.</b> Its hand at the trade (its level), its time in the rank, its form (what it does a day, kept as
 * a running mark from its day's work, and how many days it turns up at all), its conduct (its record at the watch house and
 * the court, a fight, a slip at work) and a post to step into. The first step of every ladder is open to all who have
 * earned it, at the employer's weekly review; the senior posts are few, by the size of the workplace (a foreman to every
 * four hands from three, an overseer from six; one head farmer, one manager), and are filled the morning one stands empty.
 *
 * <p><b>Who decides.</b> The employer: a firm's owner by its own judgement and nature (a fair one by the record; a
 * clannish one by who it likes and who is family; a thrifty one when the till is well ahead of the raise, and not before);
 * the town's own works, the market and the watch by the council (the elder, or the leader's steward), by the record. A
 * player who owns the firm decides on its staff page; nothing is promoted over its head. A promotion the till or the
 * treasury cannot meet is put off, and the folk is told why.
 *
 * <p><b>The pay.</b> Each rank is a multiple of the trade's wage ({@link Track#pay}), set the day it is given and paid where
 * the wage is paid (JobWorth.payOf: the firm's till, the treasury, the market's cash). Folk already in their ranks when the
 * books were first kept keep the pay they had.
 *
 * <p><b>The duties.</b> A senior hand of a workplace takes its newest hands under its wing (two at most): they learn the
 * trade the faster for it each morning, more under a higher rank, more again in a craft with a guildmaster setting its
 * standard; and a teacher who brings one on to the next rank has it to its name. A workplace with a foreman, a head or a
 * manager works a little the brisker (VillageFolkEntity.villageWorkPercent). A firm's manager draws up its rota (Rota).
 *
 * <p><b>The other side.</b> Poor form two reviews running costs a rank; misconduct a rank, or a hand of no rank its place.
 * Passed over, a folk minds (its spirits, and its opinion of the one who got it); passed over twice, or once by favour, or
 * ambitious, it looks for a rival employer of its trade with the post it wanted, and where the labour market is open, goes.
 * Old, it retires (at seventy, or at sixty-six with the savings to live on), with a pension from the town where the
 * leader's policy is a generous one, and lives on its savings where it is not.
 *
 * <p>Kept on the folk (its {@link Career}, saved with it) and the player's job (WorkLife); once a morning a town (Market.tick,
 * after the labour market). Cost: one pass over the town's working folk a morning.
 */
public final class Careers {

    private Careers() {}

    // ------------------------------------------------------------------ the ladders

    /** A track: its ranks, what each pays as a multiple of the trade's wage, and the hand at the trade each wants. */
    public enum Track {
        CRAFT("the trade", new String[]{ "Apprentice", "Journeyman", "Master", "Guildmaster" }, new double[]{ 1.0, 1.0, 1.2, 1.3 }, new int[]{ 0, 5, 12, 25 }),
        WORKS("the works", new String[]{ "Hand", "Senior hand", "Foreman", "Overseer" }, new double[]{ 1.0, 1.1, 1.25, 1.45 }, new int[]{ 0, 3, 8, 15 }),
        // The watch's stripes are WatchRanks' and Inquiry's (the constable takes the cases): its pay steps are the offices' allowances, so none here.
        WATCH("the watch", new String[]{ "Watchman", "Sergeant", "Captain", "Chief constable" }, new double[]{ 1.0, 1.0, 1.0, 1.0 }, new int[]{ 0, 0, 0, 0 }),
        STAFF("the staff", new String[]{ "Assistant", "Clerk", "Manager" }, new double[]{ 1.0, 1.1, 1.35 }, new int[]{ 0, 3, 8 }),
        FIELDS("the fields", new String[]{ "Labourer", "Farmhand", "Head farmer" }, new double[]{ 1.0, 1.1, 1.3 }, new int[]{ 0, 3, 8 });

        public final String words;
        final String[] ranks;
        public final double[] pay;
        final int[] level;

        Track(String words, String[] ranks, double[] pay, int[] level) {
            this.words = words;
            this.ranks = ranks;
            this.pay = pay;
            this.level = level;
        }

        public int top() {
            return ranks.length - 1;
        }

        /** A rank read off another system (the watch's, the guildmaster's), never given at a review. */
        public boolean derived(int r) {
            return this == WATCH || this == CRAFT && r == 3;
        }

        public double payAt(int r) {
            return pay[Math.max(0, Math.min(top(), r))];
        }

        @Nullable
        public static Track named(String s) {
            try {
                return s == null || s.isEmpty() ? null : valueOf(s);
            } catch (IllegalArgumentException e) {
                return null;
            }
        }
    }

    /** The days in a rank before the next, the form it wants (of a hundred), and the most its conduct may weigh. */
    static final int[] DAYS = { 0, 3, 7, 14 }, FORM = { 0, 25, 40, 50 }, CONDUCT = { 99, 6, 3, 1 };
    /** Form this low two weekly reviews running and a senior hand is put back a rank. */
    static final int POOR_FORM = 20;
    /** A teacher's pupils, at most; what a morning under one is worth, and more by its rank and a guildmaster's standard. */
    static final int MOST_PUPILS = 2, PUPIL_XP = 80, PUPIL_XP_RANK = 20, STANDARD_XP = 20;
    /** The ages of retiring: with savings to live on, and anyway. */
    static final int RETIRE_SAVED = 66, RETIRE_ANYWAY = 70;
    /** The days' living a folk wants put by to retire at the earlier age. */
    static final int PENSION_DAYS = 20;
    /** How long a promotion, a passing-over, a demotion is felt (days). */
    static final long FELT_DAYS = 2;
    /** The history kept on a career. */
    static final int HISTORY = 24;

    /** The track a trade is on, or null (no trade). */
    @Nullable
    public static Track trackOf(@Nullable StationTask t) {
        if (t == null) return null;
        return switch (t) {
            case NONE -> null;
            case GUARD -> Track.WATCH;
            case FARM, RANCH, FISH, BEEKEEP -> Track.FIELDS;
            case SHOP, BANK, STORE -> Track.STAFF;
            case MINE, WOOD, SMELT, HAUL, CAVE, DIVER, NETHER, FERRY, SCOUT, HUNT, EMERALD -> Track.WORKS;
            default -> Track.CRAFT;
        };
    }

    /** A rank's title at a trade: "Master blacksmith", "Foreman", "Skipper", "Sergeant". */
    public static String title(Track tr, @Nullable StationTask t, int r) {
        r = Math.max(0, Math.min(tr.top(), r));
        if (t == StationTask.FISH) return new String[]{ "Deckhand", "Fisherman", "Skipper" }[r];
        if (t == StationTask.RANCH) return new String[]{ "Labourer", "Stockman", "Head stockman" }[r];
        if (t == StationTask.BEEKEEP) return new String[]{ "Labourer", "Beekeeper", "Head beekeeper" }[r];
        if (tr == Track.CRAFT && t != null) return tr.ranks[r] + " " + (r == 3 ? "of the " + JobMarket.noun(t) + "s" : JobMarket.noun(t));
        return tr.ranks[r];
    }

    // ------------------------------------------------------------------ a folk's career, as kept

    /** A folk's place on its ladder: its rank, since when, where, its form, its record at work, and its history. */
    public static final class Career {
        /** -1 until the books are first kept on it. */
        int rank = -1;
        String track = "", trade = "", place = "";
        long since = -1, started = -1;
        /** Its form and how often it turns up, of a hundred; the deeds it had done as of the last morning. */
        int form = 50, turnsUp = 100, lastDeeds = -1;
        /** The rank's pay, as a multiple of the trade's wage (1.0 for a rank it held before the books were kept). */
        double pay = 1.0;
        int passed, poor, conductSeen, taught;
        long passedDay = -1, strikeDay = -1, heldDay = -1, feltDay = -1;
        /** Why its step up waits ("" for nothing); how it feels about its work lately ("promoted", "overlooked", ...). */
        String held = "", felt = "";
        @Nullable UUID mentor;
        String mentorName = "", pension = "";
        final List<String> history = new ArrayList<>();

        public int rank() { return rank; }
        public long since() { return since; }
        public String held() { return held; }
        public double pay() { return pay; }
        public int form() { return form; }
        @Nullable public Track track() { return Track.named(track); }
        public List<String> history() { return List.copyOf(history); }

        void log(long day, String text) {
            history.add(day + "|" + text);
            while (history.size() > HISTORY) history.remove(0);
        }

        public boolean kept() {
            return rank >= 0;
        }

        public CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putInt("Rank", rank);
            t.putString("Track", track);
            t.putString("Trade", trade);
            t.putString("Place", place);
            t.putLong("Since", since);
            t.putLong("Started", started);
            t.putInt("Form", form);
            t.putInt("TurnsUp", turnsUp);
            t.putInt("LastDeeds", lastDeeds);
            t.putDouble("Pay", pay);
            t.putInt("Passed", passed);
            t.putInt("Poor", poor);
            t.putInt("ConductSeen", conductSeen);
            t.putInt("Taught", taught);
            t.putLong("PassedDay", passedDay);
            t.putLong("StrikeDay", strikeDay);
            t.putLong("HeldDay", heldDay);
            t.putLong("FeltDay", feltDay);
            t.putString("Held", held);
            t.putString("Felt", felt);
            if (mentor != null) t.putUUID("Mentor", mentor);
            t.putString("MentorName", mentorName);
            t.putString("Pension", pension);
            ListTag h = new ListTag();
            for (String s : history) h.add(StringTag.valueOf(s));
            t.put("History", h);
            return t;
        }

        public void load(CompoundTag t) {
            history.clear();
            if (!t.contains("Rank")) { rank = -1; return; }
            rank = t.getInt("Rank");
            track = t.getString("Track");
            trade = t.getString("Trade");
            place = t.getString("Place");
            since = t.getLong("Since");
            started = t.getLong("Started");
            form = t.getInt("Form");
            turnsUp = t.getInt("TurnsUp");
            lastDeeds = t.getInt("LastDeeds");
            pay = t.contains("Pay") ? t.getDouble("Pay") : 1.0;
            passed = t.getInt("Passed");
            poor = t.getInt("Poor");
            conductSeen = t.getInt("ConductSeen");
            taught = t.getInt("Taught");
            passedDay = t.getLong("PassedDay");
            strikeDay = t.getLong("StrikeDay");
            heldDay = t.getLong("HeldDay");
            feltDay = t.getLong("FeltDay");
            held = t.getString("Held");
            felt = t.getString("Felt");
            mentor = t.hasUUID("Mentor") ? t.getUUID("Mentor") : null;
            mentorName = t.getString("MentorName");
            pension = t.getString("Pension");
            for (Tag s : t.getList("History", Tag.TAG_STRING)) history.add(s.getAsString());
        }
    }

    // ------------------------------------------------------------------ the state of things

    private static volatile boolean enabled = true;
    /** Each town's last morning. */
    private static final Map<UUID, Long> DONE = new ConcurrentHashMap<>();
    /** Folk whose workplace has a foreman, a head or a manager over them this morning: they work the brisker. */
    private static final Set<UUID> LED = ConcurrentHashMap.newKeySet();
    /** Each town's career news lately, newest last. */
    private static final Map<UUID, List<String>> NEWS = new ConcurrentHashMap<>();

    public static void resetForTests() {
        DONE.clear();
        LED.clear();
        NEWS.clear();
        STYLE_FOR_TESTS.clear();
        enabled = true;
    }

    public static void enabledForTests(boolean on) {
        enabled = on;
    }

    static long today(net.minecraft.world.level.Level level) {
        return level.getDayTime() / 24000L;
    }

    /** Its rank's title, as its tag, card and profile show it ("Foreman", "Master blacksmith"); "" with none kept. */
    public static String titleOf(VillageFolkEntity f) {
        Career c = f.career();
        Track tr = c.track();
        if (!c.kept() || tr == null || f.isBaby() || f.lines().retired()) return "";
        return title(tr, JobMarket.named(c.trade), c.rank);
    }

    /** The badge on its name tag: a senior post's title ("Foreman", "Master", "Sergeant"); "" for the rest. */
    public static String badge(VillageFolkEntity f) {
        Career c = f.career();
        Track tr = c.track();
        if (!c.kept() || tr == null || f.stationTask() == StationTask.NONE || f.lines().retired()) return "";
        if (tr == Track.WATCH ? c.rank < 1 || c.rank == 3 : c.rank < 2) return "";   // the constable has its coat already
        return tr == Track.CRAFT ? tr.ranks[c.rank] : title(tr, f.stationTask(), c.rank);
    }

    /** [JobWorth.payOf] The pay its rank adds, as a multiple of the trade's wage (1.0 for none). */
    public static double payFactor(VillageFolkEntity f) {
        Career c = f.career();
        if (!c.kept() || f.stationTask() == StationTask.NONE || !f.stationTask().name().equals(c.trade)) return 1.0;
        return Math.max(0.5, Math.min(2.0, c.pay));
    }

    /** [VillageFolkEntity.villageWorkPercent] A workplace with somebody over it works a little the brisker. */
    public static int pace(VillageFolkEntity f) {
        return LED.contains(f.getUUID()) ? 4 : 0;
    }

    /** Its conduct, as it weighs against a step up: its record (the court's, the watch's) and a slip at work lately. */
    static int conduct(VillageFolkEntity f, long day) {
        Career c = f.career();
        int n = Justice.scoreIfAny(f.getUUID()) + 3 * Crime.convictions(f.getUUID());
        if (c.strikeDay >= 0 && day - c.strikeDay < 28) n += 5;
        return n;
    }

    /** [WatchRanks.draw] Barred from a step up: a slip at work lately, or a record too heavy for a sergeant's stripes. */
    public static boolean barred(VillageFolkEntity f) {
        return conduct(f, today(f.level())) > CONDUCT[1];
    }

    /** [Apprenticeship.daily] Fit to be made master of its trade: nothing on its record a master's guild would mind. */
    public static boolean fitForMaster(VillageFolkEntity f) {
        return conduct(f, today(f.level())) <= CONDUCT[2];
    }

    // ------------------------------------------------------------------ the morning

    /** A place on the books: its employer and trade ("town:MINE|MINE", "firm:ent-3|SMITH"). */
    static String key(String place, StationTask t) {
        return place + "|" + t.name();
    }

    /** Once a morning, each town (Market.tick, after the labour market): the books kept, the reviews, the teaching, the old. */
    public static void morning(ServerLevel level, Villages.Village v, long day) {
        if (!enabled) return;
        UUID id = v.id();
        Long done = DONE.get(id);
        if (done != null && done == day) return;
        DONE.put(id, day);
        try {
            Map<String, List<VillageFolkEntity>> at = new LinkedHashMap<>();
            for (VillageFolkEntity f : LabourMarket.grown(id)) {
                Career c = f.career();
                if (f.lines().retired()) { pension(level, v, f, c, day); continue; }
                if (retire(level, v, f, c, day)) continue;
                StationTask t = f.stationTask();
                if (t == StationTask.NONE || f.isHired()) continue;
                String place = LabourMarket.employerOf(id, f);
                if (place.isEmpty()) continue;
                settle(level, id, f, c, t, place, day);
                tally(f, c, day);
                sync(level, id, f, c, t, day);
                at.computeIfAbsent(key(place, t), k -> new ArrayList<>()).add(f);
            }
            for (Map.Entry<String, List<VillageFolkEntity>> e : at.entrySet()) {
                String place = e.getKey().substring(0, e.getKey().lastIndexOf('|'));
                if (LabourMarket.selfEmployed(place)) continue;
                review(level, v, place, e.getValue(), day, false);
            }
            teach(level, id, at, day);
        } catch (RuntimeException ex) {
            com.mojang.logging.LogUtils.getLogger().warn("[careers] {}: the morning's careers failed", Villages.name(id), ex);
        }
    }

    /** Tests and the reviews' own call: every workplace of the town reviewed now (as on its weekly day). */
    public static void reviewNow(ServerLevel level, Villages.Village v) {
        UUID id = v.id();
        long day = today(level);
        Map<String, List<VillageFolkEntity>> at = new LinkedHashMap<>();
        for (VillageFolkEntity f : LabourMarket.grown(id)) {
            StationTask t = f.stationTask();
            if (t == StationTask.NONE || f.isHired() || f.lines().retired()) continue;
            String place = LabourMarket.employerOf(id, f);
            if (place.isEmpty()) continue;
            settle(level, id, f, f.career(), t, place, day);
            sync(level, id, f, f.career(), t, day);
            at.computeIfAbsent(key(place, t), k -> new ArrayList<>()).add(f);
        }
        for (Map.Entry<String, List<VillageFolkEntity>> e : at.entrySet()) {
            String place = e.getKey().substring(0, e.getKey().lastIndexOf('|'));
            if (!LabourMarket.selfEmployed(place)) review(level, v, place, e.getValue(), day, true);
        }
    }

    /** The books first kept on it, or kept up with a change of trade or employer. */
    static void settle(ServerLevel level, UUID id, VillageFolkEntity f, Career c, StationTask t, String place, long day) {
        Track tr = trackOf(t);
        if (tr == null) return;
        if (!c.kept()) {
            // The books first kept: a rank from its hand at the trade and its time at it, at the pay it already had.
            LabourBook.Contract k = LabourMarket.contract(f);
            long served = k != null && k.trade.equals(t.name()) ? Math.max(0, day - k.since) : 0;
            c.track = tr.name();
            c.trade = t.name();
            c.place = place;
            c.rank = starting(f, tr, t, served);
            c.since = day - served;
            c.started = c.since;
            c.pay = 1.0;
            c.lastDeeds = f.deedsTotal();
            c.conductSeen = conduct(f, day);
            c.log(day, "On the books as " + aTitle(tr, t, c.rank) + " at " + placeName(id, place));
            return;
        }
        if (!c.trade.equals(t.name())) {
            // Another trade: what it knows of it is where it starts, and only the first step of that ladder.
            String was = title(Track.named(c.track) == null ? tr : Track.named(c.track), JobMarket.named(c.trade), c.rank);
            c.track = tr.name();
            c.trade = t.name();
            c.place = place;
            c.rank = Math.min(1, starting(f, tr, t, 0));
            c.since = day;
            c.started = day;
            c.pay = tr.payAt(c.rank);
            c.mentor = null;
            c.held = "";
            c.log(day, "Left " + was.toLowerCase(Locale.ROOT) + " for " + aTitle(tr, t, c.rank) + " at " + placeName(id, place));
            return;
        }
        if (!c.place.equals(place)) {
            // Another employer at the same trade: its rank in the trade goes with it, a senior post does not.
            String was = placeName(id, c.place);
            c.place = place;
            if (c.rank >= 2 && !tr.derived(c.rank) && !(tr == Track.CRAFT && c.rank == 2)) {
                c.rank = 1;
                c.pay = tr.payAt(1);
                c.since = day;
            }
            c.mentor = null;
            c.log(day, "Moved from " + was + " to " + placeName(id, place) + " as " + aTitle(tr, t, c.rank));
        }
    }

    /** Where the books start a folk: its hand at the trade, its craft's line, its time at it. */
    static int starting(VillageFolkEntity f, Track tr, StationTask t, long served) {
        int lv = f.tradeLevel(t);
        if (tr == Track.WATCH) return 0;
        if (tr == Track.CRAFT) {
            FolkLines l = f.lines();
            if (t.name().equals(l.trade) && Apprenticeship.MASTER.equals(l.rank) || lv >= tr.level[2]) return 2;
            if (t.name().equals(l.trade) && Apprenticeship.JOURNEYMAN.equals(l.rank) || lv >= tr.level[1]) return 1;
            return 0;
        }
        return lv >= tr.level[1] || served >= 7 && lv >= 2 ? 1 : 0;
    }

    /** Its day's work, into its form and how often it turns up. */
    static void tally(VillageFolkEntity f, Career c, long day) {
        int now = f.deedsTotal();
        if (c.lastDeeds < 0 || now < c.lastDeeds) { c.lastDeeds = now; return; }
        int done = now - c.lastDeeds;
        c.lastDeeds = now;
        if (Health.laidUp(f)) return;                                   // a day abed is nobody's fault
        int mark = done >= 40 ? 100 : done >= 12 ? 70 : done > 0 ? 40 : 0;
        c.form = (c.form * 6 + mark) / 7;
        c.turnsUp = (c.turnsUp * 13 + (done > 0 ? 100 : 0)) / 14;
    }

    /** The ranks read off other systems: the watch's stripes, a craft's master and guildmaster. */
    static void sync(ServerLevel level, UUID id, VillageFolkEntity f, Career c, StationTask t, long day) {
        Track tr = c.track();
        if (tr == null || !c.trade.equals(t.name())) return;
        int was = c.rank;
        if (tr == Track.WATCH) {
            int r = Inquiry.isConstable(f) ? 3 : f.getUUID().equals(Police.captainId(id)) ? 2 : WatchRanks.isSergeant(f) ? 1 : 0;
            if (r == was) return;
            c.rank = r;
            c.since = day;
            c.log(day, (r > was ? "Made " : "Back to ") + aTitle(tr, t, r) + " of the watch");
            if (r > was) feel(f, c, day, "promoted");
            return;
        }
        if (tr != Track.CRAFT) return;
        boolean guild = PlayerTrades.masterOf(id, t) == f;
        if (guild && c.rank < 3) {
            c.rank = 3;
            c.since = day;
            c.pay = Math.max(c.pay, tr.payAt(2));
            c.log(day, "Guildmaster of the " + JobMarket.noun(t) + "s: the trade's standard is its to keep");
            news(id, day, f.displayNameCap() + " is the " + JobMarket.noun(t) + "s' guildmaster");
            feel(f, c, day, "promoted");
            return;
        }
        if (!guild && c.rank == 3) {
            c.rank = 2;
            c.since = day;
            c.log(day, "No longer the " + JobMarket.noun(t) + "s' guildmaster");
            return;
        }
        // The trade's own master (Apprenticeship), where the trade judges it: the town's works, its own business.
        boolean trades = c.place.startsWith("town:") || LabourMarket.selfEmployed(c.place);
        FolkLines l = f.lines();
        if (trades && c.rank < 2 && t.name().equals(l.trade) && Apprenticeship.MASTER.equals(l.rank)) {
            c.rank = 2;
            c.since = day;
            c.pay = Math.max(c.pay, tr.payAt(2));
            c.log(day, "Made master " + JobMarket.noun(t) + " by the trade");
            feel(f, c, day, "promoted");
        }
    }

    // ------------------------------------------------------------------ the reviews

    /** Who decides at a workplace: the firm's owner (a folk, by its nature; a player, on its page) or the council. */
    record Decider(String name, @Nullable VillageFolkEntity folk, @Nullable UUID playerId, Style style) {
        boolean player() { return playerId != null; }
    }

    /** How an employer judges: by the record; by liking and family; by the record, and only when the till is well ahead. */
    public enum Style {
        FAIR("goes by the record"), CLANNISH("looks after its own"), THRIFTY("promotes when the till says so");

        public final String words;

        Style(String words) { this.words = words; }
    }

    /** Tests: an owner's way of judging, set. */
    static final Map<UUID, Style> STYLE_FOR_TESTS = new ConcurrentHashMap<>();

    public static void styleForTests(VillageFolkEntity owner, @Nullable Style s) {
        if (s == null) STYLE_FOR_TESTS.remove(owner.getUUID()); else STYLE_FOR_TESTS.put(owner.getUUID(), s);
    }

    static Style styleOf(@Nullable VillageFolkEntity owner) {
        if (owner == null) return Style.FAIR;
        Style forced = STYLE_FOR_TESTS.get(owner.getUUID());
        if (forced != null) return forced;
        EnumSet<Temperament.Mark> m = Temperament.marks(owner);
        if (m.contains(Temperament.Mark.THRIFTY)) return Style.THRIFTY;
        Social.Life life = owner.life();
        if (life.has(Social.Trait.SOCIABLE) && !life.has(Social.Trait.HARDWORKING) || Temperament.draw(owner.getUUID()) < 0.15) return Style.CLANNISH;
        return Style.FAIR;
    }

    static Decider decider(UUID id, String place) {
        Business b = LabourMarket.firmOf(id, place);
        if (b != null) {
            VillageFolkEntity o = Temperament.owner(id, b);
            if (o != null) return new Decider(o.displayNameCap(), o, null, styleOf(o));
            for (Business.Stake s : b.owners) if (s.holder() == Business.Holder.PLAYER && s.who() != null) return new Decider(s.name(), null, s.who(), Style.FAIR);
            for (Business.Stake s : b.owners) if (s.holder() == Business.Holder.FOLK) return new Decider(s.name(), null, null, Style.FAIR);
        }
        String steward = Ledger.note(id, "civic.steward");
        if (steward != null && steward.contains("|")) {
            String[] p = steward.split("\\|", 3);
            if (p.length > 1 && !p[1].isEmpty()) return new Decider(p[1] + ", for the council", null, null, Style.FAIR);
        }
        UUID elder = Villages.elder(id);
        VillageFolkEntity e = elder == null ? null : Homes.loaded(id, elder);
        return new Decider(e == null ? "the council" : e.displayNameCap() + ", for the council", e, null, Style.FAIR);
    }

    /** The senior posts a workplace of so many hands has at a rank (the first steps: no limit). */
    public static int cap(Track tr, int r, int hands) {
        if (r <= 1) return Integer.MAX_VALUE;
        return switch (tr) {
            case WORKS -> r == 2 ? (hands >= 3 ? Math.max(1, hands / 4) : 0) : (hands >= 6 ? 1 : 0);
            case FIELDS -> hands >= 8 ? 2 : hands >= 2 ? 1 : 0;
            case STAFF -> hands >= 2 ? 1 : 0;
            case CRAFT -> r == 2 ? Integer.MAX_VALUE : 0;
            case WATCH -> 0;
        };
    }

    /** What it wants for a rank, and what it has: the parts of being ready, each {have, want} and its words. */
    record Need(String what, double have, double want, boolean met, String words) {}

    static List<Need> needs(VillageFolkEntity f, Career c, Track tr, StationTask t, int r, long day) {
        List<Need> out = new ArrayList<>();
        int lv = f.tradeLevel(t), want = tr.level[r];
        out.add(new Need("Skill", lv, want, lv >= want, "level " + lv + " at the trade, of " + want));
        long in = Math.max(0, day - c.since);
        out.add(new Need("Time in post", in, DAYS[r], in >= DAYS[r], in + (in == 1 ? " day" : " days") + " as " + title(tr, t, c.rank).toLowerCase(Locale.ROOT)
            + ", of " + DAYS[r]));
        out.add(new Need("Form", c.form, FORM[r], c.form >= FORM[r], c.form + " of a hundred, of " + FORM[r] + "; turns up " + c.turnsUp + " days in a hundred"));
        int cs = conduct(f, day);
        out.add(new Need("Conduct", Math.max(0, CONDUCT[r] - cs), CONDUCT[r] == 99 ? 1 : Math.max(1, CONDUCT[r]), cs <= CONDUCT[r],
            cs == 0 ? "a clean record" : "its record weighs " + cs + (cs <= CONDUCT[r] ? ", not enough to stand in its way" : ", too much for the post")));
        return out;
    }

    static boolean ready(VillageFolkEntity f, Career c, Track tr, StationTask t, int r, long day) {
        if (r > tr.top() || tr.derived(r)) return false;
        for (Need n : needs(f, c, tr, t, r, day)) if (!n.met()) return false;
        return true;
    }

    /** A candidate's standing: by the record, and as this employer sees it. {merit, as judged}. */
    static double[] score(VillageFolkEntity f, Career c, StationTask t, Decider d, long day) {
        double merit = f.tradeLevel(t) * 3 + c.form * 0.6 + c.turnsUp * 0.2 + Math.min(40, day - c.since) * 0.5 - conduct(f, day) * 6 + c.taught * 3;
        double judged = merit;
        if (d.folk() != null && d.folk() != f) {
            int aff = d.folk().life().affinity(f.getUUID());
            boolean family = family(d.folk(), f);
            judged += switch (d.style()) {
                case CLANNISH -> aff * 0.35 + (family ? 25 : 0);
                default -> aff * 0.08;                                  // a little office politics everywhere
            };
        }
        return new double[]{ merit, judged };
    }

    static boolean family(VillageFolkEntity a, VillageFolkEntity b) {
        return a.parentIds().contains(b.getUUID()) || b.parentIds().contains(a.getUUID()) || b.getUUID().equals(a.life().partner());
    }

    /**
     * A workplace's review: misconduct and poor form answered; the weekly merit steps; a senior post standing empty filled by
     * its employer's choice, if the money is there; the rest passed over.
     */
    static void review(ServerLevel level, Villages.Village v, String place, List<VillageFolkEntity> hands, long day, boolean forced) {
        UUID id = v.id();
        if (hands.isEmpty()) return;
        StationTask t = hands.get(0).stationTask();
        Track tr = trackOf(t);
        if (tr == null) return;
        String k = key(place, t);
        boolean weekly = forced || Math.floorMod(day + k.hashCode(), 7) == 0;
        Decider d = decider(id, place);
        // Conduct: a fresh mark on its record, answered now.
        for (VillageFolkEntity f : new ArrayList<>(hands)) {
            Career c = f.career();
            int cs = conduct(f, day) - (c.strikeDay >= 0 && day - c.strikeDay < 28 ? 5 : 0);
            if (cs > c.conductSeen) {
                int worse = cs - c.conductSeen;
                c.conductSeen = cs;
                if (misconduct(level, v, f, c, tr, worse, "a mark on " + pron(f) + " record", day)) hands.remove(f);
            } else {
                c.conductSeen = cs;
            }
        }
        if (weekly) {
            for (VillageFolkEntity f : hands) {
                Career c = f.career();
                if (c.rank < 1 || tr.derived(c.rank)) { c.poor = 0; continue; }
                if (c.form >= POOR_FORM) { c.poor = 0; continue; }
                if (++c.poor >= 2 && !d.player()) {
                    c.poor = 0;
                    demote(level, v, f, c, tr, "the work has been poor two reviews running", d, day);
                }
            }
        }
        if (weekly && !d.player()) {
            // Passed over lately and minded to go: it reads the board, and a rival with the post it wanted may have it.
            for (VillageFolkEntity f : new ArrayList<>(hands)) {
                Career c = f.career();
                int want = c.rank + 1;
                if (c.passedDay < 0 || day - c.passedDay > 14 || want > tr.top() || tr.derived(want)) continue;
                if (c.passed >= 2 || Temperament.ambitious(f)) {
                    if (poach(level, v, f, c, tr, t, want, day)) hands.remove(f);
                }
            }
        }
        int players = playersAt(level, id, place, t);
        int size = hands.size() + players;
        // The senior posts: one standing empty is filled the morning it is; a workplace grown smaller loses its spare.
        for (int r = tr.top(); r >= 2; r--) {
            if (tr.derived(r)) continue;
            int holders = playerHolders(level, id, place, t, r);
            for (VillageFolkEntity f : hands) if (f.career().rank == r) holders++;
            int cap = cap(tr, r, size);
            if (holders > cap && weekly && !d.player()) {
                VillageFolkEntity spare = null;
                for (VillageFolkEntity f : hands) if (f.career().rank == r && (spare == null || f.career().since > spare.career().since)) spare = f;
                if (spare != null) demote(level, v, spare, spare.career(), tr, "the place is too small for another " + title(tr, t, r).toLowerCase(Locale.ROOT), d, day);
                continue;
            }
            if (holders < cap && cap != Integer.MAX_VALUE) fill(level, v, place, hands, tr, t, r, d, day);
        }
        if (weekly) {
            // The open steps: everybody who has earned one, at the review.
            for (int r = 1; r <= tr.top(); r++) {
                if (cap(tr, r, size) != Integer.MAX_VALUE || tr.derived(r)) continue;
                for (VillageFolkEntity f : new ArrayList<>(hands)) {
                    Career c = f.career();
                    if (c.rank != r - 1 || !ready(f, c, tr, t, r, day)) continue;
                    if (d.player()) { hold(f, c, "ready, and waiting on " + d.name() + " to say so", day, false); continue; }
                    String why = cannotAfford(level, id, place, f, c, tr, r, d, day);
                    if (why != null) { hold(f, c, why, day, true); continue; }
                    promote(level, v, f, c, tr, t, r, d, place, "earned it at the review", day);
                }
            }
        }
        // Who's led this morning.
        boolean lead = false;
        for (VillageFolkEntity f : hands) lead |= f.career().rank >= 2 && tr != Track.CRAFT && tr != Track.WATCH;
        for (VillageFolkEntity f : hands) {
            if (lead && f.career().rank < 2) LED.add(f.getUUID());
            else LED.remove(f.getUUID());
        }
    }

    /** A senior post filled: the employer's choice among those ready, if the money's there; the rest passed over. */
    static void fill(ServerLevel level, Villages.Village v, String place, List<VillageFolkEntity> hands, Track tr, StationTask t, int r, Decider d, long day) {
        UUID id = v.id();
        List<VillageFolkEntity> ready = new ArrayList<>();
        for (VillageFolkEntity f : hands) if (f.career().rank == r - 1 && ready(f, f.career(), tr, t, r, day)) ready.add(f);
        if (ready.isEmpty()) return;
        if (d.player()) {
            for (VillageFolkEntity f : ready) hold(f, f.career(), "ready for " + title(tr, t, r).toLowerCase(Locale.ROOT) + ", and waiting on " + d.name(), day, false);
            return;
        }
        VillageFolkEntity best = null, ablest = null;
        double bestScore = -1e9, ablestScore = -1e9;
        for (VillageFolkEntity f : ready) {
            double[] s = score(f, f.career(), t, d, day);
            if (s[1] > bestScore) { bestScore = s[1]; best = f; }
            if (s[0] > ablestScore) { ablestScore = s[0]; ablest = f; }
        }
        if (best == null) return;
        String why = cannotAfford(level, id, place, best, best.career(), tr, r, d, day);
        if (why != null) {
            hold(best, best.career(), why, day, true);
            return;
        }
        boolean favour = ablest != best && ablestScore - score(best, best.career(), t, d, day)[0] >= 6;
        promote(level, v, best, best.career(), tr, t, r, d, place, favour ? "chosen over an abler hand" : "the best of those ready", day);
        for (VillageFolkEntity f : ready) if (f != best) passedOver(level, v, f, f.career(), tr, t, r, best, d, favour && f == ablest, day);
    }

    /** Why the employer can't meet the raise yet, or null if it can. */
    @Nullable
    static String cannotAfford(ServerLevel level, UUID id, String place, VillageFolkEntity f, Career c, Track tr, int r, Decider d, long day) {
        double up = tr.payAt(r) / Math.max(0.5, c.pay) - 1.0;
        if (up <= 0.001) return null;
        int raise = Math.max(1, (int) Math.ceil(Wealth.wage(f) * up));
        Business b = LabourMarket.firmOf(id, place);
        if (b != null) {
            long weeks = d.style() == Style.THRIFTY ? 4 : 2;
            if (b.till < raise * 100L * 7 * weeks) return b.name + "'s till won't run to a " + title(tr, JobMarket.named(c.trade), r).toLowerCase(Locale.ROOT) + "'s pay yet";
            if (d.style() == Style.THRIFTY && b.last(day, 7).net() < raise * 100L * 7) return d.name() + " wants a better week first";
            return null;
        }
        if (TownBudget.pressure(id) >= 2) return "the treasury is stretched, and the council has put it off";
        return null;
    }

    /** A step up put off: why, kept on its career, and said once a week. */
    static void hold(VillageFolkEntity f, Career c, String why, long day, boolean money) {
        boolean fresh = !why.equals(c.held) || day - c.heldDay >= 7;
        c.held = why;
        if (!fresh) return;
        c.heldDay = day;
        if (!money) return;
        f.persona().remember(day, "My step up was put off: " + why, -2);
        feel(f, c, day, "delayed");
        FolkTalk.speak(f, FolkTalk.pick(f.getRandom(), CareerLines.HELD));
    }

    // ------------------------------------------------------------------ promotions, demotions, and the rest

    /** A step up: the rank, the pay, the ceremony, the word round. */
    static void promote(ServerLevel level, Villages.Village v, VillageFolkEntity f, Career c, Track tr, StationTask t, int r, Decider d, String place,
                        String how, long day) {
        UUID id = v.id();
        int was = c.rank;
        c.rank = r;
        c.since = day;
        c.pay = Math.max(tr.payAt(r), r > was ? c.pay : 0);
        c.held = "";
        c.passed = 0;
        c.poor = 0;
        String title = title(tr, t, r), at = placeName(id, place);
        c.log(day, "Made " + title.toLowerCase(Locale.ROOT) + " at " + at + " by " + d.name() + " (" + how + ")");
        if (tr == Track.CRAFT && r == 2 && (f.lines().trade.isEmpty() || f.lines().trade.equals(t.name()))) {
            f.lines().trade = t.name();
            f.lines().rank = Apprenticeship.MASTER;
        }
        f.persona().remember(day, "I was made " + aTitle(tr, t, r) + " at " + at, 7);
        String line = f.displayNameCap() + " was made " + title.toLowerCase(Locale.ROOT) + " at " + at;
        Villages.tell(id, day, line);
        news(id, day, line);
        feel(f, c, day, "promoted");
        // The teacher who brought it on has it to its name.
        if (c.mentor != null && Homes.loaded(id, c.mentor) instanceof VillageFolkEntity m && m.isAlive()) {
            m.career().taught++;
            if (!m.lines().pupils.contains(f.displayNameCap())) m.lines().pupils.add(f.displayNameCap());
            m.persona().remember(day, "I brought " + f.displayNameCap() + " on to " + title.toLowerCase(Locale.ROOT), 4);
            m.life().feel(f.getUUID(), f.displayNameCap(), 4);
            c.mentor = null;
        }
        ceremony(level, f, d, title, day);
    }

    /** The word said, the hand shaken, the friends' congratulations, and those who saw it remember it. */
    static void ceremony(ServerLevel level, VillageFolkEntity f, Decider d, String title, long day) {
        RandomSource r = f.getRandom();
        String t = title.toLowerCase(Locale.ROOT);
        VillageFolkEntity boss = d.folk() != null && d.folk().isAlive() && d.folk() != f && d.folk().distanceToSqr(f) < 48 * 48 ? d.folk() : null;
        if (boss != null) {
            boss.sayLater(CareerLines.fill(FolkTalk.pick(r, CareerLines.MAKE), f.displayNameCap(), t), 10);
            FolkAction.play(boss, FolkAction.Act.HANDSHAKE, 40);
        }
        FolkAction.play(f, FolkAction.Act.HANDSHAKE, 40);
        FolkAction.mark(f, FolkAction.Mark.STAR);
        f.sayLater(CareerLines.fill(FolkTalk.pick(r, CareerLines.MADE), f.displayNameCap(), t), boss == null ? 10 : 60);
        int said = 0;
        for (VillageFolkEntity o : level.getEntitiesOfClass(VillageFolkEntity.class, f.getBoundingBox().inflate(Witness.SIGHT),
                o -> o != f && o.isAlive() && !o.isBaby() && !o.isSleeping())) {
            if (!o.hasLineOfSight(f)) continue;
            o.persona().remember(day, "I saw " + f.displayNameCap() + " made " + t, 2);
            if (said < 2 && o.life().affinity(f.getUUID()) >= 20) {
                o.sayLater(CareerLines.fill(FolkTalk.pick(r, CareerLines.CONGRATS), f.displayNameCap(), t), 100 + 40 * said);
                said++;
            }
        }
    }

    /** A step down: the rank and its pay, and why. */
    static void demote(ServerLevel level, Villages.Village v, VillageFolkEntity f, Career c, Track tr, String why, Decider d, long day) {
        if (c.rank <= 0) return;
        UUID id = v.id();
        StationTask t = JobMarket.named(c.trade);
        String was = title(tr, t, c.rank).toLowerCase(Locale.ROOT);
        c.rank--;
        c.pay = tr.payAt(c.rank);
        c.since = day;
        c.held = "";
        String now = title(tr, t, c.rank).toLowerCase(Locale.ROOT);
        c.log(day, "Put back from " + was + " to " + now + " by " + d.name() + ": " + why);
        f.persona().remember(day, "I was put back to " + now + ": " + why, -5);
        String line = f.displayNameCap() + " was put back from " + was + " to " + now + " at " + placeName(id, c.place) + ": " + why;
        Villages.tell(id, day, line);
        news(id, day, line);
        feel(f, c, day, "demoted");
        FolkTalk.speak(f, FolkTalk.pick(f.getRandom(), CareerLines.DEMOTED));
        f.refreshMood();
    }

    /**
     * Misconduct: a senior hand is put back a rank; a hand of no rank, if it was serious, loses its place. The watch's own
     * stripes go at its next draw (barred). Returns whether it lost its place.
     */
    static boolean misconduct(ServerLevel level, Villages.Village v, VillageFolkEntity f, Career c, Track tr, int weight, String what, long day) {
        c.strikeDay = day;
        Decider d = decider(v.id(), c.place);
        if (tr.derived(c.rank) || tr == Track.WATCH) {
            c.log(day, "A mark against " + pron(f) + " at work: " + what);
            return false;
        }
        if (c.rank >= 1) {
            demote(level, v, f, c, tr, "misconduct (" + what + ")", d, day);
            return false;
        }
        if (weight < 4 || d.player()) {
            c.log(day, "Warned for misconduct: " + what);
            f.persona().remember(day, "I was warned at work: " + what, -3);
            return false;
        }
        String name = placeName(v.id(), c.place);
        c.log(day, "Dismissed from " + name + " for misconduct: " + what);
        f.persona().remember(day, "I was dismissed for misconduct", -6);
        FolkTalk.speak(f, FolkTalk.pick(f.getRandom(), CareerLines.SACKED));
        if (LabourMarket.live(v.id())) {
            LabourMarket.layOff(level, v, LabourBook.town(v.id()), f, c.place, "dismissed for misconduct (" + what + ")", day);
        } else {
            f.setJob(StationTask.NONE);
            f.setWorkZone(null);
            String line = f.displayNameCap() + " was dismissed from " + name + " for misconduct";
            Villages.tell(v.id(), day, line);
        }
        news(v.id(), day, f.displayNameCap() + " was dismissed from " + name + " for misconduct");
        feel(f, c, day, "demoted");
        return true;
    }

    /** Passed over: it minds, it thinks the less of the one who got it, and it may look elsewhere. */
    static void passedOver(ServerLevel level, Villages.Village v, VillageFolkEntity f, Career c, Track tr, StationTask t, int r, VillageFolkEntity chosen,
                           Decider d, boolean byFavour, long day) {
        c.passed++;
        c.passedDay = day;
        String title = title(tr, t, r).toLowerCase(Locale.ROOT);
        c.log(day, "Passed over for " + title + ": " + chosen.displayNameCap() + " got it" + (byFavour ? ", by favour" : ""));
        f.persona().remember(day, chosen.displayNameCap() + " got the " + title + "'s post over me" + (byFavour ? ", and we both know why" : ""), byFavour ? -5 : -3);
        f.life().feel(chosen.getUUID(), chosen.displayNameCap(), byFavour ? -10 : -4);
        if (d.folk() != null && byFavour) f.life().feel(d.folk().getUUID(), d.folk().displayNameCap(), -8);
        feel(f, c, day, byFavour ? "favoured" : "overlooked");
        f.sayLater(CareerLines.fill(FolkTalk.pick(f.getRandom(), byFavour ? CareerLines.FAVOUR : CareerLines.PASSED), chosen.displayNameCap(), title), 120);
        if (c.passed >= 2 || byFavour || Temperament.ambitious(f)) poach(level, v, f, c, tr, t, r, day);
        f.refreshMood();
    }

    /**
     * Passed over and minded to go: a rival employer of its trade with the post it wanted takes it on, where the labour
     * market is open. Returns whether it went.
     */
    static boolean poach(ServerLevel level, Villages.Village v, VillageFolkEntity f, Career c, Track tr, StationTask t, int r, long day) {
        UUID id = v.id();
        if (!LabourMarket.live(id)) return false;
        String from = c.place;
        for (Business b : Enterprise.open(id)) {
            BusinessTypes.BusinessType bt = Enterprise.kindOf(id, b);
            if (bt == null || bt.work() != t || ("firm:" + b.id).equals(from) || b.ownedBy(f.getUUID())) continue;
            List<VillageFolkEntity> there = Enterprise.hands(id, b);
            int holders = 0, ofTrade = 0;                               // its size at the trade, as its own review counts it
            for (VillageFolkEntity o : there) {
                if (o.stationTask() != t || b.ownedBy(o.getUUID())) continue;   // the owner holds no post in its own firm
                ofTrade++;
                if (o.career().kept() && o.career().rank == r) holders++;
            }
            if (holders >= cap(tr, r, ofTrade + 1)) continue;
            Decider d = decider(id, "firm:" + b.id);
            if (d.player()) continue;                                  // a player's firm takes on its own
            String emp = "firm:" + b.id;
            LabourBook.Town tw = LabourBook.town(id);
            double m = LabourMarket.offer(tw, id, emp, t).m * 1.05;
            String wasName = placeName(id, from);
            if (!LabourMarket.move(level, v, tw, f, emp, t, m, false, day, "poached")) continue;
            c.place = emp;
            c.rank = r;
            c.since = day;
            c.pay = tr.payAt(r);
            c.passed = 0;
            c.held = "";
            String title = title(tr, t, r).toLowerCase(Locale.ROOT);
            c.log(day, "Left " + wasName + " for " + b.name + ", as " + title + ": the post it was passed over for");
            f.persona().remember(day, "I left " + wasName + " for " + b.name + ": they made me " + title, 6);
            String line = b.name + " took " + f.displayNameCap() + " from " + wasName + " as its " + title;
            Villages.tell(id, day, line);
            news(id, day, line);
            feel(f, c, day, "promoted");
            FolkTalk.speak(f, CareerLines.fill(FolkTalk.pick(f.getRandom(), CareerLines.POACHED), b.name, title));
            return true;
        }
        return false;
    }

    // ------------------------------------------------------------------ the teaching

    /** Each workplace's seniors take its newest hands under their wing, and they learn the faster for it. */
    static void teach(ServerLevel level, UUID id, Map<String, List<VillageFolkEntity>> at, long day) {
        for (Map.Entry<String, List<VillageFolkEntity>> e : at.entrySet()) {
            List<VillageFolkEntity> hands = e.getValue();
            if (hands.size() < 2) continue;
            StationTask t = hands.get(0).stationTask();
            Track tr = trackOf(t);
            if (tr == null) continue;
            int teachAt = tr == Track.WATCH ? 1 : 2;
            List<VillageFolkEntity> seniors = new ArrayList<>();
            for (VillageFolkEntity f : hands) if (f.career().rank >= teachAt) seniors.add(f);
            if (seniors.isEmpty()) continue;
            boolean standard = tr == Track.CRAFT && PlayerTrades.masterOf(id, t) != null;
            Map<UUID, Integer> load = new LinkedHashMap<>();
            for (VillageFolkEntity s : seniors) load.put(s.getUUID(), 0);
            for (VillageFolkEntity f : hands) if (f.career().mentor != null && load.containsKey(f.career().mentor)) load.merge(f.career().mentor, 1, Integer::sum);
            for (VillageFolkEntity f : hands) {
                Career c = f.career();
                if (c.rank != 0) { c.mentor = null; continue; }
                VillageFolkEntity m = null;
                if (c.mentor != null) for (VillageFolkEntity s : seniors) if (s.getUUID().equals(c.mentor)) m = s;
                if (m == null) {
                    seniors.sort(Comparator.comparingInt((VillageFolkEntity s) -> load.getOrDefault(s.getUUID(), 0))
                        .thenComparing(Comparator.comparingInt((VillageFolkEntity s) -> s.career().rank).reversed()));
                    VillageFolkEntity s = seniors.get(0);
                    if (load.getOrDefault(s.getUUID(), 0) >= MOST_PUPILS) { c.mentor = null; continue; }
                    m = s;
                    load.merge(s.getUUID(), 1, Integer::sum);
                    c.mentor = m.getUUID();
                    c.mentorName = m.displayNameCap();
                    c.log(day, "Taken under " + m.displayNameCap() + "'s wing");
                    m.persona().remember(day, "I took " + f.displayNameCap() + " under my wing", 2);
                }
                lesson(f, m, tr, standard);
            }
        }
    }

    /** A morning's teaching: what a hand learns at a senior's side. */
    static int lesson(VillageFolkEntity pupil, VillageFolkEntity teacher, Track tr, boolean standard) {
        int xp = PUPIL_XP + PUPIL_XP_RANK * teacher.career().rank + (standard ? STANDARD_XP : 0);
        if (teacher.tradeLevel(teacher.stationTask()) <= pupil.tradeLevel(pupil.stationTask())) return 0;   // nothing to teach it
        pupil.awardXp(xp);
        return xp;
    }

    // ------------------------------------------------------------------ the old

    /** Old enough, and no heir took its trade on (Lineage): it retires all the same. Returns whether it did. */
    static boolean retire(ServerLevel level, Villages.Village v, VillageFolkEntity f, Career c, long day) {
        if (f.isBaby() || f.lines().retired() || f.isElder() || f.isHired() || f.stationTask() == StationTask.NONE) return false;
        int age = f.ageYears();
        if (age < RETIRE_SAVED) return false;
        int living = Math.max(1, LabourMarket.livingWage(v.id()));
        int saved = f.purse() + Math.max(0, FolkCredit.balance(v.id(), f.getUUID()));
        if (age < RETIRE_ANYWAY && saved < living * PENSION_DAYS) return false;
        if (f.stationTask() == StationTask.GUARD && Raids.underAlarm(v.id())) return false;
        StationTask t = f.stationTask();
        Track tr = trackOf(t);
        String title = tr == null || !c.kept() ? t.title : title(tr, t, c.rank);
        f.clearQueue();
        f.setJob(StationTask.NONE);
        f.setWorkZone(null);
        f.lines().retired = true;
        f.lines().retiredDay = day;
        f.lines().retiredFrom = t.title;
        c.pension = pensionWords(v.id(), saved, living);
        c.log(day, "Retired as " + title.toLowerCase(Locale.ROOT) + ", at " + age + "; " + c.pension);
        f.persona().remember(day, "I retired, " + title.toLowerCase(Locale.ROOT) + " to the last", 8);
        String line = f.displayNameCap() + " retired as " + title.toLowerCase(Locale.ROOT) + " at " + age;
        Villages.tell(v.id(), day, line);
        news(v.id(), day, line);
        feel(f, c, day, "retired");
        FolkTalk.speak(f, FolkTalk.pick(f.getRandom(), CareerLines.RETIRED));
        return true;
    }

    /** Does the town pay a pension: a generous leader's policy on wages. */
    static boolean townPension(UUID id) {
        Policy.Stance s = Policy.of(id);
        return s != null && s.wage() > 0;
    }

    static String pensionWords(UUID id, int saved, int living) {
        return townPension(id) ? "a town pension of " + Math.max(1, living / 3) + " a day, and " + saved + " put by"
            : "living on " + saved + " put by";
    }

    /** A retired folk's morning: the town's pension, where it pays one; its savings, where not. */
    static void pension(ServerLevel level, Villages.Village v, VillageFolkEntity f, Career c, long day) {
        if (!townPension(v.id())) return;
        int each = Math.max(1, LabourMarket.livingWage(v.id()) / 3);
        int got = Ledger.takeCoins(v.id(), each);
        if (got > 0) f.paid(got);
    }

    // ------------------------------------------------------------------ feelings

    static void feel(VillageFolkEntity f, Career c, long day, String kind) {
        c.felt = kind;
        c.feltDay = day;
    }

    /** [VillageFolkEntity.refreshMood] A step up lately, glad; passed over, put back or put off, not. */
    public static int mood(VillageFolkEntity f, long day, int m, List<Object[]> why) {
        Career c = f.career();
        if (c.felt.isEmpty() || day - c.feltDay > (c.felt.equals("favoured") ? FELT_DAYS + 1 : FELT_DAYS)) return m;
        int by = switch (c.felt) {
            case "promoted" -> 6;
            case "retired" -> 3;
            case "delayed" -> -3;
            case "overlooked" -> -5;
            case "favoured" -> -7;
            case "demoted" -> -6;
            default -> 0;
        };
        if (by == 0) return m;
        why.add(new Object[]{ "career_" + c.felt, Math.abs(by) });
        return m + by;
    }

    /** How it puts it, asked how it is. */
    public static String moodWords(VillageFolkEntity f, String why) {
        RandomSource r = f.getRandom();
        return switch (why) {
            case "career_promoted" -> FolkTalk.pick(r, CareerLines.MOOD_UP);
            case "career_retired" -> FolkTalk.pick(r, CareerLines.MOOD_RETIRED);
            case "career_delayed" -> FolkTalk.pick(r, CareerLines.MOOD_HELD);
            case "career_overlooked", "career_favoured" -> FolkTalk.pick(r, CareerLines.MOOD_PASSED);
            case "career_demoted" -> FolkTalk.pick(r, CareerLines.MOOD_DOWN);
            default -> "";
        };
    }

    // ------------------------------------------------------------------ words

    static String aTitle(Track tr, @Nullable StationTask t, int r) {
        String s = title(tr, t, r).toLowerCase(Locale.ROOT);
        return JobMarket.a(s);
    }

    static String pron(VillageFolkEntity f) {
        return "its";
    }

    /** "the mines", "Bram's Tools", "the watch". */
    static String placeName(UUID id, String place) {
        return LabourMarket.nameOf(id, place);
    }

    static void news(UUID id, long day, String line) {
        List<String> l = NEWS.computeIfAbsent(id, k -> new ArrayList<>());
        synchronized (l) {
            l.add("Day " + (day + 1) + ": " + line);
            while (l.size() > 16) l.remove(0);
        }
    }

    /** Days in post in words: "12 days (two years and more)". */
    static String served(long days) {
        long y = days / VillageFolkEntity.DAYS_A_YEAR;
        return days + (days == 1 ? " day" : " days") + (y >= 1 ? " (" + y + (y == 1 ? " year" : " years") + ")" : "");
    }

    /** Its next step, in words: "Foreman: a post when one falls empty; needs level 8 (has 6)". */
    static String nextWords(VillageFolkEntity f, Career c, Track tr, StationTask t, long day) {
        int r = c.rank + 1;
        if (r > tr.top()) return "The top of " + tr.words + "'s ladder.";
        if (tr.derived(r)) {
            return title(tr, t, r) + ": " + (tr == Track.WATCH ? (r == 1 ? "the captain names a sergeant for every six of the watch, the most seasoned first"
                : r == 2 ? "the watch's most seasoned hand captains it" : "the town's chief constable, who takes its cases, is chosen at interview")
                : "the trade's best master, chosen at interview") + ".";
        }
        List<String> missing = new ArrayList<>();
        for (Need n : needs(f, c, tr, t, r, day)) if (!n.met()) missing.add(n.words());
        StringBuilder sb = new StringBuilder(title(tr, t, r)).append(" (pay ×").append(String.format(Locale.ROOT, "%.2f", tr.payAt(r))).append("): ");
        sb.append(missing.isEmpty() ? "ready" : "wants " + String.join("; ", missing));
        if (cap(tr, r, 99) != Integer.MAX_VALUE) sb.append("; a senior post, filled when one stands empty");
        if (!c.held.isEmpty()) sb.append(". Held back: ").append(c.held);
        return sb.append('.').toString();
    }

    /** Its card's line (FolkTalk.card): "Foreman at the mines for 12 days; next: Overseer...". */
    @Nullable
    public static String cardLine(VillageFolkEntity f) {
        Career c = f.career();
        Track tr = c.track();
        if (f.isBaby()) return null;
        if (f.lines().retired() && !c.pension.isEmpty()) return "Retired: " + c.pension + ".";
        if (!c.kept() || tr == null || f.stationTask() == StationTask.NONE) return null;
        StationTask t = f.stationTask();
        long day = today(f.level());
        UUID id = f.ownerId();
        return title(tr, t, c.rank) + (id == null ? "" : " at " + placeName(id, c.place)) + " for " + served(Math.max(0, day - c.since))
            + (c.mentorName.isEmpty() || c.mentor == null ? "" : ", under " + c.mentorName) + ". Next: " + nextWords(f, c, tr, t, day);
    }

    /** "How are you getting on at work?": its rank, what it wants, and how it feels, in its own words. */
    public static String talk(VillageFolkEntity f) {
        Career c = f.career();
        Track tr = c.track();
        RandomSource r = f.getRandom();
        if (f.isBaby()) return "Work? I'm at my lessons. Ask me in a few years.";
        if (f.lines().retired()) return FolkTalk.pick(r, CareerLines.TALK_RETIRED) + (c.pension.isEmpty() ? "" : " " + FolkTalk.cap(c.pension) + ".");
        if (!c.kept() || tr == null || f.stationTask() == StationTask.NONE) return FolkTalk.pick(r, CareerLines.TALK_NONE);
        StationTask t = f.stationTask();
        long day = today(f.level());
        String title = title(tr, t, c.rank).toLowerCase(Locale.ROOT);
        StringBuilder sb = new StringBuilder();
        sb.append(CareerLines.fill(FolkTalk.pick(r, CareerLines.TALK_RANK), f.displayNameCap(), title)).append(' ');
        if (!c.held.isEmpty()) sb.append("I'm due a step up, but ").append(c.held).append('.');
        else if (day - c.passedDay <= 7 && c.passedDay >= 0) sb.append(FolkTalk.pick(r, CareerLines.TALK_PASSED));
        else if (c.rank + 1 > tr.top()) sb.append(FolkTalk.pick(r, CareerLines.TALK_TOP));
        else if (tr.derived(c.rank + 1)) sb.append(FolkTalk.pick(r, CareerLines.TALK_WAIT));
        else {
            List<String> missing = new ArrayList<>();
            for (Need n : needs(f, c, tr, t, c.rank + 1, day)) if (!n.met()) missing.add(n.what().toLowerCase(Locale.ROOT));
            sb.append(missing.isEmpty() ? FolkTalk.pick(r, CareerLines.TALK_READY)
                : "Next is " + title(tr, t, c.rank + 1).toLowerCase(Locale.ROOT) + ". I want more " + String.join(" and ", missing) + " first.");
        }
        return sb.toString();
    }

    // ------------------------------------------------------------------ the profile and the board

    /** Its profile's career (FolkProfile's work tab). */
    public static CompoundTag profile(VillageFolkEntity f) {
        CompoundTag out = new CompoundTag();
        Career c = f.career();
        Track tr = c.track();
        long day = today(f.level());
        if (f.lines().retired()) {
            out.putString("title", "Retired");
            out.putString("pension", c.pension);
        }
        if (!c.kept() || tr == null) return histories(out, c);
        StationTask t = JobMarket.named(c.trade);
        UUID id = f.ownerId();
        out.putString("title", f.lines().retired() ? "Retired" : title(tr, t, c.rank));
        out.putString("track", tr.words);
        out.putInt("rank", c.rank);
        ListTag ladder = new ListTag();
        for (int i = 0; i <= tr.top(); i++) ladder.add(StringTag.valueOf(title(tr, t, i)));
        out.put("ladder", ladder);
        out.putString("place", id == null ? "" : placeName(id, c.place));
        out.putString("served", served(Math.max(0, day - c.since)));
        out.putString("started", c.started >= 0 ? "day " + (c.started + 1) : "");
        out.putString("pay", String.format(Locale.ROOT, "×%.2f the trade's wage", c.pay));
        out.putInt("form", c.form);
        out.putInt("turns_up", c.turnsUp);
        out.putString("mentor", c.mentor == null ? "" : c.mentorName);
        out.putInt("taught", c.taught);
        out.putString("held", c.held);
        if (id != null && !f.lines().retired()) {
            Decider d = decider(id, c.place);
            out.putString("decides", d.name() + (d.folk() != null && d.playerId() == null ? " (" + d.style().words + ")" : ""));
        }
        if (t != null && !f.lines().retired() && f.stationTask() == t) {
            out.putString("next", nextWords(f, c, tr, t, day));
            int r = c.rank + 1;
            if (r <= tr.top() && !tr.derived(r)) {
                ListTag needs = new ListTag();
                for (Need n : needs(f, c, tr, t, r, day)) {
                    CompoundTag x = new CompoundTag();
                    x.putString("what", n.what());
                    x.putInt("of", (int) Math.round(1000 * Math.min(1.0, n.want() <= 0 ? 1.0 : n.have() / n.want())));
                    x.putString("words", n.words());
                    x.putBoolean("met", n.met());
                    needs.add(x);
                }
                out.put("needs", needs);
            }
        }
        return histories(out, c);
    }

    private static CompoundTag histories(CompoundTag out, Career c) {
        ListTag h = new ListTag();
        for (int i = c.history.size() - 1; i >= 0; i--) {
            String[] p = c.history.get(i).split("\\|", 2);
            CompoundTag x = new CompoundTag();
            try { x.putLong("day", Long.parseLong(p[0]) + 1); } catch (NumberFormatException e) { x.putLong("day", 0); }
            x.putString("text", p.length > 1 ? p[1] : p[0]);
            h.add(x);
        }
        out.put("history", h);
        return out;
    }

    /** The town's senior posts, place by place: "Foreman at the mines: Bram (12 days)". */
    public static List<String> whosWho(ServerLevel level, UUID id) {
        List<String> out = new ArrayList<>();
        long day = today(level);
        List<Object[]> rows = new ArrayList<>();
        for (VillageFolkEntity f : LabourMarket.grown(id)) {
            Career c = f.career();
            Track tr = c.track();
            if (!c.kept() || tr == null || f.lines().retired() || f.stationTask() == StationTask.NONE) continue;
            int senior = tr == Track.WATCH ? 1 : 2;
            if (c.rank < senior) continue;
            StationTask t = f.stationTask();
            String what = title(tr, t, c.rank) + (tr == Track.CRAFT && c.rank == 3 ? " (sets the standard of the trade)"
                : " at " + placeName(id, c.place));
            rows.add(new Object[]{ c.rank, what + ": " + f.displayNameCap() + ", " + served(Math.max(0, day - c.since)) });
        }
        for (ServerPlayer p : level.players()) {
            CompoundTag j = PlayerJobs.job(p);
            if (!j.contains("role") || !j.hasUUID("town") || !id.equals(j.getUUID("town")) || WorkLife.rank(j) < 2) continue;
            rows.add(new Object[]{ WorkLife.rank(j), WorkLife.rankTitle(j) + " at " + j.getString("employerName") + ": " + p.getGameProfile().getName() + " (a player)" });
        }
        rows.sort((a, b) -> Integer.compare((Integer) b[0], (Integer) a[0]));
        for (Object[] r : rows) out.add((String) r[1]);
        return out;
    }

    /** The board's Careers page (FolkLinesReport): who holds the senior posts, the ranks by track, the news lately. */
    public static CompoundTag report(ServerLevel level, UUID id) {
        CompoundTag out = new CompoundTag();
        Map<Track, int[]> counts = new LinkedHashMap<>();
        int held = 0, retired = 0;
        for (VillageFolkEntity f : LabourMarket.grown(id)) {
            Career c = f.career();
            if (f.lines().retired()) { retired++; continue; }
            Track tr = c.track();
            if (!c.kept() || tr == null || f.stationTask() == StationTask.NONE) continue;
            counts.computeIfAbsent(tr, k -> new int[4])[Math.min(3, c.rank)]++;
            if (!c.held.isEmpty()) held++;
        }
        ListTag ranks = new ListTag();
        for (Map.Entry<Track, int[]> e : counts.entrySet()) {
            List<String> bits = new ArrayList<>();
            for (int i = 0; i <= e.getKey().top(); i++) if (e.getValue()[i] > 0) bits.add(e.getValue()[i] + " " + e.getKey().ranks[i].toLowerCase(Locale.ROOT)
                + (e.getValue()[i] == 1 ? "" : e.getKey().ranks[i].endsWith("man") ? "" : "s"));
            ranks.add(StringTag.valueOf(capital(e.getKey().words) + ": " + String.join(", ", bits).replace("mans", "men")));
        }
        out.put("ranks", ranks);
        ListTag who = new ListTag();
        for (String s : whosWho(level, id)) who.add(StringTag.valueOf(s));
        out.put("whoswho", who);
        ListTag news = new ListTag();
        List<String> l = NEWS.getOrDefault(id, List.of());
        synchronized (l) {
            for (int i = l.size() - 1; i >= 0; i--) news.add(StringTag.valueOf(l.get(i)));
        }
        out.put("news", news);
        out.putString("summary", who.size() + (who.size() == 1 ? " senior post held" : " senior posts held") + " · " + held
            + (held == 1 ? " step up put off" : " steps up put off") + " · " + retired + " retired");
        return out;
    }

    static String capital(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    // ------------------------------------------------------------------ players

    /** Players with a job at this workplace and trade. */
    static int playersAt(ServerLevel level, UUID id, String place, StationTask t) {
        int n = 0;
        for (ServerPlayer p : level.players()) if (playerAt(p, id, place, t)) n++;
        return n;
    }

    static int playerHolders(ServerLevel level, UUID id, String place, StationTask t, int r) {
        int n = 0;
        for (ServerPlayer p : level.players()) if (playerAt(p, id, place, t) && WorkLife.rank(PlayerJobs.job(p)) == r) n++;
        return n;
    }

    static boolean playerAt(ServerPlayer p, UUID id, String place, StationTask t) {
        CompoundTag j = PlayerJobs.job(p);
        if (!j.contains("role") || !j.hasUUID("town") || !id.equals(j.getUUID("town")) || !place.equals(j.getString("employer"))) return false;
        JobCards.Card c = WorkLife.card(j);
        return c != null && c.task() == t;
    }

    /** The track a player's job is on (null: the watch's, or a job with no trade, which keep their card's own ranks). */
    @Nullable
    static Track playerTrack(CompoundTag j) {
        JobCards.Card c = WorkLife.card(j);
        Track tr = c == null ? null : trackOf(c.task());
        return tr == Track.WATCH ? null : tr;
    }

    /** The highest rank a player can hold on a track: the top unless it is read off another system. */
    static int playerTop(@Nullable Track tr) {
        if (tr == null) return 2;
        int top = tr.top();
        while (top > 0 && tr.derived(top)) top--;
        return top;
    }

    /** What a player needs for its next rank: its skill (shift level), time in the rank, its week, its conduct, a post. */
    static List<Need> playerNeeds(ServerLevel level, ServerPlayer p, CompoundTag j, long today) {
        List<Need> out = new ArrayList<>();
        Track tr = playerTrack(j);
        int r = WorkLife.rank(j) + 1;
        JobCards.Card card = WorkLife.card(j);
        int lv = card == null ? 0 : Shifts.level(p, card.shift());
        int wantLv = r <= 1 ? 1 : r == 2 ? 3 : 4;                            // [worth93] Master (4) is as good as a hand gets: a third step asked for a fifth
        String[] lvs = com.jrpetty.mcassistant.village.EarnMath.LEVELS;
        out.add(new Need("Skill", lv, wantLv, lv >= wantLv, lv >= wantLv ? lvs[lv] + " at the work" : lvs[wantLv] + " at the work wanted, and you're " + lvs[lv]));
        long in = Math.max(0, today - Math.max(j.getLong("rankDay"), j.getLong("since")));
        int wantDays = r <= 1 ? WorkLife.PROMOTE_GAP : DAYS[Math.min(3, r)];
        out.add(new Need("Time in post", in, wantDays, in >= wantDays, in + (in == 1 ? " day" : " days") + " in the rank, of " + wantDays));
        double[] wk = week(j, today);
        boolean good = wk[0] >= WorkLife.GOOD_FOR_PROMOTION && wk[1] >= WorkLife.GOOD_FOR_PROMOTION - 1 && wk[2] >= WorkLife.PROMOTE_STARS;
        out.add(new Need("Form", Math.min(wk[2], 5), WorkLife.PROMOTE_STARS, good, String.format(Locale.ROOT, "%.1f stars over %d days worked this week (%d good); %.1f wanted over four",
            wk[2], (int) wk[0], (int) wk[1], WorkLife.PROMOTE_STARS)));
        int rec = Justice.scoreIfAny(p.getUUID()), stage = j.getInt("stage");
        int most = CONDUCT[Math.min(3, Math.max(1, r))];
        boolean clean = stage == 0 && rec <= most;
        out.add(new Need("Conduct", clean ? 1 : 0, 1, clean, stage > 0 ? "a warning stands on your file" : rec == 0 ? "a clean record" : "your record weighs " + rec
            + (rec <= most ? ", not enough to matter" : ", too much for the post")));
        if (tr != null && r >= 2 && r <= tr.top()) {
            String place = j.getString("employer");
            UUID town = j.getUUID("town");
            JobCards.Card c = WorkLife.card(j);
            StationTask t = c == null ? null : c.task();
            int hands = 1 + (t == null ? 0 : folkAt(town, place, t).size()) + (t == null ? 0 : playersAt(level, town, place, t) - 1);
            int holders = t == null ? 0 : playerHolders(level, town, place, t, r);
            if (t != null) for (VillageFolkEntity f : folkAt(town, place, t)) if (f.career().rank == r) holders++;
            int cap = cap(tr, r, hands);
            out.add(new Need("A post", Math.max(0, cap - holders), 1, holders < cap, cap == 0 ? "the place is too small for a " + title(tr, t, r).toLowerCase(Locale.ROOT)
                : holders < cap ? "a " + title(tr, t, r).toLowerCase(Locale.ROOT) + "'s post stands empty" : "every " + title(tr, t, r).toLowerCase(Locale.ROOT) + "'s post is held ("
                + holders + " of " + cap + ")"));
        }
        return out;
    }

    static List<VillageFolkEntity> folkAt(UUID town, String place, StationTask t) {
        List<VillageFolkEntity> out = new ArrayList<>();
        for (VillageFolkEntity f : LabourMarket.grown(town)) if (f.stationTask() == t && place.equals(LabourMarket.employerOf(town, f))) out.add(f);
        return out;
    }

    /** The week's record: {days worked, good days, average stars}. */
    static double[] week(CompoundTag j, long today) {
        int worked = 0, good = 0;
        double stars = 0;
        for (CompoundTag r : WorkLife.days(j)) {
            long d = r.getLong("d");
            if (d >= today || d < today - 7 || d < j.getLong("since")) continue;
            if (!WorkLife.worked(r)) continue;
            worked++;
            stars += r.getInt("st");
            if (r.getInt("st") >= 4) good++;
        }
        return new double[]{ worked, good, worked == 0 ? 0 : stars / worked };
    }

    /**
     * [WorkLife.review, and the career page's "Ask for a review"] A player's step up by the same rules as a folk's: its
     * skill, its time, its week, its conduct and a post; the money in its employer's purse. Null for no step, else what is
     * said; {@code asked}: said either way.
     */
    @Nullable
    static String playerReview(ServerLevel level, ServerPlayer p, long today, boolean asked) {
        CompoundTag j = PlayerJobs.job(p);
        if (!j.contains("role")) return asked ? "!You have no job to be reviewed in." : null;
        Track tr = playerTrack(j);
        int r = WorkLife.rank(j) + 1;
        if (r > playerTop(tr)) return asked ? "!You're as high as this work goes: " + WorkLife.rankTitle(j) + "." : null;
        List<String> missing = new ArrayList<>();
        boolean postOnly = true;
        for (Need n : playerNeeds(level, p, j, today)) {
            if (n.met()) continue;
            missing.add(n.words());
            if (!n.what().equals("A post")) postOnly = false;
        }
        String title = WorkLife.titleFor(j, r);
        if (!missing.isEmpty()) {
            if (postOnly && !asked && today - j.getLong("postToldDay") >= 7) {
                j.putLong("postToldDay", today);
                WorkLife.save(p, j);
                return "You're ready for " + title.toLowerCase(Locale.ROOT) + ", but " + missing.get(0) + ".";
            }
            return asked ? "!Not yet, for " + title.toLowerCase(Locale.ROOT) + ": " + String.join("; ", missing) + "." : null;
        }
        // The money: a firm's till, or the treasury.
        double up = WorkLife.rankPay(j, r) / WorkLife.rankPay(j, r - 1) - 1.0;   // [worth93] as it will be paid
        int raise = Math.max(0, (int) Math.ceil(j.getInt("wage") * up));
        String e = j.getString("employer");
        UUID town = j.getUUID("town");
        if (raise > 0 && e.startsWith("firm:")) {
            Business b = Businesses.of(town, e.substring(5));
            if (b != null && b.till < raise * 100L * 14) return asked ? "!" + b.name + "'s till won't run to a " + title.toLowerCase(Locale.ROOT) + "'s pay yet. Your boss says so, a little sheepishly." : null;
        } else if (raise > 0 && e.startsWith("town:") && TownBudget.pressure(town) >= 2) {
            return asked ? "!The treasury is stretched, and the council has put promotions off." : null;
        }
        return WorkLife.promote(level, p, j, today, "the review");
    }

    /** A player's career history (kept with its job papers, Earnings). */
    static void playerLog(ServerPlayer p, long day, String text) {
        CompoundTag d = Earnings.data(p);
        ListTag l = d.getList("careerLog", Tag.TAG_STRING);
        l.add(StringTag.valueOf(day + "|" + text));
        while (l.size() > HISTORY) l.remove(0);
        d.put("careerLog", l);
    }

    static List<String> playerHistory(ServerPlayer p) {
        List<String> out = new ArrayList<>();
        ListTag l = Earnings.data(p).getList("careerLog", Tag.TAG_STRING);
        for (int i = l.size() - 1; i >= 0; i--) {
            String[] x = l.getString(i).split("\\|", 2);
            String day;
            try { day = "Day " + (Long.parseLong(x[0]) + 1) + ": "; } catch (NumberFormatException e) { day = ""; }
            out.add(day + (x.length > 1 ? x[1] : x[0]));
        }
        return out;
    }

    // ------------------------------------------------------------------ the duties

    /** [Rota.forFolkFirm] A firm's manager (or foreman, or head) among its staff, who draws up its rota: the senior, the longest in post. */
    @Nullable
    static VillageFolkEntity managerOf(UUID village, Business b, List<VillageFolkEntity> staff) {
        VillageFolkEntity best = null;
        for (VillageFolkEntity f : staff) {
            Career c = f.career();
            Track tr = c.track();
            if (!c.kept() || tr == null || tr == Track.CRAFT || tr == Track.WATCH || c.rank < 2 || b.ownedBy(f.getUUID())) continue;
            if (best == null || c.rank > best.career().rank || c.rank == best.career().rank && c.since < best.career().since) best = f;
        }
        return best;
    }

    /** [Rota.whyNotEdit] Is this player a manager (a foreman, a head) of the firm, on its books? */
    static boolean playerManages(UUID village, Business b, UUID player) {
        net.minecraft.server.MinecraftServer server = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
        ServerPlayer p = server == null ? null : server.getPlayerList().getPlayer(player);
        if (p == null) return false;
        CompoundTag j = PlayerJobs.job(p);
        return j.contains("role") && j.hasUUID("town") && village.equals(j.getUUID("town")) && ("firm:" + b.id).equals(j.getString("employer"))
            && playerTrack(j) != null && WorkLife.rank(j) >= 2;
    }

    // ------------------------------------------------------------------ an owner's staff

    /** A player owner's step up for one of its folk staff (the staff page): a post free, and the hand at the trade for it. */
    static String ownerPromote(ServerLevel level, ServerPlayer p, Villages.Village v, Business b, VillageFolkEntity f) {
        UUID id = v.id();
        if (!b.ownedBy(p.getUUID())) return "!It isn't your firm.";
        if (!Partners.canDecide(id, b, p.getUUID())) return "!" + Partners.whyNot(id, b);
        if (!Enterprise.hands(id, b).contains(f)) return "!" + f.displayNameCap() + " doesn't work for " + b.name + ".";
        long day = today(level);
        StationTask t = f.stationTask();
        Track tr = trackOf(t);
        if (tr == null) return "!Nothing to promote " + f.displayNameCap() + " to.";
        String place = "firm:" + b.id;
        Career c = f.career();
        settle(level, id, f, c, t, place, day);
        int r = c.rank + 1;
        if (r > tr.top() || tr.derived(r)) return "!" + f.displayNameCap() + " is as high as " + b.name + " can make " + pron(f) + ".";
        if (f.tradeLevel(t) < tr.level[r]) return "!" + f.displayNameCap() + " hasn't the hand for it yet: level " + f.tradeLevel(t) + " of " + tr.level[r] + ".";
        List<VillageFolkEntity> hands = Enterprise.hands(id, b);
        int size = hands.size() + playersAt(level, id, place, t);
        int holders = playerHolders(level, id, place, t, r);
        for (VillageFolkEntity o : hands) if (o != f && o.career().rank == r && o.stationTask() == t) holders++;
        int cap = cap(tr, r, size);
        String title = title(tr, t, r).toLowerCase(Locale.ROOT);
        if (holders >= cap) return "!" + (cap == 0 ? b.name + " is too small for a " + title + " (" + size + (size == 1 ? " hand" : " hands") + ")"
            : "Every " + title + "'s post at " + b.name + " is held (" + holders + " of " + cap + ")") + ".";
        double up = tr.payAt(r) / Math.max(0.5, c.pay) - 1.0;
        int raise = Math.max(0, (int) Math.ceil(Wealth.wage(f) * up));
        if (raise > 0 && b.till < raise * 100L * 7) return "!The till won't run to a " + title + "'s pay: a week of the raise is " + raise * 7 + "c.";
        boolean usual = ready(f, c, tr, t, r, day);
        Decider d = new Decider(p.getGameProfile().getName(), null, p.getUUID(), Style.FAIR);
        // Those who were readier by the record, passed over.
        List<VillageFolkEntity> others = new ArrayList<>();
        double mine = score(f, c, t, d, day)[0];
        for (VillageFolkEntity o : hands) if (o != f && o.career().rank == r - 1 && o.stationTask() == t && ready(o, o.career(), tr, t, r, day)) others.add(o);
        promote(level, v, f, c, tr, t, r, d, place, usual ? "by the owner" : "by the owner, ahead of the usual measure", day);
        for (VillageFolkEntity o : others) passedOver(level, v, o, o.career(), tr, t, r, f, d, score(o, o.career(), t, d, day)[0] - mine >= 6, day);
        b.note(day, f.displayNameCap() + " made " + title + " by " + p.getGameProfile().getName());
        Businesses.dirty();
        return f.displayNameCap() + " is " + JobMarket.a(title) + " now, at " + String.format(Locale.ROOT, "×%.2f", tr.payAt(r)) + " the trade's wage"
            + (raise > 0 ? " (about " + raise + "c a day more, out of the till)" : "") + "." + (usual ? "" : " By the usual measure it wasn't due yet; the staff will have noticed.");
    }

    /** A player owner puts one of its folk staff back a rank. */
    static String ownerDemote(ServerLevel level, ServerPlayer p, Villages.Village v, Business b, VillageFolkEntity f) {
        UUID id = v.id();
        if (!b.ownedBy(p.getUUID())) return "!It isn't your firm.";
        if (!Partners.canDecide(id, b, p.getUUID())) return "!" + Partners.whyNot(id, b);
        if (!Enterprise.hands(id, b).contains(f)) return "!" + f.displayNameCap() + " doesn't work for " + b.name + ".";
        Career c = f.career();
        Track tr = c.track();
        if (!c.kept() || tr == null || c.rank <= 0 || tr.derived(c.rank)) return "!" + f.displayNameCap() + " has no rank to lose here.";
        long day = today(level);
        demote(level, v, f, c, tr, "the owner's decision", new Decider(p.getGameProfile().getName(), null, p.getUUID(), Style.FAIR), day);
        b.note(day, f.displayNameCap() + " put back a rank by " + p.getGameProfile().getName());
        Businesses.dirty();
        return f.displayNameCap() + " is " + JobMarket.a(titleOf(f).toLowerCase(Locale.ROOT)) + " again, at the pay that goes with it.";
    }

    /** A player owner's step up (or down) for a player hand of its firm. */
    static String ownerPlayer(ServerLevel level, ServerPlayer owner, Business b, ServerPlayer hand, boolean up) {
        if (!b.ownedBy(owner.getUUID())) return "!It isn't your firm.";
        CompoundTag j = PlayerJobs.job(hand);
        if (!("firm:" + b.id).equals(j.getString("employer"))) return "!" + hand.getGameProfile().getName() + " doesn't work for " + b.name + ".";
        long day = today(level);
        int r = WorkLife.rank(j) + (up ? 1 : -1);
        Track tr = playerTrack(j);
        if (r < 0) return "!" + hand.getGameProfile().getName() + " has no rank to lose.";
        if (up && r > playerTop(tr)) return "!" + hand.getGameProfile().getName() + " is as high as this work goes.";
        if (up && tr != null && r >= 2) {
            for (Need n : playerNeeds(level, hand, j, day)) if (n.what().equals("A post") && !n.met()) return "!" + capital(n.words()) + ".";
        }
        if (up) return WorkLife.promote(level, hand, j, day, "by " + owner.getGameProfile().getName());
        return WorkLife.demote(level, hand, j, day, "the owner's decision");
    }

    // ------------------------------------------------------------------ the page

    /** [careers] The career page (PlayerLife "career"): yours; your staff's, if you own a business; the town's senior posts. */
    public static final class Page implements PlayerLife.Page {

        @Override
        public LifePage build(ServerPlayer p, PlayerLife.Ctx c) {
            ServerLevel level = p.serverLevel();
            Villages.Village v = PlayerLife.here(p);
            LifePage page = new LifePage("career", "Your career", v == null ? "No town near" : "In " + Villages.name(v.id()), p.registryAccess());
            String tab = c.tab.isEmpty() ? "you" : c.tab;
            page.tab("you", "You", tab.equals("you"));
            boolean owns = v != null && !MyBusinesses.mine(v.id(), p.getUUID()).isEmpty();
            if (owns) page.tab("staff", "Your staff", tab.equals("staff"));
            page.tab("town", "Who's who", tab.equals("town"));
            switch (tab) {
                case "staff" -> { if (v != null && owns) staff(level, p, v, page); }
                case "town" -> town(level, v, page);
                default -> you(level, p, page);
            }
            return page;
        }

        private void you(ServerLevel level, ServerPlayer p, LifePage page) {
            CompoundTag j = PlayerJobs.job(p);
            long today = today(level);
            if (!j.contains("role")) {
                page.text("You're not in work. Every post starts at the bottom of its ladder, a player's as much as anybody's.", 4);
                page.buttons().button("The jobs board", "jobs", null).primary();
            } else {
                Track tr = playerTrack(j);
                int r = WorkLife.rank(j);
                page.heading(WorkLife.rankTitle(j) + " at " + j.getString("employerName"));
                double mult = tr == null ? 1 + WorkLife.RANK_PAY * r : tr.payAt(r);
                page.text("In the post since day " + (Math.max(j.getLong("rankDay"), j.getLong("since")) + 1) + "; with " + j.getString("employerName") + " since day "
                    + (j.getLong("since") + 1) + ". Pay: " + PlayerLife.coins((int) Math.round(j.getInt("wage") * mult)) + " a day ("
                    + String.format(Locale.ROOT, "×%.2f", mult) + " the job's wage). Your boss: " + WorkLife.boss(level, j) + ".", 0);
                List<String> ladder = new ArrayList<>();
                for (int i = 0; i <= playerTop(tr); i++) ladder.add((i == r ? "▶ " : "") + WorkLife.titleFor(j, i));
                page.text("The ladder: " + String.join(" · ", ladder), 4);
                if (r + 1 > playerTop(tr)) {
                    page.text("You're at the top of this ladder.", 4);
                } else {
                    page.heading("Next: " + WorkLife.titleFor(j, r + 1));
                    for (Need n : playerNeeds(level, p, j, today)) {
                        page.bar(n.what() + (n.met() ? " ✔" : ""), n.want() <= 0 ? 1.0 : Math.min(1.0, n.have() / n.want()), n.words());
                    }
                    page.buttons().button("Ask for a review", "review", null, today > j.getLong("askedDay"), "You asked today; ask again tomorrow").primary();
                    page.text("Your boss looks at the week each morning anyway. Asking only brings it forward, once a day.", 4);
                }
            }
            page.heading("Your history");
            List<String> h = playerHistory(p);
            if (h.isEmpty()) page.text("Nothing on your record of work yet.", 4);
            for (String s : h) page.text("• " + s, 0);
        }

        private void staff(ServerLevel level, ServerPlayer p, Villages.Village v, LifePage page) {
            UUID id = v.id();
            long day = today(level);
            for (Business b : MyBusinesses.mine(id, p.getUUID())) {
                BusinessTypes.BusinessType bt = Enterprise.kindOf(id, b);
                StationTask t = bt == null ? null : bt.work();
                Track tr = trackOf(t);
                page.heading(b.name + (tr == null ? "" : " · " + tr.words));
                List<VillageFolkEntity> hands = Enterprise.hands(id, b);
                hands.removeIf(f -> b.ownedBy(f.getUUID()));
                List<ServerPlayer> ph = PlayerHiring.hands(level, "firm:" + b.id);
                if (tr != null) {
                    List<String> posts = new ArrayList<>();
                    int size = hands.size() + ph.size();
                    for (int r = 2; r <= tr.top(); r++) {
                        if (tr.derived(r)) continue;
                        int cap = cap(tr, r, size), held = 0;
                        for (VillageFolkEntity f : hands) if (f.career().rank == r) held++;
                        posts.add(title(tr, t, r) + ": " + (cap == Integer.MAX_VALUE ? held + " (no limit)" : held + " of " + cap));
                    }
                    if (!posts.isEmpty()) page.text("Posts: " + String.join(" · ", posts) + ". The senior posts grow with the staff.", 4);
                }
                if (hands.isEmpty() && ph.isEmpty()) page.text("No staff yet: the Your businesses page takes hands on.", 4);
                for (VillageFolkEntity f : hands) {
                    Career c = f.career();
                    if (t != null) settle(level, id, f, c, t, "firm:" + b.id, day);
                    Track ft = c.track();
                    if (ft == null || t == null) continue;
                    int r = c.rank;
                    boolean canUp = r + 1 <= ft.top() && !ft.derived(r + 1);
                    String next = canUp ? title(ft, t, r + 1) : "";
                    boolean due = canUp && ready(f, c, ft, t, r + 1, day);
                    String rec = String.format(Locale.ROOT, "level %d · form %d · turns up %d%% · %s in the rank · %s%s", f.tradeLevel(t), c.form, c.turnsUp,
                        served(Math.max(0, day - c.since)), conduct(f, day) == 0 ? "clean record" : "record weighs " + conduct(f, day),
                        c.taught > 0 ? " · brought on " + c.taught : "");
                    String uuid = f.getUUID().toString();
                    page.row(null, f.displayNameCap() + " — " + title(ft, t, r), rec, canUp ? (due ? "due for " + next.toLowerCase(Locale.ROOT) : "") : "top")
                        .face(f)
                        .button(canUp ? "Promote to " + next.toLowerCase(Locale.ROOT) : "Promote", "promote", LifePage.args("h", uuid, "firm", b.id), canUp, "As high as it goes here")
                        .button("Put back a rank", "demote", LifePage.args("h", uuid, "firm", b.id), r > 0 && !ft.derived(r), "No rank to lose");
                }
                for (ServerPlayer h : ph) {
                    CompoundTag j = PlayerJobs.job(h);
                    int r = WorkLife.rank(j);
                    page.row(null, h.getGameProfile().getName() + " (a player) — " + WorkLife.rankTitle(j), PlayerJobs.line(h), "").face(h)
                        .button("Promote", "promoteplayer", LifePage.args("u", h.getUUID().toString(), "firm", b.id), r < playerTop(playerTrack(j)), "As high as it goes")
                        .button("Put back a rank", "demoteplayer", LifePage.args("u", h.getUUID().toString(), "firm", b.id), r > 0, "No rank to lose");
                }
            }
            page.text("A step up raises the pay by the rank's share, out of the till, from the next payday. Those readier by the record and passed over will mind,"
                + " and the ambitious among them may go to a rival who'll give them the title.", 4);
        }

        private void town(ServerLevel level, @Nullable Villages.Village v, LifePage page) {
            if (v == null) { page.text("No town near.", 4); return; }
            page.heading("Who's who in " + Villages.name(v.id()));
            List<String> who = whosWho(level, v.id());
            if (who.isEmpty()) page.text("No senior posts held yet: a workplace has a foreman once it has three hands, a head once it has two.", 4);
            for (String s : who) page.text("• " + s, 0);
            CompoundTag rep = report(level, v.id());
            page.heading("The ranks");
            for (Tag s : rep.getList("ranks", Tag.TAG_STRING)) page.text("• " + s.getAsString(), 0);
            ListTag news = rep.getList("news", Tag.TAG_STRING);
            if (!news.isEmpty()) {
                page.heading("Lately");
                for (Tag s : news) page.text("• " + s.getAsString(), 4);
            }
        }

        @Nullable
        @Override
        public String act(ServerPlayer p, PlayerLife.Ctx c, String action, CompoundTag args) {
            ServerLevel level = p.serverLevel();
            Villages.Village v = PlayerLife.here(p);
            switch (action) {
                case "jobs" -> { PlayerLife.open(p, "jobs", null); return "#open:"; }
                case "review" -> {
                    CompoundTag j = PlayerJobs.job(p);
                    long today = today(level);
                    if (!j.contains("role")) return "!You have no job.";
                    if (j.getLong("askedDay") >= today) return "!You asked today already.";
                    j.putLong("askedDay", today);
                    WorkLife.save(p, j);
                    String said = playerReview(level, p, today, true);
                    return said == null ? "!Not yet." : said;
                }
                default -> { }
            }
            if (v == null) return "!No town near.";
            Business b = null;
            for (Business x : MyBusinesses.mine(v.id(), p.getUUID())) if (x.id.equals(args.getString("firm"))) b = x;
            if (b == null) return "!That isn't your firm.";
            switch (action) {
                case "promote", "demote" -> {
                    VillageFolkEntity f = null;
                    try { f = Homes.loaded(v.id(), UUID.fromString(args.getString("h"))); } catch (IllegalArgumentException ignored) { }
                    if (f == null) return "!They're not about just now.";
                    return action.equals("promote") ? ownerPromote(level, p, v, b, f) : ownerDemote(level, p, v, b, f);
                }
                case "promoteplayer", "demoteplayer" -> {
                    ServerPlayer h = null;
                    try { h = level.getServer().getPlayerList().getPlayer(UUID.fromString(args.getString("u"))); } catch (IllegalArgumentException ignored) { }
                    if (h == null) return "!They're not online.";
                    return ownerPlayer(level, p, b, h, action.equals("promoteplayer"));
                }
                default -> { return null; }
            }
        }
    }

    // ------------------------------------------------------------------ tests

    public static Career careerForTests(VillageFolkEntity f) { return f.career(); }

    public static void setForTests(VillageFolkEntity f, int rank, long since, int form) {
        Career c = f.career();
        StationTask t = f.stationTask();
        Track tr = trackOf(t);
        if (tr == null) return;
        if (f.ownerId() != null) settle((ServerLevel) f.level(), f.ownerId(), f, c, t, LabourMarket.employerOf(f.ownerId(), f), today(f.level()));
        c.rank = rank;
        c.since = since;
        c.form = form;
        c.turnsUp = 100;
        c.pay = tr.payAt(rank);
    }

    /** Tests: its experience at the trade it works now. */
    public static int xpForTests(VillageFolkEntity f) {
        return f.levelXp();
    }

    /** Tests: what its career does to its spirits today. */
    public static int moodForTests(VillageFolkEntity f) {
        return mood(f, today(f.level()), 0, new ArrayList<>());
    }

    public static void passedForTests(VillageFolkEntity f, int times) {
        f.career().passed = times;
    }

    public static void misconductForTests(ServerLevel level, VillageFolkEntity f, int weight, String what) {
        Villages.Village v = Villages.get(f.ownerId());
        Career c = f.career();
        Track tr = c.track();
        if (v != null && tr != null) misconduct(level, v, f, c, tr, weight, what, today(level));
    }

    public static boolean retireForTests(ServerLevel level, VillageFolkEntity f) {
        Villages.Village v = Villages.get(f.ownerId());
        return v != null && retire(level, v, f, f.career(), today(level));
    }

    /** Tests: a morning's teaching at every workplace of the town, now. Returns the XP each pupil was given. */
    public static void teachForTests(ServerLevel level, Villages.Village v) {
        Map<String, List<VillageFolkEntity>> at = new LinkedHashMap<>();
        long day = today(level);
        for (VillageFolkEntity f : LabourMarket.grown(v.id())) {
            StationTask t = f.stationTask();
            if (t == StationTask.NONE) continue;
            String place = LabourMarket.employerOf(v.id(), f);
            settle(level, v.id(), f, f.career(), t, place, day);
            at.computeIfAbsent(key(place, t), k -> new ArrayList<>()).add(f);
        }
        teach(level, v.id(), at, day);
    }

    /** Tests: [worth93] the skill the next step asks for: "met: ..." or "not met: ...". */
    public static String skillNeedForTests(ServerLevel level, ServerPlayer p, long today) {
        for (Need n : playerNeeds(level, p, WorkLife.job(p), today)) if (n.what().equals("Skill")) return (n.met() ? "met: " : "not met: ") + n.words();
        return "none";
    }

    public static String playerReviewForTests(ServerLevel level, ServerPlayer p) {
        String s = playerReview(level, p, today(level), true);
        return s == null ? "" : s;
    }

    public static List<String> newsForTests(UUID village) {
        return new ArrayList<>(NEWS.getOrDefault(village, List.of()));
    }
}
