package com.jrpetty.mcassistant.entity;

import net.minecraft.util.RandomSource;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * [mayormind] The questions a town asks those who would lead it, as the town thinks: a martial town asks about its rivals,
 * its walls and its armoury; a mercantile one about tolls and markets; a devout one about the chapel and the tavern's
 * hours; an open one about newcomers and a closed one about keeping them out; a learned one about the school; and so on
 * for each end of each of the seven axes (Ethos). Six questions at least to each end, each with three answers: one that
 * leans the town's way, one in the middle, one against it. The debate at the board draws its questions from the ends the
 * town leans to most (CampaignTrail), and each answer lands with the folk who hear it by the town's lean and their own.
 *
 * <p>"{rival}" is a town it is at odds with, "{subject}" what is in dispute between them, "{t}" the leader's title.
 */
public final class MindQuestions {

    private MindQuestions() {}

    /** Each end's questions: the key is the axis and its end. */
    private static final Map<Ethos.Axis, List<CampaignTrail.Question>> PLUS = new EnumMap<>(Ethos.Axis.class);
    private static final Map<Ethos.Axis, List<CampaignTrail.Question>> MINUS = new EnumMap<>(Ethos.Axis.class);

    private static final Values.Value F = Values.Value.FOOD, H = Values.Value.HOMES, P = Values.Value.PROGRESS, S = Values.Value.SAFETY,
        W = Values.Value.WEALTH, L = Values.Value.LEISURE, T = Values.Value.TRADITION;

    /**
     * One question for an end: its ask, and three answers each with what it stands for, written as the town's way first,
     * the middle, then against it; the answers are put in a different order question to question so the town's way is not
     * always the first button.
     */
    private static void q(Ethos.Axis a, boolean plus, Values.Value about, String ask, String a1, Values.Value v1, String a2, Values.Value v2,
                          String a3, Values.Value v3) {
        List<CampaignTrail.Question> pool = (plus ? PLUS : MINUS).computeIfAbsent(a, k -> new ArrayList<>());
        int rot = pool.size() % 3;
        String[] ans = { a1, a2, a3 };
        Values.Value[] st = { v1, v2, v3 };
        int[] lean = plus ? new int[]{ 1, 0, -1 } : new int[]{ -1, 0, 1 };
        String[] ra = new String[3];
        Values.Value[] rs = new Values.Value[3];
        int[] rl = new int[3];
        for (int i = 0; i < 3; i++) {
            int j = (i + rot) % 3;
            ra[i] = ans[j];
            rs[i] = st[j];
            rl[i] = lean[j];
        }
        pool.add(new CampaignTrail.Question(about, ask, ra, rs, a, rl));
    }

    static {
        Ethos.Axis WAR = Ethos.Axis.WAR, TRADE = Ethos.Axis.TRADE, FAITH = Ethos.Axis.FAITH, LEARN = Ethos.Axis.LEARNING,
            DOORS = Ethos.Axis.DOORS, WAYS = Ethos.Axis.WAYS, RANK = Ethos.Axis.RANK;
        // ---- martial
        q(WAR, true, S, "{rival} has been seen pacing out {subject}. What do you do?",
            "March out and plant our banner on it before they do.", S, "Send an envoy with a map and a firm word.", T,
            "Let them have it. It's a hill.", L);
        q(WAR, true, S, "The armoury's half empty. Fill it, or leave it?",
            "Fill it. Every guard with a blade and a spare.", S, "Fill it as the forge allows.", P, "Swords don't plough fields.", F);
        q(WAR, true, S, "Should every fit adult drill with the watch?",
            "Yes. Once a week, on the green.", S, "Volunteers only, and paid for it.", W, "No. We're farmers, not soldiers.", F);
        q(WAR, true, S, "The wall's got gaps you could drive a cart through. Your answer?",
            "Stone in every gap before the month's out.", S, "Mend what we can, when the builders are free.", H, "Walls only keep friends out.", L);
        q(WAR, true, S, "Raiders took cattle from the far pens. What now?",
            "Track them down and take back twice over.", S, "Pen the herds closer and post a lookout.", F,
            "Write it off. Chasing raiders gets folk killed.", T);
        q(WAR, true, S, "{rival} sent our envoy home with a flea in his ear. How do we answer?",
            "With the watch, on their border, by the week's end.", S, "With a sharper envoy.", T, "We don't. Words are wind.", L);
        q(WAR, true, W, "The guards are paid less than the brewers. Fair?",
            "No. The watch's pay goes up first.", S, "A little more, when the treasury can.", W, "The brewers make something. Guards stand about.", L);
        // ---- peaceable
        q(WAR, false, S, "Some want the watch doubled. Do you?",
            "No. Fewer swords, fewer quarrels.", L, "Only if the roads turn dangerous.", T, "Yes. Peace is kept by the strong.", S);
        q(WAR, false, S, "{rival} wants to talk terms over {subject}. Will you?",
            "Gladly, and I'll bring cake.", H, "Yes, with the map and a witness.", T, "Talk is what they do before they take it.", S);
        q(WAR, false, F, "Coin for spears, or coin for ploughs?",
            "Ploughs. Spears don't feed anyone.", F, "Mostly ploughs, a few spears.", S, "Spears. Ploughs get stolen.", S);
        q(WAR, false, W, "A neighbour's at war. Should we take a side?",
            "No side. We stay out and sell them bread.", W, "Only to broker the peace.", T, "The side that wins, and early.", S);
        q(WAR, false, P, "Should the children learn to fight?",
            "Learn to swim, learn to read. Not to fight.", P, "A little, to keep them safe.", S, "Every one of them.", S);
        q(WAR, false, H, "The watch wants new crossbows. Do they get them?",
            "They get new boots. Crossbows can wait.", H, "One or two, for the gate.", S, "A crossbow each.", S);
        // ---- mercantile
        q(TRADE, true, W, "Should we put a toll on outside goods?",
            "No. Every toll is a caravan turned away.", W, "A small one, for the road's upkeep.", T, "Yes. Protect our own makers.", F);
        q(TRADE, true, W, "The square's too small for the stalls we've got. Your answer?",
            "Widen it, and a second market day.", W, "Use the green on busy days.", L, "A smaller market is a calmer town.", T);
        q(TRADE, true, W, "{rival}'s merchants undercut ours. What do we do?",
            "Undercut them back and win on quality.", W, "Talk to their guild.", T, "Close the road to their carts.", S);
        q(TRADE, true, P, "Would you borrow to build a trading hall?",
            "Yes. It pays for itself in a season.", W, "Only if the treasury can stand it.", T, "Debt is a chain. No.", F);
        q(TRADE, true, W, "What should the treasury hold?",
            "As little as it can. Coin should be working.", W, "Enough for a bad winter.", F, "As much as it can. You never know.", T);
        q(TRADE, true, W, "The caravans want a warehouse here. Yes or no?",
            "Yes, and a road worth the name to it.", W, "If they pay rent for it.", T, "We've no need of other folk's goods.", F);
        // ---- self-sufficient
        q(TRADE, false, F, "Should we buy grain in when the harvest's thin?",
            "No. Plant wider and store more.", F, "A little, and only from friends.", T, "Yes. That's what markets are for.", W);
        q(TRADE, false, F, "Would you pay the farmers more?",
            "Yes. They're why we eat.", F, "When the harvest's in.", T, "Pay the traders; they bring the coin.", W);
        q(TRADE, false, F, "How full should the larder be at midwinter?",
            "Full to the rafters, and a second store besides.", F, "Enough to last till spring.", T, "Half. The rest we can buy.", W);
        q(TRADE, false, H, "Outside timber's cheaper than ours. Do we buy it?",
            "No. Our own woods, our own hands.", H, "Only for the big works.", P, "Of course. Cheap is cheap.", W);
        q(TRADE, false, H, "A merchant offers to buy the whole wool clip. Sell?",
            "We keep what we need first, then we talk.", H, "Half, and keep half.", T, "Sell the lot while the price is good.", W);
        q(TRADE, false, F, "Should every household keep a garden?",
            "Every one. Beans by every door.", F, "Those that want one.", L, "Why grow what we can buy?", W);
        // ---- devout
        q(FAITH, true, T, "The chapel roof leaks. Who pays?",
            "The treasury. It's the town's chapel.", T, "A collection, and the treasury tops it up.", H, "Whoever prays in it.", W);
        q(FAITH, true, T, "Should the tavern shut at nightfall?",
            "Yes, and stay shut on the day of rest.", T, "Shut at a decent hour.", H, "Folk can choose their own bedtimes.", L);
        q(FAITH, true, T, "What's the day of rest for?",
            "Rest, prayer and family. Not trade.", T, "Rest, mostly. Whatever folk like.", L, "Catching up on work, if we're honest.", W);
        q(FAITH, true, T, "Would you fund the chapel from the treasury?",
            "Every week, without fail.", T, "On the feast days.", L, "The chapel can pass the plate.", W);
        q(FAITH, true, T, "Some say the town's lost its morals. Has it?",
            "A little. I'd start with the chapel.", T, "No more than anywhere.", H, "Morals are a private matter.", L);
        q(FAITH, true, T, "Should the {t} sit in the front pew?",
            "Every week, and be seen there.", T, "On the feast days.", L, "The {t} has work to do.", P);
        // ---- worldly
        q(FAITH, false, L, "Should the tavern stay open late?",
            "As late as folk are thirsty.", L, "Till midnight.", H, "Shut it at dusk; folk need their sleep.", T);
        q(FAITH, false, L, "How many festivals a year?",
            "One a season, and a few for luck.", L, "The usual ones.", T, "The holy days and no more.", T);
        q(FAITH, false, W, "The chaplain wants a stipend from the treasury. Yes?",
            "No. Let them pass the plate.", W, "A small one.", T, "Yes, and a new bell besides.", T);
        q(FAITH, false, L, "Should we build a theatre?",
            "Yes. With a bar at the back.", L, "When the houses are done.", H, "We have a chapel. That's entertainment.", T);
        q(FAITH, false, L, "Dice at the tavern: allowed?",
            "Allowed, and I'll play.", L, "Small stakes only.", T, "Banned. It ruins families.", H);
        q(FAITH, false, L, "The day of rest: kept strictly?",
            "Loosely. A day off is a day off.", L, "Kept, but nobody's checking.", T, "Strictly, as it ought to be.", T);
        // ---- learned
        q(LEARN, true, P, "Should the town pay for books for the library?",
            "Every month, and a reading room.", P, "When the treasury has a good week.", W, "Folk can buy their own books.", F);
        q(LEARN, true, P, "How long should the children stay at school?",
            "Longer. Till they can argue properly.", P, "The usual age.", T, "Out at twelve and into a trade.", W);
        q(LEARN, true, P, "Would you pay a scholar to study the next age?",
            "Yes. Ideas are cheaper than mistakes.", P, "If they also teach.", H, "Pay a miner instead.", F);
        q(LEARN, true, P, "The school or the smithy, first?",
            "The school. The smithy needs clever hands.", P, "Both, slowly.", T, "The smithy. You can't eat a lesson.", F);
        q(LEARN, true, P, "{rival} reached the next age first. Why?",
            "They read more. We'll fix that.", P, "Luck, mostly.", L, "They dug more. Picks, not pens.", F);
        q(LEARN, true, P, "Should the hall keep a map room and a library?",
            "Both, and open late.", P, "A small one of each.", T, "We know where we are.", T);
        // ---- practical
        q(LEARN, false, W, "The mine wants more picks. Do they get them?",
            "Picks, carts and a pay rise.", W, "If the school can spare the coin.", T, "Books first.", P);
        q(LEARN, false, W, "Should the children go to a trade early?",
            "At twelve, beside a good hand.", W, "When they're ready.", H, "Keep them at school longer.", P);
        q(LEARN, false, S, "Coin for the library or the forge?",
            "The forge. Books don't shoe horses.", S, "A little of both.", T, "The library.", P);
        q(LEARN, false, W, "What makes a good {t}?",
            "Calluses.", W, "Common sense.", T, "A good education.", P);
        q(LEARN, false, W, "The smiths want better pay. Fair?",
            "Fair. Pay the hands that make things.", W, "A little, if the forge is busy.", T, "Pay the teacher first.", P);
        q(LEARN, false, H, "A scholar wants a grant to study the stars. Yes?",
            "No. The stars can wait; the roof can't.", H, "A small one.", L, "Yes, and a telescope.", P);
        // ---- open
        q(DOORS, true, H, "A family's camped at the edge of town. Take them in?",
            "Yes. Tonight, with blankets.", H, "If they'll work.", W, "Send them on to the next town.", S);
        q(DOORS, true, H, "Should the borders be open to newcomers?",
            "Open, and a welcome at the gate.", H, "Open to those who'll work.", W, "Closed. We know who's here.", S);
        q(DOORS, true, L, "Would you build an inn for travellers?",
            "Yes, with a good fire.", L, "When the houses are done.", H, "Travellers can keep travelling.", S);
        q(DOORS, true, L, "Strangers in the square: welcome, or watched?",
            "Welcome. They're tomorrow's neighbours.", L, "Welcome, and watched a bit.", S, "Watched.", S);
        q(DOORS, true, H, "Some say we're growing too fast. Are we?",
            "There's room for all.", H, "A bit. Houses first.", H, "Yes. Slow it down.", T);
        q(DOORS, true, H, "Should newcomers have a vote?",
            "From their first day.", H, "After a season.", T, "After they've proved themselves. Years.", T);
        // ---- closed
        q(DOORS, false, S, "Should the gate be shut at sunset?",
            "Shut and barred, and a guard on it.", S, "Shut, but answered.", T, "Left open. We're not a fortress.", L);
        q(DOORS, false, H, "Who gets a house here?",
            "Our own first, then we'll see.", H, "Whoever pays for it.", W, "Anyone who wants one.", H);
        q(DOORS, false, S, "Strangers have been asking questions at the tavern. Worried?",
            "Yes. The watch should ask them some back.", S, "A little.", T, "No. Folk are curious.", L);
        q(DOORS, false, S, "Should the borders close to newcomers?",
            "Close them. We're full.", S, "Slow them down.", T, "Never.", H);
        q(DOORS, false, S, "A merchant from {rival} wants to settle here. Yes?",
            "No. Let them trade and go home.", S, "If someone vouches for them.", T, "Yes. Coin's coin.", W);
        q(DOORS, false, S, "Should we build a wall round the town?",
            "Yes, one gate and a good lock.", S, "Round the stores, at least.", F, "Walls make enemies.", L);
        // ---- traditional
        q(WAYS, true, T, "Should the old feast days be kept?",
            "Every one, the old way.", T, "The ones folk still enjoy.", L, "Let them go. New ones will come.", P);
        q(WAYS, true, T, "The tithe's been one in ten forever. Change it?",
            "No. Leave it.", T, "Only if the treasury needs it.", W, "Everything can change.", P);
        q(WAYS, true, T, "Someone wants the old well pulled down for a fountain. Do they get it?",
            "Over my dead body.", T, "Keep the well; put the fountain elsewhere.", H, "Fountain. The well's had its day.", P);
        q(WAYS, true, T, "How fast should the town change?",
            "Slowly. If at all.", T, "As fast as it needs to.", H, "As fast as we can manage.", P);
        q(WAYS, true, T, "The young want new trades. Should we let them?",
            "Learn the old ones first.", T, "Some of them.", W, "Yes. Who knows what'll pay?", P);
        q(WAYS, true, T, "Would you change the town's laws much?",
            "Barely. They've served us.", T, "Here and there.", H, "Plenty. They're dusty.", P);
        // ---- progressive
        q(WAYS, false, P, "How do we reach the next age?",
            "Deeper mines, hotter furnaces, now.", P, "Step by step.", T, "When we're ready. No rush.", T);
        q(WAYS, false, P, "Should we try a trade nobody here knows?",
            "Yes. Somebody has to be first.", P, "If someone will teach it.", H, "Stick to what we know.", T);
        q(WAYS, false, P, "The old customs: keep, or let go?",
            "Let most of them go.", P, "Keep the good ones.", L, "Keep them all.", T);
        q(WAYS, false, H, "Would you pull down old houses for new?",
            "Yes. Better houses, and more of them.", H, "The worst ones.", H, "Never. They're our history.", T);
        q(WAYS, false, P, "{rival} has a redstone engineer. Should we?",
            "Two.", P, "One, when we can.", W, "We managed without.", T);
        q(WAYS, false, P, "What's the town's biggest problem?",
            "Standing still.", P, "The weather.", L, "Changing too fast.", T);
        // ---- egalitarian
        q(RANK, true, H, "Should every trade be paid the same?",
            "As near as makes no odds.", H, "Close, with something for skill.", W, "No. Skill should be paid.", W);
        q(RANK, true, H, "The {t} wants a bigger hall. Yes?",
            "No. The {t} can use the one we've got.", H, "A modest one.", T, "Yes. A town needs a proper seat.", T);
        q(RANK, true, H, "Some sleep on floors while others have spare rooms. Your answer?",
            "Beds for everyone before anyone gets a second.", H, "Build more houses.", H, "Earn the room.", W);
        q(RANK, true, H, "Should the town's decisions be put to everyone?",
            "Everything that matters.", H, "The big ones.", T, "Leaders lead.", T);
        q(RANK, true, H, "The poor box is empty. What then?",
            "The treasury fills it.", H, "Ask the well-off to give.", T, "Folk should work for what they eat.", W);
        q(RANK, true, F, "Would you pay yourself more than a farmer?",
            "No more than a farmer.", F, "A little.", W, "The {t}'s worth more. Obviously.", W);
        // ---- hierarchical
        q(RANK, false, W, "Should the masters of each trade be paid more?",
            "Yes. Skill earns its keep.", W, "A little.", T, "Everyone the same.", H);
        q(RANK, false, T, "Who should decide for the town?",
            "The {t}, with the council's advice.", T, "The council.", T, "Everyone, at the board.", H);
        q(RANK, false, T, "Should we build a proper hall?",
            "Yes, with steps up to it.", T, "A plain one.", H, "The square does fine.", L);
        q(RANK, false, T, "Should only householders vote?",
            "Those with a stake in the town.", T, "Citizens.", T, "Everyone.", H);
        q(RANK, false, S, "Who should the watch answer to?",
            "The {t}, and nobody else.", S, "The council.", T, "The town.", H);
        q(RANK, false, S, "Some say the town's gone soft. Has it?",
            "It wants a firm hand.", S, "A bit.", T, "Soft is fine.", L);
    }

    /** The questions of an end of an axis. */
    public static List<CampaignTrail.Question> pool(Ethos.Axis a, boolean plus) {
        return (plus ? PLUS : MINUS).getOrDefault(a, List.of());
    }

    /** The ends a town leans to, strongest first: each as {axis ordinal, 1 for the positive end}, NAMED (25) and over. */
    public static List<int[]> leanings(@Nullable UUID village) {
        List<int[]> out = new ArrayList<>();
        for (Ethos.Axis a : Ethos.Axis.values()) {
            int l = TownMind.lean(village, a);
            if (Math.abs(l) >= Ethos.NAMED) out.add(new int[]{ a.ordinal(), l >= 0 ? 1 : 0, Math.abs(l) });
        }
        out.sort((x, y) -> Integer.compare(y[2], x[2]));
        return out;
    }

    /**
     * The debate's three questions for this town: the ends it leans to most (two from one leaning hard, half a hundred and
     * more), with the town's names put in; the rest from the questions of what it needs most ({@code classic}, already in
     * order of need). A town of no strong mind gets the classic three.
     */
    public static List<CampaignTrail.Question> debate(UUID village, List<CampaignTrail.Question> classic, RandomSource r) {
        List<CampaignTrail.Question> out = new ArrayList<>();
        List<int[]> ends = leanings(village);
        String[] names = TownMind.rivalAndSubject(village);
        String title = Government.title(village);
        for (int i = 0; i < ends.size() && out.size() < 2; i++) {
            int[] e = ends.get(i);
            List<CampaignTrail.Question> pool = new ArrayList<>(pool(Ethos.Axis.values()[e[0]], e[1] == 1));
            if (pool.isEmpty()) continue;
            int take = i == 0 && (e[2] >= 50 || ends.size() == 1) ? 2 : 1;
            for (int k = 0; k < take && !pool.isEmpty() && out.size() < 2; k++) {
                out.add(named(pool.remove(r.nextInt(pool.size())), names[0], names[1], title));
            }
        }
        for (CampaignTrail.Question c : classic) {
            if (out.size() >= 3) break;
            out.add(c);
        }
        return out;
    }

    /** A question with the town's rival, the thing in dispute and the leader's title put in. */
    static CampaignTrail.Question named(CampaignTrail.Question q, String rival, String subject, String title) {
        String[] a = new String[q.answers().length];
        for (int i = 0; i < a.length; i++) a[i] = MindLines.fill(q.answers()[i], "", title, "", "", "", rival, subject);
        return new CampaignTrail.Question(q.about(), MindLines.fill(q.ask(), "", title, "", "", "", rival, subject), a, q.stands(), q.axis(), q.lean());
    }

    /** How many questions the end has (the tests hold every end to six). */
    public static int size(Ethos.Axis a, boolean plus) {
        return pool(a, plus).size();
    }
}
