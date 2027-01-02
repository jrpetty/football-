package com.jrpetty.mcassistant.item;

import com.jrpetty.mcassistant.entity.SportsStage;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;

import java.util.List;

/**
 * [sports6] A venue kit, for creative play only: right-click the ground and a whole venue is put down there at once, the
 * ground levelled round it (entity/SportsStage), facing the way you face: a caged five-a-side pitch, a full-size pitch, a
 * basketball court, a golf hole, or a nine-hole course. Never made and never sold, only in the creative tab; in survival
 * the town builds its pitches, its court and its course itself, out of its own stores (entity/SportVenues).
 */
public class VenueKitItem extends Item {

    public enum Venue {
        FIVE_A_SIDE("a caged five-a-side pitch"),
        FULL_PITCH("a full-size football pitch"),
        BALL_COURT("a basketball court"),
        GOLF_HOLE("a golf hole"),
        GOLF_COURSE("a nine-hole golf course");

        public final String words;

        Venue(String words) {
            this.words = words;
        }
    }

    private final Venue venue;

    public VenueKitItem(Item.Properties properties, Venue venue) {
        super(properties);
        this.venue = venue;
    }

    public Venue venue() {
        return venue;
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        Player p = ctx.getPlayer();
        if (!(ctx.getLevel() instanceof ServerLevel level)) return InteractionResult.SUCCESS;
        if (p == null || !p.getAbilities().instabuild && !p.hasPermissions(2)) {
            if (p != null) p.displayClientMessage(Component.literal("A venue kit is for creative play only."), true);
            return InteractionResult.FAIL;
        }
        Direction facing = p.getDirection();
        String done = SportsStage.place(level, venue, ctx.getClickedPos().above(), facing, p);
        p.displayClientMessage(Component.literal(done), false);
        return InteractionResult.CONSUME;
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext ctx, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.literal("Creative only: right-click the ground to put down " + venue.words + ".").withStyle(ChatFormatting.GOLD));
        lines.add(Component.literal("It levels the ground round it and faces the way you face.").withStyle(ChatFormatting.GRAY));
    }
}
