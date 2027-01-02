package com.jrpetty.mcassistant.entity;

import javax.annotation.Nullable;

/**
 * [harbour] The kinds of ship a town's harbour sees, smallest first. Each has its own build (ShipDesign), its own hold, crew,
 * speed, cost and work, and wants a harbour of a certain size (Port.Tier) to lie at and a yard to be built in.
 *
 * <ul>
 * <li><b>Skiff</b>: the game's own rowing boat. The ferry and the fishing boats of a small town are skiffs (Ferries, Fleet);
 *     it is listed here so the Harbour page can name it, and is never built as blocks.</li>
 * <li><b>Fishing smack</b>: ten blocks, one mast and a square sail, an open well for the catch. The fleet of a harbour with a
 *     stone quay lies alongside in smacks.</li>
 * <li><b>Cutter</b>: fifteen blocks, one tall mast with a fore-and-aft mainsail and a jib, a little hold under a flush deck.
 *     Fast: couriers, small urgent loads, a passage for one or two.</li>
 * <li><b>Merchant brig</b>: twenty-two blocks, two square-rigged masts, a hold under a gun deck, a cabin aft. The trade's
 *     workhorse.</li>
 * <li><b>Merchantman</b>: an English trading ship of the old kind, thirty-four blocks from the rudder to the end of her
 *     bowsprit, three masts, a raised quarterdeck with the wheel over the captain's cabin, a forecastle over the galley, a
 *     lower deck and a deep hold. Wants a deep-water port.</li>
 * </ul>
 */
public enum ShipClass {
    //       label            length beam draught masts holds crew cook speed  planks logs wool iron coins days tier
    SKIFF("skiff", "a rowing boat", 3, 1, 0, 0, 0, 1, false, 0.10, 5, 0, 0, 0, 2, 0, 1,
        "the ferry and the fishing boats: short hops across the water"),
    SMACK("fishing smack", "a fishing smack", 11, 5, 2, 1, 2, 2, false, 0.16, 96, 8, 12, 2, 40, 2, 3,
        "a fishing boat for the fleet: a day out on the banks and home with the catch"),
    CUTTER("cutter", "a cutter", 16, 5, 3, 1, 4, 3, false, 0.28, 180, 14, 24, 4, 90, 3, 3,
        "fast and light: couriers, small urgent loads, a passage for two"),
    BRIG("merchant brig", "a merchant brig", 23, 7, 4, 2, 10, 5, true, 0.20, 420, 32, 64, 10, 260, 5, 3,
        "the trade's workhorse: two masts, a good hold, the regular runs to the neighbouring ports"),
    MERCHANTMAN("merchantman", "a merchantman", 35, 9, 5, 3, 22, 8, true, 0.18, 900, 64, 160, 24, 720, 8, 4,
        "a great English trading ship: three masts, two decks and a deep hold, for the long runs");

    public final String label, article;
    /** Overall length (rudder to bowsprit), beam (across at its widest) and draught (blocks of water she needs). */
    public final int length, beam, draught;
    public final int masts;
    /** How many chests and barrels her hold has (her cargo). */
    public final int holds;
    /** Her crew, captain included; whether she carries a cook. */
    public final int crew;
    public final boolean cook;
    /** Blocks a tick under full sail. */
    public final double speed;
    /** What the yard wants for her: planks, logs (masts and keel), wool (sails), iron (fittings, anchors), coin (wages). */
    public final int planks, logs, wool, iron, coins;
    /** Days the yard takes over her. */
    public final int yardDays;
    /** The harbour tier she wants (Port.Tier ordinal + 1). */
    public final int tier;
    public final String purpose;

    ShipClass(String label, String article, int length, int beam, int draught, int masts, int holds, int crew, boolean cook, double speed,
              int planks, int logs, int wool, int iron, int coins, int yardDays, int tier, String purpose) {
        this.label = label;
        this.article = article;
        this.length = length;
        this.beam = beam;
        this.draught = draught;
        this.masts = masts;
        this.holds = holds;
        this.crew = crew;
        this.cook = cook;
        this.speed = speed;
        this.planks = planks;
        this.logs = logs;
        this.wool = wool;
        this.iron = iron;
        this.coins = coins;
        this.yardDays = yardDays;
        this.tier = tier;
        this.purpose = purpose;
    }

    /** Is she built of blocks at a yard (everything but the skiff)? */
    public boolean built() {
        return this != SKIFF;
    }

    /** Coin a week to keep her: wages aside, her caulking, her canvas and her cordage. */
    public int upkeep() {
        return Math.max(1, coins / 40);
    }

    /** "Merchant brig" with a capital. */
    public String title() {
        return Character.toUpperCase(label.charAt(0)) + label.substring(1);
    }

    @Nullable
    public static ShipClass byName(@Nullable String s) {
        if (s == null) return null;
        for (ShipClass c : values()) if (c.name().equalsIgnoreCase(s)) return c;
        return null;
    }
}
