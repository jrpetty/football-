package com.jrpetty.mcassistant.item;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;

import java.util.List;

/**
 * [mayor] The Campaign Poster: set down on the ground in a town by one standing in its election (for its leader or its
 * council), it puts up a sign with the candidate's name, office and promise in its colour, a banner beside it, and the
 * folk who pass lean a little its way (entity/CampaignTrail.placePoster). Six to a candidate a campaign.
 */
public class CampaignPosterItem extends Item {

    public CampaignPosterItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        if (ctx.getLevel().isClientSide) return InteractionResult.SUCCESS;
        if (!(ctx.getLevel() instanceof ServerLevel level) || !(ctx.getPlayer() instanceof ServerPlayer p)) return InteractionResult.PASS;
        String said = com.jrpetty.mcassistant.entity.CampaignTrail.placePoster(level, p, ctx.getClickedPos(), ctx.getClickedFace());
        boolean ok = !said.startsWith("!");
        p.displayClientMessage(Component.literal(ok ? said : said.substring(1)).withStyle(ok ? ChatFormatting.GOLD : ChatFormatting.GRAY), true);
        if (ok && !p.getAbilities().instabuild) ctx.getItemInHand().shrink(1);
        return ok ? InteractionResult.CONSUME : InteractionResult.FAIL;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.literal("Set it down in a town where you're standing for office").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.literal("Six to a candidate; down after the count").withStyle(ChatFormatting.DARK_GRAY));
    }
}
