package com.jrpetty.mcassistant.item;

import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * [wpc-risk] The insurance policy: the paper an insurer hands a player when it takes out cover (entity/Insurance), its terms
 * written on it: the office, what is covered and against what, the sum, the week's premium and the excess. The policy lives
 * in the office's books; the paper is the holder's copy. A blank one (paper, an ink sac and a quill at a bench) is a form
 * nobody has filled in. Use it to read it out.
 */
public class PolicyItem extends Item {

    public static final String TERMS = "mca_policy";

    public PolicyItem(Properties properties) {
        super(properties);
    }

    /** The holder's copy of a policy, as the office wrote it. */
    public static ItemStack of(String town, CompoundTag pol) {
        ItemStack s = new ItemStack(InsuranceItems.INSURANCE_POLICY.get());
        CompoundTag t = new CompoundTag();
        CompoundTag c = new CompoundTag();
        c.putString("town", town);
        c.putInt("id", pol.getInt("id"));
        c.putString("insurer", pol.getString("insurerName"));
        c.putString("holder", pol.getString("holderName"));
        c.putString("cover", pol.getString("cover"));
        c.putString("what", pol.getString("what"));
        c.putInt("sum", pol.getInt("sum"));
        c.putInt("premium", pol.getInt("premium"));
        c.putInt("excess", pol.getInt("excess"));
        c.putLong("since", pol.getLong("since"));
        t.put(TERMS, c);
        s.set(DataComponents.CUSTOM_DATA, CustomData.of(t));
        return s;
    }

    public static CompoundTag termsOf(ItemStack s) {
        return s.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getCompound(TERMS);
    }

    static String cover(String c) {
        return switch (c) {
            case "BUILDING" -> "Buildings: fire, flood, storm and siege damage";
            case "CONTENTS" -> "Contents: burglary, fire and flood";
            case "TRANSIT" -> "Goods in transit";
            default -> "Cover";
        };
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack held = player.getItemInHand(hand);
        if (!level.isClientSide) {
            CompoundTag t = termsOf(held);
            player.displayClientMessage(Component.literal(t.isEmpty() ? "A blank policy form. Nobody's name on it, and nothing covered."
                : "Policy no. " + t.getInt("id") + " with " + t.getString("insurer") + ", " + t.getString("town") + ": " + cover(t.getString("cover")).toLowerCase(java.util.Locale.ROOT)
                    + " on " + t.getString("what") + ". " + t.getInt("sum") + "c of cover, " + t.getInt("premium") + "c a week, excess a tenth of a claim (" + t.getInt("excess")
                    + "c at most). Claims are seen by the office's adjuster. Your policies: the Insurance page, or the bank's counter."), false);
        }
        return InteractionResultHolder.sidedSuccess(held, level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        CompoundTag t = termsOf(stack);
        if (t.isEmpty()) {
            lines.add(Component.literal("A blank form: nothing covered").withColor(0xA89A7A));
            return;
        }
        lines.add(Component.literal(t.getString("insurer") + ", no. " + t.getInt("id")).withColor(0xA89A7A));
        lines.add(Component.literal(cover(t.getString("cover"))).withColor(0x8C8C8C));
        lines.add(Component.literal(t.getString("what")).withColor(0x8C8C8C));
        lines.add(Component.literal(t.getInt("sum") + "c cover · " + t.getInt("premium") + "c/week · excess ≤" + t.getInt("excess") + "c").withColor(0x8C8C8C));
    }
}
