package com.jrpetty.mcassistant.entity;

import net.minecraft.core.BlockPos;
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
 * [harbour] The Harbour page (a player's page: PlayerLife): the port's status at a glance, then four tabs.
 * <ul>
 * <li><b>Port</b>: its tier and what each tier has, the works under way, and the next tier with the button to fund it (rested
 *     with the reason when it cannot be); "Show me" for the crane, the warehouse, the slip and the berths.</li>
 * <li><b>Ships</b>: the ships in port, under way and due, each with what she is doing, her cargo manifest, her condition and
 *     "Show me"; the sea routes and their passage times.</li>
 * <li><b>Passage</b>: a passage booked on a ship in port bound for another port; a share bought in one of the town's ships;
 *     what your ships and shares have earned, drawn.</li>
 * <li><b>Yard</b>: the ship on the slip and how far along she is; a ship of your own commissioned (each kind, her price, what
 *     she is for, rested with the reason).</li>
 * </ul>
 * Every button is checked again on the server; nothing the client says is believed.
 */
public final class HarbourPage implements PlayerLife.Page {

    @Nullable
    static Villages.Village town(ServerPlayer p, PlayerLife.Ctx c) {
        try {
            if (!c.str("v").isEmpty()) return Villages.get(UUID.fromString(c.str("v")));
        } catch (IllegalArgumentException ignored) { }
        return PlayerLife.here(p);
    }

    /** The status line: the port's tier, ships in, ships due, the works. */
    static String status(ServerLevel level, UUID id) {
        Port.Tier t = Port.tier(id);
        int in = 0, due = 0;
        for (Ships.Ship s : Ships.at(level, id)) {
            if (s.state == Ships.State.MOORED || s.state == Ships.State.CASTING_OFF) in++;
            else if (s.state == Ships.State.AT_SEA || s.state == Ships.State.INBOUND) due++;
        }
        Port.Tier b = Port.building(id);
        return t.title() + " · " + in + (in == 1 ? " ship" : " ships") + " in port · " + due + " due" + (b == null ? "" : " · building " + b.label);
    }

    @Override
    public LifePage build(ServerPlayer p, PlayerLife.Ctx c) {
        ServerLevel level = p.serverLevel();
        Villages.Village v = town(p, c);
        String atSea = Voyages.passageWords(level, p);
        LifePage page = new LifePage("harbour", "The Harbour", atSea != null ? "At sea" : v == null ? "No town near" : Villages.name(v.id()), p.registryAccess());
        if (atSea != null) {
            // Aboard a ship on passage: how far, and the way to be there now.
            page.heading("At sea");
            page.row(new ItemStack(Items.OAK_BOAT), "Your passage", atSea, "")
                .button("Skip the passage", "skip", null, true, "").primary();
            page.text("She sails her course in the world: walk her decks and go below as she goes. Skipped, she is off her port of call at once.", 2);
            if (v == null) return page;
        }
        if (v == null) {
            page.text("There is no town near enough here to have a harbour.", 3);
            return page;
        }
        UUID id = v.id();
        if (Harbours.shore(id) == null) {
            String why = Harbours.noShore(id);
            page.text(why.isEmpty() ? "The town has not looked for a harbour yet: a Stone Age town of ten looks round its shores." : "No harbour: " + why + ".", 3);
            return page;
        }
        page.text(status(level, id), Port.tier(id).ordinal() >= Port.Tier.QUAY.ordinal() ? 1 : 4);
        String tab = c.tab.isEmpty() ? "port" : c.tab;
        page.tab("port", "Port", tab.equals("port"));
        page.tab("ships", "Ships", tab.equals("ships"));
        page.tab("passage", "Passage", tab.equals("passage"));
        page.tab("yard", "Yard", tab.equals("yard"));
        switch (tab) {
            case "ships" -> ships(level, p, v, page);
            case "passage" -> passage(level, p, v, page);
            case "yard" -> yard(level, p, v, page);
            default -> port(level, p, v, page);
        }
        return page;
    }

    private static void port(ServerLevel level, ServerPlayer p, Villages.Village v, LifePage page) {
        UUID id = v.id();
        Port.Tier t = Port.tier(id);
        List<String> tiers = new ArrayList<>();
        for (Port.Tier x : Port.Tier.values()) {
            if (x == Port.Tier.NONE) continue;
            tiers.add((x.ordinal() <= t.ordinal() ? "✔ " : "· ") + x.title() + ": " + x.what + ".");
        }
        page.box("Tier " + t.ordinal() + " of 4", tiers, 4);
        Port.Tier b = Port.building(id);
        if (b != null) {
            int left = Port.leftForTests(level, id, b);
            String d = com.jrpetty.mcassistant.village.Ledger.note(id, Port.DONE);
            page.text("Building " + b.label + ": " + left + " pieces still to lay" + (d == null || d.isEmpty() ? "" : " (" + d + ")") + "; its fund "
                + Port.fund(id) + " coin.", 2);
        }
        Port.Tier n = Port.next(t);
        if (n != null && n.ordinal() >= Port.Tier.QUAY.ordinal()) {
            String why = Port.cannot(level, id, n);
            page.row(new ItemStack(Items.STONE_BRICKS), "Next: " + n.title(), n.what, Port.cost(n) + " coin")
                .button("Fund the works", "fund", LifePage.args("tier", n.name()), why.isEmpty(), why.isEmpty() ? "" : "It wants " + why + ".").primary();
        }
        page.heading("About the harbour");
        show(page, level, id, "The cargo crane", Port.crane(level, id), "crane", new ItemStack(com.jrpetty.mcassistant.item.HarbourItems.CARGO_CRANE_ITEM.get()));
        show(page, level, id, "The warehouse", Port.warehouseDoor(level, id), "warehouse", new ItemStack(Items.CHEST));
        Port.Berth slip = Port.slip(level, id, ShipClass.BRIG);
        show(page, level, id, "The slip", slip == null ? null : slip.origin(), "slip", new ItemStack(Items.SPRUCE_PLANKS));
        for (Port.Berth bb : Port.berths(level, id)) {
            show(page, level, id, "Berth " + (bb.index() + 1) + " (up to " + bb.biggest().article + ")", bb.origin(), "berth" + bb.index(), new ItemStack(Items.OAK_BOAT));
        }
        Harbours.Shore s = Harbours.shore(id);
        if (s != null) show(page, level, id, "The harbour office", s.office(), "office", new ItemStack(Items.LECTERN));
    }

    private static void show(LifePage page, ServerLevel level, UUID id, String label, @Nullable BlockPos at, String key, ItemStack icon) {
        boolean on = at != null && level.getBlockState(at).isAir() == false || at != null && key.startsWith("berth");
        String why = at == null ? "The town has not built it yet." : on ? "" : "It has not been built yet.";
        page.row(icon, label, at == null ? "not built" : at.getX() + ", " + at.getY() + ", " + at.getZ(), "")
            .button("Show me", "show", at == null ? null : LifePage.args("x", at.getX(), "y", at.getY(), "z", at.getZ(), "l", label), at != null, why);
    }

    private static void ships(ServerLevel level, ServerPlayer p, Villages.Village v, LifePage page) {
        page.heading("In port, under way and due");
        boolean any = false;
        for (Ships.Ship s : Ships.all(level)) {
            UUID id = v.id();
            if (!id.equals(s.port) && !id.equals(s.home) && !id.equals(s.dest)) continue;
            if (s.state == Ships.State.WRECKED) continue;
            any = true;
            BlockPos at = s.blocks() || s.state == Ships.State.INBOUND ? Ships.place(s, s.plan().wheel[0], 0, s.plan().mainDeck + 1) : null;
            ShipEntity e = Ships.entity(level, s);
            if (e != null) at = e.blockPosition().above(s.plan().mainDeck + 1);
            page.row(new ItemStack(Items.OAK_BOAT), s.name + " · " + s.kind.title(), Ships.doing(level, s) + "; condition " + s.condition + "%",
                s.home.equals(id) ? "" : "of " + Villages.name(s.home))
                .button("Show me", "show", at == null ? null : LifePage.args("x", at.getX(), "y", at.getY(), "z", at.getZ(), "l", s.name), at != null,
                    "She is at sea, out of sight of land.");
            String m = Ships.manifest(s);
            page.text("  Manifest: " + (m.isEmpty() ? "nothing aboard" : m) + ".", 2);
        }
        if (!any) page.text("No ships in port or due just now.", 2);
        List<String> routes = Voyages.routeLines(level, v);
        if (!routes.isEmpty()) {
            page.heading("Sea routes");
            for (String r : routes) if (!r.startsWith("H|")) page.text(r.substring(2), r.startsWith("M|") ? 2 : 4);
        }
    }

    private static void passage(ServerLevel level, ServerPlayer p, Villages.Village v, LifePage page) {
        UUID id = v.id();
        page.heading("Book a passage");
        boolean any = false;
        for (Ships.Ship s : Ships.at(level, id)) {
            if (s.state != Ships.State.MOORED || s.kind == ShipClass.SMACK) continue;
            any = true;
            boolean booked = s.passengers.containsKey(p.getUUID());
            String why = s.dest == null ? "She has no voyage planned yet." : booked ? "You are booked on her already." : "";
            int fare = s.dest == null ? 0 : Voyages.fare(level, id, s.dest);
            page.row(new ItemStack(Items.OAK_BOAT), s.name, s.dest == null ? "no voyage planned" : "bound for " + Villages.name(s.dest), fare + " coin")
                .button("Book passage", "book", LifePage.args("ship", s.id.toString()), why.isEmpty(), why);
        }
        if (!any) page.text("No ship in port to sail in.", 2);
        page.text("Be on her deck when she casts off: you sail with her to her port of call, and walk her decks as she goes.", 2);
        page.heading("Shares in the town's ships");
        boolean shares = false;
        for (Ships.Ship s : Ships.of(level, id)) {
            if (s.owner != null || s.state == Ships.State.WRECKED) continue;
            shares = true;
            String why = ShipShares.cannot(s, p);
            Integer mine = s.shares.get(p.getUUID());
            page.row(new ItemStack(Items.PAPER), s.name, (mine == null ? "you hold none" : "you hold " + mine + " in the hundred") + "; earned " + s.earned + " coin",
                ShipShares.sharePrice(s) + " coin").button("Buy a tenth", "share", LifePage.args("ship", s.id.toString()), why.isEmpty(), why);
        }
        if (!shares) page.text("The town has no ships of its own yet.", 2);
        boolean own = false;
        for (Ships.Ship s : Ships.all(level)) {
            if (!p.getUUID().equals(s.owner) || s.state == Ships.State.WRECKED) continue;
            if (!own) page.heading("Your own ships (your business)");
            own = true;
            String bk = ShipBooks.words(level, s);
            page.row(new ItemStack(Items.OAK_BOAT), s.name + " · " + s.kind.title(), bk.isEmpty() ? "her books open at her first takings" : "her books: " + bk, "");
        }
        if (own) page.text("Her takings, wages and keep are in her books as a business of " + "the town's: draw her profit there (the Business Core, the town's books' Businesses page); the profits tax is the town's.", 2);
        int owed = ShipShares.owed(level, p.getUUID());
        page.row(new ItemStack(com.jrpetty.mcassistant.McAssistantMod.VILLAGE_COIN.get()), "Your earnings from the sea", owed + " coin waiting", "")
            .button("Draw them", "draw", null, owed > 0, "Nothing is owed you yet.");
    }

    private static void yard(ServerLevel level, ServerPlayer p, Villages.Village v, LifePage page) {
        UUID id = v.id();
        page.heading("On the slip");
        boolean any = false;
        for (Ships.Ship s : Ships.of(level, id)) {
            if (s.state != Ships.State.YARD) continue;
            any = true;
            page.bar(s.name + " (" + s.kind.label + (s.owner == null ? "" : ", " + s.ownerName + "'s") + ")", Shipyard.progress(s) / 100.0, Shipyard.progress(s) + "%");
        }
        if (!any) page.text("The slip is empty.", 2);
        page.heading("Commission a ship of your own");
        for (ShipClass k : ShipClass.values()) {
            if (!k.built()) continue;
            String why = Shipyard.cannot(level, id, k);
            page.row(new ItemStack(k == ShipClass.SMACK ? Items.COD : Items.OAK_BOAT), k.title(), k.purpose + "; crew " + k.crew + ", " + k.holds + " holds",
                k.coins + " coin").button("Commission", "commission", LifePage.args("kind", k.name()), why.isEmpty(), why.isEmpty() ? "" : "Not now: " + why + ".");
        }
        page.text("Your own ship is yours: her earnings are paid to you, and you may take her out from her wheel.", 2);
    }

    @Nullable
    @Override
    public String act(ServerPlayer p, PlayerLife.Ctx c, String action, CompoundTag args) {
        ServerLevel level = p.serverLevel();
        if (action.equals("skip")) {
            String no = Voyages.skip(level, p);
            return no.isEmpty() ? "The passage passes: her port of call is off the bow." : "!" + no + ".";
        }
        Villages.Village v = town(p, c);
        if (v == null) return "!No town near.";
        UUID id = v.id();
        switch (action) {
            case "show" -> {
                if (!args.contains("x")) return "!Nothing to show.";
                PlayerLife.mark(p, new BlockPos(args.getInt("x"), args.getInt("y"), args.getInt("z")), args.getString("l"));
                return "Marked " + args.getString("l") + ": follow the arrow at the top of your screen.";
            }
            case "fund" -> {
                Port.Tier t;
                try { t = Port.Tier.valueOf(args.getString("tier")); } catch (IllegalArgumentException e) { return "!No such tier."; }
                String why = Port.cannot(level, id, t);
                if (!why.isEmpty()) return "!It wants " + why + ".";
                if (!Civics.takeCoins(p, Port.cost(t))) return "!The works want " + Port.cost(t) + " coin.";
                String no = Port.fund(level, id, t, p.getName().getString(), false);
                return no.isEmpty() ? "The works on " + t.label + " are begun, with your coin." : "!" + no;
            }
            case "book" -> {
                Ships.Ship s = Ships.get(level, uuid(args.getString("ship")));
                if (s == null || s.dest == null) return "!She has no voyage planned.";
                String no = Voyages.book(level, p, id, s.dest);
                return no.isEmpty() ? "Booked aboard " + s.name + " for " + Villages.name(s.dest) + ". Be on her deck when she casts off." : "!" + no + ".";
            }
            case "share" -> {
                Ships.Ship s = Ships.get(level, uuid(args.getString("ship")));
                if (s == null) return "!No such ship.";
                String no = ShipShares.buy(level, s, p);
                return no.isEmpty() ? "You hold a tenth more of " + s.name + "." : "!" + no + ".";
            }
            case "draw" -> {
                int n = ShipShares.draw(level, p);
                return n > 0 ? "Drawn: " + n + " coin." : "!Nothing is owed you.";
            }
            case "commission" -> {
                ShipClass k = ShipClass.byName(args.getString("kind"));
                if (k == null) return "!No such ship.";
                String[] why = new String[1];
                Ships.Ship s = Shipyard.order(level, id, k, p, why);
                return s == null ? "!Not now: " + why[0] + "." : "Her keel is laid: " + s.name + ", " + k.article + ", is yours.";
            }
            default -> {
                return null;
            }
        }
    }

    @Nullable
    private static UUID uuid(String s) {
        try {
            return UUID.fromString(s);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
