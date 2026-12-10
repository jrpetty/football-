package com.jrpetty.mcassistant.entity;

import net.minecraft.util.RandomSource;

/**
 * [citizen2] What the folk say as a page of the player's opens from talk, or as a citizen's business is done: dry, short,
 * and never the same twice running (six or more of each).
 */
public final class CitizenLines {

    private CitizenLines() {}

    static final String[] TRADE_DESK = {
        "The trade desk. Contracts, orders, routes. Try not to corner the market in bread.",
        "Here's what the town's buying and selling. Read the prices before you get ideas.",
        "Business with the whole town? Bold. Here's the desk.",
        "Contracts on the left, routes on the right, ruin somewhere in the middle. Have a look.",
        "The town signs here. Mind the small print; there isn't any, which is worse.",
        "Everything the town wants and everything it'll sell. Mostly cobblestone.",
        "Fancy yourself a merchant? Here's where merchants start.",
    };

    static final String[] PARDON_ASKED = {
        "A pardon? You can ask. Asking's free. It goes on the leader's desk.",
        "I'll see it's put to the leader. Don't hold your breath; hold your tongue.",
        "Petition's in. The leader reads them over breakfast, when it reads them.",
        "Asked for mercy, have you? It's on the desk now. Look sorry.",
        "Your plea's with the leader. I'd practise looking reformed.",
        "It's written down and passed up. That's as far as I go.",
    };

    static final String[] PARDON_GIVEN = {
        "Pardoned. Don't make it a habit; the leader won't.",
        "You're free. The cell's been aired for the next one.",
        "A pardon. Some of us had money on you serving the lot.",
        "Off you go, then. Lightly, if you please.",
        "Let off. Mind you thank the leader; it's a small town.",
        "Free as a bird. A watched bird.",
    };

    static final String[] PARDON_REFUSED = {
        "No pardon. The sentence stands, and so do you, for a while yet.",
        "The leader read your plea and said no. Briefly.",
        "Refused. Mercy's a busy woman this week.",
        "No luck. Serve it out and come back wiser.",
        "The answer's no. You can ask again when you've done something worth pardoning.",
        "Turned down. At least they read it.",
    };

    static final String[] YOUR_SAY = {
        "Your say? Everyone has one. Here's where it goes.",
        "Speak your mind. On paper, ideally; it's quieter.",
        "The town listens. Not always, but it listens.",
        "Suggestions, gifts, grumbles about the taxes. All welcome, some read.",
        "Have your say. The council will have its own afterwards.",
        "Here. Put your opinions where the town can find them.",
    };

    static String tradeDesk(RandomSource r) {
        return FolkTalk.pick(r, TRADE_DESK);
    }

    static String pick(RandomSource r, String[] lines) {
        return FolkTalk.pick(r, lines);
    }
}
