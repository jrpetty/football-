package com.jrpetty.mcassistant.item;

import com.jrpetty.mcassistant.block.FurnitureBlock;
import com.jrpetty.mcassistant.block.ParasolBlock;
import com.jrpetty.mcassistant.block.Wood;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.block.Block;

import java.util.List;

/**
 * [social] A piece of street furniture as it is carried: its wood or its colour (the block's own state, set by its
 * recipe) in its name, "Spruce Park Bench", "Red Parasol", and set down just as it was made.
 */
public class FurnitureItem extends BlockItem {

    private final String tip;

    public FurnitureItem(Block block, Properties p, String tip) {
        super(block, p);
        this.tip = tip;
    }

    /** The wood of this piece (oak, if nothing says otherwise). */
    public static Wood wood(ItemStack s) {
        return FurnitureBlock.on(s, Wood.PROPERTY, Wood.OAK);
    }

    /** The colour of this parasol (white, if nothing says otherwise). */
    public static DyeColor colour(ItemStack s) {
        return FurnitureBlock.on(s, ParasolBlock.COLOUR, DyeColor.WHITE);
    }

    @Override
    public Component getName(ItemStack s) {
        if (getBlock().defaultBlockState().hasProperty(Wood.PROPERTY)) {
            return Component.literal(wood(s).words() + " ").append(super.getName(s));
        }
        if (getBlock().defaultBlockState().hasProperty(ParasolBlock.COLOUR)) {
            return Component.literal(ParasolBlock.words(colour(s)) + " ").append(super.getName(s));
        }
        return super.getName(s);
    }

    @Override
    public void appendHoverText(ItemStack s, TooltipContext ctx, List<Component> lines, TooltipFlag flag) {
        if (!tip.isEmpty()) lines.add(Component.literal(tip).withStyle(ChatFormatting.GRAY));
    }
}
