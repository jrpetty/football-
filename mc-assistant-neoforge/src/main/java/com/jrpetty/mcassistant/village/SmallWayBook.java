package com.jrpetty.mcassistant.village;

import java.util.ArrayList;
import java.util.List;

/**
 * [alike107] The little ways folk have: the thing about it that people mention ("counts everything twice"). Each folk has two, and does them
 * where they can be seen (SmallWays): what brings one on, what it looks like, and what is said. The first sixteen are the old ones, their
 * words as they were, so that a town saved before this keeps the folk it knew.
 */
public final class SmallWayBook {

    private SmallWayBook() {}

    /** What brings it on. */
    public enum Cue { WORK, IDLE, DAWN, DUSK, NIGHT, RAIN, SKY, FOLK, GUARD, PLAYER, CHICKEN, COW, CAT, DOG, BEE, FLOWER, WATER, DOOR, BELL, TREE, FIRE, COLD }

    /** What it looks like: a gesture (Manner's idles, by name) and what is seen over its head ("" for nothing). */
    public record Way(String seen, String mine, Cue cue, String gesture, String sign, String[] lines) {}

    /** How many of them are the old ones. */
    public static final int OLD = 16;

    private static final List<Way> ALL = new ArrayList<>();

    public static List<Way> all() {
        return ALL;
    }

    /** Which one this is, as others say it; -1 if it is none of them. */
    public static int byWords(String seen) {
        for (int i = 0; i < ALL.size(); i++) if (ALL.get(i).seen().equals(seen)) return i;
        return -1;
    }

    private static void add(String seen, String mine, Cue cue, String gesture, String sign, String... lines) {
        ALL.add(new Way(seen, mine, cue, gesture, sign, lines));
    }

    static {
        add("hums while working", "hum while I work", Cue.WORK, "TAP", "note", "Hm, hm-hm, hmm.", "Hmm-hm. What? Oh. I do that.", "Dum, da-dum. It's only got the one part.", "Hm-hm-hm. I'll have this in my head all day.", "Hmmm, hm. It helps the time along.", "La, la. Was that out loud?");
        add("collects pretty stones", "collect pretty stones", Cue.IDLE, "SCRATCH", "stone", "Look at this one. It's got a stripe.", "No, that's just a stone. That one, though.", "I've a shelf of these. I've two shelves.", "It fits in the hand. That's how you know.", "This one looks like a potato. I'm keeping it.", "Don't kick that. Give it here.");
        add("never misses a sunrise", "never miss a sunrise", Cue.DAWN, "STRETCH", "sun", "There it is. Right on time.", "A good one, that. Seven out of ten.", "Worth getting up for. Just.", "Every one's different. Don't tell me they're not.", "Nobody else up. All mine.", "Morning, sun.");
        add("talks to the chickens", "talk to the chickens", Cue.CHICKEN, "TAP", "", "And I said to them, I said, no.", "You wouldn't believe the day I've had.", "That's what I think, too.", "Don't look at me like that. I fed you.", "You're a good listener. You've no choice.", "Between you and me, I don't trust the cow.");
        add("is afraid of the dark", "am afraid of the dark", Cue.DUSK, "CROSSED", "worry", "It's getting dark. Is it getting dark?", "Somebody light that lamp.", "I'll walk with you. For your sake.", "What was that?", "I'm not scared. I just like to see things.", "I'll be indoors. With the lamp.");
        add("counts everything twice", "count everything twice", Cue.WORK, "SCRATCH", "", "Eleven, twelve. One, two, three...", "Fourteen. Let me just check. Fourteen.", "It was nine the first time. It's nine. Good.", "Don't talk. I'll have to start again. I'll have to start again.", "Six and six. That's twelve. And again.", "Twice. Always twice. Once isn't counting.");
        add("can't sit still", "can't sit still", Cue.IDLE, "TAP", "", "What's next? Is there a next?", "I'll just walk to the end and back.", "I sat down once. It didn't take.", "My foot does that. Ignore it.", "Shall we go somewhere? I'll go somewhere.", "Right. Right. What was I doing?");
        add("keeps a diary", "keep a diary", Cue.DUSK, "READ", "", "Met a traveller. Muddy boots. That's you.", "\"Dear diary. Wood again.\"", "What day is it? I need it for the top of the page.", "I'll put you in. A small part.", "I write it all down. All of it.", "\"Nothing happened.\" That's three pages, that.");
        add("names every tool", "name every tool I own", Cue.WORK, "TAP", "", "Come on, Gladys. One more.", "This is Bernard. Bernard's having a day.", "Don't you break on me, Mabel.", "That one's called Trouble. You'll see why.", "I had one called Duke. We don't talk about Duke.", "This one hasn't got a name yet. It has to earn it.");
        add("hates the rain", "hate the rain", Cue.RAIN, "CROSSED", "angry", "No. No, no. Not again.", "It's gone down my neck.", "Who asked for this?", "It waits for me. It waits until I'm out.", "I'll be dry by spring.", "Water should stay in the river.");
        add("loves the rain", "love the rain", Cue.RAIN, "STRETCH", "happy", "Oh, that's lovely. Stand in it. Go on.", "Hear it on the roofs?", "Best weather there is.", "Everything smells better now.", "They've all gone in. More for me.", "It only gets you wet once.");
        add("tells terrible jokes", "tell terrible jokes", Cue.PLAYER, "LAUGH", "", "What do you call a sheep with no legs? A cloud.", "I'd tell you the one about the roof. It'd go over your head.", "I knew a skeleton who'd no body to go with.", "Why's the well so quiet? It keeps it all down.", "I bought a shovel. Ground-breaking.", "My pick and I split up. It couldn't handle me.");
        add("always knows the time", "always know the time", Cue.SKY, "SCRATCH", "", "That's {hour}, that is. Near enough.", "{Hour}. Go on, check.", "I don't need the bell. It's {hour}.", "You're late. I don't know what for. It's {hour}.", "It'll be dark in a while. I can say how long, if you like.", "{Hour}, by my reckoning. The sun agrees.");
        add("whistles badly", "whistle, badly", Cue.WORK, "TAP", "note", "Phwee, phw... phhh.", "It's a tune. It's meant to do that.", "Phweee. Dogs like it. Some dogs.", "I nearly had it then.", "Phh. My lips are dry.", "Everybody always leaves when it gets to the good bit.");
        add("sings in the bath", "sing in the bath", Cue.WATER, "TAP", "note", "Ohhh, the river's wide, and the soap is gone...", "It sounds better with walls round it.", "La la laaa. You should hear it with an echo.", "I only know the first verse. I sing it a lot.", "Water does something for my voice.", "They've asked me to shut the window.");
        add("remembers every birthday", "remember every birthday", Cue.FOLK, "WAVE", "", "Yours is coming up, {who}. I've not forgotten.", "{Who}. Older every year. I keep count.", "I know what day you were born, {who}. Everybody finds that nice.", "It was somebody's birthday last week. Nobody said. I said.", "When's yours, {who}? I'm joking. I know when.", "I've a list, {who}. You're on it.");

        // ------------------------------------------------------------ the new ones
        add("apologises to trees", "say sorry to trees", Cue.TREE, "SCRATCH", "", "Sorry about your friend.", "It's nothing personal.", "You've been here longer than any of us. I know.", "I'll plant another. I said I would.", "Lovely bark. Sorry. Lovely, though.", "I didn't mean the axe. Well. I did.");
        add("bows to cats", "bow to cats", Cue.CAT, "TAP", "happy", "Good day to you. No, don't get up.", "You look very well.", "I know my place.", "It nodded. Did you see? It nodded.", "After you.", "They run this town. I just work here.");
        add("calls every dog \"sir\"", "call every dog \"sir\"", Cue.DOG, "WAVE", "heart", "Morning, sir.", "Quite right, sir.", "You've a stick, sir. A very good stick.", "Shake my hand, sir. The other one's fine.", "At your service, sir.", "Sir's been in the river.");
        add("tells the cows their troubles", "tell the cows my troubles", Cue.COW, "CROSSED", "", "So I said fine. But it wasn't fine.", "You've got it easy. Grass. That's your whole day.", "Anyway. How are you?", "Don't repeat that.", "You've lovely eyes. You've heard that before.", "I feel better for that. You can go back to it.");
        add("shuts every door twice", "shut every door twice", Cue.DOOR, "SCRATCH", "", "Shut. And shut.", "Did I shut that? I shut that.", "I'll just go back and look.", "You can't be too sure about a door.", "It clicked. It has to click.", "Somebody in this town was born in a barn.");
        add("bids the bell good morning", "say good morning to the bell", Cue.BELL, "WAVE", "", "Morning, old thing.", "Not too loud today, please.", "It's the only one that's never late.", "You and me, first up again.", "I'd give it a wipe, if I could reach.", "It heard me. It hums back.");
        add("smells every flower", "stop to smell every flower", Cue.FLOWER, "TAP", "happy", "This one's better than yesterday.", "Go on. Have a smell. It's free.", "Bee. Bee! There was a bee.", "It doesn't smell of much. I like to check.", "I'm late. It was the flowers.", "That's a Tuesday smell, that.");
        add("gives the weather out, wrongly", "always know what the weather will do", Cue.SKY, "SCRATCH", "", "Rain by noon. Mark me.", "Dry till Friday. Or not.", "Snow. I can feel it in my elbow.", "It'll blow over. If there's anything to blow.", "I said it'd be fine, and part of it was.", "See that cloud? No? That's how you know.");
        add("winks at everybody", "wink at everybody", Cue.PLAYER, "WAVE", "", "You know.", "Say no more.", "I'll not tell if you don't.", "There's nothing to know. I just like doing it.", "Between us.", "I've something in my eye, as well.");
        add("argues with themself", "argue with myself", Cue.IDLE, "CROSSED", "", "No. Well, yes. No.", "I told you that. I did. You weren't listening.", "Left. It's always been left. Right, then.", "I'm winning.", "Fine. Have it your way. I always do.", "We've agreed to leave it there.");
        add("practises speeches", "practise my speeches", Cue.IDLE, "WAVE", "", "Friends! No. Neighbours! No.", "\"And that, my friends, is why the fence.\"", "How was that? You weren't meant to hear it.", "And then they all clap. That's the next bit.", "\"I am not one for words.\" Then I go on for an hour.", "I've one ready for every occasion. I'm short of occasions.");
        add("is always cold", "am always cold", Cue.COLD, "CROSSED", "", "Is it me, or is it cold?", "I've two shirts on. Three.", "I'd stand in the furnace if they let me.", "Feel that hand. That's a living hand.", "Who left the outside open?", "I was warm once. It was a Wednesday.");
        add("is always hungry", "am always hungry", Cue.IDLE, "SCRATCH", "", "Is somebody cooking? Somebody's cooking.", "I've eaten. That was ages ago.", "What's that you've got? Is it food? Never mind.", "I could manage a pie.", "I don't get hungry. I stay hungry.", "Breakfast was good. Both of them.");
        add("blames the wind", "blame the wind", Cue.WORK, "CROSSED", "", "That was the wind.", "It wasn't like that when I left it. Wind.", "You can't get anything straight in this wind.", "There isn't any now. There was.", "It took my hat, my list and my good mood.", "Wind. Ask anybody.");
        add("measures everything in boots", "measure everything in boots", Cue.WORK, "SCRATCH", "", "Seven boots. Seven and a heel.", "That's four boots out. Who built this?", "You're about seven boots tall.", "Hold this end. No, stand on it.", "It was nine boots yesterday. One of us shrank.", "Blocks? No. Boots.");
        add("feeds the birds", "feed the birds", Cue.DAWN, "WAVE", "", "Here you are. Share it. Share.", "That big one's a bully. I like him.", "They wait for me, you know.", "Crusts. They've better breakfasts than I have.", "Not on my hat. Thank you.", "They tell each other. There's more every day.");
        add("waves at the sunset", "wave at the sunset", Cue.DUSK, "WAVE", "sun", "Off you go, then.", "Same time tomorrow.", "It's rude not to.", "Look at that. All that red, and nobody paid for it.", "There it goes. It'll be back. It's always been back.", "Goodnight, big fellow.");
        add("says goodnight to the stars", "say goodnight to the stars", Cue.NIGHT, "WAVE", "", "Goodnight. Goodnight. Goodnight. This takes a while.", "That one's mine. I found it.", "They don't answer. They twinkle. It's the same thing.", "One's missing. No, there it is. Behind a cloud.", "Goodnight, you lot.", "You start at the left. That's how I do it.");
        add("scolds their tools", "tell my tools off", Cue.WORK, "CROSSED", "angry", "Call yourself an edge?", "I bought you. I can sell you.", "Straight. I said straight.", "Don't make me get the other one.", "You were fine yesterday. What's this?", "That's better. That's all I wanted.");
        add("guesses what you had for breakfast", "guess what people had for breakfast", Cue.PLAYER, "SCRATCH", "", "Bread. No. Fish. You had fish.", "Don't tell me. Potato.", "You skipped it. I can tell. It's in the walk.", "Something out of a pot. Am I close?", "Cake. For breakfast. I respect that.", "You've crumbs. That's cheating, though.");
        add("knocks on wood", "knock on wood", Cue.TREE, "TAP", "", "Touch wood. There. We're safe.", "Knock, knock. It's only for luck.", "Three times. It has to be three.", "I said nothing's gone wrong today. So I had to.", "It works. Nobody's proved it doesn't.", "One for me, one for the roof.");
        add("talks to the fish", "talk to the fish", Cue.WATER, "TAP", "", "I know you're in there.", "Come up. I only want a word.", "They're all listening. They've no ears, but they're listening.", "Don't take the shiny one. I'm telling you as a friend.", "Quiet lot today.", "I told a cod a secret once. It's kept it.");
        add("sleeps with their boots on", "sleep with my boots on", Cue.DUSK, "YAWN", "", "Off to bed. No, these stay on.", "You never know when you'll have to run.", "Saves time in the morning.", "I took them off once. It rained in.", "I've warm feet and a muddy blanket.", "Everybody says it's odd. Everybody's late for work.");
        add("jumps in puddles", "jump in puddles", Cue.RAIN, "LAUGH", "splash", "Stand back.", "That was a deep one.", "You're only as old as your boots.", "Ha! Got you. Sorry.", "There's a better one by the well.", "I'm soaked. It was worth it.");
        add("mutters sums", "do sums out loud", Cue.WORK, "SCRATCH", "", "Carry the four. Where did the four go?", "Sixty-four. It's always sixty-four.", "Times three, less the one that broke...", "If I do six an hour, I'm done on Thursday.", "Eight eights. Ask me. Go on.", "That can't be right. It's right. I don't like it.");
        add("thanks the fire", "thank the fire", Cue.FIRE, "TAP", "", "Much obliged.", "Good fire. That's a good fire.", "It keeps us warm and asks for a log. I know people worse than that.", "Thank you. Not so close.", "Look after it, and it'll cook your dinner.", "Evening, fire.");
        add("nods at bees", "nod to the bees", Cue.BEE, "TAP", "", "Ladies.", "Carry on. You're doing very well.", "After you. No, really, after you.", "Busy? Me too. Well. Busy-ish.", "I don't bother them. I've explained that to them.", "She knows me, that one.");
        add("never finishes a sentence", "never finish a sentence", Cue.PLAYER, "SCRATCH", "", "What I always say is, if you're going to do it, then you might as", "Did I tell you about the time I found that enormous", "The trouble with this town is that nobody ever", "I know who did it, you know. It was", "There's only one thing you must never do with a goat, and that's", "Remind me to tell you about the");
        add("tidies as they go", "tidy as I go", Cue.IDLE, "TAP", "", "Who left that there?", "It takes no time to put a thing back.", "There. That was bothering me.", "I'm not fussy. It was crooked.", "I'll just straighten that. And that.", "You've a leaf on you. Hold still.");
        add("has a story about every hill", "have a story about every hill", Cue.IDLE, "WAVE", "", "See that rise? My uncle lost a cow there. Twice.", "That's where it happened. I'll tell you when you're older.", "They say there's gold under it. I say it. I'm they.", "I rolled down that one. On purpose, the second time.", "It wasn't there when I was small. I was over there when I was small.", "That hill's got a name. Nobody agrees on it.");
        add("tests every bench", "test every bench", Cue.IDLE, "STRETCH", "", "Bit low, that one.", "The good one's by the well. Don't spread it about.", "I'd give that a six.", "Somebody's warmed it. No, thank you.", "You can tell a town by its benches.", "It wobbles. I like a wobble.");
        add("greets everyone twice", "greet everyone twice", Cue.FOLK, "WAVE", "", "Hello, {who}. Hello, {who}.", "Morning, {who}! Oh, and good morning.", "{Who}! I've said hello. Hello.", "I said it, didn't I, {who}? Well, hello.", "One for each eye, {who}.", "Hello again, {who}. It's been a moment.");
        add("compliments people's boots", "notice people's boots", Cue.FOLK, "TAP", "", "Good boots, {who}.", "New laces, {who}? I noticed.", "You walk well in those, {who}.", "Left one's coming loose, {who}. Still. Nice boots.", "I don't remember faces, {who}. I remember boots.", "Those have seen some road, {who}.");
        add("whistles for a dog they haven't got", "whistle for a dog I haven't got", Cue.IDLE, "WAVE", "note", "Here, boy! He's not real. I'm practising.", "He'd have loved this.", "Any day now I'll get one.", "Phweet! Force of habit. It isn't my habit yet.", "He'd be called Biscuit.", "Good boy. Well. He would be.");
        add("salutes the watch", "salute the watch", Cue.GUARD, "WAVE", "", "All quiet, {who}!", "Nothing to report, {who}. I looked.", "As you were, {who}.", "{Who}. At your service, whatever it is.", "Eyes open, {who}.", "I'd have made a good guard, {who}. Everyone says I would.");
        add("carries a leaf for the rain", "carry a leaf for the rain", Cue.RAIN, "SCRATCH", "", "It keeps one ear dry.", "Laugh. Go on. My left ear's bone dry.", "It was bigger this morning. I got hungry. I'm joking.", "I had a better leaf. It blew off.", "It's the idea of it.", "There's room for two, if you're thin.");
        add("predicts who'll marry", "guess who'll marry whom", Cue.FOLK, "LAUGH", "heart", "You'd suit a baker, {who}.", "I've an eye for these things, {who}. I'm never asked.", "Before the harvest, {who}. You wait.", "I called the last two. I called some others, as well.", "Who was that you were talking to, {who}?", "I'm saying nothing, {who}. But I've bought a hat.");
        add("hides snacks about town", "hide snacks about town", Cue.IDLE, "SCRATCH", "", "It was here. It was behind this one.", "Don't look over there.", "I've a biscuit within fifty steps of anywhere.", "The birds got one. I know it was the birds.", "You've not found an apple, have you? No reason.", "It's not hoarding if you forget where.");
        add("sniffs the air for trouble", "sniff the air for trouble", Cue.SKY, "SCRATCH", "", "Hm.", "Hm. No. Hm.", "Do you smell that? Hm.", "Something's coming. Or it's the cheese.", "Hm. That's not from here.", "I smelt the last one a day early. Nobody asked.");
        add("won't walk under a ladder", "won't walk under a ladder", Cue.WORK, "CROSSED", "worry", "I'll go round.", "It isn't fear. It's good sense.", "My cousin did. Next day, soup. Everywhere.", "You first. I'll watch what happens.", "There's always a way round. It's longer.", "I saw you do that. I'd be careful till Monday.");
        add("knows the names of ships", "know the names of ships", Cue.WATER, "READ", "", "The Patient Goat. That was a ship.", "There was one called Sorry. She sank.", "I'd call mine the Second Helping.", "You don't rename a boat. You just don't.", "I've ninety-one. I've seen two.", "She went out as the Hopeful. She came back as firewood.");
    }
}
