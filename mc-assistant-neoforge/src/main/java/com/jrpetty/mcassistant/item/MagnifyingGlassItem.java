package com.jrpetty.mcassistant.item;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * [detective] A magnifying glass: brass and glass on a turned handle. Used, it picks out every trace of a crime within
 * sixteen blocks for a few seconds (a glint over each print, drop, scrap or note, and which way a trail runs) and says
 * how many there are and of what. Anybody can make one; a detective lives by it.
 */
public class MagnifyingGlassItem extends Item {

    public MagnifyingGlassItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!level.isClientSide && level instanceof ServerLevel sl && player instanceof ServerPlayer sp) {
            com.jrpetty.mcassistant.Guard.run("the magnifying glass", () -> com.jrpetty.mcassistant.entity.Breadcrumbs.magnify(sl, sp));
            player.getCooldowns().addCooldown(this, 40);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.literal("Use it to pick out the traces of a crime nearby.").withStyle(ChatFormatting.GRAY));
    }
}
