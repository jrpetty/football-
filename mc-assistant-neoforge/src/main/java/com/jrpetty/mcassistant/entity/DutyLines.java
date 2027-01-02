package com.jrpetty.mcassistant.entity;

import net.minecraft.util.RandomSource;

import java.util.EnumMap;
import java.util.Map;

/**
 * [mayorduty] What the folk say about the leader's job being done (or not): the docket's rulings, the standing duties, the
 * town's troubles. Dry and understated, never a cheer squad; six ways at least to say each thing (MayorDutyGameTests holds
 * every kind to it). {n} the leader's name, {t} the title, {town} the town, {w} what it is about.
 */
public final class DutyLines {

    private DutyLines() {}

    public enum Kind {
        RULED_FOR, RULED_AGAINST, SPLIT, PETITION_YES, PETITION_NO, TO_COUNCIL, PARDON, NO_PARDON, STEWARD_CALL, IGNORED, RIBBON,
        RIBBON_CHEER, WEDDING, FUNERAL, BABY, CHAIR, MISSED_DUTY, HEARD, INSPECTED, DEFICIT, TROUBLE, TROUBLE_SOLVED, TROUBLE_FAILED,
        STRIKE, HUNGRY, SICK, NEGLECT, PRAISE, RECALL_PETITION, AWAY, WELCOME_BACK, REPLY_GOOD, REPLY_SOUR
    }

    private static final Map<Kind, String[]> LINES = new EnumMap<>(Kind.class);

    static {
        LINES.put(Kind.RULED_FOR, new String[]{ "{t} {n} saw it my way. I'll try not to look smug.", "Fair's fair. And that was fair.",
            "Well. Somebody in that hall can read a boundary.", "I won, which I'm told is the same as being right.", "I'll not argue with that ruling. Funny, that.",
            "{n} heard me out. That's more than I expected.", "Settled, and in my favour. I'll buy the next round." });
        LINES.put(Kind.RULED_AGAINST, new String[]{ "Ruled against me. I'll remember the face.", "So that's justice, is it. Noted.",
            "{n} took their side. Of course.", "I'll live. Not happily, but I'll live.", "Well, I've lost a fence and gained an opinion.",
            "Next election, {n}. Just saying.", "I'll be appealing to my mother. She'll take my side." });
        LINES.put(Kind.SPLIT, new String[]{ "Half each. Nobody's pleased, so it must be right.", "Split down the middle. Like the fence.",
            "We both lost a bit. Very statesmanlike.", "A compromise. I hate those.", "{n} cut it in two. Neat, I'll give them that.",
            "Neither of us got what we wanted. Remarkable work." });
        LINES.put(Kind.PETITION_YES, new String[]{ "They said yes to {w}. I'll believe it when I can stand on it.", "{w}, granted. Somebody listens.",
            "We asked for {w}, and the hall paid for it. Mark the date.", "Good. {w} at last.", "{t} {n} signed for {w}. I may have misjudged them.",
            "The treasury's lighter and the street's better. Fair trade." });
        LINES.put(Kind.PETITION_NO, new String[]{ "No to {w}. Of course it's no.", "Turned down. We'll ask again louder.",
            "{n} hasn't walked down our street in the dark, clearly.", "So {w} isn't worth the coin. Lovely.", "Refused. I've had warmer welcomes from geese.",
            "No it is. I'll remember it's no." });
        LINES.put(Kind.TO_COUNCIL, new String[]{ "Sent to the council. That's a polite way of saying later.", "The council can have it, then. They love a vote.",
            "Put to the council. Brave, or idle. Hard to say.", "Council's turn. I'll bring a cushion.", "{n} passed it along. Someone has to decide eventually.",
            "Another matter for the council. They'll be thrilled." });
        LINES.put(Kind.PARDON, new String[]{ "Pardoned. The stocks will miss them.", "Let off. Some of us would have liked a turn with the cabbages.",
            "{t} {n} is soft. Or kind. One of those.", "A pardon. Well, it's the season for it, apparently.", "Out already? I'll lock my shed.",
            "Mercy from the hall. It does happen." });
        LINES.put(Kind.NO_PARDON, new String[]{ "No pardon. The court said what it said.", "They'll serve it, then. As they should.",
            "{n} let the sentence stand. Quite right.", "No mercy today. I approve, mostly.", "The law's the law. Even on a Tuesday.",
            "Left to serve their time. Nobody's weeping." });
        LINES.put(Kind.STEWARD_CALL, new String[]{ "The steward decided it. {n} was elsewhere. Again.", "We got the steward's ruling. It'll do. Barely.",
            "Who signed this? The steward. Where's {n}?", "The steward does their best. Their best is middling.", "Decided by the deputy. Feels like being served by the understudy.",
            "With {n} away, the steward muddles through." });
        LINES.put(Kind.IGNORED, new String[]{ "Nobody answered. So that's how much it mattered.", "We asked the hall. The hall said nothing.",
            "It sat on the desk till it went stale. Like the bread.", "Ignored. I'm getting used to it.", "{n} never got round to {w}. Busy, I'm sure.",
            "We waited. We stopped waiting." });
        LINES.put(Kind.RIBBON, new String[]{ "I declare {w} open. Mind the step.", "{w} is open. It took a while, it'll last longer.",
            "With thanks to the hands that built it: {w} is open.", "There. {w} is the town's. Go on in.", "Open. Try not to scuff it on the first day.",
            "{w}, open, and paid for. Both rare." });
        LINES.put(Kind.RIBBON_CHEER, new String[]{ "Very nice. Can we go in now?", "It's a fine ribbon. Was.", "Hear, hear. Short speech, too.",
            "Well done, the builders.", "I'd have cut it straighter. Still.", "That's a good morning's work by somebody." });
        LINES.put(Kind.WEDDING, new String[]{ "By the power the town lends me, you're wed. Try to be kind.", "Done and sealed. The rest is up to you two.",
            "Married. The paperwork alone deserves a toast.", "There. Wed in front of all of us. No taking it back now.",
            "May your roof hold and your arguments be short.", "You're married. Please don't make me do this twice." });
        LINES.put(Kind.FUNERAL, new String[]{ "{w} was one of ours. We'll miss them.", "A quiet word for {w}. They'd have hated the fuss.",
            "The town's smaller today. {w} is gone.", "{w} did their work and kept their word. That's a life.", "We'll remember {w}. Most of us fondly.",
            "Rest well, {w}." });
        LINES.put(Kind.BABY, new String[]{ "A new one for {town}. Welcome, small person.", "Welcome. The town's very glad, and very loud.",
            "Another citizen. Can't vote yet, which is restful.", "Welcome to {town}. Mind the wells.", "{t} {n} came to see the little one. Nice of them.",
            "One more for the roll. Good." });
        LINES.put(Kind.CHAIR, new String[]{ "The meeting will come to order. Eventually.", "Right. The agenda. Somebody wake the treasurer.",
            "We're quorate, more or less. Let's begin.", "First item. Try to keep it brief.", "{t} {n} in the chair. Let's see how this goes.",
            "Order, please. And somebody shut the door." });
        LINES.put(Kind.MISSED_DUTY, new String[]{ "{n} didn't turn up for {w}. We noticed.", "Empty chair at {w}. Very eloquent.",
            "We waited for {n}. Then we went home.", "So {w} wasn't important. Good to know.", "Missed {w}. I'll miss a vote, see how they like it.",
            "No {t} at {w}. Again." });
        LINES.put(Kind.HEARD, new String[]{ "{n} listened. Didn't promise much, but listened.", "I said my piece. Felt better for it.",
            "Got five minutes with {t} {n}. That's five more than last year.", "Heard out. That counts for something.", "They took notes. Whether they read them is another matter.",
            "I've said it to their face now. Can't say I didn't." });
        LINES.put(Kind.INSPECTED, new String[]{ "{t} {n} came round to look at {w}. Asked sensible questions.", "Inspected. We stood up straighter for an hour.",
            "{n} counted everything twice. Fair enough.", "Had a look at {w}, did they. Good.", "An inspection. Nobody was asleep. Mostly.",
            "They poked at {w} and nodded. That's a pass." });
        LINES.put(Kind.DEFICIT, new String[]{ "The books don't balance. Somebody's going to say 'tighten'.", "More going out than coming in. Classic.",
            "The treasury's thin. I can hear the coins echo.", "We're spending what we haven't got. Bold.", "{n}'s budget has a hole in it you could drive a cart through.",
            "A deficit. Sounds expensive." });
        LINES.put(Kind.TROUBLE, new String[]{ "We've a problem: {w}. Somebody had better do something.", "{w}. And it won't fix itself.",
            "Have you heard? {w}. The hall knows, apparently.", "{w}. Let's see what {n} is made of.", "It's {w} now. As if we were short of things.",
            "{w}. I've seen better weeks." });
        LINES.put(Kind.TROUBLE_SOLVED, new String[]{ "{w}: sorted. Credit to {n}.", "That's {w} dealt with. Didn't think they had it in them.",
            "Over, and handled well enough. I'll say it once.", "{t} {n} saw us through {w}. Noted.", "{w}, behind us. Good.",
            "Handled. Quietly, too. I like quiet." });
        LINES.put(Kind.TROUBLE_FAILED, new String[]{ "{w}, and the hall let it run. We'll be paying for that.", "That went badly. {n} watched it go.",
            "{w} got the better of us. And of {n}.", "Nobody handled {w}. It handled us.", "Well, that's a mess we'll be cleaning a while.",
            "{w}. I'll remember who was meant to fix it." });
        LINES.put(Kind.STRIKE, new String[]{ "Fair pay for a fair day. Until then, the tools stay down.", "We're not working. We're waiting.",
            "Ask {n} what our day's worth. We'll wait.", "Down tools. Up with the pay.", "No pay, no work. Simple arithmetic.",
            "We'll be at the hall. All day, if it takes it." });
        LINES.put(Kind.HUNGRY, new String[]{ "The larder's bare. My stomach's taken a stand.", "Thin soup again. Thinner than yesterday.",
            "We'll be eating the fence posts next.", "Food. Any food. Asking for everybody.", "Hungry town, short tempers.",
            "I'd trade a vote for a loaf just now." });
        LINES.put(Kind.SICK, new String[]{ "Half the street's coughing. Keep back.", "Another one down with it. Shut the door.",
            "The healer's run off their feet.", "If you're sneezing, sneeze elsewhere.", "Sickness in town. Wash your hands, and your neighbour's.",
            "Bed rest, they say. Who's doing the work?" });
        LINES.put(Kind.NEGLECT, new String[]{ "Is anybody running this town?", "The desk's piled high and the chair's empty.",
            "We elected {n}. I'm not sure {n} noticed.", "Things are slipping. Somebody's not doing their job.", "Ask the hall for anything, you'll get silence.",
            "{t} in name. Absent in fact." });
        LINES.put(Kind.PRAISE, new String[]{ "{n} turns up. You'd be surprised how rare that is.", "Say what you like about {n}, the job gets done.",
            "Best {t} we've had. Low bar, but still.", "{t} {n} does the work. I'll vote for that.", "Things run. I've stopped noticing, which is the point.",
            "{n}'s all right. Don't tell them I said so." });
        LINES.put(Kind.RECALL_PETITION, new String[]{ "There's a petition to recall {n}. I signed it twice, by accident.", "Enough's enough. Sign here.",
            "We want {n} out. Politely, if possible.", "A petition for a recall. About time.", "Put your name to it: {n} goes.",
            "The town's had enough of an empty chair." });
        LINES.put(Kind.AWAY, new String[]{ "{n}'s away. The steward's got the keys.", "Nobody's seen {n} for days.", "Off somewhere, our {t}. The steward signs things.",
            "Away again. The desk gathers dust.", "The steward runs things while {n}'s gone. Runs them slowly.", "Gone travelling, I hear. Lucky {n}." });
        LINES.put(Kind.WELCOME_BACK, new String[]{ "Oh, you're back. The desk missed you. Not as much as we did.", "Back at last. There's a pile waiting.",
            "Welcome back, {t}. The steward did their best. Their best was middling.", "There you are. We thought you'd emigrated.", "Back, then. Good. The steward needs a lie-down.",
            "You've been missed. And so have some decisions." });
        LINES.put(Kind.REPLY_GOOD, new String[]{ "Fair enough.", "That's not bad, for once.", "Can't argue with that.", "Good. About time.", "Hm. I'll allow it.",
            "Credit where it's due." });
        LINES.put(Kind.REPLY_SOUR, new String[]{ "Typical.", "We'll remember at the vote.", "I'm not surprised.", "Of course it did.", "Wonderful. Truly.",
            "And they wonder why we grumble." });
    }

    public static String say(RandomSource r, Kind k, String name, String title, String town, String what) {
        String[] all = LINES.get(k);
        String s = all[r.nextInt(all.length)];
        String t = title == null || title.isEmpty() ? "" : Character.toUpperCase(title.charAt(0)) + title.substring(1);
        return s.replace("{n}", name == null || name.isEmpty() ? "the " + (title == null ? "leader" : title) : name).replace("{t}", t)
            .replace("{town}", town).replace("{w}", what).replace("  ", " ").trim();
    }

    public static int ways(Kind k) {
        return LINES.get(k).length;
    }
}
