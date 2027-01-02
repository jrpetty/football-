package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.UUID;

/**
 * [harbour] A player's stake in the town's ships: a share bought in one of its merchant ships (a part of her worth paid into
 * the town's treasury, for so many in the hundred of every coin she earns), or a ship of his own commissioned at the yard
 * (all of her earnings his). What she earns him is kept for him in the harbour's books and drawn at the Harbour page; a ship
 * of his own is his business, and her earnings are booked as its takings when he keeps one (Businesses).
 */
public final class ShipShares {

    private ShipShares() {}

    /** The most of a town's ship its players may hold between them (the town keeps the rest). */
    static final int MOST = 49, SHARE = 10;

    static void owe(UUID player, int coin) {
        Ships.Book b = Ships.book(null);
        if (b == null || coin == 0) return;
        b.owed.merge(player, coin, Integer::sum);
        if (b.owed.get(player) <= 0) b.owed.remove(player);
        b.setDirty();
    }

    /** What is owed him now. */
    public static int owed(ServerLevel level, UUID player) {
        Ships.Book b = Ships.book(level);
        return b == null ? 0 : b.owed.getOrDefault(player, 0);
    }

    /** Draw what is owed him: coin into his pack. How much. */
    public static int draw(ServerLevel level, ServerPlayer p) {
        Ships.Book b = Ships.book(level);
        if (b == null) return 0;
        int n = b.owed.getOrDefault(p.getUUID(), 0);
        if (n <= 0) return 0;
        b.owed.remove(p.getUUID());
        b.setDirty();
        Earnings.giveCoins(p, n);
        return n;
    }

    /** The price of a tenth of her. */
    public static int sharePrice(Ships.Ship s) {
        return Math.max(4, s.kind.coins * SHARE / 100);
    }

    /** Why he may not buy a share in her ("" if he may). */
    public static String cannot(Ships.Ship s, ServerPlayer p) {
        if (s.owner != null) return "she is " + s.ownerName + "'s own";
        if (s.state == Ships.State.WRECKED) return "she was lost";
        int held = 0;
        for (int v : s.shares.values()) held += v;
        if (held + SHARE > MOST) return "the town keeps the rest of her";
        return "";
    }

    /** Buy a tenth of her: the price into the town's treasury. "" or why not. */
    public static String buy(ServerLevel level, Ships.Ship s, ServerPlayer p) {
        String no = cannot(s, p);
        if (!no.isEmpty()) return no;
        int price = sharePrice(s);
        if (!Civics.takeCoins(p, price)) return "a share is " + price + " coin";
        Ledger.addCoins(s.home, price);
        s.shares.merge(p.getUUID(), SHARE, Integer::sum);
        Ships.log(s, level.getDayTime() / 24000L, p.getName().getString() + " bought a share in her");
        Ships.dirty();
        return "";
    }
}
