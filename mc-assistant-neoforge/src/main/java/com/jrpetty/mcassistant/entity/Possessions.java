package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.McAssistantMod;
import com.jrpetty.mcassistant.entity.AssistantEntity.StationTask;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.Nameable;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BlockEntity;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * [homes4] What a folk keeps at home and what it carries about, as a person does: most of its things at home, on its
 * person what the day asks of it.
 *
 * <p>A folk's pack held everything it had ever been handed: the town's working kit and rations (kept back from every
 * stash: AssistantEntity.depositReserve, eight of every kind of food, the settler's pick, axe and sword whatever its
 * trade, a bench) and its own things (bought, given, made), which went home only on a two-minute evening errand to the
 * house's planned chest (Homes.moving), so seldom that the profile's Owns tab read like a pedlar's tray. Now:
 * <ul>
 * <li><b>The morning</b> (HomeLife, at home after breakfast): out of its boxes the tool of its trade (HomeStores.toolsOut)
 *     and a bite for midday out of the larder if it carries no food; whatever of its own it brought home in the night and
 *     the day does not ask for goes in where it belongs.</li>
 * <li><b>The evening</b>: the day's tool and leftovers back in their boxes (the watch keeps its arms: it works the night);
 *     food to the larder, clothes to the wardrobe, a child's toys to the toy box, the rest (keepsakes, valuables, spare
 *     tools) to the household chest (HomeStores.putAway). A well-off owner puts its loose coin by in the chest, and takes
 *     it out again when its purse runs low; a widow sits a while with the late one's things.</li>
 * <li><b>A pack as a player's</b> [pack36]: 36 slots (27 and a hotbar) and its armour and both hands, no cap on kinds. Of
 *     the town's it keeps back what it always did (reserve), but a day's rations for one that eats at home; of its own,
 *     the house is for what the day does not ask for (toStow), and a pack nearly full ({@link #ROOM} free slots or
 *     fewer) with such things in it walks it home to put them away (Homes.moving, overCap).</li>
 * <li><b>Camp days</b>: a folk with no house yet keeps its things in the camp chest, one of the founding's own chests by
 *     the heart (a bedding chest emptied as the beds were laid), taken out of the stores' reach by its name while the
 *     camp has folk in it and given back to the stores when the last of them is housed. With no such chest, it carries
 *     them. Nothing here makes a chest: a house with none carries on carrying, and wants one (Needs).</li>
 * <li><b>What it owns</b>: at home and carried, worth counted once each (Wealth), each thing its owner's (a spouse's
 *     things are the spouse's). On a death its things at home pass to the partner, else a grown child (passOn); a
 *     burglar goes for a house as it looks from the street
 *     and rummages its boxes as they come to hand (looks, rummage: Mischief, Misdeeds).</li>
 * </ul>
 */
public final class Possessions {

    private Possessions() {}

    /** [pack36] Free slots at or under which a pack counts as full, and it walks home to put its own things away. */
    public static final int ROOM = 3;
    /** The name a camp chest bears while it keeps the camp's own things. */
    public static final String CAMP = "Camp Chest";
    /** How much loose coin a well-off owner keeps in its purse; the rest it puts by at home, up to {@link #PURSE_AT_HOME}. */
    static final int LOOSE = 40, PURSE_AT_HOME = 32, PURSE_LOW = 12;

    private record Kept(int tick, @Nullable Item item) {}

    private record Housed(int tick, boolean yes) {}

    private static final Map<UUID, Kept> KEPT = new ConcurrentHashMap<>();
    private static final Map<UUID, Housed> HOUSED = new ConcurrentHashMap<>();
    private static final Map<UUID, BlockPos> CAMPS = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> EVENED = new ConcurrentHashMap<>(), MORNED = new ConcurrentHashMap<>();

    public static void resetForTests() {
        KEPT.clear();
        HOUSED.clear();
        CAMPS.clear();
        EVENED.clear();
        MORNED.clear();
    }

    // ------------------------------------------------------------------ what it carries

    /** Does it have a home of its own (it eats and keeps its things there)? Looked up once a tick at most. */
    static boolean housed(VillageFolkEntity f) {
        Housed h = HOUSED.get(f.getUUID());
        if (h != null && h.tick() == f.tickCount) return h.yes();
        UUID village = f.ownerId();
        boolean yes = village != null && Homes.homeOf(village, f.getUUID()) != null;
        HOUSED.put(f.getUUID(), new Housed(f.tickCount, yes));
        return yes;
    }

    static boolean food(ItemStack s) {
        return s.get(DataComponents.FOOD) != null;
    }

    /** A farmer's carrots and potatoes are its seed, not its dinner. */
    private static boolean seed(VillageFolkEntity f, ItemStack s) {
        return f.stationTask() == StationTask.FARM && (s.is(Items.CARROT) || s.is(Items.POTATO));
    }

    /** The watch's arms, kept for the night's duty. */
    private static boolean arms(VillageFolkEntity f, ItemStack s) {
        return f.stationTask() == StationTask.GUARD && (s.is(Items.BOW) || s.is(Items.CROSSBOW) || s.is(Items.SHIELD) || s.is(Items.ARROW));
    }

    /**
     * What of the town's a folk keeps back from a stash (VillageFolkEntity.depositReserve): as it was, but for one that eats
     * at home a day's rations, of one kind of food (the kind it has most of on it; asked of a kind it has none of, a day's
     * only if it carries no food). Its own, a builder's makings and its trade's tool are as they were. [pack36] No cap on
     * kinds: a pack as a player's, so the 36 slots are the limit.
     */
    static int reserve(VillageFolkEntity f, ItemStack s, int r) {
        if (r <= 0 || s.isEmpty() || f.isBaby() || Homes.isKeepsake(s) || f.buildCargo(s) || f.isTradeTool(s)) return r;
        if (!food(s) || seed(f, s) || f.rationEater() || !housed(f)) return r;
        Item main = mainFood(f);
        return main == null || main == s.getItem() ? Math.min(r, PackedLunch.DAY) : 0;
    }

    /** The town's food it carries most of (not seed, not its own): its day's rations, for one that eats at home. Once a tick. */
    @Nullable
    static Item mainFood(VillageFolkEntity f) {
        Kept k = KEPT.get(f.getUUID());
        if (k != null && k.tick() == f.tickCount) return k.item();
        Map<Item, Integer> n = new LinkedHashMap<>();
        for (ItemStack s : f.getInventoryItems()) {
            if (s.isEmpty() || !food(s) || seed(f, s) || Homes.isKeepsake(s) || Homes.ownedBy(s, f)) continue;
            n.merge(s.getItem(), s.getCount(), Integer::sum);
        }
        Item best = null;
        for (Map.Entry<Item, Integer> e : n.entrySet()) if (best == null || e.getValue() > n.get(best)) best = e.getKey();
        KEPT.put(f.getUUID(), new Kept(f.tickCount, best));
        return best;
    }

    /** How many slots of its pack hold something. */
    public static int used(VillageFolkEntity f) {
        int n = 0;
        for (ItemStack s : f.getInventoryItems()) if (!s.isEmpty()) n++;
        return n;
    }

    /** [pack36] A pack nearly full ({@link #ROOM} slots or fewer free) with things of its own in it that could be at home? */
    static boolean overCap(VillageFolkEntity f) {
        if (f.getInventoryItems().size() - used(f) > ROOM) return false;
        for (ItemStack s : f.getInventoryItems()) if (!s.isEmpty() && Homes.ownedBy(s, f) && !Keepsakes.isCarried(s)) return true;
        return false;
    }

    // ------------------------------------------------------------------ what stays on it, and what goes home

    /**
     * The slots of its pack that hold its own things the day does not ask for, to go home now: everything of its own but
     * what it always carries (its keepsake, stick, spectacles), a frame for a gift it means to hang, a stolen thing (the
     * thief's business: Mischief.stash), and, by day, one of its trade's tool, its own working stock and food enough with
     * the town's rations for a meal or two. At night the tool goes home too, unless it keeps the watch.
     */
    static List<Integer> toStow(VillageFolkEntity f, boolean evening) {
        List<Integer> out = new ArrayList<>();
        var pack = f.getInventoryItems();
        int foodLeft = 2;
        for (ItemStack s : pack) if (!s.isEmpty() && food(s) && !seed(f, s) && !Homes.isKeepsake(s)) foodLeft -= s.getCount();
        boolean tool = false;
        // [econ7] No house yet: its own food stays on it. The camp chest is nobody's larder (Meals draws on a pack, a
        // house's larder and the stores, never the camp's), and a founding party put its loaves in it on its first
        // morning and went hungry at supper beside them (GrowthBoostGameTests gb01).
        UUID town = f.ownerId();
        boolean camping = town == null || Homes.homeOf(town, f.getUUID()) == null;
        for (int i = 0; i < pack.size(); i++) {
            ItemStack s = pack.get(i);
            if (s.isEmpty() || !Homes.ownedBy(s, f) || Keepsakes.isCarried(s) || s.is(Items.ITEM_FRAME) || Crime.stolenCase(s) > 0) continue;
            if (camping && food(s)) continue;
            boolean watch = f.stationTask() == StationTask.GUARD;
            if (f.isTradeTool(s) && !tool && (!evening || watch)) { tool = true; continue; }
            if (arms(f, s) && (!evening || watch)) continue;
            if (!evening && Trades.keeps(f.stationTask(), s) > 0) continue;
            if (!evening && food(s) && foodLeft > 0) { foodLeft -= s.getCount(); continue; }
            out.add(i);
        }
        return out;
    }

    /**
     * At home, morning or evening (HomeLife): its own things the day does not ask for out of its pack and into its boxes
     * (HomeStores.putAway: the larder, the wardrobe, the toy box, the household chest). What will not go in (no box, or
     * all full) it keeps carrying. Returns how many things went in.
     */
    static int settle(ServerLevel level, UUID village, Homes.Home h, VillageFolkEntity f, boolean evening) {
        if (HomeStores.of(level, village, h).isEmpty()) return 0;
        var pack = f.getInventoryItems();
        int n = 0;
        Map<String, Integer> where = new LinkedHashMap<>();
        for (int i : toStow(f, evening)) {
            ItemStack s = pack.get(i);
            HomeStores.Kind k = HomeStores.kindFor(s, f.isBaby());
            ItemStack left = HomeStores.putAway(level, village, h, s.copy(), f.isBaby());
            int moved = s.getCount() - left.getCount();
            if (moved <= 0) continue;
            pack.set(i, left);
            n += moved;
            where.merge(HomeStores.box(level, village, h, k) != null ? k.label.toLowerCase(Locale.ROOT) : "chest", moved, Integer::sum);
        }
        if (n > 0) {
            List<String> parts = new ArrayList<>();
            for (Map.Entry<String, Integer> e : where.entrySet()) parts.add(e.getValue() + " in the " + e.getKey());
            f.brain((evening ? "put the day's things away at home: " : "left its things at home for the day: ") + String.join(", ", parts));
        }
        return n;
    }

    /** The evening at home (HomeLife, once a day each): the day's things put away, coin put by, the late one remembered. */
    static void evening(ServerLevel level, Villages.Village v, Homes.Home h, VillageFolkEntity f, long day) {
        if (f.isSleeping() || EVENED.getOrDefault(f.getUUID(), -1L) == day) return;
        if (f.blockPosition().distSqr(h.anchor) > 16 * 16) return;
        EVENED.put(f.getUUID(), day);
        settle(level, v.id(), h, f, true);
        if (!f.isBaby()) {
            purseHome(level, v.id(), h, f);
            grieve(level, v.id(), h, f, day);
        }
    }

    /** The morning at home (after Housekeeping.morning): its kit out, the rest left at home, a bite for midday. */
    static void morning(ServerLevel level, Villages.Village v, Homes.Home h, VillageFolkEntity f, long day) {
        if (f.isSleeping() || MORNED.getOrDefault(f.getUUID(), -1L) == day) return;
        if (f.blockPosition().distSqr(h.anchor) > 16 * 16) return;
        MORNED.put(f.getUUID(), day);
        UUID id = v.id();
        if (!f.isBaby()) HomeStores.toolsOut(level, f);
        settle(level, id, h, f, false);
        if (f.isBaby()) return;
        purseBack(level, id, h, f);
        // A bite for midday out of the larder, when it carries nothing to eat (the town's rations or its own).
        if (f.countCarried(Meals.FOOD) == 0 && HomeStores.takeFood(level, id, h, f, Meals.FOOD)) f.brain("took a bite for midday out of the larder");
    }

    // ------------------------------------------------------------------ coin put by at home

    private static boolean coin(ItemStack s) {
        return s.is(McAssistantMod.VILLAGE_COIN.get());
    }

    /** How much of its own coin it has put by at home. */
    static int coinAtHome(ServerLevel level, UUID village, Homes.Home h, VillageFolkEntity f) {
        return HomeStores.count(level, village, h, s -> coin(s) && Homes.ownedBy(s, f));
    }

    /**
     * A well-off owner (its house its own: nothing to save toward) puts what it has over {@link #LOOSE} loose coin by in
     * the household chest, real coin out of its purse, {@link #PURSE_AT_HOME} at most. Returns how many.
     */
    static int purseHome(ServerLevel level, UUID village, Homes.Home h, VillageFolkEntity f) {
        if (h.tenure != Homes.Tenure.OWNED || Wealth.tier(f).ordinal() < Wealth.Tier.WELL_OFF.ordinal()) return 0;
        Container chest = HomeStores.box(level, village, h, HomeStores.Kind.CHEST);
        int n = Math.min(f.purse() - LOOSE, PURSE_AT_HOME - coinAtHome(level, village, h, f));
        if (chest == null || n <= 0 || !f.spend(n)) return 0;
        ItemStack coins = Mint.make(Mint.Reason.COIN, new ItemStack(McAssistantMod.VILLAGE_COIN.get(), n), "Possessions.purseHome");
        Homes.keepsake(coins, f, Homes.Source.SAVED);
        ItemStack left = Homes.insertInto(chest, coins);
        chest.setChanged();
        if (!left.isEmpty()) { f.earn(left.getCount()); n -= left.getCount(); }
        CoinCensus.flow(village, CoinCensus.Flow.BY_HAND, n);        // [census100] out of its purse, into the chest
        if (n > 0) f.brain("put " + n + Homes.coins(n) + " by in the chest at home");
        return n;
    }

    /** Its purse run low: coin it put by at home back out of the chest (the morning). Returns how many. */
    static int purseBack(ServerLevel level, UUID village, Homes.Home h, VillageFolkEntity f) {
        if (f.purse() >= PURSE_LOW) return 0;
        int want = LOOSE / 2 - f.purse(), got = 0;
        for (HomeStores.Box b : HomeStores.of(level, village, h)) {
            if (!(level.getBlockEntity(b.pos()) instanceof Container c)) continue;
            for (int i = 0; i < c.getContainerSize() && got < want; i++) {
                ItemStack s = c.getItem(i);
                if (s.isEmpty() || !coin(s) || !Homes.ownedBy(s, f)) continue;
                int k = Math.min(s.getCount(), want - got);
                s.shrink(k);
                if (s.isEmpty()) c.setItem(i, ItemStack.EMPTY);
                c.setChanged();
                got += k;
            }
        }
        if (got > 0) {
            f.earn(got);
            CoinCensus.flow(village, CoinCensus.Flow.BACK_IN, got);  // [census100]
            f.brain("took " + got + Homes.coins(got) + " out of what it had put by at home");
        }
        return got;
    }

    // ------------------------------------------------------------------ the late one's things

    /** Who a passed-on thing came from (Homes.inherit). */
    static final String FROM = "mca_from";

    /**
     * Of an evening now and then, a folk whose partner is dead and who has the late one's things at home sits a while
     * with one: it says so, and remembers it.
     */
    static boolean grieve(ServerLevel level, UUID village, Homes.Home h, VillageFolkEntity f, long day) {
        String late = f.life().partnerName();
        UUID partner = f.life().partner();
        if (late == null || late.isEmpty() || partner != null && level.getEntity(partner) instanceof VillageFolkEntity p && p.isAlive()) return false;
        if (f.getRandom().nextInt(5) != 0) return false;
        ItemStack theirs = ItemStack.EMPTY;
        for (Belongings.Thing t : Belongings.ofHome(level, village, h).things()) {
            if (Homes.ownedBy(t.stack(), f) && late.equals(from(t.stack()))) { theirs = t.stack(); break; }
        }
        if (theirs.isEmpty()) return false;
        String what = Goods.name(theirs).toLowerCase(Locale.ROOT);
        FolkTalk.speak(f, FolkTalk.pick(f.getRandom(), late + "'s " + what + ". I can't bring myself to part with it.",
            "I sat with " + late + "'s " + what + " a while. Silly, really.", "This was " + late + "'s. Still is, to me."));
        f.persona().remember(day, "sat a while with " + late + "'s " + what, 3);
        f.brain("sat a while with " + late + "'s " + what);
        return true;
    }

    /**
     * A friend come to visit (FriendVisits.welcome): the host, at home, brings out a keepsake of its own from its boxes to
     * show it (a present, or something passed on to it), and puts it back. What it says, or null if it has none to show.
     */
    @Nullable
    static String showOff(ServerLevel level, VillageFolkEntity host, VillageFolkEntity guest) {
        UUID village = host.ownerId();
        Homes.Home h = village == null ? null : Homes.homeOf(village, host.getUUID());
        if (h == null || host.blockPosition().distSqr(h.anchor) > 16 * 16) return null;
        Belongings.Thing best = null;
        double most = 0;
        for (Belongings.Thing t : atHome(level, host)) {
            Homes.Source src = Homes.sourceOf(t.stack());
            if (src != Homes.Source.GIFT && src != Homes.Source.INHERITED || food(t.stack()) || coin(t.stack())) continue;
            double w = Wealth.value(t.stack().copyWithCount(1)) + (src == Homes.Source.INHERITED ? 5 : 0);
            if (w > most) { most = w; best = t; }
        }
        if (best == null) return null;
        String what = Goods.name(best.stack()).toLowerCase(Locale.ROOT), was = from(best.stack());
        String line = !was.isEmpty() ? "Come and see — this was " + was + "'s. I keep it in the " + best.where().toLowerCase(Locale.ROOT) + "."
            : FolkTalk.pick(host.getRandom(), "Let me show you the " + what + " I was given. Isn't it something?",
                "I keep the " + what + " in the " + best.where().toLowerCase(Locale.ROOT) + ". A present. Have a look.");
        host.sayLater(line, 120);
        host.brain("showed " + guest.displayNameCap() + " its " + what + ", and put it back in the " + best.where().toLowerCase(Locale.ROOT));
        return line;
    }

    /** Whose a passed-on thing was, or "". */
    static String from(ItemStack s) {
        CustomData d = s.get(DataComponents.CUSTOM_DATA);
        return d == null ? "" : d.copyTag().getString(FROM);
    }

    /**
     * A death (Lineage.died): its things at home pass to its partner if living, else to a grown child of the household, as
     * passed on (Homes.inherit, and from whom). Returns how many things passed on.
     */
    static int passOn(ServerLevel level, VillageFolkEntity dead) {
        UUID village = dead.ownerId();
        Homes.Home h = village == null ? null : Homes.homeOf(village, dead.getUUID());
        if (h == null || !Arrived.at(level, h.anchor)) return 0;
        VillageFolkEntity heir = null;
        UUID partner = dead.life().partner();
        if (partner != null && level.getEntity(partner) instanceof VillageFolkEntity p && p.isAlive() && p != dead && h.members.contains(partner)) heir = p;
        if (heir == null) {
            for (VillageFolkEntity c : Homes.loadedMembers(village, h)) {
                if (c == dead || c.isBaby() || !c.isAlive()) continue;
                if (c.parentIds().contains(dead.getUUID()) || c.life().parents().contains(dead.displayNameCap())) { heir = c; break; }
            }
        }
        if (heir == null) return 0;
        int n = 0;
        for (HomeStores.Box b : HomeStores.of(level, village, h)) {
            if (!(level.getBlockEntity(b.pos()) instanceof Container c)) continue;
            boolean changed = false;
            for (int i = 0; i < c.getContainerSize(); i++) {
                ItemStack s = c.getItem(i);
                if (s.isEmpty() || !Homes.ownedBy(s, dead)) continue;
                Homes.inherit(s, heir, dead.displayNameCap());
                n += s.getCount();
                changed = true;
            }
            if (changed) c.setChanged();
        }
        if (n > 0) {
            long day = level.getDayTime() / 24000L;
            heir.lines().inherited.add(dead.displayNameCap() + "'s things at home (day " + (day + 1) + ")");
            heir.persona().remember(day, dead.displayNameCap() + "'s things came to me", 6);
            heir.brain(dead.displayNameCap() + "'s things at home are mine now: " + n + " in all");
        }
        return n;
    }

    // ------------------------------------------------------------------ what it has at home

    /** Its own things in its home's boxes (a spouse's are the spouse's), as the profile reads them. */
    public static List<Belongings.Thing> atHome(ServerLevel level, VillageFolkEntity f) {
        List<Belongings.Thing> out = new ArrayList<>();
        UUID village = f.ownerId();
        Homes.Home h = village == null ? null : Homes.homeOf(village, f.getUUID());
        if (h == null) {
            BlockPos camp = village == null ? null : CAMPS.get(village);
            if (camp != null && Arrived.at(level, camp) && level.getBlockEntity(camp) instanceof Container c && named(level, camp, CAMP)) {
                for (int i = 0; i < c.getContainerSize(); i++) {
                    ItemStack s = c.getItem(i);
                    if (!s.isEmpty() && Homes.ownedBy(s, f)) out.add(new Belongings.Thing(s.copy(), Goods.of(s), CAMP, f.displayNameCap()));
                }
            }
            return out;
        }
        for (Belongings.Thing t : Belongings.ofHome(level, village, h).things()) if (Homes.ownedBy(t.stack(), f)) out.add(t);
        return out;
    }

    /** What its own things at home are worth (coin at its face): the other half of its belongings (Wealth). */
    public static int homeWorth(VillageFolkEntity f) {
        if (!(f.level() instanceof ServerLevel level) || f.isBaby()) return 0;
        double sum = 0;
        for (Belongings.Thing t : atHome(level, f)) sum += coin(t.stack()) ? t.stack().getCount() : Wealth.value(t.stack());
        return (int) Math.round(sum);
    }

    // ------------------------------------------------------------------ camp days

    private static boolean named(ServerLevel level, BlockPos p, String name) {
        return level.getBlockEntity(p) instanceof Nameable n && n.getCustomName() != null && n.getCustomName().getString().equals(name);
    }

    /**
     * The camp chest, if the town has one: the founding's own chest by the heart named for the camp; or, when {@code take},
     * one of the founding stores' chests round the first (not the first itself), empty (its bedding laid), taken for the
     * camp while the stores keep another. Null if there is none: nothing is ever made for it.
     */
    @Nullable
    static BlockPos campChest(ServerLevel level, Villages.Village v, boolean take) {
        UUID id = v.id();
        BlockPos known = CAMPS.get(id);
        if (known != null && Arrived.at(level, known) && level.getBlockState(known).getBlock() instanceof ChestBlock && named(level, known, CAMP)) return known;
        CAMPS.remove(id);
        BlockPos heart = v.centre();
        if (!Arrived.at(level, heart)) return null;
        BlockPos spare = null;
        int r = FoundingCamp.STORES;
        for (BlockPos p : BlockPos.betweenClosed(heart.offset(-r, -FoundingCamp.RISE, -r), heart.offset(r, FoundingCamp.RISE, r))) {
            if (!(level.getBlockState(p).getBlock() instanceof ChestBlock)) continue;
            if (named(level, p, CAMP)) { CAMPS.put(id, p.immutable()); return p.immutable(); }
            if (spare != null || p.getX() == heart.getX() && p.getZ() == heart.getZ()) continue;
            BlockEntity be = level.getBlockEntity(p);
            if (be instanceof Container c && ZoneChests.isVillageStore(be) && c.isEmpty() && TownBlocks.buildingAt(level, v, p) == null) spare = p.immutable();
        }
        if (!take || spare == null || Villages.storeChests(level, id).size() < 2) return null;
        HomeStores.rename(level.getBlockEntity(spare), CAMP);
        Villages.forgetStores(id);
        CAMPS.put(id, spare);
        Villages.tell(id, level.getDayTime() / 24000L, "the camp keeps its folk's own things in the empty bedding chest by the heart till they have houses");
        return spare;
    }

    /** The camp chest, if it holds anything of this folk's (Homes.moveIn: brought over to its first house). */
    @Nullable
    static BlockPos campChestFor(ServerLevel level, Villages.Village v, VillageFolkEntity f) {
        BlockPos p = campChest(level, v, false);
        if (p == null || !(level.getBlockEntity(p) instanceof Container c)) return null;
        for (int i = 0; i < c.getContainerSize(); i++) if (Homes.ownedBy(c.getItem(i), f)) return p;
        return null;
    }

    /**
     * The camp's evening and morning (HomeLife): each grown folk with no house, at the camp, puts its own things the day
     * does not ask for in the camp chest; once nobody is left in camp and the chest is empty it goes back to the stores.
     */
    static void camp(ServerLevel level, Villages.Village v, boolean evening) {
        UUID id = v.id();
        List<VillageFolkEntity> camping = new ArrayList<>();
        for (AssistantEntity a : Villages.folkOf(id)) {
            if (a instanceof VillageFolkEntity f && f.isAlive() && !f.isShowcase() && Homes.homeOf(id, f.getUUID()) == null) camping.add(f);
        }
        BlockPos known = campChest(level, v, false);
        if (camping.isEmpty()) {
            if (known != null && level.getBlockEntity(known) instanceof Container c && c.isEmpty()) {
                ZoneChests.mark(level, known);
                Villages.forgetStores(id);
                CAMPS.remove(id);
            }
            return;
        }
        BlockPos chest = known;
        for (VillageFolkEntity f : camping) {
            if (f.isSleeping() || toStow(f, evening).isEmpty()) continue;
            if (chest == null) chest = campChest(level, v, true);
            if (chest == null) return;                                      // nowhere at the camp: it carries them
            if (f.blockPosition().distSqr(chest) > 16 * 16) continue;
            stowAt(level, f, chest, evening);
        }
    }

    /** Its own things the day does not ask for into this chest (the camp's). Returns how many. */
    static int stowAt(ServerLevel level, VillageFolkEntity f, BlockPos chest, boolean evening) {
        if (!(level.getBlockEntity(chest) instanceof Container c)) return 0;
        var pack = f.getInventoryItems();
        int n = 0;
        for (int i : toStow(f, evening)) {
            ItemStack s = pack.get(i);
            ItemStack left = Homes.insertInto(c, s.copy());
            n += s.getCount() - left.getCount();
            pack.set(i, left);
        }
        if (n > 0) {
            c.setChanged();
            f.brain("put " + n + " of its own things in the camp chest");
        }
        return n;
    }

    /** Every box a home's chest stands with (the home it is in), else that chest alone: where a household's things are. */
    static List<Container> boxesWith(ServerLevel level, UUID village, BlockPos chest) {
        List<Container> out = new ArrayList<>();
        if (level.getBlockEntity(chest) instanceof Container c) out.add(c);
        Homes.Home h = Homes.homeAt(village, chest);
        if (h == null) return out;
        for (HomeStores.Box b : HomeStores.of(level, village, h)) {
            if (!b.pos().equals(chest) && level.getBlockEntity(b.pos()) instanceof Container c) out.add(c);
        }
        return out;
    }

    // ------------------------------------------------------------------ the burglar's eye: what it sees from the street

    /** A house's boxes: its household chest, then its larder, wardrobe and toy box (HomeStores), each once. */
    static List<BlockPos> boxesOf(ServerLevel level, UUID village, Homes.Home h) {
        List<BlockPos> out = new ArrayList<>();
        BlockPos chest = Homes.chestOf(level, village, h);
        if (chest != null) out.add(chest);
        for (HomeStores.Box b : HomeStores.of(level, village, h)) if (!out.contains(b.pos())) out.add(b.pos());
        return out;
    }

    /**
     * [pack36] How worth the trouble a house looks from the street, 1 and up: its size and how well it is fitted (Decor),
     * the standing its folk carry about the town (Wealth's tier, as the neighbours reckon it), fine clothes in the
     * season's fashion, a merchant's trade. Never what is in its boxes: a burglar does not know that.
     */
    static double looks(UUID village, Homes.Home h, VillageFolkEntity o) {
        double w = 1 + (Homes.size(village, h) - 1) + Math.max(0, Decor.pricePercent(village, h.anchor) - 100) / 30.0;
        w += switch (Wealth.tier(o)) { case POOR -> 0; case GETTING_BY -> 0.5; case COMFORTABLE -> 1; case WELL_OFF -> 2; case WEALTHY -> 3; };
        if (Fashion.inFashion(o)) w += 1;
        StationTask t = o.stationTask();
        if (t == StationTask.SHOP || t == StationTask.STORE || t == StationTask.SMITH) w += 1;
        return w;
    }

    /** One of these at random, each as likely as its weight. */
    static int weighted(List<Double> weights, RandomSource r) {
        double total = 0;
        for (double w : weights) total += Math.max(0, w);
        double pick = r.nextDouble() * total;
        for (int i = 0; i < weights.size(); i++) {
            pick -= Math.max(0, weights.get(i));
            if (pick < 0) return i;
        }
        return weights.size() - 1;
    }

    /** The box it goes in by: any of the house's, as it comes to it. */
    @Nullable
    static BlockPos firstBox(ServerLevel level, UUID village, Homes.Home h, RandomSource r) {
        List<BlockPos> all = boxesOf(level, village, h);
        return all.isEmpty() ? null : all.get(r.nextInt(all.size()));
    }

    /**
     * The boxes a burglar gets through, in the order it opens them: the one it came in by first (any, if none), then the
     * rest as they come to hand; after each a one-in-three chance its time is up or it thinks it heard somebody, and it
     * goes. So the best of a house is found as often as luck finds it, not by looking.
     */
    static List<BlockPos> rummage(ServerLevel level, UUID village, Homes.Home h, @Nullable BlockPos first, RandomSource r) {
        List<BlockPos> rest = boxesOf(level, village, h);
        List<BlockPos> out = new ArrayList<>();
        if (first != null) { out.add(first); rest.remove(first); }
        java.util.Collections.shuffle(rest, new java.util.Random(r.nextLong()));
        for (BlockPos p : rest) {
            if (!out.isEmpty() && r.nextInt(3) == 0) break;
            out.add(p);
        }
        return out;
    }

    /** What a box in a house is called ("the larder"), for the news; "" if it is no household box. */
    static String boxName(ServerLevel level, UUID village, BlockPos p) {
        Homes.Home h = Homes.homeAt(village, p);
        if (h == null) return "";
        for (HomeStores.Box b : HomeStores.of(level, village, h)) if (b.pos().equals(p)) return "the " + b.kind().label.toLowerCase(Locale.ROOT);
        return "";
    }

    // ------------------------------------------------------------------ tests

    /** Tests: the morning at home now, whatever the day says. */
    public static void morningForTests(ServerLevel level, VillageFolkEntity f) {
        UUID id = f.ownerId();
        Villages.Village v = id == null ? null : Villages.get(id);
        Homes.Home h = v == null ? null : Homes.homeOf(id, f.getUUID());
        if (h == null) return;
        MORNED.remove(f.getUUID());
        Housekeeping.morning(level, v, f, level.getDayTime() / 24000L);
        morning(level, v, h, f, level.getDayTime() / 24000L);
    }

    /** Tests: the evening at home now. */
    public static void eveningForTests(ServerLevel level, VillageFolkEntity f) {
        UUID id = f.ownerId();
        Villages.Village v = id == null ? null : Villages.get(id);
        Homes.Home h = v == null ? null : Homes.homeOf(id, f.getUUID());
        if (h == null) return;
        EVENED.remove(f.getUUID());
        evening(level, v, h, f, level.getDayTime() / 24000L);
    }

    /** Tests: the camp's evening now; the camp chest after it, or null. */
    @Nullable
    public static BlockPos campForTests(ServerLevel level, UUID village) {
        Villages.Village v = Villages.get(village);
        if (v == null) return null;
        camp(level, v, true);
        return campChest(level, v, false);
    }

    /** Tests: the slots of its pack that would go home now, by day or in the evening. */
    public static List<Integer> toStowForTests(VillageFolkEntity f, boolean evening) {
        return toStow(f, evening);
    }

    /** Tests: is its pack full enough, with its own things in it, to walk home? */
    public static boolean overCapForTests(VillageFolkEntity f) {
        return overCap(f);
    }

    /** Tests: a thing marked this folk's own, come by as given. */
    public static ItemStack ownForTests(ItemStack s, VillageFolkEntity f, String how) {
        Homes.Source src = Homes.Source.GIFT;
        for (Homes.Source x : Homes.Source.values()) if (x.name().equalsIgnoreCase(how)) src = x;
        Homes.keepsake(s, f, src);
        return s;
    }

    /** Tests: its own things at home, as "Larder:bread*3". */
    public static List<String> atHomeForTests(ServerLevel level, VillageFolkEntity f) {
        Belongings.resetForTests();
        UUID id = f.ownerId();
        Homes.Home h = id == null ? null : Homes.homeOf(id, f.getUUID());
        if (h != null) HomeStores.resetFor(h);
        List<String> out = new ArrayList<>();
        for (Belongings.Thing t : atHome(level, f)) {
            out.add(t.where() + ":" + net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(t.stack().getItem()).getPath() + "*" + t.stack().getCount());
        }
        return out;
    }

    /** Tests: the boxes a burglar would open in this folk's house, in order, coming in by any. */
    public static List<BlockPos> rummageForTests(ServerLevel level, VillageFolkEntity f, RandomSource r) {
        UUID village = f.ownerId();
        Homes.Home h = village == null ? null : Homes.homeOf(village, f.getUUID());
        return h == null ? List.of() : rummage(level, village, h, firstBox(level, village, h, r), r);
    }

    /** Tests: the house a burglar would go for, with this die (Mischief.neighbour). */
    @Nullable
    public static VillageFolkEntity markForTests(ServerLevel level, VillageFolkEntity thief, RandomSource r) {
        Villages.Village v = thief.ownerId() == null ? null : Villages.get(thief.ownerId());
        return v == null ? null : Mischief.neighbour(level, v, thief, r);
    }

    /** Tests: how worth the trouble its house looks from the street. */
    public static double looksForTests(VillageFolkEntity f) {
        UUID village = f.ownerId();
        Homes.Home h = village == null ? null : Homes.homeOf(village, f.getUUID());
        return h == null ? 0 : looks(village, h, f);
    }

    /** Tests: a death's things at home passed on now; how many. */
    public static int passOnForTests(ServerLevel level, VillageFolkEntity dead) {
        Belongings.resetForTests();
        return passOn(level, dead);
    }

    /** Tests: what the host says showing a visitor its keepsake, or null. */
    @Nullable
    public static String showOffForTests(ServerLevel level, VillageFolkEntity host, VillageFolkEntity guest) {
        Belongings.resetForTests();
        return showOff(level, host, guest);
    }

    /** Tests: whose a passed-on thing was. */
    public static String fromForTests(ItemStack s) {
        return from(s);
    }

    /** Predicate helper for the tests: a thing of this folk's own. */
    public static Predicate<ItemStack> ownedBy(VillageFolkEntity f) {
        return s -> Homes.ownedBy(s, f);
    }
}
