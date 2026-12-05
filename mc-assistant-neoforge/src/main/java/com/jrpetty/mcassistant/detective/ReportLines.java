package com.jrpetty.mcassistant.detective;

import java.util.Random;

/**
 * [reporting] What folk say when they walk up to the watch with a crime: the victim by what was done to it, a witness, one
 * who found a body (shaken, never gory), a child (who says what it saw done, by the kind of crime, never who; only of an assault
 * or a body anybody lying down; and wants its parent), and the
 * watch's side of it. To a player with the badge they may say something about the badge; to a guard, about the guard;
 * at the desk, to the desk. Six ways or more each so it doesn't wear thin on camera. Dry, not corny; kept clean.
 * Placeholders in braces are filled by {@link Lines#fill}: {name} the one told, {place}, {what}, {victim}, {hour}, {thing}.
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

    // [crimefix] The victim says {thing} (short: "3 coins", "my window", "a loaf of bread"), never the case's summary with its
    // own name in it, and never at the start of a sentence (so no capital is wanted).
    public static final String[] VICTIM_PURSE = {"My purse is lighter than it was this morning, and I haven't bought anything.",
        "Somebody's had their hand in my purse. I'm down {thing}.", "I've been robbed of {thing}. Out of my own purse. In daylight.",
        "My purse is short {thing}. I felt nothing. That's the worst part.", "Pickpocket. Had {thing} off me while I was looking at turnips.",
        "I counted it twice. Then three times. It's {thing} short."};
    public static final String[] VICTIM_HOUSE = {"Somebody's been in my house and had {thing}.", "My chest's been gone through. They took {thing}.",
        "I came home to find {thing} missing. Nothing else touched, which is somehow worse.", "Burgled. Me. They had {thing}, and I'd only just tidied.",
        "There's been somebody in my house. I can tell. They moved the stool.", "Somebody took {thing} out of my own house. I want it back and I want them caught."};
    public static final String[] VICTIM_STORES = {"The stores are short. Somebody's helped themselves to {thing}.", "I've counted the stores twice. We're down {thing}.",
        "Somebody's had {thing} out of the stores. The stores don't eat it themselves.", "Somebody's been at the town's stores and walked off with {thing}.",
        "The stores have been robbed. Again? No, for the first time. Still.", "We're missing {thing} from the stores, and nobody signed for it."};
    public static final String[] VICTIM_BROKEN = {"Somebody's broken {thing}. On purpose. You can tell.", "Somebody's smashed {thing}. Who does that?",
        "Vandals. They've done {thing}. I'd like a word with them, and then you can have one.", "Look at {thing}. Just look at it. Actually, come and look at it.",
        "Somebody's had a go at {thing}. With enthusiasm.", "It was fine yesterday, {thing}. Now look at it."};
    public static final String[] VICTIM_BEAST = {"One of the beasts is gone from the pen. Gate shut behind it, very polite.", "We're short in the pen. Somebody's had {thing}.",
        "Somebody's had a beast out of the pen. They don't wander off and close gates.", "The pen's short by {thing}.",
        "A beast's gone missing. I'd like it back before it's dinner.", "Count the pen with me. One short. Exactly."};
    public static final String[] VICTIM_COIN = {"There's a bad coin in the takings. Lead, by the weight of it.", "Somebody's passed me a forged coin. Look at it. Bites like soap.",
        "Bad coin. In my till. I'd like whoever made it to take it back.", "Somebody passed me {thing}. Didn't notice till I weighed it.",
        "Forged coin. I've been cheated, and politely.", "This coin is a liar, and so's whoever spent it."};
    public static final String[] VICTIM_STALL = {"Somebody's walked off with {thing} from my stall.", "Shoplifter. Had {thing} right off the counter.",
        "They had {thing} off the stall while I turned my back. Once. I turned it once.", "I've been robbed at my own stall. They took {thing}.",
        "Somebody's had {thing} off my stall. Without paying, which is the main thing.", "Somebody's had {thing}. Not sold. Gone."};
    public static final String[] VICTIM_CHEATED = {"I've been swindled out of {thing}.", "Somebody's cheated me of {thing}. I thought it was a fair price.",
        "I was had for {thing}. I'd like it on the record that I'm usually sharp.", "That's {thing} gone. Fraud. That's the word, isn't it? Fraud.",
        "I paid {thing} for something that wasn't.", "Taken for a fool, and for {thing}. Write that down. Not the fool part."};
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
    /** A child, when the kind is not known: something wrong, no detail. */
    public static final String[] CHILD = {"Somebody was being sneaky at {place}. I saw. Am I in trouble?", "Something's wrong at {place}. A grown-up should look.",
        "I saw somebody doing something they shouldn't, at {place}. Are you cross?", "Somebody broke a rule at {place}. A big one, I think.",
        "I'm not supposed to tell tales. But at {place}, somebody did a bad thing.", "There's something not right at {place}. I came straight to you."};

    // [crimelines] A child says what it saw, by the kind of crime, in its own words: what was done and where, never who, and
    // nothing of anybody hurt unless somebody was. {thing} only where the case has one to give: "a window", "a loaf of bread".

    /** Pickpocketing. */
    public static final String[] CHILD_PURSE = {"Somebody put their hand in a grown-up's pocket at {place} and took the coins out. They didn't even notice.",
        "At {place} somebody stood too close to someone, and then they had their money. That's stealing, isn't it?",
        "I saw somebody take coins out of a purse at {place}. It wasn't their purse. I could tell.",
        "Somebody's fingers went in a pocket at {place} and came out with money. Very fast. Like a trick, but not a nice one.",
        "At {place} somebody bumped into someone on purpose and said sorry and took their coins. The sorry wasn't real.",
        "There's a pickpocket at {place}. I know the word. Mum said watch your pockets, so I was watching everybody's."};
    /** Burglary: a house. */
    public static final String[] CHILD_HOUSE = {"Somebody went into a house at {place} that isn't theirs and came out with things. They didn't knock.",
        "I saw someone come out of a house at {place} with their arms full. It's not their house. I know who lives there.",
        "Somebody's been in a house at {place} and opened the chest. I heard the lid. Chests have a noise.",
        "There was somebody in a house at {place} when nobody was home. I know nobody was home because I'd knocked.",
        "At {place} somebody carried things out of a house very quietly. Quiet is how you know it's naughty.",
        "Somebody took things out of a house at {place}. I watched from behind the fence. I wasn't hiding. I was just there."};
    /** Vandalism: {thing} is what was broken ("a window"). */
    public static final String[] CHILD_BROKEN = {"Somebody broke {thing} at {place} on purpose. With a stone. It went everywhere.",
        "I heard a smash at {place}. It was {thing}. Somebody did it and walked off like it wasn't them.",
        "Somebody's smashed {thing} at {place}. I didn't touch the bits. Mum says never touch the bits.",
        "At {place} somebody broke {thing}, and they weren't even cross. They just did it.",
        "Somebody broke {thing} at {place}. It was fine at breakfast. I know because I looked at it.",
        "I saw somebody break {thing} at {place}. Then they looked round to see if anyone saw. I did."};
    /** Shoplifting: {thing} is what was taken ("a loaf of bread"). */
    public static final String[] CHILD_STALL = {"Somebody took {thing} off a stall at {place} and didn't pay. I watched. No coins at all.",
        "At {place} somebody picked up {thing} from the stall and just kept walking. You're meant to stop and pay.",
        "Somebody put {thing} under their coat at {place}. It was from the stall. Coats aren't for that.",
        "The stall at {place}. Somebody took {thing} while the stall person was looking the other way. I was looking the right way.",
        "Somebody stole from the stall at {place}. I know because they hurried, and you don't hurry with shopping.",
        "I saw someone take {thing} from a stall at {place} without paying. I'm not allowed to do that, so they aren't either."};
    /** Fraud: cheated of money. */
    public static final String[] CHILD_CHEATED = {"Somebody told a grown-up a story at {place} and the grown-up gave them money. The story wasn't true. I could tell.",
        "At {place} somebody sold someone a thing for lots of coins, and the thing was rubbish. That's cheating.",
        "Somebody tricked a grown-up out of their money at {place}. Grown-ups aren't meant to fall for tricks.",
        "I heard somebody at {place} promise something and take the coins. Then they laughed, round the corner.",
        "Somebody showed a paper at {place} and got money for it. I think the paper was made up. The seal was wobbly.",
        "At {place} somebody cheated. Not at a game. With real money."};
    /** Theft from the town's stores. */
    public static final String[] CHILD_STORES = {"Somebody took things out of the town's stores at {place}. At night. I was meant to be asleep.",
        "I saw somebody filling their arms from the stores at {place}. Nobody wrote it in the book.",
        "Somebody went in the stores at {place} and came out with more than they went in with.",
        "Somebody's been taking from the stores at {place}. The big chest. I saw the lid go up.",
        "At {place} somebody carried a sack out of the stores and went the long way round. The long way is for sneaking.",
        "The stores at {place}. Somebody helped themselves. That's what Dad calls it when it's stealing."};
    /** Smuggling: goods slipped out of the stores. */
    public static final String[] CHILD_SMUGGLING = {"Somebody carried things out of the stores at {place} and hid them somewhere else. Not the right place.",
        "At {place} somebody loaded up from the stores and went off out of town with it. Not on a cart. Sneakily.",
        "I saw someone take a bundle from the stores at {place} and put it somewhere secret. I nearly know where.",
        "Somebody's been moving things out of the stores at {place} in the dark. Proper work happens in the day.",
        "At {place} somebody put the town's things in their own bag. Then they whistled. People whistle when they've done something.",
        "Somebody took the town's things out at {place} and didn't write it down. You have to write it down. I've seen."};
    /** Poaching: a beast from the pen. */
    public static final String[] CHILD_BEAST = {"Somebody took an animal out of the pen at {place}. It wasn't theirs. It went quietly, which I think is sad.",
        "At {place} somebody opened the pen and led one away and shut the gate again. Very tidy, for stealing.",
        "There's one less in the pen at {place}. I count them. Somebody took one in the dark.",
        "I saw somebody walk off with one of the animals from the pen at {place}. It looked back at me.",
        "Somebody's taken an animal from the pen at {place}. I'd named it. Not officially.",
        "At {place} somebody climbed in the pen and came out with one. You're not allowed in the pen. I've been told."};
    /** Forgery: a bad coin passed. */
    public static final String[] CHILD_COIN = {"Somebody paid at {place} with a coin that was wrong. It was the wrong colour, and it bent a bit.",
        "At {place} somebody gave a pretend coin to the stall. I know it was pretend because they looked so pleased.",
        "Somebody's spending funny money at {place}. I bit a coin once and Mum was cross. This one would taste wrong.",
        "I saw a coin at {place} that wasn't a real coin. Somebody bought things with it. That's not fair on the stall.",
        "Somebody passed a bad coin at {place}. It sounded wrong when it dropped. Real ones ring.",
        "At {place} somebody bought something with a coin they made themselves. You can't make coins. Only the town can."};
    /** Theft of any sort (a charge before the court). */
    public static final String[] CHILD_THEFT = {"Somebody took something that wasn't theirs at {place}. I saw them put it away quick.",
        "At {place} somebody picked a thing up and walked off with it. It belonged to someone else.",
        "Somebody stole at {place}. I saw. They didn't look sorry.", "I saw somebody take something at {place} when nobody was looking. Except me. I was looking.",
        "Somebody's been taking things at {place}. They put it in their bag and pretended to look at the sky.",
        "At {place} somebody helped themselves to something. It's stealing when it's not yours."};
    /** An assault: somebody hit, somebody down. Plain, never more. */
    public static final String[] CHILD_ASSAULT = {"Somebody hit somebody at {place}. Really hit them. Not playing. Can I stay with you?",
        "There was fighting at {place}. A grown-up fell over and stayed down. I don't want to go back.",
        "Somebody went for someone at {place}. There was shouting. I hid. Is that all right?",
        "Somebody's lying down at {place} and they won't get up. Somebody pushed them over. Please come.",
        "At {place} a grown-up hit another grown-up. Grown-ups are meant to use words.",
        "Somebody got hurt at {place}. On purpose. I saw the start and then I shut my eyes."};
    /** A body (a murder, a death): somebody who won't wake. Nothing more. */
    public static final String[] CHILD_BODY = {"Somebody's lying down at {place} and they won't get up. Can I stay with you?",
        "There's somebody at {place} who won't wake up. I said hello. They didn't say anything.",
        "Something bad happened at {place}. Somebody's not moving. I want my mum.",
        "I found somebody at {place}. They're very still. I don't think they're asleep.",
        "Somebody's on the ground at {place}. I didn't touch them. I came straight here.",
        "There's a grown-up at {place} and they won't get up. I don't want to talk about it. Hold my hand?"};
    /** Resisting the watch. */
    public static final String[] CHILD_RESISTING = {"The watch tried to take somebody at {place} and they wouldn't go. They pulled away and shouted.",
        "At {place} a guard said stop and the person didn't stop. You're meant to stop.",
        "Somebody pushed the watch at {place}. You don't push the watch. Even I know that.",
        "There was a grown-up at {place} who wouldn't do what the guard said. They made a fuss. A big one.",
        "Somebody ran off from the watch at {place}. The guard was very red after.",
        "At {place} somebody argued with the watch and wriggled. Like me at bathtime, but a grown-up."};
    /** Out of the cells. */
    public static final String[] CHILD_JAILBREAK = {"Somebody got out of the cells at {place}. They're not meant to come out till they're let.",
        "I saw somebody climb out of the watch house at {place}. Quick, and looking over their shoulder.",
        "At {place} somebody who was locked up isn't locked up any more. I saw them go.",
        "Somebody's escaped from {place}. Like in a story, except nobody cheered.",
        "The one in the cell at {place} is out. Nobody let them. They let themselves.",
        "Somebody ran away from the cells at {place}. The door was open and it shouldn't have been."};
    /** A fine not paid. */
    public static final String[] CHILD_FINE = {"The watch said somebody had to pay, and they haven't. I saw them at {place} buying a pie.",
        "Somebody owes the watch money and went past {place} without paying. They walked faster by the watch house.",
        "At {place}, somebody who's meant to pay a fine was spending coins on other things. That's not the right order.",
        "Somebody hasn't paid what the council said. I heard them say they weren't going to. At {place}.",
        "The one with the fine was at {place}. They've got coins. I saw. They just don't want to give them.",
        "Somebody's dodging their fine. That's what Dad called it. I saw them at {place}, dodging."};
    /** A child that saw it shouts as it goes: nothing of what. */
    public static final String[] CHILD_NOTICED = {"I saw that! I'm telling!", "That's not allowed! I'm getting a grown-up!", "I saw! I saw what you did!",
        "I'm telling the watch. I am. Right now.", "Mum! Something's happened!", "That's naughty! Grown-up! Grown-up!"};
    /** Said after a child's statement to the watch. */
    public static final String[] CHILD_TAIL = {"Am I in trouble?", "I'm not telling tales. It's true.", "Can I go now?", "Don't tell them it was me who said.",
        "I've been good all day, if that helps.", "That's everything. I think. Yes."};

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
    /** A child, asked what it saw, of a body or anything it should not have to say. */
    public static final String[] CHILD_SAW = {"I don't want to say. Ask my mum.", "I just saw something bad. That's all.", "Can I go home now?",
        "I didn't look. I shut my eyes.", "I don't remember. I don't want to.", "A grown-up knows. Ask a grown-up."};

    // [crimelines] A child, asked what it saw, by the kind: how it was done, in its words. Never who, and never more than plain.

    public static final String[] CHILD_SAW_PURSE = {"They stood very close, and then their hand went in, and out, and they walked off normal.",
        "It was quick. Hand in the pocket, coins out. Like a magic trick nobody clapped for.", "They said sorry for bumping. But they bumped on purpose. I saw them aim.",
        "The coins went from one pocket to another pocket. The wrong pocket.", "I didn't see their face. Just the hand. It was a sneaky hand.",
        "They didn't run. That's the clever bit. They just walked, like they'd paid for it."};
    public static final String[] CHILD_SAW_HOUSE = {"They went round the back, not the front. Then they came out with their arms full.",
        "The door was shut, and then it wasn't, and then it was again. Somebody was inside.", "I heard the chest lid. Then somebody came out carrying things.",
        "They looked left and right like at the road. Then they went in. Then they came out heavier.",
        "Somebody went in and stayed a while. Nobody stays a while in someone else's house.", "Their bag was flat going in. Coming out it wasn't flat."};
    public static final String[] CHILD_SAW_BROKEN = {"They picked up a stone and threw it. Then there was a crash and bits.", "They looked round first. Then smash. Then they walked off quick.",
        "I heard it before I saw it. Then I saw them walking away with their hands in their pockets.", "It was on purpose. You can tell. Accidents say oops.",
        "They hit it till it broke. Not hard. Just enough.", "Smash. Then nobody. Then I came to tell."};
    public static final String[] CHILD_SAW_STALL = {"They picked it up and looked at it and then didn't put it down. They put it in their coat.",
        "The stall person turned round and they took it. One, two, gone.", "They didn't give any coins. I watched their hands the whole time.",
        "They walked off fast with it. Not running. Fast walking. That's worse.", "They asked how much, and took it while the answer was happening.",
        "It went under their arm. Then they whistled. Nobody whistles that much."};
    public static final String[] CHILD_SAW_CHEATED = {"They talked a lot and very nicely. Then they had the money and the other one didn't.",
        "They had a paper and said it was important. I don't think it was important.", "They shook hands and smiled. Then they went off quick and stopped smiling.",
        "It was a trick. A grown-up one. With coins.", "The other one counted out coins. Lots. For nothing much.",
        "They said 'trust me'. Dad says never trust anyone who says that."};
    public static final String[] CHILD_SAW_STORES = {"The doors were open and somebody was carrying sacks. Lots of sacks. In the dark.",
        "They kept looking back at the houses. Then they filled up from the stores and went.", "They took things and didn't write in the book. There's a book.",
        "There was a lantern by the stores, and then no lantern, and then somebody walking with a sack.", "Three trips. I counted. Three.",
        "They went in empty and came out full. Twice."};
    public static final String[] CHILD_SAW_SMUGGLING = {"They took things from the stores and went the wrong way. Away from town.",
        "They hid a bundle under some hay. Then they went back for another one.", "They loaded up quietly. Quiet is a clue. Mum says so about me.",
        "It was the town's things. They put them in their own bag.", "They kept stopping to listen. Then they went on. Then they stopped again.",
        "It went out of the stores and didn't come back. Neither did they, for ages."};
    public static final String[] CHILD_SAW_BEAST = {"They opened the gate and one came out after them. Then they shut the gate again.",
        "The animals made a noise in the dark, and then one was gone.", "They had a lead and some food. It went with them because of the food.",
        "They climbed in the pen and climbed out with one. The others watched.", "They walked off with it. Not quickly. Animals don't go quickly.",
        "It went away and it didn't want to. It kept stopping."};
    public static final String[] CHILD_SAW_COIN = {"They paid with a coin that went clunk instead of ching.", "The coin was a bit grey. Real coins aren't grey.",
        "They gave the coin and went before anybody looked at it properly.", "They had a few like that. They picked that one out specially.",
        "It went in the box without anybody biting it. I would have bitten it.", "It looked like a coin from far away. Not from close."};
    public static final String[] CHILD_SAW_THEFT = {"They picked it up and put it away. Quick, like they'd practised.",
        "Nobody was looking except me. They didn't check for me.", "They walked off with it like it was theirs. It wasn't.",
        "They took it and didn't say thank you or anything.", "It went in their bag. Then they looked at the sky. Nobody looks at the sky that long.",
        "I saw their hands do it. Not their face."};
    public static final String[] CHILD_SAW_ASSAULT = {"There was shouting and then hitting. I shut my eyes after that.", "They pushed, and then they hit. I don't want to say more.",
        "I saw the start. I didn't watch the rest. I ran.", "It was loud. Somebody fell over. Can I go home now?",
        "Grown-ups were fighting. One of them was a lot angrier.", "I don't want to say. Ask my mum."};
    public static final String[] CHILD_SAW_RESISTING = {"The guard held their arm and they pulled it back. Then there was a lot of shouting.",
        "They said 'I'm not going' about four times.", "They wriggled, and the guard said a word I'm not allowed to say.",
        "They pushed the guard. The guard didn't fall over, but nearly.", "They ran a bit. Then the guard ran more.",
        "They wouldn't do as they were told. Mum says that about me, but this was worse."};
    public static final String[] CHILD_SAW_JAILBREAK = {"The cell door was open and they came out quietly and went round the back.",
        "They climbed. Then they jumped down. Then they ran.", "They saw me and put a finger on their lips. I didn't promise anything.",
        "They came out of the watch house without a guard. Usually there's a guard.", "They went off towards the edge of town. Fast.",
        "Nobody was on the door. They noticed before anyone else did."};
    public static final String[] CHILD_SAW_FINE = {"They had coins. I heard them jingle. They went past the watch house without stopping.",
        "They said the fine was daft and they weren't paying it. Out loud.", "They bought a pie. With money. Money they owe.",
        "They crossed the road when they saw a guard.", "They counted their coins and put them all back in their pocket.",
        "They laughed about it. The fine, I mean."};

    // ------------------------------------------------------------------ [crimefix] the victim's own words

    /**
     * The victim's pool by the kind of crime (the detective's or the petty one's names: SHOPLIFTING, PICKPOCKET, BURGLARY,
     * VANDALISM, FRAUD, ASSAULT, MURDER, STORES, SMUGGLING, POACHING, FORGERY).
     */
    public static String[] victimPool(String kind) {
        return switch (kind) {
            case "SHOPLIFTING" -> VICTIM_STALL;
            case "PICKPOCKET" -> VICTIM_PURSE;
            case "BURGLARY" -> VICTIM_HOUSE;
            case "VANDALISM" -> VICTIM_BROKEN;
            case "FRAUD" -> VICTIM_CHEATED;
            case "POACHING" -> VICTIM_BEAST;
            case "FORGERY" -> VICTIM_COIN;
            case "STORES", "SMUGGLING" -> VICTIM_STORES;
            default -> VICTIM_ASSAULT;
        };
    }

    /**
     * [crimelines] A child's report by the kind of crime (the detective's, the petty one's or the court's names): what it saw
     * done, never who. Only an assault or a body has anybody lying down.
     */
    public static String[] childPool(String kind) {
        return switch (kind) {
            case "PICKPOCKET" -> CHILD_PURSE;
            case "BURGLARY" -> CHILD_HOUSE;
            case "VANDALISM" -> CHILD_BROKEN;
            case "SHOPLIFTING" -> CHILD_STALL;
            case "FRAUD" -> CHILD_CHEATED;
            case "STORES" -> CHILD_STORES;
            case "SMUGGLING" -> CHILD_SMUGGLING;
            case "POACHING" -> CHILD_BEAST;
            case "FORGERY" -> CHILD_COIN;
            case "THEFT" -> CHILD_THEFT;
            case "ASSAULT" -> CHILD_ASSAULT;
            case "MURDER", "MANSLAUGHTER" -> CHILD_BODY;
            case "RESISTING" -> CHILD_RESISTING;
            case "JAILBREAK" -> CHILD_JAILBREAK;
            case "UNPAID_FINE" -> CHILD_FINE;
            default -> CHILD;
        };
    }

    /** [crimelines] A child, asked what it saw, by the kind of crime: how it was done; of a body, nothing. */
    public static String[] childSawPool(String kind) {
        return switch (kind) {
            case "PICKPOCKET" -> CHILD_SAW_PURSE;
            case "BURGLARY" -> CHILD_SAW_HOUSE;
            case "VANDALISM" -> CHILD_SAW_BROKEN;
            case "SHOPLIFTING" -> CHILD_SAW_STALL;
            case "FRAUD" -> CHILD_SAW_CHEATED;
            case "STORES" -> CHILD_SAW_STORES;
            case "SMUGGLING" -> CHILD_SAW_SMUGGLING;
            case "POACHING" -> CHILD_SAW_BEAST;
            case "FORGERY" -> CHILD_SAW_COIN;
            case "THEFT" -> CHILD_SAW_THEFT;
            case "ASSAULT" -> CHILD_SAW_ASSAULT;
            case "RESISTING" -> CHILD_SAW_RESISTING;
            case "JAILBREAK" -> CHILD_SAW_JAILBREAK;
            case "UNPAID_FINE" -> CHILD_SAW_FINE;
            default -> CHILD_SAW;
        };
    }

    /**
     * [crimelines] What a child calls the thing taken or broken, for its {thing}: "a window", "a loaf of bread"; never "my",
     * it isn't the child's.
     */
    public static String childThing(String kind, String goods) {
        String g = goods == null ? "" : goods.trim();
        boolean none = g.isEmpty() || g.equals("nothing much") || g.equals("goods") || g.equals("property") || g.equals("things")
            || g.startsWith("something");
        if (none) return "something";
        return goods(g);
    }

    /**
     * What the victim says was taken or broken, short and in its own mouth: "3 coins", "a loaf of bread", "my window". From
     * the case's goods ("a bread", "3 iron ingots", "a window"), its coins, and its kind.
     */
    public static String thing(String kind, String goods, int coins) {
        String g = goods == null ? "" : goods.trim();
        String money = coins > 0 ? coins + (coins == 1 ? " coin" : " coins") : "some coins";
        return switch (kind) {
            case "PICKPOCKET", "FRAUD" -> money;
            case "FORGERY" -> "a bad coin";
            case "VANDALISM" -> g.isEmpty() || g.equals("property") || g.startsWith("something") ? "my things" : mine(g);
            case "POACHING" -> g.isEmpty() ? "a beast" : goods(g);
            case "SHOPLIFTING" -> g.isEmpty() || g.equals("nothing much") || g.equals("goods") ? "some stock" : goods(g);
            default -> g.isEmpty() || g.equals("nothing much") || g.equals("things") ? "a few things" : goods(g);
        };
    }

    /** "a window" to "my window". */
    private static String mine(String g) {
        String l = g.toLowerCase(java.util.Locale.ROOT);
        if (l.startsWith("a ")) return "my " + g.substring(2);
        if (l.startsWith("an ")) return "my " + g.substring(3);
        if (l.startsWith("the ")) return "my " + g.substring(4);
        if (l.startsWith("my ")) return g;
        return "my " + g;
    }

    /** Goods as said: bread by the loaf. */
    private static String goods(String g) {
        String l = g.toLowerCase(java.util.Locale.ROOT);
        if (l.equals("a bread")) return "a loaf of bread";
        if (l.matches("\\d+ bread")) return l.replace(" bread", " loaves of bread");
        return g;
    }
}
