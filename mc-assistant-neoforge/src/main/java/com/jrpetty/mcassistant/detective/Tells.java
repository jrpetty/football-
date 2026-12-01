package com.jrpetty.mcassistant.detective;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * [detective] How the guilty give themselves away. The rule that keeps the game fair: a culprit asked even a light
 * question always shows at least one tell you can read, a spoken one and a visible one, so a careful player can always
 * spot it. It may deny, it never lies its way clear. The spoken tells: the slip of the tongue (it names what only the
 * culprit knows: the weapon nobody mentioned, the thing taken), the alibi too quick and too complete, the dodge. The
 * visible ones: the glance towards where the loot is, the eyes on the ground, the sweat. Pressed firmly after a tell,
 * it cracks; pressed again, it confesses, and names any accomplice.
 *
 * <p>Pure: no Minecraft types. The entity side (Questioning) plays the visible ones (a head turned away, a bead of
 * sweat, a look at the hiding place).
 */
public final class Tells {

    private Tells() {}

    public enum Kind { SLIP, QUICK, DODGE, GLANCE, EYES, SWEAT }

    public record Tell(Kind kind, String text) {
        public boolean spoken() { return kind == Kind.SLIP || kind == Kind.QUICK || kind == Kind.DODGE; }
    }

    /** What the player asked. */
    public enum Ask { WHERE, KNOW, WHOSE, SAW }

    /**
     * The tells a culprit shows when asked lightly: one spoken, one seen. {@code secret} is what only it knows ("the
     * cleaver", "the silver ring"), {@code loot} where it hid what it took ("the woodshed"), or "" if nothing is hidden.
     */
    public static List<Tell> light(Random r, Ask ask, String secret, String loot) {
        List<Tell> out = new ArrayList<>();
        switch (ask) {
            case WHERE -> out.add(new Tell(Kind.QUICK, Lines.pick(r, Lines.QUICK)));
            case KNOW, WHOSE -> out.add(secret.isEmpty() ? new Tell(Kind.DODGE, Lines.pick(r, Lines.DODGE))
                : new Tell(Kind.SLIP, Lines.fill(Lines.pick(r, Lines.SLIP), "secret", secret)));
            case SAW -> out.add(r.nextBoolean() || secret.isEmpty() ? new Tell(Kind.DODGE, Lines.pick(r, Lines.DODGE))
                : new Tell(Kind.SLIP, Lines.fill(Lines.pick(r, Lines.SLIP), "secret", secret)));
        }
        if (!loot.isEmpty() && (ask == Ask.KNOW || r.nextInt(3) == 0)) out.add(new Tell(Kind.GLANCE, Lines.fill(Lines.pick(r, Lines.GLANCE), "loot", loot)));
        else out.add(r.nextBoolean() ? new Tell(Kind.EYES, Lines.pick(r, Lines.EYES)) : new Tell(Kind.SWEAT, Lines.pick(r, Lines.SWEAT)));
        return out;
    }

    /** True if these tells give the speaker away (one spoken and one seen): the tests' fairness check. */
    public static boolean readable(List<Tell> tells) {
        boolean spoken = false, seen = false;
        for (Tell t : tells) if (t.spoken()) spoken = true; else seen = true;
        return spoken && seen;
    }

    /** The tells and words as one reply: what it says, then what it does. */
    public static String say(List<Tell> tells) {
        StringBuilder words = new StringBuilder(), acts = new StringBuilder();
        for (Tell t : tells) {
            StringBuilder to = t.spoken() ? words : acts;
            if (to.length() > 0) to.append(' ');
            to.append(t.text());
        }
        return (words + (acts.length() > 0 ? " " + acts : "")).trim();
    }
}
