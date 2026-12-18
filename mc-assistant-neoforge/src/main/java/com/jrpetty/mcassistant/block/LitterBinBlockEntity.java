package com.jrpetty.mcassistant.block;

import com.jrpetty.mcassistant.item.StreetItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.Container;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * [social] What is in a litter bin: nine slots of whatever was dropped in, real things (a bottle, a bowl), never made from
 * nothing and never thrown away: the streets' hand empties them into the stores (entity/StreetAmenities.empty). A hopper
 * may draw from it like any box.
 */
public class LitterBinBlockEntity extends BlockEntity implements Container {

    public static final int SIZE = 9;

    private final NonNullList<ItemStack> items = NonNullList.withSize(SIZE, ItemStack.EMPTY);

    public LitterBinBlockEntity(BlockPos pos, BlockState st) {
        super(StreetItems.LITTER_BIN_BE.get(), pos, st);
    }

    /** Dropped in: as much of it as there is room for; what is left over. */
    public ItemStack drop(ItemStack s) {
        for (int i = 0; i < SIZE && !s.isEmpty(); i++) {
            ItemStack in = items.get(i);
            if (in.isEmpty()) {
                items.set(i, s.copy());
                s.setCount(0);
            } else if (ItemStack.isSameItemSameComponents(in, s) && in.getCount() < in.getMaxStackSize()) {
                int n = Math.min(s.getCount(), in.getMaxStackSize() - in.getCount());
                in.grow(n);
                s.shrink(n);
            }
        }
        setChanged();
        return s;
    }

    /** Everything in it, taken out (the bin emptied). */
    public List<ItemStack> empty() {
        List<ItemStack> out = new ArrayList<>();
        for (int i = 0; i < SIZE; i++) {
            if (!items.get(i).isEmpty()) out.add(items.get(i));
            items.set(i, ItemStack.EMPTY);
        }
        setChanged();
        return out;
    }

    /** How many things are in it. */
    public int count() {
        int n = 0;
        for (ItemStack s : items) n += s.getCount();
        return n;
    }

    /** "3 Glass Bottle, 1 Bowl". */
    public String words() {
        Map<String, Integer> by = new LinkedHashMap<>();
        for (ItemStack s : items) if (!s.isEmpty()) by.merge(s.getHoverName().getString(), s.getCount(), Integer::sum);
        List<String> out = new ArrayList<>();
        for (Map.Entry<String, Integer> e : by.entrySet()) out.add(e.getValue() + " " + e.getKey());
        return String.join(", ", out);
    }

    /** How full it looks, 0 to 3, by the slots used. */
    int fill() {
        int used = 0;
        for (ItemStack s : items) if (!s.isEmpty()) used++;
        return used == 0 ? 0 : used <= 3 ? 1 : used <= 6 ? 2 : 3;
    }

    @Override
    public void setChanged() {
        super.setChanged();
        if (level != null && !level.isClientSide) {
            BlockState st = getBlockState();
            if (st.hasProperty(LitterBinBlock.FILL) && st.getValue(LitterBinBlock.FILL) != fill()) {
                level.setBlock(worldPosition, st.setValue(LitterBinBlock.FILL, fill()), Block.UPDATE_CLIENTS);
            }
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.saveAdditional(tag, reg);
        ContainerHelper.saveAllItems(tag, items, reg);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.loadAdditional(tag, reg);
        items.clear();
        ContainerHelper.loadAllItems(tag, items, reg);
    }

    // ------------------------------------------------------------------ a box like any other

    @Override
    public int getContainerSize() {
        return SIZE;
    }

    @Override
    public boolean isEmpty() {
        for (ItemStack s : items) if (!s.isEmpty()) return false;
        return true;
    }

    @Override
    public ItemStack getItem(int slot) {
        return items.get(slot);
    }

    @Override
    public ItemStack removeItem(int slot, int n) {
        ItemStack out = ContainerHelper.removeItem(items, slot, n);
        if (!out.isEmpty()) setChanged();
        return out;
    }

    @Override
    public ItemStack removeItemNoUpdate(int slot) {
        return ContainerHelper.takeItem(items, slot);
    }

    @Override
    public void setItem(int slot, ItemStack s) {
        items.set(slot, s);
        setChanged();
    }

    @Override
    public boolean stillValid(Player p) {
        return Container.stillValidBlockEntity(this, p);
    }

    @Override
    public void clearContent() {
        items.clear();
        setChanged();
    }
}
