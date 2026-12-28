package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.McAssistantMod;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [featlife] Stalls in the square: on a Saturday morning a folk with something spare sets up and sells it; on fair day
 * the traders from the neighbouring towns do too (Fairground).
 *
 * <p><b>The stall</b> is the town's trestle, put up for the day and taken down at dusk: a barrel for a counter between two
 * posts, a striped awning over it, on open ground round the square facing its heart, the seller behind it with its wares
 * in its hand. Every block it puts up it takes down again (and after a restart, by the list kept with the town's notes).
 *
 * <p><b>What a folk has spare</b>: what its hobby made in the week (a gardener's cut flowers, an angler's catch, a
 * whittler's wooden toy), and food in its pack beyond what it eats (more than sixteen of a kind). Priced a little under
 * the town's counter, a lot at a time, at least a coin. A buyer pays the seller out of its own purse.
 */
public final class Stalls {

    private Stalls() {}

    /** One stall: its counter, the way it faces (toward its buyers), who keeps it, what is on it and at what price. */
    static final class Stall {
        final UUID seller;
        final String name;
        final BlockPos at;
        final Direction front;
        final List<ItemStack> wares = new ArrayList<>();
        final List<Integer> prices = new ArrayList<>();
        final long day;
        final boolean trader;
        final Block awning;
        int sold, takings, called = -1000;

        Stall(UUID seller, String name, BlockPos at, Direction front, long day, boolean trader, Block awning) {
            this.seller = seller;
            this.name = name;
            this.at = at.immutable();
            this.front = front;
            this.day = day;
            this.trader = trader;
            this.awning = awning;
        }

        BlockPos behind() {
            return at.relative(front.getOpposite());
        }

        BlockPos before() {
            return at.relative(front);
        }

        List<BlockPos> blocks() {
            Direction side = front.getClockWise();
            List<BlockPos> out = new ArrayList<>();
            out.add(at);
            for (int s = -1; s <= 1; s += 2) {
                out.add(at.relative(side, s));
                out.add(at.relative(side, s).above());
            }
            for (int s = -1; s <= 1; s++) out.add(at.relative(side, s).above(2));
            return out;
        }

        boolean empty() {
            return wares.stream().allMatch(ItemStack::isEmpty);
        }
    }

    private static final Map<UUID, List<Stall>> STALLS = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> DONE = new ConcurrentHashMap<>();
    private static final Block[] AWNINGS = { Blocks.RED_WOOL, Blocks.YELLOW_WOOL, Blocks.BLUE_WOOL, Blocks.GREEN_WOOL, Blocks.ORANGE_WOOL,
        Blocks.WHITE_WOOL, Blocks.PURPLE_WOOL, Blocks.LIGHT_BLUE_WOOL };

    public static void resetForTests() {
        STALLS.clear();
        DONE.clear();
    }

    static List<Stall> of(UUID village) {
        return STALLS.computeIfAbsent(village, k -> new ArrayList<>());
    }

    /** Is any stall up in the town today? */
    public static boolean any(UUID village) {
        List<Stall> l = STALLS.get(village);
        return l != null && !l.isEmpty();
    }

    public static int count(UUID village) {
        List<Stall> l = STALLS.get(village);
        return l == null ? 0 : l.size();
    }

    /** The stalls up, for the week page and the tests: "Wren: 3 poppies (1c)". */
    public static List<String> lines(UUID village) {
        List<String> out = new ArrayList<>();
        for (Stall s : of(village)) {
            List<String> w = new ArrayList<>();
            boolean coin = EconomyEra.market(village);                     // [eras] where there is no market for coin: to swap
            for (int i = 0; i < s.wares.size(); i++) if (!s.wares.get(i).isEmpty()) w.add(words(s.wares.get(i)) + (coin ? " (" + s.prices.get(i) + "c)" : " (to swap)"));
            out.add(s.name + (s.trader ? " (from away)" : "") + ": " + (w.isEmpty() ? "sold out" : String.join(", ", w))
                + (s.takings > 0 ? "; taken " + s.takings + "c" : ""));
        }
        return out;
    }

    @Nullable
    public static BlockPos at(UUID village, UUID seller) {
        for (Stall s : of(village)) if (s.seller.equals(seller)) return s.at;
        return null;
    }

    /**
     * The front of one stall (somewhere a buyer stands), or null: a neighbour's blanket stall, or [lifefix] one of the town's
     * market place stalls (MarketPlace), a step either side of its counter so a crowd spreads along it. Market-day shoppers
     * were sent to the middle of the square, a hundred blocks from the market, while no neighbour had a stall up.
     */
    @Nullable
    static BlockPos frontOfOne(UUID village, RandomSource r) {
        List<Stall> l = of(village);
        List<MarketPlace.Stall> town = MarketPlace.stalls(village);
        int n = l.size() + town.size();
        if (n == 0) return null;
        int k = r.nextInt(n);
        if (k < l.size()) return l.get(k).before();
        MarketPlace.Stall st = town.get(k - l.size());
        int side = r.nextInt(3) - 1;
        return st.counter().relative(st.front()).relative(st.front().getClockWise(), side);
    }

    // ------------------------------------------------------------------ what a folk has spare

    /** What it could sell today, without taking it: its hobby's week, its pack's extra food. */
    static List<ItemStack> surplus(ServerLevel level, VillageFolkEntity f) {
        List<ItemStack> out = new ArrayList<>();
        if (f.isBaby() || DONE.getOrDefault(f.getUUID(), -1L) == level.getDayTime() / 24000L) return out;
        // [organic] What its hobby made is what it has: the flowers it picked, the fish it caught, a toy whittled out of a stick
        // or a plank it carries (made as it is taken up), the berries it grew. Nothing put on the stall out of nothing.
        if (f.persona().rolled()) {
            switch (f.persona().hobby()) {
                case GARDENING -> { int n = f.countCarried(s -> s.is(flower(f))); if (n > 0) out.add(new ItemStack(flower(f), Math.min(3, n))); }
                case FISHING -> { int n = f.countCarried(s -> s.is(Items.COD)); if (n > 0) out.add(new ItemStack(Items.COD, Math.min(2, n))); }
                case WHITTLING -> { if (f.countCarried(Stalls::whittlings) > 0) out.add(new ItemStack(McAssistantMod.WOODEN_TOY.get(), 1)); }
                default -> { }
            }
        }
        if (Quirks.has(f, Quirks.Quirk.GREEN_FINGERS)) {
            int n = f.countCarried(s -> s.is(Items.SWEET_BERRIES));
            if (n > 0) out.add(new ItemStack(Items.SWEET_BERRIES, Math.min(6, n)));
        }
        for (Item food : new Item[]{ Items.BREAD, Items.APPLE, Items.BAKED_POTATO, Items.CARROT, Items.COOKED_COD }) {
            int n = f.countCarried(s -> s.is(food));
            if (n > 16) out.add(new ItemStack(food, Math.min(8, n - 16)));
        }
        return out;
    }

    static Item flower(VillageFolkEntity f) {
        Item[] all = { Items.POPPY, Items.DANDELION, Items.CORNFLOWER, Items.ALLIUM, Items.OXEYE_DAISY, Items.BLUE_ORCHID, Items.AZURE_BLUET };
        return all[Math.floorMod(f.getUUID().hashCode(), all.length)];
    }

    /** [organic] What a whittler makes a toy of: a stick, or a plank. */
    static boolean whittlings(ItemStack s) {
        return s.is(Items.STICK) || s.is(net.minecraft.tags.ItemTags.PLANKS);
    }

    /** Its wares taken up, every one out of its pack ([organic] a toy whittled now, of a stick or a plank it had). */
    static List<ItemStack> takeUp(ServerLevel level, VillageFolkEntity f) {
        List<ItemStack> out = new ArrayList<>();
        for (ItemStack s : surplus(level, f)) {
            if (s.is(McAssistantMod.WOODEN_TOY.get())) {
                if (f.removeMatching(Stalls::whittlings, 1) == 1) out.add(Mint.make(Mint.Reason.CRAFT_FROM_INPUTS, new ItemStack(s.getItem())));
                continue;
            }
            Item it = s.getItem();
            int took = f.removeMatching(x -> x.is(it), s.getCount());
            if (took > 0) out.add(new ItemStack(it, took));
        }
        return out;
    }

    /** A lot's price: a tenth under the town's counter, at least a coin. */
    static int price(ServerLevel level, UUID village, ItemStack lot) {
        double each = Purchases.priceEach(level, village, lot.copyWithCount(1), null);
        return Math.max(1, (int) Math.round(each * lot.getCount() * 0.9));
    }

    static String words(ItemStack s) {
        String n = s.getHoverName().getString().toLowerCase(java.util.Locale.ROOT);
        return s.getCount() == 1 ? (n.matches("^[aeiou].*") ? "an " : "a ") + n : s.getCount() + " " + n;
    }

    // ------------------------------------------------------------------ putting one up, taking it down

    /** Put up a stall for this seller, on open ground round the square: null if there is no room. */
    @Nullable
    static Stall raise(ServerLevel level, Villages.Village v, UUID seller, String name, List<ItemStack> wares, long day, boolean trader) {
        BlockPos c = v.centre();
        List<Stall> l = of(v.id());
        int n = l.size();
        // [square6] A town with a market place: a stall of its own there, empty today, its counter the seller's (nothing put
        // up, nothing taken down: it stands). Only with every stall there taken does a trestle go up round the square.
        for (MarketPlace.Stall m : MarketPlace.stalls(v.id())) {
            boolean taken = false;
            for (Stall o : l) if (o.at.equals(m.counter())) { taken = true; break; }
            if (taken) continue;
            Stall s = new Stall(seller, name, m.counter(), m.front(), day, trader, AWNINGS[Math.floorMod(seller.hashCode(), AWNINGS.length)]);
            for (ItemStack w : wares) {
                s.wares.add(w.copy());
                s.prices.add(price(level, v.id(), w));
            }
            l.add(s);
            remember(v.id());
            return s;
        }
        for (int ring : new int[]{ 9, 12, 7, 15 }) {
            for (int k = 0; k < 16; k++) {
                double a = Math.toRadians((k * 22.5) + (n * 37) % 360);
                int x = c.getX() + (int) Math.round(Math.sin(a) * ring), z = c.getZ() + (int) Math.round(Math.cos(a) * ring);
                if (!Arrived.here(level, x >> 4, z >> 4)) continue;
                int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
                if (Math.abs(y - c.getY()) > 2) continue;
                BlockPos at = new BlockPos(x, y, z);
                int dx = c.getX() - x, dz = c.getZ() - z;
                Direction front = Math.abs(dx) > Math.abs(dz) ? (dx > 0 ? Direction.EAST : Direction.WEST) : (dz > 0 ? Direction.SOUTH : Direction.NORTH);
                boolean near = false;
                for (Stall o : l) if (o.at.distSqr(at) < 36) { near = true; break; }
                if (near) continue;
                Stall s = new Stall(seller, name, at, front, day, trader, AWNINGS[Math.floorMod(seller.hashCode(), AWNINGS.length)]);
                if (!fits(level, s)) continue;
                build(level, v, s);
                for (ItemStack w : wares) {
                    s.wares.add(w.copy());
                    s.prices.add(price(level, v.id(), w));
                }
                l.add(s);
                remember(v.id());
                return s;
            }
        }
        return null;
    }

    static boolean fits(ServerLevel level, Stall s) {
        for (BlockPos p : s.blocks()) if (!level.getBlockState(p).canBeReplaced()) return false;
        Direction side = s.front.getClockWise();
        for (BlockPos p : new BlockPos[]{ s.at.below(), s.at.relative(side).below(), s.at.relative(side, -1).below() }) {
            if (!level.getBlockState(p).isFaceSturdy(level, p, Direction.UP)) return false;
        }
        for (BlockPos p : new BlockPos[]{ s.behind(), s.behind().above(), s.before(), s.before().above() }) {
            if (!level.getBlockState(p).canBeReplaced()) return false;
        }
        return true;
    }

    /** [organic] One of these things out of the town's stores ({@code n} of it), the first it has: the item taken, or null. */
    @Nullable
    private static Item takeFirst(ServerLevel level, Villages.Village v, int n, Item... options) {
        for (Item it : options) if (TownWork.take(level, v, x -> x.is(it) && x.isComponentsPatchEmpty(), n)) return it;
        return null;
    }

    /** The stall put up, [organic] of the town's own barrel, fences and cloth, lent out of its stores for the day (given back
     *  as it comes down). What the stores have none of is made of their planks, as the town's small works are (Crafts): a
     *  barrel of seven, two lengths of fence of four, and, with no wool for an awning, a roof of boards (three slabs of
     *  two); made once, it is the town's market kit, lent again the next market day. Short of planks as well, no stall:
     *  the wares are sold off a blanket on the ground. */
    static void build(ServerLevel level, Villages.Village v, Stall s) {
        Item awning = takeFirst(level, v, 2, s.awning.asItem(), Items.WHITE_WOOL);
        Item cloth = awning == null ? null : takeFirst(level, v, 1, Items.WHITE_WOOL, awning);
        if (cloth == null) {
            if (awning != null) TownWork.give(level, v, new ItemStack(awning, 2));
            Item boards = takeFirst(level, v, 3, TownWood.item(level, v, Items.OAK_SLAB), Items.OAK_SLAB, Items.SPRUCE_SLAB, Items.BIRCH_SLAB, Items.DARK_OAK_SLAB);
            if (boards == null && Crafts.usePlanks(level, v, 2)) boards = TownWood.item(level, v, Items.OAK_SLAB);   // [organic4] of the planks' wood
            awning = cloth = boards;
        }
        Item barrel = cloth == null ? null : takeFirst(level, v, 1, Items.BARREL);
        if (barrel == null && cloth != null && Crafts.usePlanks(level, v, 7)) barrel = Items.BARREL;
        Item fence = barrel == null ? null : takeFirst(level, v, 4, Items.SPRUCE_FENCE, Items.OAK_FENCE, Items.BIRCH_FENCE, Items.DARK_OAK_FENCE);
        if (fence == null && barrel != null && Crafts.usePlanks(level, v, 8)) fence = TownWood.item(level, v, Items.OAK_FENCE);
        if (fence == null) {                                                    // something short: what was taken, back
            if (awning != null) TownWork.give(level, v, new ItemStack(awning, 2));
            if (cloth != null) TownWork.give(level, v, new ItemStack(cloth));
            if (barrel != null) TownWork.give(level, v, new ItemStack(barrel));
            return;
        }
        Direction side = s.front.getClockWise();
        level.setBlock(s.at, Blocks.BARREL.defaultBlockState(), 2);
        Block post = Block.byItem(fence);
        for (int k = -1; k <= 1; k += 2) {
            level.setBlock(s.at.relative(side, k), post.defaultBlockState(), 2);
            level.setBlock(s.at.relative(side, k).above(), post.defaultBlockState(), 2);
        }
        for (int k = -1; k <= 1; k++) level.setBlock(s.at.relative(side, k).above(2), Block.byItem(k == 0 ? cloth : awning).defaultBlockState(), 2);
        Mint.placed("Stalls", true, 8);
        level.playSound(null, s.at, SoundEvents.WOOD_PLACE, SoundSource.BLOCKS, 0.8F, 1.0F);
    }

    /** Down again: every block of it that is still what was put up. */
    static void takeDown(ServerLevel level, BlockPos at, Direction front) {
        takeDown(level, null, at, front);
    }

    /** As takeDown, [organic] what it was made of given back to the town's stores it was lent out of. */
    static void takeDown(ServerLevel level, @Nullable Villages.Village v, BlockPos at, Direction front) {
        Villages.Village town = v != null ? v : Villages.nearest(level, at, 200);
        if (town != null && MarketPlace.within(town.id(), at)) return;          // [square6] the market place's own stall: it stands
        Direction side = front.getClockWise();
        List<BlockPos> ps = new ArrayList<>();
        ps.add(at);
        for (int k = -1; k <= 1; k += 2) { ps.add(at.relative(side, k)); ps.add(at.relative(side, k).above()); }
        for (int k = -1; k <= 1; k++) ps.add(at.relative(side, k).above(2));
        if (!Arrived.at(level, at)) return;
        for (BlockPos p : ps) {
            BlockState st = level.getBlockState(p);
            if (st.is(Blocks.BARREL) || st.is(net.minecraft.tags.BlockTags.WOODEN_FENCES) || st.is(net.minecraft.tags.BlockTags.WOOL)
                    || st.is(net.minecraft.tags.BlockTags.WOODEN_SLABS)) {
                if (st.is(Blocks.BARREL) && level.getBlockEntity(p) instanceof net.minecraft.world.Container c) c.clearContent();
                level.setBlock(p, Blocks.AIR.defaultBlockState(), 2);
                if (v != null) TownWork.give(level, v, new ItemStack(st.getBlock().asItem()));   // [organic] back where it was lent from
            }
        }
    }

    /** The town's stalls written down, so a restart still takes them down. */
    static void remember(UUID village) {
        StringBuilder sb = new StringBuilder();
        for (Stall s : of(village)) {
            if (sb.length() > 0) sb.append(';');
            sb.append(s.at.asLong()).append(',').append(s.front.get3DDataValue());
        }
        Ledger.note(village, "life.stalls", sb.toString());
    }

    /** The day over (or a restart with stalls on the list): every stall taken down, the unsold wares back to their sellers. */
    public static void clear(ServerLevel level, UUID village) {
        List<Stall> l = of(village);
        Villages.Village town = Villages.get(village);
        for (Stall s : l) {
            takeDown(level, town, s.at, s.front);
            if (!s.trader && level.getEntity(s.seller) instanceof VillageFolkEntity f) {
                for (ItemStack w : s.wares) if (!w.isEmpty()) f.insertItem(w.copy());
                f.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            }
        }
        l.clear();
        String kept = Ledger.note(village, "life.stalls");
        if (kept != null && !kept.isEmpty()) {
            for (String part : kept.split(";")) {
                String[] q = part.split(",");
                try { takeDown(level, town, BlockPos.of(Long.parseLong(q[0])), Direction.from3DDataValue(Integer.parseInt(q[1]))); } catch (RuntimeException ignored) { }
            }
            Ledger.note(village, "life.stalls", "");
        }
    }

    /** The town's round: at dusk, or on a day with no market, down they come. */
    static void round(ServerLevel level, Villages.Village v) {
        long dt = level.getDayTime(), day = dt / 24000L, t = dt % 24000L;
        List<Stall> l = of(v.id());
        boolean stale = false;
        for (Stall s : l) if (s.day != day) { stale = true; break; }
        String kept = Ledger.note(v.id(), "life.stalls");
        if (t >= WeekendLife.TO || stale || l.isEmpty() && kept != null && !kept.isEmpty()) clear(level, v.id());
    }

    // ------------------------------------------------------------------ keeping it

    /** Its stall kept (WeekendLife: SELL): put up, stood behind, its wares called out. False when it cannot or has sold out. */
    static boolean keep(ServerLevel level, Villages.Village v, VillageFolkEntity f, long day) {
        Stall s = null;
        for (Stall x : of(v.id())) if (x.seller.equals(f.getUUID())) { s = x; break; }
        if (s == null) {
            if (DONE.getOrDefault(f.getUUID(), -1L) == day) return false;
            List<ItemStack> wares = takeUp(level, f);
            DONE.put(f.getUUID(), day);
            if (wares.isEmpty()) return false;
            s = raise(level, v, f.getUUID(), f.displayNameCap(), wares, day, false);
            if (s == null) {
                for (ItemStack w : wares) f.insertItem(w);
                return false;
            }
            Villages.tell(v.id(), day, f.displayNameCap() + " set up a stall in the square");
        }
        if (s.empty()) {
            f.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            return false;
        }
        BlockPos stand = s.behind();
        if (f.blockPosition().distSqr(stand) > 2) {
            // [lifefix] A market place stall is walled in by its counter and barrels: in over its low crate, the last steps
            // straight on (MarketDay's keepers come in the same way), not stood outside it all morning.
            boolean walled = false;
            for (MarketPlace.Stall m : MarketPlace.stalls(v.id())) if (m.counter().equals(s.at)) { walled = true; break; }
            net.minecraft.world.phys.Vec3 spot = net.minecraft.world.phys.Vec3.atBottomCenterOf(stand);
            double dx = spot.x - f.getX(), dz = spot.z - f.getZ();
            if (walled && dx * dx + dz * dz <= 2.6 * 2.6 && Math.abs(spot.y - f.getY()) < 1.5) Seats.stepTo(f, spot);
            else if (f.getNavigation().isDone() || f.tickCount - s.called > 80) {
                f.walkTo(walled ? stand.relative(s.front.getClockWise(), -2) : stand, 0.8D);
                s.called = f.tickCount;
            }
            f.hobbyNow = "on its way to its stall";
            return true;
        }
        f.getNavigation().stop();
        f.getLookControl().setLookAt(s.before().getX() + 0.5, s.before().getY() + 1.5, s.before().getZ() + 0.5);
        f.hobbyNow = "at its stall in the square";
        for (ItemStack w : s.wares) if (!w.isEmpty()) { f.setItemInHand(InteractionHand.MAIN_HAND, w.copyWithCount(1)); break; }
        if (f.tickCount - s.called > 400) {
            s.called = f.tickCount;
            for (int i = 0; i < s.wares.size(); i++) {
                if (s.wares.get(i).isEmpty()) continue;
                if (!EconomyEra.market(v.id())) {                             // [eras] no coin: it calls for a swap
                    FolkTalk.speak(f, FolkTalk.pick(f.getRandom(), FolkTalk.cap(words(s.wares.get(i))) + ". What have you got for it?",
                        FolkTalk.cap(words(s.wares.get(i))) + ". Grown, caught or made this week. Swap you for it.",
                        "Goods for goods. Fair worth, no haggling.", "Bring what you've over. We'll find a match.",
                        "Have a look. Looking's free.", "Last of the week's. Anything you can spare'll do."));
                    break;
                }
                FolkTalk.speak(f, FolkTalk.pick(f.getRandom(), FolkTalk.cap(words(s.wares.get(i))) + ", " + s.prices.get(i) + "c.",
                    FolkTalk.cap(words(s.wares.get(i))) + ". Grown, caught or made this week. " + s.prices.get(i) + "c.",
                    "Nothing dearer than " + s.prices.get(i) + "c on here.", "Cheaper than the shop. Not by much.",
                    "Have a look. Looking's free.", "Last of the week's. " + s.prices.get(i) + "c."));
                break;
            }
        }
        return true;
    }

    /** A buyer at the stalls: the nearest stall (not its own) with something it likes at a price it will pay. */
    @Nullable
    static String buy(ServerLevel level, Villages.Village v, VillageFolkEntity buyer, long day) {
        if (!EconomyEra.market(v.id())) return swap(level, v, buyer, day);   // [eras] no coin changing hands here: goods for goods
        int budget = LifeWeights.budget(buyer);
        if (budget <= 0) return null;
        List<Stall> l = new ArrayList<>(of(v.id()));
        l.sort(java.util.Comparator.comparingDouble(s -> s.at.distSqr(buyer.blockPosition())));
        for (Stall s : l) {
            if (s.seller.equals(buyer.getUUID())) continue;
            net.minecraft.world.entity.Entity e = level.getEntity(s.seller);
            if (!(e instanceof VillageFolkEntity seller) || !seller.isAlive()) continue;
            for (int i = 0; i < s.wares.size(); i++) {
                ItemStack w = s.wares.get(i);
                int p = s.prices.get(i);
                if (w.isEmpty() || p > budget || !buyer.spend(p)) continue;
                seller.earn(p);
                s.sold++;
                s.takings += p;
                ItemStack lot = w.copy();
                s.wares.set(i, ItemStack.EMPTY);
                ItemStack left = buyer.insertItem(lot);
                if (!left.isEmpty()) Block.popResource(level, buyer.blockPosition(), left);
                LifeLog.count(buyer, LifeLog.Stat.SPENT, p);
                LifeLog.count(buyer, LifeLog.Stat.BOUGHT, 1);
                if (!s.trader) {
                    LifeLog.count(seller, LifeLog.Stat.SOLD, p);
                    LifeLog.note(seller, day, "Sold " + words(lot) + " to " + buyer.displayNameCap() + " for " + p + "c at its stall", null);
                }
                Friends.chatted(buyer, seller, 1);
                level.playSound(null, s.at, SoundEvents.VILLAGER_YES, SoundSource.NEUTRAL, 0.6F, 1.1F);
                seller.sayLater(FolkTalk.pick(seller.getRandom(), "Pleasure.", "Mind how you carry it.", "Come again.", "That's my dinner paid for.",
                    "You've a good eye.", "I'll tell my neighbours you were in."), 20);
                return words(lot) + " from " + s.name + "'s stall";
            }
        }
        return null;
    }

    /**
     * [eras] A buyer at the stalls where the market is not on: the nearest stall (not its own) with a lot it has none of,
     * and something of its own over worth as much (Barter.swap: at what each is worth, the two near equal). Its words.
     */
    @Nullable
    static String swap(ServerLevel level, Villages.Village v, VillageFolkEntity buyer, long day) {
        List<Stall> l = new ArrayList<>(of(v.id()));
        l.sort(java.util.Comparator.comparingDouble(s -> s.at.distSqr(buyer.blockPosition())));
        for (Stall s : l) {
            if (s.seller.equals(buyer.getUUID())) continue;
            net.minecraft.world.entity.Entity e = level.getEntity(s.seller);
            if (!(e instanceof VillageFolkEntity seller) || !seller.isAlive()) continue;
            for (int i = 0; i < s.wares.size(); i++) {
                ItemStack w = s.wares.get(i);
                if (w.isEmpty() || buyer.countCarried(x -> ItemStack.isSameItemSameComponents(x, w)) > 0) continue;
                double want = Barter.worthOf(w);
                if (EconomyEra.collective(v.id()) || EconomyEra.commons(v.id())) {
                    // The collective: drawn as a ration on its work points, the points to the maker. The commons: shared.
                    boolean plan = EconomyEra.collective(v.id());
                    int cost = (int) Math.max(1, Math.ceil(want));
                    if (plan && Collective.points(v.id(), buyer.getUUID()) < cost) continue;
                    if (plan) { Collective.points(v.id(), buyer.getUUID(), -cost); if (!s.trader) Collective.points(v.id(), seller.getUUID(), cost); }
                    ItemStack lot = w.copy();
                    s.wares.set(i, ItemStack.EMPTY);
                    s.sold++;
                    ItemStack left = buyer.insertItem(lot);
                    if (!left.isEmpty()) Block.popResource(level, buyer.blockPosition(), left);
                    LifeLog.count(buyer, LifeLog.Stat.BOUGHT, 1);
                    if (!s.trader) LifeLog.note(seller, day, (plan ? "Rationed " : "Shared ") + words(lot) + " to " + buyer.displayNameCap() + " at its stall", null);
                    Friends.chatted(buyer, seller, 1);
                    level.playSound(null, s.at, SoundEvents.VILLAGER_YES, SoundSource.NEUTRAL, 0.6F, 1.1F);
                    seller.sayLater(plan ? FolkTalk.pick(seller.getRandom(), "Signed for. Next.", "On your points. Enjoy it.", "The plan provides.",
                            "That's your ration from me.", "Points in, goods out.", "Mind you've the points for the rest of the week.")
                        : FolkTalk.pick(seller.getRandom(), "Take it, it's yours as much as mine.", "Go on. There's plenty.", "Shared is shared.",
                            "Help yourself, neighbour.", "Bring me some of yours one day.", "No need to thank me."), 20);
                    return words(lot) + " from " + s.name + "'s stall, " + (plan ? "on my work points" : "shared");
                }
                for (ItemStack mine : Barter.over(buyer)) {
                    double each = Barter.worth(mine);
                    int n = (int) Math.ceil(want / each);
                    if (n > mine.getCount() || n * each > want * 1.6 + 0.05) continue;
                    int took = buyer.removeMatching(x -> ItemStack.isSameItemSameComponents(x, mine), n);
                    if (took < n) { if (took > 0) buyer.insertItem(mine.copyWithCount(took)); continue; }
                    ItemStack paid = mine.copyWithCount(took);
                    ItemStack back = seller.insertItem(paid);
                    if (!back.isEmpty()) Block.popResource(level, seller.blockPosition(), back);
                    ItemStack lot = w.copy();
                    s.wares.set(i, ItemStack.EMPTY);
                    s.sold++;
                    ItemStack left = buyer.insertItem(lot);
                    if (!left.isEmpty()) Block.popResource(level, buyer.blockPosition(), left);
                    LifeLog.count(buyer, LifeLog.Stat.BOUGHT, 1);
                    if (!s.trader) LifeLog.note(seller, day, "Swapped " + words(lot) + " to " + buyer.displayNameCap() + " for " + words(paid) + " at its stall", null);
                    Friends.chatted(buyer, seller, 1);
                    level.playSound(null, s.at, SoundEvents.VILLAGER_YES, SoundSource.NEUTRAL, 0.6F, 1.1F);
                    seller.sayLater(FolkTalk.pick(seller.getRandom(), "Fair swap.", "That'll do me.", "Pleasure doing business.", "Mind how you carry it.",
                        "I'd have taken less. Don't tell anyone.", "Goods for goods. Come again."), 20);
                    return words(lot) + " from " + s.name + "'s stall, for " + words(paid);
                }
            }
        }
        return null;
    }

    /** Tests: a stall for this folk now, with these wares. */
    @Nullable
    public static BlockPos raiseForTests(ServerLevel level, Villages.Village v, VillageFolkEntity f, List<ItemStack> wares) {
        Stall s = raise(level, v, f.getUUID(), f.displayNameCap(), wares, level.getDayTime() / 24000L, false);
        return s == null ? null : s.at;
    }
}
