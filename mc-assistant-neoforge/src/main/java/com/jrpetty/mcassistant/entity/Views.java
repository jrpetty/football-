package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.village.TalkWords;
import com.jrpetty.mcassistant.village.ViewBook;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Locale;

/**
 * [alike107] Folk have views. Each holds four strongly (OwnWays), the kind of thing people will say unasked: cats are not to be trusted, a day
 * off is the best thing the town ever made. It comes out with them to the player and wants to know what they think, and remembers who was with
 * it and who wasn't; it has them out with the others in the street, who are fonder of it after, or not; and asked about anything else in the
 * book it has something to say on that, too.
 */
public final class Views {

    private Views() {}

    /** Tests: it speaks its mind whenever it may. */
    public static volatile boolean always = false;

    /** Its view of a thing: 1 for it, -1 against; strong if it is one of its own four. */
    static int side(VillageFolkEntity f, int topic) {
        int[] w = OwnWays.of(f);
        for (int i = 0; i < OwnWays.VIEWS; i++) if (w[OwnWays.VIEW + i] / 2 == topic) return (w[OwnWays.VIEW + i] & 1) == 0 ? 1 : -1;
        return ViewBook.leans(Tongue.self(f), topic) ? 1 : -1;
    }

    static boolean strong(VillageFolkEntity f, int topic) {
        int[] w = OwnWays.of(f);
        for (int i = 0; i < OwnWays.VIEWS; i++) if (w[OwnWays.VIEW + i] / 2 == topic) return true;
        return false;
    }

    private static String says(VillageFolkEntity f, int topic) {
        ViewBook.Topic t = ViewBook.all().get(topic);
        return FolkTalk.pick(f.getRandom(), side(f, topic) > 0 ? t.yes() : t.no());
    }

    // ------------------------------------------------------------------ with the player

    /** Something it thinks, on the end of an answer, wanting to know what they think: once a day for each folk, if it likes them well enough. */
    static String offer(VillageFolkEntity f, Player p, TalkTopic topic) {
        if (!OwnWays.live() || f.isBaby() || f.ownerId() == null) return "";
        switch (topic) {
            case HOW, DOING, ABOUT, PEOPLE, VILLAGE, HOBBY, JOKE -> { }
            default -> {
                return "";
            }
        }
        Persona.Opinion op = f.persona().opinionOf(p.getUUID(), p.getName().getString());
        long day = f.level().getDayTime() / 24000L;
        RandomSource r = f.getRandom();
        TalkThread.T t = TalkThread.of(f, p);
        if (op.affinity < 0 || t.asked != null || op.lastViewDay == day || !always && r.nextInt(100) >= (f.life().has(Social.Trait.SHY) ? 12 : 30)) return "";
        int[] w = OwnWays.of(f);
        int from = r.nextInt(OwnWays.VIEWS);
        for (int i = 0; i < OwnWays.VIEWS; i++) {
            int k = w[OwnWays.VIEW + (from + i) % OwnWays.VIEWS] / 2;
            if (((op.agreed | op.differed) >> k & 1) != 0) continue;                   // it knows where they stand on that one
            op.lastViewDay = day;
            t.view = k;
            return " " + FolkTalk.pick(r, "I'll tell you what I think. ", "Do you know what I was saying the other day? ", "You'll have a view on this. ", "Settle something for me. ", "I've been meaning to ask somebody. ",
                "Not that you asked. ", "Here's a thing. ", "I said this to somebody, and they walked off. ") + says(f, k) + " " + FolkTalk.pick(r, "Don't you think?", "Am I wrong?", "What do you say?", "Well? Are you with me?", "Go on, tell me I'm wrong.",
                "You think so too, don't you?");
        }
        return "";
    }

    /** "I agree"; "Not at all"; "What do you think of cats?". Null if it was none of these. */
    @Nullable
    static String talk(VillageFolkEntity f, Player p, TalkThread.T t, String text) {
        int waiting = t.view;
        t.view = -1;
        if (!OwnWays.live() || f.isBaby()) return null;
        RandomSource r = f.getRandom();
        if (waiting >= 0) {
            int s = stand(text);
            if (s != 0) return answered(f, p, waiting, s > 0);
        }
        int topic = ViewBook.asked(text);
        if (topic < 0) return null;
        if (f.persona().affinity(p.getUUID()) >= 0) {
            t.view = topic;
            Persona.Opinion op = f.persona().opinionOf(p.getUUID(), p.getName().getString());
            if (((op.agreed | op.differed) >> topic & 1) != 0) t.view = -1;
        }
        String line = says(f, topic);
        return strong(f, topic) ? FolkTalk.pick(r, "Now you've started me. ", "I'm glad you asked. ", "Sit down for this. ", "Don't get me going. ", "I've views on that. ", "How long have you got? ") + line
            : FolkTalk.pick(r, "", "I've not thought about it much. ", "Oh, I don't know. ", "If you want one. ", "I could be talked out of it, but ", "") + line;
    }

    /** With it, 1; against, -1; neither, 0. */
    static int stand(String text) {
        String s = " " + text.toLowerCase(Locale.ROOT).replaceAll("[^a-z ]", "").replaceAll("\\s+", " ").trim() + " ";
        if (s.split(" ").length > 14) return 0;
        if (s.matches(".* (disagree|dont agree|do not agree|not at all|youre wrong|you are wrong|thats wrong|nonsense|rubbish|i dont think so|dont think so|not really|no way|not with you|not me) .*")) return -1;
        if (s.matches(".* (agree|agreed|youre right|you are right|too right|quite right|with you|me too|same here|so do i|exactly|hear hear|think so too|couldnt agree more|thats true|very true) .*")) return 1;
        return TalkWords.yesNo(text, null);
    }

    private static String answered(VillageFolkEntity f, Player p, int topic, boolean with) {
        RandomSource r = f.getRandom();
        Persona.Opinion op = f.persona().opinionOf(p.getUUID(), p.getName().getString());
        boolean first = ((op.agreed | op.differed) >> topic & 1) == 0;
        if (with) op.agreed |= 1 << topic;
        else op.differed |= 1 << topic;
        boolean grumpy = f.life().has(Social.Trait.GRUMPY), curious = f.life().has(Social.Trait.CURIOUS);
        if (first) f.persona().feelFor(p.getUUID(), p.getName().getString(), with ? 2 : curious ? 1 : grumpy ? -1 : 0);
        if (with) {
            Manner.idle(f, Manner.LAUGH, 40);
            return FolkTalk.pick(r, "There. I knew you'd some sense.", "Finally. Somebody.", "That's two of us, then. It's a movement.", "I'll tell them you said so.", "I liked you before. I like you more now.", "You see? It isn't only me.",
                "Say that louder. Over there. Where they can hear.", "Good. I was going to think less of you.");
        }
        if (curious) return FolkTalk.pick(r, "Really? Why? No, go on. I want to know.", "Now that's interesting. I'd never thought there was another side.", "Hm. I'll have to think about that. I hate that.", "You might be on to something. Don't tell anyone I said it.",
            "Nobody's ever said that to me. They just leave.", "Huh. All right. I'll look at it again.");
        if (grumpy) return FolkTalk.pick(r, "Then you're wrong, and it's nice out, and good day.", "I asked. That's my own fault.", "I'll put you down with the others.", "Hmph. You'll learn.", "Well, I'm not moving.", "I thought better of you. By a bit.");
        return FolkTalk.pick(r, "Well, we can't all be right.", "You're allowed. I looked it up.", "Fair enough. You're wrong, but fair enough.", "I'll win you round. I've time.", "We'll not fall out over it.", "Each to their own. Mine's better.",
            "Somebody had to be on the other side of it.");
    }

    /** The buttons, while it waits on what they think. */
    static void chips(TalkThread.T t, List<String[]> out) {
        if (t.view < 0) return;
        out.add(new String[]{ "I agree", "I agree with you", "Say you're with them on that" });
        out.add(new String[]{ "Not at all", "Not at all, I disagree", "Say you're not. They'll remember, but they'll live" });
    }

    /** Hello, from one who knows where they stand: "Here comes the one who likes mushrooms." Null as often as not. */
    @Nullable
    static String greeting(VillageFolkEntity f, Player p, Persona.Opinion op) {
        if (!OwnWays.live() || op.affinity < 5 || (op.agreed | op.differed) == 0 || !always && f.getRandom().nextInt(6) != 0) return null;
        RandomSource r = f.getRandom();
        int from = r.nextInt(ViewBook.all().size());
        for (int i = 0; i < ViewBook.all().size(); i++) {
            int k = (from + i) % ViewBook.all().size();
            boolean with = (op.agreed >> k & 1) != 0;
            if (!with && (op.differed >> k & 1) == 0) continue;
            String what = ViewBook.all().get(k).name(), you = Belonging.first(p);
            int theirs = with ? side(f, k) : -side(f, k);
            if (with) return FolkTalk.pick(r, "Here's " + you + ", who's right about " + what + ".", you + "! I told somebody else what we think about " + what + ". They've gone quiet.", "It's you. I've found another one who's with us on " + what + ". That's three.",
                "Hello, " + you + ". Still sound on " + what + "?", "Ah, the other sensible one. I was only just saying about " + what + ".", you + ". I thought of you. I heard somebody get " + what + " wrong.");
            return theirs > 0 ? FolkTalk.pick(r, "Here comes " + you + ", who's all for " + what + ". Nobody's perfect.", "Hello, " + you + ". I've been thinking about what you said, about " + what + ". You're still wrong.", you + ". How's " + what + "? No, don't tell me.",
                "Oh, it's the one who likes " + what + ". Come in, come in.", "Hello, " + you + ". We won't talk about " + what + ".", you + "! I've thought of another thing wrong with " + what + ".")
                : FolkTalk.pick(r, "Here's " + you + ", who's against " + what + ". Somebody has to be, I suppose.", "Hello, " + you + ". I've been thinking about what you said, about " + what + ". You're still wrong.", "Come to say something about " + what + "? No? Good. Hello, " + you + ".",
                "Oh, it's the one who can't abide " + what + ". Sit down. We'll be kind about it.", "Hello, " + you + ". We won't talk about " + what + ".", you + "! I've thought of another good thing about " + what + ".");
        }
        return null;
    }

    // ------------------------------------------------------------------ with each other

    /** One of its views had out with another in the street: agreed on, and they are the fonder of each other; or not. */
    @Nullable
    static Smalltalk.Talk chat(VillageFolkEntity a, VillageFolkEntity b) {
        if (!OwnWays.live() || a.isBaby() || b.isBaby()) return null;
        RandomSource r = a.getRandom(), q = b.getRandom();
        int k = OwnWays.of(a)[OwnWays.VIEW + r.nextInt(OwnWays.VIEWS)] / 2;
        String mine = says(a, k);
        if (side(a, k) == side(b, k)) {
            return new Smalltalk.Talk(mine, r.nextBoolean() ? says(b, k) : FolkTalk.pick(q, "That's what I say.", "You'll get no argument here.", "I was telling them that only yesterday.", "Thank you. Thank you.", "Somebody should put it on a sign.", "I've always said so. Nobody writes it down."),
                FolkTalk.pick(r, "I knew you'd see it.", "Good. That's settled.", "Come round. We'll say it some more.", "Two against the rest, then.", "It's nice to be right with somebody.", ""), 2);
        }
        return new Smalltalk.Talk(mine, r.nextInt(3) > 0 ? says(b, k) : FolkTalk.pick(q, "You're only saying that to start me off.", "No. And I'll tell you why. No, I won't. No.", "I hope nobody heard you.", "Is that what you think? With that head?", "You've said that before. It was wrong then.", "We're not doing this again."),
            FolkTalk.pick(r, "Well, I'm not changing my mind.", "We'll agree to say no more about it.", "I'll talk to somebody else, then.", "You'll come round. You'll have to walk, but you'll come round.", "I don't know why I tell you things.", "Hmph."),
            a.life().has(Social.Trait.GRUMPY) || b.life().has(Social.Trait.GRUMPY) ? -2 : strong(b, k) ? -1 : 0);
    }

    /** Tests: what it is waiting to be answered on, or -1. */
    public static int waitingForTests(VillageFolkEntity f, Player p) {
        return TalkThread.of(f, p).view;
    }
}
