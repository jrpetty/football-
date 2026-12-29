package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.MayorConfig;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * [mayortrust] Who the town will let put its name forward for its leader: the one rule, kept here, that standing
 * (Hustings.stand), the campaign page's checklist (CampaignTrail), the Town Hall's report (GovReport), the influence page,
 * each form's way to the top (FormPaths.steps) and the player next in line where nobody votes (FormPaths.successor) all
 * read, so a screen never promises what the real check refuses.
 *
 * <p>Before a player may stand it must have earned the town's trust, not just its notice:
 * <ol>
 * <li><b>A citizen</b>, and <b>the town's own rules</b> (Government.standBarred: an elder, a master of the guild, a delegate
 *     where only they stand; nobody at all where nobody votes);</li>
 * <li><b>nothing owed</b>, not banished;</li>
 * <li><b>a clean record</b>: no conviction in the town's court in the last ten days, no case open against it (summoned,
 *     a warrant, held, on trial: Justice), not the accused on a detective's case (PlayerSuspects), and no scandal still talked
 *     of (Influence's Scandal);</li>
 * <li><b>time in town</b>: a citizen seven days at least (the day it became one is in the ledger);</li>
 * <li><b>the town's regard</b>: an honoured guest at least (Standing), where a friend of the town is enough for the
 *     council;</li>
 * <li><b>public service</b>: it has served the town in something first: a council seat, a post (CivicPosts), the jury roll,
 *     the militia, the watch's oath, a knight's seat, a master's title (once served, it counts after);</li>
 * <li><b>a nomination paper</b>: five living townsfolk at least, or a fifth of the grown folk if that is more (never more
 *     than the town has), each of whom trusts the player for itself (its own opinion, sixty or more), have put their name
 *     to it. Asked in talk ("Would you back me for mayor?"): a folk who trusts the player signs, one who does not says so.
 *     A backer whose trust later falls below the mark takes its name off again;</li>
 * <li><b>influence</b> of sixty (Influence).</li>
 * </ol>
 * Next in line where nobody votes (the reeve, the warden, a committee member, an officer) needs the same trust, and the
 * higher influence of succession (InfluenceMath.succeed) in place of the leader's. Every number is in the world's
 * mc_assistant-mayor-server.toml (MayorConfig). A leader in office keeps it: these are asked of one putting its name
 * forward, never of one already sitting.
 *
 * <p>The paper is kept in the town's ledger notes ("civic.nom": player~folk~name~day;...), the day each became a citizen
 * in "civic.since.&lt;player&gt;", and the first office served in "civic.served.&lt;player&gt;".
 */
public final class MayorPath {

    private MayorPath() {}

    /** What is asked, in the order a refusal names it. */
    public enum Need {
        CITIZEN("A citizen"), RULES("The town's own rules"), DEBTS("Nothing owed"), RECORD("A clean record"), DAYS("Time in town"),
        STANDING("The town's regard"), SERVICE("Public service"), BACKERS("A nomination paper"), INFLUENCE("Influence");

        public final String label;

        Need(String label) { this.label = label; }
    }

    /** One requirement: which, whether it is met, its line on a page, its progress ("4 of 7 days"), and the refusal where unmet. */
    public record Check(Need need, boolean met, String label, String progress, String detail, String refusal) {}

    /** One name on a nomination paper. */
    public record Backer(UUID id, String name, long day) {}

    // ------------------------------------------------------------------ the thresholds

    /** How far a folk must trust a player to back it. */
    public static int trustNeeded() {
        return MayorConfig.backerTrust();
    }

    /** The town's grown folk (the backers are asked of these). */
    static List<VillageFolkEntity> grown(UUID village) {
        List<VillageFolkEntity> out = new ArrayList<>();
        for (AssistantEntity a : Villages.folkOf(village)) if (a instanceof VillageFolkEntity f && !f.isBaby() && !f.isShowcase()) out.add(f);
        return out;
    }

    /** How many must back a nomination here. */
    public static int backersNeeded(UUID village) {
        return InfluenceMath.backersNeeded(grown(village).size(), MayorConfig.backersMin(), MayorConfig.backersShare());
    }

    /** The influence next in line needs, above the leader's. */
    public static int succeedNeeds() {
        return InfluenceMath.succeed(Influence.leaderNeeds());
    }

    // ------------------------------------------------------------------ time in town

    /** The day the player became a citizen here (an old citizen: the day it signed the book, or today, the first time asked). */
    public static long citizenSince(ServerLevel level, UUID village, UUID player) {
        String s = Ledger.note(village, "civic.since." + player);
        if (s != null && !s.isEmpty()) {
            try { return Long.parseLong(s.trim()); } catch (NumberFormatException ignored) { }
        }
        long day = Civics.day(level);
        if (!Citizens.is(village, player)) return day;
        long reg = Belonging.registeredDay(village, player);
        long since = reg >= 0 && reg <= day ? reg : day;
        Ledger.note(village, "civic.since." + player, Long.toString(since));
        return since;
    }

    /** Whole days a citizen here (0 for one who is not). */
    public static int citizenDays(ServerLevel level, UUID village, UUID player) {
        if (!Citizens.is(village, player)) return 0;
        return (int) Math.max(0, Civics.day(level) - citizenSince(level, village, player));
    }

    /** For a test or the staging: the day the player became a citizen. */
    public static void citizenSinceForTests(UUID village, UUID player, long day) {
        Ledger.note(village, "civic.since." + player, Long.toString(day));
    }

    // ------------------------------------------------------------------ public service

    /** What the player serves the town as now, in words, each its own. */
    static List<String> serving(UUID village, UUID player) {
        List<String> out = new ArrayList<>();
        if (CouncilChamber.isCouncillor(village, player)) out.add("a councillor");
        for (CivicPosts.Post p : CivicPosts.of(village, player)) if (p != CivicPosts.Post.COUNCILLOR) out.add("the " + p.words);
        if (PlayerLeader.leads(village, player)) out.add("the town's " + Government.title(village));
        String rec = Ledger.note(village, "civic.record." + player);
        if (rec != null && !rec.isEmpty() && !PlayerLeader.leads(village, player)) out.add("a former " + Government.title(village));
        if (Knights.isKnight(village, player)) out.add("a knight");
        String trade = PlayerTrades.title(player);
        if (trade != null && trade.startsWith("Master")) out.add("a " + trade.toLowerCase(Locale.ROOT));
        if (Belonging.onJuryRoll(village, player)) out.add("on the jury roll");
        if (Belonging.inMilitia(village, player)) out.add("in the militia");
        if (PlayerLaw.sworn(village, player)) out.add("sworn to the watch");
        return out;
    }

    /** A post given (CivicPosts.grant): the town remembers it was served, after the post is gone. */
    static void served(UUID village, UUID player, String what) {
        String was = Ledger.note(village, "civic.served." + player);
        if (was == null || was.isEmpty()) Ledger.note(village, "civic.served." + player, what.replace(";", ","));
    }

    /** How the player has served the town (now, or once), in words; null if never. */
    @Nullable
    public static String service(UUID village, UUID player) {
        List<String> now = serving(village, player);
        if (!now.isEmpty()) {
            served(village, player, now.get(0));
            return String.join(", ", now);
        }
        String was = Ledger.note(village, "civic.served." + player);
        return was == null || was.isEmpty() ? null : "once " + was;
    }

    // ------------------------------------------------------------------ a clean record

    /** Why the record is not clean enough to stand, as {progress, refusal}; null if it is. */
    @Nullable
    static String[] recordBar(ServerLevel level, UUID village, UUID player, String title) {
        long day = Civics.day(level);
        int clean = MayorConfig.cleanRecordDays();
        String town = Villages.name(village);
        long last = Long.MIN_VALUE;
        String what = "";
        for (String cv : Justice.convictions(player)) {
            String[] q = cv.split("\\|");
            if (q.length < 4 || !q[q.length - 1].equals(town)) continue;
            try {
                long d = Long.parseLong(q[0]);
                if (d > last) {
                    last = d;
                    Justice.Charge c = Justice.Charge.named(q[1]);
                    what = c != null ? c.word : q[1].toLowerCase(Locale.ROOT);
                }
            } catch (NumberFormatException ignored) { }
        }
        if (last != Long.MIN_VALUE && day - last < clean) {
            long from = last + clean;
            return new String[]{ "convicted on day " + last,
                "Stand for " + title + "? You were convicted of " + what + " here on day " + last + ". The town likes " + clean
                    + " clean days between a conviction and a candidacy: stand from day " + from + ", and keep your nose clean till then." };
        }
        for (Justice.JCase c : Justice.namedAgainst(player)) {
            if (!c.village.equals(village)) continue;
            return new String[]{ c.stage.words,
                "Not with a case open against you: the " + c.charge.word + ", " + c.stage.words + ". Answer it in court first; a candidate "
                    + "with a warrant out makes for an awkward hustings." };
        }
        for (Mystery m : Detective.all()) {
            if (!m.status().current() || !village.equals(m.village) || !player.equals(m.accused())) continue;
            return new String[]{ "accused on a case",
                "Not while the watch has you down as the accused in its case of " + m.title().toLowerCase(Locale.ROOT)
                    + ". Clear your name first; the town can wait." };
        }
        int scandal = Influence.of(level, village, player).of(Influence.Source.SCANDAL);
        if (scandal < 0) {
            return new String[]{ "a scandal (" + scandal + ")",
                "Not while the town is still talking about you (a scandal, " + scandal + " to your influence). Talk dies down at a point a "
                    + "day; keep your head down until it has." };
        }
        return null;
    }

    // ------------------------------------------------------------------ the nomination paper

    /** Every nomination in the town: player to its backers, in the order they signed. */
    static Map<UUID, List<Backer>> papers(UUID village) {
        Map<UUID, List<Backer>> out = new java.util.LinkedHashMap<>();
        String s = Ledger.note(village, "civic.nom");
        if (s == null || s.isEmpty()) return out;
        for (String one : s.split(";")) {
            String[] q = one.split("~", -1);
            if (q.length < 4) continue;
            try {
                out.computeIfAbsent(UUID.fromString(q[0]), k -> new ArrayList<>()).add(new Backer(UUID.fromString(q[1]), q[2], Long.parseLong(q[3])));
            } catch (RuntimeException ignored) { }
        }
        return out;
    }

    static void save(UUID village, Map<UUID, List<Backer>> all) {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<UUID, List<Backer>> e : all.entrySet()) {
            for (Backer b : e.getValue()) {
                if (sb.length() > 0) sb.append(';');
                sb.append(e.getKey()).append('~').append(b.id()).append('~').append(b.name().replace("~", "-").replace(";", ",")).append('~').append(b.day());
            }
        }
        Ledger.note(village, "civic.nom", sb.toString());
    }

    /** The names on the player's paper, whether they count now or not. */
    public static List<Backer> paper(UUID village, UUID player) {
        return papers(village).getOrDefault(player, List.of());
    }

    /**
     * The backers who count now: living, about the town, and still trusting the player. One whose trust has fallen below
     * the mark takes its name off (and the player hears of it); one away just now is kept, but not counted.
     */
    public static List<Backer> backers(ServerLevel level, UUID village, UUID player) {
        Map<UUID, List<Backer>> all = papers(village);
        List<Backer> mine = all.get(player);
        List<Backer> out = new ArrayList<>();
        if (mine == null || mine.isEmpty()) return out;
        int trust = trustNeeded();
        boolean changed = false;
        for (java.util.Iterator<Backer> it = mine.iterator(); it.hasNext(); ) {
            Backer b = it.next();
            VillageFolkEntity f = Elections.loaded(village, b.id());
            if (f == null) continue;
            if (f.persona().affinity(player) < trust) {
                it.remove();
                changed = true;
                withdrawn(level, village, player, f);
                continue;
            }
            out.add(b);
        }
        if (changed) save(village, all);
        return out;
    }

    /** A backer takes its name off: the chronicle has it, the folk remembers, the player is told (if it is about). */
    static void withdrawn(ServerLevel level, UUID village, UUID player, VillageFolkEntity f) {
        long day = Civics.day(level);
        String pname = nameOf(level, village, player);
        String said = say(level.getRandom(), Line.WITHDRAW, pname, Government.title(village));
        Villages.tell(village, day, f.displayNameCap() + " took their name off " + pname + "'s nomination paper");
        f.persona().remember(day, "I took my name off " + pname + "'s paper", 2);
        Player p = level.getPlayerByUUID(player);
        if (p != null) {
            p.sendSystemMessage(Component.literal(f.displayNameCap() + " has taken their name off your nomination paper in " + Villages.name(village)
                + ": \"" + said + "\"").withStyle(ChatFormatting.GOLD));
        }
    }

    static String nameOf(ServerLevel level, UUID village, UUID player) {
        Player p = level.getPlayerByUUID(player);
        if (p != null) return p.getName().getString();
        String n = Ledger.citizens(village).get(player);
        return n != null ? n : "a player";
    }

    /** Every town's papers looked over (PlayerCivic.tick): backers who no longer trust their player withdraw. */
    static void sweep(ServerLevel level, UUID village) {
        for (UUID player : new ArrayList<>(papers(village).keySet())) backers(level, village, player);
    }

    /** [belong94] The grown folk nearest to trusting the player enough to sign, not on the paper yet: the warmest first. */
    static List<VillageFolkEntity> nearly(UUID village, UUID player) {
        java.util.Set<UUID> on = new java.util.HashSet<>();
        for (Backer b : paper(village, player)) on.add(b.id());
        List<VillageFolkEntity> l = grown(village);
        l.removeIf(f -> on.contains(f.getUUID()) || !f.persona().knows(player) || f.persona().affinity(player) <= 0);
        l.sort((a, b) -> Integer.compare(b.persona().affinity(player), a.persona().affinity(player)));
        return l.size() > 5 ? l.subList(0, 5) : l;
    }

    /** [belong94] Who to ask for a name, and who to be kinder to first: finding them was guesswork, folk by folk. */
    static void nearlyRows(LifePage page, UUID village, UUID player) {
        List<VillageFolkEntity> l = nearly(village, player);
        page.heading("Who might sign for you");
        if (l.isEmpty()) {
            page.text("Nobody else knows you well enough yet. Work shifts, talk with folk, help where they ask: they come round.", 4);
            return;
        }
        int trust = trustNeeded();
        for (VillageFolkEntity f : l) {
            int a = f.persona().affinity(player);
            page.row(new net.minecraft.world.item.ItemStack(a >= trust ? net.minecraft.world.item.Items.LIME_DYE : net.minecraft.world.item.Items.GRAY_DYE), f.displayNameCap(),
                    a >= trust ? "Trusts you enough. Ask: \"Would you back me for " + Government.title(village) + "?\"" : "Trusts you " + a + " of " + trust
                        + ": a talk each day, a gift, a good turn.", "")
                .button("Show me", "showfolk", LifePage.args("who", f.getUUID().toString()));
        }
    }

    /** "Would you back me for mayor?" said to a folk: one who trusts the player puts its name to the paper; one who doesn't says so. */
    public static String askBacking(VillageFolkEntity f, Player p) {
        UUID village = f.ownerId();
        if (village == null || !(f.level() instanceof ServerLevel level)) return "Back you for what? I've no town.";
        UUID me = p.getUUID();
        String name = p.getName().getString(), title = Government.title(village);
        if (f.isBaby()) return "Ask a grown-up. My name isn't worth the ink yet.";
        if (PlayerLeader.leads(village, me)) return "You're our " + title + " already. Signing for you now would just be flattery.";
        if (!Citizens.is(village, me)) return "I'd only put my name to a citizen. Ask to live here first.";
        Elections.Campaign c = Elections.campaign(village);
        if (c != null && !c.counted) for (Elections.Candidate k : c.candidates) {
            if (k.id().equals(f.getUUID())) return "I'm after the chair myself. I'll not be signing for the competition.";
        }
        long day = Civics.day(level);
        List<Backer> counted = backers(level, village, me);           // the paper as it stands (any who've cooled struck off)
        for (Backer b : paper(village, me)) {
            if (b.id().equals(f.getUUID())) return "My name's on your paper already, " + name + ". Once is plenty.";
        }
        int aff = f.persona().affinity(me), trust = trustNeeded();
        if (aff < trust) return say(level.getRandom(), aff < trust / 2 ? Line.NO_STRANGER : Line.NO_ALMOST, name, title);
        Map<UUID, List<Backer>> all = papers(village);
        all.computeIfAbsent(me, k -> new ArrayList<>()).add(new Backer(f.getUUID(), f.displayNameCap(), day));
        save(village, all);
        f.persona().remember(day, "I put my name to " + name + "'s nomination", 2);
        int have = counted.size() + 1, want = backersNeeded(village);
        return say(level.getRandom(), Line.YES, name, title) + (have < want ? " (" + have + " of the " + want + (want == 1 ? " backer" : " backers") + " you need.)"
            : " (" + have + " names on your paper; " + want + " was all you needed.)");
    }

    /** For a test or the staging: a folk's name put on the paper, as though it had signed. */
    public static void backForTests(UUID village, UUID player, VillageFolkEntity f, long day) {
        Map<UUID, List<Backer>> all = papers(village);
        List<Backer> mine = all.computeIfAbsent(player, k -> new ArrayList<>());
        for (Backer b : mine) if (b.id().equals(f.getUUID())) return;
        mine.add(new Backer(f.getUUID(), f.displayNameCap(), day));
        save(village, all);
    }

    // ------------------------------------------------------------------ the rule

    /**
     * Every requirement, met or not, for the page and for the check: to stand for leader ({@code successor} false), or to
     * be next in line where nobody votes (true: the town's own rules are its post, and the influence is succession's).
     */
    public static List<Check> checks(ServerLevel level, UUID village, UUID player, boolean successor) {
        List<Check> out = new ArrayList<>();
        String title = Government.title(village), town = Villages.name(village);
        long day = Civics.day(level);
        boolean citizen = Citizens.is(village, player);
        out.add(new Check(Need.CITIZEN, citizen, "A citizen of " + town, citizen ? "yes" : "no",
            citizen ? "" : "The Town Hall's Citizen tab, or \"May I live here?\" to any folk.",
            "Only a citizen of " + town + " may stand. Ask to live here first."));
        if (!successor) {
            String barred = Government.standBarred(level, village, player);
            if (barred != null) out.add(new Check(Need.RULES, false, "The town's own rules", "", barred, barred));
        }
        boolean owes = Laws.owes(village, player) > 0 || Laws.banished(village, player, day);
        out.add(new Check(Need.DEBTS, !owes, "Nothing owed", owes ? "owing" : "clear", owes ? "Settle your fines and taxes at the Town Hall." : "",
            "Not while you owe the town. Settle up at the Town Hall first: a candidate in debt is a gift to its rivals."));
        String[] rec = recordBar(level, village, player, title);
        int clean = MayorConfig.cleanRecordDays();
        out.add(new Check(Need.RECORD, rec == null, "A clean record", rec == null ? "clean" : rec[0],
            rec == null ? "No conviction here in " + clean + " days, no case open, no scandal." : rec[1], rec == null ? "" : rec[1]));
        int needDays = MayorConfig.citizenDays(), days = citizenDays(level, village, player);
        long from = citizen ? citizenSince(level, village, player) + needDays : -1;
        out.add(new Check(Need.DAYS, citizen && days >= needDays, "A citizen " + needDays + " days", Math.min(days, needDays) + " of " + needDays + " days",
            citizen ? (days >= needDays ? "A citizen since day " + citizenSince(level, village, player) + "." : "From day " + from + ".") : "Become a citizen first.",
            "You've been a citizen " + days + (days == 1 ? " day" : " days") + ". The town wants " + needDays + " before it trusts anyone with the chair"
                + (citizen ? ": stand from day " + from + "." : ".")));
        Standing.Title want = MayorConfig.leaderStanding();
        Standing.View view = Standing.of(village, player, level.getGameTime());
        boolean regard = view.title().atLeast(want);
        out.add(new Check(Need.STANDING, regard, capital(want.words) + " of the town", view.title().words,
            "The town counts you " + view.title().words + ".",
            "Stand for " + title + "? The town counts you " + view.title().words + ", and it wants " + want.words + " at least near the chair. "
                + "Keep at it: talk with folk, help them, bring them what they like."));
        if (MayorConfig.serviceFirst()) {
            String served = service(village, player);
            out.add(new Check(Need.SERVICE, served != null, "Served the town", served != null ? "yes" : "not yet",
                served != null ? capital(served) + "." : "A council seat, a post, the jury roll, the militia, the watch's oath or a master's title.",
                "Stand for " + title + "? You've never served the town in anything. Sit on the council, take a post, put your name on the jury "
                    + "roll, join the militia or swear to the watch (the Town Hall's Duties tab), or earn a master's title first."));
        }
        List<Backer> backers = backers(level, village, player);
        int need = backersNeeded(village), have = backers.size();
        List<String> names = new ArrayList<>();
        for (Backer b : backers) if (names.size() < 4) names.add(b.name());
        String list = names.isEmpty() ? "" : ": " + String.join(", ", names) + (have > 4 ? " and " + (have - 4) + " more" : "");
        out.add(new Check(Need.BACKERS, have >= need, "Nominated by " + need + " townsfolk", have + " of " + need + " backers" + list,
            "Folk who trust you (" + trustNeeded() + "+): ask \"Would you back me for " + title + "?\". A backer who cools on you withdraws.",
            "Stand for " + title + "? Your nomination paper has " + have + " of the " + need + " names it needs" + list + ". Ask the folk who trust "
                + "you: \"Would you back me for " + title + "?\". The rest will tell you to your face."));
        int infl = Influence.score(level, village, player), needInfl = successor ? succeedNeeds() : Influence.leaderNeeds();
        out.add(new Check(Need.INFLUENCE, infl >= needInfl, "Influence " + needInfl, infl + " of " + needInfl,
            "Your influence page says where it comes from and how to earn more.",
            "Stand for " + title + "? You don't count for enough here yet: influence " + infl + " of the " + needInfl
                + " a candidate needs. Your influence page (the Town Hall's Duties tab) says where it comes from and how to earn more."));
        return out;
    }

    /** The first requirement unmet, said plainly, with the others still to do named after it; null if none. */
    @Nullable
    static String refusal(List<Check> checks) {
        Check first = null;
        List<String> rest = new ArrayList<>();
        for (Check c : checks) {
            if (c.met()) continue;
            if (first == null) first = c;
            else rest.add(c.need().label.toLowerCase(Locale.ROOT));
        }
        if (first == null) return null;
        return rest.isEmpty() || first.need() == Need.RULES ? first.refusal()
            : first.refusal() + " Still to do besides: " + String.join(", ", rest) + ". The campaign page has the whole list.";
    }

    /**
     * May this player stand for the town's leader? Null if it may, else why not, said as the town would. The one rule
     * (Hustings.stand, the campaign page, the Town Hall's report); the hustings' own procedure (two days after a withdrawal,
     * at the board) is Hustings'.
     */
    @Nullable
    public static String leaderBarred(ServerLevel level, UUID village, UUID player) {
        return refusal(checks(level, village, player, false));
    }

    /** May this player be next in line where nobody votes (FormPaths.successor)? Null if it may. */
    @Nullable
    public static String successorBarred(ServerLevel level, UUID village, UUID player) {
        return refusal(checks(level, village, player, true));
    }

    /** The checks as rows on a page: a tick or a cross, the line, what to do, and the progress. Returns how many are met. */
    static int show(LifePage page, List<Check> checks) {
        int met = 0;
        for (Check c : checks) {
            if (c.met()) met++;
            page.row(new ItemStack(c.met() ? Items.LIME_DYE : Items.GRAY_DYE), (c.met() ? "✔ " : "✘ ") + c.label(), c.detail(), c.progress());
        }
        return met;
    }

    // ------------------------------------------------------------------ the staging

    /**
     * For the operators' staging (/village mayorstage, /village civic stage) and the tests: the player made a candidate
     * the town would let stand: a citizen long enough, on the jury roll if it has served in nothing, the town's regard,
     * the warmest folk trusting it enough to have signed its paper, and influence enough (days of work put down).
     */
    public static List<String> stage(ServerLevel level, UUID village, UUID player, String name) {
        List<String> out = new ArrayList<>();
        long day = Civics.day(level);
        if (!Citizens.is(village, player)) Ledger.addCitizen(village, player, name);
        int needDays = MayorConfig.citizenDays();
        if (citizenDays(level, village, player) < needDays) citizenSinceForTests(village, player, day - needDays);
        if (MayorConfig.serviceFirst() && service(village, player) == null) Belonging.setJuryRoll(village, player, true);
        List<VillageFolkEntity> folk = grown(village);
        int floor = MayorConfig.leaderStanding().atLeast(Standing.Title.HERO) ? 60 : 40;
        for (VillageFolkEntity f : folk) {
            f.ensurePersona();
            f.persona().met(player);
            warm(f, player, name, floor);
        }
        folk.sort((a, b) -> Integer.compare(b.persona().affinity(player), a.persona().affinity(player)));
        int want = backersNeeded(village), target = Math.min(100, trustNeeded() + 5);
        for (int i = 0; i < folk.size() && i < want; i++) {
            warm(folk.get(i), player, name, target);
            backForTests(village, player, folk.get(i), day);
        }
        Standing.stir(village, player);
        Influence.stir(village, player);
        boolean successor = !Government.holdsElections(village);
        int needInfl = successor ? succeedNeeds() : Influence.leaderNeeds();
        for (int i = 0; i < 4 && Influence.score(level, village, player) < needInfl; i++) {
            Influence.workedForTests(level, village, player, 4);
            Influence.stir(village, player);
        }
        out.add("citizen " + citizenDays(level, village, player) + " days");
        out.add("backers " + backers(level, village, player).size() + " of " + want);
        out.add("served: " + service(village, player));
        out.add(Influence.line(level, village, player));
        String barred = successor ? successorBarred(level, village, player) : leaderBarred(level, village, player);
        out.add(barred == null ? (successor ? "next in line" : "may stand") : "still barred: " + barred);
        return out;
    }

    static void warm(VillageFolkEntity f, UUID player, String name, int to) {
        for (int i = 0; i < 6 && f.persona().affinity(player) < to; i++) f.persona().feelFor(player, name, to - f.persona().affinity(player));
    }

    // ------------------------------------------------------------------ what the folk say

    /** The folk's words on a nomination: dry, and never twice the same if it can help it. "{n}" the player, "{t}" the title. */
    public enum Line { YES, NO_STRANGER, NO_ALMOST, WITHDRAW }

    private static final Map<Line, String[]> LINES = new EnumMap<>(Line.class);

    static {
        LINES.put(Line.YES, new String[]{
            "Go on, then. Where do I sign?",
            "You've been decent to me, {n}. My name's yours for the paper.",
            "I'll put my name to it. Don't make me regret the ink.",
            "Fine. If anyone asks, I was sober and I meant it.",
            "Yes. Somebody ought to try, and you've not done badly here.",
            "Hand it over. I'll sign before I think better of it.",
            "My name on your paper, then. Mind you earn it.",
            "I'll back you. That's for the asking, mind, not for the chair. The chair you'll have to win." });
        LINES.put(Line.NO_STRANGER, new String[]{
            "Back you? I couldn't pick you out of a crowd of two.",
            "I don't sign things for folk I barely know. Try saying good morning first.",
            "My name's about all I own. I'm not lending it to a stranger.",
            "No. Ask me again when I've had a reason to say yes.",
            "You'll want folk who know you for that. I'm not one of them.",
            "I'd sooner sign for the weather. At least I know what it's done for me.",
            "Not a chance, {n}. We've hardly spoken." });
        LINES.put(Line.NO_ALMOST, new String[]{
            "I like you well enough. Well enough isn't a signature.",
            "Not yet. Give it time; I'm slow to put my name to anything.",
            "You're getting there, {n}. Getting there isn't there.",
            "Ask me in a week. If I still like you then, maybe.",
            "I'd want to trust whoever sits in that chair. I'm not there with you yet.",
            "Close. But I signed for the wrong one once, and I still hear about it.",
            "Do a bit more for the town and ask me again. It's not no for ever." });
        LINES.put(Line.WITHDRAW, new String[]{
            "I've thought better of it. Take my name off your paper.",
            "I signed for the {n} I thought I knew. Strike me out.",
            "My name's coming off that paper. You know why.",
            "I'm withdrawing my backing. Don't take it personally. Do take it seriously.",
            "Cross me out, {n}. I'll not be answerable for you.",
            "I backed you in good faith. That's run out." });
    }

    static String say(RandomSource r, Line k, String name, String title) {
        String[] all = LINES.get(k);
        return all[r.nextInt(all.length)].replace("{n}", name).replace("{t}", capital(title));
    }

    /** How many ways each thing is said (the tests hold every one to six). */
    public static int ways(Line k) {
        return LINES.get(k).length;
    }

    static String capital(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }
}
