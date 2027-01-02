package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.entity.AssistantEntity.StationTask;
import com.jrpetty.mcassistant.entity.InterviewBook.Cand;
import com.jrpetty.mcassistant.entity.InterviewBook.Interview;
import com.jrpetty.mcassistant.entity.InterviewBook.Ref;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * [interviews] What is said across the table, and what it is worth: each candidate's turn written out of who it really
 * is, and the parts of its score its turn earns.
 *
 * <p><b>A turn.</b> The chair calls it; it sits, greets the panel in its own manner (shy, cheerful, grumpy, proud) and
 * hands over its letter, which the chair reads; the post's master asks how long it has been at the trade (its real
 * level, what it has done in its life at it, how long it has worked); what its best work is (a piece with its maker's
 * mark, the knacks it chose, its fondest day); for a smith or a tailor the piece itself held up and looked over, a cook's
 * taste out of its own pack, a guard's tally of hostiles; a question the post really meets ("Raiders at the east gate at
 * night"); why it wants the post (what it cares for, what it hopes for, why it applied); a proud folk's boast, which the
 * master checks against the record; a record before the court, asked about, owned up to or not; and the word of a
 * friend, a partner, an old master or a rival in the town, or a player's.
 *
 * <p><b>Its score.</b> The paper (the post's own weighing) is the core. The turn adds, each part in the same points:
 * nerves (the shy, the low, the young, the first time; less with a letter written), preparation (the letter, and how
 * neat), the answers (a good one from a skilled hand, a stumbling one from a nervous or unready one), the evidence (the
 * piece's grade, the taste, the tally), the references (eight at most either way), honesty about a record, a boast seen
 * through or borne out, and not coming at all. Twelve either way at most, all told (Cand.interview).
 */
final class InterviewScript {

    private InterviewScript() {}

    /** What is done with a line, before it is said. */
    enum Act {
        NONE,
        /** The candidate walks over and sits across the table. */
        CALL,
        /** The letter goes from the candidate's hand to the chair's. */
        LETTER,
        /** The chair reads it (and holds it while it does). */
        READ,
        /** A piece of its work held up; then looked over. */
        SHOW,
        /** A taste out of its pack, eaten by the one who speaks. */
        TASTE,
        /** A referee walks over to speak; and goes back. */
        REF_COME, REF_GO,
        /** The candidate back to the bench. */
        BACK,
        /** The panel's faces: a nod, a frown, a raised eyebrow. */
        NOD, FROWN, BROW,
        /** The hand shaken. */
        SHAKE
    }

    /**
     * One line: who says it ("chair", "master", "council", "cand", or "folk:" and an id), the words, and what is done
     * first. A line with no words is only the act.
     */
    record Line(String who, String text, Act act, @Nullable String arg) {
        static Line of(String who, String text) { return new Line(who, text, Act.NONE, null); }
        static Line of(String who, String text, Act act) { return new Line(who, text, act, null); }
    }

    // ------------------------------------------------------------------ nothing said twice

    /**
     * [said488] One of these that nobody has said yet this morning (three candidates in a row gave the same reason word for word, and two partners the
     * same reference); any of them once all have been. What is picked counts as said.
     */
    static String fresh(Interview iv, RandomSource r, String... may) {
        List<String> left = new ArrayList<>();
        for (String m : may) if (!iv.used.contains(m)) left.add(m);
        String s = left.isEmpty() ? may[r.nextInt(may.length)] : left.get(r.nextInt(left.size()));
        iv.used.add(s);
        return s;
    }

    /** [said488] A trade as one does it: smelting, where the trade's own word is the place ("I've not long been at smeltery"). */
    static String doing(StationTask t) {
        return switch (t) {
            case NONE -> "odd jobs";
            case MINE -> "mining";
            case FARM -> "farming";
            case WOOD -> "felling";
            case SMITH -> "smithing";
            case TAILOR -> "tailoring";
            case COOK -> "cooking";
            case GUARD -> "guard duty";
            case FISH -> "fishing";
            case BREW -> "brewing";
            case ENCHANT -> "enchanting";
            case SHOP -> "shopkeeping";
            case STORE -> "storekeeping";
            case HAUL -> "carrying";
            case SMELT -> "smelting";
            case RANCH -> "ranching";
            case BEEKEEP -> "beekeeping";
            case SCOUT -> "scouting";
            case HUNT -> "hunting";
            case BANK -> "banking";
            case CAVE -> "caving";
            case FERRY -> "boat work";
            case FLETCHER -> "fletching";
            case GOLEMS -> "golem keeping";
            case CARTOGRAPHER -> "map-making";
            case EMERALD -> "emerald trading";
            case DIVER -> "diving";
            case NETHER -> "Nether running";
            case REDSTONE -> "redstone work";
            case HEAL -> "nursing";
            default -> t.label;
        };
    }

    // ------------------------------------------------------------------ a candidate's turn

    /**
     * The turn of one candidate across the table, written out of the folk itself (loaded), and its score's parts set
     * on the candidate as the turn earns them. {@code f} null: it could not come, and its letter is read out instead.
     */
    static List<Line> turn(ServerLevel level, Interview iv, Cand c, @Nullable VillageFolkEntity f, boolean first) {
        List<Line> out = new ArrayList<>();
        RandomSource r = level.getRandom();
        UUID town = iv.village;
        InterviewPosts.Post post = InterviewPosts.Post.of(iv.post);
        StationTask t = post == null ? null : post.tradeFor(town);
        String name = c.name;
        String asker = iv.master != null ? "master" : iv.councillor != null ? "council" : "chair";
        String second = iv.councillor != null ? "council" : "chair";
        c.nerves = c.prep = c.answers = c.evidence = c.refs = c.honesty = c.boast = c.away = 0;
        if (f == null) {
            // Could not come: the letter read out, and the paper alone (less for not coming).
            c.away = -4;
            out.add(Line.of("chair", c.name + (c.outside ? " of " + c.homeName : "") + " could not be with us. "
                + (c.letter ? "Its letter, then." : "No letter came either.")));
            if (c.letter) {
                c.prep = 1;
                out.add(Line.of("chair", "\"" + c.letterWords + "\"", Act.READ));
                out.add(Line.of(asker, c.level >= 10 ? "Good years at it, on paper. A pity it isn't here." : "Thin, on paper. And not here.", c.level >= 10 ? Act.NOD : Act.FROWN));
            }
            return out;
        }
        Social.Life life = f.life();
        boolean shy = life.has(Social.Trait.SHY), grumpy = life.has(Social.Trait.GRUMPY), cheerful = life.has(Social.Trait.CHEERFUL);
        boolean proud = Interviews.proud(f);
        int mood = f.persona().mood();
        boolean before = InterviewBook.of().after.containsKey(f.getUUID());
        // Nerves: the shy, the low, the young, and the first time; a letter written takes the edge off.
        int nerves = (shy ? 3 : 0) + (mood < 40 ? 2 : 0) + (f.ageYears() < 22 ? 1 : 0) + (before ? 0 : 1) - (cheerful ? 1 : 0)
            - (life.has(Social.Trait.HARDWORKING) ? 1 : 0);
        c.prep = c.letter ? (life.has(Social.Trait.HARDWORKING) || life.has(Social.Trait.CURIOUS) ? 3 : 2) : -2;
        c.nerves = -Math.max(0, Math.min(6, nerves - (c.letter ? 1 : 0)));
        boolean nervous = c.nerves <= -3;

        // Called in.
        out.add(new Line("chair", first ? FolkTalk.pick(r, "First, " + name + ". Come and sit down.", name + (c.outside ? " of " + c.homeName : "")
                + ", you're first. Take the chair across.")
            : FolkTalk.pick(r, "Next: " + name + ". Come through.", name + ", would you come and sit down?", "Thank you. " + name + ", please."),
            Act.CALL, null));
        // The greeting, in its own manner, and the letter.
        VillageFolkEntity chair = iv.chair == null ? null : Civics.find(level, iv.chair);
        String chairFirst = iv.chairName.contains(" ") ? iv.chairName.substring(iv.chairName.lastIndexOf(' ') + 1) : iv.chairName;
        String hello;
        if (!c.letter) {
            String why = (c.noLetter.isEmpty() ? "there was no paper to be had" : c.noLetter) + (c.outside && !c.noLetter.startsWith("I ") ? " in " + c.homeName : "");
            hello = fresh(iv, r, "Good morning. I've no letter, I'm afraid: %w.", "Morning. No letter, sorry: %w.", "Good morning. You'll be wanting a letter. Well: %w.", "I'd have written, but %w. Good morning.",
                "Good morning. Before you ask for the letter: %w.", "Good morning, all. I come without a letter: %w.").replace("%w", why);
        } else if (shy) {
            hello = fresh(iv, r, "Oh — good morning. Here's my letter… I wrote it out twice.", "G-good morning. My letter. Sorry, my hands are cold.", "Good morning. I'll… here. It's all in the letter.",
                "Morning. Do I sit? I'll sit. My letter.", "Hello. I practised this bit. My letter of application.", "Good morning. Sorry. Here's my letter. Sorry.");
        } else if (grumpy) {
            hello = fresh(iv, r, "Morning. My letter. Shall we get on with it?", "Here. My letter. I've a day's work waiting.", "Morning. It's all written down, if you'd read it.", "My letter. It's short. So am I, this early.",
                "I'm here. That's the letter.", "Morning. That bench of yours is cold. My letter.");
        } else if (proud) {
            hello = fresh(iv, r, "Good morning. You'll find my letter makes the case well enough.", "Good morning. My letter. You may want to keep it.", "Morning, all. I expect you've heard of me. My letter.",
                "My letter. I left out the half of it, for room.", "Good morning. I'll save you some time: read that first.", "Good morning. You'll want to read that one twice.");
        } else if (cheerful) {
            hello = fresh(iv, r, "Good morning, all! Lovely day for it. Here's my letter!", "Morning! Here we are, then. My letter, " + chairFirst + "!", "Hello, hello! Is that chair for me? Here's my letter!",
                "Good morning! I've been looking forward to this all week. My letter!", "Morning, everybody! I brought my letter and my best shirt.", "Here I am! And here's my letter. I had help with the spelling.");
        } else if (chair != null && chair.life().affinity(f.getUUID()) >= Social.FRIEND) {
            hello = fresh(iv, r, "Hello, " + chairFirst + ". Strange, being across a table from you. My letter.", "Morning, " + chairFirst + ". I'll not ask how the family is. My letter.",
                "Good morning, " + chairFirst + ". Be as hard on me as on the rest. My letter.", chairFirst + ". You know most of this already, but here's my letter.",
                "Hello, " + chairFirst + ". I feel I should call you something grander. My letter.", "Morning, " + chairFirst + ". Same as ever, only with a letter.");
        } else if (life.has(Social.Trait.SOCIABLE)) {
            hello = fresh(iv, r, "Hello, hello! We've met, I think — at the feast? My letter.", "Good morning, all of you. I know most of these faces. My letter.", "Morning! I've been talking to everyone on that bench. My letter.",
                "Good morning. I'd shake hands all round, if the table weren't so wide. My letter.", "Hello! You look as if you've been at this a while. My letter.", "Good morning. It's nice to sit down with people. My letter.");
        } else {
            hello = fresh(iv, r, "Good morning. My letter of application.", "Good morning. I've brought my letter.", "Morning. Thank you for seeing me. My letter.", "Good morning. It's all in here. My letter.",
                "Good morning. Here's my letter. I hope you can read it.", "Good morning to you all. My letter.");
        }
        out.add(Line.of("cand", hello, c.letter ? Act.LETTER : Act.NONE));
        if (!c.letter) {
            // Heard all the same: the panel notes it, and the want of it tells in its preparation (c.prep).
            out.add(Line.of("chair", fresh(iv, r, "No letter. Well — we'll hear you all the same.", "Then tell us yourself what it would have said.",
                "No letter. You've a voice, I take it?", "Less for me to read, then. Go on.", "Noted. Sit down; we'll manage.",
                "Nobody ever did the job with a letter. Begin."), Act.BROW));
        }
        if (c.letter) {
            String neat = c.prep >= 3 ? fresh(iv, r, "A neat hand.", "Well set out.", "Not a word crossed out.", "I can read every word. That's rarer than you'd think.",
                    "Somebody took their time over this.", "Straight lines, too.")
                : fresh(iv, r, "A bit blotted, but it's all here.", "Short and to the point.", "I've read longer. I've read worse.", "Is that gravy?",
                    "It says what it needs to.", "The ink ran. The sense didn't.");
            out.add(Line.of("chair", "\"" + clip(c.letterWords, 90) + "\" " + neat, Act.READ));
        }

        // How long at it: the post's own trade, or (a teacher, a steward) what it knows.
        StationTask own = f.stationTask();
        StationTask at = t != null && f.tradeLevel(t) > 0 ? t : own;
        StationTask asked = t != null ? t : own;
        int lv = at == StationTask.NONE ? 0 : f.tradeLevel(at);
        out.add(Line.of(asker, experienceQ(post, asked)));
        String exp = experienceA(iv, post, f, t, at, lv, nervous);
        out.add(Line.of("cand", exp.trim()));
        int heldLv = t != null ? f.tradeLevel(t) : lv;
        c.answers += heldLv >= 15 ? 2 : heldLv >= 8 ? 1 : heldLv < 3 ? -1 : 0;
        Act face = heldLv >= 10 ? Act.NOD : heldLv < 3 ? Act.BROW : Act.NONE;
        String nod = face == Act.NOD ? FolkTalk.pick(r, "Good. ", "Good years. ", "That's a fair record. ")
            : face == Act.BROW ? FolkTalk.pick(r, "Hm. ", "I see. ") : "";

        // Its best: a piece of its work with its mark, its knacks, its fondest day; and the evidence.
        Piece piece = (at == StationTask.SMITH || at == StationTask.TAILOR || own == StationTask.SMITH || own == StationTask.TAILOR
                || t == StationTask.SMITH || t == StationTask.TAILOR)
            ? piece(level, iv, f) : null;
        ItemStack taste = at == StationTask.COOK || own == StationTask.COOK ? taste(f) : ItemStack.EMPTY;
        int kills = f.deedCount(AssistantEntity.Deed.MOBS_KILLED);
        // [said488] One who has never done it is not asked for the best day it had at it.
        out.add(Line.of(second, nod + (t != null && heldLv == 0 ? fresh(iv, r, "What are you good at, then?", "What would you say for yourself?", "What would you bring to it?",
                "Make your case, then. Briefly.", "Then tell us something you do well.", "What ought we to know about you?")
            : fresh(iv, r, "What's the best thing you've done at it?", "Tell us about your best day's work.", "What would you show us, if you could?",
                "Which day of it would you have again?", "What are you proudest of?", "What have you done that somebody else couldn't?")), face));
        if (piece != null) {
            Craftsmanship.Grade g = Craftsmanship.gradeOf(piece.stack);
            out.add(new Line("cand", "This — " + article(piece.stack) + ". I made it. My mark's on it.", Act.SHOW, null));
            String verdict = switch (g == null ? Craftsmanship.Grade.PLAIN : g) {
                case MASTER -> "A master's work. Look at the temper on that edge.";
                case FINE -> "Fine work. Even and true, all through.";
                case GOOD -> "Good, sound work. I'd sell that.";
                case PLAIN -> "Plain, but sound. It'll do the job.";
                case ROUGH -> "Hm. An apprentice's work, this. Rough at the joins.";
            };
            int worth = switch (g == null ? Craftsmanship.Grade.PLAIN : g) {
                case MASTER -> 6;
                case FINE -> 4;
                case GOOD -> 2;
                case PLAIN -> 0;
                case ROUGH -> -2;
            };
            c.evidence += worth;
            c.evidenceWords = article(piece.stack) + ", " + (g == null ? "sound work" : g.words);
            out.add(Line.of(asker, verdict, worth > 0 ? Act.NOD : worth < 0 ? Act.FROWN : Act.NONE));
        } else if (!taste.isEmpty()) {
            boolean cooked = cooked(taste);
            String food = taste.getHoverName().getString().toLowerCase(Locale.ROOT);
            out.add(new Line("cand", "Here — try this. " + capital(FolkTalk.article(food)) + ", out of my own pack.", Act.NONE, null));
            out.add(new Line(asker, cooked ? FolkTalk.pick(r, "Mm! Now that's " + FolkTalk.article(food) + " worth getting up for.",
                    "Oh, that's good. Very good. Who taught you that?") : "It's… raw, " + name + ". You do know that?", Act.TASTE, null));
            c.evidence += cooked ? 3 : -1;
            c.evidenceWords = "a taste of " + food + (cooked ? ", well made" : ", raw");
        } else if ((at == StationTask.GUARD || own == StationTask.GUARD || at == StationTask.HUNT || iv.post.equals("constable")) && kills > 0) {
            out.add(Line.of("cand", "The watch's tally has me at " + (kills <= 12 ? JobMarket.words(kills) : Integer.toString(kills)) + (kills == 1 ? " monster" : " monsters") + ". I can show you the notches."));
            out.add(Line.of(asker, kills >= 30 ? "The tally speaks for itself." : kills >= 10 ? "A fair count." : "Not many yet.",
                kills >= 10 ? Act.NOD : Act.BROW));
            c.evidence += Math.min(5, kills / 6);
            c.evidenceWords = kills + " monsters on the watch's tally";
        } else {
            out.add(Line.of("cand", t != null && heldLv == 0 ? strength(iv, f, own, r) : best(iv, f, r)));
        }

        // A question the post really meets.
        String[] sc = scenario(level, iv, post, asked, f);
        int q = heldLv / 5 + fit(post, asked, life) + (c.letter ? 1 : 0) + (nervous ? -2 : 0)
            + (f == null ? 0 : Quirks.inInterview(f, asked));                 // [perks] a quirk that suits the trade asked about
        boolean good = q >= 3, fair = q >= 1;
        out.add(Line.of("chair", sc[0]));
        String does = good ? sc[1] : fair ? sc[2] : sc[3];
        // [said488] The one before said as much: it says so, and says it anyway.
        if (!iv.used.add(does)) does = fresh(iv, r, "You'll have heard this already this morning.", "I doubt I'm the first to say it.", "The same as the last one, I expect.", "There's only one answer to that, isn't there?",
            "I'd like to tell you something cleverer.", "I thought about this on the bench.") + " " + does;
        out.add(Line.of("cand", (nervous && !good ? FolkTalk.pick(r, "Um. ", "Er — ", "Well… ") : "") + does));
        c.answers += good ? 3 : fair ? 0 : -2;
        Act said = good ? Act.NOD : fair ? Act.NONE : Act.FROWN;
        String heard = good ? FolkTalk.pick(r, "Sensible. ", "Just so. ", "Good answer. ") : fair ? "" : FolkTalk.pick(r, "Hm. ", "I see. ");

        // Why it wants it.
        out.add(Line.of(second, heard + fresh(iv, r, "Why do you want it?", "And why this post, " + name + "?", "What makes you want it?", "Why you, and why now?",
            "What is it about this post?", "And what brings you to us, " + name + "?"), said));
        out.add(Line.of("cand", why(level, iv, c, f)));

        // A proud folk's boast, checked against the record.
        if (proud) {
            String noun = asked == StationTask.NONE ? "hand" : JobMarket.noun(asked);
            // [said488] One who has never been at it boasts of what it will be ("Never at the ferry, I'll own", and then "nobody in this town knows the ferry like I do").
            boolean never = asked != StationTask.NONE && f.tradeLevel(asked) == 0;
            out.add(Line.of("cand", never ? fresh(iv, r, "Give me a month, and there'll be no better " + noun + " in three towns.", "I've never been second best at anything I put my hand to.",
                    "You won't see a quicker learner this side of the river.", "I'd be the best you ever had. I generally am.",
                    "Whoever has it now ought to be worried.", "I don't need years at it. I need a morning.")
                : fresh(iv, r, "And I'll say it plainly: there's no better " + noun + " in three towns.", "There's nobody in this town who knows " + doing(asked) + " like I do.",
                    "You could look further. You'd only come back to me.", "I'm the best you'll see today. I've looked at the bench.",
                    "Ask who the good " + noun + " is, and folk point at me.", "I taught myself, and I had a very good teacher.")));
            VillageFolkEntity better = bestAt(town, asked, f);
            int bestLv = better == null ? -1 : better.tradeLevel(asked);
            if (never) {
                c.boast = -3;
                out.add(Line.of(asker, fresh(iv, r, "That's a large claim for somebody who's never done it, " + name + ".", "We'd want to see you do it once, " + name + ", before the best.",
                    "Start with the worst in three towns, and work up.", "I wrote that down. I may read it back to you.", "Everybody is, until the first day.",
                    "Hm. The last one who told us that lasted a week."), Act.FROWN));
            } else if (heldLv >= 15 && heldLv >= bestLv) {
                c.boast = 2;
                out.add(Line.of(asker, "That's no idle boast. " + fresh(iv, r, "I can't name anybody better.", "I've seen the work.", "Nobody here comes near it.",
                    "I'd have said it myself, if you'd waited.", "It's a pity you know it.", "I've looked for a better one."), Act.NOD));
            } else {
                c.boast = -5;
                // [said488] The better one is sometimes the very one who says it ("Clough could show you a thing or two", said Clough), and sometimes the next to be seen.
                UUID says = iv.master != null ? iv.master : iv.councillor != null ? iv.councillor : iv.chair;
                boolean mine = better != null && better.getUUID().equals(says);
                out.add(Line.of(asker, "I've seen your work, " + name + ". " + fresh(iv, r, "It's coming along.", "It's honest work. It isn't that.", "It's fair. I'll say no more than fair.",
                    "It holds together, mostly.", "I've seen worse. I've seen better before breakfast.", "You'll get there. You're not there.")
                    + (better == null || bestLv <= heldLv ? "" : " " + (mine
                        ? fresh(iv, r, "I'm better at it myself, and I don't mention it.", "I could show you a thing or two.", "You'd have to get past me, to begin with.",
                            "I'd give you a year before you catch me.", "I've forgotten more of it than that.", "And I'm sitting in front of you.")
                        : better.displayNameCap() + fresh(iv, r, " is better, and never mentions it.", " could show you a thing or two.", " has you beaten, to begin with.",
                            " does it with one hand, and whistles.", " might want a word about that.", " would laugh, and then do it properly."))), Act.FROWN));
            }
        }

        // The record, if it has one before the court.
        int convictions = Crime.convictions(f.getUUID());
        if (convictions > 0) {
            CompoundTag rec = Crime.folk(f.getUUID());
            String what = rec.getString("lastCrime").isEmpty() ? "an offence" : rec.getString("lastCrime");
            long when = rec.getLong("lastConvicted");
            out.add(Line.of(iv.councillor != null ? "council" : "chair", "Your record says you were found guilty of " + what
                + (when > 0 ? " on day " + (when + 1) : "") + ". Tell us about that.", Act.BROW));
            boolean owns = Mischief.honesty(f) >= 50 || Crime.reformed(f.getUUID());
            if (owns) {
                c.honesty = 2;
                out.add(Line.of("cand", FolkTalk.pick(r, "I did it. I paid it back, every coin, and I've not done it since.",
                    "It was me. I'm not proud of it. I'm not that folk any more.")));
                out.add(Line.of("chair", "Thank you for being straight with us.", Act.NOD));
            } else {
                c.honesty = -6;
                out.add(Line.of("cand", FolkTalk.pick(r, "That was all a misunderstanding. I never did a thing.", "I'd rather not go into it.")));
                out.add(Line.of(iv.councillor != null ? "council" : "chair", "The court didn't think it a misunderstanding.", Act.FROWN));
            }
        }

        // A word for it (or against): from the town, and from players.
        int words = 0;
        for (Ref ref : c.words) {
            if (ref.player) {
                out.add(Line.of("chair", ref.byName + " has put in a word for " + name + ": " + ref.line, Act.NOD));
                c.refs += ref.weight;
                continue;
            }
            if (words >= 2) continue;
            words++;
            out.add(new Line("folk:" + ref.by, "", Act.REF_COME, null));
            out.add(Line.of("folk:" + ref.by, ref.line));
            out.add(new Line("chair", ref.weight < 0 ? "Noted, " + ref.byName + "." : "Thank you, " + ref.byName + ".", Act.REF_GO,
                ref.weight < 0 ? "frown" : "nod"));
            c.refs += ref.weight;
        }
        c.refs = Math.max(-8, Math.min(8, c.refs));

        // Done: back to the bench.
        out.add(new Line("chair", FolkTalk.pick(r, "Thank you, " + name + ". If you'd wait with the others.",
            "That's all for now, " + name + ". Thank you.", "Thank you. We'll call you back."), Act.BACK, null));
        if (shy && r.nextBoolean()) out.add(Line.of("cand", "Thank you. Sorry. Thank you."));
        return out;
    }

    // ------------------------------------------------------------------ the questions

    /** How long at it, by the post's trade. */
    static String experienceQ(@Nullable InterviewPosts.Post post, StationTask t) {
        if (post != null) {
            switch (post.kind()) {
                case TEACHER -> { return "What do you know that's worth teaching a child?"; }
                case LIBRARIAN -> { return "What do you read, and how much?"; }
                case STEWARD -> { return "What do you know of the town's business?"; }
                case AUCTIONEER -> { return "Have you ever sold to a crowd?"; }
                default -> { }
            }
        }
        return switch (t) {
            case MINE -> "How long have you worked the mines?";
            case FARM -> "How long have you been in the fields?";
            case WOOD -> "How long have you swung an axe?";
            case SMITH -> "How long have you worked the forge?";
            case TAILOR -> "How long have you been at the loom?";
            case COOK -> "How long have you kept a kitchen?";
            case GUARD -> "How long have you stood the watch?";
            case FISH -> "How long have you fished?";
            case BREW -> "How long have you been brewing?";
            case ENCHANT -> "How long at the enchanting table?";
            case SHOP -> "How long have you kept a counter?";
            case STORE -> "How long have you kept a town's stores?";
            case HAUL -> "How long have you carried for a town?";
            case SMELT -> "How long have you tended a furnace?";
            case RANCH -> "How long have you kept beasts?";
            case BEEKEEP -> "How long have you kept bees?";
            case SCOUT -> "How long have you been scouting?";
            case HUNT -> "How long have you hunted?";
            case BANK -> "How long have you kept accounts?";
            case CAVE -> "How long have you been going underground?";
            case FERRY -> "How long have you handled a boat?";
            case FLETCHER -> "How long have you been fletching?";
            case GOLEMS -> "How long have you kept the golems?";
            case CARTOGRAPHER -> "How long have you been drawing maps?";      // [cartographer]
            case EMERALD -> "How long have you traded with the villagers?";   // [emerald]
            case DIVER -> "How long have you been diving, and how long can you hold your breath?";   // [diver]
            case NETHER -> "How long have you carried a blade, and have you ever been through a portal?";   // [nether]
            case REDSTONE -> "How long have you worked with redstone, and can you tell an observer from a comparator?";   // [redstone]
            case HEAL -> "How long have you nursed the sick, and what do you give for a cold, and for a wound?";   // [roles-a]
            case NONE -> "What have you done, till now?";
            // A trade come in since: asked in its own words.
            default -> "How long have you been at " + t.label + "?";
        };
    }

    /**
     * Its answer to how long it has been at it: its years and level at the post's trade and what it has done in its life
     * at it; never at it (its own trade, then); or, for a teacher, a librarian, a steward, what it knows that fits.
     */
    static String experienceA(Interview iv, @Nullable InterviewPosts.Post post, VillageFolkEntity f, @Nullable StationTask t, StationTask at, int lv,
                              boolean nervous) {
        Persona me = f.persona();
        String served = f.daysServed() > 0 ? " I've been at work here these " + JobMarket.words(Math.min(f.daysServed(), 99)) + " days." : "";
        if (post != null && post.kind() == InterviewPosts.Kind.TEACHER) {
            int kids = f.life().children();
            return (at == StationTask.NONE ? "Not a trade to speak of" : capital(at.label) + (lv < 5 ? ", and not long at that" : ", and I'm " + hand(lv) + " at it")) + (me.rolled() && me.hobby() == Persona.Hobby.READING ? ", and every book I can lay hands on." : ".")
                + (kids > 0 ? " And I've raised " + JobMarket.words(Math.min(kids, 12)) + (kids == 1 ? " child" : " children") + " of my own." : "");
        }
        if (post != null && post.kind() == InterviewPosts.Kind.LIBRARIAN) {
            if (me.rolled() && me.hobby() == Persona.Hobby.READING) return "Every evening, by the lamp. It's what I do for fun.";
            if (me.rolled() && me.quirk().equals("keeps a diary")) return "Less than I'd like. But I keep a diary, every night.";
            return "Not as much as I should. I'd read more, with the books to hand.";
        }
        if (post != null && post.kind() == InterviewPosts.Kind.STEWARD) {
            return "Who's short of what, who's quarrelled with whom, and what the leader promised." + served;
        }
        if (post != null && post.kind() == InterviewPosts.Kind.AUCTIONEER) {
            return f.stationTask() == StationTask.SHOP ? "Every day, over the counter. A crowd's only more customers." : "Never to a crowd. But I can shout.";
        }
        if (t != null && f.tradeLevel(t) == 0) {
            String post1 = doing(t), mine = doing(at);
            if (at == StationTask.NONE) return fresh(iv, f.getRandom(), "Never, I'll own. But I'm willing, and I learn quickly.", "I haven't. I'd like to start.", "Not a day of it. Everybody starts somewhere.",
                "Never. I'd do as I was told till I knew better.", "I've watched it done. I know that isn't the same.", "No years at all. Plenty to come, I hope.");
            return lv < 5 ? fresh(iv, f.getRandom(), "I've never done any " + post1 + ", I'll own. I've not long been at " + mine + " either, but I learn quickly.",
                    "I haven't. I'm new at " + mine + " as it is, so I've nothing to unlearn.", "I haven't, yet. And I'm no old hand at " + mine + ". I'd sooner tell you now.",
                    "Never. I was only just getting the way of " + mine + ".", "No. I'd be a beginner twice over. I don't mind that.", "Not a day. But I turned up early, and I'd go on doing that.")
                : fresh(iv, f.getRandom(), "I've never done any " + post1 + ", I'll own. But I'm " + hand(lv) + " at " + mine + ", and I learn quickly.",
                    "I haven't. I'm " + hand(lv) + " at " + mine + ", and that was new once.", "Not a day of it. Ask me about " + mine + ", though.",
                    "Never. But I learned " + mine + " from nothing, and I'm " + hand(lv) + " at it now.", "No. I've given " + mine + " my best, and I fancy a change.",
                    "I'd be new to it. I'm " + hand(lv) + " at " + mine + ", so I know what new feels like.");
        }
        String deeds = deeds(f, at);
        RandomSource r = f.getRandom();
        if (lv >= 15) return fresh(iv, r, "Long enough that they send me the awkward jobs. ", "So long I do it in my sleep. ", "Longer than most here. ", "I've stopped counting. ",
            "Since before some of this town was up. ", "Long enough to have opinions. ") + deeds + served;
        if (lv >= 5) return fresh(iv, r, "Long enough to be " + hand(lv) + " at it. ", "A good while now. ", "Long enough to know what not to do. ", "Long enough that I've stopped asking where things are. ",
            "A fair stretch. ", "Long enough to have made the usual mistakes. ") + deeds;
        return nervous ? fresh(iv, r, "Not… not long. But I learn quickly, I do.", "Well. Not very. Hardly at all, really.", "Oh. Um. A little while?", "I… not as long as the others, I don't think.",
                "Since… not long. Sorry.", "Not long. Is that all right?")
            : fresh(iv, r, "Not long, I'll own. But I learn quickly.", "Not long. Everybody's new once.", "Long enough to know I like it.", "Not long. Ask me again next year.",
                "I'm new to it. I'd rather say so than have you find out.", "Long enough to know how much I don't know.");
    }

    /** [bench91] How good at a trade, as folk say it (they said "level 7 at guard duty" across the table). */
    static String hand(int lv) {
        return lv >= 35 ? "as good as they come" : lv >= 20 ? "a very good hand" : lv >= 10 ? "a good hand" : "a fair hand";
    }

    /** [bench91] What a knack comes to, in its own words (it read out the card: "I took Unflappable — it takes things as they come"). */
    static String claim(FolkSkills.Knack k) {
        return switch (k) {
            case STEADY_HANDS -> "I've steady hands";
            case KEEN_EYE -> "I see the seam others walk past";
            case GREEN_THUMB -> "things grow for me";
            case CAREFUL_HARVEST -> "I don't leave seed lying in the field";
            case CLEAN_CUT -> "I fell a tree where I mean it to fall";
            case DRILLED -> "I know my drill";
            case SHARP_EYES -> "I spot trouble before it spots us";
            case PRACTISED_HAND -> "I'm quick at a bench";
            case FIRE_TENDER -> "I never waste a lump of coal";
            case STRONG_BACK -> "I can carry more than I look";
            case TIDY_SHELVES -> "I can find anything I've put away";
            case PATIENT -> "I can wait all day for a bite";
            case GENTLE_HAND -> "animals settle for me";
            case FRIENDLY_FACE -> "people come back to my counter";
            case BRIGHT_SPIRIT -> "I keep everyone's spirits up";
            case EARLY_RISER -> "I'm up before the bell";
            case GOOD_COMPANY -> "I get on with everybody";
            case UNFLAPPABLE -> "nothing much rattles me";
            case QUIET_FOCUS -> "leave me in peace and I'll get it done";
            case QUICK_STUDY -> "you only have to show me once";
            case GRIM_RESOLVE -> "I work hardest on a bad day";
            case THRIFTY -> "I make a coin last";
            case HAGGLER -> "I know what I'm worth";
            case NEST_EGG -> "I've always put something by";
            case PATHFINDER -> "I've never been lost, only late";
            case SURVEYORS_EYE -> "I look a hill further than most";
            case SHARP_LEDGER -> "my sums come out right";
            case TUNNEL_RAT -> "I'm happier under a hill than on it";
            case STRONG_OAR -> "I pull a strong oar";
            case DEEP_LUNGS -> "I can hold my breath longer than you'd like to watch";
            case FIREPROOF -> "I don't burn easily";
            case PIGLIN_FRIEND -> "the piglins know my face";
            case BLAZE_HUNTER -> "I've brought home more blaze rods than burns";
            case TRUE_SHOT -> "I hit what I aim at";
            case FEATHERLIGHT -> "I travel light and never run out of arrows";
            case IRON_WHISPERER -> "the golems like me";
            case TINKERER -> "if it's broken, I can't leave it alone";
            case CIRCUIT_SENSE -> "I've a feel for redstone";
            case SILVER_TONGUE -> "I can talk a price up";
            case SHOWMAN -> "I can hold a crowd";
            case BEDSIDE_MANNER -> "people feel better for seeing me";
            case VETERAN -> "I've stood more nights on that wall than I've slept";
            default -> "I know my trade from end to end";
        };
    }

    /** What it has done in its life at the trade, in a sentence. */
    static String deeds(VillageFolkEntity f, StationTask t) {
        AssistantEntity.Deed d = switch (t) {
            case MINE, CAVE -> AssistantEntity.Deed.ORE_FOUND;
            case FARM -> AssistantEntity.Deed.CROPS_HARVESTED;
            case WOOD -> AssistantEntity.Deed.TREES_FELLED;
            case FISH -> AssistantEntity.Deed.FISH_CAUGHT;
            case GUARD, HUNT -> AssistantEntity.Deed.MOBS_KILLED;
            case HAUL -> AssistantEntity.Deed.LOADS_HAULED;
            case SMELT -> AssistantEntity.Deed.ITEMS_SMELTED;
            case RANCH -> AssistantEntity.Deed.ANIMALS_BRED;
            case STORE -> AssistantEntity.Deed.CHESTS_SORTED;
            default -> AssistantEntity.Deed.THINGS_MADE;
        };
        int n = f.deedCount(d);
        if (n <= 0) return "";
        String what = switch (d) {
            case ORE_FOUND -> n == 1 ? "vein of ore dug out" : "veins of ore dug out";
            case CROPS_HARVESTED -> "harvests brought in";
            case TREES_FELLED -> n == 1 ? "tree felled" : "trees felled";
            case FISH_CAUGHT -> "fish landed";
            case MOBS_KILLED -> n == 1 ? "monster" : "monsters";
            case LOADS_HAULED -> n == 1 ? "load carried" : "loads carried";
            case ITEMS_SMELTED -> "things through the furnace";
            case ANIMALS_BRED -> "beasts bred";
            case CHESTS_SORTED -> "chests set straight";
            default -> n == 1 ? "thing made" : "things made";
        };
        return capital(n <= 12 ? JobMarket.words(n) : Integer.toString(n)) + " " + what + ", all told.";
    }

    /** A question the post really meets, with a good answer, a middling one and a stumbling one: {question, good, fair, poor}. */
    static String[] scenario(ServerLevel level, Interview iv, @Nullable InterviewPosts.Post post, StationTask t, VillageFolkEntity f) {
        UUID town = iv.village;
        int mouths = Villages.headcount(town);
        boolean walled = Villages.hasBuilt(town, "fortify");
        String gate = walled ? "the " + FolkTalk.pick(level.getRandom(), "east", "north", "west", "south") + " gate" : "the edge of the fields";
        if (post != null) {
            switch (post.kind()) {
                case TEACHER -> {
                    int kids = 0;
                    for (AssistantEntity a : Villages.folkOf(town)) if (a.isBaby()) kids++;
                    return new String[]{ "A child won't learn their letters. What then?" + (kids > 0 ? " We've " + JobMarket.words(kids) + " of them." : ""),
                        f.life().has(Social.Trait.CURIOUS) ? "Find out what they do want to know — the forge, the bees — and teach them their letters through that."
                            : "Patience. Sit with them after the others go, and let them read what they like. They all come to it in the end.",
                        "Keep at it, I suppose. Every day, a little more.",
                        f.life().has(Social.Trait.GRUMPY) ? "They'll learn, or they'll stand in the corner till they do." : "I… don't know. Tell the parents?" };
                }
                case LIBRARIAN -> {
                    return new String[]{ "A book comes back torn, and the borrower swears it was like that. What do you do?",
                        "Look in the ledger — I note every book's state when it goes out. Then a fair word, and the mending shared.",
                        "Mend it, and keep a closer eye on that one.", "Shout at them? No — I don't know." };
                }
                case STEWARD -> {
                    return new String[]{ "The leader's away and the stores are down to their last loaves. What do you do?",
                        "Food first: hands to the fields and the river, the feast put off, and word sent to the leader by nightfall.",
                        "Wait for the leader, and ration what's left.", "Hope it comes back soon." };
                }
                case BANKER -> {
                    return new String[]{ "A family can't meet its mortgage this month. What do you do?",
                        "A month's grace, and the rest spread over the next three. A family on the street pays nobody.",
                        "Give it a week, and then the rules are the rules.", "Take the house, I suppose?" };
                }
                case AUCTIONEER -> {
                    return new String[]{ "Two bidders, one lot, and both say they called first. What then?",
                        "Put it up again from their last price, there and then. Fair to both, and the town does better.",
                        "Give it to whoever I heard first.", "I'd… let them sort it out?" };
                }
                case CAVE_LEADER, CAVE_PLACE -> {
                    return new String[]{ "Your lantern's out, a mile down, and you hear a spider. What do you do?",
                        "Torch from my pack, back to back with the team, and out along my own marks. Nobody goes off alone.",
                        "Light a torch and run for it.", "Scream, most likely." };
                }
                case MASTER -> {
                    return new String[]{ "An apprentice ruins a week's work. What do you say to them?",
                        "Show them where it went wrong, then let them do it again while I watch. I ruined plenty, once.",
                        "Tell them to be more careful.", "Send them home, I expect." };
                }
                default -> { }
            }
        }
        return switch (t) {
            case GUARD -> new String[]{ "Raiders at " + gate + " at night. What do you do?",
                "Ring the bell first. Bows to the wall, the gate barred, and nobody goes out after them in the dark.",
                "Get to the gate and hold it as long as I can.", "Run at them? Or — shout for help, I suppose." };
            case SMITH -> {
                int iron = Market.stock(level, town, s -> s.is(Items.IRON_INGOT));
                yield new String[]{ (iron < 4 ? "The stores are down to " + (iron == 0 ? "no iron at all" : JobMarket.words(iron) + " iron") + " as we sit here"
                        : "Say the stores run out of iron") + ", and the watch wants blades. What then?",
                    "Blades first. I'd melt down the broken tools in the stores and send to the mine for ore — the rest can wait.",
                    "Tell the mine we need iron, and make what I can.", "Tell the watch to wait, I suppose." };
            }
            case MINE -> new String[]{ "There's a creeper in the gallery and the ladder's down. What do you do?",
                "Back out quiet, wall the gallery off, and send up for a guard with a bow.", "Get out as fast as I can.", "Hit it? Quickly?" };
            case FARM -> new String[]{ "No rain for a week, and the wheat's wilting. What then?",
                "Water from the well by the bucket, the youngest rows first, and a channel cut from the stream.", "Water what I can.",
                "Hope for rain." };
            case WOOD -> new String[]{ "The town wants timber for three houses and the near wood's thin. What do you do?",
                "Fell the far wood, plant two saplings for every tree, and leave the near wood a season.", "Fell what's there and plant after.",
                "Cut the near wood down, I suppose." };
            case COOK -> new String[]{ capital(JobMarket.words(Math.min(mouths, 99))) + " mouths and the larder's down to bread and carrots. What's for supper?",
                "Carrot soup, bread on the side, and a word with the fishers at dawn for tomorrow.", "Bread and carrots, and plenty of both.",
                "Bread. Just bread." };
            case TAILOR -> new String[]{ "The watch wants ten tabards by the feast and you've wool for six. What then?",
                "Six now, and to the rancher for the shearing — the other four the day after. I'd tell the watch so today.",
                "Make six and say sorry.", "Make ten small ones?" };
            case FISH -> new String[]{ "You're out on the water and the sky turns black. What do you do?",
                "Nets in, and home before the first drop. No catch is worth a boat.", "Fish a bit longer, then go in.", "Keep fishing, I'd think." };
            case SHOP, STORE -> new String[]{ "A customer swears you short-changed them. What do you do?",
                "Count it out again in front of them, and if I'm wrong, a coin back and an apology.", "Count it again.", "Tell them they're wrong." };
            case FERRY -> new String[]{ "A storm's coming up and there's a passenger waiting on the far bank. What then?",
                "Tie up and wait it out, and shout across that I'm coming after. Nobody crosses in a storm, not even for a coin.",
                "Go quickly before it breaks.", "Go anyway. A coin's a coin." };
            case BREW -> new String[]{ "The healer wants six potions by morning and you've glass for three. What then?",
                "Three now, the smelter told tonight for sand into glass, and the rest at first light.", "Make three.", "Water them down?" };
            case ENCHANT -> new String[]{ "The watch wants its blades enchanted and you've lapis for one. Whose first?",
                "The one who walks the wall at night. Then I'd ask the mine for lapis.", "Whoever asks first.", "My own, I suppose." };
            case HAUL -> new String[]{ "Two calls for a load at once, the forge and the fields. Which first?",
                "The forge: a smith idle wastes the most. Then the fields, and I'd tell them so.", "Whichever's nearer.", "Neither, till I've had my dinner." };
            case CAVE -> new String[]{ "Your lantern's out, a mile down, and you hear a spider. What do you do?",
                "Torch from my pack, back to back with the team, and out along my own marks.", "Light a torch and run.", "Scream, most likely." };
            case FLETCHER -> new String[]{ "The watch wants a hundred arrows by the full moon and you've feathers for forty. What then?",
                "Forty now, the rancher asked for the chickens' moult, and a word to the watch so it practises with the old ones.",
                "Make forty and ask round for feathers.", "Make them without feathers?" };
            case GOLEMS -> new String[]{ "The golem's cracked after a raid and the stores have two ingots. What do you do?",
                "Both ingots into it now, and the smelter told the golem comes before the watch's new helmets till it's mended.",
                "Mend what I can with the two.", "Leave it. Golems mend themselves, don't they?" };
            // [cartographer] The map room's first rule (its trade book): never sell a map of land the town hasn't seen.
            case CARTOGRAPHER -> new String[]{ "A traveller offers good coin for a map to a monument, and the scouts have never been out to sea. What then?",
                "Tell it straight: not yet. The scouts out that way first, and the map drawn when they're home. A map that lies gets folk drowned.",
                "Draw what I can of the coast, and say the rest is guesswork.", "Draw a monument somewhere likely. Coin's coin." };
            case EMERALD -> new String[]{ "You reach the villagers' village and there are pillagers about the bell. What do you do?",   // [emerald]
                "Turn straight round with the goods and tell the town. The villagers' fight isn't ours, and the trade will keep.",
                "Wait at the edge till they've gone.", "Sell quick and run?" };
            // [diver] The diver's first rule (its trade book): up for air before you need it, not when you do.
            case DIVER -> new String[]{ "You're on the bed with the last of the kelp to cut, and your chest is starting to burn. What then?",
                "Straight up, to open water and not under the jetty. The kelp's still there when I've my breath back.",
                "Cut the last one quickly, then up.", "Keep going. I can hold it a bit longer." };
            // [nether] The runners' first rule (School's lines): gold on before you go through, and never strike a piglin.
            case NETHER -> new String[]{ "On the far side a piglin's watching you hard, and your gold charm's come off in the scramble. What then?",
                "Charm back on before anything else, back to the others, and never a hand raised to it: strike one and they all come.",
                "Back away slowly and hope it loses interest.", "Draw my sword before it does." };
            // [redstone] The engineer's first rule (its trade book): never let an observer watch where a piston's head comes.
            case REDSTONE -> new String[]{ "The cane farm's pistons won't stop: out, in, out, in, with no cane grown. What's wrong?",
                "An observer's watching the place a piston's head comes into: it sees the head and fires it again. Move the observer.",
                "Pull the redstone up and lay it again.", "Leave it. It'll stop when it's tired." };
            // [roles-a] The healer's first rule (Health.tend): the wound first, and the potion to it; the honey to a cold.
            case HEAL -> new String[]{ "Two come in at once: one with a cold, one cut badly on the watch. The stores have one healing potion. What then?",
                "The cut first: bind it, and the potion to it. Honey for the cold, or tea, and see to it next.",
                "The cold first: it came in first.", "Give them half the potion each." };
            default -> new String[]{ "What would you do first, in the post?",
                "Learn how it's done here first — ask who did it before me — and then do it better.", "Get to work.", "I'm not sure, to be honest." };
        };
    }

    /** How its nature suits the post's question: the patient for a child, the steady for the watch. */
    static int fit(@Nullable InterviewPosts.Post post, StationTask t, Social.Life life) {
        int s = 0;
        boolean teacher = post != null && post.kind() == InterviewPosts.Kind.TEACHER;
        if (teacher && (life.has(Social.Trait.EASYGOING) || life.has(Social.Trait.CURIOUS))) s += 2;
        if (teacher && life.has(Social.Trait.GRUMPY)) s -= 2;
        if ((t == StationTask.GUARD || post != null && post.kind() == InterviewPosts.Kind.CONSTABLE) && life.has(Social.Trait.HARDWORKING)) s += 1;
        if (post != null && post.meetsFolk() && life.has(Social.Trait.SOCIABLE)) s += 1;
        if (post != null && post.meetsFolk() && life.has(Social.Trait.SHY)) s -= 1;
        if (life.has(Social.Trait.CURIOUS) && !teacher) s += 1;
        return s;
    }

    /** Why it wants the post: why it applied (from another town), what it cares about, what it hopes for. */
    static String why(ServerLevel level, Interview iv, Cand c, VillageFolkEntity f) {
        StringBuilder sb = new StringBuilder();
        if (c.outside) {
            String kin = JobSeekers.kinIn(f, iv.village);
            if (kin != null) sb.append("My family's here — ").append(kin.replace(", their ", ", my ")).append(". I'd like to be near them.");
            else if (c.good.contains("pay") || c.good.contains("wages")) sb.append("Honestly? The pay's better than at home.");
        }
        Values.Value top = Values.top(f);
        RandomSource r = f.getRandom();
        String cares = switch (top) {
            case FOOD -> fresh(iv, r, "A town's only as good as its larder, and I can help fill it.", "I've been hungry. I don't want anybody here to be.", "Fed folk do everything better. I'd like a hand in that.",
                "Put simply, I want full plates on every table.", "I lie awake over the larder. I may as well be paid for it.", "Nobody remembers a hungry winter fondly.");
            case HOMES -> fresh(iv, r, "I want every family here to have a roof over it.", "There are folk here still waiting on a front door. I'd like to help with that.", "A town's its houses. The rest is streets.",
                "I know what it is to sleep with no wall at my back.", "Every post here ends in somebody's roof, if you follow it far enough.", "I'd like to walk home past lit windows and know I'd helped.");
            case PROGRESS -> fresh(iv, r, "I want to see this town reach its next age, and I can help it get there.", "This town's going somewhere. I'd like to be pushing.", "I don't care for things staying as they are.",
                "We could be twice the town we are. I'd like to help.", "I've ideas. Some of them are even good.", "In ten years nobody will know this place. I want to have done some of that.");
            case SAFETY -> fresh(iv, r, "I want the streets safe at night. That matters more than anything.", "I sleep better when things are looked after. I'd look after them.", "I've seen what one careless night costs.",
                "Somebody ought to be thinking about what goes wrong. I do it anyway.", "I want everybody home by dark, and all of them.", "I'd rather be careful for a living than sorry for nothing.");
            case WEALTH -> fresh(iv, r, "Honestly? It pays well. And I'd earn every coin.", "I've a purse to fill, and I don't mind work.", "The wage. I'd sooner tell you than have you guess.",
                "I want to buy my own house with my own money.", "I like being paid for things. I'm very good at being paid for things.", "Coin. And the work's decent. But coin.");
            case LEISURE -> fresh(iv, r, "I'd enjoy it — and a happy worker's a good worker.", "It looked like the sort of work I'd whistle at.", "I'd like a post I don't count the hours of.",
                "I've done work I hated. I'd like to try the other kind.", "Honestly, it looks fun.", "Because I'd still have my evenings, and I'd be in a good mood for them.");
            case TRADITION -> fresh(iv, r, "Somebody has to keep the old ways going. I'd like it to be me.", "There's a right way to do it, and I'd hate to see it forgotten.", "It's honest work, and it was honest work before us.",
                "My people would have been proud to see me in it.", "I'd do it the way it's always been done. It was always done well.", "Some things ought to be handed on. This is one.");
            default -> fresh(iv, r, "I think I'd be good at it. And I'd like to find out.", "I read the notice twice, and then I was here.", "I want to be of some use.", "It's the only notice I've ever gone back to read.",
                "I can't say exactly. I only know I'd be sorry not to have asked.", "I'd like a reason to get up early.");
        };
        if (sb.length() > 0) sb.append(' ');
        sb.append(cares);
        Persona me = f.persona();
        if (me.rolled() && !me.ambitionMet()) {
            if (me.ambition() == Persona.Ambition.MASTER) sb.append(fresh(iv, r, " And I mean to be the best at my trade in the village.", " And I don't intend to stay a beginner at anything.",
                " And one day I want folk to ask for me by name.", " I mean to be very good at something before I'm done.", " And I'd like to be a master before my knees go.", " I want to be the one they send for."));
            else if (me.ambition() == Persona.Ambition.FRIENDS) sb.append(fresh(iv, r, " And I'd get to know everybody.", " And you meet people.", " It's the company, too, if I'm truthful.", " I'd know every face in town by spring.",
                " And I'm no good on my own all day.", " And somebody'd say good morning to me."));
            else if (me.ambition() == Persona.Ambition.FAMILY) sb.append(fresh(iv, r, " And it'd give a family a good start.", " And I've a family to think of, or I mean to.", " And it's steady, and I want children one day.",
                " I'd like to be able to tell my children what I do.", " And there'd be enough put by for a cradle.", " It's work you can raise a family on."));
        }
        return sb.toString();
    }

    /** Its best day, or its knacks, or nothing to boast of: out of its own memory and its own choices. */
    static String best(Interview iv, VillageFolkEntity f, RandomSource r) {
        List<FolkSkills.Chosen> chosen = f.knacks().chosen();
        Persona.Memory m = f.persona().fondest();
        if (!chosen.isEmpty() && (m == null || r.nextBoolean())) {
            FolkSkills.Chosen k = chosen.get(chosen.size() - 1);
            String mine = claim(k.knack());
            return fresh(iv, r, "%C. Ask anyone I've worked with.", "I'll say this for myself: %c.", "%C. It isn't luck, I worked at it.", "I'm told %c. I don't argue.",
                "Not one day in particular. But %c.", "%C. It's the one thing I'll boast of.").replace("%C", capital(mine)).replace("%c", mine);
        }
        if (m != null) return m.text().startsWith("I ")
            ? fresh(iv, r, "The day %m. I'll not forget it.", "That'd be the day %m.", "I'll tell you the truth: the day %m.", "You'll laugh. The day %m.", "The day %m. Nothing's come near it since.",
                "Ask me any evening, and I'll say the day %m.").replace("%m", m.text())
            : fresh(iv, r, "I'll never forget it: %m.", "One thing stays with me: %m.", "What comes to mind? This: %m.", "I still think of it: %m.", "I'd tell my grandchildren this one: %m.",
                "Just the one: %m.").replace("%m", m.text());
        return fresh(iv, r, "I've no great day to tell of. I just do the work, day in, day out.", "Nothing you'd put up a statue for. It all got done, though.", "I can't think of one. They were all much the same, and nobody complained.",
            "I've never had a best day. I've had a good many quiet ones.", "Nothing comes to mind. I turned up.", "You'd have to ask the others. I was working.");
    }

    /**
     * [said488] What it would bring to work it has never done: a knack of its own, its own trade, or how it is made. ("What would you bring to it?" was answered
     * with the day it married.)
     */
    static String strength(Interview iv, VillageFolkEntity f, StationTask own, RandomSource r) {
        List<FolkSkills.Chosen> chosen = f.knacks().chosen();
        if (!chosen.isEmpty() && r.nextInt(3) != 0) {
            String mine = claim(chosen.get(chosen.size() - 1).knack());
            return fresh(iv, r, "%C. Ask anyone I've worked with.", "I'll say this for myself: %c.", "%C. It isn't luck, I worked at it.", "I'm told %c. I don't argue.",
                "Well, %c. That ought to be some use.", "%C. It's the one thing I'll boast of.").replace("%C", capital(mine)).replace("%c", mine);
        }
        if (own != StationTask.NONE && f.tradeLevel(own) >= 3 && r.nextBoolean()) {
            return fresh(iv, r, "I'm sound at %d. What I've learned there won't go to waste here.", "Ask after my %d. Nobody's had cause to complain.", "My %d is good enough that they'll be sorry to lose me.",
                "I've made a decent job of %d. I'd make one of this.", "%D, mostly. And I don't stop at the first thing that goes wrong.", "You could do worse than ask how my %d goes.")
                .replace("%d", doing(own)).replace("%D", capital(doing(own)));
        }
        var life = f.life();
        if (life.has(Social.Trait.HARDWORKING) && r.nextBoolean()) return fresh(iv, r, "I work till it's done. I don't know another way of doing it.", "I'm there before the bell and I go when it's finished.",
            "I've never left a job for the morning.", "You won't have to look for me. I'll be at it.", "I don't tire easily, and I don't say so when I do.", "Hours. I'll put the hours in.");
        if (life.has(Social.Trait.SOCIABLE) && r.nextBoolean()) return fresh(iv, r, "I get on with people. You'd be surprised how much of any job is that.", "Folk tell me things. That's been useful before now.",
            "I've yet to meet the person I couldn't work beside.", "I ask when I don't know. It's quicker than pretending.", "I know everybody, and most of them still speak to me.", "I'm good company on a long day.");
        if (life.has(Social.Trait.CURIOUS) && r.nextBoolean()) return fresh(iv, r, "I want to know how things work. I don't stop till I do.", "I learn fast. I take things apart to do it, mind.",
            "I've read about it. All of it that there is.", "I ask questions. Some people count that against me.", "I notice things. Small ones, mostly.", "I've never been bored in my life.");
        return fresh(iv, r, "I turn up, I listen, and I don't need telling twice.", "I'll do the jobs nobody else wants. Somebody has to.", "I keep my head when other people don't.",
            "Not a great deal yet. But I pick things up.", "A steady pair of hands. They're not clever, but they're steady.", "I own up when I've got a thing wrong. It saves a day's looking.");
    }

    /** The best of the town's own at a trade, not this one; or null. */
    @Nullable
    static VillageFolkEntity bestAt(UUID town, StationTask t, VillageFolkEntity not) {
        if (t == StationTask.NONE) return null;
        VillageFolkEntity best = null;
        for (AssistantEntity a : Villages.folkOf(town)) {
            if (!(a instanceof VillageFolkEntity f) || f == not || f.isBaby()) continue;
            if (best == null || f.tradeLevel(t) > best.tradeLevel(t)) best = f;
        }
        return best;
    }

    // ------------------------------------------------------------------ evidence

    /** A piece of its own work, with its mark, and where it lies (its pack, a chest), to be held up and put back. */
    static final class Piece {
        final ItemStack stack;
        /** -1: its pack's slot, else a chest's. */
        final int slot;
        @Nullable final BlockPos chest;

        Piece(ItemStack stack, int slot, @Nullable BlockPos chest) {
            this.stack = stack;
            this.slot = slot;
            this.chest = chest;
        }
    }

    /** Whose mark a thing carries: the maker's name, or "". */
    static String maker(ItemStack s) {
        CustomData d = s.get(DataComponents.CUSTOM_DATA);
        if (d == null || !d.contains(Craftsmanship.MARK)) return "";
        return d.copyTag().getCompound(Craftsmanship.MARK).getString("by");
    }

    /**
     * The best piece of its own work it can lay hands on: in its pack, in its home's chest, or (one of the town's own)
     * in the town's stores, the finest first. Null if there is none.
     */
    @Nullable
    static Piece piece(ServerLevel level, Interview iv, VillageFolkEntity f) {
        String me = f.displayNameCap();
        Piece best = null;
        var pack = f.getInventoryItems();
        for (int i = 0; i < pack.size(); i++) {
            ItemStack s = pack.get(i);
            if (!s.isEmpty() && me.equals(maker(s)) && better(s, best)) best = new Piece(s, i, null);
        }
        if (me.equals(maker(f.getMainHandItem())) && better(f.getMainHandItem(), best)) best = new Piece(f.getMainHandItem(), -2, null);
        List<BlockPos> chests = new ArrayList<>();
        UUID home = f.ownerId();
        if (home != null) {
            Homes.Home h = Homes.homeOf(home, f.getUUID());
            BlockPos chest = h == null ? null : Homes.chestOf(level, home, h);
            if (chest != null) chests.add(chest);
            if (home.equals(iv.village)) chests.addAll(Villages.storeChests(level, home));
        }
        for (BlockPos p : chests) {
            if (!Arrived.at(level, p) || !(level.getBlockEntity(p) instanceof Container box)) continue;
            for (int i = 0; i < box.getContainerSize(); i++) {
                ItemStack s = box.getItem(i);
                if (!s.isEmpty() && me.equals(maker(s)) && better(s, best)) best = new Piece(s, i, p.immutable());
            }
        }
        return best;
    }

    private static boolean better(ItemStack s, @Nullable Piece than) {
        if (than == null) return true;
        Craftsmanship.Grade a = Craftsmanship.gradeOf(s), b = Craftsmanship.gradeOf(than.stack);
        return (a == null ? -1 : a.ordinal()) > (b == null ? -1 : b.ordinal());
    }

    /** Something to taste out of its own pack: a cooked dish before anything raw; empty if it carries no food. */
    static ItemStack taste(VillageFolkEntity f) {
        ItemStack best = ItemStack.EMPTY;
        for (ItemStack s : f.getInventoryItems()) {
            if (s.isEmpty() || s.get(DataComponents.FOOD) == null) continue;
            if (best.isEmpty() || cooked(s) && !cooked(best)) best = s;
        }
        return best;
    }

    /** A dish, not a thing as it came: cooked, baked, made. */
    static boolean cooked(ItemStack s) {
        String p = BuiltInRegistries.ITEM.getKey(s.getItem()).getPath();
        return p.startsWith("cooked_") || p.startsWith("baked_") || p.contains("bread") || p.contains("pie") || p.contains("stew")
            || p.contains("soup") || p.contains("cake") || p.contains("cookie") || p.equals("golden_carrot") || p.contains("honey");
    }

    // ------------------------------------------------------------------ references

    /**
     * Who in the town (loaded, not on the panel, not standing) would speak for the candidate, or against it: its
     * partner or best friend, an old hand at its trade who thinks well of it, and (if it has one) a rival.
     */
    static List<Ref> referees(ServerLevel level, Interview iv, VillageFolkEntity f, java.util.Set<UUID> not) {
        List<Ref> out = new ArrayList<>();
        UUID town = iv.village;
        String name = f.displayNameCap();
        Social.Life life = f.life();
        VillageFolkEntity friend = null, master = null, rival = null;
        int friendAff = Social.FRIEND - 1, rivalAff = Social.RIVAL + 1;
        StationTask t = f.stationTask();
        for (AssistantEntity a : Villages.folkOf(town)) {
            if (!(a instanceof VillageFolkEntity o) || o == f || o.isBaby() || not.contains(o.getUUID()) || !InterviewPosts.about(o)) continue;
            int fond = o.life().affinity(f.getUUID());
            boolean partner = f.getUUID().equals(o.life().partner());
            if ((partner || fond > friendAff) && fond >= Social.FRIEND) {
                friend = o;
                friendAff = partner ? 1000 : fond;
            }
            if (t != StationTask.NONE && o.stationTask() == t && o.tradeLevel(t) >= f.tradeLevel(t) + 5 && fond >= 10 && o.ageYears() > f.ageYears()
                    && (master == null || o.tradeLevel(t) > master.tradeLevel(t))) master = o;
            if (fond < rivalAff && fond <= Social.RIVAL) {
                rival = o;
                rivalAff = fond;
            }
        }
        RandomSource r = level.getRandom();
        if (friend != null) {
            boolean partner = f.getUUID().equals(friend.life().partner());
            Ref ref = new Ref();
            ref.by = friend.getUUID();
            ref.byName = friend.displayNameCap();
            ref.kind = partner ? "partner" : "friend";
            int known = Math.max(1, Math.min(f.daysServed(), friend.daysServed()) / 3);
            ref.line = (partner ? fresh(iv, r, "I'm biased, I know. But there's nobody in this town I'd trust more than %s.", "We share a roof, so weigh this how you like: %s never once let anybody down.",
                    "I'd say it if we'd never met: %s sees a thing through.", "I married %s. I don't know what better I can tell you.", "%s has never left a job half done at home, and I've checked.",
                    "I'd be glad of %s out from under my feet, I'll admit. But you'd not do better.")
                : fresh(iv, r, "I've worked beside %s " + JobMarket.words(Math.min(known, 12)) + (known == 1 ? " year" : " years") + "; there's none steadier.",
                    "If %s says a thing will be done, it's done. Ask anyone.", "%s lent me a hand when nobody else would. That's all I came to say.", "I'd want %s next to me, whatever it was.",
                    "You won't hear %s say it, so I will: nobody works harder.", "%s is a friend, and I'd say it if we'd fallen out.")).replace("%s", name);
            ref.weight = partner ? 2 : Math.min(4, 2 + friendAff / 30);
            out.add(ref);
        }
        if (master != null && master != friend) {
            Ref ref = new Ref();
            ref.by = master.getUUID();
            ref.byName = master.displayNameCap();
            ref.kind = "old master";
            ref.line = fresh(iv, r, "I taught %s the trade, near enough. Best pair of hands I ever had beside me.", "I've been at " + doing(t) + " longer than I'll admit, and I'll tell you: %s will pass me one day.",
                "%s listens. You've no idea how rare that is.", "I only ever had to tell %s a thing once.", "%s made the usual mistakes, and then stopped making them. That's the trick of it.",
                "If I'd to hand my work to anybody, it'd be %s.").replace("%s", name);
            ref.weight = Math.min(5, 3 + (master.tradeLevel(t) - f.tradeLevel(t)) / 10);
            out.add(ref);
        }
        if (rival != null && rival != friend && rival != master && (out.size() < 2 || r.nextBoolean())) {
            Ref ref = new Ref();
            ref.by = rival.getUUID();
            ref.byName = rival.displayNameCap();
            ref.kind = "rival";
            ref.line = fresh(iv, r, "With respect — %s talks a better job than they do.", "I'll say what nobody else will: %s can't be trusted with it.", "I've nothing against %s. I've just met them.",
                "Before you choose %s, ask who cleaned up last time.", "%s will tell you it went well. Ask somebody else.", "You'll do as you like. But I said so, about %s, and I want it remembered.").replace("%s", name);
            // The panel knows a grudge when it hears one: the bitterer, the less it counts.
            ref.weight = rivalAff <= -60 ? -2 : -4;
            out.add(ref);
        }
        return out;
    }

    // ------------------------------------------------------------------ the panel's huddle, the choice

    /** The panel in a huddle, whispering: what told for and against each, in a few short lines. */
    static List<Line> huddle(Interview iv, RandomSource r) {
        List<Line> out = new ArrayList<>();
        out.add(Line.of("chair", FolkTalk.pick(r, "Well?", "So. What did we make of them?", "Right. Quietly, now.")));
        String[] voices = { iv.master != null ? "master" : "chair", iv.councillor != null ? "council" : "chair" };
        int v = 0;
        // [said489] The one they are coming round to is not written off a minute before they choose them.
        Cand ahead = null;
        for (Cand c : iv.cands) if (!c.absent && (ahead == null || c.paper + c.interview() > ahead.paper + ahead.interview())) ahead = c;
        for (Cand c : iv.cands) {
            String who = voices[v++ % 2];
            String line;
            if (c.absent) line = c.name + " didn't come. That tells you something.";
            else if (c.boast < 0 && c.level == 0) line = fresh(iv, r, "%s will be wonderful at it, says %s.", "%s hasn't done a day of it, and is already the best at it.", "%s thinks well of %s.",
                "I liked the nerve of %s. I'm not sure I'd pay for it.", "%s would learn. Whether we'd enjoy it is another matter.", "You can't teach what %s has. I'd want to try.").replace("%s", c.name);
            else if (c.boast < 0) line = fresh(iv, r, "%s — the best in three towns, we're told. We've seen the work.", "%s's work is sound. It isn't what %s says it is.", "If %s worked as well as %s talks, we'd be done.",
                "%s was very sure. I wasn't.", "I'd take the work, and leave the talk. %s, I mean.", "%s ought to hear what the others say about it.").replace("%s", c.name);
            else if (c == ahead && c.honesty < 0) line = "I don't like " + c.name + "'s answer about the past. I like the rest.";
            else if (c.honesty < 0) line = "I can't get past " + c.name + "'s answer about the past.";
            else if (c.evidence >= 4) line = c.name + "'s work spoke for itself: " + c.evidenceWords + ".";
            else if (c.refs >= 4) line = c.name + "'s referee carried weight with me.";
            else if (c.nerves <= -3) line = fresh(iv, r, "%s was nervous, but there's a good head on those shoulders.", "%s shook like a leaf, and still got the words out.", "I don't mind nerves. %s cared.",
                "%s would be all right once the door was shut.", "%s was better by the end. They often are.", "Give %s a chair and a quiet room, and I think you'd have something.").replace("%s", c.name);
            else if (c.answers >= 3) line = fresh(iv, r, "%s answered well. Clear, sensible.", "%s has thought about it. You can tell.", "No nonsense from %s. I liked that.", "%s said what I'd have said.",
                "I'd trust %s with it tomorrow.", "%s knew what we were asking before we'd finished.").replace("%s", c.name);
            else if (c == ahead && c.answers < 0) line = fresh(iv, r, "%s stumbled, and got up again.", "%s didn't shine. Who did, today?", "The answers weren't much. The rest of %s is sound.",
                "%s knows the work better than the questions.", "I've heard better from %s than that. It's still who I'd ask.", "%s isn't a talker. We don't need a talker.").replace("%s", c.name);
            else if (c.answers < 0) line = fresh(iv, r, "%s struggled. Not ready, I'd say.", "%s hadn't thought it through.", "I wanted %s to do better than that.", "%s means well. That's as far as I'd go.",
                "%s might do, in a year.", "We lost %s at the second question.").replace("%s", c.name);
            else line = fresh(iv, r, "%s was steady enough.", "Nothing wrong with %s.", "%s would do.", "I've no complaint of %s.", "%s wouldn't let us down. I don't say more than that.", "%s was all right. I keep forgetting %s, is the trouble.").replace("%s", c.name);
            out.add(Line.of(who, line));
        }
        return out;
    }

    /** The reason, in a sentence, the choice went as it did. */
    static String reason(Interview iv, Cand w, @Nullable Cand next) {
        List<String> why = new ArrayList<>();
        // [said488] "The most years at it of them all" was said of a ferryman who had never rowed: years only where there are any, and more of them than the next has.
        if (next != null && w.paper > next.paper + 5) {
            String of = iv.cands.size() == 2 ? "the two" : "them all";
            why.add(w.level > next.level ? "the most years at it of " + of : "the best record of " + of);
        }
        if (w.evidence >= 4) why.add("the finest work we saw (" + w.evidenceWords + ")");
        if (w.answers >= 4) why.add("the best answers");
        if (w.refs >= 4) why.add("a reference we couldn't ignore");
        if (w.honesty > 0) why.add("an honest answer about the past");
        if (w.boast > 0) why.add("a boast the record bears out");
        if (why.isEmpty()) why.add(next != null && w.total - next.total <= 4 ? "a close thing, but the steadie" + (iv.cands.size() == 2 ? "r of the two" : "st of the " + JobMarket.words(iv.cands.size())) : "the best of the field, all told");
        return why.size() == 1 ? why.get(0) : String.join(", ", why.subList(0, why.size() - 1)) + " and " + why.get(why.size() - 1);
    }

    /** Why another was not chosen, kindly, and what to work at for next time. */
    static String kindly(Cand c, Cand w) {
        if (c.absent) return "we'd have liked to meet you; come next time, and we'll hear you";
        if (c.honesty < 0) return "be straight with us about the past, next time, and it'll count for you";
        if (c.boast < 0) return "let the work do the talking next time";
        if (c.level + 5 <= w.level) return "too new to it yet; another year at it and you'll walk it";
        if (c.nerves <= -3) return "nerves got the better of you; you know more than you showed us";
        if (c.evidence < 0) return "bring us better work next time";
        if (c.answers < 0) return switch (Math.floorMod(c.name.hashCode(), 6)) {
            case 0 -> "think the post through, and come again";
            case 1 -> "ask somebody who does it what a day of it is like, then come back to us";
            case 2 -> "the questions caught you out; they needn't next time";
            case 3 -> "spend a morning beside whoever gets it, and try again";
            case 4 -> "know the work a little better first, and we'll see you again";
            default -> "we'd want surer answers than those; you've time to find them";
        };
        return "it was close; keep at it, and try again";
    }

    /** [bench91] Something one says to another on the bench, and what answers it: out of a grumpy mouth, a shy one, a cheerful one, any other. */
    private record Aside(String says, String[] grumpy, String[] shy, String[] cheerful, String[] any) {}

    private static String[] of(String... lines) { return lines; }

    private static final Aside
        BEFORE = new Aside("Have you done this before, %s?", of("Twice. Didn't get it.", "Yes. Don't recommend it."), of("Once… I forgot my own name.", "No… have you?"),
            of("Never! Exciting, isn't it?", "Four times. I like the chairs."), of("Never. You?", "Once. Didn't get it.", "I did one for the bakery. They were very kind about it.")),
        LETTER = new Aside("Did you bring a letter? I wrote mine three times.", of("They can read my hands.", "It's one line. It says enough."), of("I did… then I sat on it.", "Mine's a bit damp. I was nervous."),
            of("Two pages! I drew a picture.", "I did, and my mother signed it."), of("Same. The first two had gravy on.", "Just the one. Is that bad?", "I was told to be brief, so it says 'yes'.")),
        ASK = new Aside("What do you think they'll ask?", of("Something daft.", "Whether I talk too much. You?"), of("Please don't. I'll be sick.", "Anything but 'tell us about yourself'…"),
            of("What our favourite soup is. I'm ready.", "Doesn't matter, I'll talk till they stop me!"), of("Why we want it. Have you got a reason?", "If we can start tomorrow.", "The creeper one. They always ask the creeper one.")),
        HOPE = new Aside("I hope they ask about %t.", of("I hope they ask about lunch.", "You would."), of("I hope they don't ask me anything.", "You'll do well, then…"),
            of("They will! And you'll be brilliant.", "Then I hope they do too."), of("They won't. They never ask the thing you've practised.", "If they do, leave me something to say.", "Not much good to me, but good luck.")),
        LUCK = new Aside("Good luck, %s.", of("Hm. Same.", "Keep it. You'll need it."), of("Oh… thank you. You too.", "And you. Really."),
            of("May the best one win! It might be me.", "And you! Drink after, whoever gets it?"), of("You too.", "And you. No hard feelings either way.", "Thanks. If it isn't me, I hope it's you.")),
        SHAKING = new Aside("My hands won't stop shaking.", of("Sit on them.", "Then don't pour the tea."), of("Mine neither. Look.", "Is it that obvious on me too?"),
            of("Deep breaths. In… and you've gone too far, out.", "You'll be fine! They're only people."), of("Count the bricks. It helps.", "It goes off once you sit down.", "They had to give me a cup of water last time.")),
        SLOW = new Aside("They're taking their time.", of("They're paid to.", "Let them. It's warm here."), of("Is that bad? That's bad, isn't it…", "I don't mind. They can take longer."),
            of("Means it's going well!", "More time to practise, then."), of("The last one's still explaining his boots.", "I've a pot on at home.", "It's always the first one that takes an age.")),
        BOOTS = new Aside("Hmph. Should've worn my good boots.", of("Those aren't your good boots?", "Nobody's hiring your feet."), of("I like them…", "I didn't even think of boots."),
            of("Tuck them under the bench, they'll never know!", "They've character."), of("Keep talking, they won't look down.", "I've got my brother's on. They're both left.", "You can borrow mine if you're quick."));

    /** A line between two waiting their turn on the bench. [bench91] And an answer to it: any answer was given to any line ("What do
     *  you think they'll ask?" "Once. Didn't get it."). */
    static String[] chatter(Interview iv, VillageFolkEntity a, VillageFolkEntity b, RandomSource r) {
        Aside[] may = a.life().has(Social.Trait.SHY) ? new Aside[]{ BEFORE, SHAKING, ASK, LETTER }
            : a.life().has(Social.Trait.GRUMPY) ? new Aside[]{ SLOW, BOOTS, BEFORE, ASK }
            : new Aside[]{ BEFORE, LETTER, ASK, HOPE, LUCK, SLOW };
        Aside x = may[r.nextInt(may.length)];
        for (int k = 0; k < 8 && !iv.used.add("bench/" + x.says()); k++) x = may[r.nextInt(may.length)];       // [said488] not the same again
        String[] back = b.life().has(Social.Trait.GRUMPY) ? x.grumpy() : b.life().has(Social.Trait.SHY) ? x.shy()
            : b.life().has(Social.Trait.CHEERFUL) ? x.cheerful() : x.any();
        return new String[]{ x.says().replace("%s", b.displayNameCap()).replace("%t", a.stationTask().label), back[r.nextInt(back.length)] };
    }

    // ------------------------------------------------------------------ words

    static String capital(String s) {
        return s == null || s.isEmpty() ? "" : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    static String clip(String s, int most) {
        return s.length() <= most ? s : s.substring(0, most - 1) + "…";
    }

    /** "an iron sword". */
    static String article(ItemStack s) {
        return FolkTalk.article(s.getHoverName().getString().toLowerCase(Locale.ROOT));
    }
}
