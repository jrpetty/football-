package com.jrpetty.mcassistant.entity.siege;

import com.jrpetty.mcassistant.McAssistantMod;
import com.jrpetty.mcassistant.village.SiegeSpec.Ammo;
import com.jrpetty.mcassistant.village.SiegeSpec.Engine;
import com.jrpetty.mcassistant.village.SiegeSpec.Line;
import com.jrpetty.mcassistant.village.SiegeSpec.Part;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * [siege] The siege engines' things, registered here and joined to the mod with one line (McAssistantMod): the engine and
 * its shot as entities, the five engines as items a player puts down (each made at the bench: wood, iron, rope and stone),
 * and the four kinds of shot; and [siegecraft] the twelve parts the engines are put together from (SiegeSpec.Part), each
 * made at the bench of plain makings and shared between the engines that want it.
 */
public final class SiegeRegistry {

    private SiegeRegistry() {}

    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, McAssistantMod.MODID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(McAssistantMod.MODID);

    /** The engine: tracked out to sixteen chunks (a trebuchet is seen across a valley). */
    public static final DeferredHolder<EntityType<?>, EntityType<SiegeEngineEntity>> ENGINE = ENTITIES.register("siege_engine",
        () -> EntityType.Builder.<SiegeEngineEntity>of(SiegeEngineEntity::new, MobCategory.MISC).sized(2.0F, 2.0F)
            .clientTrackingRange(16).updateInterval(2).build("siege_engine"));

    /** A shot in flight: tracked as far as any player can see (the server's view distance caps it) and sent every tick. */
    public static final DeferredHolder<EntityType<?>, EntityType<SiegeShot>> SHOT = ENTITIES.register("siege_shot",
        () -> EntityType.Builder.<SiegeShot>of(SiegeShot::new, MobCategory.MISC).sized(0.7F, 0.7F)
            .clientTrackingRange(32).updateInterval(1).noSummon().build("siege_shot"));

    public static final DeferredItem<SiegeEngineItem> TREBUCHET = ITEMS.register("trebuchet", () -> new SiegeEngineItem(Engine.TREBUCHET));
    public static final DeferredItem<SiegeEngineItem> MANGONEL = ITEMS.register("mangonel", () -> new SiegeEngineItem(Engine.MANGONEL));
    public static final DeferredItem<SiegeEngineItem> BALLISTA = ITEMS.register("ballista", () -> new SiegeEngineItem(Engine.BALLISTA));
    public static final DeferredItem<SiegeEngineItem> CANNON = ITEMS.register("cannon", () -> new SiegeEngineItem(Engine.CANNON));
    public static final DeferredItem<SiegeEngineItem> BATTERING_RAM = ITEMS.register("battering_ram", () -> new SiegeEngineItem(Engine.RAM));

    /** [siegecraft] The parts, one item each, registered by their ids (timber_frame, wagon_wheel, axle, ... hide_roof). */
    public static final Map<Part, DeferredItem<PartItem>> PARTS = parts();

    private static Map<Part, DeferredItem<PartItem>> parts() {
        Map<Part, DeferredItem<PartItem>> out = new EnumMap<>(Part.class);
        for (Part p : Part.values()) out.put(p, ITEMS.register(p.id(), () -> new PartItem(p)));
        return out;
    }

    public static Item partItem(Part p) {
        return PARTS.get(p).get();
    }

    public static final DeferredItem<Item> SIEGE_STONE = ITEMS.register("siege_stone", () -> new ShotItem(Ammo.STONE, 16));
    public static final DeferredItem<Item> BALLISTA_BOLT = ITEMS.register("ballista_bolt", () -> new ShotItem(Ammo.BOLT, 32));
    public static final DeferredItem<Item> CANNONBALL = ITEMS.register("cannonball", () -> new ShotItem(Ammo.CANNONBALL, 16));
    public static final DeferredItem<Item> FIRE_POT = ITEMS.register("fire_pot", () -> new ShotItem(Ammo.FIRE_POT, 8));

    public static Item engineItem(Engine k) {
        return switch (k) {
            case TREBUCHET -> TREBUCHET.get();
            case MANGONEL -> MANGONEL.get();
            case BALLISTA -> BALLISTA.get();
            case CANNON -> CANNON.get();
            case RAM -> BATTERING_RAM.get();
        };
    }

    public static Item ammoItem(Ammo a) {
        return switch (a) {
            case STONE -> SIEGE_STONE.get();
            case BOLT -> BALLISTA_BOLT.get();
            case CANNONBALL -> CANNONBALL.get();
            case FIRE_POT -> FIRE_POT.get();
        };
    }

    public static void register(IEventBus modBus) {
        ENTITIES.register(modBus);
        ITEMS.register(modBus);
        modBus.addListener(SiegeRegistry::onTabs);
    }

    private static void onTabs(BuildCreativeModeTabContentsEvent event) {
        boolean ours = McAssistantMod.TAB.getKey().equals(event.getTabKey());
        if (ours || event.getTabKey() == CreativeModeTabs.COMBAT) {
            for (Part p : Part.values()) event.accept(partItem(p));
            for (Engine k : Engine.values()) event.accept(engineItem(k));
            for (Ammo a : Ammo.values()) event.accept(ammoItem(a));
        }
    }

    /** An engine as an item: used on the ground, it is put up there, facing the way its maker looks. */
    public static final class SiegeEngineItem extends Item {

        public final Engine kind;

        SiegeEngineItem(Engine kind) {
            super(new Item.Properties().stacksTo(1));
            this.kind = kind;
        }

        @Override
        public InteractionResult useOn(UseOnContext ctx) {
            if (!(ctx.getLevel() instanceof ServerLevel level)) return InteractionResult.SUCCESS;
            BlockPos at = ctx.getClickedPos().relative(ctx.getClickedFace());
            if (!(ctx.getPlayer() instanceof ServerPlayer p)) return InteractionResult.PASS;
            String why = SiegeEngines.mayPutUp(level, kind, at, p);
            if (why != null) {
                p.displayClientMessage(Component.literal("The " + kind.title.toLowerCase(java.util.Locale.ROOT) + " can't go up here: " + why)
                    .withStyle(ChatFormatting.RED), true);
                return InteractionResult.FAIL;
            }
            SiegeEngineEntity e = SiegeEngines.place(level, kind, new Vec3(at.getX() + 0.5, at.getY(), at.getZ() + 0.5), p.getYRot(), null, p.getUUID());
            e.setHealth(SiegeEngineEntity.soundness(kind, ctx.getItemInHand()));
            e.setBuild(0.0F);
            e.setState(SiegeEngineEntity.State.BUILDING);
            SiegeEngines.putDown(level, e);
            if (!p.getAbilities().instabuild) ctx.getItemInHand().shrink(1);
            SiegeEngines.firstHint(p, kind);
            return InteractionResult.CONSUME;
        }

        @Override
        public void appendHoverText(ItemStack stack, Item.TooltipContext ctx, List<Component> lines, TooltipFlag flag) {
            String[] range = switch (kind) {
                case TREBUCHET -> new String[]{ "100-160 blocks", "stones and fire pots" };
                case MANGONEL -> new String[]{ "20-80 blocks", "stones and fire pots" };
                case BALLISTA -> new String[]{ "up to 100 blocks, flat", "bolts" };
                case CANNON -> new String[]{ "80-140 blocks", "cannonballs and gunpowder" };
                case RAM -> new String[]{ "at a gate", "a crew to push it" };
            };
            lines.add(Component.literal(range[0] + " · " + range[1]).withStyle(ChatFormatting.GRAY));
            // [siegecraft] What it is put together from, so a player holding one knows what a second takes.
            MutableComponent made = Component.literal("Made of ");
            List<Line<Part>> bill = kind.bill();
            for (int i = 0; i < bill.size(); i++) {
                Line<Part> l = bill.get(i);
                if (i > 0) made.append(i == bill.size() - 1 ? " and " : ", ");
                if (l.n() > 1) made.append(l.n() + " ");
                made.append(Component.translatable(partItem(l.what()).getDescriptionId()));
                if (l.n() > 1) made.append("s");
            }
            lines.add(made.withStyle(ChatFormatting.GOLD));
            lines.add(Component.literal("Use on the ground to put it up; use it to aim and fire.").withStyle(ChatFormatting.DARK_GRAY));
        }
    }

    /** [siegecraft] A part of an engine: made at the bench, put together with the rest of its engine's at the bench. */
    public static final class PartItem extends Item {

        public final Part part;

        PartItem(Part part) {
            super(new Item.Properties().stacksTo(part == Part.GUN_BARREL || part == Part.COUNTERWEIGHT ? 16 : 64));
            this.part = part;
        }

        @Override
        public void appendHoverText(ItemStack stack, Item.TooltipContext ctx, List<Component> lines, TooltipFlag flag) {
            lines.add(Component.translatable(getDescriptionId() + ".desc").withStyle(ChatFormatting.GOLD));
            lines.add(Component.literal(part.what.substring(0, 1).toUpperCase(java.util.Locale.ROOT) + part.what.substring(1) + ".")
                .withStyle(ChatFormatting.DARK_GRAY));
        }
    }

    /** A kind of shot: loaded by using it on an engine that takes it. */
    public static final class ShotItem extends Item {

        public final Ammo ammo;

        ShotItem(Ammo ammo, int stack) {
            super(new Item.Properties().stacksTo(stack));
            this.ammo = ammo;
        }

        @Override
        public void appendHoverText(ItemStack stack, Item.TooltipContext ctx, List<Component> lines, TooltipFlag flag) {
            String what = switch (ammo) {
                case STONE -> "For a trebuchet or a mangonel. Smashes a wide hole.";
                case BOLT -> "For a ballista. Flies flat and goes through bodies.";
                case CANNONBALL -> "For a cannon (with gunpowder). Hits hardest of all.";
                case FIRE_POT -> "For a trebuchet or a mangonel. Sets fire where it breaks.";
            };
            lines.add(Component.literal(what).withStyle(ChatFormatting.GRAY));
        }
    }
}
