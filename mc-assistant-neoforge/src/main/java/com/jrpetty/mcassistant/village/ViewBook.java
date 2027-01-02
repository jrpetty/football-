package com.jrpetty.mcassistant.village;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * [alike107] What folk think of things: cats, mushrooms, early starts, the sea. Each holds four of these strongly, for or against (OwnWays),
 * and says so, to each other and to the player; asked about any of the rest it has a view too, only not one it would fight over.
 */
public final class ViewBook {

    private ViewBook() {}

    /** The matter: how it is put on a card ("for cats"), what words ask after it, and what is said for it and against it. */
    public record Topic(String name, Pattern words, String[] yes, String[] no) {}

    private static final List<Topic> ALL = new ArrayList<>();

    public static List<Topic> all() {
        return ALL;
    }

    private static void add(String name, String words, String[] yes, String[] no) {
        ALL.add(new Topic(name, Pattern.compile("\\b(?:" + words + ")\\b"), yes, no));
    }

    private static String[] l(String... lines) {
        return lines;
    }

    private static final Pattern ASKED = Pattern.compile("\\b(?:what do you (?:think|make|reckon) (?:of|about|to)|what s your (?:view|opinion) (?:of|on|about)|how do you feel about|what about|do you (?:like|love|hate|mind|care for|eat)|"
        + "are you fond of|are you (?:for|against)|your thoughts on|thoughts on|opinion on|any good are|fan of)\\b(.*)");

    /** "What do you think of cats?": which of the matters that is, or -1. */
    public static int asked(String text) {
        Matcher m = ASKED.matcher(text.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9 ]", " ").replaceAll("\\s+", " "));
        if (!m.find()) return -1;
        String of = m.group(1);
        for (int i = 0; i < ALL.size(); i++) if (ALL.get(i).words().matcher(of).find()) return i;
        return -1;
    }

    /** Whether it is for this, when it is not one of the things it holds strongly. */
    public static boolean leans(long self, int topic) {
        return OwnWords.liking(self, 7000 + topic) >= 0.5;
    }

    static {
        add("cats", "cats?|kittens?",
            l("Cats have got it right. Sleep, eat, stare.", "A town with no cats is a town with something to hide.", "A cat chose me once. I've never been so flattered.", "Cats don't pretend. I like that in anybody."),
            l("Cats know something, and they're not telling us.", "I don't trust anything that washes that much.", "A cat's only waiting for you to fall over.", "It sat on my dinner and looked me in the eye."));
        add("dogs", "dogs?|puppy|puppies|wolf|wolves",
            l("You can tell a good town by its dogs.", "A dog's never once asked me what I do for a living.", "Dogs are better than people. I'll say it to people.", "If I'm late home, a dog's pleased. Nobody else is."),
            l("Dogs. All that joy. What's it about?", "A dog licked my face once. I'd been using it.", "They smell when they're dry, and then it rains.", "I don't like being followed by something that happy."));
        add("mushrooms", "mushrooms?|fungus",
            l("Mushrooms are the best thing in the ground, and I've been in the ground.", "They grow in the dark, they ask for nothing. You can't fault it.", "Mushroom stew. If you don't like it, that's more for me.", "Nobody plants them. They just arrive. That's manners."),
            l("Mushrooms aren't food. They're a warning.", "I won't eat anything that grows on a dead log.", "They come up overnight, and nobody asks why.", "A mushroom's what damp looks like when it stands up."));
        add("early starts", "early (?:starts?|mornings?)|getting up early|mornings?|early",
            l("If you're not up with the sun, you've missed the best of it.", "Get up early. The day's half price before breakfast.", "Everything I've ever finished, I started before the bell.", "The morning's the only time nobody wants anything."),
            l("Nothing good ever happened before breakfast.", "The sun can start without me. It's done it before.", "Whoever hung that bell so near my window has a lot to answer for.", "I've seen the dawn. It's the same as dusk, but I'm cross."));
        add("the sea", "sea|ocean|boats?|sailing",
            l("I could look at the sea all day. I have. I was spoken to.", "If I'd my time again, I'd do it in a boat.", "The sea's never once been the same colour. I check.", "You can hear yourself think by the sea. That's not always good."),
            l("The sea's just a hole with the lid off.", "I don't go in anything I can't see the bottom of.", "It's all very well till it's in your boots.", "Fish are welcome to it. There's a reason they've no legs."));
        add("the Nether", "nether|portals?",
            l("Everybody should see the Nether once. Once is right.", "It's warm, it's bright, nobody comes round for a chat. I liked it.", "There's quartz lying about in the walls down there. In the walls!", "We'd be nowhere without the Nether. You can't brew with good wishes."),
            l("The Nether's got a smell. You bring it home with you.", "If we'd been meant to go there, it wouldn't be on fire.", "I say brick it up. I've always said it.", "A doorway that hums isn't a doorway. It's a mouth."));
        add("creepers", "creepers?",
            l("Creepers are only shy. They've one bad habit.", "They come to you quietly, they don't stay long. I've had worse guests.", "I feel sorry for them. Four feet and nobody to dance with.", "You always remember meeting one."),
            l("I've rebuilt the same wall three times. Creepers.", "It isn't the bang. It's the hiss. I hear it in the kettle.", "Nothing that green should be that quiet.", "Anybody who says they're only shy has still got a porch."));
        add("cheese and milk", "cheese|milk",
            l("Milk mends most things. The rest, you sit down.", "You can't be miserable with a bucket of milk. I've tried.", "It's the only drink that comes with its own cow.", "A warm cup, last thing at night. I'll hear nothing against it."),
            l("Milk's for calves. I'm not a calf.", "Have you ever looked at it? Really looked?", "I'll have it in a cake. That's as far as I go.", "Somebody once saw a cow and thought, I'll have some of that. Who?"));
        add("walls", "walls?|gates?|fences?",
            l("A good wall never let anybody down. Off, but not down.", "You can't have a town without a wall. It'd leak.", "I sleep on this side of it. That's what it's for.", "Build it higher. I've never heard anyone say, that wall was too high."),
            l("A wall keeps you in just as well as it keeps them out.", "All that stone, and the bats come over the top.", "I'd sooner see who's coming.", "We'd be friendlier with fewer walls. Or eaten. One of those."));
        add("statues", "statues?|monuments?",
            l("A town should have a statue. It gives the birds something to do.", "If you've done something, stand on something. That's fair.", "I touch the foot when I pass. For luck. Everybody does, look at it.", "They're the only people in the square who listen."),
            l("Who wants to be looked at by somebody who isn't there?", "Give me the stone. I'd have had a kitchen out of that.", "They never look like them. The nose is always wrong.", "I'd rather people had thanked them while they'd ears."));
        add("paying tax", "tax|taxes",
            l("I don't mind a tax. I've walked on roads, and I've walked on not roads.", "Somebody's got to pay for the lamps. I like the lamps.", "Pay up and stop moaning. That's my view. I'm not popular for it.", "I can see where mine went. It's that wall. That bit there."),
            l("I made it, so why's somebody else counting it?", "A tax is a hand in your pocket with a hat on.", "I'd not mind so much if it came back once in a while.", "They say it's for the good of the town. I'm the town. I don't feel good."));
        add("reading", "reading|books?|library|poems?|poetry",
            l("A book's the only thing I've bought that's bigger inside.", "Everybody ought to read. It keeps them quiet.", "I've been to forty places. I've been sat down for all of them.", "You can borrow a book, you know. For nothing. I still can't believe it."),
            l("I started a book once. It was about somebody else.", "If it's worth knowing, somebody will shout it.", "Reading's just looking at a wall somebody's written on.", "They always die at the end, or get married. I'll wait to be told."));
        add("beetroot", "beetroots?|beets?",
            l("Beetroot. Everybody laughs. Then winter comes.", "It's sweet, it's cheap, and it scares the children.", "I've never been let down by a beetroot.", "It goes with everything. It goes on everything."),
            l("Beetroot tastes of the hole it came out of.", "I ate it once. I thought I was dying. I was pink for a day.", "Whoever planted that lot isn't well liked.", "There's nothing a beetroot does that a potato doesn't do better."));
        add("music", "music|songs?|singing|dancing|dances?",
            l("You can take my chair before you take my music.", "A town that sings doesn't fight. Not at the same time.", "I can't play a note. I'd still save the fiddle from the fire.", "There's nothing wrong with this place a good tune wouldn't cover up."),
            l("Music's all right. It's the people who do it.", "I like the bit when it stops.", "They were at it till midnight. The same song. The same bit.", "If I wanted noise, I'd work at the forge."));
        add("the old days", "old days|past|good old days|before the town",
            l("It was better when there were six of us and a fire.", "We'd nothing then. It was nicer nothing.", "You knew everybody. You knew everybody's soup.", "Nobody had a door, and nobody needed one."),
            l("The old days were cold, and I was there.", "People miss it because they've forgotten the smell.", "Give me a roof and a lamp. You can keep your old days.", "We ate the same thing for a month. It wasn't even good the first night."));
        add("gold", "gold|riches|being rich|money|coins?",
            l("Money's not everything, but I've noticed who says so.", "I like a coin. It's round, it's quiet, it stays where you put it.", "I'd be very good at being rich. Nobody's let me show it.", "I sleep better on a full purse. It's lumpy, but I sleep better."),
            l("Money's only a thing you carry until somebody else wants it.", "I've seen what it does to folk. They count their spoons.", "Gold's soft. That should tell you something.", "The best things I've had, nobody sold me."));
        add("rain", "rain|storms?|thunder|wet weather",
            l("People grumble about rain, and then they eat bread.", "I like a storm. It's nice to hear something else lose its temper.", "Rain's the only thing round here that gets to every field on time.", "There's nothing like rain on a roof. If you've a roof."),
            l("Rain's all right in its place. It's never in its place.", "I've been wet since the spring before last.", "There's a fellow in the clouds with my name on a list.", "If I wanted a bath I'd have taken my hat off."));
        add("pigs", "pigs?|pork",
            l("A pig's cleverer than you think. It's cleverer than most of us think.", "I like a pig. It knows what it wants, and it's lunch.", "Give me a pig over a sheep any day. You can reason with a pig.", "I'd a pig as a friend once. I couldn't look at breakfast."),
            l("A pig looks at you like it's heard something.", "They'd eat you, you know. Given time, and a bit of salt.", "I've nothing against pigs. I'd like to have something against pigs. A fence.", "It got out, it got in my kitchen, it got the pie."));
        add("digging deep", "digging|mines?|mining|caves?|deep",
            l("The best of this world's under it.", "It's quiet down there. The rock doesn't want anything from you.", "You never know what you'll hit. That's why you dig.", "I like a cave. It's a house nobody had to build."),
            l("We've a whole sky, and people go and live in a hole.", "It was buried. That's a hint.", "You go down for iron and you come up with a cough.", "One day we'll dig out the wrong bit, and the town'll be a floor lower."));
        add("strangers", "strangers?|newcomers?|travell?ers|visitors?",
            l("Every friend I've got was a stranger with a wet hat.", "Let them come. They bring new stories. Ours are worn out.", "You were new once. So was I. I was awful.", "A new face does a town good."),
            l("I like to know who's in the next bed.", "They come, they eat, they ask where the good wood is.", "I've nothing against strangers. I'd just like them to be from here.", "I'll trust them in a year. Two, if they whistle."));
        add("cake", "cakes?|pies?|sweets?|sugar",
            l("There's no quarrel a cake can't get between.", "I don't need a reason for cake. The cake's the reason.", "First the cake, then the bad news. That's manners.", "If the town was run by bakers, we'd be fat, and we'd be fine."),
            l("Cake's just bread that's showing off.", "Too sweet. My teeth sang.", "They bring you cake when they want something.", "Give me a potato. It isn't trying to impress anybody."));
        add("big cities", "cit(?:y|ies)|big towns?|growing|crowds?",
            l("The bigger the better. More people, more chance one of them can cook.", "I like a crowd. You can be anybody in a crowd.", "Every new street's another way home.", "I want to see this place so big I get lost in it."),
            l("It's big enough. It was big enough a while ago.", "I used to know every face. Now I know every hat.", "You can't hear the birds for the building.", "A town's the right size when you can shout across it."));
        add("war", "war|wars|fighting|soldiers|army",
            l("Nobody likes a war. But I'd sooner win one than lose one.", "Keep your sword sharp and you might not need it. That's all I say.", "You can be as nice as you want, once they know you can hit back.", "Peace is lovely. It's got a fence round it."),
            l("They call it a war. It's just lots of people not coming home.", "I've never met a hill worth it.", "Whoever wants it should go first.", "Somebody wins, and everybody's short of bread."));
        add("fishing", "fishing|fish|angling",
            l("Fishing's the only work that's better when nothing happens.", "Give a folk a fish, and they'll ask what's with it. Give them a rod, and you've got the house to yourself.", "All my best ideas came while I was waiting for a fish.", "It isn't about the fish. Don't tell the fish."),
            l("It's sitting. It's sitting with a stick.", "You wait all day for something that didn't want to come.", "I had a bite once. I felt terrible for both of us.", "Fish have bones in them. That's a no from the fish."));
        add("hats", "hats?|clothes|fashion",
            l("You're not dressed without a hat. You're just covered.", "A good hat does half your talking.", "I judge people by their hats. I've not been wrong yet.", "When in doubt, a bigger hat."),
            l("What's a hat for? I've got hair. I've had hair.", "A hat's a roof for people who won't go in.", "I don't trust anybody who's thought that hard about a hat.", "It blew off, I chased it, the town watched. Never again."));
        add("ghost stories", "ghosts?|spirits|haunted|phantoms?",
            l("There's something in the old mine. I've heard it hum.", "I believe in ghosts. I've met people who believed in less.", "My gran came back. She only wanted her spoon.", "If you hear steps and there's nobody there, say good evening. It costs nothing."),
            l("Ghosts. It's the wind. It's always the wind.", "If the dead came back, one of them would have mended the gate.", "I've slept in that mine. The only thing that moaned was me.", "People see ghosts when they've had cheese."));
        add("goats", "goats?",
            l("A goat's got ambition. Look at where it's standing.", "I admire a goat. It's never once been told.", "You want something eaten? Goat. You want it guarded? Same goat.", "They look straight at you, and to the side, at once. That's a gift."),
            l("I've been hit by a goat. I'd been nice to it.", "It ate my list. It had goat on it.", "There's nothing behind those eyes but a plan.", "Goats scream. In the morning. For no reason. Like a neighbour."));
        add("lie-ins", "lie ins?|days? off|rest days?|sleeping|naps?",
            l("A day off's the best thing this town ever made.", "I do my best work asleep. Nobody complains.", "If you're tired, sit down. If you're sat down, lie down. It's not hard.", "Whoever invented the pillow should have the statue."),
            l("I don't hold with days off. I stand about wondering what to do with my hands.", "You can rest when it's dark.", "I tried a lie-in. I heard them all working. It was awful.", "Sit down too long and people put things on you."));
    }
}
