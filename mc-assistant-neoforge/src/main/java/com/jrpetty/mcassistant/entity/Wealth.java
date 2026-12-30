package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.entity.AssistantEntity.StationTask;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TieredItem;
import net.minecraft.world.item.Tiers;

import java.util.UUID;

/**
 * What a folk is worth, and what it is paid.
 *
 * <p>Every working folk is paid each morning out of the village's treasury (Market). The
 * wage is what its job is worth (JobWorth): the town's pay level — what the place is, a hamlet
 * the unit, a village half as much again, a town twice, a city two and a half times and a
 * capital three, at what its treasury can afford — times the job's value to the town, how hard
 * it is to fill, how hard it is and the skill it takes, and times the folk's own hand at it. It
 * is never under a living wage (two meals and the rent) and never over five times the lowest.
 * On top: one for the elder, and up to two for a good day's work, counted from what it actually
 * did since it was last paid. A tenth of it is the village's tax, and stays in the treasury (the
 * poor pay none). The coin comes from the village's own trade (market days, traders, gold minted
 * into coin, the tax, the tithe, the rent): none of it out of thin air.
 *
 * <p>What it is worth is its net worth ([pack36] sheet): its purse; its share of what its household has put by toward a
 * house and of a house it owns; its own things, carried and kept at home (the town's working stock in its pack is not its);
 * the comforts of home; its savings at the bank and the savings club; its stakes in the town's firms (a listed firm's at
 * the bourse's last price, the rest at what a buyer would give) and the land of a homestead it owns; what it is owed; less
 * its debts (its share of the house's mortgage, and every bill, fine, tab and IOU on the ledger). That makes it poor, getting by,
 * comfortable, well off or wealthy — and it shows: the patched coat, the belt, the collar
 * and buttons, the gold chain (client/FolkRenderer), and a home with a rug, a lantern,
 * flowers or a bookshelf in it, bought and carried home with its own savings.
 */
public final class Wealth {

    private Wealth() {}

    public enum Tier {
        POOR("poor", 0), GETTING_BY("getting by", 0), COMFORTABLE("comfortable", 2), WELL_OFF("well off", 4), WEALTHY("wealthy", 7);

        public final String label;
        /** How many comforts a home of this standing runs to. */
        public final int comforts;

        Tier(String label, int comforts) {
            this.label = label;
            this.comforts = comforts;
        }
    }

    /** The bonus for what it did since it was last paid: two for a hard day, one for a fair one. */
    public static int bonus(VillageFolkEntity f) {
        int done = f.deedsTotal() - f.paidDeeds();
        return done >= 40 ? 2 : done >= 12 ? 1 : 0;
    }

    /**
     * What the place is, for its wages, in tenths: a hamlet pays the trades' rates (10), a village
     * half as much again (15), a town twice (20), a city two and a half times (25), a capital
     * three times (30). A bigger place has more to sell and more to buy with.
     */
    public static int standing(@javax.annotation.Nullable java.util.UUID village) {
        if (village == null) return 10;
        return switch (Villages.rank(village)) {
            case HAMLET -> 10;
            case VILLAGE -> 15;
            case TOWN -> 20;
            case CITY -> 25;
            case CAPITAL -> 30;
        };
    }

    /** "half as much again", "twice"... the standing in words. */
    public static String standingWords(int tenths) {
        return switch (tenths) {
            case 10 -> "the trades' own rates";
            case 15 -> "half as much again as a hamlet";
            case 20 -> "twice a hamlet's rates";
            case 25 -> "two and a half times a hamlet's rates";
            default -> (tenths / 10) + " times a hamlet's rates";
        };
    }

    /**
     * [econ-wages] A trade's posted day's wage in this village today: a journeyman's (level five), by what the job
     * is worth here (JobWorth), before its own hand, office and a good day. A field hand's is what the rents are
     * reckoned by (Homes).
     */
    public static int tradeWage(StationTask t, @javax.annotation.Nullable java.util.UUID village) {
        return JobWorth.rate(t, village);
    }

    /** Today's wage: what its work earns, and a Haggler's twentieth more on top (FolkSkills). */
    public static int wage(VillageFolkEntity f) {
        if (f.isBaby() || f.stationTask() == StationTask.NONE) return 0;
        int w = earned(f);
        w += tradeWage(f.stationTask(), f.ownerId()) * WarFooting.dangerPay(f) / 100;   // [war-prep] danger money on a war footing (WarFooting)
        w = Ethos.wage(f, w);                                     // [identity] drawn together (egalitarian, a commune) or spread by rank
        return w + FolkSkills.haggled(f, w)
            + Perks.wageExtra(f, w);                         // [perks] a Standing Army's guard pay, Private Larders' twentieth
    }

    /**
     * Today's wage before any haggling: what its job is worth here with its own hand at it (JobWorth), the
     * teacher's mornings at the school, the elder's coin and a good day's work.
     */
    static int earned(VillageFolkEntity f) {
        int w = JobWorth.payOf(f).total();                     // [econ-wages] pay by worth
        // Anything paid on top of the job's worth (a guard's danger money in wartime, say) goes in here.
        return w;
    }

    /** How today's wage is made up: "6 as a miner (2.00 pay level × ... = 5.71), +1 as the elder, +2 for a hard day's work". */
    public static String breakdown(VillageFolkEntity f) {
        if (f.isBaby() || f.stationTask() == StationTask.NONE) return "no trade, no wage";
        JobWorth.Pay pay = JobWorth.payOf(f);
        StringBuilder sb = new StringBuilder(JobWorth.figures(f));
        if (pay.elder() > 0) sb.append(", +").append(pay.elder()).append(" as the elder");
        if (pay.teaching() > 0) sb.append(", +").append(pay.teaching()).append(" for teaching the school");
        if (pay.office() > 0) sb.append(Offices.words(f, JobWorth.dayUnit(f)));          // [roles-a] its offices' allowance
        int b = pay.deeds();
        if (b > 0) sb.append(", +").append(b).append(b == 2 ? " for a hard day's work" : " for a fair day's work");
        int haggled = FolkSkills.haggled(f, earned(f));
        if (haggled > 0) sb.append(", +").append(haggled).append(" haggled (their knack)");
        int ways = Perks.wageExtra(f, earned(f));                                          // [perks]
        if (ways > 0) sb.append(", +").append(ways).append(" by the town's ways");
        return sb.toString();
    }

    /** The working folk of a village, best paid first (then the most earned in all). */
    public static java.util.List<VillageFolkEntity> byWage(java.util.UUID village) {
        java.util.List<VillageFolkEntity> out = new java.util.ArrayList<>();
        for (AssistantEntity a : Villages.folkOf(village)) {
            if (a instanceof VillageFolkEntity f && !f.isBaby() && f.stationTask() != StationTask.NONE) out.add(f);
        }
        java.util.Map<VillageFolkEntity, Integer> w = new java.util.HashMap<>();
        for (VillageFolkEntity f : out) w.put(f, wage(f));
        out.sort((a, b) -> w.get(b).equals(w.get(a)) ? Integer.compare(b.earnedInAll(), a.earnedInAll()) : Integer.compare(w.get(b), w.get(a)));
        return out;
    }

    /** "Bramble the smith 9, Rook the miner 6, Fen the guard 6" — the best paid, for the board. */
    public static String bestPaid(java.util.UUID village, int n) {
        java.util.List<String> out = new java.util.ArrayList<>();
        for (VillageFolkEntity f : byWage(village)) {
            if (out.size() >= n) break;
            out.add(f.displayNameCap() + " the " + f.stationTask().title.toLowerCase(java.util.Locale.ROOT) + " " + wage(f));
        }
        return String.join(", ", out);
    }

    /**
     * The village's wages, on a page (the journal's Wages page, /village wages): what every job is
     * worth here and why (JobWorth), the living wage and the top of the scale, the day's bill against
     * what comes in, then everybody who works, best paid first, with what its wage is made of, what
     * it has earned in all and what it is worth; then the richest.
     */
    public static String wagesPage(net.minecraft.server.level.ServerLevel level, Villages.Village v) {
        java.util.UUID id = v.id();
        StringBuilder sb = new StringBuilder();
        sb.append("Pay in ").append(Villages.rank(id).label).append(".\n");
        for (String line : JobWorth.pageLines(level, id)) sb.append(line).append("\n");      // [econ-wages] every job's worth
        sb.append("On top: one for the elder, up to two for a hard day's work, and a Haggler's twentieth.\n");
        sb.append("A tenth of every wage stays in the treasury as the village's tax (the odd part of a coin carried to the next payday), "
            + "while the treasury holds less than a week's wages; the poor pay none"
            + (Market.taxing(id) ? "" : ". The treasury holds a week's wages now: no tax is taken") + ".\n");
        int bill = Market.wageBill(id), coins = com.jrpetty.mcassistant.village.Ledger.coins(id);
        int purses = 0;
        for (AssistantEntity a : Villages.folkOf(id)) if (a instanceof VillageFolkEntity f) purses += f.purse();
        sb.append("Treasury: ").append(coins).append(" coins; ").append(purses).append(" in the folk's purses; the day's wages come to ")
            .append(bill).append(".\n");
        int share = Market.lastShare(id);
        if (share >= 0 && share < 100) sb.append("Short of coin: the last wages were paid at ").append(share).append(" in the hundred.\n");
        sb.append("\n");
        java.util.List<VillageFolkEntity> ranked = byWage(id);
        sb.append("Best paid: ").append(ranked.isEmpty() ? "nobody works here yet" : ranked.size() + " at work").append(".\n");
        int i = 0;
        for (VillageFolkEntity f : ranked) {
            if (++i > 40) { sb.append("... and ").append(ranked.size() - 40).append(" more.\n"); break; }
            sb.append(i).append(". ").append(f.displayNameCap()).append(", ").append(JobWorth.postOf(f).noun())
                .append(" L").append(f.veteranLevel()).append(" — ").append(wage(f)).append(" a day (").append(JobWorth.why(f, false))
                .append("); ").append(f.earnedInAll()).append(" earned in all, worth ").append(worth(f)).append(".\n");
        }
        java.util.List<VillageFolkEntity> rich = new java.util.ArrayList<>();
        for (AssistantEntity a : Villages.folkOf(id)) if (a instanceof VillageFolkEntity f && !f.isBaby()) rich.add(f);
        java.util.Map<VillageFolkEntity, Integer> worth = new java.util.HashMap<>();
        for (VillageFolkEntity f : rich) worth.put(f, worth(f));
        rich.sort((a, b) -> Integer.compare(worth.get(b), worth.get(a)));
        if (!rich.isEmpty()) {
            sb.append("\nRichest: ");
            java.util.List<String> top = new java.util.ArrayList<>();
            for (int k = 0; k < Math.min(5, rich.size()); k++) {
                top.add(rich.get(k).displayNameCap() + " (" + tier(worth.get(rich.get(k))).label + ", " + worth.get(rich.get(k)) + ")");
            }
            sb.append(String.join(", ", top)).append(".");
        }
        return sb.toString();
    }

    /**
     * What it carries of its own, at the market's prices (its tools by their metal): [pack36] the things in its pack that are
     * its own (bought, given, made: Homes.ownedBy; a keepsake), what it wears but the town's war-dress, what it holds if its
     * own, and its clothes. The town's working stock and rations in its pack are the town's, not its worth.
     */
    public static int belongings(VillageFolkEntity f) {
        double sum = 0;
        for (ItemStack s : f.getInventoryItems()) if (!s.isEmpty() && (Homes.ownedBy(s, f) || Homes.isKeepsake(s))) sum += value(s);
        for (net.minecraft.world.entity.EquipmentSlot slot : net.minecraft.world.entity.EquipmentSlot.values()) {
            ItemStack s = f.getItemBySlot(slot);
            if (s.isEmpty() || WarDress.dressed(s)) continue;
            boolean hand = slot == net.minecraft.world.entity.EquipmentSlot.MAINHAND || slot == net.minecraft.world.entity.EquipmentSlot.OFFHAND;
            if (hand && !Homes.ownedBy(s, f) && !Homes.isKeepsake(s)) continue;   // the day's tool in its hand is the town's
            sum += value(s);
        }
        sum += Fashion.wornWorth(f);                       // [fashion] the clothes on its back, its own
        return (int) Math.round(sum);
    }

    static double value(ItemStack s) {
        if (s.isEmpty()) return 0;
        if (s.getItem() instanceof TieredItem t) {
            double each = t.getTier() == Tiers.WOOD ? 0.5 : t.getTier() == Tiers.STONE ? 1 : t.getTier() == Tiers.IRON ? 4
                : t.getTier() == Tiers.GOLD ? 5 : t.getTier() == Tiers.DIAMOND ? 15 : t.getTier() == Tiers.NETHERITE ? 40 : 2;
            return each * s.getCount();
        }
        if (s.is(net.minecraft.world.item.Items.GOLD_INGOT)) return Market.COINS_PER_GOLD * s.getCount();
        if (s.is(net.minecraft.world.item.Items.DIAMOND)) return 12.0 * s.getCount();
        if (s.is(net.minecraft.world.item.Items.EMERALD)) return 4.0 * s.getCount();
        if (s.is(net.minecraft.world.item.Items.IRON_INGOT)) return 1.5 * s.getCount();
        for (Market.Good g : Market.GOODS) {
            if (g.what().test(s)) return g.value() * s.getCount();
        }
        return Prices.of(s);
    }

    /** [pack36] The parts of its net worth, as the sheet holds them; the last, {@link #DEBTS}, is what it owes (taken off). */
    public static final String[] PARTS = { "Purse", "Put by for a house", "Their house", "Things they carry", "Kept at home", "Comforts",
        "Savings", "Business stakes", "Shares", "Land", "Owed to them", "Debts" };
    public static final int PURSE = 0, HOUSE_FUND = 1, HOUSE = 2, CARRIED = 3, AT_HOME = 4, COMFORTS = 5, SAVINGS = 6, BUSINESS = 7,
        SHARES = 8, LAND = 9, OWED_IN = 10, DEBTS = 11;

    /**
     * [pack36] Its balance sheet, in coin, a part each ({@link #PARTS}). Each thing counted once: a house its household owns
     * split among its grown folk (Homes.ownedShare), as what they put by toward one is and the mortgage on it is; a
     * spouse's things are the spouse's; a stake in a firm its own parts of it. A listed firm's stake is shares, at the
     * bourse's last price; an unlisted one's at what a buyer would give for the firm (Businesses.worth: stock, till, less
     * its loans, a month's profit); a homestead's land at its title's value, by the same parts. Rented counts nothing.
     */
    public static int[] sheet(VillageFolkEntity f) {
        int[] s = new int[PARTS.length];
        s[PURSE] = f.purse();
        if (f.isBaby()) return s;
        UUID village = f.ownerId(), me = f.getUUID();
        s[HOUSE_FUND] = Homes.savedShare(f);
        s[HOUSE] = Homes.ownedShare(f);
        s[CARRIED] = belongings(f);
        s[AT_HOME] = Possessions.homeWorth(f);
        s[COMFORTS] = f.comforts() * 3;
        int bank = Bank.balance(f);
        s[SAVINGS] = bank + (village == null ? 0 : FolkCredit.clubBalance(f));
        s[DEBTS] = Math.max(0, bank - Bank.worthOf(f));                  // its share of what is owed on its house
        if (village == null) return s;
        s[DEBTS] += Debts.total(village, me);                            // rates, rent behind, fines, a tab, an IOU
        if (f.level() instanceof net.minecraft.server.level.ServerLevel level) {
            long business = 0, shares = 0, land = 0;
            java.util.List<Business> listed = Bourse.listed(village);
            net.minecraft.nbt.CompoundTag titles = LandTitles.titles(village);
            for (Business b : Businesses.all(village)) {
                if (b.mirror()) continue;
                int parts = 0;
                for (Business.Stake st : b.owners) if (me.equals(st.who())) parts += st.parts();
                if (parts <= 0) continue;
                if (listed.contains(b)) shares += Bourse.last(level, village, b) * parts / Bourse.SHARE;
                else business += Businesses.worth(level, village, b) * parts / Business.WHOLE;
                net.minecraft.nbt.CompoundTag t = titles.getCompound("firm:" + b.id);
                if ("homestead".equals(t.getString("kind")) && "folk".equals(t.getString("holder"))) land += t.getLong("value") * parts / Business.WHOLE;
            }
            s[BUSINESS] = (int) (business / 100);                        // pennies to coin
            s[SHARES] = (int) (shares / 100);
            s[LAND] = (int) (land / 100);
        }
        s[OWED_IN] = owedTo(village, me);
        return s;
    }

    /** What others owe it on the town's ledger (Debts with it for creditor: an IOU, a loan between neighbours). */
    static int owedTo(UUID village, UUID me) {
        net.minecraft.nbt.CompoundTag book = Debts.book(village);
        int n = 0;
        for (String debtor : book.getAllKeys()) {
            if (!(book.get(debtor) instanceof net.minecraft.nbt.CompoundTag person)) continue;
            for (net.minecraft.nbt.Tag e : person.getList("l", net.minecraft.nbt.Tag.TAG_COMPOUND)) {
                net.minecraft.nbt.CompoundTag d = (net.minecraft.nbt.CompoundTag) e;
                if (d.hasUUID("cid") && me.equals(d.getUUID("cid"))) n += Math.max(0, d.getInt("owed"));
            }
        }
        return n;
    }

    /** What the sheet comes to: everything it has, less what it owes. */
    public static int total(int[] sheet) {
        int n = 0;
        for (int i = 0; i < sheet.length; i++) n += i == DEBTS ? -sheet[i] : sheet[i];
        return n;
    }

    /** Its net worth, in coin: everything it has (sheet), less what it owes. */
    public static int worth(VillageFolkEntity f) {
        return total(sheet(f));
    }

    /** The worth that makes a folk wealthy (and its RICH dream come true: Dreams). */
    public static final int WEALTHY_WORTH = 250;

    public static Tier tier(int worth) {
        return worth >= WEALTHY_WORTH ? Tier.WEALTHY : worth >= 90 ? Tier.WELL_OFF : worth >= 30 ? Tier.COMFORTABLE
            : worth >= 8 ? Tier.GETTING_BY : Tier.POOR;
    }

    public static Tier tier(VillageFolkEntity f) {
        // [eras] Where there is no coin, or the stores are held in common, a folk is as well off as its share of them.
        return f.isBaby() ? Tier.GETTING_BY : tier(worth(f) + EconomyEra.fairShare(f.ownerId()));
    }

    private static final java.util.Map<java.util.UUID, long[]> LATELY = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * [lag102] Its tier for the things that ask it over and over (its spirits, its clothes): its whole sheet made up every ten
     * seconds, or as soon as the coin in its purse changes. For a town of three hundred the sheets were a thirtieth of the server.
     */
    public static Tier tierLately(VillageFolkEntity f) {
        if (f.isBaby()) return Tier.GETTING_BY;
        long now = f.level().getGameTime(), purse = f.purse();
        long[] had = LATELY.get(f.getUUID());
        if (had != null && had[1] == purse && now >= had[0] && now - had[0] < 200L) return Tier.values()[(int) had[2]];
        Tier t = tier(f);
        LATELY.put(f.getUUID(), new long[]{ now, purse, t.ordinal() });
        return t;
    }

    /** Its card line: "Comfortable — 42 coins saved, things worth 18, 2 comforts at home. Paid 3 a day." */
    public static String line(VillageFolkEntity f) {
        if (f.isBaby()) return "A child: their family keeps them.";
        int[] sh = sheet(f);
        int w = total(sh);
        Tier t = tier(w);
        int wage = wage(f);
        int house = sh[HOUSE_FUND];
        int owned = sh[HOUSE];
        int ledger = f.ownerId() == null ? 0 : Debts.total(f.ownerId(), f.getUUID());
        return capital(t.label) + " — worth " + w + " coins: " + f.purse() + " loose" + (house > 0 ? ", " + house + " put by toward the house" : "")
            + (owned > 0 ? ", " + owned + " in the house it owns" : "")
            + Bank.worthWords(f)
            + ", things worth " + sh[CARRIED] + (sh[AT_HOME] > 0 ? " carried and " + sh[AT_HOME] + " kept at home" : "")
            + (f.comforts() > 0 ? ", " + f.comforts() + (f.comforts() == 1 ? " comfort" : " comforts") + " at home" : "")
            + (sh[BUSINESS] > 0 ? ", " + sh[BUSINESS] + " in their business" : "")              // [pack36] the rest of the sheet
            + (sh[SHARES] > 0 ? ", " + sh[SHARES] + " in shares" : "")
            + (sh[LAND] > 0 ? ", " + sh[LAND] + " in land" : "")
            + (sh[OWED_IN] > 0 ? ", " + sh[OWED_IN] + " owed to it" : "")
            + (ledger > 0 ? "; it owes " + ledger + " besides" : "")
            // What the wage is and why is its card's Wage line (JobWorth.cardLine); here, only the sum.
            + ". " + (wage > 0 ? "Paid " + wage + (wage == 1 ? " coin" : " coins") + " a day; "
                + f.earnedInAll() + " earned in all." : "No wage yet: no trade.");
    }

    /** "Who earns the most round here?" — the best paid, as a folk would put it. */
    public static String whoEarns(VillageFolkEntity f) {
        java.util.UUID id = f.ownerId();
        if (id == null) return "I couldn't tell you. I'm not from round here.";
        java.util.List<VillageFolkEntity> ranked = byWage(id);
        if (ranked.isEmpty()) return "Nobody's on a wage yet. We're only just starting out.";
        VillageFolkEntity top = ranked.get(0);
        String trade = JobWorth.postOf(top).noun();
        // [econ-wages] Why the best paid is paid what it is, as the town's pay scale has it (JobWorth.why).
        String first = top == f ? "Me, as it happens — " + wage(f) + " a day as " + JobMarket.a(trade) + ": " + JobWorth.why(f, true)
                + ". I've earned it, mind."
            : top.displayNameCap() + ", the " + trade + ": " + wage(top) + " a day. "
              + capital(JobWorth.why(top, false)) + (top.isElder() ? ", and the elder's coin on top." : ".");
        String place = Villages.rank(id).label;
        String scale = " In " + place + " like this a field hand gets " + tradeWage(StationTask.FARM, id) + ", a miner "
            + tradeWage(StationTask.MINE, id) + " and a smith " + tradeWage(StationTask.SMITH, id) + ".";
        int rank = ranked.indexOf(f);
        String me = top == f || rank < 0 ? "" : " Me, I'm on " + wage(f) + ".";
        return first + scale + me + " It's all on the journal's wages page, if you want the lot.";
    }

    /** "How are you doing for money?" — in its own words. */
    public static String talk(VillageFolkEntity f) {
        return talk(f, "");
    }

    public static String talk(VillageFolkEntity f, String asked) {
        if (f.isBaby()) return "Money? I've got a shiny button. Does that count?";
        String q = " " + asked.toLowerCase(java.util.Locale.ROOT) + " ";
        if (q.contains("who earn") || q.contains("best paid") || q.contains("highest paid") || q.contains("paid the most")
                || q.contains("earns the most") || q.contains("earns most") || q.contains("richest") || q.contains("most money")) {
            return whoEarns(f);
        }
        int w = worth(f);
        Tier t = tier(w);
        StationTask job = f.stationTask();
        String place = f.ownerId() == null ? "here" : "in " + Villages.rank(f.ownerId()).label;
        int paid = wage(f);
        // [econ-wages] What it is paid, and why: the job's worth here and its own hand at it (JobWorth.why).
        String pay = job == StationTask.NONE ? "I've no trade yet, so no wage."
            : "As " + JobMarket.a(JobWorth.postOf(f).noun()) + " " + place + " I get " + paid + (paid == 1 ? " coin" : " coins")
              + " a day from the treasury: " + JobWorth.why(f, true)
              + (!Market.taxing(f.ownerId()) ? "" : t == Tier.POOR ? ". No tax while I've next to nothing" : ". Less a tenth for the village's tax")
              + (f.earnedInAll() > 0 ? " — " + f.earnedInAll() + " all told since I started" : "") + ".";
        String how = switch (t) {
            case POOR -> "Truth is, I'm poor. " + f.purse() + (f.purse() == 1 ? " coin" : " coins") + " to my name.";
            case GETTING_BY -> "I get by. " + f.purse() + " coins put away.";
            case COMFORTABLE -> "Comfortable, thank you. " + f.purse() + " coins saved, and a few nice things at home.";
            case WELL_OFF -> "I've done well for myself: " + f.purse() + " coins saved and a home I'm proud of.";
            case WEALTHY -> "I'm one of the wealthiest in the village — " + w + " coins, all told. Hard work, mostly.";
        };
        int[] house = Homes.savingFor(f);
        String next = house != null ? " Every coin I can spare goes toward buying the house: " + house[0] + " of " + house[1] + " put by."
            : t == Tier.WEALTHY ? "" : " Next I'm saving for " + (f.comforts() < t.comforts ? "something nice for my home." : "a rainy day.");
        return pay + " " + how + next;
    }

    private static String capital(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }
}
