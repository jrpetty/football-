package com.jrpetty.mcassistant.item;

import com.jrpetty.mcassistant.McAssistantMod;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * [mayor] A player in a town's government, in the hand: registered here and joined to the mod with one line
 * (McAssistantMod), as AfterWarItems is.
 * <ul>
 * <li><b>The Campaign Poster</b> (CampaignPosterItem): three sheets of paper, an ink sac, a sign and a dye. Set down in a
 *     town by a candidate, it puts up a sign in the candidate's colour with a banner beside it; the folk who pass lean a
 *     little its way (entity/CampaignTrail). Six to a candidate; the posters come down after the count.</li>
 * <li><b>The Seal of Office</b> (SealOfOfficeItem): gold, wax and a ribbon. Handed to a player when it is sworn in as a
 *     town's leader (entity/MayorDesk); used, it opens the Mayor's desk. One crafted is only a seal: it opens the desk for
 *     whoever leads.</li>
 * </ul>
 */
public final class MayorItems {

    private MayorItems() {}

    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(McAssistantMod.MODID);

    public static final DeferredItem<CampaignPosterItem> CAMPAIGN_POSTER = ITEMS.register("campaign_poster",
        () -> new CampaignPosterItem(new Item.Properties().stacksTo(16)));

    public static final DeferredItem<SealOfOfficeItem> SEAL_OF_OFFICE = ITEMS.register("seal_of_office",
        () -> new SealOfOfficeItem(new Item.Properties().stacksTo(1).rarity(Rarity.RARE)));

    /** Joined to the mod's bus (McAssistantMod): the items and their places in the creative tabs. */
    public static void register(IEventBus modBus) {
        ITEMS.register(modBus);
        modBus.addListener(MayorItems::onTabs);
    }

    private static void onTabs(BuildCreativeModeTabContentsEvent event) {
        if (McAssistantMod.TAB.getKey().equals(event.getTabKey())) {
            event.accept(CAMPAIGN_POSTER);
            event.accept(SEAL_OF_OFFICE);
        }
        if (event.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) {
            event.accept(CAMPAIGN_POSTER);
            event.accept(SEAL_OF_OFFICE);
        }
    }
}
