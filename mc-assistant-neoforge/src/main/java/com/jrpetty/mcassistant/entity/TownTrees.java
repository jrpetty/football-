package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.village.Ledger;
import com.jrpetty.mcassistant.village.TownPlan;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.BlockDropsEvent;

import javax.annotation.Nullable;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [trees3] The town's own trees, and the saplings it has to plant them with.
 *
 * <p>A town starts as a survival party does: an axe each and a pack, no trees of its own. Its avenues, its square's
 * greens, its parks and its gardens get their trees one sapling at a time, set by a hand and grown by the game's own
 * ticks, and only out of saplings its own leaves let fall:
 * <ul>
 * <li><b>Gathered.</b> Every leaf broken or rotted in a town's woods (by its folk, its crews, or the game's decay after
 *     a felling: never a player's, whose drops are the player's) counts the saplings it dropped to that town
 *     ({@link #gathered}). The founders' stock and the trades' starting packs are the woods' (the stumps' replanting),
 *     not the town's show: a town on its first morning has nothing gathered, and plants no tree for looks.</li>
 * <li><b>Spent.</b> A sapling set for looks (an avenue, a green, a park, a garden) is spent off what was gathered
 *     ({@link #spare}); with none spare the spot waits, and the board's wants say so.</li>
 * <li><b>Booked.</b> Every spot the town set a tree on is in its books ({@link #booked}), and its woodcutters leave
 *     what grows there alone ({@link #ours}), as they leave anything on the square, on a green or a park's ground, on a
 *     verge of the avenues, in an orchard, within a building's ground or on a player's land. A wild tree in the town's
 *     reach is still timber.</li>
 * </ul>
 */
@EventBusSubscriber(modid = com.jrpetty.mcassistant.McAssistantMod.MODID)
public final class TownTrees {

    private TownTrees() {}

    static final String GATHERED = "trees.gathered", SPENT = "trees.spent", BOOKED = "trees.planted";
    /** The most spots kept in a town's books (the oldest go first). */
    static final int BOOK_MOST = 2048;

    private static final Map<UUID, Booked> CACHE = new ConcurrentHashMap<>();

    private record Booked(String raw, Set<Long> spots) {}

    // ------------------------------------------------------------------ gathered and spent

    static int num(UUID town, String key) {
        String s = Ledger.note(town, key);
        try {
            return s == null || s.isEmpty() ? 0 : Integer.parseInt(s.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** Saplings the town's own leaves let fall, all told. */
    public static int gathered(@Nullable UUID town) {
        return town == null ? 0 : num(town, GATHERED);
    }

    /** Saplings set for looks, all told. */
    public static int spent(@Nullable UUID town) {
        return town == null ? 0 : num(town, SPENT);
    }

    /** Saplings gathered and not yet set for looks: what a planting for show may take. */
    public static int spare(@Nullable UUID town) {
        return Math.max(0, gathered(town) - spent(town));
    }

    /** So many saplings more off the town's leaves. */
    public static void credit(@Nullable UUID town, int saplings) {
        if (town == null || saplings <= 0) return;
        Ledger.note(town, GATHERED, Integer.toString(gathered(town) + saplings));
    }

    /** The saplings among these drops. */
    public static int saplings(List<ItemStack> drops) {
        int n = 0;
        for (ItemStack s : drops) if (s.is(ItemTags.SAPLINGS)) n += s.getCount();
        return n;
    }

    /** A leaf broken or rotted: its saplings to the town whose folk broke it, or whose woods it rotted in. */
    @SubscribeEvent
    public static void onDrops(BlockDropsEvent e) {
        if (!e.getState().is(BlockTags.LEAVES) || e.getDrops().isEmpty()) return;
        Entity by = e.getBreaker();
        if (by instanceof Player) return;                                   // a player's drops are the player's
        int n = 0;
        for (ItemEntity ie : e.getDrops()) if (ie.getItem().is(ItemTags.SAPLINGS)) n += ie.getItem().getCount();
        if (n == 0) return;
        UUID town = by instanceof VillageFolkEntity f ? f.ownerId() : null;
        if (town == null) {
            Villages.Village v = Villages.nearest(e.getLevel(), e.getPos(), Villages.VILLAGE_RANGE);
            town = v == null ? null : v.id();
        }
        credit(town, n);
    }

    // ------------------------------------------------------------------ the spots booked

    static Set<Long> booked(UUID town) {
        String raw = Ledger.note(town, BOOKED);
        String key = raw == null ? "" : raw;
        Booked b = CACHE.get(town);
        if (b != null && b.raw().equals(key)) return b.spots();
        Set<Long> out = new HashSet<>();
        for (String s : key.split(",")) {
            if (s.isEmpty()) continue;
            try { out.add(Long.parseLong(s)); } catch (NumberFormatException ignored) { }
        }
        Set<Long> frozen = java.util.Collections.unmodifiableSet(out);
        CACHE.put(town, new Booked(key, frozen));
        return frozen;
    }

    /**
     * A sapling the town set here: the spot booked as the town's, and, if it was set for looks, spent off what its
     * leaves let fall.
     */
    public static void set(UUID town, BlockPos at, boolean forShow) {
        if (forShow) Ledger.note(town, SPENT, Integer.toString(spent(town) + 1));
        long k = at.asLong();
        String raw = Ledger.note(town, BOOKED);
        if (booked(town).contains(k)) return;
        String add = Long.toString(k);
        String next = raw == null || raw.isEmpty() ? add : raw + "," + add;
        int count = booked(town).size() + 1;
        if (count > BOOK_MOST) next = next.substring(next.indexOf(',') + 1);
        Ledger.note(town, BOOKED, next);
    }

    /**
     * A sapling for show out of the stores into this spot (whatever kind the stores hold that will do), booked and spent:
     * the game's own ticks grow it. False, and nothing taken, with none gathered to spare or none that will stand there.
     */
    public static boolean plant(ServerLevel level, Villages.Village v, BlockPos at, java.util.function.Predicate<ItemStack> kinds) {
        if (!mayShow(v.id())) {
            want(v.id());
            return false;
        }
        ItemStack one = Crafts.takeOne(level, v, kinds);
        if (one.isEmpty()) return false;
        net.minecraft.world.level.block.Block grows = net.minecraft.world.level.block.Block.byItem(one.getItem());
        if (grows == net.minecraft.world.level.block.Blocks.AIR || !grows.defaultBlockState().canSurvive(level, at)) {
            Crafts.store(level, v, one);
            return false;
        }
        if (!level.getBlockState(at).isAir()) level.destroyBlock(at, false);
        level.setBlock(at, grows.defaultBlockState(), 3);
        set(v.id(), at, true);
        level.playSound(null, at, net.minecraft.sounds.SoundEvents.GRASS_PLACE, net.minecraft.sounds.SoundSource.BLOCKS, 0.8F, 1.0F);
        return true;
    }

    /** May a planting for show take a sapling now? */
    public static boolean mayShow(@Nullable UUID town) {
        return spare(town) > 0;
    }

    /** The want a planting for show leaves when it has no sapling gathered to set (InputWants, the board). */
    public static void want(@Nullable UUID town) {
        InputWants.want(town, net.minecraft.world.item.Items.OAK_SAPLING, 1);              // any sapling: the woodcutters shake a crown down for it
    }

    // ------------------------------------------------------------------ the woodcutters' rule

    /** The foot of the trunk this log is in (down through the logs under it). */
    static BlockPos foot(Level level, BlockPos log) {
        BlockPos q = log;
        for (int i = 0; i < 40 && level.getBlockState(q.below()).is(BlockTags.LOGS); i++) q = q.below();
        return q;
    }

    /** Is the tree this log is part of one the town planted, or keeps (not wild timber)? */
    public static boolean ours(Level level, BlockPos log) {
        if (!(level instanceof ServerLevel sl)) return false;
        BlockPos foot = foot(level, log);
        Villages.Village v = TownBlocks.townAt(level, foot);
        if (v == null) {
            Villages.Village near = Villages.nearest(sl, foot, Villages.VILLAGE_RANGE);
            return near != null && booked(near.id(), foot);
        }
        return ours(sl, v, foot);
    }

    static boolean booked(UUID town, BlockPos foot) {
        Set<Long> mine = booked(town);
        if (mine.isEmpty()) return false;
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) for (int dy = -1; dy <= 1; dy++) {
            if (mine.contains(foot.offset(dx, dy, dz).asLong())) return true;              // a two-by-two trunk, a sapling's spot
        }
        return false;
    }

    static boolean ours(ServerLevel level, Villages.Village v, BlockPos foot) {
        if (booked(v.id(), foot)) return true;
        int dx = foot.getX() - v.centre().getX(), dz = foot.getZ() - v.centre().getZ();
        if (TownPlan.isSquare(dx, dz) || CityGreen.bed(dx, dz)) return true;               // the square and its greens
        if (Avenues.verge(v.id(), dx, dz)) return true;                                            // a tree of the avenues
        // [layout409] The trees on the greens, the wild ones that stood there first with them: a town keeps some of its trees.
        if (Layouts.of(v).isPark(dx, dz) && Math.max(Math.abs(dx), Math.abs(dz)) <= CityGrowth.reach(v.id())) return true;
        for (com.jrpetty.mcassistant.village.Ledger.Building b : Park.parks(v.id())) {
            Park.Layout l = Park.layout(b);
            if (l != null && Park.inside(l, foot)) return true;                            // a park's, a garden's, a green's
        }
        for (com.jrpetty.mcassistant.village.Ledger.Building b : Orchard.orchards(v.id())) {
            if (Math.abs(foot.getX() - b.anchor().getX()) <= 5 && Math.abs(foot.getZ() - b.anchor().getZ()) <= 5) return true;
        }
        if (LandPlots.at(v.id(), foot.getX(), foot.getZ()) != null) return true;            // a player's land
        TownBlocks.Zone z = TownBlocks.zone(level, v, foot);
        return z != TownBlocks.Zone.OPEN && z != TownBlocks.Zone.ROAD;                      // a building's ground, a fitting
    }

    // ------------------------------------------------------------------ tests

    public static void creditForTests(UUID town, int saplings) {
        credit(town, saplings);
    }

    public static boolean oursForTests(ServerLevel level, BlockPos log) {
        return ours(level, log);
    }

    /** Tests: whose tree this is, and by which rule. */
    public static String whoseForTests(ServerLevel level, BlockPos log) {
        BlockPos foot = foot(level, log);
        Villages.Village v = TownBlocks.townAt(level, foot);
        if (v == null) return ours(level, log) ? "booked" : "wild, out of town";
        if (!ours(level, v, foot)) return "wild";
        int dx = foot.getX() - v.centre().getX(), dz = foot.getZ() - v.centre().getZ();
        return booked(v.id(), foot) ? "booked" : Avenues.verge(v.id(), dx, dz) ? "the avenue's" : LandPlots.at(v.id(), foot.getX(), foot.getZ()) != null ? "a land plot's"
            : "a " + TownBlocks.zone(level, v, foot) + "'s ground";
    }

    public static void resetForTests() {
        CACHE.clear();
    }
}
