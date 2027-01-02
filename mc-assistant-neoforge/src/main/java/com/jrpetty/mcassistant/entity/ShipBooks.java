package com.jrpetty.mcassistant.entity;

import net.minecraft.server.level.ServerLevel;

import javax.annotation.Nullable;

/**
 * [harbour] A player's own ship is his business: she keeps books like any firm of the town (Businesses), opened when her
 * keel is laid. Her freight, her own trade and her passengers' fares are her takings, into her till; her company's wages,
 * her keep, the harbour dues and customs she pays and her repairs are her costs, out of it. Her owner draws her profit as
 * drawings from her books (the Business Core and the town's books' Businesses page), it is in his finances, and the town
 * takes its profits tax on her week as on any business's. A share in one of the town's ships is still paid at the Harbour
 * page (ShipShares).
 */
public final class ShipBooks {

    private ShipBooks() {}

    static String id(Ships.Ship s) {
        return "ship:" + s.id;
    }

    /** Her books, opened the first time they are wanted; null for a ship of the town's. */
    @Nullable
    public static Business book(ServerLevel level, Ships.Ship s) {
        if (s.owner == null || s.home == null) return null;
        Business b = Businesses.of(s.home, id(s));
        if (b == null) {
            b = new Business(id(s), Business.Type.SHIP, s.name);
            b.opened = Businesses.today(level);
            b.owners.add(new Business.Stake(Business.Holder.PLAYER, s.owner, s.ownerName, Business.WHOLE));
            b.markup = 0;
            Businesses.town(s.home).biz.put(b.id, b);
            b.note(b.opened, s.ownerName + "'s " + s.kind.label + " " + s.name + ": her books opened");
        }
        b.name = s.name;
        if (!b.open) b.open = true;
        Businesses.dirty();
        return b;
    }

    /** Takings of hers (freight, her own trade, fares), in coin: into her till and her books. True if she has books to take them. */
    static boolean takings(ServerLevel level, Ships.Ship s, String line, int coin) {
        Business b = book(level, s);
        if (b == null || coin <= 0) return b != null;
        long day = Businesses.today(level), p = coin * 100L;
        Business.Day d = b.today(day);
        b.till += p;
        d.revenue += p;
        d.trans++;
        d.line(line).units += 1;
        d.line(line).revenue += p;
        b.allTime.revenue += p;
        b.allTime.line(line).units += 1;
        b.allTime.line(line).revenue += p;
        Businesses.took(b, d, line.equals("refund") ? Business.Payer.TOWN : Business.Payer.PLAYER);   // [biz7] a player's fare or freight; a town's refund
        Businesses.trade(level, b, d);
        Businesses.dirty();
        return true;
    }

    /** A cost of hers in coin (wages, keep, dues, customs, repairs): out of her till (her credit with the town if it is short). Coin paid. */
    static int cost(ServerLevel level, Ships.Ship s, String what, int coin) {
        Business b = book(level, s);
        if (b == null || coin <= 0) return 0;
        long day = Businesses.today(level), p = coin * 100L;
        long paid = Businesses.payOut(level, s.home, b, p, day);
        if (what.equals("keep") || what.equals("repairs")) Businesses.toTreasury(s.home, paid);   // her berth, stores and yard are the town's
        Business.Day d = b.today(day);
        switch (what) {
            case "wages" -> { d.wages += p; b.allTime.wages += p; }
            case "dues", "customs" -> { d.taxes += p; b.allTime.taxes += p; }
            default -> { d.other += p; b.allTime.other += p; }
        }
        b.note(day, what + " " + Businesses.pence(p) + (paid < p ? " (" + Businesses.pence(p - paid) + " on credit)" : ""));
        Businesses.dirty();
        return (int) (paid / 100);
    }

    /** Her books in a line: this week's takings and costs, her till. */
    public static String words(ServerLevel level, Ships.Ship s) {
        Business b = s.owner == null || s.home == null ? null : Businesses.of(s.home, id(s));
        if (b == null) return "";
        Business.Day w = b.last(Businesses.today(level), 7);
        return "this week took " + Businesses.pence(w.revenue) + ", cost " + Businesses.pence(w.wages + w.other + w.taxes) + "; "
            + Businesses.pence(b.till) + " in her till";
    }

    /** Tests: her earnings booked as a voyage's (Docks.earn). */
    public static void earnForTests(ServerLevel level, Ships.Ship s, int coin) {
        takings(level, s, "freight", coin);                                    // a voyage's coin into her till, as a landing pays it
        Docks.earn(level, s, coin);
    }

    /** Tests: in port (Voyages.arrived): her wages, keep, dues and customs. */
    public static void arrivedForTests(ServerLevel level, Ships.Ship s) {
        Voyages.arrived(level, s);
    }
}
