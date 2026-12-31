package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [room438] More room in the shop's back room.
 *
 * <p>A city of three hundred was served out of its first little shop, whose whole stock lay in the one chest of its drawing. Four hundred
 * potatoes were carried across to it at a time; a hundred went in and the rest went back, and by the evening the shelves were bare again:
 * twelve hundred turned away in a week, with ninety thousand meals in the stores.
 *
 * <p>Now a carrier with a load that will not go in puts up another chest, out of the stores (or eight planks), over the one that is full or
 * on the floor by it, where it stands in nobody's way. One to begin with, and one more for every sixty folk. Until the town has built its
 * general store, that is what there is.
 */
final class ShopRoom {

    private ShopRoom() {}

    /** The most chests put up beyond the building's own. */
    static final int MOST = 5;
    private static final int EACH = 60, HIGH = 2, NEAR = 3;
    private static final String NOTE = "shop.chests";
    private static final Map<UUID, List<BlockPos>> KEPT = new ConcurrentHashMap<>();
    private static final Map<UUID, String> READ = new ConcurrentHashMap<>();

    static void resetForTests() {
        KEPT.clear();
        READ.clear();
    }

    /** The chests put up in this town's shop since it was built. */
    static List<BlockPos> extra(UUID village) {
        String s = Ledger.note(village, NOTE);
        if (s == null || s.isEmpty()) return List.of();
        if (s.equals(READ.get(village))) return KEPT.getOrDefault(village, List.of());
        List<BlockPos> out = new ArrayList<>();
        for (String p : s.split(",")) {
            try { out.add(BlockPos.of(Long.parseLong(p))); } catch (NumberFormatException ignored) { }
        }
        KEPT.put(village, List.copyOf(out));
        READ.put(village, s);
        return out;
    }

    static int most(UUID village) {
        return Math.min(MOST, 1 + Villages.headcount(village) / EACH);
    }

    /** A load that would not go in: another chest put up for it, by the one who brought it. True if there is one. */
    static boolean another(ServerLevel level, Villages.Village v, VillageFolkEntity by) {
        List<BlockPos> have = new ArrayList<>(extra(v.id()));
        have.removeIf(p -> Arrived.at(level, p) && !level.getBlockState(p).is(Blocks.CHEST));      // (gone since)
        if (have.size() >= most(v.id())) return false;
        BlockPos at = place(level, v, have);
        if (at == null) return false;
        if (!TownWork.take(level, v, s -> s.is(Items.CHEST), 1) && !Crafts.usePlanks(level, v, 8)) return false;
        level.setBlock(at, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, facing(level, at)).setValue(ChestBlock.TYPE, ChestType.SINGLE), 3);
        by.swing(InteractionHand.MAIN_HAND);
        by.placeSound(at);
        have.add(at);
        StringBuilder sb = new StringBuilder();
        for (BlockPos p : have) sb.append(sb.length() == 0 ? "" : ",").append(p.asLong());
        Ledger.note(v.id(), NOTE, sb.toString());
        com.mojang.logging.LogUtils.getLogger().info("[MCA-SHOP] {}: the back room was full; {} put up another chest at {} ({} beyond its own)", Villages.name(v.id()), by.displayNameCap(),
            at.toShortString(), have.size());
        return true;
    }

    /** Which way it opens: as the chest under it does; on the floor, away from a wall behind it. */
    private static Direction facing(ServerLevel level, BlockPos at) {
        BlockState under = level.getBlockState(at.below());
        if (under.is(Blocks.CHEST)) return under.getValue(ChestBlock.FACING);
        for (Direction d : Direction.Plane.HORIZONTAL) {
            if (level.getBlockState(at.relative(d.getOpposite())).isFaceSturdy(level, at.relative(d.getOpposite()), d) && level.getBlockState(at.relative(d)).isAir()) return d;
        }
        return Direction.NORTH;
    }

    @Nullable
    private static BlockPos place(ServerLevel level, Villages.Village v, List<BlockPos> have) {
        for (Ledger.Building b : Store.premises(v.id())) {
            if (!Arrived.at(level, b.anchor())) continue;
            List<BlockPos> own = new ArrayList<>();
            for (BlockPos p : Store.layout(b).stockroom()) if (level.getBlockState(p).is(Blocks.CHEST) || level.getBlockState(p).is(Blocks.BARREL)) own.add(p);
            // Over one that stands there: no floor taken up.
            for (BlockPos p : own) {
                if (!level.getBlockState(p).is(Blocks.CHEST)) continue;            // (a cask's lid is in its face, a chest's is on top)
                for (int h = 1; h <= HIGH; h++) {
                    BlockPos c = p.above(h);
                    if (level.getBlockState(c).is(Blocks.CHEST) && have.contains(c)) continue;
                    if (fit(level, v, c) && !level.getBlockState(c.above()).isRedstoneConductor(level, c.above())) return c;
                    break;
                }
            }
            // On the floor by it, out of everybody's way.
            for (BlockPos p : own) {
                BlockPos best = null;
                for (BlockPos q : BlockPos.betweenClosed(p.offset(-NEAR, 0, -NEAR), p.offset(NEAR, 0, NEAR))) {
                    BlockPos c = q.immutable();
                    if (!fit(level, v, c) || !level.getBlockState(c.above()).isAir() || !level.getBlockState(c.below()).isFaceSturdy(level, c.below(), Direction.UP)) continue;
                    if (TownBlocks.zone(level, v, c) != TownBlocks.Zone.BUILDING || !against(level, c) || Decor.cutsTheWay(level, c)) continue;
                    if (best == null || c.distSqr(p) < best.distSqr(p)) best = c;
                }
                if (best != null) return best;
            }
        }
        return null;
    }

    private static boolean fit(ServerLevel level, Villages.Village v, BlockPos c) {
        return level.getBlockState(c).isAir() && TownBlocks.allows(level, v, c, TownBlocks.Why.FURNISH)
            && level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class, new net.minecraft.world.phys.AABB(c)).isEmpty();
    }

    /** Something solid at its back. */
    private static boolean against(ServerLevel level, BlockPos c) {
        for (Direction d : Direction.Plane.HORIZONTAL) if (level.getBlockState(c.relative(d)).isFaceSturdy(level, c.relative(d), d.getOpposite())) return true;
        return false;
    }
}
