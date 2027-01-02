package com.jrpetty.mcassistant.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * [build5] A field fenced. A town's fields were squares of furrows laid on its farmland's grid (Villages.fieldSquares),
 * a water hole in each nine-by-nine (FarmGoal, FieldWater), open on every side: the cows and the night's monsters walked
 * in and trampled them, and from the air they were patches, not fields. On its rounds (Fields, once a minute) the farmer
 * fences its field a few posts at a time out of the stores: a fence round its edge, one block out from the furrows, on
 * the ground as it goes, with a gate in the middle of the side that faces the town (and the field's torches set on the
 * posts). Never across a road or anything built (the town's gate: TownBlocks, Why.FIELD), never on another field's
 * furrows or water. When the field grows, the old fence inside it comes up again into the stores.
 */
public final class FieldEdge {

    private FieldEdge() {}

    /** Posts set at one visit, at most. */
    static final int POSTS = 12;
    /** Boards the stores keep for everything else before any is cut into fence posts. */
    static final int PLANKS_KEPT = 160;
    /** Fences the stores keep for railings and pens before any goes round a field. */
    static final int FENCES_KEPT = 16;

    /** Fence a farmer's field a little more. Returns the blocks set or taken up. */
    public static int keep(ServerLevel level, Villages.Village v, VillageFolkEntity f, WorkZone z) {
        BlockPos c = z.center();
        int r = z.radius(), edge = r + 1, n = 0;
        // An old fence inside the field (it has grown) comes up.
        for (int dx = -r; dx <= r && n < POSTS; dx++) {
            for (int dz = -r; dz <= r && n < POSTS; dz++) n += takeUp(level, v, c.getX() + dx, c.getZ() + dz);
        }
        // The gate: the middle of the side facing the town's heart.
        int hx = v.centre().getX() - c.getX(), hz = v.centre().getZ() - c.getZ();
        int gx, gz;
        if (Math.abs(hx) >= Math.abs(hz)) { gx = Integer.signum(hx) * edge; gz = 0; } else { gx = 0; gz = Integer.signum(hz) * edge; }
        for (int dx = -edge; dx <= edge && n < POSTS; dx++) {
            for (int dz = -edge; dz <= edge && n < POSTS; dz++) {
                if (Math.max(Math.abs(dx), Math.abs(dz)) != edge) continue;
                boolean gate = dx == gx && dz == gz;
                n += post(level, v, f, c.getX() + dx, c.getZ() + dz, gate, gate ? (gz != 0 ? Direction.SOUTH : Direction.EAST) : null);
            }
        }
        return n;
    }

    private static java.util.UUID countedFor;
    private static long countedAt = Long.MIN_VALUE;
    private static final int[] COUNTED = { -1, -1 };

    /** [lag78] The stores' fences (or gates), counted once for all the posts of a tick's round, not again at every post. */
    private static int inStores(ServerLevel level, Villages.Village v, boolean gate) {
        long now = level.getGameTime();
        if (!v.id().equals(countedFor) || countedAt != now) {
            countedFor = v.id();
            countedAt = now;
            COUNTED[0] = COUNTED[1] = -1;
        }
        int i = gate ? 1 : 0;
        if (COUNTED[i] < 0) COUNTED[i] = Market.stock(level, v.id(), s -> gate ? s.is(ItemTags.FENCE_GATES) : s.is(ItemTags.WOODEN_FENCES));
        return COUNTED[i];
    }

    /** One post (or the gate) on the ground here, if it may stand. */
    static int post(ServerLevel level, Villages.Village v, VillageFolkEntity f, int x, int z, boolean gate, Direction facing) {
        if (!Arrived.here(level, x >> 4, z >> 4)) return 0;
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        BlockPos at = new BlockPos(x, y, z);
        BlockState here = level.getBlockState(at.below());
        // Already a post here (or the field's torch on one): done.
        if (here.is(BlockTags.FENCES) || here.getBlock() instanceof FenceGateBlock) return 0;
        BlockState torch = null;
        if (here.is(Blocks.TORCH) && !PlayerBlocks.placed(level, at.below())) {       // the field's torch: onto the post
            torch = here;
            at = at.below();
            here = level.getBlockState(at.below());
        }
        BlockState cell = level.getBlockState(at);
        if (!(cell.isAir() || torch != null || cell.canBeReplaced() && cell.getFluidState().isEmpty())) return 0;
        if (!here.isSolid() || here.getBlock() instanceof FarmBlock || here.is(Blocks.DIRT_PATH) || !here.getFluidState().isEmpty()) return 0;
        if (!Terraform.earth(here)) return 0;                                           // somebody's floor, a street's paving
        if (!TownBlocks.allows(level, v, at, TownBlocks.Why.FIELD)) return 0;   // [growth22] asked round the whole edge every round: no refusal booked
        ItemStack[] got = new ItemStack[1];
        // The stores' own fences too only past what a building's railings and pens want.
        boolean spare = inStores(level, v, gate) > (gate ? 2 : FENCES_KEPT);
        boolean have = spare && Crafts.take(level, v, s -> {
            boolean ok = (gate ? s.is(ItemTags.FENCE_GATES) : s.is(ItemTags.WOODEN_FENCES)) && s.getItem() instanceof BlockItem;
            if (ok && got[0] == null) got[0] = s.copyWithCount(1);
            return ok;
        }, 1);
        // [tick84] Refused though they hold some (a town in debt has only so much a day for its works): not asked again at every
        // post of the round, fifty-six to a field.
        if (spare && !have) COUNTED[gate ? 1 : 0] = 0;
        Block b = have && got[0] != null ? ((BlockItem) got[0].getItem()).getBlock() : null;
        if (b == null) b = fromPlanks(level, v, gate);                                // none made: cut from the stores' boards
        if (b == null) return 0;
        BlockState st = b.defaultBlockState();
        if (gate && st.hasProperty(FenceGateBlock.FACING)) st = st.setValue(FenceGateBlock.FACING, facing);
        if (torch != null) level.setBlock(at, Blocks.AIR.defaultBlockState(), 2 | 16);
        level.setBlockAndUpdate(at, st);
        if (torch != null && !gate) level.setBlockAndUpdate(at.above(), Blocks.TORCH.defaultBlockState());
        else if (torch != null) Market.intoStores(level, v.id(), new ItemStack(net.minecraft.world.item.Items.TORCH));
        return 1;
    }

    /**
     * No fences made in the stores: the farmer cuts a post out of the stores' boards (a plank a post, as three fences come
     * of four planks and two sticks; two for a gate), of the boards' own wood. Null if there are none.
     */
    static Block fromPlanks(ServerLevel level, Villages.Village v, boolean gate) {
        // Only out of boards to spare: the builders, the wheelwright's mending and the makers come first (a block of flats
        // waited on its last loads while the farmers cut the town's boards into fence posts). Never while a building is
        // going up.
        if (!Villages.sitesOf(v.id()).isEmpty()) return null;
        if (Market.stock(level, v.id(), s -> s.is(ItemTags.PLANKS)) < PLANKS_KEPT) return null;
        Block[] wood = new Block[1];
        boolean have = Crafts.take(level, v, s -> {
            if (!s.is(ItemTags.PLANKS) || !(s.getItem() instanceof BlockItem bi)) return false;
            String path = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(bi.getBlock()).getPath();
            net.minecraft.resources.ResourceLocation id = net.minecraft.resources.ResourceLocation.withDefaultNamespace(
                path.replace("_planks", gate ? "_fence_gate" : "_fence"));
            if (!net.minecraft.core.registries.BuiltInRegistries.BLOCK.containsKey(id)) return false;
            if (wood[0] == null) wood[0] = net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(id);
            return true;
        }, gate ? 2 : 1);
        return have ? wood[0] : null;
    }

    /** A post (or gate) of the town's own standing inside a field: up, into the stores. */
    static int takeUp(ServerLevel level, Villages.Village v, int x, int z) {
        if (!Arrived.here(level, x >> 4, z >> 4)) return 0;
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
        BlockPos at = new BlockPos(x, y, z);
        BlockState st = level.getBlockState(at);
        if (st.is(Blocks.TORCH)) { at = at.below(); st = level.getBlockState(at); }
        if (!(st.is(BlockTags.WOODEN_FENCES) || st.getBlock() instanceof FenceGateBlock) || PlayerBlocks.placed(level, at)) return 0;
        if (!(level.getBlockState(at.below()).getBlock() instanceof FarmBlock) && !Terraform.earth(level.getBlockState(at.below()))) return 0;
        // [pen487] Never a piece of a building. A field that had grown up to the town's pen had the pen's fence up every minute, as fast as the menders put
        // it back: no pen, and its rancher after the same pig all day.
        if (TownBlocks.buildingAt(level, v, at) != null) return 0;
        // [next488] Nor of the next town's: its mother's old field lay over Swanhurst's pen, and every dawn the fence went up and was in that town's stores by eight.
        if (TownBlocks.anothers(level, v, at)) return 0;
        // Only the field's own fence: one with furrows beside it.
        boolean furrows = false;
        for (Direction d : Direction.Plane.HORIZONTAL) if (level.getBlockState(at.below().relative(d)).getBlock() instanceof FarmBlock) furrows = true;
        if (!furrows) return 0;
        BlockState over = level.getBlockState(at.above());
        if (over.is(Blocks.TORCH)) level.setBlock(at.above(), Blocks.AIR.defaultBlockState(), 3);
        Market.intoStores(level, v.id(), new ItemStack(st.getBlock().asItem()));
        level.setBlock(at, Blocks.AIR.defaultBlockState(), 3);
        return 1;
    }
}
