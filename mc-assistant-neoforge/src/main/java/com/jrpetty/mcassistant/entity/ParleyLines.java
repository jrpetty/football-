package com.jrpetty.mcassistant.entity;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * [diplomacy] What leaders say to each other across the table (Parley): every beat of a talk (the greeting, the small
 * talk, the matter raised, the objection, the counter, the haggle, the handshake or the walk-out, and the leader's answers
 * to courtesy, flattery, plain speaking, threats and gifts), each in a common pool and again in the voice of each kind of
 * leader (blunt, cunning, proud, timid, greedy, honourable, genial). Lines carry blanks filled at the table: {me} the
 * speaker's town, {them} the other town, {you} the other leader, {kind} the matter, {third} a town named, {amount} coin,
 * {topic} the small talk, {why} a reason.
 *
 * <p>Pure Java, no world: a unit test counts the variants and checks a short talk never says the same thing twice.
 */
public final class ParleyLines {

    private ParleyLines() {}

    /** The kind of leader across the table: from its nature, its temper and its town's mind (Parley.character). */
    public enum Character {
        BLUNT("blunt", "says what it thinks, and expects the same"),
        CUNNING("cunning", "counts every coin twice and looks for the catch"),
        PROUD("proud", "minds its town's dignity before its purse"),
        TIMID("timid", "would rather give a little than risk a lot"),
        GREEDY("grasping", "wants to know what is in it for its treasury"),
        HONOURABLE("honourable", "keeps its word, and remembers who does not"),
        GENIAL("genial", "likes to be liked, and likes a long talk");

        public final String word, how;

        Character(String word, String how) {
            this.word = word;
            this.how = how;
        }
    }

    /** Every beat of a talk. P_ beats are the player's own lines. */
    public enum Beat {
        // the greeting, by how things stand
        OPENING, GREET_FRIEND, GREET_COLD, GREET_FIRST, GREET_ENEMY,
        // what the leader brings up of its own accord
        RECALL_BROKEN, RECALL_PERFIDY, RECALL_THREAT, RECALL_GIFT, RECALL_WALKOUT, RECALL_DEAL,
        RECENT_WAR, FAMINE_US, FAMINE_YOU, NEW_LEADER_YOU, AT_WAR_ELSEWHERE, YOU_STRONG, YOUR_FOLK_GRUMBLE,
        // small talk, the read of you, the matter
        SMALL_TALK, OPINION, RAISE, LETTER_READ,
        // answers to your tone
        COURTEOUS, FLATTERED, FLATTERY_TIRED, FLATTERY_SEEN, BLUNT_LIKED, BLUNT_DISLIKED,
        THREAT_YIELD, THREAT_BACKFIRE, THREAT_COLD, THREAT_LAUGHED, GIFT_THANKS, GIFT_GREEDY, GIFT_PROUD,
        // weighing the matter
        CONSIDER, CONSIDER_PEACE, CONSIDER_MARRIAGE, CONSIDER_VASSAL, CONSIDER_ULTIMATUM, CONSIDER_WAR_PACT, CONSIDER_MONEY,
        OBJ_TRUST, OBJ_STRENGTH, OBJ_BURDEN, OBJ_NO_NEED, OBJ_ETHOS, OBJ_FRIEND_OF_THIRD, OBJ_DRAGGED, OBJ_PRIDE,
        // the outcome
        ACCEPT, ACCEPT_RELUCTANT, COUNTER, HAGGLE_GIVE, HAGGLE_FIRM, REFUSE, REFUSE_FLAT,
        COUNCIL_NEEDED, COUNCIL_YES, COUNCIL_NO, HANDSHAKE, PATIENCE_LOW, WALKOUT_THEM, FAREWELL_GOOD, FAREWELL_BAD,
        // the player's lines
        P_COURTEOUS, P_FLATTER, P_BLUNT, P_THREAT, P_GENEROUS, P_SMALL_TALK, P_OPINION, P_PROPOSE, P_HAGGLE,
        P_TAKE_COUNTER, P_SHAKE, P_WALK_OUT
    }

    private static final Map<Beat, String[]> COMMON = new EnumMap<>(Beat.class);
    private static final Map<Beat, Map<Character, String[]>> BY = new EnumMap<>(Beat.class);

    private static void c(Beat b, String... lines) {
        COMMON.put(b, lines);
    }

    private static void by(Beat b, Character ch, String... lines) {
        BY.computeIfAbsent(b, k -> new EnumMap<>(Character.class)).put(ch, lines);
    }

    /** Every line the beat has for this kind of leader: the common pool and its own. */
    public static List<String> pool(Beat b, Character ch) {
        List<String> out = new ArrayList<>();
        String[] common = COMMON.get(b);
        if (common != null) for (String s : common) out.add(s);
        Map<Character, String[]> m = BY.get(b);
        if (m != null && m.get(ch) != null) for (String s : m.get(ch)) out.add(s);
        return out;
    }

    /** How many ways the beat can be said by this kind of leader. */
    public static int variants(Beat b, Character ch) {
        return pool(b, ch).size();
    }

    /**
     * A line for the beat, not one already said in this talk ({@code used}, the keys of lines said: added to), its blanks
     * filled from {@code vars} (pairs: name, value). When every line has been said, the beat starts again.
     */
    public static String line(Beat b, Character ch, Random r, Set<String> used, String... vars) {
        List<String> p = pool(b, ch);
        if (p.isEmpty()) return "";
        List<Integer> fresh = new ArrayList<>();
        for (int i = 0; i < p.size(); i++) if (!used.contains(b.name() + "#" + p.get(i).hashCode())) fresh.add(i);
        if (fresh.isEmpty()) {
            used.removeIf(k -> k.startsWith(b.name() + "#"));
            for (int i = 0; i < p.size(); i++) fresh.add(i);
        }
        String s = p.get(fresh.get(r.nextInt(fresh.size())));
        used.add(b.name() + "#" + s.hashCode());
        return fill(s, vars);
    }

    public static String fill(String s, String... vars) {
        for (int i = 0; i + 1 < vars.length; i += 2) s = s.replace("{" + vars[i] + "}", vars[i + 1] == null ? "" : vars[i + 1]);
        return s;
    }

    static {
        Character BL = Character.BLUNT, CU = Character.CUNNING, PR = Character.PROUD, TI = Character.TIMID, GR = Character.GREEDY,
            HO = Character.HONOURABLE, GE = Character.GENIAL;

        // ------------------------------------------------------------------ greetings
        c(Beat.OPENING,
            "{you}. Sit down. The chair by the window wobbles, so take the other one.",
            "You've come a long way from {them}. I hope it was worth the boots.",
            "Welcome to {me}. We'll talk, and then we'll see.",
            "So {them} sends its leader in person. That's either very good or very bad.",
            "Come in. Mind the step; it's been there longer than either of us.",
            "{you}. I had word you were on the road. Sit.",
            "Leaders of {me} and {them}, one table. The clerks will want to write this down.",
            "Take a seat. There's water, and there's cider if this goes well.");
        by(Beat.OPENING, BL, "Sit. Say what you came to say.", "I've an hour. Let's not spend it on the weather.",
            "You're here. I'm here. Get on with it.", "No speeches, if it's all the same to you.");
        by(Beat.OPENING, CU, "{you}. What a pleasant surprise. Pleasant, at least.", "Do sit. I always like to know what a visitor wants before it knows itself.",
            "Ah. {them}. I wondered when you'd come.", "Please. I've cleared the afternoon, just in case you were interesting.");
        by(Beat.OPENING, PR, "You stand in the hall of {me}. My grandmother built it.", "You may sit. We don't stand on ceremony here. Much.",
            "{me} receives you. Mind you remember where you are.", "Welcome. You'll find {me} is not the village it was.");
        by(Beat.OPENING, TI, "Oh, it's you. Good. I mean, come in. Please.", "Sit, sit. I hope nothing's wrong.",
            "{you}. I wasn't expecting— well. Do sit.", "You'll forgive the mess. We don't get many leaders.");
        by(Beat.OPENING, GR, "{you}. I hope you've brought something besides yourself.", "Sit. The chair's free. Most things here aren't.",
            "Come in. Let's see what {them} is offering.", "Ah. Business, I hope. I like business.");
        by(Beat.OPENING, HO, "{you}. You're welcome under this roof, as long as you speak straight.", "Sit. We'll deal honestly, or not at all.",
            "Welcome. Whatever we agree today, I mean to keep.", "Come in. I've heard you keep your word. We'll find out.");
        by(Beat.OPENING, GE, "{you}! Come in, come in. Have you eaten?", "Sit down, you look like you walked the whole way.",
            "There you are. I've had the good chairs brought out.", "Welcome to {me}. Tell me everything. Well, the important things.");

        c(Beat.GREET_FRIEND,
            "Good to see you again. {me} and {them} have been doing well by each other.",
            "Our folk speak well of yours. That doesn't happen by accident.",
            "Friends, then. Let's keep it that way.",
            "Every caravan from {them} comes back with stories, most of them kind.",
            "We've had our differences, but fewer than most neighbours.",
            "Sit, friend. You know where the cups are by now.");
        by(Beat.GREET_FRIEND, BL, "You're one of the few I don't mind seeing.", "Good. A friendly face. Don't waste it.");
        by(Beat.GREET_FRIEND, GE, "My favourite neighbour. Don't tell the others.", "I was just saying to the steward, we should see more of {them}.");

        c(Beat.GREET_COLD,
            "I'll be plain: {them} isn't well liked in this hall.",
            "You've a nerve, coming here. I'll give you that.",
            "We'll keep this short. My folk are watching the door.",
            "I agreed to see you. That's as far as my agreeing goes so far.",
            "There's bad blood between our towns. Talk carefully.",
            "Some here wanted you turned back at the gate. I overruled them. Today.");
        by(Beat.GREET_COLD, PR, "You come to {me} after all that? Hm.", "I'd have sent a clerk to meet you. I'm being generous.");
        by(Beat.GREET_COLD, TI, "I— we weren't sure you'd come in peace.", "The guards are only for show. Mostly.");

        c(Beat.GREET_FIRST,
            "We've never had a leader of {them} at this table. Let's make a decent start of it.",
            "So you're {you}. You're taller in the stories.",
            "I've only heard of {them} from traders. Mostly about the roads.",
            "A first meeting. Neither of us owes the other anything yet. Pleasant, isn't it?",
            "Our folk have met at market. Now it's our turn.",
            "Welcome. I'll try not to judge {them} by its cooking, which I've heard about.");

        c(Beat.GREET_ENEMY,
            "We are at war, {you}. Say why I shouldn't have you held.",
            "You come under a white flag, I hope. The last thing of yours that crossed our boundary was an army.",
            "Talk, then. Every hour we talk, nobody is digging graves.",
            "I've buried folk because of {them}. Choose your first words well.",
            "The war goes on outside this room. In here, we'll see.",
            "I didn't think I'd see you anywhere but a field.");

        // ------------------------------------------------------------------ what the leader brings up
        c(Beat.RECALL_BROKEN,
            "Before anything: the last treaty you signed with us is worth the paper. Which is to say, nothing.",
            "We trusted {them} once. You remember how that ended. I do.",
            "You broke your word to {me}. Why should this time be different?",
            "The clerks still keep the copy of the treaty you broke. They take it out when anybody mentions you.",
            "I'll hear you. But I've not forgotten what {them} did with our last agreement.",
            "Words from {them} come cheap. We've had some, and seen them torn up.");
        by(Beat.RECALL_BROKEN, HO, "A treaty is a promise. You broke one to us. That's the whole of my objection, and it's enough.",
            "My word is my town's. Yours, it seems, is whatever suits you this week.");
        by(Beat.RECALL_BROKEN, PR, "{me} does not forget an insult, and a broken treaty is the worst kind.");

        c(Beat.RECALL_PERFIDY,
            "Word travels. They say {them} signs treaties the way other towns sign for deliveries.",
            "I hear you've torn up agreements elsewhere. Forgive me if I count the spoons.",
            "Other towns have trusted you and regretted it. I've heard their side.",
            "Your name for keeping faith isn't good, {you}. Not good at all.",
            "Every town within a week's walk knows what you did. You might have thought of that.",
            "You'll understand if I want more than your signature this time.");

        c(Beat.RECALL_THREAT,
            "The last time you sat there, you threatened us. I remember the words.",
            "You made threats here once. Shall we try it without them?",
            "I've not forgotten how our last talk went. Have you?",
            "Last time, you raised your voice in my hall. My steward still mentions it.",
            "I'll assume you've come in a better temper than last time.",
            "We parted badly. I'm willing to start again. Once.");

        c(Beat.RECALL_GIFT,
            "Thank you, again, for the gifts last time. The folk noticed.",
            "Your last visit left the treasury fuller. People remember that sort of thing.",
            "You were generous before. It hasn't been forgotten.",
            "The steward still talks about what you brought us.",
            "We've done well out of your kindness. It buys you a hearing.",
            "A town that gives before it asks is a rare thing. Sit.");

        c(Beat.RECALL_WALKOUT,
            "You walked out of this room last time. I'd rather you didn't make a habit of it.",
            "Last time you left before we'd finished. Is this the rest of it?",
            "I see you found your way back. The door works both ways, you know.",
            "We didn't part well. Let's at least get as far as the second cup.",
            "You stormed off last time. My clerk timed it.",
            "If you mean to walk out again, tell me now and save us both the chairs.");

        c(Beat.RECALL_DEAL,
            "The last agreement between us has held. That counts for something.",
            "Our treaty has been good to both towns. I'm in a mood to listen.",
            "We've kept faith with each other so far. Let's not spoil it.",
            "The caravans have run on time since we signed. My merchants send their regards.",
            "What we agreed last time worked. That's rare enough to mention.",
            "You've kept your side. So have we. Good.");

        c(Beat.RECENT_WAR,
            "The war is not long over. There are folk here who lost someone to {them}.",
            "Peace is new between us. New things break.",
            "We fought not long ago. I'd rather we didn't again.",
            "Our widows would like to know what you've come for. So would I.",
            "The graveyard has fresh stones. Speak with that in mind.",
            "We've only just put the militia's arms away.");

        c(Beat.FAMINE_US,
            "I'll not pretend: the stores are thin and the children notice.",
            "We're short of food this season. You'll have heard.",
            "The harvest failed us. Everything else is talk.",
            "Half my council wants to talk about grain, and the other half wants to talk about nothing else.",
            "Hunger makes a town desperate. Mine is getting there.",
            "Whatever you've come for, food would make me listen harder.");

        c(Beat.FAMINE_YOU,
            "I hear {them} is going hungry. I'm sorry for it.",
            "Your stores are low, they tell me. That's a hard thing to lead through.",
            "Your folk are short of bread. Is that why you've come?",
            "A hungry town makes poor bargains. I'll try not to take advantage. Much.",
            "I've seen your carts. Empty going home is a bad sign.",
            "You've a famine at your back. We all know it.");

        c(Beat.NEW_LEADER_YOU,
            "You're new to the chair, {you}. Your predecessor and I had an understanding.",
            "A new face for {them}. We'll see if it's a new mind.",
            "Congratulations on the office. It looks heavier from in here, doesn't it?",
            "They tell me you've not long been leader. Everybody's good-tempered in their first month.",
            "New leaders want to make their mark. I'd rather you didn't make it on {me}.",
            "I knew the last one. Let's see what the new one's like.");

        c(Beat.AT_WAR_ELSEWHERE,
            "We have a war of our own on our hands, with {third}. Remember that.",
            "My guards are on the walls against {third}. Whatever we agree has to fit round that.",
            "With {third} at our throats, I've little time and less patience.",
            "We're fighting {third}. A friend now would be remembered.",
            "Every coin we have goes to the war with {third}. Plan accordingly.",
            "You know we're at war with {third}. Everybody knows.");

        c(Beat.YOU_STRONG,
            "{them} has grown strong. Strong towns make their neighbours nervous.",
            "You've more guards than we have folk, near enough. I've noticed.",
            "I'll speak plainly: {them} could hurt us. I'd rather it didn't want to.",
            "A town your size usually asks for things. Let's hear what you're asking for.",
            "Your army is a good argument. I'd rather hear the others.",
            "We watch {them} the way a farmer watches the sky.");

        c(Beat.YOUR_FOLK_GRUMBLE,
            "Your own folk don't think much of you just now, they say. Can you deliver what you promise?",
            "I hear the grumbling from {them} from here. Will you still be leader next month?",
            "A leader with an unhappy town signs things it can't keep.",
            "Your approval is low. I'd want a treaty that outlasts you.",
            "They say {them} might have a new leader soon. Forgive me for asking how soon.",
            "I'll deal with you. I'd like to know I won't have to deal with your replacement.");

        // ------------------------------------------------------------------ small talk, the read, the matter
        c(Beat.SMALL_TALK,
            "The {topic}? Better than last year. Worse than the year before. That's the way of it.",
            "Don't get me started on the {topic}. My steward has opinions and I have to hear them all.",
            "The {topic}. Everyone has a theory. Nobody has a solution.",
            "We had a meeting about the {topic}. It went on so long we missed supper.",
            "The {topic} is fine. Everything is fine. Ask me again in a month.",
            "If I'd known leading meant this much talk about the {topic}, I'd have stayed a cooper.",
            "The {topic}? Ask the miller. He'll tell you whether you want to know or not.",
            "We get by. The {topic} has its moods; so do we.");
        by(Beat.SMALL_TALK, BL, "The {topic}. Fine. Now, what do you want?", "Small talk. Right. The {topic} exists. Next.");
        by(Beat.SMALL_TALK, GE, "Oh, the {topic}! Don't let me start, I'll talk till the candles go.",
            "The {topic} — you'll never guess what happened last week. Actually, you might.");
        by(Beat.SMALL_TALK, CU, "The {topic}. Interesting that you'd ask about that, of all things.",
            "Why, is something happening with the {topic} in {them}? Do tell.");

        c(Beat.OPINION,
            "What do we make of {them}? Here's the honest answer: {why}.",
            "You want to know where you stand. {why}. That's where.",
            "Since you ask: {why}.",
            "The council's view, and mine, more or less: {why}.",
            "If you'd asked my folk in the square, you'd have heard: {why}.",
            "I'll tell you plainly, because you asked: {why}.");

        c(Beat.RAISE,
            "Well. You didn't walk all this way for the {topic}. What's the matter?",
            "Let's have it, then. What does {them} want?",
            "I'm listening. Put it on the table.",
            "You've a paper in your hand. Read it to me.",
            "Go on. I'd rather hear it from you than from rumour.",
            "Out with it. The clerk has his pen ready.");

        c(Beat.LETTER_READ,
            "Your letter came. I read it twice. Here's my answer.",
            "The letter from {them} has been read to the council.",
            "A letter, sealed and everything. Very proper.",
            "Your courier waited for an answer. Here it is.",
            "We've considered your letter. Considered it hard.",
            "The letter's terms, then. I've written in the margins.");

        // ------------------------------------------------------------------ answers to your tone
        c(Beat.COURTEOUS,
            "Kindly put. Manners are free, and still rare.",
            "Thank you. It's good to be spoken to like a neighbour.",
            "You've good manners, {you}. It makes this easier.",
            "Courtesy. I'd forgotten what it sounded like from {them}.",
            "Fair words. Let's see if they're followed by fair terms.",
            "You speak well. Go on.");
        by(Beat.COURTEOUS, HO, "That's how leaders ought to talk. Thank you.", "Civil and straight. I like that.");
        by(Beat.COURTEOUS, CU, "Very polite. Polite people usually want something.", "Charming. Noted.");

        c(Beat.FLATTERED,
            "Well. That's kind of you to say.",
            "You're not wrong, though I'd not say it myself.",
            "Flattery, {you}? It's working, a little.",
            "Go on. No, really, go on.",
            "My steward would choke to hear you say that. I'll tell him.",
            "Hm. I suppose {me} is rather fine, now you mention it.");
        by(Beat.FLATTERED, PR, "At last, somebody from outside who sees it.", "{me} is the finest town in the region. It's good of you to notice.",
            "You understand us better than most. Better than your predecessor.", "Yes. Yes, it is. Thank you.");
        by(Beat.FLATTERED, GE, "Oh, stop. Don't stop.", "You're very sweet. Have some more cider.");

        c(Beat.FLATTERY_TIRED,
            "Yes, yes. You've said. Shall we get on?",
            "That's the third compliment. I'm counting.",
            "Lovely. Now say something useful.",
            "I've had enough honey for one sitting, thank you.",
            "Praise is cheap when it comes by the bucket.",
            "Keep that up and I'll start wondering what you're hiding.");

        c(Beat.FLATTERY_SEEN,
            "Very pretty. You want something, and you think a compliment will get it.",
            "I know what flattery costs: nothing. Try something that costs.",
            "Butter in one hand, a knife in the other. I know the dance.",
            "If you think that works on me, you've been talking to the wrong people about me.",
            "Save the sugar for somebody who doesn't count spoons.",
            "Mm. Every visitor tells me how clever I am. Then they try to cheat me.");

        c(Beat.BLUNT_LIKED,
            "Good. Straight talk. I can work with that.",
            "Finally, somebody who doesn't dress it up.",
            "Plain words. I'll give you plain ones back.",
            "That's the first honest thing anyone from {them} has said to me.",
            "Fair enough. No dancing, then.",
            "Now we're talking.");

        c(Beat.BLUNT_DISLIKED,
            "There's plain speaking, and there's rudeness. Mind which side you're on.",
            "You might put it more gently. I'm not a mule.",
            "We do things with a little more grace in {me}.",
            "That was blunt. I'll pretend it was honest.",
            "Charming. Do they teach that in {them}?",
            "I'd rather be asked than told.");

        c(Beat.THREAT_YIELD,
            "There's no need for that. Let's— let's find something we can agree.",
            "I hear you. Nobody wants it to come to that. Least of all me.",
            "All right. All right. What do you need, exactly?",
            "You've made your point. We'll be reasonable.",
            "There's no call for armies. We can talk. We are talking.",
            "I— yes. I'm sure we can come to some arrangement.");

        c(Beat.THREAT_BACKFIRE,
            "You threaten {me} in its own hall? Get out, before I forget the rules of hospitality.",
            "Threats. From you. Come with your army, then, and see how far it gets.",
            "That's the last word you'll say in this room on that subject.",
            "{me} has buried better threats than yours. Try it.",
            "You've just cost yourself whatever you came for, and then some.",
            "I don't bargain with a knife at my throat. I bargain with the knife.");

        c(Beat.THREAT_COLD,
            "I'll remember you said that.",
            "Threats don't help your case. They make it worse.",
            "That was unwise. Let's both pretend you didn't say it. I won't, but let's pretend.",
            "Is that how {them} does business? Noted.",
            "I'll talk. But I'll talk the way you talk to a dog that might bite.",
            "Every town I know will hear how {them} talks to its neighbours.");

        c(Beat.THREAT_LAUGHED,
            "With what army, {you}? I've seen it. So have the crows.",
            "You'll have to grow a fair bit before that frightens anybody.",
            "Ha. Sit down before you hurt yourself.",
            "We could fit {them} in our market square. Twice.",
            "Brave words from a town with fewer guards than we have pigs.",
            "I'll take that as a joke. A poor one.");

        c(Beat.GIFT_THANKS,
            "That's generous. The treasury thanks you, and so do I.",
            "A gift. You're making this hard to say no to.",
            "Well. That buys a little goodwill, which is what you meant it to.",
            "Thank you. It'll go to the works, where folk can see it.",
            "Not necessary, but very welcome.",
            "Our clerk will write it down. Gifts are remembered here.");

        c(Beat.GIFT_GREEDY,
            "Now that is the kind of conversation I enjoy.",
            "Coin. You do know how to start a talk.",
            "Well, well. {them} understands how things are done.",
            "Lovely. Is there more where that came from?",
            "That's put me in a much better mood. Much.",
            "I'll count it later. Not that I don't trust you.");

        c(Beat.GIFT_PROUD,
            "We're not to be bought, {you}. But we'll accept it, as a courtesy.",
            "{me} doesn't need your coin. Still, it's a decent gesture.",
            "A gift is a gift, not a price. Mind you remember that.",
            "Kind. Don't mistake my thanks for my answer.",
            "The treasury will take it. My mind is my own.",
            "We'll put it to good use. You've bought nothing with it, you understand.");

        // ------------------------------------------------------------------ weighing it
        c(Beat.CONSIDER,
            "{kind}. Hm. Let me think about what that means for {me}.",
            "{kind}, you say. I can see what {them} gets out of it.",
            "So, {kind}. The council will want to know why.",
            "{kind}. It's been tried before, between other towns. Sometimes it even worked.",
            "You want {kind}. Tell me what we'd be giving up.",
            "{kind}. Let me look at the terms properly before I answer.");
        by(Beat.CONSIDER, CU, "{kind}. And the part you're not telling me is?", "Interesting. {kind}. Who wrote this, you or your steward?");
        by(Beat.CONSIDER, GR, "{kind}. And what does that put in our treasury?", "{kind}. I'll need to see the sums.");
        by(Beat.CONSIDER, BL, "{kind}. Right. Yes or no, then. Give me a moment.", "{kind}. Fine. Let me think.");

        c(Beat.CONSIDER_PEACE,
            "Peace. My folk want it. Whether they want it on these terms is another matter.",
            "An end to it. I've written letters to too many families already.",
            "You want peace now. You might have wanted it before the war.",
            "Peace is the easy part. The terms are where the fighting is.",
            "The war has cost us both. Let's see what peace costs.",
            "Lay down arms, you say. Who lays them down first?");

        c(Beat.CONSIDER_MARRIAGE,
            "A marriage. Our families joined. My mother would have liked that, or hated it.",
            "A match between our houses. It's old-fashioned. Old-fashioned things last.",
            "A marriage alliance. The young ones will have something to say about it, I expect.",
            "Joining the families. That's not a thing you undo with a clerk's pen.",
            "A wedding to seal it. The whole town will want to come, and eat.",
            "You'd tie our houses together. That's a long promise.");

        c(Beat.CONSIDER_VASSAL,
            "You want {me} to bend the knee. Say it plainly.",
            "Vassalage. You're asking us to stop being our own town.",
            "Our banner under yours. That's what this is.",
            "Tribute every week, our guards at your call. I know what a vassal is.",
            "A vassal. My grandmother fought so this town would never be anybody's.",
            "You'd make us yours. I'll answer that carefully.");

        c(Beat.CONSIDER_ULTIMATUM,
            "Pay, or war. That's not a proposal. That's a demand.",
            "An ultimatum, in my own hall. All right. Let me think about who I'm talking to.",
            "Meet your demands or see your army. I understand you.",
            "So it's come to this. Demands.",
            "You've drawn a line. Let's see where it is.",
            "You want {amount} coins or blood. I'm weighing which costs more.");

        c(Beat.CONSIDER_WAR_PACT,
            "War on {third}. You want us to put our folk in the field with yours.",
            "Against {third}. I've no love for them, but I've less for funerals.",
            "A joint declaration. Our names on the same page as yours, against {third}.",
            "You're asking {me} to go to war. Over {third}. Let me be sure I understand.",
            "War on {third}. My guards would want to know why.",
            "{third}, then. It's a big thing you're asking.");

        c(Beat.CONSIDER_MONEY,
            "{amount} coins. Let me see what the clerk thinks of that.",
            "{amount}. It's a number. Whether it's the right number is the question.",
            "Coin. Always the coin. {amount} of it.",
            "{amount} coins. The treasurer will want to know where it comes from and where it goes.",
            "That's {amount}. I'd have to see the books.",
            "{amount}. Hm.");

        c(Beat.OBJ_TRUST,
            "I don't trust {them} to keep it. That's the long and short of it.",
            "It's not the terms. It's who's signing them.",
            "We've been let down before. I'd want more than your word.",
            "Trust is earned, {you}. You've not earned much yet.",
            "I've seen your sort of promise before. It lasts till it's inconvenient.",
            "A treaty with {them} is a gamble, and I'm not a gambler today.");

        c(Beat.OBJ_STRENGTH,
            "{them} is weaker than you think. What use is your word if you can't back it?",
            "I'd be tying {me} to a town that can't hold its own walls.",
            "You've not the strength to make this worth our while.",
            "If it came to it, could {them} actually help? I doubt it.",
            "A pact with a small town is a debt with a big one.",
            "With respect, we'd be carrying you.");

        c(Beat.OBJ_BURDEN,
            "You're asking too much. Much too much.",
            "That's a heavy price for {me} to pay.",
            "The terms are lopsided, and I know which side they lean to.",
            "My treasury would be paying for your comfort.",
            "Too much, {you}. Come back with something reasonable.",
            "I'd be run out of my own hall if I signed that.");

        c(Beat.OBJ_NO_NEED,
            "We don't need it. We're doing well enough as we are.",
            "What's in it for {me}? I can't see much.",
            "I can't see the use of it, frankly.",
            "We've got by without it so far.",
            "It solves a problem we don't have.",
            "Nice for {them}. Not much for us.");

        c(Beat.OBJ_ETHOS,
            "My folk wouldn't stand for it. You know what {me} is like.",
            "That goes against the grain here. The town has its ways.",
            "I'd lose the next vote over it, and I'd deserve to.",
            "{me} isn't that kind of town. Ask anybody.",
            "The council would throw it out before I'd finished reading it.",
            "It's not what we are. Find a town that is.");

        c(Beat.OBJ_FRIEND_OF_THIRD,
            "We're on good terms with {third}. I'll not turn on them for you.",
            "{third} has done us no harm. Why would I make an enemy of them?",
            "You're asking me to choose between you and {third}. I'd rather not.",
            "We trade with {third}. We drink with {third}. No.",
            "My cousin married into {third}. That's a no.",
            "{third} is a friend. You're a visitor.");

        c(Beat.OBJ_DRAGGED,
            "You're at war. Signing this drags {me} into it.",
            "I'll not have my guards dying in your war.",
            "Your quarrel isn't ours. I'd like to keep it that way.",
            "A pact now is a funeral later.",
            "You want allies because you're losing. I can count.",
            "Ask me again when your war is over.");

        c(Beat.OBJ_PRIDE,
            "{me} doesn't sign that sort of thing. Not with anybody.",
            "You'd have us look weak in front of every town in the region.",
            "We have our dignity, {you}. Such as it is.",
            "I'll not be the leader who put {me}'s name to that.",
            "That's an insult dressed up as a treaty.",
            "My folk would never forgive me. Neither would I.");

        // ------------------------------------------------------------------ the outcome
        c(Beat.ACCEPT,
            "Agreed. Let the clerks write it up.",
            "Done. {me} and {them} have a deal.",
            "That's fair. We'll sign.",
            "Yes. I'll put my name to it.",
            "Very well. The terms stand as written.",
            "You have your treaty, {you}.");
        by(Beat.ACCEPT, GR, "Agreed. And a pleasure doing business.", "Done. Don't go telling the other towns how generous I was.");
        by(Beat.ACCEPT, HO, "Agreed, and I'll keep it. See that you do.", "Yes. My word on it, and the town's.");
        by(Beat.ACCEPT, PR, "{me} accepts. Remember that we chose to.", "Very well. It is beneath neither of us.");
        by(Beat.ACCEPT, TI, "Yes. Yes, I think that's best. For everyone.", "All right. I'm glad. Relieved, honestly.");
        by(Beat.ACCEPT, GE, "Wonderful! I knew we'd get there.", "Done, and done. I'll have them open the good cask.");
        by(Beat.ACCEPT, BL, "Fine. Agreed.", "Yes. Sign it before we both change our minds.");
        by(Beat.ACCEPT, CU, "Agreed. I've read every line, you understand.", "Very well. I think we both did rather well. Me slightly better.");

        c(Beat.ACCEPT_RELUCTANT,
            "I'll agree. I'm not sure I'll like it in a month.",
            "Fine. Against my better judgement, but fine.",
            "Yes. Before I think about it any longer.",
            "Agreed, narrowly. Don't make me regret it.",
            "All right. The council will have words with me.",
            "I suppose it'll do.");

        c(Beat.COUNTER,
            "Not as it stands. But change it so, and we'll talk: {why}.",
            "Close. Here's what it would take: {why}.",
            "I can't say yes to that. I could say yes to this: {why}.",
            "Let me write in the margin. {why}.",
            "No. But I'm not saying no to everything. {why}.",
            "Meet me here, and you'll have your treaty: {why}.");
        by(Beat.COUNTER, GR, "It's a start. Add this and it's a deal: {why}.", "Sweeten it. Specifically: {why}.");
        by(Beat.COUNTER, CU, "I've a small amendment. Only a small one. {why}.", "Almost. Let me improve it for you: {why}.");
        by(Beat.COUNTER, PR, "On {me}'s terms, then: {why}.", "You'll have to do better by us: {why}.");

        c(Beat.HAGGLE_GIVE,
            "All right. Halfway. But no further.",
            "You drive a hard bargain. I'll come down a little.",
            "Fine, fine. I'll meet you part of the way.",
            "For the sake of good neighbours, I'll give a little.",
            "You've worn me down. Slightly.",
            "Very well. Less, then. Not much less.");

        c(Beat.HAGGLE_FIRM,
            "No. That's my price.",
            "I've given all I'm going to give.",
            "We can go round this table all night. The answer stays the same.",
            "That's as low as it goes.",
            "Haggle with a merchant. I'm a leader.",
            "Take it or leave it, {you}.");

        c(Beat.REFUSE,
            "No. Not on these terms. {why}.",
            "I'm sorry, {you}. {why}.",
            "I can't put my name to that. {why}.",
            "No. {why}.",
            "The answer is no. {why}.",
            "Not today, and not like this. {why}.",
            "I've thought about it, and no. {why}.",
            "You'll have my answer in one word, and then the reason. No. {why}.");
        by(Beat.REFUSE, BL, "No. {why}.", "Not a chance. {why}.");
        by(Beat.REFUSE, TI, "I'm sorry. I really am. But no. {why}.", "I don't think I can. {why}.");
        by(Beat.REFUSE, PR, "{me} refuses. {why}.", "No. And I'm surprised you asked. {why}.");

        c(Beat.REFUSE_FLAT,
            "No. Don't bring it up again.",
            "Absolutely not. I'd be laughed out of {me}.",
            "That's not a proposal, {you}. That's a joke.",
            "Never. Not with {them}, not with anyone.",
            "You knew the answer before you walked in.",
            "No. Take the paper with you when you go.");

        c(Beat.COUNCIL_NEEDED,
            "I can't sign this alone. The council has to agree, and it will want to talk about it.",
            "This goes to the council. I lead them; I don't own them.",
            "In {me}, a thing like this is put to a vote. I'll put it.",
            "I'd say yes. The council may say otherwise. Let me ask them.",
            "We're governed by the vote here. Give me a moment with them.",
            "The members will want their say. They always do.");

        c(Beat.COUNCIL_YES,
            "The council agrees. It's carried.",
            "They voted. You have your yes.",
            "Carried, with a few grumbles. It's done.",
            "The council's for it. Narrowly, but for it.",
            "They've agreed. I'll admit I'm surprised.",
            "A majority. That's all a treaty needs.");

        c(Beat.COUNCIL_NO,
            "The council won't have it. I'm sorry; it's out of my hands.",
            "They voted it down. I did warn you.",
            "No majority. They're afraid of what the town will say.",
            "Thrown out. I'll try again in a week, if you want.",
            "The members said no. Loudly.",
            "Defeated. My council remembers things about {them} that I'd hoped they'd forgotten.");

        c(Beat.HANDSHAKE,
            "Then let's shake on it, and let the clerks do the rest.",
            "There. It's written. Two copies, both sealed.",
            "My hand on it. May we both live to see it kept.",
            "Signed. The bell will ring for it tonight.",
            "Done. Go home and tell {them}.",
            "That's that. Now, the cider.");

        c(Beat.PATIENCE_LOW,
            "We're going round in circles, {you}.",
            "My patience is wearing thin. Make your offer or don't.",
            "I've other business today. Not much more of this.",
            "This is the last time I'll hear that.",
            "If we can't agree soon, we won't agree at all.",
            "The candle's burning down. So am I.");

        c(Beat.WALKOUT_THEM,
            "That's enough. We're done for today.",
            "I've heard all I need to. Good day, {you}.",
            "This talk is over. The guard will see you out.",
            "Come back when you've something better to say.",
            "No more. I've a town to run.",
            "We'll leave it there. And I mean leave it.");

        c(Beat.FAREWELL_GOOD,
            "Safe road home. Give {them} my regards.",
            "Come again. You're always welcome now.",
            "A good day's work. Mind the ruts on the east road.",
            "Go well, {you}. Write when you're home.",
            "Until next time. I mean that kindly.",
            "Farewell. I'll watch for your caravans.");

        c(Beat.FAREWELL_BAD,
            "Go, then. The door's where you left it.",
            "Leaving already? I'll remember that.",
            "Fine. Walk out. {them} can explain it to everybody later.",
            "Good day. I hope the road's longer going back.",
            "Off you go. We've lost nothing but an afternoon.",
            "Your loss, {you}.");

        // ------------------------------------------------------------------ the player's lines
        c(Beat.P_COURTEOUS,
            "Thank you for seeing me. {them} values its friendship with {me}.",
            "I'm grateful for your time. I'll try not to waste it.",
            "It's an honour to sit at this table.",
            "I hope we can find something good for both our towns.",
            "Your hospitality is noted, and appreciated.",
            "{me} has always been a good neighbour to us. I'd like to keep it so.");
        c(Beat.P_FLATTER,
            "{me} is the finest town in the region. Everyone says so.",
            "Your hall puts ours to shame.",
            "I've heard you're the wisest leader {me} has had.",
            "Your folk are lucky. I've seen how well the town is run.",
            "Your walls alone are worth the walk.",
            "Nobody in the region drives a bargain like you, they say.");
        c(Beat.P_BLUNT,
            "I'll be plain. I want a deal, and I think you do too.",
            "Let's skip the courtesies. Here's where things stand.",
            "No dressing it up: {them} needs this, and {me} can use it.",
            "I'm not here to waste words.",
            "You know why I'm here. Let's get on.",
            "Straight answer, please. I'll give you the same.");
        c(Beat.P_THREAT,
            "I'd hate for this to end with our armies on your doorstep.",
            "{them} has a long memory and a large watch. Think on that.",
            "Refuse, and you'll find {them} a poor neighbour.",
            "There are other ways to settle this. You won't like them.",
            "I'd sign, if I were you. While it's still a choice.",
            "My guards are bored. Don't give them something to do.");
        c(Beat.P_GENEROUS,
            "A gift from {them}, with no strings. Well, few strings.",
            "Before we start: something for your treasury.",
            "Take this, as a sign of good faith.",
            "{them} doesn't come empty-handed.",
            "For the works. Or the feast. Your choice.",
            "Consider it a down payment on friendship.");
        c(Beat.P_SMALL_TALK,
            "How's the {topic} treating you this year?",
            "I've been meaning to ask about the {topic}.",
            "What do you make of the {topic} lately?",
            "Our folk can't stop talking about the {topic}. Yours?",
            "The {topic} — any better on your side?",
            "Is it true what they say about the {topic} round here?");
        c(Beat.P_OPINION,
            "Tell me honestly: what does {me} make of us?",
            "Where do we stand with you, really?",
            "What would it take for {me} to trust {them}?",
            "What do your folk say about us?",
            "Be frank. How does {them} look from here?",
            "I'd like to know what's in the way between us.");
        c(Beat.P_PROPOSE,
            "Here's what I propose: {kind}.",
            "{them} offers {kind}. The terms are on the table.",
            "Let's put it plainly: {kind}.",
            "I've brought terms. {kind}.",
            "What I have in mind is {kind}.",
            "Read it through. {kind}, as written.");
        c(Beat.P_HAGGLE,
            "Meet me halfway on that.",
            "That's steep. Come down a little.",
            "Surely there's room in that.",
            "I can't take that home. Give me something.",
            "Let's split the difference.",
            "A little less, and you have my hand.");
        c(Beat.P_TAKE_COUNTER,
            "Your terms, then. Agreed.",
            "All right. As you've written it.",
            "I'll take that.",
            "Done, on your amendment.",
            "Fair enough. Let's sign.",
            "You've a deal.");
        c(Beat.P_SHAKE,
            "My hand on it.",
            "Then it's agreed. Let's sign.",
            "Good. Call the clerks.",
            "Shake on it, and we're done.",
            "To {me} and {them}.",
            "Signed and sealed.");
        c(Beat.P_WALK_OUT,
            "We're getting nowhere. Good day.",
            "I'll take my offer elsewhere.",
            "This was a waste of a walk.",
            "When you're ready to be reasonable, write.",
            "I'll see myself out.",
            "Enough. {them} will remember this.");
    }
}
