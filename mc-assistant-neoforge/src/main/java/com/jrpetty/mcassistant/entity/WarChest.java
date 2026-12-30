package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.Guard;
import com.jrpetty.mcassistant.McAssistantMod;
import com.jrpetty.mcassistant.village.BattleModel;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * [warcommand] What an army costs, paid as it goes: the war chest, the soldiers' pay, their bread, their kit, and the hands
 * the town loses to the levy.
 *
 * <p><b>Pay.</b> Every soldier in the field draws a day's field pay, on top of whatever its trade pays at home, by its rank:
 * a soldier the base (a third of a guard's day here, at least a coin), a sergeant three-quarters over, the standard-bearer
 * half over, the Captain three times, a medic a quarter over, a veteran a quarter more on top; sellswords hired to fight
 * alongside (on paper) three-quarters over and paid first, since they leave if they are not. An ally's guards are their own
 * town's to pay. The money comes out of the war chest (coin the council set aside for it, or the militia levy brought in),
 * then the treasury; if the town's leader pays its army out of its own purse, out of that. The pay goes into the soldier's
 * own purse where it can be handed over, else the paymaster holds it till the army is home.
 *
 * <p><b>Unpaid.</b> A day without pay knocks the army's spirit and every company's, and those owed grumble aloud; owed two
 * days, some of them slip off home in the night (the more days, the more go; a veteran or a sergeant last); owed four and
 * more with most of them unpaid, the army mutinies and marches itself home. Paid again, the grumbling stops.
 *
 * <p><b>Bread.</b> Two rations a head a day, out of what it carried from the stores (provision, at the muster, two days'
 * worth), else out of the stores at home while it is still there, else bought out of a neutral town's stores (never the
 * enemy's), else foraged off the enemy's own stores and fields once it stands in the enemy's country. Short of all of it,
 * it goes hungry: its spirit falls and the soldiers weaken, and a hungry column drags its feet.
 *
 * <p><b>The bill</b> ({@link #bill}): before the muster, what fielding so many would cost: the day's pay, the kit wanting
 * (swords, armour, shields, bows: out of the armoury where it is, else bought or ordered, at the price it would be paid),
 * the day's bread, and the work lost to the levy at home. The army raised to that size is equipped by the same plan
 * (Arming), so what the bill says is what is paid.
 *
 * <p><b>Size.</b> A town fields no more than four in ten of its grown folk, and no more than it can pay three days for
 * (its watch always: the watch is paid already); the leader may muster fewer (the muster's size). A big army is slower on
 * the road, a hungry one slower still.
 *
 * <p><b>After the war.</b> Every coin of it is written up with the war (wages, kit, bread, plunder: PastWars), the veterans
 * paid off (a bounty of two days' pay each) or kept on as a standing army at half pay a day while the peace lasts. Its
 * cost: a look at each campaign's armies once in five seconds, a day's reckoning once a day.
 */
@EventBusSubscriber(modid = McAssistantMod.MODID)
public final class WarChest {

    private WarChest() {}

    /** Rations a head a day. */
    public static final int RATIONS = 2;
    /** Days of bread an army carries out of the stores at the muster. */
    public static final int CARRY_DAYS = 2;
    /** [Arming] The pieces the last muster's levy went without. */
    public static int unarmed(UUID town) {
        return (int) WarBooks.num(Ledger.note(town, "war.unarmed"), 0);
    }

    /** Days owed before soldiers desert; before the army mutinies. */
    public static final int DESERT_DAYS = 2, MUTINY_DAYS = 4;
    /** Share of the grown folk a town can put in the field. */
    public static final double MOST_SHARE = 0.4;
    /** Days of pay a town must have in hand for every soldier past its watch. */
    public static final int PAY_DAYS = 3;

    public static final Predicate<ItemStack> FOOD = s -> s.has(DataComponents.FOOD);

    /** Tests: the day's reckoning left to the test (it calls {@link #payDay} itself). */
    @Nullable static Boolean autoForTests;

    public static void autoForTests(@Nullable Boolean on) {
        autoForTests = on;
    }

    public static void resetForTests() {
        autoForTests = null;
        deserterForTests = false;
        BILLS.clear();
    }

    // ------------------------------------------------------------------ the rates

    /** A soldier's day of field pay in this town: a third of a guard's posted day, at least a coin. */
    public static int base(UUID town) {
        return Math.max(1, Wealth.tradeWage(AssistantEntity.StationTask.GUARD, town) / 3);
    }

    /** A rank's pay, in hundredths of the base. */
    public static int rankShare(Armies.Rank r, BattleModel.Role role) {
        if (role == BattleModel.Role.MEDIC) return 125;
        return switch (r) {
            case CAPTAIN -> 300;
            case SERGEANT -> 175;
            case BEARER -> 150;
            default -> 100;
        };
    }

    /** A sellsword's share of the base: they cost more, and are paid first. */
    public static final int MERC_SHARE = 175;

    /** This fighter's day of pay (an ally's guards are their own town's to pay; a captive is not paid). */
    public static int wage(Armies.Army a, Armies.Fighter f) {
        if (f.dead || f.order == Armies.Order.CAPTIVE || !f.town.equals(a.town)) return 0;
        int share = rankShare(f.rank, f.role) + (f.veteran ? 25 : 0);
        return Math.max(1, (int) Math.round(base(a.town) * share / 100.0));
    }

    /** The sellswords this army has on its books (fighting on paper alongside). */
    public static int mercs(UUID town) {
        return (int) WarBooks.num(Ledger.note(town, "war.mercs"), 0);
    }

    public static int mercWage(UUID town) {
        return Math.max(1, (int) Math.round(base(town) * MERC_SHARE / 100.0));
    }

    /** The army's day of pay: its own and its sellswords'. Those who fight on paper behind are paid as soldiers. */
    public static int dailyWages(Armies.Army a) {
        int n = 0;
        for (Armies.Fighter f : a.fighters) n += wage(a, f);
        n += a.behind * base(a.town);
        return n + mercs(a.town) * mercWage(a.town);
    }

    /** Mouths: everybody of it not taken, and the sellswords. */
    public static int mouths(Armies.Army a) {
        int n = a.behind + mercs(a.town);
        for (Armies.Fighter f : a.fighters) if (!f.dead && f.order != Armies.Order.CAPTIVE) n++;
        return n;
    }

    /** What a ration costs bought (a loaf at the going price and the seller's margin). */
    public static int rationPrice() {
        return Math.max(1, (int) Math.ceil(Prices.of(new ItemStack(net.minecraft.world.item.Items.BREAD)) * com.jrpetty.mcassistant.village.Worth.SELL));
    }

    // ------------------------------------------------------------------ the war chest

    /** Coin the council has set aside for the war (an earmark on the treasury, never more than it holds). */
    public static int chest(UUID town) {
        return (int) Math.max(0, Math.min(Ledger.coins(town), WarBooks.num(Ledger.note(town, "war.chest"), 0)));
    }

    static void setChest(UUID town, int n) {
        if (n <= 0) Ledger.forget(town, "war.chest");
        else Ledger.note(town, "war.chest", Integer.toString(n));
    }

    /** Set {@code coins} of the treasury aside for the war (it can be no more than the treasury holds). What is set aside now. */
    public static int fund(UUID town, int coins) {
        setChest(town, Math.max(0, Math.min(Ledger.coins(town), chest(town) + coins)));
        return chest(town);
    }

    /** The leader whose own purse pays the army (a player's private company), or null. */
    @Nullable
    public static UUID purse(UUID town) {
        return WarBooks.id(Ledger.note(town, "war.purse"));
    }

    public static void purse(UUID town, @Nullable UUID player) {
        if (player == null) Ledger.forget(town, "war.purse");
        else Ledger.note(town, "war.purse", player.toString());
    }

    /**
     * Up to {@code coins} for the war: out of the leader's purse if it pays its army itself, else the chest, else the
     * treasury (the elder makes up nothing: the war is the town's). How much came.
     */
    static int draw(ServerLevel level, UUID town, int coins) {
        if (coins <= 0) return 0;
        int got = 0;
        LAST_PURSE.put(town, 0);
        UUID who = purse(town);
        if (who != null && level.getServer().getPlayerList().getPlayer(who) instanceof ServerPlayer p) {
            int k = Math.min(coins, Market.coinsHeld(p));
            LAST_PURSE.put(town, Math.max(0, k));
            if (k > 0) {
                Market.payOut(p, k);
                Ledger.addCoins(town, k);                                         // through the paymaster's hands
                CoinCensus.playerIn(town, k, p, PlayerFinance.Cat.HANDS, "your company's pay");
                got += Ledger.takeCoins(town, k);
            }
        }
        if (got < coins) {
            int c = chest(town);
            int k = Ledger.takeCoins(town, coins - got);
            setChest(town, Math.max(0, c - k));
            got += k;
        }
        if (got > 0) Economy.spent(town, got);
        if (got > 0) week(town, "war.drawn", level.getDayTime() / 24000L, got, fromPurse(level, town, got));
        return got;
    }

    /** [glue5] Of a draw, the part the leader's own purse put up (it went through the treasury, but was never the town's). */
    private static int fromPurse(ServerLevel level, UUID town, int got) {
        return Math.min(got, LAST_PURSE.getOrDefault(town, 0));
    }

    private static final Map<UUID, Integer> LAST_PURSE = new java.util.concurrent.ConcurrentHashMap<>();

    /** [glue5] A rolling seven days kept in the town's notes, "day:all:purse;...": the war's draws on the treasury, by day. */
    static void week(UUID town, String key, long day, int all, int purse) {
        StringBuilder out = new StringBuilder();
        boolean put = false;
        String was = Ledger.note(town, key);
        if (was != null && !was.isEmpty()) {
            for (String e : was.split(";")) {
                String[] q = e.split(":");
                if (q.length < 3) continue;
                long d = WarBooks.num(q[0], -99);
                if (day - d >= 7) continue;
                long a = WarBooks.num(q[1], 0), b = WarBooks.num(q[2], 0);
                if (d == day) { a += all; b += purse; put = true; }
                if (out.length() > 0) out.append(';');
                out.append(d).append(':').append(a).append(':').append(b);
            }
        }
        if (!put) out.append(out.length() > 0 ? ";" : "").append(day).append(':').append(all).append(':').append(purse);
        Ledger.note(town, key, out.toString());
    }

    /** [glue5] What the war drew on the treasury the last seven days: {all, the part out of the leader's own purse}. */
    public static int[] drawnWeek(UUID town, long day) {
        int[] n = new int[2];
        String was = Ledger.note(town, "war.drawn");
        if (was == null || was.isEmpty()) return n;
        for (String e : was.split(";")) {
            String[] q = e.split(":");
            if (q.length < 3 || day - WarBooks.num(q[0], -99) >= 7) continue;
            n[0] += (int) WarBooks.num(q[1], 0);
            n[1] += (int) WarBooks.num(q[2], 0);
        }
        return n;
    }

    /** [glue5] What the militia levy brought in the last seven days. */
    public static int leviedWeek(UUID town, long day) {
        return drawnOf(town, "war.levied", day);
    }

    private static int drawnOf(UUID town, String key, long day) {
        int n = 0;
        String was = Ledger.note(town, key);
        if (was == null || was.isEmpty()) return 0;
        for (String e : was.split(";")) {
            String[] q = e.split(":");
            if (q.length >= 3 && day - WarBooks.num(q[0], -99) < 7) n += (int) WarBooks.num(q[1], 0);
        }
        return n;
    }

    /**
     * [glue5] The militia levy and the war chest as levers of the town's book of policies (PolicyBook): the Lab prices them,
     * the forecast carries the war's daily burn and the levy's yield (TownModel), the vote and the leaders' choice take them
     * up. The levy here is the war chest's daily one, apart from the council's weekly war tax (the "tax.levy" lever).
     */
    static void registerLevers() {
        PolicyBook.register(PolicyBook.lever("war.militia", "Militia levy (the war chest)", PolicyBook.Group.SECURITY, 0, 5, 1, 0)
            .does("Coin a head a day from every grown folk, into the treasury and set aside in the war chest, while the town is at war")
            .words(v -> v == 0 ? "none" : v + (v == 1 ? " coin" : " coins") + " a head a day at war").current(WarChest::levy).outcome("headTax")
            .model((k, v, n) -> k.militia = v)
            .paper((s, n, t) -> {
                int heads = 0;
                for (TownModel.Folk f : s.folk) if (!f.child && f.purse > 0) heads++;
                return new PolicyBook.Cost(0, s.atWar ? -(t - n) * heads * 7 : 0, s.atWar ? "from each of " + heads + " grown folk with a coin, a day, while the war lasts"
                    : "nothing while at peace");
            })
            .enact((level, v, val, by) -> levy(v.id(), val)));
        PolicyBook.register(PolicyBook.lever("war.chest", "The war chest", PolicyBook.Group.SECURITY, 0, 300, 10, 0)
            .does("Coin of the treasury set aside for the army's pay, its kit and its bread, drawn on before the rest")
            .words(v -> v == 0 ? "nothing set aside" : v + " coins set aside").current(v -> chest(v) / 10 * 10).outcome("treasury")
            .model((k, v, n) -> k.warChest = v)
            .paper((s, n, t) -> new PolicyBook.Cost(0, 0, "no coin spent: " + Math.max(0, t - n) + " more earmarked for the war; the burn is "
                + Math.round(s.warOutDay * 7) + " a week while an army is kept"))
            .enact((level, v, val, by) -> fund(v.id(), val - chest(v.id()))));
    }

    /** Coin spent on the war under this head ("wages", "kit", "rations", "mercs"), written with the war and the campaign's own tally. */
    static void spent(UUID town, @Nullable UUID enemy, String head, int coins) {
        if (coins <= 0) return;
        Ledger.note(town, "war.spent." + head, Long.toString(WarBooks.num(Ledger.note(town, "war.spent." + head), 0) + coins));
        if (enemy != null) PastWars.bump(town, enemy, head, coins);
    }

    public static int spentOn(UUID town, String head) {
        return (int) WarBooks.num(Ledger.note(town, "war.spent." + head), 0);
    }

    /** The militia levy: coin a head a day out of every grown folk's purse into the war chest, while the town is at war. */
    public static int levy(UUID town) {
        return (int) WarBooks.num(Ledger.note(town, "war.levy"), 0);
    }

    public static void levy(UUID town, int perHead) {
        int n = Math.max(0, Math.min(5, perHead));
        if (n == 0) Ledger.forget(town, "war.levy");
        else Ledger.note(town, "war.levy", Integer.toString(n));
    }

    /** [policy] The levy's day, for the treasury's books and the policy lab: what it would bring in, a head at a time. */
    public static int levyYield(UUID town) {
        int per = levy(town), n = 0;
        if (per <= 0) return 0;
        for (AssistantEntity a : Villages.folkOf(town)) if (a instanceof VillageFolkEntity f && !f.isBaby()) n += Math.min(per, f.purse());
        return n;
    }

    /** The day's levy taken (at war only): into the treasury and the chest. What came in. */
    static int takeLevy(UUID town, long day) {
        int per = levy(town);
        if (per <= 0 || Wars.enemies(town).isEmpty()) return 0;
        int n = 0;
        for (AssistantEntity a : Villages.folkOf(town)) {
            if (!(a instanceof VillageFolkEntity f) || f.isBaby() || f.isShowcase()) continue;
            int k = Math.min(per, f.purse());
            if (k > 0 && f.spend(k)) n += k;
        }
        if (n > 0) {
            Ledger.addCoins(town, n);
            Economy.tax(town, n);
            fund(town, n);
            week(town, "war.levied", day, n, 0);                               // [glue5] for the treasury's accounts
            Villages.tell(town, day, "the militia levy brought " + n + " coin into the war chest");
        }
        return n;
    }

    /** [policy] The war's lines for the town's books: the chest, the levy, the day's burn. */
    public static List<String> treasuryLines(UUID town) {
        List<String> out = new ArrayList<>();
        int chest = chest(town), levy = levy(town);
        if (chest > 0) out.add("War chest: " + chest + "c set aside.");
        if (levy > 0) out.add("Militia levy: " + levy + "c a head a day, about " + levyYield(town) + "c.");
        Campaigns.Campaign c = Campaigns.ofTown(town);
        Armies.Army a = c == null ? null : c.armies[c.a.equals(town) ? 0 : 1];
        if (a != null) out.add("The army in the field: " + dailyWages(a) + "c a day in pay.");
        int standing = standing(town);
        if (standing > 0) out.add("Standing army: " + standing + " kept on at " + standingUpkeep(town) + "c a day.");
        return out;
    }

    /** [AfterWar] The last campaign's bill and what is left of the army: for the paper and the after-the-war lines. */
    public static List<String> afterLines(UUID town) {
        List<String> out = new ArrayList<>();
        int w = spentOn(town, "wages"), k = spentOn(town, "kit"), r = spentOn(town, "rations"), m = spentOn(town, "mercs"), p = spentOn(town, "plunder");
        int all = w + k + r + m;
        if (all > 0) out.add("The last campaign cost " + all + " coin: pay " + w + ", kit " + k + ", bread " + r + (m > 0 ? ", sellswords " + m : "")
            + (p > 0 ? "; it brought home " + p + " coins' worth of plunder" : "") + ".");
        if (veterans(town) > 0) out.add(veterans(town) + " veterans are home, waiting to be paid off or kept on.");
        if (standing(town) > 0) out.add("A standing army of " + standing(town) + " is kept on at " + standingUpkeep(town) + " coin a day.");
        return out;
    }

    /**
     * [policy] The town's military spending a day, by head, for the policy lab's reckoning (a defence budget, a war tax): the
     * army's pay and its sellswords' if one is in the field, the standing army's upkeep, and what the levy brings in against it.
     * The lab sets the levy and the chest through {@link #levy(UUID, int)} and {@link #fund}.
     */
    public static Map<String, Integer> spendingForPolicy(UUID town) {
        Map<String, Integer> out = new java.util.LinkedHashMap<>();
        Campaigns.Campaign c = Campaigns.ofTown(town);
        Armies.Army a = c == null ? null : c.armies[c.a.equals(town) ? 0 : 1];
        out.put("wages", a == null ? 0 : dailyWages(a) - mercs(town) * mercWage(town));
        out.put("mercs", a == null ? 0 : mercs(town) * mercWage(town));
        out.put("standing", standingUpkeep(town));
        out.put("levy", -levyYield(town));
        out.put("chest", chest(town));
        return out;
    }

    // ------------------------------------------------------------------ the day's reckoning

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        if (event.getServer().getTickCount() % 100 != 37) return;
        if (Boolean.FALSE.equals(autoForTests)) return;
        Guard.run("war chest", () -> {
            for (Campaigns.Campaign c : Campaigns.active()) {
                ServerLevel level = Campaigns.levelOf(event.getServer(), c);
                if (level == null || c.staged >= 0) continue;
                long day = level.getDayTime() / 24000L;
                for (int i = 0; i < 2; i++) {
                    Armies.Army a = c.armies[i];
                    if (a == null || c.stage == Campaigns.Stage.NOTICE || c.stage == Campaigns.Stage.DONE) continue;
                    long last = WarBooks.num(Ledger.note(a.town, "war.paid"), -1);
                    if (last < 0) {                                                  // the first day is paid at the muster
                        Ledger.note(a.town, "war.paid", Long.toString(day));
                        continue;
                    }
                    if (day > last) payDay(level, c, i);
                }
            }
            for (ServerLevel level : event.getServer().getAllLevels()) {
                long day = level.getDayTime() / 24000L;
                for (Villages.Village v : Villages.every()) {
                    if (!v.dim().equals(level.dimension())) continue;
                    long seen = WarBooks.num(Ledger.note(v.id(), "war.dayseen"), -1);
                    if (seen == day) continue;
                    Ledger.note(v.id(), "war.dayseen", Long.toString(day));
                    if (seen < 0) continue;
                    takeLevy(v.id(), day);
                    payStanding(level, v, day);
                    WarCrimes.fade(v.id());
                    // Nobody's word waited on in a town led by nobody: its council pays the veterans off, or keeps them on while the war goes on.
                    if (veterans(v.id()) > 0 && PlayerLeader.leaderId(v.id()) == null && Campaigns.ofTown(v.id()) == null) {
                        veteransDecided(level, v.id(), !Wars.enemies(v.id()).isEmpty() && Envoys.temper(v.id()) != Envoys.Temper.EASY);
                    }
                }
            }
        });
    }

    /** What the day came to for an army: pay due and paid, rations eaten and how, deserters. */
    public record Day(int due, int paid, int rations, int fromSupply, int bought, int foraged, int hungry, int deserted, boolean mutiny) {}

    /**
     * Army {@code i}'s day: its pay (out of the chest, the treasury or the leader's purse), its bread, and what an empty chest
     * or an empty belly does to it.
     */
    public static Day payDay(ServerLevel level, Campaigns.Campaign c, int i) {
        Armies.Army a = c.armies[i];
        if (a == null) return new Day(0, 0, 0, 0, 0, 0, 0, 0, false);
        long day = level.getDayTime() / 24000L;
        Ledger.note(a.town, "war.paid", Long.toString(day));
        UUID town = a.town;
        // [eras] A town with no coin (or keeping its stores in common) fields its army for its rations and its kit: no pay to
        // fall behind on, so no arrears, no deserters for want of it, no mutiny; the bread is all it is owed.
        if (EconomyEra.inKind(town)) {
            Ledger.forget(town, "war.arrears");
            if (a.morale < 70) a.morale = Math.min(100, a.morale + 1);
            int[] fed = feed(level, c, i);
            WarCommand.note(town, "pay", "a day in the field on rations, no coin: " + fed[0] + " rations eaten" + (fed[4] > 0 ? ", " + fed[4] + " short" : ""));
            return new Day(0, 0, fed[0], fed[1], fed[2], fed[3], fed[4], 0, false);
        }
        // The sellswords first (they leave if they are not paid), then the officers, then the rest.
        int mercDue = mercs(town) * mercWage(town);
        int mercPaid = draw(level, town, mercDue);
        if (mercPaid < mercDue && mercs(town) > 0) {
            int left = mercPaid / Math.max(1, mercWage(town));
            int gone = mercs(town) - left;
            Ledger.note(town, "war.mercs", Integer.toString(left));
            Villages.tell(town, day, gone + (gone == 1 ? " sellsword" : " sellswords") + " went home unpaid");
            WarCommand.note(town, "pay", gone + " sellswords left: unpaid");
        }
        spent(town, a.enemy, "mercs", mercPaid);
        List<Armies.Fighter> payees = new ArrayList<>();
        for (Armies.Fighter f : a.fighters) if (wage(a, f) > 0) payees.add(f);
        payees.sort((x, y) -> Integer.compare(rankShare(y.rank, y.role), rankShare(x.rank, x.role)));
        int due = mercDue, paid = mercPaid, unpaid = 0;
        int behindDue = a.behind * base(town);
        for (Armies.Fighter f : payees) {
            int w = wage(a, f);
            due += w;
            int got = draw(level, town, w);
            paid += got;
            handOver(level, town, f, got);
            if (got < w) {
                unpaid++;
                Ledger.note(town, "war.owed/" + f.id, Integer.toString(owedDays(town, f.id) + 1));
            } else Ledger.forget(town, "war.owed/" + f.id);
        }
        due += behindDue;
        paid += draw(level, town, behindDue);                                     // those on paper: paid into the town's own pockets
        spent(town, a.enemy, "wages", paid - mercPaid);
        boolean short_ = paid < due;
        int arrears = short_ ? (int) WarBooks.num(Ledger.note(town, "war.arrears"), 0) + 1 : 0;
        if (arrears > 0) Ledger.note(town, "war.arrears", Integer.toString(arrears));
        else Ledger.forget(town, "war.arrears");
        int deserted = 0;
        boolean mutiny = false;
        if (short_) {
            int knock = 4 + 3 * Math.min(4, arrears);
            a.morale = Math.max(0, a.morale - knock);
            for (Companies.Company co : Companies.of(town)) co.morale = Math.max(0, co.morale - knock);
            grumble(level, a, unpaid);
            WarCommand.note(town, "pay", "the army went unpaid today (" + paid + " of " + due + "c): " + unpaid + " owed");
            Villages.tell(town, day, "the army in the field was paid " + paid + " of the " + due + " coin it was owed; the soldiers grumble");
            deserted = desert(level, c, i, day);
            if (arrears >= MUTINY_DAYS && unpaid * 2 > payees.size() && c.stage != Campaigns.Stage.PACK && c.stage != Campaigns.Stage.HOME && c.stage != Campaigns.Stage.DONE) {
                mutiny = true;
                mutiny(level, c, i, day);
            }
        } else if (a.morale < 70) a.morale = Math.min(100, a.morale + 2);           // paid on the day: a steadier army
        int[] fed = feed(level, c, i);
        WarCommand.note(town, "pay", "pay day: " + paid + "c paid of " + due + "c; " + fed[0] + " rations eaten" + (fed[4] > 0 ? ", " + fed[4] + " short" : ""));
        return new Day(due, paid, fed[0], fed[1], fed[2], fed[3], fed[4], deserted, mutiny);
    }

    /** The days this soldier has gone unpaid. */
    public static int owedDays(UUID town, UUID folk) {
        return (int) WarBooks.num(Ledger.note(town, "war.owed/" + folk), 0);
    }

    /** The coin into its purse if the paymaster can reach it, else held for it till it is home. */
    static void handOver(ServerLevel level, UUID town, Armies.Fighter f, int coins) {
        if (coins <= 0) return;
        if (level.getEntity(f.id) instanceof VillageFolkEntity e && e.isAlive()) {
            e.earn(coins);
            return;
        }
        Ledger.addCoins(town, coins);                                           // held: back in the treasury, owed to it
        Ledger.note(town, "war.held/" + f.id, Integer.toString(held(town, f.id) + coins));
    }

    public static int held(UUID town, UUID folk) {
        return (int) WarBooks.num(Ledger.note(town, "war.held/" + folk), 0);
    }

    /** Home: what the paymaster held for each of the army paid over, out of the treasury (owed if it is empty). */
    static void payHeld(ServerLevel level, Armies.Army a) {
        for (Armies.Fighter f : a.fighters) {
            int owed = held(a.town, f.id);
            if (owed <= 0) continue;
            int got = Ledger.takeCoins(a.town, owed);
            if (level.getEntity(f.id) instanceof VillageFolkEntity e) e.earn(got);
            else Ledger.addCoins(a.town, got);
            if (got >= owed) Ledger.forget(a.town, "war.held/" + f.id);
            else Ledger.note(a.town, "war.held/" + f.id, Integer.toString(owed - got));
        }
    }

    static final String[] GRUMBLES = { "No pay again. What are we fighting for?", "My purse is as empty as the council's promises.",
        "They'll want us to die for nothing next.", "Two days' pay owed. I can count, you know.", "The Captain eats. We don't get paid.",
        "I've a family at home who'd like that coin.", "Pay us or I'm walking.", "Is it the treasury that's empty, or just our share of it?" };

    static void grumble(ServerLevel level, Armies.Army a, int unpaid) {
        int said = 0;
        for (Armies.Fighter f : a.fighters) {
            if (said >= 3 || f.down() || owedDays(a.town, f.id) <= 0) continue;
            if (level.getEntity(f.id) instanceof VillageFolkEntity e && level.getRandom().nextInt(2) == 0) {
                Armies.shout(e, FolkTalk.pick(e.getRandom(), GRUMBLES));
                said++;
            }
        }
    }

    /** Those owed two days and more slip off home: the longer owed, the likelier; a sergeant or a veteran last. How many went. */
    static int desert(ServerLevel level, Campaigns.Campaign c, int i, long day) {
        Armies.Army a = c.armies[i];
        java.util.Random rng = new java.util.Random(Campaigns.seed(a.town, day) ^ 0x5DEECE66DL);
        List<Armies.Fighter> gone = new ArrayList<>();
        for (Armies.Fighter f : a.fighters) {
            if (f.down() || f.rank == Armies.Rank.CAPTAIN || !f.town.equals(a.town)) continue;
            int owed = owedDays(a.town, f.id);
            if (owed < DESERT_DAYS) continue;
            int odds = 25 * (owed - 1) - (f.veteran ? 10 : 0) - (f.rank == Armies.Rank.SERGEANT ? 15 : 0) + (60 - a.morale) / 3;
            if (deserterForTests || rng.nextInt(100) < odds) gone.add(f);
        }
        for (Armies.Fighter f : gone) Armies.dismiss(level, a, f, "deserted, unpaid");
        if (!gone.isEmpty()) {
            String who = gone.size() == 1 ? gone.get(0).name : gone.size() + " soldiers";
            Villages.tell(a.town, day, who + " deserted the army in the field: owed their pay");
            WarCommand.note(a.town, "desert", who + " deserted: unpaid");
            WarBooks.course(a.town, a.enemy, day, who + " deserted, owed their pay");
            a.morale = Math.max(0, a.morale - 2 * gone.size());
        }
        return gone.size();
    }

    /** Tests: every soldier owed long enough goes (no dice). */
    static boolean deserterForTests;

    public static void deserterForTests(boolean on) {
        deserterForTests = on;
    }

    /** The army will not go on unpaid: it marches itself home. */
    static void mutiny(ServerLevel level, Campaigns.Campaign c, int i, long day) {
        Armies.Army a = c.armies[i];
        Villages.tell(a.town, day, "the army mutinied over its pay and marched itself home");
        WarBooks.course(a.town, a.enemy, day, "our army mutinied over its pay and came home");
        WarCommand.note(a.town, "mutiny", "the army has mutinied: it marches home, unpaid");
        Campaigns.announce(level, c, Villages.name(a.town) + "'s army has mutinied over its pay and is marching home.", false);
        if (c.battle != null) {
            c.battle.abandon(level);
            c.battle = null;
        }
        Campaigns.goHome(level, c, "the army mutinied");
    }

    // ------------------------------------------------------------------ bread

    /** At the muster: two days' bread out of the stores into the army's supply. How many rations it carries. */
    static int provision(ServerLevel level, Villages.Village v, Armies.Army a) {
        int want = mouths(a) * RATIONS * CARRY_DAYS, got = 0;
        for (ItemStack s : Caravans.takeOut(level, v, FOOD, want)) {
            a.supply.merge(s.getItem(), s.getCount(), Integer::sum);
            got += s.getCount();
        }
        return got;
    }

    /** Rations carried in the supply. */
    public static int carried(Armies.Army a) {
        int n = 0;
        for (Map.Entry<Item, Integer> e : a.supply.entrySet()) if (FOOD.test(new ItemStack(e.getKey()))) n += e.getValue();
        return n;
    }

    /** Is the army out in the enemy's country (it may forage there)? */
    static boolean inEnemyCountry(Campaigns.Campaign c, int i) {
        return i == 0 && (c.stage == Campaigns.Stage.SIEGE_MARCH || c.stage == Campaigns.Stage.SIEGE_CAMP || c.stage == Campaigns.Stage.ASSAULT);
    }

    /**
     * The day's bread: {eaten, from the supply, bought, foraged, short}. Out of the supply, else the stores at home (at the
     * muster), else a neutral town's stores (bought), else the enemy's (foraged, in its country), else hungry.
     */
    static int[] feed(ServerLevel level, Campaigns.Campaign c, int i) {
        Armies.Army a = c.armies[i];
        int want = mouths(a) * RATIONS, eaten = 0, fromSupply = 0, bought = 0, foraged = 0;
        for (Iterator<Map.Entry<Item, Integer>> it = a.supply.entrySet().iterator(); it.hasNext() && eaten < want; ) {
            Map.Entry<Item, Integer> e = it.next();
            if (!FOOD.test(new ItemStack(e.getKey()))) continue;
            int k = Math.min(want - eaten, e.getValue());
            eaten += k;
            fromSupply += k;
            if (k >= e.getValue()) it.remove();
            else e.setValue(e.getValue() - k);
        }
        Villages.Village home = Villages.get(a.town);
        if (eaten < want && home != null && c.stage == Campaigns.Stage.MUSTER) {
            for (ItemStack s : Caravans.takeOut(level, home, FOOD, want - eaten)) { eaten += s.getCount(); fromSupply += s.getCount(); }
        }
        if (eaten < want && home != null) {
            int k = buyFood(level, home, a, want - eaten);
            eaten += k;
            bought += k;
        }
        if (eaten < want && inEnemyCountry(c, i)) {
            int k = Plunder.forage(level, c, i, want - eaten);
            eaten += k;
            foraged += k;
        }
        int short_ = want - eaten;
        long day = level.getDayTime() / 24000L;
        if (short_ > 0) {
            int hungry = (int) WarBooks.num(Ledger.note(a.town, "war.hungry"), 0) + 1;
            Ledger.note(a.town, "war.hungry", Integer.toString(hungry));
            int knock = Math.min(15, 3 + 4 * short_ * 2 / Math.max(1, want) + hungry);
            a.morale = Math.max(0, a.morale - knock);
            for (Companies.Company co : Companies.of(a.town)) co.morale = Math.max(0, co.morale - knock);
            for (Armies.Fighter f : a.fighters) {
                if (f.down() || !(level.getEntity(f.id) instanceof VillageFolkEntity e)) continue;
                e.hurt(level.damageSources().starve(), Math.min(4.0F, 1.0F + hungry));
            }
            Villages.tell(a.town, day, "the army in the field went short of bread: " + short_ + " rations wanting");
            WarCommand.note(a.town, "bread", "the army is hungry: " + short_ + " rations short");
        } else Ledger.forget(a.town, "war.hungry");
        return new int[]{ eaten, fromSupply, bought, foraged, short_ };
    }

    /** Rations bought out of the nearest neutral towns' stores (never an enemy's), paid out of the war chest. How many. */
    static int buyFood(ServerLevel level, Villages.Village buyer, Armies.Army a, int n) {
        int price = rationPrice(), got = 0;
        List<Villages.Village> towns = neutrals(level, buyer);
        for (Villages.Village s : towns) {
            if (got >= n) break;
            ServerLevel sl = level.getServer().getLevel(s.dim());
            if (sl == null) continue;
            int spare = Market.stock(sl, s.id(), FOOD) - 32;                       // a town keeps its own larder
            int k = Math.min(n - got, spare);
            if (k <= 0) continue;
            int afford = (chest(buyer.id()) + Ledger.coins(buyer.id())) / price;
            k = Math.min(k, afford);
            if (k <= 0) break;
            List<ItemStack> took = Caravans.takeOut(sl, s, FOOD, k);
            int items = 0;
            for (ItemStack t : took) items += t.getCount();
            if (items <= 0) continue;
            int coins = draw(level, buyer.id(), items * price);
            if (coins > 0) {
                Ledger.addCoins(s.id(), coins);
                Economy.sold(s.id(), coins);
                CoinCensus.flow(buyer.id(), CoinCensus.Flow.IMPORT, coins);
                CoinCensus.flow(s.id(), CoinCensus.Flow.EXPORT, coins);
            }
            spent(buyer.id(), a.enemy, "rations", coins);
            got += items;
            Villages.tell(s.id(), level.getDayTime() / 24000L, "sold " + items + " rations to " + Villages.name(buyer.id()) + "'s army for " + coins + " coin");
        }
        return got;
    }

    /** The towns a town may buy from in a war: not itself, not anybody it is at war with; the nearest first. */
    static List<Villages.Village> neutrals(ServerLevel level, Villages.Village buyer) {
        List<Villages.Village> out = new ArrayList<>();
        for (Villages.Village s : Villages.every()) {
            if (s.id().equals(buyer.id()) || Wars.atWar(buyer.id(), s.id())) continue;
            out.add(s);
        }
        out.sort(java.util.Comparator.comparingDouble(s -> s.dim().equals(buyer.dim()) ? s.centre().distSqr(buyer.centre()) : Double.MAX_VALUE));
        return out;
    }

    /** How briskly the army goes on the road: a big army slower, a hungry one slower still. */
    public static double paceOf(Armies.Army a) {
        double p = Math.max(0.55, Math.min(1.1, 1.15 - a.size() / 80.0));
        if (WarBooks.num(Ledger.note(a.town, "war.hungry"), 0) > 0) p *= 0.8;
        return p * BattleModel.pace(a.formation == BattleModel.Formation.COLUMN ? BattleModel.Formation.COLUMN : BattleModel.Formation.SHIELD_WALL);
    }

    // ------------------------------------------------------------------ size

    /** The most this town can put in the field: four in ten of its grown folk, and no more than it can pay three days for. */
    public static int most(ServerLevel level, Villages.Village v) {
        int grown = 0, guards = 0;
        for (AssistantEntity a : Villages.folkOf(v.id())) {
            if (!(a instanceof VillageFolkEntity f) || f.isBaby()) continue;
            grown++;
            if (f.stationTask() == AssistantEntity.StationTask.GUARD) guards++;
        }
        int byFolk = Math.max(guards, (int) Math.floor(grown * MOST_SHARE));
        int purse = chest(v.id()) + Ledger.coins(v.id());
        UUID lead = purse(v.id());
        if (lead != null && level.getServer().getPlayerList().getPlayer(lead) instanceof ServerPlayer p) purse += Market.coinsHeld(p);
        int byPurse = guards + purse / Math.max(1, base(v.id()) * PAY_DAYS);
        return Math.max(1, Math.min(byFolk, byPurse));
    }

    /** The muster's size the leader set (0: everybody who would go). */
    public static int musterSize(UUID town) {
        return (int) WarBooks.num(Ledger.note(town, "war.muster"), 0);
    }

    public static void musterSize(UUID town, int n) {
        if (n <= 0) Ledger.forget(town, "war.muster");
        else Ledger.note(town, "war.muster", Integer.toString(n));
    }

    // ------------------------------------------------------------------ the bill

    /** What fielding an army costs, before it is raised. */
    public record Bill(int soldiers, int most, int wagesDay, int swords, int armour, int shields, int bows, int fromStores, int kitCoins,
                       int foodDay, int foodCarried, int labourDay, int chest, int treasury, List<String> lines) {
        /** "120 soldiers: wages 48c/day; 37 need swords, 52 need armour: 610c to equip; food 30c/day". */
        public String line() {
            List<String> kit = new ArrayList<>();
            if (swords > 0) kit.add(swords + " need swords");
            if (armour > 0) kit.add(armour + " need armour");
            if (shields > 0) kit.add(shields + " need shields");
            if (bows > 0) kit.add(bows + " need bows");
            return soldiers + (soldiers == 1 ? " soldier" : " soldiers") + ": wages " + wagesDay + "c/day; "
                + (kit.isEmpty() ? "all armed" : String.join(", ", kit) + ": " + kitCoins + "c to equip" + (fromStores > 0 ? " (" + fromStores + " from the armoury)" : ""))
                + "; food " + foodDay + "c/day" + (labourDay > 0 ? "; " + labourDay + "c of work lost a day" : "");
        }
    }

    /** The bill for fielding {@code n} of those who would go (0: as many as would, up to the most it can field). */
    public static Bill bill(ServerLevel level, Villages.Village v, int n) {
        List<VillageFolkEntity> pool = Armies.pool(level, v, false);
        int most = most(level, v);
        int size = Math.min(pool.size(), Math.min(most, n <= 0 ? pool.size() : n));
        List<VillageFolkEntity> army = new ArrayList<>(pool.subList(0, Math.max(0, size)));
        int b = base(v.id());
        // Its pay as it would be ranked: a Captain, a bearer, a sergeant in six, a medic; the rest soldiers.
        int wages = 0;
        if (size > 0) {
            int sergeants = Math.max(1, (size + 5) / 6);
            wages += Math.round(b * 3.0F) + (size > 1 ? Math.round(b * 1.5F) : 0);
            int rest = Math.max(0, size - 2);
            int sg = Math.min(rest, sergeants);
            wages += sg * Math.round(b * 1.75F) + (rest - sg) * b;
            for (VillageFolkEntity f : army) if (Armies.veteran(f.ownerId() == null ? v.id() : f.ownerId(), f.getUUID())) wages += Math.round(b * 0.25F);
        }
        boolean medic = size > 0 && Armies.medicOf(level, v, army) != null;      // the healer goes with it, at a medic's pay
        if (medic) wages += Math.round(b * 1.25F);
        Arming.Plan plan = Arming.plan(level, v, army, true);
        int mouths = size + (medic ? 1 : 0);
        int food = mouths * RATIONS * rationPrice();
        int carried = Math.min(mouths * RATIONS * CARRY_DAYS, Market.stock(level, v.id(), FOOD));
        int labour = 0;
        for (VillageFolkEntity f : army) {
            if (f.stationTask() == AssistantEntity.StationTask.GUARD) continue;
            AssistantEntity.StationTask was = Militia.calledUp(f) ? f.stationTask() : AssistantEntity.StationTask.NONE;
            if (was != AssistantEntity.StationTask.NONE) labour += Wealth.tradeWage(was, v.id());
        }
        List<String> lines = new ArrayList<>();
        Bill bill = new Bill(size, most, wages, plan.count(Arming.Kit.SWORD), plan.count(Arming.Kit.ARMOUR), plan.count(Arming.Kit.SHIELD), plan.count(Arming.Kit.BOW),
            plan.fromStores(), plan.coins(), food, carried, labour, chest(v.id()), Ledger.coins(v.id()), lines);
        lines.add(bill.line());
        lines.addAll(plan.words());
        lines.add("Bread: " + carried + " rations carried out of the stores (" + (size == 0 ? 0 : carried / Math.max(1, mouths * RATIONS)) + " days); after that, "
            + food + "c a day bought, or foraged in the enemy's country.");
        if (labour > 0) lines.add("The levy takes " + labour + "c of work a day off the town's trades while it is out.");
        if (pool.size() > most) lines.add("The town can field " + most + " (of " + pool.size() + " who would go): four in ten of its grown folk, and what it can pay three days for.");
        return bill;
    }

    private static final Map<UUID, Object[]> BILLS = new java.util.concurrent.ConcurrentHashMap<>();

    /** The page's bill, worked out at most once in five seconds a town (it walks the stores and the neutral markets). */
    static Bill billCached(ServerLevel level, Villages.Village v, int n) {
        Object[] was = BILLS.get(v.id());
        long now = level.getGameTime();
        if (was != null && (int) was[1] == n && now - (long) was[0] < 100) return (Bill) was[2];
        Bill b = bill(level, v, n);
        BILLS.put(v.id(), new Object[]{ now, n, b });
        return b;
    }

    // ------------------------------------------------------------------ sellswords

    /**
     * Sellswords hired to fight alongside (on paper, behind the line): a fee of three days' pay each up front, into the purses
     * of the neutral town they come from (its treasury, for its guards' contract), then their day's pay with the rest. Words.
     */
    public static String hire(ServerLevel level, UUID town, int n) {
        Villages.Village v = Villages.get(town);
        if (v == null || n <= 0) return "Nobody to hire.";
        Campaigns.Campaign c = Campaigns.ofTown(town);
        Armies.Army a = c == null ? null : c.armies[c.a.equals(town) ? 0 : 1];
        if (a == null) return "Sellswords are hired for an army in the field: muster first.";
        Villages.Village from = null;
        for (Villages.Village s : neutrals(level, v)) {
            int spare = 0;
            for (AssistantEntity e : Villages.folkOf(s.id())) if (e.stationTask() == AssistantEntity.StationTask.GUARD) spare++;
            if (spare >= 3 && Ledger.relation(s.id(), town) > -30) { from = s; break; }
        }
        if (from == null) return "No neutral town near has swords to spare.";
        int fee = mercWage(town) * 3;
        int can = Math.min(n, (chest(town) + Ledger.coins(town)) / Math.max(1, fee));
        if (can <= 0) return "The treasury cannot pay a sellsword's fee (" + fee + "c each).";
        int paid = draw(level, town, can * fee);
        can = paid / fee;
        int back = paid - can * fee;
        if (back > 0) Ledger.addCoins(town, back);
        if (can <= 0) return "The treasury cannot pay a sellsword's fee.";
        Ledger.addCoins(from.id(), can * fee);
        CoinCensus.flow(town, CoinCensus.Flow.IMPORT, can * fee);
        CoinCensus.flow(from.id(), CoinCensus.Flow.EXPORT, can * fee);
        Ledger.note(town, "war.mercs", Integer.toString(mercs(town) + can));
        a.behindPower += can * BattleModel.power(BattleModel.IRON_BLADE, 5, true, false, true);
        a.behind += 0;                                                           // paid as sellswords, not as the town's own
        spent(town, a.enemy, "mercs", can * fee);
        long day = level.getDayTime() / 24000L;
        Villages.tell(town, day, "we hired " + can + " sellswords out of " + Villages.name(from.id()) + " at " + fee + "c a head and " + mercWage(town) + "c a day");
        Villages.tell(from.id(), day, can + " of our guards went to fight for " + Villages.name(town) + " for hire");
        WarCommand.note(town, "hire", can + " sellswords hired out of " + Villages.name(from.id()));
        return can + " sellswords hired out of " + Villages.name(from.id()) + ": " + can * fee + "c paid, " + mercWage(town) + "c a head a day from now.";
    }

    /** Their strength, gone with them at the peace. */
    static void mercsHome(UUID town) {
        Ledger.forget(town, "war.mercs");
    }

    // ------------------------------------------------------------------ after the war

    /** Veterans kept on as a standing army (paid half a soldier's day each, at peace too). */
    public static int standing(UUID town) {
        return (int) WarBooks.num(Ledger.note(town, "war.standing"), 0);
    }

    public static int standingUpkeep(UUID town) {
        return standing(town) * Math.max(1, base(town) / 2);
    }

    /** The veterans of the last campaign, waiting to be paid off or kept on. */
    public static int veterans(UUID town) {
        return (int) WarBooks.num(Ledger.note(town, "war.vets"), 0);
    }

    /** The army home: the paymaster's held pay paid over, the veterans counted for the leader's word, the sellswords gone. */
    static void home(ServerLevel level, Armies.Army a) {
        payHeld(level, a);
        int vets = 0;
        for (Armies.Fighter f : a.fighters) if (!f.dead && f.town.equals(a.town) && f.role != BattleModel.Role.MEDIC) vets++;
        Ledger.note(a.town, "war.vets", Integer.toString(veterans(a.town) + vets));
        mercsHome(a.town);
        Ledger.forget(a.town, "war.paid");
        Ledger.forget(a.town, "war.arrears");
        Ledger.forget(a.town, "war.hungry");
        for (Armies.Fighter f : a.fighters) Ledger.forget(a.town, "war.owed/" + f.id);
    }

    /** The veterans paid off (a bounty of two days' pay each, out of the treasury into the guards' purses) or kept on. Words. */
    public static String veteransDecided(ServerLevel level, UUID town, boolean keep) {
        int vets = veterans(town);
        if (vets <= 0) return "No veterans waiting.";
        long day = level.getDayTime() / 24000L;
        Ledger.forget(town, "war.vets");
        if (keep) {
            Ledger.note(town, "war.standing", Integer.toString(standing(town) + vets));
            Villages.tell(town, day, vets + " veterans were kept on as a standing army, at " + Math.max(1, base(town) / 2) + "c a day each");
            return vets + " veterans kept on as a standing army: " + standingUpkeep(town) + "c a day from the treasury.";
        }
        int bounty = base(town) * 2, paid = 0;
        List<VillageFolkEntity> guards = new ArrayList<>();
        for (AssistantEntity e : Villages.folkOf(town)) if (e instanceof VillageFolkEntity f && !f.isBaby() && Armies.veteran(town, f.getUUID())) guards.add(f);
        for (int k = 0; k < vets && !guards.isEmpty(); k++) {
            int got = Ledger.takeCoins(town, bounty);
            if (got <= 0) break;
            guards.get(k % guards.size()).earn(got);
            paid += got;
        }
        Economy.spent(town, paid);
        Villages.tell(town, day, vets + " veterans were paid off, " + paid + " coin in bounties, and went back to their trades");
        return vets + " veterans paid off: " + paid + "c in bounties.";
    }

    /** The standing army's day: half pay a head out of the treasury into the guards' purses; unpaid, they are let go. */
    static void payStanding(ServerLevel level, Villages.Village v, long day) {
        int n = standing(v.id());
        if (n <= 0) return;
        if (EconomyEra.inKind(v.id())) return;                              // [eras] a standing army fed from the stores, unpaid in coin
        if (PlayerLeader.leaderId(v.id()) == null && Wars.enemies(v.id()).isEmpty()) {             // a council at peace stands its army down
            Ledger.forget(v.id(), "war.standing");
            Villages.tell(v.id(), day, "with the peace, the council stood the standing army down: " + n + " veterans back to their trades");
            return;
        }
        int each = Math.max(1, base(v.id()) / 2), paid = 0;
        List<VillageFolkEntity> guards = new ArrayList<>();
        for (AssistantEntity e : Villages.folkOf(v.id())) if (e instanceof VillageFolkEntity f && e.stationTask() == AssistantEntity.StationTask.GUARD) guards.add(f);
        for (int k = 0; k < n; k++) {
            int got = Ledger.takeCoins(v.id(), each);
            if (got <= 0) break;
            if (!guards.isEmpty()) guards.get(k % guards.size()).earn(got);
            else Ledger.addCoins(v.id(), got);
            paid += got;
        }
        Economy.spent(v.id(), paid);
        if (paid < n * each) {
            int kept = paid / each;
            Ledger.note(v.id(), "war.standing", Integer.toString(kept));
            if (kept <= 0) Ledger.forget(v.id(), "war.standing");
            Villages.tell(v.id(), day, "the treasury could not keep the standing army: " + (n - kept) + " veterans let go");
        }
    }

    // ------------------------------------------------------------------ the page

    /** The War Banner's Pay chest page for a town: the chest, the day's burn, the forecast, the bill, the arrears. */
    public static CompoundTag page(ServerLevel level, @Nullable UUID town, @Nullable UUID viewer) {
        CompoundTag t = new CompoundTag();
        if (town == null) return t;
        Villages.Village v = Villages.get(town);
        if (v == null) return t;
        t.putString("town", Villages.name(town));
        int chest = chest(town), treasury = Ledger.coins(town);
        t.putInt("chest", chest);
        t.putInt("treasury", treasury);
        t.putInt("levy", levy(town));
        t.putInt("levyYield", levyYield(town));
        t.putInt("base", base(town));
        t.putBoolean("leader", viewer != null && PlayerLeader.leads(town, viewer));
        UUID payer = purse(town);
        t.putBoolean("ownPurse", payer != null && payer.equals(viewer));
        Campaigns.Campaign c = Campaigns.ofTown(town);
        Armies.Army a = c == null ? null : c.armies[c.a.equals(town) ? 0 : 1];
        int wages = a == null ? 0 : dailyWages(a);
        int mouths = a == null ? 0 : mouths(a);
        int carried = a == null ? 0 : carried(a);
        int foodDay = a == null ? 0 : Math.max(0, mouths * RATIONS - 0) * rationPrice();
        int foodBought = a == null ? 0 : (carried >= mouths * RATIONS ? 0 : foodDay);
        int labour = 0;
        if (a != null) {
            for (Armies.Fighter f : a.fighters) {
                if (!(level.getEntity(f.id) instanceof VillageFolkEntity e) || e.stationTask() == AssistantEntity.StationTask.GUARD) continue;
                labour += Wealth.tradeWage(e.stationTask(), town);
            }
        }
        int burn = wages + foodBought + standingUpkeep(town);
        t.putBoolean("field", a != null);
        t.putInt("wages", wages);
        t.putInt("mercs", mercs(town));
        t.putInt("mercWage", mercWage(town));
        t.putInt("mouths", mouths);
        t.putInt("carried", carried);
        t.putInt("carriedDays", mouths == 0 ? 0 : carried / Math.max(1, mouths * RATIONS));
        t.putInt("foodDay", foodDay);
        t.putInt("labour", labour);
        t.putInt("burn", burn);
        int purse = chest + treasury;
        t.putInt("daysLeft", burn <= 0 ? -1 : purse / burn);
        t.putInt("arrears", (int) WarBooks.num(Ledger.note(town, "war.arrears"), 0));
        t.putInt("hungry", (int) WarBooks.num(Ledger.note(town, "war.hungry"), 0));
        int owed = 0;
        if (a != null) for (Armies.Fighter f : a.fighters) if (owedDays(town, f.id) > 0) owed++;
        t.putInt("owed", owed);
        t.putInt("standing", standing(town));
        t.putInt("standingUpkeep", standingUpkeep(town));
        t.putInt("veterans", veterans(town));
        t.putInt("spentWages", spentOn(town, "wages"));
        t.putInt("spentKit", spentOn(town, "kit"));
        t.putInt("spentFood", spentOn(town, "rations"));
        t.putInt("spentMercs", spentOn(town, "mercs"));
        t.putInt("plunder", spentOn(town, "plunder"));
        // The forecast: the treasury and chest, day by day, at this burn with the levy coming in.
        ListTag fc = new ListTag();
        int left = purse, inflow = levyYield(town);
        for (int d = 0; d <= 10; d++) {
            fc.add(net.minecraft.nbt.IntTag.valueOf(Math.max(0, left)));
            left += inflow - burn;
        }
        t.put("forecast", fc);
        ListTag words = new ListTag();
        if (a != null) {
            words.add(StringTag.valueOf("In the field: " + (a.size()) + " men, " + wages + "c a day in pay (" + base(town) + "c a soldier, "
                + Math.round(base(town) * 3.0F) + "c the Captain)" + (mercs(town) > 0 ? ", " + mercs(town) + " sellswords at " + mercWage(town) + "c" : "") + "."));
            words.add(StringTag.valueOf("Bread: " + carried + " rations carried (" + t.getInt("carriedDays") + " days); then " + foodDay + "c a day bought, or foraged."));
            if (labour > 0) words.add(StringTag.valueOf("The levy keeps " + labour + "c of work a day off the town's trades."));
            if (t.getInt("arrears") > 0) words.add(StringTag.valueOf("UNPAID " + t.getInt("arrears") + (t.getInt("arrears") == 1 ? " day" : " days") + ": " + owed
                + " soldiers owed. Owed two days, they desert; four, the army mutinies."));
            if (t.getInt("hungry") > 0) words.add(StringTag.valueOf("HUNGRY " + t.getInt("hungry") + (t.getInt("hungry") == 1 ? " day" : " days") + ": spirit and strength falling."));
        } else {
            Bill b = billCached(level, v, musterSize(town));
            words.add(StringTag.valueOf("To muster: " + b.line() + "."));
            for (int k = 1; k < b.lines().size(); k++) words.add(StringTag.valueOf(b.lines().get(k)));
            t.putString("bill", b.line());
            t.putInt("billSize", b.soldiers());
            t.putInt("billMost", b.most());
            t.putInt("billWages", b.wagesDay());
            t.putInt("billKit", b.kitCoins());
            t.putInt("billFood", b.foodDay());
            t.putInt("billLabour", b.labourDay());
        }
        t.putInt("muster", musterSize(town));
        t.putInt("most", most(level, v));
        if (burn > 0) words.add(StringTag.valueOf(purse / burn < 3 ? "At this rate the money runs out in " + purse / burn + (purse / burn == 1 ? " day." : " days.")
            : "Days of pay in hand: " + purse / burn + "."));
        t.put("words", words);
        return t;
    }

    static String capital(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1).toLowerCase(Locale.ROOT);
    }
}
