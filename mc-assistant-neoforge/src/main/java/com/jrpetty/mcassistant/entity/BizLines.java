package com.jrpetty.mcassistant.entity;

import java.util.Locale;

/**
 * [biz7] The words of a business's "How it earns" page (BizReckon): its one-line verdicts and its short "why" on the
 * town's list, dry and in a few forms each, the form picked by the business and the day (the page reads the same all
 * day, and differently tomorrow). Every number in them is the reckoning's, out of its books.
 */
final class BizLines {

    private BizLines() {}

    /** One of the forms, by the seed; the args by position (%1$s...), so every form may use them in its own order. */
    static String pick(long seed, String[] forms, Object... args) {
        String f = forms[(int) Math.floorMod(seed, (long) forms.length)];
        return String.format(Locale.ROOT, f, args);
    }

    // ------------------------------------------------------------------ the bottom line

    /** In profit. 1 a day, 2 the ware that does most of it (plural, lower case), 3 the week's net. */
    static final String[] PROFIT = {
        "Making %1$s a day, most of it on %2$s.",
        "%1$s a day clear once the stock, the hands and the rent are paid; %2$s does most of it.",
        "In profit: %3$s this week, %1$s a day, mainly %2$s.",
        "Clearing %1$s a day, on the strength of its %2$s.",
        "%1$s a day to the good after everything, on the back of %2$s.",
        "Pays its way and %1$s a day over, the most of it from %2$s.",
    };

    /** A loss, the wages over the margin. 1 a day, 2 the ratio, 3 since (" since X was taken on" or ""). */
    static final String[] LOSS_WAGES = {
        "Losing %1$s a day: wages are %2$s× the gross margin%3$s.",
        "%1$s a day down: the hands cost %2$s× what the counter clears%3$s.",
        "The wages sink it: %2$s× the gross margin, %1$s a day lost%3$s.",
        "Losing %1$s a day. Pay runs at %2$s× what the goods leave over%3$s.",
        "%1$s a day short: %2$s× as much goes out in wages as the sales clear%3$s.",
        "Wages outrun the margin %2$s to 1%3$s; %1$s a day lost.",
    };

    /** A loss, too little trade for its fixed costs. 1 a day, 2 took, 3 needed, 4 short by. */
    static final String[] LOSS_THIN = {
        "Losing %1$s a day: it took %2$s, and needs %3$s a week to stand still.",
        "%1$s a day down: takings of %2$s against the %3$s its fixed costs want.",
        "Not enough trade: %2$s in, %3$s needed to cover the fixed costs; %1$s a day lost.",
        "Short by %4$s a week: the rent and the hands want %3$s of takings, and it took %2$s.",
        "Losing %1$s a day. The counter took %2$s; break-even is %3$s.",
        "%1$s a day lost: %4$s more takings a week would see it square.",
    };

    /** A loss on a ware sold under its cost. 1 a day, 2 the ware, 3 its cost each, 4 its price each. */
    static final String[] LOSS_UNDER = {
        "Losing %1$s a day: %2$s costs it %3$s and sells for %4$s.",
        "%2$s goes out under cost (%3$s to have, %4$s to the buyer); %1$s a day down.",
        "Every %2$s sold loses money: %3$s in, %4$s out. %1$s a day.",
        "Losing %1$s a day, and the %2$s is part of it: dearer to stock (%3$s) than it sells (%4$s).",
        "%1$s a day short. %2$s at %4$s doesn't cover its %3$s cost.",
        "Selling %2$s at %4$s that cost %3$s: %1$s a day lost.",
    };

    /** A loss, the cause being its other costs (rent, taxes, losses). 1 a day, 2 the cost, 3 its share of takings. */
    static final String[] LOSS_COST = {
        "Losing %1$s a day: %2$s alone takes %3$d%% of the takings.",
        "%1$s a day down; %2$s comes to %3$d%% of what it takes.",
        "The %2$s does it: %3$d%% of takings, and %1$s a day lost.",
        "Losing %1$s a day. %3$d%% of the till goes on %2$s.",
        "%1$s a day short, %2$s eating %3$d%% of takings.",
        "Out of pocket by %1$s a day; %2$s is %3$d%% of the takings.",
    };

    /** Nothing taken. 1 its costs this week. */
    static final String[] NO_TRADE = {
        "Nothing through the till this week; %1$s of costs went out regardless.",
        "Not a sale this week. Its costs ran on: %1$s.",
        "No takings, and %1$s of rent, wages and the rest paid all the same.",
        "The counter took nothing this week; the books show %1$s going out.",
        "A dead week: nothing sold, %1$s spent.",
        "No buyers this week. %1$s of costs, nothing against them.",
    };

    /** About even. 1 the net, 2 the takings. */
    static final String[] EVEN = {
        "About square: %2$s taken, %1$s left once it's all paid.",
        "Breaking even, near enough: %1$s on %2$s of takings.",
        "Neither up nor down to speak of: %1$s on %2$s.",
        "It covers its costs and not much more: %1$s on takings of %2$s.",
        "Level: %2$s in, everything paid, %1$s over.",
        "Holding its own: %1$s net on %2$s.",
    };

    // ------------------------------------------------------------------ where the money comes from

    /** One ware carries it. 1 the ware, 2 its share of takings, 3 its margin, 4 the ware (plural, lower case). */
    static final String[] CARRIES = {
        "%1$s pays the wages: %2$d%% of takings at %3$d%% margin.",
        "%1$s carries it: %2$d%% of what comes in, at %3$d%% margin.",
        "Most of the till is %4$s: %2$d%% of takings, %3$d%% of each sale kept.",
        "%1$s is the trade here: %2$d%% of takings at %3$d%% margin.",
        "Take away the %4$s and there's little left: %2$d%% of takings, at %3$d%% margin.",
        "It lives on %4$s: %2$d%% of takings at %3$d%% margin.",
    };

    /** It sells one thing. 1 the ware (plural, lower case), 2 its margin, 3 its takings. */
    static final String[] SOLE = {
        "It sells %1$s and little else: %3$s this week at %2$d%% margin.",
        "A one-line trade: %1$s, %3$s of takings, %2$d%% kept on each.",
        "All of it is %1$s: %3$s taken at %2$d%% margin.",
        "Nothing on the books but %1$s: %3$s, at %2$d%% margin.",
        "%3$s of %1$s this week and nothing else; it keeps %2$d%% of each sale.",
        "Its whole trade is %1$s: %3$s at %2$d%% margin.",
    };

    /** No one ware carries it. 1 the first, 2 the second (plural, lower case), 3 their share together. */
    static final String[] SPREAD = {
        "No one ware carries it: %1$s and %2$s together are %3$d%% of takings.",
        "A spread trade: %1$s and %2$s bring in %3$d%% between them.",
        "%1$s and %2$s lead, with %3$d%% of takings between them.",
        "Takings come from all over: the top two, %1$s and %2$s, are %3$d%%.",
        "Its best two, %1$s and %2$s, make %3$d%% of takings; the rest is the long tail.",
        "%3$d%% from %1$s and %2$s; the rest from everything else on the shelf.",
    };

    /** The most margin on the least takings, worth a word. 1 the ware, 2 its share of takings, 3 its share of the margin. */
    static final String[] EARNER = {
        "%1$s is %2$d%% of takings but %3$d%% of the margin.",
        "Pound for pound %1$s earns best: %3$d%% of the margin from %2$d%% of takings.",
        "%1$s punches above itself: %2$d%% of sales, %3$d%% of what's kept.",
        "The money's in %1$s: %3$d%% of the margin on %2$d%% of takings.",
        "%1$s: a small part of takings (%2$d%%), a big part of the margin (%3$d%%).",
        "Little %1$s sold (%2$d%% of takings), but it leaves %3$d%% of the margin.",
    };

    // ------------------------------------------------------------------ why

    /** Sales missed for want of it on the shelf. 1 the ware (plural, lower case), 2 how many, 3 about so much takings. */
    static final String[] MISSED = {
        "Ran out of %1$s %2$d times this week: about %3$s of takings went elsewhere.",
        "%2$d buyers came for %1$s and found none: roughly %3$s not taken.",
        "Short of %1$s: %2$d sales missed, about %3$s.",
        "The %1$s ran out: %2$d missed sales, around %3$s of takings.",
        "Empty shelf: %2$d asked for %1$s and went without (%3$s, near enough).",
        "%3$s or so walked out the door: %2$d asked for %1$s after the last had gone.",
    };

    /** A rival cheaper. 1 the rival, 2 the ware (plural, lower case), 3 its price, 4 how much under, 5 ours. */
    static final String[] RIVAL = {
        "%1$s sells %2$s at %3$s, %4$d%% under its %5$s.",
        "Undercut on %2$s: %1$s asks %3$s against its %5$s.",
        "%1$s has %2$s for %3$s; it asks %5$s. Buyers do the sums.",
        "On %2$s it's dearer than %1$s by %4$d%% (%5$s to %3$s).",
        "Competition on %2$s: %1$s at %3$s, %4$d%% cheaper.",
        "%1$s takes the trade in %2$s at %3$s, %4$d%% below.",
    };

    /** An input dearer. 1 the input (plural, lower case), 2 by how much, 3 now, 4 before. */
    static final String[] INPUT_UP = {
        "Its %1$s cost %2$d%% more than a week ago (%4$s to %3$s a piece).",
        "Dearer %1$s: up %2$d%% on last week, %3$s a piece.",
        "Its %1$s went from %4$s to %3$s a piece this week.",
        "Paying %2$d%% more for %1$s than last week.",
        "Up %2$d%% at the supplier: %1$s at %3$s, against %4$s.",
        "The %1$s bill went up: %3$s a piece against %4$s last week.",
    };

    /** An input cheaper. 1 the input (plural, lower case), 2 by how much, 3 now, 4 before. */
    static final String[] INPUT_DOWN = {
        "Its %1$s cost %2$d%% less than a week ago (%4$s to %3$s a piece).",
        "Cheaper %1$s: down %2$d%% on last week, %3$s a piece.",
        "Its %1$s came down from %4$s to %3$s a piece.",
        "Paying %2$d%% less for %1$s than last week.",
        "Down %2$d%% at the supplier: %1$s at %3$s, against %4$s.",
        "The %1$s bill eased: %3$s a piece against %4$s last week.",
    };

    // ------------------------------------------------------------------ the town's list

    /** The list's why: one ware. 1 the ware, 2 its share, 3 the ware (plural, lower case). */
    static final String[] SHORT_CARRIES = {
        "%1$s pays for it: %2$d%% of takings",
        "Lives on %3$s (%2$d%%)",
        "%1$s is %2$d%% of the till",
        "Mostly %3$s: %2$d%% of takings",
        "%1$s carries it, %2$d%%",
        "%2$d%% of takings from %3$s",
    };

    /** The list's why: wages over the margin. 1 the ratio. */
    static final String[] SHORT_WAGES = {
        "Wages %1$s× the margin",
        "Hands cost %1$s× what it clears",
        "Pay outruns the margin, %1$s to 1",
        "Wages eat the margin (%1$s×)",
        "Overstaffed for its trade: %1$s×",
        "Margin can't carry the wages: %1$s×",
    };

    /** The list's why: too little trade. 1 the share of break-even it reached. */
    static final String[] SHORT_THIN = {
        "Takings %1$d%% of break-even",
        "Too few buyers: %1$d%% of break-even",
        "Trade short of its costs (%1$d%%)",
        "Needs more custom: at %1$d%% of break-even",
        "Fixed costs outrun takings: %1$d%%",
        "Not enough through the till (%1$d%%)",
    };

    /** The list's why: sold out. 1 the ware (plural, lower case), 2 how many missed. */
    static final String[] SHORT_MISSED = {
        "Runs out of %1$s: %2$d missed",
        "%2$d sales of %1$s missed",
        "Short of %1$s (%2$d missed)",
        "Empty of %1$s %2$d times",
        "Sells out of %1$s: %2$d turned away",
        "Can't keep %1$s in: %2$d missed",
    };

    /** The list's why: nothing sold. */
    static final String[] SHORT_NONE = {
        "No trade this week",
        "Nothing sold this week",
        "Quiet: no sales",
        "No takings this week",
        "Not a sale all week",
        "Idle this week",
    };

    /** The list's why: a day's profit. 1 a day. */
    static final String[] SHORT_STEADY = {
        "Steady: %1$s a day clear",
        "%1$s a day after costs",
        "Pays its way, %1$s a day",
        "Clears %1$s a day",
        "In profit by %1$s a day",
        "%1$s a day to the good",
    };
}
