package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.entity.Factions.Party;
import com.jrpetty.mcassistant.entity.Gazette.Desk;
import com.jrpetty.mcassistant.entity.PressLines.Topic;
import com.jrpetty.mcassistant.item.PressItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [wpd] The press: a town's newspaper, a business like any other (Enterprise, FeeFirms), whose takings are its copies,
 * its adverts and its classifieds. The town's Gazette stays the council's notice on the hall's lectern; the paper is
 * somebody's.
 *
 * <ul>
 * <li><b>Founding.</b> A town of twenty, in the Stone Age or later, with readers who can spare a penny: a folk who sees
 *     the want (its households, how many can read, how many have the coin) opens <i>The [Town] Courier</i>, or a player
 *     charters one at the hall. It wants a printing press (a block: planks, iron and a piston), bought out of the stores
 *     in the firm's name and set up by its premises; one a player has set there will do.</li>
 * <li><b>The editor and the reporter.</b> The founder edits it (a player's paper: its first hand); its party leaning
 *     (Factions) is the paper's line. The reporter, a hand, prints only the public record (the Gazette's sections: the
 *     chronicle, the court, the council, the market) and what it saw with its own eyes ({@link #saw}, within sight): gossip
 *     stays where it is, with the folk who witnessed it.</li>
 * <li><b>The issue.</b> Each morning: the lead chosen by the editor (the desk its line cares for first, a war before
 *     anything), its headline framed by the line (PressLines), the sections, "Seen about town", the leader, adverts,
 *     situations vacant (the labour market's openings), classifieds and letters.</li>
 * <li><b>Circulation.</b> A household subscribes when one of it reads and can spare the coin, and stops when it cannot;
 *     a few more buy a copy on the street. Each copy is a coin out of a real purse into the paper's till; each wants half
 *     a sheet of paper and a little ink, bought at the market and used up.</li>
 * <li><b>Its line, felt.</b> A reader is drawn a little to the paper's party each day it reads it (more for one who sits
 *     on the fence, less for a partisan): a pull that fades unless the reading goes on, added to its leaning
 *     (Factions.partyOf). Two papers with opposite lines cancel out.</li>
 * <li><b>Adverts.</b> A firm making money buys a week's advert: its name in the paper, a little more of a name in the
 *     town. A player's shop advertised at the press gets more callers (ShopCustomers).</li>
 * <li><b>Letters.</b> A player writes to the editor at the press (a topic, for or against, its words); folk write too.
 *     The editor prints what agrees with its line, what a player of standing writes, and now and then one for balance.
 *     A letter printed pulls its readers a little its way and counts toward the writer's influence.</li>
 * </ul>
 */
public final class Press {

    private Press() {}

    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();

    public static final String KIND = "newspaper";
    /** A copy a coin; the press and its first type, its kit (pennies, at the town's price level). */
    public static final FeeFirms.Service SERVICE = new FeeFirms.Service("copy", "copies", 1, 2400, new Paper());
    /** A week's advert, coins; three days of a classified, coins. */
    public static final int AD_FEE = 3, CLASSIFIED_FEE = 2;
    /** A reader's daily pull to the paper's line, the most it comes to, and its daily fade. */
    static final double PULL_A_DAY = 0.15, PULL_MOST = 3.0, PULL_FADE = 0.04;
    /** A party leaning this close to its second is on the fence. */
    static final double FENCE = 4.0;
    /** Letters printed at most an issue; days a player's letter waits before it is declined. */
    static final int LETTERS_AN_ISSUE = 3, LETTER_WAITS = 2;
    /** The most adverts in an issue; new ones a morning. */
    static final int MOST_ADS = 6, NEW_ADS = 2;

    // ------------------------------------------------------------------ the kind

    static final class Paper implements FeeFirms.Kind {
        @Override
        public double wanted(ServerLevel level, Villages.Village v) {
            List<List<VillageFolkEntity>> hh = households(v.id());
            double lit = literacy(v.id());
            int readers = 0;
            for (List<VillageFolkEntity> h : hh) if (head(h) != null && head(h).purse() >= 3) readers++;
            int grown = 0;
            for (List<VillageFolkEntity> h : hh) grown += h.size();
            return (readers * lit + grown / 10.0) * 7;
        }

        @Override
        public double unitCost(ServerLevel level, UUID village) {
            return CostBook.atMarket(level, village, new ItemStack(Items.PAPER)) / 2 + CostBook.atMarket(level, village, new ItemStack(Items.INK_SAC)) / 16;
        }

        @Override
        public String lacks(ServerLevel level, Villages.Village v, @Nullable CompoundTag r) {
            return Press.lacks(level, v.id(), r);
        }

        @Override
        public boolean everRan(CompoundTag r) {
            return r.getInt("issues") > 0;
        }

        @Override
        public void opened(ServerLevel level, Villages.Village v, Business b, CompoundTag r, long day) {
            staff(level, v, b, r);
            for (Business.Stake s : b.owners) {
                if (s.holder() != Business.Holder.PLAYER || s.who() == null) continue;
                ServerPlayer p = level.getServer().getPlayerList().getPlayer(s.who());
                if (p != null) Advancements.grant(p, Advancements.FRONT_PAGE);
            }
            Villages.tell(v.id(), day, b.name + " was founded, edited by " + r.getString("editorName") + " (" + party(r).shortName + " leanings)");
        }

        @Override
        public void morning(ServerLevel level, Villages.Village v, Business b, CompoundTag r, long day) {
            Press.morning(level, v, b, r, day);
        }

        @Override
        public String signLine(UUID village, Business b, CompoundTag r) {
            return "A copy " + FeeFirms.feeOf(village, b) + "c";
        }
    }

    /**
     * [fit88] What a paper would want for that this town cannot sell it: the makings of its press, the paper, the ink. (That a
     * stationer had opened was taken for paper to be had: that stationer had none itself.)
     */
    @Nullable
    static String lacks(ServerLevel level, UUID village, @Nullable CompoundTag r) {
        if (r == null || !r.contains("press")) {
            Item planks = plankAtMarket(level, village);
            boolean piston = FeeFirms.forSale(level, village, Items.PISTON, 1);
            if (planks == null) return "the planks for a printing press";
            if (!FeeFirms.forSale(level, village, Items.IRON_INGOT, piston ? 3 : 4)) return "the iron for a printing press";
            if (!piston && !(FeeFirms.forSale(level, village, planks, 7) && FeeFirms.forSale(level, village, Items.COBBLESTONE, 4)
                    && FeeFirms.forSale(level, village, Items.REDSTONE, 1))) return "a piston for a printing press, or the makings of one";
        }
        if (!FeeFirms.forSale(level, village, Items.PAPER, PAPER_TO_START)) return "the paper to print on";
        if (inkFor(level, village, null) == null) return "the ink";
        return null;
    }

    /** [fit88] Sheets for sale before anybody starts a paper: a first issue's. */
    static final int PAPER_TO_START = 6;

    /** [fit88] What it prints with: ink, or lampblack (charcoal, or coal, ground up in oil: what printers did use); null for neither. */
    @Nullable
    static Item inkFor(ServerLevel level, UUID village, @Nullable Business b) {
        for (Item i : new Item[]{ Items.INK_SAC, Items.CHARCOAL, Items.COAL }) {
            if (b != null && FeeFirms.held(b, i) > 0 || FeeFirms.forSale(level, village, i, 1)) return i;
        }
        return null;
    }

    // ------------------------------------------------------------------ the households

    /** The town's grown folk by household (those who share a house; one with none its own). */
    static List<List<VillageFolkEntity>> households(UUID village) {
        Map<Long, List<VillageFolkEntity>> by = new LinkedHashMap<>();
        List<List<VillageFolkEntity>> out = new ArrayList<>();
        for (AssistantEntity a : Villages.folkOf(village)) {
            if (!(a instanceof VillageFolkEntity f) || f.isBaby() || !f.isAlive() || f.isShowcase()) continue;
            BlockPos home = Homes.homeOf(f);
            if (home == null) { out.add(new ArrayList<>(List.of(f))); continue; }
            by.computeIfAbsent(home.asLong(), k -> new ArrayList<>()).add(f);
        }
        out.addAll(0, by.values());
        return out;
    }

    /** The one of a household who pays: the best off. */
    @Nullable
    static VillageFolkEntity head(List<VillageFolkEntity> h) {
        VillageFolkEntity best = null;
        for (VillageFolkEntity f : h) if (best == null || f.purse() > best.purse()) best = f;
        return best;
    }

    /** How many of the town's folk read: half, more with a school, more again with a library. */
    public static double literacy(UUID village) {
        double l = 0.5;
        boolean school = false, library = false;
        for (com.jrpetty.mcassistant.village.Ledger.Building bl : com.jrpetty.mcassistant.village.Ledger.buildings(village)) {
            if (bl.structure().equals("school")) school = true;
            if (bl.structure().equals("library")) library = true;
        }
        return Math.min(0.9, l + (school ? 0.25 : 0) + (library ? 0.15 : 0));
    }

    /** Does this folk read (its own settled nature, by the town's literacy)? */
    static boolean reads(VillageFolkEntity f, double literacy) {
        return Math.floorMod(f.getUUID().hashCode() * 31 + 7, 100) < literacy * 100;
    }

    // ------------------------------------------------------------------ the staff

    static Party party(CompoundTag r) {
        Party p = Party.named(r.getString("lean"));
        return p == null ? Party.HEARTH : p;
    }

    /** The editor (the founder, else the first hand) and the reporter (a hand, taken on if there is none). */
    static void staff(ServerLevel level, Villages.Village v, Business b, CompoundTag r) {
        UUID id = v.id();
        VillageFolkEntity editor = r.hasUUID("editor") ? Homes.loaded(id, r.getUUID("editor")) : null;
        if (editor == null || !editor.isAlive()) {
            editor = r.hasUUID("founder") ? Homes.loaded(id, r.getUUID("founder")) : null;
            if (editor == null) for (VillageFolkEntity h : Enterprise.hands(id, b)) { editor = h; break; }
            if (editor != null) {
                r.putUUID("editor", editor.getUUID());
                r.putString("editorName", editor.displayNameCap());
                if (!r.getBoolean("leanSet")) r.putString("lean", Factions.partyOf(editor).name());
                editor.brain("edits " + b.name);
            }
        }
        VillageFolkEntity reporter = r.hasUUID("reporter") ? Homes.loaded(id, r.getUUID("reporter")) : null;
        if (reporter == null || !reporter.isAlive() || reporter == editor || Enterprise.employerOf(id, reporter) != b) {
            reporter = null;
            for (VillageFolkEntity h : Enterprise.hands(id, b)) if (h != editor) { reporter = h; break; }
            if (reporter == null) {
                BusinessTypes.BusinessType t = Enterprise.kindOf(id, b);
                if (t != null) reporter = Enterprise.hire(level, v, b, r, t);
                if (reporter == editor) reporter = null;
            }
            if (reporter != null) {
                r.putUUID("reporter", reporter.getUUID());
                r.putString("reporterName", reporter.displayNameCap());
                reporter.brain("reports for " + b.name);
            }
        }
        if (!r.contains("lean")) r.putString("lean", Party.HEARTH.name());
        Accounts.dirty();
    }

    // ------------------------------------------------------------------ the press itself

    /** The printing press: one already set up for it, one a player set by its premises, or one bought and set up now. */
    static boolean pressReady(ServerLevel level, Villages.Village v, Business b, CompoundTag r, long day) {
        if (r.contains("press")) {
            BlockPos at = BlockPos.of(r.getLong("press"));
            if (!Arrived.at(level, at) || isPress(level.getBlockState(at))) return true;
            r.remove("press");
        }
        BlockPos near = b.at != null ? b.at : v.centre();
        for (BlockPos p : BlockPos.betweenClosed(near.offset(-6, -2, -6), near.offset(6, 3, 6))) {
            if (isPress(level.getBlockState(p))) {
                r.putLong("press", p.immutable().asLong());
                Accounts.dirty();
                return true;
            }
        }
        // Bought: its makings at the market in the firm's name, used, and the press set up by its door.
        BlockPos spot = spotFor(level, near);
        if (spot == null) return false;
        Item planks = plankAtMarket(level, v.id());
        if (planks == null) { r.putString("short", "planks for a printing press"); return false; }
        FeeFirms.restock(level, v.id(), b, Items.PISTON, 1);
        // [fit88] No piston for sale (no town keeps them): its makings bought, and one made of them, three planks, four cobblestone, an
        // iron and a redstone, as at anybody's table.
        boolean piston = FeeFirms.held(b, Items.PISTON) >= 1;
        int iron = piston ? 3 : 4, boards = piston ? 4 : 7;
        FeeFirms.restock(level, v.id(), b, Items.IRON_INGOT, iron);
        FeeFirms.restock(level, v.id(), b, planks, boards);
        if (!piston) {
            FeeFirms.restock(level, v.id(), b, Items.COBBLESTONE, 4);
            FeeFirms.restock(level, v.id(), b, Items.REDSTONE, 1);
        }
        if (FeeFirms.held(b, Items.IRON_INGOT) < iron || FeeFirms.held(b, planks) < boards
                || !piston && (FeeFirms.held(b, Items.COBBLESTONE) < 4 || FeeFirms.held(b, Items.REDSTONE) < 1)) {
            r.putString("short", "a piston (or its makings), three iron and four planks for a printing press");
            return false;
        }
        if (piston) FeeFirms.use(level, v, b, Items.PISTON, 1);
        else {
            FeeFirms.use(level, v, b, Items.COBBLESTONE, 4);
            FeeFirms.use(level, v, b, Items.REDSTONE, 1);
        }
        FeeFirms.use(level, v, b, Items.IRON_INGOT, iron);
        FeeFirms.use(level, v, b, planks, boards);
        level.setBlock(spot, PressItems.PRINTING_PRESS.get().defaultBlockState(), 3);
        r.putLong("press", spot.asLong());
        r.remove("short");
        b.note(day, "a printing press bought of its makings and set up");
        Accounts.dirty();
        return true;
    }

    static boolean isPress(BlockState st) {
        return st.is(PressItems.PRINTING_PRESS.get());
    }

    @Nullable
    static Item plankAtMarket(ServerLevel level, UUID village) {
        for (Item i : new Item[]{ Items.OAK_PLANKS, Items.SPRUCE_PLANKS, Items.BIRCH_PLANKS, Items.JUNGLE_PLANKS, Items.ACACIA_PLANKS,
                Items.DARK_OAK_PLANKS, Items.MANGROVE_PLANKS, Items.CHERRY_PLANKS }) {
            if (Market.stock(level, village, s -> s.is(i)) >= 4) return i;
        }
        return null;
    }

    @Nullable
    static BlockPos spotFor(ServerLevel level, BlockPos near) {
        for (int r = 1; r <= 4; r++) {
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockPos col = near.relative(d, r);
                for (int dy = 2; dy >= -2; dy--) {
                    BlockPos p = col.above(dy);
                    if (level.getBlockState(p).canBeReplaced() && level.getBlockState(p.below()).isFaceSturdy(level, p.below(), Direction.UP)
                            && !level.getBlockState(p).liquid()) return p.immutable();
                }
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ the morning

    /** The paper's day: its staff, its press, its readers, its issue printed and sold, its adverts, its readers drawn. */
    static void morning(ServerLevel level, Villages.Village v, Business b, CompoundTag r, long day) {
        UUID id = v.id();
        staff(level, v, b, r);
        if (r.getLong("issueDay") == day) return;
        if (!pressReady(level, v, b, r, day)) return;
        Random rnd = Dice.of(b.id.hashCode(), day);
        // Its readers: the households that take it, and a few on the street.
        List<VillageFolkEntity> subs = circulation(v, b, r, day);
        List<VillageFolkEntity> street = street(v, b, r, subs, day);
        int copies = subs.size() + street.size() + 1;                     // and the office's own
        FeeFirms.restock(level, id, b, Items.PAPER, copies / 2 + 2);
        Item black = inkFor(level, id, b);                                 // [fit88] ink, or lampblack
        if (black != null) FeeFirms.restock(level, id, b, black, copies / 16 + 1);
        long paper = FeeFirms.held(b, Items.PAPER), ink = black == null ? 0 : FeeFirms.held(b, black);
        if (paper < 1 || ink < 1) {
            r.putString("short", paper < 1 ? "paper" : "ink");
            b.note(day, "no issue: short of " + r.getString("short"));
            Accounts.dirty();
            return;
        }
        int printable = (int) Math.min(copies, Math.min(paper * 2, ink * 16));
        // Adverts bought this morning go in this issue.
        adverts(level, v, b, r, day);
        CompoundTag issue = compose(level, v, b, r, day, rnd, subs.size() + street.size());
        r.put("issue", issue);
        r.putLong("issueDay", day);
        Accounts.add(r, "issues", 1);
        // Sold: a coin out of each reader's purse, as far as the copies go.
        int fee = FeeFirms.feeOf(id, b), sold = 0;
        List<VillageFolkEntity> readers = new ArrayList<>();
        for (VillageFolkEntity f : subs) {
            if (sold >= printable - 1) break;
            if (FeeFirms.chargeFolk(level, b, f, fee, "copy", 1)) { sold++; readers.add(f); }
        }
        for (VillageFolkEntity f : street) {
            if (sold >= printable - 1) break;
            if (FeeFirms.chargeFolk(level, b, f, fee, "copy", 1)) { sold++; readers.add(f); }
        }
        long used = (sold + 2) / 2;
        FeeFirms.use(level, v, b, Items.PAPER, used);
        FeeFirms.use(level, v, b, black, Math.max(1, (sold + 15) / 16));
        r.putInt("sold", sold);
        r.putInt("circ", subs.size());
        r.remove("short");
        // Read: its household reads it, and is drawn its way.
        Set<UUID> read = new java.util.HashSet<>();
        for (VillageFolkEntity f : readers) {
            BlockPos home = Homes.homeOf(f);
            if (home != null) {
                for (List<VillageFolkEntity> h : households(id)) if (h.contains(f)) for (VillageFolkEntity m : h) read.add(m.getUUID());
            }
            read.add(f.getUUID());
        }
        fade(id, day);
        Party lean = party(r);
        for (UUID u : read) {
            VillageFolkEntity f = Homes.loaded(id, u);
            if (f == null) continue;
            double by = PULL_A_DAY * (margin(f) <= FENCE ? 1.0 : 0.4);
            nudge(id, u, lean, by);
        }
        lettersRead(level, v, b, r, issue, read);
        r.putInt("readers", read.size());
        // A reader or two says what it read.
        String headline = issue.getString("headline");
        int said = 0;
        for (VillageFolkEntity f : readers) {
            if (said >= 2 || rnd.nextInt(3) != 0) continue;
            FolkTalk.speak(f, PressLines.quoting(shortName(b.name), headline, rnd));
            f.brain("read in " + b.name + ": " + headline);
            said++;
        }
        b.note(day, "issue " + r.getInt("issues") + ": " + sold + " copies sold (" + subs.size() + " to subscribers); \"" + headline + "\"");
        LOG.info("[MCA-PRESS] {}: {} issue {} sold {} ({} subscribers, {} readers): {}", Villages.name(id), b.name, r.getInt("issues"), sold, subs.size(), read.size(), headline);
        Accounts.dirty();
    }

    /** "Courier", for a folk to say ("The Courier says..."). */
    static String shortName(String name) {
        String n = name.replaceFirst("^The ", "");
        int sp = n.lastIndexOf(' ');
        return sp > 0 ? n.substring(sp + 1) : n;
    }

    // ------------------------------------------------------------------ circulation

    /**
     * The households that take the paper this morning: one that reads (its head, by the town's literacy) and can spare the
     * fee with two coins over takes it; one that cannot any more stops. One paper to a household (the first it took),
     * unless it is well off (twenty coins). Kept in the paper's record, by household (its head's).
     */
    static List<VillageFolkEntity> circulation(Villages.Village v, Business b, CompoundTag r, long day) {
        UUID id = v.id();
        double lit = literacy(id);
        int fee = FeeFirms.feeOf(id, b);
        CompoundTag subs = Accounts.sub(r, "subs");
        List<VillageFolkEntity> out = new ArrayList<>();
        Set<String> seen = new java.util.HashSet<>();
        for (List<VillageFolkEntity> h : households(id)) {
            VillageFolkEntity head = head(h);
            if (head == null) continue;
            String key = head.getUUID().toString();
            seen.add(key);
            boolean had = subs.contains(key);
            boolean reads = false;
            for (VillageFolkEntity m : h) if (reads(m, lit)) reads = true;
            boolean can = head.purse() >= fee + 2;
            boolean other = takesAnother(id, b, head);
            if (reads && can && (!other || head.purse() >= 20)) {
                if (!had) subs.putLong(key, day);
                out.add(head);
            } else if (had) {
                subs.remove(key);
                if (!can) head.brain("gave up the paper: the coin's needed elsewhere");
            }
        }
        for (String k : List.copyOf(subs.getAllKeys())) if (!seen.contains(k)) subs.remove(k);
        Accounts.dirty();
        return out;
    }

    /** Does this folk take another paper of the town? */
    static boolean takesAnother(UUID village, Business mine, VillageFolkEntity f) {
        for (Business o : FeeFirms.firms(village, KIND)) {
            if (o == mine) continue;
            CompoundTag r = FeeFirms.record(village, o);
            if (r != null && r.getCompound("subs").contains(f.getUUID().toString())) return true;
        }
        return false;
    }

    /** A few who buy it on the street: grown folk with three coins to spare who do not take it, one in ten of the town. */
    static List<VillageFolkEntity> street(Villages.Village v, Business b, CompoundTag r, List<VillageFolkEntity> subs, long day) {
        List<VillageFolkEntity> out = new ArrayList<>();
        int want = Math.max(1, Villages.headcount(v.id()) / 10);
        double lit = literacy(v.id());
        for (AssistantEntity a : Villages.folkOf(v.id())) {
            if (out.size() >= want) break;
            if (!(a instanceof VillageFolkEntity f) || f.isBaby() || !f.isAlive() || subs.contains(f) || f.purse() < 3) continue;
            if (!reads(f, lit) || Math.floorMod(f.getUUID().hashCode() + day * 7, 3) != 0) continue;
            out.add(f);
        }
        return out;
    }

    // ------------------------------------------------------------------ the issue

    private static final String[] BORING = { "Nobody.", "Nobody, thank goodness.", "Nothing new went up.", "None given.", "The stalls are bare." };

    /** A story's lines, its title off and the formatting gone. */
    static List<String> linesOf(String text) {
        List<String> out = new ArrayList<>();
        String[] parts = text.split("\n");
        for (int i = 1; i < parts.length; i++) {
            String s = parts[i].replaceAll("§.", "").trim();
            if (!s.isEmpty()) out.add(s);
        }
        return out;
    }

    static String titleOf(String text) {
        String first = text.split("\n")[0].replaceAll("§.", "").trim();
        int paren = first.indexOf(" (");
        return paren > 0 ? first.substring(0, paren) : first;
    }

    static boolean boring(List<String> lines) {
        if (lines.isEmpty()) return true;
        for (String b : BORING) if (lines.size() == 1 && lines.get(0).equals(b)) return true;
        return false;
    }

    /** The day's issue as the paper prints it: masthead, headline, lead, columns, seen about town, adverts, jobs, letters. */
    static CompoundTag compose(ServerLevel level, Villages.Village v, Business b, CompoundTag r, long day, Random rnd, int circ) {
        UUID id = v.id();
        Party lean = party(r);
        CompoundTag t = new CompoundTag();
        t.putString("name", b.name);
        t.putString("town", Villages.name(id));
        t.putLong("day", day);
        t.putString("date", Seasons.dateLine(id, day));
        t.putInt("price", FeeFirms.feeOf(id, b));
        t.putString("editor", r.getString("editorName"));
        t.putString("reporter", r.getString("reporterName"));
        t.putString("lean", PressLines.lineWords(lean));
        t.putString("motto", PressLines.motto(lean, b.name));
        t.putInt("issue", r.getInt("issues") + 1);
        t.putInt("circ", circ);
        List<Gazette.Story> stories = Gazette.stories(level, v, day);
        Gazette.Story lead = null;
        Desk cares = PressLines.caresFor(lean);
        for (Gazette.Story s : stories) if (s.desk() == Desk.WAR && !boring(linesOf(s.text()))) { lead = s; break; }
        if (lead == null) for (Gazette.Story s : stories) if (s.desk() == cares && !boring(linesOf(s.text())) && !s.key().equals("prices")) { lead = s; break; }
        if (lead == null) {
            int most = 0;
            for (Gazette.Story s : stories) {
                List<String> l = linesOf(s.text());
                if (!boring(l) && l.size() > most && !s.key().equals("prices") && !s.key().equals("order")) { most = l.size(); lead = s; }
            }
        }
        // What its reporter saw, before anything else of the day.
        List<String> seen = new ArrayList<>();
        for (Tag x : r.getList("notebook", Tag.TAG_STRING)) seen.add(x.getAsString());
        r.remove("notebook");
        String leadFact;
        Desk leadDesk;
        if (lead != null) {
            leadFact = linesOf(lead.text()).get(0);
            leadDesk = lead.desk();
        } else if (!seen.isEmpty()) {
            leadFact = seen.get(0);
            leadDesk = Desk.TOWN;
        } else {
            leadFact = PressLines.quietDay(rnd);
            leadDesk = Desk.TOWN;
        }
        t.putString("headline", PressLines.headline(lean, leadDesk, leadFact, rnd));
        t.putString("standfirst", leadFact);
        t.putString("leadKey", lead == null ? "" : lead.key());
        t.putString("leader", PressLines.leader(lean, rnd));
        t.putString("weather", PressLines.weather(level.isRaining(), rnd));
        ListTag cols = new ListTag();
        for (Gazette.Story s : stories) {
            List<String> l = linesOf(s.text());
            if (boring(l) && !s.key().equals("born") && !s.key().equals("died")) continue;
            CompoundTag c = new CompoundTag();
            c.putString("t", titleOf(s.text()));
            c.putString("desk", s.desk().name());
            ListTag lt = new ListTag();
            for (int i = 0; i < Math.min(5, l.size()); i++) lt.add(StringTag.valueOf(l.get(i)));
            c.put("l", lt);
            cols.add(c);
            if (cols.size() >= 14) break;
        }
        t.put("cols", cols);
        ListTag seenT = new ListTag();
        if (!seen.isEmpty()) seenT.add(StringTag.valueOf(PressLines.seenOpening(r.getString("reporterName"), rnd)));
        for (int i = 0; i < Math.min(6, seen.size()); i++) seenT.add(StringTag.valueOf(seen.get(i)));
        t.put("seen", seenT);
        // Adverts running.
        ListTag ads = new ListTag();
        CompoundTag running = Accounts.sub(r, "ads");
        for (String k : List.copyOf(running.getAllKeys())) {
            CompoundTag a = running.getCompound(k);
            if (a.getLong("until") < day) { running.remove(k); continue; }
            CompoundTag ad = new CompoundTag();
            ad.putString("name", a.getString("name"));
            ad.putString("line", a.getString("line"));
            ads.add(ad);
        }
        t.put("ads", ads);
        // Situations vacant: the labour market's open posts.
        ListTag jobs = new ListTag();
        LabourBook.Town tw = LabourBook.peek(id);
        if (tw != null) {
            for (LabourBook.Vacancy vac : tw.vacancies) {
                if (vac.state != LabourBook.State.OPEN || jobs.size() >= 5) continue;
                AssistantEntity.StationTask task = vac.task();
                String trade = task == null ? vac.trade : task.title.toLowerCase(Locale.ROOT);
                jobs.add(StringTag.valueOf("Wanted: " + (vac.openings > 1 ? vac.openings + " hands" : "a hand") + " (" + trade + ") at "
                    + (vac.employerName.isEmpty() ? "the town" : vac.employerName) + ", " + vac.wage + "c a day."));
            }
        }
        t.put("jobs", jobs);
        // Classifieds running.
        ListTag cls = new ListTag();
        ListTag keep = new ListTag();
        for (Tag x : r.getList("classifieds", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) x;
            if (c.getLong("until") < day) continue;
            keep.add(c);
            cls.add(c.copy());
        }
        r.put("classifieds", keep);
        t.put("classifieds", cls);
        // Letters: the editor's choice of those waiting, and a folk's own.
        t.put("letters", letters(level, v, b, r, day, rnd, lean));
        return t;
    }

    // ------------------------------------------------------------------ letters

    /**
     * A letter to the editor, from a player at the press: its topic, for or against, its words (a line or two). Waits for
     * the editor's choice at the next issue. What the player is told.
     */
    public static String writeLetter(ServerLevel level, ServerPlayer p, UUID village, Business b, String topic, boolean inFavour, String text) {
        CompoundTag r = FeeFirms.record(village, b);
        if (r == null) return "!The paper is not taking letters.";
        String words = text == null ? "" : text.replaceAll("[\\p{Cntrl}§]", "").trim();
        if (words.length() < 8) return "!A letter wants a few more words than that.";
        if (words.length() > 240) words = words.substring(0, 240);
        ListTag l = r.getList("letters", Tag.TAG_COMPOUND);
        for (Tag x : l) if (((CompoundTag) x).hasUUID("uuid") && ((CompoundTag) x).getUUID("uuid").equals(p.getUUID())) return "!Your last letter is still on the editor's desk.";
        CompoundTag c = new CompoundTag();
        c.putString("from", p.getGameProfile().getName());
        c.putUUID("uuid", p.getUUID());
        c.putBoolean("player", true);
        c.putString("topic", Topic.of(topic).key);
        c.putBoolean("for", inFavour);
        c.putString("text", words);
        c.putLong("day", Businesses.today(level));
        l.add(c);
        r.put("letters", l);
        Accounts.dirty();
        return "Your letter is on " + (r.getString("editorName").isEmpty() ? "the editor" : r.getString("editorName")) + "'s desk. It will be in tomorrow's paper, or it will not.";
    }

    /** The letters page: those the editor prints of the ones waiting (its line, a player's standing, now and then for balance), and one from a reader. */
    static ListTag letters(ServerLevel level, Villages.Village v, Business b, CompoundTag r, long day, Random rnd, Party lean) {
        UUID id = v.id();
        ListTag out = new ListTag();
        ListTag waiting = r.getList("letters", Tag.TAG_COMPOUND);
        ListTag still = new ListTag();
        for (Tag x : waiting) {
            CompoundTag c = (CompoundTag) x;
            Topic topic = Topic.of(c.getString("topic"));
            boolean inFavour = c.getBoolean("for");
            boolean agrees = topic.helps(inFavour) == lean;
            int standing = c.getBoolean("player") && c.hasUUID("uuid") ? Standing.of(id, c.getUUID("uuid"), level.getGameTime()).score() : 0;
            boolean print = out.size() < LETTERS_AN_ISSUE && (agrees || standing >= 20 || rnd.nextInt(3) == 0);
            if (print) {
                CompoundTag l = c.copy();
                l.putString("heading", PressLines.letterHeading(topic, inFavour, rnd));
                out.add(l);
                if (c.getBoolean("player") && c.hasUUID("uuid")) {
                    ServerPlayer p = level.getServer().getPlayerList().getPlayer(c.getUUID("uuid"));
                    Influence.published(level, id, c.getUUID("uuid"));
                    if (p != null) {
                        p.sendSystemMessage(Component.literal(PressLines.printed(shortName(b.name), rnd)).withStyle(net.minecraft.ChatFormatting.GOLD));
                        Advancements.grant(p, Advancements.IN_PRINT);
                    }
                }
            } else if (day - c.getLong("day") >= LETTER_WAITS) {
                if (c.getBoolean("player") && c.hasUUID("uuid")) {
                    ServerPlayer p = level.getServer().getPlayerList().getPlayer(c.getUUID("uuid"));
                    if (p != null) p.sendSystemMessage(Component.literal(PressLines.declined(r.getString("editorName"), rnd)).withStyle(net.minecraft.ChatFormatting.GRAY));
                }
            } else still.add(c);
        }
        r.put("letters", still);
        // A reader's own: one in two issues, on the topic its party cares for, in its favour.
        if (out.size() < LETTERS_AN_ISSUE && rnd.nextBoolean()) {
            List<VillageFolkEntity> grown = new ArrayList<>();
            for (AssistantEntity a : Villages.folkOf(id)) if (a instanceof VillageFolkEntity f && !f.isBaby() && f.isAlive() && f.persona().rolled()) grown.add(f);
            if (!grown.isEmpty()) {
                VillageFolkEntity f = grown.get(rnd.nextInt(grown.size()));
                Party p = Factions.partyOf(f);
                Topic topic = Topic.ofParty(p);
                boolean inFavour = topic.forParty == p;
                if (topic.helps(inFavour) == lean || rnd.nextInt(3) == 0) {
                    CompoundTag l = new CompoundTag();
                    l.putString("from", f.displayNameCap());
                    l.putUUID("uuid", f.getUUID());
                    l.putBoolean("player", false);
                    l.putString("topic", topic.key);
                    l.putBoolean("for", inFavour);
                    l.putString("text", PressLines.folkLetter(topic, inFavour, rnd));
                    l.putString("heading", PressLines.letterHeading(topic, inFavour, rnd));
                    out.add(l);
                    f.brain("had a letter printed in " + b.name + " about " + topic.words);
                    f.persona().remember(day, "My letter about " + topic.words + " was printed in " + b.name, 2);
                }
            }
        }
        return out;
    }

    /** The letters printed, read: their readers drawn a little their way (half a day's pull each). */
    static void lettersRead(ServerLevel level, Villages.Village v, Business b, CompoundTag r, CompoundTag issue, Set<UUID> read) {
        for (Tag x : issue.getList("letters", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) x;
            Party p = Topic.of(c.getString("topic")).helps(c.getBoolean("for"));
            for (UUID u : read) if (!u.equals(c.hasUUID("uuid") ? c.getUUID("uuid") : null)) nudge(v.id(), u, p, PULL_A_DAY * 0.5);
        }
    }

    // ------------------------------------------------------------------ adverts and classifieds

    /** Firms making money buy a week's advert (a few a morning, so many in an issue): out of their till into the paper's. */
    static void adverts(ServerLevel level, Villages.Village v, Business paper, CompoundTag r, long day) {
        UUID id = v.id();
        CompoundTag running = Accounts.sub(r, "ads");
        int fee = (int) Math.max(1, Math.round(AD_FEE * MarketMaker.priceLevel(id)));
        int added = 0;
        for (Business f : Enterprise.open(id)) {
            if (added >= NEW_ADS || running.size() >= MOST_ADS) break;
            if (f == paper || running.contains(f.id)) continue;
            BusinessTypes.BusinessType t = Enterprise.kindOf(id, f);
            if (t == null || t.earnsFees() || BizGuide.playerOwned(f)) continue;
            long net = f.last(day - 1, 7).net();
            if (net <= fee * 100L || f.till < fee * 300L || day - f.opened < 3) continue;
            f.till -= fee * 100L;
            Business.Day d = f.today(day);
            d.other += fee * 100L;
            d.spent("other", "an advert in the paper", fee * 100L);             // [biz7]
            f.allTime.other += fee * 100L;
            f.note(day, "an advert in " + paper.name + " for a week: " + fee + "c");
            paper.till += fee * 100L;
            FeeFirms.fee(level, id, paper, "advert", 1, fee * 100L, f.name, false);
            CompoundTag a = new CompoundTag();
            a.putString("name", f.name);
            a.putString("line", PressLines.advert(f.name, t.noun(), Dice.of(f.id.hashCode(), day)));
            a.putLong("until", day + 6);
            running.put(f.id, a);
            added++;
        }
        Accounts.dirty();
    }

    /** A player's advert at the press for one of its shops or firms (a week): the fee out of its pocket. What it is told. */
    public static String advertise(ServerLevel level, ServerPlayer p, UUID village, Business paper, String key, String name) {
        CompoundTag r = FeeFirms.record(village, paper);
        if (r == null) return "!The paper is not taking adverts.";
        CompoundTag running = Accounts.sub(r, "ads");
        long day = Businesses.today(level);
        if (running.contains(key) && running.getCompound(key).getLong("until") >= day) return "!" + name + " is in the paper already this week.";
        int fee = (int) Math.max(1, Math.round(AD_FEE * MarketMaker.priceLevel(village)));
        if (FeeFirms.chargePlayer(level, paper, p, fee, "advert", 1, "an advert in " + paper.name) <= 0) return "!An advert is " + fee + "c a week. You haven't the coin.";
        CompoundTag a = new CompoundTag();
        a.putString("name", name);
        a.putString("line", PressLines.advert(name, "goods", Dice.of(key.hashCode(), day)));
        a.putLong("until", day + 6);
        running.put(key, a);
        Accounts.dirty();
        return name + " will be in " + paper.name + " for a week, from tomorrow. " + fee + "c.";
    }

    /** A classified from a player (a house to let, a job, goods for sale, a partner sought): three days, the fee its own. */
    public static String classified(ServerLevel level, ServerPlayer p, UUID village, Business paper, String kind, String text) {
        CompoundTag r = FeeFirms.record(village, paper);
        if (r == null) return "!The paper is not taking classifieds.";
        String words = text == null ? "" : text.replaceAll("[\\p{Cntrl}§]", "").trim();
        if (words.length() < 4) return "!Say what it is you're after.";
        if (words.length() > 120) words = words.substring(0, 120);
        int fee = (int) Math.max(1, Math.round(CLASSIFIED_FEE * MarketMaker.priceLevel(village)));
        if (FeeFirms.chargePlayer(level, paper, p, fee, "classified", 1, "a classified in " + paper.name) <= 0) return "!A classified is " + fee + "c. You haven't the coin.";
        CompoundTag c = new CompoundTag();
        String k = switch (kind) { case "house", "job", "goods", "partner" -> kind; default -> "goods"; };
        c.putString("kind", k);
        c.putString("text", words);
        c.putString("who", p.getGameProfile().getName());
        c.putUUID("uuid", p.getUUID());
        c.putLong("until", Businesses.today(level) + 3);
        ListTag l = r.getList("classifieds", Tag.TAG_COMPOUND);
        l.add(c);
        r.put("classifieds", l);
        Accounts.dirty();
        return "Your classified runs for three days from tomorrow's paper. " + fee + "c.";
    }

    /** Is this player's shop (or firm) in a paper's adverts or classifieds this week? */
    public static boolean advertised(UUID village, String key, @Nullable UUID player) {
        for (Business b : FeeFirms.firms(village, KIND)) {
            CompoundTag r = FeeFirms.record(village, b);
            if (r == null) continue;
            if (r.getCompound("ads").contains(key)) return true;
            if (player != null) for (Tag x : r.getList("classifieds", Tag.TAG_COMPOUND)) {
                CompoundTag c = (CompoundTag) x;
                if (c.getString("kind").equals("goods") && c.hasUUID("uuid") && c.getUUID("uuid").equals(player)) return true;
            }
        }
        return false;
    }

    /** A player's shop's callers, by its adverts (ShopCustomers): a quarter more while it is in the paper. */
    public static double footfall(UUID village, String key, @Nullable UUID owner) {
        return advertised(village, key, owner) ? 1.25 : 1.0;
    }

    /** A firm in the paper this week: a little more of a name each morning (Enterprise's morning, every firm). */
    static void advertLift(UUID village, Business b, CompoundTag r, long day) {
        for (Business paper : FeeFirms.firms(village, KIND)) {
            CompoundTag pr = FeeFirms.record(village, paper);
            if (pr == null) continue;
            CompoundTag a = pr.getCompound("ads").getCompound(b.id);
            if (a.isEmpty() || a.getLong("until") < day) continue;
            r.putDouble("rep", Math.min(0.95, r.getDouble("rep") + 0.01));
            r.putLong("pressAd", day);
            return;
        }
    }

    // ------------------------------------------------------------------ the reporter's eyes

    /** The reporter saw this happen (within sight, awake): in its notebook for tomorrow's issue. */
    static void saw(VillageFolkEntity f, String line) {
        UUID village = f.ownerId();
        if (village == null || f.isSleeping()) return;
        for (Business b : FeeFirms.firms(village, KIND)) {
            CompoundTag r = FeeFirms.record(village, b);
            if (r == null || !r.hasUUID("reporter") || !r.getUUID("reporter").equals(f.getUUID())) continue;
            ListTag l = r.getList("notebook", Tag.TAG_STRING);
            String s = line.endsWith(".") ? line : line + ".";
            for (Tag x : l) if (x.getAsString().equals(s)) return;
            if (l.size() >= 8) l.remove(0);
            l.add(StringTag.valueOf(s));
            r.put("notebook", l);
            f.brain("saw it for the paper: " + s);
            Accounts.dirty();
        }
    }

    /** A player's deed seen by folk (Witness.seen): any reporter among them notes it. */
    static void saw(List<VillageFolkEntity> witnesses, String who, Witness.Kind k, String detail, String victim) {
        if (!k.notable() || witnesses.isEmpty()) return;
        String past = k.past.replace("{d}", detail).replace("{v}", victim.isEmpty() ? "somebody" : victim);
        for (VillageFolkEntity f : witnesses) saw(f, who + " " + past);
    }

    /** Something happened here, in the open: any paper's reporter within sight of it notes it. */
    public static void happened(ServerLevel level, @Nullable UUID village, BlockPos at, String line) {
        if (village == null) return;
        for (Business b : FeeFirms.firms(village, KIND)) {
            CompoundTag r = FeeFirms.record(village, b);
            if (r == null || !r.hasUUID("reporter")) continue;
            VillageFolkEntity f = Homes.loaded(village, r.getUUID("reporter"));
            if (f == null || !f.isAlive() || f.distanceToSqr(at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5) > Witness.SIGHT * Witness.SIGHT) continue;
            saw(f, line);
        }
    }

    // ------------------------------------------------------------------ the pull on a reader

    private static final Map<UUID, float[]> PULLS = new ConcurrentHashMap<>();
    private static final Set<UUID> LOADED = ConcurrentHashMap.newKeySet();

    public static void resetForTests() {
        PULLS.clear();
        LOADED.clear();
    }

    static CompoundTag pullBook(UUID village) {
        return Accounts.sub(Accounts.sub(Accounts.town(village), "press"), "pull");
    }

    static void load(UUID village) {
        CompoundTag book = pullBook(village);
        for (String k : book.getAllKeys()) {
            float[] a = new float[Party.values().length];
            CompoundTag c = book.getCompound(k);
            for (Party p : Party.values()) a[p.ordinal()] = c.getFloat(p.name());
            try { PULLS.put(UUID.fromString(k), a); } catch (IllegalArgumentException ignored) { }
        }
    }

    /** The pull a folk's reading has on it toward a party (Factions.partyOf), nought if it reads nothing. */
    public static double pull(VillageFolkEntity f, Party p) {
        if (f.level().isClientSide) return 0;
        UUID v = f.ownerId();
        if (v == null) return 0;
        if (LOADED.add(v)) load(v);
        float[] a = PULLS.get(f.getUUID());
        return a == null ? 0 : a[p.ordinal()];
    }

    static void nudge(UUID village, UUID folk, Party p, double by) {
        if (LOADED.add(village)) load(village);
        float[] a = PULLS.computeIfAbsent(folk, k -> new float[Party.values().length]);
        a[p.ordinal()] = (float) Math.min(PULL_MOST, a[p.ordinal()] + by);
        save(village, folk, a);
    }

    /** Each reader's pull fades a little a day (once a day, however many papers the town has). */
    static void fade(UUID village, long day) {
        if (LOADED.add(village)) load(village);
        CompoundTag press = Accounts.sub(Accounts.town(village), "press");
        if (press.getLong("faded") == day) return;
        press.putLong("faded", day);
        CompoundTag book = pullBook(village);
        for (String k : List.copyOf(book.getAllKeys())) {
            UUID u;
            try { u = UUID.fromString(k); } catch (IllegalArgumentException e) { continue; }
            float[] a = PULLS.get(u);
            if (a == null) continue;
            boolean any = false;
            for (int i = 0; i < a.length; i++) { a[i] = (float) Math.max(0, a[i] - PULL_FADE); any |= a[i] > 0; }
            if (any) save(village, u, a);
            else { book.remove(k); PULLS.remove(u); }
        }
        Accounts.dirty();
    }

    static void save(UUID village, UUID folk, float[] a) {
        CompoundTag c = new CompoundTag();
        for (Party p : Party.values()) if (a[p.ordinal()] > 0) c.putFloat(p.name(), a[p.ordinal()]);
        pullBook(village).put(folk.toString(), c);
        Accounts.dirty();
    }

    /** How sure a folk is of its party: its leaning's lead over the next, before any paper's pull (Factions.partyOf's sums). */
    static double margin(VillageFolkEntity f) {
        int[] w = Values.of(f);
        double top = Double.NEGATIVE_INFINITY, second = Double.NEGATIVE_INFINITY;
        for (Party p : Party.values()) {
            double s = w[p.cares.ordinal()] + 0.5 * w[p.second.ordinal()] + Factions.bonus(p, f.life()) + Math.floorMod(java.util.Objects.hash(f.getUUID(), p), 5);
            if (s > top) { second = top; top = s; } else if (s > second) second = s;
        }
        return top - second;
    }

    // ------------------------------------------------------------------ the player at the press

    /** The town's papers, for the press's page (the one whose press this is first). */
    static List<Business> papers(UUID village) {
        return FeeFirms.firms(village, KIND);
    }

    /** The paper whose press stands here, or the town's first paper. */
    @Nullable
    public static Business paperAt(UUID village, @Nullable BlockPos at) {
        Business any = null;
        for (Business b : papers(village)) {
            if (any == null) any = b;
            CompoundTag r = FeeFirms.record(village, b);
            if (at != null && r != null && r.contains("press") && r.getLong("press") == at.asLong()) return b;
        }
        return any;
    }

    /** Today's issue of a paper as an item a player holds: the newspaper, its issue inside it. Empty with no issue yet. */
    public static ItemStack copyOf(UUID village, Business b) {
        CompoundTag r = FeeFirms.record(village, b);
        if (r == null || !r.contains("issue")) return ItemStack.EMPTY;
        return com.jrpetty.mcassistant.item.NewspaperItem.of(r.getCompound("issue"));
    }

    /** A player buys today's copy at the press: a coin into the till, half a sheet of its paper, the newspaper in its hand. */
    public static String buyCopy(ServerLevel level, ServerPlayer p, UUID village, Business b) {
        ItemStack copy = copyOf(village, b);
        if (copy.isEmpty()) return "!No issue yet: the first comes out in the morning.";
        if (FeeFirms.held(b, Items.PAPER) < 1) return "!Sold out: no paper left to print on till the morning.";
        int fee = FeeFirms.feeOf(village, b);
        if (FeeFirms.chargePlayer(level, b, p, fee, "copy", 1, "a copy of " + b.name) <= 0) return "!A copy is " + fee + "c.";
        CompoundTag r = FeeFirms.record(village, b);
        if (r != null) {
            Accounts.add(r, "halfSheets", 1);
            if (r.getInt("halfSheets") % 2 == 1) {
                Villages.Village v = Villages.get(village);
                if (v != null) FeeFirms.use(level, v, b, Items.PAPER, 1);
            }
        }
        if (!p.getInventory().add(copy)) p.drop(copy, false);
        return "Today's " + b.name + ". " + fee + "c.";
    }

    /** A paper's owner sets its line (a player's paper: the editor prints as told). */
    public static String setLean(UUID village, Business b, ServerPlayer p, String party) {
        if (!b.ownedBy(p.getUUID())) return "!It isn't your paper.";
        Party pt = Party.named(party);
        CompoundTag r = FeeFirms.record(village, b);
        if (pt == null || r == null) return "!No such line.";
        r.putString("lean", pt.name());
        r.putBoolean("leanSet", true);
        Accounts.dirty();
        return b.name + " now " + PressLines.lineWords(pt) + ".";
    }

    /** The press's page for a player: the paper, its numbers, today's issue, and what the player may do there. */
    public static CompoundTag page(ServerLevel level, ServerPlayer p, UUID village, @Nullable Business b) {
        CompoundTag t = new CompoundTag();
        t.putString("kind", "press");
        t.putString("town", Villages.name(village));
        t.putString("townId", village.toString());
        if (b == null) {
            t.putString("none", "No paper in " + Villages.name(village) + " yet. A town of twenty with readers and paper to be had gets one when somebody opens it; a player may charter one at the hall.");
            return t;
        }
        CompoundTag r = FeeFirms.record(village, b);
        if (r == null) r = new CompoundTag();
        long day = Businesses.today(level);
        t.putString("firm", b.id);
        t.putString("name", b.name);
        t.putString("editor", r.getString("editorName"));
        t.putString("reporter", r.getString("reporterName"));
        t.putString("lean", party(r).name());
        t.putString("leanWords", PressLines.lineWords(party(r)));
        t.putInt("fee", FeeFirms.feeOf(village, b));
        t.putInt("adFee", (int) Math.max(1, Math.round(AD_FEE * MarketMaker.priceLevel(village))));
        t.putInt("classifiedFee", (int) Math.max(1, Math.round(CLASSIFIED_FEE * MarketMaker.priceLevel(village))));
        t.putInt("circ", r.getInt("circ"));
        t.putInt("sold", r.getInt("sold"));
        t.putInt("readers", r.getInt("readers"));
        t.putInt("issues", r.getInt("issues"));
        t.putLong("week", FeeFirms.units7(level, village, b));
        t.putString("short", r.getString("short"));
        t.putBoolean("owner", b.ownedBy(p.getUUID()));
        t.putLong("till", b.till);
        Business.Day w = b.last(day, 7);
        t.putLong("revenue7", w.revenue);
        t.putLong("net7", w.net());
        if (r.contains("issue")) t.put("issue", r.getCompound("issue"));
        boolean waiting = false;
        for (Tag x : r.getList("letters", Tag.TAG_COMPOUND)) if (((CompoundTag) x).hasUUID("uuid") && ((CompoundTag) x).getUUID("uuid").equals(p.getUUID())) waiting = true;
        t.putBoolean("letterWaiting", waiting);
        ListTag shops = new ListTag();
        for (PlayerShops.Shop s : PlayerShops.ofAll(village, p.getUUID())) {
            CompoundTag c = new CompoundTag();
            c.putString("key", "pshop:" + s.key());
            c.putString("name", s.name);
            c.putBoolean("on", advertised(village, "pshop:" + s.key(), null));
            shops.add(c);
        }
        for (Business f : Enterprise.open(village)) {
            if (!f.ownedBy(p.getUUID()) || f == b) continue;
            CompoundTag c = new CompoundTag();
            c.putString("key", f.id);
            c.putString("name", f.name);
            c.putBoolean("on", advertised(village, f.id, null));
            shops.add(c);
        }
        t.put("shops", shops);
        return t;
    }

    // ------------------------------------------------------------------ tests

    public static CompoundTag issueForTests(UUID village, Business b) {
        CompoundTag r = FeeFirms.record(village, b);
        return r == null ? new CompoundTag() : r.getCompound("issue");
    }

    public static void morningForTests(ServerLevel level, Villages.Village v, Business b) {
        CompoundTag r = FeeFirms.record(v.id(), b);
        if (r != null) {
            r.remove("issueDay");
            morning(level, v, b, r, Businesses.today(level));
        }
    }

    public static void sawForTests(VillageFolkEntity f, String line) {
        saw(f, line);
    }

    public static double marginForTests(VillageFolkEntity f) {
        return margin(f);
    }

    public static Map<String, Integer> numbersForTests(UUID village, Business b) {
        CompoundTag r = FeeFirms.record(village, b);
        Map<String, Integer> m = new HashMap<>();
        if (r == null) return m;
        for (String k : new String[]{ "circ", "sold", "readers", "issues" }) m.put(k, r.getInt(k));
        return m;
    }
}
