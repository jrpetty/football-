package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.entity.goal.Blueprints;
import com.jrpetty.mcassistant.entity.goal.BuildGoal;
import com.jrpetty.mcassistant.village.Chronicle;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LecternBlock;
import net.minecraft.world.level.block.entity.LecternBlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The gazette: the town's paper, a written book open on a lectern in the meeting hall. [townlife]
 *
 * <p>Each morning it is written up afresh with yesterday in the town — who was born, who died, what
 * went up, anything else the chronicle took down — the elder's order, and the market's prices: what
 * the stores sell their goods for, the most plentiful first, and what the town is buying. A player
 * reads it as any book on a lectern; the folk leave it there.
 *
 * <p>The hall's drawing has no lectern of its own, so the gazette's stands beside the elder's chair
 * at the far end (a drawing that does have one gets the gazette on that). The lectern comes out of
 * the stores, or is made of three books and eight planks from them, as the school's is. The book is
 * a book from the stores, or one made of three paper and a leather the town has; with neither, there
 * is no gazette — the town has nothing to print it on. Once it has its book, the same one is written
 * up each morning. A book a player has put on the lectern is the player's, and is left alone.
 */
public final class Gazette {

    private Gazette() {}

    /** The mark the gazette carries (its issue's day), so the town knows its own book from a player's. */
    private static final String MARK = "mca_gazette";
    /** At most so many of each kind of news in an issue (a page holds a dozen lines). */
    private static final int EACH = 3;

    /** The day each town's gazette was last written up. */
    private static final Map<UUID, Long> WRITTEN = new ConcurrentHashMap<>();
    /** Where the gazette's lectern stands in each hall, by the hall's anchor. */
    private static final Map<Long, BlockPos> SPOTS = new ConcurrentHashMap<>();
    /** What the town lacks for it, said once (the log and the tests). */
    private static final Map<UUID, String> WANTS = new ConcurrentHashMap<>();

    public static void resetForTests() {
        WRITTEN.clear();
        SPOTS.clear();
        WANTS.clear();
    }

    /** The town's look at its gazette (TownLife.tick, every ten seconds): from the morning, once a day. */
    static void tick(ServerLevel level, Villages.Village v) {
        UUID id = v.id();
        long dt = level.getDayTime(), day = Math.floorDiv(dt, 24000L), t = Math.floorMod(dt, 24000L);
        if (t < 500L || t >= 12000L || Villages.headcount(id) < TownJobs.SETTLED) return;
        Long done = WRITTEN.get(id);
        if (done != null && done == day) return;
        String did = write(level, v, day);
        if (did != null) LOG.info("[MCA-GAZETTE] {}: {}", Villages.name(id), did);
    }

    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();

    /** The meeting hall, if the town has one. */
    @Nullable
    static Ledger.Building hall(UUID village) {
        for (Ledger.Building b : Ledger.buildings(village)) if (b.structure().equals("hall")) return b;
        return null;
    }

    /**
     * The day's gazette, as far as the town can get it: the lectern, the book, the issue. What was done,
     * in words, or null if it is waiting (on a hand, a book or a lectern). Marks the day done once it is.
     */
    @Nullable
    static String write(ServerLevel level, Villages.Village v, long day) {
        UUID id = v.id();
        Ledger.Building hall = hall(id);
        if (hall == null || !Arrived.at(level, hall.anchor())) return null;
        BlockPos at = lecternSpot(level, hall);
        if (at == null) return null;
        BlockState st = level.getBlockState(at);
        String did = "";
        if (!(st.getBlock() instanceof LecternBlock)) {
            if (!st.canBeReplaced()) return null;
            // Nobody is sent for it till the stores can pay for it.
            if (!lecternToHand(level, v)) {
                want(id, "a lectern, or three books and eight planks, for the gazette's lectern in the hall");
                return null;
            }
            if (!TownJobs.atWork(level, v, "gazette", at, "setting up a lectern in the meeting hall")) return null;
            if (!payForLectern(level, v)) return null;
            level.setBlock(at, Blocks.LECTERN.defaultBlockState().setValue(LecternBlock.FACING, hall.facing().getOpposite()), 3);
            st = level.getBlockState(at);
            did = "a lectern set up in the meeting hall; ";
        }
        if (!(level.getBlockEntity(at) instanceof LecternBlockEntity le)) return null;
        if (st.getValue(LecternBlock.HAS_BOOK)) {
            ItemStack there = le.getBook();
            if (!isGazette(there)) {                                   // somebody else's book: theirs to read
                WRITTEN.put(id, day);
                return null;
            }
            if (issue(there) == day) {
                WRITTEN.put(id, day);
                return null;
            }
            if (!TownJobs.atWork(level, v, "gazette", at, "writing up the gazette")) return null;
            le.setBook(issueOf(level, v, day));
            le.setChanged();
            WRITTEN.put(id, day);
            WANTS.remove(id);
            return did + "the gazette written up for day " + day;
        }
        // A fresh book for it: out of the stores, or made of their paper and leather. None, no gazette.
        if (!bookToHand(level, v)) {
            want(id, "a book, or three paper and a leather, for the gazette");
            return did.isEmpty() ? null : did + "no book for the gazette";
        }
        if (!TownJobs.atWork(level, v, "gazette", at, "laying the gazette in the meeting hall")) return null;
        String paidWith = payForBook(level, v);
        if (paidWith == null) return null;
        ItemStack paper = issueOf(level, v, day);
        if (!LecternBlock.tryPlaceBook(null, level, at, st, paper)) {
            Crafts.store(level, v, new ItemStack(Items.BOOK));          // the book it would have been, back in the stores
            return null;
        }
        WRITTEN.put(id, day);
        WANTS.remove(id);
        return did + "the first gazette, on " + paidWith + ", laid open on the hall's lectern";
    }

    private static void want(UUID id, String what) {
        if (!what.equals(WANTS.put(id, what))) LOG.info("[MCA-GAZETTE] {} wants {}", Villages.name(id), what);
    }

    /** Can the stores run to a lectern (one put by, or three books and eight planks)? */
    private static boolean lecternToHand(ServerLevel level, Villages.Village v) {
        if (Crafts.stock(level, v, s -> s.is(Items.LECTERN)) > 0) return true;
        return Crafts.stock(level, v, s -> s.is(Items.BOOK)) >= 3 && (Crafts.stock(level, v, s -> s.is(net.minecraft.tags.ItemTags.PLANKS)) >= 8
            || Crafts.stock(level, v, s -> s.is(net.minecraft.tags.ItemTags.LOGS)) >= 2);
    }

    /** Can the stores run to a book for it (a book, a book and quill, or three paper and a leather)? */
    private static boolean bookToHand(ServerLevel level, Villages.Village v) {
        if (Crafts.stock(level, v, s -> s.is(Items.BOOK) || s.is(Items.WRITABLE_BOOK)) > 0) return true;
        return Crafts.stock(level, v, s -> s.is(Items.PAPER)) >= 3 && Crafts.stock(level, v, s -> s.is(Items.LEATHER)) >= 1;
    }

    /** A lectern out of the stores, or made of three books and eight planks from them, as the school's is. All or nothing. */
    private static boolean payForLectern(ServerLevel level, Villages.Village v) {
        if (TownBudget.frugal(v.id())) return false;                       // [econ-1e] a town careful of its money: the news by word of mouth for now
        if (Crafts.take(level, v, s -> s.is(Items.LECTERN), 1)) return true;
        if (Crafts.stock(level, v, s -> s.is(Items.BOOK)) < 3 || !Crafts.take(level, v, s -> s.is(Items.BOOK), 3)) return false;
        if (Crafts.usePlanks(level, v, 8)) return true;
        Crafts.store(level, v, new ItemStack(Items.BOOK, 3));
        return false;
    }

    /** The book: a book (or a book and quill) out of the stores, or one made of three paper and a leather. What it was, or null. */
    @Nullable
    private static String payForBook(ServerLevel level, Villages.Village v) {
        if (Crafts.take(level, v, s -> s.is(Items.BOOK), 1)) return "a book from the stores";
        if (Crafts.take(level, v, s -> s.is(Items.WRITABLE_BOOK), 1)) return "a book and quill from the stores";
        if (Crafts.stock(level, v, s -> s.is(Items.PAPER)) < 3 || Crafts.stock(level, v, s -> s.is(Items.LEATHER)) < 1) return null;
        if (!Crafts.take(level, v, s -> s.is(Items.PAPER), 3)) return null;
        if (!Crafts.take(level, v, s -> s.is(Items.LEATHER), 1)) {
            Crafts.store(level, v, new ItemStack(Items.PAPER, 3));
            return null;
        }
        return "a book made of the stores' paper and leather";
    }

    // ------------------------------------------------------------------ where it lies

    /**
     * The gazette's lectern in this hall: the drawing's own lectern if it has one, else a floor spot beside
     * the elder's chair at the far end (two to its side, then a step toward the door). Worked out once a hall.
     */
    @Nullable
    static BlockPos lecternSpot(ServerLevel level, Ledger.Building hall) {
        BlockPos known = SPOTS.get(hall.anchor().asLong());
        if (known != null && (level.getBlockState(known).getBlock() instanceof LecternBlock || level.getBlockState(known).canBeReplaced())) {
            return known;
        }
        BlockPos chair = null;
        for (BuildGoal.Placement p : BuildGoal.plan(hall.structure(), hall.anchor(), hall.facing(), 13)) {
            if (p.part() == BuildGoal.Part.LECTERN) {
                SPOTS.put(hall.anchor().asLong(), p.pos());
                return p.pos();
            }
            if (p.part() == BuildGoal.Part.BLOCK && p.style() == Blueprints.Style.ROOF_STAIR && p.way() == Blueprints.Way.BACK
                    && p.pos().getY() == hall.anchor().getY()) {
                chair = p.pos();
            }
        }
        if (chair == null) return null;
        Direction right = hall.facing().getClockWise(), front = hall.facing().getOpposite();
        List<BlockPos> tries = List.of(chair.relative(right, 2), chair.relative(right.getOpposite(), 2),
            chair.relative(right, 2).relative(front), chair.relative(right.getOpposite(), 2).relative(front));
        for (BlockPos p : tries) {
            BlockState st = level.getBlockState(p);
            boolean ours = st.getBlock() instanceof LecternBlock;
            if (!ours && (!st.canBeReplaced() || !level.getBlockState(p.below()).isFaceSturdy(level, p.below(), Direction.UP))) continue;
            SPOTS.put(hall.anchor().asLong(), p.immutable());
            return p.immutable();
        }
        return null;
    }

    // ------------------------------------------------------------------ the issue

    /** Is this the town's gazette (and not a book a player put on the lectern)? */
    public static boolean isGazette(ItemStack s) {
        return s.is(Items.WRITTEN_BOOK) && s.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().contains(MARK);
    }

    /** The day of an issue, or -1. */
    static long issue(ItemStack s) {
        CompoundTag tag = s.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        return tag.contains(MARK) ? tag.getLong(MARK) : -1L;
    }

    // ------------------------------------------------------------------ [wpd] the sections

    /** [wpd] Which desk a section is written at: a paper's editor leads with the desk its leaning cares for. */
    public enum Desk { TOWN, CIVIC, TRADE, CRIME, WAR, CULTURE }

    /** [wpd] One section's writer: its text for the day ("§lTitle§r" and its lines), or null with nothing to say. */
    @FunctionalInterface
    public interface Writer {
        @Nullable
        String write(Edition e);
    }

    /** [wpd] A section of the day's news: its key, its desk and its writer. */
    public record Section(String key, Desk desk, Writer writer) {}

    /** [wpd] One section as written for a day: its key, its desk, its text. */
    public record Story(String key, Desk desk, String text) {}

    /** [wpd] The day being written up: the town, the day, and yesterday's chronicle sorted once into born, died, built and the rest. */
    public static final class Edition {
        public final ServerLevel level;
        public final Villages.Village v;
        public final UUID id;
        public final long day;
        private List<String> born, died, built, other;

        Edition(ServerLevel level, Villages.Village v, long day) {
            this.level = level;
            this.v = v;
            this.id = v.id();
            this.day = day;
        }

        public ServerLevel level() { return level; }
        public Villages.Village v() { return v; }
        public UUID id() { return id; }
        public long day() { return day; }

        /** Yesterday's chronicle: born, died, built, and the rest, each in the chronicle's order. */
        public List<String> yesterday(int which) {
            if (born == null) {
                born = new ArrayList<>();
                died = new ArrayList<>();
                built = new ArrayList<>();
                other = new ArrayList<>();
                for (Chronicle.Entry e : Chronicle.of(id)) {
                    if (e.day() != day - 1) continue;
                    String s = capital(e.text());
                    String low = e.text().toLowerCase(java.util.Locale.ROOT);
                    if (low.contains("had a child") || low.contains(" had twins") || low.contains(" had triplets") || low.contains(" had quadruplets")
                            || low.contains(" was born")) born.add(s);
                    else if (low.contains(" died") || low.contains(" was lost")) died.add(s);
                    else if ((Villages.toldRaised(low) || low.contains(" was raised") || low.contains(" was finished") || low.contains(" was hung")
                            || low.contains("built ")) && !low.contains("notice")) built.add(s);
                    else other.add(s);
                }
            }
            return which == 0 ? born : which == 1 ? died : which == 2 ? built : other;
        }
    }

    /** [wpd] The sections in the order they are printed ("Also", the chronicle's rest, always last). */
    private static final List<Section> SECTIONS = new java.util.concurrent.CopyOnWriteArrayList<>();

    /**
     * [wpd] A section added to the day's news, after those already there (the same key again replaces it where it stands).
     * One line from a system that has news: {@code Gazette.section("services", Gazette.Desk.CIVIC, e -> Appropriations.gazette(e.level, e.id, e.day));}
     */
    public static void section(String key, Desk desk, Writer w) {
        Section s = new Section(key, desk, w);
        for (int i = 0; i < SECTIONS.size(); i++) {
            if (SECTIONS.get(i).key().equals(key)) { SECTIONS.set(i, s); return; }
        }
        SECTIONS.add(s);
    }

    /** [wpd] The sections, in order (the press reads them). */
    public static List<Section> sections() {
        return List.copyOf(SECTIONS);
    }

    static {
        section("born", Desk.TOWN, e -> section("Born", e.yesterday(0), "Nobody."));
        section("died", Desk.TOWN, e -> section("Died", e.yesterday(1), "Nobody, thank goodness."));
        section("built", Desk.TOWN, e -> section("Built", e.yesterday(2), "Nothing new went up."));
        section("order", Desk.CIVIC, e -> {
            Orders.Given g = Orders.given(e.id);
            return "§lThe elder's order§r\n" + (g == null ? "None given."
                : g.order().title + ". " + g.order().words + (g.by().isEmpty() ? "" : " — " + g.by()) + ", day " + g.day());
        });
        section("prices", Desk.TRADE, e -> prices(e.level, e.v, e.day));
        section("store", Desk.TRADE, e -> StockKeeper.gazette(e.level, e.v, e.day));          // [econ-store] the store's yesterday
        section("services", Desk.CIVIC, e -> { String t = Appropriations.gazette(e.id); return t == null || t.isEmpty() ? null : t; });   // [wpa] what the taxes bought
        section("pay", Desk.TRADE, e -> JobWorth.gazette(e.id, e.day));                         // [econ-wages] a trade's pay up while it is short of hands
        section("trade", Desk.TRADE, e -> TradeDeals.gazette(e.level, e.v, e.day));             // [econ-trade] the deals with the neighbours, and yesterday's caravans
        section("quay", Desk.TRADE, e -> Fleet.gazette(e.id, e.day));                           // [fleet] the fleet's catch and the fish market
        section("waterside", Desk.TRADE, e -> Divers.gazette(e.id, e.day));                     // [diver] the kelp blocks, the clay, a rescue
        section("auction", Desk.TRADE, e -> Auctions.gazette(e.id, e.day));                     // [fleet] what sold at the auction, and to whom
        section("books", Desk.CULTURE, e -> Library.gazette(e.id, e.day));                      // [library] yesterday's new books and editions
        section("maps", Desk.CULTURE, e -> Cartographers.gazette(e.id, e.day));                 // [cartographer] from the map room
        section("war", Desk.WAR, e -> WarAndPeace.gazette(e.level, e.id, e.day));               // [war-peace] the war, the ultimatum, the treaty
        section("street", Desk.CULTURE, e -> Buskers.gazette(e.level, e.id, e.day));            // [arms] yesterday's buskers and their hats
        section("fashion", Desk.CULTURE, e -> Fashion.gazette(e.level, e.v, e.day));            // [fashion] the season's look, who set it, the show
        section("interviews", Desk.CIVIC, e -> Interviews.gazette(e.id, e.day));                // [interviews] who got which post at interview
        section("kitchen", Desk.CULTURE, e -> Kitchen.gazette(e.id, e.day));                    // [kitchen] the lunches eaten out, the pies, the cheese
        section("crime", Desk.CRIME, e -> Crime.gazette(e.level, e.id, e.day));                 // [crime] the watch and the court
        section("police", Desk.CRIME, e -> Police.gazette(e.level, e.id, e.day));               // [police] the chase, the arrests, the cells, the curfew
        section("afterwar", Desk.WAR, e -> AfterWar.gazette(e.level, e.id, e.day));             // [war-after] prisoners of war, the outlaws, the ruins
        section("disasters", Desk.TOWN, e -> Disasters.gazette(e.level, e.v, e.day));           // [disasters] the weather's danger, yesterday's fire or flood
        section("word", Desk.CIVIC, e -> PlayerLeader.gazette(e.level, e.id, e.day));           // [player-civic] the leader's promises, kept and broken
        section("quests", Desk.TOWN, e -> QuestRun.gazette(e.id, e.day));                       // [quests] help wanted, and the week's deeds
        section("fireworks", Desk.CULTURE, e -> FireworkShows.gazette(e.id, e.day));            // [fireworks] last night's display, reviewed
        section("ways", Desk.CIVIC, e -> Identity.gazette(e.id, e.day));                        // [identity] its laws, its rulers, its names and fame
        section("play", Desk.CULTURE, e -> Pastimes.gazette(e.level, e.id, e.day));             // [leisure] the football and its goals, draughts, kites
        section("theatre", Desk.CULTURE, e -> Playbill.gazette(e.id, e.day));                   // [culture-wonders] last night's play, reviewed
        section("wonder", Desk.CULTURE, e -> TownWonders.gazette(e.level, e.id));               // [culture-wonders] the town's wonder rising
        section("coaches", Desk.TRADE, e -> Coaches.gazette(e.level, e.id, e.day));             // [wpd] the coach between the towns: its runs and riders
        section("economy", Desk.TRADE, e -> EconomyEra.gazette(e.id, e.day));                   // [eras] the town's economy: barter, the first coin, the plan
    }

    /** [wpd] The day's news, section by section (each writer's failure its own: the rest still printed). */
    public static List<Story> stories(ServerLevel level, Villages.Village v, long day) {
        Edition e = new Edition(level, v, day);
        List<Story> out = new ArrayList<>();
        for (Section s : SECTIONS) {
            String text;
            try {
                text = s.writer().write(e);
            } catch (RuntimeException ex) {
                LOG.warn("[MCA-GAZETTE] {}: the {} section failed", Villages.name(v.id()), s.key(), ex);
                continue;
            }
            if (text != null && !text.isEmpty()) out.add(new Story(s.key(), s.desk(), text));
        }
        List<String> other = e.yesterday(3);
        if (!other.isEmpty()) out.add(new Story("also", Desk.TOWN, section("Also", other, "")));
        return out;
    }

    /** The day's issue: yesterday in the town, the elder's order and the market's prices. */
    static ItemStack issueOf(ServerLevel level, Villages.Village v, long day) {
        UUID id = v.id();
        String town = Villages.name(id);
        long founded = Chronicle.foundedOn(id);
        String front = "§lThe " + town + " Gazette§r\nDay " + day + "\n" + Seasons.dateLine(id, day)     // [batchB] the season
            + "\n\n" + Villages.headcount(id) + " folk, "
            + Villages.ageOf(id).label + (founded >= 0 ? "\nFounded day " + founded : "") + "\n\nYesterday in " + town + ", day " + (day - 1) + ".";
        List<String> entries = new ArrayList<>();
        for (Story st : stories(level, v, day)) entries.add(st.text());   // [wpd] the sections, in order
        entries = Weave.frontPage(entries);                         // [weave] the biggest story leads
        front += Weave.headline(entries);                           // [weave] and has the front page's headline
        ItemStack book = Services.book("The " + town + " Gazette", town, front, entries);
        CompoundTag mark = new CompoundTag();
        mark.putLong(MARK, day);
        book.set(DataComponents.CUSTOM_DATA, CustomData.of(mark));
        return book;
    }

    static String section(String title, List<String> items, String none) {
        StringBuilder sb = new StringBuilder("§l").append(title).append("§r");
        if (items.isEmpty()) return sb.append('\n').append(none).toString();
        for (int i = 0; i < Math.min(EACH, items.size()); i++) sb.append('\n').append(items.get(i));
        if (items.size() > EACH) sb.append("\n…and ").append(items.size() - EACH).append(" more.");
        return sb.toString();
    }

    /**
     * The market's prices: the four goods the stores hold most of, at what the town asks for a lot of each,
     * and the goods it is buying, at what it pays. The stores read once.
     */
    static String prices(ServerLevel level, Villages.Village v, long day) {
        UUID id = v.id();
        if (!EconomyEra.coin(id)) return null;                               // [eras] no coin, no prices: the economy's column says what is swapped
        boolean md = Market.marketDay(id, day);
        List<ItemStack> held = new ArrayList<>();
        for (BlockPos p : Villages.storeChests(level, id)) {
            if (!(level.getBlockEntity(p) instanceof net.minecraft.world.Container c)) continue;
            for (int i = 0; i < c.getContainerSize(); i++) if (!c.getItem(i).isEmpty()) held.add(c.getItem(i));
        }
        List<Market.Good> goods = new ArrayList<>();
        Map<Market.Good, Integer> stock = new java.util.HashMap<>();
        for (Market.Good g : Market.GOODS) {
            int n = 0;
            for (ItemStack s : held) if (g.what().test(s)) n += s.getCount();
            stock.put(g, n);
            if (n >= g.bundle()) goods.add(g);
        }
        goods.sort(Comparator.comparingInt((Market.Good g) -> -stock.get(g) / Math.max(1, g.bundle())));
        StringBuilder sb = new StringBuilder("§lPrices§r").append(md ? " (market day)" : "");
        if (goods.isEmpty()) sb.append("\nThe stalls are bare.");
        for (int i = 0; i < Math.min(4, goods.size()); i++) {
            Market.Good g = goods.get(i);
            sb.append('\n').append(g.bundle()).append(' ').append(g.name()).append(": ").append(Market.sellPrice(level, id, g, md)).append('c');
        }
        List<Market.Good> wanted = Market.wanted(level, id);
        if (!wanted.isEmpty() && Ledger.coins(id) > 0) {
            sb.append("\nBuying:");
            for (int i = 0; i < Math.min(2, wanted.size()); i++) {
                Market.Good g = wanted.get(i);
                sb.append('\n').append(g.bundle()).append(' ').append(g.name()).append(": ")
                    .append(Market.buyPrice(level, id, g, md)).append('c');
            }
        }
        // [econ-prices] The week's big moves, and why: "Bread dear this week: the harvest failed (0.42c, up 40%)".
        for (String m : PriceIndex.moveLines(id)) sb.append('\n').append(m).append('.');
        return sb.toString();
    }

    static String capital(String s) {
        if (s == null || s.isEmpty()) return "";
        return Character.toUpperCase(s.charAt(0)) + s.substring(1) + (s.endsWith(".") || s.endsWith("!") ? "" : ".");
    }

    // ------------------------------------------------------------------ the tests

    /** For the tests: today's gazette written now, whatever the hour. What was done, or null. */
    @Nullable
    public static String writeForTests(ServerLevel level, Villages.Village v) {
        WRITTEN.remove(v.id());
        return write(level, v, Math.floorDiv(level.getDayTime(), 24000L));
    }

    /** For the tests: where the gazette's lectern stands (or would), or null with no hall. */
    @Nullable
    public static BlockPos lecternForTests(ServerLevel level, UUID village) {
        Ledger.Building hall = hall(village);
        return hall == null ? null : lecternSpot(level, hall);
    }

    /** For the tests: every page of a book, one string. */
    public static String textForTests(ItemStack book) {
        WrittenBookContent c = book.get(DataComponents.WRITTEN_BOOK_CONTENT);
        if (c == null) return "";
        StringBuilder sb = new StringBuilder();
        for (var page : c.pages()) sb.append(page.raw().getString()).append('\n');
        return sb.toString();
    }
}
