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
 * [wpc-risk] Insurance (page "insurance"): the player's cover in a town, and the town's offices.
 * <ul>
 * <li><b>Your cover.</b> Each policy: what it covers and against what, the sum, the week's premium, the excess, the office,
 *     the claims made on it and what they paid; give it up.</li>
 * <li><b>Get a quote.</b> Every house the player owns (buildings and contents) and the home it rents (contents): the premium
 *     the office asks and why (the walls, a forge beside timber, the fires and floods, the burglaries, the war); insure it.</li>
 * <li><b>Claims.</b> The player's claims, and the town's lately: the peril, the loss, what was paid, by whom.</li>
 * <li><b>The offices.</b> The town's insurers: policies, premiums in this week, the till they meet claims from.</li>
 * </ul>
 * Reached from the bank's counter (its Insurance section), Your life in town, and Everything you can do.
 */
public final class InsurancePage implements PlayerLife.Page {

    @Override
    public LifePage build(ServerPlayer p, PlayerLife.Ctx c) {
        ServerLevel level = p.serverLevel();
        Villages.Village v = PlayerLife.here(p);
        if (v == null) {
            LifePage page = new LifePage("insurance", "Insurance", "No town near", p.registryAccess());
            page.text("Cover is written by a town's insurer. Walk into a town and open this again.", 4);
            return page;
        }
        UUID id = v.id();
        long day = Insurance.today(level);
        Insurance.Insurer ins = Insurance.insurer(id, day);
        List<CompoundTag> mine = new ArrayList<>();
        for (CompoundTag pol : Insurance.playerPolicies(id, p.getUUID())) if (!pol.getBoolean("lapsed")) mine.add(pol);
        LifePage page = new LifePage("insurance", "Insurance in " + Villages.name(id), ins == null ? "Nobody writes cover here yet"
            : mine.size() + (mine.size() == 1 ? " policy" : " policies") + " of yours; cover from " + ins.name(), p.registryAccess());
        if (c.tab.isEmpty()) c.tab = mine.isEmpty() ? "quote" : "cover";
        page.tab("cover", "Your cover", c.tab.equals("cover")).tab("quote", "Get a quote", c.tab.equals("quote"))
            .tab("claims", "Claims", c.tab.equals("claims")).tab("offices", "The offices", c.tab.equals("offices"));
        PropertyBook.confirmBox(page, c);
        switch (c.tab) {
            case "quote" -> quoteTab(level, p, v, page, ins);
            case "claims" -> claimsTab(p, id, page);
            case "offices" -> officesTab(level, id, page, ins);
            default -> coverTab(p, id, page, mine);
        }
        page.buttons().button("Your home", "home", null).button("Back", "life", null);
        return page;
    }

    void coverTab(ServerPlayer p, UUID id, LifePage page, List<CompoundTag> mine) {
        PropertyBook.hint(p, page, "insurance.cover", "Your policies. The premium comes out of your pack or account each week; let it go unpaid three days and the "
            + "policy lapses. A claim is seen by the office's adjuster the morning after, and paid into your account less the excess.");
        if (mine.isEmpty()) {
            page.text("You hold no policies here. A quote is on the next tab.", 4);
            return;
        }
        page.heading("Your policies");
        int week = 0;
        for (CompoundTag pol : mine) {
            Insurance.Cover cv = Insurance.Cover.named(pol.getString("cover"));
            week += pol.getInt("premium");
            page.row(new ItemStack(cv == Insurance.Cover.CONTENTS ? Items.CHEST : Items.BRICKS), Insurance.capital(cv == null ? "cover" : cv.word) + ": " + pol.getString("what"),
                    (cv == null ? "" : "Against " + cv.perils + ". ") + pol.getInt("sum") + "c of cover; excess a tenth of a claim (" + pol.getInt("excess") + "c at most); with " + pol.getString("insurerName")
                        + "; next premium day " + (pol.getLong("due") + 1) + "; " + pol.getInt("claims") + " claims, " + pol.getInt("paidOut") + "c paid"
                        + (pol.getString("why").isEmpty() ? "" : ". Priced on: " + pol.getString("why")), pol.getInt("premium") + "c/wk")
                .button("Give it up", "cancel", LifePage.args("policy", pol.getInt("id")));
        }
        page.text("All told: " + week + "c a week in premiums.", 0);
    }

    void quoteTab(ServerLevel level, ServerPlayer p, Villages.Village v, LifePage page, @Nullable Insurance.Insurer ins) {
        UUID id = v.id();
        PropertyBook.hint(p, page, "insurance.quote", "The office prices each house by what it can see: timber walls cost more to cover than stone, a lit forge "
            + "with timber beside it more again, and past fires, floods, burglaries nearby and a war all add to it. A quarter on top is its costs and profit.");
        if (ins == null) {
            page.text("No insurer has opened here, and the town's mutual waits for a bank. A folk may open an insurance office when the town wants one; "
                + "you can charter one yourself at the hall.", 2);
            return;
        }
        page.text("Cover is written by " + ins.name() + ", " + Businesses.pence(Insurance.reserves(id, ins)) + " in reserve to meet claims.", 0);
        int shown = 0;
        for (Homes.Home h : Homes.homes(id).values()) {
            for (Insurance.Cover cv : new Insurance.Cover[]{ Insurance.Cover.BUILDING, Insurance.Cover.CONTENTS }) {
                if (!Insurance.insurable(id, h, p.getUUID(), cv)) continue;
                shown++;
                boolean have = Insurance.policyOn(id, h.anchor, cv) != null;
                Insurance.Quote q = Insurance.quote(level, id, h, cv);
                List<String> lines = new ArrayList<>(q.risk().why());
                if (lines.isEmpty()) lines.add("nothing out of the way");
                page.row(new ItemStack(cv == Insurance.Cover.CONTENTS ? Items.CHEST : Items.BRICKS), Insurance.capital(cv.word) + ": " + q.what(),
                        "Against " + cv.perils + ". " + q.sum() + "c of cover, excess a tenth of a claim. Priced on: " + String.join(", ", lines), q.premium() + "c/wk")
                    .button("Insure it", "buy", LifePage.args("at", h.anchor.asLong(), "cover", cv.name()), !have, "Insured already");
            }
        }
        if (shown == 0) page.text("You own no house here, and rent none. Buy or rent one on the Home page, then insure it here.", 4);
    }

    void claimsTab(ServerPlayer p, UUID id, LifePage page) {
        List<CompoundTag> mine = Insurance.claimsOf(id, p.getUUID());
        page.heading("Your claims");
        if (mine.isEmpty()) page.text("None. Long may it last.", 4);
        for (CompoundTag c : mine) page.text("Day " + (c.getLong("day") + 1) + ": " + c.getString("peril") + ", " + c.getInt("loss") + "c lost, " + c.getInt("paid") + "c paid by "
            + c.getString("insurer") + ". " + c.getString("note"), c.getInt("paid") > 0 ? 1 : 2);
        page.heading("The town's claims lately");
        List<CompoundTag> all = Insurance.claimsOf(id, null);
        if (all.isEmpty()) page.text("None on the books yet.", 4);
        for (int i = 0; i < all.size() && i < 10; i++) {
            CompoundTag c = all.get(i);
            page.text("Day " + (c.getLong("day") + 1) + ": " + c.getString("holder") + ", " + c.getString("peril") + "; " + c.getInt("paid") + "c paid by " + c.getString("insurer"), 0);
        }
    }

    void officesTab(ServerLevel level, UUID id, LifePage page, @Nullable Insurance.Insurer ins) {
        page.heading("The town's insurers");
        for (String s : Insurance.officeLines(level, id)) page.text(s, 0);
        page.text(ins == null ? "Nobody writes new cover just now." : "New cover goes to " + ins.name() + ".", ins == null ? 2 : 1);
        page.text("An office that cannot meet its claims pays each claimant a share of what it has and goes under; its policies lapse.", 4);
    }

    @Nullable
    @Override
    public String act(ServerPlayer p, PlayerLife.Ctx c, String action, CompoundTag args) {
        String common = PropertyBook.common(p, c, action, args, this);
        if (common != null) return common;
        ServerLevel level = p.serverLevel();
        Villages.Village v = PlayerLife.here(p);
        if (v == null) return "!No town near.";
        UUID id = v.id();
        switch (action) {
            case "buy" -> {
                Insurance.Cover cv = Insurance.Cover.named(args.getString("cover"));
                if (cv == null) return "!Insure what?";
                Homes.Home h = Homes.homes(id).get(args.getLong("at"));
                if (h == null) return "!That house isn't on the books.";
                Insurance.Quote q = Insurance.quote(level, id, h, cv);
                if (!args.getBoolean("sure")) {
                    return PropertyBook.ask(c, "buy", LifePage.args("at", args.getLong("at"), "cover", cv.name()), "Insure " + q.what() + " (" + cv.word + ") for "
                        + q.sum() + "c at " + q.premium() + "c a week, the first week now, an excess of a tenth of any claim (" + q.excess() + "c at most)?", "Insure it");
                }
                String said = Insurance.playerBuys(level, p, id, args.getLong("at"), cv);
                if (!said.startsWith("!")) c.tab = "cover";
                return said;
            }
            case "cancel" -> {
                if (!args.getBoolean("sure")) {
                    return PropertyBook.ask(c, "cancel", LifePage.args("policy", args.getInt("policy")), "Give up this policy? The week paid is not returned, "
                        + "and nothing that happens from today is covered.", "Give it up");
                }
                return Insurance.playerCancels(level, p, id, args.getInt("policy"));
            }
            case "home" -> { PlayerLife.open(p, "home", null); return "#open:"; }
            case "life" -> { PlayerLife.open(p, "life", null); return "#open:"; }
            default -> { return "!"; }
        }
    }
}
