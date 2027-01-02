package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.MayorConfig;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import javax.annotation.Nullable;
import java.util.List;
import java.util.UUID;

/**
 * [mayor] The player's influence page (page "influence"): where its sway in the town comes from, part by part, what it
 * opens, the next few things to do, the way to the top in this town's form of government, and a gift to the town's works.
 * Opened from the Town Hall's Duties tab, the talk menu ("What's my influence here?"), the campaign, the council chamber
 * and the Mayor's desk.
 */
public final class InfluencePage implements PlayerLife.Page {

    @Override
    public LifePage build(ServerPlayer p, PlayerLife.Ctx c) {
        ServerLevel level = p.serverLevel();
        Villages.Village v = PlayerLife.here(p);
        if (v == null) {
            LifePage page = new LifePage("influence", "Your influence", "No town near: walk into one", p.registryAccess());
            page.text("Influence is what you count for in a town. Walk into one and come back here.", 4);
            return page;
        }
        UUID id = v.id(), me = p.getUUID();
        Influence.View iv = Influence.of(level, id, me);
        LifePage page = new LifePage("influence", "Your influence in " + Villages.name(id), iv.title() + " · " + iv.total(), p.registryAccess());
        TownHall.hint(p, page, "mayor.influence", "Influence is what you count for here: the town's opinion of you, and what you've done for it. "
            + "It opens a seat on the council at " + Influence.councilNeeds() + " and the race for " + Government.title(id) + " at " + Influence.leaderNeeds()
            + ", though for that the town wants to trust you too: see below. It fades slowly while you're away.");
        int next = InfluenceMath.next(iv.total());
        page.bar(iv.title(), InfluenceMath.toward(iv.total()), iv.total() + (next > 0 ? " (next: " + next + ")" : ""));
        page.heading("Where your influence comes from");
        for (Influence.Part part : iv.parts()) {
            if (!part.source().gain || part.points() == 0) continue;
            page.row(part.source().stack(), part.source().label, capital(part.detail()) + ".", "+" + part.points());
        }
        boolean losses = false;
        for (Influence.Part part : iv.parts()) if (!part.source().gain && part.points() != 0 || part.source() == Influence.Source.WORD && part.points() < 0) losses = true;
        if (losses) {
            page.heading("What's holding you back");
            for (Influence.Part part : iv.parts()) {
                if (part.points() >= 0) continue;
                page.row(part.source().stack(), part.source().label, capital(part.detail()) + ".", Integer.toString(part.points()));
            }
        }
        Manners.influenceSection(level, id, me, page);                      // [mayormind] friends and manners, with the latest reasons
        page.heading("What it opens");
        for (String[] u : Influence.unlocks(id, iv.total())) {
            boolean open = "1".equals(u[2]);
            page.row(new ItemStack(open ? Items.LIME_DYE : Items.GRAY_DYE), (open ? "Open: " : "") + u[0], "At " + u[1] + ".", "");
        }
        if (!iv.next().isEmpty()) {
            page.heading("Next steps");
            for (String s : iv.next()) page.text("- " + s, 0);
        }
        page.heading("The way to the top in " + Villages.name(id));
        page.text(FormPaths.route(id), 4);
        for (String[] s : FormPaths.steps(level, id, me)) {
            boolean done = "1".equals(s[1]);
            page.row(new ItemStack(done ? Items.LIME_DYE : Items.GRAY_DYE), (done ? "Done: " : "") + s[0], "", "");
        }
        FormPaths.askButton(level, id, p, page);
        // [mayortrust] Influence alone doesn't put a name forward: the town's trust, as the real check asks it (MayorPath).
        if (!PlayerLeader.leads(id, me)) {
            boolean successor = !Government.holdsElections(id);
            page.heading(successor ? "Trusted to be next in line" : "Trusted to stand for " + Government.title(id));
            page.text("Influence opens the door; the town decides whether you walk through it. Before you may "
                + (successor ? "be named to the seat" : "even put your name forward") + ", it wants a citizen of " + MayorConfig.citizenDays()
                + " days, " + MayorConfig.leaderStanding().words + " at least, " + (MayorConfig.serviceFirst() ? "who has served it in something (a council seat, a post, "
                + "the jury roll, the militia, the watch's oath, a master's title), " : "") + "with no conviction here in " + MayorConfig.cleanRecordDays()
                + " days, no case open and no scandal, and a nomination paper: " + MayorPath.backersNeeded(id) + " townsfolk who trust you ("
                + MayorPath.trustNeeded() + " or more) and say so (\"Would you back me for " + Government.title(id) + "?\"). A backer who cools on you takes their name off.", 4);
            MayorPath.show(page, MayorPath.checks(level, id, me, successor));
            if (Citizens.is(id, me)) MayorPath.nearlyRows(page, id, me);     // [belong94]
        }
        page.heading("Give to the town's works");
        page.text(PublicFund.open(id) ? "To the public works fund: " + PublicFund.held(id) + " of " + PublicFund.NEEDED + " raised. One influence for every two coins."
            : "Into the treasury, for the town's works. One influence for every two coins.", 4);
        page.buttons().button("Give 5", "give", LifePage.args("n", 5)).button("Give 10", "give", LifePage.args("n", 10))
            .button("Give 20", "give", LifePage.args("n", 20));
        page.buttons().button("Campaign", "open", LifePage.args("p", "campaign")).button("Council chamber", "open", LifePage.args("p", "council"))
            .button(PlayerLeader.leads(id, me) ? "Mayor's desk" : "The Town Hall", "open", LifePage.args("p", PlayerLeader.leads(id, me) ? "desk" : "hall"));
        return page;
    }

    static String capital(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    /** Coin to the town's works: the public works fund while it is open, else the treasury. What is said. */
    public static String give(ServerLevel level, Villages.Village v, ServerPlayer p, int coins) {
        UUID id = v.id();
        if (coins <= 0) return "!Give something, or don't.";
        if (Market.coinsHeld(p) < coins) return "!You've only " + Market.coinsHeld(p) + " coins on you.";
        if (PublicFund.open(id)) {
            String said = PublicFund.donate(level, v, p, coins);
            Influence.stir(id, p.getUUID());
            return said;
        }
        if (!Civics.takeCoins(p, coins)) return "!You've not got " + coins + " coins.";
        Ledger.addCoins(id, coins);
        CoinCensus.playerIn(id, coins, p, PlayerFinance.Cat.GIFTS, "the town's works");
        Influence.gave(level, id, p.getUUID(), coins);
        for (VillageFolkEntity f : Civics.grown(id)) f.persona().feelFor(p.getUUID(), p.getName().getString(), Math.min(3, 1 + coins / 10));
        Standing.stir(id, p.getUUID());
        Villages.tell(id, Civics.day(level), p.getName().getString() + " gave " + coins + " coins to the town's works");
        return "You gave " + coins + " coins to " + Villages.name(id) + "'s works. The town noticed.";
    }

    @Nullable
    @Override
    public String act(ServerPlayer p, PlayerLife.Ctx c, String action, CompoundTag args) {
        ServerLevel level = p.serverLevel();
        Villages.Village v = PlayerLife.here(p);
        switch (action) {
            case "hint" -> { Belonging.dismissHint(p.getUUID(), args.getString("id")); return ""; }
            case "open" -> { PlayerLife.open(p, args.getString("p"), null); return "#open:"; }
            case "showfolk" -> {                                              // [belong94]
                try {
                    VillageFolkEntity f = v == null ? null : Elections.loaded(v.id(), java.util.UUID.fromString(args.getString("who")));
                    return f == null ? "!They're not about just now." : TownHall.showMe(p, f.blockPosition(), f.displayNameCap());
                } catch (IllegalArgumentException e) { return "!They're not about just now."; }
            }
            default -> { }
        }
        if (v == null) return "!No town near.";
        return switch (action) {
            case "give" -> give(level, v, p, num(args, "n"));
            case "ask" -> FormPaths.ask(level, v, p, args.getString("post"));
            default -> null;
        };
    }

    /** Tests: the parts of a player's influence here, as "SOURCE=points". */
    public static List<String> partsForTests(ServerLevel level, UUID village, UUID player) {
        List<String> out = new java.util.ArrayList<>();
        for (Influence.Part part : Influence.of(level, village, player).parts()) out.add(part.source().name() + "=" + part.points());
        return out;
    }

    /** A number from a button's arguments, sent as a number or as words. */
    static int num(CompoundTag args, String k) {
        if (args.contains(k, net.minecraft.nbt.Tag.TAG_STRING)) {
            try { return Integer.parseInt(args.getString(k).trim()); } catch (NumberFormatException e) { return 0; }
        }
        return args.getInt(k);
    }
}
