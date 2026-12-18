package com.jrpetty.mcassistant.client;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * [social] The Living page (WorksPages draws it): why people want to live here. The town's habitat as word of it goes about
 * (entity/Attractiveness): its score and each part of it with its reason, what it does to the newcomers drawn here and to
 * the births; the outings its folk went on yesterday and the coin they spent today; and the streets' furniture, what the
 * town has of each piece and wants, how its funding scales it and what holds the next one up (entity/StreetAmenities).
 */
final class LivingPage {

    private LivingPage() {}

    static String build(WorksPages.Rows r, CompoundTag c) {
        if (c.isEmpty()) return "";
        int score = c.getInt("score");
        r.heading("Why people want to live here");
        r.bar("Habitat", score / 100F, score >= 70 ? UiStyle.SUCCESS_FILL : score >= 50 ? UiStyle.INFO_FILL : score >= 30 ? UiStyle.WARNING_FILL : UiStyle.DANGER_FILL,
            score + " of 100").tip = List.of("Reckoned from the town as it stands, starting at 50", "Word of it goes about each morning");
        r.text(cap(c.getString("word")) + ".", score >= 50 ? UiStyle.SUCCESS : UiStyle.WARNING);
        int kept = c.getInt("kept");
        if (kept >= 0 && kept != score) r.text("This morning's word on the road said " + kept + "; it is reckoned again each morning.", UiStyle.TEXT_FAINT);
        else if (kept < 0) r.text("Not yet talked of on the road: the first word goes out tomorrow morning.", UiStyle.TEXT_FAINT);
        r.heading("Part by part");
        ListTag parts = c.getList("parts", Tag.TAG_COMPOUND);
        List<Object[]> good = new ArrayList<>(), bad = new ArrayList<>();
        for (Tag t : parts) {
            CompoundTag p = (CompoundTag) t;
            (p.getInt("points") >= 0 ? good : bad).add(new Object[]{ p.getString("name"), p.getInt("points"), p.getString("why") });
        }
        good.sort((a, b) -> Integer.compare((Integer) b[1], (Integer) a[1]));
        bad.sort((a, b) -> Integer.compare((Integer) a[1], (Integer) b[1]));
        for (Object[] p : good) line(r, p);
        for (Object[] p : bad) line(r, p);
        r.heading("What it does");
        int draw = c.getInt("drawPct"), birth = c.getInt("birthPct");
        String gate = c.getString("gate");
        r.text("Newcomers: one household drawn here every " + String.format(Locale.ROOT, "%.1f", c.getLong("gap") / 1000.0) + " hours"
            + (draw == 100 ? "." : " (" + (draw < 100 ? "sooner: " : "later: ") + draw + "% of the usual wait)."), draw <= 100 ? UiStyle.TEXT : UiStyle.WARNING);
        if (!gate.isEmpty()) r.text("For now none come: " + gate + ".", UiStyle.WARNING, 1);
        r.text("Births: the wait between children " + (birth == 100 ? "as usual." : birth + "% of the usual."), birth <= 100 ? UiStyle.TEXT : UiStyle.WARNING);
        r.text("A great town draws households nearly three times as fast and has its children in half the time; a poor one slows"
            + " itself. A town fed, in work, housed and content reckons over fifty before it has a bench.", UiStyle.TEXT_FAINT);
        r.heading("Out and about yesterday");
        ListTag out = c.getList("outings", Tag.TAG_COMPOUND);
        if (out.isEmpty()) r.text("Nobody went out (or the town is new). Somewhere to go helps: benches, a café, a park.", UiStyle.TEXT_MUTED);
        List<String> chips = new ArrayList<>();
        List<Integer> tints = new ArrayList<>();
        for (Tag t : out) {
            CompoundTag o = (CompoundTag) t;
            chips.add(o.getInt("n") + " " + o.getString("kind"));
            tints.add(UiStyle.INFO_FILL);
        }
        if (!chips.isEmpty()) r.chips(chips, tints);
        int spent = c.getInt("spent");
        if (spent > 0) r.text(spent + (spent == 1 ? " coin" : " coins") + " spent on outings today, out of the folk's own purses.", UiStyle.TEXT_FAINT);
        CompoundTag s = c.getCompound("streets");
        r.heading("The streets' furniture");
        r.text(s.getInt("seats") + " seats out of doors for " + c.getInt("folk") + " folk. Set out at " + s.getInt("scalePct")
            + "% (the streets department's funding and the treasury).", UiStyle.TEXT);
        for (Tag t : s.getList("kinds", Tag.TAG_COMPOUND)) {
            CompoundTag k = (CompoundTag) t;
            int have = k.getInt("have"), want = k.getInt("want");
            if (have == 0 && want == 0) continue;
            r.bar(cap(k.getString("kind")), want == 0 ? 1F : Math.min(1F, have / (float) want), have >= want ? UiStyle.SUCCESS_FILL : UiStyle.WARNING_FILL,
                have + " of " + want);
        }
        if (!s.getString("gazebo").isEmpty()) r.text(s.getString("gazebo"), UiStyle.TEXT_MUTED);
        String shortOf = s.getString("short");
        if (!shortOf.isEmpty()) r.text("Next: " + shortOf + ".", UiStyle.WARNING);
        ListTag lately = s.getList("lately", Tag.TAG_STRING);
        for (int i = lately.size() - 1; i >= 0; i--) r.text(cap(lately.getString(i)) + ".", UiStyle.TEXT_FAINT, 1);
        return "Living: " + score + " of 100, " + c.getString("word");
    }

    private static void line(WorksPages.Rows r, Object[] p) {
        int pts = (Integer) p[1];
        String right = (pts > 0 ? "+" : "") + pts;
        WorksPages.Row row = r.bar((String) p[0], Math.min(1F, Math.abs(pts) / 16F), pts >= 0 ? UiStyle.SUCCESS_FILL : UiStyle.DANGER_FILL, right);
        row.tip = List.of(p[0] + ": " + right, (String) p[2]);
        r.text((String) p[2], UiStyle.TEXT_FAINT, 1);
    }

    private static String cap(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }
}
