package com.jrpetty.mcassistant.item;

import com.jrpetty.mcassistant.entity.GolfBallEntity;
import com.jrpetty.mcassistant.sport.Aim;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import java.util.List;
import java.util.Locale;

/**
 * [sports6] A golf club: the driver, the iron, the wedge or the putter (Aim.Club: its loft, the speed it gives the ball, the
 * backspin). Look at your ball with it in hand and hold the use key: the swing is charged (the power bar), and let go it
 * is struck the way you face (SportControls; a step to either side as you let go puts a fade or a draw on it). A quick
 * right-click with nothing charged swings at the nearest ball of yours at your feet, at an easy power. It wears with use.
 */
public class GolfClubItem extends Item {

    private final Aim.Club club;

    public GolfClubItem(Item.Properties properties, Aim.Club club) {
        super(properties);
        this.club = club;
    }

    public Aim.Club club() {
        return club;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack held = player.getItemInHand(hand);
        if (level.isClientSide || !(player instanceof ServerPlayer sp)) return InteractionResultHolder.success(held);
        GolfBallEntity ball = nearestOwn(sp);
        if (ball == null) return InteractionResultHolder.pass(held);
        ball.playerSwing(sp, club, club == Aim.Club.PUTTER ? 0.3 : 0.6, sp.getYRot(), 0.0);
        held.hurtAndBreak(1, sp, net.minecraft.world.entity.EquipmentSlot.MAINHAND);
        return InteractionResultHolder.consume(held);
    }

    /** The player's own ball (or anybody's teed-up ball) lying within reach. */
    public static GolfBallEntity nearestOwn(ServerPlayer p) {
        GolfBallEntity best = null;
        double bd = 3.2 * 3.2;
        for (GolfBallEntity b : p.level().getEntitiesOfClass(GolfBallEntity.class, p.getBoundingBox().inflate(3.5))) {
            if (b.golfer() != null && !b.golfer().equals(p.getUUID())) continue;
            double d = b.distanceToSqr(p);
            if (d < bd) { bd = d; best = b; }
        }
        return best;
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext ctx, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.literal(String.format(Locale.ROOT, "Loft %.0f degrees; %s.", club.loft, switch (club) {
            case DRIVER -> "off the tee, the longest";
            case IRON -> "from the fairway, a long approach";
            case WEDGE -> "high and short, out of the sand or the rough";
            case PUTTER -> "on the green, a roll";
        })).withStyle(ChatFormatting.GRAY));
        lines.add(Component.literal("Look at your ball, hold use to charge, let go to swing.").withStyle(ChatFormatting.GRAY));
    }
}
