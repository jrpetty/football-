package com.jrpetty.mcassistant.client;

import com.jrpetty.mcassistant.McAssistantMod;
import com.jrpetty.mcassistant.block.ParasolBlock;
import com.jrpetty.mcassistant.block.Wood;
import com.jrpetty.mcassistant.item.FurnitureItem;
import com.jrpetty.mcassistant.item.StreetItems;
import net.minecraft.client.renderer.BiomeColors;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;
import net.neoforged.neoforge.registries.DeferredItem;

/**
 * [social] The client's side of the street furniture (item/StreetItems): each piece in the hand in its own wood or colour
 * (the "variant" property its item models switch on: the wood's or the dye's place in its list, over a hundred), and the
 * drinking fountain's basin in the water's own colour.
 */
@EventBusSubscriber(modid = McAssistantMod.MODID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class StreetClient {

    private StreetClient() {}

    static final ResourceLocation VARIANT = ResourceLocation.fromNamespaceAndPath(McAssistantMod.MODID, "variant");
    static final int WATER = 0x3F76E4;

    @SubscribeEvent
    public static void onSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            for (DeferredItem<FurnitureItem> it : StreetItems.allItems()) {
                ItemProperties.register(it.get(), VARIANT, (stack, level, entity, seed) -> variant(stack) / 100.0F);
            }
        });
    }

    /** Which of its woods (or, for the parasol, its colours) a piece is: its place in the list. */
    static int variant(ItemStack s) {
        if (!(s.getItem() instanceof FurnitureItem fi)) return 0;
        var st = fi.getBlock().defaultBlockState();
        if (st.hasProperty(Wood.PROPERTY)) return FurnitureItem.wood(s).ordinal();
        if (st.hasProperty(ParasolBlock.COLOUR)) return FurnitureItem.colour(s).ordinal();
        return 0;
    }

    @SubscribeEvent
    public static void onBlockColours(RegisterColorHandlersEvent.Block event) {
        event.register((state, level, pos, tint) -> tint == 0 && level != null && pos != null ? BiomeColors.getAverageWaterColor(level, pos) : WATER,
            StreetItems.DRINKING_FOUNTAIN.get());
    }

    @SubscribeEvent
    public static void onItemColours(RegisterColorHandlersEvent.Item event) {
        event.register((stack, tint) -> tint == 0 ? FastColor.ARGB32.opaque(WATER) : -1, StreetItems.DRINKING_FOUNTAIN_ITEM.get());
    }
}
