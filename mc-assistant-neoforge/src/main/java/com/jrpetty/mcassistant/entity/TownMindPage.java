package com.jrpetty.mcassistant.entity;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * [mayormind] The town's mind (page "mind"): what the town is (its seven leanings), who leads it and in what style, how well
 * the leader's policies and style fit the town and every reason why (MindPolicy), what the town expects of its leader and how
 * each wish stands (MindGoals), and what it asks those who would lead it. Opened from the Mayor's desk (a box on its office
 * tab), the wages page, the influence page and the campaign; anybody in the town may look.
 */
public final class TownMindPage implements PlayerLife.Page {

    @Override
    public LifePage build(ServerPlayer p, PlayerLife.Ctx c) {
        ServerLevel level = p.serverLevel();
        Villages.Village v = PlayerLife.here(p);
        UUID led = PlayerLeader.townLedBy(p.getUUID());
        if (led != null && Villages.get(led) != null && v == null) v = Villages.get(led);
        if (v == null) {
            LifePage page = new LifePage("mind", "The town's mind", "No town near: walk into one", p.registryAccess());
            page.text("Every town has a mind of its own: martial or peaceable, mercantile or self-sufficient, and so on. Walk into one.", 4);
            return page;
        }
        UUID id = v.id();
        String town = Villages.name(id), title = Government.title(id);
        MindPolicy.Fit fit = MindPolicy.of(level, id);
        boolean known = !Identity.neutral() && Identity.known(id) != null;
        LifePage page = new LifePage("mind", "The town's mind · " + town, known ? capital(TownMind.character(id)) + " · the leader's fit "
            + MannersMath.signed(fit.score()) : "Not yet known", p.registryAccess());
        TownHall.hint(p, page, "mind.page", "A town wants a leader of its own sort. A martial town likes walls, a strong watch and arms; a mercantile "
            + "one low tolls and a market; a devout one the chapel paid for; an egalitarian one flat pay. The better the fit, the happier the town "
            + "and the higher a player leader's approval.");
        if (!known) {
            page.text(town + "'s character is written on its first morning. Come back then.", 4);
            return page;
        }
        page.heading("What " + town + " is");
        for (Ethos.Axis a : Ethos.Axis.values()) {
            int l = TownMind.lean(id, a);
            page.bar(a.plus + " / " + a.minus, (l + 100) / 200.0, Math.abs(l) < Ethos.NAMED ? "neither, much (" + l + ")" : a.word(l) + " " + Math.abs(l));
        }
        page.heading("Who leads");
        UUID player = PlayerLeader.leaderId(id);
        String who = player != null ? PlayerLeader.leaderName(id) : Villages.elderName(id);
        int appr = TownMind.approval(id);
        page.row(new ItemStack(Items.GOLDEN_HELMET), capital(title) + " " + (who == null || who.isEmpty() ? "(nobody)" : who),
            "Style: " + fit.styleLine() + ".", "");
        page.bar(player != null ? "Approval" : "The town's regard", appr / 100.0, appr + "%");
        page.heading("How the leader fits the town");
        page.bar("Fit", (fit.score() + MindPolicy.MOST) / (2.0 * MindPolicy.MOST), MannersMath.signed(fit.score())
            + (fit.score() >= 6 ? ": a leader of their own sort" : fit.score() <= -6 ? ": the town is out of patience" : ""));
        page.text("The fit moves the town's contentment (" + Math.max(-8, Math.min(6, (int) Math.round(fit.score() / 2.5))) + " now)"
            + (player != null ? " and the " + title + "'s approval, each morning and the moment a policy changes." : "."), 4);
        int shown = 0;
        for (MindPolicy.Factor f : fit.factors()) {
            if (shown++ >= 12) break;
            page.row(new ItemStack(f.points() >= 0 ? Items.LIME_DYE : Items.RED_DYE), capital(f.why()), f.pay() ? "Pay: on the wages page." : "",
                MannersMath.signed(f.points()));
        }
        if (fit.factors().isEmpty()) page.text("Nothing either way yet.", 4);
        page.heading("What the town expects of its " + title);
        List<MindGoals.Set> goals = MindGoals.load(id);
        long day = level.getDayTime() / 24000L;
        if (goals.isEmpty()) page.text("The town sets its wishes the morning a new leader takes office.", 4);
        for (MindGoals.Set g : goals) {
            ItemStack icon = new ItemStack(g.state == MindGoals.State.MET ? Items.LIME_DYE : g.state == MindGoals.State.MISSED ? Items.RED_DYE : Items.YELLOW_DYE);
            String due = g.state == MindGoals.State.OPEN ? (g.due >= day ? (g.due - day) + " days left" : "due") : g.state.name().toLowerCase(java.util.Locale.ROOT);
            page.row(icon, capital(g.words(id)), capital(MindGoals.progress(level, id, g)) + ".", due);
        }
        page.heading("What " + town + " asks those who would lead it");
        String[] rs = TownMind.rivalAndSubject(id);
        int asks = 0;
        for (int[] e : MindQuestions.leanings(id)) {
            if (asks >= 3) break;
            Ethos.Axis a = Ethos.Axis.values()[e[0]];
            page.text("“" + MindLines.mind(level.getRandom(), a, e[1] == 1, "ask", title, "", rs[0], rs[1]) + "”", 0);
            asks++;
        }
        if (asks == 0) page.text("Nothing in particular: a full larder and fair dealing.", 4);
        boolean mine = PlayerLeader.leads(id, p.getUUID());
        page.buttons().button("Wages by trade", "open", LifePage.args("p", "industry"))
            .button(mine ? "Mayor's desk" : "Campaign", "open", LifePage.args("p", mine ? "desk" : "campaign"))
            .button("Your influence", "open", LifePage.args("p", "influence"));
        return page;
    }

    /** The box on the Mayor's desk (its office tab): the style, the fit, the wishes, and the way to both pages. */
    public static void deskSummary(ServerLevel level, ServerPlayer p, Villages.Village v, LifePage page) {
        UUID id = v.id();
        if (Identity.neutral() || Identity.known(id) == null) {
            page.buttons().button("Wages by trade", "open", LifePage.args("p", "industry"));
            return;
        }
        MindPolicy.Fit fit = MindPolicy.of(level, id);
        List<String> lines = new ArrayList<>();
        lines.add(Villages.name(id) + " is " + TownMind.character(id) + ".");
        lines.add("Your style: " + fit.styleLine() + ".");
        lines.add("How you fit the town: " + MannersMath.signed(fit.score()) + (fit.factors().isEmpty() ? "" : " (" + fit.factors().get(0).why() + ")") + ".");
        int open = 0, met = 0, missed = 0;
        for (MindGoals.Set g : MindGoals.load(id)) {
            if (g.state == MindGoals.State.OPEN) open++;
            else if (g.state == MindGoals.State.MET) met++;
            else missed++;
        }
        if (open + met + missed > 0) lines.add("The town's wishes: " + open + " open, " + met + " met, " + missed + " missed.");
        page.box("The town's mind", lines, fit.score() >= 4 ? 1 : fit.score() <= -4 ? 3 : 4);
        page.buttons().button("The town's mind", "open", LifePage.args("p", "mind")).button("Wages by trade", "open", LifePage.args("p", "industry"));
    }

    static String capital(String s) {
        return s == null || s.isEmpty() ? "" : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    @Nullable
    @Override
    public String act(ServerPlayer p, PlayerLife.Ctx c, String action, CompoundTag args) {
        return switch (action) {
            case "hint" -> { Belonging.dismissHint(p.getUUID(), args.getString("id")); yield ""; }
            case "open" -> { PlayerLife.open(p, args.getString("p"), null); yield "#open:"; }
            default -> null;
        };
    }
}
