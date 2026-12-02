package com.jrpetty.mcassistant.detective;

import java.util.Random;

/**
 * [detective] What folk say around a crime, six ways or more each so it doesn't wear thin on camera: the panic of the
 * moment, the shaken afterwards, the onlookers at the tape, the questioning (the innocent's honest confusion and the
 * guilty's tells), confessions, the hurt of a false accusation, an apology, a search, the crier. Dry, not corny; kept
 * clean. Placeholders in braces are filled by {@link #fill}.
 *
 * <p>Pure: no Minecraft types.
 */
public final class Lines {

    private Lines() {}

    public static String pick(Random r, String[] lines) {
        return lines[r.nextInt(lines.length)];
    }

    /** Fill {key} placeholders from pairs: fill(s, "name", "Mara", "thing", "the till"). */
    public static String fill(String s, String... kv) {
        for (int i = 0; i + 1 < kv.length; i += 2) s = s.replace("{" + kv[i] + "}", kv[i + 1] == null ? "" : kv[i + 1]);
        return s;
    }

    // ------------------------------------------------------------------ the moment

    public static final String[] SCREAM = {"Help! Somebody, help!", "No no no no no!", "Somebody fetch the watch!", "Oh, that's not right. That's not right at all!",
        "Run! Everybody run!", "I didn't see anything! I'm going!", "Mother of— help!", "Not today, not today, not today!"};
    public static final String[] BRAVE = {"Oi! Stop right there!", "Hey! Leave off!", "Stop! I saw that!", "You! Don't you move!",
        "Watch! Over here! Now!", "Put that down and stay where you are!", "I know your face! Stop!"};
    public static final String[] THIEF = {"Thief! Stop, thief!", "Oi! You haven't paid for that!", "Thief! Somebody grab them!",
        "That's my stock! Thief!", "Come back with that! Thief!", "Watch! I've been robbed!"};
    public static final String[] PARENT = {"Come here, love. Now.", "Inside. Don't argue.", "Hold my hand and don't look back.",
        "Stay behind me, sweetheart.", "Home. Quickly. Good.", "Eyes on me, not on that. Come on."};
    public static final String[] REPORT = {"I'm fetching the watch!", "Guard! Guard!", "Somebody has to tell the watch. Me, apparently.",
        "Watch house, watch house, watch house...", "I'm getting help!", "Stay here, I'll bring a guard!"};
    public static final String[] HIDE = {"I'm not stopping out here.", "Doors locked, I think. Yes. Locked.", "Nope. Indoors.",
        "I'll be under the table if anyone needs me.", "Not my business. Indoors, not my business.", "Shutters closed. Right."};
    public static final String[] HEARD = {"What was that?", "Was that a scream?", "Did you hear that?", "Something's wrong over there.",
        "That didn't sound good.", "Who's shouting?"};
    public static final String[] CHASE = {"Halt! In the name of the watch!", "Stop there! You're not getting far.", "After them!",
        "Hold it right there!", "You'll only make it worse. Stop!", "Watch! Stand still!"};

    // ------------------------------------------------------------------ after

    public static final String[] SHAKEN = {"Sorry. I'm still a bit shaky.", "I keep seeing it when I close my eyes.", "I'm not going out after dark for a while, that's for certain.",
        "Give me a moment. My hands won't stop.", "I'm fine. I'm fine. I'm not fine.", "I've been jumping at every door that bangs.",
        "Don't creep up on me like that. Not this week."};
    public static final String[] ONLOOKER = {"Who'd do a thing like that?", "In our town, of all places.", "They say the watch has no idea.",
        "I walked past here this morning.", "Poor soul.", "Somebody saw something. Somebody always does.", "I'll be locking my door tonight.",
        "Move along, they keep saying. Move where?"};
    public static final String[] CRIER = {"Hear ye! {what} at {place}. The watch asks anyone who saw anything to come forward.",
        "Hear ye, hear ye! {what} at {place}. Anything seen, tell the watch.", "Oyez! {what} at {place}! The watch would like a word with anyone about at the time.",
        "News of the day: {what} at {place}. Doors locked tonight, friends.", "Hear ye! {what} at {place}. A reward for word that brings the culprit in.",
        "Oyez, oyez! {what} at {place}. If you know something, don't keep it to yourself."};

    // ------------------------------------------------------------------ questioning: the innocent

    public static final String[] ALIBI = {"I was {alibi}. Ask {friend}, they'll tell you.", "{alibi}, same as always. {friend} saw me.",
        "Me? I was {alibi}. {friend} can say so.", "{alibi}. {friend} was with me most of it.", "I was {alibi}, and {friend} will back me up.",
        "Honestly? {alibi}. Not very exciting. {friend} was about."};
    public static final String[] ALIBI_ALONE = {"I was {alibi}. On my own, mind. Nobody to vouch for that, I suppose.", "{alibi}. Alone. That's not a crime, is it?",
        "I was {alibi}. Wish I had a witness now.", "{alibi}, by myself. Boring, but true.", "{alibi}. Nobody saw me, which is usually how I like it.",
        "I was {alibi}. On my own. I didn't know I'd need a witness."};
    /** The friend an innocent named, asked: it bears the alibi out. */
    public static final String[] ALIBI_TRUE = {"{name}? Yes, they were with me. All of it.", "That's right, {name} was with me. Ask anyone else who saw us.",
        "{name}? We were together the whole time. I'd swear to it.", "Yes. {name} never left my sight. More's the pity, some days.",
        "{name} was with me, yes. Why, what are they saying?", "Yes, {name}. Same as every day."};
    /** The friend a culprit named, asked: it can't. */
    public static final String[] ALIBI_FALSE = {"{name}? With me? No. I didn't see {name} all day.", "Is that what {name} told you? Well, it isn't true.",
        "No. I was on my own. Whatever {name} says.", "{name} said that? I haven't seen them since the day before.",
        "With me? Not a chance. Why would {name} say that?", "I'd like to help {name}. But no. They weren't with me."};
    /** The alibi a culprit gives, naming a friend who won't bear it out. */
    public static final String[] FALSE_FRIEND = {"I was with {friend}. The whole time. Ask them, go on.", "{friend} and me, all evening. Why?",
        "With {friend}, obviously. They'll tell you. Probably.", "I was with {friend}! Nowhere near it. Ask {friend}.",
        "{friend} can vouch for me. Every minute. Ask them.", "Me? I was with {friend}. Ask {friend}. I'll wait."};
    public static final String[] KNOW_NOTHING = {"{case}? Only what everyone's saying. Shocking.", "I heard about {case}. Terrible. I don't know any more than that.",
        "{case}? I was nowhere near. Sorry I can't help.", "Only the gossip. I wouldn't trust half of it.", "{case}... no. I wish I did know something.",
        "Ask me about the weather. I know about the weather. Not about {case}."};
    public static final String[] NEVER_SEEN = {"That? Never seen it before.", "Not mine. Is that... is that what I think it is?", "No idea whose that is. Sorry.",
        "Can't say I know it. Should I?", "Never set eyes on it.", "Not mine. Mine's got a chip in the handle."};
    public static final String[] CONFUSED = {"Wait, what are you asking me?", "Is this about {case}? Why me?", "I'm not sure what you want me to say.",
        "Sorry, am I in trouble?", "You've lost me.", "Did somebody say something about me?"};

    // ------------------------------------------------------------------ questioning: the guilty, and its tells

    /** The slip: a detail only the culprit could know, when nobody had said it. */
    public static final String[] SLIP = {"I never touched any {secret}! — I mean, whatever it was.", "Why would I want {secret}? — that's what they said it was, isn't it?",
        "Nobody saw me near the {secret}. I mean, I wasn't near it. At all.", "It's not like {secret} is worth getting worked up over. So I hear.",
        "Whoever did it, they'd have dumped the {secret} by now, wouldn't they? Probably. I'd imagine.", "{secret}? Who said anything about {secret}? Oh. Nobody did."};
    /** A glance towards where the loot is. */
    public static final String[] GLANCE = {"*glances towards {loot}, then quickly away*", "*eyes flick towards {loot}*", "*looks past you at {loot}, just for a second*",
        "*keeps half an eye on {loot}*", "*can't help a look at {loot}*", "*turns towards {loot}, then thinks better of it*"};
    /** The alibi too quick and too complete. */
    public static final String[] QUICK = {"At home. All night. Alone. Door locked. Didn't hear a thing. Why do you ask?", "Home, asleep, from dusk. Not that it's any of your business. Why?",
        "I was in bed by sundown. Early. Very early. Ask anyone. Well, nobody saw. But still.", "Nowhere near it. Nowhere. I can tell you exactly where I was every minute, if you like.",
        "I've been over this in my head— I mean, I was home. Obviously.", "Working. Then home. Then sleep. In that order. Why's everyone looking at me?"};
    public static final String[] EYES = {"*won't meet your eye*", "*looks at the ground*", "*finds the sky very interesting*", "*stares at your boots*",
        "*suddenly very busy with a sleeve*", "*looks anywhere but at you*"};
    public static final String[] SWEAT = {"*dabs at a damp brow*", "*swallows hard*", "*laughs a bit too loudly*", "*fidgets with a button*",
        "*shifts from foot to foot*", "*voice goes up half an octave*"};
    public static final String[] DODGE = {"Lovely weather we're having.", "I should really get back to work.", "Is that the time?", "Who's asking? Oh. You. Right.",
        "Me? Why me? Ask somebody else.", "I don't see what that's got to do with me."};
    /** Pressed firmly, before it cracks. */
    public static final String[] CRACKING = {"Look, I— it's not what you think.", "You don't understand. You weren't there. I wasn't there! I...",
        "Stop looking at me like that.", "If I tell you something, does it have to go to the watch?", "I didn't mean for it to go like that.",
        "Can we... talk about this somewhere quieter?"};
    public static final String[] CONFESS = {"All right. All right! It was me. {why}", "Fine. You've got me. {why}", "I did it. I'm not proud. {why}",
        "Yes. It was me. {why} There. Happy?", "I can't keep this up. It was me. {why}", "It was me. {why} I'd have told someone eventually. Probably."};
    public static final String[] BLAME = {"But it was {other}'s idea!", "{other} put me up to it. Ask them.", "I only kept watch. {other} did the rest.",
        "Don't you dare let {other} walk away from this.", "{other} said nobody would notice.", "You'll want {other} too, while you're at it."};

    // ------------------------------------------------------------------ the accused who didn't do it

    public static final String[] UPSET = {"How dare you.", "Me? After everything? Get out of my sight.", "You've got some nerve.", "I'll be telling people about this.",
        "Is this how the watch treats honest folk now?", "I've done nothing. Nothing!", "Say that again. Go on. I dare you."};
    public static final String[] HURT = {"I thought you knew me better than that.", "...Right. I see what you think of me.", "That's a horrible thing to say to someone.",
        "I'm not a thief. I'm not.", "Why would you even think that?", "I need to sit down."};
    public static final String[] STORM = {"I'm not standing here for this.", "We're done talking.", "Find someone else to bother.", "Don't follow me.",
        "I've got better things to do than be insulted.", "Goodbye."};
    public static final String[] APOLOGY_OK = {"Fine. Apology accepted. Don't do it again.", "...Alright. I know you're only trying to help.", "Thank you for saying so.",
        "Water under the bridge. Mostly.", "I'll forgive you. Forgetting will take longer.", "Alright. Just find who actually did it."};
    public static final String[] APOLOGY_COLD = {"Sorry doesn't quite cover it.", "Hm.", "I heard you.", "Words are cheap.", "We'll see.", "Not yet. Ask me next week."};
    public static final String[] WRONG_ARREST = {"You put me in irons. For nothing. I want compensation.", "The whole town saw you march me off. I'll be complaining to the court.",
        "I'll be wanting coin for this, constable.", "You owe me, and you know it.", "My name's mud now, thanks to you.", "Next time, get it right before the cuffs come out."};

    // ------------------------------------------------------------------ the search

    public static final String[] SEARCH_OK = {"Go on, then. Mind the good plates.", "Search away. You'll find nothing but dust.", "Fine. Wipe your boots first.",
        "If it helps. Don't make a mess.", "Help yourself. I've nothing to hide.", "Be quick about it."};
    public static final String[] SEARCH_ANNOYED = {"Really? My house?", "You'll put everything back where you found it.", "I suppose the badge says you can.",
        "This is a bit much.", "Find anything, did you? No. Thought not.", "Next time, knock."};
    public static final String[] SEARCH_NOT_POLICE = {"Searching folk's houses is the watch's business. Are you the watch?", "You'll need a badge for that, love.",
        "Not without the watch, you won't.", "I'll let a constable in. Not just anybody.", "Ha. No.", "Ask the watch. If they want my house turned over, they'll do it."};

    // ------------------------------------------------------------------ the watch's own notes

    public static final String[] WATCH_TAKES = {"Taking this one. {by}.", "Case opened by {by}.", "{by} on the case.", "{by} will look into it.",
        "Assigned to {by}.", "{by}: starting at the scene."};
    public static final String[] WATCH_NOTHING = {"Asked about. Nobody saw anything worth writing down.", "Spent the afternoon on it. Not much to go on.",
        "The trail's thin. Keeping it open.", "Nothing new today.", "Still looking.", "Walked the scene again. Nothing."};

    // ------------------------------------------------------------------ [crimescene] the scene, looked at

    /** A clue found: the reveal over the hotbar. Dry. */
    public static final String[] REVEAL = {"Well, well.", "That wasn't there yesterday.", "Somebody's been careless.",
        "The ground keeps a better diary than most folk.", "Not much. But it's honest.", "Interesting. Mildly. Professionally.",
        "File under: definitely not nothing.", "There you are.", "Somebody will wish they'd been tidier."};
    /** Looked at again. */
    public static final String[] SEEN = {"Seen it. It hasn't changed its story.", "Still there. Still saying the same thing.",
        "Already in the book.", "Yes, that one again.", "Nothing new since last time.", "It's not going to say any more."};
    /** The scene's own marks, no clue in them. */
    public static final String[] SCUFF = {"The ground's been churned up. Somebody wasn't standing still.", "Scuff marks. A struggle, or a very bad dance.",
        "Heels dug in here. Not willingly.", "Trampled. Whatever happened, it took a minute.", "The grass has been through something.",
        "Scuffed earth. It doesn't say who, only that it wasn't calm."};
    public static final String[] SPILL = {"Knocked over and left. Nobody stopped to tidy.", "Spilt. Somebody was in more of a hurry than a thief should be.",
        "Things on the ground that belong in a basket.", "Dropped in a hurry. The apples didn't get a say.",
        "Left where it fell. Whoever did this wasn't thinking about the mess.", "A spill. It tells you something happened. It won't tell you who."};
    public static final String[] SHARDS = {"Broken glass. Mind your feet.", "Glass, from the outside in. Thrown, then.",
        "Somebody had an opinion about this window.", "Shards. It was a perfectly good window this morning.",
        "Glass on the ground. The rest is in the frame, sulking.", "It didn't fall. It had help."};
    public static final String[] BLOOD = {"Blood. Whatever happened here was not small.", "A dark stain. Somebody was hurt here.",
        "Not much of it. Enough.", "It's dried. Hours old, then.", "Best leave that for the coroner.", "A stain on the ground. It will rain eventually."};
    public static final String[] NOTHING_MUCH = {"Something was here. Not much to go on.", "A mark. It's keeping its secrets.",
        "Could be something. Could be the ground being the ground.", "Nothing that points anywhere.", "Noted. Unhelpfully.", "Hm. No."};
    /** One of the curious who saw something, at the tape: what it saw, and only that. */
    public static final String[] ONLOOKER_SAW = {"I was there, you know.", "I saw it, near enough.", "I'll tell the watch what I told my neighbour:",
        "I didn't see much, but I saw this:", "I keep going over it.", "It's all I can think about."};
    /** A body the coroner never reached, taken all the same: the coroner's notes go in the file. */
    public static final String[] UNDERTAKER = {"The undertaker came for {name}. The coroner's notes went in the file.",
        "{name} has been taken away. The coroner wrote it all down first, as coroners do.",
        "The healer took {name} at last. The cause and the hour are in the file; nobody else need look.",
        "{name} could not wait for the watch any longer. The coroner's word is on the board.",
        "The undertaker would not be put off. {name} is gone; the coroner's notes are not.",
        "{name} was carried off quietly. The file has everything the body could have told you."};
}
