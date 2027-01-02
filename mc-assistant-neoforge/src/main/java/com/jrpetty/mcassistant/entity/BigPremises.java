package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.entity.goal.Blueprints;
import com.jrpetty.mcassistant.entity.goal.BuildGoal;
import com.jrpetty.mcassistant.village.Ledger;
import com.jrpetty.mcassistant.village.TownPlan;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [biggrow] A business that has outgrown its premises, and the bigger premises it moves into.
 *
 * <ul>
 * <li><b>Why it grows.</b> Every day its premises are watched for what they hold it back by: customers turned away (no seat
 *     free when they came to eat, a line too long to wait in at the counter), the room full at its busiest, its share of the
 *     stores full while sales were missed, its hands as many as the room has work for, and, for a maker, the town short of
 *     its wares while its ovens worked. A business doing well (two profitable weeks, a margin worth borrowing against, no
 *     run of losses) that has been short of room on most days of the last fortnight, and can raise the price (its till over
 *     a float, its owners' savings, what its lender judges it good for), and would see the place pay for itself in good
 *     time, decides to grow. Its owner's character moves it: a bold one sooner and on less, a cautious one later and only
 *     on more (Temperament). A struggling or merely middling business never does. Kept in its books' "How it earns" page.</li>
 * <li><b>How it grows.</b> The cheapest of what can be had: moving into a bigger building of the town's that stands empty
 *     (a removal, and the rent of the bigger place); rebuilding on its own ground to the next drawing (blueprints
 *     {@code <base>_large}, later {@code <base>_grand}), with the free ground beside it if its lot is too small (its trade
 *     lost while the works go on is reckoned in); or a new building on a free block on the square or the high street, and
 *     a move into it when it stands (trading from the old place meanwhile). The works are a commission to the town's
 *     builders (BuildOrders), quoted and paid like a player's: a deposit, a stage payment, the balance, out of its till,
 *     its owners' savings and a real loan (FolkCredit), never coin from nothing. The builders lay every block out of the
 *     stores (the town's gathered materials); an old building rebuilt is taken down first and its blocks and its shelves'
 *     goods go into the stores. The large drawings want the Stone Age (masonry); the grand ones the Iron Age and a town of
 *     fifty. A vacated building stands empty, to let.</li>
 * <li><b>What the bigger place does.</b> Its drawing says what it holds (GrowthMath.capacity): more counters, seats, ovens,
 *     beds and shelves, and work for more hands (Hospitality, StoreStaff take them on through the job market). Its rent,
 *     rates, value, lights and repairs grow with its floor (a little slower than the floor); a business that owns the
 *     building it paid for pays no rent but keeps it up. A grand place draws a little more custom to its counter.</li>
 * </ul>
 *
 * <p>What stands where is kept here (the drawing standing at an anchor when it is not its register name's own: a large
 * bakery is the "bakery" in the town's register, its drawing "bakery_large"), and every drawing look-up by a building's
 * anchor goes through {@link #standing} (BuildGoal.plan, BuildGoal.box), so the town's makers-over, furnishers, firemen and
 * planners all see the building that stands. Kept with the world (saved data "mc_assistant_bigpremises").
 */
@net.neoforged.fml.common.EventBusSubscriber(modid = com.jrpetty.mcassistant.McAssistantMod.MODID)
public final class BigPremises {

    private BigPremises() {}

    /** [basedesign] A world opened: its standing businesses sorted to the small premises' drawings, once (sortBases). */
    @net.neoforged.bus.api.SubscribeEvent
    public static void onServerStarted(net.neoforged.neoforge.event.server.ServerStartedEvent event) {
        com.jrpetty.mcassistant.Guard.run("the small premises sorted", () -> sortBases(event.getServer()));
    }

    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();

    // ================================================================== the tiers

    public enum Tier {
        BASE("", "premises", "small"), LARGE("_large", "large premises", "large"), GRAND("_grand", "grand premises", "grand");

        public final String suffix, words, word;

        Tier(String suffix, String words, String word) {
            this.suffix = suffix;
            this.words = words;
            this.word = word;
        }

        public Tier next() {
            return this == BASE ? LARGE : GRAND;
        }
    }

    /** A vacated building's register name: it stands empty, to let (Premises). */
    public static final String VACANT = "vacant";
    /** The folk a town wants for a grand building. */
    static final int GRAND_FOLK = 50;

    /** A drawing's tier by its name ("bakery_large", "medieval/shop_grand"). */
    public static Tier tierOf(String drawing) {
        String p = plain(drawing);
        if (p.endsWith(Tier.GRAND.suffix)) return Tier.GRAND;
        if (p.endsWith(Tier.LARGE.suffix)) return Tier.LARGE;
        return Tier.BASE;
    }

    /** The building a drawing is of ("bakery" for "bakery_large", "shop" for "medieval/shop_tall", "inn" for "inn_old"). */
    public static String baseOf(String drawing) {
        String p = plain(drawing);
        if (p.endsWith(Blueprints.TALL)) p = p.substring(0, p.length() - Blueprints.TALL.length());
        for (Tier t : new Tier[]{ Tier.GRAND, Tier.LARGE }) if (p.endsWith(t.suffix)) return p.substring(0, p.length() - t.suffix.length());
        if (old(p)) return p.substring(0, p.length() - OLD.length());
        return p;
    }

    /**
     * [basedesign] The trades whose small premises were drawn afresh, each with its large and grand tiers. One that stood
     * before the new drawings keeps the drawing it was built to, kept as "<trade>_old" (keepOldBases).
     */
    public static final Set<String> TRADES = Set.of("shop", "store", "restaurant", "cafe", "tavern", "inn", "bakery", "brewery",
        "smithy", "workshop", "bank", "postoffice", "auction", "tradingpost", "market");
    /** [basedesign] The mark of a trade's small premises as first drawn, before the new drawings ("shop_old"). */
    public static final String OLD = "_old";
    /** [basedesign] Which drawing of the small premises a world's standing businesses have been sorted to (Ledger.basesDrawn). */
    public static final int BASES = 1;

    /** [basedesign] Is this (plain, without its storey) a trade's small premises as first drawn ("shop_old")? */
    public static boolean old(String plain) {
        return plain.endsWith(OLD) && TRADES.contains(plain.substring(0, plain.length() - OLD.length()));
    }

    /** [basedesign] A trade's small premises as first drawn: "shop_old" for "shop". */
    public static String oldOf(String trade) {
        return trade + OLD;
    }

    /** Without its theme's folder. */
    static String plain(String drawing) {
        int slash = drawing.indexOf('/');
        return slash >= 0 ? drawing.substring(slash + 1) : drawing;
    }

    /** The drawing of this building at this tier: "bakery", "bakery_large", "bakery_grand". */
    public static String drawingFor(String base, Tier t) {
        return base + t.suffix;
    }

    /** Is there a drawing of this building at this tier (the base always counts as drawn)? */
    public static boolean drawn(String base, Tier t) {
        return t == Tier.BASE ? Blueprints.has(base) : Blueprints.has(drawingFor(base, t));
    }

    /** Why a town may not have premises of this tier yet ("" if it may): the large want masonry, the grand iron and fifty folk. */
    public static String gate(UUID village, Tier t) {
        Villages.Age age = Villages.ageOf(village);
        if (t == Tier.LARGE && age.ordinal() < Villages.Age.STONE.ordinal()) return "large premises want masonry: the Stone Age";
        if (t == Tier.GRAND) {
            if (age.ordinal() < Villages.Age.IRON.ordinal()) return "grand premises want the Iron Age";
            if (Villages.headcount(village) < GRAND_FOLK) return "grand premises want a town of " + GRAND_FOLK + " (it has " + Villages.headcount(village) + ")";
        }
        return "";
    }

    // ================================================================== what a drawing holds

    private static final Map<String, GrowthMath.Capacity> CAPS = new ConcurrentHashMap<>();

    /** What a drawing holds, counted off it (GrowthMath.capacity). */
    public static GrowthMath.Capacity capacity(String drawing) {
        return CAPS.computeIfAbsent(drawing, d -> {
            List<GrowthMath.Spot> spots = new ArrayList<>();
            for (Blueprints.Cell c : Blueprints.cells(d)) {
                spots.add(new GrowthMath.Spot(c.key().part().name(), c.key().style().name(), c.dx(), c.h(), c.dz()));
            }
            return GrowthMath.capacity(spots);
        });
    }

    /** Its size against the small building of its kind, for its rent and running costs (GrowthMath.sizeFactor). */
    public static double sizeFactor(String drawing) {
        String base = baseOf(drawing), p = plain(drawing);
        // [basedesign] The small premises as first drawn are small premises: measured against themselves, not today's.
        String bare = p.endsWith(Blueprints.TALL) ? p.substring(0, p.length() - Blueprints.TALL.length()) : p;
        if (old(bare)) base = bare;
        if (base.equals(p) || !Blueprints.has(base)) return 1.0;
        return GrowthMath.sizeFactor(capacity(drawing).floor(), capacity(base).floor());
    }

    // ================================================================== what stands where (kept with the world)

    /** A building whose drawing is not its register name's own: the name, the drawing, whether the business paid for it. */
    record Stand(String structure, String drawing, boolean owned, String firm) {
        CompoundTag save(long anchor) {
            CompoundTag t = new CompoundTag();
            t.putLong("a", anchor);
            t.putString("s", structure);
            t.putString("d", drawing);
            t.putBoolean("o", owned);
            t.putString("f", firm);
            return t;
        }
    }

    /** A business's watch on its premises, its plans and its works. */
    static final class Rec {
        /** Each day's evidence (TURNED...): the last four weeks. */
        final TreeMap<Long, int[]> days = new TreeMap<>();
        @Nullable Project project;
        final List<String> history = new ArrayList<>();
        long lastLook = -1;
        String lastWhy = "";
        long invested;
    }

    /** The works under way: how, the drawing, where, the old place, the builders' order, what it was to cost. */
    static final class Project {
        String kind = "", drawing = "", oldStructure = "", orderId = "", place = "";
        long anchor, oldAnchor, placed;
        int facing;
        long cost;

        CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putString("k", kind);
            t.putString("d", drawing);
            t.putString("os", oldStructure);
            t.putString("o", orderId);
            t.putString("p", place);
            t.putLong("a", anchor);
            t.putLong("oa", oldAnchor);
            t.putLong("pl", placed);
            t.putInt("f", facing);
            t.putLong("c", cost);
            return t;
        }

        static Project load(CompoundTag t) {
            Project p = new Project();
            p.kind = t.getString("k");
            p.drawing = t.getString("d");
            p.oldStructure = t.getString("os");
            p.orderId = t.getString("o");
            p.place = t.getString("p");
            p.anchor = t.getLong("a");
            p.oldAnchor = t.getLong("oa");
            p.placed = t.getLong("pl");
            p.facing = t.getInt("f");
            p.cost = t.getLong("c");
            return p;
        }
    }

    static final class Town {
        final Map<Long, Stand> stands = new LinkedHashMap<>();
        final Map<String, Rec> biz = new LinkedHashMap<>();
    }

    static final class Data extends com.jrpetty.mcassistant.SavedBook {
        final Map<UUID, Town> towns = new HashMap<>();

        static Data load(CompoundTag tag, HolderLookup.Provider p) {
            Data d = new Data();
            for (Tag e : tag.getList("towns", Tag.TAG_COMPOUND)) {
                CompoundTag t = (CompoundTag) e;
                if (!t.hasUUID("id")) continue;
                Town town = new Town();
                for (Tag s : t.getList("stands", Tag.TAG_COMPOUND)) {
                    CompoundTag x = (CompoundTag) s;
                    town.stands.put(x.getLong("a"), new Stand(x.getString("s"), x.getString("d"), x.getBoolean("o"), x.getString("f")));
                }
                for (Tag b : t.getList("biz", Tag.TAG_COMPOUND)) {
                    CompoundTag x = (CompoundTag) b;
                    Rec r = new Rec();
                    for (Tag dd : x.getList("days", Tag.TAG_COMPOUND)) {
                        CompoundTag y = (CompoundTag) dd;
                        r.days.put(y.getLong("d"), java.util.Arrays.copyOf(y.getIntArray("v"), FIELDS));
                    }
                    if (x.contains("proj")) r.project = Project.load(x.getCompound("proj"));
                    for (Tag h : x.getList("hist", Tag.TAG_STRING)) r.history.add(h.getAsString());
                    r.lastLook = x.getLong("look");
                    r.lastWhy = x.getString("why");
                    r.invested = x.getLong("inv");
                    town.biz.put(x.getString("id"), r);
                }
                d.towns.put(t.getUUID("id"), town);
            }
            return d;
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider p) {
            ListTag all = new ListTag();
            for (Map.Entry<UUID, Town> e : towns.entrySet()) {
                CompoundTag t = new CompoundTag();
                t.putUUID("id", e.getKey());
                ListTag st = new ListTag();
                for (Map.Entry<Long, Stand> s : e.getValue().stands.entrySet()) st.add(s.getValue().save(s.getKey()));
                t.put("stands", st);
                ListTag bs = new ListTag();
                for (Map.Entry<String, Rec> b : e.getValue().biz.entrySet()) {
                    CompoundTag x = new CompoundTag();
                    x.putString("id", b.getKey());
                    Rec r = b.getValue();
                    ListTag ds = new ListTag();
                    for (Map.Entry<Long, int[]> d : r.days.entrySet()) {
                        CompoundTag y = new CompoundTag();
                        y.putLong("d", d.getKey());
                        y.putIntArray("v", d.getValue());
                        ds.add(y);
                    }
                    x.put("days", ds);
                    if (r.project != null) x.put("proj", r.project.save());
                    ListTag hs = new ListTag();
                    for (String h : r.history) hs.add(StringTag.valueOf(h));
                    x.put("hist", hs);
                    x.putLong("look", r.lastLook);
                    x.putString("why", r.lastWhy);
                    x.putLong("inv", r.invested);
                    bs.add(x);
                }
                t.put("biz", bs);
                all.add(t);
            }
            tag.put("towns", all);
            return tag;
        }
    }

    /** Every anchor's stand across the world, for the drawing look-ups that know only an anchor (BuildGoal.plan). */
    private static final Map<Long, Stand> INDEX = new ConcurrentHashMap<>();
    @Nullable private static volatile Object loadedFor;
    @Nullable private static Data loose;

    static Data data() {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null || server.overworld() == null) {
            if (loose == null) loose = new Data();
            if (loadedFor != loose) reindex(loose, loose);
            return loose;
        }
        Data d = server.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(Data::new, Data::load, null), "mc_assistant_bigpremises");
        if (loadedFor != server) reindex(d, server);
        return d;
    }

    private static synchronized void reindex(Data d, Object owner) {
        INDEX.clear();
        for (Town t : d.towns.values()) INDEX.putAll(t.stands);
        HELD.clear();
        loadedFor = owner;
    }

    static Town town(UUID village) {
        return data().towns.computeIfAbsent(village, k -> new Town());
    }

    static Rec rec(UUID village, String id) {
        return town(village).biz.computeIfAbsent(id, k -> new Rec());
    }

    static void dirty() {
        data().setDirty();
    }

    /** Tests: forgotten, as at a new world. */
    public static void resetForTests() {
        Data d = data();
        d.towns.clear();
        INDEX.clear();
        HELD.clear();
        PLANS.clear();
        d.setDirty();
    }

    /** Tests: the register written out and read back, as a stop and a start. */
    public static void reloadForTests(HolderLookup.Provider p) {
        Data d = data();
        Data back = Data.load(d.save(new CompoundTag(), p), p);
        d.towns.clear();
        d.towns.putAll(back.towns);
        reindex(d, loadedFor);
    }

    /**
     * The drawing standing at this anchor for a look-up by this name (BuildGoal.plan and box): a large bakery's "bakery",
     * its theme's "medieval/bakery" or its Iron Age "bakery_tall", read as the "bakery_large" that stands; anything else
     * as asked.
     */
    public static String standing(String name, BlockPos anchor) {
        loaded();
        if (INDEX.isEmpty()) return name;
        Stand s = INDEX.get(anchor.asLong());
        if (s == null) return name;
        String p = plain(name);
        boolean tall = p.endsWith(Blueprints.TALL);
        if (tall) p = p.substring(0, p.length() - Blueprints.TALL.length());
        if (!p.equals(s.structure()) && !p.equals(baseOf(s.drawing()))) return name;
        if (p.equals(s.drawing())) return name;
        String d = s.drawing();
        // [basedesign] Old small premises raised a storey in the Iron Age: the old drawing raised ("shop_old_tall").
        if (tall && old(d)) d += Blueprints.TALL;
        int slash = name.indexOf('/');
        return slash > 0 ? name.substring(0, slash + 1) + d : d;
    }

    // ================================================================== [basedesign] the small premises as first drawn

    /**
     * [basedesign] A world opened for the first time since the trades' small premises were drawn afresh: every one of
     * its towns' businesses standing in small premises keeps the drawing it was built to (keepOldBases). Once per world
     * (Ledger.basesDrawn); a new world's register starts sorted, so nothing built in it is ever taken for an old one.
     */
    public static void sortBases(MinecraftServer server) {
        if (server == null || server.overworld() == null) return;
        int was = Ledger.basesDrawn();
        if (was >= BASES) return;
        int kept = 0;
        for (UUID village : Ledger.towns()) kept += keepOldBases(village);
        Ledger.basesDrawn(BASES);
        LOG.info("[MCA-BASES] small premises drawn afresh: {} standing business(es) kept to the drawing they were built to", kept);
    }

    /**
     * [basedesign] A town's businesses standing in small premises built before they were drawn afresh, kept as they stand: each is written down
     * here as standing to its trade's old drawing ("shop_old", raised as "shop_old_tall" if the Iron Age put a storey on it),
     * so its repairs, its renovation, its make-overs, its counters, tables, beds, lamps and chimneys all go by the building
     * that is there, and none is pulled down or rebuilt to the new look. Its renovation stamp is carried over to the old
     * drawing's name (the same design: not out of date). An empty building left standing (VACANT) with a small drawing keeps
     * the old one too, and a larger tier's stamp is its own drawing's. Returns how many were kept.
     */
    public static int keepOldBases(UUID village) {
        int n = 0;
        Town town = town(village);
        for (Ledger.Building b : Ledger.buildings(village)) {
            long key = b.anchor().asLong();
            Stand s = town.stands.get(key);
            String trade = b.structure();
            if (s == null && TRADES.contains(trade) && Blueprints.has(oldOf(trade))) {
                s = new Stand(trade, oldOf(trade), false, "");
                town.stands.put(key, s);
                INDEX.put(key, s);
                n++;
            } else if (s != null && tierOf(s.drawing()) == Tier.BASE && !old(stripTall(plain(s.drawing())))
                    && TRADES.contains(stripTall(plain(s.drawing()))) && Blueprints.has(oldOf(stripTall(plain(s.drawing()))))) {
                // an empty shop (or one moved into) whose drawing was written down as the small one: the old small one
                String p = plain(s.drawing()), d = oldOf(stripTall(p)) + (p.endsWith(Blueprints.TALL) ? Blueprints.TALL : "");
                s = new Stand(s.structure(), d, s.owned(), s.firm());
                town.stands.put(key, s);
                INDEX.put(key, s);
                n++;
            }
            if (s == null) continue;
            Renovation.Stamp was = Renovation.stamp(village, b.anchor());
            if (was == null) continue;
            if (old(stripTall(plain(s.drawing())))) {
                // the same design under its kept name: "shop" -> "shop_old", "shop_tall" -> "shop_old_tall"
                String bare = stripTall(Themes.bare(was.drawing()));
                if (!bare.equals(baseOf(s.drawing()))) continue;
                String to = Themes.design(village, oldOf(bare) + (was.drawing().endsWith(Blueprints.TALL) ? Blueprints.TALL : ""));
                if (!to.equals(was.drawing())) {
                    Renovation.stampAs(village, b.anchor(), new Renovation.Stamp(was.version(), to, was.theme(), was.age(), was.style(), was.day()));
                }
            } else if (tierOf(s.drawing()) != Tier.BASE) {
                // a larger tier stands as it was built: stamped with its own drawing, not its trade's small one
                Renovation.Stamp now = Renovation.current(village, b, was.day());
                if (now.version() != was.version() || !now.drawing().equals(was.drawing())) {
                    Renovation.stampAs(village, b.anchor(), new Renovation.Stamp(now.version(), now.drawing(), was.theme(), was.age(), was.style(), was.day()));
                }
            }
        }
        // Off the register: the roadside inns the town has put up (Roadside), and its folk's and players' own premises on
        // the estate's books (PropertyMarket), which come onto the register if the town takes them back.
        for (Map.Entry<String, String> e : Ledger.notes(village).entrySet()) {
            if (!e.getKey().startsWith(Roadside.NOTE)) continue;
            Roadside.House h;
            try {
                h = Roadside.House.decode(village, UUID.fromString(e.getKey().substring(Roadside.NOTE.length())), e.getValue());
            } catch (IllegalArgumentException bad) {
                continue;
            }
            if (h == null || "paying".equals(h.state)) continue;                 // not begun: it goes up to today's drawing
            n += keepOld(town, Roadside.DRAWING, h.anchor);
        }
        CompoundTag estate = PropertyMarket.estate(village);
        for (String k : estate.getAllKeys()) {
            CompoundTag t = estate.getCompound(k);
            String d = t.getString("drawing");
            if (!TRADES.contains(d) || "plot".equals(t.getString("use"))) continue;
            n += keepOld(town, d, BlockPos.of(t.getLong("anchor")));
        }
        if (n > 0) {
            forgetLayouts();
            dirty();
        }
        return n;
    }

    /** [basedesign] A trade's small premises off the register kept to its old drawing where nothing is written down. */
    private static int keepOld(Town town, String trade, BlockPos at) {
        long key = at.asLong();
        if (town.stands.containsKey(key) || INDEX.containsKey(key) || !Blueprints.has(oldOf(trade))) return 0;
        Stand s = new Stand(trade, oldOf(trade), false, "");
        town.stands.put(key, s);
        INDEX.put(key, s);
        return 1;
    }

    private static String stripTall(String p) {
        return p.endsWith(Blueprints.TALL) ? p.substring(0, p.length() - Blueprints.TALL.length()) : p;
    }

    /** The register read in for this server, once (it is the world's: a look-up before anything else asked for it). */
    static void loaded() {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server != null && loadedFor != server && server.overworld() != null) data();
    }

    /** The drawing a town's building stands to: its stand's, else its register name's. */
    public static String drawingOf(Ledger.Building b) {
        loaded();
        Stand s = INDEX.get(b.anchor().asLong());
        return s != null && (s.structure().equals(b.structure()) || baseOf(s.drawing()).equals(b.structure())) ? s.drawing() : b.structure();
    }

    /** The tier of a town's building. */
    public static Tier tierAt(Ledger.Building b) {
        return tierOf(drawingOf(b));
    }

    /** The tier of whatever stands at an anchor (the small one if nothing is written down there). */
    public static Tier tierAt(BlockPos anchor) {
        loaded();
        Stand s = INDEX.get(anchor.asLong());
        return s == null ? Tier.BASE : tierOf(s.drawing());
    }

    /** The size factor of whatever stands at an anchor (Premises: its value and rent). */
    public static double sizeFactorAt(BlockPos anchor) {
        loaded();
        Stand s = INDEX.get(anchor.asLong());
        return s == null ? 1.0 : sizeFactor(s.drawing());
    }

    /** A building to let, named (Premises): "large bakery", "empty premises (was a café)", "shop". */
    public static String listingName(Ledger.Building b) {
        String d = drawingOf(b), base = baseOf(d);
        String what = BuildOrders.title(base).replaceFirst("^an? ", "");
        Tier t = tierOf(d);
        if (b.structure().equals(VACANT)) return (t == Tier.BASE ? "empty premises" : "empty " + t.words) + " (was " + BuildOrders.title(base) + ")";
        return t == Tier.BASE ? what : t.word + " " + what;
    }

    // ================================================================== a business's building

    /** The town's building a business trades from (its register entry near where it is), or null (a firm's stall, a field). */
    @Nullable
    public static Ledger.Building buildingOf(UUID village, Business b) {
        if (b == null || b.at == null || b.type.structures.length == 0) return null;
        Ledger.Building best = null;
        double bd = 6 * 6 + 1;
        for (Ledger.Building x : Ledger.buildings(village)) {
            if (!java.util.Arrays.asList(b.type.structures).contains(x.structure())) continue;
            double d = x.anchor().distSqr(b.at);
            if (d < bd) { bd = d; best = x; }
        }
        return best;
    }

    /** May this business grow at all: its own (a folk's or a player's), trading, from a building of its own kind. */
    static boolean grows(UUID village, Business b) {
        if (b == null || !b.open || b.town() || b.mirror() || Enterprise.isFirm(b) || b.type.size == Business.Size.YARD) return false;
        return buildingOf(village, b) != null;
    }

    /** Its building's size against the small one of its kind (1 for the small one; rent, rates, value and running costs). */
    public static double sizeFactor(UUID village, Business b) {
        Ledger.Building x = buildingOf(village, b);
        return x == null ? 1.0 : sizeFactor(drawingOf(x));
    }

    /** Does the business own the building it trades from (it paid for it): no rent, but it keeps it up. */
    public static boolean owns(UUID village, Business b) {
        Ledger.Building x = buildingOf(village, b);
        if (x == null) return false;
        Stand s = INDEX.get(x.anchor().asLong());
        return s != null && s.owned() && b.id.equals(s.firm());
    }

    /** "large premises", "grand premises", or the type's plain size ("medium premises"). */
    public static String premisesWords(UUID village, Business b) {
        Ledger.Building x = buildingOf(village, b);
        Tier t = x == null ? Tier.BASE : tierAt(x);
        if (t == Tier.BASE) return b.type.size == Business.Size.YARD ? "" : b.type.size.name().toLowerCase(Locale.ROOT) + " premises";
        return t.words + (owns(village, b) ? " of its own" : "");
    }

    /** The tier's word for a business's line on the town's list ("large", "grand"), or "" for the small. */
    public static String tierWord(UUID village, Business b) {
        Ledger.Building x = buildingOf(village, b);
        return x == null || tierAt(x) == Tier.BASE ? "" : tierAt(x).word;
    }

    /** What its building holds now. */
    @Nullable
    public static GrowthMath.Capacity capacityOf(UUID village, Business b) {
        Ledger.Building x = buildingOf(village, b);
        return x == null ? null : capacity(drawingOf(x));
    }

    /** Its share of the stores, as a factor on its type's (its shelves against the small building's). */
    public static double stockFactor(UUID village, Business b) {
        Ledger.Building x = buildingOf(village, b);
        if (x == null) return 1.0;
        String d = drawingOf(x), base = baseOf(d);
        if (tierOf(d) == Tier.BASE || !Blueprints.has(base)) return 1.0;
        int now = capacity(d).stock() + capacity(d).counters(), was = Math.max(1, capacity(base).stock() + capacity(base).counters());
        return Math.max(1.0, Math.min(6.0, now / (double) was));
    }

    /** More hands a business's bigger building finds work for, past the small one's (Hospitality, StoreStaff). */
    public static int extraHands(UUID village, String structure) {
        int n = 0;
        for (Ledger.Building x : Ledger.buildings(village)) {
            if (!x.structure().equals(structure)) continue;
            String d = drawingOf(x), base = baseOf(d);
            if (tierOf(d) == Tier.BASE || !Blueprints.has(base)) continue;
            n = Math.max(n, Math.max(0, capacity(d).staff() - capacity(base).staff()));
        }
        return n;
    }

    /** A town's bigger dining rooms draw a few more evenings out (Diners.decides): a point in the hundred for a large one,
     *  three for a grand, five at most. */
    public static int diningPull(@Nullable UUID village) {
        if (village == null || INDEX.isEmpty()) return 0;
        int n = 0;
        for (Ledger.Building x : Ledger.buildings(village)) {
            if (DiningPlaces.Kind.of(x.structure()) == null) continue;
            Tier t = tierAt(x);
            n += t == Tier.GRAND ? 3 : t == Tier.LARGE ? 1 : 0;
        }
        return Math.min(5, n);
    }

    // ================================================================== the evidence

    /** A day's evidence: turned away; the longest line; most in use at once and the room then; its stock room full; its
     *  hands at the room's most; its wares missed in the town; the turned away by the part of the day; and a maker's ovens
     *  and benches at full work. */
    static final int TURNED = 0, QUEUE = 1, INUSE = 2, CAP = 3, STOCKFULL = 4, STAFFFULL = 5, MISSED = 6, PART = 7, MAKERFULL = 11, FIELDS = 12;
    /** Batches a day an oven or a bench turns out at full work, for a maker's (a loaf, a cask). */
    static final int A_STATION_A_DAY = 4;
    static final String[] PARTS = { "in the morning", "at lunch", "in the afternoon", "of an evening" };
    /** The line at a counter folk stand in (ServiceQueue.LINE): longer, and the line is out of the door. */
    static final int LINE = 5;
    /** Days of evidence kept. */
    static final int KEEP_DAYS = 28;

    static int partOfDay(int hour) {
        if (hour < 11) return 0;
        if (hour < 14) return 1;
        if (hour < 18) return 2;
        return 3;
    }

    static int[] day(UUID village, String id, long day) {
        Rec r = rec(village, id);
        int[] d = r.days.computeIfAbsent(day, k -> new int[FIELDS]);
        while (r.days.size() > KEEP_DAYS) r.days.pollFirstEntry();
        return d;
    }

    /** Customers it could not serve: no seat free, no room to wait, or tired of waiting. */
    public static void turnedAway(ServerLevel level, @Nullable UUID village, @Nullable Business b, int n) {
        if (village == null || b == null || n <= 0 || !grows(village, b)) return;
        int[] d = day(village, b.id, Businesses.today(level));
        d[TURNED] += n;
        d[PART + partOfDay(Businesses.clockHour(level))] += n;
        dirty();
    }

    /** So many of its room in use at once (seats taken, counters busy), of so many. */
    public static void inUse(ServerLevel level, @Nullable UUID village, @Nullable Business b, int using, int room) {
        if (village == null || b == null || room <= 0 || !grows(village, b)) return;
        int[] d = day(village, b.id, Businesses.today(level));
        if (using * 1000L / room >= d[INUSE] * 1000L / Math.max(1, d[CAP]) || d[CAP] == 0) {
            d[INUSE] = using;
            d[CAP] = room;
        }
        dirty();
    }

    /** The line at its counter: so many in it. */
    public static void queue(ServerLevel level, @Nullable UUID village, @Nullable Business b, int length) {
        if (village == null || b == null || !grows(village, b)) return;
        int[] d = day(village, b.id, Businesses.today(level));
        if (length > d[QUEUE]) { d[QUEUE] = length; dirty(); }
    }

    /** Its share of the stores was full when it went to order. */
    public static void stockFull(ServerLevel level, @Nullable UUID village, @Nullable Business b) {
        if (village == null || b == null || !grows(village, b)) return;
        day(village, b.id, Businesses.today(level))[STOCKFULL] = 1;
        dirty();
    }

    /** A place to eat out with no table free when a diner came (Diners.start). */
    static void noTable(ServerLevel level, UUID village, DiningPlaces.Place p) {
        turnedAway(level, village, Businesses.of(village, p.kind.structure), 1);
    }

    /** A diner sat down: the tables in use there now (Diners.start). */
    static void tablesInUse(ServerLevel level, UUID village, DiningPlaces.Place p, int using) {
        inUse(level, village, Businesses.of(village, p.kind.structure), using, p.tables.size());
    }

    /** The business behind a trade's counter (ServiceQueue): the shop's, the café's, the tavern's... */
    @Nullable
    static Business behind(UUID village, ServiceRole role) {
        return village == null ? null : Businesses.of(village, role.id);
    }

    /** Was this day short of room? */
    static boolean shortOfRoom(int[] d, boolean maker) {
        return d[TURNED] >= 2 || d[QUEUE] >= LINE || d[CAP] > 0 && d[INUSE] >= d[CAP] || d[STOCKFULL] > 0 && d[MISSED] > 0
            || d[STAFFFULL] > 0 && d[TURNED] > 0 || maker && d[MAKERFULL] > 0 && d[MISSED] >= 3;
    }

    /** Days of the last {@code n} before {@code today} that were short of room. */
    static int shortDays(UUID village, Business b, long today, int n) {
        Rec r = rec(village, b.id);
        boolean maker = Businesses.sellsToStores(b.type);
        int k = 0;
        for (Map.Entry<Long, int[]> e : r.days.entrySet()) {
            if (e.getKey() >= today || today - e.getKey() > n) continue;
            if (shortOfRoom(e.getValue(), maker)) k++;
        }
        return k;
    }

    /** The evidence of the last {@code n} days before {@code today} added up (the most for the peaks). */
    static int[] sum(UUID village, Business b, long today, int n) {
        int[] s = new int[FIELDS];
        for (Map.Entry<Long, int[]> e : rec(village, b.id).days.entrySet()) {
            if (e.getKey() > today || today - e.getKey() >= n) continue;
            int[] d = e.getValue();
            s[TURNED] += d[TURNED];
            s[QUEUE] = Math.max(s[QUEUE], d[QUEUE]);
            if (d[CAP] > 0 && (s[CAP] == 0 || d[INUSE] * 1000L / d[CAP] > s[INUSE] * 1000L / s[CAP])) { s[INUSE] = d[INUSE]; s[CAP] = d[CAP]; }
            s[STOCKFULL] += d[STOCKFULL];
            s[STAFFFULL] += d[STAFFFULL];
            s[MISSED] += d[MISSED];
            s[MAKERFULL] += d[MAKERFULL];
            for (int i = 0; i < PARTS.length; i++) s[PART + i] += d[PART + i];
        }
        return s;
    }

    /** The morning's look at yesterday: its stock room and its hands against what the building holds; its wares missed. */
    static void yesterday(ServerLevel level, UUID village, Business b, long day) {
        GrowthMath.Capacity c = capacityOf(village, b);
        if (c == null) return;
        int[] d = day(village, b.id, day - 1);
        if (b.stockUnits() >= Businesses.room(village, b) * 9 / 10) d[STOCKFULL] = 1;
        if (Businesses.staff(village, b).size() >= c.staff()) d[STAFFFULL] = 1;
        // Its wares the town's counters had too few of: its own and what it made for the others to sell.
        Set<String> mine = new HashSet<>();
        Business.Day w = b.last(day - 1, 7);
        for (Map.Entry<String, Business.Line> e : w.lines.entrySet()) if (e.getValue().units > 0 || e.getValue().made > 0) mine.add(e.getKey());
        int missed = 0;
        for (Business o : Businesses.all(village)) {
            Business.Day y = o.last(day - 1, 1);
            for (Map.Entry<String, Business.Line> e : y.lines.entrySet()) if (mine.contains(e.getKey())) missed += (int) Math.min(1000, e.getValue().missed);
        }
        d[MISSED] = Math.max(d[MISSED], missed);
        long made = 0;                                                        // a maker's ovens and benches at full work
        for (Business.Line l : b.last(day - 1, 1).lines.values()) made += l.made;
        if (c.stations() > 0 && made >= (long) A_STATION_A_DAY * c.stations()) d[MAKERFULL] = 1;
        dirty();
    }

    // ================================================================== where it could go

    /** A place for the bigger building: its anchor, the way its back is, in words, and whether it is its own ground. */
    record Site(BlockPos anchor, Direction facing, String words, boolean own) {}

    /** One way to grow: what, where, the builders' quote (null for a move), its cost all told and its outlay now (pennies). */
    record Option(String kind, Site site, String drawing, @Nullable BuildOrders.Quote quote, long cost, long outlay, String words,
                  @Nullable Ledger.Building vacant) {}

    /** What a business could do now: its building and tier, the next, why not, and its options, cheapest first. */
    record Plan(@Nullable Ledger.Building at, Tier now, Tier next, String drawing, String whyNot, List<Option> options) {
        @Nullable Option best() {
            return options.isEmpty() ? null : options.get(0);
        }
    }

    private static final Map<String, Object[]> PLANS = new ConcurrentHashMap<>();

    /** The plan for a business, worked out (and kept a minute: a quote reads a few thousand blocks). */
    static Plan plan(ServerLevel level, Villages.Village v, Business b) {
        String key = v.id() + "|" + b.id;
        Object[] got = PLANS.get(key);
        long now = level.getGameTime();
        if (got != null && now - (Long) got[0] < 1200 && now >= (Long) got[0]) return (Plan) got[1];
        Plan p = planNow(level, v, b);
        PLANS.put(key, new Object[]{ now, p });
        return p;
    }

    static Plan planNow(ServerLevel level, Villages.Village v, Business b) {
        UUID id = v.id();
        Ledger.Building at = buildingOf(id, b);
        if (at == null) return new Plan(null, Tier.BASE, Tier.BASE, "", "it has no building of its own to enlarge", List.of());
        String standing = drawingOf(at), base = baseOf(standing);
        Tier now = tierOf(standing), next = now.next();
        if (next == now) return new Plan(at, now, now, standing, "it is as grand as its kind comes", List.of());
        String drawing = drawingFor(base, next);
        if (!drawn(base, next)) return new Plan(at, now, next, drawing, "nobody has drawn a " + next.word + " " + BuildOrders.title(base).replaceFirst("^an? ", "") + " yet", List.of());
        String gate = gate(id, next);
        if (!gate.isEmpty()) return new Plan(at, now, next, drawing, gate, List.of());
        List<Option> out = new ArrayList<>();
        long daily = Math.max(0, b.last(Businesses.today(level) - 1, 7).net() / 7);
        // (a) a bigger building of the town's standing empty
        int floorNow = capacity(standing).floor();
        for (Ledger.Building x : Ledger.buildings(id)) {
            if (!x.structure().equals(VACANT)) continue;
            String d = drawingOf(x);
            if (!java.util.Arrays.asList(b.type.structures).contains(baseOf(d)) || capacity(d).floor() <= floorNow * 13 / 10) continue;
            long fee = Math.round(1000 * sizeFactor(d) * Math.max(1.0, MarketMaker.live(id) ? MarketMaker.priceLevel(id) : 1.0));
            out.add(new Option("move", new Site(x.anchor(), x.facing(), "the empty " + tierOf(d).word + " premises " + PropertyMarket.where(id, x.anchor()), false), d,
                null, fee, fee, "move into the empty " + tierOf(d).words + " " + PropertyMarket.where(id, x.anchor()) + ": a removal, and the bigger rent", x));
        }
        String style = styleFor(level, id);
        // (b) rebuilt on its own ground, with the free ground beside it if need be
        Site own = ownSite(level, v, at, drawing);
        if (own != null) {
            BuildOrders.Options o = new BuildOrders.Options();
            o.ignore = at.anchor();
            BuildOrders.Quote q = BuildOrders.quote(level, id, drawing, style, own.anchor(), own.facing(), null, o);
            if (q.ok) {
                long lost = Math.round(daily * (q.eta == null ? 7 : Math.max(1, q.eta.days())));
                out.add(new Option("rebuild", own, drawing, q, q.total * 100L + lost, q.deposit * 100L,
                    "rebuild " + own.words() + ": " + q.total + " coins" + (lost > 0 ? ", and about " + lost / 100 + " of trade lost while it's shut" : ""), null));
            }
        }
        // (c) a new building on a free block, the square and the high street first
        Site fresh = newSite(level, v, drawing);
        if (fresh != null) {
            BuildOrders.Quote q = BuildOrders.quote(level, id, drawing, style, fresh.anchor(), fresh.facing(), null, new BuildOrders.Options());
            if (q.ok) out.add(new Option("new", fresh, drawing, q, q.total * 100L, q.deposit * 100L,
                "build new " + fresh.words() + " and move when it stands: " + q.total + " coins", null));
        }
        out.sort(Comparator.comparingLong(Option::cost));
        String why = "";
        if (out.isEmpty()) {
            int[] e = BuildGoal.span(drawing, false);
            int w = e[1] - e[0] + 1, d = e[3] - e[2] + 1;
            String what = next.word + " " + BuildOrders.title(base).replaceFirst("^an? ", "");
            why = Math.min(w, d) > BLOCK ? "a " + what + " is " + w + " by " + d + " on the ground, and no block of the town's plan is bigger than "
                + BLOCK + " by " + BLOCK + " between its streets" : "no ground for a " + what + ": its own lot is hemmed in and no block stands free";
        }
        return new Plan(at, now, next, drawing, why, out);
    }

    /** The style the builders build it in: brick or stone from the ages that have it in the stores, else the town's timber. */
    static String styleFor(ServerLevel level, UUID village) {
        int age = Villages.ageOf(village).ordinal();
        if (age >= Villages.Age.IRON.ordinal() && Market.stock(level, village, s -> s.is(Items.BRICKS)) >= 64) return "brick";
        if (age >= Villages.Age.STONE.ordinal() && Market.stock(level, village, s -> s.is(Items.STONE_BRICKS)) >= 32) return "stone";
        int oak = Market.stock(level, village, s -> s.is(Items.OAK_PLANKS) || s.is(Items.OAK_LOG));
        int spruce = Market.stock(level, village, s -> s.is(Items.SPRUCE_PLANKS) || s.is(Items.SPRUCE_LOG));
        int birch = Market.stock(level, village, s -> s.is(Items.BIRCH_PLANKS) || s.is(Items.BIRCH_LOG));
        return spruce > oak && spruce >= birch ? "spruce" : birch > oak ? "birch" : "oak";
    }

    /** Its own ground for the bigger building: the old one's ground inside the new one's, the rest free and fit to build on. */
    @Nullable
    static Site ownSite(ServerLevel level, Villages.Village v, Ledger.Building at, String drawing) {
        Direction f = at.facing();
        int[] old = BuildGoal.box(at.structure(), at.anchor(), f, false);
        int[] eaves = BuildGoal.box(at.structure(), at.anchor(), f, true);    // its roof's overhang: its own, coming down with it
        for (int r = 0; r <= 9; r++) {
            for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
                if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                BlockPos a = at.anchor().offset(dx, 0, dz);
                int[] nb = BuildGoal.box(drawing, a, f, false);
                if (nb[0] > old[0] || nb[1] < old[1] || nb[2] > old[2] || nb[3] < old[3]) continue;
                String pp = BuildOrders.plotProblem(level, v, drawing, a, f, at.anchor());
                if (!pp.isEmpty()) { why("own: " + pp); continue; }
                String gp = groundProblem(level, v, nb, a.getY(), eaves, at.anchor());
                if (!gp.isEmpty()) { why("own: " + gp); continue; }
                boolean more = (nb[1] - nb[0] + 1) * (nb[3] - nb[2] + 1) > (old[1] - old[0] + 1) * (old[3] - old[2] + 1);
                return new Site(a, f, "on its own ground" + (more ? " and the free ground beside it" : ""), true);
            }
        }
        return null;
    }

    /** A free block for a new building, the square's frontage and the high street first: its middle, its door to the street
     *  nearer the heart. */
    @Nullable
    static Site newSite(ServerLevel level, Villages.Village v, String drawing) {
        UUID id = v.id();
        BlockPos c = v.centre();
        int looked = 0;
        for (BlockPos a0 : blockMiddles(v)) {
            if (looked > 160) break;
            if (!Arrived.at(level, a0)) continue;
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, a0.getX(), a0.getZ());
            BlockPos a = new BlockPos(a0.getX(), y, a0.getZ());
            for (Direction f : backs(a, c)) {
                looked++;
                int[] box = BuildGoal.box(drawing, a, f, false);
                int hx = Math.max(a.getX() - box[0], box[1] - a.getX()), hz = Math.max(a.getZ() - box[2], box[3] - a.getZ());
                if (Villages.builtOver(id, a.getX() - c.getX(), a.getZ() - c.getZ(), hx, hz)) { why("new: lots spoken for"); continue; }
                String pp = BuildOrders.plotProblem(level, v, drawing, a, f, null);
                if (!pp.isEmpty()) { why("new: " + pp); continue; }
                String gp = groundProblem(level, v, box, y, null, null);
                if (!gp.isEmpty()) { why("new: " + gp); continue; }
                if (!streetBefore(level, v, a, box, f)) { why("new: no street walked before its door"); continue; }   // its door onto a street the town walks
                Premises.Zone z = Premises.zone(id, c, a);
                return new Site(a, f, z.name() + ", " + PropertyMarket.where(id, a), false);
            }
        }
        return null;
    }

    /**
     * The middles of the plan's blocks (two lots by two between its streets, BLOCK across) out to the rings laid out, the
     * busiest street first (the square's frontage, then the high street), nearer the heart first: either side of each
     * block's middle line, for a drawing an odd or an even number across.
     */
    static List<BlockPos> blockMiddles(Villages.Village v) {
        BlockPos c = v.centre();
        int reach = CityGrowth.reach(v.id());
        List<Integer> lines = new ArrayList<>();
        com.jrpetty.mcassistant.village.TownLayout plan = Layouts.of(v);
        for (int k = 0; k < (plan.bent() ? Math.max(1, plan.from) : TownPlan.MAX_RINGS); k++) {
            int lo = TownPlan.RING + TownPlan.STREET + k * TownPlan.PERIOD;
            if (lo + BLOCK - 1 > reach) break;
            int mid = lo + BLOCK / 2;
            for (int m : new int[]{ mid - 1, mid }) { lines.add(m); lines.add(-m); }
        }
        List<BlockPos> out = new ArrayList<>();
        for (int x : lines) for (int z : lines) out.add(new BlockPos(c.getX() + x, c.getY(), c.getZ() + z));
        // [layout409] And where the streets bend, wherever there is a block's room between two of them.
        if (plan.bent()) for (int k = Math.max(1, plan.from); k < TownPlan.MAX_RINGS && TownPlan.reach(k + 1) <= reach; k++) {
            for (int[] m : plan.openBlocks(k, BLOCK)) {
                out.add(new BlockPos(c.getX() + m[0], c.getY(), c.getZ() + m[1]));
                out.add(new BlockPos(c.getX() + m[0] - 1, c.getY(), c.getZ() + m[1] - 1));
            }
        }
        out.sort(Comparator.comparingDouble((BlockPos a) -> -Premises.zone(v.id(), c, a).footfall()).thenComparingDouble(a -> a.distSqr(c)));
        return out;
    }

    /** The ways a building on a block may stand, its back away from the heart: along the nearer axis first. */
    static List<Direction> backs(BlockPos a, BlockPos c) {
        int dx = a.getX() - c.getX(), dz = a.getZ() - c.getZ();
        Direction ax = dx >= 0 ? Direction.EAST : Direction.WEST, az = dz >= 0 ? Direction.SOUTH : Direction.NORTH;
        return Math.abs(dx) <= Math.abs(dz) ? List.of(ax, az) : List.of(az, ax);
    }

    /** Is there a street before the building's door, a few blocks out from the middle of its front, that the town walks to
     *  (CityPlan)? */
    static boolean streetBefore(ServerLevel level, Villages.Village v, BlockPos a, int[] box, Direction facing) {
        Direction out = facing.getOpposite();
        int x = out.getStepX() > 0 ? box[1] + 1 : out.getStepX() < 0 ? box[0] - 1 : a.getX();
        int z = out.getStepZ() > 0 ? box[3] + 1 : out.getStepZ() < 0 ? box[2] - 1 : a.getZ();
        BlockPos c = v.centre();
        int back = switch (facing) {
            case EAST -> TownPlan.EAST;
            case SOUTH -> TownPlan.SOUTH;
            case WEST -> TownPlan.WEST;
            default -> TownPlan.NORTH;
        };
        for (int k = 0; k <= 6; k++) {
            int dx = x + out.getStepX() * k - c.getX(), dz = z + out.getStepZ() * k - c.getZ();
            if (TownPlan.isSquare(dx, dz)) return true;
            if (Layouts.street(v, dx, dz)) return CityPlan.frontReached(level, v, dx, dz, back);
        }
        return false;
    }

    /** Why the sites looked at would not do, counted (the tests' and the log's). */
    private static final Map<String, Integer> WHY = new ConcurrentHashMap<>();

    static void why(String reason) {
        if (WHY.size() < 64) WHY.merge(reason, 1, Integer::sum);
    }

    /** A block of the town's plan between its streets, blocks across (two lots and their backs: TownPlan). */
    static final int BLOCK = 2 * TownPlan.LOT;

    /**
     * [staging] The operator's ground for a building too big for any block: the best free block, the building's outer row
     * let over the edge of its streets (never the square, never a building). For the operator's "biz grow" only.
     */
    @Nullable
    static Site stagingSite(ServerLevel level, Villages.Village v, String drawing) {
        UUID id = v.id();
        BlockPos c = v.centre();
        int looked = 0;
        for (BlockPos a0 : blockMiddles(v)) {
            if (looked > 160 || !Arrived.at(level, a0)) continue;
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, a0.getX(), a0.getZ());
            BlockPos a = new BlockPos(a0.getX(), y, a0.getZ());
            for (Direction f : backs(a, c)) {
                looked++;
                int[] box = BuildGoal.box(drawing, a, f, false);
                boolean bad = false;
                for (int x = box[0]; x <= box[1] && !bad; x++) for (int z = box[2]; z <= box[3] && !bad; z++) {
                    int ox = x - c.getX(), oz = z - c.getZ();
                    boolean edge = x == box[0] || x == box[1] || z == box[2] || z == box[3];
                    if (TownPlan.isSquare(ox, oz) || Layouts.street(v, ox, oz) && !edge) bad = true;
                }
                if (bad) continue;
                for (Ledger.Building b : Ledger.buildings(id)) if (BuildOrders.overlaps(b.structure(), b.anchor(), b.facing(), box)) { bad = true; break; }
                if (bad || !groundProblem(level, v, box, y, null, null).isEmpty()) continue;
                return new Site(a, f, Premises.zone(id, c, a).name() + ", " + PropertyMarket.where(id, a) + " (over the street's edge)", false);
            }
        }
        return null;
    }

    /** Why this ground will not do for a building ("" if it will): not loaded, steep, wet, built on, not open ground. */
    static String groundProblem(ServerLevel level, Villages.Village v, int[] box, int y, @Nullable int[] ignore, @Nullable BlockPos ignoreAnchor) {
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
        for (int x = box[0]; x <= box[1]; x++) {
            for (int z = box[2]; z <= box[3]; z++) {
                BlockPos col = new BlockPos(x, y, z);
                if (!Arrived.at(level, col)) return "the ground isn't loaded";
                boolean old = ignore != null && x >= ignore[0] && x <= ignore[1] && z >= ignore[2] && z <= ignore[3];
                if (old) continue;
                Ledger.Building there = TownBlocks.buildingAt(level, v, col);
                if (there != null && (ignoreAnchor == null || !there.anchor().equals(ignoreAnchor))) return "a building stands there";
                int h = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
                lo = Math.min(lo, h);
                hi = Math.max(hi, h);
                BlockState ground = level.getBlockState(new BlockPos(x, h - 1, z));
                if (!ground.getFluidState().isEmpty()) return "it's water";
                if (!BuildPlots.natural(ground) && !ground.is(Blocks.DIRT_PATH) && !ground.is(net.minecraft.tags.BlockTags.LEAVES)) return "something stands there";
            }
        }
        if (lo != Integer.MAX_VALUE && (hi - lo > 3 || Math.abs(y - lo) > 3 || Math.abs(hi - y) > 3)) return "the ground is too steep";
        for (PlayerShops.Shop s : PlayerShops.all(v.id())) {
            if (s.anchor.getX() >= box[0] - 2 && s.anchor.getX() <= box[1] + 2 && s.anchor.getZ() >= box[2] - 2 && s.anchor.getZ() <= box[3] + 2) return "a player's shop stands there";
        }
        return "";
    }

    // ================================================================== the decision

    /** Each morning, after the books (Businesses.morning): the watch kept, the works followed, and a business that has
     *  outgrown its premises left to decide. */
    public static void morning(ServerLevel level, Villages.Village v, long day) {
        UUID id = v.id();
        holdLots(level, v);
        for (Business b : Businesses.all(id)) {
            if (!grows(id, b)) continue;
            yesterday(level, id, b, day);
            Rec r = rec(id, b.id);
            if (r.project != null) { follow(level, v, b, r, day); continue; }
            if (r.lastLook == day || BizGuide.playerOwned(b)) continue;          // a player's business grows when its player says
            r.lastLook = day;
            consider(level, v, b, r, day);
        }
        dirty();
    }

    /** The case for growing, from its books, its watch on its premises and its plan. */
    static GrowthMath.Case caseFor(ServerLevel level, Villages.Village v, Business b, long day, long cost) {
        UUID id = v.id();
        Business.Day w = b.last(day - 1, 7), pw = b.last(day - 8, 7);
        int[] s = sum(id, b, day - 1, 14);
        long trans = Math.max(1, w.trans + pw.trans);
        double uplift = Math.max(0.15, Math.min(1.0, s[TURNED] / (double) trans + (s[MISSED] > 0 ? 0.1 : 0)));
        return new GrowthMath.Case(w.net(), pw.net(), w.revenue, b.lossDays, shortDays(id, b, day, GrowthMath.WINDOW), funds(level, id, b, day), cost,
            uplift, nerve(id, b), true);
    }

    /** What it could raise: its till over half a float, half its folk owners' savings, what its lender would lend it. */
    static long funds(ServerLevel level, UUID village, Business b, long day) {
        long n = Math.max(0, b.till - Businesses.floatOf(b, day) / 2);
        for (Business.Stake s : b.owners) {
            if (s.holder() != Business.Holder.FOLK || s.who() == null) continue;
            VillageFolkEntity f = Homes.loaded(village, s.who());
            if (f != null && f.isAlive()) n += f.purse() / 2 * 100L;
        }
        if (MarketMaker.live(village) || Bank.open(village)) {
            long room = FolkCredit.judge(level, village, b, day).room();
            n += Math.max(0, Math.min(room, FolkCredit.lendable(village) * 100L));
        }
        return n;
    }

    /** Its owner's nerve (Temperament.drive), the first folk owner loaded; nought for none. */
    static int nerve(UUID village, Business b) {
        for (Business.Stake s : b.owners) {
            if (s.holder() != Business.Holder.FOLK || s.who() == null) continue;
            VillageFolkEntity f = Homes.loaded(village, s.who());
            if (f != null) return Temperament.drive(f);
        }
        return 0;
    }

    static void consider(ServerLevel level, Villages.Village v, Business b, Rec r, long day) {
        UUID id = v.id();
        // The cheap questions first: doing well, short of room. Only then the builders' quotes.
        GrowthMath.Verdict first = GrowthMath.decide(caseFor(level, v, b, day, 1));
        if (!first.grow() && !first.why().startsWith("can't raise") && !first.why().startsWith("it would take")) {
            r.lastWhy = first.why();
            return;
        }
        Plan p = plan(level, v, b);
        Option best = p.best();
        if (best == null) { r.lastWhy = p.whyNot(); return; }
        GrowthMath.Verdict verdict = GrowthMath.decide(caseFor(level, v, b, day, best.cost()));
        r.lastWhy = verdict.why();
        if (!verdict.grow()) return;
        String said = commission(level, v, b, best, false);
        if (said.startsWith("!")) r.lastWhy = said.substring(1);
        LOG.info("[MCA-GROW] {}: {} decided to grow ({}): {}", Villages.name(id), b.name, verdict.why(), said);
    }

    // ================================================================== the works

    /**
     * Go ahead with an option: a move at once; a rebuild (the old building taken down into the stores first) or a new
     * building commissioned from the builders, the deposit paid. {@code byPlayer}: a player's word on its screen (its own
     * coin makes up what the till is short of). The words for whoever asked.
     */
    static String commission(ServerLevel level, Villages.Village v, Business b, Option o, boolean byPlayer) {
        UUID id = v.id();
        long day = Businesses.today(level);
        Rec r = rec(id, b.id);
        Ledger.Building at = buildingOf(id, b);
        if (at == null) return "!It has no building to grow from.";
        if (r.project != null) return "!Its works are under way already.";
        if (o.kind().equals("move")) return moveInto(level, v, b, at, o, day);
        BuildOrders.Quote q = o.quote();
        if (q == null) return "!No quote.";
        if (raise(level, id, b, q.deposit * 100L, day) < q.deposit * 100L) {
            return "!" + b.name + " can't put down the " + q.deposit + "-coin deposit: its till, its owners' savings and its lender run to "
                + funds(level, id, b, day) / 100 + ".";
        }
        Project pr = new Project();
        pr.kind = o.kind();
        pr.drawing = o.drawing();
        pr.anchor = o.site().anchor().asLong();
        pr.facing = o.site().facing().get2DDataValue();
        pr.oldAnchor = at.anchor().asLong();
        pr.oldStructure = at.structure();
        pr.placed = day;
        pr.cost = q.total;
        pr.place = o.site().words();
        if (o.kind().equals("rebuild")) {
            int n = salvage(level, v, at);
            Ledger.unbuilt(id, at.anchor(), at.structure());
            forgetStand(id, at.anchor());
            b.note(day, "its old premises taken down for the rebuild: " + n + " blocks and its shelves' goods into the stores");
        }
        BuildOrders.Result res = BuildOrders.placeForFirm(level, b, q);
        if (!res.ok()) {
            if (o.kind().equals("rebuild")) {                                  // never left with nothing: the old drawing's ground is held
                pr.orderId = "";
                r.project = pr;
                dirty();
            }
            return "!" + res.message();
        }
        pr.orderId = res.orderId();
        r.project = pr;
        r.invested += q.deposit * 100L;
        String what = BuildOrders.title(o.drawing());
        history(r, day, "commissioned " + BuildOrders.title(o.drawing()) + " " + pr.place + " for " + q.total + " coins" + (byPlayer ? "" : " (" + r.lastWhy + ")"));
        b.note(day, "commissioned " + BuildOrders.title(o.drawing()) + " " + pr.place + ": " + q.total + " coins all told, " + q.deposit + " down"
            + (q.eta == null ? "" : ", " + q.eta.words()));
        Villages.tell(id, day, pick(day + b.id.hashCode(), COMMISSIONED, capitalise(BusinessBooks.called(b)), what, pr.place));
        VillageFolkEntity owner = ownerFolk(id, b);
        if (owner != null && !byPlayer) {
            owner.persona().remember(day, "I commissioned " + BuildOrders.title(o.drawing()) + " for " + b.name, 4);
            FolkTalk.speak(owner, FolkTalk.pick(owner.getRandom(), "We've outgrown the old place. The builders start on the new one soon.",
                "Bigger premises. The numbers say so, and so do the queues.", "I've signed for a bigger place. Don't tell the bank I was nervous."));
        }
        dirty();
        PLANS.clear();
        return "Commissioned: " + BuildOrders.title(o.drawing()) + " for " + b.name + " " + pr.place + ", " + q.total + " coins all told; " + q.deposit
            + " down out of its till" + (q.eta == null ? "." : ". The builders reckon " + q.eta.words() + ".");
    }

    /** Raise so many pennies into its till: its till first, then half its folk owners' savings, then a loan. What it has. */
    static long raise(ServerLevel level, UUID village, Business b, long need, long day) {
        if (b.till >= need) return b.till;
        long raised = 0;
        Business.Day d = b.today(day);
        for (Business.Stake s : b.owners) {
            if (b.till + raised >= need) break;
            if (s.holder() != Business.Holder.FOLK || s.who() == null) continue;
            VillageFolkEntity f = Homes.loaded(village, s.who());
            if (f == null || !f.isAlive()) continue;
            int coins = (int) Math.min(f.purse() / 2, (need - b.till - raised + 99) / 100);
            if (coins > 0 && f.spend(coins)) raised += coins * 100L;
        }
        if (raised > 0) {
            b.till += raised;
            d.capital += raised;
            b.allTime.capital += raised;
            b.note(day, b.ownersWords() + " put in " + Businesses.pence(raised) + " of their savings toward the new premises");
        }
        if (b.till < need) {
            FolkCredit.purpose = "its new premises";
            Businesses.bankLends(village, b, need - b.till);
        }
        Businesses.dirty();
        return b.till;
    }

    /** The builders ask for a payment (BuildOrders.collect): out of the business's till (raised if need be), into the order's
     *  keeping. The coins paid, or nought if it can't find them all. */
    static int firmPays(ServerLevel level, UUID village, String firm, int coins) {
        Business b = Businesses.of(village, firm);
        if (b == null || coins <= 0) return 0;
        long day = Businesses.today(level);
        if (raise(level, village, b, coins * 100L, day) < coins * 100L) return 0;
        b.till -= coins * 100L;
        Rec r = rec(village, b.id);
        r.invested += coins * 100L;
        b.note(day, "paid the builders " + coins + " coins on its new premises");
        Businesses.dirty();
        dirty();
        return coins;
    }

    /** What the builders held and didn't spend, back into the business's till. */
    static void refundFirm(UUID village, String firm, long pence) {
        Business b = Businesses.of(village, firm);
        if (b == null || pence <= 0) {
            if (pence > 0) Businesses.toTreasury(village, pence);
            return;
        }
        b.till += pence;
        rec(village, b.id).invested -= pence;
        Businesses.dirty();
        dirty();
    }

    /** The owners told (a player's business: its player, if about). */
    static void tellOwners(ServerLevel level, UUID village, String firm, String text) {
        Business b = Businesses.of(village, firm);
        if (b == null || level.getServer() == null) return;
        for (Business.Stake s : b.owners) {
            if (s.holder() != Business.Holder.PLAYER || s.who() == null) continue;
            ServerPlayer p = level.getServer().getPlayerList().getPlayer(s.who());
            if (p != null) p.displayClientMessage(net.minecraft.network.chat.Component.literal(text), false);
        }
    }

    /** The works followed each morning: an order called off or lost cleared, a rebuild whose order never went in placed again. */
    static void follow(ServerLevel level, Villages.Village v, Business b, Rec r, long day) {
        Project pr = r.project;
        if (pr == null) return;
        if (pr.orderId.isEmpty()) {                                             // a rebuild taken down, its order not yet in
            Direction f = Direction.from2DDataValue(pr.facing);
            BuildOrders.Options o = new BuildOrders.Options();
            BuildOrders.Quote q = BuildOrders.quote(level, v.id(), pr.drawing, styleFor(level, v.id()), BlockPos.of(pr.anchor), f, null, o);
            if (q.ok && raise(level, v.id(), b, q.deposit * 100L, day) >= q.deposit * 100L) {
                BuildOrders.Result res = BuildOrders.placeForFirm(level, b, q);
                if (res.ok()) { pr.orderId = res.orderId(); dirty(); }
            }
            return;
        }
        BuildOrders.Status s = BuildOrders.status(level, pr.orderId);
        if (s == null || s.status.equals("cancelled")) {
            history(r, day, "the works on " + BuildOrders.title(pr.drawing) + " were called off");
            r.project = null;
            dirty();
        }
    }

    /** It stands (BuildOrders.complete, a business's order): the register told, the business moved in, the old place
     *  vacated, the news. */
    static void orderBuilt(ServerLevel level, Villages.Village v, CompoundTag o, long day) {
        UUID id = v.id();
        String firm = o.getString("firm");
        Business b = Businesses.of(id, firm);
        BlockPos at = BlockPos.of(o.getLong("anchor"));
        Direction f = Direction.from2DDataValue(o.getInt("facing"));
        String drawing = o.getString("drawing");
        Rec r = b == null ? null : rec(id, b.id);
        Project pr = r == null ? null : r.project;
        if (b == null) {                                                         // the business gone: the building is the town's, empty
            stand(level, v, VACANT, drawing, at, f, false, "");
            Ledger.built(id, VACANT, at, f);
            return;
        }
        String structure = pr != null && !pr.oldStructure.isEmpty() ? pr.oldStructure : structureFor(b, drawing);
        BlockPos old = pr == null ? null : BlockPos.of(pr.oldAnchor);
        if (old != null && !old.equals(at) && pr.kind.equals("new")) vacate(level, v, b, old, structure, day);
        stand(level, v, structure, drawing, at, f, true, b.id);
        Ledger.built(id, structure, at, f);
        Villages.movedTo(id, structure, at);
        b.at = at.immutable();
        r.project = null;
        String where = pr == null ? PropertyMarket.where(id, at) : pr.place;
        history(r, day, "opened " + tierOf(drawing).words + " " + where);
        b.note(day, "moved into its " + tierOf(drawing).words + " " + where + ": " + capacity(drawing).words());
        Villages.tell(id, day, pick(day * 7 + b.id.hashCode(), OPENED, capitalise(BusinessBooks.called(b)), tierOf(drawing).word, where));
        VillageFolkEntity owner = ownerFolk(id, b);
        if (owner != null) {
            owner.persona().remember(day, b.name + " opened in its " + tierOf(drawing).words, 5);
            FolkTalk.speak(owner, FolkTalk.pick(owner.getRandom(), "Room at last. Come in, there's a seat for once.", "The new place is open. Mind the paint.",
                "Bigger premises. Same prices, more chairs."));
        }
        tellOwners(level, id, firm, b.name + " has opened in its " + tierOf(drawing).words + " " + where + ".");
        Businesses.dirty();
        dirty();
        PLANS.clear();
    }

    /** The register name a business's new building goes by: its type's own building of that drawing ("store", "bakery"). */
    static String structureFor(Business b, String drawing) {
        String base = baseOf(drawing);
        for (String s : b.type.structures) if (s.equals(base)) return s;
        return b.type.structures.length > 0 ? b.type.structures[0] : base;
    }

    /** A move into an empty bigger building of the town's: the removal paid, the old place vacated, the register told. */
    static String moveInto(ServerLevel level, Villages.Village v, Business b, Ledger.Building at, Option o, long day) {
        UUID id = v.id();
        Ledger.Building to = o.vacant();
        if (to == null) return "!That building is gone.";
        long fee = o.cost();
        if (raise(level, id, b, fee, day) < fee) return "!" + b.name + " can't pay the " + fee / 100 + "-coin removal.";
        long paid = Businesses.payOut(level, id, b, fee, day);
        Businesses.toTreasury(id, paid);
        Business.Day d = b.today(day);
        d.other += fee;
        d.spent("other", "its removal to bigger premises", fee);
        b.allTime.other += fee;
        String drawing = drawingOf(to), structure = structureFor(b, drawing);
        vacate(level, v, b, at.anchor(), at.structure(), day);
        Ledger.rename(id, to.anchor(), VACANT, structure);
        stand(level, v, structure, drawing, to.anchor(), to.facing(), false, b.id);
        Villages.movedTo(id, structure, to.anchor());
        b.at = to.anchor().immutable();
        Rec r = rec(id, b.id);
        history(r, day, "moved into the " + tierOf(drawing).words + " " + o.site().words());
        b.note(day, "moved into the " + tierOf(drawing).words + " " + PropertyMarket.where(id, to.anchor()) + " (the removal " + Businesses.pence(fee) + ")");
        Villages.tell(id, day, pick(day * 7 + b.id.hashCode(), OPENED, capitalise(BusinessBooks.called(b)), tierOf(drawing).word, PropertyMarket.where(id, to.anchor())));
        dirty();
        PLANS.clear();
        return b.name + " moved into the " + tierOf(drawing).words + " " + PropertyMarket.where(id, to.anchor()) + ".";
    }

    /** The old building left standing empty, to let: its register name "vacant", its drawing kept; bought back from the
     *  business at four fifths of its value if the business owned it and the treasury can. */
    static void vacate(ServerLevel level, Villages.Village v, Business b, BlockPos anchor, String structure, long day) {
        UUID id = v.id();
        Ledger.Building was = null;
        for (Ledger.Building x : Ledger.buildings(id)) if (x.anchor().equals(anchor) && x.structure().equals(structure)) was = x;
        if (was == null) return;
        String drawing = drawingOf(was);
        if (tierOf(drawing) == Tier.BASE && Grow.tall(id, anchor) && Blueprints.has(drawing + Blueprints.TALL)) drawing += Blueprints.TALL;   // raised in the Iron Age
        Stand s = INDEX.get(anchor.asLong());
        if (s != null && s.owned() && b.id.equals(s.firm())) {
            int value = Premises.price(id, v.centre(), anchor, "shop").value() * Premises.BUY_BACK / 100;
            int k = Ledger.takeCoins(id, value);
            if (k > 0) {
                b.till += k * 100L;
                b.note(day, "sold its old premises to the town for " + k + " coins");
            }
        }
        Ledger.rename(id, anchor, structure, VACANT);
        stand(level, v, VACANT, drawing, anchor, was.facing(), false, "");
        forgetLayouts();
    }

    /** Write down what stands at an anchor, and see the town's plans and the layouts it is read by kept up with it. */
    static void stand(ServerLevel level, Villages.Village v, String structure, String drawing, BlockPos at, Direction facing, boolean owned, String firm) {
        UUID id = v.id();
        Stand s = new Stand(structure, drawing, owned, firm);
        town(id).stands.put(at.asLong(), s);
        INDEX.put(at.asLong(), s);
        // Its own drawing, never a storey put on it in the Iron Age (Ages, Grow): the Iron Age's look goes on as it stands.
        if (tierOf(drawing) != Tier.BASE) Ledger.note(id, "tall/" + at.asLong(), "1");
        int[] half = BuildGoal.footprint(drawing);
        Villages.holdLot(id, at, half[0], half[1], facing);
        forgetLayouts();
        dirty();
    }

    /**
     * A building going on the register under a tier's name ("shop_large": stood up by the operator, a player's commission,
     * anything): written down as its trade's ("shop"), its drawing kept by its anchor. Returns the name it goes by.
     */
    public static String registered(UUID village, String name, BlockPos at, Direction facing) {
        if (tierOf(name) == Tier.BASE || !Blueprints.has(plain(name))) return name;
        String base = baseOf(name);
        Stand s = new Stand(base, plain(name), false, "");
        town(village).stands.put(at.asLong(), s);
        INDEX.put(at.asLong(), s);
        Ledger.note(village, "tall/" + at.asLong(), "1");
        int[] half = BuildGoal.footprint(plain(name));
        Villages.holdLot(village, at, half[0], half[1], facing);
        forgetLayouts();
        dirty();
        return base;
    }

    static void forgetStand(UUID village, BlockPos at) {
        town(village).stands.remove(at.asLong());
        INDEX.remove(at.asLong());
        dirty();
    }

    /** Layouts read off a building and kept (its counters, tables, door...) read again: it stands to a new drawing. */
    static void forgetLayouts() {
        DiningPlaces.forget();
        Cafe.forgetCounters();
        Store.forgetLayouts();
        Tavern.forgetNotes();
        TownLife.forgetFittings();
        Kitchen.forgetTables();
        Interiors.forgetPlans();
        CAPS.clear();
    }

    private static final Set<String> HELD = ConcurrentHashMap.newKeySet();

    /** After a start: each bigger building's lots spoken for again (the town's plan builds round it). */
    static void holdLots(ServerLevel level, Villages.Village v) {
        if (!HELD.add(v.id().toString())) return;
        for (Ledger.Building x : Ledger.buildings(v.id())) {
            Stand s = INDEX.get(x.anchor().asLong());
            if (s == null) continue;
            int[] half = BuildGoal.footprint(s.drawing());
            Villages.holdLot(v.id(), x.anchor(), half[0], half[1], x.facing());
        }
    }

    /**
     * The old building taken down, its blocks and what its chests and casks held into the stores (the builders' first job
     * on a rebuild): every block of its drawing and whatever was put in it since (a rug, a pot, a sign), the top down.
     * Returns the blocks taken down.
     */
    static int salvage(ServerLevel level, Villages.Village v, Ledger.Building b) {
        List<BuildGoal.Placement> plan = new ArrayList<>(BuildGoal.plan(b.structure(), b.anchor(), b.facing(), 13));
        int[] box = BuildGoal.box(b.structure(), b.anchor(), b.facing(), true);
        int top = b.anchor().getY();
        for (BuildGoal.Placement p : plan) top = Math.max(top, p.pos().getY());
        Set<BlockPos> cells = new HashSet<>();
        for (BuildGoal.Placement p : plan) if (p.part() != BuildGoal.Part.CLEAR && p.pos().getY() >= b.anchor().getY()) cells.add(p.pos().immutable());
        for (int x = box[0]; x <= box[1]; x++) for (int z = box[2]; z <= box[3]; z++) for (int y = b.anchor().getY(); y <= top + 1; y++) {
            BlockPos q = new BlockPos(x, y, z);
            BlockState st = level.getBlockState(q);
            if (!st.isAir() && !BuildPlots.natural(st) && !BuildGoal.isWildPlant(st) && st.getFluidState().isEmpty()) cells.add(q);
        }
        List<BlockPos> order = new ArrayList<>(cells);
        order.sort(Comparator.comparingInt((BlockPos p) -> -p.getY()));
        int n = 0;
        Map<Item, Integer> back = new HashMap<>();
        for (BlockPos q : order) {
            if (!Arrived.at(level, q)) continue;
            BlockState st = level.getBlockState(q);
            if (st.isAir() || !st.getFluidState().isEmpty()) continue;
            BlockEntity be = level.getBlockEntity(q);
            if (be instanceof Container box2) {
                for (int i = 0; i < box2.getContainerSize(); i++) {
                    ItemStack s = box2.getItem(i);
                    if (!s.isEmpty()) Crafts.store(level, v, s.copy());
                }
                box2.clearContent();
            }
            Item it = st.getBlock().asItem();
            if (st.getBlock() instanceof DoorBlock && st.getValue(DoorBlock.HALF) == net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER) it = Items.AIR;
            if (st.getBlock() instanceof BedBlock && st.getValue(BedBlock.PART) == net.minecraft.world.level.block.state.properties.BedPart.HEAD) it = Items.AIR;
            if (st.is(Blocks.GRASS_BLOCK) || st.is(Blocks.DIRT_PATH)) it = Items.DIRT;
            if (it != Items.AIR) back.merge(it, 1, Integer::sum);
            level.setBlock(q, Blocks.AIR.defaultBlockState(), 2 | 16);
            n++;
        }
        for (Map.Entry<Item, Integer> e : back.entrySet()) {
            int left = e.getValue();
            while (left > 0) {
                int k = Math.min(left, new ItemStack(e.getKey()).getMaxStackSize());
                Crafts.store(level, v, new ItemStack(e.getKey(), k));
                left -= k;
            }
        }
        forgetLayouts();
        return n;
    }

    // ================================================================== a player's word, and the operator's

    /** A player's business: its next premises commissioned on its screen (the cheapest option). The words for the player. */
    public static String expand(ServerPlayer p, UUID village, Business b) {
        ServerLevel level = p.serverLevel();
        Villages.Village v = Villages.get(village);
        if (v == null) return "!No town.";
        if (!b.ownedBy(p.getUUID()) && !p.hasPermissions(2)) return "!It isn't yours to enlarge.";
        if (!grows(village, b)) return "!" + b.name + " has no building of its own to enlarge: lease bigger premises on the Premises page.";
        PLANS.remove(village + "|" + b.id);
        Plan plan = plan(level, v, b);
        Option best = plan.best();
        if (best == null) return "!Not now: " + plan.whyNot() + ".";
        long day = Businesses.today(level);
        long outlay = best.outlay();
        // A player's own coin makes up what the till is short of (put in, as its owner may: Businesses.invest).
        if (b.ownedBy(p.getUUID()) && b.till < outlay) {
            int shortBy = (int) ((outlay - b.till + 99) / 100);
            String put = Businesses.invest(level, village, b, p, shortBy);
            if (b.till < outlay) return "!The till is " + shortBy + " coins short of the " + outlay / 100 + " wanted now, and you couldn't make it up: " + put;
        }
        String said = commission(level, v, b, best, true);
        history(rec(village, b.id), day, "its owner " + p.getName().getString() + " gave the word");
        return said;
    }

    /** The works called off from the screen: what the builders hadn't spent back into the till. */
    public static String cancel(ServerPlayer p, UUID village, Business b) {
        Rec r = rec(village, b.id);
        if (!b.ownedBy(p.getUUID()) && !p.hasPermissions(2)) return "!Not yours to call off.";
        if (r.project == null) return "!Nothing under way.";
        String said = r.project.orderId.isEmpty() ? "Called off." : BuildOrders.cancelForFirm(p.serverLevel(), r.project.orderId);
        history(r, Businesses.today(p.serverLevel()), "the works were called off");
        r.project = null;
        dirty();
        PLANS.clear();
        return said;
    }

    /**
     * The operator's word ("biz grow"): a business's building put up to its next tier at once, for staging: on its own
     * ground (with the free ground beside it) if it can be, else on the best free block; the old one's blocks into the
     * stores. Nothing is charged (staging); everything else is as if the builders had done it.
     */
    public static String adminGrow(ServerLevel level, Villages.Village v, Business b) {
        UUID id = v.id();
        Ledger.Building at = buildingOf(id, b);
        if (at == null) return "!" + b.name + " has no building of its own.";
        String standing = drawingOf(at), base = baseOf(standing);
        Tier next = tierOf(standing).next();
        if (next == tierOf(standing)) return "!" + b.name + " is as grand as its kind comes.";
        String drawing = drawingFor(base, next);
        if (!Blueprints.has(drawing)) {
            if (next == Tier.LARGE && Blueprints.has(drawingFor(base, Tier.GRAND))) drawing = drawingFor(base, Tier.GRAND);
            else return "!There is no " + drawingFor(base, next) + " drawing yet.";
        }
        long day = Businesses.today(level);
        Site site = ownSite(level, v, at, drawing);
        boolean own = site != null;
        if (site == null) site = newSite(level, v, drawing);
        if (site == null) site = stagingSite(level, v, drawing);               // staging: a building too big for any block
        if (site == null) return "!No ground for " + drawing + ": its lot is hemmed in and no free block will take it.";
        Rec r = rec(id, b.id);
        if (r.project != null && !r.project.orderId.isEmpty()) {
            CompoundTag o = BuildOrders.orderForTests(r.project.orderId);
            if (o != null && o.getString("status").equals("open")) BuildOrders.cancelQuietly(level, r.project.orderId);
        }
        r.project = null;
        String structure = at.structure();
        if (own) {
            salvage(level, v, at);
            Ledger.unbuilt(id, at.anchor(), structure);
            forgetStand(id, at.anchor());
        }
        stampSite(level, v, drawing, site.anchor(), site.facing());
        if (!own) vacate(level, v, b, at.anchor(), structure, day);
        stand(level, v, structure, drawing, site.anchor(), site.facing(), true, b.id);
        Ledger.built(id, structure, site.anchor(), site.facing());
        Villages.movedTo(id, structure, site.anchor());
        b.at = site.anchor().immutable();
        history(r, day, "put up to " + tierOf(drawing).words + " " + site.words() + " by the operator");
        b.note(day, "its " + tierOf(drawing).words + " put up " + site.words() + " (staged): " + capacity(drawing).words());
        Villages.tell(id, day, pick(day * 7 + b.id.hashCode(), OPENED, capitalise(BusinessBooks.called(b)), tierOf(drawing).word, site.words()));
        Businesses.dirty();
        dirty();
        PLANS.clear();
        return b.name + " is in its " + tierOf(drawing).words + " " + site.words() + " (" + drawing + ", " + capacity(drawing).sizeWords() + "): "
            + capacity(drawing).words() + ".";
    }

    /** The ground made good and the drawing stood up whole, in the town's own materials' looks (staging). */
    static void stampSite(ServerLevel level, Villages.Village v, String drawing, BlockPos anchor, Direction facing) {
        int[] box = BuildGoal.box(drawing, anchor, facing, false);
        Set<Long> own = new HashSet<>();
        int top = anchor.getY();
        for (BuildGoal.Placement p : BuildGoal.plan(drawing, anchor, facing, 13)) { own.add(p.pos().asLong()); top = Math.max(top, p.pos().getY()); }
        for (int x = box[0]; x <= box[1]; x++) for (int z = box[2]; z <= box[3]; z++) for (int y = anchor.getY(); y <= Math.min(top, anchor.getY() + 14); y++) {
            BlockPos q = new BlockPos(x, y, z);
            if (own.contains(q.asLong())) continue;
            BlockState st = level.getBlockState(q);
            if (!st.isAir() && !st.hasBlockEntity()) {
                Item it = st.is(Blocks.GRASS_BLOCK) ? Items.DIRT : st.getBlock().asItem();
                if (it != Items.AIR && !BuildGoal.isWildPlant(st)) Crafts.store(level, v, new ItemStack(it));
                level.setBlock(q, Blocks.AIR.defaultBlockState(), 2 | 16);
            }
        }
        for (BlockPos q : BuildGoal.fillCells(level, anchor, box)) {
            if (level.getBlockState(q).isAir() || !level.getBlockState(q).getFluidState().isEmpty()) level.setBlock(q, Blocks.COBBLESTONE.defaultBlockState(), 2 | 16);
        }
        String style = styleFor(level, v.id());
        BuildGoal.stamp(level, drawing, anchor, facing, 13, com.jrpetty.mcassistant.Showcase.painter(BuildOrders.palette(style)));
    }

    // ================================================================== on its page, in words, in talk

    /** Its premises on its screen (BusinessBooks.books "room"): what it has, how full, why it would grow, the next, the works. */
    public static CompoundTag page(ServerLevel level, UUID village, Business b, @Nullable net.minecraft.world.entity.player.Player viewer) {
        CompoundTag t = new CompoundTag();
        Villages.Village v = Villages.get(village);
        Ledger.Building at = buildingOf(village, b);
        long day = Businesses.today(level);
        t.putBoolean("has", at != null && v != null && !b.town() && !b.mirror());
        if (at == null || v == null) {
            t.putString("words", Enterprise.isFirm(b) ? "It trades from a stall or a room, with no building of its own to enlarge: bigger premises are leased on the Premises page."
                : "It has no building of its own.");
            return t;
        }
        String standing = drawingOf(at);
        GrowthMath.Capacity c = capacity(standing);
        Tier tier = tierOf(standing);
        t.putString("tier", tier.word);
        t.putString("words", capitalise(tier == Tier.BASE ? "its first premises" : tier.words) + (owns(village, b) ? ", its own" : ", the town's, rented")
            + ": " + BuildOrders.title(standing).replaceFirst("^an? ", "") + ", " + c.sizeWords());
        t.putString("holds", "Holds " + c.words() + "; work for " + c.staff() + (c.staff() == 1 ? " hand" : " hands") + ".");
        int[] s = sum(village, b, day, 14);
        t.putString("peak", peakWords(s, c));
        int sd = shortDays(village, b, day + 1, 14);
        t.putString("fortnight", "Short of room " + sd + (sd == 1 ? " day" : " days") + " of the last 14" + (s[TURNED] > 0 ? ": turned away " + s[TURNED] : "")
            + (s[QUEUE] >= LINE ? (s[TURNED] > 0 ? ", " : ": ") + "the line out of the door" : "") + ".");
        String verdict = verdict(village, b, day);
        if (!verdict.isEmpty()) t.putString("verdict", verdict);
        double factor = sizeFactor(standing);
        long keep = Businesses.keepRent(village, b);
        t.putString("costs", (owns(village, b) ? "No rent (its own building)" : "Rent " + Businesses.pence(Businesses.rent(village, b)) + " a day")
            + ", repairs " + Businesses.pence(keep / 10) + " a day, " + GrowthMath.lights(factor) + (GrowthMath.lights(factor) == 1 ? " torch" : " torches") + " a night"
            + (factor > 1.01 ? String.format(Locale.ROOT, " (%.1f× the small place's)", factor) : "") + ".");
        Rec r = rec(village, b.id);
        t.putString("why", r.lastWhy);
        boolean act = viewer != null && (b.ownedBy(viewer.getUUID()) || viewer.hasPermissions(2));
        t.putBoolean("act", act);
        t.putBoolean("player", BizGuide.playerOwned(b));
        if (r.project != null) {
            CompoundTag pj = new CompoundTag();
            pj.putString("what", capitalise(BuildOrders.title(r.project.drawing)) + " " + r.project.place);
            if (!r.project.orderId.isEmpty()) {
                BuildOrders.Status st = BuildOrders.status(level, r.project.orderId);
                if (st != null) {
                    pj.putInt("percent", st.percent);
                    ListTag l = new ListTag();
                    for (String x : st.lines()) l.add(StringTag.valueOf(x));
                    pj.put("lines", l);
                }
            } else {
                pj.putString("waiting", "the old place is down; the builders' order waits on the deposit");
            }
            t.put("project", pj);
        } else if (act || BizGuide.playerOwned(b) || viewer == null) {
            Plan p = plan(level, v, b);
            CompoundTag nx = new CompoundTag();
            nx.putString("tier", p.next().word);
            if (p.best() == null) nx.putString("whyNot", p.whyNot());
            else {
                Option o = p.best();
                GrowthMath.Capacity nc = capacity(o.drawing());
                nx.putString("drawing", o.drawing());
                nx.putString("title", capitalise(BuildOrders.title(o.drawing()).replaceFirst("^an? ", "")));
                nx.putString("size", nc.sizeWords());
                nx.putString("holds", nc.words() + "; work for " + nc.staff() + " hands");
                nx.putString("where", o.site().words());
                nx.putString("how", o.words());
                nx.putLong("cost", o.cost() / 100);
                nx.putLong("outlay", o.outlay() / 100);
                if (o.quote() != null) {
                    BuildOrders.Quote q = o.quote();
                    nx.putString("time", q.eta == null ? "" : q.eta.words());
                    ListTag mats = new ListTag();
                    List<BuildOrders.Material> ms = new ArrayList<>(q.materials);
                    ms.sort(Comparator.comparingDouble(BuildOrders.Material::total).reversed());
                    for (int i = 0; i < Math.min(6, ms.size()); i++) mats.add(StringTag.valueOf(ms.get(i).count() + " " + ms.get(i).name().toLowerCase(Locale.ROOT)));
                    nx.put("materials", mats);
                    nx.putString("money", q.total + " coins all told: " + q.deposit + " down, " + q.stage + " when " + BuildOrders.STAGE_AT + "% is laid, "
                        + q.balance + " at the end");
                }
                double nf = sizeFactor(o.drawing());
                long baseRent = Businesses.baseRent(village, b);
                nx.putString("after", "Then: " + (o.kind().equals("move") ? "rent " + Businesses.pence(GrowthMath.rent(baseRent, nf)) + " a day"
                    : "no rent (its own), rates and repairs on " + String.format(Locale.ROOT, "%.1f×", nf) + " the floor") + ", repairs "
                    + Businesses.pence(GrowthMath.rent(baseRent, nf) / 10) + " a day, " + GrowthMath.lights(nf) + " torches a night");
                List<String> others = new ArrayList<>();
                for (int i = 1; i < p.options().size(); i++) others.add(p.options().get(i).words());
                if (!others.isEmpty()) nx.putString("others", "Or: " + String.join("; or ", others) + ".");
            }
            t.put("next", nx);
        }
        ListTag h = new ListTag();
        for (String x : r.history) h.add(StringTag.valueOf(x));
        t.put("history", h);
        return t;
    }

    static String peakWords(int[] s, GrowthMath.Capacity c) {
        if (s[CAP] > 0) {
            String what = c.seats() > 0 || c.tables() > 0 ? "tables" : "counters";
            return s[INUSE] + " of its " + s[CAP] + " " + what + " taken at its busiest (" + s[INUSE] * 100 / s[CAP] + "%)"
                + (s[QUEUE] > 0 ? "; the longest line " + s[QUEUE] : "") + ".";
        }
        return s[QUEUE] > 0 ? "The longest line at its counter: " + s[QUEUE] + "." : "Nothing counted at its busiest yet.";
    }

    /** "turned away 14 at lunch: the room's full", or "" (How it earns, the screen). */
    static String verdict(UUID village, Business b, long day) {
        int[] s = sum(village, b, day, 7);
        if (s[TURNED] <= 0) return "";
        int most = 0;
        for (int i = 1; i < PARTS.length; i++) if (s[PART + i] > s[PART + most]) most = i;
        String when = s[PART + most] * 2 >= s[TURNED] ? " " + PARTS[most] : "";
        String why = s[CAP] > 0 && s[INUSE] >= s[CAP] ? "the room's full" : s[QUEUE] >= LINE ? "the line's out of the door" : "no room to serve them";
        return "turned away " + s[TURNED] + when + ": " + why;
    }

    /** What "How it earns" says of its premises (BizReckon.facts): the turned away and why, the idle room, room to grow. */
    static void facts(ServerLevel level, UUID village, Business b, BizMath.Facts f) {
        if (!grows(village, b)) return;
        long day = f.today;
        int[] s = sum(village, b, day, 7);
        GrowthMath.Capacity c = capacityOf(village, b);
        f.roomWhy = verdict(village, b, day);
        if (!f.roomWhy.isEmpty()) f.roomWhy = capitalise(f.roomWhy);
        f.roomTurned = s[TURNED];
        Ledger.Building at = buildingOf(village, b);
        if (at != null && tierAt(at) != Tier.BASE && s[CAP] > 0 && s[INUSE] * 100 / s[CAP] < 45) {
            f.roomIdle = "The " + tierAt(at).words + " ran at " + s[INUSE] * 100 / s[CAP] + "% at its busiest: rent and keep for room it doesn't use";
            f.roomIdleCost = Math.round((Businesses.keepRent(village, b) - Businesses.baseRent(village, b)) * 7.0);
        }
        Rec r = rec(village, b.id);
        int sd = shortDays(village, b, day + 1, 14);
        if (r.project != null) f.roomGrow = "Room to grow: " + BuildOrders.title(r.project.drawing) + " going up " + r.project.place + ".";
        else if (c != null && sd > 0) f.roomGrow = "Room to grow: short of room " + sd + " days of the last 14" + (r.lastWhy.isEmpty() ? "." : "; " + r.lastWhy + ".");
        else if (c != null) f.roomGrow = "Room to grow: its " + c.words() + " are enough for its trade.";
    }

    /** A line for "How's business?" from its owner or a hand: the new place, or the old one outgrown; "" if neither. */
    static String talkLine(ServerLevel level, UUID village, Business b, long day) {
        if (!grows(village, b)) return "";
        Rec r = rec(village, b.id);
        if (r.project != null) return pick(day, BUILDING, BuildOrders.title(r.project.drawing), r.project.place, "");
        Ledger.Building at = buildingOf(village, b);
        for (int i = r.history.size() - 1; i >= 0; i--) {
            String h = r.history.get(i);
            int bar = h.indexOf('|');
            long when = bar > 0 ? Long.parseLong(h.substring(0, bar)) : -100;
            if (day - when <= 14 && h.contains("opened") && at != null) return pick(day, NEW_PLACE, tierAt(at).words, "", "");
        }
        int sd = shortDays(village, b, day + 1, 14);
        if (sd >= 5) return pick(day, OUTGROWN, Integer.toString(sum(village, b, day, 7)[TURNED]), "", "");
        return "";
    }

    static void history(Rec r, long day, String words) {
        r.history.add(day + "|" + words);
        while (r.history.size() > 12) r.history.remove(0);
    }

    @Nullable
    static VillageFolkEntity ownerFolk(UUID village, Business b) {
        for (Business.Stake s : b.owners) {
            if (s.holder() != Business.Holder.FOLK || s.who() == null) continue;
            VillageFolkEntity f = Homes.loaded(village, s.who());
            if (f != null) return f;
        }
        return null;
    }

    static String capitalise(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    // ================================================================== the words: dry, never corny

    /** The board when the works are commissioned: the business, what, where. */
    static final String[] COMMISSIONED = {
        "%1$s has commissioned %2$s %3$s. The builders have been told; the bank has been told more",
        "%1$s has signed for %2$s %3$s, on the strength of a fortnight of queues",
        "The builders have an order from %1$s: %2$s, %3$s",
        "%1$s is going bigger: %2$s %3$s, paid for in stages",
    };

    /** The board when the bigger premises open: the business, the tier's word, where. */
    static final String[] OPENED = {
        "%1$s has opened in its %2$s premises %3$s. There are more chairs; there will be more queues",
        "%1$s moved into %2$s premises %3$s. The old ones were too small, which is a good problem to have had",
        "%1$s is trading from %2$s premises %3$s now. The rent is bigger too",
        "%1$s opened its %2$s new place %3$s. Same counter, more of it",
        "%1$s has room at last: %2$s premises %3$s, open from today",
        "%1$s's %2$s premises %3$s are open. The builders were paid, mostly on time",
        "New premises for %1$s, %2$s ones, %3$s. Nobody has been turned away there yet",
    };

    /** Talk while the works go on: the building, where. */
    static final String[] BUILDING = {
        "The new place is going up %2$s: %1$s. I go and look at it most evenings.",
        "We're building %1$s %2$s. Busy enough to need it, I hope busy enough to pay for it.",
        "Ask me again when the new place is finished. The builders say soon. Builders do.",
    };

    /** Talk in the new place: its tier's words. */
    static final String[] NEW_PLACE = {
        "We're in the %1$s now. Room to turn round in, for once.",
        "Since we moved into the %1$s, nobody waits at the door. Well, fewer.",
        "The %1$s cost what it cost. It's full most evenings, so I don't lie awake.",
    };

    /** Talk in premises outgrown: the turned away this week. */
    static final String[] OUTGROWN = {
        "Too busy for the room. I turned %1$s away this week, and they don't all come back.",
        "We've outgrown the place. %1$s turned away this week; I'm pricing up something bigger.",
        "Good trade, small room. %1$s couldn't get in this week.",
    };

    static String pick(long seed, String[] lines, String a, String b, String c) {
        String l = lines[(int) Math.floorMod(seed * 31 + 7, lines.length)];
        return String.format(Locale.ROOT, l, a, b, c);
    }

    // ================================================================== tests

    /** Tests: so many turned away on each of the last {@code days} days, the room full at its busiest. */
    public static void evidenceForTests(UUID village, Business b, long today, int days, int turned) {
        GrowthMath.Capacity c = capacityOf(village, b);
        int cap = c == null ? 4 : Math.max(1, c.served());
        for (long d = today - days; d < today; d++) {
            int[] x = day(village, b.id, d);
            x[TURNED] = turned;
            x[PART + 1] = turned;
            x[INUSE] = cap;
            x[CAP] = cap;
            x[QUEUE] = LINE + 1;
        }
        dirty();
    }

    public static int shortDaysForTests(UUID village, Business b, long today) {
        return shortDays(village, b, today, GrowthMath.WINDOW);
    }

    public static String considerForTests(ServerLevel level, Villages.Village v, Business b) {
        long day = Businesses.today(level);
        Rec r = rec(v.id(), b.id);
        r.lastLook = -1;
        PLANS.clear();
        consider(level, v, b, r, day);
        return r.lastWhy + (r.project != null ? " [project " + r.project.kind + " " + r.project.drawing + " order " + r.project.orderId + "]" : "");
    }

    @Nullable
    public static String projectOrderForTests(UUID village, Business b) {
        Rec r = rec(village, b.id);
        return r.project == null ? null : r.project.orderId;
    }

    public static String planForTests(ServerLevel level, Villages.Village v, Business b) {
        PLANS.clear();
        WHY.clear();
        Plan p = plan(level, v, b);
        StringBuilder sb = new StringBuilder(p.now() + "->" + p.next() + " " + p.drawing() + (p.whyNot().isEmpty() ? "" : " (" + p.whyNot() + ")") + " sites passed over " + WHY);
        for (Option o : p.options()) sb.append(" | ").append(o.kind()).append(" ").append(o.cost() / 100).append(": ").append(o.words());
        return sb.toString();
    }

    /** Tests: the cheapest option's quote now (null for none or a move), and how ("rebuild", "new", "move"). */
    @Nullable
    public static BuildOrders.Quote bestQuoteForTests(ServerLevel level, Villages.Village v, Business b) {
        PLANS.clear();
        Option o = plan(level, v, b).best();
        return o == null ? null : o.quote();
    }

    public static String bestKindForTests(ServerLevel level, Villages.Village v, Business b) {
        Option o = plan(level, v, b).best();
        return o == null ? "" : o.kind();
    }

    public static String whyForTests(UUID village, Business b) {
        return rec(village, b.id).lastWhy;
    }

    public static long investedForTests(UUID village, Business b) {
        return rec(village, b.id).invested;
    }

    public static void standForTests(ServerLevel level, Villages.Village v, String structure, String drawing, BlockPos at, Direction facing, boolean owned, String firm) {
        stand(level, v, structure, drawing, at, facing, owned, firm);
    }
}
