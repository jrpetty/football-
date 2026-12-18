package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.McAssistantMod;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [battle] The siege works' moving parts, drawn with the game's own display entities: a block (or an item, for a banner)
 * shown at any size and turn, gliding from place to place and turning smoothly between poses on the client. A siege
 * tower is a few dozen of them sharing one origin and one heading (the tower's middle and the way it faces), each with
 * its own offset; the wheels turn as it rolls, the drawbridge swings down. A raised ladder is a column of them swinging up
 * off the ground. Once a thing stands where it is to be climbed, real blocks take the climbing (a ladder, a platform),
 * and the props only show it.
 *
 * <p>Nothing is minted: a prop is only a picture, it holds nothing and drops nothing, and it is never kept with the world
 * (one loaded from disk after a restart is not let in: the siege works lay their props again if they still stand).
 */
@EventBusSubscriber(modid = McAssistantMod.MODID)
public final class SiegeProps {

    private SiegeProps() {}

    /** The tag every prop carries. */
    static final String TAG = "mca_siege_prop";
    /** Props in the world now (the rest, after a restart, are refused). */
    private static final Set<UUID> LIVE = ConcurrentHashMap.newKeySet();

    /** A block shown as a prop: its pose set from a few numbers, again and again. */
    public static final class Block extends Display.BlockDisplay {
        BlockState state;

        public Block(EntityType<?> type, Level level) {
            super(type, level);
        }

        /** Show this block at this pose (in the prop's own frame), easing there over {@code ticks}. */
        void pose(BlockState st, Vector3f translation, Quaternionf rotation, Vector3f scale, int ticks) {
            state = st;
            CompoundTag t = new CompoundTag();
            t.put("block_state", NbtUtils.writeBlockState(st));
            t.put("transformation", transformation(translation, rotation, scale));
            t.putInt("interpolation_duration", ticks);
            t.putInt("start_interpolation", 0);
            readAdditionalSaveData(t);
        }

        /** Lit as the open air over its place is (a prop inside a slope or in the shade of a wall would draw black). */
        void light(int sky, int block) {
            CompoundTag t = new CompoundTag();
            t.put("block_state", NbtUtils.writeBlockState(state));
            CompoundTag b = new CompoundTag();
            b.putInt("sky", Math.max(0, Math.min(15, sky)));
            b.putInt("block", Math.max(0, Math.min(15, block)));
            t.put("brightness", b);
            readAdditionalSaveData(t);
        }

        /** Set once: how far off it is drawn, and how smoothly it glides between places. */
        void setup(int glide) {
            CompoundTag t = new CompoundTag();
            t.put("block_state", NbtUtils.writeBlockState(state));
            t.putInt("teleport_duration", glide);
            t.putFloat("view_range", 2.5F);
            t.putFloat("shadow_radius", 0.0F);
            readAdditionalSaveData(t);
        }
    }

    /** An item shown as a prop (a banner on a tower). */
    public static final class Item extends Display.ItemDisplay {
        ItemStack stack = ItemStack.EMPTY;

        public Item(EntityType<?> type, Level level) {
            super(type, level);
        }

        void pose(ItemStack s, Vector3f translation, Quaternionf rotation, Vector3f scale, int glide) {
            stack = s;
            CompoundTag t = new CompoundTag();
            t.put("item", s.save(registryAccess()));
            t.put("transformation", transformation(translation, rotation, scale));
            t.putInt("teleport_duration", glide);
            t.putFloat("view_range", 2.5F);
            readAdditionalSaveData(t);
        }
    }

    static CompoundTag transformation(Vector3f tr, Quaternionf q, Vector3f s) {
        CompoundTag t = new CompoundTag();
        t.put("translation", floats(tr.x, tr.y, tr.z));
        t.put("left_rotation", floats(q.x, q.y, q.z, q.w));
        t.put("scale", floats(s.x, s.y, s.z));
        t.put("right_rotation", floats(0, 0, 0, 1));
        return t;
    }

    static ListTag floats(float... v) {
        ListTag l = new ListTag();
        for (float f : v) l.add(FloatTag.valueOf(f));
        return l;
    }

    /** A block prop at this origin and heading (yaw), posed in its own frame. */
    static Block block(ServerLevel level, double x, double y, double z, float yaw, BlockState st, Vector3f tr, Quaternionf q, Vector3f scale) {
        Block b = new Block(EntityType.BLOCK_DISPLAY, level);
        b.moveTo(x, y, z, yaw, 0.0F);
        b.pose(st, tr, q, scale, 0);
        b.setup(3);
        lightAt(level, b, BlockPos.containing(x, y, z));
        b.addTag(TAG);
        LIVE.add(b.getUUID());
        level.addFreshEntity(b);
        return b;
    }

    /** Light a prop as the open air a couple of blocks over this place. */
    static void lightAt(ServerLevel level, Block b, BlockPos at) {
        BlockPos p = at.above(2);
        int top = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, p.getX(), p.getZ());
        if (p.getY() < top) p = p.atY(top);
        b.light(level.getBrightness(net.minecraft.world.level.LightLayer.SKY, p), level.getBrightness(net.minecraft.world.level.LightLayer.BLOCK, p));
    }

    /** An item prop (a banner) at this origin and heading. */
    static Item item(ServerLevel level, double x, double y, double z, float yaw, ItemStack s, Vector3f tr, Quaternionf q, Vector3f scale) {
        Item it = new Item(EntityType.ITEM_DISPLAY, level);
        it.moveTo(x, y, z, yaw, 0.0F);
        it.pose(s, tr, q, scale, 3);
        it.addTag(TAG);
        LIVE.add(it.getUUID());
        level.addFreshEntity(it);
        return it;
    }

    /** Take a prop away. */
    static void remove(ServerLevel level, UUID id) {
        LIVE.remove(id);
        Entity e = level.getEntity(id);
        if (e != null) e.discard();
    }

    /** A prop from before a restart is not let back into the world. */
    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent ev) {
        if (ev.getLevel().isClientSide() || !ev.getEntity().getTags().contains(TAG)) return;
        if (!LIVE.contains(ev.getEntity().getUUID())) ev.setCanceled(true);
    }

    /** A rotation about the prop's own x axis (across it), in degrees. */
    static Quaternionf aboutX(float deg) {
        return new Quaternionf().rotateX((float) Math.toRadians(deg));
    }

    static Quaternionf none() {
        return new Quaternionf();
    }

    static Vector3f v(double x, double y, double z) {
        return new Vector3f((float) x, (float) y, (float) z);
    }
}
