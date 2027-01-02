package com.jrpetty.mcassistant.entity;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * [citizen2] A player serving a sentence asks for a pardon, from its page ("You and the law", Jail tab: Ask for a pardon).
 * Before this only folk were ever pardoned (the leader's docket, Docket.PARDON) and a player had no way to ask.
 * <ul>
 * <li><b>A player leads the town:</b> the plea goes on its docket as a court item (pardon, halve it, let it stand), the
 *     same as a folk's. Left undecided, the steward lets it stand.</li>
 * <li><b>The town's own leader (folk):</b> it weighs the plea for a minute: what the prisoner is to the town (its standing),
 *     how grave the charge, how often it has been before the court. A killing is never pardoned this way.</li>
 * <li>Once a sentence. A pardon frees the prisoner at once with its belongings; a halving halves what is left; either way
 *     the conviction stays on the record.</li>
 * </ul>
 */
public final class Pardons {

    private Pardons() {}

    /** How long the town's own leader takes to weigh a plea: a minute. */
    static final long WEIGH_TICKS = 1200L;

    /** Why a plea can't be made now, or null if it can. */
    @Nullable
    public static String why(ServerPlayer p) {
        CompoundTag t = Jail.custody(p.getUUID());
        if (t == null || t.getBoolean("escaped")) return "You're not serving a sentence.";
        if (t.getBoolean("remand")) return "You haven't been tried yet: the court first.";
        if (!t.getString("pardon").isEmpty()) return switch (t.getString("pardon")) {
            case "asked" -> "Your plea is with the leader.";
            case "halved" -> "Your sentence was halved already.";
            default -> "You've asked once this sentence: the answer was no.";
        };
        Justice.JCase c = Justice.get(t.getInt("case"));
        if (c != null && grave(c)) return "Nobody is pardoned a killing without a new trial.";
        return null;
    }

    /** Tests: the town's own leader's answer due now; the docket item a player leader decides, or -1. */
    public static void dueNowForTests(ServerLevel level, UUID player) {
        CompoundTag t = Jail.custody(player);
        if (t != null && t.contains("pardonAt")) t.putLong("pardonAt", level.getGameTime());
    }

    public static int docketForTests(UUID village, UUID player) {
        for (CompoundTag c : Docket.open(village)) if (c.getString("key").equals("p" + player) && c.getBoolean("player")) return c.getInt("id");
        return -1;
    }

    public static String stateForTests(UUID player) {
        CompoundTag t = Jail.custody(player);
        return t == null ? "" : t.getString("pardon");
    }

    static boolean grave(Justice.JCase c) {
        return c.charge == Justice.Charge.MURDER || c.charge == Justice.Charge.MANSLAUGHTER;
    }

    /** The plea made: on a player leader's docket, or weighed by the town's own leader. */
    public static String ask(ServerLevel level, ServerPlayer p) {
        String no = why(p);
        if (no != null) return "!" + no;
        CompoundTag t = Jail.custody(p.getUUID());
        Villages.Village v = t.hasUUID("v") ? Villages.get(t.getUUID("v")) : null;
        if (v == null) return "!The town that holds you is gone.";
        Justice.JCase c = Justice.get(t.getInt("case"));
        String charge = c == null ? "your sentence" : c.chargeWords();
        UUID leader = PlayerLeader.leaderId(v.id());
        if (leader != null && leader.equals(p.getUUID())) return "!You lead the town: a leader can't pardon itself. Serve it, or resign and ask.";
        t.putString("pardon", "asked");
        if (leader != null && DutyBook.playerLed(v.id())) {
            String key = "p" + p.getUUID();
            if (!Docket.has(v.id(), Docket.Kind.PARDON, key)) {
                CompoundTag d = Docket.post(level, v.id(), Docket.Kind.PARDON, key, p.getGameProfile().getName() + " asks for a pardon",
                    "Guilty of " + charge + "; " + jailWords(t) + " left in the cells. Pardon, halve it, or let it stand."
                        + (c == null || c.victim == null ? "" : " " + c.victimName + " is watching to see what you do."), 1);
                d.putString("a", p.getUUID().toString());
                d.putString("an", p.getGameProfile().getName());
                d.putBoolean("player", true);
                if (c != null && c.victim != null && !c.victimPlayer) {
                    d.putString("b", c.victim.toString());
                    d.putString("bn", c.victimName);
                }
                Docket.ping(level, v.id(), 1);
            }
            Justice.changed();
            return "Your plea is on the leader's desk: it decides by tomorrow, or the steward lets the sentence stand.";
        }
        t.putLong("pardonAt", level.getGameTime() + WEIGH_TICKS);
        Justice.changed();
        return "Your plea goes to " + Villages.name(v.id()) + "'s leader. It weighs these things for a minute or so; stay where you are.";
    }

    static String jailWords(CompoundTag t) {
        int min = (int) Math.ceil(t.getDouble("left") / 60.0);
        return min <= 1 ? "a minute" : min + " minutes";
    }

    /** Each second a prisoner is held (Jail.tick): the town's own leader's answer, when it is due. */
    static void tick(ServerLevel level, ServerPlayer p, CompoundTag t, Villages.Village v) {
        if (!t.contains("pardonAt") || level.getGameTime() < t.getLong("pardonAt")) return;
        t.remove("pardonAt");
        decide(level, p.getUUID(), choose(level, p, t, v));
    }

    /**
     * The town's own leader's choice: its standing with the town (a friend or better counts for much), how grave the charge,
     * the prisoner's convictions before this one. Deterministic for a given prisoner and day, so it can't be asked again
     * until it lands differently.
     */
    static String choose(ServerLevel level, ServerPlayer p, CompoundTag t, Villages.Village v) {
        Justice.JCase c = Justice.get(t.getInt("case"));
        int weight = c == null ? 2 : c.charge.weight;
        for (Justice.Charge x : c == null ? java.util.List.<Justice.Charge>of() : c.extra) weight += x.weight;
        Standing.Title title = Standing.of(v.id(), p.getUUID(), level.getGameTime()).title();
        int score = title.ordinal() * 2 - weight * 2 - Math.max(0, Justice.convictions(p.getUUID()).size() - 1) * 3;
        long day = level.getDayTime() / 24000L;
        int roll = (int) Math.floorMod(p.getUUID().getLeastSignificantBits() ^ (day * 31L), 7L) - 3;
        int s = score + roll;
        return s >= 6 ? "pardon" : s >= 1 ? "halve" : "stand";
    }

    /** A decision (the docket's or the town's own leader's) carried out on a prisoner: freed, its time halved, or left. */
    public static String decide(ServerLevel level, @Nullable UUID player, String opt) {
        if (player == null) return "";
        CompoundTag t = Jail.custody(player);
        if (t == null) return "";
        ServerPlayer p = level.getServer().getPlayerList().getPlayer(player);
        switch (opt) {
            case "pardon" -> {
                t.putString("pardon", "pardoned");
                Justice.changed();
                Jail.release(level, player, "Pardoned by the leader.");
                if (p != null) Justice.notice(p, "Pardoned", CitizenLines.pick(level.getRandom(), CitizenLines.PARDON_GIVEN),
                    "You're free. The conviction stays on your record; the pardon is written beside it.");
                return "pardoned";
            }
            case "halve" -> {
                t.putString("pardon", "halved");
                t.putDouble("left", Math.max(5, t.getDouble("left") / 2));
                Justice.changed();
                if (p != null) Justice.notice(p, "Sentence halved", "The leader halved what's left of your sentence: " + jailWords(t) + " to go.",
                    "Serve the rest and you're free, belongings and all.");
                return "halved";
            }
            default -> {
                t.putString("pardon", "refused");
                Justice.changed();
                if (p != null) Justice.notice(p, "No pardon", CitizenLines.pick(level.getRandom(), CitizenLines.PARDON_REFUSED),
                    "Serve the sentence out: " + jailWords(t) + " left. You can't ask again this sentence.");
                return "refused";
            }
        }
    }
}
