package com.jrpetty.mcassistant.detective;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;

/**
 * [detective] What one witness actually took in of a culprit: only what it could have perceived, from where it stood,
 * in that light, for that long, and frightened or not. Every value held is a copy of the culprit's real one (Facts);
 * what the witness could not make out is simply not held. So a description can be partial ("a man, I think, in farmer's
 * clothes") and never wrong: night and distance make it vaguer (a coarse height, no colours, no face), not different.
 *
 * <p>Pure: no Minecraft types. Recall.perceive decides; describe() puts it in the witness's words; consistentWith()
 * is the tests' check that nothing said contradicts the truth.
 */
public final class Recall {

    /** Unknown. */
    public static final int NO = -1;

    public final UUID culprit;
    /** Recognised them: knows them by name. */
    public boolean named;
    public String name = "";
    /** 1 man, 0 woman, -1 not seen. */
    public int male = NO;
    /** Height: exact 0..4, or coarse 0..2 when {@link #heightCoarse}; -1 not seen. */
    public int height = NO;
    public boolean heightCoarse;
    public int build = NO, age = NO;
    /** Skin: exact 0..9 or coarse 0..2 when {@link #toneCoarse}. */
    public int tone = NO;
    public boolean toneCoarse;
    public int hair = NO, facial = NO, colour = NO;
    public String trade = "", outfit = "";
    public boolean outfitSeen, hood, limp;
    public String carrying = "";
    /** Which way it went, in words ("towards the east side"), or "". */
    public String fled = "";
    /** How sure the witness is of what it saw, 5..95. */
    public int certainty;
    /** It was dark. */
    public boolean dark;
    /** It was frightened (panic makes a witness surer of less). */
    public boolean panicked;

    public Recall(UUID culprit) {
        this.culprit = culprit;
    }

    /** What the witness had to see by. */
    public record Seeing(double distance, int light, double seconds, boolean facing, boolean panicked, boolean knowsThem) {}

    /**
     * What a witness takes in. {@code distance} in blocks, {@code light} 0..15 at the culprit, {@code seconds} how long it
     * had them in sight. Returns null if it saw nothing it could speak to (not looking that way, and too far).
     */
    public static Recall perceive(Facts f, Seeing s) {
        if (!s.facing() && s.distance() > 10) return null;
        double light = s.light() < 4 ? 2.2 : s.light() < 8 ? 1.5 : 1.0;
        double time = s.seconds() >= 3 ? 1.0 / 1.2 : s.seconds() < 1 ? 1.0 / 0.6 : 1.0;
        double eff = s.distance() * light * (s.panicked() ? 1.3 : 1.0) * time * (s.facing() ? 1.0 : 1.4);
        if (eff > 30) return null;
        Recall r = new Recall(f.id());
        r.dark = s.light() < 7;
        r.panicked = s.panicked();
        r.certainty = Math.max(5, Math.min(95, (int) Math.round(100 - eff * 3.2)));
        boolean face = !f.hooded() && !f.player();                  // [suspects] a player's face isn't one the town can read
        if (eff <= 22 && !f.player()) r.male = f.male() ? 1 : 0;
        if (eff <= 10) r.height = f.height();
        else if (eff <= 26) { r.height = f.heightCoarse(); r.heightCoarse = true; }
        if (eff <= 20) r.build = f.build();
        if (eff <= 16 && (s.light() >= 3 || s.distance() <= 6)) {
            r.outfitSeen = true;
            r.trade = f.trade();
            r.outfit = f.outfit();
        }
        if (s.light() >= 7 && eff <= 12 && f.colour() >= 0) r.colour = f.colour();
        if (eff <= 14 && !f.carrying().isEmpty()) r.carrying = f.carrying();
        if (eff <= 9 && s.light() >= 6 && !f.player()) r.age = f.ageBand();
        if (face && eff <= 7 && s.light() >= 8 && f.hair() >= 0) r.hair = f.hair();
        if (face && f.tone() >= 0 && s.light() >= 8) {
            if (eff <= 4) r.tone = f.tone();
            else if (eff <= 7) { r.tone = f.toneCoarse(); r.toneCoarse = true; }
        }
        if (face && eff <= 5 && s.light() >= 8) r.facial = f.facial();
        if (f.limp() && s.seconds() >= 1.5 && eff <= 20) r.limp = true;
        if (f.hooded() && eff <= 18) r.hood = true;
        if (s.knowsThem() && (face || f.player()) && eff <= 6 && s.light() >= 6 && s.seconds() >= 1) {
            r.named = true;
            r.name = f.name();
        }
        return r;
    }

    /** How many separate things it could say (for the evidence planner: a witness worth the name says two or more). */
    public int detail() {
        int n = 0;
        if (named) n += 4;
        if (male != NO) n++;
        if (height != NO) n++;
        if (build != NO) n++;
        if (outfitSeen) n += 2;
        if (colour != NO) n++;
        if (age != NO) n++;
        if (hair != NO) n++;
        if (tone != NO) n++;
        if (facial != NO) n++;
        if (limp) n++;
        if (hood) n++;
        if (!carrying.isEmpty()) n++;
        return n;
    }

    /** Nothing it holds contradicts the truth (the tests: a witness may be vague, never wrong). */
    public boolean consistentWith(Facts f) {
        if (named && !f.id().equals(culprit)) return false;
        if (male != NO && (male == 1) != f.male()) return false;
        if (height != NO && (heightCoarse ? f.heightCoarse() : f.height()) != height) return false;
        if (build != NO && f.build() != build) return false;
        if (age != NO && f.ageBand() != age) return false;
        if (tone != NO && (toneCoarse ? f.toneCoarse() : f.tone()) != tone) return false;
        if (hair != NO && f.hair() != hair) return false;
        if (facial != NO && f.facial() != facial) return false;
        if (colour != NO && f.colour() != colour) return false;
        if (outfitSeen && !f.trade().equals(trade)) return false;
        if (limp && !f.limp()) return false;
        if (hood && !f.hooded()) return false;
        if (!carrying.isEmpty() && !carrying.equals(f.carrying())) return false;
        return true;
    }

    /** Would this suspect fit what the witness saw? (Coarse values compare coarse.) */
    public boolean fits(Facts f) {
        if (named) return f.id().equals(culprit);
        if (male != NO && (male == 1) != f.male()) return false;
        if (height != NO && (heightCoarse ? f.heightCoarse() : f.height()) != height) return false;
        if (build != NO && f.build() != build) return false;
        if (age != NO && f.ageBand() != age) return false;
        if (tone != NO && (toneCoarse ? f.toneCoarse() : f.tone()) != tone) return false;
        if (hair != NO && f.hair() != hair) return false;
        if (facial != NO && f.facial() != facial) return false;
        if (colour != NO && f.colour() != colour) return false;
        if (outfitSeen && !f.trade().equals(trade)) return false;
        return true;
    }

    // ------------------------------------------------------------------ in words

    private static final String[] SURE = {"It was", "Definitely", "Plain as day, it was", "No doubt about it:", "I saw them clear:",
        "I'd swear to it:"};
    private static final String[] THINK = {"I think it was", "Fairly sure it was", "I'd say it was", "Looked like", "Pretty sure it was",
        "If I had to say,"};
    private static final String[] VAGUE = {"Couldn't swear to much. Somebody", "It was hard to tell. Somebody", "Only got a glimpse. Somebody",
        "Too far to be sure. Somebody", "It happened fast. Somebody", "I didn't see a face. Somebody"};
    private static final String[] DARK = {"It was dark, mind.", "Hard to see much at that hour.", "In this light? Don't hold me to colours.",
        "The lamps were out that side.", "Night does you no favours.", "Shadows everywhere."};
    private static final String[] SHAKEN = {"I wasn't exactly taking notes.", "My heart was going like a drum.", "I ran, if I'm honest.",
        "I'm still shaking.", "I looked away. Wouldn't you?", "It's all a bit of a blur."};

    /** The witness's account, in its own words: the same facts every time it is asked (the words may vary). */
    public String describe(Random r) {
        List<String> parts = new ArrayList<>();
        String opener;
        if (named) {
            opener = pick(r, SURE) + " " + name + ".";
            parts.add(opener);
        } else {
            StringBuilder who = new StringBuilder();
            boolean sure = certainty >= 60;
            if (male == NO) who.append(pick(r, VAGUE));
            else who.append(sure ? pick(r, SURE) : pick(r, THINK)).append(male == 1 ? " a man" : " a woman");
            List<String> bits = new ArrayList<>();
            if (age != NO) bits.add(Facts.AGE_WORDS[age]);
            if (height != NO) bits.add(heightCoarse ? Facts.HEIGHT_COARSE[height] : Facts.HEIGHT_WORDS[height]);
            if (build != NO) bits.add(Facts.BUILD_WORDS[build]);
            if (!bits.isEmpty()) who.append(", ").append(String.join(", ", bits));
            if (outfitSeen) {
                who.append(", in ").append(outfit.isEmpty() ? "plain clothes" : outfit);
                if (colour != NO) who.append(" with a bit of ").append(Facts.COLOUR_WORDS[colour]).append(" about them");
            } else if (colour != NO) {
                who.append(", wearing ").append(Facts.COLOUR_WORDS[colour]);
            }
            who.append(".");
            parts.add(who.toString());
            List<String> face = new ArrayList<>();
            if (hair != NO) face.add(Facts.HAIR_WORDS[hair] + " hair");
            if (tone != NO) face.add(toneCoarse ? Facts.TONE_COARSE[tone] : Facts.TONE_WORDS[tone] + " skin");
            if (facial != NO) face.add(Facts.FACIAL_WORDS[facial]);
            if (!face.isEmpty()) parts.add(Facts.cap(String.join(", ", face)) + ".");
        }
        if (hood) parts.add(pick(r, "Hood up.", "They had a hood pulled well down.", "Hooded, so no face to speak of.", "Kept a hood over their head.",
            "Cowl up, like they meant it.", "Hood on, in that weather."));
        if (!carrying.isEmpty()) parts.add(pick(r, "Carrying " + carrying + ".", "Had " + carrying + " with them.", "There was " + carrying + " in their hands.",
            "Holding " + carrying + ".", "With " + carrying + ", I think.", "Clutching " + carrying + "."));
        if (limp) parts.add(pick(r, "Limping, too.", "Favouring one leg.", "Walked with a limp.", "Hobbling a bit.", "Lame on one side, it looked.",
            "Not quick on their feet: a limp."));
        if (!fled.isEmpty()) parts.add(pick(r, "Went off " + fled + ".", "Made off " + fled + ".", "Ran " + fled + ".", "Headed " + fled + ", fast.",
            "Last I saw, going " + fled + ".", "Off " + fled + " like a shot."));
        if (dark && !named) parts.add(pick(r, DARK));
        if (panicked) parts.add(pick(r, SHAKEN));
        return String.join(" ", parts);
    }

    /** The witness's facts as short tags for the board ("man", "tallish", "farmer's clothes", "red"). */
    public List<String> tags() {
        List<String> t = new ArrayList<>();
        if (named) t.add("named: " + name);
        if (male != NO) t.add(male == 1 ? "man" : "woman");
        if (height != NO) t.add(heightCoarse ? Facts.HEIGHT_COARSE[height] : Facts.HEIGHT_WORDS[height]);
        if (build != NO) t.add(Facts.BUILD_WORDS[build]);
        if (age != NO) t.add(Facts.AGE_WORDS[age]);
        if (outfitSeen) t.add(outfit.isEmpty() ? "plain clothes" : outfit);
        if (colour != NO) t.add(Facts.COLOUR_WORDS[colour]);
        if (hair != NO) t.add(Facts.HAIR_WORDS[hair] + " hair");
        if (tone != NO) t.add(toneCoarse ? Facts.TONE_COARSE[tone] : Facts.TONE_WORDS[tone] + " skin");
        if (facial != NO) t.add(Facts.FACIAL_WORDS[facial]);
        if (hood) t.add("hooded");
        if (limp) t.add("limp");
        if (!carrying.isEmpty()) t.add("carrying " + carrying);
        return t;
    }

    static String pick(Random r, String... s) {
        return s[r.nextInt(s.length)];
    }

    // ------------------------------------------------------------------ kept

    /** Saved as one line of fields (the entity side stores it in NBT as a string). */
    public String save() {
        return String.join("|", culprit.toString(), b(named), name.replace('|', '/'), i(male), i(height), b(heightCoarse), i(build), i(age), i(tone),
            b(toneCoarse), i(hair), i(facial), i(colour), trade, outfit.replace('|', '/'), b(outfitSeen), b(hood), b(limp), carrying.replace('|', '/'),
            fled.replace('|', '/'), i(certainty), b(dark), b(panicked));
    }

    public static Recall load(String s) {
        String[] p = s.split("\\|", -1);
        if (p.length < 23) return null;
        try {
            Recall r = new Recall(UUID.fromString(p[0]));
            r.named = p[1].equals("1");
            r.name = p[2];
            r.male = Integer.parseInt(p[3]);
            r.height = Integer.parseInt(p[4]);
            r.heightCoarse = p[5].equals("1");
            r.build = Integer.parseInt(p[6]);
            r.age = Integer.parseInt(p[7]);
            r.tone = Integer.parseInt(p[8]);
            r.toneCoarse = p[9].equals("1");
            r.hair = Integer.parseInt(p[10]);
            r.facial = Integer.parseInt(p[11]);
            r.colour = Integer.parseInt(p[12]);
            r.trade = p[13];
            r.outfit = p[14];
            r.outfitSeen = p[15].equals("1");
            r.hood = p[16].equals("1");
            r.limp = p[17].equals("1");
            r.carrying = p[18];
            r.fled = p[19];
            r.certainty = Integer.parseInt(p[20]);
            r.dark = p[21].equals("1");
            r.panicked = p[22].equals("1");
            return r;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static String b(boolean v) { return v ? "1" : "0"; }

    private static String i(int v) { return Integer.toString(v); }
}
