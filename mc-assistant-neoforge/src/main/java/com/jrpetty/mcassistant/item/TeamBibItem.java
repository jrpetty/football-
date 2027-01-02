package com.jrpetty.mcassistant.item;

import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterial;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

/**
 * [sports6] A team bib: a woollen vest worn over the shirt in a match, dyed in the team's colour (any dye, as leather is
 * dyed). A player in a team wears it to be told from the other side; the folk wear their team's colours in a match on
 * their own (entity/SportTeams: the kit shown on them).
 */
public class TeamBibItem extends ArmorItem {

    public TeamBibItem(Holder<ArmorMaterial> material, ArmorItem.Type type, Item.Properties properties) {
        super(material, type, properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext ctx, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.literal("Dye it in your team's colour; wear it in a match.").withStyle(ChatFormatting.GRAY));
    }
}
