package com.jrpetty.mcassistant.client;

import com.jrpetty.mcassistant.McAssistantMod;
import com.jrpetty.mcassistant.entity.ShipEntity;
import com.jrpetty.mcassistant.entity.ShipFit;
import com.jrpetty.mcassistant.net.ShipActPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * [harbour] A player's hands on a ship under way: a use or a hit aimed at one of her blocks (nearer than anything of the
 * world's) goes to her (ShipFit: put a block aboard, break a fitting off, open a chest, take her wheel) instead of the world.
 */
@EventBusSubscriber(modid = McAssistantMod.MODID, value = Dist.CLIENT)
public final class ShipHandsClient {

    private ShipHandsClient() {}

    @SubscribeEvent
    public static void onInteract(InputEvent.InteractionKeyMappingTriggered e) {
        if (!e.isUseItem() && !e.isAttack()) return;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null) return;
        double reach = e.isAttack() ? p.blockInteractionRange() : p.blockInteractionRange();
        Vec3 eye = p.getEyePosition(), end = eye.add(p.getViewVector(1F).scale(reach));
        ShipEntity best = null;
        ShipFit.Hit hit = null;
        for (ShipEntity s : mc.level.getEntitiesOfClass(ShipEntity.class, p.getBoundingBox().inflate(48))) {
            ShipFit.Hit h = ShipFit.raycast(s, eye, end);
            if (h != null && (hit == null || h.distance() < hit.distance())) {
                hit = h;
                best = s;
            }
        }
        if (hit == null) return;
        HitResult world = mc.hitResult;
        if (world != null && world.getType() != HitResult.Type.MISS && world.getLocation().distanceTo(eye) < hit.distance() - 0.01) return;
        e.setCanceled(true);
        e.setSwingHand(true);
        PacketDistributor.sendToServer(new ShipActPayload(best.getId(), e.isUseItem(), hit.key(), hit.face().get3DDataValue(), e.getHand() == InteractionHand.MAIN_HAND));
    }
}
