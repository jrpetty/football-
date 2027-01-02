package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.entity.goal.Blueprints;
import com.jrpetty.mcassistant.entity.goal.BuildGoal;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * [odd492] The odd stones in a building's walls and roof, changed for the building's own once the stores are full of it.
 *
 * <p>A builder or a mender short of the right block lays the next best, so as not to leave a hole: andesite, granite and deep stone bricks in a
 * tower of cobble, three spruce stairs in an oak roof. Nobody ever came back to put it right, and a town with three thousand cobble in its
 * storehouse went on looking patched. The menders do it now, when nothing that is really broken is left near them: the odd block out into the
 * stores, one of the building's own in its place.
 *
 * <p>Left alone: what the town's age or its style would have there (a footing's moss, a roof half way to slate, the land's own stone), a player's
 * block, a house somebody owns (theirs to do as they like with), and a building with no one look to it.
 */
final class OddStones {

    private OddStones() {}

    /** The fewest blocks of a kind a look can be told from, and the most odd ones listed of a building at a look. */
    private static final int LEAST = 12, A_LOOK = 16;
    /** So many of the very block lying in the stores is plenty. */
    private static final int KEPT = 64;

    /** Stone as it comes out of the ground, that nobody would choose for one block of a house's wall. */
    private static final Set<Block> RAW = Set.of(Blocks.ANDESITE, Blocks.GRANITE, Blocks.DIORITE, Blocks.TUFF, Blocks.CALCITE, Blocks.STONE,
        Blocks.DRIPSTONE_BLOCK, Blocks.DEEPSLATE, Blocks.COBBLED_DEEPSLATE);

    /** What of this building is odd and can be changed today. */
    static List<Restore.Fix> in(ServerLevel level, UUID id, Ledger.Building b, String design) {
        Villages.Village v = Villages.get(id);
        if (v == null) return List.of();
        List<BuildGoal.Placement> plan = BuildGoal.plan(design, b.anchor(), b.facing(), 13);
        Map<Blueprints.Style, Map<Block, Integer>> seen = new HashMap<>();
        for (BuildGoal.Placement p : plan) {
            if (p.part() != BuildGoal.Part.BLOCK || !built(p.style()) || !Arrived.at(level, p.pos())) continue;
            BlockState st = level.getBlockState(p.pos());
            if (Restore.serves(st, p)) seen.computeIfAbsent(p.style(), k -> new HashMap<>()).merge(st.getBlock(), 1, Integer::sum);
        }
        Map<Blueprints.Style, Block> own = new HashMap<>();
        for (Map.Entry<Blueprints.Style, Map<Block, Integer>> e : seen.entrySet()) {
            Block most = mostOf(e.getValue());
            if (most != null && e.getValue().size() > 1 && !Materials.unfit(id, e.getKey(), most.defaultBlockState())) own.put(e.getKey(), most);
        }
        if (own.isEmpty()) return List.of();
        Homeland.Stone land = Homeland.walls(id);
        Block landStone = land == null ? null : land.block();
        boolean home = Architecture.HOMES.contains(b.structure());
        Villages.Age age = Villages.ageOf(id);
        Map<Block, Boolean> plenty = new HashMap<>();
        List<Restore.Fix> out = new ArrayList<>();
        for (BuildGoal.Placement p : plan) {
            if (out.size() >= A_LOOK) break;
            Block mine = p.part() == BuildGoal.Part.BLOCK ? own.get(p.style()) : null;
            if (mine == null || !Arrived.at(level, p.pos())) continue;
            BlockState st = level.getBlockState(p.pos());
            Block odd = st.getBlock();
            if (odd == mine || odd == landStone || !Restore.serves(st, p) || (home ? !RAW.contains(odd) : onPurpose(odd))) continue;
            if (seen.get(p.style()).get(odd) * 5 > total(seen.get(p.style())) || PlayerBlocks.placed(level, p.pos())) continue;   // (one in five: a look of its own)
            if (Ages.look(id, age, design, p.style(), st, p.pos(), landStone) != null) continue;                                  // (the make-over's to change)
            BlockState due = Ages.look(id, age, design, p.style(), Ages.like(st, mine), p.pos(), landStone);
            if (due != null && due.is(odd)) continue;                                                                             // (and that it has changed already)
            if (!plenty.computeIfAbsent(mine, k -> plenty(level, v, k))) continue;
            out.add(new Restore.Fix(p.pos().immutable(), p, Restore.Kind.ODD, st));
        }
        return out;
    }

    /** One of the building's own out of the stores, whatever the town owes: it gets a block back for it. Null: not to be had, or none too many. */
    @Nullable
    static BlockState take(ServerLevel level, Villages.Village v, Block own) {
        if (!plenty(level, v, own)) return null;
        return TownBudget.earning(() -> Masonry.take(level, v, own)) ? own.defaultBlockState() : null;
    }

    /** Are the stores full of it, or of what it is cut from? */
    private static boolean plenty(ServerLevel level, Villages.Village v, Block own) {
        if (own.asItem() == Items.AIR) return false;
        boolean full = Market.stock(level, v.id(), s -> s.is(own.asItem())) >= KEPT;
        if (!full) {
            full = (timber(own.defaultBlockState()) ? Market.stock(level, v.id(), s -> s.is(net.minecraft.tags.ItemTags.LOGS))
                : Market.stock(level, v.id(), BuildGoal::isRoughStone)) >= Restore.PLENTY;
        }
        return full && TownBudget.earning(() -> Masonry.can(level, v, own));          // (and not stone kept back for the next age: Masonry)
    }

    private static boolean timber(BlockState s) {
        return s.is(BlockTags.LOGS) || s.is(BlockTags.PLANKS) || s.is(BlockTags.WOODEN_STAIRS) || s.is(BlockTags.WOODEN_SLABS);
    }

    /** The walls, the floors, the roof and the steps: not glass, earth, a lamp or a cell any block will do for. */
    private static boolean built(Blueprints.Style style) {
        return switch (style) {
            case GENERIC, SOIL, PANE, GLASS, HANGING, NONE -> false;
            default -> true;
        };
    }

    /** Is this a block somebody lays for its look (moss, carving, polish, copper, the mod's own thatch)? */
    private static boolean onPurpose(Block b) {
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(b);
        String n = id.getPath();
        return !id.getNamespace().equals("minecraft") || n.startsWith("mossy_") || n.startsWith("cracked_") || n.startsWith("chiseled_")
            || n.startsWith("stripped_") || n.contains("copper") || n.contains("quartz") || n.contains("terracotta") || n.contains("concrete");
    }

    /** The block three in five and more are, if there are enough of them to tell. */
    @Nullable
    private static Block mostOf(Map<Block, Integer> of) {
        int all = total(of);
        if (all < LEAST) return null;
        for (Map.Entry<Block, Integer> e : of.entrySet()) if (e.getValue() * 5 >= all * 3) return e.getKey();
        return null;
    }

    private static int total(Map<Block, Integer> of) {
        int n = 0;
        for (int k : of.values()) n += k;
        return n;
    }

    /** What the hand is said to be at. */
    static String doing(BlockState own) {
        return timber(own) ? "matching up the timber of " : new ItemStack(own.getBlock()).is(net.minecraft.tags.ItemTags.STAIRS)
            || new ItemStack(own.getBlock()).is(net.minecraft.tags.ItemTags.SLABS) ? "matching up the roof of " : "matching up the stones of ";
    }
}
