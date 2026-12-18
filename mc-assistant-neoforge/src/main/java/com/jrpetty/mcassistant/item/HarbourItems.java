package com.jrpetty.mcassistant.item;

import com.jrpetty.mcassistant.McAssistantMod;
import com.jrpetty.mcassistant.block.AnchorBlock;
import com.jrpetty.mcassistant.block.CargoCraneBlock;
import com.jrpetty.mcassistant.block.CargoCraneBlockEntity;
import com.jrpetty.mcassistant.block.FurledSailBlock;
import com.jrpetty.mcassistant.block.HarbourLampBlock;
import com.jrpetty.mcassistant.block.HarbourLampBlockEntity;
import com.jrpetty.mcassistant.block.MastheadBlock;
import com.jrpetty.mcassistant.block.MastheadBlockEntity;
import com.jrpetty.mcassistant.block.ShipWheelBlock;
import com.jrpetty.mcassistant.entity.ShipEntity;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import javax.annotation.Nullable;
import java.util.List;

/**
 * [harbour] The harbour's and the ships' own blocks (the ship's wheel, a furled sail on its yard, the anchor, the masthead
 * with its rigging, the quay's cargo crane, the lighthouse lens), the ship under sail (ShipEntity) and the gulls: registered
 * here and joined to the mod with one line (McAssistantMod). Every block is made at a crafting table.
 */
public final class HarbourItems {

    private HarbourItems() {}

    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(McAssistantMod.MODID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(McAssistantMod.MODID);
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, McAssistantMod.MODID);
    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, McAssistantMod.MODID);
    private static final DeferredRegister<ParticleType<?>> PARTICLES = DeferredRegister.create(Registries.PARTICLE_TYPE, McAssistantMod.MODID);

    private static BlockBehaviour.Properties wood() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.WOOD).strength(2.0F, 3.0F).sound(SoundType.WOOD).noOcclusion();
    }

    public static final DeferredBlock<ShipWheelBlock> SHIP_WHEEL = BLOCKS.registerBlock("ship_wheel", ShipWheelBlock::new, wood());
    public static final DeferredItem<BlockItem> SHIP_WHEEL_ITEM = ITEMS.registerSimpleBlockItem(SHIP_WHEEL);
    public static final DeferredBlock<FurledSailBlock> FURLED_SAIL = BLOCKS.registerBlock("furled_sail", FurledSailBlock::new,
        BlockBehaviour.Properties.of().mapColor(MapColor.WOOL).strength(0.8F).sound(SoundType.WOOL).noOcclusion().ignitedByLava());
    public static final DeferredItem<BlockItem> FURLED_SAIL_ITEM = ITEMS.registerSimpleBlockItem(FURLED_SAIL);
    public static final DeferredBlock<AnchorBlock> ANCHOR = BLOCKS.registerBlock("anchor", AnchorBlock::new,
        BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(4.0F, 6.0F).sound(SoundType.ANVIL).noOcclusion().requiresCorrectToolForDrops());
    public static final DeferredItem<BlockItem> ANCHOR_ITEM = ITEMS.registerSimpleBlockItem(ANCHOR);
    public static final DeferredBlock<MastheadBlock> MASTHEAD = BLOCKS.registerBlock("masthead", MastheadBlock::new, wood());
    public static final DeferredItem<BlockItem> MASTHEAD_ITEM = ITEMS.registerSimpleBlockItem(MASTHEAD);
    public static final DeferredBlock<CargoCraneBlock> CARGO_CRANE = BLOCKS.registerBlock("cargo_crane", CargoCraneBlock::new,
        BlockBehaviour.Properties.of().mapColor(MapColor.STONE).strength(3.0F, 6.0F).sound(SoundType.WOOD).noOcclusion());
    public static final DeferredItem<BlockItem> CARGO_CRANE_ITEM = ITEMS.registerSimpleBlockItem(CARGO_CRANE);
    public static final DeferredBlock<HarbourLampBlock> HARBOUR_LAMP = BLOCKS.registerBlock("harbour_lamp", HarbourLampBlock::new,
        BlockBehaviour.Properties.of().mapColor(MapColor.GOLD).strength(2.0F, 4.0F).sound(SoundType.GLASS).noOcclusion().lightLevel(s -> 15));
    public static final DeferredItem<BlockItem> HARBOUR_LAMP_ITEM = ITEMS.registerSimpleBlockItem(HARBOUR_LAMP);

    @SuppressWarnings("DataFlowIssue")
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<MastheadBlockEntity>> MASTHEAD_BE =
        BLOCK_ENTITIES.register("masthead", () -> BlockEntityType.Builder.of(MastheadBlockEntity::new, MASTHEAD.get()).build(null));
    @SuppressWarnings("DataFlowIssue")
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<CargoCraneBlockEntity>> CRANE_BE =
        BLOCK_ENTITIES.register("cargo_crane", () -> BlockEntityType.Builder.of(CargoCraneBlockEntity::new, CARGO_CRANE.get()).build(null));
    @SuppressWarnings("DataFlowIssue")
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<HarbourLampBlockEntity>> LAMP_BE =
        BLOCK_ENTITIES.register("harbour_lamp", () -> BlockEntityType.Builder.of(HarbourLampBlockEntity::new, HARBOUR_LAMP.get()).build(null));

    /** A ship under sail: her hull drawn from her plan, no bigger a box than her deck (riders are carried). */
    public static final DeferredHolder<EntityType<?>, EntityType<ShipEntity>> SHIP = ENTITIES.register("sailing_ship",
        () -> EntityType.Builder.<ShipEntity>of(ShipEntity::new, MobCategory.MISC).sized(3.0F, 3.0F).clientTrackingRange(16)
            .updateInterval(1).noSummon().fireImmune().build("sailing_ship"));

    public static final DeferredHolder<ParticleType<?>, SimpleParticleType> GULL = PARTICLES.register("gull", () -> new SimpleParticleType(false) {});

    /** The gull particle, once registered (null before). */
    @Nullable
    public static SimpleParticleType gull() {
        return GULL.isBound() ? GULL.get() : null;
    }

    public static List<DeferredItem<BlockItem>> allItems() {
        return List.of(SHIP_WHEEL_ITEM, FURLED_SAIL_ITEM, ANCHOR_ITEM, MASTHEAD_ITEM, CARGO_CRANE_ITEM, HARBOUR_LAMP_ITEM);
    }

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        BLOCK_ENTITIES.register(modBus);
        ENTITIES.register(modBus);
        PARTICLES.register(modBus);
        modBus.addListener(HarbourItems::onTabs);
    }

    private static void onTabs(BuildCreativeModeTabContentsEvent event) {
        if (McAssistantMod.TAB.getKey().equals(event.getTabKey()) || event.getTabKey() == CreativeModeTabs.FUNCTIONAL_BLOCKS) {
            for (DeferredItem<BlockItem> it : allItems()) event.accept(it);
        }
    }
}
