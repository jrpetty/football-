package com.jrpetty.mcassistant.item;

import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;

import java.util.List;

/**
 * [wpd] A coach ticket: one journey on a coach line between two towns, sold at its stop (entity/Coaches). It says the
 * line, from where and to where, and the day; handed over when its holder boards. A blank one, made at a bench, is a
 * scrap of paper until a line's clerk stamps it.
 */
public class CoachTicketItem extends Item {

    public static final String TICKET = "mca_ticket";

    public CoachTicketItem(Properties properties) {
        super(properties);
    }

    /** A ticket for this journey: the line's firm, the towns, the day. */
    public static ItemStack of(String line, String lineName, String from, String to, long day) {
        ItemStack s = new ItemStack(PressItems.COACH_TICKET.get());
        CompoundTag t = new CompoundTag();
        CompoundTag k = new CompoundTag();
        k.putString("line", line);
        k.putString("name", lineName);
        k.putString("from", from);
        k.putString("to", to);
        k.putLong("day", day);
        t.put(TICKET, k);
        s.set(DataComponents.CUSTOM_DATA, CustomData.of(t));
        return s;
    }

    public static CompoundTag ticketOf(ItemStack s) {
        return s.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getCompound(TICKET);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        CompoundTag k = ticketOf(stack);
        if (k.isEmpty()) {
            lines.add(Component.literal("Not yet stamped by a coach line").withColor(0xA89A7A));
            return;
        }
        lines.add(Component.literal(k.getString("name")).withColor(0xA89A7A));
        lines.add(Component.literal(k.getString("from") + " to " + k.getString("to") + ", day " + k.getLong("day")).withColor(0x8C8C8C));
    }
}
