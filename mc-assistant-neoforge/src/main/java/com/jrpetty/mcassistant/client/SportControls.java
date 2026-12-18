package com.jrpetty.mcassistant.client;

import com.jrpetty.mcassistant.McAssistantMod;
import com.jrpetty.mcassistant.entity.BasketballEntity;
import com.jrpetty.mcassistant.entity.FootballEntity;
import com.jrpetty.mcassistant.entity.GolfBallEntity;
import com.jrpetty.mcassistant.entity.SportBall;
import com.jrpetty.mcassistant.item.GolfClubItem;
import com.jrpetty.mcassistant.net.SportSwingPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;

/**
 * [sports6] The player's strike, charged: look at a football (or hold a basketball, or look at your golf ball with a club in
 * hand) and hold the use key; a power bar fills under the crosshair (full in a second and a third, and held there); let go
 * and the ball is struck that hard the way you look (SportSwingPayload; the server checks it again). Stepping left or right
 * as you let go curls it (a football's sidespin, a golf ball's fade or draw); crouched, a football is chipped. A quick click
 * is a tap, a pass, a soft putt.
 *
 * <p>And the golfer's card at the top of the screen while a round is under way: each hole played, its par and the strokes,
 * the total against par, and this hole's strokes so far (entity/Golf).
 */
@EventBusSubscriber(modid = McAssistantMod.MODID, value = Dist.CLIENT)
public final class SportControls {

    private SportControls() {}

    /** Ticks to full power. */
    static final int FULL = 26;
    private static int charging = -1, ball = -1;
    private static String what = "";
    @Nullable private static String card;
    private static long cardAt;

    /** The strike's power for so many ticks charged: eased in, full at {@link #FULL}. */
    public static float power(int ticks) {
        float t = Math.min(1.0F, ticks / (float) FULL);
        return 0.06F + 0.94F * t * t * (3 - 2 * t);
    }

    /** What the use key would strike now: the ball, and what it is ("Kick", "Shot", "Swing: iron"), or null for nothing. */
    @Nullable
    static Object[] target(Minecraft mc) {
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null || mc.screen != null || p.isSpectator()) return null;
        for (BasketballEntity b : mc.level.getEntitiesOfClass(BasketballEntity.class, p.getBoundingBox().inflate(3.0))) {
            if (b.holder() == p) return new Object[]{ b, "Shot" };
        }
        boolean club = p.getMainHandItem().getItem() instanceof GolfClubItem;
        HitResult hit = mc.hitResult;
        if (hit instanceof EntityHitResult eh && eh.getEntity() instanceof SportBall sb && sb.distanceToSqr(p) < 4.5 * 4.5) {
            if (sb instanceof FootballEntity) return new Object[]{ sb, "Kick" };
            if (sb instanceof GolfBallEntity && club) return new Object[]{ sb, "Swing: " + ((GolfClubItem) p.getMainHandItem().getItem()).club().word };
        }
        if (club) {
            GolfBallEntity best = null;
            double bd = 3.2 * 3.2;
            for (GolfBallEntity g : mc.level.getEntitiesOfClass(GolfBallEntity.class, p.getBoundingBox().inflate(3.5))) {
                if (g.golfer() != null && !g.golfer().equals(p.getUUID())) continue;
                double d = g.distanceToSqr(p);
                if (d < bd && p.getXRot() > 20) { bd = d; best = g; }
            }
            if (best != null) return new Object[]{ best, "Swing: " + ((GolfClubItem) p.getMainHandItem().getItem()).club().word };
        }
        return null;
    }

    @SubscribeEvent
    public static void onInteract(InputEvent.InteractionKeyMappingTriggered e) {
        if (!e.isUseItem()) return;
        Minecraft mc = Minecraft.getInstance();
        Object[] t = target(mc);
        if (t == null) return;
        e.setCanceled(true);
        e.setSwingHand(false);
        if (charging < 0) {
            charging = 0;
            ball = ((Entity) t[0]).getId();
            what = (String) t[1];
        }
    }

    @SubscribeEvent
    public static void onTick(ClientTickEvent.Post e) {
        if (charging < 0) return;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null) {
            charging = -1;
            return;
        }
        if (mc.options.keyUse.isDown()) {
            charging++;
            return;
        }
        float curl = (mc.options.keyLeft.isDown() ? -1.0F : 0.0F) + (mc.options.keyRight.isDown() ? 1.0F : 0.0F);
        try {
            PacketDistributor.sendToServer(new SportSwingPayload(ball, power(charging), p.getYRot(), p.getXRot(), curl, p.isCrouching()));
        } catch (RuntimeException ex) {
            // a server without the mod: nothing to strike
        }
        p.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
        charging = -1;
    }

    /** The golfer's card from the server (entity/Golf.sendCard). */
    public static void card(String c) {
        card = c;
        cardAt = System.currentTimeMillis();
    }

    @SubscribeEvent
    public static void onRenderGui(RenderGuiEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui || mc.player == null) return;
        GuiGraphics g = e.getGuiGraphics();
        Font font = mc.font;
        int w = g.guiWidth(), h = g.guiHeight();
        if (charging >= 0) {
            float pw = power(charging);
            int bw = 82, bx = w / 2 - bw / 2, by = h / 2 + 14;
            g.fill(bx - 1, by - 1, bx + bw + 1, by + 6, 0xA0000000);
            int fillW = (int) (bw * pw);
            int col = pw < 0.5F ? 0xFF6FCF4A : pw < 0.85F ? 0xFFE8C33A : 0xFFE0542F;
            g.fill(bx, by, bx + fillW, by + 5, col);
            g.drawCenteredString(font, what + " " + Math.round(pw * 100) + "%", w / 2, by + 8, 0xFFFFFFFF);
        }
        if (card != null && System.currentTimeMillis() - cardAt < 300_000L) drawCard(g, font, w);
    }

    /** "par,strokes,length;...;now,n": a small card at the top right. */
    static void drawCard(GuiGraphics g, Font font, int w) {
        String[] parts = card.split(";");
        int holes = parts.length - 1, total = 0, par = 0;
        int cw = 14, x0 = w - 8 - (holes + 2) * cw - 34, y0 = 6;
        g.fill(x0 - 4, y0 - 3, w - 4, y0 + 34, 0xB0101810);
        g.drawString(font, "Hole", x0, y0, 0xFFB8E0A0, false);
        g.drawString(font, "Par", x0, y0 + 10, 0xFFB8E0A0, false);
        g.drawString(font, "You", x0, y0 + 20, 0xFFFFFFFF, false);
        for (int i = 0; i < holes; i++) {
            String[] q = parts[i].split(",");
            if (q.length < 2) continue;
            int p = Integer.parseInt(q[0]), s = Integer.parseInt(q[1]);
            par += p;
            total += s;
            int x = x0 + 30 + i * cw;
            g.drawString(font, String.valueOf(i + 1), x, y0, 0xFFB8E0A0, false);
            g.drawString(font, String.valueOf(p), x, y0 + 10, 0xFFB8E0A0, false);
            g.drawString(font, String.valueOf(s), x, y0 + 20, s < p ? 0xFFFFD84A : s == p ? 0xFFFFFFFF : 0xFFE09090, false);
        }
        String[] now = parts[parts.length - 1].split(",");
        int x = x0 + 30 + holes * cw;
        g.drawString(font, "+", x, y0, 0xFFB8E0A0, false);
        g.drawString(font, now.length > 1 ? now[1] : "0", x, y0 + 20, 0xFFFFFFFF, false);
        int diff = total - par;
        g.drawString(font, holes == 0 ? "" : (diff == 0 ? "E" : (diff > 0 ? "+" : "") + diff), x + cw, y0 + 20, 0xFFFFD84A, false);
    }
}
