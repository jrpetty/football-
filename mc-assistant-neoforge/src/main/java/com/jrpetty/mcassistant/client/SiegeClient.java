package com.jrpetty.mcassistant.client;

import com.jrpetty.mcassistant.McAssistantMod;
import com.jrpetty.mcassistant.entity.siege.SiegeAim;
import com.jrpetty.mcassistant.entity.siege.SiegeEngineEntity;
import com.jrpetty.mcassistant.entity.siege.SiegeRegistry;
import com.jrpetty.mcassistant.entity.siege.SiegeShot;
import com.jrpetty.mcassistant.village.SiegeSpec;
import com.jrpetty.mcassistant.village.SiegeSpec.Engine;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.List;

/**
 * [siege] The siege engines on a client: their renderers; the aim screen opened and kept fresh by the server; the arc the
 * shot will fly drawn in the world while it is aimed (a dotted line of light from the muzzle to a ring where it lands, the
 * ring red when the shot may break nothing there, and a pillar of light over it to find it from far off); the ground
 * shaking under a near impact (and a cannon's blast), and a far crash heard late, as sound travels; and "watch the shot":
 * the camera following a shot this player fired from behind and above, holding on the impact, then back.
 */
@EventBusSubscriber(modid = McAssistantMod.MODID, value = Dist.CLIENT)
public final class SiegeClient {

    private SiegeClient() {}

    /** The shake now (decaying), and the camera following a shot. */
    static float shake;
    static int watchShot = -1;
    @Nullable static Entity cam;
    @Nullable static Entity before;
    @Nullable static CameraType beforeType;
    static int holdAfter;
    static Vec3 lastSeen = Vec3.ZERO;
    static Vec3 lookAt = Vec3.ZERO;

    @EventBusSubscriber(modid = McAssistantMod.MODID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
    public static final class Setup {
        @SubscribeEvent
        public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
            event.registerEntityRenderer(SiegeRegistry.ENGINE.get(), SiegeEngineRenderer::new);
            event.registerEntityRenderer(SiegeRegistry.SHOT.get(), SiegeShotRenderer::new);
        }
    }

    /** The server's word. */
    public static void told(CompoundTag t) {
        Minecraft mc = Minecraft.getInstance();
        switch (t.getString("op")) {
            case "open" -> {
                if (mc.screen instanceof SiegeAimScreen s && s.engineId() == t.getInt("id")) s.heard(t);
                else mc.setScreen(new SiegeAimScreen(t));
            }
            case "state" -> {
                if (mc.screen instanceof SiegeAimScreen s && s.engineId() == t.getInt("id")) s.heard(t);
            }
            case "impact" -> impact(mc, t);
            case "watch" -> {
                watchShot = t.getInt("shot");
                holdAfter = 0;
            }
            default -> { }
        }
    }

    // ------------------------------------------------------------------ shake and echo

    static void impact(Minecraft mc, CompoundTag t) {
        if (mc.player == null || mc.level == null) return;
        double x = t.getDouble("x"), y = t.getDouble("y"), z = t.getDouble("z");
        float w = t.getFloat("w");
        double d = Math.sqrt(mc.player.distanceToSqr(x, y, z));
        if (SiegeClientConfig.shake()) {
            double reach = 24 + 70 * w;
            if (d < reach) shake = (float) Math.max(shake, w * (1 - d / reach) * 1.6 * SiegeClientConfig.shakeStrength());
        }
        if (SiegeClientConfig.echo() && d > 40) {
            // The crash arrives late (the game holds a far sound back by its distance), and a fainter echo off the hills after.
            boolean blast = t.getInt("ammo") == -1 || t.getInt("ammo") == SiegeSpec.Ammo.CANNONBALL.ordinal();
            mc.level.playLocalSound(x, y, z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, (float) Math.min(16, 2 + d / 16), blast ? 0.45F : 0.6F, true);
            mc.level.playLocalSound(x + (d > 0 ? (mc.player.getX() - x) * -0.4 : 0), y + 10, z + (mc.player.getZ() - z) * -0.4,
                SoundEvents.GENERIC_EXPLODE.value(), SoundSource.AMBIENT, (float) Math.min(16, 1 + d / 24), 0.35F, true);
        }
    }

    @SubscribeEvent
    public static void onAngles(ViewportEvent.ComputeCameraAngles e) {
        if (shake <= 0.002F) return;
        Minecraft mc = Minecraft.getInstance();
        float time = (mc.level == null ? 0 : mc.level.getGameTime()) + (float) e.getPartialTick();
        float s = Math.min(shake, 2.5F);
        e.setPitch(e.getPitch() + (float) (Math.sin(time * 2.7) * 1.6 * s));
        e.setYaw(e.getYaw() + (float) (Math.cos(time * 3.3) * 1.2 * s));
        e.setRoll(e.getRoll() + (float) (Math.sin(time * 4.1) * 1.4 * s));
    }

    @SubscribeEvent
    public static void onTick(ClientTickEvent.Post e) {
        shake *= 0.84F;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            stopWatching(mc);
            return;
        }
        follow(mc);
    }

    // ------------------------------------------------------------------ watch the shot

    static void follow(Minecraft mc) {
        if (watchShot < 0) return;
        Entity shot = mc.level.getEntity(watchShot);
        if (cam == null) {
            Entity c = EntityType.MARKER.create(mc.level);
            if (c == null || mc.player == null) {
                watchShot = -1;
                return;
            }
            cam = c;
            before = mc.getCameraEntity();
            beforeType = mc.options.getCameraType();
            Vec3 p = mc.player.getEyePosition();
            cam.setPos(p);
            cam.xo = p.x;
            cam.yo = p.y;
            cam.zo = p.z;
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            mc.setCameraEntity(cam);
        }
        Vec3 target;
        if (shot instanceof SiegeShot s && s.isAlive()) {
            Vec3 v = s.getDeltaMovement();
            Vec3 h = new Vec3(v.x, 0, v.z).normalize();
            lastSeen = s.position();
            lookAt = s.position();
            // Behind and above it, a little off to the side, easing in.
            target = s.position().subtract(h.scale(7.5)).add(0, 3.0, 0).add(new Vec3(-h.z, 0, h.x).scale(2.0));
            holdAfter = 0;
        } else {
            // It has landed: hold back from the impact a moment, then home.
            if (holdAfter++ > 50) {
                stopWatching(mc);
                return;
            }
            target = cam.position();
            lookAt = lastSeen;
        }
        Vec3 now = cam.position();
        Vec3 next = now.add(target.subtract(now).scale(holdAfter == 0 ? 0.45 : 0.0));
        cam.xo = now.x;
        cam.yo = now.y;
        cam.zo = now.z;
        cam.setPos(next);
        Vec3 d = lookAt.subtract(next);
        float yaw = (float) (Mth.atan2(-d.x, d.z) * Mth.RAD_TO_DEG);
        float pitch = (float) (-Mth.atan2(d.y, Math.sqrt(d.x * d.x + d.z * d.z)) * Mth.RAD_TO_DEG);
        cam.yRotO = cam.getYRot();
        cam.xRotO = cam.getXRot();
        cam.setYRot(cam.getYRot() + Mth.wrapDegrees(yaw - cam.getYRot()) * 0.6F);
        cam.setXRot(cam.getXRot() + (pitch - cam.getXRot()) * 0.6F);
    }

    static void stopWatching(Minecraft mc) {
        watchShot = -1;
        if (cam != null) {
            mc.setCameraEntity(before != null && before.isAlive() ? before : mc.player);
            if (beforeType != null) mc.options.setCameraType(beforeType);
        }
        cam = null;
        before = null;
        beforeType = null;
    }

    /** Is the camera following a shot now (the aim screen steps aside)? */
    static boolean watching() {
        return cam != null;
    }

    // ------------------------------------------------------------------ the arc in the world

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        Minecraft mc = Minecraft.getInstance();
        SiegeAimScreen s = mc.screen instanceof SiegeAimScreen a ? a : SiegeAimScreen.lingering();
        if (s == null || mc.level == null) return;
        if (!(mc.level.getEntity(s.engineId()) instanceof SiegeEngineEntity eng) || !eng.kind().throwsShot()) return;
        SiegeAim.Arc arc = SiegeAim.predict(mc.level, eng, s.a(), s.b(), s.yaw(), s.ammo());
        Vec3 camPos = e.getCamera().getPosition();
        PoseStack ps = e.getPoseStack();
        ps.pushPose();
        ps.translate(-camPos.x, -camPos.y, -camPos.z);
        MultiBufferSource.BufferSource buf = mc.renderBuffers().bufferSource();
        VertexConsumer vc = buf.getBuffer(RenderType.debugQuads());
        Matrix4f m = ps.last().pose();
        Vector3f left = e.getCamera().getLeftVector(), up = e.getCamera().getUpVector();
        boolean bad = s.protectedWhy() != null;
        int arcColour = bad ? 0xE04030 : 0xFFD24A;
        float time = (mc.level.getGameTime() % 40 + (float) e.getPartialTick().getGameTimeDeltaPartialTick(false)) / 40.0F;
        List<Vec3> pts = arc.points();
        for (int i = 1; i < pts.size(); i++) {
            Vec3 a = pts.get(i - 1), b = pts.get(i);
            double dist = a.distanceTo(camPos);
            float w = (float) (0.035 + dist * 0.0035);
            // Dashes that run along the arc (every other tick lit, crawling), and a dot at every tick.
            boolean lit = ((i + (int) (time * 4)) / 2) % 2 == 0;
            int alpha = lit ? 0xD0 : 0x60;
            ribbon(vc, m, a, b, left, up, w, (alpha << 24) | arcColour);
            if (i % 2 == 0) dot(vc, m, b, left, up, w * 2.2F, 0xF0000000 | (bad ? 0xFF8070 : 0xFFF0B0));
        }
        if (arc.landing() != null) ring(vc, m, arc.landing(), ringRadius(eng, s), bad, left, up, camPos, time);
        ps.popPose();
        buf.endBatch(RenderType.debugQuads());
    }

    static double ringRadius(SiegeEngineEntity eng, SiegeAimScreen s) {
        SiegeSpec.Ammo a = s.ammo() != null ? s.ammo() : eng.kind().usual();
        return Math.max(0.8, a.radius * (eng.kind() == SiegeSpec.Engine.MANGONEL ? 0.85 : 1.0));
    }

    static void ribbon(VertexConsumer vc, Matrix4f m, Vec3 a, Vec3 b, Vector3f left, Vector3f up, float w, int argb) {
        Vec3 d = b.subtract(a);
        // A flat strip facing the camera as well as a strip can: its width across the line and the view.
        Vector3f dir = new Vector3f((float) d.x, (float) d.y, (float) d.z);
        Vector3f view = new Vector3f(left).cross(up);
        Vector3f side = dir.cross(view, new Vector3f());
        if (side.lengthSquared() < 1e-6) side.set(left);
        side.normalize(w);
        quad(vc, m, a.x - side.x, a.y - side.y, a.z - side.z, a.x + side.x, a.y + side.y, a.z + side.z,
            b.x + side.x, b.y + side.y, b.z + side.z, b.x - side.x, b.y - side.y, b.z - side.z, argb);
    }

    static void dot(VertexConsumer vc, Matrix4f m, Vec3 p, Vector3f left, Vector3f up, float s, int argb) {
        float lx = left.x * s, ly = left.y * s, lz = left.z * s, ux = up.x * s, uy = up.y * s, uz = up.z * s;
        quad(vc, m, p.x - lx - ux, p.y - ly - uy, p.z - lz - uz, p.x + lx - ux, p.y + ly - uy, p.z + lz - uz,
            p.x + lx + ux, p.y + ly + uy, p.z + lz + uz, p.x - lx + ux, p.y - ly + uy, p.z - lz + uz, argb);
    }

    /** The landing ring, pulsing, a cross in it, and a pillar of light over it (red where nothing may be broken). */
    static void ring(VertexConsumer vc, Matrix4f m, Vec3 c, double r, boolean bad, Vector3f left, Vector3f up, Vec3 camPos, float time) {
        int col = bad ? 0xE03A2A : 0x48E060;
        double y = c.y + 0.06;
        int segs = 40;
        double pulse = 1.0 + 0.06 * Math.sin(time * Math.PI * 2);
        for (int ringNo = 0; ringNo < 2; ringNo++) {
            double rr = (ringNo == 0 ? r : r * 0.45) * pulse, wdt = ringNo == 0 ? 0.14 : 0.08;
            for (int i = 0; i < segs; i++) {
                double a0 = 2 * Math.PI * i / segs, a1 = 2 * Math.PI * (i + 1) / segs;
                double ci = Math.cos(a0), si = Math.sin(a0), cj = Math.cos(a1), sj = Math.sin(a1);
                quad(vc, m, c.x + ci * (rr - wdt), y, c.z + si * (rr - wdt), c.x + ci * (rr + wdt), y, c.z + si * (rr + wdt),
                    c.x + cj * (rr + wdt), y, c.z + sj * (rr + wdt), c.x + cj * (rr - wdt), y, c.z + sj * (rr - wdt), 0xD0000000 | col);
            }
        }
        double k = 0.35;
        quad(vc, m, c.x - r * 0.3, y, c.z - k * 0.25, c.x + r * 0.3, y, c.z - k * 0.25, c.x + r * 0.3, y, c.z + k * 0.25, c.x - r * 0.3, y, c.z + k * 0.25, 0xD0000000 | col);
        quad(vc, m, c.x - k * 0.25, y, c.z - r * 0.3, c.x + k * 0.25, y, c.z - r * 0.3, c.x + k * 0.25, y, c.z + r * 0.3, c.x - k * 0.25, y, c.z + r * 0.3, 0xD0000000 | col);
        // The pillar, wider the further off it is, so it can be found across a valley.
        double dist = c.distanceTo(camPos);
        double pw = 0.12 + dist * 0.004;
        for (int i = 0; i < 12; i++) {
            double y0 = y + i * 3.0, y1 = y0 + 3.0;
            int a0 = (int) (0x90 * (1 - i / 12.0)), a1 = (int) (0x90 * (1 - (i + 1) / 12.0));
            Vector3f l = new Vector3f(left).mul((float) pw);
            quadGrad(vc, m, c.x - l.x, y0, c.z - l.z, c.x + l.x, y0, c.z + l.z, c.x + l.x, y1, c.z + l.z, c.x - l.x, y1, c.z - l.z, col, a0, a1);
        }
    }

    static void quad(VertexConsumer vc, Matrix4f m, double x0, double y0, double z0, double x1, double y1, double z1,
                     double x2, double y2, double z2, double x3, double y3, double z3, int argb) {
        vc.addVertex(m, (float) x0, (float) y0, (float) z0).setColor(argb);
        vc.addVertex(m, (float) x1, (float) y1, (float) z1).setColor(argb);
        vc.addVertex(m, (float) x2, (float) y2, (float) z2).setColor(argb);
        vc.addVertex(m, (float) x3, (float) y3, (float) z3).setColor(argb);
    }

    static void quadGrad(VertexConsumer vc, Matrix4f m, double x0, double y0, double z0, double x1, double y1, double z1,
                         double x2, double y2, double z2, double x3, double y3, double z3, int rgb, int aBottom, int aTop) {
        vc.addVertex(m, (float) x0, (float) y0, (float) z0).setColor((aBottom << 24) | rgb);
        vc.addVertex(m, (float) x1, (float) y1, (float) z1).setColor((aBottom << 24) | rgb);
        vc.addVertex(m, (float) x2, (float) y2, (float) z2).setColor((aTop << 24) | rgb);
        vc.addVertex(m, (float) x3, (float) y3, (float) z3).setColor((aTop << 24) | rgb);
    }

    // ------------------------------------------------------------------ [loading] looking at it

    /**
     * Looking at an engine near by: under the crosshair, its drill as it stands (the step it is at and how far, what comes
     * next, and what a hand needs for it), or that it is loaded and ready.
     */
    @SubscribeEvent
    public static void onGui(net.neoforged.neoforge.client.event.RenderGuiEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen != null || mc.options.hideGui || mc.player == null) return;
        if (!(mc.crosshairPickEntity instanceof com.jrpetty.mcassistant.entity.siege.SiegeEngineEntity en) || en.distanceToSqr(mc.player) > 10 * 10) return;
        Engine k = en.kind();
        String top = k.title, under;
        var st = en.state();
        var step = en.step();
        if (k == Engine.RAM && en.build() >= 1.0F) {
            under = en.gate() != null || en.heaveShown() ? (en.heaveShown() ? "Next blow: a heave!" : "Swinging at the gate: right-click just before it strikes for a heave")
                : "Sneak-use to set it on a gate";
        } else if (st == com.jrpetty.mcassistant.entity.siege.SiegeEngineEntity.State.WINDING && step != null) {
            var next = com.jrpetty.mcassistant.entity.siege.SiegeLoading.after(k, step);
            top += ": " + step.label + " " + Math.round(en.stepShown(e.getPartialTick().getGameTimeDeltaPartialTick(false)) * 100) + "%";
            under = step.needWords(k) + (next != null ? "  ·  next: " + next.label.toLowerCase(java.util.Locale.ROOT) : "  ·  then fire");
        } else if (st == com.jrpetty.mcassistant.entity.siege.SiegeEngineEntity.State.READY) {
            top += ": loaded, ready";
            under = k == Engine.CANNON ? "Fire: flint and steel or a torch at the touch-hole (or use it to aim)" : "Use it to aim and fire";
        } else if (st == com.jrpetty.mcassistant.entity.siege.SiegeEngineEntity.State.FIRING) {
            top += ": firing";
            under = "Stand clear";
        } else if (st == com.jrpetty.mcassistant.entity.siege.SiegeEngineEntity.State.BUILDING) {
            top += ": being put together";
            under = Math.round(en.build() * 100) + "%  ·  use it with an empty hand to help";
        } else if (st == com.jrpetty.mcassistant.entity.siege.SiegeEngineEntity.State.PACKING) {
            top += ": being packed up";
            under = Math.round((1 - en.build()) * 100) + "%  ·  use it with an empty hand to help";
        } else {
            var drill = com.jrpetty.mcassistant.entity.siege.SiegeLoading.cycle(k);
            top += ": not loaded";
            under = drill.length > 0 ? "First: " + drill[0].label.toLowerCase(java.util.Locale.ROOT) + " (" + drill[0].needWords(k) + ")" : "";
        }
        var g = e.getGuiGraphics();
        int cx = mc.getWindow().getGuiScaledWidth() / 2, cy = mc.getWindow().getGuiScaledHeight() / 2 + 14;
        int w = Math.max(mc.font.width(top), mc.font.width(under)) + 10;
        g.fill(cx - w / 2, cy - 2, cx + w / 2, cy + 21, 0x90101014);
        g.drawCenteredString(mc.font, top, cx, cy + 1, 0xFFF0E0B0);
        g.drawCenteredString(mc.font, under, cx, cy + 11, 0xFFD0D0D0);
        if (st == com.jrpetty.mcassistant.entity.siege.SiegeEngineEntity.State.WINDING && step != null) {
            float p = en.stepShown(e.getPartialTick().getGameTimeDeltaPartialTick(false));
            g.fill(cx - w / 2, cy + 21, cx - w / 2 + Math.round(w * p), cy + 23, 0xFF4A82C8);
        }
    }
}
