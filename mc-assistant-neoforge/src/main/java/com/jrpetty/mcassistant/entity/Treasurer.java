package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * [policylab] The town's treasurer: the folk (or the player) who keeps the accounts and runs the forecasts, appointed by
 * the leader (CivicPosts.TREASURER: a player leader appoints at the Mayor's desk; a folk leader picks the likeliest of its
 * shopkeepers, storekeepers and bankers, or whoever cares most for the town's money).
 *
 * <p><b>The books.</b> Each morning a line of the town's figures (the treasury, its debts, the folk, the buildings, the
 * fires, the unrest, the approval); each tax day the week's accounts (what each tax brought in, what the departments, the
 * wages, the budget lines, the policies and the bonds took out). The Policy Lab draws its charts from them.
 *
 * <p><b>The forecasts, checked.</b> Each tax day the treasurer writes down what it expects of the town as things stand, one
 * week and four ahead (the treasury, the taxes, the folk, the out of work, the prices, the unrest); when the day comes it
 * sets what happened beside what it said. The error each time moves its bias a fifth of the way (PolicyMath.bias), and every
 * forecast after is corrected by it, so the model learns the town; the Lab's Accuracy tab shows the record, and how near.
 *
 * <p><b>Governing.</b> In a town a folk leads, the leader takes its treasurer's advice once a week on the council's day: the
 * best move the model finds for a leader of its mind (PolicyBook.choose), put to the vote as any policy is. A steward minding
 * a player's town while the player is away (five days and more) only mends a deficit or a tax revolt. A player treasurer
 * may send its own advice to its leader from the Lab.
 */
public final class Treasurer {

    private Treasurer() {}

    /** The figures the forecasts are checked on: the treasury, the week's taxes, the folk, the out of work, the prices, the unrest. */
    static final String[] CHECKED = { "treasury", "taxes", "pop", "unemp", "cpi", "unrest" };
    static final int DAYS_KEPT = 60, WEEKS_KEPT = 26;

    static CompoundTag book(UUID village) {
        return CivicLand.sub(Policies.lab(village), "treasurer");
    }

    // ------------------------------------------------------------------ the office

    /** Who keeps the town's accounts, or null. */
    @Nullable
    public static CivicPosts.Holder holder(UUID village) {
        return CivicPosts.holder(village, CivicPosts.Post.TREASURER);
    }

    /** Who keeps the books, by name: the treasurer, else a player leader's steward doubling as one, else nobody (""). */
    public static String name(UUID village) {
        CivicPosts.Holder h = holder(village);
        if (h != null) return h.name();
        VillageFolkEntity st = PlayerLeader.leaderId(village) != null ? PlayerLeader.steward(village) : null;
        return st == null ? "" : st.displayNameCap() + " (the steward)";
    }

    /** May this player work the Policy Lab here (its leader, or its treasurer)? */
    public static boolean mayRun(UUID village, UUID player) {
        return PlayerLeader.leads(village, player) || CivicPosts.holds(village, player, CivicPosts.Post.TREASURER);
    }

    /** May this player enact policies here (its leader only)? */
    public static boolean mayEnact(UUID village, UUID player) {
        return PlayerLeader.leads(village, player);
    }

    /** A folk leader's town with no treasurer: the leader picks one (its shopkeepers, storekeepers, bankers; the money-minded). */
    static void appoint(ServerLevel level, UUID village) {
        if (PlayerLeader.leaderId(village) != null) return;                // a player leader appoints its own at the desk
        CivicPosts.Holder h = holder(village);
        if (h != null) {
            if (h.player()) return;
            VillageFolkEntity f = CivicLand.find(level, h.id());
            if (f != null && f.isAlive() && village.equals(f.ownerId())) return;
            CivicPosts.revoke(level, village, CivicPosts.Post.TREASURER, h.id(), "");
        }
        VillageFolkEntity leader = Orders.elderOf(village);
        VillageFolkEntity best = null;
        double bestScore = -1;
        for (VillageFolkEntity f : CivicLand.grown(village)) {
            if (leader != null && f.getUUID().equals(leader.getUUID())) continue;
            AssistantEntity.StationTask t = f.stationTask();
            double s = f.veteranLevel();
            if (t == AssistantEntity.StationTask.BANK) s += 30;
            if (t == AssistantEntity.StationTask.SHOP || t == AssistantEntity.StationTask.STORE) s += 20;
            if (Values.top(f) == Values.Value.WEALTH) s += 15;
            if (leader != null) s += leader.life().affinity(f.getUUID()) / 10.0;
            if (s > bestScore) { bestScore = s; best = f; }
        }
        if (best == null) return;
        CivicPosts.grant(level, village, CivicPosts.Post.TREASURER, best.getUUID(), best.displayNameCap(), false,
            leader == null ? "chosen by the hall" : "appointed by " + Government.title(village) + " " + leader.displayNameCap());
    }

    // ------------------------------------------------------------------ the morning

    static void morning(ServerLevel level, Villages.Village v, long day) {
        UUID id = v.id();
        CompoundTag bk = book(id);
        if (bk.getLong("day") == day + 1) {
            council(level, v, day);                    // [lag90] (the server went down while the council was still thinking)
            return;
        }
        bk.putLong("day", day + 1);
        appoint(level, id);
        daily(level, v, day);
        if (TaxBook.taxDay(id, day)) {
            weekly(level, v, day);
            check(level, v, day);
            forecastNow(level, v, day);
        }
        council(level, v, day);
        CivicLand.changed();
    }

    /** The council's day: the folk leader's move, on its treasurer's advice; or the steward's, minding a player's town. */
    private static void council(ServerLevel level, Villages.Village v, long day) {
        UUID id = v.id();
        CompoundTag bk = book(id);
        if (Math.floorMod(day, 7L) != TaxBook.COUNCIL_DAY || bk.getLong("decided") == day + 1) return;
        Thinking now = THINKING.get(id);
        if (now != null && now.council) return;
        Thinking t = consider(level, v, day);
        if (t != null) {
            THINKING.put(id, t);
            return;
        }
        bk.putLong("decided", day + 1);
        CivicLand.changed();
    }

    /** A line of the town's figures for the day. */
    static void daily(ServerLevel level, Villages.Village v, long day) {
        UUID id = v.id();
        ListTag days = CivicLand.list(book(id), "days");
        CompoundTag e = new CompoundTag();
        e.putLong("d", day);
        e.putInt("treasury", Ledger.coins(id));
        e.putInt("debt", (int) ((Accounts.debts(id) + TownBonds.outstanding(id)) / 100));
        e.putInt("pop", Villages.headcount(id));
        e.putInt("built", Ledger.buildings(id).size());
        Disasters.Town dt = Disasters.town(id);
        e.putLong("fireDay", dt.lastFireDay);
        e.putInt("unrest", TaxUnrest.level(id));
        e.putInt("content", Contentment.score(id));
        e.putInt("taxes", TaxBook.takenOver(id, day - 1, 1, null));
        e.putInt("spent", (int) (TownBudget.spent7(id) / 700));
        days.add(e);
        while (days.size() > DAYS_KEPT) days.remove(0);
    }

    /** The week's accounts: what came in by kind, what went out by line. */
    static void weekly(ServerLevel level, Villages.Village v, long day) {
        UUID id = v.id();
        ListTag weeks = CivicLand.list(book(id), "weeks");
        CompoundTag w = new CompoundTag();
        w.putLong("d", day);
        CompoundTag in = new CompoundTag(), out = new CompoundTag();
        TreasuryPage.weekBook(id, day, in, out);                               // [glue5] the same book the accounts show
        w.put("in", in);
        w.put("out", out);
        w.putInt("treasury", Ledger.coins(id));
        w.putInt("debt", (int) ((Accounts.debts(id) + TownBonds.outstanding(id)) / 100));
        w.putInt("pop", Villages.headcount(id));
        w.putInt("firms", Enterprise.open(id).size());
        w.putInt("cpi", (int) EconIndex.cpi(id));
        w.putInt("unrest", TaxUnrest.level(id));
        weeks.add(w);
        while (weeks.size() > WEEKS_KEPT) weeks.remove(0);
    }

    // ------------------------------------------------------------------ the forecasts, written down and checked

    /** The as-now forecast written down: each checked figure one week and four ahead. */
    static void forecastNow(ServerLevel level, Villages.Village v, long day) {
        UUID id = v.id();
        TownModel.Snapshot s = TownSnapshot.take(level, v);
        TownModel.Forecast f = TownModel.forecast(s, s.now, 4, 6, day);
        ListTag fc = CivicLand.list(book(id), "fc");
        for (int h : new int[]{ 1, 4 }) {
            CompoundTag e = new CompoundTag();
            e.putLong("made", day);
            e.putLong("due", day + 7L * h);
            e.putInt("h", h);
            for (String m : CHECKED) e.putDouble(m, corrected(id, m, f.mid(m, h), h));
            fc.add(e);
        }
        while (fc.size() > 24) fc.remove(0);
    }

    /** A forecast's figure corrected by the bias the checks have found (per week ahead). */
    public static double corrected(UUID village, String metric, double raw, int weeksAhead) {
        return raw + bias(village, metric) * weeksAhead;
    }

    public static double bias(UUID village, String metric) {
        return CivicLand.sub(book(village), "bias").getDouble(metric);
    }

    /** The town's figure now, as the forecasts are checked against it. */
    static double actual(ServerLevel level, UUID village, String metric, long day) {
        return switch (metric) {
            case "treasury" -> Ledger.coins(village);
            case "taxes" -> TaxBook.takenOver(village, day, 7, null);
            case "pop" -> Villages.headcount(village);
            case "unemp" -> EconIndex.last(village, "unemp", 0) / 10.0;
            case "cpi" -> EconIndex.cpi(village) / 100.0;
            case "unrest" -> TaxUnrest.level(village);
            default -> 0;
        };
    }

    /** Forecasts come due: what happened beside what was said; the bias moved; the record kept. */
    static void check(ServerLevel level, Villages.Village v, long day) {
        UUID id = v.id();
        ListTag fc = CivicLand.list(book(id), "fc");
        ListTag acc = CivicLand.list(book(id), "acc");
        CompoundTag bias = CivicLand.sub(book(id), "bias");
        for (int i = fc.size() - 1; i >= 0; i--) {
            CompoundTag e = fc.getCompound(i);
            if (e.getLong("due") > day) continue;
            int h = Math.max(1, e.getInt("h"));
            CompoundTag r = new CompoundTag();
            r.putLong("made", e.getLong("made"));
            r.putLong("due", e.getLong("due"));
            r.putInt("h", h);
            int sum = 0;
            for (String m : CHECKED) {
                double said = e.getDouble(m), was = actual(level, id, m, day);
                r.putDouble(m + ".f", said);
                r.putDouble(m + ".a", was);
                int a = PolicyMath.accuracy(said, was);
                r.putInt(m + ".acc", a);
                sum += a;
                if (h == 1) bias.putDouble(m, PolicyMath.bias(bias.getDouble(m), (was - said) / h));
            }
            r.putInt("acc", sum / CHECKED.length);
            acc.add(r);
            fc.remove(i);
        }
        while (acc.size() > 30) acc.remove(0);
    }

    /** The treasurer's record: how near its last checked forecasts came, in the hundred (100 dead on), or -1 for none. */
    public static int record(UUID village) {
        ListTag acc = CivicLand.list(book(village), "acc");
        if (acc.isEmpty()) return -1;
        int sum = 0, n = 0;
        for (int i = Math.max(0, acc.size() - 8); i < acc.size(); i++) { sum += acc.getCompound(i).getInt("acc"); n++; }
        return sum / n;
    }

    // ------------------------------------------------------------------ the town's habits, from the books

    static List<CompoundTag> days(UUID village) {
        List<CompoundTag> out = new ArrayList<>();
        for (Tag t : CivicLand.list(book(village), "days")) out.add((CompoundTag) t);
        return out;
    }

    /** Fires over the last four weeks (the days a new fire was booked), or the forges' usual odds before there are books. */
    static double firesMonth(UUID village) {
        List<CompoundTag> d = days(village);
        if (d.size() < 7) return 28.0 / Math.max(1, com.jrpetty.mcassistant.AssistantConfig.villageSparkDays()) * 0.5 * Policies.fireFactor(village);
        int fires = 0;
        long last = -2;
        for (CompoundTag e : d) {
            long f = e.getLong("fireDay");
            if (f != last && last != -2 && f >= 0) fires++;
            last = f;
        }
        return fires * 28.0 / d.size();
    }

    /** Folk gone a week, of the last four (the headcount's falls the births and deaths do not explain): a rough count. */
    static double departuresWeek(UUID village) {
        List<CompoundTag> d = days(village);
        if (d.size() < 2) return 0.2;
        int falls = 0;
        for (int i = 1; i < d.size(); i++) falls += Math.max(0, d.get(i - 1).getInt("pop") - d.get(i).getInt("pop"));
        return falls * 7.0 / (d.size() - 1);
    }

    /** Buildings raised a month (the town's buildings' count rising). */
    static double buildsMonth(UUID village) {
        List<CompoundTag> d = days(village);
        if (d.size() < 2) return 2;
        int up = 0;
        for (int i = 1; i < d.size(); i++) up += Math.max(0, d.get(i).getInt("built") - d.get(i - 1).getInt("built"));
        return up * 28.0 / (d.size() - 1);
    }

    // ------------------------------------------------------------------ governing

    /** The council's day: the folk leader's move on its treasurer's advice, or a steward mending things for an absent player. */
    static void govern(ServerLevel level, Villages.Village v, long day) {
        Thinking t = consider(level, v, day);
        if (t == null) return;
        while (t.moves.step()) { }
        decide(level, v, t);
    }

    /** [lag90] What a council is weighing, a move at a time ({@link #think}): its week's move, or the advice somebody asked for. */
    private static final class Thinking {
        final PolicyBook.Weighing moves;
        final boolean council, caretaker;
        final long day;
        @Nullable final UUID leader;

        Thinking(PolicyBook.Weighing moves, boolean council, boolean caretaker, long day, @Nullable VillageFolkEntity leader) {
            this.moves = moves;
            this.council = council;
            this.caretaker = caretaker;
            this.day = day;
            this.leader = leader == null ? null : leader.getUUID();
        }
    }

    private static final Map<UUID, Thinking> THINKING = new java.util.concurrent.ConcurrentHashMap<>();

    static void forgetThinking() {
        THINKING.clear();
    }

    /** [lag90] Every tick: one town's council weighs one more move, and does what it settled on once it has weighed them all. */
    static void think(net.minecraft.server.MinecraftServer server, int tick) {
        if (THINKING.isEmpty() || tick % 2 != 0) return;
        for (UUID id : THINKING.keySet()) {
            Thinking t = THINKING.get(id);
            Villages.Village v = Villages.get(id);
            ServerLevel level = v == null ? null : server.getLevel(v.dim());
            if (t == null || level == null) {
                THINKING.remove(id);
                continue;
            }
            if (t.moves.step()) return;
            THINKING.remove(id);
            if (t.council) {
                book(id).putLong("decided", t.day + 1);
                decide(level, v, t);
            } else {
                PolicyBook.Choice c = t.moves.result();
                book(id).putString("advice", c == null ? "Nothing worth changing just now: the model finds no move that beats standing still." : c.why());
                book(id).putLong("adviceDay", t.day);
            }
            CivicLand.changed();
            return;
        }
    }

    /** What the leader (or the steward) has to weigh today; or null if it is not theirs to decide. */
    @Nullable
    private static Thinking consider(ServerLevel level, Villages.Village v, long day) {
        UUID id = v.id();
        if (Villages.headcount(id) < 6) return null;
        UUID player = PlayerLeader.leaderId(id);
        boolean caretaker = false;
        VillageFolkEntity leader;
        if (player != null) {
            String away = Ledger.note(id, "civic.awaydays");
            int days = 0;
            try { days = away == null || away.isEmpty() ? 0 : Integer.parseInt(away); } catch (NumberFormatException ignored) { }
            if (days < 5) return null;
            caretaker = true;
            leader = PlayerLeader.steward(id);
        } else {
            leader = Orders.elderOf(id);
        }
        return new Thinking(new PolicyBook.Weighing(level, v, TownSnapshot.take(level, v), leader, caretaker), true, caretaker, day, leader);
    }

    /** The council's move, weighed and settled on: written down, and done. */
    private static void decide(ServerLevel level, Villages.Village v, Thinking t) {
        UUID id = v.id();
        long day = t.day;
        boolean caretaker = t.caretaker;
        VillageFolkEntity leader = t.leader != null && level.getEntity(t.leader) instanceof VillageFolkEntity f ? f : null;
        PolicyBook.Choice c = t.moves.result();
        CompoundTag bk = book(id);
        if (c == null) {
            bk.putString("advice", caretaker ? "" : "Nothing worth changing this week: the model finds no move that beats standing still.");
            return;
        }
        bk.putString("advice", c.why());
        String by = leader == null ? "the hall" : leader.displayNameCap();
        String said = PolicyBook.enact(level, v, c.moves(), by + (caretaker ? ", the steward," : ""), false, leader);
        bk.putString("lastMove", "Day " + (day + 1) + ": " + (said.startsWith("!") ? "tried " : "") + c.why() + (said.startsWith("!") ? " (" + said.substring(1) + ")" : ""));
        if (caretaker && !said.startsWith("!")) {
            Market.assemblyNews(id, "With " + PlayerLeader.leaderName(id) + " away, the steward made a change: " + PolicyBook.describe(c.moves()) + ".");
        }
    }

    /** The treasurer's advice now, in words (written on the council's day); or null: it has none by it, and sits down to work it out ([lag90] over the next few seconds: {@link #think}). */
    @Nullable
    public static String advice(ServerLevel level, Villages.Village v) {
        UUID id = v.id();
        String a = book(id).getString("advice");
        if (!a.isEmpty() && book(id).getLong("adviceDay") >= level.getDayTime() / 24000L - 3) return a;
        if (!THINKING.containsKey(id)) {
            VillageFolkEntity leader = Orders.elderOf(id);
            THINKING.put(id, new Thinking(new PolicyBook.Weighing(level, v, TownSnapshot.take(level, v), leader, false), false, false, level.getDayTime() / 24000L, leader));
        }
        return null;
    }

    /** A player treasurer's advice to its leader, from the Lab: kept for the leader's Lab, and told to it. */
    public static String advise(ServerLevel level, Villages.Village v, ServerPlayer p, String text) {
        UUID id = v.id();
        if (!CivicPosts.holds(id, p.getUUID(), CivicPosts.Post.TREASURER)) return "!Only the treasurer advises the hall from here.";
        String line = p.getName().getString() + " advises: " + text;
        book(id).putString("playerAdvice", line);
        book(id).putLong("playerAdviceDay", level.getDayTime() / 24000L);
        UUID leader = PlayerLeader.leaderId(id);
        if (leader != null) CivicLand.tell(level.getServer(), leader, "Your treasurer, " + p.getName().getString() + ", sends advice: " + text + " (the Policy Lab has it).", ChatFormatting.GOLD);
        CivicLand.changed();
        return "Your advice is on the leader's desk.";
    }

    // ------------------------------------------------------------------ talk

    /** "Show me the treasury" (any folk; the Lab opens), "What does the treasurer advise?" (the treasurer, or any folk). */
    @Nullable
    public static String talk(VillageFolkEntity f, Player p, String low) {
        UUID id = f.ownerId();
        if (id == null || !(f.level() instanceof ServerLevel level)) return null;
        Villages.Village v = Villages.get(id);
        if (v == null) return null;
        if (has(low, "show me the treasury", "the treasury's books", "the policy lab", "the town's accounts", "the treasurer's books")) {
            if (p instanceof ServerPlayer sp) TreasuryPage.open(sp, v, "Accounts");
            return FolkTalk.pick(f.getRandom(), "The books are open. Mind the red ink.", "Here are the accounts. Read them sitting down.",
                "The treasury's ledger. Every coin in it, and most of them leaving.", "There you are. The sums don't lie, though they'd like to.",
                "The accounts, as the treasurer keeps them. Neat hand, grim news.", "Open on the desk. The forecasts are at the back.");
        }
        if (has(low, "what does the treasurer advise", "treasurer's advice", "what would the treasurer do")) {
            String a = advice(level, v);
            if (a == null) {
                return FolkTalk.pick(f.getRandom(), "Still adding it up. Ask me again in a minute.", "The sums are half done. Give it a minute.",
                    "Not worked out yet. Come back when the ink is dry.", "It's being reckoned now. A minute, no more.",
                    "There's a page of figures to get through first. Ask again shortly.", "Too soon to say. The books are open on it now.");
            }
            String who = name(id);
            VillageFolkEntity steward = holder(id) == null && PlayerLeader.leaderId(id) != null ? PlayerLeader.steward(id) : null;
            boolean me = holder(id) != null && holder(id).id().equals(f.getUUID()) || steward != null && steward.getUUID().equals(f.getUUID());
            return (me ? "My advice? " : who.isEmpty() ? "Nobody keeps the books, but the sums say: " : who + " says: ") + a;
        }
        return null;
    }

    static boolean has(String low, String... any) {
        for (String a : any) if (low.contains(a)) return true;
        return false;
    }

    // ------------------------------------------------------------------ tests

    public static void morningForTests(ServerLevel level, Villages.Village v, long day) {
        book(v.id()).remove("day");
        morning(level, v, day);
    }

    public static void forecastForTests(ServerLevel level, Villages.Village v, long day) {
        forecastNow(level, v, day);
    }

    public static void checkForTests(ServerLevel level, Villages.Village v, long day) {
        check(level, v, day);
    }

    public static void governForTests(ServerLevel level, Villages.Village v, long day) {
        govern(level, v, day);
    }

    /** [lag90] The council's week's move, begun as its day begins it: true while it is still being weighed. */
    public static boolean councilForTests(ServerLevel level, Villages.Village v) {
        book(v.id()).remove("decided");
        council(level, v, 7L + TaxBook.COUNCIL_DAY);
        return THINKING.containsKey(v.id());
    }

    /** Its leader's moves weighed all at once, for the same answer. */
    @Nullable
    public static PolicyBook.Choice allAtOnceForTests(ServerLevel level, Villages.Village v) {
        return PolicyBook.choose(level, v, TownSnapshot.take(level, v), Orders.elderOf(v.id()), false);
    }

    public static boolean thinkingForTests(UUID village) {
        return THINKING.containsKey(village);
    }

    /** What the council was last told to do, and why (and what the treasurer last advised). */
    public static String adviceForTests(UUID village) {
        return book(village).getString("advice");
    }

    public static String lastMoveForTests(UUID village) {
        return book(village).getString("lastMove");
    }

    static String lower(String s) {
        return s.toLowerCase(Locale.ROOT);
    }
}
