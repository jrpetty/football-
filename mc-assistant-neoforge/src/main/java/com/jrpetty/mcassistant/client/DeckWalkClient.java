package com.jrpetty.mcassistant.client;

import com.jrpetty.mcassistant.entity.DeckWalk;
import com.jrpetty.mcassistant.entity.ShipEntity;
import com.jrpetty.mcassistant.net.ShipWalkPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;

/**
 * [harbour] The local player walking a ship's decks under way: his step worked out here at once from his keys (DeckWalk),
 * his place told to the server each tick he moves; put back where the server says if it would not have him there. He turns
 * with her as she comes round.
 */
public final class DeckWalkClient implements ShipEntity.Walker {

    private DeckWalkClient() {}

    public static void install() {
        ShipEntity.WALKER = new DeckWalkClient();
    }

    /** The film rig's walker (CineDev "deckwalk u w"): places on her (her frame) walked to in turn, as a player at the keys would. */
    private static final java.util.ArrayDeque<double[]> ROUTE = new java.util.ArrayDeque<>();

    public static void route(double u, double w) {
        ROUTE.addLast(new double[]{ u, w });
    }

    public static void clearRoute() {
        ROUTE.clear();
    }

    private static int routeTicks;
    private int ship = -1;
    @Nullable private DeckWalk.Walk walk;
    private float seen = -1, heading;
    private int quiet;
    private float helmF, helmS;
    /** [CineDev] the helmsman's keys held by the rig (forward, strafe), or none. */
    @Nullable private static float[] rigKeys;

    public static void rigKeys(@Nullable float[] keys) {
        rigKeys = keys;
    }
    @Nullable private Vec3 told;

    @Override
    public void tick(ShipEntity s) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || p.getVehicle() != s) {
            if (ship == s.getId()) {
                ship = -1;
                walk = null;
            }
            return;
        }
        float[] kept = s.spotTag(p.getUUID());
        if (kept == null) return;
        if (ship != s.getId() || walk == null || kept[3] != seen) {
            // Aboard (or put back): from the server's place.
            ship = s.getId();
            seen = kept[3];
            walk = DeckWalk.Walk.standing(new Vec3(kept[0], kept[1], kept[2]));
            heading = s.heading();
            told = walk.at();
        }
        float dh = Mth.wrapDegrees(s.heading() - heading);
        heading = s.heading();
        if (dh != 0) {
            p.setYRot(p.getYRot() + dh);
            p.setYHeadRot(p.getYHeadRot() + dh);
        }
        boolean free = mc.screen == null;
        float strafe = free ? p.input.leftImpulse : 0, forward = free ? p.input.forwardImpulse : 0;
        float[] rig = rigKeys;
        if (rig != null) {
            forward = rig[0];
            strafe = rig[1];
        }
        if (s.atHelm(p)) {
            // At her helm: the keys steer her (as a boat's), not his feet; sneak leaves the wheel.
            boolean leave = free && p.input.shiftKeyDown;
            if (leave || forward != helmF || strafe != helmS || ++quiet >= 10) {
                quiet = 0;
                helmF = forward;
                helmS = strafe;
                PacketDistributor.sendToServer(new com.jrpetty.mcassistant.net.ShipHelmPayload(s.getId(), forward, strafe, leave));
            }
            return;
        }
        double[] goal = ROUTE.peekFirst();
        if (goal != null && ++routeTicks > 200) {
            ROUTE.pollFirst();                                                  // a place it cannot get to: on to the next
            routeTicks = 0;
            goal = ROUTE.peekFirst();
        }
        if (goal != null) {
            // The rig's walker: turned toward the next place (a few degrees a tick, as a hand on the mouse), and on.
            double du = goal[0] - walk.u(), dw = goal[1] - walk.w();
            if (du * du + dw * dw < 0.09) {
                ROUTE.pollFirst();
                routeTicks = 0;
            } else {
                double hr = Math.toRadians(s.heading());
                double wx = du * Math.cos(hr) - dw * Math.sin(hr), wz = du * Math.sin(hr) + dw * Math.cos(hr);
                float want = (float) Math.toDegrees(Math.atan2(-wx, wz));
                float turn = Mth.clamp(Mth.wrapDegrees(want - p.getYRot()), -9F, 9F);
                p.setYRot(p.getYRot() + turn);
                p.setYHeadRot(p.getYRot());
                strafe = 0;
                forward = Math.abs(turn) > 60 ? 0.2F : 1F;
            }
        }
        boolean jump = free && p.input.jumping, sneak = free && p.input.shiftKeyDown;
        boolean sprint = free && mc.options.keySprint.isDown() && forward > 0 && !sneak;
        double speed = p.getAttributeBaseValue(Attributes.MOVEMENT_SPEED);
        walk = DeckWalk.step(DeckWalk.hull(s.plan()), walk, strafe, forward, jump, sneak, sprint, p.getYRot(), s.heading(), speed);
        Vec3 at = walk.at();
        if (told == null || told.distanceToSqr(at) > 1.0E-6 || ++quiet >= 20) {
            quiet = 0;
            told = at;
            PacketDistributor.sendToServer(new ShipWalkPayload(s.getId(), (float) at.x, (float) at.y, (float) at.z));
        }
    }

    @Nullable
    @Override
    public Vec3 spot(ShipEntity s, Entity rider) {
        Minecraft mc = Minecraft.getInstance();
        if (rider != mc.player || ship != s.getId() || walk == null) return null;
        return walk.at();
    }
}
