package com.jrpetty.mcassistant.item;

import com.jrpetty.mcassistant.McAssistantMod;
import com.jrpetty.mcassistant.block.CafeChairBlock;
import com.jrpetty.mcassistant.block.CafeTableBlock;
import com.jrpetty.mcassistant.block.DrinkingFountainBlock;
import com.jrpetty.mcassistant.block.FurnitureBlock;
import com.jrpetty.mcassistant.block.LitterBinBlock;
import com.jrpetty.mcassistant.block.LitterBinBlockEntity;
import com.jrpetty.mcassistant.block.NoticePillarBlock;
import com.jrpetty.mcassistant.block.ParasolBlock;
import com.jrpetty.mcassistant.block.ParkBenchBlock;
import com.jrpetty.mcassistant.block.PicnicTableBlock;
import com.jrpetty.mcassistant.block.PlanterBoxBlock;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.List;
import java.util.function.Function;

/**
 * [social] The street furniture: the things a town sets out for its folk to sit, eat, drink and loiter by. Registered here
 * and joined to the mod with one line (McAssistantMod):
 * <ul>
 * <li><b>the park bench</b> (ParkBenchBlock), joining into long benches; <b>the picnic table</b> with its two benches;
 *     <b>the café table</b> and <b>the café chair</b>: sat on by folk and players (entity/Seating);</li>
 * <li><b>the parasol</b>, striped in its wool's colour, alone or through a café table;</li>
 * <li><b>the planter box</b> of mixed flowers; <b>the litter bin</b> the folk use and the streets' hand empties;</li>
 * <li><b>the drinking fountain</b> (a drink, a bottle filled) and <b>the notice pillar</b> (the town's bills).</li>
 * </ul>
 * The six of wood come in eleven woods (block/Wood) and the parasol in sixteen colours, each by its own recipe of that
 * wood's planks or that wool. Who makes them and where the town sets them out is entity/StreetAmenities; who sits at them
 * and when is entity/Outings.
 */
public final class StreetItems {

    private StreetItems() {}

    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(McAssistantMod.MODID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(McAssistantMod.MODID);
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, McAssistantMod.MODID);

    private static BlockBehaviour.Properties wood() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.WOOD).strength(1.5F, 3.0F).sound(SoundType.WOOD).noOcclusion().ignitedByLava();
    }

    private static BlockBehaviour.Properties stone() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.STONE).strength(2.0F, 6.0F).sound(SoundType.STONE).noOcclusion().requiresCorrectToolForDrops();
    }

    private static <B extends Block> DeferredItem<FurnitureItem> item(DeferredBlock<B> b, String tip) {
        return ITEMS.registerItem(b.getId().getPath(), p -> new FurnitureItem(b.get(), p, tip), new Item.Properties());
    }

    private static <B extends Block> DeferredBlock<B> block(String name, Function<BlockBehaviour.Properties, B> make, BlockBehaviour.Properties p) {
        return BLOCKS.registerBlock(name, make, p);
    }

    public static final DeferredBlock<ParkBenchBlock> PARK_BENCH = block("park_bench", ParkBenchBlock::new, wood());
    public static final DeferredItem<FurnitureItem> PARK_BENCH_ITEM = item(PARK_BENCH, "Sit on it: right-click. Side by side, benches join into one");
    public static final DeferredBlock<PicnicTableBlock> PICNIC_TABLE = block("picnic_table", PicnicTableBlock::new, wood());
    public static final DeferredItem<FurnitureItem> PICNIC_TABLE_ITEM = item(PICNIC_TABLE, "Two seats, facing over the top: right-click to sit");
    public static final DeferredBlock<CafeTableBlock> CAFE_TABLE = block("cafe_table", CafeTableBlock::new, wood());
    public static final DeferredItem<FurnitureItem> CAFE_TABLE_ITEM = item(CAFE_TABLE, "Set café chairs round it; a parasol goes through it");
    public static final DeferredBlock<CafeChairBlock> CAFE_CHAIR = block("cafe_chair", CafeChairBlock::new, wood());
    public static final DeferredItem<FurnitureItem> CAFE_CHAIR_ITEM = item(CAFE_CHAIR, "Sit on it: right-click");
    public static final DeferredBlock<ParasolBlock> PARASOL = block("parasol", ParasolBlock::new,
        BlockBehaviour.Properties.of().mapColor(MapColor.WOOL).strength(0.8F).sound(SoundType.WOOL).noOcclusion().ignitedByLava().pushReaction(PushReaction.DESTROY));
    public static final DeferredItem<FurnitureItem> PARASOL_ITEM = item(PARASOL, "Stood alone, or set on a café table");
    public static final DeferredBlock<PlanterBoxBlock> PLANTER_BOX = block("planter_box", PlanterBoxBlock::new, wood());
    public static final DeferredItem<FurnitureItem> PLANTER_BOX_ITEM = item(PLANTER_BOX, "A box of mixed flowers, each planted its own way");
    public static final DeferredBlock<LitterBinBlock> LITTER_BIN = block("litter_bin", LitterBinBlock::new, wood());
    public static final DeferredItem<FurnitureItem> LITTER_BIN_ITEM = item(LITTER_BIN, "Right-click with something to drop it in; emptied into the stores");
    public static final DeferredBlock<DrinkingFountainBlock> DRINKING_FOUNTAIN = block("drinking_fountain", DrinkingFountainBlock::new, stone());
    public static final DeferredItem<FurnitureItem> DRINKING_FOUNTAIN_ITEM = item(DRINKING_FOUNTAIN, "A drink: right-click. Fills a glass bottle too");
    public static final DeferredBlock<NoticePillarBlock> NOTICE_PILLAR = block("notice_pillar", NoticePillarBlock::new, stone().mapColor(MapColor.COLOR_GREEN));
    public static final DeferredItem<FurnitureItem> NOTICE_PILLAR_ITEM = item(NOTICE_PILLAR, "Right-click to read the town's bills");

    @SuppressWarnings("DataFlowIssue")
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<LitterBinBlockEntity>> LITTER_BIN_BE =
        BLOCK_ENTITIES.register("litter_bin", () -> BlockEntityType.Builder.of(LitterBinBlockEntity::new, LITTER_BIN.get()).build(null));

    /** Every piece's item, the bench first. */
    public static List<DeferredItem<FurnitureItem>> allItems() {
        return List.of(PARK_BENCH_ITEM, PICNIC_TABLE_ITEM, CAFE_TABLE_ITEM, CAFE_CHAIR_ITEM, PARASOL_ITEM, PLANTER_BOX_ITEM, LITTER_BIN_ITEM,
            DRINKING_FOUNTAIN_ITEM, NOTICE_PILLAR_ITEM);
    }

    /** Is this block one of the street furniture? */
    public static boolean is(Block b) {
        return b instanceof FurnitureBlock;
    }

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        BLOCK_ENTITIES.register(modBus);
        modBus.addListener(StreetItems::onTabs);
    }

    private static void onTabs(BuildCreativeModeTabContentsEvent event) {
        if (McAssistantMod.TAB.getKey().equals(event.getTabKey()) || event.getTabKey() == CreativeModeTabs.FUNCTIONAL_BLOCKS) {
            for (DeferredItem<FurnitureItem> it : allItems()) event.accept(it);
        }
    }
}
