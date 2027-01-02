package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.McAssistantMod;
import com.jrpetty.mcassistant.MayorConfig;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [mayor] A player's influence in a town: how much sway it has there, and where the sway comes from. It is not a second
 * opinion of the player beside the town's (Standing, TownOpinion): it is worked out from that, and from what the player
 * has done for and in the town, each part capped so no one thing buys a town.
 *
 * <p><b>What earns it.</b> The town's good opinion (half the standing score, forty at most); belonging (on the town's book,
 * a citizen, the days since); work (two a day worked at a job here, five a business owned, one a hand it employs); taxes
 * paid in full; giving (coin to the public works, goods brought in on the town's wanted orders and quests); deeds the folk
 * saw (a raid fought off, monsters put down near the houses, a folk pulled out of trouble, an oath to the watch, a bounty
 * brought in); friends (two for every folk who counts the player a close friend) and endorsements (from the folk the town
 * listens to, and from other players of standing); the offices held (councillor, a post the leader gives, a knight's
 * seat, the leader's own chair; a master's title; the jury roll and the militia); property (houses, premises, land); a
 * family (married into a town family, and children); and one's word kept, as leader, promise by promise.
 *
 * <p><b>What loses it.</b> Crimes on the town's books and convictions in its court; debts unpaid (fines, taxes, the debts
 * ledger); promises broken; a scandal (a bribe found out, an arrest in office); and being away: two days' grace, then what
 * was earned by work, giving and deeds fades by a tenth a day, and a point a day besides, fifteen at most.
 *
 * <p><b>What it opens</b> (InfluenceMath): twenty, a post the leader may give, and an endorsement folk will hear; thirty,
 * an endorsement of another player; thirty-five, standing for the council (or asking the elders, the masters or the town for
 * a seat where it has no council election); sixty, standing for the town's leader; sixty-five, being next in line in a town
 * that does not vote. Influence alone is not enough for either of the last two: the town's trust is asked besides
 * ([mayortrust] MayorPath: time as a citizen, its regard, service, a clean record, a nomination paper). Shown on the
 * player's page (InfluencePage) with its parts and the next few things to do.
 *
 * <p>Kept in the town's ledger notes: what was earned ("infl.<player>": work days, giving, deeds, scandal, when last seen
 * and last faded) and the endorsements ("infl.endorse").
 */
@EventBusSubscriber(modid = McAssistantMod.MODID)
public final class Influence {

    private Influence() {}

    public enum Source {
        NAME("Good name", "what the folk who know you think of you", Items.PLAYER_HEAD, true),
        BELONGING("Belonging", "on the town's book, a citizen, and the days since", Items.BLUE_BANNER, true),
        WORK("Work", "days worked here, a business owned, hands employed", Items.IRON_PICKAXE, true),
        TAXES("Taxes", "taxes and the tithe paid in full", Items.GOLD_NUGGET, true),
        GIVING("Giving", "coin to the public works, goods for the town's orders", Items.EMERALD, true),
        DEEDS("Deeds", "raids fought off, monsters cleared, folk rescued, bounties brought in", Items.IRON_SWORD, true),
        FRIENDS("Friends and backing", "close friends here, and endorsements", Items.POPPY, true),
        MANNERS("Friends and manners", "folk you know across the town, and how you speak to them", Items.SUNFLOWER, true),   // [mayormind] Manners
        OFFICE("Offices held", "councillor, an appointed post, a knight's seat, a master's title", Items.WRITABLE_BOOK, true),
        PROPERTY("Property", "houses, premises and land held here", Items.OAK_DOOR, true),
        FAMILY("Family", "married into a town family, and children", Items.CAKE, true),
        WORD("Your word", "promises kept and broken in office", Items.PAPER, true),
        CRIMES("Crimes", "offences on the town's books and convictions", Items.IRON_BARS, false),
        DEBTS("Debts", "fines, taxes and debts unpaid", Items.REDSTONE, false),
        SCANDAL("Scandal", "a bribe found out, an arrest in office", Items.INK_SAC, false),
        ABSENCE("Absence", "days away from the town", Items.CLOCK, false);

        public final String label, why;
        public final Item icon;
        public final boolean gain;

        Source(String label, String why, Item icon, boolean gain) {
            this.label = label;
            this.why = why;
            this.icon = icon;
            this.gain = gain;
        }

        public ItemStack stack() {
            return new ItemStack(icon);
        }
    }

    /** One part of the score: its source, its points, and what made them, in a few words. */
    public record Part(Source source, int points, String detail) {}

    /** A player's influence in a town: the total, its parts (biggest first), what it is called, and the next steps. */
    public record View(int total, List<Part> parts, String title, List<String> next) {
        public int of(Source s) {
            for (Part p : parts) if (p.source() == s) return p.points();
            return 0;
        }
    }

    /** One endorsement: who gave it (a folk or a player), to whom, on which day. */
    public record Endorsement(UUID by, String byName, UUID player, long day, boolean byPlayer) {}

    /** How long an endorsement is remembered. */
    public static final int ENDORSE_DAYS = 20;

    private record Cached(View view, long until) {}

    private static final Map<String, Cached> CACHE = new ConcurrentHashMap<>();
    /** The day each player was last written down as seen in each town (so it is written once a day). */
    private static final Map<String, Long> SEEN = new ConcurrentHashMap<>();

    public static void resetForTests() {
        CACHE.clear();
        SEEN.clear();
    }

    /** Every cached view forgotten (a test, after it has changed what the town thinks). */
    public static void forget() {
        CACHE.clear();
    }

    /** Forget the cached view, so a change is felt at once. */
    public static void stir(UUID village, UUID player) {
        CACHE.remove(village + "/" + player);
    }

    // ------------------------------------------------------------------ the thresholds, as the config sets them

    public static int leaderNeeds() {
        return MayorConfig.leaderInfluence();
    }

    public static int councilNeeds() {
        return MayorConfig.councilInfluence();
    }

    // ------------------------------------------------------------------ what was earned, kept with the town

    static Map<String, Double> book(UUID village, UUID player) {
        Map<String, Double> m = new LinkedHashMap<>();
        String s = Ledger.note(village, "infl." + player);
        if (s == null || s.isEmpty()) return m;
        for (String one : s.split(";")) {
            int eq = one.indexOf('=');
            if (eq <= 0) continue;
            try { m.put(one.substring(0, eq), Double.parseDouble(one.substring(eq + 1))); } catch (NumberFormatException ignored) { }
        }
        return m;
    }

    static void save(UUID village, UUID player, Map<String, Double> m) {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, Double> e : m.entrySet()) {
            if (sb.length() > 0) sb.append(';');
            double v = e.getValue();
            sb.append(e.getKey()).append('=').append(v == Math.rint(v) ? Long.toString((long) v) : String.format(java.util.Locale.ROOT, "%.2f", v));
        }
        Ledger.note(village, "infl." + player, sb.toString());
    }

    /** What was earned by work, giving and deeds, faded for the days the player has been away, written back. */
    static Map<String, Double> faded(UUID village, UUID player, long day) {
        day = PlayerAway.dayFor(player, day);                               // [belong94] logged off: the days don't run against them
        Map<String, Double> m = book(village, player);
        long seen = m.getOrDefault("seen", -1.0).longValue();
        long dec = m.getOrDefault("dec", (double) day).longValue();
        if (seen >= 0 && day > dec) {
            for (String k : new String[]{ "workdays", "giving", "goods", "deeds", "letters" }) {   // [wpd] letters printed
                if (m.containsKey(k)) m.put(k, InfluenceMath.decayed(m.get(k), seen, dec, day));
            }
        }
        // A scandal is forgotten slowly, present or not: a point a day.
        if (m.containsKey("scandal") && day > dec) m.put("scandal", Math.max(0, m.get("scandal") - (day - dec)));
        if (day > dec || !m.containsKey("dec")) {
            m.put("dec", (double) day);
            save(village, player, m);
        }
        return m;
    }

    /** [belong94] Back in the game after so many days the town held things as they were: the days put on what was dated. */
    static void shift(UUID village, UUID player, long days) {
        Map<String, Double> m = book(village, player);
        if (m.isEmpty() || days <= 0) return;
        for (String k : new String[]{ "seen", "dec" }) if (m.containsKey(k)) m.put(k, m.get(k) + days);
        save(village, player, m);
        stir(village, player);
    }

    static void add(UUID village, UUID player, String key, double n, long day) {
        Map<String, Double> m = faded(village, player, day);
        m.merge(key, n, Double::sum);
        save(village, player, m);
        stir(village, player);
    }

    // ------------------------------------------------------------------ the hooks: what the rest of the mod tells us

    /** Coin earned in a town (Earnings.record): a job's wages count a day worked; the town's orders count as goods given; a bounty a deed. */
    public static void earned(Player p, @Nullable UUID village, Earnings.Source src, int coins) {
        if (village == null || coins <= 0 || !(p.level() instanceof ServerLevel level)) return;
        long day = Civics.day(level);
        switch (src) {
            case SHIFT -> {
                Map<String, Double> m = faded(village, p.getUUID(), day);
                if (m.getOrDefault("lastwork", -1.0).longValue() == day) return;
                m.put("lastwork", (double) day);
                m.merge("workdays", 1.0, Double::sum);
                save(village, p.getUUID(), m);
                stir(village, p.getUUID());
            }
            case WANTED, QUEST, CONTRACT -> add(village, p.getUUID(), "goods", Math.min(4, coins / 4.0), day);
            case BOUNTY -> add(village, p.getUUID(), "deeds", 3, day);
            default -> { }
        }
    }

    /** Coin given to the town (PublicFund.donate, the influence page's own "give"): half a point a coin. */
    public static void gave(ServerLevel level, UUID village, UUID player, int coins) {
        if (coins > 0) add(village, player, "giving", coins / 2.0, Civics.day(level));
    }

    /** [wpd] A letter of the player's printed in a town's paper (Press): two points, faded like giving while away. */
    public static void published(ServerLevel level, UUID village, UUID player) {
        add(village, player, "letters", 2, Civics.day(level));
    }

    /** A scandal: so many points off, forgotten at a point a day. */
    public static void scandal(ServerLevel level, UUID village, UUID player, int points) {
        add(village, player, "scandal", points, Civics.day(level));
    }

    /** For a test or the staging: work days put down as though worked. */
    public static void workedForTests(ServerLevel level, UUID village, UUID player, int days) {
        add(village, player, "workdays", days, Civics.day(level));
    }

    /** For a test: an endorsement put down as given. */
    public static void endorseForTests(UUID village, UUID by, String byName, UUID player, long day, boolean byPlayer) {
        endorse(village, by, byName, player, day, byPlayer);
    }

    /** For a test: [belong94] so much of something earned, as it stands on a day. */
    public static double earnedForTests(UUID village, UUID player, String key, long day) {
        return faded(village, player, day).getOrDefault(key, 0.0);
    }

    /** For a test: the day the player was last seen in the town. */
    public static void seenForTests(UUID village, UUID player, long day) {
        Map<String, Double> m = book(village, player);
        m.put("seen", (double) day);
        save(village, player, m);
        SEEN.remove(village + "/" + player);
        stir(village, player);
    }

    /** Every five seconds: each player in a town is written down as seen there (once a day). */
    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post e) {
        if (e.getServer().getTickCount() % 100 != 37) return;
        for (ServerPlayer p : e.getServer().getPlayerList().getPlayers()) {
            if (p.isSpectator()) continue;
            Villages.Village v = Villages.nearest(p.serverLevel(), p.blockPosition(), Villages.VILLAGE_RANGE);
            if (v == null) continue;
            long day = Civics.day(p.serverLevel());
            String key = v.id() + "/" + p.getUUID();
            if (SEEN.getOrDefault(key, -1L) == day) continue;
            SEEN.put(key, day);
            Map<String, Double> m = faded(v.id(), p.getUUID(), day);
            m.put("seen", (double) day);
            save(v.id(), p.getUUID(), m);
            stir(v.id(), p.getUUID());
        }
    }

    // ------------------------------------------------------------------ endorsements

    public static List<Endorsement> endorsements(UUID village) {
        List<Endorsement> out = new ArrayList<>();
        String s = Ledger.note(village, "infl.endorse");
        if (s == null || s.isEmpty()) return out;
        for (String one : s.split(";")) {
            String[] q = one.split("~", -1);
            if (q.length < 5) continue;
            try {
                out.add(new Endorsement(UUID.fromString(q[0]), q[1], UUID.fromString(q[2]), Long.parseLong(q[3]), "P".equals(q[4])));
            } catch (RuntimeException ignored) { }
        }
        return out;
    }

    /** The endorsements a player holds here, still remembered. */
    public static List<Endorsement> endorsementsOf(UUID village, UUID player, long day) {
        List<Endorsement> out = new ArrayList<>();
        for (Endorsement e : endorsements(village)) if (e.player().equals(player) && day - e.day() <= ENDORSE_DAYS) out.add(e);
        return out;
    }

    /** Has this one endorsed anybody here lately? */
    @Nullable
    public static Endorsement givenBy(UUID village, UUID by, long day) {
        for (Endorsement e : endorsements(village)) if (e.by().equals(by) && day - e.day() <= ENDORSE_DAYS) return e;
        return null;
    }

    static void endorse(UUID village, UUID by, String byName, UUID player, long day, boolean byPlayer) {
        List<Endorsement> list = endorsements(village);
        list.removeIf(e -> e.by().equals(by) || day - e.day() > ENDORSE_DAYS);
        list.add(new Endorsement(by, byName, player, day, byPlayer));
        StringBuilder sb = new StringBuilder();
        for (Endorsement e : list) {
            if (sb.length() > 0) sb.append(';');
            sb.append(e.by()).append('~').append(e.byName().replace("~", "-").replace(";", ",")).append('~').append(e.player()).append('~')
                .append(e.day()).append('~').append(e.byPlayer() ? "P" : "F");
        }
        Ledger.note(village, "infl.endorse", sb.toString());
        stir(village, player);
    }

    // ------------------------------------------------------------------ the score

    public static int score(ServerLevel level, UUID village, UUID player) {
        return of(level, village, player).total();
    }

    public static View of(ServerLevel level, UUID village, UUID player) {
        String key = village + "/" + player;
        long now = level.getGameTime();
        Cached c = CACHE.get(key);
        if (c != null && c.until() > now && c.until() - now <= 100) return c.view();
        View v = compute(level, village, player);
        CACHE.put(key, new Cached(v, now + 100));
        if (CACHE.size() > 512) CACHE.clear();
        return v;
    }

    private static View compute(ServerLevel level, UUID village, UUID player) {
        long day = Civics.day(level);
        Map<String, Double> m = faded(village, player, day);
        List<Part> parts = new ArrayList<>();

        // The town's good opinion.
        Standing.View st = Standing.of(village, player, level.getGameTime());
        parts.add(new Part(Source.NAME, InfluenceMath.name(st.score(), st.knownBy()), st.knownBy() == 0 ? "nobody here knows you yet"
            : st.knownBy() + " folk know you; the town counts you " + st.title().words));

        // Belonging.
        boolean reg = Belonging.registered(village, player), citizen = Citizens.is(village, player);
        long since = reg ? Belonging.registeredDay(village, player) : -1;
        int days = since >= 0 ? (int) Math.max(0, day - since) : 0;
        int belong = InfluenceMath.clamp((reg ? 2 : 0) + (citizen ? 8 : 0) + Math.min(4, days / 3), 0, 14);
        parts.add(new Part(Source.BELONGING, belong, citizen ? "a citizen" + (reg ? ", on the book " + days + (days == 1 ? " day" : " days") : "")
            : reg ? "on the book, not yet a citizen" : "not on the town's book"));

        // Work.
        int workdays = (int) Math.round(m.getOrDefault("workdays", 0.0));
        int firms = 0, hands = 0;
        for (Business b : Businesses.all(village)) {
            if (!b.ownedBy(player)) continue;
            firms++;
            hands += Enterprise.hands(village, b).size();
        }
        parts.add(new Part(Source.WORK, InfluenceMath.work(workdays, firms, hands), workdays + (workdays == 1 ? " day" : " days") + " worked"
            + (firms > 0 ? ", " + firms + (firms == 1 ? " business" : " businesses") + " with " + hands + (hands == 1 ? " hand" : " hands") : "")));

        // Taxes.
        int paid = TaxBook.paidAll(village, player);
        parts.add(new Part(Source.TAXES, InfluenceMath.clamp(paid / 3.0 + (paid > 0 ? 2 : 0), 0, 10), paid > 0 ? paid + " coins paid in taxes" : "no taxes paid here yet"));

        // Giving.
        double given = m.getOrDefault("giving", 0.0), goods = m.getOrDefault("goods", 0.0), letters = m.getOrDefault("letters", 0.0);   // [wpd]
        parts.add(new Part(Source.GIVING, InfluenceMath.clamp(given + goods + Math.min(6, letters), 0, 18), (given > 0 ? "coin to the town's works" : "nothing given yet")
            + (goods > 0 ? "; goods brought for its orders" : "") + (letters > 0 ? "; published in the paper" : "")));

        // Deeds the folk saw, and bounties.
        int seenDeeds = 0;
        List<String> what = new ArrayList<>();
        for (TownOpinion.Reason r : TownOpinion.of(village, player).reasons()) {
            String t = r.text().toLowerCase(java.util.Locale.ROOT);
            boolean deed = t.contains("raid") || t.contains("put down") || t.contains("pull") || t.contains("clear the monsters")
                || t.contains("watch's oath") || t.contains("bring");
            if (!deed || !r.good()) continue;
            seenDeeds += Math.max(1, r.weight() / 3);
            if (what.size() < 2) what.add(t.replaceFirst("^saw you ", "").replaceFirst("^says you ", ""));
        }
        double bounties = m.getOrDefault("deeds", 0.0);
        parts.add(new Part(Source.DEEDS, InfluenceMath.clamp(seenDeeds + bounties, 0, 20), what.isEmpty() && bounties <= 0 ? "nothing the folk saw yet"
            : String.join("; ", what) + (bounties > 0 ? (what.isEmpty() ? "" : "; ") + "bounties brought in" : "")));

        // Friends and endorsements.
        int friends = 0;
        for (AssistantEntity a : Villages.folkOf(village)) {
            if (a instanceof VillageFolkEntity f && !f.isBaby() && f.persona().rolled() && f.persona().knows(player) && f.persona().affinity(player) >= 40) friends++;
        }
        List<Endorsement> ends = endorsementsOf(village, player, day);
        int backing = Math.min(12, friends * 2) + Math.min(12, ends.size() * 4);
        List<String> names = new ArrayList<>();
        for (Endorsement e : ends) if (names.size() < 3) names.add(e.byName());
        parts.add(new Part(Source.FRIENDS, InfluenceMath.clamp(backing, 0, 20), friends + (friends == 1 ? " close friend" : " close friends")
            + (ends.isEmpty() ? "" : "; endorsed by " + String.join(", ", names) + (ends.size() > 3 ? " and " + (ends.size() - 3) + " more" : ""))));

        parts.add(Manners.part(village, player));                            // [mayormind] knowing the town, and your manners

        // Offices.
        int office = CivicPosts.sway(village, player);
        List<String> held = new ArrayList<>();
        for (CivicPosts.Post p : CivicPosts.of(village, player)) held.add(p.words);
        if (CouncilChamber.isCouncillor(village, player) && !CivicPosts.holds(village, player, CivicPosts.Post.COUNCILLOR)) { office += 10; held.add("councillor"); }
        if (PlayerLeader.leads(village, player)) { office += 15; held.add(Government.title(village)); }
        else if (Ledger.note(village, "civic.record." + player) != null && !Ledger.note(village, "civic.record." + player).isEmpty()) { office += 4; held.add("a former leader"); }
        if (Knights.isKnight(village, player)) { office += 8; held.add("a knight"); }
        String trade = PlayerTrades.title(player);
        if (trade != null && trade.startsWith("Master")) { office += 4; held.add(trade.toLowerCase(java.util.Locale.ROOT)); }
        if (Belonging.onJuryRoll(village, player)) { office += 2; held.add("the jury roll"); }
        if (Belonging.inMilitia(village, player)) { office += 2; held.add("the militia"); }
        parts.add(new Part(Source.OFFICE, InfluenceMath.clamp(office, 0, 20), held.isEmpty() ? "no office yet" : String.join(", ", held)));

        // Property.
        int houses = Homes.playerHouses(village, player)[0];
        int estate = PropertyMarket.ownedBy(village, player).size();
        com.jrpetty.mcassistant.village.Chronicle.Guest guest = com.jrpetty.mcassistant.village.Chronicle.guest(village, player);
        boolean built = guest != null && guest.built;
        parts.add(new Part(Source.PROPERTY, InfluenceMath.clamp(houses * 5 + estate * 3 + (built ? 4 : 0), 0, 12),
            houses + estate == 0 && !built ? "nothing held here" : (houses + (houses == 1 ? " house" : " houses")) + (estate > 0 ? ", " + estate + " on the register" : "")
                + (built ? ", the house the town built you" : "")));

        // Family.
        UUID spouse = PlayerFamily.spouse(village, player);
        int children = PlayerFamily.children(level, village, player).size();
        parts.add(new Part(Source.FAMILY, InfluenceMath.clamp((spouse != null ? 10 : 0) + children * 2, 0, 14),
            spouse == null ? "not married here" : "married into the town" + (children > 0 ? ", " + children + (children == 1 ? " child" : " children") : "")));

        // One's word.
        int[] kb = keptBroken(village, player);
        parts.add(new Part(Source.WORD, InfluenceMath.word(kb[0], kb[1]), kb[0] + kb[1] == 0 ? "no promises judged yet" : kb[0] + " kept, " + kb[1] + " broken"));

        // Losses.
        int offences = Laws.offences(village, player);
        int convictions = 0;
        String town = Villages.name(village);
        for (String cv : Justice.convictions(player)) if (cv.endsWith("|" + town)) convictions++;
        parts.add(new Part(Source.CRIMES, -InfluenceMath.clamp(offences * 6 + convictions * 10, 0, 30), offences + convictions == 0 ? "a clean record"
            : offences + (offences == 1 ? " offence" : " offences") + (convictions > 0 ? ", " + convictions + (convictions == 1 ? " conviction" : " convictions") : "")));
        int owed = Math.max(Debts.total(village, player), Laws.owes(village, player) + TaxBook.owedBy(village, player));
        parts.add(new Part(Source.DEBTS, -InfluenceMath.clamp(owed / 2.0, 0, 15), owed == 0 ? "nothing owed" : owed + " coins owed"));
        double sc = m.getOrDefault("scandal", 0.0) + (Hustings.scandal(village, player) ? 15 : 0);
        parts.add(new Part(Source.SCANDAL, -InfluenceMath.clamp(sc, 0, 25), sc <= 0 ? "none" : Hustings.scandal(village, player) ? "found out buying votes" : "talked of still"));
        long seen = m.getOrDefault("seen", -1.0).longValue();
        int away = InfluenceMath.absence(seen, PlayerAway.dayFor(player, day));
        parts.add(new Part(Source.ABSENCE, -away, away == 0 ? "about the town" : "away " + (day - seen) + " days"));

        int total = 0;
        for (Part p : parts) total += p.points();
        List<Part> sorted = new ArrayList<>(parts);
        sorted.sort((a, b) -> Integer.compare(Math.abs(b.points()), Math.abs(a.points())));
        View v = new View(total, sorted, InfluenceMath.title(total), next(village, player, parts, total, citizen, reg));
        return v;
    }

    /** Promises kept and broken, as leader here (PlayerLeader's record). */
    static int[] keptBroken(UUID village, UUID player) {
        String s = Ledger.note(village, "civic.record." + player);
        int k = 0, b = 0;
        if (s != null && !s.isEmpty()) {
            String[] q = s.split("\\|");
            try { k = Integer.parseInt(q[0]); b = Integer.parseInt(q[1]); } catch (RuntimeException ignored) { }
        }
        return new int[]{ k, b };
    }

    // ------------------------------------------------------------------ what to do next

    /** The few things that would do most for the player's influence here, put plainly. */
    static List<String> next(UUID village, UUID player, List<Part> parts, int total, boolean citizen, boolean reg) {
        List<String> out = new ArrayList<>();
        Map<Source, Integer> got = new java.util.EnumMap<>(Source.class);
        for (Part p : parts) got.put(p.source(), p.points());
        if (got.getOrDefault(Source.DEBTS, 0) < 0) out.add("Settle what you owe: fines and taxes at the Town Hall, debts on its Money tab.");
        if (got.getOrDefault(Source.CRIMES, 0) < -10) out.add("Keep your nose clean: every offence costs six, a conviction ten.");
        if (!reg) out.add("Sign the town's book at the Town Hall desk (free).");
        else if (!citizen) out.add("Become a citizen: the Town Hall's Citizen tab (worth eight).");
        if (got.getOrDefault(Source.ABSENCE, 0) < 0) out.add("Come home: what you earned fades while you are away.");
        if (got.getOrDefault(Source.WORK, 0) < 12) out.add("Take a job off the Jobs board and work your shifts here: two for every day worked.");
        if (got.getOrDefault(Source.NAME, 0) < 25) out.add("Talk with folk each day and bring them what they like: half the town's warmth to you counts.");
        if (got.getOrDefault(Source.GIVING, 0) < 10) out.add("Give to the town's works (this page, or coins on the board): one for every two coins.");
        if (got.getOrDefault(Source.DEEDS, 0) < 8) out.add("Stand with the watch when the bell rings, and clear the monsters near the houses: the folk remember who did.");
        if (got.getOrDefault(Source.TAXES, 0) < 4) out.add("Pay your taxes in full on tax day.");
        if (got.getOrDefault(Source.FRIENDS, 0) < 10) out.add("Ask the folk the town listens to (councillors, club leaders, the masters) to endorse you.");
        if (got.getOrDefault(Source.OFFICE, 0) < 10 && total >= InfluenceMath.COUNCIL) out.add("Stand for the council at the next election, or ask for a seat (the path below).");
        else if (got.getOrDefault(Source.OFFICE, 0) < 4) out.add("Put your name on the jury roll and join the militia: small offices, but they count.");
        if (got.getOrDefault(Source.PROPERTY, 0) < 5) out.add("Own a house or premises here: the property office at the Town Hall.");
        return out.size() > 4 ? new ArrayList<>(out.subList(0, 4)) : out;
    }

    /** What the player's score opens here, each with whether it is open now. */
    public static List<String[]> unlocks(UUID village, int total) {
        List<String[]> out = new ArrayList<>();
        out.add(new String[]{ "Appointed to a post, and heard when you endorse", Integer.toString(InfluenceMath.APPOINT), total >= InfluenceMath.APPOINT ? "1" : "0" });
        out.add(new String[]{ "Your endorsement of another player counts", Integer.toString(InfluenceMath.ENDORSE), total >= InfluenceMath.ENDORSE ? "1" : "0" });
        out.add(new String[]{ "Stand for the council, or ask for a seat", Integer.toString(councilNeeds()), total >= councilNeeds() ? "1" : "0" });
        out.add(new String[]{ "Stand for " + Government.title(village) + " (with the town's trust besides)", Integer.toString(leaderNeeds()), total >= leaderNeeds() ? "1" : "0" });
        out.add(new String[]{ "Next in line where the town does not vote (with its trust)", Integer.toString(MayorPath.succeedNeeds()), total >= MayorPath.succeedNeeds() ? "1" : "0" });
        return out;
    }

    /** "Influence 52 (a leading citizen)" for the board and talk. */
    public static String line(ServerLevel level, UUID village, UUID player) {
        View v = of(level, village, player);
        return "influence " + v.total() + " (" + v.title().toLowerCase(java.util.Locale.ROOT) + ")";
    }
}
