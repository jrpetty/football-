package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.entity.AssistantEntity.StationTask;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * [services] What the taxes buy. Six departments, each with a weekly appropriation in coins out of the treasury:
 * <ul>
 * <li><b>the watch</b>: the guards' posts (LabourMarket's openings are capped at what is paid for), the beats walked (a
 *     starved watch rests more of its roster), and how tempted the light-fingered are (Misdeeds);</li>
 * <li><b>health</b>: the healers' posts (Healers.wanted), how long an illness lasts (Health), how easily the winter
 *     sickness passes (Grippe);</li>
 * <li><b>schooling</b>: the teacher's paid mornings a week (School.lessonTime, SchoolDays.noSchool);</li>
 * <li><b>streets</b>: the lamps lit of a night (Lamplighter: the ones not paid for stay dark) and the sweepers' brooms
 *     (Sweepers.wanted);</li>
 * <li><b>upkeep</b>: the town's buildings mended as they wear (a building wears a day's worth each day; a coin mends four
 *     days of it; what is not mended waits in the repair queue, and a building a week behind is in disrepair);</li>
 * <li><b>relief</b>: the poor relief's rate (LabourMarket) and coin to the poorest households.</li>
 * </ul>
 * <p><b>Need</b> is reckoned every morning from the town as it is: its guards wanted for its size and its open cases,
 * the healers for its folk and the sick of the week, its pupils, its lamp posts and brooms, its buildings and their
 * backlog, its out of work and its poor. <b>Level</b> = appropriation ÷ need (ServicesMath.level: up to 1.25, diminishing
 * above 1), and the level moves a fifth of the way a day.
 * <p><b>Money.</b> Every coin is the treasury's (the taxes, TaxBook; the takings), and goes to real purses: the wages of a
 * department's posts are paid on payday as ever, and count against its appropriation; what is left of the day's share is
 * the department's own spending, paid out of the treasury the same morning: the guards' kit money, the healers' remedies,
 * the teacher's mornings, the lamp oil and brooms, the works' hands, the poorest. Short of coin, every department is paid
 * the same share of its day (pro rata), and its level falls with it: the honest cost. Over need, the rest goes as bonuses
 * to the same hands (waste), and the thrifty grumble about paying for it.
 * <p><b>Who sets it.</b> A player who leads sets it on the Services page (the week's budget duty). Elsewhere the council
 * votes it at its weekly sitting on the taxes (TaxBook), each councillor by its party's line (Factions.servicesLean) and
 * the town's mind (TownMind), cut to what the treasury can bear; a town with no council has its leader's. Never set,
 * a department is voted its need.
 * <p><b>Policies</b>, the leader's choice, each priced before it is chosen and accounted after: sick pay (half a day's
 * wage to a folk laid up, so it stays in bed instead of coughing at its work), and closing the school or the tavern while
 * the winter sickness is about (Grippe).
 * <p>Kept with the town's civic books (Civics, "services").
 */
public final class Appropriations {

    private Appropriations() {}

    public enum Dept {
        WATCH("the watch", "Watch", Items.IRON_SWORD, Ethos.Axis.WAR),
        HEALTH("health", "Health", Items.HONEY_BOTTLE, null),
        SCHOOL("schooling", "Schooling", Items.BOOK, Ethos.Axis.LEARNING),
        STREETS("streets", "Streets", Items.LANTERN, Ethos.Axis.TRADE),
        UPKEEP("upkeep", "Upkeep", Items.BRICKS, Ethos.Axis.WAYS),
        RELIEF("relief", "Relief", Items.BREAD, Ethos.Axis.RANK);

        public final String words, cap;
        public final Item icon;
        /** The town's leaning that wants more of it (its positive end), or null. */
        @Nullable public final Ethos.Axis axis;

        Dept(String words, String cap, Item icon, @Nullable Ethos.Axis axis) {
            this.words = words;
            this.cap = cap;
            this.icon = icon;
            this.axis = axis;
        }
    }

    /**
     * The leader's policies, each in one place for a policy registry to take up whole: {@link #estimate} (its cost to the
     * treasury, coins a week, from the town as it is this morning), {@link #effects} (who gains, how the town and the
     * council take it, what changes), {@link #approval} (what ordering it does to a leader's standing), {@link #budgetLine}
     * (what it does to the week's balance, in tax), {@link #actual} against {@link #estimated} after, and its effect hook
     * (where the town's systems ask it: named on each).
     */
    public enum Policy {
        /** Half a day's wage to anybody with a trade laid up ill; its hook: Health keeps the sick in bed ({@link #staysHome}). */
        SICK_PAY("sickpay", "sick pay", "Pay sick pay", "Stop sick pay", Items.WHITE_BED),
        /** The school shut while the sickness is about; its hook: {@link #noLessons} (School, SchoolDays, Grippe's classroom). */
        SHUT_SCHOOL("school", "the school shut", "Shut the school", "Open the school", Items.BOOK),
        /** The tavern shut likewise; its hook: {@link #tavernShut} (Tavern.evening, Grippe's fireside). */
        SHUT_TAVERN("tavern", "the tavern shut", "Shut the tavern", "Open the tavern", Items.BARREL);

        public final String key, words, enact, repeal;
        public final Item icon;

        Policy(String key, String words, String enact, String repeal, Item icon) {
            this.key = key;
            this.words = words;
            this.enact = enact;
            this.repeal = repeal;
            this.icon = icon;
        }

        String flag() {
            return this == SICK_PAY ? "sickpay" : "shut." + key;
        }

        public boolean on(UUID village) {
            return book(village).getBoolean(flag());
        }

        /** Does the town have what it would act on (a schoolhouse, a tavern)? */
        public boolean applies(UUID village) {
            return switch (this) {
                case SICK_PAY -> true;
                case SHUT_SCHOOL -> School.stands(village);
                case SHUT_TAVERN -> Tavern.of(village) != null;
            };
        }

        /** Its estimated cost to the treasury, coins a week. */
        public int estimate(ServerLevel level, UUID village) {
            return switch (this) {
                case SICK_PAY -> sickPayEstimate(level, village);
                case SHUT_TAVERN -> tavernEstimate(village);
                case SHUT_SCHOOL -> 0;
            };
        }

        /** The estimate made when it was enacted. */
        public int estimated(UUID village) {
            return book(village).getInt("est." + key);
        }

        /** What it actually cost the treasury the last seven days. */
        public int actual(UUID village) {
            return switch (this) {
                case SICK_PAY -> rolled(village, "act.sickpay");
                case SHUT_TAVERN -> on(village) ? Math.max(0, estimated(village) - rolled(village, "tav")) : 0;
                case SHUT_SCHOOL -> 0;
            };
        }

        /** The day it came in (while it is on). */
        public long since(UUID village) {
            return book(village).getLong("since." + key);
        }

        /** What ordering it ({@code on}) or ending it does to the standing of a player who leads: the town's mind decides. */
        public int approval(UUID village, boolean on) {
            boolean sickness = Grippe.active(village);
            return switch (this) {
                case SICK_PAY -> on ? (TownMind.lean(village, Ethos.Axis.RANK) >= 0 ? 2 : 1) : -2;
                case SHUT_SCHOOL -> on ? (sickness ? 1 : -2) : 1;
                case SHUT_TAVERN -> on ? (sickness && TownMind.lean(village, Ethos.Axis.FAITH) >= 0 ? 1 : -2) : 1;
            };
        }

        /** The councillors for it and against it, by their parties' lines: {for, against}. */
        public int[] council(UUID village) {
            int yes = 0, no = 0;
            for (VillageFolkEntity f : Council.members(village)) {
                int lean = lean(Factions.partyOf(f));
                if (lean > 0) yes++;
                else if (lean < 0) no++;
            }
            return new int[]{ yes, no };
        }

        /** A party's line on it: the relief's friends for sick pay, the thrifty against; the closures by their care for health. */
        int lean(@Nullable Factions.Party p) {
            if (p == null) return 0;
            return switch (this) {
                case SICK_PAY -> Integer.signum(Factions.servicesLean(p, Dept.RELIEF));
                case SHUT_SCHOOL -> Integer.signum(Factions.servicesLean(p, Dept.HEALTH) - Factions.servicesLean(p, Dept.SCHOOL));
                case SHUT_TAVERN -> p == Factions.Party.LEDGER ? -1 : Integer.signum(Factions.servicesLean(p, Dept.HEALTH));
            };
        }

        /** What it does to the week's balance, in words ("within what the treasury takes in", or the tax it would need). */
        public String budgetLine(ServerLevel level, UUID village) {
            if (on(village)) return "already in the week's accounts.";
            int est = estimate(level, village);
            if (est <= 0) return "no coin either way.";
            int balance = week(village, votedAll(village))[3];
            return balance - est < 0 ? taxLine(village, est - balance) + "." : "within what the treasury takes in (" + (balance - est) + " a week still to spare).";
        }

        /** Its cost, in words, with how it was reckoned. */
        public String costLine(ServerLevel level, UUID village) {
            int est = estimate(level, village);
            return switch (this) {
                case SICK_PAY -> "Estimated cost: about " + est + " a week (" + sickWorkers(village).size() + " ill now, the week's new cases at the recent "
                    + "rate, half a day's wage a day each).";
                case SHUT_SCHOOL -> "Estimated cost: no coin (the teacher is paid as before); " + pupils(village, Civics.day(level)) * 5
                    + " pupil-mornings of lessons lost a week.";
                case SHUT_TAVERN -> "Estimated cost: about " + est + " a week of the tavern's takings, which go to the treasury.";
            };
        }

        /** Who gains, how the town and its council would take it, and what changes in the town. */
        public List<String> effects(ServerLevel level, UUID village) {
            List<String> out = new ArrayList<>();
            long day = Civics.day(level);
            int[] c = council(village);
            int appr = approval(village, !on(village));
            String standing = (appr > 0 ? "+" : "") + appr + " to the " + Government.title(village) + "'s standing";
            String councilSays = Council.members(village).isEmpty() ? "" : "; the council: " + c[0] + " for, " + c[1] + " against";
            switch (this) {
                case SICK_PAY -> {
                    int hands = 0;
                    for (VillageFolkEntity f : Civics.grown(village)) if (f.stationTask() != StationTask.NONE) hands++;
                    out.add("Who gains: the " + hands + " with a trade, half a day's wage for each day laid up; " + sickWorkers(village).size() + " would draw it today.");
                    out.add("The town: the sick and the kindly glad of it, the thrifty sour at the bill; " + standing + councilSays + ".");
                    out.add("What changes: the sick stay in bed till they are over it instead of coughing at the bench, so fewer catch it at "
                        + "their work; the work waits meanwhile.");
                }
                case SHUT_SCHOOL -> {
                    int pupils = pupils(village, day), ill = 0;
                    for (AssistantEntity a : Villages.folkOf(village)) if (a instanceof VillageFolkEntity k && k.isBaby() && Grippe.has(k)) ill++;
                    out.add("Who gains: the " + pupils + " pupils' families, while the sickness is about (" + ill + " of the children have it now).");
                    out.add("The town: parents grumble if there is no sickness to excuse it; " + standing + councilSays + ".");
                    out.add("What changes: no lessons, so the classroom stops passing it round; nothing saved, the teacher being paid all the same.");
                }
                case SHUT_TAVERN -> {
                    int regulars = 0;
                    for (VillageFolkEntity f : Civics.grown(village)) if (Habits.regular(f)) regulars++;
                    out.add("Who gains: everybody who would have caught it round the fire; the " + regulars + " regulars lose their evenings and take it badly.");
                    out.add("The town: the devout rather approve, the regulars do not forget; " + standing + councilSays + ".");
                    out.add("What changes: no evenings shared round the fire, so less sickness passed; the takings stop.");
                }
            }
            return out;
        }

        @Nullable
        public static Policy named(String key) {
            for (Policy p : values()) if (p.key.equals(key)) return p;
            return null;
        }
    }

    static final int N = Dept.values().length;

    // ------------------------------------------------------------------ [glue5] in the book of policies

    /** A department's appropriation as the book of policies reads it: in the hundred of its need, to the slider's step. */
    public static int pctOfNeed(UUID village, Dept d) {
        int need = need(village, d);
        if (need <= 0) return 100;
        return (int) Math.round(voted(village, d) * 10.0 / need) * 10;
    }

    /** The lever's id for a department ("svc.watch"). */
    public static String leverId(Dept d) {
        return "svc." + d.name().toLowerCase(Locale.ROOT);
    }

    /**
     * The six departments and the three policies as levers of the town's book of policies (PolicyBook): what is voted each
     * department, in the hundred of its need, and sick pay and the two closures. Moving one there moves it here (the same
     * appropriation the Services page and the council's sitting set); the Lab prices it on the snapshot and its forecast reads
     * the level it buys through ServicesMath, as the town's own systems do (TownModel). One book, one appropriation: the
     * treasury's accounts take the departments' spending from here, and the old three budget steps are gone into them.
     */
    static void registerLevers() {
        for (Dept d : Dept.values()) {
            int i = d.ordinal();
            PolicyBook.register(PolicyBook.lever(leverId(d), d.cap, PolicyBook.Group.SERVICES, 0, 150, 10, 100)
                .does("What is voted " + d.words + " each week, in the hundred of what it needs (reckoned each morning from the town as it is)")
                .words(v -> v + "% of its need").current(v -> pctOfNeed(v, d)).outcome(switch (d) {
                    case WATCH, STREETS -> "crime";
                    case HEALTH -> "sick";
                    case RELIEF -> "unrest";
                    default -> "contentment";
                })
                .barred(v -> need(v, d) <= 0 ? "nothing for it to buy yet" : null)
                .model((k, v, n) -> k.svc[i] = v)
                .paper((snap, n, t) -> new PolicyBook.Cost(0, TownModel.svcCoins(snap, snap.now, i, t) - TownModel.svcCoins(snap, snap.now, i, n),
                    "of a need of " + snap.svcNeed[i] + " a week; " + Math.round(ServicesMath.level(TownModel.svcCoins(snap, snap.now, i, t), snap.svcNeed[i]) * 100)
                        + "% of the service bought"))
                .enact((level, v, val, by) -> {
                    int[] vo = votedAll(v.id());
                    vo[i] = (int) Math.round(need(v.id(), d) * val / 100.0);
                    enact(v.id(), vo, by, Civics.day(level));
                }));
        }
        for (Policy pol : Policy.values()) {
            PolicyBook.register(PolicyBook.lever("svc." + pol.key, MayorDesk.capital(pol.words), PolicyBook.Group.SERVICES, 0, 1, 1, 0)
                .toggle("no", "yes")
                .does(switch (pol) {
                    case SICK_PAY -> "Half a day's wage to anybody with a trade laid up ill, so it stays in bed and does not pass it on at its work";
                    case SHUT_SCHOOL -> "The school shut while the sickness is about: no lessons, and no classroom to pass it round";
                    case SHUT_TAVERN -> "The tavern shut while the sickness is about: no evenings round the fire, and no takings for the treasury";
                })
                .current(v -> pol.on(v) ? 1 : 0).outcome(pol == Policy.SICK_PAY ? "spending" : "sick")
                .barred(v -> pol.applies(v) ? null : pol == Policy.SHUT_SCHOOL ? "no schoolhouse" : "no tavern")
                .model((k, v, n) -> {
                    switch (pol) {
                        case SICK_PAY -> k.sickPay = v;
                        case SHUT_SCHOOL -> k.shutSchool = v;
                        case SHUT_TAVERN -> k.shutTavern = v;
                    }
                })
                .paper((snap, n, t) -> switch (pol) {
                    case SICK_PAY -> new PolicyBook.Cost(0, (t - n) * (int) Math.round(snap.extra.getOrDefault("svc.sickpay", 0.0)),
                        "the ill now and the week's new cases at the recent rate, half a day's wage a day each");
                    case SHUT_TAVERN -> new PolicyBook.Cost(0, (t - n) * (int) Math.round(snap.extra.getOrDefault("svc.tavern", 0.0)),
                        "the tavern's takings given up, at the last week's rate");
                    case SHUT_SCHOOL -> new PolicyBook.Cost(0, 0, "no coin: the teacher is paid as before");
                })
                .enact((level, v, val, by) -> policy(level, v.id(), pol.key, val == 1, by, false)));
        }
    }
    /** A coin of upkeep mends this many building-days of wear. */
    static final int WEAR_PER_COIN = 4;
    /** Sick pay: this share of a day's wage, a day laid up. */
    static final double SICK_SHARE = 0.5;
    /** A step on the budget's sliders, as a share of need. */
    static final double STEP = 0.1;

    // ------------------------------------------------------------------ the books

    static CompoundTag book(UUID village) {
        return Civics.sub(Civics.town(village), "services");
    }

    static void changed() {
        Civics.changed();
    }

    static int[] ints(CompoundTag t, String key) {
        int[] a = t.getIntArray(key);
        return a.length == N ? a : new int[N];
    }

    /** Is the appropriation set (or still each department's need)? */
    public static boolean set(UUID village) {
        return book(village).getIntArray("set").length == N;
    }

    /** This week's appropriation for a department, coins a week: as voted, else its need. */
    public static int voted(UUID village, Dept d) {
        CompoundTag b = book(village);
        int[] s = b.getIntArray("set");
        return s.length == N ? s[d.ordinal()] : need(village, d);
    }

    public static int need(UUID village, Dept d) {
        return ints(book(village), "need")[d.ordinal()];
    }

    /** The department's service level, 0 to 1.25 (1 before it has been reckoned). */
    public static double level(@Nullable UUID village, Dept d) {
        if (village == null) return 1.0;
        Double t = LEVEL_FOR_TESTS.get(village.toString() + d.ordinal());
        if (t != null) return t;
        CompoundTag b = book(village);
        int[] l = b.getIntArray("lvl");
        return l.length == N ? l[d.ordinal()] / 1000.0 : 1.0;
    }

    private static final java.util.Map<String, Double> LEVEL_FOR_TESTS = new java.util.concurrent.ConcurrentHashMap<>();

    /** Tests: a department held at this level (null lets it be). */
    public static void levelForTests(UUID village, Dept d, @Nullable Double lvl) {
        if (lvl == null) LEVEL_FOR_TESTS.remove(village.toString() + d.ordinal());
        else LEVEL_FOR_TESTS.put(village.toString() + d.ordinal(), lvl);
    }

    public static void resetForTests() {
        LEVEL_FOR_TESTS.clear();
    }

    /** The last eight mornings' levels (thousandths, oldest first). */
    static int[] history(UUID village, Dept d) {
        int[] h = book(village).getIntArray("h" + d.ordinal());
        return h.length == 0 ? new int[0] : h;
    }

    /** Rising (1), falling (-1) or steady (0) over the last week. */
    public static int trend(UUID village, Dept d) {
        return ServicesMath.trend(history(village, d));
    }

    /** What the department spent, by day (the last seven mornings): its posts' wages and its own spending. */
    public static int spentWeek(UUID village, Dept d) {
        int[] w = book(village).getIntArray("sp" + d.ordinal());
        int n = 0;
        for (int x : w) n += x;
        return n;
    }

    /** [glue5] Of what it spent the last seven mornings, its posts' wages (paid on payday with every town hand's; the relief's
     *  own rate for the out of work, LabourMarket), and its own spending out of the treasury the same mornings. */
    public static int postsWeek(UUID village, Dept d) {
        return rolled(village, "posts" + d.ordinal());
    }

    public static int ownWeek(UUID village, Dept d) {
        return rolled(village, "own" + d.ordinal());
    }

    /** [glue5] The services' share of what the treasury's spending book (TownBudget.spent7) holds, coins: the relief paid,
     *  its rate and its own coin, both booked there as they went out (and nothing else of the services). */
    public static int bookedWeek(UUID village) {
        return MarketMaker.live(village) ? spentWeek(village, Dept.RELIEF) : 0;
    }

    static void spentToday(UUID village, Dept d, long day, int coins) {
        CompoundTag b = book(village);
        int[] w = b.getIntArray("sp" + d.ordinal());
        if (w.length != 7) w = new int[7];
        w[(int) Math.floorMod(day, 7L)] = coins;
        b.putIntArray("sp" + d.ordinal(), w);
    }

    /** A rolling seven-day count kept by day (a policy's actual cost). */
    static void roll(UUID village, String key, long day, int coins) {
        CompoundTag b = book(village);
        int[] w = b.getIntArray(key);
        if (w.length != 7) w = new int[7];
        w[(int) Math.floorMod(day, 7L)] = coins;
        b.putIntArray(key, w);
    }

    static int rolled(UUID village, String key) {
        int n = 0;
        for (int x : book(village).getIntArray(key)) n += x;
        return n;
    }

    // ------------------------------------------------------------------ need, from the town as it is

    /** The average day's wage of a trade's hands in the town, else the living wage. */
    static int tradeWage(UUID village, StationTask t) {
        int n = 0, sum = 0;
        for (AssistantEntity a : Villages.folkOf(village)) {
            if (a instanceof VillageFolkEntity f && !f.isBaby() && f.stationTask() == t) { sum += Market.wage(f); n++; }
        }
        if (n > 0) return Math.max(1, Math.round(sum / (float) n));
        return Math.max(1, LabourMarket.livingWage(village));
    }

    static int count(UUID village, StationTask t) {
        int n = 0;
        for (AssistantEntity a : Villages.folkOf(village)) if (a instanceof VillageFolkEntity f && !f.isBaby() && f.stationTask() == t) n++;
        return n;
    }

    /** The guards the town's size and the times want, before what is paid for (Villages' share). */
    static int guardsWanted(UUID village) {
        if (!Villages.wants(village, StationTask.GUARD)) return 0;
        int have = count(village, StationTask.GUARD);
        return Math.max(1, (int) Math.round(have - Villages.share(village, StationTask.GUARD)));
    }

    static int pupils(UUID village, long day) {
        int n = 0;
        for (AssistantEntity a : Villages.folkOf(village)) if (a instanceof VillageFolkEntity c && c.isBaby() && School.schoolAge(c, day)) n++;
        return n;
    }

    static int lampPosts(UUID village) {
        return Math.max(Lamplighter.postsKnown(village), Villages.headcount(village) / 3);
    }

    static int buildings(UUID village) {
        return Ledger.buildings(village).size();
    }

    static int wear(UUID village) {
        return book(village).getInt("wear");
    }

    /** Buildings waiting on repairs (a week's wear each), and those so far behind they are in disrepair. */
    public static int repairQueue(UUID village) {
        return (int) Math.ceil(wear(village) / 7.0);
    }

    /** The out of work and the poor a means test would help. */
    static int[] needy(UUID village) {
        int living = Math.max(1, LabourMarket.livingWage(village)), out = 0, poor = 0;
        for (VillageFolkEntity f : Civics.grown(village)) {
            if (f.isElder()) continue;
            boolean means = f.purse() + Bank.balance(f) < LabourMarket.RELIEF_MEANS_DAYS * living;
            if (LabourMarket.outOfWork(f) && means) out++;
            else if (means && f.purse() < living * 2) poor++;
        }
        return new int[]{ out, poor };
    }

    /** Each department's need this morning, coins a week. */
    static int[] needs(ServerLevel level, UUID village, long day) {
        int[] n = new int[N];
        int head = Villages.headcount(village);
        // The watch: its guards' pay, and a coin a week for each open case to work.
        int guards = guardsWanted(village);
        n[0] = guards == 0 ? 0 : guards * tradeWage(village, StationTask.GUARD) * 7 + Crime.open(village).size() * 2;
        // Health: its healers' pay, and the remedies for the week's sick.
        int sick = Health.caughtThisWeek(village, day) + Grippe.casesThisWeek(village, day);
        int healers = Healers.ready(village) ? Healers.wantedAt(head) : 0;
        n[1] = healers * tradeWage(village, StationTask.HEAL) * 7 + sick * 2;
        // Schooling: the teacher's five mornings and a coin a pupil (slates, chalk), once there is a schoolhouse and pupils.
        int pupils = pupils(village, day);
        if (School.stands(village) && pupils > 0) {
            VillageFolkEntity t = School.teacher(level, village, false);
            int w = t != null ? Math.max(1, Market.wage(t)) : Math.max(1, LabourMarket.livingWage(village));
            n[2] = w * 5 + pupils;
        }
        // Streets: oil and wicks for the lamps (a coin a night for eight posts), the brooms, a coin a week for each well.
        int wells = 0;
        for (Ledger.Building b : Ledger.buildings(village)) if (b.structure().equals("well") || b.structure().equals("fountain")) wells++;
        n[3] = head < 6 ? 0 : (int) Math.ceil(lampPosts(village) * 7 / 8.0) + Sweepers.wantedAt(village) * tradeWage(village, StationTask.HAUL) * 7 / 2 + wells;
        // Upkeep: a week's wear on every building, and a seventh of the backlog.
        int bs = buildings(village);
        n[4] = bs == 0 ? 0 : (int) Math.ceil((bs * 7 + wear(village) / 7.0) / WEAR_PER_COIN);
        // Relief: half the living wage a day for the out of work, and a coin a day for each poor household's want.
        int[] nd = needy(village);
        int each = Math.max(1, (int) Math.round(LabourMarket.livingWage(village) * LabourMarket.RELIEF_SHARE));
        n[5] = nd[0] * each * 7 + nd[1] * 7 / 2;
        return n;
    }

    // ------------------------------------------------------------------ the effects, as the town's systems ask them

    /** Of so many posts wanted, how many the department's level pays for (Healers, Sweepers): one at least. */
    public static int funded(@Nullable UUID village, Dept d, int wanted) {
        if (village == null) return wanted;
        return ServicesMath.posts(wanted, level(village, d));
    }

    /**
     * [watch89] The guards the town keeps on, of so many wanted: what the purse is voted for, never under the two thirds it takes them on
     * to. The two went by different sums: four taken on in a morning, and one a day let go again "for want of money" as soon as
     * the watch was past what a poor town had voted it.
     */
    static int watchPaid(UUID village, int want) {
        return Math.max(funded(village, Dept.WATCH, want), WatchClears.fallenThisWeek(village) > 0 ? want : (2 * want + 2) / 3);
    }

    /** LabourMarket: a town trade's openings cut to what is paid for (the watch; the healers go by Healers.wanted). */
    public static int cap(UUID village, StationTask t, int have, int open) {
        if (t != StationTask.GUARD || open <= 0) return open;
        if (Raids.underAlarm(village)) return open;                               // the bell rings: nobody counts coin
        int want = guardsWanted(village);
        // [watch86] Never under two thirds of its watch, however poor the town; and the whole of it in a week that a monster or a
        // raider has killed somebody (a town of a hundred and seventy with four guards lost seven to one raid).
        int paid = watchPaid(village, want);
        return Math.max(have == 0 ? 1 : 0, Math.min(open, paid - have));
    }

    /** Roster: the guards stood down today for want of pay (beats not walked). */
    public static int idleGuards(UUID village, int n) {
        double l = level(village, Dept.WATCH);
        if (l >= 0.95 || n <= 1) return 0;
        return Math.min(n - 1, (int) Math.round(n * (1 - l) * 0.6));
    }

    /** Misdeeds: how much likelier a crime is, against the watch, the streets and the relief. */
    public static double crimeFactor(UUID village) {
        return ServicesMath.crimeFactor(level(village, Dept.WATCH), level(village, Dept.STREETS), level(village, Dept.RELIEF));
    }

    /** Health: an illness's length against the health level. */
    public static int illLength(@Nullable UUID village, int ticks) {
        if (village == null) return ticks;
        return Math.max(1, (int) Math.round(ticks * ServicesMath.illLength(level(village, Dept.HEALTH))));
    }

    /** LabourMarket: the relief's share of the living wage, against what is voted. */
    public static double reliefShare(UUID village, double base) {
        return base * Math.min(ServicesMath.MOST, level(village, Dept.RELIEF));
    }

    /** Lamplighter: of so many posts, how many the streets' purse lights tonight. */
    public static int lampsPaid(UUID village, int posts) {
        return lampsAt(posts, level(village, Dept.STREETS));
    }

    /** Of so many lamp posts, how many a streets level lights (the rest dark; a fifth always, the high street's). */
    static int lampsAt(int posts, double l) {
        if (l >= 0.9) return posts;
        return (int) Math.ceil(posts * Math.max(0.2, l / 0.9));
    }

    /**
     * What a department would buy at so many coins a week, once its level had come round to it: the draft's effects in the
     * town, from the same arithmetic the town's systems use. Nought need: nothing to buy.
     */
    public static String buys(UUID village, long day, Dept d, int coins) {
        int need = need(village, d);
        if (need <= 0) return "nothing to buy yet";
        double l = ServicesMath.level(coins, need);
        String s = switch (d) {
            case WATCH -> {
                int want = guardsWanted(village);
                yield ServicesMath.posts(want, l) + " of " + want + " guards paid for; temptation to crime "
                    + hundred(ServicesMath.crimeFactor(l, level(village, Dept.STREETS), level(village, Dept.RELIEF))) + " of the usual";
            }
            case HEALTH -> {
                int want = Healers.ready(village) ? Healers.wantedAt(Villages.headcount(village)) : 0;
                yield (want > 0 ? ServicesMath.posts(want, l) + " of " + want + " healer posts; " : "") + "an illness runs " + hundred(ServicesMath.illLength(l))
                    + " of its length, and the grippe is " + hundred(ServicesMath.spreadFactor(l) / ServicesMath.spreadFactor(1.0)) + " as catching";
            }
            case SCHOOL -> morningsAt(l) + " of five mornings of lessons a week for " + pupils(village, day) + " pupils";
            case STREETS -> {
                int posts = Lamplighter.postsKnown(village), sw = Sweepers.wantedAt(village);
                yield (posts > 0 ? lampsAt(posts, l) + " of " + posts + " lamps lit; " : "") + (sw > 0 ? ServicesMath.posts(sw, l) + " of " + sw + " sweepers; " : "")
                    + "the wells " + (l >= 0.9 ? "kept clean" : "left to silt")
                    + (l >= 1.1 ? "; two tidy crews out" : l >= 0.75 ? "; the tidy crew out" : l >= 0.4 ? "; the tidy crew out now and then"
                        : "; the tidy crew seldom out");   // [tidy6] Tidy.every, Tidy.crews
            }
            case UPKEEP -> {
                int bs = buildings(village), mend = coins * WEAR_PER_COIN, wears = bs * 7, w = wear(village);
                yield mend < wears ? "repairs fall behind by about " + (int) Math.ceil((wears - mend) / 7.0) + " building-weeks of wear a week"
                    : w <= 0 ? "repairs keep up with the wear" : mend == wears ? "repairs keep up, but the backlog stands"
                    : "repairs keep up, and the backlog clears in about " + Math.max(1, (int) Math.ceil(w / (double) (mend - wears))) + " weeks";
            }
            case RELIEF -> "the relief at " + Math.max(1, (int) Math.round(LabourMarket.livingWage(village) * LabourMarket.RELIEF_SHARE * Math.min(ServicesMath.MOST, l)))
                + " a day (" + hundred(Math.min(ServicesMath.MOST, l)) + " of the usual rate)";
        };
        if (coins > need * 1.05) s += "; " + (coins - need) + " a week over need, paid out as bonuses (the thrifty grumble)";
        return s;
    }

    static String hundred(double x) {
        return Math.round(x * 100) + " in the hundred";
    }

    /** Lamplighter: so many posts left dark tonight (the night's key: the day it fell). */
    public static void darkTonight(UUID village, long night, int dark) {
        CompoundTag b = book(village);
        b.putLong("darkNight", night);
        b.putInt("dark", dark);
        if (dark > 0) b.putInt("darkNights", b.getInt("darkNights") + 1);
        changed();
    }

    /** Has tonight's darkness already been reckoned (so the round leaves the dark posts be)? */
    public static boolean darkReckoned(UUID village, long night) {
        CompoundTag b = book(village);
        return b.contains("darkNight") && b.getLong("darkNight") == night;
    }

    /** Lamps left dark last night. */
    public static int darkLamps(UUID village) {
        return book(village).getInt("dark");
    }

    /** No lessons this morning: the school shut by order, or a morning the teacher's purse does not run to. */
    public static boolean noLessons(@Nullable UUID village, long day) {
        if (village == null) return false;
        if (shut(village, "school", day)) return true;
        double l = level(village, Dept.SCHOOL);
        if (l >= 0.95 || need(village, Dept.SCHOOL) <= 0) return false;
        return schoolDayOfWeek(day) >= morningsAt(l);
    }

    /** Why there are no lessons today, in words (the school's books), or "". */
    public static String noLessonsWhy(UUID village, long day) {
        if (shut(village, "school", day)) return "Shut by the " + Government.title(village) + "'s order while the sickness is about.";
        if (noLessons(village, day)) return "No lessons today: the school's purse runs to " + paidMornings(village) + " mornings a week.";
        return "";
    }

    public static int paidMornings(UUID village) {
        return morningsAt(level(village, Dept.SCHOOL));
    }

    /** The teacher's mornings a week a schooling level pays for (one at the least). */
    static int morningsAt(double l) {
        return l >= 0.95 ? 5 : Math.max(1, Math.min(5, (int) Math.round(5 * l)));
    }

    /** Which school day of its week today is (0 the first working day), counting the weekend out. */
    static int schoolDayOfWeek(long day) {
        long start = day - Math.floorMod(day, 7L);
        int k = 0;
        for (long d = start; d < day; d++) if (!Calendar.isWeekend(d)) k++;
        return k;
    }

    /** The tavern shut by order today (Tavern.evening). */
    public static boolean tavernShut(@Nullable UUID village, long day) {
        return village != null && shut(village, "tavern", day);
    }

    static boolean shut(UUID village, String what, long day) {
        CompoundTag b = book(village);
        return b.getBoolean("shut." + what);
    }

    /** Does the town pay sick pay? */
    public static boolean sickPay(@Nullable UUID village) {
        return village != null && book(village).getBoolean("sickpay");
    }

    /** Health: a folk with an illness stays in bed (its sick pay coming), rather than at its work. */
    public static boolean staysHome(VillageFolkEntity f) {
        return sickPay(f.ownerId()) && !f.isBaby() && f.stationTask() != StationTask.NONE;
    }

    /** Contentment: the services as the town feels them. */
    public static int contentment(UUID village, List<String> good, List<String> bad) {
        if (!book(village).contains("lvl")) return 0;
        double[] lv = new double[N];
        boolean[] needed = new boolean[N];
        int starved = 0;
        for (Dept d : Dept.values()) {
            lv[d.ordinal()] = level(village, d);
            needed[d.ordinal()] = need(village, d) > 0;
            if (needed[d.ordinal()] && lv[d.ordinal()] < 0.6) starved++;
        }
        int pts = ServicesMath.contentPoints(lv, needed);                   // [glue5] the same sum the treasurer's model reckons
        if (pts < 0) bad.add(starved == 1 ? "a service starved of coin" : starved + " services starved of coin");
        else if (pts > 0) good.add("the town's services well kept");
        if (darkLamps(village) > 0) { pts -= 1; bad.add("dark streets of a night"); }
        int dis = disrepair(village);
        if (dis > 0) { pts -= Math.min(3, dis); bad.add(dis == 1 ? "a building in disrepair" : dis + " buildings in disrepair"); }
        if (overVoted(village) >= 1.2) { pts -= 1; bad.add("paying for more than the town uses"); }
        return pts;
    }

    /** Buildings so far behind on repairs they are in disrepair: a fortnight of wear and more over the whole town. */
    public static int disrepair(UUID village) {
        int bs = Math.max(1, buildings(village));
        return Math.min(bs, Math.max(0, wear(village) - bs * 7) / 14);
    }

    /** The budget against what is needed, all told (1 is just right). */
    public static double overVoted(UUID village) {
        int v = 0, n = 0;
        for (Dept d : Dept.values()) { v += voted(village, d); n += need(village, d); }
        return n <= 0 ? 1 : v / (double) n;
    }

    /** MindPolicy: how the budget fits the town's mind ("a martial town starved of its watch"). */
    static void mindFactors(List<MindPolicy.Factor> out, UUID village) {
        if (!book(village).contains("lvl")) return;
        for (Dept d : Dept.values()) {
            if (d.axis == null || need(village, d) <= 0) continue;
            double l = level(village, d);
            if (l < 0.75) MindPolicy.lever(out, village, d.axis, -(0.75 - l) * 2, 5, d.words + " starved of coin", false);
            else if (l >= 1.05) MindPolicy.lever(out, village, d.axis, Math.min(1, (l - 1) * 4), 4, d.words + " well paid for", false);
        }
        int dis = disrepair(village);
        if (dis >= 2) MindPolicy.plain(out, -Math.min(4, dis), dis + " buildings let fall into disrepair", false);
    }

    // ------------------------------------------------------------------ the morning: need, spending, levels

    /** Recipients of a department's own spending, and its posts (whose wages count against it). */
    static List<VillageFolkEntity> posts(ServerLevel level, UUID village, Dept d) {
        List<VillageFolkEntity> out = new ArrayList<>();
        switch (d) {
            case WATCH -> out.addAll(Patrols.watch(village));
            case HEALTH -> out.addAll(Healers.healers(village));
            case SCHOOL -> { VillageFolkEntity t = School.teacher(level, village, false); if (t != null) out.add(t); }
            case STREETS -> {
                for (AssistantEntity a : Villages.folkOf(village)) if (a instanceof VillageFolkEntity f && Sweepers.appointed(f)) out.add(f);
            }
            default -> { }
        }
        return out;
    }

    /** Who a department's own spending goes to. */
    static List<VillageFolkEntity> payees(ServerLevel level, UUID village, Dept d) {
        List<VillageFolkEntity> out = new ArrayList<>(posts(level, village, d));
        if (!out.isEmpty() || d == Dept.RELIEF) {
            if (d == Dept.RELIEF) {
                int living = Math.max(1, LabourMarket.livingWage(village));
                for (VillageFolkEntity f : Civics.grown(village)) {
                    if (!f.isElder() && f.purse() + Bank.balance(f) < LabourMarket.RELIEF_MEANS_DAYS * living) out.add(f);
                }
                out.sort((x, y) -> Integer.compare(x.purse(), y.purse()));
            }
            return out;
        }
        // The streets and the upkeep with no post of their own: the town's hands at its works (the haulers, the idle).
        for (VillageFolkEntity f : Civics.grown(village)) {
            if (f.stationTask() == StationTask.HAUL || f.stationTask() == StationTask.NONE) out.add(f);
        }
        if (out.isEmpty()) out.addAll(Civics.grown(village));
        return out;
    }

    /**
     * Once a morning, after payday (Market.morning): need reckoned; each department's day paid (its posts' wages already out
     * of the treasury, its own spending now, pro rata if the treasury is short); the wear mended; the levels moved; the
     * policies paid; what came of it written down.
     */
    public static void morning(ServerLevel level, Villages.Village v, long day) {
        UUID id = v.id();
        CompoundTag b = book(id);
        if (b.getLong("morning") == day + 1) return;
        b.putLong("morning", day + 1);
        if (Villages.headcount(id) < 3) return;
        int[] need = needs(level, id, day);
        b.putIntArray("need", need);
        int[] lvl = b.getIntArray("lvl");
        if (lvl.length != N) { lvl = new int[N]; Arrays.fill(lvl, 1000); }
        // What each department's posts were paid this morning, and what is left of its day to spend.
        int[] postsPaid = new int[N], due = new int[N];
        int dueAll = 0;
        for (Dept d : Dept.values()) {
            int i = d.ordinal();
            int week = voted(id, d);
            int today = (int) (week * (day + 1) / 7 - week * day / 7);       // a week's coin spread over its days, whole
            int wages = 0;
            for (VillageFolkEntity f : posts(level, id, d)) wages += Market.paidOn(f.getUUID(), day);
            if (d == Dept.RELIEF) wages += (int) (LabourBook.town(id).reliefToday / 100L);
            postsPaid[i] = wages;
            due[i] = Math.max(0, today - wages);
            dueAll += due[i];
        }
        int coins = Ledger.coins(id);
        double frac = dueAll <= 0 ? 1.0 : Math.min(1.0, coins / (double) dueAll);
        // [eras] No coin (or the plan): the departments are fed and kitted out of the common stores, not paid; as well as the
        // stores run to (thin while the town is hungry), and the upkeep mended with the stores' own stone and timber.
        boolean inKind = EconomyEra.inKind(id);
        if (inKind) frac = Market.hungry(id) ? 0.6 : 1.0;
        b.putBoolean("short", frac < 1.0);
        int paidAll = 0;
        List<String> log = new ArrayList<>();
        for (Dept d : Dept.values()) {
            int i = d.ordinal();
            int pay = (int) Math.floor(due[i] * frac);
            int paid = pay <= 0 ? 0 : !inKind ? payOut(level, v, d, pay, need[i]) : d == Dept.UPKEEP ? Provisions.mending(level, v, pay) : 0;
            paidAll += paid;
            spentToday(id, d, day, postsPaid[i] + paid);
            roll(id, "own" + i, day, paid);                                 // [glue5] the two halves, for the treasury's accounts
            roll(id, "posts" + i, day, postsPaid[i]);
            if (d == Dept.UPKEEP) mend(id, paid, log);
            // The level bought: what was voted, as far as the treasury could pay it, against what is needed.
            double target = ServicesMath.level(voted(id, d) * (due[i] > 0 ? frac : 1.0), need[i]);
            double now = ServicesMath.drift(lvl[i] / 1000.0, target);
            lvl[i] = (int) Math.round(now * 1000);
            int[] h = b.getIntArray("h" + i);
            int[] h2 = Arrays.copyOfRange(h, Math.max(0, h.length - 7), h.length);
            int[] nh = Arrays.copyOf(h2, h2.length + 1);
            nh[h2.length] = Math.max(1, lvl[i]);
            b.putIntArray("h" + i, nh);
        }
        b.putIntArray("lvl", lvl);
        int sick = inKind ? 0 : sickPayDay(level, v, day);
        paidAll += sick;
        if (!inKind) tavernTakings(id, day);
        newCases(id, day);
        // The treasury's day, for what the town can afford: the coin as it stands after the morning, and what went out.
        ListTag hist = Civics.list(b, "coins");
        CompoundTag e = new CompoundTag();
        e.putLong("d", day);
        e.putInt("c", Ledger.coins(id));
        e.putInt("s", paidAll);
        hist.add(e);
        while (hist.size() > 8) hist.remove(0);
        outcomes(level, v, day, frac, log);
        if (!inKind) layOffUnpaid(level, v, day);                          // [eras] nobody is on a wage to be laid off for want of one
        changed();
    }

    /** A department's own spending today, out of the treasury into real purses (or the public fund). Returns the coin. */
    static int payOut(ServerLevel level, Villages.Village v, Dept d, int coins, int need) {
        UUID id = v.id();
        if (d == Dept.UPKEEP && PublicFund.open(id)) {
            int got = Ledger.takeCoins(id, coins);
            if (got > 0) PublicFund.give(level, v, "the town's upkeep", got);
            return got;
        }
        List<VillageFolkEntity> to = payees(level, id, d);
        if (d == Dept.RELIEF && to.size() > 6) to = to.subList(0, 6);
        if (to.isEmpty()) return 0;                                         // nobody to pay: the coin stays in the treasury
        int got = Ledger.takeCoins(id, coins);
        for (int k = 0; k < got; k++) to.get(k % to.size()).earn(1);
        if (d == Dept.RELIEF && got > 0) TownBudget.spent(id, Accounts.Dept.RELIEF, got * 100L, 0);
        return got;
    }

    /** The day's wear on every building, and what the upkeep's coin mended of it. */
    static void mend(UUID village, int coins, List<String> log) {
        CompoundTag b = book(village);
        int bs = buildings(village);
        int was = b.getInt("wear");
        int now = Math.max(0, was + bs - coins * WEAR_PER_COIN);
        b.putInt("wear", Math.min(now, bs * 60));
        int q = repairQueue(village);
        if (q > bs && bs > 0) log.add("Upkeep: " + Math.min(bs, q / 2) + " buildings waiting on repairs");
    }

    // ------------------------------------------------------------------ sick pay

    /** Half a day's wage for a folk with a trade, laid up ill. */
    static int allowance(VillageFolkEntity f) {
        return Math.max(1, (int) Math.round(Market.wage(f) * SICK_SHARE));
    }

    static List<VillageFolkEntity> sickWorkers(UUID village) {
        List<VillageFolkEntity> out = new ArrayList<>();
        for (VillageFolkEntity f : Civics.grown(village)) if (f.stationTask() != StationTask.NONE && f.health() != null && f.health().ill()) out.add(f);
        return out;
    }

    /** The morning's sick pay, out of the treasury, to every folk with a trade laid up ill. Returns the coin. */
    static int sickPayDay(ServerLevel level, Villages.Village v, long day) {
        UUID id = v.id();
        int paid = 0;
        if (sickPay(id)) {
            for (VillageFolkEntity f : sickWorkers(id)) {
                int got = Ledger.takeCoins(id, allowance(f));
                if (got <= 0) break;
                f.earn(got);
                paid += got;
                if (level.getRandom().nextInt(4) == 0) f.brain("drew " + got + " of sick pay");
            }
        }
        roll(id, "act.sickpay", day, paid);
        return paid;
    }

    /** New illnesses yesterday (colds and the grippe), kept by day for the estimates. */
    static void newCases(UUID village, long day) {
        int n = 0;
        for (VillageFolkEntity f : Civics.grown(village)) if (f.health() != null && f.health().caughtDay == day - 1) n++;
        roll(village, "cases", day, n);
    }

    /** The tavern's takings yesterday (its own count, day on day), for what shutting it would lose. */
    static void tavernTakings(UUID village, long day) {
        CompoundTag b = book(village);
        int now = Tavern.count(village, "tavern.takings");
        int was = b.contains("tav.at") ? b.getInt("tav.at") : now;
        b.putInt("tav.at", now);
        roll(village, "tav", day, Math.max(0, now - was));
    }

    /**
     * The estimate of sick pay's weekly cost: the folk with a trade ill now, for the days left of it; and the week's new
     * cases at the rate of the last seven days (a winter with the sickness not yet come, a fifth of the town for three days
     * each, as a seasoned clerk would put by), each at half its day's wage.
     */
    public static int sickPayEstimate(ServerLevel level, UUID village) {
        long day = Civics.day(level);
        double days = 0;
        int wageSum = 0, hands = 0;
        for (VillageFolkEntity f : Civics.grown(village)) {
            if (f.stationTask() == StationTask.NONE) continue;
            hands++;
            wageSum += allowance(f);
            if (f.health() != null && f.health().ill()) days += Math.min(7, Math.max(1, f.health().coldLeft() / 24000.0));
        }
        if (hands == 0) return 0;
        double each = wageSum / (double) hands;
        double rate = rolled(village, "cases") / 7.0;                          // new cases a day, lately
        days += rate * 7 * 2.0;                                                 // two days laid up, the usual run of it
        if (Seasons.season(village, day) == Seasons.Season.WINTER && !Grippe.active(village) && Grippe.outbreaksThisYear(village, day) == 0) {
            days += hands * 0.2 * 3 * 0.5;
        }
        return (int) Math.round(days * each);
    }

    /** Sick pay's cost today at the most: the sick now, each at its allowance (the tests' check on the estimate). */
    public static int sickPayToday(UUID village) {
        int n = 0;
        for (VillageFolkEntity f : sickWorkers(village)) n += allowance(f);
        return n;
    }

    /** What shutting the tavern loses the treasury a week: its takings, at the last week's rate. */
    public static int tavernEstimate(UUID village) {
        return Tavern.of(village) == null ? 0 : rolled(village, "tav");
    }

    // ------------------------------------------------------------------ the budget: the treasury's week

    /** What the treasury takes in a day, net of payday, as the last mornings show it (and what the services spent). */
    public static int dailyIn(UUID village) {
        ListTag h = Civics.list(book(village), "coins");
        if (h.size() < 2) return 0;
        int first = h.getCompound(0).getInt("c"), last = h.getCompound(h.size() - 1).getInt("c"), spent = 0;
        for (int i = 1; i < h.size(); i++) spent += h.getCompound(i).getInt("s");
        return (last - first + spent) / Math.max(1, h.size() - 1);
    }

    /** Are a few mornings of the treasury's books kept, so what comes in is known? */
    public static boolean inKnown(UUID village) {
        return Civics.list(book(village), "coins").size() >= 2;
    }

    /**
     * The week as voted: {in after wages, the services, sick pay, balance}. Before a few mornings' books are kept, what
     * comes in is taken as a quarter of what the treasury holds over a fortnight's wages (what it could spare).
     */
    public static int[] week(UUID village, int[] voted) {
        int in = inKnown(village) ? dailyIn(village) * 7 : Math.max(0, Ledger.coins(village) - Market.wageBill(village) * 14) / 4, out = 0;
        for (int x : voted) out += x;
        int sick = rolled(village, "act.sickpay");
        return new int[]{ in, out, sick, in - out - sick };
    }

    /** "would need 3 more in the hundred on the wage share, or run 40 a week short", for a weekly shortfall. */
    public static String taxLine(UUID village, int shortWeek) {
        if (shortWeek <= 0) return "within what the treasury takes in";
        int wages = Math.max(1, Market.wageBill(village) * 7);
        int pts = ServicesMath.taxPoints(shortWeek, wages);
        return "would need " + pts + " more in the hundred on the wage share, or run " + shortWeek + " a week short of what comes in";
    }

    /** The weekly budget all told, by department, as voted. */
    public static int[] votedAll(UUID village) {
        int[] v = new int[N];
        for (Dept d : Dept.values()) v[d.ordinal()] = voted(village, d);
        return v;
    }

    /** The player's draft (as voted, till changed). */
    public static int[] draft(UUID village) {
        int[] d = book(village).getIntArray("draft");
        return d.length == N ? d : votedAll(village);
    }

    /** A step up or down on a department's draft: a tenth of its need (a coin at least). */
    public static String nudge(UUID village, Dept d, int by) {
        int[] dr = draft(village);
        int step = Math.max(1, (int) Math.round(Math.max(need(village, d), 7) * STEP));
        dr[d.ordinal()] = Math.max(0, dr[d.ordinal()] + by * step);
        book(village).putIntArray("draft", dr);
        changed();
        return "";
    }

    /** The draft set as the week's budget (the leader's, the council's or a test's), and written into the books. */
    public static void enact(UUID village, int[] voted, String by, long day) {
        CompoundTag b = book(village);
        b.putIntArray("set", voted);
        b.remove("draft");
        b.putString("by", by);
        b.putLong("on", day);
        int[] est = new int[N];
        System.arraycopy(voted, 0, est, 0, N);
        b.putIntArray("est", est);
        changed();
    }

    /** The player who leads sets the week's budget from the draft (the budget duty done). */
    public static String setBudget(ServerLevel level, ServerPlayer p, Villages.Village v) {
        UUID id = v.id();
        int[] d = draft(id);
        int[] r = week(id, d);
        enact(id, d, DutyBook.leaderName(id), Civics.day(level));
        int all = 0;
        for (int x : d) all += x;
        long w = Duties.week(Civics.day(level));
        boolean first = !Duties.DONE.equals(Duties.state(id, w, Duties.Duty.BUDGET));
        if (r[3] < 0) {
            DutyBook.approval(level, id, -2, "a budget in deficit");
            for (VillageFolkEntity f : Civics.grown(id)) if (Values.top(f) == Values.Value.WEALTH) DutyBook.feel(level, id, f.getUUID(), -2);
            int said = 0;
            for (VillageFolkEntity f : Council.members(id)) if (said++ < 1) DutyBook.say(level, f, DutyLines.Kind.DEFICIT, id, "");
        }
        councilTakesIt(level, id, d);
        if (first) Duties.done(level, id, Duties.Duty.BUDGET, r[3] < 0 ? 0 : 2, 1, "set: " + all + " a week on the services"
            + (r[3] < 0 ? "; in deficit by " + (-r[3]) : "; balanced"));
        changed();
        return "The week's budget: " + all + " a week on the town's services. " + (r[3] < 0 ? "It runs " + (-r[3]) + " short of what comes in ("
            + taxLine(id, -r[3]) + ")." : "It balances, with " + r[3] + " to spare.");
    }

    /** How a councillor's party takes a budget: above 0.15 pleased, below -0.15 put out, by its lines against the needs. */
    static double councilScore(@Nullable Factions.Party party, UUID village, int[] voted) {
        if (party == null) return 0;
        double score = 0;
        for (Dept d : Dept.values()) {
            int need = Math.max(1, need(village, d));
            score += Factions.servicesLean(party, d) * (voted[d.ordinal()] / (double) need - 1);
        }
        return score;
    }

    /** The councillors a budget would please and put out: {pleased, put out}. */
    public static int[] councilView(UUID village, int[] voted) {
        int pleased = 0, put = 0;
        for (VillageFolkEntity f : Council.members(village)) {
            double score = councilScore(Factions.partyOf(f), village, voted);
            if (score > 0.15) pleased++;
            else if (score < -0.15) put++;
        }
        return new int[]{ pleased, put };
    }

    /** What setting a budget would do to a player leader's standing: a deficit costs two, the council's liking one either way. */
    public static int budgetApproval(UUID village, int[] voted) {
        int[] c = councilView(village, voted);
        return (week(village, voted)[3] < 0 ? -2 : 0) + Integer.signum(c[0] - c[1]);
    }

    /** The council's parties take the leader's budget as their lines have it: approval up or down a point or two. */
    static void councilTakesIt(ServerLevel level, UUID village, int[] voted) {
        for (VillageFolkEntity f : Council.members(village)) {
            double score = councilScore(Factions.partyOf(f), village, voted);
            if (score > 0.15) DutyBook.feel(level, village, f.getUUID(), 2);
            else if (score < -0.15) DutyBook.feel(level, village, f.getUUID(), -2);
        }
        int[] c = councilView(village, voted);
        if (c[0] > c[1]) DutyBook.approval(level, village, 1, "the council liked the budget");
        else if (c[1] > c[0]) DutyBook.approval(level, village, -1, "the council grumbled at the budget");
    }

    // ------------------------------------------------------------------ the council's vote (folk-led towns)

    /** What the treasury can bear a week: what comes in, and a quarter of what it holds over a fortnight's wages. */
    static int bearable(UUID village) {
        int in = dailyIn(village) * 7;
        int reserve = Market.wageBill(village) * 14;
        return Math.max(0, in + Math.max(0, Ledger.coins(village) - reserve) / 4);
    }

    /** A councillor's multiplier on a department's need: its party's line and the town's mind. */
    static double wish(@Nullable Factions.Party party, UUID village, Dept d) {
        double m = 1.0;
        if (party != null) m += 0.1 * Factions.servicesLean(party, d);
        if (d.axis != null) m += 0.1 * TownMind.lean(village, d.axis) / 100.0;
        return Math.max(0.5, Math.min(1.4, m));
    }

    /**
     * The council (or the leader, in a town without one) votes the week's appropriations: each department at the middle of
     * what its members would give it, their parties' lines and the town's mind deciding, cut to what the treasury can
     * bear. Then the leader weighs sick pay. Returns what was decided, in words, and fills {@code lines} for the meeting.
     */
    public static String vote(ServerLevel level, Villages.Village v, long day, String how, @Nullable List<String> lines) {
        UUID id = v.id();
        if (DutyBook.playerLed(id)) return "";
        List<VillageFolkEntity> members = Council.members(id);
        int[] need = ints(book(id), "need");
        int[] out = new int[N];
        int total = 0;
        for (Dept d : Dept.values()) {
            List<Double> wishes = new ArrayList<>();
            for (VillageFolkEntity f : members) wishes.add(wish(Government.of(id) == Government.Form.DEMOCRACY ? Factions.partyOf(f) : null, id, d));
            if (wishes.isEmpty()) wishes.add(Math.max(0.5, Math.min(1.4, wish(null, id, d) + leaderWish(id, d))));
            Collections.sort(wishes);
            double m = wishes.get(wishes.size() / 2);
            out[d.ordinal()] = (int) Math.round(need[d.ordinal()] * m);
            total += out[d.ordinal()];
        }
        int bear = bearable(id);
        boolean cut = false;
        if (book(id).getList("coins", Tag.TAG_COMPOUND).size() >= 3 && total > bear && total > 0) {
            double s = Math.max(0.6, bear / (double) total);
            for (int i = 0; i < N; i++) out[i] = (int) Math.round(out[i] * s);
            cut = true;
        }
        enact(id, out, how, day);
        int all = 0;
        for (int x : out) all += x;
        String partyLine = "";
        if (Government.of(id) == Government.Form.DEMOCRACY && !members.isEmpty()) {
            java.util.Map<Factions.Party, Integer> seats = new java.util.EnumMap<>(Factions.Party.class);
            for (VillageFolkEntity f : members) seats.merge(Factions.partyOf(f), 1, Integer::sum);
            Factions.Party big = Collections.max(seats.entrySet(), java.util.Map.Entry.comparingByValue()).getKey();
            Dept fav = Dept.WATCH;
            for (Dept d : Dept.values()) if (Factions.servicesLean(big, d) > Factions.servicesLean(big, fav)) fav = d;
            partyLine = "; " + big.words + " carried " + fav.words + " up";
        }
        String said = MayorDesk.capital(how) + " voted " + all + " a week for the town's services" + partyLine + (cut ? ", cut to what the treasury bears" : "");
        if (lines != null) {
            lines.add("On the services: " + all + " a week, against a need of " + Arrays.stream(need).sum() + (cut ? "; cut to what the treasury bears." : "."));
            int spoke = 0;
            for (VillageFolkEntity f : members) {
                if (spoke >= 2) break;
                Factions.Party p = Factions.partyOf(f);
                Dept fav = Dept.WATCH;
                for (Dept d : Dept.values()) if (Factions.servicesLean(p, d) > Factions.servicesLean(p, fav)) fav = d;
                lines.add(f.displayNameCap() + ": " + Lines.pick(level.getRandom(), Lines.COUNCIL, fav.words));
                spoke++;
            }
        }
        leaderPolicies(level, v, day);
        Villages.tell(id, day, said);
        return said + ".";
    }

    /** A folk-led town's leader weighs sick pay and the closures: by the town's mind, its parties and its treasury. */
    static void leaderPolicies(ServerLevel level, Villages.Village v, long day) {
        UUID id = v.id();
        if (DutyBook.playerLed(id)) return;
        int cost = sickPayEstimate(level, id), bear = Math.max(1, bearable(id));
        double score = TownMind.lean(id, Ethos.Axis.RANK) / 100.0;
        int kind = 0, mean = 0;
        for (VillageFolkEntity f : Council.members(id)) {
            Factions.Party p = Factions.partyOf(f);
            if (p == Factions.Party.HEARTH || p == Factions.Party.GREENWOOD) kind++;
            if (p == Factions.Party.LEDGER) mean++;
        }
        score += 0.15 * (kind - mean);
        score += cost <= bear / 10 ? 0.3 : cost >= bear / 3 ? -0.6 : -0.1;
        score += leaderOpenHanded(id);                                      // and the leader's own nature
        boolean want = score > 0.2;
        if (want != sickPay(id)) policy(level, id, "sickpay", want, DutyBook.styled(id));
        // The closures: while the sickness is about and a fifth of the town is down with it; open again when it is gone.
        double wary = leaderWary(id);
        boolean bad = Grippe.active(id) && Grippe.sickShare(id) >= 0.15 - wary;
        if (bad != shut(id, "school", day) && School.stands(id)) policy(level, id, "school", bad, DutyBook.styled(id));
        boolean devout = TownMind.lean(id, Ethos.Axis.FAITH) > 20;
        boolean tav = Grippe.active(id) && (Grippe.sickShare(id) >= 0.25 || devout && bad);
        if (tav != shut(id, "tavern", day) && Tavern.of(id) != null) policy(level, id, "tavern", tav, DutyBook.styled(id));
    }

    /** The folk who leads a folk-led town (its elder), if it is about. */
    @Nullable
    static VillageFolkEntity leaderFolk(UUID village) {
        UUID e = Villages.elder(village);
        if (e == null) return null;
        for (AssistantEntity a : Villages.folkOf(village)) if (a instanceof VillageFolkEntity f && f.getUUID().equals(e)) return f;
        return null;
    }

    /**
     * How open-handed the leader is with the town's coin, by its nature: what it cares for most (the homes, the larder and
     * safety soften it; good wages and trade, and the old ways, harden it) and its marks (thrifty and shrewd against;
     * spendthrift and well liked for). About -0.6 to 0.5; nought for no leader.
     */
    static double leaderOpenHanded(UUID village) {
        VillageFolkEntity f = leaderFolk(village);
        if (f == null || !f.persona().rolled()) return 0;
        double x = switch (Values.top(f)) {
            case HOMES, FOOD, SAFETY -> 0.2;
            case WEALTH -> -0.3;
            case TRADITION -> -0.1;
            default -> 0;
        };
        var marks = Temperament.marks(f);
        if (marks.contains(Temperament.Mark.THRIFTY)) x -= 0.3;
        if (marks.contains(Temperament.Mark.SHREWD)) x -= 0.1;
        if (marks.contains(Temperament.Mark.SPENDTHRIFT)) x += 0.2;
        if (marks.contains(Temperament.Mark.WELL_LIKED)) x += 0.1;
        return x;
    }

    /** How soon the leader shuts things for the sickness: a leader for safety or the old ways sooner, a reckless one later. */
    static double leaderWary(UUID village) {
        VillageFolkEntity f = leaderFolk(village);
        if (f == null || !f.persona().rolled()) return 0;
        double x = Values.top(f) == Values.Value.SAFETY ? 0.05 : Values.top(f) == Values.Value.LEISURE ? -0.05 : 0;
        if (Temperament.marks(f).contains(Temperament.Mark.RECKLESS)) x -= 0.05;
        if (Temperament.marks(f).contains(Temperament.Mark.TIMID)) x += 0.05;
        return x;
    }

    /** A leader with no council to vote it: its own care decides which department it gives a little more, or less. */
    static double leaderWish(UUID village, Dept d) {
        VillageFolkEntity f = leaderFolk(village);
        if (f == null || !f.persona().rolled()) return 0;
        Values.Value top = Values.top(f);
        double x = switch (d) {
            case WATCH -> top == Values.Value.SAFETY ? 0.15 : 0;
            case SCHOOL -> top == Values.Value.PROGRESS ? 0.15 : 0;
            case RELIEF -> top == Values.Value.HOMES || top == Values.Value.FOOD ? 0.15 : 0;
            case UPKEEP -> top == Values.Value.TRADITION ? 0.15 : 0;
            case STREETS -> top == Values.Value.WEALTH || top == Values.Value.LEISURE ? 0.1 : 0;
            case HEALTH -> 0;
        };
        return x + (top == Values.Value.WEALTH ? -0.1 : 0) + Math.min(0, leaderOpenHanded(village)) * 0.2;
    }

    /**
     * A policy enacted or repealed: sick pay, the school or the tavern shut. Its estimate at the time is kept so the week's
     * accounts can set what it actually cost beside it. Returns what was done, in words.
     */
    public static String policy(ServerLevel level, UUID village, String what, boolean on, String by) {
        return policy(level, village, what, on, by, true);
    }

    /** [glue5] The same, the chronicle told or not (the book of policies tells it once itself, with the vote). */
    static String policy(ServerLevel level, UUID village, String what, boolean on, String by, boolean tell) {
        CompoundTag b = book(village);
        long day = Civics.day(level);
        Policy pol = Policy.named(what);
        if (pol == null) return "!Which policy?";
        if (pol.on(village) == on) return "!It is so already.";
        int est = pol.estimate(level, village);                             // priced before it is chosen
        b.putBoolean(pol.flag(), on);
        if (on) {
            b.putInt("est." + what, est);
            b.putLong("since." + what, day);
            if (pol == Policy.SICK_PAY) b.putIntArray("act.sickpay", new int[7]);
        }
        String words = switch (what) {
            case "sickpay" -> on ? "sick pay: half a day's wage to anybody laid up" : "an end to sick pay";
            case "school" -> on ? "the school shut while the sickness is about" : "the school open again";
            default -> on ? "the tavern shut while the sickness is about" : "the tavern open again";
        };
        if (tell) Villages.tell(village, day, MayorDesk.capital(by) + " ordered " + words + (on && est > 0 ? " (about " + est + " a week)" : ""));
        log(village, day, "Policy: " + by + " ordered " + words);
        changed();
        return MayorDesk.capital(words) + (on && est > 0 ? ": about " + est + " a week, by the estimate." : ".");
    }

    /** The leader (a player) enacts or repeals a policy from the Services page: the town takes it as its mind has it. */
    public static String leaderPolicy(ServerLevel level, ServerPlayer p, Villages.Village v, String what, boolean on) {
        UUID id = v.id();
        if (!PlayerLeader.leads(id, p.getUUID())) return "!Only the " + Government.title(id) + " orders that.";
        String said = policy(level, id, what, on, DutyBook.leaderName(id));
        if (said.startsWith("!")) return said;
        Policy pol = Policy.named(what);
        int appr = pol.approval(id, on);                                    // as the page showed it before it was chosen
        String why = on ? pol.words : switch (pol) {
            case SICK_PAY -> "sick pay stopped";
            case SHUT_SCHOOL -> "the school opened";
            case SHUT_TAVERN -> "the tavern opened";
        };
        if (pol == Policy.SICK_PAY) why = on ? "sick pay for the laid-up" : why;
        for (VillageFolkEntity f : Council.members(id)) {
            int lean = pol.lean(Factions.partyOf(f));
            if (lean != 0) DutyBook.feel(level, id, f.getUUID(), on == lean > 0 ? 2 : -2);
        }
        if (pol == Policy.SHUT_TAVERN && on) for (VillageFolkEntity f : Civics.grown(id)) if (Habits.regular(f)) DutyBook.feel(level, id, f.getUUID(), -3);
        DutyBook.approval(level, id, appr, why);
        DutyBook.record(level, id, MayorDesk.capital(why), said, appr, DutyBook.leaderName(id), null);
        return said;
    }

    // ------------------------------------------------------------------ what came of it

    static void log(UUID village, long day, String line) {
        ListTag l = Civics.list(book(village), "log");
        CompoundTag e = new CompoundTag();
        e.putLong("d", day);
        e.putString("l", line);
        l.add(e);
        while (l.size() > 24) l.remove(0);
    }

    /** The last fortnight's consequences, newest first. */
    public static List<String> recent(UUID village, long day) {
        List<String> out = new ArrayList<>();
        ListTag l = Civics.list(book(village), "log");
        for (int i = l.size() - 1; i >= 0 && out.size() < 10; i--) {
            CompoundTag e = l.getCompound(i);
            if (day - e.getLong("d") > 14) break;
            out.add("Day " + (e.getLong("d") + 1) + ": " + e.getString("l"));
        }
        return out;
    }

    /** The morning's consequences, written down, and said by those who feel them. */
    static void outcomes(ServerLevel level, Villages.Village v, long day, double frac, List<String> log) {
        UUID id = v.id();
        RandomSource r = level.getRandom();
        if (frac < 1.0) log.add("The treasury paid the services " + Math.round(frac * 100) + " in the hundred of their day");
        int dark = darkLamps(id);
        if (dark > 0 && darkReckoned(id, day - 1)) {
            log.add("Streets: " + dark + " lamps left dark last night");
            List<VillageFolkEntity> g = Civics.grown(id);
            if (!g.isEmpty() && r.nextInt(3) == 0) {
                VillageFolkEntity f = g.get(r.nextInt(g.size()));
                if (!f.isSleeping()) FolkTalk.speak(f, Lines.pick(r, Lines.DARK, ""));
            }
        }
        double w = level(id, Dept.WATCH);
        if (w < 0.8 && need(id, Dept.WATCH) > 0) log.add("Watch: " + funded(id, Dept.WATCH, guardsWanted(id)) + " guards paid for of " + guardsWanted(id) + " wanted");
        if (level(id, Dept.SCHOOL) < 0.95 && need(id, Dept.SCHOOL) > 0) log.add("Schooling: " + paidMornings(id) + " mornings a week paid for");
        if (level(id, Dept.RELIEF) < 0.8 && need(id, Dept.RELIEF) > 0) {
            log.add("Relief: paid at " + Math.round(level(id, Dept.RELIEF) * 100) + " in the hundred");
            List<VillageFolkEntity> poor = payees(level, id, Dept.RELIEF);
            if (!poor.isEmpty() && r.nextInt(3) == 0 && !poor.get(0).isSleeping()) FolkTalk.speak(poor.get(0), Lines.pick(r, Lines.RELIEF_SHORT, ""));
        }
        if (level(id, Dept.HEALTH) < 0.7 && need(id, Dept.HEALTH) > 0) {
            log.add("Health: the sick wait longer for the healer");
            for (VillageFolkEntity f : sickWorkers(id)) { if (r.nextInt(3) == 0 && !f.isSleeping()) FolkTalk.speak(f, Lines.pick(r, Lines.HEALER_LATE, "")); break; }
        }
        for (String s : log) log(id, day, s);
    }

    /** The watch's purse will not stretch to its guards: two mornings over, the newest is let go (never under the bell). */
    static void layOffUnpaid(ServerLevel level, Villages.Village v, long day) {
        UUID id = v.id();
        CompoundTag b = book(id);
        int paid = watchPaid(id, guardsWanted(id));                             // [watch89] (as they are taken on)
        List<VillageFolkEntity> guards = new ArrayList<>(Patrols.watch(id));
        if (guards.size() <= Math.max(1, paid) || Raids.underAlarm(id) || !LabourMarket.live(id)) { b.putInt("overDays", 0); return; }
        int over = b.getInt("overDays") + 1;
        b.putInt("overDays", over);
        if (over < 2) return;
        b.putInt("overDays", 0);
        LabourBook.Town tw = LabourBook.town(id);
        VillageFolkEntity newest = null;
        long since = Long.MIN_VALUE;
        for (VillageFolkEntity g : guards) {
            LabourBook.Contract c = tw.contracts.get(g.getUUID());
            if (c == null || g.isElder() || Inquiry.constable(id) == g) continue;
            if (newest == null || c.since > since) { newest = g; since = c.since; }
        }
        if (newest == null) return;
        LabourMarket.layOff(level, v, tw, newest, LabourMarket.employerFor(StationTask.GUARD), "the watch's purse won't stretch to so many guards", day);
        log(id, day, "Watch: " + newest.displayNameCap() + " let go; the purse won't stretch");
    }

    /** [Gazette] The week's budget in a line, for the paper's civic column. */
    public static String gazette(UUID village) {
        if (!book(village).contains("lvl")) return "";
        List<String> parts = new ArrayList<>();
        for (Dept d : Dept.values()) {
            if (need(village, d) <= 0) continue;
            parts.add(d.words + " " + voted(village, d) + " (" + Math.round(level(village, d) * 100) + "%)");
        }
        String by = book(village).getString("by");
        return "The services this week" + (by.isEmpty() ? "" : ", as " + by + " voted them") + ": " + String.join(", ", parts) + ".";
    }

    // ------------------------------------------------------------------ the tests

    public static void morningForTests(ServerLevel level, Villages.Village v, long day) {
        book(v.id()).remove("morning");
        morning(level, v, day);
    }

    public static void enactForTests(UUID village, Dept d, int coins) {
        int[] s = votedAll(village);
        s[d.ordinal()] = coins;
        enact(village, s, "the tests", 0);
    }

    public static void needForTests(UUID village, Dept d, int coins) {
        int[] n = ints(book(village), "need");
        n[d.ordinal()] = coins;
        book(village).putIntArray("need", n);
    }

    public static void wearForTests(UUID village, int wear) {
        book(village).putInt("wear", wear);
    }

    public static int estimateForTests(UUID village, String what) {
        return book(village).getInt("est." + what);
    }

    public static int actualForTests(UUID village, String what) {
        return rolled(village, "act." + what);
    }

    @Nullable
    public static VillageFolkEntity leaderForTests(UUID village) {
        return leaderFolk(village);
    }

    public static double openHandedForTests(UUID village) {
        return leaderOpenHanded(village);
    }

    public static void leaderPoliciesForTests(ServerLevel level, Villages.Village v) {
        leaderPolicies(level, v, Civics.day(level));
    }

    public static String voteForTests(ServerLevel level, Villages.Village v) {
        return vote(level, v, Civics.day(level), "the council", null);
    }

    // ------------------------------------------------------------------ the lines (six and more of each, the house's dry way)

    static final class Lines {
        static final String[] COUNCIL = {
            "More for %s. We'll be glad of it in a month, if not this week.", "I'd put more into %s; the rest can wait its turn.",
            "%s first. Everything else is cushions.", "Whatever else we cut, not %s. I've said so before and I'm saying it again.",
            "%s has been running on goodwill. Goodwill doesn't buy lamp oil.", "Give %s its due and stop asking it to work miracles.",
            "I'll vote for anything, so long as %s isn't left to beg." };
        static final String[] RELIEF_SHORT = {
            "The relief's thinner this week. So is the soup.", "They've cut the relief. The council eats well, I expect.",
            "Half what it was. I'll make it stretch; I always do.", "Relief day, and not much relief in it.",
            "The relief barely covers bread. Butter is a memory.", "Somebody balanced the books. On us, by the look of it." };
        static final String[] HEALER_LATE = {
            "Waited half a day for the healer. The cough didn't wait.", "The healer's run off its feet. I'm on my own with this.",
            "Nobody's been round with the honey. Budget, I suppose.", "I'd see the healer if there were one to see.",
            "The infirmary's short. I'll lie here and think about taxes.", "Still waiting for somebody to look at this. Still coughing." };
        static final String[] DARK = {
            "Couldn't see my own feet coming home. The lamps were out again.", "Dark as a cellar on the high street last night.",
            "Half the lamps out. Saves oil. Costs ankles.", "Somebody's saving on lamp oil. I walked into a fence.",
            "No lamps on our row. I came home by memory.", "The streets were black. I heard something I didn't like the sound of." };

        static String pick(RandomSource r, String[] from, String arg) {
            String s = from[r.nextInt(from.length)];
            if (!s.contains("%s")) return s;
            String a = arg.isEmpty() ? "it" : arg;
            return s.replace("%s", s.startsWith("%s") ? MayorDesk.capital(a) : a);
        }
    }
}
