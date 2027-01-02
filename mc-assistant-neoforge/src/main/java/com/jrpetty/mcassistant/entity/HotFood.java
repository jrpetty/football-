package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.entity.AssistantEntity.StationTask;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeType;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * [hot] The town's potatoes and meat cooked at its furnaces.
 *
 * <p>A folk works at the pace of its last meal, and a raw potato is the poorest there is: less than half a day's work out of a
 * day. A town of three hundred had three thousand raw potatoes in its stores, fifteen hundred more in its folk's packs, and
 * seventy-three baked ones; its three cooks kept their own inns' shelves, and two smelters in three stood by cold furnaces
 * for want of ore. The furnace job knew how to bake a potato, and nobody ever gave it one. So now a smelter with no ore to
 * run bakes for the town, before the mason's firings (two turns in three): what raw meat and fish the stores hold, and the
 * potatoes past what the fields want for seed, till there is a day and a half's cooked food put by. Bought of the stores and
 * sold back to them like all its work, in its own furnaces, at the game's own pace: over coal or charcoal while the stores
 * have twice what they keep, else the spare sticks, else the logs the builders can spare, sawn into planks first (six
 * potatoes to a log, against one and a half over the log itself).
 *
 * <p>In the live town that came to nothing: its coal was always under the mark, so every one of its seventeen smelters burnt
 * charcoal first, every furnace was taken, and by noon not one potato was baked. So of the smelters with no ore, half see to
 * the dinner before the charcoal, turn and turn about; and a forge with food waiting has some of its furnaces made over into
 * smokers (a furnace and four logs), which do a potato in half the time and leave the rest for the ore.
 */
public final class HotFood {

    private HotFood() {}

    /** Put on at a turn, to a furnace: three minutes' baking in each. */
    static final int LOAD = 16;
    /** Not worth lighting a fire for fewer. */
    static final int FEW = 8;
    /** What a hand keeps by it for its own meals: a day of them. */
    private static final int OWN = 4;
    /** Cooked food put by, in days of the town's meals. */
    static final double DAYS = 1.5;
    /** Meals a head a day, as the larder counts them. */
    static final int MEALS = 4;
    /** Potatoes kept for the fields: so many a farmer, and never fewer than these. */
    static final int SEED_A_FARMER = 4, SEED = 64;
    /** Sticks kept for the tools. */
    static final int STICKS = 128;
    /** Food at least this good (AssistantEntity.foodQuality) is a cooked meal. */
    static final int COOKED = 60;
    private static final long LOOK = 400L;

    /** Potatoes as they come out of the ground: nobody's keepsake. */
    static final Predicate<ItemStack> POTATOES = s -> s.is(Items.POTATO) && s.getComponentsPatch().isEmpty();
    static final Predicate<ItemStack> MEAT = s -> AssistantEntity.RAW_FOOD.test(s) && s.getComponentsPatch().isEmpty();
    /** A meal worth the name: bread, a baked potato, a roast. */
    public static final Predicate<ItemStack> HOT = s -> !AssistantEntity.RAW_FOOD.test(s) && AssistantEntity.foodQuality(s) >= COOKED;

    /** By town: {when looked, raw meat, potatoes to spare, how much more cooked food is wanted}. */
    private static final Map<UUID, long[]> SEEN = new ConcurrentHashMap<>();

    public static void resetForTests() { SEEN.clear(); }

    private static long[] look(ServerLevel level, UUID village) {
        long now = level.getGameTime();
        long[] s = SEEN.get(village);
        if (s != null && now - s[0] < LOOK && now >= s[0]) return s;
        int farmers = 0;
        for (AssistantEntity a : Villages.folkOf(village)) if (a.stationTask() == StationTask.FARM && !a.isBaby()) farmers++;
        long want = Math.round(Villages.headcount(village) * MEALS * DAYS) - Market.stock(level, village, HOT);
        s = new long[]{ now, Market.stock(level, village, MEAT),
            Math.max(0, Market.stock(level, village, POTATOES) - Math.max(SEED, farmers * SEED_A_FARMER)), Math.max(0, want) };
        SEEN.put(village, s);
        return s;
    }

    /** How much raw food there is to cook for this town now: no more than it wants cooked. */
    public static int waiting(ServerLevel level, @Nullable UUID village) {
        if (village == null || Villages.get(village) == null || TownLod.away(village)) return 0;
        long[] s = look(level, village);
        return (int) Math.min(s[1] + s[2], s[3]);
    }

    /** How many of these its fires cook over the fuel in its pack that it would burn now. */
    static int firesFor(VillageFolkEntity f) {
        long ticks = 0;
        for (ItemStack s : f.getInventoryItems()) {
            if (!s.isEmpty() && com.jrpetty.mcassistant.entity.goal.SmeltGoal.burnsNow(f, s)) ticks += (long) s.getBurnTime(RecipeType.SMELTING) * s.getCount();
        }
        return (int) Math.min(1024, ticks / 200);
    }

    /** Fuel for so many more out of the stores into its pack: coal while there is some to spare, else sticks, else planks of spare logs. */
    private static void fuel(ServerLevel level, VillageFolkEntity f, BlockPos heart, int radius, int n) {
        UUID village = f.ownerId();
        if (!f.savingCoal() && !f.coalLow()) {
            int lumps = Math.min((n + 7) / 8, Fuel.inStores(level, village) - 2 * Fuel.floor(Villages.headcount(village)));   // (the ovens had the town's coal down to the mark by noon)
            if (lumps > 0) n -= 8 * f.drawFrom(heart, SmelterFuel.COAL, lumps, radius);
        }
        if (n <= 0) return;
        Predicate<ItemStack> sticks = s -> s.is(Items.STICK) && s.getComponentsPatch().isEmpty();
        int spare = Math.min(n * 2, Market.stock(level, village, sticks) - STICKS);
        if (spare > 0) n -= f.drawFrom(heart, sticks, spare, radius) / 2;
        if (n <= 0) return;
        int logs = Math.min((n + A_LOG - 1) / A_LOG, SmelterFuel.logsToSpare(level, village));
        if (logs > 0) saw(f, f.drawFrom(heart, SmelterFuel.LOGS, logs, radius));
    }

    /** What the planks of one log cook: four, and three to two potatoes. */
    static final int A_LOG = 6;

    /** So many logs in its pack made into planks, as anybody does in the hand. */
    private static void saw(VillageFolkEntity f, int logs) {
        for (ItemStack s : new java.util.ArrayList<>(f.getInventoryItems())) {
            if (logs <= 0) return;
            if (s.isEmpty() || !SmelterFuel.LOGS.test(s)) continue;
            net.minecraft.world.item.Item log = s.getItem(), planks = planksOf(log);
            if (planks == null) continue;
            int n = f.removeMatching(x -> x.is(log), Math.min(logs, s.getCount()));
            if (n <= 0) continue;
            logs -= n;
            ItemStack left = f.insertItem(Mint.make(Mint.Reason.CRAFT_FROM_INPUTS, new ItemStack(planks, 4 * n)));
            if (!left.isEmpty()) f.spawnAtLocation(left);
        }
    }

    /** The planks this log is sawn into, or null. */
    @Nullable
    private static net.minecraft.world.item.Item planksOf(net.minecraft.world.item.Item log) {
        net.minecraft.resources.ResourceLocation id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(log);
        String name = id.getPath();
        if (name.startsWith("stripped_")) name = name.substring(9);
        for (String end : new String[]{ "_log", "_wood", "_stem", "_hyphae" }) {
            if (!name.endsWith(end)) continue;
            net.minecraft.world.item.Item it = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(
                net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(id.getNamespace(), name.substring(0, name.length() - end.length()) + "_planks"));
            return it == Items.AIR ? null : it;
        }
        return null;
    }

    /** How much this hand puts on at once: by the furnaces it can keep (the smelter's ladder: SmeltGoal), twice as much on a smoker. */
    static int load(VillageFolkEntity f) {
        int l = f.veteranLevel();                                          // [bank419] a furnace's worth for each it keeps now, one more with smokers
        return LOAD * ((l >= 20 ? 6 : l >= 10 ? 4 : l >= 3 ? 3 : 2) + (f.smokersInTheForge() > 0 ? 1 : 0));
    }

    // ------------------------------------------------------------------ the forge's smokers

    /** Raw food waiting that is worth a smoker in the forge. */
    static final int WORTH_A_SMOKER = 48;
    /** The most smokers a forge has, and the plain furnaces it always keeps for its ore. */
    static final int SMOKERS = 4, PLAIN = 3;

    /** Is another smoker wanted in a forge of so many furnaces, so many of them smokers? */
    static boolean wantsSmoker(ServerLevel level, UUID village, int ovens, int smokers) {
        return smokers < SMOKERS && smokers < ovens / 2 && ovens - smokers > PLAIN && waiting(level, village) >= WORTH_A_SMOKER;
    }

    /**
     * Before the charcoal and all: half the smelters with no ore to run, turn and turn about. (The other half keep the town in
     * charcoal, and have the dinner after it: turn.)
     */
    public static boolean first(VillageFolkEntity f) {
        if (f.stationTask() != StationTask.SMELT || !(f.level() instanceof ServerLevel level) || f.ownerId() == null) return false;
        if (Math.floorMod(level.getGameTime() / 2400L + f.getUUID().hashCode(), 2L) != 0) return false;
        return cook(f, level);
    }

    /** A smelter's turn at the town's dinner: the food and the fuel fetched, and put on. True if there is something on. */
    public static boolean turn(VillageFolkEntity f) {
        if (f.stationTask() != StationTask.SMELT || !(f.level() instanceof ServerLevel level)) return false;
        // Two turns in three: the mason's firing has the other (AssistantEntity's smelter's round asks for that next).
        if (Math.floorMod(level.getGameTime() / 1200L + f.getUUID().hashCode(), 3L) == 0) return false;
        return cook(f, level);
    }

    private static boolean cook(VillageFolkEntity f, ServerLevel level) {
        UUID village = f.ownerId();
        BlockPos heart = f.villageCentre();
        if (village == null || heart == null || Villages.get(village) == null) return false;
        // [bank419] The forge looked to between one load and the next, while it is still stood at it: with a load on all day there was never
        // a minute with nothing on, and a forge with three hundred potatoes waiting never got its smoker.
        f.growTheForge();
        if (f.peekJob() != null) return true;
        // The last load to the stores before the next goes on: the town's dinner is no use to it in the smelter's pack till dusk.
        if (f.countCarried(HOT) >= OWN + FEW && f.stashable() > 0) {
            Job out = f.villageDepositJob();
            if (out != null) {
                f.enqueue(out);
                f.brain("taking the town's dinner round to the stores");
                return true;
            }
        }
        int radius = Math.min(112, Math.max(48, Villages.storesRadius(village)));
        int meat = f.countCarried(MEAT), potatoes = f.countCarried(POTATOES);
        if (meat < FEW && potatoes < FEW) {
            long[] s = look(level, village);
            int n = (int) Math.min(load(f), s[3]);
            if (n < FEW) return false;
            if (s[1] >= FEW) { int got = f.drawFrom(heart, MEAT, (int) Math.min(n, s[1]), radius); meat += got; s[1] -= got; s[3] -= got; }
            else if (s[2] >= FEW) { int got = f.drawFrom(heart, POTATOES, (int) Math.min(n, s[2]), radius); potatoes += got; s[2] -= got; s[3] -= got; }
        }
        boolean roast = meat >= potatoes;
        int have = roast ? meat : potatoes;
        if (have <= 0) return false;
        int fires = firesFor(f);
        if (fires < have) { fuel(level, f, heart, radius, have - fires); fires = firesFor(f); }
        int n = Math.min(Math.min(load(f), have), fires);
        if (n <= 0) return false;
        f.enqueue(Job.smelt(roast ? "food" : "potato", n));
        f.brain((roast ? "roasting " : "baking ") + n + (roast ? " of the catch" : " potatoes") + " for the town");
        return true;
    }

    /** Rations for somebody out of the stores into this hand's pack: cooked food first, then whatever there is. */
    public static int rations(AssistantEntity hand, BlockPos heart, Predicate<ItemStack> what, int n, int radius) {
        int got = hand.drawFrom(heart, HOT.and(what), n, radius);
        return got >= n ? got : got + hand.drawFrom(heart, what, n - got, radius);
    }
}
