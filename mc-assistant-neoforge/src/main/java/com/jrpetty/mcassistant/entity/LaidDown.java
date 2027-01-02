package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.entity.Business.Holder;
import com.jrpetty.mcassistant.entity.Business.Stake;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * [chores101] The businesses nobody works any more, closed. A producer's business (a field, a holt, a claim, a boat, a
 * furnace) is one hand's: it carries that hand's name. When the hand took another trade, or died, its business stayed on
 * the books for good, its till and what the stores owed it with it. A town of three hundred folk came to five hundred and
 * forty-seven businesses, most of them dead: thousands of coins in tills nobody opened, thousands more owed to and by the
 * stores that nobody would ever settle, and a hand with two dead ones could take on no new one (two at the most), so the
 * town kept its new field and paid its wage out of the treasury.
 *
 * <p>A business whose hand has been at another trade, or gone, and that has traded nothing for a week is closed:
 * <ul>
 * <li>what the stores owe it is set against what it owes them, then what its owner's other businesses are owed;</li>
 * <li>its till pays what it still owes: the stores, the town, the bank; what it cannot pay is written off;</li>
 * <li>the coin left is its owners', into their purses, and what the stores still owed it is owed to them instead.</li>
 * </ul>
 * No coin is made or lost: every one goes from a till to a purse, the stores or the treasury. A player's business, or one
 * whose ground a player holds the title to, is theirs to close and is never touched.
 */
public final class LaidDown {

    private LaidDown() {}

    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();

    /** Days without a trade before a business its hand has left is closed. */
    static final int IDLE_DAYS = 7;
    /** Mornings in a row a folk is not to be found before it is taken as gone (a town just loaded is some mornings coming in). */
    static final int GONE_MORNINGS = 3;

    /** The folk a producer's business is named for, by its id ("mine:<folk>"), or null for any other business. */
    @Nullable
    static UUID handIn(Business b) {
        if (!Privatisation.producerType(b.type)) return null;
        String head = b.type.id() + ":";
        if (!b.id.startsWith(head)) return null;
        try {
            return UUID.fromString(b.id.substring(head.length()));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** Is this folk at this business's trade today? */
    static boolean works(@Nullable VillageFolkEntity f, Business b) {
        return f != null && Privatisation.typeFor(f.stationTask()) == b.type;
    }

    /** A business its hand has left for another trade: not one of the two a folk may have. */
    static boolean left(Business b, VillageFolkEntity f) {
        return f.getUUID().equals(handIn(b)) && !works(f, b);
    }

    /** The last day it took anything (the day it was set up, if it never has). */
    static long lastTraded(Business b) {
        long last = b.opened;
        for (Business.Day d : b.days) if (d.revenue > 0 && d.day > last) last = d.day;
        return last;
    }

    /** A player's, or on ground a player holds the title to. */
    private static boolean players(UUID village, Business b) {
        for (Stake s : b.owners) if (s.holder() == Holder.PLAYER) return true;
        if (!b.ownersDue.isEmpty()) return true;
        CompoundTag titles = LandTitles.titles(village);
        String key = "firm:" + b.id;
        return titles.contains(key) && !titles.getCompound(key).getString("landlord").isEmpty();
    }

    private static CompoundTag gone(UUID village) {
        return Accounts.sub(Accounts.town(village), "laidDownGone");
    }

    /** One more morning this one was not to be found: true once it has been so long enough. */
    private static boolean missing(CompoundTag gone, String key) {
        int n = gone.getInt(key) + 1;
        gone.putInt(key, n);
        return n >= GONE_MORNINGS;
    }

    /** The morning (MarketMaker.morning, before the stores pay what they owe): returns how many were closed. */
    static int morning(ServerLevel level, Villages.Village v, long day) {
        UUID id = v.id();
        Map<UUID, VillageFolkEntity> folk = new HashMap<>();
        for (AssistantEntity a : Villages.folkOf(id)) if (a instanceof VillageFolkEntity f && f.isAlive()) folk.put(f.getUUID(), f);
        if (folk.isEmpty()) return 0;
        CompoundTag gone = gone(id);
        Set<String> seen = new HashSet<>();
        List<Business> idle = new ArrayList<>();
        for (Business b : Businesses.all(id)) {
            UUID hand = handIn(b);
            if (hand == null || works(folk.get(hand), b) || players(id, b)) continue;
            if (day - lastTraded(b) < IDLE_DAYS) continue;
            boolean here = folk.containsKey(hand);
            for (Stake s : b.owners) if (s.holder() == Holder.FOLK && s.who() != null && !folk.containsKey(s.who())) here = false;
            seen.add(b.id);
            if (here) gone.remove(b.id);
            else if (!missing(gone, b.id)) continue;
            idle.add(b);
        }
        long strays = strays(level, id, folk, gone, seen);
        for (String k : new ArrayList<>(gone.getAllKeys())) if (!seen.contains(k)) gone.remove(k);
        if (!idle.isEmpty()) close(level, id, idle, folk, day);
        if (!idle.isEmpty() || strays > 0) Accounts.dirty();
        return idle.size();
    }

    /** What folk who are dead or gone still owed the stores, written off; what the stores owed them, set against the town's IOUs. */
    private static long strays(ServerLevel level, UUID id, Map<UUID, VillageFolkEntity> folk, CompoundTag gone, Set<String> seen) {
        CompoundTag owed = Accounts.sub(Accounts.town(id), "owed"), credit = Accounts.sub(MarketMaker.market(id), "credit");
        Set<String> keys = new HashSet<>(owed.getAllKeys());
        keys.addAll(credit.getAllKeys());
        long off = 0;
        for (String k : keys) {
            if (!k.startsWith("folk:")) continue;
            Accounts.Account a = MarketMaker.accountOf(k);
            if (a == null || a.who() == null || folk.containsKey(a.who())) continue;
            seen.add(k);
            if (!missing(gone, k)) continue;
            long due = Accounts.owed(id, a), had = credit.getLong(k);
            long net = Accounts.setOff(id, a, had);
            MarketMaker.drawCredit(id, a, had);
            if (had > net) Accounts.netDebts(id, had - net, "what the market owed a folk who is gone");
            if (due > net) {
                Accounts.forgive(id, a);
                bad(id, due - net);
            }
            off += due;
            seen.remove(k);
        }
        return off;
    }

    /** So much the stores will never be paid, in their books. */
    private static void bad(UUID village, long p) {
        if (p > 0) Accounts.add(Accounts.sub(MarketMaker.market(village), "all"), "badDebts", p);
    }

    /** The one folk it wholly belongs to, or null. */
    @Nullable
    private static UUID sole(Business b) {
        return b.owners.size() == 1 && b.owners.get(0).holder() == Holder.FOLK ? b.owners.get(0).who() : null;
    }

    /** These closed and their books settled. */
    private static void close(ServerLevel level, UUID id, List<Business> idle, Map<UUID, VillageFolkEntity> folk, long day) {
        CompoundTag credit = Accounts.sub(MarketMaker.market(id), "credit");
        // What the stores owe each against what it owes them.
        for (Business b : idle) {
            Accounts.Account at = Accounts.Account.firm(b);
            long off = Accounts.setOff(id, at, credit.getLong(at.id()));
            if (off > 0) MarketMaker.drawCredit(id, at, off);
        }
        // A folk that owns the whole of it answers for it with what its other businesses are owed.
        List<Business> all = Businesses.all(id);
        for (Business b : idle) {
            Accounts.Account at = Accounts.Account.firm(b);
            long due = Accounts.owed(id, at);
            UUID who = due > 0 ? sole(b) : null;
            if (who == null) continue;
            for (Business o : all) {
                if (due <= 0) break;
                if (o == b || handIn(o) == null || !who.equals(sole(o))) continue;
                long k = MarketMaker.drawCredit(id, Accounts.Account.firm(o), due);
                if (k <= 0) continue;
                Accounts.setOff(id, at, k);
                due -= k;
            }
        }
        long toOwners = 0, writtenOff = 0;
        for (Business b : idle) {
            Accounts.Account at = Accounts.Account.firm(b);
            long before = b.till;
            // Its till pays what it owes: the stores, the town's trade credit, the bank. The rest is written off.
            long pay = Accounts.setOff(id, at, Math.max(0, b.till));
            b.till -= pay;
            MarketMaker.cashIn(id, pay);
            long lost = Accounts.owed(id, at);
            if (lost > 0) {
                Accounts.forgive(id, at);
                bad(id, lost);
            }
            long rest = MarketMaker.drawCredit(id, at, Long.MAX_VALUE);
            if (b.account < 0) {
                long p = Math.min(-b.account, Math.max(0, b.till));
                b.till -= p;
                Businesses.toTreasury(id, p);
                lost += -b.account - p;
            } else {
                rest += b.account;
            }
            b.account = 0;
            if (b.loan > 0) {
                int coins = (int) (Math.min(b.loan, Math.max(0, b.till)) / 100);
                if (coins > 0 && (b.lender.equals("club") || Bank.open(id))) FolkCredit.repaid(id, b, coins);
                else if (coins > 0) Ledger.addCoins(id, coins);
                b.till -= coins * 100L;
                lost += b.loan - coins * 100L;
                b.loan = 0;
            }
            writtenOff += lost;
            // What is left is its owners', each its share; the town's part to the treasury, and what the stores owed that against its IOUs.
            long till = Math.max(0, b.till), coin = till, owedIt = rest;
            for (Stake s : b.owners) {
                VillageFolkEntity f = s.holder() == Holder.FOLK && s.who() != null ? folk.get(s.who()) : null;
                if (f == null) continue;
                long share = till * s.parts() / Business.WHOLE, on = rest * s.parts() / Business.WHOLE;
                Accounts.credit(level, id, Accounts.Account.folk(f), share, "what was in the till of " + b.name);
                MarketMaker.owe(id, Accounts.Account.folk(f), on);
                coin -= share;
                owedIt -= on;
                toOwners += share;
                if (share >= 100 || on >= 100) f.persona().remember(day, "closed " + b.name + ", which nobody worked any more", 1);
            }
            Businesses.toTreasury(id, coin);
            if (owedIt > 0) Accounts.netDebts(id, owedIt, "what the market owed a business that closed");
            b.till = 0;
            Businesses.town(id).biz.remove(b.id);
            Privatisation.leasesOf(id).remove(b.id);
            LOG.info("[laid-down] {} closed on day {}: {}p in its till, {}p of its debts written off", b.name, day + 1, before, lost);
        }
        Businesses.dirty();
        if (idle.size() == 1) {
            Villages.tell(id, day, idle.get(0).name + " was closed and its books settled: nobody had worked it for a week");
        } else {
            Villages.tell(id, day, idle.size() + " businesses nobody works any more were closed and their books settled"
                + (toOwners >= 100 ? ": " + Businesses.pence(toOwners) + " out of their tills to their owners" : "")
                + (writtenOff >= 100 ? (toOwners >= 100 ? ", " : ": ") + Businesses.pence(writtenOff) + " of old debts written off" : ""));
        }
    }

    /** What a tailor's wool would have to have fetched, pennies, before it is taken to be the town's own beds unpicked. */
    static final long WOOL_TOO_DEAR = 100_000;

    /**
     * A town whose tailor was billed for the town's own spare beds and paid for the wool out of them, its profit on top (Crafts.unpick,
     * before it was put right): what the town still "owes" it for that is no debt of anybody's. Struck off once; the stores' wool in
     * their books at what it would fetch, not at what the beds cost.
     */
    static void unpicked(ServerLevel level, UUID village, long day) {
        CompoundTag all = Accounts.sub(MarketMaker.market(village), "all");
        if (all.getBoolean("unpicked")) return;
        all.putBoolean("unpicked", true);
        Business b = Businesses.of(village, Business.Type.TAILOR.id());
        Business.Line wool = b == null ? null : b.allTime.lines.get("wool");
        if (wool != null && wool.revenue >= WOOL_TOO_DEAR && b.account > 0) {
            long off = Math.min(b.account, wool.revenue);
            b.account -= off;
            b.note(day, Businesses.pence(off) + " the town was down as owing it for the town's own beds, unpicked, struck off");
        }
        Business.Lot lot = Businesses.town(village).stores.get("wool");
        if (lot != null && lot.qty > 0) lot.cost = Math.min(lot.cost, Math.round(MarketMaker.ask(level, village, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.WHITE_WOOL)) * 100 * lot.qty));
        Accounts.dirty();
        Businesses.dirty();
    }

    /** Tests: the morning's look for businesses to close. */
    public static int morningForTests(ServerLevel level, Villages.Village v, long day) {
        return morning(level, v, day);
    }
}
