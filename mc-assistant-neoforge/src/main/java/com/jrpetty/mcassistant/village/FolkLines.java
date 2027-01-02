package com.jrpetty.mcassistant.village;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * [alike107] The things folk say most: hello and goodbye, how they are, what they are doing. Every woodcutter in every town used to say
 * "Felling timber."; these are enough that each has its own few (OwnWords). {place} is " at " and its plot's name or nothing, {depth} how deep,
 * {after} what for, {you} the player, {time} "Morning" and the like, {me} and {job} itself.
 */
public final class FolkLines {

    private FolkLines() {}

    private static final Map<String, String[]> ALL = new LinkedHashMap<>();

    /** The lines for this, or an empty list. */
    public static String[] of(String what) {
        return ALL.getOrDefault(what, new String[0]);
    }

    public static Map<String, String[]> all() {
        return ALL;
    }

    private static void put(String what, String... lines) {
        ALL.put(what, lines);
    }

    static {
        // ------------------------------------------------------------ at work
        put("do.WOOD", "Felling timber{place}.", "Trees{place}. They stand there, I stand here, then only one of us does.", "Chopping{place}. Stand over there. No, further.",
            "Logs{place}. Everything you can see used to be a tree, and I was probably there.", "This one's been leaning all morning{place}. One of us is going down.", "Cutting{place}. My axe and I aren't speaking.",
            "Wood for the stores{place}. They say it grows on trees.", "Working{place}. You can hear me from the square, so nobody can say I'm not.", "Taking the tall ones{place}. The short ones know they're next.",
            "Getting timber in{place}. Somebody wants a roof.");
        put("do.FARM", "Tending the fields{place}.", "Farming{place}. Bread doesn't grow on trees.", "Weeding, sowing, worrying about rain{place}. That's the whole trade.", "Getting the crop in{place} before the birds do.",
            "Bending over{place}, mostly.", "Wheat{place}. It was wheat last year, too.", "Watching things grow{place}. It's quicker if you don't stare. I stare.", "Feeding everybody you've ever met{place}.",
            "Hoeing{place}. It's the same row. It's always the same row.", "Growing supper{place}. It isn't supper yet.");
        put("do.MINE", "Digging{place}{depth}, after {after}.", "Down the hole{place}{depth}. After {after}, if there's any left.", "Swinging a pick{place}{depth}. The {after} won't walk out on its own.",
            "Rock, mostly{place}{depth}. Some {after}, now and then.", "Looking for {after}{place}{depth}. I've found a lot of things that aren't.", "Going down{place}{depth}. The coming up is extra.",
            "Making the hill lighter{place}{depth}. We're after {after}.", "Listening for water and hoping for {after}{place}{depth}.", "Following a seam{place}{depth}. It says {after}. Rock tells lies.",
            "Getting {after} out{place}{depth}. My candle's shorter than my shift.");
        put("do.RANCH", "Minding the animals{place}.", "Counting heads{place}. They will not stand still for it.", "Feeding this lot{place}. They act like I've never done it before.", "With the beasts{place}. Better company than some.",
            "Shearing, feeding, shutting gates{place}. Mostly shutting gates.", "One of the sheep is looking at me{place}. I'm looking back.", "Mucking out{place}. You'd know, if you stood nearer.",
            "Keeping them in{place}. They've all day to think about getting out.", "Seeing who's lame and who's pretending{place}.");
        put("do.SMELT", "Running the furnaces{place}.", "Feeding the fire{place}. It's never full.", "Ore in, ingots out, eyebrows off{place}.", "Watching iron get bored of being rock{place}.", "Keeping it hot{place}. In summer, too. Especially in summer.",
            "Smelting{place}. Don't touch that. Or that.", "Shovelling coal{place}. It's the glamorous end of the iron trade.", "Waiting on this batch{place}. You can't hurry a furnace. I've shouted.", "Raking out the ash{place}. It goes everywhere. Look at you.");
        put("do.FISH", "Fishing for the village{place}.", "Waiting for a bite{place}. I'm very good at the waiting.", "Fishing{place}. They were biting before you came. No, no. Stay.", "Keeping my line wet{place}.", "Arguing with a cod{place}. It's winning.",
            "Supper's in there somewhere{place}.", "Sat by the water{place}, and they pay me.", "Fishing{place}. The big one was this morning. You missed it. So did I.", "Untangling this{place}. Then fishing.");
        put("do.STORE", "Keeping the stores in order. You wouldn't believe the mess.", "Counting. Don't talk to me in numbers.", "Writing down what came in, and who says they didn't take it.", "Putting everything back where it was before you all got here.",
            "Looking for eleven torches. The book says there are eleven more torches than this.", "Stacking. There's a right way up for everything.", "Minding the stores. Some bring things in and some take things out, and only one lot smiles.",
            "Keeping the books straight. The shelves are another matter.", "Finding a place for all this. There isn't one.");
        put("do.HAUL", "Carrying for everyone. My back knows all about it.", "On a run. There's always a run.", "Taking things from where they are to where they should have been.", "Carrying. If it moved in this town, I moved it.", "Walking, with weight.",
            "Fetching. Then I'll be carrying. Then it's dinner.", "On my feet since the bell. They've mentioned it.", "Taking this over there. Then whatever's over there comes back here.", "Bringing somebody the thing they said they'd fetch themselves.");
        put("do.NONE", "Looking for a trade. The village will tell me what it needs.", "Between things. The things have been a while.", "Nothing yet. I'm open to offers, if you're offering.", "Seeing who's short of a pair of hands.", "Waiting for a trade to want me.",
            "Looking busy. How am I doing?", "Not much. It's harder than it looks.", "I'll turn my hand to anything. Nobody's said which anything.");
        put("do.SMITH", "At the forge{place}. Picks for the mine, blades for the watch.", "Hammering iron{place}. Hear that ring? That's a good blade.", "Making a pick for somebody who'll break it by Friday{place}.", "Hitting hot things until they're useful things{place}.",
            "At the anvil{place}. It's the only one who listens.", "Mending what the miners did to the last one{place}.", "Working iron{place}. Mind the sparks. They don't mind you.", "Getting an edge on this{place}. Don't test it on your thumb. I did.",
            "Banging about{place}. It sounds like temper. It's mostly work.");
        put("do.TAILOR", "At the loom{place}. Beds, rugs, banners, whatever the village is short of.", "Sewing{place}. Somebody always needs a new bed.", "Threading this needle{place}. I've been threading it since the bell.", "Cutting cloth{place}. Measure twice, they say. I measured once.",
            "Making a bed{place}. The making kind, not the tidying kind.", "Wool{place}. It's in my sleeves. It's in my soup.", "Stitching{place}. It's quiet work. It was.", "Making this lot look presentable{place}, one at a time.");
        put("do.BEEKEEP", "Seeing to the hives{place}. Mind the bees. They know me, not you.", "With the bees{place}. Honey's nearly ready.", "Moving slowly{place}. You should, too.", "Talking to the bees{place}. They like to be told things.",
            "Honey{place}. Only stung twice today, and once was my fault.", "Keeping bees{place}. Or they keep me. It's never been settled.", "Counting bees{place}. I got to nine.", "Waiting for the hive to fill{place}. They don't do overtime.");
        put("do.BREW", "Brewing{place}. Something for the watch's cuts and bruises.", "Minding the brews{place}. Don't touch the green one.", "Stirring{place}. If it goes blue, run.", "Making something for the guards{place}. It tastes like it works.",
            "Waiting for this to stop doing that{place}.", "Bottling{place}. The labels come later. It's exciting until then.", "Brewing{place}. Breathe through your mouth.", "Getting the measure right{place}. The last lot was a bit strong. They're fine. They're a bit louder.");
        put("do.ENCHANT", "At my table{place}, putting a little magic into the village's tools.", "Reading, mostly. And enchanting{place}. A blade that never dulls, that sort of thing.", "Letters keep flying out of this book{place}. I'm putting them back in order.",
            "Enchanting{place}. Don't sneeze.", "Making a pick luckier than its owner{place}.", "Working on a sword{place}. It's started humming. It'll stop. It should stop.", "Studying{place}. The blue stones do the work. I hold my hands out and look wise.", "Magic{place}. It's nine parts sitting down.");
        put("do.COOK", "Cooking{place}. Pull up a seat.", "In the kitchen{place}. The cider's fresh today.", "Feeding people who'll say they weren't hungry{place}.", "Peeling{place}. There are a lot of potatoes in this town.", "Stew{place}. Don't ask what's in it till you've had it.",
            "Keeping six pots from boiling over{place}. Five.", "At the stove{place}. If you smell burning, that's the other pan.", "Cooking{place}. Everybody's a critic, and they all have seconds.");
        put("do.SHOP", "Minding the shop{place}. Have a look round.", "Behind the counter{place}. Tools, potions, beds. What are you after?", "Selling things{place}. Well. Standing next to them.", "Keeping shop{place}. If you break it, we'll have a talk.",
            "Waiting on customers{place}. You look like one.", "Dusting{place}. The stock doesn't move, so I move the dust.", "Open for business{place}. It's been a day of people just looking.", "Doing the shelves{place}. If you see something, say something. Say it with coins.");
        put("do.BENCH", "At the shop's bench{place}. Whatever the shop's short of, I make it.", "Making for the shop{place}. Blades for the watch, picks for the mine, pots for the windowsills.", "Knocking this together{place}. It'll be on the shelf by the bell.",
            "At the bench{place}. They sell it, I make it, nobody asks who made it.", "Making another one{place}. Somebody bought the last one. I liked the last one.", "Working through the list{place}. It's a long list. Somebody keeps adding to it.",
            "Sawing{place}. If you hear a word you don't like, that was my thumb.", "Building stock{place}. There's a recipe for everything but a day off.");
        put("do.break", "Taking a breather. Back to work in a bit.", "A short break. Back to it in a bit.", "Resting my feet. They've had a day.", "Nothing, for once. Don't tell the boss. It's allowed, but don't tell them.", "Having my break. This is it. You're in it.",
            "Sitting down. I've been looking forward to it since I stood up.", "Five minutes. It was five minutes a while ago.", "Catching my breath. Then I'll go and lose it again.", "On my break. It's the best part of the trade.");
        put("do.done", "The day's done. I'll be off to bed soon.", "Work's over for today. I'll be off to bed soon.", "Finished. My back's still going.", "Nothing. I've earned it.", "All done till morning. Morning can wait its turn.", "Heading for my bed, by the slow way.",
            "Work's done, and nobody died. That's a good day.", "Seeing the day out.", "Putting my feet up, as soon as I find where I left the chair.");
        put("do.own", "My own time now: {hobby}.", "Day's work's done, so {hobby}.", "{Hobby}. It's my time, I'll spend it how I like.", "What does it look like? {Hobby}.", "{Hobby}. Nobody's paying me for this one.", "Bit of peace. {Hobby}.", "I've been waiting all day for this: {hobby}.",
            "{Hobby}, till somebody wants something.");
        put("do.follow", "Walking with you, of course!", "Following you. Where are we off to?", "Going where you go. I thought you knew.", "Keeping up. You walk fast.", "Coming along. Somebody should.", "I'm with you. Literally. Behind you.", "Seeing where this goes.");

        // ------------------------------------------------------------ how are you
        put("how.5", "Never better.", "Wonderful, thank you.", "I could sing.", "Better than I deserve.", "It's one of those days. A good one of those.", "I keep waiting for something to go wrong, and it doesn't.", "Can't stop smiling. It's starting to hurt.", "Top of the world. Mind the drop.");
        put("how.4", "Grand, thank you.", "Very well.", "Happy, as it happens.", "Good. Don't spread it about.", "I woke up and nothing ached.", "Doing well. I'd knock on wood, but I'd have to find some.", "Pleased with myself, for once.", "Good, and it's early yet.");
        put("how.3", "Can't complain.", "Well enough.", "Not bad at all.", "Standing up, moving about.", "I'll do.", "Better than yesterday. Yesterday wasn't much.", "All right. Ask me after dinner, it'll be better.", "Somewhere in the middle, and facing the right way.");
        put("how.2", "So-so.", "Middling.", "I've had better days.", "I'm here, aren't I?", "Getting by.", "It's a day. It's got a morning and an evening.", "Half and half. Don't ask which half this is.", "Ask me tomorrow.");
        put("how.1", "Fed up, if I'm honest.", "Not great.", "Tired of it all.", "It's been a long week, and it's not over.", "Low. It'll pass. It's taking its time.", "I got up. That's as far as I got.", "Do you want the truth, or \"fine\"? Fine.", "Not my best. You should have seen my best.");
        put("how.0", "Miserable.", "Awful. Thanks for asking.", "Don't ask.", "If it can go wrong, it's been round to my house.", "I've been sat here trying to think of one good thing. Give me a minute.", "Bad. There, I've said it.", "Rotten. How are you? No, go on. One of us should be well.", "I'd rather not say. It'd take all day.");
        put("how.coins", "I've {n} coins put by.", "I've saved {n} coins, you know.", "{n} coins in my purse, and more by market day.", "I've {n} coins to my name. It's a short name.", "{n} coins saved. I counted. I count most nights.", "And {n} coins under a floorboard. Forget I said that.",
            "{n} coins, and nothing I want to buy. Give me time.", "There's {n} coins says I'll manage.");
        put("how.need", "What I could do with is ", "What I need is ", "If I'm honest I need ", "All I'm short of is ", "I'd be right as rain with ", "I wouldn't say no to ", "Give me ", "What's missing is ");
        put("why.slept", "I slept in my own bed last night.", "A good night's sleep does wonders.", "Slept like a log. A log somebody had been kind to.", "I had a full night. I'd forgotten what they're like.", "Out like a lamp, up with the bell.", "Eight hours, and nobody shouted.");
        put("why.rough", "I didn't get a proper bed last night.", "Slept rough. My back knows it.", "I slept sitting up. I don't recommend it.", "The ground was my bed. It's a hard sort of bed.", "I've grass on one side of me from the night.", "Not much sleep. The stars were nice, for the first hour.");
        put("why.hungry", "I'm hungry, and that's the truth.", "My stomach's been growling all day.", "I'd eat a boot. I've looked at the boot.", "I missed a meal. It's all I can think about.", "When did we last eat? I know when. I'm asking if you know.", "Hungry. Everything looks like bread.");
        put("why.friends", "I've good friends here.", "The people here are good to me.", "There's always somebody to sit with.", "I've people. That's most of it.", "I can't get down the street without somebody stopping me. I like it.", "Friends about me. You can't dig for that.");
        put("why.lonely", "I don't really have anyone here.", "It's a lonely sort of life, some days.", "It's quiet at home. It's very quiet.", "I say good morning to the door.", "Everybody's got somebody. I've got a shelf.", "I could do with somebody to talk to. This is nice.");
        put("why.hobby", "I had time for some {hobby} lately.", "I got some {hobby} in. It clears the head.", "A bit of {hobby} puts a day right.", "There's been {hobby}. I can't ask for more.", "I sat down to some {hobby} and forgot what I was cross about.", "I've had my {hobby}. That helps.");
        put("why.busy", "Busy, mind. Always busy.", "They keep me at it.", "I've not sat down since the bell.", "There's a lot on.", "I've a list. The list's got a list.", "Rushed off my feet, but they're good feet.");
        put("why.short", "The village is short of food, though.", "The stores are low, mind. You can hear the bottom of the bin.", "There's not enough in the larder, and everybody's being polite about it.", "We could do with more on the table.", "Food's short. The bread's got thinner. I've noticed.", "I'd be easier if there was more in the stores.");

        // ------------------------------------------------------------ hello, goodbye
        put("hi", "{time}, {you}.", "Hello again, {you}.", "Oh, hello {you}.", "{time}. What can I do for you?", "{you}. How goes it?", "It's you. Good.", "{time}, {you}. Still here, then?", "There you are. What's the news?", "Hello, {you}. Mind the mud.", "{time}. I was about to go somewhere. It can wait.",
            "Ah, {you}. Come to help, or to watch?", "Hello. I had something to tell you. It's gone.");
        put("hi.friend", "{you}! Good to see you.", "There you are, {you}!", "Ah, my friend {you}.", "{you}! I was hoping you'd come by.", "I said you'd be along. Nobody believed me.", "{you}. Sit down. You look like you've been walking.", "Here's {you}. The day's looking up.", "You took your time, {you}. I'm glad you're here.",
            "I saved you a bit of gossip, {you}. I'd not have lasted the hour.", "{you}! Say something. I've been talking to myself.");
        put("hi.cool", "Hm. {you}.", "Oh. It's you.", "What is it?", "You again.", "Make it quick.", "{you}. I was having a nice day.", "I'm busy. I will be, in a minute.", "Say it, then.");
        put("hi.cold", "Oh. You.", "What do you want?", "Stay back.", "You've a nerve.", "Keep walking.", "I've nothing for you.", "I'd hoped you'd moved on.", "Not today. Not you.");
        put("first.GRUMPY", "Name's {me}. I'm {job}. What do you want?", "{me}. {Job}. That's enough about me.", "You're new. I'm {me}, {job}. Wipe your feet.", "I'm {me}. I'm {job}, and I'm busy. Go on.", "Hm. A stranger. {me}, {job}. We don't have to be friends.", "{me}. I'm {job}. I expect you want something.");
        put("first.SHY", "Oh. Hello. I'm {me}. I'm {job}.", "I'm {me}. Um. I'm {job}. Hello.", "Hello. Sorry. I'm {me}, {job}. Were you looking for somebody?", "You're new. So am I, inside. I'm {me}, {job}.", "{me}. That's me. I'm {job}. I don't usually go first.", "Oh, you're talking to me. I'm {me}, {job}.");
        put("first.SOCIABLE", "A new face! Welcome, welcome. I'm {me}, {job}. And you are {you}? Lovely.", "Hello, hello! I'm {me}, {job}. You must be {you}. I ask about everybody.", "Somebody new! {me}, {job}. I'll introduce you. To everyone. Come on.", "I'm {me}, {job}. {you}, is it? We're friends now, that's how it works.",
            "There you are! I'm {me}, {job}. I saw you coming and I put my things down.", "Welcome! {me}. {Job}. Have you eaten, have you a bed, do you know anybody?");
        put("first", "Hello, stranger. I'm {me}, {job}.", "I don't know you. I'm {me}, {job}. Now you know me.", "You're not from here. I'm {me}, {job}.", "{me}, {job}. Pleased to meet you, I should think.", "Good to meet you. I'm {me}. I'm {job}.", "I'm {me}, {job}. Are you staying, or passing?",
            "New boots, new face. I'm {me}, {job}.", "Hello. {me}. I'm {job}. Ask me anything, I know some of it.");
        put("bye", "Goodbye!", "See you around.", "Safe travels.", "Mind how you go.", "Right you are.", "Off you go, then.", "Until the next time.", "Go carefully.", "I'll be here. I'm always here.", "Good luck with whatever it is.", "Don't be a stranger.", "Watch the step.", "That's me told. Bye.", "Back to it, both of us.");
        put("bye.friend", "Come back soon, {you}!", "Take care of yourself!", "Don't leave it so long.", "I'll save you a seat, {you}.", "Go on, then. I'll miss you for a bit.", "Look after yourself. I mean it.", "You know where I am, {you}.", "Come and tell me how it goes.");
        put("bye.GRUMPY", "Right. Back to it.", "Mm. Bye.", "Good. Quiet.", "Shut the gate.", "Off you go.", "That's that, then.", "I had things to do. I still do.", "Bye. Don't touch anything on the way.");
        put("bye.cold", "Good.", "Finally.", "Don't hurry back.", "Mind the door. Use it.", "That's the best thing you've said.", "Bye.");
        put("fun", "For fun? {Doing}. Nothing beats {love}.", "{Doing}. Give me {love}, and you can keep the rest.", "It's {doing}, for me. It always was.", "I like {love}. I like it more when nobody's talking.", "When the work's done? {Doing}.", "{Doing}. I'm no good at it. That isn't why I do it.",
            "What I look forward to is {love}.", "{Doing}, mostly. You should try it. Not next to me.");
        put("fun.MUSIC", "Come to the well of an evening and you'll hear me.", "I know four tunes. Two of them are the same.", "I play till somebody shuts a window.", "It keeps the bats off.", "Nobody's thrown anything yet.", "I'm working on one of my own. It's got a start.");
        put("fun.STARGAZING", "Clear nights are the best nights.", "I've named half of them.", "You need a clear sky and a warm coat, and nobody asking when you're coming in.", "There's one that moves. I've told people.", "I fell in a ditch once, looking up. Worth it.", "It makes the day's troubles look small. It makes everything look small.");
        put("fun.FISHING", "Bring me a fish sometime and we'll be friends for life.", "I don't care if I catch anything. I say that every time I don't.", "There's a big one by the bank. We've an understanding.", "It's the only time I sit down.", "You learn a lot from a fish. Mostly about waiting.", "I throw the little ones back. They look so surprised.");
        put("fun.CARDS", "Fancy a hand? I warn you, I cheat.", "I lost a hat last week. I'll have it back.", "I've a very good face for it. Nobody can tell. I can't tell.", "We don't play for coins. We play for chores. It's worse.", "Three's best. Two's a stare.", "I always know when they've a good one. They stop talking.");
        put("fun.READING", "A book makes a lovely present. I'm only saying.", "I read the end first. Then I know who to like.", "I've read the same one five times. It's getting better.", "I move my lips. I don't mind who knows it.", "One more page. That's what I say. Then it's morning.", "There's a stain on page forty. That's how you know it's mine.");
        put("fun.WHITTLING", "Give me a stick and an evening and I'll make you something.", "It started as a horse. It's a spoon now.", "I've made nineteen ducks. I've nineteen ducks.", "You take off everything that isn't a bear. That's all it is.", "I've still got all my fingers. People always look.", "It's cheaper than talking.");
        put("fun.WALKING", "I know every path round here.", "I go out one way and come back another. That's the whole secret.", "You see more on foot. You see more feet.", "I don't go anywhere. I just go.", "The evening's best. Everybody's got a lamp in the window.", "I've worn out two pairs since the spring.");
        put("fun.GARDENING", "I mean to plant flowers all round the village.", "I talk to them. They've stopped leaning away.", "You put it in the ground and you go and worry about it. That's gardening.", "Somebody's cow ate the last lot. I'm not over it.", "The red ones come up best. Don't tell the others.", "I've mud under every nail. I like it there.");
        put("fun.planted", "I've planted {n} flowers round the village so far.", "That's {n} in the ground, so far. I could show you each one.", "{n} flowers, and that's only the ones that took.", "There's {n} about the town that are mine. You've walked past them.", "{n} planted. I'm told it brightens the place up.", "I've {n} out there. I say goodnight to them. Not all. Some.");
        put("alone", "No partner yet.", "Nobody special, not yet.", "There's nobody. I've a very good chair.", "It's just me. I get all the blanket.", "I've not met them yet. They're probably lost.", "On my own. I'm told it's my cooking.");
        put("friendless", "I've not made many friends yet.", "Friends? Working on it.", "I know people to nod to. We've had some very good nods.", "I'm a slow starter.", "Nobody yet I'd lend a shovel to.", "I'm better with people once I've known them a year.");
        put("puzzled", "Hmm? I'm not sure what you mean.", "Sorry, say that again?", "I don't follow. Ask me how I am, what I'm doing, about my friends, or the village news.", "You've lost me. Try it shorter.", "I heard all the words. Ask me about my work, or how I am. I know those.", "Is that a question? Ask me the news, or what I'm up to.",
            "I don't know what to do with that. Do you want the village news?", "Say it another way? I'm only one person.");

        // ------------------------------------------------------------ now and then, after something else
        put("curious", "Where do you come from, anyway?", "Have you been far? Seen the ocean?", "Do you ever wonder what's under the bedrock?", "What's it like, out there?", "Have you ever seen a Nether fortress?", "What's the furthest you've ever walked?", "Do you think fish know it's raining?", "Who taught you to dig?",
            "What do you carry all that for?", "Have you ever been really lost?", "Why do cows look at us like that?", "What did you eat before you came here?", "Is it true about the End?", "Do you talk to the others about us?", "How do you sleep, with all that going on?", "What's the best thing you ever found?", "Do you ever miss anywhere?",
            "If you had one wall, which side would you stand?");
        put("generous", "If you ever need anything, just ask.", "Have you eaten? There's bread in the stores.", "You're welcome at mine, you know.", "If you're short, say. I'd rather know.", "Take a seat, if you want one. Take mine.", "I've more than I need. Most people do, they just don't count it.", "Shout if you want a hand.",
            "Mind yourself out there. Come to me if it goes wrong.", "There's a cup of something at my door, any evening.", "Don't go without. Nobody here should.");
        put("GRUMPY", "Hmph.", "Well.", "Tch.", "Pff.", "Must I.", "Go on, then.");
        put("GRUMPY.asked", "Hmph.", "Well.", "If you must know:", "Tch.", "Since you won't leave it:", "You'd not ask if you'd been there.");
        put("SHY", "Oh. Um.", "I... well.", "Oh! Sorry.", "Me? Oh.", "Um.", "Right. Yes. So.");
        put("CHEERFUL", "Ha!", "Oh, wonderful.", "Well now!", "Oh, good!", "Now then!", "Look who it is!");

        // ------------------------------------------------------------ to each other
        put("st.build", "{What}'s coming on, isn't it?", "Have you seen {what}? It's got corners now.", "They're getting on with {what}.", "I walked past {what}. It looks like something.", "{What} will be done before we know it.", "I keep going to look at {what}.");
        put("st.build.me", "Slowly! My back knows all about it.", "It is. I'd like it noted which bit's mine.", "It's coming on. I'm not.", "Don't lean on it yet.", "I put the last three rows in. You can tell.", "I dream about that building. I'm carrying it.");
        put("st.build.other", "It is. {Who} works all hours on it.", "{Who} says it's nearly there. {Who}'s said that before.", "That's {who} for you. Never sits down.", "I'd have put the door on the other side. Nobody asked.", "It'll be a fine thing. When it's a thing.", "Mm. {Who} hums while they do it.");
        put("st.build.last", "We'll be glad of it, come winter.", "About time, too.", "I'll believe it when there's a roof.", "It'll change the look of the place.", "Good. We need it.", "Well, I like it.");
        put("st.short", "Short of {what} again, I hear.", "There's no {what} in the stores.", "They were asking about {what} this morning.", "Have you any {what}? Nobody has any {what}.", "It's {what} we want now. It was something else last week.", "I went for {what}. I came back with a look.");
        put("st.short.back", "The {folk} are on it, I'm told.", "Always something, isn't it?", "We'll manage. We always do.", "I said so. I said so days ago.", "It'll turn up. It always turns up.", "Don't look at me. I put mine in.");
        put("st.short.last", "Let's hope so.", "True enough.", "", "I'll ask again tomorrow.", "Well, somebody should do something.", "I'd hate to be the {folk}.");
        put("st.wet", "Wet one today.", "Will this rain never stop?", "I've rain in places rain shouldn't be.", "Nice weather, if you're a cod.", "I hung my washing out. Don't say anything.", "It's only water. There's just a lot of it.", "That's my good hat ruined.");
        put("st.wet.back", "Good for the crops, mind.", "Soaked to the skin, I am.", "I quite like it.", "It'll stop when I'm indoors. It always does.", "My roof's got an opinion about it.", "You should have seen it where I grew up.");
        put("st.dry", "Lovely day for it.", "Fine weather, this.", "Look at that sky. Nothing in it.", "Warm, for the time of year.", "I might leave my coat off.", "Good drying day.", "It won't last. Enjoy it.");
        put("st.dry.back", "Too good to be working!", "Make the most of it, I say.", "It'll rain. I've said it now.", "For what? I've the same day in any weather.", "I've been indoors. Has it been like this all day?", "My knee says rain. My knee's usually wrong.");
        put("st.tonight", "Are you going to {what} tonight?", "It's {what} tonight. Are you coming?", "Will I see you at {what}?", "Don't tell me you're missing {what}.", "What are you wearing to {what}?", "I've been told I'm going to {what}. Are you?");
        put("st.tonight.back", "Wouldn't miss it!", "If my feet hold out.", "I'll come. I'll complain, but I'll come.", "Who else is going?", "For the food. Then I'll see.", "I said I wouldn't, so yes.");
        put("st.tonight.last", "See you there, then.", "I'll keep you a place.", "Stand near me. I don't know what to do with my hands.", "Good. Bring something.", "It won't be the same without you.", "I'll be the one by the food.");
        put("st.market", "Market day! Got your coins?", "Are you buying today, or looking?", "Everything's a bargain till you get it home.", "I'm only going for one thing.", "They've the stalls up. Come on.", "Don't let me buy another pot.");
        put("st.market.rich", "A few saved. Fancy something sweet.", "I've been putting by for this.", "Enough to get into trouble.", "I've my eye on something. I'm not saying what.", "A bit. It won't be mine by tonight.", "Yes, and I've told myself no twice.");
        put("st.market.poor", "Barely two to rub together.", "I'm looking. Looking's free.", "I've a button. Do they take buttons?", "Spent it. Don't ask what on.", "I'll hold your things while you buy.", "Not till wages.");
        put("st.market.last", "Ha! Me neither.", "Treat yourself.", "", "Come on, before the good ones go.", "You only live the once.", "I'll see you by the bread.");
        put("st.work", "How's the {work}?", "Still at the {work}?", "How's the {work} treating you?", "I'd be no good at the {work}. How do you do it?", "Busy, with the {work}?", "Anything new with the {work}?");
        put("st.work.old", "Busy! I could do it in my sleep, mind.", "The same. That's what I like about it.", "I've forgotten more of it than I knew.", "It does itself. I just turn up.", "They keep asking me how. I just do it.", "I've done it so long my hands go without me.");
        put("st.work.new", "Learning all the time.", "I've broken two. They were old. They were old when I'd finished.", "I nearly know what I'm doing.", "I said I could do it, and now I have to.", "Slowly. But it's staying up.", "Nobody's shouted since yesterday.");
        put("st.work.last", "Good for you.", "Rather you than me!", "", "You make it sound easy.", "I'd be asleep by noon.", "Well, somebody's got to.");
        put("st.kids", "How are the little ones?", "Are the children behaving?", "I saw your youngest up a tree.", "They've grown, your lot.", "Your little one told me I was old.", "How's the house? Still loud?");
        put("st.kids.back", "Growing like weeds!", "Into everything, the pair of them.", "One of them's stopped talking to a cow. We're not sure why.", "Asleep, when I left. That's how I got out.", "They've my looks and nobody's manners.", "They asked where the sun goes. I said the inn.");
        put("st.kids.last", "Bless them.", "Enjoy it while it lasts.", "Send them round. I've a fence wants jumping on.", "I'd not have the energy.", "They're good, really.", "You were worse.");
        put("st.seen", "Have you seen {who} lately?", "Where's {who} got to?", "I've not set eyes on {who} in days.", "Is {who} all right, do you know?", "{Who} still owes me a story.", "Have you spoken to {who}?");
        put("st.seen.back", "This morning. Off to work as usual.", "Not since the feast.", "Works too hard, that one.", "Just now. Going the other way, fast.", "They're about. They're always about.", "I waved. They were thinking.");
        put("st.seen.last", "Give my best if you do.", "", "I'll go round.", "That's like them.", "Good. I worry.", "Tell them I was asking.");
        put("st.low", "Things aren't what they were.", "People have stopped singing.", "It's gone quiet, this town.", "Nobody's got a good word this week.", "I don't like the look of it. Any of it.", "It didn't use to be like this.");
        put("st.low.back", "No. Something has to change.", "Don't I know it.", "It'll come round. It came round before.", "Say that to the ones in the hall.", "I've stopped asking people how they are. They tell me.", "I keep my head down and my door shut.");
        put("st.high", "Good times, these.", "I've stopped worrying. I keep looking for it.", "Everybody's smiling. What have they done?", "I like it here. There, I've said it.", "We've not done badly, have we?", "You'd not know the place from the old days.");
        put("st.high.back", "Best I can remember.", "Don't say it out loud!", "We earned it.", "I bought a chair. A chair, just to have.", "It's the bread. Everything's better with bread.", "I slept through the bell. That's how good.");
        put("st.high.last", "Long may it last.", "", "Touch wood.", "I'll drink to that.", "Let's not tell anybody.", "Here's to more of it.");
        put("st.home", "I hear you've done your place up.", "Your house looks different.", "I looked in your window. By accident.", "Is that a new rug you've got?", "You've been buying things for the house.", "They say your place is very fine now.");
        put("st.home.back", "A few nice things. I've earned them!", "It's got a corner I can sit in now.", "I moved one chair and it started from there.", "Come and see. Take your boots off.", "I wanted somewhere I'd want to go.", "It's only a rug. It's a very good rug.");
        put("st.home.last", "That you have.", "I'll have to come and see.", "I'll bring a stool.", "Mine's all buckets.", "You'll never leave it.", "I'm not jealous. I'm a bit jealous.");
    }
}
