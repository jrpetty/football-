package com.jrpetty.mcassistant.item;

import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * [wpd] The newspaper: one day's issue of a town's paper, the whole of it inside (its masthead, headline, columns, adverts
 * and letters), as the press printed it (entity/Press.compose). Use it and it opens, laid out as a paper is
 * (client/NewspaperScreen). A blank one (made at a bench of paper and an ink sac) is yesterday's news: nothing in it.
 */
public class NewspaperItem extends Item {

    /** The issue's key in the item's data. */
    public static final String ISSUE = "mca_issue";

    public NewspaperItem(Properties properties) {
        super(properties);
    }

    /** A copy holding this issue. */
    public static ItemStack of(CompoundTag issue) {
        ItemStack s = new ItemStack(PressItems.NEWSPAPER.get());
        CompoundTag t = new CompoundTag();
        t.put(ISSUE, issue.copy());
        s.set(DataComponents.CUSTOM_DATA, CustomData.of(t));
        return s;
    }

    /** The issue a copy holds (empty for a blank). */
    public static CompoundTag issueOf(ItemStack s) {
        CompoundTag t = s.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        return t.getCompound(ISSUE);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack held = player.getItemInHand(hand);
        if (!level.isClientSide && player instanceof ServerPlayer sp) com.jrpetty.mcassistant.entity.PressDesk.read(sp, issueOf(held));
        return InteractionResultHolder.sidedSuccess(held, level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        CompoundTag i = issueOf(stack);
        if (i.isEmpty()) {
            lines.add(Component.literal("Yesterday's news: nothing in it").withColor(0xA89A7A));
            return;
        }
        lines.add(Component.literal(i.getString("name") + ", day " + i.getLong("day")).withColor(0xA89A7A));
        lines.add(Component.literal(i.getString("headline")).withColor(0x8C8C8C));
    }
}
