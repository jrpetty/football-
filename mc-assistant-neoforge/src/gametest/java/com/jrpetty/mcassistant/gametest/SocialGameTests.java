package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.McAssistantMod;
import com.jrpetty.mcassistant.Showcase;
import com.jrpetty.mcassistant.block.CafeChairBlock;
import com.jrpetty.mcassistant.block.CafeTableBlock;
import com.jrpetty.mcassistant.block.FurnitureBlock;
import com.jrpetty.mcassistant.block.LitterBinBlock;
import com.jrpetty.mcassistant.block.LitterBinBlockEntity;
import com.jrpetty.mcassistant.block.ParasolBlock;
import com.jrpetty.mcassistant.block.ParkBenchBlock;
import com.jrpetty.mcassistant.block.PicnicTableBlock;
import com.jrpetty.mcassistant.block.VillageFolkSpawnerBlock;
import com.jrpetty.mcassistant.block.Wood;
import com.jrpetty.mcassistant.entity.AssistantEntity.StationTask;
import com.jrpetty.mcassistant.entity.Attractiveness;
import com.jrpetty.mcassistant.entity.Cafe;
import com.jrpetty.mcassistant.entity.CoinCensus;
import com.jrpetty.mcassistant.entity.Footways;
import com.jrpetty.mcassistant.entity.Makers;
import com.jrpetty.mcassistant.entity.Market;
import com.jrpetty.mcassistant.entity.Outings;
import com.jrpetty.mcassistant.entity.Prices;
import com.jrpetty.mcassistant.entity.Seating;
import com.jrpetty.mcassistant.entity.Settlers;
import com.jrpetty.mcassistant.entity.SiteClaims;
import com.jrpetty.mcassistant.entity.Social;
import com.jrpetty.mcassistant.entity.StreetAmenities;
import com.jrpetty.mcassistant.entity.Tiers;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.jrpetty.mcassistant.entity.Villages;
import com.jrpetty.mcassistant.entity.ZoneChests;
import com.jrpetty.mcassistant.entity.goal.BuildGoal;
import com.jrpetty.mcassistant.item.FurnitureItem;
import com.jrpetty.mcassistant.item.StreetItems;
import com.jrpetty.mcassistant.village.Ledger;
import com.jrpetty.mcassistant.village.TownPlan;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.BlockItemStateProperties;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * [social] The street furniture, the outings and why people want to live here.
 * <ul>
 * <li><b>so01</b>: the pieces: a spruce bench's recipe makes spruce benches, set down spruce and picked up spruce; benches
 *     side by side join (left, middle, right); seats (one to a bench, two facing over a picnic table); a parasol through a
 *     café table; a litter bin filling; the ages and the makers; the pillar's bills.</li>
 * <li><b>so02</b>: the town sets its furniture out organically: benches made at the storehouse bench out of the stores'
 *     spruce (the stores the poorer for it), set beside the streets (never on one, nor the square); a café table and two
 *     chairs facing it on the café's terrace. They claim no ground: a site laid out over a bench later, the bench is taken
 *     up into the stores, in its wood.</li>
 * <li><b>so03</b>: friends: one asks the other to meet it on a bench; they sit side by side and talk, and like each other the
 *     better.</li>
 * <li><b>so04</b>: a drink at the tavern with real coin: out of the purse into the till, the stores the poorer by the drink,
 *     the census not a penny out.</li>
 * <li><b>so05</b>: a player sits on a bench and a folk who likes it comes and sits beside it.</li>
 * <li><b>so06</b>: an evening across a town with its streets, tavern and café: the folk off out spread over the town (few
 *     in the square), on several kinds of outing.</li>
 * <li><b>so07</b>: the habitat: amenities and friendships raise the reckoning, and a better habitat draws newcomers sooner
 *     and has its children sooner; a poor one slows.</li>
 * <li><b>so08</b>: a player treats a friend to a drink: they meet at the tavern, the player pays in coin, the friend is the
 *     warmer for it.</li>
 * </ul>
 * x 9,100,000 to 9,120,000 on z 41,234.
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class SocialGameTests {

    private static final String EMPTY = "empty";
    private static final int Z = 41234;

    // ------------------------------------------------------------------ the ground and the town

    private record Town(UUID id, Villages.Village v, BlockPos heart, List<Container> stores, List<VillageFolkEntity> folk) {}

    private static BlockPos flat(ServerLevel level, int cx, int cz, int r) {
        BlockPos mid = Kit.surface(level, cx, cz);
        int y = mid.getY();
        for (int x = cx - r; x <= cx + r; x++) {
            for (int z = cz - r; z <= cz + r; z++) {
                for (int dy = -3; dy < 0; dy++) {
                    level.setBlock(new BlockPos(x, y + dy, z), dy == -1 ? Blocks.GRASS_BLOCK.defaultBlockState() : Blocks.DIRT.defaultBlockState(), 2 | 16);
                }
                for (int dy = 0; dy < 24; dy++) {
                    BlockPos p = new BlockPos(x, y + dy, z);
                    if (!level.getBlockState(p).isAir()) level.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16);
                }
            }
        }
        return new BlockPos(cx, y, cz);
    }

    /** A town of so many folk at x, in this age, at this time of day: the founders' chest emptied, four marked chests of stores. */
    private static Town town(GameTestHelper helper, int x, int n, Villages.Age age, long time) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        Kit.noLeftoverPlayers(level);
        level.setDayTime(time);
        level.updateSkyBrightness();
        level.setWeatherParameters(24000, 0, false, false);
        Kit.hold(level, x, Z, 64);
        Kit.prepare(level, x, Z, 64);
        BlockPos heart = flat(level, x, Z, 48);
        List<VillageFolkEntity> folk = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, i == 0 ? heart : heart.south(2 + i % 6).east(i / 6), 0.0F);
            helper.assertTrue(f != null && (folk.isEmpty() || folk.get(0).ownerId().equals(f.ownerId())), "folk " + i + " of the town");
            f.ensurePersona();
            folk.add(f);
        }
        UUID id = folk.get(0).ownerId();
        for (BlockPos p : Villages.storeChests(level, id)) {
            if (level.getBlockEntity(p) instanceof Container c) {
                c.clearContent();
                c.setChanged();
            }
        }
        List<Container> stores = new ArrayList<>();
        for (int k = 0; k < 4; k++) {
            BlockPos at = new BlockPos(heart.getX() + 4 + 2 * k, heart.getY(), heart.getZ() - 4);
            level.setBlock(at, Blocks.CHEST.defaultBlockState(), 3);
            ZoneChests.mark(level, at);
            stores.add((Container) level.getBlockEntity(at));
        }
        Villages.forgetStores(id);
        Villages.forgetStock();
        Villages.ageForTests(id, age);
        return new Town(id, Villages.get(id), heart, stores, folk);
    }

    private static void stock(Town t, ItemStack... goods) {
        int g = 0;
        for (Container c : t.stores()) {
            for (int i = 0; i < c.getContainerSize() && g < goods.length; i++) {
                if (!c.getItem(i).isEmpty()) continue;
                c.setItem(i, goods[g++].copy());
            }
            c.setChanged();
        }
        if (g < goods.length) throw new IllegalStateException("the test's stores are full: " + (goods.length - g) + " over");
        Villages.forgetStock();
    }

    private static int stores(ServerLevel level, Town t, Predicate<ItemStack> what) {
        Villages.forgetStock();
        return Market.stock(level, t.id(), what);
    }

    private static ItemStack[] many(Item it, int n) {
        List<ItemStack> out = new ArrayList<>();
        while (n > 0) {
            int k = Math.min(n, it.getDefaultMaxStackSize());
            out.add(new ItemStack(it, k));
            n -= k;
        }
        return out.toArray(new ItemStack[0]);
    }

    private static ItemStack[] join(ItemStack[]... parts) {
        List<ItemStack> out = new ArrayList<>();
        for (ItemStack[] p : parts) out.addAll(List.of(p));
        return out.toArray(new ItemStack[0]);
    }

    /** A building of the town, stamped here facing north and on its books. */
    private static Ledger.Building building(ServerLevel level, UUID village, String structure, BlockPos at) {
        BlockPos p = Kit.surface(level, at.getX(), at.getZ());
        BuildGoal.stamp(level, structure, p, Direction.NORTH, 13, Showcase.painter(Showcase.OAK));
        Ledger.built(village, structure, p, Direction.NORTH);
        return new Ledger.Building(structure, p, Direction.NORTH);
    }

    /** A bench of so many blocks along x, facing this way, on the town's books. */
    private static List<BlockPos> bench(ServerLevel level, Town t, BlockPos at, int n, Direction facing) {
        List<BlockPos> out = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            BlockPos p = Kit.surface(level, at.getX() + i, at.getZ());
            level.setBlock(p, StreetItems.PARK_BENCH.get().defaultBlockState().setValue(FurnitureBlock.FACING, facing), Block.UPDATE_ALL);
            out.add(p);
        }
        for (BlockPos p : out) {
            level.setBlock(p, Block.updateFromNeighbourShapes(level.getBlockState(p), level, p), Block.UPDATE_ALL);
            StreetAmenities.addForTests(t.id(), StreetAmenities.BENCH, p);
        }
        return out;
    }

    private static void moveTo(VillageFolkEntity f, BlockPos at) {
        f.getNavigation().stop();
        f.teleportTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
    }

    private static CraftingRecipe recipe(ServerLevel level, String name) {
        Optional<RecipeHolder<?>> h = level.getRecipeManager().byKey(ResourceLocation.fromNamespaceAndPath(McAssistantMod.MODID, name));
        return h.isPresent() && h.get().value() instanceof CraftingRecipe r ? r : null;
    }

    // ============================================================ so01 the pieces

    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "so01_the_pieces")
    public static void so01_the_pieces(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 9_100_000, 2, Villages.Age.STONE, 2000);
        List<String> wanting = new ArrayList<>();
        // A spruce bench's recipe makes spruce benches; set down from the stack, it is spruce; picked up, spruce again.
        CraftingRecipe r = recipe(level, "park_bench_spruce");
        ItemStack made = r == null ? ItemStack.EMPTY : r.getResultItem(level.registryAccess());
        if (made.getCount() != 2 || FurnitureItem.wood(made) != Wood.SPRUCE) wanting.add("the spruce recipe made " + made);
        if (!made.getHoverName().getString().startsWith("Spruce")) wanting.add("its name: " + made.getHoverName().getString());
        BlockItemStateProperties props = made.getOrDefault(DataComponents.BLOCK_STATE, BlockItemStateProperties.EMPTY);
        BlockState set = props.apply(StreetItems.PARK_BENCH.get().defaultBlockState());
        if (set.getValue(Wood.PROPERTY) != Wood.SPRUCE) wanting.add("set down as " + set.getValue(Wood.PROPERTY));
        if (FurnitureItem.wood(FurnitureBlock.stackOf(StreetItems.PARK_BENCH.get(), set)) != Wood.SPRUCE) wanting.add("picked up not spruce");
        CraftingRecipe red = recipe(level, "parasol_red");
        if (red == null || FurnitureItem.colour(red.getResultItem(level.registryAccess())) != net.minecraft.world.item.DyeColor.RED) wanting.add("the red parasol");
        // Benches side by side join: left, middle, right (the sitter facing north, its left the west).
        List<BlockPos> row = bench(level, t, t.heart().offset(20, 0, 20), 3, Direction.NORTH);
        ParkBenchBlock.Part[] want = { ParkBenchBlock.Part.LEFT, ParkBenchBlock.Part.MIDDLE, ParkBenchBlock.Part.RIGHT };
        for (int i = 0; i < 3; i++) {
            ParkBenchBlock.Part got = level.getBlockState(row.get(i)).getValue(ParkBenchBlock.PART);
            if (got != want[i]) wanting.add("bench " + i + " is " + got + ", not " + want[i]);
        }
        // Seats: one to a bench facing out, two facing each other over a picnic table.
        if (Seating.spots(level, row.get(0)).size() != 1) wanting.add("a bench's seats: " + Seating.spots(level, row.get(0)).size());
        // [bench485] A wall come down on the middle of it: no seat there, nor with a block where a sitter's head goes.
        level.setBlock(row.get(1).above(), Blocks.DIORITE.defaultBlockState(), Block.UPDATE_ALL);
        level.setBlock(row.get(2).above(2), Blocks.DIORITE.defaultBlockState(), Block.UPDATE_ALL);
        int under = Seating.spots(level, row.get(1)).size() + Seating.spots(level, row.get(2)).size(), clear = Seating.spots(level, row.get(0)).size();
        if (under != 0 || clear != 1) wanting.add("seats under a wall: " + under + ", and beside it " + clear);
        level.removeBlock(row.get(1).above(), false);
        level.removeBlock(row.get(2).above(2), false);
        BlockPos picnic = Kit.surface(level, t.heart().getX() + 20, t.heart().getZ() + 26);
        level.setBlock(picnic, StreetItems.PICNIC_TABLE.get().defaultBlockState(), Block.UPDATE_ALL);
        List<FurnitureBlock.Seat> ps = StreetItems.PICNIC_TABLE.get().seats(level.getBlockState(picnic));
        if (ps.size() != 2 || ps.get(0).looks() != ps.get(1).looks().getOpposite()) wanting.add("the picnic table's seats: " + ps);
        // A parasol set on a café table goes through it.
        BlockPos table = Kit.surface(level, t.heart().getX() + 26, t.heart().getZ() + 20);
        level.setBlock(table, StreetItems.CAFE_TABLE.get().defaultBlockState(), Block.UPDATE_ALL);
        level.setBlock(table.above(), Block.updateFromNeighbourShapes(StreetItems.PARASOL.get().defaultBlockState(), level, table.above()), Block.UPDATE_ALL);
        if (!level.getBlockState(table.above()).getValue(ParasolBlock.ON_TABLE)) wanting.add("the parasol is not through the table");
        // A litter bin fills, and shows it.
        BlockPos bin = Kit.surface(level, t.heart().getX() + 30, t.heart().getZ() + 20);
        level.setBlock(bin, StreetItems.LITTER_BIN.get().defaultBlockState(), Block.UPDATE_ALL);
        if (level.getBlockEntity(bin) instanceof LitterBinBlockEntity be) {
            be.drop(new ItemStack(Items.GLASS_BOTTLE, 3));
            for (Item it : List.of(Items.BOWL, Items.PAPER, Items.STICK, Items.BONE, Items.STRING, Items.FEATHER)) be.drop(new ItemStack(it));
            if (be.count() != 9 || level.getBlockState(bin).getValue(LitterBinBlock.FILL) != 3) wanting.add("the bin: " + be.count() + ", fill "
                + level.getBlockState(bin).getValue(LitterBinBlock.FILL));
        } else wanting.add("no bin's keeping");
        // The ages, the makers, the worth.
        for (var it : StreetItems.allItems()) {
            Item item = it.get();
            if (Makers.of(item).isEmpty()) wanting.add(item + " has no maker");
            if (!Prices.known(item)) wanting.add(item + " has no worth");
        }
        if (Tiers.of(level, StreetItems.PARK_BENCH_ITEM.get()) != Villages.Age.WOOD) wanting.add("the bench is " + Tiers.of(level, StreetItems.PARK_BENCH_ITEM.get()));
        if (Tiers.of(level, StreetItems.DRINKING_FOUNTAIN_ITEM.get()) != Villages.Age.STONE) wanting.add("the fountain is "
            + Tiers.of(level, StreetItems.DRINKING_FOUNTAIN_ITEM.get()));
        // The pillar's bills: the town's own.
        com.jrpetty.mcassistant.village.Chronicle.record(t.id(), level.getDayTime() / 24000L, "the first bench went up by the avenue");
        List<String> bills = StreetAmenities.bills(level, t.v());
        if (bills.stream().noneMatch(b -> b.contains("first bench"))) wanting.add("the bills: " + bills);
        Kit.log("[VT] so01 bills " + bills + "; wanting " + wanting);
        helper.assertTrue(wanting.isEmpty(), String.join("; ", wanting));
        helper.succeed();
    }

    // ============================================================ so02 the town sets its furniture out

    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "so02_town_sets_out")
    public static void so02_town_sets_out(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 9_102_000, 12, Villages.Age.STONE, 2000);
        StreetAmenities.standDownForTests(false);
        stock(t, join(many(Items.SPRUCE_PLANKS, 128), many(Items.SPRUCE_SLAB, 64), many(Items.STICK, 64), many(Items.SPRUCE_LOG, 32),
            many(Items.CRAFTING_TABLE, 1), many(Items.WHITE_WOOL, 8), many(Items.DIRT, 8), many(Items.POPPY, 8)));
        Ledger.Building cafe = building(level, t.id(), "cafe", t.heart().offset(26, 0, -26));
        int planks = stores(level, t, s -> s.is(Items.SPRUCE_PLANKS) || s.is(Items.SPRUCE_SLAB));
        for (int i = 0; i < 40; i++) StreetAmenities.workForTests(level, t.v());
        int after = stores(level, t, s -> s.is(Items.SPRUCE_PLANKS) || s.is(Items.SPRUCE_SLAB));
        List<String> wanting = new ArrayList<>();
        int benches = 0, tables = 0, chairs = 0;
        for (StreetAmenities.Piece p : StreetAmenities.pieces(t.id())) {
            BlockState st = level.getBlockState(p.pos());
            int dx = p.pos().getX() - t.heart().getX(), dz = p.pos().getZ() - t.heart().getZ();
            if (!(st.getBlock() instanceof FurnitureBlock)) { wanting.add(p.kind() + " at " + p.pos().toShortString() + " is not there"); continue; }
            if (com.jrpetty.mcassistant.entity.Layouts.street(t.id(), dx, dz) || TownPlan.isSquare(dx, dz)) wanting.add(p.kind() + " on a street or the square at " + dx + "," + dz);
            if (st.hasProperty(Wood.PROPERTY) && st.getValue(Wood.PROPERTY) != Wood.SPRUCE) wanting.add(p.kind() + " in " + st.getValue(Wood.PROPERTY));
            if (st.getBlock() instanceof ParkBenchBlock) benches++;
            if (st.getBlock() instanceof CafeTableBlock && p.pos().distSqr(cafe.anchor()) < 16 * 16) tables++;
            if (st.getBlock() instanceof CafeChairBlock) {
                BlockPos front = p.pos().relative(st.getValue(FurnitureBlock.FACING));
                if (level.getBlockState(front).getBlock() instanceof CafeTableBlock) chairs++;
                else wanting.add("a chair facing away from its table at " + p.pos().toShortString());
            }
        }
        boolean claimed = SiteClaims.own(t.id()).stream().anyMatch(c -> c.kind().equals("street furniture"));
        Kit.log("[VT] so02 " + StreetAmenities.pieces(t.id()).size() + " pieces: " + benches + " benches, " + tables + " café tables, " + chairs
            + " chairs facing them; the stores' spruce " + planks + " -> " + after + "; claimed " + claimed + "; short: " + StreetAmenities.shortForTests(t.id())
            + "; wanting " + wanting);
        // A site laid out over one of the benches since (a borrow pit, say): the bench is taken up into the stores.
        BlockPos gone = StreetAmenities.pieces(t.id()).stream().filter(p -> p.kind().equals(StreetAmenities.BENCH)).map(StreetAmenities.Piece::pos)
            .findFirst().orElse(null);
        int benchesStored = 0;
        if (gone != null) {
            SiteClaims.claim(t.id(), "borrow pit", gone.getX() - 1, gone.getZ() - 1, gone.getX() + 1, gone.getZ() + 1);
            int before = stores(level, t, s -> s.is(StreetItems.PARK_BENCH_ITEM.get()));
            StreetAmenities.workForTests(level, t.v());
            benchesStored = stores(level, t, s -> s.is(StreetItems.PARK_BENCH_ITEM.get())) - before;
            SiteClaims.release(t.id(), "borrow pit");
            Kit.log("[VT] so02 the bench at " + gone.toShortString() + " in the pit's way: " + level.getBlockState(gone) + "; benches into the stores " + benchesStored);
        }
        helper.assertTrue(benches >= 2, "benches set out: " + benches + " (short: " + StreetAmenities.shortForTests(t.id()) + ")");
        helper.assertTrue(tables >= 1 && chairs >= 2, "a café table on the terrace with chairs facing it: " + tables + " / " + chairs);
        helper.assertTrue(after < planks, "made out of the stores' timber: " + planks + " -> " + after);
        // [tidy6] Nothing an onlooker would count as mess by any piece (MessCensus).
        List<String> mess = new ArrayList<>();
        for (MessCensus.Find fd : MessCensus.count(level, t.v()).finds) {
            for (StreetAmenities.Piece p : StreetAmenities.pieces(t.id())) {
                if (Math.max(Math.abs(fd.pos().getX() - p.pos().getX()), Math.abs(fd.pos().getZ() - p.pos().getZ())) <= 1) { mess.add(fd.cat() + " by the " + p.kind()); break; }
            }
        }
        helper.assertTrue(mess.isEmpty(), "no mess by the pieces: " + mess);
        helper.assertTrue(!claimed, "the pieces claim no ground (a market place or a park may want the lot's edge)");
        helper.assertTrue(gone != null && !(level.getBlockState(gone).getBlock() instanceof FurnitureBlock) && benchesStored == 1
            && StreetAmenities.pieces(t.id()).stream().noneMatch(p -> p.pos().equals(gone)), "a bench in a new site's way taken up into the stores");
        helper.assertTrue(wanting.isEmpty(), String.join("; ", wanting));
        helper.succeed();
    }

    // ============================================================ so03 friends on a bench

    @GameTest(template = EMPTY, timeoutTicks = 1600, batch = "so03_friends_bench")
    public static void so03_friends_bench(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 9_104_000, 3, Villages.Age.STONE, 12600);
        Outings.standDownForTests(false);
        VillageFolkEntity a = t.folk().get(1), b = t.folk().get(2);
        a.life().setTraitsForTests(Social.Trait.SOCIABLE, Social.Trait.CHEERFUL);
        b.life().setTraitsForTests(Social.Trait.EASYGOING, Social.Trait.CHEERFUL);
        a.life().feel(b.getUUID(), b.displayNameCap(), 45);
        b.life().feel(a.getUUID(), a.displayNameCap(), 45);
        List<BlockPos> row = bench(level, t, t.heart().offset(18, 0, 18), 2, Direction.NORTH);
        moveTo(a, row.get(0).north(3));
        moveTo(b, row.get(1).north(5));
        int[] before = { a.life().affinity(b.getUUID()) };
        Outings.forceForTests(a, Outings.Kind.FRIENDS);
        int[] seatedAt = { -1 };
        helper.onEachTick(() -> {
            Outings.goForTests(a);
            Outings.goForTests(b);
            if (seatedAt[0] < 0 && Seating.seated(a) && Seating.seated(b)) seatedAt[0] = (int) helper.getTick();
        });
        helper.succeedWhen(() -> {
            Seating.Spot sa = Seating.spotOf(a), sb = Seating.spotOf(b);
            helper.assertTrue(Seating.seated(a) && Seating.seated(b), "both sat down: " + a.hobbyNow() + " / " + b.hobbyNow());
            helper.assertTrue(sa != null && sb != null && Seating.beside(level, sa).contains(sb), "side by side: " + sa + " / " + sb);
            int now = a.life().affinity(b.getUUID());
            helper.assertTrue(now > before[0], "talking, and the warmer for it: " + before[0] + " -> " + now);
            Kit.log("[VT] so03 " + a.displayNameCap() + " and " + b.displayNameCap() + " on the bench from tick " + seatedAt[0] + ": "
                + a.hobbyNow() + "; affinity " + before[0] + " -> " + now);
        });
    }

    // ============================================================ so04 a drink with real coin

    @GameTest(template = EMPTY, timeoutTicks = 1200, batch = "so04_drink_coin")
    public static void so04_drink_coin(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 9_106_000, 3, Villages.Age.STONE, 12600);
        Outings.standDownForTests(false);
        Ledger.Building tav = building(level, t.id(), "tavern", t.heart().offset(22, 0, -22));
        List<ItemStack> drinks = new ArrayList<>();
        for (int i = 0; i < 4; i++) drinks.add(Cafe.drink(Cafe.DRINKS.get(i % Cafe.DRINKS.size())));
        stock(t, drinks.toArray(new ItemStack[0]));
        VillageFolkEntity f = t.folk().get(1);
        com.jrpetty.mcassistant.entity.Diners.staysInForTests(f);
        f.earn(12);
        moveTo(f, tav.anchor());
        Predicate<ItemStack> isDrink = s -> Cafe.drinkOf(s) != null;
        int[] start = { 0, 0, 0 };
        long[] census = { 0 };
        helper.runAtTickTime(2, () -> {
            start[0] = f.purse();
            start[1] = Ledger.coins(t.id());
            start[2] = stores(level, t, isDrink);
            census[0] = CoinCensus.count(t.id());
            Outings.forceForTests(f, Outings.Kind.DRINK);
        });
        helper.onEachTick(() -> {
            if (helper.getTick() > 2) Outings.goForTests(f);
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(helper.getTick() > 3 && f.purse() < start[0], "paid for a drink: " + f.purse() + " of " + start[0] + "; " + f.hobbyNow());
            int paid = start[0] - f.purse();
            int took = Ledger.coins(t.id()) - start[1];
            long drift = CoinCensus.count(t.id()) - census[0];
            int left = stores(level, t, isDrink);
            Kit.log("[VT] so04 paid " + paid + ", the till took " + took + ", census drift " + drift + "; drinks in the stores " + start[2] + " -> " + left
                + "; " + f.hobbyNow() + "; outings today " + Outings.today(t.id()));
            helper.assertTrue(took == paid, "into the till, every coin: paid " + paid + ", took " + took);
            helper.assertTrue(drift == 0, "the census conserved: drift " + drift);
            helper.assertTrue(left < start[2], "the drink out of the stores: " + start[2] + " -> " + left);
            helper.assertTrue(Outings.today(t.id()).getOrDefault(Outings.Kind.DRINK, 0) > 0, "a drink on the town's outings");
        });
    }

    // ============================================================ so05 a player on a bench, a friend beside it

    @GameTest(template = EMPTY, timeoutTicks = 1200, batch = "so05_player_bench")
    public static void so05_player_bench(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 9_108_000, 3, Villages.Age.STONE, 12600);
        Outings.standDownForTests(false);
        List<BlockPos> row = bench(level, t, t.heart().offset(18, 0, 18), 2, Direction.NORTH);
        ServerPlayer p = helper.makeMockServerPlayerInLevel();
        VillageFolkEntity f = t.folk().get(1);
        f.persona().feelFor(p.getUUID(), p.getName().getString(), 45);
        moveTo(f, row.get(1).north(4));
        // The rest of the town over the far side, out of reach of this bench for an evening sit of their own.
        for (VillageFolkEntity g : t.folk()) if (g != f) moveTo(g, Kit.surface(level, t.heart().getX() - 30, t.heart().getZ() - 30));
        boolean[] sat = { false };
        helper.runAtTickTime(2, () -> {
            // Whatever the town began of its own evening in its first ticks (a sit on this, the only bench) set aside: the
            // player's seat and the one beside it are what is under test.
            for (VillageFolkEntity g : t.folk()) {
                Outings.forceForTests(g, null);
                Seating.stand(g);
            }
            sat[0] = Seating.playerSitsForTests(level, p, new Seating.Spot(row.get(0), 0));
            helper.assertTrue(sat[0] && p.isPassenger(), "the player sat on the bench");
            helper.assertTrue(Seating.playerSpot(level, p) != null, "on the bench's seat");
        });
        helper.onEachTick(() -> {
            if (helper.getTick() > 2) Outings.goForTests(f);
        });
        helper.succeedWhen(() -> {
            Seating.Spot s = Seating.spotOf(f);
            helper.assertTrue(Outings.now(f) == Outings.Kind.BESIDE, "come to sit with the player: " + Outings.now(f) + " " + f.hobbyNow());
            helper.assertTrue(Seating.seated(f) && s != null && s.pos().equals(row.get(1)), "sat beside it: " + s + " " + f.hobbyNow());
            Kit.log("[VT] so05 " + f.displayNameCap() + ": " + f.hobbyNow());
            p.stopRiding();
            Kit.noLeftoverPlayers(level);
        });
    }

    // ============================================================ so06 an evening across the town

    @GameTest(template = EMPTY, timeoutTicks = 3000, batch = "so06_evening_spread")
    public static void so06_evening_spread(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 9_110_000, 16, Villages.Age.STONE, 12000);
        Outings.standDownForTests(false);
        StreetAmenities.standDownForTests(false);
        Ledger.Building tav = building(level, t.id(), "tavern", t.heart().offset(26, 0, -26));
        Ledger.Building cafe = building(level, t.id(), "cafe", t.heart().offset(-26, 0, -26));
        List<ItemStack> goods = new ArrayList<>();
        for (int i = 0; i < 12; i++) goods.add(Cafe.drink(Cafe.DRINKS.get(i % Cafe.DRINKS.size())));
        stock(t, join(goods.toArray(new ItemStack[0]), many(Items.BREAD, 48), many(Items.COOKIE, 32), many(Items.SPRUCE_PLANKS, 128),
            many(Items.SPRUCE_SLAB, 64), many(Items.STICK, 64), many(Items.SPRUCE_LOG, 16), many(Items.CRAFTING_TABLE, 1)));
        t.folk().get(1).setStation(cafe.anchor(), StationTask.COOK);
        for (int i = 0; i < 40; i++) StreetAmenities.workForTests(level, t.v());
        for (VillageFolkEntity f : t.folk()) f.earn(10);
        // About the town as the day's work ends (not all stood at the heart where they were raised): round it, off the square.
        for (int i = 2; i < t.folk().size(); i++) {
            double a = Math.PI * 2 * i / t.folk().size();
            int r = 20 + (i % 3) * 5;
            BlockPos at = Kit.surface(level, t.heart().getX() + (int) Math.round(Math.cos(a) * r), t.heart().getZ() + (int) Math.round(Math.sin(a) * r));
            t.folk().get(i).moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0.0F, 0.0F);
        }
        // Friendships, as a town of a while has: everybody a friend or so.
        for (int i = 2; i + 1 < t.folk().size(); i += 2) {
            VillageFolkEntity a = t.folk().get(i), b = t.folk().get(i + 1);
            a.life().feel(b.getUUID(), b.displayNameCap(), 40);
            b.life().feel(a.getUUID(), a.displayNameCap(), 40);
        }
        int[] samples = { 0 }, inSquare = { 0 }, adults = { 0 }, out = { 0 }, outInSquare = { 0 }, tavern = { 0 };
        java.util.Set<String> doing = new java.util.TreeSet<>();
        List<String> seen = new ArrayList<>();
        helper.onEachTick(() -> {
            long tick = helper.getTick();
            // From when the day's shifts are over (dark: Level.isNight) to the first of them in bed.
            if (tick < 1000 || tick > 2100 || tick % 100 != 0) return;
            if (tick == 1100 || tick == 1600 || tick == 2000) {
                StringBuilder sb = new StringBuilder();
                for (VillageFolkEntity f : t.folk()) {
                    sb.append(" | ").append(f.displayNameCap()).append(Footways.square(t.v(), f.getBlockX(), f.getBlockZ()) ? " [square]" : "")
                        .append(Outings.choseTonightForTests(f, level.getDayTime() / 24000L) ? " (chose)" : "").append(Outings.busyForTests(f) ? " (busy)" : "")
                        .append(f.onShift() ? " (on shift)" : "")
                        .append(": ").append(Outings.doing(f) != null ? "out " + Outings.doing(f) : f.isSleeping() ? "asleep" : f.nightNote())
                        .append(f.hobbyNow() == null ? "" : " / " + f.hobbyNow());
                }
                Kit.log("[VT] so06 at " + tick + sb);
            }
            for (VillageFolkEntity f : t.folk()) {
                if (!f.isAlive() || f.isBaby() || f.isSleeping()) continue;
                boolean square = Footways.square(t.v(), f.getBlockX(), f.getBlockZ());
                adults[0]++;
                if (square) inSquare[0]++;
                String what = f.hobbyNow() == null ? "" : f.hobbyNow().replaceAll(" \\(.*\\)", "");
                if (Outings.now(f) != null) doing.add(Outings.now(f).name().toLowerCase(java.util.Locale.ROOT));
                else if (what.contains("tavern")) { doing.add("the tavern"); tavern[0]++; }     // its own evening (Tavern.evening), and as much out
                else if (!what.isEmpty()) doing.add(what);
                if (Outings.now(f) != null) {
                    out[0]++;
                    if (square) {
                        outInSquare[0]++;
                        if (seen.size() < 24) seen.add(f.displayNameCap() + "@" + (f.getBlockX() - t.heart().getX()) + "," + (f.getBlockZ() - t.heart().getZ())
                            + (f.getNavigation().isDone() ? " still" : " walking") + " " + Outings.doing(f) + "/" + f.hobbyNow());
                    }
                }
            }
            samples[0]++;
        });
        helper.runAtTickTime(2200, () -> {
            Map<Outings.Kind, Integer> kinds = Outings.today(t.id());
            double share = out[0] == 0 ? 1 : outInSquare[0] / (double) out[0];
            Kit.log("[VT] so06 " + StreetAmenities.pieces(t.id()).size() + " pieces out; " + samples[0] + " looks: " + outInSquare[0] + " of " + out[0]
                + " out on an outing in the square (" + Math.round(share * 100) + "%); all the folk: " + inSquare[0] + " of " + adults[0]
                + " (the rest keep to their own evenings: a hobby, company, the fallback stroll at the heart); outings " + kinds + "; spent "
                + Outings.spentToday(t.id()) + "; no outing: " + Outings.whyNotForTests() + "; the town about " + doing
                + "; coin trade " + com.jrpetty.mcassistant.entity.EconomyEra.market(t.id()) + "; out in the square: " + seen);
            helper.assertTrue((out[0] + tavern[0]) * 6 >= adults[0], "a good part of the town out of an evening: " + out[0] + " and " + tavern[0] + " at the tavern of " + adults[0] + " folk-looks");
            helper.assertTrue(share <= 0.15 || outInSquare[0] <= 6, "the outings spread over the town, not the square: " + Math.round(share * 100) + "%");
            helper.assertTrue(kinds.size() >= 2 && doing.size() >= 4 || doing.size() >= 5, "several kinds of outing, and the evening's other doings besides: " + kinds + " " + doing);
            helper.succeed();
        });
    }

    // ============================================================ so07 why people want to live here

    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "so07_attractiveness")
    public static void so07_attractiveness(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 9_112_000, 12, Villages.Age.STONE, 2000);
        stock(t, many(Items.BREAD, 64));
        Attractiveness.Reading bare = Attractiveness.reckon(level, t.v());
        long gapBare = Settlers.drawGap(t.id());
        // The amenities: benches, bins, a fountain, a café with its cook, a tavern; and friendships.
        for (int i = 0; i < 4; i++) bench(level, t, t.heart().offset(18 + i * 4, 0, 18), 2, Direction.NORTH);
        for (int i = 0; i < 2; i++) {
            BlockPos bin = Kit.surface(level, t.heart().getX() + 18 + i * 8, t.heart().getZ() + 22);
            level.setBlock(bin, StreetItems.LITTER_BIN.get().defaultBlockState(), Block.UPDATE_ALL);
            StreetAmenities.addForTests(t.id(), StreetAmenities.BIN, bin);
        }
        BlockPos fountain = Kit.surface(level, t.heart().getX() + 30, t.heart().getZ() + 22);
        level.setBlock(fountain, StreetItems.DRINKING_FOUNTAIN.get().defaultBlockState(), Block.UPDATE_ALL);
        StreetAmenities.addForTests(t.id(), StreetAmenities.FOUNTAIN, fountain);
        Ledger.Building cafe = building(level, t.id(), "cafe", t.heart().offset(-26, 0, -26));
        t.folk().get(1).setStation(cafe.anchor(), StationTask.COOK);
        building(level, t.id(), "tavern", t.heart().offset(26, 0, -26));
        for (int i = 0; i < t.folk().size(); i++) {
            for (int j = 0; j < t.folk().size(); j++) {
                if (i == j || Math.abs(i - j) > 2) continue;
                t.folk().get(i).life().feel(t.folk().get(j).getUUID(), t.folk().get(j).displayNameCap(), 40);
            }
        }
        Attractiveness.Reading rich = Attractiveness.reckon(level, t.v());
        long gapRich = Settlers.drawGap(t.id());
        Kit.log("[VT] so07 bare " + bare.score() + " " + bare.parts() + "; gap " + gapBare);
        Kit.log("[VT] so07 rich " + rich.score() + " " + rich.parts() + "; gap " + gapRich);
        helper.assertTrue(rich.score() >= bare.score() + 8, "amenities and friends raise the habitat: " + bare.score() + " -> " + rich.score());
        helper.assertTrue(gapRich < gapBare, "and newcomers come sooner: " + gapBare + " -> " + gapRich);
        helper.assertTrue(rich.parts().stream().anyMatch(p -> p.name().equals("Seats out of doors")), "the benches counted");
        // The formula: a great habitat nearly three times as fast, a poor one slower; births likewise.
        helper.assertTrue(Attractiveness.drawScaleAt(100) < 0.4 && Attractiveness.drawScaleAt(50) == 1.0 && Attractiveness.drawScaleAt(10) > 1.5,
            "the draw's scale: " + Attractiveness.drawScaleAt(100) + " / " + Attractiveness.drawScaleAt(10));
        Attractiveness.scoreForTests(t.id(), 20);
        long gapPoor = Settlers.drawGap(t.id());
        helper.assertTrue(gapPoor > gapBare, "a poor habitat slows them: " + gapBare + " -> " + gapPoor);
        // The births: the gap between children halved at the best.
        Villages.noteBirth(t.id(), 500000L);
        Attractiveness.scoreForTests(t.id(), 50);
        long usual = firstBirth(t.id());
        Attractiveness.scoreForTests(t.id(), 100);
        long soon = firstBirth(t.id());
        Kit.log("[VT] so07 the next birth may come " + usual + " ticks after the last as usual, " + soon + " in the best town");
        helper.assertTrue(soon * 10 <= usual * 6, "the next child sooner in a town folk want to live in: " + usual + " / " + soon);
        Attractiveness.scoreForTests(t.id(), -1);
        helper.succeed();
    }

    // ============================================================ so09 the gazebo

    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "so09_gazebo")
    public static void so09_gazebo(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 9_116_000, 10, Villages.Age.STONE, 2000);
        StreetAmenities.standDownForTests(false);
        StreetAmenities.gazeboFolkForTests(8);
        stock(t, join(many(Items.SPRUCE_PLANKS, 192), many(Items.SPRUCE_LOG, 48), many(Items.SPRUCE_SLAB, 64), many(Items.STICK, 64),
            many(Items.SPRUCE_STAIRS, 64), many(Items.SPRUCE_FENCE, 32), many(Items.CRAFTING_TABLE, 1)));
        int wood = stores(level, t, s -> s.is(net.minecraft.tags.ItemTags.PLANKS) || s.is(net.minecraft.tags.ItemTags.LOGS)
            || s.is(Items.SPRUCE_STAIRS) || s.is(Items.SPRUCE_FENCE) || s.is(Items.SPRUCE_SLAB));
        for (int i = 0; i < 60 && !StreetAmenities.gazeboDone(t.id()); i++) StreetAmenities.workForTests(level, t.v());
        String note = Ledger.note(t.id(), "street.gazebo");
        int after = stores(level, t, s -> s.is(net.minecraft.tags.ItemTags.PLANKS) || s.is(net.minecraft.tags.ItemTags.LOGS)
            || s.is(Items.SPRUCE_STAIRS) || s.is(Items.SPRUCE_FENCE) || s.is(Items.SPRUCE_SLAB));
        Kit.log("[VT] so09 the gazebo: " + note + "; the stores' timber " + wood + " -> " + after + "; short " + StreetAmenities.shortForTests(t.id()));
        helper.assertTrue(StreetAmenities.gazeboDone(t.id()), "the gazebo finished: " + note + " (" + StreetAmenities.shortForTests(t.id()) + ")");
        String[] p = note.split(",");
        BlockPos c = new BlockPos(Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2]));
        int seats = 0, posts = 0;
        for (BlockPos q : BlockPos.betweenClosed(c.offset(-2, 0, -2), c.offset(2, 2, 2))) {
            BlockState st = level.getBlockState(q);
            if (st.getBlock() instanceof ParkBenchBlock) seats++;
            if (st.is(net.minecraft.tags.BlockTags.LOGS)) posts++;
        }
        helper.assertTrue(seats == 3 && posts == 12, "a bench of three and four posts three high: " + seats + " / " + posts);
        helper.assertTrue(level.getBlockState(c.above(3)).is(net.minecraft.tags.BlockTags.PLANKS)
            && level.getBlockState(c.offset(3, 3, 0)).getBlock() instanceof net.minecraft.world.level.block.StairBlock, "under a roof with eaves");
        helper.assertTrue(after < wood, "built of the stores' timber: " + wood + " -> " + after);
        int dx = c.getX() - t.heart().getX(), dz = c.getZ() - t.heart().getZ();
        helper.assertTrue(!com.jrpetty.mcassistant.entity.Layouts.street(t.id(), dx, dz) && !TownPlan.isSquare(dx, dz), "off the streets and the square");
        // [tidy6] Nothing an onlooker would count as mess (MessCensus): its deck, posts and roof are a building, not litter.
        MessCensus.Result mess = MessCensus.count(level, t.v());
        List<String> near = new ArrayList<>();
        for (MessCensus.Find fd : mess.finds) {
            if (Math.max(Math.abs(fd.pos().getX() - c.getX()), Math.abs(fd.pos().getZ() - c.getZ())) <= 5) near.add(fd.cat() + " at " + fd.pos().toShortString());
        }
        Kit.log("[VT] so09 the mess census round the gazebo: " + near);
        helper.assertTrue(near.isEmpty(), "no mess round the gazebo: " + near);
        helper.succeed();
    }

        /** The first tick after the last birth (noted at 500000) another may come, in steps of fifty. */
    private static long firstBirth(UUID village) {
        for (long d = 0; d < 40000L; d += 50) if (Villages.mayBirth(village, 500000L + d, 1)) return d;
        return 40000L;
    }

    // ============================================================ so08 a player treats a friend

    @GameTest(template = EMPTY, timeoutTicks = 1600, batch = "so08_treat")
    public static void so08_treat(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 9_114_000, 3, Villages.Age.STONE, 12600);
        Outings.standDownForTests(false);
        Ledger.Building tav = building(level, t.id(), "tavern", t.heart().offset(22, 0, -22));
        List<ItemStack> drinks = new ArrayList<>();
        for (int i = 0; i < 4; i++) drinks.add(Cafe.drink(Cafe.DRINKS.get(0)));
        stock(t, drinks.toArray(new ItemStack[0]));
        ServerPlayer p = helper.makeMockServerPlayerInLevel();
        p.getAbilities().instabuild = false;
        p.getInventory().add(new ItemStack(McAssistantMod.VILLAGE_COIN.get(), 20));
        VillageFolkEntity f = t.folk().get(1);
        f.persona().feelFor(p.getUUID(), p.getName().getString(), 40);
        BlockPos by = tav.anchor();
        moveTo(f, by);
        int[] start = { 0, 0, 0 };
        helper.runAtTickTime(2, () -> {
            String said = Outings.talkForTests(f, p, "Fancy a drink? My treat.");
            Kit.log("[VT] so08 asked: " + said);
            helper.assertTrue(said != null, "it heard the offer");
            start[0] = Market.coinsHeld(p);
            start[1] = Ledger.coins(t.id());
            start[2] = f.persona().affinity(p.getUUID());
            p.teleportTo(by.getX() + 1.5, by.getY(), by.getZ() + 0.5);
        });
        helper.onEachTick(() -> {
            if (helper.getTick() <= 2) return;
            Outings.goForTests(f);
            if (f.distanceToSqr(p) > 4.0 * 4.0) p.teleportTo(f.getX() + 1.0, f.getY(), f.getZ());
        });
        helper.succeedWhen(() -> {
            int paid = start[0] - Market.coinsHeld(p);
            helper.assertTrue(helper.getTick() > 3 && paid > 0, "the player paid at the bar: " + Market.coinsHeld(p) + " of " + start[0] + "; " + f.hobbyNow());
            int took = Ledger.coins(t.id()) - start[1];
            int warmer = f.persona().affinity(p.getUUID()) - start[2];
            Kit.log("[VT] so08 paid " + paid + ", the till took " + took + "; affinity +" + warmer + "; " + f.hobbyNow());
            helper.assertTrue(took == paid, "into the till: " + paid + " / " + took);
            helper.assertTrue(warmer >= 6, "the friend the warmer for it: +" + warmer);
            Kit.noLeftoverPlayers(level);
        });
    }
}
