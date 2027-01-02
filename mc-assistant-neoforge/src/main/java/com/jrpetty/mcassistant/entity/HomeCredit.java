package com.jrpetty.mcassistant.entity;

import net.minecraft.server.level.ServerLevel;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [credit436] A home bought with what the town's own market owes its tenants.
 *
 * <p>Short of coin, a town's market takes in its miners' stone and its woodcutters' timber on store credit, and the town takes them
 * out again for its buildings on IOUs. A city of three hundred owed its market seventeen thousand coins and had its builders on short
 * commons for it, while the market owed its folk and their firms twenty-seven thousand, and forty-one of the households renting the
 * town's houses were owed more than their house cost. So the one is set against the other: a household that wants its house, and is
 * owed the price of it less what it has put by, has it for that. What the market owes them comes down by as much, and what the town
 * owes the market with it. No coin is made and none moves but what they had put by.
 */
final class HomeCredit {
    private HomeCredit() {}

    /** Houses sold this way in a day, at the most: the clerk's morning, and the town hears of each. */
    static final int A_DAY = 4;

    /** By town: the day, and how many were sold this way in it. */
    private static final Map<UUID, long[]> SOLD = new ConcurrentHashMap<>();

    static void resetForTests() {
        SOLD.clear();
    }

    /** What the market owes this household that it can spare for its house, pennies: its own, and its own firms' past their float. */
    static long owedTo(UUID village, List<VillageFolkEntity> household, long day) {
        return draw(village, household, day, Long.MAX_VALUE, false);
    }

    /**
     * On payday, for a tenant that wants its house and owes no rent (Homes.tenants): bought, if what it has put by and what it is
     * owed come to the price, and the town owes its market as much. True if it was.
     */
    static boolean buys(ServerLevel level, Villages.Village v, Homes.Home h, List<VillageFolkEntity> household, long day) {
        UUID id = v.id();
        if (h.price <= 0 || h.saved >= h.price || !MarketMaker.live(id)) return false;
        long[] sold = SOLD.computeIfAbsent(id, k -> new long[]{ day, 0 });
        if (sold[0] != day) { sold[0] = day; sold[1] = 0; }
        if (sold[1] >= A_DAY) return false;
        long need = (h.price - Math.max(0, h.saved)) * 100L;
        if (Accounts.debts(id) < need || owedTo(id, household, day) < need) return false;
        long drawn = draw(id, household, day, need, true);
        if (drawn < need) return false;
        Accounts.netDebts(id, need, "houses sold");
        sold[1]++;
        Homes.buy(level, v, h, household, day, (int) (need / 100));
        return true;
    }

    /** Its grown folk's own store credit first, then their firms'. The pennies there are, or drawn. */
    private static long draw(UUID village, List<VillageFolkEntity> household, long day, long upTo, boolean take) {
        java.util.Set<UUID> who = new java.util.HashSet<>();
        long got = 0;
        for (VillageFolkEntity f : household) {
            if (f.isBaby() || !who.add(f.getUUID()) || got >= upTo) continue;
            Accounts.Account a = Accounts.Account.folk(f);
            long k = Math.min(MarketMaker.creditOf(village, a), upTo - got);
            got += take ? MarketMaker.drawCredit(village, a, k) : k;
        }
        for (Business b : Businesses.all(village)) {
            if (got >= upTo) return got;
            if (!theirs(b, who)) continue;
            Accounts.Account a = Accounts.Account.firm(b);
            long owed = MarketMaker.creditOf(village, a);
            if (owed <= 0) continue;
            // What it wants to trade on stays the firm's, and what it has borrowed is its lender's.
            long spare = Math.min(owed, b.till + owed - Businesses.floatOf(b, day) - b.loan);
            long k = Math.min(Math.max(0, spare), upTo - got);
            if (k <= 0) continue;
            if (take) {
                k = MarketMaker.drawCredit(village, a, k);
                b.today(day).drawings += k;
                b.allTime.drawings += k;
                b.note(day, "the owners put " + Businesses.pence(k) + " the market owed it toward their house");
            }
            got += k;
        }
        return got;
    }

    /** Is every stake in this firm one of these folk's? */
    private static boolean theirs(Business b, java.util.Set<UUID> who) {
        if (b.owners.isEmpty()) return false;
        for (Business.Stake s : b.owners) if (s.holder() != Business.Holder.FOLK || s.who() == null || !who.contains(s.who())) return false;
        return true;
    }
}
