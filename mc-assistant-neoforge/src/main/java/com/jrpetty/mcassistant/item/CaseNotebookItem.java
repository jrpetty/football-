package com.jrpetty.mcassistant.item;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * [detective] A detective's case notebook: the crime board in your pocket. Used anywhere in a town, it opens the town's
 * board at the case you are working (or the latest), with its clue map, suspects, timeline, evidence and notes.
 */
public class CaseNotebookItem extends Item {

    public CaseNotebookItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!level.isClientSide && player instanceof ServerPlayer sp) {
            com.jrpetty.mcassistant.Guard.run("the case notebook", () -> com.jrpetty.mcassistant.entity.CrimeBoard.open(sp, sp.blockPosition(), -2));
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.literal("Opens the crime board at the case you're working.").withStyle(ChatFormatting.GRAY));
    }
}
