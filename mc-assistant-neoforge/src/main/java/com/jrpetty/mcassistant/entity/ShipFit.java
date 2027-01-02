package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.block.ShipWheelBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.Container;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.CraftingTableBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.TorchBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.WallTorchBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

import javax.annotation.Nullable;
import java.util.Map;

/**
 * [harbour] Fitting a ship out: what her people put aboard her becomes part of her and sails with her.
 * <ul>
 * <li><b>At her berth</b> she is blocks, and they are set and broken as anywhere; when she casts off, whatever has been set
 *     on her deck or inside her hull (in her own columns, never the quay beside her) is taken into her fitting (a chest
 *     with what is in it, a torch, a bed, a furnace, stairs), and fittings of hers taken off are left off. Her fitting is
 *     kept in the harbour's books, so it outlasts a restart, and is set down with her at her next berth.</li>
 * <li><b>Under way</b>, a block placed against her (aim at her deck, her side, a fitting) goes into her fitting there and
 *     then; a fitting of hers or a block put aboard is broken off into the player's hands; chests and barrels open (their
 *     contents kept with her), a crafting table works, doors, trapdoors and gates open and shut, her wheel is taken.</li>
 * <li><b>Limits</b>: {@link #MOST} blocks put aboard a ship; nothing set outside her own columns (overboard) or over her
 *     topmost block; no water or lava; her hull, deck, frames, masts, yards and rails are never broken from aboard (her
 *     fittings, her hold's chests and barrels, her lanterns and furniture may be taken off and put back).</li>
 * </ul>
 */
public final class ShipFit {

    private ShipFit() {}

    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();

    /** The most blocks her people may put aboard one ship. */
    public static final int MOST = 256;

    // ------------------------------------------------------------------ her fitting changed

    /** Her fitting changed: its version bumped, her ship under sail told (and through it every client), the books dirtied. */
    static void changed(ServerLevel level, Ships.Ship s) {
        s.fitting++;
        ShipEntity e = Ships.entity(level, s);
        if (e != null) e.setFitting(s.fittingTag());
        Ships.dirty();
    }

    /** Can this block of hers be taken off by her people (a fitting, not her frame)? */
    static boolean removable(ShipDesign.Cell c) {
        return c.role() == ShipDesign.Role.FITTING || c.role() == ShipDesign.Role.HOLD || c.role() == ShipDesign.Role.FLAG;
    }

    // ------------------------------------------------------------------ at her berth: what was set aboard her taken into her fitting

    /**
     * [Ships.takeUp] Before she is taken up off her berth: every block set aboard her in her own columns (on her deck, in her
     * hull) that is not her plan's becomes part of her fitting, and fittings of hers that are gone are left off. Returns how
     * many changes there were.
     */
    static int capture(ServerLevel level, Ships.Ship s) {
        ShipDesign.Plan plan = s.plan();
        Map<Long, ShipDesign.Cell> cells = plan.byKey();
        // Her own columns: where her hull is (keel, frames, planking, deck), from her bottom there up past her topmost block;
        // never a column only her yards or bowsprit reach out over (the quay, the wharf's piles, the sea floor are not hers).
        Map<Long, Integer> columns = new java.util.HashMap<>();
        for (ShipDesign.Cell c : plan.cells) {
            ShipDesign.Role r = c.role();
            if (r != ShipDesign.Role.KEEL && r != ShipDesign.Role.FRAME && r != ShipDesign.Role.HULL && r != ShipDesign.Role.DECK) continue;
            columns.merge(ShipDesign.pack(c.a(), c.b(), 0), c.y(), Math::min);
        }
        int changes = 0;
        for (Map.Entry<Long, Integer> col : columns.entrySet()) {
            int[] ab = ShipDesign.unpack(col.getKey());
            for (int y = col.getValue(); y <= plan.maxY + 2; y++) {
                long key = ShipDesign.pack(ab[0], ab[1], y);
                BlockPos p = ShipPlace.at(s.origin, s.bow, ab[0], ab[1], y);
                if (!Arrived.at(level, p)) continue;
                BlockState world = level.getBlockState(p).rotate(net.minecraft.world.level.block.Rotation.NONE);
                // The world's block turned back into her frame (bow east).
                BlockState here = unturn(world, s.bow);
                ShipDesign.Cell c = cells.get(key);
                boolean emptyWorld = world.isAir() || !world.getFluidState().isEmpty() && world.getBlock() instanceof LiquidBlock;
                if (c != null && c.role() != ShipDesign.Role.AIR) {
                    if (emptyWorld) {
                        if (removable(c) && !s.unbuilt.contains(key)) { s.unbuilt.add(key); s.built.remove(key); changes++; }
                    } else if (world.getBlock() != c.state().getBlock() && removable(c)) {
                        if (!here.equals(s.built.get(key))) { s.built.put(key, here); s.unbuilt.remove(key); changes++; }
                    }
                    continue;
                }
                if (emptyWorld || world.getBlock() instanceof LiquidBlock || world.is(net.minecraft.tags.BlockTags.REPLACEABLE)
                    || world.is(Blocks.KELP) || world.is(Blocks.KELP_PLANT) || world.is(Blocks.BUBBLE_COLUMN)) continue;
                if (s.built.size() >= MOST && !s.built.containsKey(key)) continue;
                if (world.hasProperty(BlockStateProperties.WATERLOGGED)) here = here.setValue(BlockStateProperties.WATERLOGGED, false);
                if (!here.equals(s.built.get(key))) {
                    s.built.put(key, here);
                    changes++;
                }
            }
        }
        // What was put aboard and has been broken since.
        for (java.util.Iterator<Map.Entry<Long, BlockState>> it = s.built.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<Long, BlockState> e = it.next();
            int[] k = ShipDesign.unpack(e.getKey());
            BlockPos p = ShipPlace.at(s.origin, s.bow, k[0], k[1], k[2]);
            if (Arrived.at(level, p) && level.getBlockState(p).isAir() && !cells.containsKey(e.getKey())) {
                it.remove();
                changes++;
            }
        }
        if (changes > 0) {
            s.fitting++;
            Ships.dirty();
            StringBuilder sb = new StringBuilder();
            int shown = 0;
            for (Map.Entry<Long, BlockState> e : s.built.entrySet()) {
                if (shown++ >= 8) break;
                int[] k = ShipDesign.unpack(e.getKey());
                sb.append(' ').append(k[0]).append(',').append(k[1]).append(',').append(k[2]).append('=').append(e.getValue().getBlock().getName().getString());
            }
            LOG.info("[MCA-HARBOUR] {}: {} changes to her fitting taken aboard as she cast off ({} set, {} off):{}", s.name, changes, s.built.size(), s.unbuilt.size(), sb);
        }
        return changes;
    }

    /** A world block state turned back into her frame (her bow east). */
    static BlockState unturn(BlockState st, Direction bow) {
        return switch (bow) {
            case SOUTH -> st.rotate(net.minecraft.world.level.block.Rotation.COUNTERCLOCKWISE_90);
            case WEST -> st.rotate(net.minecraft.world.level.block.Rotation.CLOCKWISE_180);
            case NORTH -> st.rotate(net.minecraft.world.level.block.Rotation.CLOCKWISE_90);
            default -> st;
        };
    }

    // ------------------------------------------------------------------ aiming at her under way

    /** What a look at her hits: her block's place in her frame, the face, the point (her frame), how far. */
    public record Hit(long key, Direction face, Vec3 at, double distance) {}

    /** The first block of hers along this look (world eye and end), or null. */
    @Nullable
    public static Hit raycast(ShipEntity e, Vec3 eye, Vec3 end) {
        ShipDesign.Plan plan = e.plan();
        Map<Long, ShipDesign.Cell> cells = CELLS.computeIfAbsent(plan, ShipDesign.Plan::byKey);
        Vec3 a = DeckWalk.toLocal(e.getX(), e.getY(), e.getZ(), e.heading(), eye), b = DeckWalk.toLocal(e.getX(), e.getY(), e.getZ(), e.heading(), end);
        // Her frame's cells are on a grid offset half a block across: (a - 0.5 .. a + 0.5, y .. y + 1, b - 0.5 .. b + 0.5).
        Vec3 ga = a.add(0.5, 0, 0.5), gb = b.add(0.5, 0, 0.5);
        double len = Math.sqrt(ga.distanceToSqr(gb));
        int steps = (int) Math.ceil(len * 4) + 1;
        long last = Long.MIN_VALUE;
        for (int i = 0; i <= steps; i++) {
            Vec3 q = ga.lerp(gb, i / (double) steps);
            int ca = Mth.floor(q.x), cy = Mth.floor(q.y), cb = Mth.floor(q.z);
            long key = ShipDesign.pack(ca, cb, cy);
            if (key == last) continue;
            last = key;
            for (int[] d : NEAR) {
                long k = ShipDesign.pack(ca + d[0], cb + d[2], cy + d[1]);
                ShipDesign.Cell c = cells.get(k);
                if (c == null || c.role() == ShipDesign.Role.AIR || c.state().isAir()) continue;
                VoxelShape shape = c.state().getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
                if (shape.isEmpty()) shape = net.minecraft.world.phys.shapes.Shapes.block();
                BlockPos cell = new BlockPos(c.a(), c.y(), c.b());
                BlockHitResult h = shape.clip(ga, gb, cell);
                if (h != null && h.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK) {
                    Vec3 hit = h.getLocation().subtract(0.5, 0, 0.5);
                    double dist = Math.sqrt(a.distanceToSqr(hit));
                    return new Hit(k, h.getDirection(), hit, dist);
                }
            }
        }
        return null;
    }

    private static final int[][] NEAR = { { 0, 0, 0 } };
    private static final Map<ShipDesign.Plan, Map<Long, ShipDesign.Cell>> CELLS = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    // ------------------------------------------------------------------ her people's hands, under way

    /** [ShipNetwork] A use (right-click) or a hit (left-click) on her under way, aimed at her block {@code key}'s face. */
    public static void act(ServerPlayer p, ShipEntity e, boolean use, long key, Direction face, InteractionHand hand) {
        if (!(p.level() instanceof ServerLevel level)) return;
        Ships.Ship s = Ships.get(level, e.shipId());
        if (s == null) return;
        // Checked again here: the player's own look at her, within his reach.
        // Checked again here: within his reach of her block where she is now (his client saw her a tick or two behind).
        double reach = p.blockInteractionRange() + 2.5;
        ShipDesign.Cell c = e.plan().byKey().get(key);
        if (c == null || c.role() == ShipDesign.Role.AIR) return;
        Vec3 centre = DeckWalk.toWorld(e.getX(), e.getY(), e.getZ(), e.heading(), new Vec3(c.a(), c.y() + 0.5, c.b()));
        if (p.getEyePosition().distanceToSqr(centre) > reach * reach) return;
        BlockState st = c.state();
        if (!use) {
            take(level, p, e, s, c);
            return;
        }
        Block b = st.getBlock();
        if (b instanceof ShipWheelBlock) {
            helm(level, p, e, s);
            return;
        }
        if (b instanceof ChestBlock || b instanceof BarrelBlock) {
            openStore(level, p, e, s, key, st);
            return;
        }
        if (b instanceof CraftingTableBlock) {
            p.openMenu(new SimpleMenuProvider((id, inv, pl) -> new CraftingMenu(id, inv, ContainerLevelAccess.NULL) {
                @Override
                public boolean stillValid(Player pl2) {
                    return pl2.getVehicle() == e || pl2.distanceToSqr(e) < 64 * 64;
                }
            }, Component.translatable("container.crafting")));
            return;
        }
        if (st.hasProperty(BlockStateProperties.OPEN) && (b instanceof DoorBlock || b instanceof TrapDoorBlock || b instanceof FenceGateBlock)) {
            toggle(level, e, s, c);
            return;
        }
        ItemStack held = p.getItemInHand(hand);
        if (held.getItem() instanceof BlockItem bi) put(level, p, e, s, c, face, bi, held);
    }

    /** Her wheel: taken by her owner, her captain on the job board, or anybody on a ship of nobody's in particular at sea. */
    static void helm(ServerLevel level, ServerPlayer p, ShipEntity e, Ships.Ship s) {
        if (p.getUUID().equals(e.helmsman())) {
            e.setHelmsman(null);
            p.displayClientMessage(Component.literal("You leave the helm of " + s.name + "."), true);
            return;
        }
        boolean may = s.owner == null ? Voyages.cruising(s) || p.hasPermissions(2) : p.getUUID().equals(s.owner);
        if (!may) {
            p.displayClientMessage(Component.literal(s.name + "'s captain has the helm on her voyage."), true);
            return;
        }
        if (p.getVehicle() != e) return;
        e.takeHelm(p);
        p.displayClientMessage(Component.literal("You have the helm of " + s.name + ": W and S her canvas and way, A and D her rudder; sneak to leave it."), false);
    }

    /** A door, a trapdoor or a gate of hers opened or shut (both halves of a door). */
    static void toggle(ServerLevel level, ShipEntity e, Ships.Ship s, ShipDesign.Cell c) {
        BlockState st = c.state().cycle(BlockStateProperties.OPEN);
        s.built.put(c.key(), st);
        s.unbuilt.remove(c.key());
        if (st.getBlock() instanceof DoorBlock && st.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)) {
            int dy = st.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.LOWER ? 1 : -1;
            ShipDesign.Cell o = e.plan().byKey().get(ShipDesign.pack(c.a(), c.b(), c.y() + dy));
            if (o != null && o.state().getBlock() == st.getBlock()) {
                s.built.put(o.key(), o.state().setValue(BlockStateProperties.OPEN, st.getValue(BlockStateProperties.OPEN)));
                s.unbuilt.remove(o.key());
            }
        }
        level.playSound(null, e.getX(), e.getY() + c.y(), e.getZ(), st.getValue(BlockStateProperties.OPEN) ? net.minecraft.sounds.SoundEvents.WOODEN_DOOR_OPEN
            : net.minecraft.sounds.SoundEvents.WOODEN_DOOR_CLOSE, SoundSource.BLOCKS, 1F, 1F);
        changed(level, s);
    }

    /** A block put aboard her, against this face of her block. */
    static void put(ServerLevel level, ServerPlayer p, ShipEntity e, Ships.Ship s, ShipDesign.Cell against, Direction face, BlockItem bi, ItemStack held) {
        ShipDesign.Plan plan = e.plan();
        Map<Long, ShipDesign.Cell> cells = plan.byKey();
        int a = against.a() + face.getStepX(), y = against.y() + face.getStepY(), b = against.b() + face.getStepZ();
        long key = ShipDesign.pack(a, b, y);
        String no = room(plan, cells, a, b, y);
        if (no == null && s.built.size() >= MOST) no = "she has as much aboard as she can carry (" + MOST + " blocks)";
        Block block = bi.getBlock();
        if (no == null && (block instanceof LiquidBlock || block.defaultBlockState().getFluidState().isSource())) no = "no water or lava aboard";
        if (no != null) {
            p.displayClientMessage(Component.literal("Not there: " + no + "."), true);
            return;
        }
        Direction looking = localFacing(e, p);
        BlockState st = placement(block, face, looking);
        if (st == null) {
            p.displayClientMessage(Component.literal("That does not stand there."), true);
            return;
        }
        // A bed's head and a door's top half go in with it.
        Long second = null;
        BlockState secondState = null;
        if (block instanceof BedBlock) {
            Direction f = st.getValue(BedBlock.FACING);
            long k2 = ShipDesign.pack(a + f.getStepX(), b + f.getStepZ(), y);
            if (room(plan, cells, a + f.getStepX(), b + f.getStepZ(), y) != null) {
                p.displayClientMessage(Component.literal("No room for the bed's head there."), true);
                return;
            }
            second = k2;
            secondState = st.setValue(BedBlock.PART, BedPart.HEAD);
        } else if (block instanceof DoorBlock) {
            long k2 = ShipDesign.pack(a, b, y + 1);
            if (room(plan, cells, a, b, y + 1) != null) {
                p.displayClientMessage(Component.literal("No room for the door there."), true);
                return;
            }
            second = k2;
            secondState = st.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER);
        }
        s.built.put(key, st);
        s.unbuilt.remove(key);
        if (second != null) {
            s.built.put(second, secondState);
            s.unbuilt.remove(second);
        }
        if (bi.getBlock() instanceof EntityBlock && held.has(net.minecraft.core.component.DataComponents.CONTAINER)) {
            // A shulker box or a chest carried full: what is in it goes aboard with it.
            CompoundTag t = new CompoundTag();
            ListTag items = new ListTag();
            int slot = 0;
            for (ItemStack it : held.get(net.minecraft.core.component.DataComponents.CONTAINER).nonEmptyItems()) {
                CompoundTag one = (CompoundTag) it.save(level.registryAccess());
                one.putByte("Slot", (byte) slot++);
                items.add(one);
            }
            t.put("Items", items);
            s.stowed.put(key, t);
        }
        if (!p.getAbilities().instabuild) held.shrink(1);
        net.minecraft.world.level.block.SoundType snd = st.getSoundType();
        level.playSound(null, e.getX(), e.getY() + y, e.getZ(), snd.getPlaceSound(), SoundSource.BLOCKS, (snd.getVolume() + 1F) / 2F, snd.getPitch() * 0.8F);
        changed(level, s);
    }

    /** Why this place of hers will not take a block ("" never; null if it will). */
    @Nullable
    static String room(ShipDesign.Plan plan, Map<Long, ShipDesign.Cell> cells, int a, int b, int y) {
        int bottom = Integer.MAX_VALUE;
        for (int yy = plan.minY; yy <= plan.maxY; yy++) {
            ShipDesign.Cell c = cells.get(ShipDesign.pack(a, b, yy));
            if (c == null) continue;
            ShipDesign.Role r = c.role();
            if (r == ShipDesign.Role.KEEL || r == ShipDesign.Role.FRAME || r == ShipDesign.Role.HULL || r == ShipDesign.Role.DECK) bottom = Math.min(bottom, yy);
        }
        if (bottom == Integer.MAX_VALUE) return "that is overboard";
        if (y > plan.maxY + 1 || y < bottom) return "that is off her";
        ShipDesign.Cell here = cells.get(ShipDesign.pack(a, b, y));
        if (here != null && here.role() != ShipDesign.Role.AIR && !here.state().canBeReplaced()) return "something of hers is there";
        return null;
    }

    /** Which way the player faces, in her frame. */
    static Direction localFacing(ShipEntity e, Player p) {
        Vec3 look = p.getViewVector(1F);
        Vec3 l = DeckWalk.toLocal(0, 0, 0, e.heading(), new Vec3(look.x, 0, look.z));
        return Direction.getNearest(l.x, 0, l.z);
    }

    /** The block as it is set against this face, the player looking this way (her frame), or null if it cannot stand so. */
    @Nullable
    static BlockState placement(Block block, Direction face, Direction looking) {
        BlockState st = block.defaultBlockState();
        if (block instanceof TorchBlock && !(block instanceof WallTorchBlock)) {
            if (face == Direction.DOWN) return null;
            if (face != Direction.UP) {
                Block wall = block == Blocks.SOUL_TORCH ? Blocks.SOUL_WALL_TORCH : block == Blocks.REDSTONE_TORCH ? Blocks.REDSTONE_WALL_TORCH : Blocks.WALL_TORCH;
                return wall.defaultBlockState().setValue(WallTorchBlock.FACING, face);
            }
            return st;
        }
        if (block instanceof LanternBlock) return st.setValue(LanternBlock.HANGING, face == Direction.DOWN);
        if (block instanceof LadderBlock) return face.getAxis().isHorizontal() ? st.setValue(LadderBlock.FACING, face) : null;
        if (st.hasProperty(BlockStateProperties.WATERLOGGED)) st = st.setValue(BlockStateProperties.WATERLOGGED, false);
        if (block instanceof BedBlock) return st.setValue(BedBlock.FACING, looking).setValue(BedBlock.PART, BedPart.FOOT);
        if (block instanceof ChestBlock || block instanceof net.minecraft.world.level.block.AbstractFurnaceBlock) {
            return st.setValue(BlockStateProperties.HORIZONTAL_FACING, looking.getOpposite());
        }
        if (block instanceof BarrelBlock) return st.setValue(BarrelBlock.FACING, face);
        if (block instanceof TrapDoorBlock) {
            return st.setValue(TrapDoorBlock.FACING, face.getAxis().isHorizontal() ? face : looking.getOpposite())
                .setValue(TrapDoorBlock.HALF, face == Direction.DOWN ? net.minecraft.world.level.block.state.properties.Half.TOP : net.minecraft.world.level.block.state.properties.Half.BOTTOM);
        }
        if (st.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) st = st.setValue(BlockStateProperties.HORIZONTAL_FACING, looking);
        else if (st.hasProperty(BlockStateProperties.FACING)) st = st.setValue(BlockStateProperties.FACING, face);
        if (st.hasProperty(BlockStateProperties.AXIS)) st = st.setValue(BlockStateProperties.AXIS, face.getAxis());
        if (st.hasProperty(BlockStateProperties.HALF) && face == Direction.DOWN) st = st.setValue(BlockStateProperties.HALF, net.minecraft.world.level.block.state.properties.Half.TOP);
        if (st.hasProperty(BlockStateProperties.SLAB_TYPE) && face == Direction.DOWN) st = st.setValue(BlockStateProperties.SLAB_TYPE, net.minecraft.world.level.block.state.properties.SlabType.TOP);
        return st;
    }

    /** A fitting of hers, or a block put aboard, taken off into the player's hands (its contents with it). */
    static void take(ServerLevel level, ServerPlayer p, ShipEntity e, Ships.Ship s, ShipDesign.Cell c) {
        ShipDesign.Cell base = ShipDesign.of(s.kind, s.colour).byKey().get(c.key());
        boolean added = base == null || base.role() == ShipDesign.Role.AIR;
        if (!added && !removable(base)) {
            p.displayClientMessage(Component.literal("That is part of her frame: it does not come off."), true);
            return;
        }
        BlockState st = c.state();
        if (st.getBlock() instanceof ShipWheelBlock) {
            p.displayClientMessage(Component.literal("Her wheel stays where it is."), true);
            return;
        }
        drop(level, p, st, c.key(), s);
        // The other half of a bed or a door.
        long other = Long.MIN_VALUE;
        if (st.getBlock() instanceof BedBlock) {
            Direction f = st.getValue(BedBlock.FACING);
            if (st.getValue(BedBlock.PART) == BedPart.HEAD) f = f.getOpposite();
            other = ShipDesign.pack(c.a() + f.getStepX(), c.b() + f.getStepZ(), c.y());
        } else if (st.getBlock() instanceof DoorBlock) {
            other = ShipDesign.pack(c.a(), c.b(), c.y() + (st.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.LOWER ? 1 : -1));
        }
        unset(s, c.key(), added);
        if (other != Long.MIN_VALUE) {
            ShipDesign.Cell o = e.plan().byKey().get(other);
            if (o != null && o.state().getBlock() == st.getBlock()) {
                ShipDesign.Cell ob = ShipDesign.of(s.kind, s.colour).byKey().get(other);
                unset(s, other, ob == null || ob.role() == ShipDesign.Role.AIR);
            }
        }
        net.minecraft.world.level.block.SoundType snd = st.getSoundType();
        level.playSound(null, e.getX(), e.getY() + c.y(), e.getZ(), snd.getBreakSound(), SoundSource.BLOCKS, (snd.getVolume() + 1F) / 2F, snd.getPitch() * 0.8F);
        changed(level, s);
    }

    private static void unset(Ships.Ship s, long key, boolean added) {
        if (added) s.built.remove(key);
        else {
            s.built.remove(key);
            s.unbuilt.add(key);
        }
        s.stowed.remove(key);
    }

    /** The block into his hands (or at his feet), and whatever was in it. */
    private static void drop(ServerLevel level, ServerPlayer p, BlockState st, long key, Ships.Ship s) {
        if (!p.getAbilities().instabuild) give(p, new ItemStack(st.getBlock().asItem()));
        CompoundTag kept = s.stowed.get(key);
        if (kept != null) {
            net.minecraft.core.NonNullList<ItemStack> items = net.minecraft.core.NonNullList.withSize(54, ItemStack.EMPTY);
            ContainerHelper.loadAllItems(kept, items, level.registryAccess());
            for (ItemStack it : items) if (!it.isEmpty()) give(p, it);
        }
    }

    private static void give(ServerPlayer p, ItemStack it) {
        if (it.isEmpty()) return;
        if (!p.getInventory().add(it)) p.drop(it, false);
    }

    // ------------------------------------------------------------------ a chest or a barrel of hers, under way

    static void openStore(ServerLevel level, ServerPlayer p, ShipEntity e, Ships.Ship s, long key, BlockState st) {
        Store box = new Store(level, s, e, key);
        p.openMenu(new SimpleMenuProvider((id, inv, pl) -> ChestMenu.threeRows(id, inv, box),
            Component.literal(s.name + ": " + st.getBlock().getName().getString())));
        level.playSound(null, e.getX(), e.getY() + 2, e.getZ(), st.getBlock() instanceof BarrelBlock ? net.minecraft.sounds.SoundEvents.BARREL_OPEN
            : net.minecraft.sounds.SoundEvents.CHEST_OPEN, SoundSource.BLOCKS, 0.6F, 1F);
    }

    /** A chest's or a barrel's twenty-seven places, kept in her books (her stowage) as they change. */
    static final class Store implements Container {
        final ServerLevel level;
        final Ships.Ship ship;
        final ShipEntity entity;
        final long key;
        final net.minecraft.core.NonNullList<ItemStack> items = net.minecraft.core.NonNullList.withSize(27, ItemStack.EMPTY);

        Store(ServerLevel level, Ships.Ship ship, ShipEntity entity, long key) {
            this.level = level;
            this.ship = ship;
            this.entity = entity;
            this.key = key;
            CompoundTag kept = ship.stowed.get(key);
            if (kept != null) ContainerHelper.loadAllItems(kept, items, level.registryAccess());
        }

        @Override public int getContainerSize() { return 27; }
        @Override public boolean isEmpty() { return items.stream().allMatch(ItemStack::isEmpty); }
        @Override public ItemStack getItem(int i) { return items.get(i); }
        @Override public ItemStack removeItem(int i, int n) { ItemStack r = ContainerHelper.removeItem(items, i, n); setChanged(); return r; }
        @Override public ItemStack removeItemNoUpdate(int i) { return ContainerHelper.takeItem(items, i); }
        @Override public void setItem(int i, ItemStack st) { items.set(i, st); setChanged(); }

        @Override
        public void setChanged() {
            CompoundTag t = new CompoundTag();
            ContainerHelper.saveAllItems(t, items, level.registryAccess());
            ship.stowed.put(key, t);
            Ships.dirty();
        }

        @Override
        public boolean stillValid(Player p) {
            return !entity.isRemoved() && entity.plan().byKey().containsKey(key) && (p.getVehicle() == entity || p.distanceToSqr(entity) < 48 * 48);
        }

        @Override public void clearContent() { items.clear(); setChanged(); }
    }

    // ------------------------------------------------------------------ tests

    /** Tests: a block put aboard her under way at (a, b, y) of her frame, as a player's hand would. */
    public static boolean putForTests(ServerLevel level, Ships.Ship s, int a, int b, int y, BlockState st) {
        ShipDesign.Plan plan = s.plan();
        if (room(plan, plan.byKey(), a, b, y) != null) return false;
        s.built.put(ShipDesign.pack(a, b, y), st);
        changed(level, s);
        return true;
    }

    /** Tests: what is kept in her chest at (a, b, y). */
    public static java.util.List<ItemStack> storeForTests(ServerLevel level, Ships.Ship s, int a, int b, int y) {
        ShipEntity e = Ships.entity(level, s);
        Store box = new Store(level, s, e, ShipDesign.pack(a, b, y));
        return new java.util.ArrayList<>(box.items);
    }

    /** Tests: something put into her chest at (a, b, y), as through its screen. */
    public static void stowForTests(ServerLevel level, Ships.Ship s, int a, int b, int y, ItemStack st) {
        ShipEntity e = Ships.entity(level, s);
        Store box = new Store(level, s, e, ShipDesign.pack(a, b, y));
        for (int i = 0; i < box.getContainerSize(); i++) {
            if (box.getItem(i).isEmpty()) {
                box.setItem(i, st);
                return;
            }
        }
    }
}
