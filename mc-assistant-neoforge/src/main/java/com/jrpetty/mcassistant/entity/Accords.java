package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.Filterable;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.WrittenBookContent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [diplomacy] The treaties between towns, as signed, and kept or broken: the book every pact, deal and promise is
 * written into once two leaders shake on it (Parley), whether the leaders are folk or players.
 *
 * <p><b>What a treaty can be.</b> A defensive pact (the one stands with the other when it is attacked), a pact of
 * non-aggression (no war, no raids over the boundary, no tribute demanded), a full alliance (each joins the other's wars);
 * a trade agreement (the gate tolls between them cut to nothing), exclusive goods, a guaranteed supply (so much of a ware
 * out of the one's stores into the other's every week, at a price paid on delivery), a trade route (the caravans run);
 * right of passage for armies, the harbour shared, fishing rights; a border settled (the line agreed on the map table);
 * joint works (the road between them made, both treasuries paying their share into the works purse); a marriage between the
 * leading families; tribute and vassalage; a ransom, reparations, a ceasefire, a peace with terms; an embargo on a third
 * town, or a joint declaration against it; military aid, food in a famine, a loan between treasuries; recognition of a
 * new leader, extradition of fugitives, a migration agreement; and the sweeteners that go with them: coin, goods out of
 * the stores, land, a promise.
 *
 * <p><b>Real, and kept.</b> Each clause works in the live game: a pact draws the ally in when its partner is attacked
 * ({@link #onWar}); non-aggression stops the war council and the border forays ({@link #foray}); a trade agreement cuts
 * the gate toll on the route (EconRegion.tollFor) and runs the caravans; an embargo shuts the trade (Rivalry.embargoed);
 * passage lets an army march through without offence ({@link #marched}); joint works fund and steer both road gangs
 * (RoadWorks); tribute, supply and loan repayments go every seventh day, coin from treasury to treasury and goods from
 * store to store; extradition puts a partner's outlaws on the watch's list (Laws.outlaw).
 *
 * <p><b>Broken.</b> A treaty broken ({@link #breach}) is remembered by every town that hears of it: the breaker's name for
 * perfidy, its relations crashed with the injured party and soured with everybody else, a grievance of a broken treaty in
 * the injured town's books (no truce holds after that), and a war declared over it if the injured town has the stomach
 * and the strength. Treaties run their weeks and expire, or are renewed (folk leaders renew what still suits them; a
 * player leader is told a few days before, and renews at the desk).
 *
 * <p>Everything is kept in both towns' books (Ledger notes "acc/&lt;id&gt;"), so a restart finds every treaty where it was.
 * A copy is written into a book for each side: the player who signed, or the town's stores.
 */
public final class Accords {

    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();

    private Accords() {}

    // ------------------------------------------------------------------ the kinds

    /** Who a clause binds: both alike, or the giver to the getter. */
    public enum Shape { MUTUAL, GIVE }

    /** Every kind of clause a treaty can hold. */
    public enum Kind {
        DEFENSIVE_PACT("a defensive pact", Shape.MUTUAL, 48, true, true, "each stands with the other if it is attacked"),
        NON_AGGRESSION("a pact of non-aggression", Shape.MUTUAL, 40, true, true, "no war, no raids, no tribute demanded between them"),
        ALLIANCE("a full alliance", Shape.MUTUAL, 56, true, true, "each joins the other's wars"),
        TRADE("a trade agreement", Shape.MUTUAL, 24, true, true, "the gate tolls between them cut to nothing; the caravans run"),
        EXCLUSIVE("exclusive goods", Shape.GIVE, 16, true, false, "the giver sells the ware to nobody else's merchants"),
        SUPPLY("a guaranteed supply", Shape.GIVE, 8, true, false, "so much of a ware a week, out of the giver's stores, paid on delivery"),
        ROUTE("a trade route", Shape.MUTUAL, 24, true, true, "the caravans run between them on the agreed days"),
        PASSAGE("right of passage", Shape.GIVE, 16, true, false, "the getter's armies may cross the giver's land"),
        HARBOUR("the harbour shared", Shape.GIVE, 24, true, false, "the getter's ships use the giver's harbour free of dues"),
        FISHING("fishing rights", Shape.GIVE, 24, true, false, "the getter's boats fish the giver's waters"),
        BORDER("a border settled", Shape.MUTUAL, -1, false, true, "the disputed line agreed and marked"),
        JOINT_WORKS("joint works", Shape.MUTUAL, 12, true, false, "the road between them made, the cost shared"),
        MARRIAGE("a marriage alliance", Shape.MUTUAL, -1, true, true, "the leading families joined by a marriage"),
        TRIBUTE("tribute", Shape.GIVE, 8, true, false, "so many coins a week from the giver's treasury"),
        VASSALAGE("vassalage", Shape.GIVE, -1, false, true, "the giver becomes the getter's vassal"),
        RANSOM("a ransom", Shape.GIVE, 0, false, false, "the getter's folk held by the giver go home, for the price"),
        REPARATIONS("reparations", Shape.GIVE, 0, false, false, "coin from the giver's treasury, once"),
        CEASEFIRE("a ceasefire", Shape.MUTUAL, 2, true, true, "the fighting stops, and a truce holds while they talk"),
        PEACE("a peace treaty", Shape.MUTUAL, 16, true, true, "the war ended"),
        EMBARGO("an embargo", Shape.MUTUAL, 16, true, true, "neither trades with the town named"),
        WAR_PACT("a joint declaration", Shape.MUTUAL, 0, false, true, "both stand against the town named, and war is declared on it"),
        ULTIMATUM("an ultimatum", Shape.GIVE, 0, false, true, "the demands met, or war"),
        MILITARY_AID("military aid", Shape.GIVE, 0, false, false, "the giver's guards go to stand on the getter's walls"),
        FOOD_AID("food aid", Shape.GIVE, 0, false, false, "food out of the giver's stores into the getter's"),
        LOAN("a loan", Shape.GIVE, 8, true, false, "coin lent now, repaid weekly with interest"),
        RECOGNITION("recognition", Shape.GIVE, -1, false, true, "the giver recognises the getter's leader"),
        EXTRADITION("extradition", Shape.MUTUAL, 40, true, false, "each hands the other's outlaws back"),
        MIGRATION("a migration agreement", Shape.MUTUAL, 24, true, false, "folk may move between them freely"),
        COINS("coin", Shape.GIVE, 0, false, false, "coin from the giver's treasury"),
        GOODS("goods", Shape.GIVE, 0, false, false, "goods out of the giver's stores"),
        LAND("land", Shape.GIVE, 0, false, false, "the disputed ground ceded"),
        PROMISE("a promise", Shape.GIVE, 24, true, false, "the giver's word to back the getter");

        public final String words, effect;
        public final Shape shape;
        /** Weeks it runs by default (-1 for good, 0 done at once). */
        public final int weeks;
        /** It stands in the books as a running treaty (not a payment done at once). */
        public final boolean standing;
        /** Told to the world (the chronicle, the region's news) unless kept quiet. */
        public final boolean public_;

        Kind(String words, Shape shape, int weeks, boolean standing, boolean public_, String effect) {
            this.words = words;
            this.shape = shape;
            this.weeks = weeks;
            this.standing = standing;
            this.public_ = public_;
            this.effect = effect;
        }

        public boolean mutual() { return shape == Shape.MUTUAL; }

        /** A clause with an amount of coin (or goods) that matters. */
        public boolean counted() {
            return this == TRIBUTE || this == RANSOM || this == REPARATIONS || this == LOAN || this == COINS || this == GOODS
                || this == SUPPLY || this == FOOD_AID || this == JOINT_WORKS || this == MILITARY_AID || this == ULTIMATUM;
        }

        /** A clause that names a third town. */
        public boolean third() { return this == EMBARGO || this == WAR_PACT; }

        /** A clause that names a ware. */
        public boolean ware() { return this == GOODS || this == SUPPLY || this == EXCLUSIVE; }

        public static Kind named(String s) {
            try { return valueOf(s); } catch (RuntimeException e) { return null; }
        }
    }

    /** A clause offered across the table: what, who gives (for a one-way clause), how much, how long, of what, against whom. */
    public record Clause(Kind kind, UUID giver, UUID getter, int amount, int weeks, String item, @Nullable UUID third) {

        public Clause withAmount(int n) { return new Clause(kind, giver, getter, Math.max(0, n), weeks, item, third); }

        public Clause withWeeks(int n) { return new Clause(kind, giver, getter, amount, n, item, third); }

        /** The clause in words, as the treaty has it. */
        public String words() {
            String g = Villages.name(giver), r = Villages.name(getter);
            String t = third == null ? "" : Villages.name(third);
            String wk = weeks > 0 ? " for " + weeks + (weeks == 1 ? " week" : " weeks") : weeks < 0 ? " for good" : "";
            return switch (kind) {
                case DEFENSIVE_PACT -> "a defensive pact between " + g + " and " + r + wk;
                case NON_AGGRESSION -> "non-aggression between " + g + " and " + r + wk;
                case ALLIANCE -> "a full alliance between " + g + " and " + r + wk;
                case TRADE -> "a trade agreement, no gate tolls between " + g + " and " + r + wk;
                case EXCLUSIVE -> g + " sells its " + itemWords(item) + " to " + r + "'s merchants alone" + wk;
                case SUPPLY -> g + " supplies " + r + " " + amount + " " + itemWords(item) + " a week" + wk + ", paid on delivery";
                case ROUTE -> "a trade route between " + g + " and " + r + wk;
                case PASSAGE -> r + "'s armies may cross " + g + "'s land" + wk;
                case HARBOUR -> r + "'s ships use " + g + "'s harbour free of dues" + wk;
                case FISHING -> r + "'s boats may fish " + g + "'s waters" + wk;
                case BORDER -> "the line between " + g + " and " + r + " settled where it lies";
                case JOINT_WORKS -> "the road between " + g + " and " + r + " made, " + amount + " coins between them, half each";
                case MARRIAGE -> "a marriage between the leading families of " + g + " and " + r;
                case TRIBUTE -> g + " pays " + r + " " + amount + " coins a week" + wk;
                case VASSALAGE -> g + " becomes " + r + "'s vassal";
                case RANSOM -> r + "'s folk held in " + g + " go home; " + r + " pays " + amount + " coins";
                case REPARATIONS -> g + " pays " + r + " " + amount + " coins in reparations";
                case CEASEFIRE -> "a ceasefire between " + g + " and " + r + wk;
                case PEACE -> "peace between " + g + " and " + r;
                case EMBARGO -> g + " and " + r + " shut their trade with " + t + wk;
                case WAR_PACT -> g + " and " + r + " declare war together on " + t;
                case ULTIMATUM -> g + " meets " + r + "'s demands: " + amount + " coins, or war";
                case MILITARY_AID -> g + " sends " + Math.max(1, amount) + " guards to " + r + "'s walls";
                case FOOD_AID -> g + " sends " + r + " " + amount + " food from its stores";
                case LOAN -> g + " lends " + r + " " + amount + " coins, repaid with a tenth over" + wk;
                case RECOGNITION -> g + " recognises " + leaderWords(getter) + " as " + r + "'s leader";
                case EXTRADITION -> g + " and " + r + " hand each other's outlaws back" + wk;
                case MIGRATION -> "folk may move freely between " + g + " and " + r + wk;
                case COINS -> g + " pays " + r + " " + amount + " coins";
                case GOODS -> g + " gives " + r + " " + amount + " " + itemWords(item);
                case LAND -> g + " cedes the disputed ground to " + r;
                case PROMISE -> g + " gives its word to back " + r + wk;
            };
        }
    }

    /** "Thane Steve", "Elder Mara": whoever leads the town now. */
    static String leaderWords(UUID town) {
        String p = PlayerLeader.leaderName(town);
        if (PlayerLeader.leaderId(town) != null && !p.isEmpty()) return capital(Homeland.leaderTitle(town)) + " " + p;
        String e = Villages.elderName(town);
        return e.isEmpty() ? "its leader" : capital(Homeland.leaderTitle(town)) + " " + e;
    }

    static String itemWords(String item) {
        Item it = item(item);
        return it == null ? "goods" : new ItemStack(it).getHoverName().getString().toLowerCase(Locale.ROOT);
    }

    @Nullable
    static Item item(String id) {
        if (id == null || id.isEmpty() || id.equals("-")) return null;
        ResourceLocation rl = ResourceLocation.tryParse(id);
        if (rl == null || !BuiltInRegistries.ITEM.containsKey(rl)) return null;
        return BuiltInRegistries.ITEM.get(rl);
    }

    // ------------------------------------------------------------------ a treaty in the books

    /** Where a treaty stands. */
    public enum Status { ACTIVE, EXPIRED, BROKEN, DONE }

    /**
     * One standing treaty: its clause, when signed, until when (-1 for good), where it stands, whether it was told to the
     * world, how many weeks it has paid (or missed: negative), and who broke it if anybody did.
     */
    public record Accord(String id, Kind kind, UUID giver, UUID getter, @Nullable UUID third, int amount, int weeks, String item,
                         long signed, long until, Status status, boolean told, int paid, @Nullable UUID breaker) {

        public boolean active() { return status == Status.ACTIVE; }

        public boolean involves(UUID town) { return giver.equals(town) || getter.equals(town); }

        public UUID other(UUID town) { return giver.equals(town) ? getter : giver; }

        public Clause clause() { return new Clause(kind, giver, getter, amount, weeks, item, third); }

        Accord with(Status s, @Nullable UUID by) {
            return new Accord(id, kind, giver, getter, third, amount, weeks, item, signed, until, s, told, paid, by);
        }

        Accord paid(int n) {
            return new Accord(id, kind, giver, getter, third, amount, weeks, item, signed, until, status, told, n, breaker);
        }

        Accord until(long d) {
            return new Accord(id, kind, giver, getter, third, amount, weeks, item, signed, d, status, told, paid, breaker);
        }

        String encode() {
            return String.join("|", kind.name(), giver.toString(), getter.toString(), third == null ? "-" : third.toString(),
                Integer.toString(amount), Integer.toString(weeks), item == null || item.isEmpty() ? "-" : item, Long.toString(signed),
                Long.toString(until), status.name(), told ? "1" : "0", Integer.toString(paid), breaker == null ? "-" : breaker.toString());
        }

        @Nullable
        static Accord decode(String id, @Nullable String s) {
            if (s == null || s.isEmpty()) return null;
            String[] p = s.split("\\|", -1);
            if (p.length < 13) return null;
            try {
                Kind k = Kind.valueOf(p[0]);
                return new Accord(id, k, UUID.fromString(p[1]), UUID.fromString(p[2]), p[3].equals("-") ? null : UUID.fromString(p[3]),
                    Integer.parseInt(p[4]), Integer.parseInt(p[5]), p[6], Long.parseLong(p[7]), Long.parseLong(p[8]), Status.valueOf(p[9]),
                    p[10].equals("1"), Integer.parseInt(p[11]), p[12].equals("-") ? null : UUID.fromString(p[12]));
            } catch (RuntimeException e) {
                return null;
            }
        }

        /** "a defensive pact with Oakridge, till day 52" */
        public String line(UUID me) {
            String tail = until < 0 ? "" : ", till day " + (until + 1);
            return clause().words() + tail + (status == Status.ACTIVE ? "" : " (" + status.name().toLowerCase(Locale.ROOT) + ")");
        }
    }

    static final String KEY = "acc/";
    /** The breaker's record: breaches|last day. */
    static final String PERFIDY = "acc.perfidy";
    /** The diplomatic news, for the Web page: newest first. */
    static final String NEWS = "acc.news";

    /** Each town's treaties, read from its books (cleared whenever one is written). */
    private static final Map<UUID, List<Accord>> CACHE = new ConcurrentHashMap<>();
    private static volatile long cachedAt = 0;
    private static int nextId = 0;

    /** The forays and the folk leaders' own talks at work (off in other features' tests: Kit.reset; on in a game). */
    private static volatile boolean live = true;

    public static void liveForTests(boolean on) {
        live = on;
    }

    public static void resetForTests() {
        CACHE.clear();
        FORAY_DAY.clear();
        TALKS_DAY.clear();
        WARNED.clear();
    }

    private static void dirty() {
        CACHE.clear();
    }

    /** Every treaty in this town's books (active or not), newest first. */
    public static List<Accord> of(@Nullable UUID town) {
        if (town == null) return List.of();
        long now = System.nanoTime();
        if (now - cachedAt > 3_000_000_000L) {                         // a world reloaded under us: read the books again now and then
            CACHE.clear();
            cachedAt = now;
        }
        return CACHE.computeIfAbsent(town, t -> {
            List<Accord> out = new ArrayList<>();
            for (Map.Entry<String, String> e : Ledger.notes(t).entrySet()) {
                if (!e.getKey().startsWith(KEY)) continue;
                Accord a = Accord.decode(e.getKey().substring(KEY.length()), e.getValue());
                if (a != null) out.add(a);
            }
            out.sort((x, y) -> Long.compare(y.signed, x.signed) != 0 ? Long.compare(y.signed, x.signed) : y.id.compareTo(x.id));
            return List.copyOf(out);
        });
    }

    /** The active treaties of this town. */
    public static List<Accord> active(@Nullable UUID town) {
        List<Accord> out = new ArrayList<>();
        for (Accord a : of(town)) if (a.active()) out.add(a);
        return out;
    }

    /** The active treaties between these two. */
    public static List<Accord> between(@Nullable UUID x, @Nullable UUID y) {
        List<Accord> out = new ArrayList<>();
        if (x == null || y == null) return out;
        for (Accord a : of(x)) if (a.active() && a.involves(y)) out.add(a);
        return out;
    }

    /** An active treaty of this kind between them (either way round)? */
    public static boolean has(@Nullable UUID x, @Nullable UUID y, Kind k) {
        return find(x, y, k) != null;
    }

    @Nullable
    public static Accord find(@Nullable UUID x, @Nullable UUID y, Kind k) {
        for (Accord a : between(x, y)) if (a.kind == k) return a;
        return null;
    }

    /** An active one-way treaty of this kind from giver to getter? */
    public static boolean gives(@Nullable UUID giver, @Nullable UUID getter, Kind k) {
        for (Accord a : between(giver, getter)) if (a.kind == k && a.giver.equals(giver)) return true;
        return false;
    }

    static void save(Accord a) {
        String v = a.encode();
        Ledger.note(a.giver, KEY + a.id, v);
        Ledger.note(a.getter, KEY + a.id, v);
        dirty();
    }

    static String newId(long day) {
        nextId = (nextId + 1) % 1000;
        return Long.toString(day, 36) + Integer.toString((int) (System.nanoTime() & 0xFFFF) + nextId * 65536, 36);
    }

    // ------------------------------------------------------------------ the questions the rest of the game asks

    /** Bound not to make war on each other, or raid: non-aggression, a pact, an alliance, a ceasefire, a peace. */
    public static boolean nonAggression(@Nullable UUID x, @Nullable UUID y) {
        for (Accord a : between(x, y)) {
            switch (a.kind) {
                case NON_AGGRESSION, DEFENSIVE_PACT, ALLIANCE, CEASEFIRE, PEACE -> { return true; }
                default -> { }
            }
        }
        return false;
    }

    /** Does {@code ally} stand with {@code town} when it is attacked: a defensive pact or a full alliance? */
    public static boolean defends(@Nullable UUID ally, @Nullable UUID town) {
        return has(ally, town, Kind.DEFENSIVE_PACT) || has(ally, town, Kind.ALLIANCE);
    }

    /** The gate toll, in the hundred, a buyer pays on a seller's goods: cut to nothing under a trade agreement. */
    public static int toll(@Nullable UUID buyer, @Nullable UUID seller, int usual) {
        if (buyer == null || seller == null) return usual;
        if (has(buyer, seller, Kind.TRADE) || Vassals.isVassal(buyer) && seller.equals(Vassals.overlord(buyer))) return 0;
        if (has(buyer, seller, Kind.ROUTE)) return Math.min(usual, 1);
        return usual;
    }

    /** Trade shut between these two by a treaty: one is party to an embargo on the other. */
    public static boolean embargoed(@Nullable UUID x, @Nullable UUID y) {
        if (x == null || y == null) return false;
        for (Accord a : active(x)) if (a.kind == Kind.EMBARGO && y.equals(a.third)) return true;
        for (Accord a : active(y)) if (a.kind == Kind.EMBARGO && x.equals(a.third)) return true;
        return false;
    }

    /** May this town's armies cross that one's land? */
    public static boolean passage(@Nullable UUID army, @Nullable UUID land) {
        if (army == null || land == null) return false;
        return gives(land, army, Kind.PASSAGE) || has(army, land, Kind.ALLIANCE) || Vassals.isVassal(land) && army.equals(Vassals.overlord(land));
    }

    /** Is this player wanted as an outlaw by a town this one hands fugitives back to? (The watch takes it on sight.) */
    public static boolean wantedByPartner(@Nullable UUID town, @Nullable UUID player) {
        if (town == null || player == null) return false;
        for (Accord a : active(town)) {
            if (a.kind != Kind.EXTRADITION) continue;
            if (Outlaws.isOutlaw(a.other(town), player)) return true;
        }
        return false;
    }

    /** The coin in the joint works purse this town holds for the road to that one. */
    public static int worksPurse(UUID town, UUID other) {
        return (int) WarBooks.num(Ledger.note(town, "acc.works/" + other), 0);
    }

    /** Joint works agreed on the road between them, with coin still in this town's purse for it? */
    public static boolean jointWorks(UUID town, UUID other) {
        return has(town, other, Kind.JOINT_WORKS) && worksPurse(town, other) > 0;
    }

    /** A coin (or more) for the road gang out of the works purse; how many came out of it. */
    public static int payFromWorks(UUID town, UUID other, int n) {
        int have = worksPurse(town, other);
        int take = Math.min(have, n);
        if (take > 0) Ledger.note(town, "acc.works/" + other, Integer.toString(have - take));
        return take;
    }

    /** The breaker's name for perfidy: treaties broken, weighed by how lately (each a year's memory, about). */
    public static int perfidy(@Nullable UUID town, long day) {
        String s = town == null ? null : Ledger.note(town, PERFIDY);
        if (s == null || s.isEmpty()) return 0;
        String[] p = s.split("\\|");
        int n = (int) WarBooks.num(p[0], 0);
        long last = p.length > 1 ? WarBooks.num(p[1], 0) : 0;
        int faded = (int) Math.max(0, (day - last) / 60);
        return Math.max(0, n - faded);
    }

    /** How many treaties this town has broken with that one, ever. */
    public static int brokenWith(UUID breaker, UUID with) {
        int n = 0;
        for (Accord a : of(with)) if (a.status == Status.BROKEN && breaker.equals(a.breaker)) n++;
        return n;
    }

    // ------------------------------------------------------------------ signing

    /**
     * Two towns shake on these clauses: each one done (a payment at once) or written into both towns' books (a standing
     * treaty), told to both towns and, where it is public, to the world; a copy for each side. Returns the treaty's words,
     * or a reason starting "!" when it cannot be done (a treasury short of what it promised).
     */
    public static String sign(ServerLevel level, UUID x, UUID y, List<Clause> clauses, long day, @Nullable ServerPlayer signer, boolean quiet) {
        String why = affordable(level, clauses);
        if (why != null) return "!" + why;
        List<String> done = new ArrayList<>();
        boolean told = false;
        for (Clause c : clauses) {
            String w = apply(level, c, day, quiet);
            if (w == null || w.isEmpty()) continue;
            done.add(w);
            if (c.kind.public_ && !quiet) told = true;
        }
        if (done.isEmpty()) return "!nothing in it";
        String text = String.join("; ", done);
        String xn = Villages.name(x), yn = Villages.name(y);
        Villages.tell(x, day, "a treaty with " + yn + ": " + text);
        Villages.tell(y, day, "a treaty with " + xn + ": " + text);
        if (told) {
            Region.event(x, y, day, xn + " and " + yn + " signed a treaty: " + text);
            news(day, xn + " and " + yn + ": " + text);
            for (Villages.Village o : Villages.every()) {
                UUID id = o.id();
                if (id.equals(x) || id.equals(y) || !(Ledger.knowEachOther(id, x) || Ledger.knowEachOther(id, y))) continue;
                Villages.tell(id, day, "word came that " + xn + " and " + yn + " signed a treaty: " + text);
                reactTo(id, x, y, clauses, day);
            }
        }
        Bonds.remember(x, y, day, 4, "we signed a treaty: " + text);
        approval(x, clauses);
        approval(y, clauses);
        document(level, x, y, text, day, signer);
        LOG.info("[MCA-ACCORD] {} and {} sign: {}", xn, yn, text);
        return text;
    }

    /** Can every coin and good promised be paid now? The reason it cannot, or null. */
    @Nullable
    static String affordable(ServerLevel level, List<Clause> clauses) {
        Map<UUID, Integer> coin = new HashMap<>();
        for (Clause c : clauses) {
            int n = switch (c.kind) {
                case COINS, REPARATIONS, LOAN, ULTIMATUM -> c.amount;
                case JOINT_WORKS -> c.amount / 2;
                default -> 0;
            };
            if (c.kind == Kind.JOINT_WORKS) coin.merge(c.getter, c.amount - c.amount / 2, Integer::sum);
            if (c.kind == Kind.RANSOM) coin.merge(c.getter, c.amount, Integer::sum);
            else if (n > 0) coin.merge(c.giver, n, Integer::sum);
        }
        for (Map.Entry<UUID, Integer> e : coin.entrySet()) {
            if (Ledger.coins(e.getKey()) < e.getValue()) {
                return Villages.name(e.getKey()) + "'s treasury has " + Ledger.coins(e.getKey()) + " coins, not the " + e.getValue() + " promised";
            }
        }
        for (Clause c : clauses) {
            if (c.kind == Kind.GOODS && held(level, c.giver, c.item) < c.amount) {
                return Villages.name(c.giver) + "'s stores hold " + held(level, c.giver, c.item) + " " + itemWords(c.item) + ", not " + c.amount;
            }
        }
        return null;
    }

    /** One clause done or written into the books. Its words, as done. */
    @Nullable
    static String apply(ServerLevel level, Clause c, long day, boolean quiet) {
        UUID g = c.giver, r = c.getter;
        String gn = Villages.name(g), rn = Villages.name(r);
        int weeks = c.weeks != 0 ? c.weeks : c.kind.weeks;
        long until = weeks < 0 ? -1 : day + Math.max(1, weeks) * 7L;
        // [eras] Between towns where either has no coin, what a clause pays in coin is paid in goods off the payer's glut.
        if (inKind(g, r) && (c.kind == Kind.COINS || c.kind == Kind.REPARATIONS || c.kind == Kind.RANSOM || c.kind == Kind.ULTIMATUM
                || c.kind == Kind.LOAN)) {
            UUID payer = c.kind == Kind.RANSOM ? r : g, payee = c.kind == Kind.RANSOM ? g : r;
            int paid = (int) Math.floor(inGoods(level, payer, payee, c.amount));
            if (c.kind == Kind.REPARATIONS) PastWars.money(r, g, paid);
            if (c.kind == Kind.LOAN) record(c.withAmount(paid), day, until);
            if (c.kind == Kind.RANSOM) {
                for (Prisoners.Pow p : Prisoners.heldBy(g)) {
                    if (r.equals(p.home)) Prisoners.free(level, p.who, "by the treaty", p.name + " of " + rn + " was let go home by the treaty",
                        p.name + ", held in " + gn + ", was let go by the treaty", true);
                }
            }
            return Villages.name(payer) + " paid " + Villages.name(payee) + " " + paid + " coins' worth in goods (there is no coin between them)"
                + (c.kind == Kind.LOAN ? ", a loan in kind" : c.kind == Kind.REPARATIONS ? " in reparations" : "");
        }
        switch (c.kind) {
            case COINS, REPARATIONS -> {
                int paid = Ledger.takeCoins(g, c.amount);
                Ledger.addCoins(r, paid);
                if (c.kind == Kind.REPARATIONS) PastWars.money(r, g, paid);
                return gn + " paid " + rn + " " + paid + " coins" + (c.kind == Kind.REPARATIONS ? " in reparations" : "");
            }
            case GOODS -> {
                int moved = move(level, g, r, c.item, c.amount);
                return gn + " handed " + rn + " " + moved + " " + itemWords(c.item);
            }
            case LAND -> {
                String land = Borders.afterWar(level, r, g, WarAndPeace.Goal.BORDER, 2, day);
                return land.isEmpty() ? null : land;
            }
            case BORDER -> {
                Borders.lineAgreed(g, r, day);
                return "the line between " + gn + " and " + rn + " was agreed";
            }
            case RANSOM -> {
                int freed = 0;
                for (Prisoners.Pow p : Prisoners.heldBy(g)) {
                    if (!r.equals(p.home)) continue;
                    if (Prisoners.free(level, p.who, "by the treaty", p.name + " of " + rn + " was let go home by the treaty",
                        p.name + ", held in " + gn + ", was let go by the treaty", true)) freed++;
                }
                int paid = Ledger.takeCoins(r, c.amount);
                Ledger.addCoins(g, paid);
                return freed + (freed == 1 ? " prisoner" : " prisoners") + " of " + rn + " let go by " + gn + " for " + paid + " coins";
            }
            case FOOD_AID -> {
                int sent = Diplomacy.sendFood(level, g, r, Math.max(1, c.amount));
                Bonds.remember(r, g, day, 6, gn + " sent us food when we were short");
                return gn + " sent " + rn + " " + sent + " food";
            }
            case MILITARY_AID -> {
                UUID foe = Wars.enemies(r).isEmpty() ? null : Wars.enemies(r).get(0);
                if (foe == null) return gn + " promised " + rn + " its guards, should it come to war";
                pledge(r, g, foe, Math.max(1, Math.min(c.amount, WarAndPeace.spare(g))), day);
                return gn + " sent guards to " + rn + "'s walls against " + Villages.name(foe);
            }
            case VASSALAGE -> {
                return Vassals.make(level, r, g, day, "by the treaty");
            }
            case CEASEFIRE, PEACE -> {
                if (Wars.atWar(g, r)) {
                    WarAndPeace.Terms base = WarAndPeace.terms(level, g, r);
                    WarAndPeace.Terms t = new WarAndPeace.Terms(base.aggressor(), base.defender(), base.goal(), base.balance(), 0, 0, 0,
                        c.kind == Kind.CEASEFIRE ? "a ceasefire" : "a peace at the table");
                    WarAndPeace.makePeace(level, g, r, day, t, c.kind == Kind.CEASEFIRE ? "by a ceasefire" : "by a treaty at the table", null);
                }
                Bonds.callTruce(g, r, day);
                record(c, day, until);
                return c.words();
            }
            case WAR_PACT -> {
                if (c.third == null) return null;
                UUID t = c.third;
                String tn = Villages.name(t);
                for (UUID side : new UUID[]{ g, r }) {
                    if (Ledger.knowEachOther(side, t)) Ledger.relate(side, t, -20);
                    Bonds.remember(side, t, day, -4, Villages.name(side) + " pledged war on " + tn);
                }
                boolean war = !Wars.atWar(g, t) && WarAndPeace.declare(level, g, t, day, WarAndPeace.Goal.REVENGE, 0, "the war pledged with " + rn);
                if (Wars.atWar(g, t)) pledge(g, r, t, WarAndPeace.spare(r), day);
                return gn + " and " + rn + " stood together against " + tn + (war ? ", and war was declared" : "");
            }
            case ULTIMATUM -> {
                int paid = Ledger.takeCoins(g, c.amount);
                Ledger.addCoins(r, paid);
                Bonds.remember(g, r, day, -6, rn + " made demands of us and we met them");
                return gn + " met " + rn + "'s demands: " + paid + " coins";
            }
            case LOAN -> {
                int lent = Ledger.takeCoins(g, c.amount);
                Ledger.addCoins(r, lent);
                record(c.withAmount(lent), day, until);
                return gn + " lent " + rn + " " + lent + " coins, to be repaid with a tenth over in " + Math.max(1, weeks) + " weeks";
            }
            case JOINT_WORKS -> {
                int half = c.amount / 2;
                int a = Ledger.takeCoins(g, half), b = Ledger.takeCoins(r, c.amount - half);
                Ledger.note(g, "acc.works/" + r, Integer.toString(worksPurse(g, r) + a));
                Ledger.note(r, "acc.works/" + g, Integer.toString(worksPurse(r, g) + b));
                record(c, day, until);
                return gn + " and " + rn + " put " + (a + b) + " coins into making the road between them";
            }
            case ALLIANCE -> {
                Envoys.swear(g, r, day);
                record(c, day, until);
                return c.words();
            }
            case TRADE, ROUTE -> {
                if (!Envoys.pact(g, r)) Envoys.sign(g, r, day);
                record(c, day, until);
                return c.words();
            }
            case MARRIAGE -> {
                record(c, day, until);
                return marry(level, g, r, day);
            }
            case RECOGNITION -> {
                record(c, day, until);
                Ledger.relate(g, r, 6);
                return c.words();
            }
            case PROMISE -> {
                record(c, day, until);
                return c.words();
            }
            default -> {
                record(c, day, until);
                return c.words();
            }
        }
    }

    /** A standing clause written into both books. */
    static Accord record(Clause c, long day, long until) {
        Accord a = new Accord(newId(day), c.kind, c.giver, c.getter, c.third, c.amount, c.weeks != 0 ? c.weeks : c.kind.weeks,
            c.item == null ? "-" : c.item, day, until, Status.ACTIVE, c.kind.public_, 0, null);
        save(a);
        return a;
    }

    /** Guards pledged to a town's walls in its war, as an ally who answers the call does (WarAndPeace.dispatch sends them). */
    static void pledge(UUID principal, UUID ally, UUID foe, int guards, long day) {
        WarBooks.push(principal, "wp.allies", ally + "|" + foe + "|" + guards + "|" + day, 8);
        Ledger.note(ally, "wp.pledge/" + principal, foe + "|" + guards + "|0|" + day);
        WarAndPeace.tense(ally, principal, true);
        if (Ledger.knowEachOther(ally, foe)) Ledger.relate(ally, foe, -15);
        Ledger.note(ally, "wp.side/" + Ledger.pair(principal, foe), principal.toString());
        Bonds.remember(ally, foe, day, -5, Villages.name(ally) + " took " + Villages.name(principal) + "'s side in the war");
        WarBooks.course(principal, foe, day, "our allies in " + Villages.name(ally) + " stand with us by the treaty"
            + (guards > 0 ? ", sending " + guards + " guards" : ""));
        WarBooks.course(foe, principal, day, Villages.name(ally) + " joined " + Villages.name(principal) + "'s side by its treaty");
        Villages.tell(foe, day, Villages.name(ally) + " has joined " + Villages.name(principal) + " against us, as its treaty binds it");
    }

    /** The leading families joined: the eldest unwed grown folk of each leader's household, betrothed. */
    static String marry(ServerLevel level, UUID g, UUID r, long day) {
        VillageFolkEntity a = heir(g), b = heir(r);
        String gn = Villages.name(g), rn = Villages.name(r);
        if (a == null || b == null) return "the leading families of " + gn + " and " + rn + " agreed a match, when there is somebody to make it";
        a.persona().remember(day, "I am to marry " + b.displayNameCap() + " of " + rn + ", by the treaty", 8);
        b.persona().remember(day, "I am to marry " + a.displayNameCap() + " of " + gn + ", by the treaty", 8);
        Ledger.note(g, "acc.match/" + r, a.getUUID() + "|" + b.getUUID());
        Ledger.note(r, "acc.match/" + g, b.getUUID() + "|" + a.getUUID());
        return a.displayNameCap() + " of " + gn + " and " + b.displayNameCap() + " of " + rn + " are betrothed, the families joined";
    }

    @Nullable
    static VillageFolkEntity heir(UUID town) {
        VillageFolkEntity leader = Envoys.leader(town), best = null;
        for (AssistantEntity e : Villages.folkOf(town)) {
            if (!(e instanceof VillageFolkEntity f) || f.isBaby() || !f.isAlive() || f == leader) continue;
            if (best == null || f.tickCount > best.tickCount) best = f;
        }
        return best;
    }

    // ------------------------------------------------------------------ goods between stores

    /** How many of this item the town's stores hold. */
    public static int held(ServerLevel level, UUID town, String item) {
        Item it = item(item);
        if (it == null) return 0;
        int n = 0;
        for (BlockPos p : Villages.storeChests(level, town)) {
            if (!(level.getBlockEntity(p) instanceof net.minecraft.world.Container c)) continue;
            for (int i = 0; i < c.getContainerSize(); i++) if (c.getItem(i).is(it)) n += c.getItem(i).getCount();
        }
        return n;
    }

    /** The goods the town's stores hold most of (for the sweeteners): item id, count. */
    public static List<Object[]> stock(ServerLevel level, UUID town, int most) {
        Map<Item, Integer> n = new HashMap<>();
        for (BlockPos p : Villages.storeChests(level, town)) {
            if (!(level.getBlockEntity(p) instanceof net.minecraft.world.Container c)) continue;
            for (int i = 0; i < c.getContainerSize(); i++) {
                ItemStack s = c.getItem(i);
                if (!s.isEmpty() && Market.goodFor(s) != null) n.merge(s.getItem(), s.getCount(), Integer::sum);
            }
        }
        List<Object[]> out = new ArrayList<>();
        for (Map.Entry<Item, Integer> e : n.entrySet()) out.add(new Object[]{ BuiltInRegistries.ITEM.getKey(e.getKey()).toString(), e.getValue() });
        out.sort((a, b) -> Integer.compare((int) b[1], (int) a[1]));
        return out.size() > most ? out.subList(0, most) : out;
    }

    /** Move up to {@code most} of an item from the one town's stores into the other's. How many went. */
    static int move(ServerLevel level, UUID from, UUID to, String item, int most) {
        Item it = item(item);
        if (it == null || most <= 0) return 0;
        int moved = 0;
        for (BlockPos p : Villages.storeChests(level, from)) {
            if (moved >= most || !(level.getBlockEntity(p) instanceof net.minecraft.world.Container c)) continue;
            for (int i = 0; i < c.getContainerSize() && moved < most; i++) {
                ItemStack s = c.getItem(i);
                if (!s.is(it)) continue;
                ItemStack lot = s.split(Math.min(s.getCount(), most - moved));
                int n = lot.getCount();
                ItemStack left = Market.intoStores(level, to, lot);
                if (!left.isEmpty()) {
                    s.grow(left.getCount());
                    n -= left.getCount();
                }
                moved += n;
                c.setChanged();
                if (n == 0) return moved;                                // the other town's stores are full
            }
        }
        return moved;
    }

    /** What one of the item is worth, in coin (Market's good, else a coin). */
    static double worth(String item) {
        Item it = item(item);
        if (it == null) return 1;
        Market.Good g = Market.goodFor(new ItemStack(it));
        return g == null ? 1 : Math.max(0.05, g.value());
    }

    // ------------------------------------------------------------------ the copies

    /** The treaty written into a book for each side: the player who signed it, and the stores of a town led by folk. */
    static void document(ServerLevel level, UUID x, UUID y, String text, long day, @Nullable ServerPlayer signer) {
        for (UUID side : new UUID[]{ x, y }) {
            ItemStack book = book(x, y, text, day);
            UUID player = PlayerLeader.leaderId(side);
            ServerPlayer p = player == null ? null : level.getServer().getPlayerList().getPlayer(player);
            if (p == null && signer != null && side.equals(PlayerLeader.townLedBy(signer.getUUID()))) p = signer;
            if (p != null) {
                if (!p.getInventory().add(book)) p.drop(book, false);
            } else {
                Market.intoStores(level, side, book);                    // the town's copy, in the hall's stores (full: lost to the clerk)
            }
        }
    }

    /** The treaty as a written book: its terms, the day, both towns' seals in words. A record of the clerk's, not a good. */
    public static ItemStack book(UUID x, UUID y, String text, long day) {
        ItemStack b = Mint.make(Mint.Reason.RECORD, new ItemStack(Items.WRITTEN_BOOK));
        String xn = Villages.name(x), yn = Villages.name(y);
        List<Filterable<Component>> pages = new ArrayList<>();
        StringBuilder page = new StringBuilder("Treaty between\n" + xn + "\nand\n" + yn + "\n\nSigned on day " + (day + 1) + ".\n\n");
        for (String clause : text.split("; ")) {
            String line = "- " + capital(clause) + ".\n";
            if (page.length() + line.length() > 240) {
                pages.add(Filterable.passThrough(Component.literal(page.toString())));
                page = new StringBuilder();
            }
            page.append(line);
        }
        page.append("\nSet down by the clerks of both towns. Breaking it is remembered.");
        pages.add(Filterable.passThrough(Component.literal(page.toString())));
        String title = "Treaty: " + xn + " & " + yn;
        if (title.length() > 32) title = title.substring(0, 32);
        b.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(Filterable.passThrough(title), "the clerks", 0, pages, true));
        return b;
    }

    // ------------------------------------------------------------------ the day

    private static final Map<String, Long> FORAY_DAY = new ConcurrentHashMap<>(), TALKS_DAY = new ConcurrentHashMap<>();
    private static final Map<String, Long> WARNED = new ConcurrentHashMap<>();

    /**
     * [Diplomacy.daily] Once a day for two neighbours: their treaties' weekly business (tribute, supply, the loan), any
     * expired or renewed, a foray over the boundary if nothing forbids it, and their leaders' own talks (folk leaders, by
     * their interests). Returns what it does for their relation today.
     */
    public static int daily(ServerLevel level, Villages.Village a, Villages.Village b, long day, int r, Random rng) {
        UUID x = a.id(), y = b.id();
        int delta = 0;
        for (Accord acc : between(x, y)) delta += keep(level, acc, day);
        if (has(x, y, Kind.MARRIAGE)) delta += 1;                      // kin by marriage, as kin by founding
        if (has(x, y, Kind.DEFENSIVE_PACT) || has(x, y, Kind.ALLIANCE)) delta += 1;
        if (!live) return delta;
        String key = Ledger.pair(x, y);
        if (FORAY_DAY.getOrDefault(key, -1L) < day) {
            FORAY_DAY.put(key, day);
            if (rng.nextInt(6) == 0) {
                if (foray(level, x, y, day, rng)) delta -= 6;
                else if (foray(level, y, x, day, rng)) delta -= 6;
            }
        }
        if (TALKS_DAY.getOrDefault(key, -1L) < day) {
            TALKS_DAY.put(key, day);
            Parley.betweenFolk(level, a, b, day, rng);
        }
        return delta;
    }

    /** A treaty's day: the weekly payments, its end (or renewal). What it does for the relation. */
    static int keep(ServerLevel level, Accord a, long day) {
        if (!a.active()) return 0;
        if (a.until >= 0 && day >= a.until) {
            if (renewable(a) && Parley.wouldRenew(level, a, day)) {
                long next = day + Math.max(1, a.weeks) * 7L;
                save(a.until(next));
                Villages.tell(a.giver, day, "the treaty with " + Villages.name(a.getter) + " was renewed: " + a.kind.words);
                Villages.tell(a.getter, day, "the treaty with " + Villages.name(a.giver) + " was renewed: " + a.kind.words);
                if (a.told) news(day, Villages.name(a.giver) + " and " + Villages.name(a.getter) + " renewed " + a.kind.words);
                return 1;
            }
            save(a.with(Status.EXPIRED, null));
            if (a.kind == Kind.LOAN && a.paid < a.weeks) {               // the loan's term run out unpaid: a default
                breach(level, a.getter, a.giver, a, day, "it never repaid the loan");
                return 0;
            }
            Villages.tell(a.giver, day, "the treaty with " + Villages.name(a.getter) + " ran its course: " + a.kind.words);
            Villages.tell(a.getter, day, "the treaty with " + Villages.name(a.giver) + " ran its course: " + a.kind.words);
            if (a.kind == Kind.ALLIANCE) Envoys.tear(a.giver, a.getter, day);
            return 0;
        }
        warnExpiry(level, a, day);
        long since = day - a.signed;
        if (since <= 0 || since % 7 != 0) return 0;
        if (inKind(a.giver, a.getter) && (a.kind == Kind.TRIBUTE || a.kind == Kind.SUPPLY || a.kind == Kind.LOAN)) return weekInKind(level, a, day);   // [eras]
        switch (a.kind) {
            case TRIBUTE -> {
                int got = Ledger.takeCoins(a.giver, a.amount);
                Ledger.addCoins(a.getter, got);
                Villages.tell(a.giver, day, "the week's tribute to " + Villages.name(a.getter) + ": " + got + " coins" + (got < a.amount ? " (all the treasury had)" : ""));
                Villages.tell(a.getter, day, Villages.name(a.giver) + "'s tribute came in: " + got + " coins");
                if (got < a.amount) return miss(level, a, day, "the tribute went short");
                save(a.paid(Math.max(0, a.paid) + 1));
                Dissent.stir(a.giver, day, 2, "the tribute");
                return 0;
            }
            case SUPPLY -> {
                int moved = move(level, a.giver, a.getter, a.item, a.amount);
                int price = (int) Math.round(worth(a.item) * moved);
                int paid = Ledger.takeCoins(a.getter, price);
                Ledger.addCoins(a.giver, paid);
                Villages.tell(a.getter, day, Villages.name(a.giver) + " delivered " + moved + " " + itemWords(a.item) + " by the treaty, for " + paid + " coins");
                Villages.tell(a.giver, day, "we delivered " + moved + " " + itemWords(a.item) + " to " + Villages.name(a.getter) + " by the treaty, for " + paid + " coins");
                if (moved < a.amount / 2) return miss(level, a, day, "the supply did not come");
                save(a.paid(Math.max(0, a.paid) + 1));
                return 1;
            }
            case LOAN -> {
                int owed = (int) Math.ceil(a.amount * 1.1 / Math.max(1, a.weeks));
                int got = Ledger.takeCoins(a.getter, owed);
                Ledger.addCoins(a.giver, got);
                Villages.tell(a.getter, day, "the week's repayment on " + Villages.name(a.giver) + "'s loan: " + got + " coins");
                Villages.tell(a.giver, day, Villages.name(a.getter) + " repaid " + got + " coins of the loan");
                if (got < owed) return miss(level, a, day, "the loan's repayment went short");
                Accord next = a.paid(Math.max(0, a.paid) + 1);
                save(next.paid >= a.weeks ? next.with(Status.DONE, null) : next);
                return 0;
            }
            default -> { return 0; }
        }
    }

    // ------------------------------------------------------------------ [eras] in kind, between towns with no coin

    /** Does a payment between these two go in goods (either town without coin of its own)? */
    static boolean inKind(UUID a, UUID b) {
        return !EconomyEra.coin(a) || !EconomyEra.coin(b);
    }

    /** So many coins' worth in goods off the payer's glut into the payee's stores (Barter). Returns the worth handed over. */
    static double inGoods(ServerLevel level, UUID payer, UUID payee, int worth) {
        Villages.Village from = Villages.get(payer), to = Villages.get(payee);
        if (from == null || to == null || worth <= 0) return 0;
        ServerLevel fl = level.getServer().getLevel(from.dim()), tl = level.getServer().getLevel(to.dim());
        if (fl == null || tl == null) return 0;
        return Barter.payInKind(fl, from, tl, to, worth);
    }

    /** A week's tribute, supply or loan repayment where there is no coin between them: in goods, at what they are worth. */
    static int weekInKind(ServerLevel level, Accord a, long day) {
        switch (a.kind) {
            case TRIBUTE -> {
                int got = (int) Math.floor(inGoods(level, a.giver, a.getter, a.amount));
                Villages.tell(a.giver, day, "the week's tribute to " + Villages.name(a.getter) + ", in goods: " + got + " coins' worth");
                Villages.tell(a.getter, day, Villages.name(a.giver) + "'s tribute came in, in goods: " + got + " coins' worth");
                if (got < a.amount) return miss(level, a, day, "the tribute went short");
                save(a.paid(Math.max(0, a.paid) + 1));
                Dissent.stir(a.giver, day, 2, "the tribute");
                return 0;
            }
            case SUPPLY -> {
                int moved = move(level, a.giver, a.getter, a.item, a.amount);
                int price = (int) Math.round(worth(a.item) * moved);
                int paid = (int) Math.floor(inGoods(level, a.getter, a.giver, price));
                Villages.tell(a.getter, day, Villages.name(a.giver) + " delivered " + moved + " " + itemWords(a.item) + " by the treaty, for " + paid + " coins' worth of goods");
                Villages.tell(a.giver, day, "we delivered " + moved + " " + itemWords(a.item) + " to " + Villages.name(a.getter) + " by the treaty, for goods worth " + paid);
                if (moved < a.amount / 2) return miss(level, a, day, "the supply did not come");
                save(a.paid(Math.max(0, a.paid) + 1));
                return 1;
            }
            case LOAN -> {
                int owed = (int) Math.ceil(a.amount * 1.1 / Math.max(1, a.weeks));
                int got = (int) Math.floor(inGoods(level, a.getter, a.giver, owed));
                Villages.tell(a.getter, day, "the week's repayment on " + Villages.name(a.giver) + "'s loan, in goods: " + got + " coins' worth");
                Villages.tell(a.giver, day, Villages.name(a.getter) + " repaid " + got + " coins' worth of the loan in goods");
                if (got < owed) return miss(level, a, day, "the loan's repayment went short");
                Accord next = a.paid(Math.max(0, a.paid) + 1);
                save(next.paid >= a.weeks ? next.with(Status.DONE, null) : next);
                return 0;
            }
            default -> { return 0; }
        }
    }

    /** A payment missed: the first a warning and a sour word; a second, the treaty broken by whoever owed it. */
    static int miss(ServerLevel level, Accord a, long day, String what) {
        if (a.paid < 0) {
            breach(level, a.giver.equals(a.getter) ? a.giver : owes(a), a.other(owes(a)), a, day, what + " again");
            return -5;
        }
        save(a.paid(-1));
        UUID debtor = owes(a);
        Villages.tell(a.other(debtor), day, what + " from " + Villages.name(debtor) + ". Once more, and the treaty is broken");
        Bonds.remember(a.other(debtor), debtor, day, -3, what);
        return -3;
    }

    /** Who owes under a treaty: the giver, except a loan (the borrower repays). */
    static UUID owes(Accord a) {
        return a.kind == Kind.LOAN ? a.getter : a.giver;
    }

    static boolean renewable(Accord a) {
        return a.kind.standing && a.kind != Kind.LOAN && a.kind != Kind.CEASEFIRE && a.weeks > 0;
    }

    /** A player leader told three days before a treaty of its town's runs out. */
    static void warnExpiry(ServerLevel level, Accord a, long day) {
        if (a.until < 0 || a.until - day != 3) return;
        for (UUID side : new UUID[]{ a.giver, a.getter }) {
            UUID p = PlayerLeader.leaderId(side);
            if (p == null || WARNED.containsKey(a.id + p)) continue;
            WARNED.put(a.id + p, day);
            ServerPlayer sp = level.getServer().getPlayerList().getPlayer(p);
            if (sp != null) sp.sendSystemMessage(Component.literal("The treaty with " + Villages.name(a.other(side)) + " (" + a.kind.words
                + ") runs out in three days. Renew it at the diplomacy desk, or let it lapse.").withStyle(ChatFormatting.GOLD));
        }
    }

    /** Renew a treaty for its term again (both sides having agreed: Parley). */
    public static void renew(Accord a, long day) {
        long from = Math.max(day, a.until);
        save(a.until(from + Math.max(1, a.weeks) * 7L).with(Status.ACTIVE, null));
    }

    // ------------------------------------------------------------------ forays over the boundary

    /**
     * Young hotheads of a town on bad terms with its neighbour slip over the boundary and drive off what they can carry
     * out of its stores (goods from store to store, never made). Never between towns bound by non-aggression or a truce,
     * or at war (the war has its own business). True if it happened.
     */
    public static boolean foray(ServerLevel level, UUID raider, UUID victim, long day, Random rng) {
        if (Wars.atWar(raider, victim) || nonAggression(raider, victim) || Bonds.truce(raider, victim, day)) return false;
        if (Ledger.relation(raider, victim) > Diplomacy.UNEASY) return false;
        ParleyLines.Character ch = Parley.character(raider);
        boolean hot = ch == ParleyLines.Character.PROUD || ch == ParleyLines.Character.BLUNT || ch == ParleyLines.Character.GREEDY
            || Ethos.is(raider, Ethos.Axis.WAR, true);
        if (!hot || Villages.headcount(raider) < 4) return false;
        List<Object[]> goods = stock(level, victim, 6);
        if (goods.isEmpty()) return false;
        Object[] pick = goods.get(rng.nextInt(goods.size()));
        int took = move(level, victim, raider, (String) pick[0], Math.min(12, Math.max(1, (int) pick[1] / 4)));
        if (took <= 0) return false;
        String rn = Villages.name(raider), vn = Villages.name(victim), what = took + " " + itemWords((String) pick[0]);
        Ledger.relate(raider, victim, -8);
        Bonds.remember(victim, raider, day, -5, "raiders from " + rn + " stole " + what + " out of our stores");
        Villages.tell(victim, day, "raiders from " + rn + " came over the boundary in the night and made off with " + what);
        Villages.tell(raider, day, "some of our young folk came back from " + vn + " with " + what + ", and won't say how");
        LOG.info("[MCA-ACCORD] foray: {} raids {} for {}", rn, vn, what);
        return true;
    }

    // ------------------------------------------------------------------ war

    /**
     * [WarAndPeace.declare] War declared by {@code aggressor} on {@code defender}: any treaty of peace between them broken
     * by the aggressor; the defender's pact partners and allies honour their treaties (their guards pledged to its walls,
     * their sides taken) unless their leader's nerve fails them, which is a breach of its own.
     */
    public static void onWar(ServerLevel level, UUID aggressor, UUID defender, long day) {
        for (Accord a : between(aggressor, defender)) {
            switch (a.kind) {
                case NON_AGGRESSION, DEFENSIVE_PACT, ALLIANCE, CEASEFIRE, PEACE, MARRIAGE, PROMISE ->
                    breach(level, aggressor, defender, a, day, "it declared war on " + Villages.name(defender));
                default -> { }
            }
        }
        for (Villages.Village o : Villages.every()) {
            UUID ally = o.id();
            if (ally.equals(aggressor) || ally.equals(defender) || !defends(ally, defender)) continue;
            if (defends(ally, aggressor)) continue;                       // bound to both: it keeps out of it, and nobody blames it
            if (!honours(level, ally, aggressor, defender)) {
                Accord pact = find(ally, defender, Kind.DEFENSIVE_PACT);
                if (pact == null) pact = find(ally, defender, Kind.ALLIANCE);
                if (pact != null) breach(level, ally, defender, pact, day, "it would not stand with " + Villages.name(defender) + " when it was attacked");
                continue;
            }
            int guards = Math.max(1, WarAndPeace.spare(ally));
            pledge(defender, ally, aggressor, guards, day);
            Villages.tell(ally, day, "we stand with " + Villages.name(defender) + " against " + Villages.name(aggressor) + ", as our treaty binds us");
            news(day, Villages.name(ally) + " honoured its pact with " + Villages.name(defender) + " against " + Villages.name(aggressor));
            UUID p = PlayerLeader.leaderId(ally);
            ServerPlayer sp = p == null ? null : level.getServer().getPlayerList().getPlayer(p);
            if (sp != null) sp.sendSystemMessage(Component.literal(Villages.name(aggressor) + " has attacked " + Villages.name(defender)
                + ". By your pact, " + Villages.name(ally) + " stands with it: " + guards + " guards pledged to its walls.").withStyle(ChatFormatting.GOLD));
        }
    }

    /** Does an ally keep its word when it comes to it? A folk leader's nerve, the odds; a player-led town always does (it may repudiate). */
    static boolean honours(ServerLevel level, UUID ally, UUID aggressor, UUID defender) {
        if (PlayerLeader.leaderId(ally) != null) return true;
        ParleyLines.Character ch = Parley.character(ally);
        if (ch == ParleyLines.Character.HONOURABLE || ch == ParleyLines.Character.PROUD) return true;
        int ours = WarAndPeace.own(level, ally).strength(), theirs = WarAndPeace.own(level, aggressor).strength();
        if (ch == ParleyLines.Character.TIMID && theirs > ours * 3) return false;
        if (ch == ParleyLines.Character.CUNNING && theirs > ours * 4 && Ledger.relation(ally, aggressor) > 0) return false;
        return true;
    }

    /**
     * [Campaigns.march] An army set out on its way: every town whose land it crosses without leave takes offence (a
     * grievance, a colder relation); with passage granted, nothing.
     */
    public static void marched(ServerLevel level, @Nullable Villages.Village army, @Nullable Villages.Village target, List<BlockPos> way, long day) {
        if (army == null || way.isEmpty()) return;
        java.util.Set<UUID> crossed = new java.util.LinkedHashSet<>();
        for (int i = 0; i < way.size(); i++) {
            BlockPos p = way.get(i);
            UUID owner = Borders.owner(level, p);
            if (owner != null && !owner.equals(army.id()) && (target == null || !owner.equals(target.id()))) crossed.add(owner);
        }
        for (UUID land : crossed) {
            String an = Villages.name(army.id()), ln = Villages.name(land);
            if (passage(army.id(), land)) {
                Villages.tell(land, day, an + "'s army crossed our land, as the treaty allows");
                continue;
            }
            Ledger.relate(land, army.id(), -10);
            Bonds.remember(land, army.id(), day, -4, an + "'s army marched over our land without leave");
            Villages.tell(land, day, an + "'s army marched across our land without so much as asking");
        }
    }

    // ------------------------------------------------------------------ broken

    /**
     * A treaty broken by {@code breaker}: marked so in both books; the breaker's perfidy known to every town that knows it
     * (relations soured all round), the injured party's relation crashed and a broken treaty in its grievances; and the
     * injured town may declare war over it, if it has the stomach and the strength.
     */
    public static void breach(ServerLevel level, UUID breaker, UUID injured, Accord a, long day, String how) {
        if (!a.active()) return;
        save(a.with(Status.BROKEN, breaker));
        String bn = Villages.name(breaker), in = Villages.name(injured);
        int n = perfidy(breaker, day) + 1;
        Ledger.note(breaker, PERFIDY, n + "|" + day);
        int r = Ledger.relation(injured, breaker);
        Ledger.relate(injured, breaker, Math.min(-40, -60 - Math.min(0, r) / 4));
        Bonds.remember(injured, breaker, day, -10, bn + " broke the treaty: " + how);
        WarBooks.wrong(injured, breaker, day, WarAndPeace.Wrong.TREATY, bn + " broke " + a.kind.words + " (" + how + ")");
        Villages.tell(injured, day, bn + " broke " + a.kind.words + " with us: " + how);
        Villages.tell(breaker, day, "we broke " + a.kind.words + " with " + in + ": " + how);
        news(day, bn + " broke " + a.kind.words + " with " + in + ": " + how);
        for (Villages.Village o : Villages.every()) {
            UUID id = o.id();
            if (id.equals(breaker) || id.equals(injured) || !Ledger.knowEachOther(id, breaker)) continue;
            Ledger.relate(id, breaker, -10);
            Bonds.remember(id, breaker, day, -3, bn + " broke its word to " + in);
            Villages.tell(id, day, "word came that " + bn + " broke " + a.kind.words + " with " + in + ". Remember it");
        }
        if (a.kind == Kind.ALLIANCE) Envoys.tear(breaker, injured, day);
        if (a.kind == Kind.JOINT_WORKS) {                                  // the breaker's share forfeit to the injured party's purse
            int left = payFromWorks(breaker, injured, Integer.MAX_VALUE);
            Ledger.note(injured, "acc.works/" + breaker, Integer.toString(worksPurse(injured, breaker) + left));
        }
        approvalOnBreach(breaker);
        LOG.info("[MCA-ACCORD] {} breaks {} with {}: {}", bn, a.kind, in, how);
        avenge(level, injured, breaker, day);
    }

    /** The injured party's answer to a broken treaty: war, if its leader has the stomach and the town the strength. */
    static boolean avenge(ServerLevel level, UUID injured, UUID breaker, long day) {
        if (PlayerLeader.leaderId(injured) != null || Wars.atWar(injured, breaker) || !Wars.enemies(injured).isEmpty()) return false;
        ParleyLines.Character ch = Parley.character(injured);
        if (ch == ParleyLines.Character.TIMID || ch == ParleyLines.Character.GENIAL && !Ethos.is(injured, Ethos.Axis.WAR, true)) return false;
        int ours = WarAndPeace.own(level, injured).strength(), theirs = WarAndPeace.own(level, breaker).strength();
        double need = ch == ParleyLines.Character.PROUD ? 0.7 : ch == ParleyLines.Character.BLUNT ? 0.9 : 1.2;
        if (ours < theirs * need) {
            Villages.tell(injured, day, "the elders spoke of war with " + Villages.name(breaker) + " over the broken treaty, but the odds are against us");
            return false;
        }
        return WarAndPeace.declare(level, injured, breaker, day, WarAndPeace.Goal.REVENGE, 0, "satisfaction for the treaty " + Villages.name(breaker) + " broke");
    }

    /** A player leader repudiates a treaty of its town's from the desk: a breach, said plainly. */
    public static String repudiate(ServerLevel level, ServerPlayer p, String id) {
        UUID town = PlayerLeader.townLedBy(p.getUUID());
        if (town == null) return "!Only a town's leader can tear up its treaties.";
        for (Accord a : active(town)) {
            if (!a.id.equals(id)) continue;
            long day = level.getDayTime() / 24000L;
            breach(level, town, a.other(town), a, day, "its leader tore it up");
            return "Torn up: " + a.kind.words + " with " + Villages.name(a.other(town)) + ". Every town will hear of it.";
        }
        return "!No such treaty in force.";
    }

    // ------------------------------------------------------------------ the world's view

    /** Third towns' view of a treaty signed: a pact against them noted, a pact of friends welcomed. */
    static void reactTo(UUID town, UUID x, UUID y, List<Clause> clauses, long day) {
        for (Clause c : clauses) {
            if (c.kind == Kind.EMBARGO || c.kind == Kind.WAR_PACT) {
                if (town.equals(c.third)) {
                    Ledger.relate(town, x, -12);
                    Ledger.relate(town, y, -12);
                    Bonds.remember(town, x, day, -4, Villages.name(x) + " and " + Villages.name(y) + " ganged up on us");
                    Bonds.remember(town, y, day, -4, Villages.name(x) + " and " + Villages.name(y) + " ganged up on us");
                }
            } else if (c.kind == Kind.DEFENSIVE_PACT || c.kind == Kind.ALLIANCE) {
                if (Ledger.knowEachOther(town, x) && Ledger.relation(town, x) <= Diplomacy.FEUD
                    || Ledger.knowEachOther(town, y) && Ledger.relation(town, y) <= Diplomacy.FEUD) {
                    Villages.tell(town, day, "a pact between " + Villages.name(x) + " and " + Villages.name(y) + " bodes no good for us");
                }
            }
        }
    }

    /** One line of diplomatic news for the Web page (public treaties only), kept world-wide in the oldest town's books. */
    static void news(long day, String text) {
        UUID keeper = keeper();
        if (keeper == null) return;
        String s = Ledger.note(keeper, NEWS);
        List<String> lines = new ArrayList<>();
        lines.add("Day " + (day + 1) + ": " + text);
        if (s != null && !s.isEmpty()) for (String l : s.split("\n")) if (!l.isEmpty() && lines.size() < 24) lines.add(l);
        Ledger.note(keeper, NEWS, String.join("\n", lines));
    }

    public static List<String> news() {
        UUID keeper = keeper();
        String s = keeper == null ? null : Ledger.note(keeper, NEWS);
        List<String> out = new ArrayList<>();
        if (s != null && !s.isEmpty()) for (String l : s.split("\n")) if (!l.isEmpty()) out.add(l);
        return out;
    }

    @Nullable
    private static UUID keeper() {
        UUID best = null;
        for (Villages.Village v : Villages.every()) if (best == null || v.id().toString().compareTo(best.toString()) < 0) best = v.id();
        return best;
    }

    // ------------------------------------------------------------------ the voters at home

    /**
     * A treaty signed sits with the town by its mind: a peaceable town likes pacts and dislikes war pledges, a martial one
     * the reverse; a mercantile one likes trade deals; a closed one dislikes passage and migration; any town resents
     * tribute and vassalage. A player leader's approval moves with it; a folk leader's standing in its town's notes.
     */
    static void approval(UUID town, List<Clause> clauses) {
        int d = 0;
        for (Clause c : clauses) d += mood(town, c);
        if (d == 0) return;
        if (PlayerLeader.leaderId(town) != null) PlayerLeader.approval(town, PlayerLeader.approval(town) + d);
        Ledger.note(town, "acc.policy", Integer.toString((int) WarBooks.num(Ledger.note(town, "acc.policy"), 0) + d));
    }

    /** What one clause does for the leader's standing at home. */
    public static int mood(UUID town, Clause c) {
        boolean peaceable = Ethos.is(town, Ethos.Axis.WAR, false), martial = Ethos.is(town, Ethos.Axis.WAR, true);
        boolean merc = Ethos.is(town, Ethos.Axis.TRADE, true), closed = Ethos.is(town, Ethos.Axis.DOORS, false), open = Ethos.is(town, Ethos.Axis.DOORS, true);
        boolean giving = town.equals(c.giver) && !c.kind.mutual();
        return switch (c.kind) {
            case NON_AGGRESSION, CEASEFIRE, PEACE -> peaceable ? 4 : martial ? -1 : 2;
            case DEFENSIVE_PACT -> peaceable ? 3 : 2;
            case ALLIANCE -> martial ? 4 : peaceable ? -1 : 2;
            case WAR_PACT, ULTIMATUM -> giving ? -6 : martial ? 4 : peaceable ? -5 : 0;
            case TRADE, ROUTE, SUPPLY, EXCLUSIVE -> merc ? 4 : 1;
            case PASSAGE, HARBOUR, FISHING -> giving ? (closed ? -4 : -1) : 1;
            case MIGRATION -> open ? 3 : closed ? -5 : 0;
            case TRIBUTE, VASSALAGE, REPARATIONS -> giving ? -8 : 3;
            case LAND -> giving ? -6 : 3;
            case MARRIAGE, RECOGNITION, BORDER, JOINT_WORKS -> 2;
            case FOOD_AID, MILITARY_AID -> giving ? 0 : 3;
            default -> 0;
        };
    }

    static void approvalOnBreach(UUID town) {
        boolean traditional = Ethos.is(town, Ethos.Axis.WAYS, true);
        int d = traditional ? -8 : -4;
        if (PlayerLeader.leaderId(town) != null) PlayerLeader.approval(town, PlayerLeader.approval(town) + d);
    }

    // ------------------------------------------------------------------ for pages and talk

    /** Lines for the board and talk: the town's treaties in force. */
    public static List<String> lines(UUID town) {
        List<String> out = new ArrayList<>();
        for (Accord a : active(town)) out.add(capital(a.line(town)));
        return out;
    }

    /** "We've a defensive pact with Oakridge and a trade agreement with Stonebrook." — for a folk asked about the neighbours. */
    public static String about(UUID town) {
        List<String> parts = new ArrayList<>();
        for (Accord a : active(town)) {
            if (parts.size() >= 3) break;
            if (!a.told && a.kind != Kind.TRADE) continue;
            parts.add(a.kind.words + " with " + Villages.name(a.other(town)));
        }
        if (parts.isEmpty()) return "";
        return "We've " + String.join(parts.size() > 2 ? ", " : " and ", parts) + ".";
    }

    static String capital(String s) {
        return s == null || s.isEmpty() ? "" : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    // ------------------------------------------------------------------ tests

    public static Accord recordForTests(Clause c, long day) {
        return record(c, day, c.weeks < 0 ? -1 : day + Math.max(1, c.weeks == 0 ? c.kind.weeks : c.weeks) * 7L);
    }

    public static void perfidyForTests(UUID town, int n, long day) {
        Ledger.note(town, PERFIDY, n + "|" + day);
    }
}
