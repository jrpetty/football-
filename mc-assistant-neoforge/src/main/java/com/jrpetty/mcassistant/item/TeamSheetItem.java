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
 * [sports6] The team sheet: a page to keep a team on. Right-click it to open the team's page (client/TeamScreen): start a
 * team (its name, its colours, its game), ask folk friends and other players to play for it, set who plays where and who
 * starts, see its record and the league, and challenge another side to a match (entity/SportTeams).
 */
public class TeamSheetItem extends Item {

    public TeamSheetItem(Item.Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        if (!level.isClientSide && player instanceof ServerPlayer sp) com.jrpetty.mcassistant.entity.SportTeams.openPage(sp);
        return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand), level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext ctx, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.literal("Right-click: your team, its players, its record and the league.").withStyle(ChatFormatting.GRAY));
    }
}
