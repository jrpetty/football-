package com.jrpetty.mcassistant.item;

import com.jrpetty.mcassistant.McAssistantMod;
import com.jrpetty.mcassistant.block.CoachStopBlock;
import com.jrpetty.mcassistant.block.PrintingPressBlock;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * [wpd] Word and road: the press's and the coach's things, registered here and joined to the mod's bus with one line
 * (McAssistantMod). What the town does with each is in entity/Press, entity/Coaches and entity/PressDesk.
 * <ul>
 * <li><b>The printing press</b> (PrintingPressBlock): four planks, three iron and a piston. A paper's press.</li>
 * <li><b>The newspaper</b> (NewspaperItem): a day's issue of a town's paper, a coin at the press; read in hand.</li>
 * <li><b>The coach stop</b> (CoachStopBlock): a post and a board, where the coach between two towns pulls up.</li>
 * <li><b>The coach ticket</b> (CoachTicketItem): a single journey on a coach line, sold at its stop; used up on boarding.</li>
 * </ul>
 */
public final class PressItems {

    private PressItems() {}

    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(McAssistantMod.MODID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(McAssistantMod.MODID);

    public static final DeferredBlock<PrintingPressBlock> PRINTING_PRESS = BLOCKS.registerBlock("printing_press", PrintingPressBlock::new,
        BlockBehaviour.Properties.of().mapColor(MapColor.WOOD).strength(2.5F, 4.0F).sound(SoundType.WOOD).noOcclusion());
    public static final DeferredItem<BlockItem> PRINTING_PRESS_ITEM = ITEMS.registerSimpleBlockItem(PRINTING_PRESS);

    public static final DeferredBlock<CoachStopBlock> COACH_STOP = BLOCKS.registerBlock("coach_stop", CoachStopBlock::new,
        BlockBehaviour.Properties.of().mapColor(MapColor.WOOD).strength(1.5F, 3.0F).sound(SoundType.WOOD).noOcclusion());
    public static final DeferredItem<BlockItem> COACH_STOP_ITEM = ITEMS.registerSimpleBlockItem(COACH_STOP);

    public static final DeferredItem<NewspaperItem> NEWSPAPER = ITEMS.registerItem("newspaper", NewspaperItem::new,
        new Item.Properties().stacksTo(16));

    public static final DeferredItem<CoachTicketItem> COACH_TICKET = ITEMS.registerItem("coach_ticket", CoachTicketItem::new,
        new Item.Properties().stacksTo(16));

    /** Joined to the mod's bus (McAssistantMod): the blocks and items, and their places in the creative tabs. */
    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        modBus.addListener(PressItems::onTabs);
    }

    private static void onTabs(BuildCreativeModeTabContentsEvent event) {
        if (McAssistantMod.TAB.getKey().equals(event.getTabKey())) {
            event.accept(PRINTING_PRESS_ITEM);
            event.accept(NEWSPAPER);
            event.accept(COACH_STOP_ITEM);
            event.accept(COACH_TICKET);
        }
        if (event.getTabKey() == CreativeModeTabs.FUNCTIONAL_BLOCKS) {
            event.accept(PRINTING_PRESS_ITEM);
            event.accept(COACH_STOP_ITEM);
        }
        if (event.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) {
            event.accept(NEWSPAPER);
            event.accept(COACH_TICKET);
        }
    }
}
