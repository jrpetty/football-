package com.jrpetty.mcassistant.item;

import com.jrpetty.mcassistant.entity.BasketballEntity;
import com.jrpetty.mcassistant.entity.GolfBallEntity;
import com.jrpetty.mcassistant.entity.SportBall;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gameevent.GameEvent;

import java.util.List;

/**
 * [sports6] A basketball or a golf ball in the hand: right-click the ground to set it down, and it is a ball in the world
 * (BasketballEntity, GolfBallEntity). A golf ball set down is the setter's own (teed up for its next stroke).
 */
public class SportBallItem extends Item {

    public enum Kind { BASKETBALL, GOLF }

    private final Kind kind;

    public SportBallItem(Item.Properties properties, Kind kind) {
        super(properties);
        this.kind = kind;
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        Level level = ctx.getLevel();
        if (!(level instanceof ServerLevel server)) return InteractionResult.SUCCESS;
        BlockPos at = ctx.getClickedPos();
        Direction face = ctx.getClickedFace();
        BlockPos spot = level.getBlockState(at).getCollisionShape(level, at).isEmpty() ? at : at.relative(face);
        ItemStack held = ctx.getItemInHand();
        Player p = ctx.getPlayer();
        double x = ctx.getClickLocation().x, z = ctx.getClickLocation().z;
        if (face != Direction.UP) { x = spot.getX() + 0.5; z = spot.getZ() + 0.5; }
        SportBall ball = kind == Kind.BASKETBALL
            ? BasketballEntity.setDown(server, x, spot.getY() + 0.02, z, held.copyWithCount(1), null)
            : GolfBallEntity.setDown(server, x, spot.getY() + 0.01, z, held.copyWithCount(1), p == null ? null : p.getUUID(), null);
        if (ball == null) return InteractionResult.FAIL;
        level.playSound(null, spot, kind == Kind.GOLF ? SoundEvents.STONE_BUTTON_CLICK_ON : SoundEvents.WOOL_PLACE, SoundSource.PLAYERS, 0.6F, 1.2F);
        level.gameEvent(p, GameEvent.ENTITY_PLACE, spot);
        if (p == null || !p.getAbilities().instabuild) held.shrink(1);
        return InteractionResult.CONSUME;
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext ctx, List<Component> lines, TooltipFlag flag) {
        if (kind == Kind.BASKETBALL) {
            lines.add(Component.literal("Set it down, then right-click it to take it up and dribble.").withStyle(ChatFormatting.GRAY));
            lines.add(Component.literal("Hold use to charge a shot; punch to pass. Sneak and right-click to pick it up.").withStyle(ChatFormatting.GRAY));
        } else {
            lines.add(Component.literal("Set it down: your ball, teed up.").withStyle(ChatFormatting.GRAY));
            lines.add(Component.literal("Hold use on it with a club in hand to charge the swing.").withStyle(ChatFormatting.GRAY));
        }
    }
}
