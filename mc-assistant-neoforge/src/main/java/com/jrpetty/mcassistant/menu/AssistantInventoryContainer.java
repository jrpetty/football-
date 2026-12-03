package com.jrpetty.mcassistant.menu;

import com.jrpetty.mcassistant.entity.AssistantEntity;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * A Container view over the assistant so the player can manage it through a
 * menu: slots 0..pack-1 are its pack (36, a player's: 27 and a hotbar row; a
 * Player AI Assistant's 27), and the 6 after are its worn equipment (helmet,
 * chestplate, leggings, boots, main hand, off hand).
 * Writes go straight onto the live entity, so armor and held tools take effect
 * (and render) immediately.
 */
public class AssistantInventoryContainer implements Container {

    /** [pack36] The usual pack (AssistantEntity.INVENTORY_SIZE) and the whole, for a menu that has no entity to ask. */
    public static final int BACKPACK = AssistantEntity.INVENTORY_SIZE;
    public static final int EQUIP = 6;
    public static final int SIZE = BACKPACK + EQUIP;

    // The menu slots after the pack map to these equipment slots, in order.
    public static final EquipmentSlot[] EQUIPMENT = {
        EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
        EquipmentSlot.FEET, EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND,
    };

    private final AssistantEntity assistant;
    private final int pack;

    public AssistantInventoryContainer(AssistantEntity assistant) {
        this.assistant = assistant;
        this.pack = assistant.getInventoryItems().size();
    }

    /** How many of its slots are pack (the rest, {@link #EQUIP}, are what it wears and holds). */
    public int pack() {
        return pack;
    }

    private boolean isEquip(int slot) {
        return slot >= pack && slot < pack + EQUIP;
    }

    private EquipmentSlot equipSlot(int slot) {
        return EQUIPMENT[slot - pack];
    }

    @Override
    public int getContainerSize() {
        return pack + EQUIP;
    }

    @Override
    public boolean isEmpty() {
        for (int i = 0; i < getContainerSize(); i++) {
            if (!getItem(i).isEmpty()) return false;
        }
        return true;
    }

    @Override
    public ItemStack getItem(int slot) {
        if (isEquip(slot)) return assistant.getItemBySlot(equipSlot(slot));
        if (slot >= 0 && slot < pack) return assistant.getInventoryItems().get(slot);
        return ItemStack.EMPTY;
    }

    @Override
    public ItemStack removeItem(int slot, int amount) {
        ItemStack current = getItem(slot);
        if (current.isEmpty() || amount <= 0) return ItemStack.EMPTY;
        ItemStack taken = current.split(amount);
        setItem(slot, current.isEmpty() ? ItemStack.EMPTY : current);
        setChanged();
        return taken;
    }

    @Override
    public ItemStack removeItemNoUpdate(int slot) {
        ItemStack current = getItem(slot);
        setItem(slot, ItemStack.EMPTY);
        return current;
    }

    @Override
    public void setItem(int slot, ItemStack stack) {
        if (isEquip(slot)) {
            assistant.setItemSlot(equipSlot(slot), stack);
        } else if (slot >= 0 && slot < pack) {
            assistant.getInventoryItems().set(slot, stack);
        }
    }

    @Override
    public int getMaxStackSize() {
        return 64;
    }

    @Override
    public void setChanged() {
        // Live entity — nothing to persist here; NBT save handles durability.
    }

    @Override
    public boolean stillValid(Player player) {
        // A settlement's people can be looked at by anybody — that is what
        // right-clicking one is for. Looking is all it allows: the menu makes
        // every slot read-only for anyone but the owner.
        return assistant.isAlive() && (assistant.isOwner(player) || assistant.openToAnyone())
            && player.distanceToSqr(assistant) <= 64.0;
    }

    @Override
    public void clearContent() {
        for (int i = 0; i < getContainerSize(); i++) setItem(i, ItemStack.EMPTY);
    }
}
