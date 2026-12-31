package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.McAssistantMod;
import com.jrpetty.mcassistant.Showcase;
import com.jrpetty.mcassistant.block.CafeChairBlock;
import com.jrpetty.mcassistant.block.FurnitureBlock;
import com.jrpetty.mcassistant.block.VillageFolkSpawnerBlock;
import com.jrpetty.mcassistant.entity.Assemblies;
import com.jrpetty.mcassistant.entity.Bedside;
import com.jrpetty.mcassistant.entity.Business;
import com.jrpetty.mcassistant.entity.BusinessBooks;
import com.jrpetty.mcassistant.entity.Businesses;
import com.jrpetty.mcassistant.entity.Cafe;
import com.jrpetty.mcassistant.entity.EconomyEra;
import com.jrpetty.mcassistant.entity.Gatherings;
import com.jrpetty.mcassistant.entity.Homes;
import com.jrpetty.mcassistant.entity.Market;
import com.jrpetty.mcassistant.entity.MarketDay;
import com.jrpetty.mcassistant.entity.MarketPlace;
import com.jrpetty.mcassistant.entity.Outings;
import com.jrpetty.mcassistant.entity.Polls;
import com.jrpetty.mcassistant.entity.Seating;
import com.jrpetty.mcassistant.entity.StreetAmenities;
import com.jrpetty.mcassistant.entity.TownJobs;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.jrpetty.mcassistant.entity.WeddingDecor;
import com.jrpetty.mcassistant.entity.Villages;
import com.jrpetty.mcassistant.entity.ZoneChests;
import com.jrpetty.mcassistant.entity.goal.BuildGoal;
import com.jrpetty.mcassistant.item.StreetItems;
import com.jrpetty.mcassistant.village.Ledger;
import com.jrpetty.mcassistant.village.TownPlan;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * [lifefix] What the camera found in a real town that the bare test towns hid.
 * <ul>
 * <li><b>lf01</b>: a folk sat out on a bench of an evening is not walked off it by the rest of its brain (its deposit, its
 *     usual stool, the pub quiz, the tavern's queue each sent it a walk in the real town, and it got up within a tick):
 *     sat, it stays sat for its while, on the seat to a hair.</li>
 * <li><b>lf02</b>: an evening in a town with benches and a picnic table: several folk sit out of their own accord, and some
 *     of them a good while.</li>
 * <li><b>lf03</b>: a bite at the café, paid for out of its purse into the till, eaten sat at a café table, and it stays sat.</li>
 * <li><b>lf04</b>: market day at the market place: a keeper behind each of several stalls, there and still, and a shopper
 *     going round who buys with its own coin, handed over by the stall's keeper.</li>
 * <li><b>lf05</b>: the market place by the square (the plan's first rings), room kept round it to grow; a smaller layout the
 *     leader orders is honoured (the market square for the covered market).</li>
 * <li><b>lf06</b>: a gathering's overflow (every place in its shape taken) each gets a place of its own round the edge, a
 *     block or more from any other, not the one spot behind the rows.</li>
 * <li><b>lf07</b>: the books: a town business shows the town's account, not the treasury as its till; in a town with no
 *     coin the books read in goods; what a business makes with is its makings, not a ware.</li>
 * <li><b>lf08</b>: the polling station's notice gone once no election is on (a restart left one up ten days).</li>
 * <li><b>lf10</b>: a town of twenty's feast is most of the town, not all of it (the rest keep their own evening); a hamlet's is
 *     everybody's.</li>
 * <li><b>lf09</b>: a grand wedding's arch with no leaves in the stores puts no coloured glass up in the air (the pink and white
 *     box over the square); with leaves and plain glass the arch is of what the stores gave; after a restart it all comes down.</li>
 * </ul>
 * x 13,400,000 to 13,430,000 on z 52,812 (lf11, the roofs sawn out of spare logs, the last).
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class LifeFixGameTests {

    private static final String EMPTY = "empty";
    private static final int Z = 52812;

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

    private static Town town(GameTestHelper helper, int x, int n, Villages.Age age, long time) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        Kit.noLeftoverPlayers(level);
        level.setDayTime(time);
        level.updateSkyBrightness();
        level.setWeatherParameters(24000, 0, false, false);
        Kit.hold(level, x, Z, 72);
        Kit.prepare(level, x, Z, 72);
        BlockPos heart = flat(level, x, Z, 56);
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
        for (int k = 0; k < 6; k++) {
            BlockPos at = new BlockPos(heart.getX() + 4 + 2 * (k % 3), heart.getY(), heart.getZ() - 4 - 2 * (k / 3));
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

    private static Ledger.Building building(ServerLevel level, UUID village, String structure, BlockPos at) {
        BlockPos p = Kit.surface(level, at.getX(), at.getZ());
        BuildGoal.stamp(level, structure, p, Direction.NORTH, 13, Showcase.painter(Showcase.OAK));
        Ledger.built(village, structure, p, Direction.NORTH);
        return new Ledger.Building(structure, p, Direction.NORTH);
    }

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

    /** The rest of its brain sending it off somewhere: what its deposit, its usual stool, the quiz and the tavern did. */
    private static void distract(VillageFolkEntity f, BlockPos far) {
        f.walkTo(far, 0.9D);
        f.getNavigation().moveTo(far.getX() + 0.5, far.getY(), far.getZ() + 0.5, 0.9D);
    }

    // ============================================================ lf01 held on the seat

    @GameTest(template = EMPTY, timeoutTicks = 2400, batch = "lf01_held_on_the_seat")
    public static void lf01_held_on_the_seat(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 13_400_000, 4, Villages.Age.STONE, 12100);
        Outings.standDownForTests(false);
        building(level, t.id(), "tavern", t.heart().offset(26, 0, -26));
        List<BlockPos> row = bench(level, t, t.heart().offset(18, 0, 18), 3, Direction.NORTH);
        // The one up latest of an evening: a seat held through to its bedtime is right, and not what this looks for.
        VillageFolkEntity late = t.folk().get(1);
        for (VillageFolkEntity g : t.folk().subList(1, t.folk().size())) if (g.bedtimeTick() > late.bedtimeTick()) late = g;
        VillageFolkEntity f = late;
        moveTo(f, row.get(1).north(4));
        BlockPos far = t.heart().offset(-30, 0, -30);
        int[] seatedAt = { -1 }, stood = { -1 };
        Vec3[] seatPos = { null };
        double[] drift = { 0 };
        helper.runAtTickTime(2, () -> {
            Outings.forceForTests(f, null);                                      // whatever it began in the first ticks set aside
            Outings.SeatOut so = Outings.seatOut(level, f);
            helper.assertTrue(so != null, "a bench to sit out on: busy " + Outings.busyForTests(f) + ", seats "
                + StreetAmenities.freeSeats(level, t.v(), f.blockPosition(), 40, f).size() + ", out " + Outings.doing(f));
            helper.assertTrue(Outings.sitOut(level, f, so), "off to sit on it");
        });
        helper.onEachTick(() -> {
            long tick = helper.getTick();
            if (tick < 3) return;
            boolean sat = Seating.seated(f);
            if (sat && seatedAt[0] < 0) { seatedAt[0] = (int) tick; seatPos[0] = f.position(); }
            if (seatedAt[0] >= 0 && stood[0] < 0) {
                if (!sat) stood[0] = (int) tick;
                else {
                    drift[0] = Math.max(drift[0], f.position().distanceTo(seatPos[0]));
                    if (tick % 10 == 0) distract(f, far);                         // every half second, as the real town did
                }
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(seatedAt[0] >= 0, "it sat down: " + f.hobbyNow() + " / " + Outings.doing(f));
            helper.assertTrue(stood[0] < 0, "walked off its seat after " + (stood[0] - seatedAt[0]) + " ticks: " + Seating.roseForTests(f)
                + " (its bedtime " + f.bedtimeTick() + ", now " + level.getDayTime() % 24000L + ")");
            helper.assertTrue(helper.getTick() - seatedAt[0] >= 900, "sat a while yet: " + (helper.getTick() - seatedAt[0]));
            helper.assertTrue(drift[0] < 0.05, "still on its seat, not edged off it: " + drift[0]);
            Kit.log("[VT] lf01 " + f.displayNameCap() + " sat from tick " + seatedAt[0] + " to " + helper.getTick() + " through "
                + (helper.getTick() - seatedAt[0]) / 10 + " walks sent; drift " + String.format("%.3f", drift[0]) + "; " + f.hobbyNow());
        });
    }

    // ============================================================ lf02 an evening on the benches

    @GameTest(template = EMPTY, timeoutTicks = 3200, batch = "lf02_evening_benches")
    public static void lf02_evening_benches(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 13_403_000, 12, Villages.Age.STONE, 12000);
        Outings.standDownForTests(false);
        for (int i = 0; i < 4; i++) bench(level, t, t.heart().offset(16 + (i % 2) * 8, 0, 16 + (i / 2) * 9), 3, Direction.NORTH);
        bench(level, t, t.heart().offset(-24, 0, 18), 3, Direction.SOUTH);
        bench(level, t, t.heart().offset(18, 0, -24), 3, Direction.SOUTH);
        stock(t, many(Items.BREAD, 64));
        for (VillageFolkEntity f : t.folk()) f.earn(10);
        for (int i = 2; i < t.folk().size(); i++) {
            double a = Math.PI * 2 * i / t.folk().size();
            BlockPos at = Kit.surface(level, t.heart().getX() + (int) Math.round(Math.cos(a) * 22), t.heart().getZ() + (int) Math.round(Math.sin(a) * 22));
            t.folk().get(i).moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0.0F, 0.0F);
        }
        for (int i = 2; i + 1 < t.folk().size(); i += 2) {
            VillageFolkEntity a = t.folk().get(i), b = t.folk().get(i + 1);
            a.life().feel(b.getUUID(), b.displayNameCap(), 40);
            b.life().feel(a.getUUID(), a.displayNameCap(), 40);
        }
        Map<UUID, int[]> stints = new java.util.HashMap<>();                     // {sat since, longest}
        int[] most = { 0 };
        helper.onEachTick(() -> {
            if (helper.getTick() % 20 != 0) return;
            int now = 0;
            for (VillageFolkEntity f : t.folk()) {
                int[] s = stints.computeIfAbsent(f.getUUID(), k -> new int[]{ -1, 0 });
                if (Seating.seated(f)) {
                    now++;
                    if (s[0] < 0) s[0] = (int) helper.getTick();
                    s[1] = Math.max(s[1], (int) helper.getTick() - s[0]);
                } else s[0] = -1;
            }
            most[0] = Math.max(most[0], now);
        });
        helper.runAtTickTime(3000, () -> {
            int sat = 0, longest = 0;
            for (int[] s : stints.values()) { if (s[1] > 0) sat++; longest = Math.max(longest, s[1]); }
            Map<String, Integer> rose = new java.util.TreeMap<>();
            for (VillageFolkEntity f : t.folk()) rose.merge(Seating.roseForTests(f).replaceAll("\\(.*\\)", "").trim(), 1, Integer::sum);
            Kit.log("[VT] lf02 " + sat + " of " + t.folk().size() + " folk sat out; most at once " + most[0] + "; longest " + longest
                + " ticks; outings " + Outings.today(t.id()) + "; no outing: " + Outings.whyNotForTests() + "; last up because " + rose);
            helper.assertTrue(sat >= 3, "several folk sat out of their own accord: " + sat);
            helper.assertTrue(longest >= 600, "and some a good while: " + longest + " ticks");
            helper.succeed();
        });
    }

    // ============================================================ lf03 a bite at the café, sat at its table

    @GameTest(template = EMPTY, timeoutTicks = 2400, batch = "lf03_cafe_table")
    public static void lf03_cafe_table(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 13_406_000, 3, Villages.Age.STONE, 12600);
        Outings.standDownForTests(false);
        Ledger.Building cafe = building(level, t.id(), "cafe", t.heart().offset(-26, 0, -26));
        List<ItemStack> goods = new ArrayList<>();
        for (int i = 0; i < 6; i++) goods.add(Cafe.drink(Cafe.DRINKS.get(i % Cafe.DRINKS.size())));
        for (ItemStack s : many(Items.BREAD, 32)) goods.add(s);
        for (ItemStack s : many(Items.COOKIE, 32)) goods.add(s);
        stock(t, goods.toArray(new ItemStack[0]));
        // A café table with two chairs on its terrace, a few steps from its door.
        BlockPos table = terrace(level, cafe.anchor());
        helper.assertTrue(table != null, "open ground by the café for its terrace");
        level.setBlock(table, StreetItems.CAFE_TABLE.get().defaultBlockState(), Block.UPDATE_ALL);
        StreetAmenities.addForTests(t.id(), StreetAmenities.TABLE, table);
        for (Direction d : new Direction[]{ Direction.EAST, Direction.WEST }) {
            BlockPos chair = table.relative(d);
            level.setBlock(chair, StreetItems.CAFE_CHAIR.get().defaultBlockState().setValue(FurnitureBlock.FACING, d.getOpposite()), Block.UPDATE_ALL);
            StreetAmenities.addForTests(t.id(), StreetAmenities.CHAIR, chair);
        }
        VillageFolkEntity f = t.folk().get(1);
        f.earn(12);
        moveTo(f, cafe.anchor());
        // Its cook, at the café, to serve (a café with nobody behind the counter is shut: ServicePoints).
        VillageFolkEntity cook = t.folk().get(2);
        cook.setStation(cafe.anchor(), com.jrpetty.mcassistant.entity.AssistantEntity.StationTask.COOK);
        moveTo(cook, cafe.anchor().east(2));
        int[] start = { 0, 0, 0 }, seatedAt = { -1 }, stood = { -1 };
        helper.runAtTickTime(2, () -> {
            start[0] = f.purse();
            start[1] = Ledger.coins(t.id());
            start[2] = t.folk().stream().mapToInt(VillageFolkEntity::purse).sum() + start[1];
            Outings.forceForTests(f, Outings.Kind.BITE);
            Outings.goForTests(f);
        });
        BlockPos far = t.heart().offset(30, 0, 30);
        helper.onEachTick(() -> {
            if (helper.getTick() % 100 == 0 && cook.distanceToSqr(cafe.anchor().getX(), cafe.anchor().getY(), cafe.anchor().getZ()) > 12 * 12) moveTo(cook, cafe.anchor().east(2));
            if (helper.getTick() < 3) return;
            boolean sat = Seating.seated(f);
            if (sat && seatedAt[0] < 0) seatedAt[0] = (int) helper.getTick();
            if (seatedAt[0] >= 0 && stood[0] < 0 && !sat) stood[0] = (int) helper.getTick();
            if (sat && helper.getTick() % 20 == 0) distract(f, far);
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(f.purse() < start[0], "paid for its bite: " + f.purse() + " of " + start[0] + "; " + f.hobbyNow());
            helper.assertTrue(seatedAt[0] >= 0, "sat at the café table: " + f.hobbyNow());
            Seating.Spot s = Seating.spotOf(f);
            helper.assertTrue(stood[0] < 0, "got up after " + (stood[0] - seatedAt[0]) + " ticks: " + Seating.roseForTests(f));
            helper.assertTrue(s != null && level.getBlockState(s.pos()).getBlock() instanceof CafeChairBlock, "on a café chair: " + s);
            helper.assertTrue(helper.getTick() - seatedAt[0] >= 500, "a while at it: " + (helper.getTick() - seatedAt[0]));
            int paid = start[0] - f.purse(), took = Ledger.coins(t.id()) - start[1];
            Kit.log("[VT] lf03 " + f.displayNameCap() + " paid " + paid + " (the till took " + took + "), sat from tick " + seatedAt[0] + ": " + f.hobbyNow());
            // Its coin in the till, and not one coin more or less in the town (the treasury may pay one out again the same evening).
            int now = t.folk().stream().mapToInt(VillageFolkEntity::purse).sum() + Ledger.coins(t.id());
            helper.assertTrue(took > 0 && now == start[2], "into the till: " + paid + " / " + took + "; the town's coin " + start[2] + " -> " + now);
        });
    }

    /** Open ground at the café's own level a few steps out (off its roof and out of its walls), room for a chair each side. */
    private static BlockPos terrace(ServerLevel level, BlockPos anchor) {
        for (int r = 6; r <= 9; r++) {
            for (int k = 0; k < 16; k++) {
                double a = Math.PI * 2 * k / 16;
                int x = anchor.getX() + (int) Math.round(Math.cos(a) * r), z = anchor.getZ() + (int) Math.round(Math.sin(a) * r);
                boolean ok = true;
                for (int dx = -2; dx <= 2 && ok; dx++) {
                    BlockPos g = Kit.surface(level, x + dx, z);
                    ok = g.getY() == anchor.getY() && level.canSeeSky(g) && level.getBlockState(g.below()).isSolid();
                    for (int dz = -1; dz <= 1 && ok; dz += 2) ok = Kit.surface(level, x + dx, z + dz).getY() == anchor.getY();
                }
                if (ok) return Kit.surface(level, x, z);
            }
        }
        return null;
    }

    // ============================================================ lf04 market day: keepers and shoppers

    private static boolean standing(UUID village) {
        MarketPlace.Site s = MarketPlace.site(village);
        return s != null && MarketPlace.stalls(village).size() == s.layout().stalls && MarketPlace.line(village).contains("standing");
    }

    /** The market place of this layout built now, out of the stores (its whole bill put there first: a test town has no masons). */
    private static void market(ServerLevel level, Town t, MarketPlace.Layout l) {
        MarketPlace.chooseForTests(t.id(), l.name());
        MarketPlace.anySizeForTests = true;
        TownJobs.instantForTests(true);
        try {
            for (int i = 0; i < 40 && !(standing(t.id()) && MarketPlace.site(t.id()).layout() == l); i++) {
                SquareGameTests.stockFor(level, t.v(), l);
                MarketPlace.tickForTests(level, t.v());
            }
        } finally {
            MarketPlace.anySizeForTests = false;
            TownJobs.instantForTests(false);
        }
    }

    @GameTest(template = EMPTY, timeoutTicks = 2400, batch = "lf04_market_keepers")
    public static void lf04_market_keepers(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        long day = 5;
        while (!Market.marketDay(new UUID(0, 0), day)) day++;
        Town t = town(helper, 13_409_000, 20, Villages.Age.IRON, day * 24000L + 3000L);
        market(level, t, MarketPlace.Layout.SQUARE);
        helper.assertTrue(standing(t.id()), "the market place standing: " + MarketPlace.line(t.id()));
        stock(t, join(many(Items.BREAD, 64), many(Items.COOKIE, 64), many(Items.APPLE, 64), many(Items.PUMPKIN_PIE, 32)));
        for (VillageFolkEntity f : t.folk()) f.earn(20);
        level.setDayTime(day * 24000L + 3000L);
        VillageFolkEntity[] who = { t.folk().get(t.folk().size() - 1) };
        int[] start = { 0, 0 }, keptAt = { -1 };
        boolean[] went = { false };
        StringBuilder notFree = new StringBuilder();
        helper.runAtTickTime(5, () -> MarketDay.roundForTests(level, t.v()));
        helper.onEachTick(() -> {
            if (helper.getTick() == 300) {
                // A folk with its time its own goes round (one kept at a stall, called to the town's work or sat on its
                // break does not): the first such from the back of the town's list.
                start[1] = Ledger.coins(t.id());
                for (int i = t.folk().size() - 1; i >= 1 && !went[0]; i--) {
                    VillageFolkEntity g = t.folk().get(i);
                    if (MarketDay.keeping(g)) continue;
                    int purse = g.purse();
                    if (MarketDay.browseForTests(g)) { who[0] = g; start[0] = purse; went[0] = true; }
                    else if (notFree.length() < 300) notFree.append(g.displayNameCap()).append(" (").append(g.hobbyNow()).append(") ");
                }
            }
            if (keptAt[0] < 0 && MarketDay.census(level, t.id())[0] >= 3) keptAt[0] = (int) helper.getTick();
        });
        helper.succeedWhen(() -> {
            int[] c = MarketDay.census(level, t.id());
            helper.assertTrue(c[0] >= 3, "keepers behind their counters: " + c[0] + " in, " + c[1] + " on their way: " + MarketDay.keepersForTests(level, t.id()));
            VillageFolkEntity shopper = who[0];
            helper.assertTrue(helper.getTick() > 300 && went[0], "a shopper off round the stalls; none free: " + notFree);
            helper.assertTrue(shopper.purse() < start[0], "it bought something with its own coin: " + shopper.purse() + " of " + start[0] + "; " + shopper.hobbyNow());
            // Each keeper on its stall's own spot, behind its counter.
            int onSpot = 0;
            for (MarketPlace.Stall st : MarketPlace.stalls(t.id())) {
                for (VillageFolkEntity f : t.folk()) {
                    if (MarketDay.keeping(f) && f.position().distanceTo(Vec3.atBottomCenterOf(st.keeper())) < 0.3) onSpot++;
                }
            }
            helper.assertTrue(onSpot >= 3, "keepers stood on their stalls' spots: " + onSpot);
            int took = Ledger.coins(t.id()) - start[1];
            Kit.log("[VT] lf04 " + MarketPlace.line(t.id()) + ": " + c[0] + " keepers behind their counters (from tick " + keptAt[0] + "), " + onSpot
                + " on their spots; " + shopper.displayNameCap() + " paid " + (start[0] - shopper.purse()) + ", the till took " + took);
        });
    }

    // ============================================================ lf05 the market place by the square; the order honoured

    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "lf05_market_siting")
    public static void lf05_market_siting(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 13_412_000, 40, Villages.Age.IRON, 3000L);
        market(level, t, MarketPlace.Layout.ROW);
        MarketPlace.Site row = MarketPlace.site(t.id());
        helper.assertTrue(row != null && standing(t.id()), "the row of stalls: " + MarketPlace.line(t.id()));
        int d = Math.max(Math.abs((row.x0() + row.x1()) / 2 - t.heart().getX()), Math.abs((row.z0() + row.z1()) / 2 - t.heart().getZ()));
        helper.assertTrue(d <= TownPlan.RING + TownPlan.PERIOD + TownPlan.LOT, "by the square: " + d + " blocks out");
        market(level, t, MarketPlace.Layout.COVERED);
        MarketPlace.Site cov = MarketPlace.site(t.id());
        helper.assertTrue(cov != null && cov.layout() == MarketPlace.Layout.COVERED && standing(t.id()), "the covered market: " + MarketPlace.line(t.id()));
        int d2 = Math.max(Math.abs((cov.x0() + cov.x1()) / 2 - t.heart().getX()), Math.abs((cov.z0() + cov.z1()) / 2 - t.heart().getZ()));
        helper.assertTrue(d2 <= TownPlan.RING + 2 * TownPlan.PERIOD, "still by the square: " + d2 + " blocks out");
        // The leader orders the market square: smaller, and honoured.
        market(level, t, MarketPlace.Layout.SQUARE);
        MarketPlace.Site sq = MarketPlace.site(t.id());
        Kit.log("[VT] lf05 row " + d + " out, covered " + d2 + " out, then " + MarketPlace.line(t.id()) + "; why not " + MarketPlace.whyNotForTests());
        helper.assertTrue(sq != null && sq.layout() == MarketPlace.Layout.SQUARE && standing(t.id()), "the market square ordered, and standing: " + MarketPlace.line(t.id()));
        helper.succeed();
    }

    // ============================================================ lf06 a gathering's overflow spread round its edge

    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "lf06_gathering_spread")
    public static void lf06_gathering_spread(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 13_415_000, 24, Villages.Age.STONE, 12500L);
        BlockPos focus = t.heart().offset(0, 0, 20);
        for (String layout : new String[]{ "RING", "ARC" }) {
            List<BlockPos> spots = Assemblies.edgeSpotsForTests(level, t.id(), focus, Direction.SOUTH, layout, t.folk());
            BlockPos behind = spots.remove(spots.size() - 1);
            Set<Long> cells = new HashSet<>();
            double closest = Double.MAX_VALUE;
            for (int i = 0; i < spots.size(); i++) {
                cells.add(spots.get(i).asLong());
                for (int j = i + 1; j < spots.size(); j++) closest = Math.min(closest, Math.sqrt(spots.get(i).distSqr(spots.get(j))));
            }
            long atBehind = spots.stream().filter(p -> p.equals(behind)).count();
            Kit.log("[VT] lf06 " + layout + ": " + spots.size() + " folk over, " + cells.size() + " places, closest two " + String.format("%.2f", closest)
                + " apart, " + atBehind + " at the spot behind the rows");
            helper.assertTrue(cells.size() == spots.size(), layout + ": a place each, not one for all: " + cells.size() + " of " + spots.size());
            helper.assertTrue(closest >= 1.0, layout + ": a block or more apart: " + closest);
            helper.assertTrue(atBehind <= 1, layout + ": not all at the spot behind the rows: " + atBehind);
        }
        // [stand421] Ovens and chests about the place: nobody is stood on top of one (the bell had half a dozen up on the furnaces by the board).
        int things = 0;
        for (int dx = -18; dx <= 18; dx++) for (int dz = -18; dz <= 18; dz++) {
            if (Math.floorMod(dx + 2 * dz, 5) != 0) continue;
            BlockPos p = Kit.surface(level, focus.getX() + dx, focus.getZ() + dz);
            level.setBlock(p, (dx & 1) == 0 ? Blocks.FURNACE.defaultBlockState() : Blocks.CRAFTING_TABLE.defaultBlockState(), 3);
            things++;
            helper.assertTrue(Assemblies.standableForTests(level, p, p.getY()) == null, "nobody stands on it: " + p.toShortString());
        }
        List<BlockPos> among = Assemblies.edgeSpotsForTests(level, t.id(), focus, Direction.SOUTH, "RING", t.folk());
        among.remove(among.size() - 1);
        long up = among.stream().filter(p -> level.getBlockState(p.below()).is(Blocks.FURNACE) || level.getBlockState(p.below()).is(Blocks.CRAFTING_TABLE)).count();
        Kit.log("[VT] lf06 among " + things + " ovens and benches: " + among.size() + " places, " + up + " on top of one");
        helper.assertTrue(up == 0, "stood on the ovens: " + up);
        helper.succeed();
    }

    // ============================================================ lf07 the books

    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "lf07_books")
    public static void lf07_books(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 13_418_000, 6, Villages.Age.IRON, 3000L);
        building(level, t.id(), "cafe", t.heart().offset(-26, 0, -26));
        stock(t, join(many(Items.WHEAT, 128), many(Items.BREAD, 32)));
        Ledger.addCoins(t.id(), 500);
        Businesses.ensure(level, t.id());
        Business cafe = Businesses.of(t.id(), "cafe");
        helper.assertTrue(cafe != null, "the café's books");
        Map<String, ItemStack> samples = Map.of("minecraft:wheat", new ItemStack(Items.WHEAT), "minecraft:bread", new ItemStack(Items.BREAD));
        for (int i = 0; i < 4; i++) Businesses.madeForTests(level, t.id(), cafe, Map.of("minecraft:wheat", 3L), Map.of("minecraft:bread", 1L), samples);
        // A town business: the town's account, not the treasury, on its line.
        CompoundTag list = BusinessBooks.list(level, t.id());
        long treasury = Businesses.treasuryPence(t.id());
        int townRows = 0;
        for (Tag x : list.getList("rows", Tag.TAG_COMPOUND)) {
            CompoundTag r = (CompoundTag) x;
            if (!r.getBoolean("town")) continue;
            townRows++;
            helper.assertTrue(r.getBoolean("townAccount") && (treasury == 0 || r.getLong("till") != treasury), "a town business's till is not the treasury: "
                + r.getString("name") + " " + r.getLong("till") + " / " + treasury);
        }
        // The café's wheat: its makings, not a ware.
        CompoundTag books = BusinessBooks.books(level, t.id(), cafe, null);
        String wheatFlag = "?";
        for (Tag x : books.getCompound("earn").getList("wares", Tag.TAG_COMPOUND)) {
            CompoundTag r = (CompoundTag) x;
            if (r.getString("k").equals("minecraft:wheat")) wheatFlag = r.getString("flag");
        }
        // A town with no coin: its books read in goods.
        EconomyEra.setForTests(t.id(), EconomyEra.Stage.COMMONS, null);
        CompoundTag commons = BusinessBooks.books(level, t.id(), cafe, null);
        EconomyEra.setForTests(t.id(), EconomyEra.Stage.COIN, EconomyEra.Route.MARKET);
        Kit.log("[VT] lf07 " + townRows + " town businesses on the town's account; the café's wheat: " + wheatFlag + "; the commons' books: noCoin "
            + commons.getBoolean("noCoin") + ", made " + commons.getLong("madeWeek") + ", out " + commons.getLong("outWeek") + ", outside coin " + commons.getLong("coinOutside"));
        helper.assertTrue(wheatFlag.equals("makings") || wheatFlag.equals("?"), "the wheat is its makings: " + wheatFlag);
        helper.assertTrue(commons.getBoolean("noCoin") && commons.getLong("madeWeek") > 0, "the commons' books in goods: " + commons.getLong("madeWeek"));
        helper.succeed();
    }

    // ============================================================ lf08 the polling station's notice put away

    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "lf08_polls_notice")
    public static void lf08_polls_notice(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 13_421_000, 4, Villages.Age.STONE, 3000L);
        BlockPos box = t.heart().offset(3, 0, 6);
        level.setBlock(box, McAssistantMod.BALLOT_BOX.get().defaultBlockState(), Block.UPDATE_ALL);
        Ledger.note(t.id(), "polls.box", box.getX() + "," + box.getY() + "," + box.getZ());
        // A notice left from before a restart: nobody's note of it, the election long past.
        Display.TextDisplay td = EntityType.TEXT_DISPLAY.create(level);
        helper.assertTrue(td != null, "a notice");
        td.addTag(Polls.TAG);
        td.moveTo(box.getX() + 0.5, box.getY() + 1.9, box.getZ() + 0.5);
        level.addFreshEntity(td);
        Ledger.note(t.id(), "polls.downAfter", "");
        Polls.morningForTests(level, t.v(), level.getDayTime() / 24000L);
        List<Display.TextDisplay> left = level.getEntitiesOfClass(Display.TextDisplay.class, new AABB(box).inflate(4), d -> d.getTags().contains(Polls.TAG) && !d.isRemoved());
        Kit.log("[VT] lf08 notices over the box after the morning: " + left.size());
        helper.assertTrue(left.isEmpty(), "the stale notice gone: " + left.size());
        helper.succeed();
    }

    // ============================================================ lf09 a wedding arch never hung in the air

    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "lf09_wedding_arch")
    public static void lf09_wedding_arch(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 13_424_000, 4, Villages.Age.STONE, 3000L);
        VillageFolkEntity a = t.folk().get(1), b = t.folk().get(2);
        a.life().widowed();
        b.life().widowed();
        a.life().setParents("Nobody", "Here");
        b.life().setParents("Someone", "Else");
        Gatherings.pledged(t.id(), a, b, level.getDayTime() / 24000L);
        Ledger.addCoins(t.id(), 2000);
        a.earn(80);
        b.earn(80);
        // Glass in the stores, but no leaves for the arch's sides.
        stock(t, new ItemStack(Items.PINK_STAINED_GLASS, 8), new ItemStack(Items.LANTERN, 8), new ItemStack(Items.RED_CARPET, 12));
        WeddingDecor.dressNowForTests(level, t.v());
        List<String> what = WeddingDecor.placedForTests(t.id());
        int glassLeft = com.jrpetty.mcassistant.entity.Market.stock(level, t.id(), s -> s.is(Items.PINK_STAINED_GLASS));
        Kit.log("[VT] lf09 no leaves: " + WeddingDecor.tierForTests(t.id()) + " " + what + "; glass left in the stores " + glassLeft);
        helper.assertTrue(WeddingDecor.tierForTests(t.id()) == WeddingDecor.Tier.GRAND, "a grand wedding");
        helper.assertTrue(!what.contains("coloured glass") && glassLeft == 8, "no glass up without the arch's sides: " + what + ", " + glassLeft + " left");
        WeddingDecor.tidyNowForTests(level, t.v());
        // Oak leaves and plain glass: the arch of those, not of flowering azalea and pink glass out of nowhere.
        for (Container c : t.stores()) {
            for (int i = 0; i < c.getContainerSize(); i++) if (c.getItem(i).is(Items.PINK_STAINED_GLASS)) c.setItem(i, ItemStack.EMPTY);
            c.setChanged();
        }
        stock(t, new ItemStack(Items.OAK_LEAVES, 8), new ItemStack(Items.GLASS, 8));
        WeddingDecor.dressNowForTests(level, t.v());
        what = WeddingDecor.placedForTests(t.id());
        List<BlockPos> at = WeddingDecor.placedAtForTests(t.id());
        int glass = 0, pink = 0, azalea = 0;
        for (BlockPos p : at) {
            BlockState st = level.getBlockState(p);
            if (st.is(Blocks.GLASS)) glass++;
            if (st.is(Blocks.PINK_STAINED_GLASS) || st.is(Blocks.WHITE_STAINED_GLASS)) pink++;
            if (st.is(Blocks.FLOWERING_AZALEA_LEAVES)) azalea++;
        }
        Kit.log("[VT] lf09 with leaves: " + what + "; plain glass " + glass + ", stained " + pink + ", azalea " + azalea);
        helper.assertTrue(what.contains("coloured glass") && glass > 0, "the arch's top of the glass the stores gave: " + what);
        helper.assertTrue(azalea == 0, "the leaves the stores gave, not flowering azalea: " + azalea);
        // A restart: the plans gone from memory, the things still down; the note of them brings them in.
        WeddingDecor.forgetPlansForTests();
        int n = WeddingDecor.tidyNowForTests(level, t.v());
        int still = 0;
        for (BlockPos p : at) if (!level.getBlockState(p).isAir()) still++;
        Kit.log("[VT] lf09 after a restart: " + n + " taken up, " + still + " still down");
        helper.assertTrue(n == at.size() && still == 0, "all taken up after a restart: " + n + " of " + at.size() + ", " + still + " still down");
        helper.succeed();
    }

    // ============================================================ lf11 neighbours who change houses

    /**
     * [swap434] Two tenants, each living by the other's field: they change houses, on the books and on foot, each with its own things and
     * what it has put by; what the other has unpacked already is left where it is. Asked again, nobody moves back.
     */
    @GameTest(template = EMPTY, timeoutTicks = 4000, batch = "lf11_house_swap")
    public static void lf11_house_swap(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 6_196_000, 2, Villages.Age.STONE, 2000L);
        level.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_DAYLIGHT).set(false, level.getServer());
        BlockPos heart = t.v().centre();
        BlockPos west = Kit.surface(level, heart.getX() - 34, heart.getZ()), east = Kit.surface(level, heart.getX() + 34, heart.getZ());
        for (BlockPos at : List.of(west, east)) {
            com.jrpetty.mcassistant.entity.goal.BuildGoal.stamp(level, "house", at, net.minecraft.core.Direction.NORTH, 13,
                com.jrpetty.mcassistant.Showcase.painter(com.jrpetty.mcassistant.Showcase.OAK));
            com.jrpetty.mcassistant.village.Ledger.built(t.id(), "house", at, net.minecraft.core.Direction.NORTH);
        }
        VillageFolkEntity a = t.folk().get(0), b = t.folk().get(1);
        for (VillageFolkEntity f : t.folk()) f.setJob(com.jrpetty.mcassistant.entity.AssistantEntity.StationTask.FARM);
        a.assignPlot(com.jrpetty.mcassistant.entity.WorkZone.around(east.offset(4, 0, 12), 3, 6), "Field");
        b.assignPlot(com.jrpetty.mcassistant.entity.WorkZone.around(west.offset(-4, 0, 12), 3, 6), "Field");
        Homes.liveForTests(t.id(), west, List.of(a), Homes.Tenure.RENTED, null, "");
        Homes.liveForTests(t.id(), east, List.of(b), Homes.Tenure.RENTED, null, "");
        int swaps = Homes.swapsForTests(level, t.v());
        BlockPos inEast = Homes.movingToForTests(a.getUUID()), inWest = Homes.movingToForTests(b.getUUID());
        Kit.log("[VT] lf11 " + swaps + " pair changed over; " + a.displayNameCap() + "'s things to " + inEast + ", " + b.displayNameCap() + "'s to " + inWest);
        helper.assertTrue(swaps == 1 && Homes.membersForTests(t.id(), east).equals(List.of(a.getUUID())) && Homes.membersForTests(t.id(), west).equals(List.of(b.getUUID())),
            "each in the other's house: " + swaps);
        helper.assertTrue(inEast != null && inWest != null, "their things to be carried over");
        helper.assertTrue(Homes.swapsForTests(level, t.v()) == 0, "and nobody moves back");
        put(level, inWest, own(a, net.minecraft.world.item.Items.CLOCK));
        put(level, inEast, own(b, net.minecraft.world.item.Items.COMPASS));
        put(level, inWest, own(b, net.minecraft.world.item.Items.PAINTING));                      // unpacked there already
        helper.succeedWhen(() -> {
            String where = "clock west " + in(level, inWest, net.minecraft.world.item.Items.CLOCK) + " east " + in(level, inEast, net.minecraft.world.item.Items.CLOCK)
                + ", compass west " + in(level, inWest, net.minecraft.world.item.Items.COMPASS) + " east " + in(level, inEast, net.minecraft.world.item.Items.COMPASS)
                + ", painting west " + in(level, inWest, net.minecraft.world.item.Items.PAINTING);
            if (helper.getTick() % 400 == 0) Kit.log("[VT] lf11 @" + helper.getTick() + " " + where + " | " + a.debugLine());
            helper.assertTrue(in(level, inEast, net.minecraft.world.item.Items.CLOCK) == 1 && in(level, inWest, net.minecraft.world.item.Items.COMPASS) == 1
                && in(level, inWest, net.minecraft.world.item.Items.PAINTING) == 1, "each one's things in its new house: " + where);
            Kit.log("[VT] lf11 moved in by " + helper.getTick() + ": " + where);
            level.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_DAYLIGHT).set(true, level.getServer());
        });
    }

    // ============================================================ lf12: work in a building is on its floor

    /**
     * [roof435] A cook whose plot is the town's tavern, put on it because it could not walk there: on the tavern's floor, not on the ridge
     * of its roof; and one up on the roof with nothing doing is helped down. Two of a city's cooks slept up there.
     */
    @GameTest(template = EMPTY, timeoutTicks = 600, batch = "lf12_the_tavern_floor")
    public static void lf12_the_tavern_floor(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 6_204_000, 2, Villages.Age.STONE, 2000L);
        BlockPos heart = t.v().centre();
        VillageFolkEntity f = t.folk().get(0);
        for (String what : List.of("tavern", "house")) {
            Ledger.Building b = building(level, t.id(), what, heart.offset(what.equals("house") ? -30 : 30, 0, 24));
            int[] box = BuildGoal.box(b.structure(), b.anchor(), b.facing(), false);
            BlockPos mid = new BlockPos((box[0] + box[1]) / 2, b.anchor().getY(), (box[2] + box[3]) / 2);
            int top = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, mid.getX(), mid.getZ());
            BlockPos floor = com.jrpetty.mcassistant.entity.WorkFloor.forTests(level, t.id(), mid);
            Kit.log("[VT] lf12 the " + what + " at " + b.anchor().toShortString() + ", middle " + mid.toShortString() + ": the top of its roof " + top + ", its floor "
                + (floor == null ? "none" : floor.toShortString()));
            helper.assertTrue(floor != null && floor.getY() <= b.anchor().getY() + 1 && floor.getY() < top - 2, "a place on the floor of the " + what + ": " + floor);
            helper.assertTrue(top >= b.anchor().getY() + 4, "and its roof well over it: " + top);
            f.getNavigation().stop();
            f.moveTo(mid.getX() + 0.5, top, mid.getZ() + 0.5, 0F, 0F);
            f.setOnGround(true);
            f.clearQueue();
            boolean down = com.jrpetty.mcassistant.entity.WorkFloor.downForTests(f);
            Kit.log("[VT] lf12 up on the roof of the " + what + ": helped down " + down + ", now at " + f.blockPosition().toShortString());
            helper.assertTrue(down && f.getY() < b.anchor().getY() + 1.6, "helped down off the roof of the " + what + ": " + f.blockPosition());
            helper.assertTrue(!com.jrpetty.mcassistant.entity.WorkFloor.downForTests(f), "and left be on its floor");
        }
        helper.assertTrue(com.jrpetty.mcassistant.entity.WorkFloor.forTests(level, t.id(), heart.offset(0, 0, -30)) == null, "no floor where there is no building");
        helper.succeed();
    }

    private static net.minecraft.world.item.ItemStack own(VillageFolkEntity f, net.minecraft.world.item.Item it) {
        net.minecraft.world.item.ItemStack s = new net.minecraft.world.item.ItemStack(it);
        Homes.keepsake(s, f, Homes.Source.BOUGHT);
        return s;
    }

    private static void put(ServerLevel level, BlockPos chest, net.minecraft.world.item.ItemStack s) {
        net.minecraft.world.Container c = (net.minecraft.world.Container) level.getBlockEntity(chest);
        for (int i = 0; i < c.getContainerSize(); i++) if (c.getItem(i).isEmpty()) { c.setItem(i, s); return; }
    }

    private static int in(ServerLevel level, BlockPos chest, net.minecraft.world.item.Item it) {
        int n = 0;
        if (level.getBlockEntity(chest) instanceof net.minecraft.world.Container c)
            for (int i = 0; i < c.getContainerSize(); i++) if (c.getItem(i).is(it)) n += c.getItem(i).getCount();
        return n;
    }

    // ============================================================ lf10 a big town's gathering is not everybody's evening

    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "lf10_turnout")
    public static void lf10_turnout(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 13_427_000, 20, Villages.Age.STONE, 12200L);
        Assemblies.resetForTests();
        helper.assertTrue(Assemblies.startNow(level, t.v(), Assemblies.Kind.FEAST), "the feast is called");
        int[] p = Assemblies.progress(t.id());
        for (int day = 1; day <= 3 && p != null && p[2] == t.folk().size(); day++) {       // [ci443] one evening in a hundred or so all twenty mean to come: another day, then
            Assemblies.resetForTests();
            level.setDayTime(12200L + 24000L * day);
            helper.assertTrue(Assemblies.startNow(level, t.v(), Assemblies.Kind.FEAST), "the feast is called again");
            p = Assemblies.progress(t.id());
        }
        int grown = 0;
        for (VillageFolkEntity f : t.folk()) if (!f.isBaby()) grown++;
        Kit.log("[VT] lf10 a town of " + t.folk().size() + ": " + (p == null ? "no feast" : p[2] + " expected at the feast of " + grown + " grown"));
        // [crowd433] A city sends no more than there is room for, and not all on one tick; a village sends whoever will come, at once.
        int city = Assemblies.shareWithRoom(110, 300), hamlet = Assemblies.shareWithRoom(110, 20), first = Integer.MAX_VALUE, last = 0;
        java.util.Set<Integer> starts = new java.util.HashSet<>();
        for (int i = 0; i < 100; i++) {
            int at = Assemblies.setsOffAfter(100, 300, UUID.nameUUIDFromBytes(("lf10-" + i).getBytes()));
            first = Math.min(first, at);
            last = Math.max(last, at);
            starts.add(at);
        }
        Kit.log("[VT] lf10 room for " + city + "% of three hundred, " + hamlet + "% of twenty; a hundred set off over ticks " + first + " to " + last + ", on " + starts.size() + " different ones");
        // [late433] And home afterwards: whoever would be in bed by midnight walks on; late in the night, or from the far end of a city, a floor.
        helper.assertTrue(!Bedside.tooFar(17000, 450) && Bedside.tooFar(17000, 550) && !Bedside.tooFar(18100, 350) && Bedside.tooFar(21000, 120) && !Bedside.tooFar(21500, 39)
            && Bedside.tooFar(21500, 41), "home by half past three");
        helper.assertTrue(city == 33 && hamlet > 100, "as many as there is room for: " + city + ", " + hamlet);
        helper.assertTrue(last < 200 && starts.size() > 50 && Assemblies.setsOffAfter(20, 300, UUID.randomUUID()) == 0, "a crowd sets off over a few seconds: " + starts.size());
        helper.assertTrue(p != null && p[2] > grown / 3 && p[2] < t.folk().size(), "most of the town, not all of it: " + (p == null ? -1 : p[2]) + " of " + t.folk().size());
        Assemblies.resetForTests();
        helper.succeed();
    }

    /**
     * lf11 [work97]: a town with logs to spare and not a plank by saws them for its houses' roofs (a wood other than the house's own,
     * four planks a log), and one with no more timber than it keeps for building leaves them as they are.
     */
    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "lf11_roofs_sawn")
    public static void lf11_roofs_sawn(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 13_430_000, 3, Villages.Age.STONE, 2000);
        com.jrpetty.mcassistant.entity.TownJobs.instantForTests(true);
        try {
            List<Ledger.Building> row = new ArrayList<>();
            for (int i = 0; i < 24 && row.size() < 3; i++) {
                BlockPos a = t.heart().offset(-44 + 12 * (i % 8), 0, i < 8 ? -40 : i < 16 ? 40 : 28);
                if (com.jrpetty.mcassistant.entity.CityDress.roofChoice(a) != 1) continue;       // the ones roofed in a wood of their own
                com.jrpetty.mcassistant.entity.goal.BuildGoal.stamp(level, "house", a, Direction.NORTH, 13,
                    com.jrpetty.mcassistant.Showcase.painter(com.jrpetty.mcassistant.Showcase.OAK));
                Ledger.built(t.id(), "house", a, Direction.NORTH);
                row.add(new Ledger.Building("house", a, Direction.NORTH));
            }
            helper.assertTrue(row.size() == 3, "three houses to be roofed in another wood: " + row.size());
            // As much timber as it keeps by, and none over: nothing sawn.
            stock(t, join(many(Items.OAK_LOG, 128), many(Items.SPRUCE_LOG, 128)));
            int none = 0;
            for (Ledger.Building b : row) none += Math.max(0, com.jrpetty.mcassistant.entity.CityDress.dress(level, t.v(), b, false));
            int logs0 = have(level, t, Items.SPRUCE_LOG) + have(level, t, Items.OAK_LOG);
            stock(t, many(Items.SPRUCE_LOG, 384));
            int done = 0;
            for (Ledger.Building b : row) done += Math.max(0, com.jrpetty.mcassistant.entity.CityDress.dress(level, t.v(), b, false));
            int logs = have(level, t, Items.SPRUCE_LOG) + have(level, t, Items.OAK_LOG), planks = have(level, t, Items.SPRUCE_PLANKS);
            int roofs = 0;
            for (Ledger.Building b : row) {
                for (com.jrpetty.mcassistant.entity.goal.BuildGoal.Placement q : com.jrpetty.mcassistant.entity.goal.BuildGoal.plan("house", b.anchor(), b.facing(), 13)) {
                    if (level.getBlockState(q.pos()).is(Blocks.SPRUCE_STAIRS)) { roofs++; break; }
                }
            }
            Kit.log("[VT] lf11 short of timber: " + none + " dressed, " + logs0 + " logs; with it: " + done + " dressed, " + roofs + " roofs of spruce, " + logs
                + " logs and " + planks + " spruce planks left");
            helper.assertTrue(none == 0 && logs0 == 256, "the timber for its houses kept by: " + none + ", " + logs0);
            helper.assertTrue(done == 3 && roofs == 3, "the roofs sawn for and laid: " + done + ", " + roofs);
            helper.assertTrue(logs >= 256 && logs < 640 && planks < 200, "out of the spare logs, and no more than the roofs want: " + logs + ", " + planks);
        } finally {
            com.jrpetty.mcassistant.entity.TownJobs.instantForTests(false);
        }
        helper.succeed();
    }

    /** lf12 [dress437]: a house due a stone roof has it out of the town's plain stone, cut to brick as it goes on, with hardly a brick put by. */
    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "lf12_roofs_of_plain_stone")
    public static void lf12_roofs_of_plain_stone(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 13_434_000, 3, Villages.Age.IRON, 2000);
        com.jrpetty.mcassistant.entity.TownJobs.instantForTests(true);
        try {
            BlockPos a = null;
            for (int i = 0; i < 24 && a == null; i++) {
                BlockPos q = t.heart().offset(-44 + 12 * (i % 8), 0, i < 8 ? -40 : i < 16 ? 40 : 28);
                if (com.jrpetty.mcassistant.entity.CityDress.roofChoice(q) == 2) a = q;
            }
            helper.assertTrue(a != null, "a lot due a stone roof");
            com.jrpetty.mcassistant.entity.goal.BuildGoal.stamp(level, "house", a, Direction.NORTH, 13,
                com.jrpetty.mcassistant.Showcase.painter(com.jrpetty.mcassistant.Showcase.OAK));
            Ledger.built(t.id(), "house", a, Direction.NORTH);
            Ledger.Building b = new Ledger.Building("house", a, Direction.NORTH);
            stock(t, join(many(Items.STONE, 1200), many(Items.STONE_BRICKS, 32)));
            int stone0 = have(level, t, Items.STONE), r = com.jrpetty.mcassistant.entity.CityDress.dress(level, t.v(), b, false);
            int stone = have(level, t, Items.STONE), bricks = have(level, t, Items.STONE_BRICKS), roof = 0;
            for (com.jrpetty.mcassistant.entity.goal.BuildGoal.Placement q : com.jrpetty.mcassistant.entity.goal.BuildGoal.plan("house", a, Direction.NORTH, 13)) {
                if (level.getBlockState(q.pos()).is(Blocks.STONE_BRICK_STAIRS)) roof++;
            }
            Kit.log("[VT] lf12 dressed " + r + ": " + roof + " stairs of stone brick, stone " + stone0 + " -> " + stone + ", bricks " + bricks);
            helper.assertTrue(r == 1 && roof > 10, "the roof in stone brick: " + r + ", " + roof);
            helper.assertTrue(stone0 - stone >= roof && bricks == 32, "paid for in plain stone: " + stone0 + " -> " + stone + ", bricks " + bricks);
        } finally {
            com.jrpetty.mcassistant.entity.TownJobs.instantForTests(false);
        }
        helper.succeed();
    }

    /**
     * lf13 [dress443]: a town with no money left today sends nobody to a house whose roof it can't pay for, and takes nothing for it; one roofed
     * out of a heap of stone nobody will buy goes ahead. With money, what the roof costs is put by out of the small purse while its hand walks there.
     */
    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "lf13_roofs_and_the_purse")
    public static void lf13_roofs_and_the_purse(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 13_438_000, 3, Villages.Age.IRON, 2000);
        com.jrpetty.mcassistant.entity.MarketMaker.liveForTests(true);
        com.jrpetty.mcassistant.entity.MarketMaker.openForTests(level, t.v());
        com.jrpetty.mcassistant.entity.TownJobs.instantForTests(true);
        try (com.jrpetty.mcassistant.entity.Accounts.Scope works = com.jrpetty.mcassistant.entity.Accounts.as(
                com.jrpetty.mcassistant.entity.Accounts.Dept.WORKS, com.jrpetty.mcassistant.entity.Accounts.Purpose.WORK)) {   // as the town's round runs it
            Ledger.Building wood = null, stone = null;
            for (int i = 0; i < 24 && (wood == null || stone == null); i++) {
                BlockPos q = t.heart().offset(-44 + 12 * (i % 8), 0, i < 8 ? -40 : i < 16 ? 40 : 28);
                int roof = com.jrpetty.mcassistant.entity.CityDress.roofChoice(q);
                if (roof == 0 || roof == 1 && wood != null || roof == 2 && stone != null) continue;
                com.jrpetty.mcassistant.entity.goal.BuildGoal.stamp(level, "house", q, Direction.NORTH, 13,
                    com.jrpetty.mcassistant.Showcase.painter(com.jrpetty.mcassistant.Showcase.OAK));
                Ledger.built(t.id(), "house", q, Direction.NORTH);
                Ledger.Building b = new Ledger.Building("house", q, Direction.NORTH);
                if (roof == 1) wood = b; else stone = b;
            }
            helper.assertTrue(wood != null && stone != null, "a house due a wooden roof and one due a stone one");
            stock(t, join(many(Items.SPRUCE_PLANKS, 256), many(Items.STONE, 1300)));
            com.jrpetty.mcassistant.entity.TownBudget.roomForTests(t.id(), 0L);
            int none = com.jrpetty.mcassistant.entity.CityDress.dress(level, t.v(), wood, false), planks0 = have(level, t, Items.SPRUCE_PLANKS);
            int heap = com.jrpetty.mcassistant.entity.CityDress.dress(level, t.v(), stone, false), left = have(level, t, Items.STONE);
            Kit.log("[VT] lf13 no money: the wooden roof " + none + " (" + planks0 + " planks), the stone one " + heap + " (stone 1300 -> " + left + ")");
            helper.assertTrue(none == 0 && planks0 == 256, "no money, no wooden roof and nothing taken: " + none + ", " + planks0);
            helper.assertTrue(heap == 1 && left < 1300, "the stone lying in a heap, laid all the same: " + heap + ", " + left);
            com.jrpetty.mcassistant.entity.TownBudget.roomForTests(t.id(), null);
            com.jrpetty.mcassistant.entity.TownJobs.instantForTests(false);
            long purse = com.jrpetty.mcassistant.entity.TownBudget.smallRoomForTests(t.id());
            int sent = com.jrpetty.mcassistant.entity.CityDress.dress(level, t.v(), wood, false);
            long meanwhile = com.jrpetty.mcassistant.entity.TownBudget.smallRoomForTests(t.id());
            com.jrpetty.mcassistant.entity.TownJobs.instantForTests(true);
            int done = com.jrpetty.mcassistant.entity.CityDress.dress(level, t.v(), wood, false), planks = have(level, t, Items.SPRUCE_PLANKS);
            Kit.log("[VT] lf13 with money: " + sent + " while its hand walks (the small purse " + purse + " -> " + meanwhile + "), then " + done + ", planks " + planks);
            helper.assertTrue(sent == -1 && meanwhile < purse, "put by while its hand walks there: " + sent + ", " + purse + " -> " + meanwhile);
            helper.assertTrue(done == 1 && planks < 256, "and the roof laid: " + done + ", " + planks);
        } finally {
            com.jrpetty.mcassistant.entity.TownJobs.instantForTests(false);
            com.jrpetty.mcassistant.entity.TownBudget.roomForTests(t.id(), null);
            com.jrpetty.mcassistant.entity.MarketMaker.liveForTests(false);
        }
        helper.succeed();
    }

    /** lf14 [vote443]: a town with wood and not a sheet of paper has its ballot box made and set out for polling day. */
    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "lf14_a_box_to_vote_in")
    public static void lf14_a_box_to_vote_in(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 13_442_000, 3, Villages.Age.IRON, 2000);
        com.jrpetty.mcassistant.entity.Polls.resetForTests();
        stock(t, new ItemStack(Items.STICK, 4));
        BlockPos none = com.jrpetty.mcassistant.entity.Polls.station(level, t.v(), true);
        com.jrpetty.mcassistant.entity.Polls.resetForTests();                    // (as five seconds on)
        stock(t, join(many(Items.OAK_LOG, 192), many(Items.CRAFTING_TABLE, 1)));
        BlockPos box = com.jrpetty.mcassistant.entity.Polls.station(level, t.v(), true);
        Kit.log("[VT] lf14 with sticks alone: " + none + "; with logs: " + box + ", logs left " + have(level, t, Items.OAK_LOG));
        helper.assertTrue(none == null, "no box out of nothing: " + none);
        helper.assertTrue(box != null && level.getBlockState(box).is(com.jrpetty.mcassistant.McAssistantMod.BALLOT_BOX.get()), "a box out of its wood: " + box);
        helper.succeed();
    }

    /** lf15 [boards444]: logs sawn on the market's own books: a town with no money left today still has its boards sawn, pays for them only once
     *  they are used, and roofs the house when it has the money. */
    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "lf15_boards_before_the_money")
    public static void lf15_boards_before_the_money(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 13_446_000, 3, Villages.Age.IRON, 2000);
        com.jrpetty.mcassistant.entity.MarketMaker.liveForTests(true);
        com.jrpetty.mcassistant.entity.MarketMaker.openForTests(level, t.v());
        com.jrpetty.mcassistant.entity.TownJobs.instantForTests(true);
        try (com.jrpetty.mcassistant.entity.Accounts.Scope works = com.jrpetty.mcassistant.entity.Accounts.as(
                com.jrpetty.mcassistant.entity.Accounts.Dept.WORKS, com.jrpetty.mcassistant.entity.Accounts.Purpose.WORK)) {
            Ledger.Building wood = null;
            for (int i = 0; i < 24 && wood == null; i++) {
                BlockPos q = t.heart().offset(-44 + 12 * (i % 8), 0, i < 8 ? -40 : i < 16 ? 40 : 28);
                if (com.jrpetty.mcassistant.entity.CityDress.roofChoice(q) != 1) continue;
                com.jrpetty.mcassistant.entity.goal.BuildGoal.stamp(level, "house", q, Direction.NORTH, 13,
                    com.jrpetty.mcassistant.Showcase.painter(com.jrpetty.mcassistant.Showcase.OAK));
                Ledger.built(t.id(), "house", q, Direction.NORTH);
                wood = new Ledger.Building("house", q, Direction.NORTH);
            }
            helper.assertTrue(wood != null, "a house due a wooden roof");
            stock(t, many(Items.SPRUCE_LOG, 448));
            com.jrpetty.mcassistant.entity.TownBudget.roomForTests(t.id(), 0L);
            int none = com.jrpetty.mcassistant.entity.CityDress.dress(level, t.v(), wood, false);
            int planks = have(level, t, Items.SPRUCE_PLANKS), logs = have(level, t, Items.SPRUCE_LOG);
            com.jrpetty.mcassistant.entity.TownBudget.roomForTests(t.id(), null);
            int done = com.jrpetty.mcassistant.entity.CityDress.dress(level, t.v(), wood, false), after = have(level, t, Items.SPRUCE_PLANKS);
            Kit.log("[VT] lf15 no money: " + none + ", logs 448 -> " + logs + ", planks sawn " + planks + "; with money: " + done + ", planks " + after);
            helper.assertTrue(none == 0 && planks > 0 && planks == (448 - logs) * 4, "no money, and the boards sawn: " + none + ", " + planks + " of " + (448 - logs));
            helper.assertTrue(done == 1 && after < planks, "and the roof laid with the money: " + done + ", " + after);
        } finally {
            com.jrpetty.mcassistant.entity.TownJobs.instantForTests(false);
            com.jrpetty.mcassistant.entity.TownBudget.roomForTests(t.id(), null);
            com.jrpetty.mcassistant.entity.MarketMaker.liveForTests(false);
        }
        helper.succeed();
    }

    /** lf16 [herd444]: a herd nobody is near stands at rest, a turn in four; its young grow up and its hens lay to the same day as ever, and one
     *  that is hurt or shorn is wide awake. */
    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "lf16_the_herd_at_rest")
    public static void lf16_the_herd_at_rest(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 13_450_000, 3, Villages.Age.IRON, 2000);
        List<net.minecraft.world.entity.animal.Animal> pigs = new ArrayList<>();
        for (int i = 0; i < 12; i++) pigs.add(beast(level, net.minecraft.world.entity.EntityType.PIG, t.heart().offset(-22 + 4 * i, 0, 26)));
        net.minecraft.world.entity.animal.Animal piglet = beast(level, net.minecraft.world.entity.EntityType.PIG, t.heart().offset(-20, 0, 32));
        net.minecraft.world.entity.animal.Chicken hen = (net.minecraft.world.entity.animal.Chicken) beast(level, net.minecraft.world.entity.EntityType.CHICKEN, t.heart().offset(0, 0, 32));
        net.minecraft.world.entity.animal.Sheep shorn = (net.minecraft.world.entity.animal.Sheep) beast(level, net.minecraft.world.entity.EntityType.SHEEP, t.heart().offset(20, 0, 32));
        helper.runAtTickTime(40, () -> {
            piglet.setAge(-3000);
            hen.setAge(0);
            hen.eggTime = 5000;
            shorn.setSheared(true);
            int[] idle = pigs.stream().mapToInt(net.minecraft.world.entity.LivingEntity::getNoActionTime).toArray();
            boolean still = com.jrpetty.mcassistant.entity.HerdRest.resting(shorn);
            helper.runAfterDelay(100, () -> {
                int turns = 0;
                for (int i = 0; i < idle.length; i++) turns += pigs.get(i).getNoActionTime() - idle[i];
                Kit.log("[VT] lf16 twelve pigs over 100 ticks took " + turns + " turns of 1200; the piglet " + piglet.getAge() + ", the hen's egg in " + hen.eggTime);
                helper.assertTrue(!still, "the shorn one is awake");
                helper.assertTrue(turns >= 240 && turns <= 800, "at rest most of the time: " + turns);
                helper.assertTrue(piglet.getAge() == -2900 && hen.eggTime == 4900, "and no slower to grow or to lay: " + piglet.getAge() + ", " + hen.eggTime);
                helper.succeed();
            });
        });
    }

    /** lf17 [timber444]: a house whose frame is due a dark timber, in a town with birch and no dark oak: its frame is picked out in the birch. */
    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "lf17_a_frame_of_what_there_is")
    public static void lf17_a_frame_of_what_there_is(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 13_454_000, 3, Villages.Age.IRON, 2000);
        com.jrpetty.mcassistant.entity.TownJobs.instantForTests(true);
        try {
            BlockPos at = null;
            for (int i = 0; i < 160 && at == null; i++) {
                BlockPos q = t.heart().offset(-44 + 4 * (i % 20), 0, i / 20 % 2 == 0 ? -40 - i / 40 : 40 + i / 40);
                if (com.jrpetty.mcassistant.entity.CityDress.roofChoice(q) == 0 && com.jrpetty.mcassistant.entity.CityDress.frameChoice(q) == 2) at = q;
            }
            helper.assertTrue(at != null, "a house due a frame of another wood");
            com.jrpetty.mcassistant.entity.goal.BuildGoal.stamp(level, "house", at, Direction.NORTH, 13,
                com.jrpetty.mcassistant.Showcase.painter(com.jrpetty.mcassistant.Showcase.OAK));
            Ledger.built(t.id(), "house", at, Direction.NORTH);
            stock(t, many(Items.BIRCH_LOG, 448));
            int done = com.jrpetty.mcassistant.entity.CityDress.dress(level, t.v(), new Ledger.Building("house", at, Direction.NORTH), false);
            int birch = 0;
            for (BlockPos p : BlockPos.betweenClosed(at.offset(-8, -1, -8), at.offset(8, 9, 8))) if (level.getBlockState(p).is(net.minecraft.world.level.block.Blocks.BIRCH_LOG)) birch++;
            int left = have(level, t, Items.BIRCH_LOG);
            Kit.log("[VT] lf17 " + done + ": " + birch + " birch timbers in the frame, birch logs 448 -> " + left);
            helper.assertTrue(done == 1 && birch > 0 && 448 - left == birch, "its frame in birch, out of the stores: " + done + ", " + birch + ", " + left);
        } finally {
            com.jrpetty.mcassistant.entity.TownJobs.instantForTests(false);
        }
        helper.succeed();
    }

    private static net.minecraft.world.entity.animal.Animal beast(ServerLevel level, net.minecraft.world.entity.EntityType<? extends net.minecraft.world.entity.animal.Animal> kind, BlockPos at) {
        BlockPos p = Kit.surface(level, at.getX(), at.getZ());
        net.minecraft.world.entity.animal.Animal a = kind.create(level);
        a.moveTo(p.getX() + 0.5, p.getY(), p.getZ() + 0.5, 0.0F, 0.0F);
        level.addFreshEntity(a);
        return a;
    }

    private static int have(ServerLevel level, Town t, Item it) {
        return com.jrpetty.mcassistant.entity.Market.stock(level, t.id(), s -> s.is(it));
    }
}
