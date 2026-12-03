package com.jrpetty.mcassistant.entity;

/**
 * [careers] What gets said about a working life (Careers): the word when a post is given, the reply, the friends', the
 * grumble of one passed over, a step up put off, a step down, the sack, the move to a rival, retiring, and how a folk
 * talks about its work. {n} is a name (the one promoted, the one chosen, the rival firm), {t} the title, lower case.
 * Six or more of each, in the town's own dry voice; nobody cries and nobody makes a speech.
 */
final class CareerLines {

    private CareerLines() {}

    static String fill(String line, String name, String title) {
        String s = line.replace("{n}", name).replace("{t}", title);
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    /** The employer, giving the post. */
    static final String[] MAKE = {
        "{n}. You're {t} from today. Try not to look so surprised.",
        "{n}, the {t}'s post is yours. The pay goes up and so do the questions.",
        "I'm making you {t}, {n}. Don't make me regret it before Friday.",
        "{t}, {n}. It's been coming. Congratulations, briefly.",
        "{n}: {t}. You've earned it, and now you'll earn it again.",
        "From today, {n}, you're {t}. Same hours, more blame.",
        "{n}, you're {t}. I've told the others. They took it well. Mostly."
    };

    /** The one promoted, answering. */
    static final String[] MADE = {
        "{t}. Right. I'll need a moment to look modest.",
        "Thank you. I'll try to be the sort of {t} I used to complain about less.",
        "{t}. My mother will want it in writing.",
        "Well. That's something. I'll get back to work before anyone changes their mind.",
        "{t}. I'll do it properly. Don't expect me to be cheerful about the paperwork.",
        "Thank you. I'll keep my head down and my standards up.",
        "{t}. I had a speech. It's gone. Thank you."
    };

    /** A friend who saw it. */
    static final String[] CONGRATS = {
        "{t}! Well done, {n}. Drinks are on you, I assume.",
        "About time, {n}. They'd have been daft not to.",
        "{n}, {t}. I'll have to call you sir now. I won't, but I'll think about it.",
        "Good for you, {n}. Nobody worked harder for it. Well. Nobody I'd admit to.",
        "{t}, {n}? Deserved. Don't let it change you. Much.",
        "Congratulations, {n}. Now we'll see if you were right about how it should be done."
    };

    /** Passed over, by the record. */
    static final String[] PASSED = {
        "{n} got the {t}'s post. Good for {n}. I'm sure.",
        "{t}. Not me, then. There's always next time, they say. They always say that.",
        "{n}, {t}. Fine. I'll just carry on doing the work.",
        "Passed over. I'll take it as encouragement, since nobody's offering anything else.",
        "{n}'s the {t} now. I'll learn to say it without wincing.",
        "Not this time. I wasn't counting on it. I was counting on it a bit."
    };

    /** Passed over, by favour. */
    static final String[] FAVOUR = {
        "{n} for {t}. Interesting. It helps to be liked, I see.",
        "{t}? {n}? Who you know, not what you do. Same as ever.",
        "{n} got it. I'd have got it too, if I'd spent less time working and more time being agreeable.",
        "{t}. Of course it went to {n}. Everyone's very surprised. Nobody's surprised.",
        "I had the record. {n} had the boss's ear. The ear won.",
        "{n}, {t}. I'll remember that. I've a good memory for that sort of thing."
    };

    /** A step up put off for want of money. */
    static final String[] HELD = {
        "I'm due a step up, apparently. The till isn't.",
        "They want to promote me. They want to afford it first. Fair, I suppose.",
        "Promoted in principle. In practice, I'm waiting for the money.",
        "My step up's on hold. The books have to agree.",
        "Next week, they say. They said that last week.",
        "I've earned it. The purse hasn't. We wait."
    };

    /** Put back a rank. */
    static final String[] DEMOTED = {
        "Put back a rank. I'll survive. My pride's another matter.",
        "Down a step. Fair or not, it's done.",
        "Back where I was. I'd rather not talk about it.",
        "Demoted. Well. Plenty of room to climb again.",
        "They took the post back. I'll earn it back. Or I won't.",
        "A step down. The pay noticed before I did."
    };

    /** Dismissed for misconduct. */
    static final String[] SACKED = {
        "Dismissed. I suppose I had that coming.",
        "That's me out. I'll not pretend I'm surprised.",
        "Let go. For conduct. I'll have to find a place that hasn't heard.",
        "Sacked. Well. That's a lesson, if an expensive one.",
        "They've had enough of me. Can't say I blame them.",
        "No more work for me there. My own doing, mostly."
    };

    /** Off to a rival who gave it the title. {n} the rival, {t} the title. */
    static final String[] POACHED = {
        "{n} want me as {t}. They asked nicely. I said yes nicely.",
        "I'm off to {n}, as {t}. Somebody noticed.",
        "{n} offered {t}. My old place didn't. Simple sums.",
        "{t} at {n}, from tomorrow. No hard feelings. Some hard feelings.",
        "{n} came asking. A {t}'s post. I'd be daft to say no.",
        "Leaving for {n}. They'll call me {t}, and they'll mean it."
    };

    /** Retiring. */
    static final String[] RETIRED = {
        "That's my last day. I'll be in the square, telling people how it used to be done.",
        "Retired. I'll miss the work. I won't miss the mornings.",
        "Done. Forty years of it, near enough. Somebody else's turn.",
        "I'm retiring. Try to keep the place standing without me.",
        "That's me finished. I'll visit. Often. You've been warned.",
        "Retired. My knees are delighted."
    };

    static final String[] MOOD_UP = {
        "I was promoted. I'm trying not to mention it.", "A step up this week. It's nice to be noticed.",
        "New post, new pay. I'm quietly pleased.", "Promoted. I keep catching myself smiling at nothing.",
        "They gave me the post. I'll grumble about it in a month.", "A better title. I'll get used to it."
    };
    static final String[] MOOD_PASSED = {
        "Passed over. I'm fine. I'm absolutely fine.", "Somebody else got the post. I'm told it's not personal.",
        "Not promoted. Again. I'll get over it. Slowly.", "I wanted that post. Never mind.",
        "They chose someone else. I'm working out why.", "Overlooked. It happens. It happened to me."
    };
    static final String[] MOOD_DOWN = {
        "Put back a rank. Not my best week.", "I lost my post. I'd rather not go into it.",
        "Demoted. It stings more than I thought.", "A step down. I'll climb back.",
        "My post's gone. My pay's gone with it.", "Not a good week at work. Let's leave it there."
    };
    static final String[] MOOD_HELD = {
        "My step up's held back for money. Annoying.", "Due a promotion. Waiting on the till.",
        "They can't afford to promote me yet. Story of my life.", "On hold. Again.",
        "I've earned it. They're counting coins.", "Waiting for a rise that's been promised. Patiently. Mostly."
    };
    static final String[] MOOD_RETIRED = {
        "Retired. I don't know what to do with my mornings yet.", "No more work. It's strange. I like it.",
        "I've earned a rest. I'm taking it seriously.", "Retired. I keep waking up early for nothing.",
        "My working days are done. My opinions aren't.", "Retired, and I'm told I'm still useful. I'll be the judge."
    };

    /** "How are you getting on at work?": its rank. {t} the title. */
    static final String[] TALK_RANK = {
        "I'm {t}, for my sins.", "{t}. It's a living.", "I'm {t} these days.", "{t}, as of now.",
        "They call me {t}. Some of them mean it.", "{t}. Ask me how it's going in a week."
    };
    static final String[] TALK_READY = {
        "I'm ready for the next step. Whether they've noticed is another thing.", "I've done what it takes. Now I wait for the review.",
        "By rights I'm due. We'll see if rights come into it.", "I'm ready. I'm told readiness isn't the same as a post.",
        "Next review, if the post's there. Fingers crossed. Not literally, I've work to do.", "I've earned the next step. I'm keeping quiet about it."
    };
    static final String[] TALK_PASSED = {
        "I was passed over lately. I'm not bitter. I'm a bit bitter.", "Someone else got the post. I'm keeping an eye on the board.",
        "Passed over. There are other employers, you know.", "They chose someone else. I'm thinking about my options.",
        "Not promoted, this time. I've noted it.", "I was overlooked. I may not be overlooked elsewhere."
    };
    static final String[] TALK_TOP = {
        "I'm as high as it goes. The view's mostly paperwork.", "Top of the ladder. Nowhere to go but the square, when I retire.",
        "Nothing above me but the weather.", "I've climbed it. Now I keep it.",
        "This is the top. It's smaller than it looked from the bottom.", "No higher to go. I'm told that's an achievement."
    };
    static final String[] TALK_WAIT = {
        "The next post isn't given at a review. It's chosen. I'll wait.", "Above me's a post they pick at interview, or by seniority.",
        "There's one post higher and somebody's in it.", "The next step's not up to me, or the boss.",
        "That post comes by the town's choosing. I keep my record clean.", "One more rung, and the town decides who gets it."
    };
    static final String[] TALK_NONE = {
        "I've no trade just now. Ask me when I have.", "Work? Between it, at the moment.", "No post to speak of. Yet.",
        "I'm not on anyone's books today.", "Nothing to report. I'm looking.", "No work, no ladder. Simple."
    };
    static final String[] TALK_RETIRED = {
        "Retired. I'm advising, unpaid and uninvited.", "I'm done with work. Work's not quite done with me.",
        "Retired. I go and watch the others do it wrong.", "My working days are over.",
        "I've hung up my tools. Mostly.", "Retired. Best job I ever had."
    };
}
