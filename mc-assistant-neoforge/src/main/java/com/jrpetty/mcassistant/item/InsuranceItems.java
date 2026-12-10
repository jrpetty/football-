package com.jrpetty.mcassistant.item;

import com.jrpetty.mcassistant.McAssistantMod;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * [wpc-risk] Risk and property: the insurance policy (PolicyItem), registered here and joined to the mod's bus with one line
 * (McAssistantMod). What the town does with it is in entity/Insurance.
 */
public final class InsuranceItems {

    private InsuranceItems() {}

    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(McAssistantMod.MODID);

    public static final DeferredItem<PolicyItem> INSURANCE_POLICY = ITEMS.registerItem("insurance_policy", PolicyItem::new,
        new Item.Properties().stacksTo(1));

    public static void register(IEventBus modBus) {
        ITEMS.register(modBus);
        modBus.addListener(InsuranceItems::onTabs);
    }

    private static void onTabs(BuildCreativeModeTabContentsEvent event) {
        if (McAssistantMod.TAB.getKey().equals(event.getTabKey())) event.accept(INSURANCE_POLICY);
        if (event.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) event.accept(INSURANCE_POLICY);
    }
}
