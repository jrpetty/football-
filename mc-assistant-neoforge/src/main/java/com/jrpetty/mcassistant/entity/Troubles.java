package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.MayorDutyConfig;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * [mayorduty] The town's troubles: bigger and rarer than a morning's docket, each grown out of the town as it is, each with
 * its steps, its deadline, its way of getting worse and its way of being put right.
 *
 * <ul>
 * <li><b>Food shortage</b> (the stores under two days a head, or the leader's books say famine): buy from other towns
 *     (TownImports, the treasury pays), ration by decree (short commons: the stores stretch two days further), send hands to
 *     the fields. Over when the stores hold four days a head.</li>
 * <li><b>A strike</b> (wages under the town's own rate in a town of eight, or dissent at a protest): the hands of the town's
 *     biggest trade down tools (off their trade till it is settled) and picket the hall. Hear their spokesperson, then meet
 *     the demand, compromise, or face them down.</li>
 * <li><b>Sickness</b> (three ill at once, Health): quarantine (the cold spreads a quarter as fast), a healer at work, and
 *     remedies out of the stores (or bought in) for every bed.</li>
 * <li><b>A crime wave</b> (three crimes in a week): more constables, a curfew (the law-book; the council's vote in a
 *     democracy), or a bounty held for the next conviction.</li>
 * <li><b>Debt</b> (under two days' wages in the treasury, or the budget run dry): cut the wages and the budget, raise the
 *     tithe, or borrow from the richest neighbour (paid back two a day, with interest).</li>
 * <li><b>A feud</b> between two households: hear each side (in talk, or walking up), then bring them together at the hall
 *     and set the terms.</li>
 * <li><b>Fire damage</b> (Rebuilding has burnt blocks waiting): buy the makings, call a works day.</li>
 * <li><b>Bandits on the roads</b> (a raid lately, or the chance in a town of eight): raise a militia, hire guards from a
 *     neighbour, and see six monsters put down near the town (by anybody).</li>
 * <li><b>Housing</b> (two grown folk with no bed): a house on the builders' list, beds bought in, the hall's floor opened,
 *     the borders closed.</li>
 * <li><b>A scandal</b> (an aide's hand found in the till at an audit or an inspection, or now and then): the coin really
 *     went to its purse. Read the books, confront it, then dismiss it, have it repay quietly, or stand by it.</li>
 * <li><b>A border dispute</b> with the nearest neighbour (contested lands, or the chance with cool relations): send an envoy
 *     with gifts, walk the line, then agree it, concede, or stand firm.</li>
 * </ul>
 * Each gets worse every two days it is left (a stage, and its own bite); past its deadline it fails with lasting damage;
 * put right, approval and influence. In a town the folk lead, the leader settles it its own way in a day or two, and the
 * board says how.
 */
public final class Troubles {

    private Troubles() {}

    public enum Kind {
        FAMINE("food shortage", Items.WHEAT, 5), STRIKE("strike", Items.IRON_PICKAXE, 4), SICKNESS("sickness", Items.HONEY_BOTTLE, 5),
        CRIME("crime wave", Items.IRON_BARS, 6), DEBT("treasury in debt", Items.GOLD_NUGGET, 6), FEUD("feud", Items.SHIELD, 5),
        FIRE("fire damage", Items.CHARCOAL, 6), BANDITS("bandits on the roads", Items.CROSSBOW, 5), HOUSING("housing shortage", Items.WHITE_BED, 7),
        SCANDAL("scandal", Items.INK_SAC, 4), BORDER("border dispute", Items.FILLED_MAP, 6);

        public final String words;
        final Item icon;
        public final int days;

        Kind(String words, Item icon, int days) {
            this.words = words;
            this.icon = icon;
            this.days = days;
        }
    }

    /** One step's buttons: an action key and its label, enabled or why not. */
    public record Act(String key, String label, String does, boolean ok, String why) {}

    static final int KILLS = 6, LOAN = 40, LOAN_DAYS = 24;

    /** What a neighbour lends: enough for four days' wages and a little over, forty at the least. */
    static int loan(UUID village) {
        return Math.max(LOAN, Market.wageBill(village) * 5);
    }

    // ------------------------------------------------------------------ the list

    static ListTag all(UUID village) {
        return DutyBook.list(village, "troubles");
    }

    public static List<CompoundTag> open(UUID village) {
        List<CompoundTag> out = new ArrayList<>();
        for (Tag t : all(village)) if (t instanceof CompoundTag c && c.getString("state").isEmpty()) out.add(c);
        return out;
    }

    /** Settled or failed, newest last (a few kept for the record and the board). */
    public static List<CompoundTag> closed(UUID village) {
        List<CompoundTag> out = new ArrayList<>();
        for (Tag t : all(village)) if (t instanceof CompoundTag c && !c.getString("state").isEmpty()) out.add(c);
        return out;
    }

    public static Kind kind(CompoundTag c) {
        try { return Kind.valueOf(c.getString("kind")); } catch (IllegalArgumentException e) { return Kind.FAMINE; }
    }

    @Nullable
    static CompoundTag byId(UUID village, int id) {
        for (CompoundTag c : open(village)) if (c.getInt("id") == id) return c;
        return null;
    }

    @Nullable
    public static CompoundTag of(UUID village, Kind k) {
        for (CompoundTag c : open(village)) if (kind(c) == k) return c;
        return null;
    }

    static boolean step(CompoundTag t, String key) {
        for (Tag x : t.getList("steps", Tag.TAG_COMPOUND)) if (x instanceof CompoundTag s && s.getString("k").equals(key)) return s.getBoolean("done");
        return false;
    }

    static void done(CompoundTag t, String key) {
        for (Tag x : t.getList("steps", Tag.TAG_COMPOUND)) if (x instanceof CompoundTag s && s.getString("k").equals(key)) s.putBoolean("done", true);
        DutyBook.changed();
    }

    /** "2 of 4 steps". */
    public static String progress(CompoundTag t) {
        int d = 0, n = 0;
        for (Tag x : t.getList("steps", Tag.TAG_COMPOUND)) if (x instanceof CompoundTag s) { n++; if (s.getBoolean("done")) d++; }
        return d + " of " + n + " steps";
    }

    public static List<String[]> steps(CompoundTag t) {
        List<String[]> out = new ArrayList<>();
        for (Tag x : t.getList("steps", Tag.TAG_COMPOUND)) if (x instanceof CompoundTag s) out.add(new String[]{ s.getString("k"), s.getString("l"), s.getBoolean("done") ? "1" : "0" });
        return out;
    }

    static CompoundTag start(ServerLevel level, Villages.Village v, Kind k, String what, String[][] steps) {
        UUID id = v.id();
        long day = Civics.day(level);
        CompoundTag t = new CompoundTag();
        t.putInt("id", DutyBook.nextId(id));
        t.putString("kind", k.name());
        t.putLong("start", day);
        t.putLong("due", day + k.days);
        t.putString("what", what);
        t.putBoolean("ai", !DutyBook.playerLed(id));
        ListTag st = new ListTag();
        for (String[] s : steps) {
            CompoundTag x = new CompoundTag();
            x.putString("k", s[0]);
            x.putString("l", s[1]);
            st.add(x);
        }
        t.put("steps", st);
        all(id).add(t);
        DutyBook.book(id).putLong("cool." + k.name(), day);
        DutyBook.changed();
        Villages.tell(id, day, "trouble in the town: " + what);
        Market.assemblyNews(id, MayorDesk.capital(what) + ". The " + DutyBook.title(id) + " has it in hand, one hopes.");
        if (DutyBook.playerLed(id)) {
            DutyBook.tell(level, id, "Trouble in " + Villages.name(id) + ": " + what + ". The desk's Problems tab has the steps; you have till day "
                + t.getLong("due") + ".", ChatFormatting.RED);
            DutyBook.away(level, id, "trouble began: " + what);
        }
        int said = 0;
        for (VillageFolkEntity f : Civics.grown(id)) {
            if (said >= 1 || f.isSleeping()) continue;
            DutyBook.say(level, f, DutyLines.Kind.TROUBLE, id, what);
            said++;
        }
        return t;
    }

    // ------------------------------------------------------------------ the morning: new troubles, and the old ones worse

    static void morning(ServerLevel level, Villages.Village v, long day) {
        UUID id = v.id();
        boolean player = DutyBook.playerLed(id);
        for (CompoundTag t : open(id)) {
            if (solved(level, v, t)) { resolve(level, v, t, true, ""); continue; }
            if (day > t.getLong("due")) { resolve(level, v, t, false, ""); continue; }
            if (!player || t.getBoolean("ai")) { ai(level, v, t, day); continue; }
            long since = day - t.getLong("start");
            if (since > 0 && since % 2 == 0 && t.getInt("stage") < 3) escalate(level, v, t);
            daily(level, v, t, day);
        }
        // Loans paid back, whatever else is going on.
        repay(level, v, day);
        if (open(id).size() >= (player ? 2 : 1) || DutyBook.grown(id) < 4) return;
        for (Kind k : Kind.values()) {
            if (of(id, k) != null || day - DutyBook.book(id).getLong("cool." + k.name()) < 6 && DutyBook.book(id).contains("cool." + k.name())) continue;
            if (trigger(level, v, k, day, false)) return;
        }
    }

    /** Is the town in this kind of trouble? If so it is begun. {@code force}: begin it all the same (the staging, the tests). */
    static boolean trigger(ServerLevel level, Villages.Village v, Kind k, long day, boolean force) {
        UUID id = v.id();
        int grown = DutyBook.grown(id);
        // One roll a morning for the chance troubles (the first that fits takes it), and none just after one has ended.
        boolean chance = force || Math.floorMod(id.hashCode() * 31L + day * 17L, MayorDutyConfig.troubleOdds()) == 0
            && (!DutyBook.book(id).contains("lastEnd") || day - DutyBook.book(id).getLong("lastEnd") >= 3);
        switch (k) {
            case FAMINE -> {
                int food = DutyBook.food(level, id);
                if (!force && food >= grown * 2 && Leader.plan(id) != Leader.Plan.FAMINE) return false;
                start(level, v, k, "a food shortage: " + food + " meals in the stores for " + grown + " folk", new String[][]{
                    { "buy", "Buy food from other towns" }, { "ration", "Ration the larder by decree" }, { "fields", "Send hands to the fields" },
                    { "stores", "The stores back above need (four days a head)" } });
                return true;
            }
            case STRIKE -> {
                boolean cause = PlayerLeader.wageRate(id) < Leader.payRate(id) && grown >= 8 || Dissent.level(id) >= Dissent.PROTEST
                    || IndustryWages.underpaid(id) != null && grown >= 8;                // [mayormind] a trade paid under its going rate
                if (!force && !(cause && chance) && !(Dissent.level(id) >= Dissent.STRIKE)) return false;
                return strike(level, v);
            }
            case SICKNESS -> {
                int ill = ill(id).size();
                if (!force && ill < Health.OUTBREAK) return false;
                start(level, v, k, "sickness: " + ill + " folk laid up", new String[][]{ { "quarantine", "Quarantine the sick houses" },
                    { "healer", "A healer at work" }, { "herbs", "Remedies for every bed" }, { "well", "Nobody ill" } });
                return true;
            }
            case CRIME -> {
                int n = Docket.crimesThisWeek(id, day);
                if (!force && n < 3 && !(chance && grown >= 10 && Docket.guards(id) * 10 < grown)) return false;
                start(level, v, k, "a crime wave: " + n + " crimes this week", new String[][]{ { "constables", "More constables on the streets" },
                    { "curfew", "A curfew (the law-book)" }, { "bounty", "A bounty for the next conviction" }, { "quiet", "Three quiet days, or a culprit convicted" } });
                return true;
            }
            case DEBT -> {
                int coins = Ledger.coins(id), bill = Market.wageBill(id);
                boolean dry = DutyBook.book(id).getBoolean("dry");
                if (!force && !(bill > 0 && coins < bill * 2) && !dry) return false;
                start(level, v, k, "the treasury in debt: " + coins + " coins, " + bill + " a day in wages", new String[][]{
                    { "cut", "Cut the spending (wages and the budget)" }, { "tithe", "Raise the tithe" }, { "loan", "Borrow from a neighbour" },
                    { "black", "Four days' wages in the treasury again" } });
                return true;
            }
            case FEUD -> {
                if (!force && !(chance && grown >= 8)) return false;
                return feud(level, v, force);
            }
            case FIRE -> {
                Disasters.Town t = Disasters.known(id);
                if (t == null || t.rebuilds.isEmpty()) return false;
                int cells = 0;
                for (Disasters.Rebuild r : t.rebuilds) cells += r.cells.size();
                if (cells == 0) return false;
                start(level, v, k, "fire damage: " + cells + " burnt blocks waiting to be put back", new String[][]{ { "buy", "Buy in the makings" },
                    { "works", "Call a works day" }, { "rebuilt", "Every burnt block put back" } });
                return true;
            }
            case BANDITS -> {
                boolean raided = Raids.raided(id) && day - Raids.raidedOn(id) <= 2;
                if (!force && !raided && !(chance && grown >= 8)) return false;
                CompoundTag t = start(level, v, k, "bandits on the roads: traders turned back, a cart robbed", new String[][]{
                    { "militia", "Raise a militia" }, { "hire", "Hire guards from a neighbour" }, { "roads", "Six monsters put down near the town" } });
                t.putInt("kills", 0);
                return true;
            }
            case HOUSING -> {
                int rough = rough(id).size();
                if (!force && rough < 2) return false;
                start(level, v, k, "a housing shortage: " + rough + " folk sleeping rough", new String[][]{ { "build", "A house on the builders' list" },
                    { "beds", "Beds bought in" }, { "hall", "The hall's floor opened for the night" }, { "borders", "The borders closed to newcomers" },
                    { "housed", "Everybody in a bed" } });
                return true;
            }
            case SCANDAL -> {
                if (!force && !(chance && grown >= 8)) return false;
                VillageFolkEntity aide = aide(level, id);
                return aide != null && scandal(level, v, aide, force ? 8 : 0);
            }
            case BORDER -> {
                Villages.Village n = DutyBook.neighbour(v);
                if (n == null || n.centre().distSqr(v.centre()) > 600 * 600) return false;
                boolean contested = Borders.on() && Borders.contested(id, n.id());
                if (!force && !contested && !(chance && Ledger.relation(id, n.id()) < 20)) return false;
                CompoundTag t = start(level, v, k, "a border dispute with " + Villages.name(n.id()), new String[][]{ { "envoy", "Send an envoy with gifts" },
                    { "walk", "Walk the line between the towns" }, { "settle", "Agree it, concede, or stand firm" } });
                t.putString("n", n.id().toString());
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------ the particulars

    static List<VillageFolkEntity> ill(UUID village) {
        List<VillageFolkEntity> out = new ArrayList<>();
        for (AssistantEntity a : Villages.folkOf(village)) if (a instanceof VillageFolkEntity f && f.health().ill()) out.add(f);
        return out;
    }

    static List<VillageFolkEntity> rough(UUID village) {
        List<VillageFolkEntity> out = new ArrayList<>();
        for (VillageFolkEntity f : Civics.grown(village)) if (f.bedPos() == null) out.add(f);
        return out;
    }

    static boolean strike(ServerLevel level, Villages.Village v) {
        UUID id = v.id();
        java.util.Map<AssistantEntity.StationTask, List<VillageFolkEntity>> by = new java.util.EnumMap<>(AssistantEntity.StationTask.class);
        for (VillageFolkEntity f : Civics.grown(id)) {
            AssistantEntity.StationTask t = f.stationTask();
            if (t == AssistantEntity.StationTask.GUARD || t == AssistantEntity.StationTask.NONE || t == AssistantEntity.StationTask.HEAL) continue;
            by.computeIfAbsent(t, x -> new ArrayList<>()).add(f);
        }
        AssistantEntity.StationTask trade = null;
        for (var e : by.entrySet()) if (trade == null || e.getValue().size() > by.get(trade).size()) trade = e.getKey();
        AssistantEntity.StationTask low = IndustryWages.strikeTrade(id, by);          // [mayormind] the trade paid under its rate walks out first
        if (low != null) trade = low;
        if (trade == null || by.get(trade).size() < 2) return false;
        List<VillageFolkEntity> hands = by.get(trade).subList(0, Math.min(4, by.get(trade).size()));
        int demand = Math.min(PlayerLeader.WAGES_MOST, Math.max(PlayerLeader.wageRate(id), Leader.payRate(id)) + 10);
        CompoundTag t = start(level, v, Kind.STRIKE, "a strike: the " + trade.label.toLowerCase(Locale.ROOT) + "s have downed tools, asking "
            + demand + " in the hundred", new String[][]{ { "hear", "Hear the strikers' spokesperson" }, { "offer", "Make them an offer" },
            { "back", "Back at work" } });
        ListTag ls = new ListTag();
        for (VillageFolkEntity f : hands) {
            ls.add(StringTag.valueOf(f.getUUID() + "|" + f.stationTask().name() + "|" + f.displayNameCap()));
            f.setJob(AssistantEntity.StationTask.NONE);
            f.persona().remember(Civics.day(level), "we downed tools for fair pay", 4);
        }
        t.put("strikers", ls);
        t.putInt("demand", demand);
        t.putString("trade", trade.name());
        VillageFolkEntity lead = hands.get(0);
        DutyBook.say(level, lead, DutyLines.Kind.STRIKE, id, "");
        return true;
    }

    /** The strikers back at their trades. */
    static void endStrike(ServerLevel level, CompoundTag t) {
        for (Tag x : t.getList("strikers", Tag.TAG_STRING)) {
            String[] p = x.getAsString().split("\\|");
            VillageFolkEntity f = DutyBook.folk(level, p[0]);
            if (f == null) continue;
            try { if (f.stationTask() == AssistantEntity.StationTask.NONE) f.setJob(AssistantEntity.StationTask.valueOf(p[1])); } catch (IllegalArgumentException ignored) { }
        }
        t.putBoolean("over", true);
    }

    static List<UUID> strikers(CompoundTag t) {
        List<UUID> out = new ArrayList<>();
        for (Tag x : t.getList("strikers", Tag.TAG_STRING)) out.addAll(DutyBook.uuids(x.getAsString().split("\\|")[0]));
        return out;
    }

    static boolean feud(ServerLevel level, Villages.Village v, boolean force) {
        UUID id = v.id();
        List<VillageFolkEntity> folk = Civics.grown(id);
        VillageFolkEntity a = null, b = null;
        int worst = force ? 1000 : -30;
        for (VillageFolkEntity x : folk) for (VillageFolkEntity y : folk) {
            if (x == y || y.getUUID().equals(x.life().partner()) || x.getUUID().compareTo(y.getUUID()) > 0) continue;
            int s = x.life().affinity(y.getUUID()) + y.life().affinity(x.getUUID());
            if (s < worst) { worst = s; a = x; b = y; }
        }
        if (a == null) return false;
        CompoundTag t = start(level, v, Kind.FEUD, "a feud between " + a.displayNameCap() + "'s household and " + b.displayNameCap() + "'s",
            new String[][]{ { "hearA", "Hear " + a.displayNameCap() + "'s side" }, { "hearB", "Hear " + b.displayNameCap() + "'s side" },
                { "meet", "Bring them together at the hall, and set the terms" } });
        t.putString("a", a.getUUID().toString());
        t.putString("an", a.displayNameCap());
        t.putString("b", b.getUUID().toString());
        t.putString("bn", b.displayNameCap());
        return true;
    }

    /** An aide the leader (or the town) put in a post of trust: the treasurer, the chief constable, the steward. */
    @Nullable
    static VillageFolkEntity aide(ServerLevel level, UUID village) {
        for (CivicPosts.Post p : new CivicPosts.Post[]{ CivicPosts.Post.TREASURER, CivicPosts.Post.CONSTABLE }) {
            CivicPosts.Holder h = CivicPosts.holder(village, p);
            if (h != null && !h.player()) {
                VillageFolkEntity f = Civics.find(level, h.id());
                if (f != null) return f;
            }
        }
        return PlayerLeader.leaderId(village) != null ? PlayerLeader.steward(village) : null;
    }

    /** The aide's hand in the till: the coin really goes from the treasury to its purse. */
    static boolean scandal(ServerLevel level, Villages.Village v, VillageFolkEntity aide, int took) {
        UUID id = v.id();
        if (of(id, Kind.SCANDAL) != null) return false;
        int sum = took > 0 ? took : 5 + Math.floorMod(aide.getUUID().hashCode(), 10);
        sum = Math.min(sum, Ledger.coins(id));
        if (sum > 0) { Ledger.takeCoins(id, sum); aide.earn(sum); }
        CompoundTag t = start(level, v, Kind.SCANDAL, "a scandal: " + aide.displayNameCap() + " caught with " + sum + " coins of the town's in their purse",
            new String[][]{ { "evidence", "Read the books at the hall" }, { "confront", "Confront " + aide.displayNameCap() }, { "decide", "Dismiss, repay quietly, or stand by" } });
        t.putString("a", aide.getUUID().toString());
        t.putString("an", aide.displayNameCap());
        t.putInt("sum", sum);
        return true;
    }

    /** An audit (the accounts gone through, the stores inspected): an aide not honest enough is found out. What was found. */
    static String audit(ServerLevel level, Villages.Village v) {
        UUID id = v.id();
        VillageFolkEntity aide = aide(level, id);
        if (aide == null) return "Every line adds up.";
        int honesty = Mischief.honesty(aide);
        if (honesty >= 40) return "Every line adds up.";
        if (of(id, Kind.SCANDAL) != null) return "The books are as bad as you feared.";
        scandal(level, v, aide, 0);
        return "Something doesn't add up: " + aide.displayNameCap() + "'s name is all over it.";
    }

    // ------------------------------------------------------------------ getting worse, every day

    static void escalate(ServerLevel level, Villages.Village v, CompoundTag t) {
        UUID id = v.id();
        int stage = t.getInt("stage") + 1;
        t.putInt("stage", stage);
        Kind k = kind(t);
        DutyBook.approval(level, id, -stage, k.words + " getting worse");
        DutyBook.away(level, id, "the " + k.words + " got worse");
        switch (k) {
            case FAMINE -> { DutyBook.feelAll(id, -1); sayOne(level, id, DutyLines.Kind.HUNGRY, ""); }
            case STRIKE -> {
                if (stage == 2) {                                            // others come out in sympathy
                    ListTag ls = t.getList("strikers", Tag.TAG_STRING);
                    List<UUID> on = strikers(t);
                    int more = 0;
                    for (VillageFolkEntity f : Civics.grown(id)) {
                        if (more >= 2 || on.contains(f.getUUID()) || f.stationTask() == AssistantEntity.StationTask.GUARD || f.stationTask() == AssistantEntity.StationTask.NONE) continue;
                        ls.add(StringTag.valueOf(f.getUUID() + "|" + f.stationTask().name() + "|" + f.displayNameCap()));
                        f.setJob(AssistantEntity.StationTask.NONE);
                        more++;
                    }
                    t.put("strikers", ls);
                }
                for (UUID u : strikers(t)) { VillageFolkEntity f = Civics.find(level, u); if (f != null) { DutyBook.say(level, f, DutyLines.Kind.STRIKE, id, ""); break; } }
            }
            case SICKNESS -> sayOne(level, id, DutyLines.Kind.SICK, "");
            case FEUD -> {
                VillageFolkEntity a = DutyBook.folk(level, t.getString("a")), b = DutyBook.folk(level, t.getString("b"));
                if (a != null && b != null) { a.life().feel(b.getUUID(), b.displayNameCap(), -8); b.life().feel(a.getUUID(), a.displayNameCap(), -8); }
            }
            case BANDITS -> { for (Villages.Village o : Villages.every()) if (!o.id().equals(id)) Ledger.relate(id, o.id(), -1); }
            default -> { }
        }
        DutyBook.changed();
    }

    /** What a trouble does each day it goes on. */
    static void daily(ServerLevel level, Villages.Village v, CompoundTag t, long day) {
        UUID id = v.id();
        switch (kind(t)) {
            case SICKNESS -> { if (!t.getBoolean("quarantine")) Health.spread(level, v, day, 3); }
            case STRIKE -> DutyBook.approval(level, id, -1, "the strike goes on");
            case HOUSING -> { if (!t.getBoolean("hall")) DutyBook.approval(level, id, -1, "folk sleeping rough"); }
            default -> { }
        }
    }

    static void sayOne(ServerLevel level, UUID village, DutyLines.Kind k, String what) {
        for (VillageFolkEntity f : Civics.grown(village)) if (!f.isSleeping()) { DutyBook.say(level, f, k, village, what); return; }
    }

    // ------------------------------------------------------------------ put right?

    static boolean solved(ServerLevel level, Villages.Village v, CompoundTag t) {
        UUID id = v.id();
        return switch (kind(t)) {
            case FAMINE -> DutyBook.food(level, id) >= Math.max(1, DutyBook.grown(id)) * 4;
            case STRIKE -> t.getBoolean("over");
            case SICKNESS -> ill(id).isEmpty();
            case CRIME -> (step(t, "constables") || step(t, "curfew") || step(t, "bounty"))
                && (convictedSince(id, t.getLong("start")) || Civics.day(level) - Math.max(t.getLong("acted"), lastCrime(id)) >= 3);
            case DEBT -> Ledger.coins(id) >= Math.max(20, Market.wageBill(id) * 4);
            case FEUD -> step(t, "meet");
            case FIRE -> { Disasters.Town d = Disasters.known(id); yield d == null || d.rebuilds.isEmpty(); }
            case BANDITS -> t.getInt("kills") >= KILLS;
            case HOUSING -> rough(id).isEmpty();
            case SCANDAL, BORDER -> t.getBoolean("over");
        };
    }

    static boolean convictedSince(UUID village, long day) {
        for (Crime.Case c : Crime.cases(village)) if (c.stage() == Crime.Stage.CONVICTED && c.closedDay >= day) return true;
        return false;
    }

    static long lastCrime(UUID village) {
        long last = -100;
        for (Crime.Case c : Crime.cases(village)) if (c.stage() != Crime.Stage.UNNOTICED) last = Math.max(last, c.day);
        return last;
    }

    /** Every few seconds: the steps the town's own state completes, and a trouble put right the moment it is. */
    static void tick(ServerLevel level, Villages.Village v) {
        UUID id = v.id();
        for (CompoundTag t : open(id)) {
            switch (kind(t)) {
                case FAMINE -> { if (solved(level, v, t)) done(t, "stores"); }
                case SICKNESS -> {
                    for (VillageFolkEntity f : Civics.grown(id)) if (f.stationTask() == AssistantEntity.StationTask.HEAL) { done(t, "healer"); break; }
                    if (solved(level, v, t)) done(t, "well");
                }
                case CRIME -> { if (solved(level, v, t)) done(t, "quiet"); }
                case DEBT -> { if (solved(level, v, t)) done(t, "black"); }
                case FIRE -> { if (solved(level, v, t)) done(t, "rebuilt"); }
                case BANDITS -> { if (solved(level, v, t)) done(t, "roads"); }
                case HOUSING -> { if (solved(level, v, t)) done(t, "housed"); }
                case STRIKE -> picket(level, id, t);
                default -> { }
            }
            if (solved(level, v, t)) resolve(level, v, t, true, "");
        }
    }

    /** The strikers stand about the hall. */
    static void picket(ServerLevel level, UUID village, CompoundTag t) {
        long tm = level.getDayTime() % 24000L;
        if (tm < 1000L || tm > 11000L) return;
        BlockPos hall = DutyBook.hall(village);
        int i = 0;
        for (UUID u : strikers(t)) {
            VillageFolkEntity f = Civics.find(level, u);
            if (f == null || f.isSleeping()) continue;
            if (f.blockPosition().distSqr(hall) > 8 * 8) f.getNavigation().moveTo(hall.getX() + 3.5 - i, hall.getY(), hall.getZ() + 4.5, 0.6);
            i++;
        }
    }

    /** Put right (or failed past its day): approval, influence, the folk's word, the record. */
    static void resolve(ServerLevel level, Villages.Village v, CompoundTag t, boolean ok, String how) {
        UUID id = v.id();
        if (!t.getString("state").isEmpty()) return;
        Kind k = kind(t);
        long day = Civics.day(level);
        t.putString("state", ok ? "solved" : "failed");
        t.putLong("end", day);
        DutyBook.book(id).putLong("lastEnd", day);
        if (!how.isEmpty()) t.putString("how", how);
        if (k == Kind.STRIKE) endStrike(level, t);
        boolean player = DutyBook.playerLed(id) && !t.getBoolean("ai");
        int appr;
        if (ok) {
            appr = 6 + (t.getInt("stage") == 0 ? 3 : t.getInt("stage") == 1 ? 1 : 0);
            if (player) {
                DutyBook.approval(level, id, appr, "handled the " + k.words + " well");
                DutyBook.influence(level, id, 3);
                MayorDuty.solvedOne(id);
                MayorDuty.didSomething(level, id, 2);
            }
            sayOne(level, id, DutyLines.Kind.TROUBLE_SOLVED, "the " + k.words);
        } else {
            appr = -6 - t.getInt("stage");
            switch (k) {
                case FAMINE -> DutyBook.feelAll(id, -3);
                case SCANDAL -> {
                    UUID p = PlayerLeader.leaderId(id);
                    if (p != null) Influence.scandal(level, id, p, 8);
                    appr -= 4;
                }
                case BORDER -> { UUID n = Docket.uuidOr(t.getString("n"), null); if (n != null) Ledger.relate(id, n, -10); }
                case FEUD -> {
                    VillageFolkEntity a = DutyBook.folk(level, t.getString("a")), b = DutyBook.folk(level, t.getString("b"));
                    if (a != null && b != null) { a.life().feel(b.getUUID(), b.displayNameCap(), -15); b.life().feel(a.getUUID(), a.displayNameCap(), -15); }
                }
                default -> { }
            }
            if (player) {
                DutyBook.approval(level, id, appr, "let the " + k.words + " run");
                MayorDuty.neglect(level, id, 2, "let the " + k.words + " run");
            }
            sayOne(level, id, DutyLines.Kind.TROUBLE_FAILED, "the " + k.words);
        }
        String by = player ? DutyBook.styled(id) : t.getBoolean("ai") ? DutyBook.styled(id) : "the steward";
        String line = (ok ? "the " + k.words + " was put right" : "the " + k.words + " was let run, and did its damage") + (how.isEmpty() ? "" : ": " + how);
        DutyBook.record(level, id, MayorDesk.capital(t.getString("what")), line, player ? appr : 0, by, null);
        Villages.tell(id, day, line);
        if (player) {
            DutyBook.tell(level, id, MayorDesk.capital(line) + (ok ? ". Approval +" + appr + "." : ". Approval " + appr + "."), ok ? ChatFormatting.GREEN : ChatFormatting.RED);
            DutyBook.away(level, id, line);
        }
        ListTag a = all(id);
        int shut = 0;
        for (int i = a.size() - 1; i >= 0; i--) if (!a.getCompound(i).getString("state").isEmpty() && ++shut > 6) a.remove(i);
        DutyBook.changed();
    }

    // ------------------------------------------------------------------ the leader's actions

    /** The buttons for one trouble, as the desk shows them. */
    public static List<Act> acts(ServerLevel level, @Nullable ServerPlayer p, UUID village, CompoundTag t) {
        List<Act> out = new ArrayList<>();
        int coins = Ledger.coins(village);
        boolean hall = p != null && Hustings.atTheBoard(village, p);
        boolean book = Identity.known(village) != null;
        switch (kind(t)) {
            case FAMINE -> {
                int forSale = TownImports.forSale(level, Villages.get(village), Items.BREAD, 8) + TownImports.forSale(level, Villages.get(village), Items.WHEAT, 9);
                out.add(new Act("buy", "Buy food", "Up to forty meals from other towns' stores, paid from the treasury (" + forSale + " for sale).", coins >= 6 && forSale > 0,
                    forSale <= 0 ? "Nobody has food to sell" : "The treasury can't pay"));
                out.add(new Act("ration", "Ration by decree", "Short commons and the feasts off: the stores last two days longer. The folk won't thank you.", !step(t, "ration"), "Done"));
                out.add(new Act("fields", "Hands to the fields", "Two hands from other trades to the farms, and every spare one called to the harvest.", !step(t, "fields"), "Done"));
            }
            case STRIKE -> {
                VillageFolkEntity lead = spokes(level, t);
                boolean near = p != null && lead != null && p.distanceToSqr(lead) < 8 * 8;
                if (!step(t, "hear")) out.add(new Act("hear", "Hear them", "Walk up to " + (lead == null ? "their spokesperson" : lead.displayNameCap())
                    + " and hear the demand (or ask them in talk what they want).", near, "Walk up to " + (lead == null ? "the strikers" : lead.displayNameCap()) + " first"));
                else {
                    int demand = t.getInt("demand");
                    out.add(new Act("meet", "Meet the demand", "Wages to " + demand + " in the hundred. They're back tomorrow; the treasury feels it every payday.", true, ""));
                    out.add(new Act("halfway", "Compromise", "Wages to " + (demand - 5) + " and two coins each from the treasury now. They may take it.", coins >= strikers(t).size() * 2,
                        "The treasury can't pay two each"));
                    out.add(new Act("face", "Face them down", "Not a coin more. Under a firm hand, or with the town behind you, they go back sour; otherwise they dig in.", true, ""));
                }
            }
            case SICKNESS -> {
                out.add(new Act("quarantine", "Quarantine", "The sick houses kept to themselves: the cold spreads a quarter as fast. The lively chafe.", !t.getBoolean("quarantine"), "Done"));
                out.add(new Act("healer", "Appoint a healer", "A caring hand from the trades to tend the sick.", !step(t, "healer"), "There's a healer at work"));
                out.add(new Act("herbs", "Remedies for the sick", "Honey, berries or a potion for every bed, out of the stores or bought in.", true, ""));
            }
            case CRIME -> {
                out.add(new Act("constables", "Two more constables", "Two hands from the busiest trades to the watch.", !step(t, "constables"), "Done"));
                out.add(new Act("curfew", "A curfew", "Indoors after dark, by law (a democracy's council votes it). A fifth less crime; the worldly chafe.",
                    book && !step(t, "curfew") && p != null, !book ? "The town has no law-book yet" : "Done"));
                out.add(new Act("bounty", "A bounty (10c)", "Ten coins from the treasury, held for whoever brings the next culprit to a conviction.", coins >= 10 && !step(t, "bounty"),
                    step(t, "bounty") ? "Posted" : "The treasury can't pay"));
            }
            case DEBT -> {
                out.add(new Act("cut", "Cut spending", "Wages down ten in the hundred, and the budget to nothing for the week. Hard on everyone.", !step(t, "cut"), "Done"));
                out.add(new Act("tithe", "Raise the tithe", "Four in the hundred more on what each folk holds. Coin comes in; goodwill goes out.", !step(t, "tithe"), "Done"));
                Villages.Village n = lender(village);
                int sum = loan(village);
                out.add(new Act("loan", "Borrow " + sum + "c", n == null ? "Nobody has coin to lend." : sum + " coins from " + Villages.name(n.id()) + ", paid back at "
                    + (sum * 6 / 5 / LOAN_DAYS + 1) + " a day (a fifth over, in all).", n != null && !step(t, "loan"), n == null ? "Nobody can lend" : "Borrowed already"));
            }
            case FEUD -> {
                for (String side : new String[]{ "A", "B" }) {
                    VillageFolkEntity f = DutyBook.folk(level, t.getString(side.toLowerCase(Locale.ROOT)));
                    boolean near = p != null && f != null && p.distanceToSqr(f) < 8 * 8;
                    if (!step(t, "hear" + side)) out.add(new Act("hear" + side, "Hear " + t.getString(side.toLowerCase(Locale.ROOT) + "n"), "Walk up and hear their side (or ask them in talk).",
                        near, "Walk up to " + t.getString(side.toLowerCase(Locale.ROOT) + "n") + " first"));
                }
                boolean both = step(t, "hearA") && step(t, "hearB");
                out.add(new Act("apology", "Terms: an apology", "Both say sorry at the hall. A truce, warmly meant.", both && hall, both ? "At the hall" : "Hear both sides first"));
                out.add(new Act("pay", "Terms: compensation", t.getString("an") + " pays " + t.getString("bn") + " four coins from their purse. Settles it, firmly.", both && hall,
                    both ? "At the hall" : "Hear both sides first"));
                out.add(new Act("apart", "Terms: keep apart", "Each keeps to its side. It stops; it doesn't heal.", both && hall, both ? "At the hall" : "Hear both sides first"));
            }
            case FIRE -> {
                out.add(new Act("buy", "Buy the makings", "Planks and logs from other towns' stores, paid from the treasury.", coins >= 8, "The treasury can't pay"));
                out.add(new Act("works", "Call a works day", "Every spare hand to the burnt houses: what the stores pay for goes back today.", true, ""));
            }
            case BANDITS -> {
                out.add(new Act("militia", "Raise a militia", "Two hands to the watch, and two coins each from the treasury to the four who'll go out.", coins >= 8 && !step(t, "militia"),
                    step(t, "militia") ? "Raised" : "The treasury can't pay"));
                Villages.Village n = DutyBook.neighbour(Villages.get(village));
                out.add(new Act("hire", "Hire guards (15c)", n == null ? "No neighbour to hire from." : "Fifteen coins to " + Villages.name(n.id()) + " for its guards to ride the road: three of the six.",
                    n != null && coins >= 15 && !step(t, "hire"), step(t, "hire") ? "Hired" : "Nobody to hire, or the treasury can't pay"));
            }
            case HOUSING -> {
                String house = houseWanted(village);
                out.add(new Act("build", "A house first", house == null ? "The builders have no house drawn just now." : MayorDesk.capital(Villages.spoken(house))
                    + " to the head of the builders' list.", house != null && !step(t, "build"), step(t, "build") ? "On the list" : "Nothing to build"));
                out.add(new Act("beds", "Buy beds", "Two beds from other towns, into the stores, for the houses to make up.", coins >= 10, "The treasury can't pay"));
                out.add(new Act("hall", "Open the hall's floor", "Somewhere dry to sleep while it's sorted: stops the rough-sleeping grumble.", !t.getBoolean("hall"), "Open"));
                out.add(new Act("borders", "Close the borders", "No newcomers till there's room (the law-book).", book && !step(t, "borders") && p != null, !book ? "No law-book yet" : "Closed"));
            }
            case SCANDAL -> {
                VillageFolkEntity aide = DutyBook.folk(level, t.getString("a"));
                if (!step(t, "evidence")) out.add(new Act("evidence", "Read the books", "At the hall, the accounts line by line.", hall, "Walk to the hall first"));
                else if (!step(t, "confront")) out.add(new Act("confront", "Confront " + t.getString("an"), "Walk up and ask them to explain themselves (or ask in talk).",
                    p != null && aide != null && p.distanceToSqr(aide) < 8 * 8, "Walk up to " + t.getString("an") + " first"));
                else {
                    out.add(new Act("dismiss", "Dismiss and recover", "Out of their post; what they took back from their purse. Clean, and seen to be.", true, ""));
                    out.add(new Act("quiet", "Repay quietly", "They pay it back and keep their post. If it gets out, it'll be worse.", true, ""));
                    out.add(new Act("stand", "Stand by it", "Loyalty. The town will call it something else.", true, ""));
                }
            }
            case BORDER -> {
                Villages.Village n = Villages.get(Docket.uuidOr(t.getString("n"), village));
                out.add(new Act("envoy", "Send an envoy (10c)", "Ten coins in gifts to " + (n == null ? "them" : Villages.name(n.id())) + "'s treasury: they'll talk.", coins >= 10 && !step(t, "envoy"),
                    step(t, "envoy") ? "Sent" : "The treasury can't pay"));
                BlockPos mid = n == null ? null : new BlockPos((n.centre().getX() + Villages.get(village).centre().getX()) / 2, 64,
                    (n.centre().getZ() + Villages.get(village).centre().getZ()) / 2);
                boolean there = p != null && mid != null && Math.abs(p.getX() - mid.getX()) < 32 && Math.abs(p.getZ() - mid.getZ()) < 32;
                if (!step(t, "walk")) out.add(new Act("walk", "Walk the line", "Go out to the line between the towns" + (mid == null ? "" : " (about " + mid.getX() + ", " + mid.getZ() + ")")
                    + " and see the ground for yourself.", there, "Go out to the line first"));
                boolean ready = step(t, "envoy") || step(t, "walk");
                out.add(new Act("agree", "Agree the line", "Fixed where it stands, both towns' word on it.", ready, "Send an envoy or walk the line first"));
                out.add(new Act("concede", "Concede the strip", "Peace, at a price the town won't like.", ready, "Send an envoy or walk the line first"));
                out.add(new Act("firm", "Stand firm", "Not a yard. They'll take it badly.", ready, "Send an envoy or walk the line first"));
            }
        }
        return out;
    }

    @Nullable
    static VillageFolkEntity spokes(ServerLevel level, CompoundTag t) {
        for (UUID u : strikers(t)) { VillageFolkEntity f = Civics.find(level, u); if (f != null) return f; }
        return null;
    }

    @Nullable
    static Villages.Village lender(UUID village) {
        Villages.Village best = null;
        for (Villages.Village o : Villages.every()) {
            if (o.id().equals(village) || Ledger.coins(o.id()) < loan(village) * 3) continue;
            if (best == null || Ledger.coins(o.id()) > Ledger.coins(best.id())) best = o;
        }
        return best;
    }

    @Nullable
    static String houseWanted(UUID village) {
        for (String w : Villages.projectsWanted(village)) if (w.contains("house") || w.contains("cottage") || w.contains("shelter") || w.contains("flats")) return w;
        return null;
    }

    /** The leader acts on a trouble (the desk's button, or talk). What is said. */
    public static String act(ServerLevel level, @Nullable ServerPlayer p, Villages.Village v, int id, String key) {
        UUID village = v.id();
        CompoundTag t = byId(village, id);
        if (t == null) return "!That's settled already.";
        Act a = null;
        for (Act x : acts(level, p, village, t)) if (x.key().equals(key)) a = x;
        if (a == null) return "!Not now.";
        if (!a.ok()) return "!" + a.why() + ".";
        String said = doAct(level, p, v, t, key);
        if (!said.startsWith("!")) {
            t.putLong("acted", Civics.day(level));
            TownMind.ruling(level, village, kind(t), key);                    // [mayormind] how the town's mind takes the ruling
            MayorDuty.didSomething(level, village, 1);
            DutyBook.record(level, village, MayorDesk.capital(kind(t).words) + ": " + a.label(), said, 0, p == null ? DutyBook.styled(village) : DutyBook.styled(village), null);
            if (solved(level, v, t)) resolve(level, v, t, true, a.label().toLowerCase(Locale.ROOT));
        }
        DutyBook.changed();
        return said;
    }

    static String doAct(ServerLevel level, @Nullable ServerPlayer p, Villages.Village v, CompoundTag t, String key) {
        UUID id = v.id();
        long day = Civics.day(level);
        String name = DutyBook.styled(id);
        switch (kind(t)) {
            case FAMINE -> {
                switch (key) {
                    case "buy" -> {
                        TownImports.Bought b = TownImports.buy(level, v, Items.BREAD, 8, 6, 5, true);
                        TownImports.Bought w = b.lots() >= 3 ? TownImports.Bought.NONE : TownImports.buy(level, v, Items.WHEAT, 9, 3, 3, true);
                        if (b.lots() + w.lots() == 0) return "!Nobody has food to sell just now.";
                        done(t, "buy");
                        return "Bought " + (b.items() > 0 ? b.items() + " bread" : "") + (w.items() > 0 ? (b.items() > 0 ? " and " : "") + w.items() + " wheat" : "")
                            + " for " + (b.coins() + w.coins()) + " coins, into the stores.";
                    }
                    case "ration" -> {
                        t.putLong("due", t.getLong("due") + 2);
                        if (Orders.possible(id, Orders.Order.LARDER)) Orders.give(id, Orders.Order.LARDER, day, name);
                        DutyBook.approval(level, id, -2, "rationing");
                        for (VillageFolkEntity f : Civics.grown(id)) if (Values.top(f) == Values.Value.LEISURE) DutyBook.feel(level, id, f.getUUID(), -3);
                        Market.assemblyNews(id, "Short commons by order of " + name + ": half a loaf, and no feast this week.");
                        done(t, "ration");
                        return "Rationed: short commons and no feasts. The stores stretch two days further (till day " + t.getLong("due") + ").";
                    }
                    default -> {
                        int moved = 0;
                        for (VillageFolkEntity f : Civics.grown(id)) {
                            if (moved >= 2) break;
                            AssistantEntity.StationTask tk = f.stationTask();
                            if (tk == AssistantEntity.StationTask.FARM || tk == AssistantEntity.StationTask.GUARD || tk == AssistantEntity.StationTask.FISH
                                || tk == AssistantEntity.StationTask.HEAL || tk == AssistantEntity.StationTask.RANCH) continue;
                            f.setJob(AssistantEntity.StationTask.FARM);
                            moved++;
                        }
                        if (Orders.possible(id, Orders.Order.LARDER)) Orders.give(id, Orders.Order.LARDER, day, name);
                        done(t, "fields");
                        return moved + " more hands to the fields, and every spare one called to the harvest.";
                    }
                }
            }
            case STRIKE -> {
                VillageFolkEntity lead = spokes(level, t);
                int demand = t.getInt("demand");
                switch (key) {
                    case "hear" -> {
                        done(t, "hear");
                        if (lead != null) {
                            lead.getLookControl().setLookAt(p, 30.0F, 30.0F);
                            CivicCues.folkSays(lead, "We want " + demand + " in the hundred, and nobody laid off for asking. That's all. It's not much.");
                        }
                        return "You heard them: " + demand + " in the hundred, no one punished.";
                    }
                    case "meet" -> {
                        setWages(level, id, p, demand);
                        IndustryWages.settle(level, v, t.getString("trade"));          // [mayormind] the striking trade back to its going rate
                        for (UUID u : strikers(t)) DutyBook.feel(level, id, u, 6);
                        done(t, "offer");
                        done(t, "back");
                        endStrike(level, t);
                        if (lead != null) DutyBook.say(level, lead, DutyLines.Kind.REPLY_GOOD, id, "");
                        return "You met the demand: wages are " + demand + " in the hundred. Tools up tomorrow.";
                    }
                    case "halfway" -> {
                        int keen = 0;
                        for (UUID u : strikers(t)) { VillageFolkEntity f = Civics.find(level, u); UUID me = PlayerLeader.leaderId(id); if (f != null && me != null) keen += f.persona().affinity(me); }
                        boolean takes = PlayerLeader.approval(id) >= 45 || keen >= 0 || t.getInt("stage") >= 1;
                        done(t, "offer");
                        if (!takes) {
                            t.putInt("demand", Math.max(PlayerLeader.wageRate(id), demand - 2));
                            return "!They talked it over and said no: not enough, not yet. Their spokesperson asks " + t.getInt("demand") + ".";
                        }
                        setWages(level, id, p, demand - 5);
                        IndustryWages.settle(level, v, t.getString("trade"));          // [mayormind]
                        for (UUID u : strikers(t)) { VillageFolkEntity f = Civics.find(level, u); if (f != null && Ledger.coins(id) >= 2) { Ledger.takeCoins(id, 2); f.earn(2); } DutyBook.feel(level, id, u, 2); }
                        done(t, "back");
                        endStrike(level, t);
                        return "They took the compromise: " + (demand - 5) + " in the hundred and two coins each. Back at work.";
                    }
                    default -> {
                        Government.Form form = Government.of(id);
                        boolean firm = form == Government.Form.LORD || form == Government.Form.JUNTA || form == Government.Form.PLANNED || PlayerLeader.approval(id) >= 60;
                        done(t, "offer");
                        if (!firm || t.getBoolean("faced")) {
                            t.putBoolean("faced", true);
                            escalate(level, v, t);
                            return "!They dug in. The strike goes on, and others are talking of joining.";
                        }
                        for (UUID u : strikers(t)) DutyBook.feel(level, id, u, -6);
                        DutyBook.approval(level, id, -3, "faced the strikers down");
                        done(t, "back");
                        endStrike(level, t);
                        return "You faced them down. They're back at work, and they won't forget it.";
                    }
                }
            }
            case SICKNESS -> {
                switch (key) {
                    case "quarantine" -> {
                        t.putBoolean("quarantine", true);
                        for (VillageFolkEntity f : Civics.grown(id)) if (Values.top(f) == Values.Value.LEISURE) DutyBook.feel(level, id, f.getUUID(), -2);
                        done(t, "quarantine");
                        Market.assemblyNews(id, "The sick houses are kept apart by order of " + name + ". Leave the soup on the step.");
                        return "Quarantine: the sick houses keep to themselves. The cold spreads a quarter as fast.";
                    }
                    case "healer" -> {
                        VillageFolkEntity pick = null;
                        for (VillageFolkEntity f : Civics.grown(id)) {
                            AssistantEntity.StationTask tk = f.stationTask();
                            if (f.health().ill() || tk == AssistantEntity.StationTask.GUARD || tk == AssistantEntity.StationTask.FARM) continue;
                            if (pick == null || f.life().has(Social.Trait.GENEROUS)) pick = f;
                        }
                        if (pick == null) return "!Nobody well enough and free to take it on.";
                        pick.setJob(AssistantEntity.StationTask.HEAL);
                        done(t, "healer");
                        return pick.displayNameCap() + " is the town's healer now.";
                    }
                    default -> {
                        int dosed = 0, bought = 0;
                        for (VillageFolkEntity f : ill(id)) {
                            boolean got = TownWork.take(level, v, Health::isRemedy, 1);
                            if (!got && TownImports.buy(level, v, Items.HONEY_BOTTLE, 1, 2, 1, true).lots() > 0) { bought++; got = TownWork.take(level, v, Health::isRemedy, 1); }
                            if (!got && TownImports.buy(level, v, Items.SWEET_BERRIES, 4, 1, 1, true).lots() > 0) { bought++; got = TownWork.take(level, v, Health::isRemedy, 1); }
                            if (!got) continue;
                            Health.State s = f.health();
                            s.cold -= Health.REMEDY;
                            if (s.cold <= 0) { s.cold = 0; Health.recovered(level, f, s, day); }
                            dosed++;
                        }
                        if (dosed == 0) return "!There's nothing in the stores to give them, and nothing to be bought.";
                        if (ill(id).isEmpty() || dosed >= 1) done(t, "herbs");
                        return "Remedies for " + dosed + (dosed == 1 ? " bed" : " beds") + (bought > 0 ? " (" + bought + " bought in)" : "") + ".";
                    }
                }
            }
            case CRIME -> {
                switch (key) {
                    case "constables" -> {
                        int n = Docket.toWatch(level, id, 2);
                        Crime.deterred(id, day, "more constables on the streets");
                        done(t, "constables");
                        return n + " more on the watch.";
                    }
                    case "curfew" -> {
                        String r = MayorDesk.law(level, p, LawBook.Law.CURFEW, 1);
                        if (LawBook.value(id, LawBook.Law.CURFEW) != 1) return "!" + r;
                        done(t, "curfew");
                        return r;
                    }
                    default -> {
                        Ledger.takeCoins(id, 10);
                        t.putInt("bounty", 10);
                        done(t, "bounty");
                        Market.assemblyNews(id, "A bounty of ten coins for the next thief brought to book, by order of " + name + ".");
                        return "Ten coins held as a bounty for the next conviction.";
                    }
                }
            }
            case DEBT -> {
                switch (key) {
                    case "cut" -> {
                        setWages(level, id, p, Math.max(PlayerLeader.WAGES_LEAST, PlayerLeader.wageRate(id) - 10));
                        int[] svc = Appropriations.votedAll(id);                // [glue5] the services are the budget now: a fifth off each
                        for (int i = 0; i < svc.length; i++) svc[i] = svc[i] * 4 / 5;
                        Appropriations.enact(id, svc, DutyBook.leaderName(id), Civics.day(level));
                        DutyBook.approval(level, id, -2, "spending cut");
                        done(t, "cut");
                        return "Spending cut: wages to " + PlayerLeader.wageRate(id) + " in the hundred, the services a fifth down.";
                    }
                    case "tithe" -> {
                        int to = Math.min(PlayerLeader.TITHE_MOST, PlayerLeader.titheRate(id) + 4);
                        if (p != null) MayorDesk.tithe(level, p, to);
                        else Ledger.note(id, "civic.tithe", Integer.toString(to));
                        done(t, "tithe");
                        return "The tithe goes up to " + PlayerLeader.titheRate(id) + " in the hundred.";
                    }
                    default -> {
                        Villages.Village n = lender(id);
                        if (n == null) return "!Nobody can lend.";
                        int sum = loan(id);
                        Ledger.takeCoins(n.id(), sum);
                        Ledger.addCoins(id, sum);
                        DutyBook.book(id).putString("loan", n.id() + "|" + sum * 6 / 5 + "|" + (sum * 6 / 5 / LOAN_DAYS + 1));
                        done(t, "loan");
                        return "Borrowed " + sum + " coins from " + Villages.name(n.id()) + ": " + (sum * 6 / 5 / LOAN_DAYS + 1) + " a day back, " + sum * 6 / 5 + " in all.";
                    }
                }
            }
            case FEUD -> {
                VillageFolkEntity a = DutyBook.folk(level, t.getString("a")), b = DutyBook.folk(level, t.getString("b"));
                String an = t.getString("an"), bn = t.getString("bn");
                switch (key) {
                    case "hearA", "hearB" -> {
                        VillageFolkEntity f = key.equals("hearA") ? a : b;
                        done(t, key);
                        if (f != null) {
                            if (p != null) f.getLookControl().setLookAt(p, 30.0F, 30.0F);
                            CivicCues.folkSays(f, FolkTalk.pick(level.getRandom(), "It started over a hedge. It's not about the hedge any more.",
                                "They know what they did. Ask them about the well.", "I'll shake hands when they say sorry first.",
                                "My grandmother didn't speak to theirs. I'm keeping it up.", "I don't want a fight. I want them to stop.",
                                "Ask anyone. Ask the cat."));
                            DutyBook.feel(level, id, f.getUUID(), 2);
                        }
                        return "You heard " + (key.equals("hearA") ? an : bn) + "'s side.";
                    }
                    default -> {
                        int warm = key.equals("apology") ? 15 : key.equals("pay") ? 20 : 5;
                        if (key.equals("pay") && a != null && b != null) { int k = Math.min(4, a.purse()); if (k > 0 && a.spend(k)) b.earn(k); }
                        if (a != null && b != null) { a.life().feel(b.getUUID(), bn, warm); b.life().feel(a.getUUID(), an, warm); }
                        if (a != null && b != null) {
                            a.getNavigation().moveTo(p.getX() + 1.5, p.getY(), p.getZ() + 1.5, 0.7);
                            b.getNavigation().moveTo(p.getX() - 1.5, p.getY(), p.getZ() + 1.5, 0.7);
                        }
                        DutyBook.feel(level, id, t.getString("a").isEmpty() ? null : UUID.fromString(t.getString("a")), key.equals("pay") ? -2 : 3);
                        DutyBook.feel(level, id, t.getString("b").isEmpty() ? null : UUID.fromString(t.getString("b")), 3);
                        done(t, "meet");
                        return "At the hall, " + an + " and " + bn + " agreed terms: " + (key.equals("apology") ? "an apology each way" : key.equals("pay") ? an
                            + " pays four coins" : "each keeps to its side") + ".";
                    }
                }
            }
            case FIRE -> {
                if (key.equals("buy")) {
                    TownImports.Bought pl = TownImports.buyAny(level, v, net.minecraft.tags.ItemTags.PLANKS, 16, 4, 2, true);
                    TownImports.Bought lg = TownImports.buyAny(level, v, net.minecraft.tags.ItemTags.LOGS, 8, 4, 1, true);
                    done(t, "buy");
                    return "Bought " + pl.items() + " planks and " + lg.items() + " logs for " + (pl.coins() + lg.coins()) + " coins, into the stores.";
                }
                Disasters.Town d = Disasters.known(id);
                int put = 0;
                if (d != null) for (int i = 0; i < 20 && !d.rebuilds.isEmpty(); i++) { int k = Rebuilding.work(level, v, d, 16); if (k == 0) break; put += k; }
                if (Orders.possible(id, Orders.Order.TIMBER)) Orders.give(id, Orders.Order.TIMBER, day, name);
                done(t, "works");
                return "A works day: " + put + " burnt blocks put back" + (d != null && !d.rebuilds.isEmpty() && !d.rebuilds.get(0).waits.isEmpty()
                    ? "; the rest wait on " + d.rebuilds.get(0).waits : "") + ".";
            }
            case BANDITS -> {
                if (key.equals("militia")) {
                    int n = Docket.toWatch(level, id, 2);
                    int paid = 0;
                    for (VillageFolkEntity f : Civics.grown(id)) if (f.stationTask() == AssistantEntity.StationTask.GUARD && paid < 4 && Ledger.coins(id) >= 2) { Ledger.takeCoins(id, 2); f.earn(2); paid++; }
                    if (Orders.possible(id, Orders.Order.WATCH)) Orders.give(id, Orders.Order.WATCH, day, name);
                    done(t, "militia");
                    return "A militia raised: " + n + " more on the watch, " + paid + " paid to ride the roads.";
                }
                Villages.Village n = DutyBook.neighbour(v);
                if (n == null) return "!Nobody to hire from.";
                Ledger.takeCoins(id, 15);
                Ledger.addCoins(n.id(), 15);
                t.putInt("kills", t.getInt("kills") + 3);
                done(t, "hire");
                return "Hired " + Villages.name(n.id()) + "'s guards for the road (fifteen coins): they put down three.";
            }
            case HOUSING -> {
                switch (key) {
                    case "build" -> {
                        String h = houseWanted(id);
                        if (h == null) return "!The builders have no house drawn.";
                        Villages.request(id, h);
                        done(t, "build");
                        return MayorDesk.capital(Villages.spoken(h)) + " goes to the head of the builders' list.";
                    }
                    case "beds" -> {
                        TownImports.Bought b = TownImports.buyAny(level, v, net.minecraft.tags.ItemTags.BEDS, 1, 5, 2, true);
                        if (b.lots() == 0) b = TownImports.buyAny(level, v, net.minecraft.tags.ItemTags.WOOL, 3, 2, 2, true);
                        if (b.lots() == 0) return "!Nobody has beds or wool to sell.";
                        done(t, "beds");
                        return "Bought " + b.items() + " " + (b.items() > 0 ? "beds' worth" : "") + " for " + b.coins() + " coins, into the stores.";
                    }
                    case "hall" -> {
                        t.putBoolean("hall", true);
                        done(t, "hall");
                        return "The hall's floor is open for the night: blankets, a fire, no complaints (some complaints).";
                    }
                    default -> {
                        String r = MayorDesk.law(level, p, LawBook.Law.BORDERS, 1);
                        if (LawBook.value(id, LawBook.Law.BORDERS) != 1) return "!" + r;
                        done(t, "borders");
                        return r;
                    }
                }
            }
            case SCANDAL -> {
                VillageFolkEntity aide = DutyBook.folk(level, t.getString("a"));
                int sum = t.getInt("sum");
                switch (key) {
                    case "evidence" -> {
                        done(t, "evidence");
                        return "The books, line by line: " + sum + " coins went out with nothing to show for them, and " + t.getString("an") + "'s mark on every slip.";
                    }
                    case "confront" -> {
                        done(t, "confront");
                        if (aide != null) CivicCues.folkSays(aide, FolkTalk.pick(level.getRandom(), "It was a loan. To myself. I meant to put it back.",
                            "Everybody does it. Well. I do it.", "I can explain. Not well, but I can.", "It's a misunderstanding. A large one.",
                            "I had expenses. Personal ones.", "You weren't supposed to look there."));
                        return "You confronted " + t.getString("an") + ". It didn't deny it convincingly.";
                    }
                    case "dismiss" -> {
                        int back = aide == null ? 0 : Math.min(sum, aide.purse());
                        if (aide != null && back > 0 && aide.spend(back)) Ledger.addCoins(id, back);
                        if (aide != null) {
                            for (CivicPosts.Post po : CivicPosts.Post.values()) CivicPosts.revoke(level, id, po, aide.getUUID(), "dismissed for theft by " + name);
                            String st = Ledger.note(id, "civic.steward");
                            if (st != null && st.startsWith(aide.getUUID().toString())) Ledger.note(id, "civic.steward", "");
                            aide.persona().remember(day, "I was dismissed for my hand in the till", -6);
                        }
                        done(t, "decide");
                        t.putBoolean("over", true);
                        DutyBook.approval(level, id, 2, "dismissed a thieving aide");
                        return "Dismissed, and " + back + " of the " + sum + " coins recovered from their purse.";
                    }
                    case "quiet" -> {
                        int back = aide == null ? 0 : Math.min(sum, aide.purse());
                        if (aide != null && back > 0 && aide.spend(back)) Ledger.addCoins(id, back);
                        done(t, "decide");
                        t.putBoolean("over", true);
                        if (Math.floorMod(t.getInt("id") * 7 + (int) day, 3) == 0) {
                            DutyBook.book(id).putLong("leak", day + 2);
                        }
                        return "Repaid quietly (" + back + " coins), and nothing said. Let's hope it stays that way.";
                    }
                    default -> {
                        done(t, "decide");
                        t.putBoolean("over", true);
                        DutyBook.approval(level, id, -6, "stood by a thieving aide");
                        UUID me = PlayerLeader.leaderId(id);
                        if (me != null) Influence.scandal(level, id, me, 6);
                        return "You stood by " + t.getString("an") + ". The town has noticed.";
                    }
                }
            }
            case BORDER -> {
                UUID n = Docket.uuidOr(t.getString("n"), null);
                if (n == null) return "!No neighbour.";
                switch (key) {
                    case "envoy" -> {
                        Ledger.takeCoins(id, 10);
                        Ledger.addCoins(n, 10);
                        Ledger.relate(id, n, 12);
                        done(t, "envoy");
                        return "An envoy went to " + Villages.name(n) + " with ten coins of gifts. They'll talk.";
                    }
                    case "walk" -> {
                        done(t, "walk");
                        return "You walked the line. It's a ditch and three stones. Men have died for less; they needn't now.";
                    }
                    case "agree" -> {
                        Borders.lineAgreed(id, n, day);
                        Ledger.relate(id, n, 8);
                        DutyBook.approval(level, id, 2, "agreed the border");
                        done(t, "settle");
                        t.putBoolean("over", true);
                        return "The line agreed with " + Villages.name(n) + ", where it stands.";
                    }
                    case "concede" -> {
                        Borders.lineAgreed(id, n, day);
                        Ledger.relate(id, n, 15);
                        DutyBook.approval(level, id, -3, "conceded the strip");
                        done(t, "settle");
                        t.putBoolean("over", true);
                        return "Conceded. " + Villages.name(n) + " is pleased; the town less so.";
                    }
                    default -> {
                        Ledger.relate(id, n, -15);
                        for (VillageFolkEntity f : Civics.grown(id)) if (Values.top(f) == Values.Value.SAFETY || Values.top(f) == Values.Value.TRADITION) DutyBook.feel(level, id, f.getUUID(), 2);
                        done(t, "settle");
                        t.putBoolean("over", true);
                        return "You stood firm. " + Villages.name(n) + " has gone very quiet" + (Ledger.relation(id, n) < -40 ? ", in the way that comes before trouble." : ".");
                    }
                }
            }
        }
        return "";
    }

    static void setWages(ServerLevel level, UUID village, @Nullable ServerPlayer p, int to) {
        if (p != null && PlayerLeader.leads(village, p.getUUID())) MayorDesk.wages(level, p, to);
        else Ledger.note(village, "civic.wages", Integer.toString(Math.max(PlayerLeader.WAGES_LEAST, Math.min(PlayerLeader.WAGES_MOST, to))));
    }

    /** A loan's two coins a day back; a scandal kept quiet that gets out. */
    static void repay(ServerLevel level, Villages.Village v, long day) {
        UUID id = v.id();
        String loan = DutyBook.book(id).getString("loan");
        if (!loan.isEmpty()) {
            String[] q = loan.split("\\|");
            UUID to = Docket.uuidOr(q[0], null);
            int left = Integer.parseInt(q[1]), each = q.length > 2 ? Integer.parseInt(q[2]) : 2;
            if (to != null && left > 0) {
                int k = Math.min(each, left);
                if (Ledger.coins(id) >= k) { Ledger.takeCoins(id, k); Ledger.addCoins(to, k); left -= k; }
                else Ledger.relate(id, to, -2);
            }
            if (left <= 0 || to == null) DutyBook.book(id).remove("loan");
            else DutyBook.book(id).putString("loan", to + "|" + left + "|" + each);
        }
        long leak = DutyBook.book(id).getLong("leak");
        if (leak > 0 && day >= leak) {
            DutyBook.book(id).remove("leak");
            DutyBook.approval(level, id, -10, "the hushed-up theft came out");
            UUID me = PlayerLeader.leaderId(id);
            if (me != null) Influence.scandal(level, id, me, 8);
            DutyBook.record(level, id, "The quiet repayment came out", "a scandal after all", -10, "the gossips", null);
        }
        DutyBook.changed();
    }

    /** A monster put down near the town (MayorDuty.onDeath): a bandit trouble's count. */
    static void killed(UUID village) {
        CompoundTag t = of(village, Kind.BANDITS);
        if (t == null) return;
        t.putInt("kills", t.getInt("kills") + 1);
        DutyBook.changed();
    }

    /** A curfew conviction pays the bounty (from the tick): to the guard who solved it, or back to the treasury. */
    static void bounty(ServerLevel level, UUID village, CompoundTag t) {
        int b = t.getInt("bounty");
        if (b <= 0) return;
        for (Crime.Case c : Crime.cases(village)) {
            if (c.stage() != Crime.Stage.CONVICTED || c.closedDay < t.getLong("start")) continue;
            VillageFolkEntity g = c.investigator() == null ? null : Civics.find(level, c.investigator());
            if (g != null) g.earn(b);
            else Ledger.addCoins(village, b);
            t.putInt("bounty", 0);
            return;
        }
    }

    /** Is the cold kept to the sick houses (Health.spread)? */
    public static boolean quarantined(UUID village) {
        CompoundTag t = of(village, Kind.SICKNESS);
        return t != null && t.getBoolean("quarantine");
    }

    /** Is the hall's floor open to rough sleepers? */
    public static boolean hallOpen(UUID village) {
        CompoundTag t = of(village, Kind.HOUSING);
        return t != null && t.getBoolean("hall");
    }

    // ------------------------------------------------------------------ a town the folk lead

    /** The folk's own leader settles it, its own way, a day after it began; the board says how. */
    static void ai(ServerLevel level, Villages.Village v, CompoundTag t, long day) {
        UUID id = v.id();
        if (day - t.getLong("start") < 1) return;
        String how;
        switch (kind(t)) {
            case FAMINE -> {
                TownImports.Bought b = TownImports.buy(level, v, Items.BREAD, 8, 6, 5, true);
                if (Orders.possible(id, Orders.Order.LARDER)) Orders.give(id, Orders.Order.LARDER, day, DutyBook.styled(id));
                how = "the " + DutyBook.title(id) + " bought " + b.items() + " bread and called the town to the fields";
            }
            case STRIKE -> {
                for (UUID u : strikers(t)) { VillageFolkEntity f = Civics.find(level, u); if (f != null && Ledger.coins(id) >= 2) { Ledger.takeCoins(id, 2); f.earn(2); } }
                endStrike(level, t);
                how = "the " + DutyBook.title(id) + " paid the strikers two coins each, and they went back";
            }
            case SICKNESS -> {
                int n = 0;
                for (VillageFolkEntity f : ill(id)) if (TownWork.take(level, v, Health::isRemedy, 1)) { f.health().cold = Math.max(1, f.health().cold - Health.REMEDY); n++; }
                t.putBoolean("quarantine", true);
                how = "the " + DutyBook.title(id) + " kept the sick houses apart and gave out " + n + " remedies";
                if (!ill(id).isEmpty() && day - t.getLong("start") < 3) { DutyBook.changed(); return; }
            }
            case CRIME -> {
                if (Docket.guards(id) * 6 < DutyBook.grown(id)) Docket.toWatch(level, id, 1);
                Crime.deterred(id, day, "the leader doubled the night watch");
                how = "the " + DutyBook.title(id) + " doubled the night watch";
            }
            case DEBT -> {
                Villages.Village n = lender(id);
                int sum = loan(id);
                if (!DutyBook.book(id).getString("loan").isEmpty()) n = null;     // one loan at a time
                if (n != null) { Ledger.takeCoins(n.id(), sum); Ledger.addCoins(id, sum); DutyBook.book(id).putString("loan", n.id() + "|" + sum * 6 / 5 + "|" + (sum * 6 / 5 / LOAN_DAYS + 1)); }
                how = n == null ? "the " + DutyBook.title(id) + " tightened every belt in town" : "the " + DutyBook.title(id) + " borrowed from " + Villages.name(n.id());
            }
            case FEUD -> {
                VillageFolkEntity a = DutyBook.folk(level, t.getString("a")), b = DutyBook.folk(level, t.getString("b"));
                if (a != null && b != null) { a.life().feel(b.getUUID(), b.displayNameCap(), 12); b.life().feel(a.getUUID(), a.displayNameCap(), 12); }
                how = "the " + DutyBook.title(id) + " sat " + t.getString("an") + " and " + t.getString("bn") + " down together";
            }
            case FIRE -> {
                TownImports.buyAny(level, v, net.minecraft.tags.ItemTags.PLANKS, 16, 4, 2, true);
                how = "the " + DutyBook.title(id) + " bought in planks for the rebuilding";
                Disasters.Town d = Disasters.known(id);
                if (d != null && !d.rebuilds.isEmpty() && day - t.getLong("start") < 3) { DutyBook.changed(); return; }
            }
            case BANDITS -> { if (Docket.guards(id) * 6 < DutyBook.grown(id)) Docket.toWatch(level, id, 1); t.putInt("kills", KILLS); how = "the " + DutyBook.title(id) + " sent the watch out along the roads"; }
            case HOUSING -> {
                String h = houseWanted(id);
                if (h != null) Villages.request(id, h);
                how = "the " + DutyBook.title(id) + " put " + (h == null ? "more houses" : Villages.spoken(h)) + " first on the builders' list";
            }
            case SCANDAL -> {
                VillageFolkEntity aide = DutyBook.folk(level, t.getString("a"));
                if (aide != null) {
                    int back = Math.min(t.getInt("sum"), aide.purse());
                    if (back > 0 && aide.spend(back)) Ledger.addCoins(id, back);
                    for (CivicPosts.Post po : CivicPosts.Post.values()) CivicPosts.revoke(level, id, po, aide.getUUID(), "dismissed for theft");
                }
                how = "the " + DutyBook.title(id) + " dismissed " + t.getString("an") + " and got the coin back";
            }
            case BORDER -> {
                UUID n = Docket.uuidOr(t.getString("n"), null);
                if (n != null) { Borders.lineAgreed(id, n, day); Ledger.relate(id, n, 6); }
                how = "the elders of both towns agreed the line";
            }
            default -> how = "it blew over";
        }
        DutyBook.changed();
        resolve(level, v, t, true, how);
    }

    // ------------------------------------------------------------------ the board

    /** Lines for the board: the troubles on, and the last one settled. */
    static List<String> board(UUID village, long day) {
        List<String> out = new ArrayList<>();
        for (CompoundTag t : open(village)) out.add("RB|Trouble: " + t.getString("what") + " (" + progress(t) + "; till day " + t.getLong("due") + ").");
        List<CompoundTag> shut = closed(village);
        if (!shut.isEmpty()) {
            CompoundTag t = shut.get(shut.size() - 1);
            if (day - t.getLong("end") <= 2) out.add((t.getString("state").equals("solved") ? "RG|" : "RB|") + MayorDesk.capital(kind(t).words) + " "
                + (t.getString("state").equals("solved") ? "settled" : "let run") + (t.getString("how").isEmpty() ? "." : ": " + t.getString("how") + "."));
        }
        return out;
    }

    // ------------------------------------------------------------------ tests

    public static boolean triggerForTests(ServerLevel level, Villages.Village v, Kind k) {
        return trigger(level, v, k, Civics.day(level), true);
    }

    public static boolean scandalForTests(ServerLevel level, Villages.Village v, VillageFolkEntity aide, int sum) {
        return scandal(level, v, aide, sum);
    }

    /** Tests: a monster counted as put down near the town. */
    public static void killedForTests(UUID village) {
        killed(village);
    }

    /** Tests: the state of the first trouble of this kind, open or closed: "open 2 of 4 steps stage 1", "solved", "failed", or "none". */
    public static String stateForTests(UUID village, Kind k) {
        CompoundTag o = of(village, k);
        if (o != null) return "open " + progress(o) + " stage " + o.getInt("stage");
        String last = "none";
        for (CompoundTag c : closed(village)) if (kind(c) == k) last = c.getString("state");
        return last;
    }

    public static int idForTests(UUID village, Kind k) {
        CompoundTag o = of(village, k);
        return o == null ? -1 : o.getInt("id");
    }

    /** Tests: a trouble's deadline moved (to see it fail). */
    public static void dueForTests(UUID village, Kind k, long due) {
        CompoundTag o = of(village, k);
        if (o != null) o.putLong("due", due);
    }

    public static void escalateForTests(ServerLevel level, Villages.Village v, Kind k) {
        CompoundTag o = of(v.id(), k);
        if (o != null) escalate(level, v, o);
    }

    public static ItemStack iconForTests(Kind k) {
        return new ItemStack(k.icon);
    }
}
