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

    /** The War Banner pointed: sneaking at a block, the chosen company moves there; else the archers volley at it. */
    public static String pointed(ServerPlayer p, String company, BlockPos at, boolean sneaking, boolean fire) {
        if (company == null || company.isEmpty()) return "Choose a company first: open the War Banner (use it in the air).";
        Companies.Company c = Companies.byId(company);
        if (c == null) return "That company is no longer in the field.";
        Companies.Order o = sneaking ? Companies.Order.MOVE : c.kind == Companies.Kind.ARCHERS ? Companies.Order.VOLLEY : Companies.Order.CHARGE;
        return WarCommand.order(p, company, o, at, fire);
    }
}
