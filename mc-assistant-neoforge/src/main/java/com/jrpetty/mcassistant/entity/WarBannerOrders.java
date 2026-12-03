package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.net.BattleAskPayload;
import com.jrpetty.mcassistant.net.BattleScreenPayload;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Locale;

/**
 * [battle] The War Banner's asks, on the server: the page opened (and again while it is open), an order given from it, a
 * company joined, a past war's after-action report. Every answer goes back as the page again, its status line saying
 * what was done or why not.
 */
public final class WarBannerOrders {

    private WarBannerOrders() {}

    public static void ask(ServerPlayer p, BattleAskPayload a) {
        if (a.action().equals("bar")) {                                        // [warcommand] the war bar's quick options: the answer on the hotbar
            String w = WarBar.act(p, a.company(), a.arg());
            if (!w.isEmpty()) p.displayClientMessage(Component.literal(w).withStyle(ChatFormatting.GOLD), true);
            if (!w.isEmpty()) p.sendSystemMessage(Component.literal("[War] " + w).withStyle(ChatFormatting.GOLD));
            return;
        }
        String said = "";
        switch (a.action()) {
            case "order" -> {
                Companies.Order o;
                try {
                    o = Companies.Order.valueOf(a.arg().toUpperCase(Locale.ROOT));
                } catch (IllegalArgumentException e) {
                    o = null;
                }
                if (o == null) said = "No such order.";
                else {
                    boolean placed = o == Companies.Order.MOVE || o == Companies.Order.VOLLEY || o == Companies.Order.FALL_BACK || o == Companies.Order.FIRE_AT
                        || o == Companies.Order.CHARGE && (a.x() != 0 || a.z() != 0);
                    BlockPos at = placed ? new BlockPos(a.x(), (int) Companies.groundY(p.serverLevel(), a.x() + 0.5, a.z() + 0.5), a.z()) : null;
                    said = WarCommand.order(p, a.company(), o, at, a.fire());
                }
            }
            case "join" -> said = WarCommand.join(p, a.company());
            // [warcommand] The commander's orders (the army, or one company of it), its formation, and the war chest's levers.
            case "command", "formation", "fund", "levy", "muster", "hire", "purse", "veterans" -> said = command(p, a);
            case "council" -> said = WarCommand.council(p, a.arg());                // a leader's council of war on a rival
            case "choose" -> {                                                 // the company the banner points for, and its fire box
                for (net.minecraft.world.InteractionHand h : net.minecraft.world.InteractionHand.values()) {
                    net.minecraft.world.item.ItemStack s = p.getItemInHand(h);
                    if (s.getItem() instanceof com.jrpetty.mcassistant.item.WarBannerItem) com.jrpetty.mcassistant.item.WarBannerItem.choose(s, a.company(), a.fire());
                }
            }
            default -> { }
        }
        CompoundTag page = WarCommand.screen(p);
        if (!said.isEmpty()) page.putString("said", said);
        if (a.action().equals("report")) page.putInt("report", (int) WarBooks.num(a.arg(), -1));
        PacketDistributor.sendToPlayer(p, new BattleScreenPayload(page));
        if (!said.isEmpty() && a.action().equals("order")) p.displayClientMessage(Component.literal(said).withStyle(ChatFormatting.GOLD), true);
    }

    /**
     * [warcommand] The Command and Pay chest pages' asks: an order ({@code arg} "ORDER" or "ORDER|SECTION", to {@code company}
     * or the whole army, a place in x, z where it wants one), a formation, and the chest's levers (set coin aside, the levy,
     * the muster's size, sellswords, the leader's own purse, the veterans). The army's orders are its leader's (or an
     * operator's); a company's, whoever may command that company.
     */
    static String command(ServerPlayer p, BattleAskPayload a) {
        net.minecraft.server.level.ServerLevel level = p.serverLevel();
        java.util.UUID town = WarCommand.commandsFor(p);
        java.util.UUID led = com.jrpetty.mcassistant.entity.PlayerLeader.townLedBy(p.getUUID());
        if (town == null) town = led;
        if (town == null) return "You lead no town and fight for none: nobody here takes your orders.";
        boolean leads = p.hasPermissions(2) || PlayerLeader.leads(town, p.getUUID());
        String name = p.getGameProfile().getName();
        String arg = a.arg();
        switch (a.action()) {
            case "command" -> {
                String[] parts = arg.split("\\|");
                WarOrders.Order o;
                WarOrders.Section sec = null;
                try {
                    o = WarOrders.Order.valueOf(parts[0].toUpperCase(Locale.ROOT));
                    if (parts.length > 1 && !parts[1].isEmpty()) sec = WarOrders.Section.valueOf(parts[1].toUpperCase(Locale.ROOT));
                } catch (IllegalArgumentException e) {
                    return "No such order.";
                }
                String co = a.company();
                if (co.isEmpty() && !leads) return "Only " + Villages.name(town) + "'s leader orders the whole army; choose your own company.";
                if (!co.isEmpty()) {
                    Companies.Company c = Companies.byId(co);
                    if (c == null) return "That company is no longer in the field.";
                    String why = WarCommand.mayCommand(p, c);
                    if (why != null) return "Not yours: " + why + ".";
                }
                BlockPos at = a.x() != 0 || a.z() != 0 ? new BlockPos(a.x(), (int) Companies.groundY(level, a.x() + 0.5, a.z() + 0.5), a.z()) : null;
                return WarOrders.give(level, town, o, co.isEmpty() ? null : co, sec, at, name, true).words();
            }
            case "formation" -> {
                if (!leads) return "Only " + Villages.name(town) + "'s leader chooses how the army draws up.";
                try {
                    return WarOrders.formation(level, town, com.jrpetty.mcassistant.village.BattleModel.Formation.valueOf(arg.toUpperCase(Locale.ROOT)), name);
                } catch (IllegalArgumentException e) {
                    return "No such formation.";
                }
            }
            default -> { }
        }
        if (led == null && !p.hasPermissions(2)) return "The war chest is the town's: only its leader sets it.";
        java.util.UUID chestTown = led != null ? led : town;
        int n = (int) WarBooks.num(arg, 0);
        return switch (a.action()) {
            case "fund" -> {
                int was = WarChest.chest(chestTown), now = WarChest.fund(chestTown, n);
                yield n >= 0 ? (now - was) + "c set aside for the war: " + now + "c in the war chest." : "The war chest: " + now + "c.";
            }
            case "levy" -> {
                WarChest.levy(chestTown, n);
                yield WarChest.levy(chestTown) == 0 ? "No militia levy." : "A militia levy of " + WarChest.levy(chestTown) + "c a head a day while the town is at war (about "
                    + WarChest.levyYield(chestTown) + "c a day).";
            }
            case "muster" -> {
                WarChest.musterSize(chestTown, n);
                yield n <= 0 ? "The muster: everybody who will go, up to what the town can field." : "The muster: " + n + " at most. " + WarChest.bill(level, Villages.get(chestTown), n).line() + ".";
            }
            case "hire" -> WarChest.hire(level, chestTown, n);
            case "purse" -> {
                boolean on = arg.equals("on");
                WarChest.purse(chestTown, on ? p.getUUID() : null);
                yield on ? "The army is paid out of your own purse first, then the chest, then the treasury." : "The army is paid out of the war chest and the treasury.";
            }
            case "veterans" -> WarChest.veteransDecided(level, chestTown, arg.equals("keep"));
            default -> "";
        };
    }

    /** The War Banner pointed: sneaking at a block, the chosen company moves there; else the archers volley at it. */
    public static String pointed(ServerPlayer p, String company, BlockPos at, boolean sneaking, boolean fire) {
        if (company == null || company.isEmpty()) return "Choose a company first: open the War Banner (use it in the air).";
        Companies.Company c = Companies.byId(company);
        if (c == null) return "That company is no longer in the field.";
        Companies.Order o = sneaking ? Companies.Order.MOVE : c.kind == Companies.Kind.ARCHERS ? Companies.Order.VOLLEY : Companies.Order.CHARGE;
        return WarCommand.order(p, company, o, at, fire);
    }
}
