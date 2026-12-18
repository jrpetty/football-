package com.jrpetty.mcassistant.item;

import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.CustomModelData;

import java.util.List;

/**
 * [detective] An evidence bag: a paper bag with a red seal and a custody tag. Empty, it is just a bag (made of paper and
 * string). Sealed, it holds one piece of a case's evidence (a weapon, a blood sample, a cast of a boot print, a note, a
 * scrap of cloth, the stolen goods, a forced lock's splinters, a few hairs) and its chain of custody: the case, what it is,
 * where it was found, when, and by whom. Shown to a folk (held, with "Whose is this?") it is a question; handed in at the
 * board it is on the case file. Its picture shows what is in it.
 */
public class EvidenceBagItem extends Item {

    /** The custody tag, under the stack's custom data. */
    public static final String TAG = "mca_evidence";
    /** What can be in one, in the order of its pictures (custom model data 1..8). */
    public static final List<String> KINDS = List.of("weapon", "blood", "cast", "note", "cloth", "goods", "lock", "hair");

    public EvidenceBagItem(Properties properties) {
        super(properties);
    }

    /** A sealed bag of one piece of evidence. */
    public static ItemStack sealed(Item bag, int caseId, int clue, String kind, String what, String where, String by, String when) {
        ItemStack s = new ItemStack(bag);
        CompoundTag t = new CompoundTag();
        t.putInt("case", caseId);
        t.putInt("clue", clue);
        t.putString("kind", kind);
        t.putString("what", what);
        t.putString("where", where);
        t.putString("by", by);
        t.putString("when", when);
        CompoundTag root = new CompoundTag();
        root.put(TAG, t);
        s.set(DataComponents.CUSTOM_DATA, CustomData.of(root));
        int model = KINDS.indexOf(kind) + 1;
        if (model > 0) s.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(model));
        return s;
    }

    /** [crimescene] What the evidence suggests, in words, written on its tag. */
    public static void suggests(ItemStack s, String words) {
        if (words == null || words.isEmpty() || !sealed(s)) return;
        CompoundTag root = s.get(DataComponents.CUSTOM_DATA).copyTag();
        root.getCompound(TAG).putString("suggests", words);
        s.set(DataComponents.CUSTOM_DATA, CustomData.of(root));
    }

    /** The custody tag, or empty for an empty bag. */
    public static CompoundTag tag(ItemStack s) {
        CustomData d = s.get(DataComponents.CUSTOM_DATA);
        return d == null ? new CompoundTag() : d.copyTag().getCompound(TAG);
    }

    public static boolean sealed(ItemStack s) {
        return s.getItem() instanceof EvidenceBagItem && tag(s).contains("case");
    }

    @Override
    public Component getName(ItemStack stack) {
        CompoundTag t = tag(stack);
        if (!t.contains("case")) return super.getName(stack);
        return Component.literal("Evidence: " + t.getString("what"));
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        CompoundTag t = tag(stack);
        if (!t.contains("case")) {
            tooltip.add(Component.literal("Empty. Right-click a clue to bag it.").withStyle(ChatFormatting.GRAY));
            return;
        }
        tooltip.add(Component.literal("Case " + t.getInt("case")).withStyle(ChatFormatting.GOLD));
        tooltip.add(Component.literal("What it is: " + t.getString("what")).withStyle(ChatFormatting.WHITE));
        if (!t.getString("suggests").isEmpty()) tooltip.add(Component.literal("Suggests: " + t.getString("suggests")).withStyle(ChatFormatting.YELLOW));
        tooltip.add(Component.literal("Found: " + t.getString("where")).withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.literal("By: " + t.getString("by")).withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.literal("When: " + t.getString("when")).withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.literal("Hold it and ask a folk \"Whose is this?\"").withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
    }
}
