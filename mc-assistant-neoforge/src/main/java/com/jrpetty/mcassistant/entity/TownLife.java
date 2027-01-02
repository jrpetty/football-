package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.entity.goal.Blueprints;
import com.jrpetty.mcassistant.entity.goal.BuildGoal;
import com.jrpetty.mcassistant.village.Ledger;
import com.jrpetty.mcassistant.village.TownPlan;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CarvedPumpkinBlock;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.block.WallBannerBlock;
import net.minecraft.world.level.block.WallSignBlock;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The small things that make a place lived in, put in a little at a time round the
 * buildings a village has raised (village/Ledger):
 * <ul>
 * <li>the windows light up after dark, house by house, and go dark again before dawn;</li>
 * <li>smoke from the chimneys: a fire kept in the hearth, its campfire on the chimney's top;</li>
 * <li>a washing line behind the houses, the week's wash pegged out on it;</li>
 * <li>a scarecrow in every field;</li>
 * <li>[square6] the market place off the square from the Stone Age (MarketPlace), the stores' best goods set out on its stalls;</li>
 * <li>a name for every street, on a post at every corner, and a number by every door,
 *     with the names of the family who live there.</li>
 * </ul>
 */
public final class TownLife {

    private TownLife() {}

    private static final long EVERY = 200L;
    private static final Map<UUID, Long> LAST = new ConcurrentHashMap<>();
    private static final Map<UUID, Integer> CURSOR = new ConcurrentHashMap<>();
    /** Whether each building's lights are on now, by its anchor (unknown after a restart). */
    private static final Map<Long, Boolean> LIT = new ConcurrentHashMap<>();
    /** The fields that have their scarecrow. */
    private static final Set<Long> GUARDED = ConcurrentHashMap.newKeySet();

    public static void resetForTests() {
        LAST.clear();
        CURSOR.clear();
        SEEN_TO.clear();
        LIT.clear();
        GUARDED.clear();
        FITTINGS.clear();
        NAMES.clear();
        BENT.clear();                                // [layout409]
        // [townlife] the gazette, the welcome sign, the seats, the waves and the night lights
        Gazette.resetForTests();
        WelcomeSign.resetForTests();
        Seats.resetForTests();
        Greetings.resetForTests();
    }

    /** [0.381.0] The building each town's round last saw to. */
    private static final Map<UUID, BlockPos> SEEN_TO = new ConcurrentHashMap<>();

    /** One visit to a village's life: at most once every ten seconds. */
    public static void tick(ServerLevel level, Villages.Village v) {
        long now = level.getGameTime();
        UUID id = v.id();
        boolean due = now - LAST.getOrDefault(id, -100000L) >= EVERY;
        Market.beat(level, v, due);                 // the treasury, the morning's wages, the market bell: [dawn445] a part of it at each beat
        if (!due) return;
        LAST.put(id, now);
        if (!Market.morningUnderway(id)) Commerce.daily(level, v);   // players' stalls, the bank, dividends, the auction, contracts, letters
        List<Ledger.Building> all = Ledger.buildings(id);
        long time = level.getDayTime() % 24000L;
        for (Ledger.Building b : all) {
            if (!Arrived.at(level, b.anchor())) continue;
            lights(level, b, wantLit(b, time));
        }
        int turn = CURSOR.merge(id, 1, Integer::sum);
        // One building a visit, in turn, has its chimney, its number and its washing seen to.
        if (!all.isEmpty()) {
            Ledger.Building b = all.get(Math.floorMod(turn, all.size()));
            BlockPos was = SEEN_TO.get(id);                       // [0.381.0] its hand on the way there yet: the same one
            if (was != null && TownJobs.comingTo(id, was, now)) for (Ledger.Building o : all) if (o.anchor().equals(was)) { b = o; break; }
            SEEN_TO.put(id, b.anchor());
            if (Arrived.at(level, b.anchor())) {
                // Out of the village's stores, all of it (and none of it when they can't pay).
                chimney(level, b, v, false);
                addressSign(level, id, v.centre(), b, v, false);
                BizFronts.round(level, id, v.centre(), b, v);           // [biz30] a business's name where the door's sign had no wall
                BizFronts.display(level, id, b);                       // [biz30] its trade's wares out on its casks
                BizFronts.frontage(level, id, b, v, false);            // [biz30] its trade's things and colours at its front
                if (b.structure().equals("house")) washingLine(level, b, v, false);
                if (b.structure().equals("tavern")) Tavern.board(level, v, b, false);
            }
        }
        BizFronts.tick(level, v);                   // [biz30] a name board waiting on its hand
        BizData.tick(level, v);                     // [biz30] open hours and kept hours onto the businesses' books
        HouseSigns.round(level, v);                 // [paths] the signs of homes whose household changed, first
        // A street corner.
        if (all.size() >= 2) {
            List<int[]> corners = new ArrayList<>(corners(id, Villages.townReach(id)));
            corners.removeIf(c -> Villages.onFarmland(id, c[0], c[1], 2, 2));     // no streets out in the fields
            if (!corners.isEmpty()) streetSign(level, id, v.centre(), corners.get(Math.floorMod(turn, corners.size())), v, false);
        }
        // [square6] The market place off the square (MarketPlace), not stalls in the square's corners: laid out whole on its
        // own lots, built a piece at a time, what is on its stalls set out.
        if (Villages.ageOf(id).ordinal() >= Villages.Age.STONE.ordinal() && turn % 3 == 0) {
            MarketPlace.tick(level, v);
        }
        // The graves the village owes its dead, and the chapel's memorial.
        if (turn % 10 == 5) Graves.tend(level, id);
        // [townlife] The gazette on the meeting hall's lectern, and the welcome sign at the edge of town: once a day each.
        Gazette.tick(level, v);
        WelcomeSign.tick(level, v);
        VillageBoards.keep(level, v);               // [itemaudit] a board taken down: another made of the stores and put up
        // [batchG] Visitors (the bard, tourists, the merchant), friends' visits, the map room, the watch's dogs,
        // gifts kept on show, and its players' advancements (Visitors.tick).
        Visitors.tick(level, v);
        TradeWorld.tick(level, v);                  // [trade-world] the harbour and its ships, the roads and their inns, folk on the move
        com.jrpetty.mcassistant.Guard.run("shore digs", () -> ShoreDigs.tick(level, v));   // [dig448] sand for glass and clay for bricks
        com.jrpetty.mcassistant.Guard.run("way through", () -> ClearFloor.tick(level, v));     // [way448] a barrel in the one way to the beds is shifted
        com.jrpetty.mcassistant.Guard.run("wild cane", () -> WildCane.tick(level, v));     // [cane447] the first cuttings of it, from where it grows wild
        com.jrpetty.mcassistant.Guard.run("ramp walls", () -> RampWalls.tick(level, v));   // [minersdry] the open sides of an old bridge's ramps walled
        Fashion.tick(level, v);                     // [fashion] the season's look, its going round, the tailor's dyes
        // The café's and the shop's counters.
        if (turn % 6 == 3) {
            Cafe.dress(level, v, "cafe");
            Cafe.dress(level, v, "shop");
        }
        // A field's scarecrow.
        List<AssistantEntity> farmers = new ArrayList<>();
        for (AssistantEntity a : Villages.folkOf(id)) {
            if (a.stationTask() == AssistantEntity.StationTask.FARM && a.workZone() != null) farmers.add(a);
        }
        if (!farmers.isEmpty()) {
            WorkZone z = farmers.get(Math.floorMod(turn, farmers.size())).workZone();
            if (z != null) scarecrow(level, v, z.center(), Math.min(8, z.radius()), false);
        }
    }

    /** Everything at once, for every building, for nothing: the tests and the showcase. */
    public static void dressNow(ServerLevel level, UUID village, BlockPos heart, List<Ledger.Building> all,
                                List<Item> goods) {
        for (Ledger.Building b : all) {
            chimney(level, b, null, true);
            addressSign(level, village, heart, b, null, true);
            BizFronts.board(level, village, heart, b, null, true);   // [biz30]
            BizFronts.display(level, village, b);                     // [biz30]
            BizFronts.frontage(level, village, b, null, true);         // [biz30]
            if (b.structure().equals("house")) washingLine(level, b, null, true);
            if (b.structure().equals("cafe")) Cafe.setOut(level, village, b, Cafe.menuGoods(level, village));
            if (b.structure().equals("tavern")) Tavern.board(level, b);
            if (b.structure().equals("shop")) Cafe.setOut(level, village, b, Cafe.shopGoods(level, village));
        }
        int reach = 0;
        for (Ledger.Building b : all) {
            reach = Math.max(reach, Math.max(Math.abs(b.anchor().getX() - heart.getX()), Math.abs(b.anchor().getZ() - heart.getZ())) + 6);
        }
        for (int[] c : corners(village, reach)) streetSign(level, village, heart, c, null, true);
        for (int i = 0; i < STALLS.length; i++) stalls(level, village, heart, goods, null, true);
    }

    /** Every window of these buildings lit (or put out), now. */
    public static void lightsNow(ServerLevel level, List<Ledger.Building> all, boolean on) {
        for (Ledger.Building b : all) {
            LIT.remove(b.anchor().asLong());
            lights(level, b, on);
        }
    }

    // ------------------------------------------------------------------ a building's fittings

    /** What a building's drawing says about it, worked out once: its windows (and the room
     *  behind each), its door, its chimney tops, its footprint. */
    public record Fittings(List<BlockPos> windows, List<BlockPos> insides, @Nullable BlockPos door, List<BlockPos> chimneys,
                    int[] half) {}

    private static final Map<Ledger.Building, Fittings> FITTINGS = new ConcurrentHashMap<>();

    /** [biggrow] Read again: a building stands to a new drawing (BigPremises). */
    static void forgetFittings() {
        FITTINGS.clear();
    }

    /** Buildings with a hearth in them: their chimney tops smoke. */
    private static final Set<String> HEARTHS = Set.of("house", "guesthouse", "smeltery", "workshop", "hall",
        "barracks", "granary", "shelter", "storage", "market", "chapel", "smithy", "brewery", "cafe",
        "flats", "flats4", "flats_old", "flats4_old",               // [flats] a grate in every flat, two stacks (either drawing)
        "divershed");                                               // [build-world] the stack over the drying fire

    public static Fittings fittings(Ledger.Building b) {
        return FITTINGS.computeIfAbsent(b, k -> {
            List<BuildGoal.Placement> plan = BuildGoal.plan(k.structure(), k.anchor(), k.facing(), 13);
            Set<BlockPos> planned = new HashSet<>();
            Set<BlockPos> masonry = new HashSet<>();
            for (BuildGoal.Placement p : plan) {
                if (p.part() == BuildGoal.Part.CLEAR) continue;
                planned.add(p.pos());
                if (p.part() == BuildGoal.Part.BLOCK
                        && (p.style() == Blueprints.Style.MASONRY || p.style() == Blueprints.Style.BRICK)) {
                    masonry.add(p.pos());
                }
            }
            List<BlockPos> windows = new ArrayList<>();
            List<BlockPos> insides = new ArrayList<>();
            BlockPos door = null;
            // [bigdesign] A larger tier has a back door for its deliveries, drawn (back rows first) before its street door:
            // of the doors on its lowest floor, the street door is the one furthest to the front.
            boolean tier = Blueprints.tiered(BigPremises.drawingOf(k));   // [biggrow] the drawing that stands (a large shop is the register's "shop")
            Direction front = k.facing().getOpposite();
            List<BlockPos> chimneys = new ArrayList<>();
            for (BuildGoal.Placement p : plan) {
                if (p.part() == BuildGoal.Part.WINDOW) {
                    windows.add(p.pos());
                    BlockPos best = null;
                    double bd = flat(p.pos(), k.anchor());
                    for (Direction d : Direction.Plane.HORIZONTAL) {
                        BlockPos n = p.pos().relative(d);
                        if (planned.contains(n)) continue;
                        double nd = flat(n, k.anchor());
                        if (nd < bd) { bd = nd; best = n; }
                    }
                    insides.add(best);
                } else if (p.part() == BuildGoal.Part.DOOR) {
                    if (door == null || p.pos().getY() < door.getY()) door = p.pos();
                    else if (tier && p.pos().getY() == door.getY()
                        && (p.pos().getX() - door.getX()) * front.getStepX() + (p.pos().getZ() - door.getZ()) * front.getStepZ() > 0) door = p.pos();
                }
            }
            if (HEARTHS.contains(Blueprints.baseOf(k.structure()))) {
                for (BlockPos m : masonry) {
                    if (m.getY() < k.anchor().getY() + 4) continue;
                    if (planned.contains(m.above())) continue;              // not the top
                    if (!masonry.contains(m.below()) || !masonry.contains(m.below(2))) continue;   // a stack, not a sill
                    chimneys.add(m);
                }
            }
            int[] half = BuildGoal.footprint(BigPremises.drawingOf(k));        // [biggrow] a bigger building's own
            return new Fittings(List.copyOf(windows), Collections.unmodifiableList(insides), door, List.copyOf(chimneys), half);
        });
    }

    private static double flat(BlockPos a, BlockPos b) {
        double dx = a.getX() - b.getX(), dz = a.getZ() - b.getZ();
        return dx * dx + dz * dz;
    }

    // ------------------------------------------------------------------ lights in the windows

    /** Each building's lights come on a little after dusk and go out before dawn, not all at once. */
    static boolean wantLit(Ledger.Building b, long time) {
        int h = Math.floorMod(b.anchor().hashCode(), 1000);
        long on = 12300L + h, off = 22300L + h % 900;
        return time >= on && time < off;
    }

    /**
     * A lit window: its glass turns the warm yellow of a lamp behind it, and the room
     * behind it is lit. Put out, the glass is clear again. Only the glass the builder put
     * in is touched; a window somebody has bricked up stays bricked.
     */
    static void lights(ServerLevel level, Ledger.Building b, boolean on) {
        long key = b.anchor().asLong();
        Boolean known = LIT.get(key);
        if (known != null && known == on) return;
        Fittings f = fittings(b);
        boolean here = true;
        for (int i = 0; i < f.windows().size(); i++) {
            BlockPos w = f.windows().get(i);
            if (!Arrived.at(level, w)) { here = false; continue; }              // [wait461] (the rest of them another time)
            BlockState st = level.getBlockState(w);
            BlockState to = null;
            if (on) {
                if (st.is(Blocks.GLASS_PANE)) to = Blocks.YELLOW_STAINED_GLASS_PANE.withPropertiesOf(st);
                else if (st.is(Blocks.GLASS)) to = Blocks.YELLOW_STAINED_GLASS.defaultBlockState();
            } else {
                if (st.is(Blocks.YELLOW_STAINED_GLASS_PANE)) to = Blocks.GLASS_PANE.withPropertiesOf(st);
                else if (st.is(Blocks.YELLOW_STAINED_GLASS)) to = Blocks.GLASS.defaultBlockState();
            }
            if (to != null) level.setBlock(w, to, 2);
            BlockPos in = f.insides().get(i);
            if (in == null) continue;
            BlockState there = level.getBlockState(in);
            if (on && there.isAir()) {
                level.setBlock(in, Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, 11), 3);
            } else if (!on && there.is(Blocks.LIGHT)) {
                level.setBlock(in, Blocks.AIR.defaultBlockState(), 3);
            }
        }
        if (here) LIT.put(key, on);
    }

    // ------------------------------------------------------------------ the hearth

    /** A fire in the hearth: a campfire on the chimney's top, and its smoke. Each fire laid (and
     *  laid again, if it has gone) is out of the stores now unless {@code free}: a campfire put
     *  by, or three logs and a lump of coal or charcoal. No makings, no fire. */
    static void chimney(ServerLevel level, Ledger.Building b, @Nullable Villages.Village v, boolean free) {
        if (!free && v == null) return;
        // [life28] A home's hearth is lit only while somebody lives there: an empty house's chimney stands cold, its
        // fire (if it had one) put out and left on the stack as its cap, with no smoke; lit again when a family moves in.
        boolean cold = !free && Homes.isHome(b.structure()) && !Homes.livedIn(v.id(), b.anchor());
        putOutStrayFires(level, b);                                  // [life28]
        for (BlockPos top : fittings(b).chimneys()) {
            if (!level.getBlockState(top).isSolid()) continue;       // the chimney is not up (or is down)
            BlockPos fire = top.above();
            BlockState there = level.getBlockState(fire);
            if (there.getBlock() instanceof net.minecraft.world.level.block.CampfireBlock
                    && there.getValue(net.minecraft.world.level.block.CampfireBlock.LIT) == cold) {   // [life28]
                level.setBlock(fire, there.setValue(net.minecraft.world.level.block.CampfireBlock.LIT, !cold), 3);
                continue;
            }
            if (!there.isAir() || cold) continue;
            if (!free && Crafts.stock(level, v, s -> s.is(Items.CAMPFIRE)) == 0
                && (Crafts.stock(level, v, s -> s.is(Items.COAL) || s.is(Items.CHARCOAL)) < 1
                    || Crafts.stock(level, v, s -> s.is(net.minecraft.tags.ItemTags.LOGS)) < 3)) return;
            if (!free && !fireToBeHad(level, v)) return;
            if (!free && !TownJobs.atWork(level, v, "hearths", b.anchor(), "laying a hearth fire")) return;
            if (!free && !TownJobs.asSmall(() -> campfire(level, v))) return;
            level.setBlock(fire, Blocks.CAMPFIRE.defaultBlockState(), 3);
        }
    }

    private static final Map<UUID, long[]> FIRE_TO_BE_HAD = new java.util.concurrent.ConcurrentHashMap<>();     // when asked, 1 if so

    /**
     * [hearth493] Would the stores let it go? Three logs and a coal lay there, and a town in debt had them refused it once its hand stood at the
     * chimney: a walk right across town and back, a dozen times a week, for no fire. Out of the small works' purse now, and asked first.
     */
    private static boolean fireToBeHad(ServerLevel level, Villages.Village v) {
        long now = level.getGameTime();
        long[] was = FIRE_TO_BE_HAD.get(v.id());
        if (was != null && now >= was[0] && now - was[0] < 200) return was[1] != 0;
        boolean has = TownWork.would(level, v, s -> s.is(Items.CAMPFIRE), 1)
            || TownWork.would(level, v, s -> s.is(Items.COAL) || s.is(Items.CHARCOAL), 1)
                && TownWork.would(level, v, s -> s.is(net.minecraft.tags.ItemTags.LOGS), 3);
        FIRE_TO_BE_HAD.put(v.id(), new long[]{ now, has ? 1 : 0 });
        return has;
    }

    /**
     * [life28] A fire the town laid on a chimney's top that is no chimney's top now (the stack rebuilt shorter, or moved
     * into the house when its drawing changed): left hanging in the air by the gable, it is put out and taken away.
     */
    static void putOutStrayFires(ServerLevel level, Ledger.Building b) {
        java.util.Set<BlockPos> fires = new HashSet<>();
        for (BlockPos top : fittings(b).chimneys()) fires.add(top.above());
        int[] half = BuildGoal.footprint(BigPremises.drawingOf(b));   // [biggrow]
        int r = Math.max(half[0], half[1]) + 2;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                for (int dy = 4; dy <= 18; dy++) {
                    m.set(b.anchor().getX() + dx, b.anchor().getY() + dy, b.anchor().getZ() + dz);
                    if (!level.getBlockState(m).is(Blocks.CAMPFIRE) || fires.contains(m)) continue;
                    if (level.getBlockState(m.below()).isSolid() && !level.getBlockState(m.below()).is(net.minecraft.tags.BlockTags.STAIRS)
                        && !level.getBlockState(m.below()).is(net.minecraft.tags.BlockTags.SLABS)
                        && level.getBlockState(m.below(2)).isSolid()) continue;          // on a stack of its own: somebody's
                    level.setBlock(m.immutable(), Blocks.AIR.defaultBlockState(), 3);
                }
            }
        }
    }

    /** [life28] Tests: a building's hearth seen to now, as the town's round sees to it (out of its stores). */
    public static void hearthForTests(ServerLevel level, Ledger.Building b, Villages.Village v) {
        chimney(level, b, v, false);
    }

    /** A campfire's makings out of the stores: one put by, or three logs and a coal (or charcoal). */
    static boolean campfire(ServerLevel level, Villages.Village v) {
        if (Crafts.take(level, v, s -> s.is(Items.CAMPFIRE), 1)) return true;
        java.util.function.Predicate<ItemStack> coal = s -> s.is(Items.COAL) || s.is(Items.CHARCOAL);
        java.util.function.Predicate<ItemStack> logs = s -> s.is(net.minecraft.tags.ItemTags.LOGS);
        if (Crafts.stock(level, v, coal) < 1 || Crafts.stock(level, v, logs) < 3) return false;
        if (!Crafts.take(level, v, logs, 3)) return false;
        if (Crafts.take(level, v, coal, 1)) return true;
        Crafts.giveBack(level, v, TownWood.item(level, v, Items.OAK_LOG), 3);
        return false;
    }

    // ------------------------------------------------------------------ washing

    private static final Block[] WASH = { Blocks.WHITE_WALL_BANNER, Blocks.LIGHT_BLUE_WALL_BANNER, Blocks.PINK_WALL_BANNER,
        Blocks.YELLOW_WALL_BANNER, Blocks.LIGHT_GRAY_WALL_BANNER, Blocks.LIME_WALL_BANNER, Blocks.WHITE_WALL_BANNER };

    /**
     * A washing line behind a house: two posts and a line between them, the washing pegged
     * out on it. Houses stand back to back, so only the house whose back is to the north or
     * the west puts one up, in the yard the two share. Out of the stores unless {@code free}:
     * the posts and the line (eleven lengths of fence, or two planks each) or no line at all;
     * then each piece of washing a banner put by, or six wool and a stick, hung as the stores
     * can spare them (the rest on a later visit).
     */
    static boolean washingLine(ServerLevel level, Ledger.Building b, @Nullable Villages.Village v, boolean free) {
        if (!free && v == null) return false;
        Direction back = b.facing();
        if (back != Direction.NORTH && back != Direction.WEST) return false;
        Fittings f = fittings(b);
        int deep = f.half()[1] + 1;
        Direction right = back.getClockWise();
        BlockPos base = b.anchor().relative(back, deep);
        BlockPos middle = base.above(2);
        int first = Math.floorMod(b.anchor().hashCode(), WASH.length);
        if (level.getBlockState(middle).getBlock() instanceof net.minecraft.world.level.block.FenceBlock) {
            // Up already: only any washing the stores could not spare before.
            return !free && TownJobs.atWork(level, v, "yards", base, "hanging out the washing") && hang(level, v, base, right, back, first);
        }
        List<BlockPos> fences = new ArrayList<>();
        for (int a = -3; a <= 3; a++) {
            BlockPos col = base.relative(right, a);
            if (Math.abs(a) == 3) {
                if (!level.getBlockState(col.below()).isSolid()) return false;
                fences.add(col);
                fences.add(col.above());
            }
            fences.add(col.above(2));
        }
        List<BlockPos> wash = new ArrayList<>();
        for (int a : new int[]{ -2, -1, 1, 2 }) wash.add(base.relative(right, a).relative(back).above(2));
        for (BlockPos p : fences) if (!level.getBlockState(p).isAir()) return false;
        for (BlockPos p : wash) if (!level.getBlockState(p).isAir() || !level.getBlockState(p.below()).isAir()) return false;
        if (v != null && (!TownBlocks.mayAll(level, v, TownBlocks.Why.DECOR, fences) || !TownBlocks.mayAll(level, v, TownBlocks.Why.DECOR, wash))) return false;   // [integrity]
        int n = fences.size();
        if (!free && !TownJobs.atWork(level, v, "yards", base, "putting up a washing line")) return false;
        if (!free && !Crafts.fences(level, v, n)) return false;
        BlockState post = TownWood.local(level, v, Blocks.SPRUCE_FENCE.defaultBlockState());
        for (BlockPos p : fences) level.setBlock(p, post, 2 | 16);
        for (BlockPos p : fences) {
            BlockState joined = Block.updateFromNeighbourShapes(post, level, p);
            level.setBlock(p, joined, 2 | 16);
        }
        if (!free) {
            hang(level, v, base, right, back, first);
            return true;
        }
        int k = first;
        for (BlockPos p : wash) {
            level.setBlock(p, WASH[k++ % WASH.length].defaultBlockState().setValue(WallBannerBlock.FACING, back), 3);
        }
        return true;
    }

    /** The washing on a line that is up, a piece at a time out of the stores: a banner put by, or
     *  six wool and a stick (a plank) made into one. Stops when they can't spare any more. */
    private static boolean hang(ServerLevel level, Villages.Village v, BlockPos base, Direction right, Direction back, int first) {
        boolean hung = false;
        int[] along = { -2, -1, 1, 2 };
        for (int i = 0; i < along.length; i++) {
            BlockPos p = base.relative(right, along[i]).relative(back).above(2);
            if (!level.getBlockState(p).isAir() || !level.getBlockState(p.below()).isAir()) continue;
            if (!(level.getBlockState(p.relative(back.getOpposite())).getBlock() instanceof net.minecraft.world.level.block.FenceBlock)) continue;
            if (!Crafts.take(level, v, s -> s.is(net.minecraft.tags.ItemTags.BANNERS), 1)) {
                // The beds come first: no wool for the washing while a house waits on one (the traders' wool,
                // bought for the beds, went on the lines behind the houses).
                if (Market.bedsShort(v.id()) > 0) break;
                java.util.function.Predicate<ItemStack> wool = s -> s.is(net.minecraft.tags.ItemTags.WOOL);
                if (Crafts.stock(level, v, wool) < 6 || !Crafts.take(level, v, wool, 6)) break;
                if (!Crafts.usePlanks(level, v, 1)) {
                    Crafts.giveBack(level, v, Items.WHITE_WOOL, 6);
                    break;
                }
            }
            level.setBlock(p, WASH[(first + i) % WASH.length].defaultBlockState().setValue(WallBannerBlock.FACING, back), 3);
            hung = true;
        }
        return hung;
    }

    // ------------------------------------------------------------------ scarecrows

    /** A scarecrow at a corner of a field, for nothing (the showcase and the tests). */
    public static boolean scarecrow(ServerLevel level, BlockPos centre, int r) {
        return scarecrow(level, null, centre, r, true);
    }

    /**
     * A scarecrow at a corner of a field: a post, a body of straw with its arms out, a pumpkin for
     * a head. Out of the stores unless {@code free}: a carved pumpkin (or a pumpkin to carve), a
     * bale of hay (or nine wheat) and a length of fence for the post (or two planks), or no
     * scarecrow yet; its arms as the stores can spare the fence.
     */
    static boolean scarecrow(ServerLevel level, @Nullable Villages.Village v, BlockPos centre, int r, boolean free) {
        if (!free && v == null) return false;
        long key = centre.asLong();
        if (GUARDED.contains(key) || !Arrived.round(level, centre, r + 2)) return false;      // [wait461]
        for (BlockPos p : BlockPos.betweenClosed(centre.offset(-r - 1, -3, -r - 1), centre.offset(r + 1, 5, r + 1))) {
            if (level.getBlockState(p).is(Blocks.CARVED_PUMPKIN) || level.getBlockState(p).is(Blocks.JACK_O_LANTERN)) {
                GUARDED.add(key);
                return false;
            }
        }
        int[][] spots = { { r, r }, { -r, -r }, { r, -r }, { -r, r }, { r, 0 }, { -r, 0 }, { 0, r }, { 0, -r } };
        for (int[] s : spots) {
            int x = centre.getX() + s[0], z = centre.getZ() + s[1];
            if (!Arrived.at(level, new BlockPos(x, centre.getY(), z))) continue;
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            BlockPos foot = new BlockPos(x, y, z);
            BlockState ground = level.getBlockState(foot.below());
            if (!ground.isSolid() || ground.is(Blocks.FARMLAND) || !ground.getFluidState().isEmpty()) continue;
            if (Math.abs(y - centre.getY()) > 4) continue;
            boolean clear = true;
            for (int h = 0; h <= 2; h++) if (!level.getBlockState(foot.above(h)).isAir()) clear = false;
            if (!clear) continue;
            if (v != null && !(TownBlocks.allows(level, v, foot, TownBlocks.Why.FIELD) && TownBlocks.allows(level, v, foot.above(), TownBlocks.Why.FIELD)
                && TownBlocks.allows(level, v, foot.above(2), TownBlocks.Why.FIELD))) continue;   // [integrity] [growth22] a spot looked for: asked, not tried
            Direction look = Direction.getNearest((double) (centre.getX() - x), 0.0, (double) (centre.getZ() - z));
            if (look.getAxis() == Direction.Axis.Y) look = Direction.NORTH;
            if (!free && (Crafts.stock(level, v, st -> st.is(Items.CARVED_PUMPKIN) || st.is(Items.PUMPKIN)) == 0
                || !TownJobs.atWork(level, v, "fields", foot, "putting up a scarecrow", AssistantEntity.StationTask.FARM))) return false;
            if (!free && !payScarecrow(level, v)) return false;
            level.setBlock(foot, TownWood.local(level, v, Blocks.OAK_FENCE.defaultBlockState()), 3);
            level.setBlock(foot.above(), Blocks.HAY_BLOCK.defaultBlockState(), 3);
            level.setBlock(foot.above(2), Blocks.CARVED_PUMPKIN.defaultBlockState().setValue(CarvedPumpkinBlock.FACING, look), 3);
            for (Direction arm : new Direction[]{ look.getClockWise(), look.getCounterClockWise() }) {
                BlockPos a = foot.above().relative(arm);
                if (level.getBlockState(a).isAir() && (free || Crafts.fence(level, v))) {
                    level.setBlock(a, Block.updateFromNeighbourShapes(TownWood.local(level, v, Blocks.OAK_FENCE.defaultBlockState()), level, a), 3);
                }
            }
            level.setBlock(foot, Block.updateFromNeighbourShapes(TownWood.local(level, v, Blocks.OAK_FENCE.defaultBlockState()), level, foot), 3);
            GUARDED.add(key);
            return true;
        }
        return false;
    }

    /** A scarecrow's head, body and post out of the stores, all or none: what was taken goes back
     *  if the rest can't be had. */
    private static boolean payScarecrow(ServerLevel level, Villages.Village v) {
        if (!Crafts.take(level, v, s -> s.is(Items.CARVED_PUMPKIN), 1) && !Crafts.take(level, v, s -> s.is(Items.PUMPKIN), 1)) return false;
        if (!Crafts.take(level, v, s -> s.is(Items.HAY_BLOCK), 1)
                && !(Crafts.stock(level, v, s -> s.is(Items.WHEAT)) >= 9 && Crafts.take(level, v, s -> s.is(Items.WHEAT), 9))) {
            Crafts.store(level, v, new ItemStack(Items.CARVED_PUMPKIN));
            return false;
        }
        if (!Crafts.fence(level, v)) {
            Crafts.store(level, v, new ItemStack(Items.CARVED_PUMPKIN));
            Crafts.store(level, v, new ItemStack(Items.HAY_BLOCK));
            return false;
        }
        return true;
    }

    // ------------------------------------------------------------------ the stalls on the square

    /** Where the stalls stand on the square, and which way their counters face. */
    private static final int[][] STALLS = { { 8, 8 }, { -8, 8 }, { 8, -8 }, { -8, -8 } };
    private static final Block[][] AWNINGS = {
        { Blocks.RED_WOOL, Blocks.WHITE_WOOL }, { Blocks.BLUE_WOOL, Blocks.WHITE_WOOL },
        { Blocks.GREEN_WOOL, Blocks.WHITE_WOOL }, { Blocks.YELLOW_WOOL, Blocks.WHITE_WOOL } };

    /** Put up any stall that is missing (one a call), and set out the goods on all of them. The
     *  stalls and their signs are out of the stores unless {@code free}. */
    static void stalls(ServerLevel level, UUID village, BlockPos heart, List<Item> goods, @Nullable Villages.Village v, boolean free) {
        if (!free && v == null) return;
        boolean built = false;
        for (int i = 0; i < STALLS.length; i++) {
            BlockPos at = heart.offset(STALLS[i][0], 0, STALLS[i][1]);
            if (!Arrived.at(level, at)) continue;
            Direction front = STALLS[i][0] > 0 ? Direction.WEST : Direction.EAST;
            BlockPos ground = groundAt(level, at);
            if (ground == null) continue;
            if (!stallStands(level, ground, front)) {
                if (built) continue;
                if (!putUpStall(level, ground, front, AWNINGS[i], v, free)) continue;
                built = true;
            }
            List<Item> mine = new ArrayList<>();
            for (int k = 0; k < 3; k++) {
                int idx = i * 3 + k;
                mine.add(idx < goods.size() ? goods.get(idx) : null);
            }
            setOut(level, ground, front, mine);
            priceSigns(level, village, ground, front, mine, v, free);
        }
    }

    /** On a stall's front posts: what its goods cost, and what the village is buying. */
    private static void priceSigns(ServerLevel level, UUID village, BlockPos ground, Direction front, List<Item> goods,
                                   @Nullable Villages.Village v, boolean free) {
        Direction across = front.getClockWise();
        BlockPos row = ground.relative(front);
        signOn(level, row.relative(across, -2).above(), front, Market.sellLines(level, village, goods), v, free);
        signOn(level, row.relative(across, 2).above(), front, Market.buyLines(level, village), v, free);
    }

    /** A sign on a post, written; a new one is a sign out of the stores (or two planks) unless {@code free}. */
    private static void signOn(ServerLevel level, BlockPos post, Direction front, String[] lines,
                               @Nullable Villages.Village v, boolean free) {
        if (!(level.getBlockState(post).getBlock() instanceof net.minecraft.world.level.block.FenceBlock)) return;
        BlockPos at = post.relative(front);
        BlockState there = level.getBlockState(at);
        if (!(there.getBlock() instanceof WallSignBlock)) {
            if (!there.isAir()) return;
            if (v != null && !TownBlocks.mayPlace(level, v, at, TownBlocks.Why.SIGN)) return;            // [integrity]
            if (!free && (v == null || !Crafts.sign(level, v))) return;
            level.setBlock(at, TownWood.local(level, v, Blocks.SPRUCE_WALL_SIGN.defaultBlockState()).setValue(WallSignBlock.FACING, front), 3);
        }
        if (level.getBlockEntity(at) instanceof SignBlockEntity sign) write(sign, lines);
    }

    /** The ground a stall stands (or would stand) on: the first floor down from above the square
     *  with room over it, not the stall's own awning. */
    @Nullable
    private static BlockPos groundAt(ServerLevel level, BlockPos at) {
        for (int y = at.getY() + 6; y >= at.getY() - 6; y--) {
            BlockPos p = new BlockPos(at.getX(), y, at.getZ());
            BlockState under = level.getBlockState(p.below());
            if (!level.getBlockState(p).isAir() || !level.getBlockState(p.above()).isAir()) continue;
            if (!under.isSolid() || under.is(net.minecraft.tags.BlockTags.WOOL)) continue;
            return p;
        }
        return null;
    }

    /** The counter: three barrels across the stall's front. */
    private static List<BlockPos> counter(BlockPos ground, Direction front) {
        Direction across = front.getClockWise();
        BlockPos row = ground.relative(front);
        return List.of(row.relative(across, -1), row, row.relative(across, 1));
    }

    private static boolean stallStands(ServerLevel level, BlockPos ground, Direction front) {
        for (BlockPos p : counter(ground, front)) if (!level.getBlockState(p).is(Blocks.BARREL)) return false;
        return true;
    }

    private static boolean putUpStall(ServerLevel level, BlockPos ground, Direction front, Block[] awning,
                                      @Nullable Villages.Village v, boolean free) {
        Direction across = front.getClockWise();
        List<BlockPos> foot = new ArrayList<>();
        for (int d = -1; d <= 1; d++) {
            for (int a = -2; a <= 2; a++) foot.add(ground.relative(front, d).relative(across, a));
        }
        for (BlockPos p : foot) {
            if (level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, p.getX(), p.getZ()) != ground.getY()) return false;
            for (int h = 0; h <= 3; h++) if (!level.getBlockState(p.above(h)).isAir()) return false;
        }
        if (v != null) {                                                                                // [integrity] the whole stall, or none
            List<BlockPos> cells = new ArrayList<>();
            for (BlockPos p : foot) for (int h = 0; h <= 3; h++) cells.add(p.above(h));
            if (!TownBlocks.mayAll(level, v, TownBlocks.Why.CIVIC, cells)) return false;
        }
        if (!free && (v == null || !TownJobs.atWork(level, v, "market", ground, "putting up a market stall"))) return false;
        if (!free && (v == null || !payForStall(level, v))) return false;
        BlockState post = TownWood.local(level, v, Blocks.SPRUCE_FENCE.defaultBlockState());
        for (int d : new int[]{ -1, 1 }) {
            for (int a : new int[]{ -2, 2 }) {
                BlockPos p = ground.relative(front, d).relative(across, a);
                for (int h = 0; h <= 2; h++) level.setBlock(p.above(h), post, 3);
            }
        }
        BlockState barrel = Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, Direction.UP);
        for (BlockPos p : counter(ground, front)) level.setBlock(p, barrel, 3);
        BlockPos back = ground.relative(front.getOpposite());
        level.setBlock(back.relative(across, -1), barrel, 3);
        level.setBlock(back.relative(across, 1), Blocks.HAY_BLOCK.defaultBlockState(), 3);
        for (int d = -1; d <= 1; d++) {
            for (int a = -2; a <= 2; a++) {
                BlockPos p = ground.relative(front, d).relative(across, a).above(3);
                level.setBlock(p, awning[Math.floorMod(a, 2)].defaultBlockState(), 3);
            }
        }
        return true;
    }

    /**
     * A stall's makings out of the stores, all or none: twelve lengths of fence for its posts, four
     * barrels for the counter and the back, a bale of hay and fifteen wool for the awning. Fences
     * and barrels put by are used first, and planks (sawn from logs if need be) make up the rest,
     * two to a length of fence and seven to a barrel; nine wheat make a bale. What was taken goes
     * back if the rest can't be had.
     */
    private static boolean payForStall(ServerLevel level, Villages.Village v) {
        java.util.function.Predicate<ItemStack> fence = s -> s.is(net.minecraft.tags.ItemTags.WOODEN_FENCES);
        java.util.function.Predicate<ItemStack> barrel = s -> s.is(Items.BARREL);
        java.util.function.Predicate<ItemStack> wool = s -> s.is(net.minecraft.tags.ItemTags.WOOL);
        int fences = Math.min(12, Crafts.stock(level, v, fence));
        int barrels = Math.min(4, Crafts.stock(level, v, barrel));
        int planks = (12 - fences) * 2 + (4 - barrels) * 7;
        boolean hay = Crafts.stock(level, v, s -> s.is(Items.HAY_BLOCK)) >= 1;
        if (!hay && Crafts.stock(level, v, s -> s.is(Items.WHEAT)) < 9) return false;
        if (Crafts.stock(level, v, wool) < 15 || Market.bedsShort(v.id()) > 0) return false;   // the beds' wool first
        if (Crafts.stock(level, v, s -> s.is(net.minecraft.tags.ItemTags.PLANKS))
                + 4 * Crafts.stock(level, v, s -> s.is(net.minecraft.tags.ItemTags.LOGS)) < planks) return false;
        List<ItemStack> spent = new ArrayList<>();
        boolean ok = Crafts.takeThese(level, v, wool, 15, spent) && Crafts.takeThese(level, v, fence, fences, spent);   // [wood114] each as it was, if it goes back
        ok = ok && Crafts.take(level, v, barrel, barrels);
        if (ok && barrels > 0) spent.add(new ItemStack(Items.BARREL, barrels));
        ok = ok && Crafts.usePlanks(level, v, planks);
        if (ok && planks > 0) spent.add(new ItemStack(TownWood.item(level, v, Items.OAK_PLANKS), planks));
        ok = ok && (hay ? Crafts.take(level, v, s -> s.is(Items.HAY_BLOCK), 1) : Crafts.take(level, v, s -> s.is(Items.WHEAT), 9));
        if (ok) return true;
        for (ItemStack st : spent) Crafts.giveBack(level, v, st.getItem(), st.getCount());
        return false;
    }

    /** The goods on a stall's counter: one of each, in a frame laid flat on a barrel. Fixed, so a
     *  passer-by can look and not help themselves. */
    private static void setOut(ServerLevel level, BlockPos ground, Direction front, List<Item> goods) {
        List<BlockPos> top = counter(ground, front);
        for (int k = 0; k < top.size(); k++) {
            Item want = goods.get(k);
            frameOn(level, top.get(k).above(), want == null ? ItemStack.EMPTY : new ItemStack(want));
        }
    }

    /** One of this, in a counter's frame (the café's and the shop's too). Returns whether the
     *  counter changed. */
    static boolean frameOn(ServerLevel level, BlockPos at, ItemStack want) {
        return frameOn(level, at, want, false);
    }

    /** As frameOn; a shop's counter (the café's, the shop's) only sells, it doesn't buy. */
    static boolean frameOn(ServerLevel level, BlockPos at, ItemStack want, boolean counter) {
        ItemFrame frame = null;
        for (ItemFrame f : level.getEntitiesOfClass(ItemFrame.class, new AABB(at))) {
            if (!f.getTags().contains("mca_stall")) continue;
            // One frame to a counter: a second hung while the first was out of sight goes.
            if (frame == null) frame = f;
            else f.discard();
        }
        if (frame == null) {
            if (want.isEmpty() || !level.getBlockState(at).isAir()) return false;
            frame = new ItemFrame(level, at, Direction.UP);
            net.minecraft.nbt.CompoundTag t = frame.saveWithoutId(new net.minecraft.nbt.CompoundTag());
            t.putBoolean("Fixed", true);
            t.putBoolean("Invisible", true);
            frame.load(t);
            frame.addTag("mca_stall");
            if (counter) frame.addTag("mca_counter");
            level.addFreshEntity(frame);
        }
        ItemStack now = frame.getItem();
        if (want.isEmpty()) {
            if (now.isEmpty()) return false;
            frame.setItem(ItemStack.EMPTY, false);
            return true;
        }
        if (ItemStack.isSameItemSameComponents(now, want)) return false;
        frame.setItem(want.copyWithCount(1), false);
        return true;
    }

    /** What the stores hold most of, best first: what a market would have out. */
    static List<Item> storeGoods(ServerLevel level, UUID village) {
        Map<Item, Integer> count = new HashMap<>();
        for (BlockPos p : Villages.storeChests(level, village)) {
            if (!(level.getBlockEntity(p) instanceof net.minecraft.world.Container c)) continue;
            for (int i = 0; i < c.getContainerSize(); i++) {
                ItemStack s = c.getItem(i);
                if (s.isEmpty() || !forSale(s)) continue;
                count.merge(s.getItem(), s.getCount(), Integer::sum);
            }
        }
        List<Item> out = new ArrayList<>(count.keySet());
        out.sort(Comparator.<Item>comparingInt(count::get).reversed()
            .thenComparing(it -> net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(it).toString()));
        return out.size() > 12 ? out.subList(0, 12) : out;
    }

    private static boolean forSale(ItemStack s) {
        // The stalls are for the farms' and the mines' goods: what the crafts make, one at a
        // time, is sold at the shop and the café.
        return Market.goodFor(s) != null && !s.isDamageableItem() && s.getMaxStackSize() > 1 && !s.is(Items.POTION) && !s.is(Items.CHEST) && !s.is(Items.FURNACE) && !s.is(Items.CRAFTING_TABLE)
            && !s.is(Items.TORCH) && !s.is(Items.LADDER) && !s.is(Items.STICK) && !s.is(Items.DIRT)
            && !s.is(Items.COBBLESTONE) && !s.is(Items.WHEAT_SEEDS);
    }

    // ------------------------------------------------------------------ street names

    private static final String[] PLACES = { "Mill", "Baker", "Orchard", "Brook", "Chapel", "Well", "Hill",
        "Market", "Bridge", "Rose", "Willow", "Ash", "Elm", "Beech", "Holly", "Ivy", "Cherry", "Apple", "Barley",
        "Smith", "Weaver", "Cooper", "Tanner", "Mason", "Potter", "Fisher", "Garden", "Meadow", "Dove", "Lark",
        "Wren", "Swan", "Fox", "Badger", "Hare", "Stone", "Copper", "Lantern", "Bell", "Candle", "Honey", "Clover",
        "Thatch", "Hazel", "Heather", "Primrose", "Sheaf", "Plough" };
    private static final String[] KINDS = { "Street", "Lane", "Row", "Way", "Walk", "Close", "Road", "End" };

    /** Each village's names for its streets: worked out once from the village, so they never change. */
    private static final Map<UUID, Map<Long, String>> NAMES = new ConcurrentHashMap<>();

    /**
     * The name of one half of a street. A street that runs east and west is {@code alongX};
     * {@code line} is where it crosses the other axis (0 for the avenues); {@code half} is
     * which side of the avenue this stretch of it is on. The avenues are the North, South,
     * East and West Roads; every other stretch has a name of its own.
     */
    public static String streetName(UUID village, boolean alongX, int line, int half) {
        if (line == 0) return alongX ? (half > 0 ? "East Road" : "West Road") : (half > 0 ? "South Road" : "North Road");
        Map<Long, String> names = NAMES.computeIfAbsent(village, TownLife::nameStreets);
        String after = honoured(village).get(segment(alongX, line, half));   // [belong94] one the town named after somebody
        if (after != null) return after;
        String n = names.get(segment(alongX, line, half));
        return n != null ? n : "Long Lane";
    }

    private static long segment(boolean alongX, int line, int half) {
        return ((alongX ? 1L : 0L) << 40) ^ ((long) line << 8) ^ (half > 0 ? 1L : 0L);
    }

    // ------------------------------------------------------------------ [layout409] the names of the streets that bend

    /** Each town's names for the streets of its own layout, by stretch (TownLayout.part). */
    private static final Map<UUID, Map<Long, String>> BENT = new ConcurrentHashMap<>();
    /** A town has a new layout: its streets are named afresh. */
    static void renamed(UUID village) {
        BENT.remove(village);
    }

    /** Marks a stretch of a town's own layout among the street names kept in its books. */
    private static final long PART = 1L << 42;
    private static final String[] MORE = { "Alder", "Almond", "Anvil", "Bakehouse", "Birch", "Bramble", "Briar", "Candlewick", "Cartwright",
        "Chandler", "Chestnut", "Cobbler", "Coppice", "Cornflower", "Cowslip", "Crooked", "Dairy", "Drover", "Farrier", "Fern", "Fletcher",
        "Foundry", "Gander", "Glover", "Goose", "Granary", "Harvest", "Hawthorn", "Heron", "Juniper", "Kestrel", "Kiln", "Kingfisher",
        "Lavender", "Linden", "Loom", "Magpie", "Mallow", "Maple", "Marigold", "Miller", "Moss", "Nettle", "Nightingale", "Oak", "Otter",
        "Pear", "Pepper", "Plum", "Poplar", "Poppy", "Quarry", "Quill", "Ram", "Robin", "Rookery", "Rowan", "Saddler", "Saffron", "Sorrel",
        "Sparrow", "Spindle", "Squirrel", "Starling", "Stile", "Sycamore", "Tallow", "Thistle", "Thorn", "Thrush", "Tinker", "Turner",
        "Vine", "Wagon", "Walnut", "Wheelwright", "Whistling", "Wick", "Woodbine", "Yarrow", "Yew" };
    private static final String[] ROUND_KINDS = { "Street", "Road", "Way", "Street", "Row", "Parade", "Bank", "Street" };
    private static final String[] LANE_KINDS = { "Lane", "Alley", "Passage", "Lane", "Walk", "Yard", "Cut", "Lane", "Steps", "Close" };

    /** The name of a stretch of one of the town's own streets: its lanes, its crescents, the quarters of its streets round. */
    static String partName(UUID village, int part) {
        String after = honoured(village).get(PART | part);
        if (after != null) return after;
        Map<Long, String> names = BENT.get(village);
        if (names == null) {
            names = nameParts(village, Layouts.of(village));
            BENT.put(village, names);
        }
        return names.getOrDefault((long) part, "Long Lane");
    }

    private static Map<Long, String> nameParts(UUID village, com.jrpetty.mcassistant.village.TownLayout plan) {
        Random r = new Random(village.getMostSignificantBits() * 31 ^ village.getLeastSignificantBits() ^ plan.seed);
        List<String> places = new ArrayList<>(List.of(MORE));
        for (String p : PLACES) places.add(p);
        Collections.shuffle(places, r);
        // The words the old rings' streets go by come last, so that a Mill Lane and a Mill Street are streets apart.
        java.util.Set<String> had = new java.util.HashSet<>();
        Map<Long, String> old = NAMES.computeIfAbsent(village, TownLife::nameStreets);
        for (int k = 0; k <= Math.min(plan.from, TownPlan.MAX_RINGS); k++) {
            int line = TownPlan.RING + 1 + k * TownPlan.PERIOD;
            for (int sign : new int[]{ 1, -1 }) for (boolean alongX : new boolean[]{ true, false }) for (int half : new int[]{ 1, -1 }) {
                had.add(old.getOrDefault(segment(alongX, sign * line, half), ""));
            }
        }
        java.util.Set<String> words = new java.util.HashSet<>();
        for (String n : had) if (n.contains(" ")) words.add(n.substring(0, n.lastIndexOf(' ')));
        places.sort(Comparator.comparing(words::contains));                 // (a stable sort: the shuffled order kept)
        Map<Long, String> out = new HashMap<>();
        int i = 0;
        for (int part : plan.parts()) {
            com.jrpetty.mcassistant.village.TownLayout.Way way = plan.street(part / 4).way();
            String name = null;
            for (int tries = 0; tries < 40; tries++) {
                String place = places.get(i++ % places.size());
                String kind = way == com.jrpetty.mcassistant.village.TownLayout.Way.CRESCENT ? "Crescent"
                    : way == com.jrpetty.mcassistant.village.TownLayout.Way.ROUND ? ROUND_KINDS[r.nextInt(ROUND_KINDS.length)]
                    : LANE_KINDS[r.nextInt(LANE_KINDS.length)];
                name = place + " " + kind;
                if (had.add(name)) break;
            }
            out.put((long) part, name);
        }
        return out;
    }

    /** The street an offset from the heart is on, by name ("Mill Lane", "East Road"); null off the streets, and on the square. */
    @Nullable
    static String nameAt(UUID village, int dx, int dz) {
        com.jrpetty.mcassistant.village.TownLayout plan = Layouts.of(village);
        if (!plan.old(dx, dz)) {
            int part = plan.part(dx, dz);
            if (part > 0) return partName(village, part);
            if (!plan.isStreet(dx, dz) || Math.min(Math.abs(dx), Math.abs(dz)) > TownPlan.AVENUE) return null;
        }
        int alongX = lineAt(dz), alongZ = lineAt(dx);
        if (alongX != Integer.MIN_VALUE && (alongX != 0 || Math.abs(dx) > TownPlan.PLAZA)) return streetName(village, true, alongX, dx);
        if (alongZ != Integer.MIN_VALUE && (alongZ != 0 || Math.abs(dz) > TownPlan.PLAZA)) return streetName(village, false, alongZ, dz);
        return null;
    }

    /** [news429] The street this ground lies on or nearest to, within a plot's depth of it ("Mill Lane"); null with none so near. */
    @Nullable
    static String streetBy(UUID village, BlockPos at) {
        Villages.Village v = Villages.get(village);
        if (v == null) return null;
        int dx = at.getX() - v.centre().getX(), dz = at.getZ() - v.centre().getZ();
        for (int r = 0; r <= 14; r++) for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
            if (Math.max(Math.abs(x), Math.abs(z)) != r) continue;
            String s = nameAt(village, dx + x, dz + z);
            if (s != null) return s;
        }
        return null;
    }

    // ------------------------------------------------------------------ [belong94] a street named after somebody

    private static final Map<UUID, Map<Long, String>> HONOURED = new ConcurrentHashMap<>();

    /** The streets this town has named after its own: kept with the town ("civic.streets": player~segment~name;...). */
    private static Map<Long, String> honoured(UUID village) {
        return HONOURED.computeIfAbsent(village, k -> {
            Map<Long, String> m = new HashMap<>();
            String s = com.jrpetty.mcassistant.village.Ledger.note(k, "civic.streets");
            if (s != null) for (String one : s.split(";")) {
                String[] q = one.split("~", -1);
                if (q.length < 3) continue;
                try { m.put(Long.parseLong(q[1]), q[2]); } catch (NumberFormatException ignored) { }
            }
            return m;
        });
    }

    /** The street named after this player here, or null. */
    @Nullable
    public static String streetOf(UUID village, UUID player) {
        String s = com.jrpetty.mcassistant.village.Ledger.note(village, "civic.streets");
        if (s != null) for (String one : s.split(";")) {
            String[] q = one.split("~", -1);
            if (q.length >= 3 && q[0].equals(player.toString())) return q[2];
        }
        return null;
    }

    /**
     * A street of the town named after a player: the nearest to the heart not named after anybody, its signs written afresh.
     * One a player. The street's new name, or null if they have one, or there is none to give.
     */
    @Nullable
    static String honour(ServerLevel level, Villages.Village v, UUID player, String called, String why) {
        UUID id = v.id();
        if (streetOf(id, player) != null) return null;
        String[] w = called.trim().split("\\s+");
        String last = w.length == 0 ? "" : w[w.length - 1];
        if (last.isEmpty()) return null;
        Map<Long, String> taken = honoured(id);
        com.jrpetty.mcassistant.village.TownLayout plan = Layouts.of(id);
        Map<Long, String> streets = new java.util.LinkedHashMap<>();
        for (int k = 0; k <= Math.min(plan.from, TownPlan.MAX_RINGS); k++) {
            int line = TownPlan.RING + 1 + k * TownPlan.PERIOD;
            for (int sign : new int[]{ 1, -1 }) for (boolean alongX : new boolean[]{ true, false }) for (int half : new int[]{ 1, -1 }) {
                streets.put(segment(alongX, sign * line, half), streetName(id, alongX, sign * line, half));
            }
        }
        if (plan.bent()) for (int part : plan.parts()) streets.put(PART | part, partName(id, part));       // [layout409]
        {
            for (Map.Entry<Long, String> street : streets.entrySet()) {
                long seg = street.getKey();
                if (taken.containsKey(seg)) continue;
                String was = street.getValue();
                String kind = was.substring(was.lastIndexOf(' ') + 1);
                String now = Character.toUpperCase(last.charAt(0)) + last.substring(1) + " " + kind;
                String s = com.jrpetty.mcassistant.village.Ledger.note(id, "civic.streets");
                com.jrpetty.mcassistant.village.Ledger.note(id, "civic.streets", (s == null || s.isEmpty() ? "" : s + ";") + player + "~" + seg + "~" + now.replace("~", "").replace(";", ""));
                HONOURED.remove(id);
                int signs = rewrite(level, v, was, now);
                Villages.tell(id, level.getDayTime() / 24000L, was + " was renamed " + now + ", after " + called + ", " + why + (signs > 0 ? "; its signs are up" : ""));
                return now;
            }
        }
        return null;
    }

    /** A street's old name taken off its signs and the new one put on. */
    private static int rewrite(ServerLevel level, Villages.Village v, String was, String now) {
        int n = 0;
        BlockPos heart = v.centre();
        for (int[] c : corners(v.id(), TownPlan.RING + TownPlan.PERIOD * (TownPlan.MAX_RINGS + 1))) {
            int[] at = postBy(c);
            int wx = heart.getX() + at[0], wz = heart.getZ() + at[1];
            if (!Arrived.here(level, wx >> 4, wz >> 4)) continue;
            int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, wx, wz);
            for (int y = top; y >= top - 4; y--) for (Direction d : Direction.Plane.HORIZONTAL) {
                if (!(level.getBlockEntity(new BlockPos(wx, y, wz).relative(d)) instanceof SignBlockEntity s)) continue;
                if (!s.getFrontText().getMessage(1, false).getString().equals(was)) continue;
                write(s, new String[]{ "", now, "", "" });
                s.setChanged();
                level.sendBlockUpdated(s.getBlockPos(), s.getBlockState(), s.getBlockState(), 3);
                n++;
            }
        }
        return n;
    }

    /** Tests: a street named after a player. */
    @Nullable
    public static String honourForTests(ServerLevel level, Villages.Village v, UUID player, String called) {
        return honour(level, v, player, called, "for a test");
    }

    private static Map<Long, String> nameStreets(UUID village) {
        List<String> places = new ArrayList<>(List.of(PLACES));
        Random r = new Random(village.getMostSignificantBits() ^ village.getLeastSignificantBits());
        Collections.shuffle(places, r);
        Map<Long, String> out = new HashMap<>();
        int i = 0;
        for (int k = 0; k <= TownPlan.MAX_RINGS; k++) {                 // [city26] the rings laid out as it grows (names kept)
            int line = TownPlan.RING + 1 + k * TownPlan.PERIOD;
            for (int sign : new int[]{ 1, -1 }) {
                for (boolean alongX : new boolean[]{ true, false }) {
                    for (int half : new int[]{ 1, -1 }) {
                        String place = places.get(i % places.size());
                        String kind = KINDS[Math.floorMod(place.hashCode() + i * 7 + r.nextInt(3), KINDS.length)];
                        out.put(segment(alongX, sign * line, half), place + " " + kind);
                        i++;
                    }
                }
            }
        }
        return out;
    }

    /** The street line an offset across the town lies on (0 for an avenue), or MIN_VALUE if none. */
    static int lineAt(int across) {
        int a = Math.abs(across);
        if (a <= TownPlan.AVENUE) return 0;
        if (a < TownPlan.RING || (a - TownPlan.RING) % TownPlan.PERIOD >= TownPlan.STREET) return Integer.MIN_VALUE;
        return Integer.signum(across) * (TownPlan.RING + 1 + TownPlan.PERIOD * ((a - TownPlan.RING) / TownPlan.PERIOD));
    }

    /** How far out the lots along a street stand, nearest first: each is a number along it. */
    private static final int[] ALONG = alongs();

    private static int[] alongs() {
        List<Integer> out = new ArrayList<>();
        out.add(TownPlan.AVENUE + 1 + TownPlan.LOT / 2);
        for (int k = 0; k < TownPlan.MAX_RINGS + 1; k++) {              // [city26] numbers on the new rings' streets too
            int street = TownPlan.RING + k * TownPlan.PERIOD;
            out.add(street + TownPlan.STREET + TownPlan.LOT / 2);
            out.add(street + TownPlan.STREET + TownPlan.LOT + TownPlan.LOT / 2);
        }
        return out.stream().mapToInt(Integer::intValue).toArray();
    }

    /**
     * A building's address: its number and its street, from where it stands and which way its
     * door opens. The numbers go up from the avenue outward, odd on one side and even on the
     * other, the way anybody numbers a street. Null if its door does not open onto a street.
     */
    @Nullable
    public static String[] address(UUID village, BlockPos heart, Ledger.Building b) {
        Direction front = b.facing().getOpposite();
        int ax = b.anchor().getX() - heart.getX(), az = b.anchor().getZ() - heart.getZ();
        int reach = TownPlan.LOT / 2 + 1;
        int sx = ax + front.getStepX() * reach, sz = az + front.getStepZ() * reach;
        boolean alongX = front.getAxis() == Direction.Axis.Z;      // a door to the north or south: an east-west street
        com.jrpetty.mcassistant.village.TownLayout plan = Layouts.of(village);                         // [layout409]
        if (!plan.old(sx, sz) && plan.streetAt(sx, sz) != 0) {
            int part = plan.part(sx, sz);
            if (part > 0) return new String[]{ "No. " + plan.number(sx, sz), partName(village, part) };
        }
        int across = alongX ? sz : sx;
        int line = lineAt(across);
        if (line == Integer.MIN_VALUE) return null;
        int along = alongX ? ax : az;
        int centreAcross = alongX ? az : ax;
        int a = Math.abs(along);
        int idx = 0, best = Integer.MAX_VALUE;
        for (int i = 0; i < ALONG.length; i++) {
            int d = Math.abs(ALONG[i] - a);
            if (d < best) { best = d; idx = i; }
        }
        int counted = plan.bent() && !plan.old(ax, az) ? plan.outside(sx, sz) : -1;                    // [layout409] beyond the old street
        if (counted >= 0) idx = counted;
        else if (plan.bent() && line == 0 && !plan.old(ax, az)) idx = Math.max(0, (a - TownPlan.RING) * 2 / TownPlan.PERIOD);
        boolean odd = centreAcross < line;
        int number = idx * 2 + (odd ? 1 : 2);
        return new String[]{ "No. " + number, streetName(village, alongX, line, along >= 0 ? 1 : -1) };
    }

    // ------------------------------------------------------------------ signs

    /** The sign by a building's door: its number and street, and who lives there (or what it is).
     *  A new one is a sign out of the stores (or two planks) unless {@code free}; none till then. */
    static boolean addressSign(ServerLevel level, UUID village, BlockPos heart, Ledger.Building b,
                               @Nullable Villages.Village v, boolean free) {
        if (!free && v == null) return false;
        if (TerraceRows.isRow(b.structure())) return false;   // [house34] a sign by every house's door, put up by TerraceRows
        Fittings f = fittings(b);
        if (f.door() == null) return false;
        Direction front = b.facing().getOpposite();
        Direction right = b.facing().getClockWise();
        String[] where = address(village, heart, b);
        String[] lines = new String[4];
        boolean named = HouseSigns.named(b.structure());   // [paths] a home's sign: who lives there and their trade (HouseSigns)
        if (named) {
            lines = null;                                     // worked out by the door, with what the sign says now
        } else if (b.structure().equals("house")) {
            List<String> who = residents(village, b, f);
            lines[0] = where != null ? where[0] : "";
            lines[1] = where != null ? where[1] : "";
            lines[2] = who.isEmpty() ? "" : who.get(0);
            lines[3] = who.size() > 2 ? "& family" : who.size() == 2 ? "& " + who.get(1) : "";
        } else {
            lines[0] = Flats.isBlock(b.structure()) ? Flats.signName(village, b) : title(b.structure());   // [flats] "Elm Row Flats"
            lines[1] = where != null ? where[0] : "";
            lines[2] = where != null ? where[1] : "";
            lines[3] = "";
        }
        for (Direction side : new Direction[]{ right, right.getOpposite() }) {
            BlockPos wall = f.door().above().relative(side);
            BlockPos spot = wall.relative(front);
            BlockState there = level.getBlockState(spot);
            boolean ours = there.getBlock() instanceof WallSignBlock;
            if (!ours && (!there.isAir() || !level.getBlockState(wall).isSolid())) continue;
            if (!ours && v != null && !TownBlocks.mayPlace(level, v, spot, TownBlocks.Why.SIGN)) continue;   // [integrity]
            if (!ours && named && HouseSigns.window(level.getBlockState(wall))) continue;   // [paths] never on a window
            String[] put = lines;
            if (named) {                                     // [paths] the household's name and trade, the number kept
                String[] was = null;
                if (ours && level.getBlockEntity(spot) instanceof SignBlockEntity old) {
                    was = new String[4];
                    for (int i = 0; i < 4; i++) was[i] = old.getFrontText().getMessage(i, false).getString();
                }
                put = HouseSigns.lines(village, b, where, was);
                if (put == null) return ours;
            }
            if (!ours) {
                if (!free && !TownJobs.atWork(level, v, "signs", spot, "nailing up a house sign")) return false;
                if (!free && !Crafts.sign(level, v)) return false;
                // [organic4] In the wood the sign was paid in (its planks'), never a wood the stores have none of. [fix4] Dressed free
                // (a showcase, the tests: no town passed), still the town's own wood its stores hold, not spruce.
                BlockState board = TownWood.local(level, v != null ? v : Villages.get(village),
                    Blocks.SPRUCE_WALL_SIGN.defaultBlockState().setValue(WallSignBlock.FACING, front));
                level.setBlock(spot, board, 3);
            }
            if (level.getBlockEntity(spot) instanceof SignBlockEntity sign) write(sign, put);
            return true;
        }
        return false;
    }

    /** A building's name over its door. */
    static String title(String structure) {
        structure = Blueprints.baseOf(HomeSites.drawing(structure));     // [homes97] [bigdesign] the larger premises go by their trade's name
        return switch (structure) {
            case "storage" -> "The Storehouse";
            case "hall" -> "The Meeting Hall";
            case "townhall" -> "The Leader's Hall";
            case "guesthouse" -> "The Guest House";
            case "knightmanor" -> "The Knight's Manor";        // [civic-land] (KnightManors)
            case "knighthall" -> "The Knight's Hall";          // [civic-land]
            case "watchtower" -> "The Watchtower";
            case "lighthouse" -> "The Lighthouse";
            case "postoffice" -> "The Post Office";            // [batchF] (Post)
            case "firestation" -> "The Fire Station";          // [disasters] (FireSafety)
            case "powderhut" -> "The Powder Hut";              // [fireworks] (FireworksMaker)
            case "pitch" -> "The Five-a-side Cage";            // [sportfix] the games' grounds by their names, not their ids
            case "fullpitch" -> "The Football Pitch";
            case "ballcourt" -> "The Basketball Court";
            case "golfhole" -> "The Golf Hole";
            case "range" -> "The Archery Range";
            case "terrace", "terrace2", "terrace3", "terrace4", "terrace5" -> TerraceRows.title(structure);   // [house34] "The Workers' Terrace"
            default -> "The " + Character.toUpperCase(structure.charAt(0)) + structure.substring(1);
        };
    }

    /** Who sleeps in this house, by name. */
    private static List<String> residents(UUID village, Ledger.Building b, Fittings f) {
        List<String> out = new ArrayList<>();
        int r = Math.max(f.half()[0], f.half()[1]);
        for (AssistantEntity a : Villages.folkOf(village)) {
            BlockPos bed = a.bedPos();
            if (bed == null) continue;
            if (Math.abs(bed.getX() - b.anchor().getX()) <= r && Math.abs(bed.getZ() - b.anchor().getZ()) <= r
                    && Math.abs(bed.getY() - b.anchor().getY()) <= 4) {
                out.add(a.displayNameCap());
            }
        }
        Collections.sort(out);
        return out;
    }

    static void write(SignBlockEntity sign, String[] lines) {
        SignText now = sign.getFrontText();
        boolean same = true;
        for (int i = 0; i < 4; i++) {
            if (!now.getMessage(i, false).getString().equals(lines[i])) { same = false; break; }
        }
        if (same) return;
        SignText text = new SignText();
        for (int i = 0; i < 4; i++) text = text.setMessage(i, Component.literal(lines[i]));
        sign.setText(text, true);
        sign.setWaxed(true);
    }

    /**
     * Every street corner of the town within this reach, nearest first: a crossing of the old grid's as {x, z}; one of the
     * streets that bend ([layout409]) as {x, z, a street, the other, where its post goes by x and z}.
     */
    static List<int[]> corners(UUID village, int reach) {
        com.jrpetty.mcassistant.village.TownLayout plan = Layouts.of(village);
        if (!plan.bent()) return corners(reach);
        List<int[]> out = new ArrayList<>();
        for (int[] c : corners(reach)) if (plan.old(c[0], c[1])) out.add(c);
        for (com.jrpetty.mcassistant.village.TownLayout.Corner c : plan.corners()) {
            if (Math.max(Math.abs(c.x()), Math.abs(c.z())) + 3 > reach) continue;
            out.add(new int[]{ c.x(), c.z(), c.one(), c.other(), c.px(), c.pz() });
        }
        return out;
    }

    /** Where a corner's post stands: on the corner away from the heart. */
    static int[] postBy(int[] corner) {
        if (corner.length > 2) return new int[]{ corner[4], corner[5] };
        int x = corner[0], z = corner[1];
        int sx = x == 0 ? 1 : Integer.signum(x), sz = z == 0 ? 1 : Integer.signum(z);
        return new int[]{ x + sx * ((x == 0 ? TownPlan.AVENUE : 1) + 1), z + sz * ((z == 0 ? TownPlan.AVENUE : 1) + 1) };
    }

    /** The way from a post to this street: the first of the four with it a few blocks off. */
    @Nullable
    private static Direction toward(com.jrpetty.mcassistant.village.TownLayout plan, int px, int pz, int street, @Nullable Direction not) {
        for (int k = 1; k <= 5; k++) for (Direction d : Direction.Plane.HORIZONTAL) {
            if (d != not && plan.streetAt(px + d.getStepX() * k, pz + d.getStepZ() * k) == street) return d;
        }
        return null;
    }

    private static List<int[]> corners(int reach) {
        List<Integer> lines = new ArrayList<>();
        lines.add(0);
        for (int k = 0; k < TownPlan.MAX_RINGS; k++) {                  // [city26] (only those within the reach given)
            int l = TownPlan.RING + 1 + k * TownPlan.PERIOD;
            lines.add(l);
            lines.add(-l);
        }
        List<int[]> out = new ArrayList<>();
        for (int x : lines) {
            for (int z : lines) {
                if (x == 0 && z == 0) continue;
                if (Math.max(Math.abs(x), Math.abs(z)) + 3 > reach) continue;
                out.add(new int[]{ x, z });
            }
        }
        out.sort(Comparator.comparingInt(c -> Math.max(Math.abs(c[0]), Math.abs(c[1]))));
        return out;
    }

    /**
     * A street sign at a crossing: a post on the corner away from the heart, a lantern on top,
     * and the names of the two streets on it, each facing its own street. Out of the stores
     * unless {@code free}: the lantern, two lengths of fence and two signs, or no post yet.
     */
    static boolean streetSign(ServerLevel level, UUID village, BlockPos heart, int[] crossing,
                              @Nullable Villages.Village v, boolean free) {
        if (!free && v == null) return false;
        int x = crossing[0], z = crossing[1];
        int sx = x == 0 ? 1 : Integer.signum(x), sz = z == 0 ? 1 : Integer.signum(z);
        int[] by = postBy(crossing);
        int cx = by[0], cz = by[1];
        com.jrpetty.mcassistant.village.TownLayout plan = Layouts.of(village);
        if (plan.isStreet(cx, cz) || TownPlan.isSquare(cx, cz)) return false;
        int wx = heart.getX() + cx, wz = heart.getZ() + cz;
        BlockPos probe = new BlockPos(wx, heart.getY(), wz);
        if (!Arrived.at(level, probe)) return false;
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, wx, wz);
        if (Math.abs(y - heart.getY()) > 10) return false;
        BlockPos post = new BlockPos(wx, y, wz);
        BlockState ground = level.getBlockState(post.below());
        // Up already: its lantern is the top of the column.
        if (ground.is(Blocks.LANTERN) || ground.getBlock() instanceof net.minecraft.world.level.block.FenceBlock) return false;
        if (!ground.isSolid() || !ground.getFluidState().isEmpty()) return false;
        Direction toNS = sx > 0 ? Direction.WEST : Direction.EAST;      // toward the street that runs north and south
        Direction toEW = sz > 0 ? Direction.NORTH : Direction.SOUTH;    // toward the one that runs east and west
        String ns = null, ew = null;
        if (crossing.length > 2) {                                      // [layout409] a corner of streets that bend: each sign toward its own street
            Direction one = toward(plan, cx, cz, crossing[2], null);
            if (one == null) one = toNS;
            Direction other = toward(plan, cx, cz, crossing[3], one);
            if (other == null) other = one.getOpposite();
            toNS = one;
            toEW = other;
            ns = calledHere(village, plan, crossing[2], x, z);
            ew = calledHere(village, plan, crossing[3], x, z);
        }
        BlockPos signNS = post.above().relative(toNS), signEW = post.above().relative(toEW);
        for (BlockPos p : List.of(post, post.above(), post.above(2), signNS, signEW)) {
            if (!level.getBlockState(p).isAir()) return false;
        }
        if (v != null && !TownBlocks.mayAll(level, v, TownBlocks.Why.SIGN, post, post.above(), post.above(2), signNS, signEW)) return false;   // [integrity]
        if (!free && !TownJobs.atWork(level, v, "signs", post, "putting up a street sign")) return false;
        net.minecraft.world.level.block.Block light = free ? Blocks.LANTERN : payForPost(level, v);
        if (light == null) return false;
        BlockState fence = TownWood.local(level, v, Blocks.SPRUCE_FENCE.defaultBlockState());   // [wood114] of the wood it was paid in
        level.setBlock(post, fence, 3);
        level.setBlock(post.above(), fence, 3);
        level.setBlock(post.above(2), light.defaultBlockState(), 3);
        if (ns == null) ns = streetName(village, false, x, cz >= 0 ? 1 : -1);
        if (ew == null) ew = streetName(village, true, z, cx >= 0 ? 1 : -1);
        level.setBlock(signNS, TownWood.local(level, v, Blocks.SPRUCE_WALL_SIGN.defaultBlockState()).setValue(WallSignBlock.FACING, toNS), 3);
        level.setBlock(signEW, TownWood.local(level, v, Blocks.SPRUCE_WALL_SIGN.defaultBlockState()).setValue(WallSignBlock.FACING, toEW), 3);
        if (level.getBlockEntity(signNS) instanceof SignBlockEntity a) write(a, new String[]{ "", ns, "", "" });
        if (level.getBlockEntity(signEW) instanceof SignBlockEntity b) write(b, new String[]{ "", ew, "", "" });
        return true;
    }

    /** What street {@code id} of a town's own layout is called round here. */
    private static String calledHere(UUID village, com.jrpetty.mcassistant.village.TownLayout plan, int id, int x, int z) {
        com.jrpetty.mcassistant.village.TownLayout.Street s = plan.street(id);
        if (s.way() == com.jrpetty.mcassistant.village.TownLayout.Way.AVENUE) {
            int[] p = s.line().get(s.line().size() - 1);
            return p[0] == 0 ? streetName(village, false, 0, p[1]) : streetName(village, true, 0, p[0]);
        }
        if (s.way() == com.jrpetty.mcassistant.village.TownLayout.Way.ROUND && s.ring() <= plan.from) {
            int line = TownPlan.RING + 1 + s.ring() * TownPlan.PERIOD;
            return Math.abs(z) >= Math.abs(x) ? streetName(village, true, Integer.signum(z) * line, x >= 0 ? 1 : -1)
                : streetName(village, false, Integer.signum(x) * line, z >= 0 ? 1 : -1);
        }
        return partName(village, id * 4 + (s.way() == com.jrpetty.mcassistant.village.TownLayout.Way.ROUND ? (x >= 0 ? 1 : 0) + (z >= 0 ? 2 : 0) : 0));
    }

    /** A street post's makings out of the stores, all or none: its light (a lantern, or a torch till the
     *  smith makes lanterns: Masonry), two lengths of fence (or four planks) and two signs (or four
     *  planks). Returns the light it carries, or null. */
    @Nullable
    private static net.minecraft.world.level.block.Block payForPost(ServerLevel level, Villages.Village v) {
        net.minecraft.world.level.block.Block light = Masonry.light(level, v);
        if (light == null) return null;
        if (!Crafts.fences(level, v, 2)) {
            Masonry.unlight(level, v, light);
            return null;
        }
        if (!Crafts.take(level, v, s -> s.is(net.minecraft.tags.ItemTags.SIGNS), 2) && !Crafts.usePlanks(level, v, 4)) {
            Masonry.unlight(level, v, light);
            Crafts.store(level, v, new ItemStack(TownWood.item(level, v, Items.SPRUCE_FENCE), 2));
            return null;
        }
        return light;
    }
}
