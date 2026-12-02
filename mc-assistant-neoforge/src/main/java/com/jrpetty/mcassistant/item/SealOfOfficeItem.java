package com.jrpetty.mcassistant.item;

import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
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
 * [mayor] The Seal of Office: handed to a player when it is sworn in as a town's leader (entity/MayorDesk.swearIn), with
 * the town's name on it. Used, it opens the Mayor's desk (the town the player leads); for anybody else it is a handsome
 * paperweight.
 */
public class SealOfOfficeItem extends Item {

    public SealOfOfficeItem(Properties properties) {
        super(properties);
    }

    static CompoundTag tag(ItemStack stack) {
        CustomData d = stack.get(DataComponents.CUSTOM_DATA);
        return d == null ? new CompoundTag() : d.copyTag();
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!level.isClientSide && player instanceof ServerPlayer sp) {
            if (com.jrpetty.mcassistant.entity.PlayerLeader.townLedBy(sp.getUUID()) == null) {
                sp.displayClientMessage(Component.literal("A fine seal. It opens the desk of a town's leader, which you are not.").withStyle(ChatFormatting.GRAY), true);
            } else {
                level.playSound(null, player.blockPosition(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.8F, 1.0F);
                com.jrpetty.mcassistant.entity.PlayerLife.open(sp, "desk", null);
            }
        }
        player.swing(hand);
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return !tag(stack).getString("mca_seal_town").isEmpty();
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        CompoundTag t = tag(stack);
        String town = t.getString("mca_seal_townName");
        if (!town.isEmpty()) {
            String title = t.getString("mca_seal_title");
            tooltip.add(Component.literal("The seal of the " + (title.isEmpty() ? "leader" : title) + " of " + town).withStyle(ChatFormatting.GOLD));
        }
        tooltip.add(Component.literal("Use it to open the Mayor's desk").withStyle(ChatFormatting.GRAY));
    }
}
