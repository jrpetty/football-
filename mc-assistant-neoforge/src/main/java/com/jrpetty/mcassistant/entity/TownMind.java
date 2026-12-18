package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.McAssistantMod;
import com.jrpetty.mcassistant.TownMindConfig;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [mayormind] The town's mind, and how it judges whoever leads it. A town is a people with a character (Ethos: martial or
 * peaceable, mercantile or self-sufficient, devout or worldly, learned or practical, open or closed, traditional or
 * forward-looking, egalitarian or hierarchical), and it wants a leader of its own sort:
 * <ul>
 * <li><b>Its happiness</b> (Contentment) and its <b>approval of a player leader</b> follow how well the leader's policies and
 *     style fit it (MindPolicy): eight either way at most in contentment; approval moves the moment a policy changes on one of
 *     this mod's pages (the town's mind weighs before and after), and each morning by how the fit has moved and where it stands.</li>
 * <li><b>The leader's style</b> is read from what the hall does (this class hears the chronicle: the tithe and wages set, a
 *     trade's pay, a festival, a bonus for the watch, a law decreed or put to the council, a question to the town, the plan, a
 *     promise kept or broken).</li>
 * <li><b>The campaign</b> follows the town's mind: the debate's questions (MindQuestions), how each answer lands (by the town's
 *     lean and each folk's own), what a folk asks a candidate who canvasses it and whether the candidate's promises answer it, the
 *     folk candidates' platforms in the town's own terms, and how a platform weighs with each voter.</li>
 * <li><b>The goals</b> it sets each new leader (MindGoals), judged each morning.</li>
 * </ul>
 * The same holds under any form of government: a folk leader under its own title is judged by the same fit (contentment, and
 * the folk's liking for it), and sets the same industry pay by its own sums (IndustryWages).
 */
@EventBusSubscriber(modid = McAssistantMod.MODID)
public final class TownMind {

    private TownMind() {}

    /** The day each town last had its morning here. */
    private static final Map<UUID, Long> MORNING = new ConcurrentHashMap<>();
    /** Yesterday's fit, for the morning's change. */
    private static final Map<UUID, Integer> FIT = new ConcurrentHashMap<>();
    private static volatile boolean auto = true;

    public static void resetForTests() {
        MORNING.clear();
        FIT.clear();
        auto = true;
        MindPolicy.resetForTests();
        IndustryWages.resetForTests();
        Manners.resetForTests();
    }

    /** Tests: the morning run by the test itself, not the clock. */
    public static void autoForTests(boolean on) {
        auto = on;
    }

    // ------------------------------------------------------------------ reading the mind

    /** How far the town leans on this axis (0 for a test's plain town or one not yet seeded). */
    public static int lean(@Nullable UUID village, Ethos.Axis a) {
        return Ethos.lean(village, a);
    }

    /** "martial, mercantile and devout", the ends it leans to (NAMED, 25, and over), strongest first; "of no strong mind". */
    public static String character(UUID village) {
        List<String> words = new ArrayList<>();
        for (int[] e : MindQuestions.leanings(village)) {
            Ethos.Axis a = Ethos.Axis.values()[e[0]];
            words.add((e[2] >= 60 ? "very " : "") + (e[1] == 1 ? a.plusWord : a.minusWord));
            if (words.size() >= 3) break;
        }
        if (words.isEmpty()) return "of no strong mind";
        if (words.size() == 1) return words.get(0);
        return String.join(", ", words.subList(0, words.size() - 1)) + " and " + words.get(words.size() - 1);
    }

    /** The town most at odds with this one (at war first, then the worst feud), or null. */
    @Nullable
    public static UUID rival(UUID village) {
        UUID best = null;
        int worst = Integer.MAX_VALUE;
        for (UUID r : Spying.rivals(village)) {
            int rel = Wars.atWar(village, r) ? -1000 : Ledger.relation(village, r);
            if (rel < worst) { worst = rel; best = r; }
        }
        if (best == null) {
            for (Villages.Village n : Diplomacy.neighboursOf(village)) {
                int rel = Ledger.relation(village, n.id());
                if (rel < Diplomacy.UNEASY && rel < worst) { worst = rel; best = n.id(); }
            }
        }
        return best;
    }

    /** The rival's name and what is in dispute with it ("Brook", "the iron hill"), or the town's own way of putting it. */
    public static String[] rivalAndSubject(UUID village) {
        UUID r = rival(village);
        if (r == null) return new String[]{ "the neighbours", "the high ground" };
        BorderDisputes.Dispute d = BorderDisputes.open(village, r);
        String subject = d != null && !d.subject().isEmpty() ? d.subject() : "the ground between us";
        return new String[]{ Villages.name(r), subject };
    }

    /** How the town's mind favours an industry, -1 to 1 (a folk leader's pay leans by it: IndustryWages.aiPay). */
    public static double industryLean(UUID village, IndustryWages.Industry ind) {
        double w = lean(village, Ethos.Axis.WAR) / 100.0, t = lean(village, Ethos.Axis.TRADE) / 100.0, l = lean(village, Ethos.Axis.LEARNING) / 100.0,
            k = lean(village, Ethos.Axis.RANK) / 100.0;
        return Math.max(-1, Math.min(1, switch (ind) {
            case WATCH -> w;
            case TRADE -> t;
            case FARMING, FISHING -> -t * 0.7;
            case MINING, SMITHING -> -l * 0.7 - k * 0.3;
            case CRAFTS -> l;
            default -> 0;
        }));
    }

    // ------------------------------------------------------------------ the hall's doings, for its style

    /**
     * Something the chronicle was told (Villages.tell): if it is the hall's doing, written down for the leader's style, with
     * the leader at the time ("12:TITHE_UP:<leader>"), the last forty kept.
     */
    public static void heard(UUID village, long day, String text) {
        if (text == null || text.isEmpty()) return;
        String low = text.toLowerCase(Locale.ROOT);
        String kind = null;
        if (low.contains(" set the tithe at ")) kind = before(low, "(it was ") ? up(low, " set the tithe at ", "(it was ") ? "TITHE_UP" : "TITHE_DOWN" : null;
        else if (low.contains(" set the wages at ")) kind = before(low, "(they were ") ? up(low, " set the wages at ", "(they were ") ? "WAGES_UP" : "WAGES_DOWN" : null;
        else if (low.contains(" raised the watch's pay")) kind = "WATCH_UP";
        else if (low.contains(" cut the watch's pay")) kind = "WATCH_DOWN";
        else if (low.contains(" pay to ") && low.contains(" in the hundred") && low.contains(" raised ")) kind = "PAY_UP";
        else if (low.contains(" pay to ") && low.contains(" in the hundred") && low.contains(" cut ")) kind = "PAY_DOWN";
        else if (low.contains("called a festival")) kind = "FESTIVAL";
        else if (low.contains(" declared tomorrow")) kind = "HOLIDAY";
        else if (low.contains("paid the watch a bonus")) kind = "BONUS";
        else if (low.contains("'s law on ") && low.contains("decreed it")) kind = "DECREE";
        else if (low.contains("'s law on ") || low.startsWith("the council voted")) kind = "COUNCIL";
        else if (low.startsWith("the town voted on ") && low.contains("'s question")) kind = "REFERENDUM";
        else if (low.contains(" ordered: ")) kind = low.contains("man the walls") ? "DEFENCE" : "PLAN";
        else if (low.contains(" kept their word")) kind = "KEPT";
        else if (low.contains(" broke their promise")) kind = "BROKE";
        else if (low.contains("'s stipend to ") || low.contains("'s purse to ")) kind = "STIPEND_UP";
        else if (low.contains(" cut the chapel's") || low.contains(" cut the school's")) kind = "STIPEND_CUT";
        else if (low.contains("agreed a truce") || low.contains("made peace")) kind = "PEACE";
        if (kind == null) return;
        UUID leader = IndustryWages.leaderOf(village);
        String who = leader == null ? "-" : leader.toString().substring(0, 8);
        String s = Ledger.note(village, "mind.style");
        List<String> list = new ArrayList<>();
        if (s != null && !s.isEmpty()) for (String x : s.split(",")) list.add(x);
        list.add(day + ":" + kind + ":" + who);
        while (list.size() > 40) list.remove(0);
        Ledger.note(village, "mind.style", String.join(",", list));
        MindPolicy.forget(village);
    }

    private static boolean before(String low, String marker) {
        return low.contains(marker);
    }

    private static boolean up(String low, String at, String was) {
        try {
            int a = low.indexOf(at) + at.length();
            int now = Integer.parseInt(low.substring(a, low.indexOf(' ', a)).trim());
            int w = low.indexOf(was) + was.length();
            int then = Integer.parseInt(low.substring(w, low.indexOf(' ', w)).replaceAll("[^0-9]", "").trim());
            return now > then;
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** The hall's doings under the leader in office in the last {@code days} days (0: today), as {day, kind}. */
    public static List<String[]> events(UUID village, long day, int days) {
        List<String[]> out = new ArrayList<>();
        String s = Ledger.note(village, "mind.style");
        if (s == null || s.isEmpty()) return out;
        UUID leader = IndustryWages.leaderOf(village);
        String who = leader == null ? "-" : leader.toString().substring(0, 8);
        for (String x : s.split(",")) {
            String[] q = x.split(":");
            if (q.length < 3 || !q[2].equals(who)) continue;
            try {
                long d = Long.parseLong(q[0]);
                if (day - d <= days && d <= day) out.add(new String[]{ q[0], q[1] });
            } catch (NumberFormatException ignored) { }
        }
        return out;
    }

    /** Days the leader in office has held it. */
    public static long inOffice(UUID village, long day) {
        String s = Ledger.note(village, "mind.leader.since");
        if (s != null && !s.isEmpty()) {
            try { return day - Long.parseLong(s); } catch (NumberFormatException ignored) { }
        }
        long since = PlayerLeader.since(village);
        return since >= 0 ? day - since : 99;
    }

    // ------------------------------------------------------------------ happiness and approval

    /** What the fit does to the town's spirits (Contentment.compute): eight either way at most, with its reason. */
    public static int contentment(UUID village, List<String> good, List<String> bad) {
        if (Identity.neutral() || Identity.known(village) == null) return 0;
        MindPolicy.Fit f = MindPolicy.last(village);
        if (f == null) {
            MinecraftServer server = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
            if (server == null) return 0;
            f = MindPolicy.of(server.overworld(), village);
        }
        int n = Math.max(-8, Math.min(6, (int) Math.round(f.score() / 2.5)));
        if (n >= 2) good.add(f.factors().isEmpty() ? "a leader of our own sort" : "a leader of our own sort (" + f.factors().get(0).why().replaceFirst("^[a-z-]+ town: ", "") + ")");
        else if (n <= -2) bad.add(worst(f));
        return n;
    }

    static String worst(MindPolicy.Fit f) {
        for (MindPolicy.Factor x : f.factors()) if (x.points() < 0) return "the leader's ways grate (" + x.why().replaceFirst("^[a-z-]+ town: ", "") + ")";
        return "the leader's ways grate";
    }

    /** A policy changed on one of this mod's pages: the town's mind weighs before and after, and a folk or two says so. */
    static void reactToPolicy(ServerLevel level, UUID village, int before, int after, String what) {
        if (Identity.neutral()) return;
        int d = after - before;
        if (d == 0) return;
        MindPolicy.Fit f = MindPolicy.of(level, village);
        // The axis that moved most: the town says what it makes of that, in its own words.
        Ethos.Axis axis = null;
        int best = 0;
        for (Ethos.Axis a : Ethos.Axis.values()) {
            int l = Math.abs(lean(village, a));
            if (l >= Ethos.NAMED && l > best) {
                for (MindPolicy.Factor x : f.factors()) {
                    if (x.axis() == a) { axis = a; best = l; break; }
                }
            }
        }
        String[] rs = rivalAndSubject(village);
        String title = Government.title(village);
        int said = 0;
        for (VillageFolkEntity folk : Elections.voters(village)) {
            if (said >= 2 || folk.isSleeping() || level.getRandom().nextInt(2) != 0) continue;
            String line = axis == null ? "" : MindLines.mind(level.getRandom(), axis, lean(village, axis) >= 0, d > 0 ? "glad" : "sour", title, what, rs[0], rs[1]);
            if (line.isEmpty()) continue;
            FolkTalk.speak(folk, line);
            said++;
        }
    }

    /**
     * A ruling on one of the leader's troubles (Troubles.act), as the town's mind takes it: meeting strikers' demand pleases an
     * egalitarian town and galls a hierarchical or martial one, facing them down the other way; buying food in pleases a
     * mercantile town and shames a self-sufficient one, sending hands to the fields the reverse; rationing suits an
     * egalitarian town; a quarantine or a curfew suits a closed one; more constables a martial one. A player leader's approval
     * moves (five either way at most) and a folk says so in the town's own words; a folk leader is thought the better or worse of.
     */
    public static void ruling(ServerLevel level, UUID village, Troubles.Kind kind, String key) {
        if (Identity.neutral() || Identity.known(village) == null) return;
        double[] v = new double[Ethos.Axis.values().length];
        String what;
        switch (kind) {
            case STRIKE -> {
                switch (key) {
                    case "meet" -> { v[Ethos.Axis.RANK.ordinal()] = 0.7; v[Ethos.Axis.WAR.ordinal()] = -0.3; what = "the strikers given what they asked"; }
                    case "halfway" -> { v[Ethos.Axis.RANK.ordinal()] = 0.3; v[Ethos.Axis.WAYS.ordinal()] = 0.2; what = "the strikers met halfway"; }
                    case "face" -> { v[Ethos.Axis.RANK.ordinal()] = -0.7; v[Ethos.Axis.WAR.ordinal()] = 0.5; what = "the strikers faced down"; }
                    case "hear" -> { v[Ethos.Axis.RANK.ordinal()] = 0.3; what = "the strikers heard out"; }
                    default -> { return; }
                }
            }
            case FAMINE -> {
                switch (key) {
                    case "buy" -> { v[Ethos.Axis.TRADE.ordinal()] = 0.7; what = "food bought in from outside"; }
                    case "ration" -> { v[Ethos.Axis.RANK.ordinal()] = 0.5; v[Ethos.Axis.WAYS.ordinal()] = 0.3; what = "the larder rationed"; }
                    case "fields" -> { v[Ethos.Axis.TRADE.ordinal()] = -0.7; what = "hands sent to our own fields"; }
                    default -> { return; }
                }
            }
            case SICKNESS -> {
                if (!key.equals("quarantine")) return;
                v[Ethos.Axis.DOORS.ordinal()] = -0.5; what = "the sick houses shut up";
            }
            case CRIME -> {
                switch (key) {
                    case "constables" -> { v[Ethos.Axis.WAR.ordinal()] = 0.5; v[Ethos.Axis.RANK.ordinal()] = -0.2; what = "more constables on the streets"; }
                    case "curfew" -> { v[Ethos.Axis.DOORS.ordinal()] = -0.4; v[Ethos.Axis.FAITH.ordinal()] = 0.4; what = "a curfew"; }
                    case "bounty" -> { v[Ethos.Axis.TRADE.ordinal()] = 0.3; what = "a bounty on the next culprit"; }
                    default -> { return; }
                }
            }
            default -> { return; }
        }
        double sum = 0;
        Ethos.Axis loud = null;
        double most = 0;
        for (Ethos.Axis a : Ethos.Axis.values()) {
            double x = v[a.ordinal()] * lean(village, a) / 100.0;
            sum += x;
            if (Math.abs(x) > most && Math.abs(lean(village, a)) >= Ethos.NAMED) { most = Math.abs(x); loud = a; }
        }
        int pts = (int) Math.max(-5, Math.min(5, Math.round(sum * 6)));
        if (pts != 0 && PlayerLeader.leaderId(village) != null) PlayerLeader.approval(village, PlayerLeader.approval(village) + pts);
        else if (pts != 0) MindGoals.nudgeFolkLeader(village, Integer.signum(pts));
        if (loud != null && pts != 0) {
            String[] rs = rivalAndSubject(village);
            boolean plus = lean(village, loud) >= 0;
            for (VillageFolkEntity f : Elections.voters(village)) {
                if (f.isSleeping()) continue;
                FolkTalk.speak(f, MindLines.mind(level.getRandom(), loud, plus, pts > 0 ? "glad" : "sour", Government.title(village), what, rs[0], rs[1]));
                break;
            }
        }
        RULINGS.add(kind.name() + ":" + key + ":" + pts);
        MindPolicy.forget(village);
    }

    /** The rulings and what the town made of them, for the tests: "STRIKE:face:3". */
    private static final List<String> RULINGS = new java.util.concurrent.CopyOnWriteArrayList<>();

    public static List<String> rulingsForTests() {
        return new ArrayList<>(RULINGS);
    }

    /** A few folk, awake and about, say a line of this kind. */
    static void murmur(ServerLevel level, UUID village, MindLines.Kind line, String what, int most) {
        String title = Government.title(village), town = Villages.name(village);
        String name = PlayerLeader.leaderId(village) != null ? PlayerLeader.leaderName(village) : Villages.elderName(village);
        int said = 0;
        for (VillageFolkEntity f : Elections.voters(village)) {
            if (said >= most || f.isSleeping() || level.getRandom().nextInt(2) != 0) continue;
            FolkTalk.speak(f, MindLines.say(level.getRandom(), line, name, title, town, what));
            said++;
        }
    }

    /** A rough approval for any leader (a player's own, else the town's mood and the fit), for the page. */
    public static int approval(UUID village) {
        if (PlayerLeader.leaderId(village) != null) return PlayerLeader.approval(village);
        return Math.max(0, Math.min(100, Contentment.score(village) + MindPolicy.lastScore(village) * 2));
    }

    // ------------------------------------------------------------------ the morning

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post e) {
        if (!auto || e.getServer().getTickCount() % 200 != 71) return;
        ServerLevel level = e.getServer().overworld();
        long t = level.getDayTime() % 24000L;
        if (t < 1600L) return;
        long day = level.getDayTime() / 24000L;
        for (Villages.Village v : Villages.every()) {
            if (MORNING.getOrDefault(v.id(), -1L) == day || TownLod.away(v.id())) continue;
            if (Villages.folkOf(v.id()).isEmpty()) continue;
            MORNING.put(v.id(), day);
            try {
                morning(level, v, day);
            } catch (RuntimeException ex) {
                com.mojang.logging.LogUtils.getLogger().warn("[mayormind] the morning in {} went wrong", Villages.name(v.id()), ex);
            }
        }
    }

    /** Once a morning: the industries, the goals, and the leader's approval by the fit. */
    public static void morning(ServerLevel level, Villages.Village v, long day) {
        UUID id = v.id();
        UUID leader = IndustryWages.leaderOf(id);
        String was = Ledger.note(id, "mind.leader");
        String now = leader == null ? "" : leader.toString();
        if (!now.equals(was == null ? "" : was)) {
            Ledger.note(id, "mind.leader", now);
            Ledger.note(id, "mind.leader.since", Long.toString(day));
            FIT.remove(id);
        }
        IndustryWages.morning(level, v, day);
        Manners.morning(level, id, day);
        if (Identity.neutral() || Identity.known(id) == null) return;
        MindGoals.morning(level, v, day);
        int fit = MindPolicy.score(level, id);
        Integer yesterday = FIT.put(id, fit);
        if (PlayerLeader.leaderId(id) != null && TownMindConfig.fitMovesApproval()) {
            int move = 0;
            if (yesterday != null) move += Math.max(-6, Math.min(6, (fit - yesterday) / 2));
            if (fit >= 6) move += 1;
            else if (fit <= -6) move -= fit <= -12 ? 2 : 1;
            if (move != 0) PlayerLeader.approval(id, PlayerLeader.approval(id) + move);
            if (yesterday != null && fit - yesterday >= 3) reactToPolicy(level, id, yesterday, fit, bestNew(level, id));
            else if (yesterday != null && fit - yesterday <= -3) reactToPolicy(level, id, yesterday, fit, worstNew(level, id));
        } else if (PlayerLeader.leaderId(id) == null && leader != null && yesterday != null && fit != yesterday) {
            // A folk leader: the town thinks a little the better or worse of it as its ways come to suit the town.
            int by = Integer.signum(fit - yesterday);
            String name = Villages.elderName(id);
            for (VillageFolkEntity f : Elections.voters(id)) if (!f.getUUID().equals(leader)) f.life().feel(leader, name, by);
        }
    }

    static String bestNew(ServerLevel level, UUID village) {
        for (MindPolicy.Factor f : MindPolicy.of(level, village).factors()) if (f.points() > 0) return f.why().replaceFirst("^[a-z-]+ town: ", "");
        return "the way things are going";
    }

    static String worstNew(ServerLevel level, UUID village) {
        for (MindPolicy.Factor f : MindPolicy.of(level, village).factors()) if (f.points() < 0) return f.why().replaceFirst("^[a-z-]+ town: ", "");
        return "the way things are going";
    }

    // ------------------------------------------------------------------ the campaign

    /**
     * How an answer at the debate lands with one folk who hears it, on top of what it cares for (CampaignTrail.react): the
     * answer's lean along the question's axis, by the town's lean (five at most) and the folk's own (three).
     */
    public static int landing(UUID village, VillageFolkEntity f, @Nullable CampaignTrail.Question q, int choice) {
        if (q == null || q.axis() == null || choice < 0 || choice >= q.lean().length || Identity.neutral()) return 0;
        int lean = q.lean()[choice];
        if (lean == 0) return 0;
        double town = lean(village, q.axis()) / 100.0;
        double own = Math.max(-1, Math.min(1, Ethos.folkLean(f)[q.axis().ordinal()] / 30.0));
        return (int) Math.round(lean * (town * 5 + own * 3));
    }

    /**
     * "Will you vote for me?" heard (PlayerCivic, Hustings.canvass's answer in {@code said}): a folk of a town with a mind asks
     * the candidate what the town asks, and weighs the candidate's promises as the answer: a promise in tune wins it over a
     * little more, nothing on it leaves it cool. Returns what is said.
     */
    public static String canvass(VillageFolkEntity f, Player p, String said) {
        UUID village = f.ownerId();
        if (village == null || Identity.neutral() || !(f.level() instanceof ServerLevel level)) return said;
        Elections.Campaign c = Elections.campaign(village);
        if (c == null || c.counted || Elections.find(c, p.getUUID()) == null) return said;
        if (said.startsWith("You asked me already") || said.startsWith("I've voted") || said.startsWith("I'm standing")) return said;
        int[] end = folkEnd(f, village);
        if (end == null) return said;
        Ethos.Axis a = Ethos.Axis.values()[end[0]];
        boolean plus = end[1] == 1;
        String[] rs = rivalAndSubject(village);
        String ask = MindLines.mind(f.getRandom(), a, plus, "ask", Government.title(village), "", rs[0], rs[1]);
        // The candidate's promises as its answer.
        Pledges.Pledge answer = null;
        int against = 0;
        Hustings.Stand st = Hustings.of(village, p.getUUID());
        if (st != null) {
            for (Pledges.Pledge pl : st.pledges()) {
                if (pl.kind() != Pledges.Kind.MIND) continue;
                MindGoals.Goal g = MindGoals.goalOf(pl.arg());
                if (g == null || g.axis != a) continue;
                if (g.plus == plus) answer = pl;
                else against++;
            }
        }
        String verdict;
        if (answer != null) {
            Hustings.sway(village, f.getUUID(), p.getUUID(), 6);
            verdict = "You've promised " + answer.noun() + ". " + MindLines.say(f.getRandom(), MindLines.Kind.CANVASS_PLEASED, "", "", "", "");
        } else if (against > 0) {
            Hustings.sway(village, f.getUUID(), p.getUUID(), -4);
            verdict = "And you've promised the opposite. " + MindLines.say(f.getRandom(), MindLines.Kind.CANVASS_UNMOVED, "", "", "", "");
        } else {
            Hustings.sway(village, f.getUUID(), p.getUUID(), -1);
            verdict = MindLines.say(f.getRandom(), MindLines.Kind.CANVASS_UNMOVED, "", "", "", "");
        }
        return said + " One thing, though. " + ask + " " + verdict;
    }

    /** The end of an axis this folk's mind is on: the town's strongest, unless its own pulls hard the other way. */
    @Nullable
    static int[] folkEnd(VillageFolkEntity f, UUID village) {
        List<int[]> ends = MindQuestions.leanings(village);
        if (ends.isEmpty()) return null;
        double[] own = Ethos.folkLean(f);
        int[] best = null;
        double score = Double.NEGATIVE_INFINITY;
        for (int[] e : ends) {
            double o = own[e[0]] * (e[1] == 1 ? 1 : -1);
            double s = e[2] + o * 1.5 + Math.floorMod(f.getUUID().hashCode() + e[0], 7);
            if (s > score) { score = s; best = e; }
        }
        return best;
    }

    /** "What do you want from a leader?": what this folk, as its town, would have. */
    public static String wish(VillageFolkEntity f) {
        UUID village = f.ownerId();
        String title = village == null ? "leader" : Government.title(village);
        int[] end = village == null || Identity.neutral() ? null : folkEnd(f, village);
        if (end == null) return MindLines.say(f.getRandom(), MindLines.Kind.NO_MIND, "", title, "", "");
        String[] rs = rivalAndSubject(village);
        String w = MindLines.mind(f.getRandom(), Ethos.Axis.values()[end[0]], end[1] == 1, "wish", title, "", rs[0], rs[1]);
        List<MindGoals.Set> goals = MindGoals.load(village);
        for (MindGoals.Set g : goals) {
            if (g.state == MindGoals.State.OPEN) return w + " For now: " + g.noun(village) + ", by day " + (g.due + 1) + ". We're counting.";
        }
        return w;
    }

    /**
     * A folk candidate's promise in the town's own terms (Elections.pledge): what it stands for, put as the town would put
     * it. A Guardian in a martial town promises the walls and the rival faced down; a Merchant in a martial town a war chest.
     */
    public static String platform(UUID village, Values.Value p, String base) {
        if (Identity.neutral() || Identity.known(village) == null) return base;
        List<int[]> ends = MindQuestions.leanings(village);
        if (ends.isEmpty()) return base;
        String[] rs = rivalAndSubject(village);
        // The end that matches what it stands for, else the town's strongest.
        int[] use = ends.get(0);
        for (int[] e : ends) if (valueOf(Ethos.Axis.values()[e[0]], e[1] == 1) == p) { use = e; break; }
        String line = PLATFORM.get(Ethos.Axis.values()[use[0]].name() + (use[1] == 1 ? "+" : "-"));
        if (line == null) return base;
        line = line.replace("{rival}", rs[0]).replace("{subject}", rs[1]);
        return valueOf(Ethos.Axis.values()[use[0]], use[1] == 1) == p ? line : base + ", and " + line;
    }

    /** What each end of an axis is to the folk who care for things (the Values a candidate stands for). */
    static Values.Value valueOf(Ethos.Axis a, boolean plus) {
        return switch (a) {
            case WAR -> plus ? Values.Value.SAFETY : Values.Value.LEISURE;
            case TRADE -> plus ? Values.Value.WEALTH : Values.Value.FOOD;
            case FAITH -> plus ? Values.Value.TRADITION : Values.Value.LEISURE;
            case LEARNING -> plus ? Values.Value.PROGRESS : Values.Value.WEALTH;
            case DOORS -> plus ? Values.Value.HOMES : Values.Value.SAFETY;
            case WAYS -> plus ? Values.Value.TRADITION : Values.Value.PROGRESS;
            case RANK -> plus ? Values.Value.HOMES : Values.Value.TRADITION;
        };
    }

    /** Each end's own promise, as a folk candidate puts it. */
    static final Map<String, String> PLATFORM = Map.ofEntries(
        Map.entry("WAR+", "arms for the watch, stone on the wall, and {subject} taken back from {rival}"),
        Map.entry("WAR-", "peace with {rival} and a smaller watch: ploughs before spears"),
        Map.entry("TRADE+", "no tolls, a second market day and the caravans coming back"),
        Map.entry("TRADE-", "a larder for the winter, filled from our own fields, and nobody's debtor"),
        Map.entry("FAITH+", "the chapel paid for and the day of rest kept as it should be"),
        Map.entry("FAITH-", "a tavern open late and a festival every season"),
        Map.entry("LEARNING+", "the school paid for, books on the shelves and the next age reached by our wits"),
        Map.entry("LEARNING-", "the mine and the forge paid properly, and fewer schemes"),
        Map.entry("DOORS+", "doors open to newcomers and an inn for travellers"),
        Map.entry("DOORS-", "the borders shut, the gate barred at dusk, and our own looked after first"),
        Map.entry("WAYS+", "a steady hand: the old ways kept and nothing changed that isn't broken"),
        Map.entry("WAYS-", "the next age before {rival} gets there, and new trades to take us there"),
        Map.entry("RANK+", "fair pay for every trade and a bed for everyone before anyone gets a second"),
        Map.entry("RANK-", "order, a proper hall, and the best hands paid best"));

    /**
     * How a candidate's platform weighs with a voter by the town's mind (Elections.judge): a platform of the town's own sort
     * up to eight, one against it down to six; and a player candidate's promises in tune with the town, three each.
     */
    public static double electionLean(VillageFolkEntity voter, Elections.Candidate c) {
        UUID village = voter.ownerId();
        if (village == null || Identity.neutral() || Identity.known(village) == null) return 0;
        double n = 0;
        double[] own = Ethos.folkLean(voter);
        for (int[] e : MindQuestions.leanings(village)) {
            Ethos.Axis a = Ethos.Axis.values()[e[0]];
            boolean plus = e[1] == 1;
            double ownPull = Math.max(-1, Math.min(1, own[a.ordinal()] * (plus ? 1 : -1) / 30.0));
            double weight = e[2] / 100.0 * (1 + 0.5 * ownPull);
            if (c.platform() == valueOf(a, plus)) n += 8 * weight;
            else if (c.platform() == valueOf(a, !plus) && valueOf(a, !plus) != valueOf(a, plus)) n -= 6 * weight;
        }
        if (Hustings.isPlayer(village, c.id())) {
            Hustings.Stand st = Hustings.of(village, c.id());
            if (st != null) for (Pledges.Pledge pl : st.pledges()) {
                MindGoals.Goal g = pl.kind() == Pledges.Kind.MIND ? MindGoals.goalOf(pl.arg()) : null;
                if (g == null) continue;
                int l = lean(village, g.axis) * (g.plus ? 1 : -1);
                n += Math.max(-3, Math.min(3, l / 20.0));
            }
        }
        return n;
    }

    // ------------------------------------------------------------------ the pages

    /** The pages (PlayerLife): wages by trade, and the town's mind. */
    static void pages(Map<String, PlayerLife.Page> pages) {
        pages.put("industry", new IndustryWages());
        pages.put("mind", new TownMindPage());
    }

    // ------------------------------------------------------------------ tests

    /** Tests: the debate's questions as asked tonight. */
    public static List<String> debateForTests(UUID village) {
        List<String> out = new ArrayList<>();
        CampaignTrail.Debate d = CampaignTrail.debate(village);
        if (d == null) return out;
        for (CampaignTrail.Question q : d.set) out.add(q.ask());
        return out;
    }

    /** Tests: the debate's questions this town would ask, as a list of asks with each question's axis. */
    public static List<String> questionsForTests(ServerLevel level, UUID village) {
        List<String> out = new ArrayList<>();
        List<CampaignTrail.Question> classic = new ArrayList<>(List.of(CampaignTrail.QUESTIONS));
        for (CampaignTrail.Question q : MindQuestions.debate(village, classic, level.getRandom())) {
            out.add((q.axis() == null ? "-" : q.axis().name()) + "|" + q.ask());
        }
        return out;
    }

    /** Tests: this player made the town's leader, as an election would (PlayerLeader.take), the elder its own. */
    public static void installForTests(ServerLevel level, Villages.Village v, ServerPlayer p) {
        long day = level.getDayTime() / 24000L;
        Villages.electElder(v.id(), p.getUUID(), p.getName().getString(), day, null);
        PlayerLeader.take(level, v, p.getUUID(), p.getName().getString(), List.of(), day);
        PlayerLeader.approval(v.id(), 50);
    }

    /** Tests: this player standing in an election called now, with these promises. */
    public static void standForTests(ServerLevel level, Villages.Village v, ServerPlayer p, List<Pledges.Pledge> pledges) {
        UUID id = v.id();
        long day = level.getDayTime() / 24000L;
        if (!Citizens.is(id, p.getUUID())) Ledger.addCitizen(id, p.getUUID(), p.getName().getString());
        Hustings.put(id, new Hustings.Stand(p.getUUID(), p.getName().getString(), pledges, day, false));
        Elections.Campaign c = Elections.campaign(id);
        if (c == null || c.counted) Elections.callForTests(level, v, day);
        c = Elections.campaign(id);
        if (c != null) Hustings.enterNow(c, id, p.getUUID());
    }

    /** Tests: the candidates of the election under way, "name|platform|pledge". */
    public static List<String> candidatesForTests(UUID village) {
        List<String> out = new ArrayList<>();
        Elections.Campaign c = Elections.campaign(village);
        if (c != null) for (Elections.Candidate k : c.candidates) out.add(k.name() + "|" + k.platform().name() + "|" + k.pledge());
        return out;
    }

    /** Tests: how a platform weighs with a voter in this town, for a candidate standing for this. */
    public static double electionLeanForTests(VillageFolkEntity voter, Values.Value platform) {
        return electionLean(voter, new Elections.Candidate(UUID.randomUUID(), "A", platform, platform, "x"));
    }

    /** Tests: how the first question of an end lands with this folk: {its own end's answer, the other end's}. */
    public static int[] landingsForTests(UUID village, VillageFolkEntity f, Ethos.Axis a, boolean plus) {
        CampaignTrail.Question q = MindQuestions.pool(a, plus).get(0);
        int toward = 0, away = 0;
        for (int i = 0; i < 3; i++) {
            if (q.lean()[i] == (plus ? 1 : -1)) toward = landing(village, f, q, i);
            if (q.lean()[i] == (plus ? -1 : 1)) away = landing(village, f, q, i);
        }
        return new int[]{ toward, away };
    }

}
