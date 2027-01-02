package com.jrpetty.mcassistant.entity;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * [social] What folk say when they are out (Outings): on a bench with a friend, over a drink, at the fountain, to a
 * player sat beside them. Dry, six ways at least to say each thing, and about what is really so: their own work and
 * family, the town as it stands, and what they themselves saw (a folk's own memories: gossip is a witness's or nobody's).
 */
final class OutingLines {

    private OutingLines() {}

    static String pick(RandomSource r, String... options) {
        return FolkTalk.pick(r, options);
    }

    // ------------------------------------------------------------------ out and about

    static String rain(RandomSource r) {
        return pick(r, "That's the walk over, then.", "Rain. Of course.", "I'll finish this indoors.", "Well, that settles that.",
            "The sky's had its say.", "Home, before it gets worse.");
    }

    static String fountain(RandomSource r) {
        return pick(r, "Cold and clean. Can't ask more of water.", "Best drink in town, and free.", "Ah. That's the dust gone.",
            "Somebody keeps this spotless. Bless them.", "Tastes of the hills, that does.", "Better than anything at the tavern. Don't tell them.");
    }

    static String pillar(RandomSource r, String bill) {
        String b = lower(bill);
        return pick(r, "It says here " + b + ". Fancy that.", "\"" + bill + "\". Good to know.", "Says " + b + ". I'll believe it when I see it.",
            "Another bill up: " + b + ".", "Somebody's pasted up " + b + ". Over the last one, naturally.", "Look at that: " + b + ".");
    }

    static String passing(RandomSource r, String name, long t) {
        String part = t < 6000L ? "morning" : t < 12000L ? "afternoon" : "evening";
        return pick(r, "Good " + part + ", " + name + ".", name + ". Keeping well?", "Lovely " + part + " for it, " + name + ".",
            "Can't stop, " + name + ". Well, I can. I'm walking.", "Afternoon. Or near enough, " + name + ".", "Mind how you go, " + name + ".");
    }

    static String window(RandomSource r) {
        return pick(r, "Just looking.", "They've moved everything round again.", "I could afford that. I won't, but I could.",
            "That was cheaper last week.", "Nice. Not for me, but nice.", "Who buys these? Somebody must.");
    }

    static String bought(RandomSource r, String what) {
        return pick(r, "Couldn't leave it there: " + what + ".", "A " + lower(what) + ". I'd been eyeing it.", "Treated myself to " + lower(what) + ".",
            "Bought " + lower(what) + ". Don't look at me like that.", "One " + lower(what) + ", paid for. Honestly.",
            "Well, it was going cheap: " + lower(what) + ".");
    }

    static String without(RandomSource r, boolean drink) {
        return drink ? pick(r, "Nothing behind the bar. We'll sit anyway.", "Dry casks. The cook's in for a word.", "I'll just have the company, then.",
            "Not a drop. I'll nurse the evening instead.", "Next time, then.", "Saving my coin, as it turns out.")
            : pick(r, "Nothing I fancied. I'll sit a minute.", "The counter's bare. Never mind.", "I'll just rest my feet, then.",
            "Not today. I'll watch the street instead.", "Nothing for me. Not hungry anyway.", "I'll come back when they've baked.");
    }

    static String firstDrink(RandomSource r, String what) {
        String w = lower(what);
        return pick(r, "Just the one " + w + ".", "Your health.", "That's the day done, then.", "A " + w + ". Earned it.",
            "First today. Possibly last.", "Ah. The " + w + "'s good tonight.");
    }

    static String merry(RandomSource r) {
        return pick(r, "I'm not saying the bench is moving. I'm saying it's restless.", "Who put that step there? It wasn't there before.",
            "I'll have you know I'm perfectly... what was I saying?", "Everybody's lovely tonight. Even you.", "One more and I'll sing. You've been warned.",
            "I've decided I like this town. Write that down.", "Is it late? It feels late. It feels early.");
    }

    static String drinkAlone(RandomSource r) {
        return pick(r, "Quiet tonight.", "Good to sit a while.", "You can hear yourself think out here.", "Nobody wants me for anything. Lovely.",
            "The street goes by. I let it.", "Worth every coin, this.");
    }

    static String biteAlone(RandomSource r) {
        return pick(r, "Not bad at all.", "Better than I'd make.", "That'll keep me going.", "Warm, and I didn't have to cook it.",
            "The cook's outdone themselves. Or I'm hungry.", "Lovely, with the street to look at.");
    }

    static String bite(RandomSource r, String what) {
        String w = lower(what);
        return pick(r, "A " + w + ", please. Outside, if it's dry.", w.substring(0, 1).toUpperCase(Locale.ROOT) + w.substring(1) + ". Lovely.",
            "I'll take the " + w + " out on the terrace.", "The " + w + ", and a seat in the sun.", "A " + w + ". Don't tell the doctor.",
            "Just a " + w + ". I'm watching my purse.");
    }

    static String arrive(RandomSource r, String name) {
        return pick(r, "There you are, " + name + ".", "Saved me a seat, " + name + "? Good.", "Sorry I'm late. I'm always late.",
            "Shift up, " + name + ".", "This is where you've been hiding.", "Right. What have I missed?");
    }

    static String stoodUp(RandomSource r, String name) {
        return pick(r, "No " + name + ", then.", name + "'s forgotten. Again.", "Well. I'll sit here on my own, shall I.",
            "I'll give " + name + " a piece of my mind. A small piece.", "Stood up on a bench. That's a first.", "Another time, " + name + ". Apparently.");
    }

    static String parent(RandomSource r) {
        return pick(r, "Not so high!", "Five more minutes. Then home.", "Stay where I can see you.", "If you fall in, you're walking home wet.",
            "Share it, the pair of you.", "They'll sleep tonight, at least.");
    }

    static String child(RandomSource r) {
        return pick(r, "Watch this!", "Can we stay longer?", "Race you to the tree!", "I saw a frog. A big one.",
            "I'm not tired. I'm never tired.", "Look, look, look!");
    }

    static String sun(RandomSource r) {
        return pick(r, "The sun's the best doctor in town.", "In my day this was all fields. Before that, more fields.",
            "I'll just rest my eyes.", "They walk so fast now, the young.", "Warm on the bones, that.", "I've earned this bench. Forty years, I earned it.");
    }

    static String sitOut(RandomSource r) {
        return pick(r, "Best seat in town, this. Also the only one free.", "I'll just sit here and watch the town go by. It's slow.",
            "Somebody's made a good job of this bench.", "Five minutes. Then I'll think about getting up.", "You see everybody, sat here. Eventually.",
            "My feet thank whoever put this here.", "Nothing to do and a bench to do it on.");
    }

    static String fireside(RandomSource r) {
        return pick(r, "Mind your boots. That's how I lost the last pair.", "A fire's most of a house. The rest is just walls.",
            "Whoever put the wet log on: we know.", "You can see the whole town from here. All the bits with roofs.",
            "I'll miss this when I've a chimney. For about a minute.", "Quiet out here. Apart from us.",
            "Turn round now and then. You cook even.", "Smoke follows the best-looking. That's what I was told.");
    }

    static String joinTheFire(RandomSource r) {
        return pick(r, "Pull up some ground. It's all much the same.", "Room for one more. It's a round fire.", "Come and get warm. No charge, it's nobody's house.",
            "Sit down, you're letting the dark in.", "Evening. We've fire, and conversation. The fire's better.", "You've a house, haven't you? And you came here. I'm touched.");
    }

    /** [camp419] At the founders' own fire, before there is a house in the place. */
    static String foundersFire(RandomSource r) {
        return pick(r, "This'll be a town, they said. So far it's mud and opinions.", "Somebody's going to have to build a wall. Not looking at anyone.",
            "My back's never been so sure I moved house today.", "In ten years we'll all say we enjoyed this.",
            "I can hear an owl. I hope it's an owl.", "Dug all day and I've a bed under the stars. I'd have liked a ceiling.",
            "There's the square. You have to squint. And imagine it.", "We've a fire, a chest and an argument about where the well goes. That's a town.",
            "I left a perfectly good roof for this. It leaked, mind.", "Whoever gets the first house, I'm visiting. For about a year.");
    }

    static String joinTheFounders(RandomSource r) {
        return pick(r, "Sit yourself down. There's no best seat, we've checked.", "You're early. The town's not here yet.", "Room for one more. There's nothing but room.",
            "Evening. Mind the bed. And that one. They're all beds.", "Come to help, or to watch? Both start with sitting down.",
            "Pull up some ground. We levelled that bit specially.");
    }

    static String[] teens(RandomSource r) {
        String[][] t = {
            { "Nothing ever happens here.", "Something happened once. I missed it." },
            { "My mother wants me at the forge tomorrow.", "Mine wants me anywhere but home." },
            { "Dare you to ring the bell.", "Dare you to ask the guard." },
            { "When I'm grown I'm leaving for the city.", "This is the city, nearly." },
            { "Did you see the new bench?", "I've sat on it. It's a bench." },
            { "The tavern won't serve us.", "They will in four years. I'm counting." },
            { "Who's that by the fountain?", "Don't look. Don't look. They looked." } };
        return t[r.nextInt(t.length)];
    }

    // ------------------------------------------------------------------ two sat together

    /**
     * A turn of talk between two sat together: an opener and its answer, about their lives, the town as it stands, or
     * something the speaker itself saw.
     */
    static String[] talk(VillageFolkEntity a, VillageFolkEntity b, ServerLevel level, Villages.Village v, RandomSource r) {
        List<String[]> out = new ArrayList<>();
        // Their lives: the work.
        String trade = trade(a), theirs = trade(b);
        if (!trade.isEmpty()) {
            out.add(new String[]{ pick(r, "Busy day at the " + trade + ".", "The " + trade + "'s running me ragged.", "I could do the " + trade
                    + " in my sleep. Some days I do.", "Nobody thanks you for the " + trade + ". Nobody.", "Another week at the " + trade + " done.",
                    "If I see one more day like today at the " + trade + "..."),
                pick(r, "You love it really.", "At least they pay you.", "Swap you for the " + (theirs.isEmpty() ? "quiet life" : theirs) + ".",
                    "Sit down, then. You've earned it.", "It'll keep till morning.", "I've heard worse. Mostly from me.") });
        }
        // Their lives: the family.
        if (a.life().children() > 0) {
            out.add(new String[]{ pick(r, "The little one's growing like a weed.", "Mine won't go to bed. Ever.", "They eat more than I do now.",
                    "My eldest wants to be a guard. I said we'll see.", "School says they're bright. I said I know.", "Children. You blink and they're taller."),
                pick(r, "They do that.", "Enjoy it. It goes fast.", "Takes after you, then.", "Mine's the same. Worse.", "Lock the larder.",
                    "Bright, like their mother. Or father.") });
        }
        String partner = a.life().partnerName();
        if (partner != null && !partner.isEmpty()) {
            out.add(new String[]{ pick(r, partner + " sends their love. Probably.", partner + "'s got me fixing the roof again.", partner
                    + " thinks I'm at work.", "Don't tell " + partner + " I'm sat here.", partner + " and I have been at it ten years. Feels like twelve.",
                    partner + " wants a new rug. I want a quiet life."),
                pick(r, "My lips are sealed.", "You're a lucky one.", "Fix the roof.", "I'll say nothing.", "Get the rug.", "Give them my best.") });
        }
        // The town as it stands.
        int folk = Villages.headcount(v.id());
        out.add(new String[]{ pick(r, folk + " of us now. Remember when it was twelve?", "New faces every week.", "Town's growing. I don't know half of them.",
                "There's more of us than chairs at the tavern.", "Somebody new moved in by me. Seems nice. Too early to say.",
                "We'll need another street at this rate."),
            pick(r, "Good. More hands.", "As long as they work.", "I remember. It was quiet.", "Says the one who never learns a name.",
                "Give it a year.", "Plenty of room yet.") });
        int seats = StreetAmenities.placed(v.id());
        if (seats > 0) {
            out.add(new String[]{ pick(r, "These benches were a good idea.", "Somebody finally thought of somewhere to sit.", "Nice, having a bench to call your own.",
                    "The town spent coin on benches. Best coin it's spent.", "I'll have my name put on this one.", "Better than standing about on the square."),
                pick(r, "Don't get too comfortable.", "Mind, the slats pinch.", "The streets' lot did well.", "You'll wear it out.",
                    "We pay for them, mind.", "First thing they've built I use.") });
        }
        Seasons.Season s = Seasons.season(v.id(), level.getDayTime() / 24000L);
        out.add(new String[]{ pick(r, "Fine " + s.word + " this year.", "Feels like rain.", "I don't trust this weather.", "It was colder this time last "
                + s.word + ".", "Good drying weather.", "You can smell the " + s.word + " coming."),
            pick(r, "It'll turn.", "It always does.", "Don't say that, you'll start it.", "Enjoy it while it lasts.", "My knee says otherwise.",
                "Aye.") });
        // What the speaker itself saw: its own memory, never hearsay.
        Persona.Memory m = a.persona().rolled() ? a.persona().latest() : null;
        if (m != null && level.getDayTime() / 24000L - m.day() <= 3 && m.text().startsWith("I ")) {
            String saw = lower(m.text());
            out.add(new String[]{ pick(r, "Did I tell you? " + cap(saw) + ".", "Guess what. " + cap(saw) + ".", "So, " + saw + ".",
                    "You'll laugh: " + saw + ".", "Between ourselves, " + saw + ".", "Funny thing today: " + saw + "."),
                pick(r, "Never!", "You didn't.", "Well I never.", "That's the talk of the bench, that.", "Go on, then. All of it.", "And then what?") });
        }
        // What the speaker saw of the other folk (a friend or a rival it knows itself).
        java.util.UUID rival = a.life().worstRival();
        Social.Bond bond = rival == null ? null : a.life().bonds.get(rival);
        if (bond != null && bond.affinity <= Social.RIVAL) {
            out.add(new String[]{ pick(r, bond.name + " walked straight past me again.", "I saw " + bond.name + " at the stores, helping themselves to the best.",
                    bond.name + " says good morning like it costs coin.", "Don't get me started on " + bond.name + ".", "I've stopped waving at " + bond.name + ".",
                    bond.name + " had a new coat on. Showing off."),
                pick(r, "Let it go.", "They're not so bad.", "You two.", "I'll not take sides.", "Here we go.", "Rise above it.") });
        }
        return out.get(r.nextInt(out.size()));
    }

    private static String trade(VillageFolkEntity f) {
        if (f.stationTask() == AssistantEntity.StationTask.NONE) return "";
        String t = f.stationTask().title.toLowerCase(Locale.ROOT);
        return t.endsWith("er") || t.endsWith("or") || t.endsWith("ist") ? "work" : t;
    }

    // ------------------------------------------------------------------ the player

    static String playerLeft(RandomSource r) {
        return pick(r, "Off already?", "And they're gone.", "I'll keep the seat warm.", "Was it something I said?", "Right you are, then.",
            "Same time tomorrow?");
    }

    /** A word to a player sat beside it: its life, the town, something it saw, a word about the player. */
    static String toPlayer(VillageFolkEntity f, Player p, ServerLevel level, Villages.Village v, RandomSource r) {
        String name = p.getName().getString();
        List<String> out = new ArrayList<>();
        out.add(pick(r, "Good to sit a while, " + name + ".", "You don't get many evenings like this.", "I like this spot. You can see everybody go by.",
            "Nobody tells you sitting is the best part of the day.", "We should do this more, " + name + ".", "You're good company. Quiet."));
        String trade = trade(f);
        if (!trade.isEmpty()) out.add(pick(r, "The " + trade + " was murder today.", "Don't ask me about the " + trade + ".",
            "I'll be back at the " + trade + " at first light.", "You'd be good at the " + trade + ", you know.",
            "The " + trade + " pays. Just.", "Every day at the " + trade + " and here I am, sat down. Bliss."));
        Persona.Memory m = f.persona().rolled() ? f.persona().latest() : null;
        if (m != null && m.text().startsWith("I ")) out.add(pick(r, "Did I say? " + cap(lower(m.text())) + ".", "Today " + lower(m.text()) + ".",
            "Here's one: " + lower(m.text()) + ".", "Not much news. Well, " + lower(m.text()) + ".", "You'll like this: " + lower(m.text()) + ".",
            "I mean, " + lower(m.text()) + ". That's my news."));
        int a = f.persona().affinity(p.getUUID());
        if (a >= Friends.CLOSE) out.add(pick(r, "Glad you came here, " + name + ". Truly.", "You're one of us now, you know that?",
            "If anyone gives you trouble, you tell me.", "Saved this seat for you. Not really. But I would.", "Best neighbour I've had.",
            "Don't go wandering off for months again."));
        out.add(pick(r, Villages.headcount(v.id()) + " of us now, and still room on the benches.", "The town's looking well.",
            "They're talking of another café.", "Somebody keeps the streets nice.", "Look at them all, out of an evening.", "Not a bad town to sit in."));
        return out.get(r.nextInt(out.size()));
    }

    static String busyNow(RandomSource r) {
        return pick(r, "I'd love to, but I'm wanted.", "Not now. Later, maybe.", "I'm on the clock, more's the pity.",
            "Ask me when I'm off.", "Can't just now. Hold that thought.", "Tempting. Very tempting. No.");
    }

    static String strangerTreat(RandomSource r) {
        return pick(r, "I don't know you well enough to drink your coin.", "Kind, but we've barely met.", "Let's start with good morning.",
            "Buy me a drink? I don't even know your trade.", "Maybe once we're better acquainted.", "My mother said never take a drink off strangers.");
    }

    static String acceptTreat(RandomSource r, boolean drink) {
        return drink ? pick(r, "Go on, then. I'll see you at the tavern.", "You twisted my arm. Tavern?", "I never say no to a free one. Lead on.",
            "Just the one. Probably. Meet you there.", "Now you're talking. I'll find us a seat.", "Well, if you insist. And you do.")
            : pick(r, "I could eat. Café it is.", "Lovely. I'll grab us a table.", "You're buying? Then I'm hungry.", "Go on. Meet you at the café.",
            "Lead on. Or I will.", "Now that's an offer. See you there.");
    }

    static String treatNoShow(RandomSource r, String name) {
        return pick(r, "No sign of " + name + ". So much for that.", "I'll get my own, then.", name + " must have got lost. Between here and their purse.",
            "Waited long enough.", "Stood up by " + name + ". I'll remember that.", "Never mind. It's a nice seat anyway.");
    }

    static String thanks(RandomSource r, String what, String name) {
        String w = lower(what);
        return pick(r, "Cheers, " + name + ". Your health.", "A " + w + "! You shouldn't have. Glad you did.", "Next one's mine. Probably.",
            "That's very decent of you, " + name + ".", "To good company, and to whoever pays for it.", "I'll tell everyone you did that.");
    }

    // ------------------------------------------------------------------ helpers

    static String lower(@Nullable String s) {
        if (s == null || s.isEmpty()) return "";
        if (s.startsWith("I ") || s.startsWith("I'")) return s;
        if (s.length() > 1 && Character.isUpperCase(s.charAt(1))) return s;
        return Character.toLowerCase(s.charAt(0)) + s.substring(1);
    }

    static String cap(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }
}
