package com.jrpetty.mcassistant.entity;

import net.minecraft.util.RandomSource;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;

/**
 * [mayormind] What the folk say about manners, pay and the town's mind: dry, understated, never a speech, and six ways at
 * least of saying each thing. "{n}" is a name (the player, or the leader), "{t}" a title, "{town}" the town, "{w}" whatever
 * the line is about, "{trade}" a trade's hands ("the miners"), "{rival}" a rival town and "{subject}" what is in dispute.
 *
 * <p>The town's mind has lines of its own for each end of each of the seven axes (Ethos): glad of a policy that suits it,
 * sour at one that does not, what it wants of a leader, and what it asks one who would lead it.
 */
public final class MindLines {

    private MindLines() {}

    public enum Kind {
        // manners
        KIND_WARM, KIND_SHY, KIND_GRUMPY, KIND_HOLLOW, KIND_ENOUGH, NAME_REMEMBERED, INTEREST_REMEMBERED, POLITE_REPLY, FRIEND_MADE,
        INSULT_HURT, INSULT_GRUMPY, INSULT_SHY, RUDE_REPLY, THREAT_REPLY, WITNESS_GASP, WITNESS_TUT,
        // pay
        WAGE_UP, WAGE_DOWN, WAGE_ENVY, WAGE_WASTE, MOVED, GRUMBLE, STRIKE_START, STRIKE_END, WELL_PAID, UNDER_PAID, WAGE_RISE_MOOD,
        WAGE_CUT_MOOD, STRIKE_MOOD, STIPEND_CHAPEL, STIPEND_SCHOOL, STIPEND_CUT,
        // the campaign and the goals
        CANVASS_PLEASED, CANVASS_UNMOVED, GOALS_SET, GOAL_MET, GOAL_MISSED, NO_MIND
    }

    /** The lines of each kind. */
    private static final Map<Kind, String[]> LINES = new EnumMap<>(Kind.class);
    /** The town's mind's own: "WAR+.glad", "TRADE-.wish", "FAITH+.ask"... */
    private static final Map<String, String[]> MIND = new HashMap<>();

    static {
        // ---------------------------------------------------------- manners
        put(Kind.KIND_WARM, "That's kind of you to say.", "Well. That's put a spring in my step.", "I'll take that, thank you.",
            "You're not so bad yourself.", "Mind you don't turn my head.", "I'll be telling my mother you said that.",
            "That's the nicest thing I've heard since breakfast.", "Ha. Flattery. It works, a bit.");
        put(Kind.KIND_SHY, "Oh. I — thank you.", "That's… very kind.", "I don't know where to look now.", "You didn't have to say that. But thank you.",
            "Really? Oh.", "I'll remember that, I think.");
        put(Kind.KIND_GRUMPY, "Hm. Well. Don't make a habit of it.", "I suppose that's true.", "You want something. Everyone does.",
            "Fine. Noted.", "Steady on.", "I'll allow it. Once.");
        put(Kind.KIND_HOLLOW, "You said that already.", "Same words as last time. I noticed.", "It's starting to sound rehearsed, that.",
            "Twice is a speech. Three times is a habit.", "I heard you the first time.", "That one's wearing a bit thin.");
        put(Kind.KIND_ENOUGH, "That's plenty of sweetness for one day.", "Save some for tomorrow.", "Careful, I'll start believing you.",
            "All right, all right. I'm convinced.", "Any more of that and I'll want paying.", "Go and be nice to somebody else for a bit.");
        put(Kind.NAME_REMEMBERED, "You remembered my name. Most don't bother.", "Fancy you remembering that.", "{w}, yes. Good memory.",
            "Ha, you know my name. That's a start.", "Not many say my name like they mean it.", "You've a better memory than my cousin.");
        put(Kind.INTEREST_REMEMBERED, "You remembered the {w}. I'm touched, actually.", "Fancy you knowing about the {w}.",
            "Ah, the {w}. Nobody asks about that.", "You were listening. That's rare.", "The {w}, yes. You've a good ear.",
            "Somebody's been paying attention.");
        put(Kind.POLITE_REPLY, "Manners. How refreshing.", "And to you.", "Nice to be asked nicely.", "Someone was brought up properly.",
            "Polite, too. Mind you don't spoil us.", "Thank you for asking nicely.");
        put(Kind.FRIEND_MADE, "I'd call us friends now, {n}.", "You know, I think you're all right, {n}.", "Come by any time, {n}. I mean it.",
            "There's a seat at my table for you, {n}.", "I don't say this often: you're a friend, {n}.", "Well. I suppose we're friends now. Don't tell anyone.");
        put(Kind.INSULT_HURT, "That's a rotten thing to say.", "Right. I'll remember that.", "I didn't deserve that.", "Charming.",
            "And here I thought you were decent.", "Well, now I know what you think.", "Was that necessary?");
        put(Kind.INSULT_GRUMPY, "Say that again and see what happens.", "Takes one to know one.", "Lovely. You can see yourself out.",
            "I've been called worse by better.", "Mind your mouth in my town.", "Oh, aren't you clever.");
        put(Kind.INSULT_SHY, "Oh.", "I — right. Sorry I'm in the way.", "I'll just… go, then.", "That's not very nice.",
            "Why would you say that?", "I was only trying to help.");
        put(Kind.RUDE_REPLY, "No need for that.", "Mind your tone.", "Somebody got out of bed the wrong side.", "Charming, as ever.",
            "There's ways of saying things.", "Try that again, nicely.");
        put(Kind.THREAT_REPLY, "Are you threatening me? In front of everybody?", "The watch will hear about that.",
            "You'd better go before I fetch the guard.", "I'll not be spoken to like that.", "Say that again. Louder. For the watch.",
            "That's the sort of thing people remember.");
        put(Kind.WITNESS_GASP, "Did you hear that?", "Well, I never.", "That was uncalled for.", "I heard that.", "Nice way to talk to folk.",
            "That'll be all over town by supper.");
        put(Kind.WITNESS_TUT, "Tch.", "Some people.", "Hm. Not very nice.", "I'll remember that one.", "Mind your manners.",
            "There's no call for it.");

        // ---------------------------------------------------------- pay
        put(Kind.WAGE_UP, "More for {trade}. About time.", "A rise. I'll try not to faint.", "Somebody's finally noticed what {trade} do.",
            "Better pay. I'll work out what to spend it on later.", "Well. That's a nice surprise.", "A rise for {trade}. I'll believe it on payday.",
            "Good. My boots were giving up.");
        put(Kind.WAGE_DOWN, "Less for {trade}. Lovely.", "So that's what we're worth.", "Cut again. I'll work to match, shall I?",
            "Belts in, {trade}.", "And the work's the same, I suppose.", "Pay cut. I'll remember it at the booth.",
            "Wonderful. I'll tell the family over our half-supper.");
        put(Kind.WAGE_ENVY, "A rise for {trade}, and what for us? Nothing.", "Funny how it's always {trade}.",
            "Good for {trade}. Some of us work too.", "Well, I know who the favourites are now.", "Perhaps I'll take up {w} myself.",
            "Hm. {trade} get the coin and we get the weather.");
        put(Kind.WAGE_WASTE, "Paying {trade} more, with the stores already bursting. Odd.", "More coin for {trade}? We've {w} coming out of our ears.",
            "That's the treasury's coin going on what we've plenty of.", "Somebody explain why we pay extra for a glut.",
            "I'm all for a rise. Not for that one.", "The treasurer will need a sit-down.");
        put(Kind.MOVED, "Better pay at {w}. I'm off to try my hand.", "Well, a body has to eat. {w} it is.", "I'll give {w} a go. The pay's better.",
            "Off to {w}. Don't look at me like that.", "The coin's better at {w}. I'm not proud.", "Time for a change. {w}, then.");
        put(Kind.GRUMBLE, "Pay like this, and the work like this. Something's got to give.", "We're short-handed and short-paid. Grand.",
            "{trade} can't live on thanks.", "If the hall wants more, the hall can pay for it.", "Somebody tell the {t} we can count.",
            "I'm not saying we'll down tools. I'm not saying we won't.");
        put(Kind.STRIKE_START, "That's it. We're downing tools until the pay's put right.", "Not a stroke more till we're paid fair.",
            "{trade} are out. The {t} knows why.", "No work today. Ask the hall.", "We'll sit here until somebody listens.",
            "Tools down. It's not personal. It's pay.");
        put(Kind.STRIKE_END, "Right. Back to it.", "Fair's fair. We'll go back.", "That's settled, then. Picks up.",
            "We made our point. Back to work.", "Well, that's better. Let's get on.", "Pay put right. Work put right.");
        put(Kind.WELL_PAID, "The pay's good just now. Can't complain.", "{trade} are paid well these days.", "A fair wage. Makes the work lighter.",
            "Good money in my trade, for once.", "I'm paid properly. It shows in my step.", "Pay like this, I'll stay put.");
        put(Kind.UNDER_PAID, "The pay's a disgrace, frankly.", "We're paid like it's charity.", "I could earn more doing nothing at all. Nearly.",
            "My wage wouldn't feed a cat.", "Paid badly. Working slowly. Funny, that.", "Somebody in the hall has forgotten what bread costs.");
        put(Kind.WAGE_RISE_MOOD, "We got a rise. I'm still smiling about it.", "Pay went up. Feels like spring.", "A rise, would you believe.",
            "The hall put our pay up. Miracles happen.", "More coin this week. Doesn't hurt.", "We were given a rise. I'm a new folk.");
        put(Kind.WAGE_CUT_MOOD, "They cut our pay. Still smarting.", "Pay cut. You'd be low too.", "Less coin, same work. That's the week.",
            "The hall took a bite out of my wage.", "We were cut. I've not forgiven it.", "Paid less for the same. It sours a body.");
        put(Kind.STRIKE_MOOD, "We're out until the pay's put right.", "On strike. It's not a holiday, whatever they say.",
            "Tools down. It's the principle.", "We won't work for that pay.", "Out, and staying out.", "A strike. Not my favourite way to spend a day.");
        put(Kind.STIPEND_CHAPEL, "The chapel's paid for again. As it should be.", "Coin for the chapel. That's a town with its priorities right.",
            "Good. The candles don't buy themselves.", "The chapel's stipend. Somebody remembered.", "A town that keeps its chapel keeps its head.",
            "That's well done, that.");
        put(Kind.STIPEND_SCHOOL, "A purse for the school. The children will thank us. Later.", "Books and slates paid for. Good.",
            "Money on the school is never wasted.", "The schoolhouse paid for. That's the future seen to.", "Good. Learning's cheaper than ignorance.",
            "The teacher will be pleased. Briefly.");
        put(Kind.STIPEND_CUT, "So the purse is closed again.", "Cut. Well, it was nice while it lasted.", "That's the stipend gone, then.",
            "First thing to go, always.", "Funny how it's never the hall's own coin that's cut.", "I'll remember that.");

        // ---------------------------------------------------------- the campaign and the goals
        put(Kind.CANVASS_PLEASED, "That's the answer I wanted.", "Good. You've been listening to the town.", "Now that I can vote for.",
            "You understand this place. That's rare in a candidate.", "Right answer. Keep it up.", "Hm. You know what we're about.");
        put(Kind.CANVASS_UNMOVED, "You've not said a word about that. I notice these things.", "Nothing on that, then. Pity.",
            "That's what matters here, and you've nothing to say about it.", "Come back when you've an answer.",
            "You talk well. Not about the right things.", "I'll wait to hear what you'd do about it.");
        put(Kind.GOALS_SET, "The town wants {w}. We'll see if the {t} listens.", "{w}. That's what we expect, and we'll be counting.",
            "They say the {t}'s to see to {w}. Good luck to them.", "We've told the {t}: {w}. Plain enough.",
            "{w}. If it's not done, we'll know who to ask.", "The town's asked for {w}. It usually gets its way. Eventually.");
        put(Kind.GOAL_MET, "{w}. Done, and done properly.", "Credit where it's due: {w}.", "Well. The {t} did what we asked: {w}.",
            "{w}. I didn't think I'd see it.", "That's {w} seen to. I'll remember it at the booth.", "{w}. Promises kept are rarer than gold.");
        put(Kind.GOAL_MISSED, "{w}. Not done, and the time's up.", "We asked for {w}. We got excuses.", "So much for {w}.",
            "{w}. The {t} had their chance.", "I'll remember {w} at the booth. Don't think I won't.", "{w}. Nothing. Not a stone.");
        put(Kind.NO_MIND, "We're a mixed lot. Fair pay and a full larder, I suppose.", "Same as anywhere: fed, housed and left in peace.",
            "Nothing grand. Keep things running, don't steal the spoons.", "Someone sensible. That's all.", "A steady hand. We're not fussy.",
            "Somebody who listens. That'd be a change.");

        // ---------------------------------------------------------- the town's mind: glad, sour, wish, ask
        mind("WAR+", "glad", "{w}. Now we're talking.", "{w}. About time somebody took the watch seriously.", "{w}. I'll sleep better.",
            "Good. {w}. Let {rival} chew on that.", "{w}. That's how a town stays standing.", "{w}. The old soldiers are nodding.");
        mind("WAR+", "sour", "{w}? With {rival} on our doorstep?", "{w}. I'll keep a cudgel by the bed, then.", "{w}. The guards won't forget this.",
            "{w}. Somebody's never seen a raid.", "{w}. Weak. That's the word.", "{w}. Our grandparents built the wall for less.");
        mind("WAR+", "wish", "Someone who'll arm us. {rival} has been eyeing {subject}.", "A watch worth the name, and walls to stand it on.",
            "Spears in the armoury and the guard paid properly.", "Someone with the stomach to take {subject} back from {rival}.",
            "Strength. Nobody raids a town that's ready.", "Steel, stone and a {t} who doesn't flinch.");
        mind("WAR+", "ask", "What would you do about {rival}? Plainly.", "Where do you stand on the walls? Half of us sleep with a cudgel.",
            "Would you pay the watch properly, or just thank them?", "If {rival} came over the hill tomorrow, what then?",
            "{subject}. Is it ours or isn't it?", "How many spears in the armoury when you're done?");
        mind("WAR-", "glad", "{w}. Sensible. Coin's better spent on bread.", "{w}. Fewer swords, more ploughs.", "{w}. Peace is cheaper.",
            "{w}. Good. Nobody here wants a war.", "{w}. That's the town I grew up in.", "{w}. Let {rival} sulk; we'll trade.");
        mind("WAR-", "sour", "{w}. Money on soldiers, again.", "{w}. Are we expecting a war, or starting one?", "{w}. I didn't move here to drill.",
            "{w}. The more swords, the more reasons to use them.", "{w}. That's coin out of the children's mouths.", "{w}. I don't like where this goes.");
        mind("WAR-", "wish", "Peace with {rival}, and the watch kept small.", "Someone who talks before they draw.",
            "No wars. We've fields to see to.", "A {t} who'd sooner send an envoy than a spear.", "Keep us out of other folk's quarrels.",
            "Quiet. We like quiet.");
        mind("WAR-", "ask", "Would you take us to war? Honestly.", "{rival}: talk, or fight?", "What's the watch for, in your mind?",
            "Would you send an envoy to {rival}, or a spear?", "How much of the treasury goes on swords, under you?",
            "Peace. Can you keep it?");
        mind("TRADE+", "glad", "{w}. Good for business.", "{w}. The market will be busy tomorrow.", "{w}. Coin moves, the town grows.",
            "{w}. Now the traders will come.", "{w}. That's sound, that is.", "{w}. I can smell the profit from here.");
        mind("TRADE+", "sour", "{w}. Bad for business.", "{w}. The traders will go to {rival} instead.", "{w}. That's the stalls half empty.",
            "{w}. Somebody doesn't understand money.", "{w}. Coin hates a closed door.", "{w}. I'll be counting my losses.");
        mind("TRADE+", "wish", "Open roads and a full market square.", "Low tolls, busy stalls, and coin in every purse.",
            "Someone who can count. Traders follow a town that pays its way.", "Free trade, and caravans every week.",
            "A market that brings folk from three valleys.", "Keep the tariffs off and the roads clear.");
        mind("TRADE+", "ask", "Tariffs: up or down?", "What would you do for the market?", "How would you bring the caravans back?",
            "Would you keep the roads open to {rival}'s traders?", "Where does the town's coin come from, under you?",
            "Free trade. Yes or no?");
        mind("TRADE-", "glad", "{w}. We make our own. Always have.", "{w}. Good. Let the others buy from us.", "{w}. A full store is a quiet mind.",
            "{w}. That's sense: our own fields first.", "{w}. Who needs caravans?", "{w}. A town that feeds itself answers to nobody.");
        mind("TRADE-", "sour", "{w}. And when the caravans stop, what then?", "{w}. We'll be buying our bread from strangers next.",
            "{w}. Leaning on outsiders. Never ends well.", "{w}. The fields are what matter.", "{w}. Our grandparents managed without.",
            "{w}. Coin's no use when the larder's bare.");
        mind("TRADE-", "wish", "A larder that lasts the winter, from our own fields.", "Make what we need, need what we make.",
            "Keep the farmers paid and the stores full.", "Our own timber, our own stone, our own bread.", "Nobody's debtor. That's all.",
            "A town that could shut its gates for a year and not notice.");
        mind("TRADE-", "ask", "How long would the larder last under you?", "Would you pay the farmers properly?", "Our own goods, or bought-in?",
            "If the roads closed tomorrow, could we manage?", "What would you do for the fields?", "Would you keep outsiders' goods out?");
        mind("FAITH+", "glad", "{w}. The chapel will be glad.", "{w}. That's a town with its priorities right.", "{w}. Bless you for that.",
            "{w}. The old prayers are listened to again.", "{w}. Good. A town needs its quiet hour.", "{w}. Proper.");
        mind("FAITH+", "sour", "{w}. And the chapel? Forgotten again.", "{w}. Shameful.", "{w}. I'll pray for the {t}. They'll need it.",
            "{w}. We're losing our way.", "{w}. Not what this town stands for.", "{w}. The bell won't ring for that.");
        mind("FAITH+", "wish", "The chapel looked after, and the day of rest kept.", "Someone who sits in the pews, not just the hall.",
            "A town that remembers what it's for.", "Candles, a bell and a {t} who turns up on the day.", "Morals. Somebody has to have them.",
            "The chapel funded, and the tavern shut at a decent hour.");
        mind("FAITH+", "ask", "Will the chapel be looked after?", "The day of rest: kept, or not?", "Do you pray?",
            "What would you do about the tavern hours?", "Would you fund the chapel from the treasury?", "What does this town stand for, to you?");
        mind("FAITH-", "glad", "{w}. A town that knows how to live.", "{w}. Good. Life's short.", "{w}. That's the spirit.",
            "{w}. Let the chapel mind itself.", "{w}. Fewer sermons, more songs.", "{w}. I'll drink to that. Literally.");
        mind("FAITH-", "sour", "{w}. Next they'll shut the tavern.", "{w}. Who asked for a sermon?", "{w}. Joyless.",
            "{w}. Coin for candles while the tavern pays for itself.", "{w}. We're not a cloister.", "{w}. Somebody's been listening to the chaplain too much.");
        mind("FAITH-", "wish", "A tavern open late and a festival every season.", "Someone who lets folk live.",
            "Fewer rules, more music.", "A {t} who'll stand a round now and then.", "Keep the chaplain out of the hall.", "Let us enjoy ourselves.");
        mind("FAITH-", "ask", "The tavern hours. Late, I hope?", "Festivals: how many?", "Would you leave our evenings alone?",
            "Is the chapel getting our coin under you?", "Will you make us keep the day of rest?", "Any fun planned, or is it all duty?");
        mind("LEARNING+", "glad", "{w}. Knowledge is never wasted.", "{w}. The schoolhouse will be glad.", "{w}. That's how a town gets ahead.",
            "{w}. The children will thank us. Eventually.", "{w}. Clever.", "{w}. Books before bricks, I always say.");
        mind("LEARNING+", "sour", "{w}. And the school? Nothing.", "{w}. Short-sighted.", "{w}. We'll be the last town to learn anything.",
            "{w}. Ignorance is expensive, you know.", "{w}. The library deserves better.", "{w}. That's not thinking ahead.");
        mind("LEARNING+", "wish", "A school worth the name, and books on the shelves.", "Someone who reads past the first page.",
            "Research. The next age won't find itself.", "The children taught properly, and the library open late.",
            "A {t} with an idea in their head.", "Learning first. The rest follows.");
        mind("LEARNING+", "ask", "What would you do for the school?", "Books or bricks, under you?", "The library: funded or not?",
            "How would you get us to the next age?", "Would you keep the children at school longer?", "Have you read anything lately?");
        mind("LEARNING-", "glad", "{w}. Good. Hands, not heads.", "{w}. That's honest work paid properly.", "{w}. Picks and anvils. That's a town.",
            "{w}. Less talk, more doing.", "{w}. Sensible.", "{w}. That's what keeps the roofs on.");
        mind("LEARNING-", "sour", "{w}. Money on books while the forge goes cold.", "{w}. Clever ideas don't mend fences.",
            "{w}. Another scholar's scheme.", "{w}. The workshops won't thank you.", "{w}. Nobody here eats books.", "{w}. Talk. Always talk.");
        mind("LEARNING-", "wish", "Honest work, paid fair, and the forge kept hot.", "Someone who knows one end of a pick from the other.",
            "Iron in the stores and the workshops busy.", "Fewer schemes, more doing.", "A {t} who's held a tool.",
            "The mine worked and the smithy busy. That's all.");
        mind("LEARNING-", "ask", "Have you ever done a day's work?", "The mine and the forge: paid properly?", "What would you build first?",
            "Books, or tools?", "Would you put the children to a trade early?", "How much iron in the stores under you?");
        mind("DOORS+", "glad", "{w}. More faces, more hands.", "{w}. A town that opens its doors grows.", "{w}. Good. Strangers are friends we've not met.",
            "{w}. That's the welcome I came for.", "{w}. Let them come.", "{w}. Generous. As it should be.");
        mind("DOORS+", "sour", "{w}. Shutting the door on folk who need it.", "{w}. Mean-spirited.", "{w}. I was a newcomer once.",
            "{w}. A town that keeps folk out dies slowly.", "{w}. That's not us.", "{w}. Walls round the heart, now.");
        mind("DOORS+", "wish", "Doors open, and a bed for whoever needs one.", "Someone who'd take in a family on a cold night.",
            "Newcomers welcomed, not watched.", "An inn for travellers and a place at the table.", "A town folk want to come to.",
            "Open borders and open hands.");
        mind("DOORS+", "ask", "Would you take in newcomers?", "The borders: open or shut?", "What about the families at the edge of town?",
            "Would you build an inn?", "Strangers. Friends or trouble, to you?", "How would you make folk want to come here?");
        mind("DOORS-", "glad", "{w}. Good. We know our own.", "{w}. Strangers can stay strangers.", "{w}. Sensible. You can't be too careful.",
            "{w}. A town looks after its own first.", "{w}. That's the gate shut properly.", "{w}. Now I'll sleep.");
        mind("DOORS-", "sour", "{w}. Every stranger welcome, and who's watching them?", "{w}. We'll not know our own neighbours soon.",
            "{w}. Asking for trouble.", "{w}. Who are all these people?", "{w}. Our town, our rules.", "{w}. The gate's there for a reason.");
        mind("DOORS-", "wish", "Our own kept first, and the gate shut at dusk.", "Someone who knows who belongs.",
            "Fewer strangers, more neighbours.", "Borders closed, and a wall to mean it.", "A town for its own people.",
            "Look after us before the world.");
        mind("DOORS-", "ask", "Would you keep outsiders out?", "The borders: shut, I hope?", "Who gets to live here, under you?",
            "What would you do about strangers in the square?", "A wall round the town: yes or no?", "Us first? Or everyone?");
        mind("WAYS+", "glad", "{w}. As it always was.", "{w}. Steady. Good.", "{w}. Some things shouldn't change.",
            "{w}. That's the old way, and the old way works.", "{w}. Our grandparents would approve.", "{w}. No surprises. Lovely.");
        mind("WAYS+", "sour", "{w}. Change for change's sake.", "{w}. Not again.", "{w}. Can nothing stay put round here?",
            "{w}. I liked it the way it was.", "{w}. Rushing. Always rushing.", "{w}. Leave well alone, I say.");
        mind("WAYS+", "wish", "A steady hand. Keep what works.", "Someone who leaves the customs alone.", "No surprises, no schemes.",
            "The old feasts kept and the old ways respected.", "A {t} who changes nothing that isn't broken.", "Quiet years. Good harvests.");
        mind("WAYS+", "ask", "What would you change? Careful, now.", "The customs: kept?", "How fast would you go?",
            "Would you keep the feast days?", "What's wrong with how things are?", "Will you leave the tithe alone?");
        mind("WAYS-", "glad", "{w}. Finally, something new.", "{w}. That's progress.", "{w}. About time we moved on.",
            "{w}. A town that changes is a town that's alive.", "{w}. Good. Shake it up.", "{w}. The old guard won't like it. Good.");
        mind("WAYS-", "sour", "{w}. Same as ever.", "{w}. Nothing changes here. Nothing.", "{w}. Stuck in the mud.",
            "{w}. We'll be the last town on the old road.", "{w}. Timid.", "{w}. Is anyone in the hall awake?");
        mind("WAYS-", "wish", "Change. New buildings, new trades, the next age.", "Someone with a plan and the nerve to try it.",
            "Out with the old, in with the useful.", "A {t} who isn't afraid of a new idea.", "Get us moving.", "The next age, before {rival} gets there.");
        mind("WAYS-", "ask", "What would you change first?", "How would you get us to the next age?", "Bold, or careful?",
            "What's new about you?", "Would you try something nobody's tried?", "Why should anything stay the same?");
        mind("RANK+", "glad", "{w}. Fair shares.", "{w}. Nobody above anybody. Good.", "{w}. That's fairness.",
            "{w}. Everyone eats, everyone's paid.", "{w}. A fair town.", "{w}. Even pay, even tempers.");
        mind("RANK+", "sour", "{w}. Some get more, some get less, and guess which we are.", "{w}. Favourites.",
            "{w}. That gap's getting wider.", "{w}. Not fair.", "{w}. Since when were some trades worth more than others?",
            "{w}. Nobody's better than anybody here.");
        mind("RANK+", "wish", "Fair pay for every trade and a bed for everyone.", "Nobody above the rest.", "Someone who'd share it out properly.",
            "Even wages and no airs.", "A {t} who eats what we eat.", "Fairness. Plain fairness.");
        mind("RANK+", "ask", "Would you pay every trade fairly?", "The gap between the best paid and the worst: wider or narrower?",
            "A bed for everyone. Can you promise that?", "Who'd get the coin, under you?", "Would you ask us, or tell us?",
            "Is anyone worth more than anyone else here?");
        mind("RANK-", "glad", "{w}. Good. Skill should pay.", "{w}. Order. That's what a town needs.", "{w}. The best rewarded. As it should be.",
            "{w}. Somebody's in charge, at last.", "{w}. Proper.", "{w}. A town knows its betters.");
        mind("RANK-", "sour", "{w}. Everyone paid the same, however hard they work.", "{w}. No order. No respect.", "{w}. Levelling.",
            "{w}. What's the use of being good at a thing, then?", "{w}. Too soft.", "{w}. Somebody has to be in charge.");
        mind("RANK-", "wish", "Order, a proper hall, and the best paid best.", "Someone who leads and doesn't ask permission.",
            "Skill rewarded. Idleness not.", "A {t} who looks the part.", "A firm hand.", "Order first. Then we'll talk about fairness.");
        mind("RANK-", "ask", "Would you lead, or ask?", "The masters: paid properly?", "Who'd be in charge under you?",
            "A proper hall: yes or no?", "Would you reward the best hands?", "Can you keep order?");
    }

    private static void put(Kind k, String... lines) {
        LINES.put(k, lines);
    }

    private static void mind(String pole, String kind, String... lines) {
        MIND.put(pole + "." + kind, lines);
    }

    /** The key of an end of an axis: "WAR+", "TRADE-". */
    public static String pole(Ethos.Axis a, boolean plus) {
        return a.name() + (plus ? "+" : "-");
    }

    /** One way of saying it, filled in. */
    public static String say(RandomSource r, Kind k, String name, String title, String town, String what) {
        String[] all = LINES.get(k);
        return fill(all[r.nextInt(all.length)], name, title, town, what, "", "", "");
    }

    /** As above, with the trade's hands ("the miners") and a trade's name. */
    public static String pay(RandomSource r, Kind k, String trade, String title, String what) {
        String[] all = LINES.get(k);
        return fill(all[r.nextInt(all.length)], "", title, "", what, trade, "", "");
    }

    /** The town's mind on something: "glad", "sour", "wish" or "ask", for an end of an axis. */
    public static String mind(RandomSource r, Ethos.Axis a, boolean plus, String kind, String title, String what, String rival, String subject) {
        String[] all = MIND.get(pole(a, plus) + "." + kind);
        if (all == null) return "";
        return fill(all[r.nextInt(all.length)], "", title, "", what, "", rival, subject);
    }

    static String fill(String s, String name, String title, String town, String what, String trade, String rival, String subject) {
        String t = title == null || title.isEmpty() ? "leader" : title;
        String out = s.replace("{n}", name == null ? "" : name).replace("{t}", t).replace("{town}", town == null ? "" : town)
            .replace("{w}", what == null ? "" : what).replace("{trade}", trade == null || trade.isEmpty() ? "us" : trade)
            .replace("{rival}", rival == null || rival.isEmpty() ? "the neighbours" : rival)
            .replace("{subject}", subject == null || subject.isEmpty() ? "the high ground" : subject);
        return out.isEmpty() ? out : Character.toUpperCase(out.charAt(0)) + out.substring(1);
    }

    /** How many ways there are of saying it (the tests hold every kind to six). */
    public static int ways(Kind k) {
        return LINES.get(k).length;
    }

    /** Every way of saying one of the town's mind's lines, filled in (the tests check a line came from its pool). */
    public static java.util.List<String> allFilled(String pole, String kind, String title, String rival, String subject) {
        java.util.List<String> out = new java.util.ArrayList<>();
        String[] all = MIND.get(pole + "." + kind);
        if (all != null) for (String s : all) out.add(fill(s, "", title, "", "", "", rival, subject));
        return out;
    }

    /** And each of the town's mind's (pole "WAR+", kind "glad"). */
    public static int ways(String pole, String kind) {
        String[] all = MIND.get(pole + "." + kind);
        return all == null ? 0 : all.length;
    }
}
