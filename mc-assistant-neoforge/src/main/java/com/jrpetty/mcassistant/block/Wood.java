package com.jrpetty.mcassistant.block;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.state.properties.EnumProperty;

import javax.annotation.Nullable;
import java.util.Locale;

/**
 * [social] The woods the street furniture is made in (StreetItems): the same bench in oak, spruce or cherry, as the
 * planks it was made of. Kept on the block (its "wood" state) and on the item (the game's block_state component, set by
 * the recipe of that wood's planks), so a spruce bench is set down spruce and picked up spruce. The town lays its own in
 * the wood its stores hold (entity/TownWood).
 */
public enum Wood implements StringRepresentable {
    OAK, SPRUCE, BIRCH, JUNGLE, ACACIA, DARK_OAK, MANGROVE, CHERRY, BAMBOO, CRIMSON, WARPED;

    public static final EnumProperty<Wood> PROPERTY = EnumProperty.create("wood", Wood.class);

    private final String name = name().toLowerCase(Locale.ROOT);

    @Override
    public String getSerializedName() {
        return name;
    }

    /** "Dark oak", for a thing's name. */
    public String words() {
        String w = name.replace('_', ' ');
        return Character.toUpperCase(w.charAt(0)) + w.substring(1);
    }

    /** This wood's planks. */
    public Item planks() {
        return BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.withDefaultNamespace(name + "_planks"));
    }

    /** The wood called this ("spruce"), or null if it is none of these (pale oak, a modded tree). */
    @Nullable
    public static Wood named(@Nullable String s) {
        if (s == null) return null;
        for (Wood w : values()) if (w.name.equals(s)) return w;
        return null;
    }
}
