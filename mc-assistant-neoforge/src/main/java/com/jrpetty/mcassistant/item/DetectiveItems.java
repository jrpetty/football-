package com.jrpetty.mcassistant.item;

import com.jrpetty.mcassistant.McAssistantMod;
import com.jrpetty.mcassistant.block.ClueBlock;
import com.jrpetty.mcassistant.block.CrimeBoardBlock;
import com.jrpetty.mcassistant.block.CrimeTapeBlock;
import com.jrpetty.mcassistant.block.EvidenceMarkerBlock;
import com.jrpetty.mcassistant.entity.BodyEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * [detective] The detective game's things, registered here and joined to the mod with one line (McAssistantMod):
 * <ul>
 * <li><b>the Crime Board</b>, a cork board for the watch house or the Town Hall (CrimeBoardBlock);</li>
 * <li><b>crime scene tape</b> and <b>evidence markers</b>, which the watch sets round a scene and anybody can make;</li>
 * <li><b>the evidence bag</b> (EvidenceBagItem), <b>the magnifying glass</b> and <b>the case notebook</b>;</li>
 * <li><b>the traces</b> a crime leaves on the ground (ClueBlock): laid by the crime, never made or carried, so it has no
 *     item and is registered apart from the things a player can hold;</li>
 * <li><b>the body</b> every death leaves (BodyEntity).</li>
 * </ul>
 */
public final class DetectiveItems {

    private DetectiveItems() {}

    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(McAssistantMod.MODID);
    /** The world's own marks (no item): the traces of a crime. */
    private static final DeferredRegister.Blocks TRACES = DeferredRegister.createBlocks(McAssistantMod.MODID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(McAssistantMod.MODID);
    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, McAssistantMod.MODID);

    public static final DeferredBlock<CrimeBoardBlock> CRIME_BOARD = BLOCKS.registerBlock("crime_board", CrimeBoardBlock::new,
        BlockBehaviour.Properties.of().mapColor(MapColor.WOOD).strength(1.5F, 3.0F).sound(SoundType.WOOD).noOcclusion());
    public static final DeferredItem<BlockItem> CRIME_BOARD_ITEM = ITEMS.registerSimpleBlockItem(CRIME_BOARD);

    public static final DeferredBlock<CrimeTapeBlock> CRIME_TAPE = BLOCKS.registerBlock("crime_tape", CrimeTapeBlock::new,
        BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_YELLOW).strength(0.2F).sound(SoundType.WOOL).noOcclusion()
            .pushReaction(PushReaction.DESTROY).forceSolidOff());   // [crimescene] a band, not a wall: a path or a field under it stays as it is
    public static final DeferredItem<BlockItem> CRIME_TAPE_ITEM = ITEMS.registerSimpleBlockItem(CRIME_TAPE);

    public static final DeferredBlock<EvidenceMarkerBlock> EVIDENCE_MARKER = BLOCKS.registerBlock("evidence_marker", EvidenceMarkerBlock::new,
        BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_YELLOW).instabreak().sound(SoundType.SCAFFOLDING).noOcclusion()
            .pushReaction(PushReaction.DESTROY));
    public static final DeferredItem<BlockItem> EVIDENCE_MARKER_ITEM = ITEMS.registerSimpleBlockItem(EVIDENCE_MARKER);

    public static final DeferredBlock<ClueBlock> CLUE = TRACES.registerBlock("clue_trace", ClueBlock::new,
        BlockBehaviour.Properties.of().mapColor(MapColor.DIRT).instabreak().sound(SoundType.MUD).noOcclusion().noLootTable()
            .pushReaction(PushReaction.DESTROY).replaceable());

    public static final DeferredItem<EvidenceBagItem> EVIDENCE_BAG = ITEMS.registerItem("evidence_bag", EvidenceBagItem::new,
        new Item.Properties().stacksTo(16));
    public static final DeferredItem<MagnifyingGlassItem> MAGNIFYING_GLASS = ITEMS.registerItem("magnifying_glass", MagnifyingGlassItem::new,
        new Item.Properties().stacksTo(1));
    public static final DeferredItem<CaseNotebookItem> CASE_NOTEBOOK = ITEMS.registerItem("case_notebook", CaseNotebookItem::new,
        new Item.Properties().stacksTo(1).rarity(Rarity.UNCOMMON));

    public static final DeferredHolder<EntityType<?>, EntityType<BodyEntity>> BODY = ENTITIES.register("body",
        () -> EntityType.Builder.<BodyEntity>of(BodyEntity::new, MobCategory.MISC).sized(0.6F, 0.35F).clientTrackingRange(8)
            .updateInterval(10).fireImmune().build("body"));

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        TRACES.register(modBus);
        ITEMS.register(modBus);
        ENTITIES.register(modBus);
        modBus.addListener(DetectiveItems::onTabs);
    }

    private static void onTabs(BuildCreativeModeTabContentsEvent event) {
        if (McAssistantMod.TAB.getKey().equals(event.getTabKey()) || event.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) {
            event.accept(CRIME_BOARD_ITEM);
            event.accept(CRIME_TAPE_ITEM);
            event.accept(EVIDENCE_MARKER_ITEM);
            event.accept(EVIDENCE_BAG);
            event.accept(MAGNIFYING_GLASS);
            event.accept(CASE_NOTEBOOK);
        }
    }
}
