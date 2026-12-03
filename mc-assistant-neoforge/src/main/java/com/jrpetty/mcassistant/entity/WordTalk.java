package com.jrpetty.mcassistant.entity;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

import javax.annotation.Nullable;
import java.util.Locale;
import java.util.Random;
import java.util.UUID;

/**
 * [wpd] Where word and road meet the talk (FolkTalk.answer, the talk menu's buttons, client/TalkMenu): things at home
 * with a player's spouse (Strain), the fence's offer (Fences), what the paper says (Press), and when the coach goes
 * (Coaches); and the talk screen's flags for the buttons that go with them.
 */
public final class WordTalk {

    private WordTalk() {}

    /** The words, if they are any of these; null otherwise. */
    @Nullable
    public static String talk(VillageFolkEntity f, Player p, String text) {
        if (text == null || text.isEmpty() || f.isBaby()) return null;
        String lower = text.toLowerCase(Locale.ROOT);
        String home = Strain.talk(f, p, text);
        if (home != null) return home;
        String fence = Fences.talk(f, p, lower);
        if (fence != null) return fence;
        UUID village = f.ownerId();
        if (village == null) return null;
        // Only where there is a paper or a coach: elsewhere the words are the rest of the talk's (the news, the roads).
        if ((lower.contains("in the paper") || lower.contains("any news")) && FeeFirms.first(village, Press.KIND) != null) return paper(f);
        if (lower.contains("in the paper")) return paper(f);
        if ((lower.contains("next coach") || lower.contains("coach go")) && FeeFirms.first(village, Coaches.KIND) != null) return coach(f);
        if (lower.contains("next coach")) return coach(f);
        return null;
    }

    /** What the paper says today, as this folk read it (or did not). */
    static String paper(VillageFolkEntity f) {
        UUID village = f.ownerId();
        Business b = village == null ? null : FeeFirms.first(village, Press.KIND);
        Random r = new Random(f.getUUID().hashCode() + f.level().getDayTime() / 24000L);
        if (b == null) return Strain.pick(r, "We've no paper here. The Gazette on the hall's lectern, if you like that sort of thing.",
            "No paper in this town. You hear things, or you don't.", "Paper? We have the Gazette. It's very official.",
            "Nobody prints a paper here. Somebody should.", "No paper. The crier does the shouting.", "Ask at the hall: the Gazette's on the lectern.");
        CompoundTag i = Press.issueForTests(village, b);
        if (i.isEmpty()) return "The " + Press.shortName(b.name) + " hasn't come out yet.";
        CompoundTag r0 = FeeFirms.record(village, b);
        boolean reads = r0 != null && r0.getCompound("subs").contains(f.getUUID().toString()) || Press.reads(f, Press.literacy(village));
        if (!reads) return Strain.pick(r, "I don't take the paper. Somebody said something about " + PressLines.shorten(i.getString("standfirst"), 40).toLowerCase(Locale.ROOT) + ".",
            "Never read it. Costs a coin, and it's all opinions.", "I couldn't tell you. I don't read it.", "Ask somebody who reads it.",
            "Papers. I get the news by standing in the square.", "Not my sort of thing, the paper.");
        return PressLines.quoting(Press.shortName(b.name), i.getString("headline"), r);
    }

    /** When the coach goes, from here. */
    static String coach(VillageFolkEntity f) {
        UUID village = f.ownerId();
        Business b = village == null ? null : FeeFirms.first(village, Coaches.KIND);
        if (b == null) return "There's no coach from here. You walk, or you ride, or you stay.";
        CompoundTag r = FeeFirms.record(village, b);
        String to = r == null ? "" : r.getString("toName");
        return b.name + " goes to " + (to.isEmpty() ? "the next town" : to) + " at " + Coaches.OUT_HOUR + " and comes back at " + Coaches.BACK_HOUR
            + ". " + FeeFirms.feeOf(village, b) + "c a seat, tickets at the stop.";
    }

    /** The talk screen's flags: " fence" (the fence, to a player it trusts), " strained" (a spouse with things bad at home). */
    public static String contextFlags(VillageFolkEntity f, ServerPlayer p) {
        UUID village = f.ownerId();
        if (village == null || f.isBaby()) return "";
        StringBuilder sb = new StringBuilder();
        if (Fences.isFence(f) && Fences.trusts(village, f, p)) sb.append(" fence");
        if (PlayerFamily.isSpouse(f, p) && Strain.of(village, f.getUUID(), p.getUUID()) >= 30) sb.append(" strained");
        if (FeeFirms.first(village, Press.KIND) != null) sb.append(" paper");
        if (FeeFirms.first(village, Coaches.KIND) != null) sb.append(" coach");
        return sb.toString();
    }
}
