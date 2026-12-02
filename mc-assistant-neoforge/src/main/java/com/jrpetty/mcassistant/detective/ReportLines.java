package com.jrpetty.mcassistant.detective;

import java.util.Random;

/**
 * [reporting] What folk say when they walk up to the watch with a crime: the victim by what was done to it, a witness, one
 * who found a body (shaken, never gory), a child (who says only that something is wrong, and wants its parent), and the
 * watch's side of it. To a player with the badge they may say something about the badge; to a guard, about the guard;
 * at the desk, to the desk. Six ways or more each so it doesn't wear thin on camera. Dry, not corny; kept clean.
 * Placeholders in braces are filled by {@link Lines#fill}: {name} the one told, {place}, {what}, {victim}, {hour}.
 *
 * <p>Pure: no Minecraft types.
 */
public final class ReportLines {

    private ReportLines() {}

    public static String pick(Random r, String[] lines) {
        return Lines.pick(r, lines);
    }

    // ------------------------------------------------------------------ on the way

    /** Called out as it sets off towards the one it will tell. */
    public static final String[] SET_OFF = {"Watch! A word — wait there!", "Hold on, I need the watch!", "Excuse me — watch? Watch!",
        "Don't go anywhere, I've something to report!", "You there, with the badge — a moment!", "Right. Somebody official. Where's somebody official?",
        "Coming through, I need the watch!"};
    /** A child's: off to its parent, or a guard. */
    public static final String[] CHILD_SET_OFF = {"Mum! Dad! Mum!", "I want my mum.", "Something's wrong, something's wrong!",
        "I'm telling! I'm telling a grown-up!", "Where's Dad? I need Dad.", "Wait for me! Wait!"};
    /** Action bar to a player one is coming to. */
    public static final String[] INCOMING = {"{who} is coming to you with a report.", "Someone's coming to you with a report: {who}.",
        "{who} has spotted your badge and is heading your way.", "{who} wants the watch. That's you.", "{who} is making for you with a report.",
        "Heads up: {who} has something to report."};

    // ------------------------------------------------------------------ the opener: to whom

    /** To a player who is sworn in or carries the badge: it notices the badge. */
    public static final String[] TO_PLAYER = {"You're the watch? The badge says you are. Good enough for me.", "That's a badge, isn't it. Thank goodness.",
        "Constable! I think. You've the badge, anyway.", "I saw the badge from across the street. You'll do.", "Are you on duty? Say you're on duty.",
        "Excuse me, officer. Is it officer? The badge looks official.", "You're with the watch. I'd know that badge anywhere. Well, I've seen it once."};
    /** To a folk guard. */
    public static final String[] TO_GUARD = {"{name}! Thank goodness. I need the watch.", "{name}, have you got a moment? You'll want one.",
        "There you are, {name}. I've been looking all over.", "{name} — you're on duty, yes? Good.", "Guard! {name}! Listen to this.",
        "{name}, put the kettle down. Something's happened."};
    /** At the desk in the watch house. */
    public static final String[] TO_DESK = {"Is anyone on the desk? I'd like to report a crime.", "I'll wait. No, I won't. I've a crime to report.",
        "Hello? The sign says report crimes here. So: a crime.", "Is this where you tell the watch things? Good. Things.",
        "I want it written down. Properly. In the book.", "Right. Pen out, please. I'll be quick but it's a long one."};
    /** The desk's guard answering. */
    public static final String[] DESK_ANSWERS = {"Go on, I'm writing.", "Slowly. Spell the names.", "Right. From the beginning.",
        "Name, place, what happened. In that order, if you can.", "It's in the book now. Somebody will be along.", "Thank you. We'll look into it."};
    /** No guard at the desk: written in the casebook for the watch. */
    public static final String[] DESK_EMPTY = {"Nobody on the desk. I'll write it in the book myself, then.", "Empty. Typical. It's going in the casebook.",
        "Gone for a pie, I expect. I'll leave it written down.", "I'll put it in the book. In capitals.", "Nobody about. Book, then. They do read the book?",
        "Writing it down. If nobody reads it, that's on them."};

    // ------------------------------------------------------------------ the report: the victim, by kind

    public static final String[] VICTIM_PURSE = {"My purse is lighter than it was this morning, and I haven't bought anything.", "Somebody's had their hand in my purse. {what}.",
        "I've been robbed. Coins. Out of my own purse. In daylight.", "My purse — {what}. I felt nothing. That's the worst part.",
        "Pickpocket. Had my coins while I was looking at turnips.", "I counted it twice. Then three times. It's {what}."};
    public static final String[] VICTIM_HOUSE = {"Somebody's been in my house. {what}.", "My chest's been gone through. {what}.",
        "I came home and things were missing. {what}. Nothing else touched, which is somehow worse.", "Burgled. Me. {what}. I'd only just tidied.",
        "There's been somebody in my house. I can tell. They moved the stool.", "{what}. Out of my own house. I want it back and I want them caught."};
    public static final String[] VICTIM_STORES = {"The stores are short. {what}. Somebody's helped themselves.", "I've counted the stores twice. {what}. Gone.",
        "{what}. The stores don't eat it, so somebody did.", "Somebody's been at the town's stores. {what}.", "The stores have been robbed. Again? No, for the first time. Still.",
        "{what}, and nobody signed for it."};
    public static final String[] VICTIM_BROKEN = {"Somebody's broken {what}. On purpose. You can tell.", "{what}. Smashed. Who does that?",
        "Vandals. {what}. I'd like a word with them, and then you can have one.", "Look at {what}. Just look at it. Actually, come and look at it.",
        "Somebody's had a go at {what}. With enthusiasm.", "{what}. Broken. It was fine yesterday."};
    public static final String[] VICTIM_BEAST = {"One of the beasts is gone from the pen. Gate shut behind it, very polite.", "We're a head short in the pen. {what}.",
        "Somebody's had a beast out of the pen. They don't wander off and close gates.", "The pen's short. {what}.",
        "A beast's gone missing. I'd like it back before it's dinner.", "Count the pen with me. One short. Exactly."};
    public static final String[] VICTIM_COIN = {"There's a bad coin in the takings. Lead, by the weight of it.", "Somebody's passed me a forged coin. Look at it. Bites like soap.",
        "Bad coin. In my till. I'd like whoever made it to take it back.", "{what}. Didn't notice till I weighed it.", "Forged coin. I've been cheated, and politely.",
        "This coin is a liar, and so's whoever spent it."};
    public static final String[] VICTIM_STALL = {"Somebody's walked off with stock from my stall. {what}.", "Shoplifter. {what}. Right off the counter.",
        "{what}, gone from the stall while I turned my back. Once. I turned it once.", "I've been robbed at my own stall. {what}.",
        "Somebody's had {what} off my stall. Without paying, which is the main thing.", "Stock's gone. {what}. Not sold. Gone."};
    public static final String[] VICTIM_CHEATED = {"I've been swindled. {what}.", "Somebody's cheated me. {what}. I thought it was a fair price.",
        "I was had. {what}. I'd like it on the record that I'm usually sharp.", "{what}. Fraud. That's the word, isn't it? Fraud.",
        "I paid for something that wasn't. {what}.", "Taken for a fool. {what}. Write that down. Not the fool part."};
    /** The victim of an assault: hurt, cross, and upright. */
    public static final String[] VICTIM_ASSAULT = {"Somebody went for me. At {place}. I'm all right. Mostly.", "I was attacked. At {place}. I'd like them caught, please, and soon.",
        "Somebody hit me. Not a slap. A proper go. At {place}.", "I've been set upon. At {place}. I'm still shaking, if you want to know.",
        "They came at me out of nowhere, at {place}. I want it written down.", "Attacked. Me. At {place}. I didn't even owe them money."};

    // ------------------------------------------------------------------ the report: a witness, the finder

    public static final String[] WITNESS = {"I saw it. {what}, at {place}. I'll tell you exactly what I saw and not a word more.",
        "I was there when it happened. {what}. At {place}.", "I saw something I didn't like at {place}. {what}.",
        "You'll want to hear this. {what}, at {place}. I saw it with my own eyes.", "I'm a witness. I think. I saw it, anyway. {what}, at {place}.",
        "Somebody should tell the watch, and it seems that's me. {what}, at {place}.", "At {place}. {what}. I saw it all. Well. Most of it."};
    /** Found a body: shaken, plain, nothing gory. */
    public static final String[] FINDER = {"It's {victim}. At {place}. They're... they're not moving. I think they're dead.",
        "I found {victim} at {place}. I didn't touch anything. I didn't know what to do.", "You need to come. {victim}'s at {place} and they won't wake up.",
        "There's — at {place}. It's {victim}. I'm sorry. I need to sit down.", "{victim}. At {place}. Somebody's killed them, I think. I came straight here.",
        "I was walking past {place} and there was {victim}. Just lying there. Please come.", "It's {victim}. At {place}. I knew them. I didn't look long."};
    /** A child: something wrong, no detail. */
    public static final String[] CHILD = {"There's something bad at {place}. I don't want to go back.", "Something's wrong at {place}. Can we go home?",
        "I saw something scary at {place}. I don't like it.", "Somebody's lying down at {place} and they won't get up. Can I stay with you?",
        "Something happened at {place}. A grown-up needs to go. Not me.", "I don't want to talk about it. It's at {place}. Hold my hand?"};
    /** The parent (or guard) a child ran to. */
    public static final String[] PARENT_TAKES = {"All right, love. You stay with me. I'll tell the watch.", "Shh. You did right. I'll take it from here.",
        "Come here. Nobody's going back there. I'll fetch the watch.", "Good. You told me. That was the right thing. Now I tell the watch.",
        "It's all right. Stand behind me. I'll sort it.", "Brave thing, coming to me. Let's get you home, then the watch."};


    /** A guard told of a detective case: it takes it in. */
    public static final String[] GUARD_HEARS = {"Right. Show me later; tell me now.", "Slow down. Where, and when?", "I'll have a look. Don't go far.",
        "Understood. Leave it with the watch.", "That's on the books now. Thank you for coming straight to us.", "Nobody touches anything. I'm on it."};
    /** A parent a child ran to, telling the watch in its place. */
    public static final String[] PARENT_REPORT = {"My little one saw something at {place}. {what}. I've told them not to go back.",
        "I'll keep this short, the child's frightened. {what}, at {place}.", "My child came running. {what}, at {place}. I've seen enough to believe it.",
        "Something's happened at {place}. {what}. My youngest found it, poor thing.", "You'll want to go to {place}. {what}. My child won't say more and I won't make them.",
        "At {place}. {what}. The little one's home now, and staying there."};

    // ------------------------------------------------------------------ the player's side

    /** "I'll take the report": the folk's thanks. */
    public static final String[] TAKEN = {"Thank you. I feel better already. Slightly.", "Right. It's yours, then. Good luck.",
        "That's a weight off. Mostly off. Some of it's still on.", "Good. Catch them. Then tell me, so I can stop checking the door.",
        "You'll write it down? Properly? Good.", "Thank you, officer. I'll be about if you need me."};
    /** "Take it to the watch house": off to the desk. */
    public static final String[] TO_DESK_SENT = {"The desk? Fine. I'll tell it twice, then.", "Right. The watch house. I know where it is. Roughly.",
        "Off I go, then. I'll mention you sent me.", "The desk. Of course. Paperwork. Of course.", "Fair enough. Somebody there will want it written down.",
        "Watch house it is. Don't worry about me, I'll just walk."};
    /** Ignored for twenty seconds: off to the watch house. */
    public static final String[] IGNORED = {"I'll take that as a no. The watch house, then.", "Busy, are we? Fine. I'll find the desk.",
        "Right. Lovely badge. I'll go and tell someone who listens.", "Don't mind me. I'll tell the desk.", "I can see you're very busy standing there. Watch house it is.",
        "Never mind. I'll put it in the book myself."};
    /** The player walked off mid-report. */
    public static final String[] WALKED_OFF = {"Oh. Off you go, then. I'll tell the desk.", "And there they go. Watch house it is.",
        "Was it something I said? I'll find the desk.", "Fine. Run along. The watch house will listen.", "Hey — oh, never mind. The desk.",
        "Right. I'll walk. You clearly prefer to."};
    /** What it says when asked "what did you see" and it saw nothing of the deed. */
    public static final String[] SAW_NOTHING = {"I didn't see it done. I just found it like that.", "I wasn't there when it happened. I only found out after.",
        "I'd love to tell you who. I didn't see. I only know what's missing.", "Nothing. That's the trouble. I saw nothing.",
        "I didn't see them. If I had, I'd have said so first.", "Didn't see a thing. Wish I had."};
    /** The finder, asked what it saw: what it found, no more. */
    public static final String[] FINDER_SAW = {"I didn't see it happen. I found {victim} at {place}, about {hour}. That's all I know, and it's plenty.",
        "Just {victim}. At {place}. About {hour}. I didn't see anyone else. I didn't look for anyone else.",
        "I came by {place} around {hour} and there they were. Nobody about. I ran.", "Only what I found. {victim}, at {place}, {hour}. Nobody with them.",
        "I didn't see who. I saw {victim}. I'd rather not have.", "{hour}, at {place}. {victim}. Nobody else. I didn't stop to look round."};
    /** A child, asked what it saw: nothing it should have to say. */
    public static final String[] CHILD_SAW = {"I don't want to say. Ask my mum.", "I just saw something bad. That's all.", "Can I go home now?",
        "I didn't look. I shut my eyes.", "I don't remember. I don't want to.", "A grown-up knows. Ask a grown-up."};
}
