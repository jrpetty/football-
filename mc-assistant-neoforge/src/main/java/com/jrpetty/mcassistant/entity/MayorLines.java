package com.jrpetty.mcassistant.entity;

import net.minecraft.util.RandomSource;

import java.util.EnumMap;
import java.util.Map;

/**
 * [mayor] What the folk say about a player in the town's government: understated, a little dry, never a speech. Six ways
 * at least of saying each thing, so a town does not repeat itself. "{n}" is the player's name, "{t}" its title, "{town}"
 * the town, "{w}" whatever the line is about.
 */
public final class MayorLines {

    private MayorLines() {}

    public enum Kind {
        TITHE_UP, TITHE_DOWN, WAGES_UP, WAGES_DOWN, HOLIDAY_GLAD, HOLIDAY_SOUR, FESTIVAL, BONUS, APPOINT_GOOD, APPOINT_BAD, LAW_GLAD,
        LAW_SOUR, STEP_DOWN, OATH_CALL, OATH_ASK, OATH_DONE, OATH_CHEER, DEBATE_CHEER, DEBATE_SOUR, DEBATE_OPEN, DEBATE_CLOSE,
        ENDORSE_YES, ENDORSE_NO, ENDORSE_NOBODY, POSTER, SEAT_WON, NO_CONFIDENCE, ABSENT, ARREST, SEAT_ASKED_YES, SEAT_ASKED_NO
    }

    private static final Map<Kind, String[]> LINES = new EnumMap<>(Kind.class);

    static {
        LINES.put(Kind.TITHE_UP, new String[]{ "Up again. I'll start keeping my coins in my boot.", "Lovely. More for the town, less for supper.",
            "I suppose the chain of office doesn't polish itself.", "{t} {n} giveth, and {t} {n} taketh. Mostly taketh.",
            "Another two in the hundred. I'll remember that in the booth.", "Well, I didn't need that coin. Apparently.",
            "Funny how the tithe only ever learns to climb." });
        LINES.put(Kind.TITHE_DOWN, new String[]{ "A lower tithe. I'll believe it when my purse feels it.", "Now that's more like it.",
            "Fewer coins to the town. I can live with that.", "Credit where it's due: that's a decent start, {n}.",
            "I may buy myself something frivolous. A second loaf.", "Well. That's put a spring in the market." });
        LINES.put(Kind.WAGES_UP, new String[]{ "Better wages. Somebody pinch me.", "I'll not say no to that.",
            "A raise. I'll try not to spend it all on cake.", "Good. We work hard enough.", "That's the first sensible thing I've heard all week.",
            "Hm. Who's paying for it, mind?" });
        LINES.put(Kind.WAGES_DOWN, new String[]{ "Wages cut. Belts in, then.", "I'll work a bit slower to match, shall I?",
            "So the purse is ours to tighten, not the hall's.", "That's a fine way to thank folk.", "I'll be telling my mother about this.",
            "Less pay, same hours. Marvellous." });
        LINES.put(Kind.HOLIDAY_GLAD, new String[]{ "A day off? I may weep.", "Tomorrow, then. I know exactly how little I'll do.",
            "Finally, someone in that hall with sense.", "I'll see you at the tavern. Not early.", "A holiday. I'd forgotten the word.",
            "Right. I'm going fishing and nobody can stop me." });
        LINES.put(Kind.HOLIDAY_SOUR, new String[]{ "A holiday. With the larder like this.", "And who minds the shop? The cat?",
            "Lovely for some. The work doesn't take the day off.", "A day off is a day's takings lost, {n}.",
            "Fine. I'll do tomorrow's work today, then.", "I'll rest when the stores are full, thank you." });
        LINES.put(Kind.FESTIVAL, new String[]{ "A feast on the town's purse. I won't argue.", "Bunting! Somebody fetch the bunting.",
            "I'll wear my good hat.", "Now that's money well spent, I'd say.", "A festival. {n} knows the way to a vote.",
            "I hope there's pie. There'd better be pie." });
        LINES.put(Kind.BONUS, new String[]{ "Coin for the watch. Fair enough; they earn it.", "The guards will be insufferable now.",
            "Good. Safe streets don't come free.", "I'll sleep the better for it.", "About time someone noticed the lads on the wall.",
            "As long as they still turn up at night." });
        LINES.put(Kind.APPOINT_GOOD, new String[]{ "{w}? Good choice, that.", "Couldn't have picked better myself.",
            "{w} will do it properly. Always does.", "Well, someone sensible, for once.", "I'll drink to {w}.", "That'll do nicely." });
        LINES.put(Kind.APPOINT_BAD, new String[]{ "{w}? Really? Of all of us?", "{w} couldn't find the well in daylight.",
            "I suppose somebody had to be picked.", "Interesting. In the way a leak is interesting.", "Well, it's not my town. Oh, wait.",
            "We'll see how long that lasts." });
        LINES.put(Kind.LAW_GLAD, new String[]{ "Sensible. I'll allow it.", "That's the way it ought to be.", "Good law, that.",
            "About time somebody wrote it down.", "I can get behind that.", "Right and proper." });
        LINES.put(Kind.LAW_SOUR, new String[]{ "Another rule. Just what we were short of.", "And who asked for that?",
            "I'll be breaking that one by Tuesday.", "That'll go down like a cold pie.", "Somebody's been reading too many law-books.",
            "Hmph. They'd have us ask permission to sneeze." });
        LINES.put(Kind.STEP_DOWN, new String[]{ "Steps down, does {n}. Can't say I saw that coming.", "Gracefully done, I'll give {n} that.",
            "Well. The chair's cold already.", "Off to a quieter life, then. Lucky thing.", "At least they went before they were pushed.",
            "A decent innings." });
        LINES.put(Kind.OATH_CALL, new String[]{ "Hats off, please. {n}, step up.", "Quiet at the back. {n}, if you would.",
            "Right then. Everyone who's coming is here. {n}?", "Gather round. This won't take long, I promise. {n}, forward.",
            "Let's do this properly. {n}, come and stand by the board.", "Folk of {town}: your new {t}. {n}, step up." });
        LINES.put(Kind.OATH_ASK, new String[]{ "Do you swear to serve {town} fairly, to keep its peace and its purse, and to listen even when it's dull?",
            "Will you govern {town} honestly, mind its stores, and answer to the folk who put you there?",
            "Do you promise to serve every one of us, the ones who voted for you and the ones who didn't?",
            "Will you keep {town}'s laws, spend its coin as if it were your own, and not as if it were your own?",
            "Do you swear to do right by {town}, and to own up when you don't?",
            "Will you keep your promises, or at least most of them, and tell us when you can't?" });
        LINES.put(Kind.OATH_DONE, new String[]{ "Then you're our {t}. Mind the chain; it's older than you are.", "Then it's done. Congratulations, {t} {n}. Sorry.",
            "That's that. {t} {n}, the seal's yours. Don't lose it.", "Good. Welcome to the worst job in {town}, {t}.",
            "Done, and witnessed. {town}, your {t}.", "Right. The town's yours, {n}. Try to give it back in one piece." });
        LINES.put(Kind.OATH_CHEER, new String[]{ "Hear, hear!", "Good luck, {n}!", "Speech! Actually, no. Keep it short.", "Well done, {t}.",
            "About time!", "Three cheers, then. Well, one." });
        LINES.put(Kind.DEBATE_OPEN, new String[]{ "Right. A debate, at the board. Candidates, keep it civil and keep it short.",
            "Welcome, all. Three questions; answers from the heart, or at least from the head.",
            "Gather round. Our candidates will now disagree with each other in public.",
            "Settle down. We'll hear the candidates, and then we'll all go home and argue about it.",
            "The board is open. Candidates, the folk are listening. Mostly.", "Let's begin. No heckling until the second question." });
        LINES.put(Kind.DEBATE_CLOSE, new String[]{ "That's the last question. On the night, I'd say {w} had the better of it.",
            "Thank you all. The folk will make up their own minds, but {w} won the room.", "And that's time. I think {w} gave them most to chew on.",
            "We'll leave it there. If you asked me, which nobody did, {w} edged it.", "Thank you. {w} carried the board tonight, I'd say.",
            "That's all. Go home, sleep on it. {w} did well." });
        LINES.put(Kind.DEBATE_CHEER, new String[]{ "Hear, hear!", "That's the stuff.", "Now we're talking.", "Yes! That.", "Finally, some sense.",
            "Well said." });
        LINES.put(Kind.DEBATE_SOUR, new String[]{ "And who pays for that?", "Pull the other one.", "Words are cheap.", "Hmph.",
            "That's not what we need and you know it.", "I've heard better from the pigs." });
        LINES.put(Kind.ENDORSE_YES, new String[]{ "Yes. I'll put my name to you, {n}. Don't make me regret it.",
            "All right. You have my backing, for what it's worth.", "I'll tell folk you're sound. Try to be.",
            "You stand for what I care for. You have it.", "Fine. My name's yours. I'll be watching.", "I'll vouch for you. Once." });
        LINES.put(Kind.ENDORSE_NO, new String[]{ "Not yet. I don't know you well enough.", "I'd rather not put my name to anyone just yet.",
            "Ask me again when you've done something.", "You and I don't care for the same things, {n}. No.",
            "I've my own reasons for keeping out of it.", "No offence, but no." });
        LINES.put(Kind.ENDORSE_NOBODY, new String[]{ "Me? Nobody listens to me. Ask a councillor.", "I'm flattered, but my word won't move a vote.",
            "Ask someone the town listens to. The masters, the council, the club captains.", "I'm nobody's idea of a kingmaker.",
            "My backing's worth about a turnip. Try the council.", "Folk don't vote my way; they barely let me choose the soup." });
        LINES.put(Kind.POSTER, new String[]{ "Another poster. The square looks like a noticeboard.", "Nice lettering, that.", "Vote {n}, is it? I'll think about it.",
            "Who stands there and reads those? I do, apparently.", "At least it's covering the crack in that wall.", "Bold of them." });
        LINES.put(Kind.SEAT_WON, new String[]{ "A seat on the council, {n}. Try to stay awake through the meetings.", "Councillor {n}. Has a ring to it.",
            "Welcome to the council. The biscuits are terrible.", "You're on the council. Congratulations, and condolences.",
            "A councillor. Mind you read the papers before the vote.", "One step up. Don't trip." });
        LINES.put(Kind.NO_CONFIDENCE, new String[]{ "The council's had enough, then.", "No confidence. Can't say I'm surprised.",
            "Well. That's the end of that.", "They'll be writing about this in the gazette.", "It was coming.", "Out, then. Next." });
        LINES.put(Kind.ABSENT, new String[]{ "Where's {n}, then? Haven't seen them in days.", "The {t}'s gone walkabout again.",
            "The steward's running things. Not that anyone asked us.", "Is {n} still our {t}? Just checking.",
            "Leading from afar, apparently. Very far.", "I'd vote for the steward, if I'm honest." });
        LINES.put(Kind.ARREST, new String[]{ "The {t}, in irons. I never.", "Well, I always said.", "There goes the chain of office.",
            "That'll be in the gazette by morning.", "Didn't see that coming. Actually, I did.", "So much for the oath." });
        LINES.put(Kind.SEAT_ASKED_YES, new String[]{ "We've talked it over. Take the seat.", "Aye. Sit with us.", "The vote's yours. Welcome.",
            "Very well. You've earned a chair.", "Yes. We'll see what you make of it.", "Agreed. Mind the rules; there are a lot." });
        LINES.put(Kind.SEAT_ASKED_NO, new String[]{ "Not yet. Come back when the town knows you better.", "We voted. Not this time.",
            "No. It's nothing personal. Mostly.", "We're not ready to give you a seat.", "Ask again in a while.", "The answer's no, for now." });
    }

    /** One way of saying it, filled in. */
    public static String say(RandomSource r, Kind k, String name, String title, String town, String what) {
        String[] all = LINES.get(k);
        String s = all[r.nextInt(all.length)];
        String t = title.isEmpty() ? "" : Character.toUpperCase(title.charAt(0)) + title.substring(1);
        return s.replace("{n}", name).replace("{t}", t).replace("{town}", town).replace("{w}", what);
    }

    /** How many ways there are of saying it (the tests hold every kind to six). */
    public static int ways(Kind k) {
        return LINES.get(k).length;
    }
}
