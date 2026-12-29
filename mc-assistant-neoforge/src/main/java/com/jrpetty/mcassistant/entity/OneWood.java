package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.entity.goal.Blueprints;
import com.jrpetty.mcassistant.entity.goal.BuildGoal;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [wood100] One roof, one wood.
 *
 * <p>A builder laid whatever wood came first to hand, so a roof begun in oak and finished on a day the stores were short of
 * it was oak to the ridge and birch from there: a street of patched houses. A roof (and the walls, and the frame) is
 * settled on one wood before the first piece is cut: the first of the town's own woods the stores can roof the whole of it
 * in. What is up already settles it for good. Only a town with none of that wood left puts up another, and never waits.
 *
 * <p>The ones patched before that (or for want of better) are put right by the town's hands, a house at a time, once there
 * is the wood to spare: the odd pieces come down into the stores, and the roof's own wood goes up, sawn out of them.
 */
public final class OneWood {

    private OneWood() {}

    /** The parts of a building that are each to be of one wood. */
    public enum Of { ROOF, WALLS, FRAME }

    @Nullable
    public static Of part(@Nullable Blueprints.Style s) {
        if (s == null) return null;
        return switch (s) {
            case ROOF_STAIR, ROOF_STAIR_TOP, ROOF_SLAB, ROOF_SLAB_TOP, ROOF_BLOCK -> Of.ROOF;
            case WALL -> Of.WALLS;
            case POST, BEAM_ACROSS, BEAM_ALONG -> Of.FRAME;
            default -> null;
        };
    }

    /** The wood settled on for a part of a building going up, by the town and where it stands (till the server stops). */
    private static final Map<UUID, Map<String, String>> SETTLED = new ConcurrentHashMap<>();
    private static final Map<UUID, Integer> CURSOR = new ConcurrentHashMap<>();
    /** The day each building was last looked over. */
    private static final Map<UUID, Map<BlockPos, Long>> LOOKED = new ConcurrentHashMap<>();
    /** The stores keep this many planks of the wood besides. */
    static final int KEEP = 48;

    public static void resetForTests() {
        SETTLED.clear();
        CURSOR.clear();
        LOOKED.clear();
    }

    /** What stands of this part, by its wood (a roof of thatch, tile or stone counts none). */
    static Map<String, Integer> standing(ServerLevel level, List<BuildGoal.Placement> plan, Of of) {
        Map<String, Integer> n = new HashMap<>();
        for (BuildGoal.Placement p : plan) {
            if (p.part() != BuildGoal.Part.BLOCK || part(p.style()) != of || !Arrived.at(level, p.pos())) continue;
            String w = TownWood.of(level.getBlockState(p.pos()).getBlock());
            if (w != null) n.merge(w, 1, Integer::sum);
        }
        return n;
    }

    @Nullable
    static String most(Map<String, Integer> n) {
        String best = null;
        for (Map.Entry<String, Integer> e : n.entrySet()) {
            if (best == null || e.getValue() > n.get(best) || e.getValue().equals(n.get(best)) && e.getKey().compareTo(best) < 0) best = e.getKey();
        }
        return best;
    }

    private static String key(BlockPos anchor, Of of) {
        return anchor.asLong() + "/" + of.name();
    }

    /** The wood this part of a building is in, or settled on: what stands of it first; null before either. */
    @Nullable
    public static String own(ServerLevel level, @Nullable UUID town, @Nullable BlockPos anchor, List<BuildGoal.Placement> plan, Of of) {
        String up = most(standing(level, plan, of));
        if (up != null || town == null || anchor == null) return up;
        return SETTLED.getOrDefault(town, Map.of()).get(key(anchor, of));
    }

    /**
     * The wood for this part of a building, settled now if it was not: the first of the town's own woods for it (Palettes)
     * that the stores hold enough of for the whole ({@code planks} of it), else the wood they hold most of.
     */
    @Nullable
    static String settle(ServerLevel level, UUID town, BlockPos anchor, List<BuildGoal.Placement> plan, Of of, int planks) {
        String own = own(level, town, anchor, plan, of);
        if (own != null) return own;
        Map<String, Integer> have = new HashMap<>();
        for (BlockPos p : Villages.storeChests(level, town)) {
            if (!(level.getBlockEntity(p) instanceof net.minecraft.world.Container c)) continue;
            for (int i = 0; i < c.getContainerSize(); i++) {
                ItemStack st = c.getItem(i);
                boolean log = st.is(ItemTags.LOGS);
                if (st.isEmpty() || !(log || of != Of.FRAME && st.is(ItemTags.PLANKS))) continue;
                String w = TownWood.of(st.getItem());
                if (w != null) have.merge(w, st.getCount() * (log ? 4 : 1), Integer::sum);
            }
        }
        if (have.isEmpty()) return null;
        Set<String> liked = new LinkedHashSet<>();
        Blueprints.Style s = of == Of.ROOF ? Blueprints.Style.ROOF_STAIR : of == Of.WALLS ? Blueprints.Style.WALL : Blueprints.Style.POST;
        for (Item it : Palettes.ranked(town, s)) {
            String w = TownWood.of(it);
            if (w != null) liked.add(w);
        }
        String pick = null;
        for (String w : liked) if (have.getOrDefault(w, 0) >= planks) { pick = w; break; }
        if (pick == null) pick = most(have);
        SETTLED.computeIfAbsent(town, k -> new ConcurrentHashMap<>()).put(key(anchor, of), pick);
        return pick;
    }

    // ------------------------------------------------------------------ the patched ones, put right

    /** From the town's rounds (TownLook): one patched building put right a visit, if there is one and the wood to spare. */
    static boolean tick(ServerLevel level, Villages.Village v) {
        UUID id = v.id();
        List<Ledger.Building> all = Ledger.buildings(id);
        if (all.isEmpty()) return false;
        long day = level.getDayTime() / 24000L;
        Map<BlockPos, Long> looked = LOOKED.computeIfAbsent(id, k -> new ConcurrentHashMap<>());
        int at = CURSOR.getOrDefault(id, 0), seen = 0;
        for (int k = 0; k < all.size() && seen < 2; k++) {
            Ledger.Building b = all.get(Math.floorMod(at + k, all.size()));
            if (looked.getOrDefault(b.anchor(), -1L) == day) continue;
            seen++;
            int r = mend(level, v, b);
            if (r < 0) { CURSOR.put(id, at + k); return false; }              // its hand on the way: this one next visit
            looked.put(b.anchor().immutable(), day);
            if (r > 0) { CURSOR.put(id, at + k + 1); return true; }
        }
        return false;
    }

    /**
     * One building's patched roof and walls laid in the wood most of them is in: how many pieces were changed; 0 nothing to do
     * (or not the wood to do it), -1 waiting for a hand.
     */
    static int mend(ServerLevel level, Villages.Village v, Ledger.Building b) {
        UUID id = v.id();
        if (!Land.areaLoaded(level, b.anchor(), 7)) return 0;
        if (playersOwn(id, b.anchor()) || Beliefs.untouchable(id, b) || Grow.raisingNow(id, b.anchor()) || PlayerBlocks.placed(level, b.anchor())) return 0;
        String drawing = CityDress.house(b.structure()) ? CityDress.drawing(id, b) : b.structure();
        List<BuildGoal.Placement> plan = BuildGoal.plan(drawing, b.anchor(), b.facing(), 13);
        int done = 0;
        for (Of of : new Of[]{ Of.ROOF, Of.WALLS }) {
            Map<String, Integer> up = standing(level, plan, of);
            String own = most(up);
            if (own == null || up.size() < 2) continue;
            int all = 0, cells = 0;
            for (int n : up.values()) all += n;
            for (BuildGoal.Placement p : plan) if (p.part() == BuildGoal.Part.BLOCK && part(p.style()) == of) cells++;
            if (all * 2 < cells) continue;                                       // a roof of thatch or tile with a few boards in it, or half built
            List<BlockPos> at = new ArrayList<>();
            List<BlockState> put = new ArrayList<>();
            int halves = 0;                                                      // half planks: a stair is three, a slab one, a board two
            for (BuildGoal.Placement p : plan) {
                if (p.part() != BuildGoal.Part.BLOCK || part(p.style()) != of) continue;
                BlockState st = level.getBlockState(p.pos());
                String w = TownWood.of(st.getBlock());
                if (w == null || w.equals(own) || PlayerBlocks.placed(level, p.pos())) continue;
                BlockState to = TownWood.as(st, own);
                if (to == null || to.getBlock() == st.getBlock()) continue;
                boolean stair = st.getBlock() instanceof StairBlock, slab = st.getBlock() instanceof SlabBlock;
                if (!stair && !slab && !st.is(net.minecraft.tags.BlockTags.PLANKS)) continue;
                if (!TownBlocks.mayBuild(level, v, p.pos(), b.anchor(), TownBlocks.Why.RENOVATE)) continue;
                at.add(p.pos());
                put.add(to);
                halves += stair ? 3 : slab ? 1 : 2;
            }
            if (at.isEmpty()) continue;
            int planks = (halves + 1) / 2;
            Item board = TownWood.planks(own);
            if (board == null || !TownWood.sawn(level, v, own, planks + KEEP, false)) continue;   // not the wood to spare: another day
            if (!TownJobs.atWork(level, v, "gardens", b.anchor(), of == Of.ROOF ? "laying a patched roof in one wood" : "boarding a patched wall in one wood")) return -1;
            if (!TownWood.sawn(level, v, own, planks + KEEP, true) || !Crafts.take(level, v, s -> s.is(board), planks)) continue;
            for (int i = 0; i < at.size(); i++) {
                BlockState was = level.getBlockState(at.get(i));
                level.setBlock(at.get(i), put.get(i), 2 | 16);
                TownBlocks.traced(v, at.get(i), TownBlocks.Why.RENOVATE);
                Item back = was.getBlock().asItem();
                if (back != Items.AIR) Crafts.store(level, v, Mint.make(Mint.Reason.HARVEST, new ItemStack(back)));   // (taken down off the building)
            }
            done += at.size();
        }
        return done;
    }

    /** A house that is a player's own: theirs to do as they like with. */
    private static boolean playersOwn(UUID town, BlockPos anchor) {
        Homes.Home h = Homes.homeAt(town, anchor);
        if (h == null || h.landlord == null) return false;
        for (AssistantEntity a : Villages.folkOf(town)) if (a.getUUID().equals(h.landlord)) return false;
        return true;                                                             // a player's, or somebody away: left alone
    }

    /** [tests] How many wooden pieces of a part are not in its own wood. */
    public static int patchedForTests(ServerLevel level, Ledger.Building b, Of of) {
        Map<String, Integer> up = standing(level, BuildGoal.plan(b.structure(), b.anchor(), b.facing(), 13), of);
        String own = most(up);
        int odd = 0;
        for (Map.Entry<String, Integer> e : up.entrySet()) if (!e.getKey().equals(own)) odd += e.getValue();
        return odd;
    }

    public static int mendForTests(ServerLevel level, Villages.Village v, Ledger.Building b) {
        return mend(level, v, b);
    }
}
