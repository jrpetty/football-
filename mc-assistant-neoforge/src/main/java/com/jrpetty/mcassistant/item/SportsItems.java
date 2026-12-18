package com.jrpetty.mcassistant.item;

import com.jrpetty.mcassistant.McAssistantMod;
import com.jrpetty.mcassistant.block.GoalNetBlock;
import com.jrpetty.mcassistant.block.GolfFlagBlock;
import com.jrpetty.mcassistant.block.GolfHoleBlock;
import com.jrpetty.mcassistant.block.HoopBlock;
import com.jrpetty.mcassistant.entity.BasketballEntity;
import com.jrpetty.mcassistant.entity.GolfBallEntity;
import com.jrpetty.mcassistant.sport.Aim;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterials;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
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

import java.util.List;

/**
 * [sports6] The things of the town's games, registered here with their own registers and joined to the mod with one line
 * (McAssistantMod), as the leisure things are (LeisureItems):
 * <ul>
 * <li><b>The basketball</b> (BasketballEntity): four leather, red and yellow dye for its orange, string to stitch it.</li>
 * <li><b>The golf ball</b> (GolfBallEntity): a featherie, leather stuffed with two feathers; two to a making.</li>
 * <li><b>The clubs</b> (GolfClubItem): the driver (a wooden head), the iron, the wedge and the putter, each on two sticks.</li>
 * <li><b>The team bib</b> (TeamBibItem): a woollen vest worn over the shirt, dyed in the team's colour.</li>
 * <li><b>The team sheet</b> (TeamSheetItem): paper, ink and a feather; opens the team's page (client/TeamScreen).</li>
 * <li><b>The hoop</b> (HoopBlock), <b>the goal net</b> (GoalNetBlock), <b>the golf hole</b> (GolfHoleBlock) and <b>the flag</b>
 *     (GolfFlagBlock): what the courts, the pitches and the course are fitted with.</li>
 * <li><b>The venue kits</b> (VenueKitItem): creative only, never made, never sold; each puts a whole venue down at once
 *     (entity/SportsStage) for trying the games out.</li>
 * </ul>
 * Who makes each and when is entity/Pastimes and entity/SportVenues; the tab "Sports Kit" has them all.
 */
public final class SportsItems {

    private SportsItems() {}

    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(McAssistantMod.MODID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(McAssistantMod.MODID);
    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, McAssistantMod.MODID);
    private static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, McAssistantMod.MODID);

    // ------------------------------------------------------------------ the balls

    public static final DeferredItem<SportBallItem> BASKETBALL = ITEMS.registerItem("basketball", p -> new SportBallItem(p, SportBallItem.Kind.BASKETBALL),
        new Item.Properties().stacksTo(16));
    public static final DeferredItem<SportBallItem> GOLF_BALL = ITEMS.registerItem("golf_ball", p -> new SportBallItem(p, SportBallItem.Kind.GOLF),
        new Item.Properties().stacksTo(64));
    public static final DeferredHolder<EntityType<?>, EntityType<BasketballEntity>> BASKETBALL_ENTITY = ENTITIES.register("basketball",
        () -> EntityType.Builder.<BasketballEntity>of(BasketballEntity::new, MobCategory.MISC).sized(0.4F, 0.4F).clientTrackingRange(8)
            .updateInterval(1).build("basketball"));
    public static final DeferredHolder<EntityType<?>, EntityType<GolfBallEntity>> GOLF_BALL_ENTITY = ENTITIES.register("golf_ball",
        () -> EntityType.Builder.<GolfBallEntity>of(GolfBallEntity::new, MobCategory.MISC).sized(0.15F, 0.15F).clientTrackingRange(10)
            .updateInterval(1).build("golf_ball"));

    // ------------------------------------------------------------------ the clubs

    public static final DeferredItem<GolfClubItem> DRIVER = ITEMS.registerItem("golf_driver", p -> new GolfClubItem(p, Aim.Club.DRIVER),
        new Item.Properties().stacksTo(1).durability(400));
    public static final DeferredItem<GolfClubItem> IRON = ITEMS.registerItem("golf_iron", p -> new GolfClubItem(p, Aim.Club.IRON),
        new Item.Properties().stacksTo(1).durability(600));
    public static final DeferredItem<GolfClubItem> WEDGE = ITEMS.registerItem("golf_wedge", p -> new GolfClubItem(p, Aim.Club.WEDGE),
        new Item.Properties().stacksTo(1).durability(600));
    public static final DeferredItem<GolfClubItem> PUTTER = ITEMS.registerItem("golf_putter", p -> new GolfClubItem(p, Aim.Club.PUTTER),
        new Item.Properties().stacksTo(1).durability(800));

    // ------------------------------------------------------------------ the kit

    public static final DeferredItem<TeamBibItem> TEAM_BIB = ITEMS.registerItem("team_bib", p -> new TeamBibItem(ArmorMaterials.LEATHER, ArmorItem.Type.CHESTPLATE, p),
        new Item.Properties().stacksTo(1).durability(ArmorItem.Type.CHESTPLATE.getDurability(4)));
    public static final DeferredItem<TeamSheetItem> TEAM_SHEET = ITEMS.registerItem("team_sheet", TeamSheetItem::new, new Item.Properties().stacksTo(1));

    // ------------------------------------------------------------------ the fittings

    public static final DeferredBlock<HoopBlock> HOOP = BLOCKS.registerBlock("basketball_hoop", HoopBlock::new,
        BlockBehaviour.Properties.of().mapColor(MapColor.SNOW).strength(1.5F).sound(SoundType.WOOD).noOcclusion().pushReaction(PushReaction.DESTROY));
    public static final DeferredItem<BlockItem> HOOP_ITEM = ITEMS.registerSimpleBlockItem(HOOP);
    public static final DeferredBlock<GoalNetBlock> GOAL_NET = BLOCKS.registerBlock("goal_net", GoalNetBlock::new,
        BlockBehaviour.Properties.of().mapColor(MapColor.WOOL).strength(0.4F).sound(SoundType.WOOL).noOcclusion().ignitedByLava()
            .isViewBlocking((s, l, p) -> false).isSuffocating((s, l, p) -> false));
    public static final DeferredItem<BlockItem> GOAL_NET_ITEM = ITEMS.registerSimpleBlockItem(GOAL_NET);
    public static final DeferredBlock<GolfHoleBlock> GOLF_HOLE = BLOCKS.registerBlock("golf_hole", GolfHoleBlock::new,
        BlockBehaviour.Properties.of().mapColor(MapColor.PLANT).strength(0.6F).sound(SoundType.MOSS).noOcclusion());
    public static final DeferredItem<BlockItem> GOLF_HOLE_ITEM = ITEMS.registerSimpleBlockItem(GOLF_HOLE);
    public static final DeferredBlock<GolfFlagBlock> GOLF_FLAG = BLOCKS.registerBlock("golf_flag", GolfFlagBlock::new,
        BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_RED).strength(0.3F).sound(SoundType.WOOL).noCollission().noOcclusion()
            .pushReaction(PushReaction.DESTROY));
    public static final DeferredItem<BlockItem> GOLF_FLAG_ITEM = ITEMS.registerSimpleBlockItem(GOLF_FLAG);

    // ------------------------------------------------------------------ the venue kits (creative only)

    public static final DeferredItem<VenueKitItem> KIT_FIVE_A_SIDE = kit("venue_kit_five_a_side", VenueKitItem.Venue.FIVE_A_SIDE);
    public static final DeferredItem<VenueKitItem> KIT_FULL_PITCH = kit("venue_kit_full_pitch", VenueKitItem.Venue.FULL_PITCH);
    public static final DeferredItem<VenueKitItem> KIT_BALL_COURT = kit("venue_kit_ball_court", VenueKitItem.Venue.BALL_COURT);
    public static final DeferredItem<VenueKitItem> KIT_GOLF_HOLE = kit("venue_kit_golf_hole", VenueKitItem.Venue.GOLF_HOLE);
    public static final DeferredItem<VenueKitItem> KIT_GOLF_COURSE = kit("venue_kit_golf_course", VenueKitItem.Venue.GOLF_COURSE);

    private static DeferredItem<VenueKitItem> kit(String name, VenueKitItem.Venue v) {
        return ITEMS.registerItem(name, p -> new VenueKitItem(p, v), new Item.Properties().stacksTo(1));
    }

    /** The "Sports Kit" tab: every ball, club, fitting and kit, and the venue kits for creative play. */
    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> TAB = TABS.register("sports_kit", () -> CreativeModeTab.builder()
        .title(Component.translatable("itemGroup.mc_assistant.sports_kit"))
        .icon(() -> new ItemStack(LeisureItems.LEATHER_FOOTBALL.get()))
        .withTabsBefore(CreativeModeTabs.SPAWN_EGGS)
        .displayItems((params, out) -> {
            out.accept(LeisureItems.LEATHER_FOOTBALL.get());
            for (Item i : all()) out.accept(i);
            for (Item i : kits()) out.accept(i);
        })
        .build());

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        ENTITIES.register(modBus);
        TABS.register(modBus);
        modBus.addListener(SportsItems::onTabs);
    }

    /** Every made thing of the games (not the kits). */
    public static List<Item> all() {
        return List.of(BASKETBALL.get(), GOLF_BALL.get(), DRIVER.get(), IRON.get(), WEDGE.get(), PUTTER.get(), TEAM_BIB.get(), TEAM_SHEET.get(),
            HOOP_ITEM.get(), GOAL_NET_ITEM.get(), GOLF_HOLE_ITEM.get(), GOLF_FLAG_ITEM.get());
    }

    /** The venue kits (creative only). */
    public static List<Item> kits() {
        return List.of(KIT_FIVE_A_SIDE.get(), KIT_FULL_PITCH.get(), KIT_BALL_COURT.get(), KIT_GOLF_HOLE.get(), KIT_GOLF_COURSE.get());
    }

    /** The clubs, in the bag's order. */
    public static List<GolfClubItem> clubs() {
        return List.of(DRIVER.get(), IRON.get(), WEDGE.get(), PUTTER.get());
    }

    /** The club item for a club. */
    public static Item club(Aim.Club c) {
        return switch (c) {
            case DRIVER -> DRIVER.get();
            case IRON -> IRON.get();
            case WEDGE -> WEDGE.get();
            case PUTTER -> PUTTER.get();
        };
    }

    private static void onTabs(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) {
            event.accept(BASKETBALL);
            event.accept(GOLF_BALL);
            for (GolfClubItem c : clubs()) event.accept(c);
        }
        if (event.getTabKey() == CreativeModeTabs.FUNCTIONAL_BLOCKS) {
            event.accept(HOOP_ITEM);
            event.accept(GOAL_NET_ITEM);
            event.accept(GOLF_HOLE_ITEM);
            event.accept(GOLF_FLAG_ITEM);
        }
    }
}
