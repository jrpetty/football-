package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.entity.Inventions;
import com.jrpetty.mcassistant.entity.Makers;
import com.jrpetty.mcassistant.entity.Prices;
import com.jrpetty.mcassistant.entity.SiegeTown;
import com.jrpetty.mcassistant.entity.Villages;
import com.jrpetty.mcassistant.entity.siege.SiegeApi;
import com.jrpetty.mcassistant.entity.siege.SiegeEngineEntity;
import com.jrpetty.mcassistant.entity.siege.SiegeRegistry;
import com.jrpetty.mcassistant.entity.siege.SiegeWorks;
import com.jrpetty.mcassistant.village.InventionTree.Invention;
import com.jrpetty.mcassistant.village.SiegeSpec.Engine;
import com.jrpetty.mcassistant.village.SiegeSpec.Line;
import com.jrpetty.mcassistant.village.SiegeSpec.Part;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * [siegecraft] A player makes a siege engine as its parts first and then the engine of them, at a crafting table: every
 * part out of its plain makings (laid out as its recipe shows, any wood), and every engine out of the very parts its bill
 * names; an engine used on the ground goes up with a short assembly and is taken down whole again by its maker's sneaking
 * blow; a town at war makes the same parts out of its stores, one at a visit to the bench, and puts the engine together of
 * them; and every part is known to the price list and to the makers' book.
 *
 * <p>Its own x band: 15,500,000 and up, each test 2,000 blocks apart, on a stone platform at y 200.
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class SiegecraftGameTests {

    private static final String EMPTY = "empty";
    private static final int X = 15_500_000, Z = 90_000, Y = 200;

    private static ItemStack part(Part p) {
        return new ItemStack(SiegeRegistry.partItem(p));
    }

    /** The crafting grid read off a pattern: each letter's stack from {@code key}, a space empty. */
    private static CraftingInput grid(String[] pattern, Map<Character, Item> key) {
        int w = pattern[0].length();
        List<ItemStack> stacks = new ArrayList<>();
        for (String row : pattern) for (char c : row.toCharArray()) stacks.add(c == ' ' ? ItemStack.EMPTY : new ItemStack(key.get(c)));
        return CraftingInput.of(w, pattern.length, stacks);
    }

    private static Map<Character, Item> key(Object... kv) {
        Map<Character, Item> out = new HashMap<>();
        for (int i = 0; i < kv.length; i += 2) out.put((Character) kv[i], (Item) kv[i + 1]);
        return out;
    }

    /** Crafted at the table: what comes out, checked to be {@code n} of {@code want}. */
    private static void crafts(GameTestHelper helper, ServerLevel level, String[] pattern, Map<Character, Item> key, Item want, int n) {
        CraftingInput in = grid(pattern, key);
        var r = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, in, level);
        helper.assertTrue(r.isPresent(), "a recipe for " + want + " laid out as " + String.join("/", pattern));
        ItemStack out = r.get().value().assemble(in, level.registryAccess());
        helper.assertTrue(out.is(want) && out.getCount() == n, "made " + out + ", wanted " + n + " " + want);
    }

    // ============================================================ sc01: every part, then every engine, at the table

    /** Every part from its makings (in two woods, the tags hold), then each engine from its parts as its recipe lays them out. */
    @GameTest(template = EMPTY, timeoutTicks = 100, batch = "sc01_parts_and_engines_craft")
    public static void sc01_parts_and_engines_craft(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        for (Item log : new Item[]{ Items.OAK_LOG, Items.SPRUCE_LOG }) {
            Item pl = log == Items.OAK_LOG ? Items.OAK_PLANKS : Items.SPRUCE_PLANKS;
            crafts(helper, level, new String[]{ "L L", "PPP", "L L" }, key('L', log, 'P', pl), SiegeRegistry.partItem(Part.TIMBER_FRAME), 1);
            crafts(helper, level, new String[]{ "SPS", "PNP", "SPS" }, key('S', Items.STICK, 'P', pl, 'N', Items.IRON_NUGGET), SiegeRegistry.partItem(Part.WAGON_WHEEL), 2);
            crafts(helper, level, new String[]{ "LIL" }, key('L', log, 'I', Items.IRON_INGOT), SiegeRegistry.partItem(Part.AXLE), 1);
            crafts(helper, level, new String[]{ "SRS", "PIP" }, key('S', Items.STICK, 'R', Items.STRING, 'P', pl, 'I', Items.IRON_INGOT), SiegeRegistry.partItem(Part.WINDLASS), 1);
            crafts(helper, level, new String[]{ "  R", " L ", "LI " }, key('R', Items.STRING, 'L', log, 'I', Items.IRON_INGOT), SiegeRegistry.partItem(Part.THROWING_ARM), 1);
            crafts(helper, level, new String[]{ "PIP", "CCC", "PCP" }, key('P', pl, 'I', Items.IRON_INGOT, 'C', Items.COBBLESTONE), SiegeRegistry.partItem(Part.COUNTERWEIGHT), 1);
            crafts(helper, level, new String[]{ "PIP", "R R" }, key('P', pl, 'I', Items.IRON_INGOT, 'R', Items.STRING), SiegeRegistry.partItem(Part.BOW_LIMBS), 1);
            crafts(helper, level, new String[]{ "I  ", "ILL", "I  " }, key('I', Items.IRON_INGOT, 'L', log), SiegeRegistry.partItem(Part.RAM_HEAD), 1);
            crafts(helper, level, new String[]{ "HHH", "P P" }, key('H', Items.LEATHER, 'P', pl), SiegeRegistry.partItem(Part.HIDE_ROOF), 1);
        }
        crafts(helper, level, new String[]{ "R R", " H " }, key('R', Items.STRING, 'H', Items.LEATHER), SiegeRegistry.partItem(Part.SLING), 1);
        crafts(helper, level, new String[]{ "RWR", "RWR" }, key('R', Items.STRING, 'W', Items.WHITE_WOOL), SiegeRegistry.partItem(Part.TORSION_SKEIN), 1);
        crafts(helper, level, new String[]{ "RWR", "RWR" }, key('R', Items.STRING, 'W', Items.RED_WOOL), SiegeRegistry.partItem(Part.TORSION_SKEIN), 1);
        crafts(helper, level, new String[]{ "III", "  B", "III" }, key('I', Items.IRON_INGOT, 'B', Items.IRON_BLOCK), SiegeRegistry.partItem(Part.GUN_BARREL), 1);
        // A shaped recipe takes its mirror too: the arm laid the other way.
        crafts(helper, level, new String[]{ "R  ", " L ", " IL" }, key('R', Items.STRING, 'L', Items.BIRCH_LOG, 'I', Items.IRON_INGOT), SiegeRegistry.partItem(Part.THROWING_ARM), 1);

        Item frame = SiegeRegistry.partItem(Part.TIMBER_FRAME), wheel = SiegeRegistry.partItem(Part.WAGON_WHEEL), axle = SiegeRegistry.partItem(Part.AXLE),
            windlass = SiegeRegistry.partItem(Part.WINDLASS), arm = SiegeRegistry.partItem(Part.THROWING_ARM);
        crafts(helper, level, new String[]{ "SAC", "FXF", "WNW" }, key('S', SiegeRegistry.partItem(Part.SLING), 'A', arm, 'C', SiegeRegistry.partItem(Part.COUNTERWEIGHT),
            'F', frame, 'X', axle, 'W', wheel, 'N', windlass), SiegeRegistry.TREBUCHET.get(), 1);
        crafts(helper, level, new String[]{ " A ", "KFN", "W W" }, key('A', arm, 'K', SiegeRegistry.partItem(Part.TORSION_SKEIN), 'F', frame, 'N', windlass, 'W', wheel),
            SiegeRegistry.MANGONEL.get(), 1);
        crafts(helper, level, new String[]{ " B ", " F ", "WNW" }, key('B', SiegeRegistry.partItem(Part.BOW_LIMBS), 'F', frame, 'N', windlass, 'W', wheel),
            SiegeRegistry.BALLISTA.get(), 1);
        crafts(helper, level, new String[]{ " G ", " F ", "WXW" }, key('G', SiegeRegistry.partItem(Part.GUN_BARREL), 'F', frame, 'X', axle, 'W', wheel),
            SiegeRegistry.CANNON.get(), 1);
        crafts(helper, level, new String[]{ " O ", "HF ", "W W" }, key('O', SiegeRegistry.partItem(Part.HIDE_ROOF), 'H', SiegeRegistry.partItem(Part.RAM_HEAD), 'F', frame, 'W', wheel),
            SiegeRegistry.BATTERING_RAM.get(), 1);

        // The old one-shot recipe is gone: raw logs, iron, string and stone no longer make a trebuchet.
        CraftingInput old = grid(new String[]{ "LIL", "SCS", "LIL" }, key('L', Items.OAK_LOG, 'I', Items.IRON_INGOT, 'S', Items.STRING, 'C', Items.COBBLESTONE));
        helper.assertTrue(level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, old, level).isEmpty(), "the old trebuchet recipe is gone");

        // Every part on the price list, worth something, below the engines it goes into; and somebody makes it.
        for (Part p : Part.values()) {
            Item it = SiegeRegistry.partItem(p);
            helper.assertTrue(Prices.known(it) && Prices.each(it) > 0, p + " priced: " + Prices.each(it));
            helper.assertTrue(!Makers.of(it).isEmpty(), p + " has a maker");
            for (Engine k : p.usedIn()) {
                helper.assertTrue(Prices.each(SiegeRegistry.engineItem(k)) > Prices.each(it), k + " worth more than its " + p);
            }
        }
        helper.succeed();
    }

    // ============================================================ sc02: put down, assembled, taken down whole

    /**
     * A player uses a ballista on the ground: it goes up there (the item spent), half-built, and puts itself together in a few
     * seconds; sneak and hit it and it comes back whole as the item.
     */
    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "sc02_placed_engine_assembles")
    public static void sc02_placed_engine_assembles(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        SiegeFieldGameTests.start(level);
        int x0 = X + 2000;
        SiegeFieldGameTests.arena(level, x0, 20, 8);
        ServerPlayer p = SiegeFieldGameTests.player(helper, x0 - 3.5, Y, Z + 0.5);
        p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);        // the mock player is made creative: a survival hand spends the item
        p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(SiegeRegistry.BALLISTA.get()));
        BlockPos ground = new BlockPos(x0, Y - 1, Z);
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(ground).add(0, 0.5, 0), Direction.UP, ground, false);
        InteractionResult res = p.getMainHandItem().useOn(new UseOnContext(p, InteractionHand.MAIN_HAND, hit));
        helper.assertTrue(res.consumesAction(), "put down: " + res);
        List<SiegeEngineEntity> up = level.getEntitiesOfClass(SiegeEngineEntity.class, new AABB(ground).inflate(3));
        helper.assertTrue(up.size() == 1, "one engine up: " + up.size());
        SiegeEngineEntity e = up.get(0);
        helper.assertTrue(p.getMainHandItem().isEmpty(), "the item spent");
        helper.assertTrue(e.state() == SiegeEngineEntity.State.BUILDING && e.build() < 0.2F, "going up: " + e.state() + " " + e.build());
        long t0 = level.getGameTime();
        helper.succeedWhen(() -> {
            helper.assertTrue(e.state() == SiegeEngineEntity.State.IDLE && e.build() >= 1.0F, "still assembling: " + e.build());
            long took = level.getGameTime() - t0;
            helper.assertTrue(took <= 120, "a short assembly (three seconds or so): " + took);
            p.setShiftKeyDown(true);
            e.hurt(level.damageSources().playerAttack(p), 1.0F);
            helper.assertTrue(e.isRemoved(), "taken down by its maker's sneaking blow");
            helper.assertTrue(p.getInventory().countItem(SiegeRegistry.BALLISTA.get()) == 1, "and back whole in the pack");
            Kit.log("sc02 assembled in " + took + " ticks; taken down whole");
        });
    }

    // ============================================================ sc03: a town makes the parts, then the engine

    /**
     * A town at war that knows Siege Engines: its hands make a ram's parts out of the stores one at a visit (the frame, the
     * head, the roof, a pair of wheels), each into the stores, then put the ram together of them, the parts gone and the
     * stores down by just the makings; a town with no leather in its stores never starts on the ram.
     */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "sc03_town_makes_the_parts")
    public static void sc03_town_makes_the_parts(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        SiegeFieldGameTests.start(level);
        int x0 = X + 4000;
        Villages.Village a = SiegeFieldGameTests.town(level, x0, Z, 6), b = SiegeFieldGameTests.town(level, x0 + 300, Z, 4);
        helper.assertTrue(a != null && b != null, "two towns");
        com.jrpetty.mcassistant.entity.Wars.begin(a.id(), b.id(), level.getDayTime() / 24000L);
        List<BlockPos> chests = Villages.storeChests(level, a.id());
        helper.assertTrue(!chests.isEmpty(), "the stores");
        for (BlockPos at : chests) {
            if (!(level.getBlockEntity(at) instanceof Container box)) continue;
            for (int i = 0; i < box.getContainerSize(); i++) box.setItem(i, ItemStack.EMPTY);
            box.setChanged();
        }
        Container c = (Container) level.getBlockEntity(chests.get(0));
        // No leather: the ram (a hide roof) can't be made, and nothing is begun.
        ItemStack[] goods = { new ItemStack(Items.OAK_LOG, 64), new ItemStack(Items.OAK_PLANKS, 64), new ItemStack(Items.IRON_INGOT, 20),
            new ItemStack(Items.STICK, 32), new ItemStack(Items.IRON_NUGGET, 8) };
        for (int i = 0; i < goods.length; i++) c.setItem(i, goods[i]);
        c.setChanged();
        SiegeWorks.resetForTests();
        String none = SiegeWorks.makeOne(level, a.id());
        helper.assertTrue(none.isEmpty() && SiegeTown.stores(level, a.id(), s -> s.is(SiegeRegistry.partItem(Part.TIMBER_FRAME))) == 0,
            "short of leather, no ram begun: " + none);
        c.setItem(goods.length, new ItemStack(Items.LEATHER, 3));
        c.setChanged();
        int iron0 = SiegeTown.stores(level, a.id(), s -> s.is(Items.IRON_INGOT));
        List<String> made = new ArrayList<>();
        for (int i = 0; i < 8 && made.stream().noneMatch(w -> w.startsWith("built")); i++) made.add(SiegeWorks.makeOne(level, a.id()));
        Kit.log("sc03 " + made);
        helper.assertTrue(made.size() == 5 && made.get(4).equals("built a battering ram"), "four parts, then the ram: " + made);
        for (Line<Part> l : Engine.RAM.bill()) {
            helper.assertTrue(made.stream().anyMatch(w -> w.contains(l.what().title.toLowerCase(java.util.Locale.ROOT))), "made its " + l.what());
            helper.assertTrue(SiegeTown.stores(level, a.id(), s -> s.is(SiegeRegistry.partItem(l.what()))) == 0, "its " + l.what() + " used up");
        }
        helper.assertTrue(SiegeTown.stores(level, a.id(), s -> s.is(SiegeRegistry.BATTERING_RAM.get())) == 1, "the ram in the stores");
        int iron1 = SiegeTown.stores(level, a.id(), s -> s.is(Items.IRON_INGOT));
        helper.assertTrue(iron0 - iron1 == 3, "the ram head's three bars and no more: " + (iron0 - iron1));
        helper.assertTrue(SiegeTown.stores(level, a.id(), s -> s.is(Items.LEATHER)) == 0, "the roof's three hides");
        // Siege Engines learnt: the trebuchet's parts begin (the stores run to them, but for the leather of its sling).
        Inventions.grant(level, a.id(), Invention.SIEGE_ENGINES);
        c.setItem(goods.length, new ItemStack(Items.LEATHER, 1));
        c.setItem(goods.length + 1, new ItemStack(Items.STRING, 16));
        c.setItem(goods.length + 2, new ItemStack(Items.COBBLESTONE, 32));
        c.setChanged();
        String next = SiegeWorks.makeOne(level, a.id());
        helper.assertTrue(next.contains("for a trebuchet"), "then the trebuchet's parts: " + next);
        helper.succeed();
    }
}
