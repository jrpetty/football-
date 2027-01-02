package com.jrpetty.mcassistant.entity;

import net.minecraft.server.level.ServerLevel;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * Coal, or charcoal, in the stores most days.
 *
 * <p>The hundred days' village went thirty-five days in the Wood Age with no coal in its stores on all
 * but a handful of mornings, and on into the Stone Age with none: the miners' coal went on their own
 * torches and the watch's, sixteen at a time whenever any coal was about; the smelter kept thirty-two in
 * its pack for its furnaces; and charcoal was only ever made once the age itself asked for coal, though
 * the stores held two hundred and more logs. A player with no coal does not go without: they burn logs
 * into charcoal. So now:
 * <ul>
 * <li>A village keeps a floor of coal in its stores whatever its age ({@link #floor}: sixteen, one a head
 *     beyond that, at most forty-eight). Under it (VillageFolkEntity.coalLow) the smelter burns logs the
 *     builders can spare into charcoal for the stores first thing, ore or no ore, as it does when the
 *     age asks for coal; it fires its furnaces on wood first (SmeltGoal), banks the charcoal it makes
 *     rather than keeping it as fuel; the couriers take it wood and not the last coal; and the stores'
 *     torches are made of charcoal only (Links.torches).</li>
 * <li>Not in the Wood Age while the age still wants timber: the houses come first.</li>
 * <li>Torches are made out of coal in hand, as many as it makes and no more, and not out of the
 *     village's coal while it is short or under the floor: a miner may light its shaft with what it dug
 *     itself, but the watch waits (AssistantEntity.torchLumps).</li>
 * </ul>
 * A smelter's own coal (given it, or drawn while the stores had plenty) is still its fuel: the floor is
 * about what the stores hold, not about taking the fire out of a smelter's hands.
 *
 * <p>[wf] And while the age is short of coal, two miners in three take their mines up to the coal seam
 * ({@link #coalSeamFor}, VillageFolkEntity.seekTheSeam) instead of down at the iron, and stay there till
 * the stores hold half as much again as the age asks ({@link #coalSeamWanted}).
 */
public final class Fuel {

    private Fuel() {}

    /** The coal (or charcoal) a village keeps in its stores whatever its age: torches for the mines and the watch,
     *  and fuel for the smelter's work. */
    public static int floor(int folk) {
        return Math.max(16, Math.min(48, folk));
    }

    /** Coal and charcoal in the village's stores. */
    public static int inStores(ServerLevel level, UUID village) {
        Villages.Village v = Villages.get(village);
        if (v == null) return 0;
        return Villages.stock(level, v.centre(), Villages.Task.COAL, Villages.storesRadius(village));
    }

    /** Are the stores under the floor? */
    public static boolean low(ServerLevel level, @Nullable UUID village) {
        if (village == null || Villages.get(village) == null) return false;
        return inStores(level, village) < floor(Villages.headcount(village)) * SeasonalTrade.fuelFactor(village);   // [wpb] more laid in for the winter
    }

    /** Does the village's age ask for more coal than it has? */
    static boolean ageWants(ServerLevel level, UUID village, Villages.Task task) {
        for (Villages.Need n : Villages.needs(level, village)) if (n.task() == task) return true;
        return false;
    }

    /**
     * Is charcoal wanted? When the age asks for coal (as it always was), or the stores are under the floor;
     * but in the Wood Age not while the age still wants timber, for the houses come first. (What logs it
     * may burn is the smelter's own rule: only what the builders can spare.)
     */
    public static boolean charcoalWanted(ServerLevel level, @Nullable UUID village) {
        if (village == null) return false;
        if (ageWants(level, village, Villages.Task.COAL)) return true;
        if (!low(level, village)) return false;
        return Villages.ageOf(village) != Villages.Age.WOOD || !ageWants(level, village, Villages.Task.LOGS);
    }

    /** [burn464] The logs never touched for it, and the most of a day's share: a log for every three of the town, between these. */
    static final int BURN_KEEP = 128, BURN_LEAST = 16, BURN_MOST = 128;
    /** [light470] The logs a day for the lights alone, and the torches in the stores that will do. */
    static final int LIGHTS_LOGS = 16, LIGHTS_TORCHES = 16;
    /** {day, logs burnt of the builders' that day} by town. */
    private static final java.util.Map<UUID, long[]> BURNT = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * [burn464] The logs out of the builders' own stock the furnaces may still have today for charcoal. Nothing while the builders have timber to
     * spare (then it comes out of that), or the stores have their floor of coal; else, with iron lying raw for want of a fire, a small share a day.
     * (Fernshaw, three hundred and twenty-six folk: its coal levels dug to the edge of their ground, not a lump in the stores, two hundred iron a day
     * out of the mine and thirty-nine of it smelted. Charcoal came only of logs past half the timber its houses wanted, and it never had as many.)
     *
     * <p>[light470] And with no iron waiting, a few a day for the lights, while the stores are out of torches. (Ashacre, three hundred and nine folk: two
     * coal and two and a half thousand logs, two hundred lamps and windows dark for want of a torch, and a hand sent every morning to light a street with nothing.)
     */
    static int burnersShare(ServerLevel level, @Nullable UUID village) {
        if (village == null || Villages.ageOf(village) == Villages.Age.WOOD || !low(level, village)) return 0;
        int folk = Villages.headcount(village);
        long day = level.getDayTime() / 24000L;
        long[] b = BURNT.get(village);
        int left = Math.max(BURN_LEAST, Math.min(BURN_MOST, folk / 3)) - (b == null || b[0] != day ? 0 : (int) b[1]);
        if (left <= 0) return 0;
        left = Math.min(left, Market.stock(level, village, SmelterFuel.LOGS) - BURN_KEEP);
        if (left <= 0) return 0;
        int dark = Restore.darkPlaces(village);                                       // [light473] and the more of both, the more lamp places stand dark
        int lights = Market.stock(level, village, s -> s.is(net.minecraft.world.item.Items.TORCH)) >= LIGHTS_TORCHES + Math.min(64, dark) ? 0
            : Math.max(0, Math.min(left, LIGHTS_LOGS + Math.min(48, dark / 4) - (b == null || b[0] != day ? 0 : (int) b[1])));
        if (Market.stock(level, village, s -> s.is(net.minecraft.world.item.Items.IRON_INGOT)) >= com.jrpetty.mcassistant.village.VillageMath.ironWanted(folk)) return lights;
        int raw = Market.stock(level, village, SmelterFuel.IRON_ORE);
        if (raw < 8) for (AssistantEntity a : Villages.folkOf(village)) {
            if (a instanceof VillageFolkEntity f && f.stationTask() == AssistantEntity.StationTask.SMELT) raw += f.countCarried(SmelterFuel.IRON_ORE);
        }
        return raw >= 8 ? left : lights;
    }

    /** [burn464] So many of the builders' logs gone to the charcoal burners today. */
    static void burnt(ServerLevel level, UUID village, int logs) {
        long day = level.getDayTime() / 24000L;
        BURNT.merge(village, new long[]{ day, logs }, (a, b) -> a[0] == day ? new long[]{ day, a[1] + b[1] } : b);
    }

    /** [burn464] Tests: what is left of the day's share. */
    public static int burnersShareForTests(ServerLevel level, UUID village) { return burnersShare(level, village); }

    /** [fuel450] Logs the town must have over and above for its homes' charcoal to be burnt of them; and the most charcoal laid in for them. */
    static final int HEARTH_LOGS = 512, HEARTH_MOST = 256;

    /**
     * [fuel450] Charcoal for the homes' stoves: in the cold months, the town rich in timber and not a piece of charcoal a head in its stores.
     * (Ten thousand logs in Willowplain's, its smelters with nothing on, and fifty-seven charcoal between a hundred and twenty-nine cold stoves.)
     */
    public static boolean hearthsWant(ServerLevel level, @Nullable UUID village) {
        if (village == null || Villages.ageOf(village) == Villages.Age.WOOD) return false;
        Seasons.Season s = Housekeeping.season(village, level.getDayTime() / 24000L);
        if (s != Seasons.Season.WINTER && s != Seasons.Season.AUTUMN) return false;
        int people = Villages.headcount(village);
        return Market.stock(level, village, x -> x.is(net.minecraft.world.item.Items.CHARCOAL)) < Math.min(HEARTH_MOST, people)
            && Market.stock(level, village, x -> x.is(net.minecraft.tags.ItemTags.LOGS)) > HEARTH_LOGS + 2 * people;
    }

    // ------------------------------------------------------------------ [growth24] the smelters' coal

    /** Over the floor, this much more coal is kept back for the smelters (two of their draws) from every other use. */
    public static final int SMELT_SPARE = 16;

    /**
     * [growth24] Is the stores' coal kept back for the smelters now (from the Stone Age): under the floor and two smelters' draws more? A
     * smelter draws coal only while the stores are over the floor (VillageFolkEntity.coalLow); the town's other uses (a
     * street light's torch, a campfire, the fish smoked, the lighthouse lit, a festival's bonfire) drew it from nothing
     * upward, one at a time, and an Iron Age town of sixty-five held 0 to 4 coal from one week to the next with three
     * smelters and its iron raw. Those uses now wait (or burn wood) while the stores are this low.
     */
    public static boolean keptForSmelting(ServerLevel level, @Nullable UUID village) {
        if (village == null || Villages.get(village) == null) return false;
        if (Villages.ageOf(village) == Villages.Age.WOOD) return false;     // the ore is smelted from the Stone Age on
        return inStores(level, village) < floor(Villages.headcount(village)) + SMELT_SPARE;
    }

    /** [growth24] Tests: so much coal (or charcoal) taken out of the stores for the town's works (TownWork.take). */
    public static boolean takeCoalForTests(ServerLevel level, UUID village, int n) {
        Villages.Village v = Villages.get(village);
        return v != null && TownWork.take(level, v, s -> s.is(net.minecraft.world.item.Items.COAL) || s.is(net.minecraft.world.item.Items.CHARCOAL), n);
    }

    /** Does this draw on the stores take coal or charcoal? */
    public static boolean drawsCoal(java.util.function.Predicate<net.minecraft.world.item.ItemStack> what) {
        return what.test(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.COAL))
            || what.test(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.CHARCOAL));
    }

    // ------------------------------------------------------------------ [wf] the coal seam

    /**
     * Where coal lies thickest in the ground this game makes, below the mountains' own band: ninety-six.
     * It thins to nothing at the bottom of the band, at nought, and the iron seam the mines are taken
     * down to is at sixteen, where there is a sixth as much. A mountain town of seventy-seven with twenty
     * miners sat in the Stone Age for want of coal, its stores swinging between thirty-two and ninety-four
     * from one morning to the next against the forty-eight the age asked for, every one of its mines
     * down at the iron.
     */
    public static final int COAL_SEAM_Y = 96;
    /** Above this the mountains' own coal begins, as thick all the way up: a mine high in a mountain digs there. */
    static final int UPPER_COAL_Y = 136;
    /** Rock left over a coal gallery: the seam is dug under the ground, not along the top of it. */
    static final int COAL_COVER = 12;

    /**
     * The depth a mine on ground this high goes to for its coal: ninety-six, or twelve under the ground
     * if that is higher up in the mountains' band, or shallower; or -1 where that would be little better
     * than the iron seam itself ({@code ironSeam}), on low ground.
     */
    public static int coalSeamFor(int groundY, int ironSeam) {
        int under = groundY - COAL_COVER;
        int y = under >= UPPER_COAL_Y ? under : Math.min(COAL_SEAM_Y, under);
        return y >= ironSeam + 8 ? y : -1;
    }

    /**
     * Is a mine wanted at the coal seam? While the age asks for coal (the town is short of it for its
     * next age), yes. And a mine already there stays till the stores hold half as much again as the age
     * asks, or the age has moved on: the stores swung across the age's mark from day to day, and a mine
     * sent up and down its staircase with every swing would dig nothing but stairs.
     */
    public static boolean coalSeamWanted(ServerLevel level, UUID village, boolean there) {
        if (ageWants(level, village, Villages.Task.COAL)) return true;
        if (!there || Villages.ageOf(village) != Villages.Age.STONE) return false;
        int folk = Math.min(Villages.headcount(village), Villages.AGE_FOLK);
        return inStores(level, village) < com.jrpetty.mcassistant.village.VillageMath.coalWanted(folk) * 3 / 2;
    }
}
