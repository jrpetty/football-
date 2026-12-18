package com.jrpetty.mcassistant.entity;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;

/**
 * [sportfix] What a folk carries put by for a game, and handed back after it. A footballer ran about with its pickaxe in its
 * fist and a golfer swung its hoe: the work tool stays in the hand all day, and the games never took it off. Now, going out
 * to play (a match, a game on the court, a round of golf, the referee's whistle), its hands are emptied (the golfer's club
 * and the basketball are drawn in them as the play wants: FolkActionLayer, BasketballEntity.carried), and for the football
 * and the basketball its hat or helmet comes off too, so its side's bib reads at a glance.
 *
 * <p>Nothing is minted or lost: each thing is moved, not copied, into a mark kept on the folk itself (saved with it, so a
 * restart or an unloaded chunk mid-match loses nothing), and moved back at the final whistle into the hand or onto the head
 * it came from; a hand that has taken up something meanwhile gets it into its pack instead, and a full pack drops it at its
 * feet. A folk out of every game with something still put by (the server stopped mid-match) gets it back on its next tick;
 * one that dies with something put by has it back first, to fall with the rest of its things.
 */
public final class SportHands {

    private SportHands() {}

    /** The mark on the folk (its persistent data): the slots' things, by slot. */
    static final String KEY = "mca_sport_put_by";
    private static final EquipmentSlot[] HANDS = { EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND };

    /** Out to play: its hands emptied, and with {@code head} its hat or helmet off, each thing kept on it. */
    public static void putBy(VillageFolkEntity f, boolean head) {
        if (f.level().isClientSide) return;
        for (EquipmentSlot slot : HANDS) stash(f, slot);
        if (head) stash(f, EquipmentSlot.HEAD);
    }

    /** Every tick of the play: anything that came back into its hands (a goal of its own that reached for its tool) put by again. */
    public static void keepClear(VillageFolkEntity f) {
        if (f.getMainHandItem().isEmpty() && f.getOffhandItem().isEmpty()) return;
        putBy(f, false);
    }

    /** Is anything of this folk's put by now? */
    public static boolean holding(VillageFolkEntity f) {
        return f.getPersistentData().contains(KEY);
    }

    private static void stash(VillageFolkEntity f, EquipmentSlot slot) {
        ItemStack s = f.getItemBySlot(slot);
        if (s.isEmpty()) return;
        CompoundTag data = f.getPersistentData();
        CompoundTag kept = data.getCompound(KEY);
        String key = slot.getName();
        if (kept.contains(key)) {
            // Something of this slot is put by already (it took up another thing mid-game): this one into its pack, or it keeps it.
            ItemStack left = f.insertItem(s);
            if (left.getCount() == s.getCount()) return;
            f.setItemSlot(slot, left);
            return;
        }
        kept.put(key, s.save(f.registryAccess()));
        data.put(KEY, kept);
        f.setItemSlot(slot, ItemStack.EMPTY);
    }

    /** Back from the game: each thing put by back where it was (a hand full by now: into its pack; a full pack: at its feet). */
    public static void handBack(VillageFolkEntity f) {
        if (f.level().isClientSide) return;
        CompoundTag data = f.getPersistentData();
        if (!data.contains(KEY)) return;
        CompoundTag kept = data.getCompound(KEY);
        data.remove(KEY);
        for (String key : kept.getAllKeys()) {
            ItemStack s = ItemStack.parseOptional(f.registryAccess(), kept.getCompound(key));
            if (s.isEmpty()) continue;
            EquipmentSlot slot;
            try {
                slot = EquipmentSlot.byName(key);
            } catch (IllegalArgumentException e) {
                slot = null;
            }
            if (slot != null && f.getItemBySlot(slot).isEmpty()) {
                f.setItemSlot(slot, s);
                continue;
            }
            ItemStack left = f.insertItem(s);
            if (!left.isEmpty()) f.spawnAtLocation(left);
        }
    }

    /** Tests: what is put by, in a line ("mainhand=iron_pickaxe head=iron_helmet"), or "" for nothing. */
    public static String keptForTests(VillageFolkEntity f) {
        CompoundTag kept = f.getPersistentData().getCompound(KEY);
        StringBuilder b = new StringBuilder();
        for (String key : kept.getAllKeys()) {
            ItemStack s = ItemStack.parseOptional(f.registryAccess(), kept.getCompound(key));
            if (b.length() > 0) b.append(' ');
            b.append(key).append('=').append(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(s.getItem()).getPath());
        }
        return b.toString();
    }
}
