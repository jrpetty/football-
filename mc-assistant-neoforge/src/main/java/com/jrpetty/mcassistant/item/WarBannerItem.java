package com.jrpetty.mcassistant.item;

import com.jrpetty.mcassistant.entity.WarBannerOrders;
import com.jrpetty.mcassistant.entity.WarCommand;
import com.jrpetty.mcassistant.net.BattleScreenPayload;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;

/**
 * [battle] The War Banner: a commander's standard on a staff. Used in the air it opens the war screen (the field's map,
 * every company on it, their orders and your own, the town's past wars). With a company chosen on that screen, pointed at
 * a place far off (up to a hundred and twenty blocks: it looks along your sight) it orders that company there: sneaking,
 * "move here"; standing, the archers volley at it (fire arrows if the screen's fire box is ticked) and the rest charge it.
 * Made of a banner, a stick and a gold ingot; any player may carry one, but only a town's leader, a player fighting in a
 * company, or an operator gives orders with it.
 */
public class WarBannerItem extends Item {

    /** How far along the sight it points. */
    static final double REACH = 120.0;

    public WarBannerItem(Properties properties) {
        super(properties);
    }

    /** The company chosen on the screen (kept on the banner). */
    public static String chosen(ItemStack s) {
        CustomData d = s.get(DataComponents.CUSTOM_DATA);
        return d == null ? "" : d.copyTag().getString("company");
    }

    public static boolean fire(ItemStack s) {
        CustomData d = s.get(DataComponents.CUSTOM_DATA);
        return d != null && d.copyTag().getBoolean("fire");
    }

    public static void choose(ItemStack s, String company, boolean fire) {
        CustomData.update(DataComponents.CUSTOM_DATA, s, (CompoundTag t) -> {
            t.putString("company", company);
            t.putBoolean("fire", fire);
        });
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide || !(player instanceof ServerPlayer sp)) return InteractionResultHolder.success(stack);
        String company = chosen(stack);
        if (!company.isEmpty()) {
            // Pointed at a place far off: the order goes there.
            Vec3 eye = sp.getEyePosition(), to = eye.add(sp.getLookAngle().scale(REACH));
            BlockHitResult hit = level.clip(new ClipContext(eye, to, ClipContext.Block.OUTLINE, ClipContext.Fluid.ANY, sp));
            if (hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().distSqr(sp.blockPosition()) > 9) {
                BlockPos at = hit.getBlockPos().above();
                String said = WarBannerOrders.pointed(sp, company, at, sp.isShiftKeyDown(), fire(stack));
                sp.displayClientMessage(Component.literal(said).withStyle(ChatFormatting.GOLD), true);
                sp.getCooldowns().addCooldown(this, 10);
                return InteractionResultHolder.consume(stack);
            }
        }
        PacketDistributor.sendToPlayer(sp, new BattleScreenPayload(WarCommand.screen(sp)));
        return InteractionResultHolder.consume(stack);
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        if (ctx.getPlayer() == null) return InteractionResult.PASS;
        return use(ctx.getLevel(), ctx.getPlayer(), ctx.getHand()).getResult();
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        String c = chosen(stack);
        lines.add(Component.literal(c.isEmpty() ? "Use: the war screen" : "Company " + c + (fire(stack) ? ", fire arrows" : "")
            + ": point and use to order it there (sneak: move)").withStyle(ChatFormatting.GRAY));
    }
}
