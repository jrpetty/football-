package com.jrpetty.mcassistant.client;

import com.jrpetty.mcassistant.client.SiegeCuboids.Tex;
import com.jrpetty.mcassistant.entity.siege.SiegeEngineEntity;
import com.jrpetty.mcassistant.entity.siege.SiegeLoading;
import com.jrpetty.mcassistant.village.SiegeSpec.Ammo;
import com.jrpetty.mcassistant.village.SiegeSpec.Engine;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.inventory.InventoryMenu;
import org.joml.Quaternionf;

/**
 * [siege] The siege engines drawn whole, in the game's own wood, iron, rope and stone (SiegeCuboids), and moving as the
 * server says they are (SiegeAnim): every beam tiled at the game's sixteen pixels a block, the logs' grain along them.
 *
 * <ul>
 * <li><b>Trebuchet.</b> Two tall A-frames of dark oak on skids with outriggers, iron bearings and bolts at their heads,
 *     an iron axle, a long tapered arm banded in iron, a counterweight box of planks filled with stone hung from its short
 *     end on iron straps, a sling of rope and a leather pouch at its tip, a chute under it, and a winch at the back with its
 *     drum, rope coils and handspikes. Wound, the drum turns, the rope runs taut to the arm, the arm comes down and the
 *     weight goes up; let go, the arm whips over, the sling trails, opens and lets the stone fly, the arm follows through
 *     and swings back to rest while the weight sways and the frame rocks on its skids.</li>
 * <li><b>Mangonel.</b> A low wheeled frame, a twisted skein of rope that winds tighter as it is cocked (with its ratchet
 *     wheels), a spoon arm and a padded crossbar it cracks into, bouncing, and a windlass behind.</li>
 * <li><b>Ballista.</b> A great crossbow on a swivel over a tripod: the stock, the two rope springs in their frame, the arms,
 *     the string drawn back a click at a time to the claw, and the bolt in the groove; the limbs thrum when it goes.</li>
 * <li><b>Cannon.</b> A black iron barrel with its rings, swell and cascabel on a wooden carriage with spoked, iron-tyred
 *     wheels; a powder keg and a rammer beside it. The rammer goes in and out while it is charged, it rolls back on its
 *     wheels at the blast, and the crew runs it up again.</li>
 * <li><b>Battering ram.</b> A wheeled frame under a hide roof, a log hung on chains with an iron cap, swinging back and in.</li>
 * </ul>
 * While it is put together it rises part by part (skids, frame, arm, weight, ropes). Its shot lies piled beside it.
 */
public class SiegeEngineRenderer extends EntityRenderer<SiegeEngineEntity> {

    private Tex dOakLog, oakLog, strip, spruceP, dOakP, oakP, iron, ironDark, rope, cobble, stone, hide, leather, chain, barrel, black,
        metal, wool, terracotta;

    public SiegeEngineRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        this.shadowRadius = 1.4F;
        this.shadowStrength = 0.5F;
    }

    private void textures() {
        if (dOakLog != null && dOakLog.side() == SiegeCuboids.sprite("minecraft:block/dark_oak_log")) return;
        dOakLog = SiegeCuboids.tex("minecraft:block/dark_oak_log", "minecraft:block/dark_oak_log_top");
        oakLog = SiegeCuboids.tex("minecraft:block/spruce_log", "minecraft:block/spruce_log_top");
        strip = SiegeCuboids.tex("minecraft:block/stripped_oak_log", "minecraft:block/stripped_oak_log_top");
        spruceP = SiegeCuboids.tex("minecraft:block/spruce_planks");
        dOakP = SiegeCuboids.tex("minecraft:block/dark_oak_planks");
        oakP = SiegeCuboids.tex("minecraft:block/oak_planks");
        iron = SiegeCuboids.tex("minecraft:block/iron_block").tint(0xB8B8BC);
        ironDark = SiegeCuboids.tex("minecraft:block/anvil").tint(0x9A9AA0);
        rope = SiegeCuboids.tex("mc_assistant:block/rope");
        cobble = SiegeCuboids.tex("minecraft:block/cobblestone");
        stone = SiegeCuboids.tex("minecraft:block/stone");
        hide = SiegeCuboids.tex("minecraft:block/brown_wool").tint(0xD8B48C);
        leather = SiegeCuboids.tex("minecraft:block/brown_wool").tint(0x9A7050);
        chain = SiegeCuboids.tex("minecraft:block/iron_block").tint(0x707078);
        barrel = SiegeCuboids.tex("minecraft:block/barrel_side", "minecraft:block/barrel_top");
        black = SiegeCuboids.tex("minecraft:block/black_wool").tint(0x404040);
        metal = SiegeCuboids.tex("minecraft:block/anvil").tint(0x55555C);
        wool = SiegeCuboids.tex("minecraft:block/white_wool").tint(0xE8DCC0);
        terracotta = SiegeCuboids.tex("minecraft:block/terracotta");
    }

    @Override
    public ResourceLocation getTextureLocation(SiegeEngineEntity e) {
        return InventoryMenu.BLOCK_ATLAS;
    }

    @Override
    public boolean shouldRender(SiegeEngineEntity e, net.minecraft.client.renderer.culling.Frustum f, double x, double y, double z) {
        return e.shouldRenderAtSqrDistance(e.distanceToSqr(x, y, z)) && f.isVisible(e.getBoundingBoxForCulling());
    }

    @Override
    public void render(SiegeEngineEntity e, float yaw, float pt, PoseStack ps, MultiBufferSource buffers, int light) {
        textures();
        VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(InventoryMenu.BLOCK_ATLAS));
        ps.pushPose();
        float body = Mth.rotLerp(pt, e.yRotO, e.getYRot());
        ps.mulPose(Axis.YP.rotationDegrees(-body));
        float build = e.build();
        switch (e.kind()) {
            case TREBUCHET -> trebuchet(e, pt, ps, vc, light, build);
            case MANGONEL -> mangonel(e, pt, ps, vc, light, build);
            case BALLISTA -> ballista(e, pt, ps, vc, light, build);
            case CANNON -> cannon(e, pt, ps, vc, light, build);
            case RAM -> ram(e, pt, ps, vc, light, build);
        }
        ps.popPose();
        super.render(e, yaw, pt, ps, buffers, light);
    }

    // ------------------------------------------------------------------ helpers

    private static void b(PoseStack ps, VertexConsumer vc, Tex t, double x0, double y0, double z0, double x1, double y1, double z1, int axis, int light) {
        SiegeCuboids.box(ps.last(), vc, t, (float) x0, (float) y0, (float) z0, (float) x1, (float) y1, (float) z1, axis, light);
    }

    private static void beam(PoseStack ps, VertexConsumer vc, Tex t, double ax, double ay, double az, double bx, double by, double bz, double thick, int light) {
        SiegeCuboids.beam(ps, vc, t, (float) ax, (float) ay, (float) az, (float) bx, (float) by, (float) bz, (float) thick, light);
    }

    /** A rod along x (an axle, a drum), centred at (x, y, z), from x0 to x1. */
    private static void rodX(PoseStack ps, VertexConsumer vc, Tex t, double y, double z, double x0, double x1, double r, int sides, double turn, int light) {
        ps.pushPose();
        ps.translate(0, y, z);
        ps.mulPose(Axis.YP.rotationDegrees(90));
        SiegeCuboids.rod(ps, vc, t, (float) r, (float) -x1, (float) -x0, sides, (float) turn, light);
        ps.popPose();
    }

    /** A wheel turning about x, centred at (x, y, z). */
    private void wheelAt(PoseStack ps, VertexConsumer vc, double x, double y, double z, double r, double thick, int spokes, double turn, int light) {
        ps.pushPose();
        ps.translate(x, y, z);
        SiegeCuboids.wheel(ps, vc, dOakP, strip, iron, (float) r, (float) thick, spokes, (float) turn, true, ironDark, light);
        ps.popPose();
    }

    /** An iron bolt head on a joint. */
    private void bolt(PoseStack ps, VertexConsumer vc, double x, double y, double z, int light) {
        b(ps, vc, iron, x - 0.06, y - 0.06, z - 0.06, x + 0.06, y + 0.06, z + 0.06, 1, light);
    }

    /** The shot piled beside it: stones (or balls) in a little pyramid, bolts in a bundle, kegs of powder. */
    private void pile(SiegeEngineEntity e, PoseStack ps, VertexConsumer vc, int light, double px, double pz) {
        int n = Math.min(14, e.pileShown() & 255);
        int kegs = Math.min(3, e.pileShown() >> 8);
        Engine k = e.kind();
        Ammo a = e.next();
        if (k == Engine.BALLISTA) {
            for (int i = 0; i < n; i++) {
                double ox = px + (i % 4) * 0.09 - 0.14, oy = 0.05 + (i / 4) * 0.08;
                beam(ps, vc, strip, ox, oy, pz - 0.7, ox, oy, pz + 0.7, 0.05, light);
                b(ps, vc, iron, ox - 0.04, oy - 0.04, pz + 0.7, ox + 0.04, oy + 0.04, pz + 0.82, 2, light);
            }
            return;
        }
        Tex t = k == Engine.CANNON ? metal : a == Ammo.FIRE_POT ? terracotta : stone;
        float r = k == Engine.CANNON ? 0.14F : 0.2F;
        int[][] at = { { 0, 0, 0 }, { 1, 0, 0 }, { 0, 0, 1 }, { 1, 0, 1 }, { 2, 0, 0 }, { 2, 0, 1 }, { 0, 0, 2 }, { 1, 0, 2 }, { 2, 0, 2 },
            { 0, 1, 0 }, { 1, 1, 0 }, { 0, 1, 1 }, { 1, 1, 1 }, { 0, 2, 0 } };
        for (int i = 0; i < n; i++) {
            ps.pushPose();
            double step = r * 2.1;
            ps.translate(px + at[i][0] * step + at[i][1] * r, r + at[i][1] * step * 0.8, pz + at[i][2] * step + at[i][1] * r);
            ps.mulPose(Axis.YP.rotationDegrees(i * 37));
            SiegeCuboids.ball(ps, vc, t, r, light);
            ps.popPose();
        }
        for (int i = 0; i < kegs; i++) b(ps, vc, barrel, px - 0.9 + i * 0.5, 0, pz - 0.2, px - 0.5 + i * 0.5, 0.5, pz + 0.2, 1, light);
    }

    /** The engine's wind, smoothed between the server's words. */
    private static float wind(SiegeEngineEntity e, float pt) {
        return e.windShown(pt);
    }

    private static boolean firing(SiegeEngineEntity e) {
        return e.state() == SiegeEngineEntity.State.FIRING;
    }

    // ------------------------------------------------------------------ the trebuchet

    private void trebuchet(SiegeEngineEntity e, float pt, PoseStack ps, VertexConsumer vc, int L, float build) {
        boolean firing = firing(e);
        float t = e.sinceFired(pt);
        if (!firing && t < SiegeEngineEntity.settleTicks(Engine.TREBUCHET) + 2 && e.wind() < 0.01F) firing = true;               // its swing plays out after the server is done
        float wind = wind(e, pt);
        float arm = firing ? SiegeAnim.trebArmFired(t) : SiegeAnim.trebArmWound(wind);
        float armBefore = firing ? SiegeAnim.trebArmFired(t - 2.5F) : SiegeAnim.trebArmWound(Math.max(0, wind - 0.01F));
        float rock = firing ? SiegeAnim.trebFrameRock(t) : 0;
        float idle = (float) Math.sin((e.tickCount + pt) * 0.05) * 1.2F;

        ps.pushPose();
        ps.translate(0, 0, -2.5);
        ps.mulPose(Axis.XP.rotationDegrees(rock));
        ps.translate(0, 0, 2.5);
        // Skids, cross beams and outrigger feet.
        b(ps, vc, dOakLog, -1.9, 0, -3.4, -1.35, 0.5, 3.4, 2, L);
        b(ps, vc, dOakLog, 1.35, 0, -3.4, 1.9, 0.5, 3.4, 2, L);
        for (double z : new double[]{ -3.0, 0.0, 3.0 }) b(ps, vc, dOakLog, -1.35, 0.06, z - 0.22, 1.35, 0.44, z + 0.22, 0, L);
        for (int s = -1; s <= 1; s += 2) {
            b(ps, vc, dOakLog, s * 2.45 - 0.25, 0, -1.7, s * 2.45 + 0.25, 0.32, 1.7, 2, L);
            b(ps, vc, iron, s * 1.625 - 0.3, 0.12, -3.48, s * 1.625 + 0.3, 0.42, -3.38, 0, L);
            b(ps, vc, iron, s * 1.625 - 0.3, 0.12, 3.38, s * 1.625 + 0.3, 0.42, 3.48, 0, L);
        }
        // The chute the sling lies in.
        if (build > 0.15F) {
            b(ps, vc, spruceP, -0.55, 0.0, -6.3, 0.55, 0.12, 1.2, 2, L);
            b(ps, vc, spruceP, -0.62, 0.12, -6.3, -0.5, 0.32, 1.2, 2, L);
            b(ps, vc, spruceP, 0.5, 0.12, -6.3, 0.62, 0.32, 1.2, 2, L);
            for (double z = -6.0; z < 1.0; z += 1.4) b(ps, vc, dOakLog, -0.7, 0.0, z, 0.7, 0.18, z + 0.18, 0, L);
        }
        // The A-frames, their king posts, braces, outriggers, iron bearings and bolts.
        if (build > 0.25F) {
            for (int s = -1; s <= 1; s += 2) {
                double x = s * 1.625;
                beam(ps, vc, dOakLog, x, 0.4, -2.95, x, 6.55, -0.12, 0.44, L);
                beam(ps, vc, dOakLog, x, 0.4, 2.95, x, 6.55, 0.12, 0.44, L);
                beam(ps, vc, dOakLog, x, 0.4, 0, x, 6.2, 0, 0.36, L);
                b(ps, vc, oakLog, x - 0.17, 2.9, -1.75, x + 0.17, 3.24, 1.75, 2, L);
                b(ps, vc, oakLog, x - 0.15, 4.9, -0.85, x + 0.15, 5.2, 0.85, 2, L);
                beam(ps, vc, dOakLog, s * 2.55, 0.25, -1.2, x, 3.55, -0.42, 0.3, L);
                beam(ps, vc, dOakLog, s * 2.55, 0.25, 1.2, x, 3.55, 0.42, 0.3, L);
                b(ps, vc, iron, x - 0.31, 6.12, -0.38, x + 0.31, 6.88, 0.38, 1, L);
                b(ps, vc, ironDark, x - 0.33, 6.3, -0.2, x + 0.33, 6.7, 0.2, 0, L);
                for (double[] j : new double[][]{ { 3.07, -1.6 }, { 3.07, 1.6 }, { 3.07, 0 }, { 5.05, 0 }, { 0.6, -2.7 }, { 0.6, 2.7 }, { 3.55, -0.42 }, { 3.55, 0.42 } }) {
                    bolt(ps, vc, x + s * 0.23, j[0], j[1], L);
                }
            }
            rodX(ps, vc, ironDark, 6.5, 0, -2.0, 2.0, 0.16, 8, 0, L);
        }
        // The winch: its drum, the rope coiled on it, its handspike wheels.
        double drum = wind * Math.PI * 2 * 6;
        if (build > 0.4F) {
            rodX(ps, vc, strip, 1.05, -2.45, -1.15, 1.15, 0.27, 8, drum, L);
            double coil = 0.3 + 0.08 * wind;
            rodX(ps, vc, rope, 1.05, -2.45, -0.45, 0.45, coil, 8, drum, L);
            for (int s = -1; s <= 1; s += 2) {
                ps.pushPose();
                ps.translate(s * 1.25, 1.05, -2.45);
                for (int i = 0; i < 4; i++) {
                    ps.pushPose();
                    ps.mulPose(Axis.XP.rotation((float) (drum + i * Math.PI / 2)));
                    b(ps, vc, strip, -0.06, -0.85, -0.06, 0.06, 0.85, 0.06, 1, L);
                    ps.popPose();
                }
                b(ps, vc, iron, -0.1, -0.14, -0.14, 0.1, 0.14, 0.14, 0, L);
                ps.popPose();
                b(ps, vc, oakLog, s * 1.2 - 0.12, 0.45, -2.6, s * 1.2 + 0.12, 1.2, -2.3, 1, L);
            }
            // The trigger: an iron hook and its pin at the back of the chute.
            b(ps, vc, iron, -0.12, 0.3, -5.3, 0.12, 0.6, -5.05, 1, L);
            // [loading] The ratchet wheels on the drum and their pawls, clicking over the teeth as it is wound.
            for (int s = -1; s <= 1; s += 2) {
                ps.pushPose();
                ps.translate(s * 0.62, 1.05, -2.45);
                SiegeCuboids.wheel(ps, vc, iron, ironDark, iron, 0.42F, 0.08F, 12, (float) drum, false, iron, L);
                ps.popPose();
                double pawl = 0.06 * Math.abs(Math.sin(drum * 6));
                beam(ps, vc, ironDark, s * 0.62, 1.95, -2.05, s * 0.62, 1.48 + pawl, -2.32, 0.07, L);
            }
        }
        ps.popPose();

        // The arm, about the axle.
        double sling = 1.6 + 0.35 * e.controlB();
        double ar = Math.toRadians(arm);
        double ay = Math.cos(ar), az = Math.sin(ar);
        double py = 6.5, pz = 0;
        double sx = 0, sy = py - ay * 2.0, sz = pz - az * 2.0;                   // its short end
        double tx = 0, ty = py + ay * 7.5, tz = pz + az * 7.5;                     // its long end
        if (build > 0.6F) {
            ps.pushPose();
            ps.translate(0, py, pz);
            ps.mulPose(Axis.XP.rotationDegrees(arm));
            b(ps, vc, dOakLog, -0.3, -2.3, -0.3, 0.3, 2.6, 0.3, 1, L);
            b(ps, vc, dOakLog, -0.24, 2.6, -0.24, 0.24, 6.1, 0.24, 1, L);
            b(ps, vc, dOakLog, -0.19, 6.1, -0.19, 0.19, 7.6, 0.19, 1, L);
            for (double[] band : new double[][]{ { -2.05, 0.33 }, { -0.5, 0.33 }, { 0.6, 0.33 }, { 2.4, 0.33 }, { 4.2, 0.27 }, { 6.0, 0.27 }, { 7.35, 0.22 } }) {
                b(ps, vc, iron, -band[1], band[0], -band[1], band[1], band[0] + 0.14, band[1], 1, L);
            }
            b(ps, vc, ironDark, -0.36, -0.12, -0.12, 0.36, 0.12, 0.12, 0, L);       // the arm's own axle boss
            b(ps, vc, iron, -0.45, -2.12, -0.1, 0.45, -1.92, 0.1, 0, L);            // the counterweight's hinge pin
            b(ps, vc, iron, -0.05, 7.6, -0.05, 0.05, 7.95, 0.05, 1, L);             // the release prong
            ps.popPose();
        }
        // The counterweight: a box of planks full of stone, hung plumb (and swaying) from the short end.
        if (build > 0.75F) {
            float sway = SiegeAnim.trebWeightSway(arm, armBefore, idle);
            ps.pushPose();
            ps.translate(sx, sy, sz);
            ps.mulPose(Axis.XP.rotationDegrees(sway));
            for (int s = -1; s <= 1; s += 2) {
                beam(ps, vc, chain, s * 0.42, 0, 0, s * 1.05, -1.05, -0.6, 0.11, L);
                beam(ps, vc, chain, s * 0.42, 0, 0, s * 1.05, -1.05, 0.6, 0.11, L);
            }
            double y0 = -3.15, y1 = -1.05, hx = 1.22, hz = 0.98;
            b(ps, vc, spruceP, -hx, y0, -hz, hx, y0 + 0.14, hz, 0, L);
            b(ps, vc, spruceP, -hx, y0, -hz, hx, y1, -hz + 0.14, 0, L);
            b(ps, vc, spruceP, -hx, y0, hz - 0.14, hx, y1, hz, 0, L);
            b(ps, vc, spruceP, -hx, y0, -hz + 0.14, -hx + 0.14, y1, hz - 0.14, 2, L);
            b(ps, vc, spruceP, hx - 0.14, y0, -hz + 0.14, hx, y1, hz - 0.14, 2, L);
            b(ps, vc, cobble, -hx + 0.14, y0 + 0.14, -hz + 0.14, hx - 0.14, y1 - 0.14, hz - 0.14, 1, L);
            for (double[] lump : new double[][]{ { -0.6, -0.3 }, { 0.45, 0.35 }, { 0.15, -0.45 }, { -0.3, 0.45 }, { 0.75, -0.2 } }) {
                b(ps, vc, stone, lump[0] - 0.24, y1 - 0.18, lump[1] - 0.2, lump[0] + 0.24, y1 + 0.1, lump[1] + 0.2, 1, L);
            }
            for (double cx : new double[]{ -hx - 0.01, hx - 0.05 }) {
                for (double cz : new double[]{ -hz - 0.01, hz - 0.05 }) b(ps, vc, iron, cx, y0 - 0.01, cz, cx + 0.06, y1 + 0.01, cz + 0.06, 1, L);
            }
            b(ps, vc, iron, -hx - 0.02, y1 - 0.28, -hz - 0.02, hx + 0.02, y1 - 0.17, hz + 0.02, 0, L);
            b(ps, vc, iron, -hx - 0.02, y0 + 0.22, -hz - 0.02, hx + 0.02, y0 + 0.33, hz + 0.02, 0, L);
            for (double cx : new double[]{ -0.6, 0.6 }) b(ps, vc, iron, cx - 0.04, y0 + 0.2, -hz - 0.03, cx + 0.04, y1, -hz - 0.01, 1, L);
            ps.popPose();
        }
        // The sling and its pouch, with the stone in it till it is let go.
        if (build > 0.9F) {
            float laid = SiegeLoading.through(e, SiegeLoading.Step.LAY_SLING, pt);
            float sl = SiegeAnim.trebSling(arm, firing, t, laid);
            double sr = Math.toRadians(sl);
            double qx = tx, qy = ty + Math.cos(sr) * sling, qz = tz + Math.sin(sr) * sling;
            if (qy < 0.22) {
                // Lying in the chute: the slack runs along it.
                qz = tz + Math.signum(Math.sin(sr) == 0 ? 1 : Math.sin(sr)) * Math.sqrt(Math.max(0, sling * sling - (ty - 0.22) * (ty - 0.22)));
                qy = 0.22;
            }
            beam(ps, vc, rope, tx - 0.04, ty + 0.35 * ay, tz + 0.35 * az, qx - 0.13, qy, qz, 0.05, L);
            beam(ps, vc, rope, tx + 0.04, ty + 0.35 * ay, tz + 0.35 * az, qx + 0.13, qy, qz, 0.05, L);
            ps.pushPose();
            ps.translate(qx, qy, qz);
            ps.mulPose(Axis.XP.rotationDegrees(sl + 180));
            b(ps, vc, leather, -0.22, -0.06, -0.2, 0.22, 0.06, 0.2, 0, L);
            b(ps, vc, leather, -0.22, 0.0, -0.22, 0.22, 0.14, -0.16, 0, L);
            b(ps, vc, leather, -0.22, 0.0, 0.16, 0.22, 0.14, 0.22, 0, L);
            ps.popPose();
            boolean stoneIn = e.loaded() != null && (!firing || t < SiegeAnim.TREB_RELEASE_AT);
            boolean layingIn = e.step() == SiegeLoading.Step.LOAD_SLING && e.state() == SiegeEngineEntity.State.WINDING;
            if (stoneIn || layingIn) {
                // [loading] Lifted over the pouch and lowered into it.
                double lift = layingIn ? (1 - e.stepShown(pt)) * 1.3 : 0;
                ps.pushPose();
                ps.translate(qx + (layingIn ? 0.6 * (1 - e.stepShown(pt)) : 0), qy + 0.3 + lift, qz);
                ps.mulPose(Axis.YP.rotationDegrees(25));
                SiegeCuboids.ball(ps, vc, e.loaded() == Ammo.FIRE_POT ? terracotta : stone, 0.33F, L);
                ps.popPose();
            }
            // The winch rope, taut from the drum to the arm's end while it is wound down.
            if (!firing && wind > 0.01F) beam(ps, vc, rope, 0, 1.35, -2.45, tx, ty, tz, 0.07, L);
            // [loading] The trigger's hook, swung over onto the arm's prong once it is down; thrown open as the pin is pulled.
            float hooked = firing ? Math.max(0, 1 - t / 3.0F) : SiegeLoading.through(e, SiegeLoading.Step.HOOK, pt);
            if (wind > 0.9F || firing) {
                double hx = 0, hy = 1.4 + (ty - 1.4) * hooked, hz = -5.6 + (tz + 5.6) * hooked;
                beam(ps, vc, iron, 0, 0.55, -5.18, hx, hy, hz, 0.06, L);
                b(ps, vc, ironDark, hx - 0.07, hy - 0.07, hz - 0.07, hx + 0.07, hy + 0.07, hz + 0.07, 1, L);
            }
        }
        pile(e, ps, vc, L, 2.4, -3.6);
    }

    // ------------------------------------------------------------------ the mangonel

    private void mangonel(SiegeEngineEntity e, float pt, PoseStack ps, VertexConsumer vc, int L, float build) {
        boolean firing = firing(e);
        float t = e.sinceFired(pt);
        if (!firing && t < 26 && e.wind() < 0.01F) firing = true;
        float wind = wind(e, pt);
        float arm = SiegeAnim.mangArm(wind, firing, t);
        float hop = SiegeAnim.mangHop(firing, t);
        ps.pushPose();
        ps.translate(0, hop * 0.3, 0);
        ps.mulPose(Axis.XP.rotationDegrees(-hop * 12));
        // The frame and its wheels.
        for (int s = -1; s <= 1; s += 2) {
            b(ps, vc, oakLog, s * 0.85 - 0.18, 0.3, -1.75, s * 0.85 + 0.18, 0.66, 1.55, 2, L);
            wheelAt(ps, vc, s * 1.12, 0.44, -1.2, 0.44, 0.16, 6, 0, L);
            wheelAt(ps, vc, s * 1.12, 0.44, 1.15, 0.44, 0.16, 6, 0, L);
            b(ps, vc, iron, s * 0.85 - 0.2, 0.35, -1.8, s * 0.85 + 0.2, 0.62, -1.73, 0, L);
        }
        for (double z : new double[]{ -1.5, 1.32 }) b(ps, vc, oakLog, -0.85, 0.36, z - 0.15, 0.85, 0.6, z + 0.15, 0, L);
        rodX(ps, vc, ironDark, 0.44, -1.2, -1.2, 1.2, 0.05, 6, 0, L);
        rodX(ps, vc, ironDark, 0.44, 1.15, -1.2, 1.2, 0.05, 6, 0, L);
        if (build > 0.3F) {
            // Uprights, braces and the padded crossbar.
            for (int s = -1; s <= 1; s += 2) {
                beam(ps, vc, oakLog, s * 0.85, 0.6, 0.55, s * 0.85, 2.2, 0.55, 0.26, L);
                beam(ps, vc, oakLog, s * 0.85, 0.6, 1.35, s * 0.85, 1.85, 0.6, 0.18, L);
                bolt(ps, vc, s * 0.99, 1.85, 0.6, L);
            }
            b(ps, vc, oakLog, -1.0, 1.95, 0.43, 1.0, 2.27, 0.72, 0, L);
            b(ps, vc, wool, -0.42, 1.9, 0.27, 0.42, 2.3, 0.44, 0, L);
            b(ps, vc, rope, -0.44, 1.98, 0.25, -0.36, 2.22, 0.46, 1, L);
            b(ps, vc, rope, 0.36, 1.98, 0.25, 0.44, 2.22, 0.46, 1, L);
        }
        if (build > 0.5F) {
            // The skein of twisted rope (tighter as it is cocked) and its ratchet wheels.
            double twist = 0.6 + wind * 1.8;
            for (int strand = 0; strand < 6; strand++) {
                double prevX = 0, prevY = 0, prevZ = 0;
                for (int seg = 0; seg <= 8; seg++) {
                    double x = -0.68 + seg * 0.17;
                    double ang = strand * Math.PI / 3 + seg * twist * 0.35;
                    double y = 0.5 + Math.cos(ang) * 0.17, z = -0.6 + Math.sin(ang) * 0.17;
                    if (seg > 0) beam(ps, vc, rope, prevX, prevY, prevZ, x, y, z, 0.1, L);
                    prevX = x;
                    prevY = y;
                    prevZ = z;
                }
            }
            for (int s = -1; s <= 1; s += 2) {
                ps.pushPose();
                ps.translate(s * 1.07, 0.5, -0.6);
                SiegeCuboids.wheel(ps, vc, iron, ironDark, iron, 0.3F, 0.08F, 8, (float) twist, false, iron, L);
                ps.popPose();
                beam(ps, vc, ironDark, s * 1.07, 0.5, -0.6, s * 1.09, 0.95, -0.95, 0.06, L);
            }
        }
        // The arm and its spoon.
        if (build > 0.7F) {
            ps.pushPose();
            ps.translate(0, 0.5, -0.6);
            ps.mulPose(Axis.XP.rotationDegrees(arm));
            b(ps, vc, oakLog, -0.13, -0.15, -0.13, 0.13, 2.0, 0.13, 1, L);
            b(ps, vc, iron, -0.15, 0.9, -0.15, 0.15, 1.0, 0.15, 1, L);
            b(ps, vc, oakP, -0.33, 1.95, -0.33, 0.33, 2.05, 0.33, 0, L);
            b(ps, vc, oakP, -0.33, 2.05, -0.33, 0.33, 2.2, -0.25, 0, L);
            b(ps, vc, oakP, -0.33, 2.05, 0.25, 0.33, 2.2, 0.33, 0, L);
            b(ps, vc, oakP, -0.33, 2.05, -0.25, -0.25, 2.2, 0.25, 2, L);
            b(ps, vc, oakP, 0.25, 2.05, -0.25, 0.33, 2.2, 0.25, 2, L);
            boolean shotIn = e.loaded() != null && (!firing || t < SiegeAnim.MANG_RELEASE_AT);
            boolean cupping = e.step() == SiegeLoading.Step.LOAD_CUP && e.state() == SiegeEngineEntity.State.WINDING;
            if (shotIn || cupping) {
                ps.pushPose();
                ps.translate(0, 2.27 + (cupping ? (1 - e.stepShown(pt)) * 1.0 : 0), 0);
                SiegeCuboids.ball(ps, vc, e.loaded() == Ammo.FIRE_POT ? terracotta : stone, 0.22F, L);
                ps.popPose();
            }
            ps.popPose();
            // The windlass and its rope to the arm.
            double turn = wind * Math.PI * 8;
            rodX(ps, vc, strip, 0.9, -1.48, -0.6, 0.6, 0.14, 6, turn, L);
            for (int s = -1; s <= 1; s += 2) {
                ps.pushPose();
                ps.translate(s * 0.68, 0.9, -1.48);
                ps.mulPose(Axis.XP.rotation((float) turn));
                b(ps, vc, strip, -0.04, -0.4, -0.04, 0.04, 0.4, 0.04, 1, L);
                ps.popPose();
            }
            if (!firing && wind > 0.01F) {
                double r = Math.toRadians(arm);
                beam(ps, vc, rope, 0, 1.0, -1.48, 0, 0.5 + Math.cos(r) * 1.9, -0.6 + Math.sin(r) * 1.9, 0.05, L);
            }
            // [loading] The latch: an iron hook swung over the arm once it is down, knocked off as it is loosed.
            float latched = firing ? 0 : SiegeLoading.through(e, SiegeLoading.Step.LATCH, pt);
            if (wind > 0.9F || latched > 0) {
                double r = Math.toRadians(arm);
                double ax = 0, ay = 0.5 + Math.cos(r) * 0.9, az = -0.6 + Math.sin(r) * 0.9;
                double hy = 1.2 + (ay - 1.2) * latched, hz = -1.0 + (az + 1.0) * latched;
                beam(ps, vc, iron, 0.18, 0.62, -1.45, 0.18, hy, hz, 0.05, L);
                b(ps, vc, ironDark, 0.12, hy - 0.06, hz - 0.06, 0.24, hy + 0.06, hz + 0.06, 0, L);
            }
        }
        ps.popPose();
        pile(e, ps, vc, L, 1.3, -1.9);
    }

    // ------------------------------------------------------------------ the ballista

    private void ballista(SiegeEngineEntity e, float pt, PoseStack ps, VertexConsumer vc, int L, float build) {
        boolean firing = firing(e);
        float t = e.sinceFired(pt);
        if (!firing && t < 14 && e.wind() < 0.01F) firing = true;
        float draw = SiegeAnim.ballDraw(wind(e, pt), firing, t);
        float thrum = SiegeAnim.ballThrum(firing, t);
        ps.pushPose();
        ps.scale(1.35F, 1.35F, 1.35F);                     // a great crossbow: half again a man's height
        // The tripod and its post.
        for (int i = 0; i < 3; i++) {
            double a = Math.toRadians(i * 120 + 180);
            beam(ps, vc, oakLog, 0, 1.0, 0, -Math.sin(a) * 0.9, 0, Math.cos(a) * 0.9, 0.16, L);
            b(ps, vc, iron, -Math.sin(a) * 0.9 - 0.1, 0, Math.cos(a) * 0.9 - 0.1, -Math.sin(a) * 0.9 + 0.1, 0.05, Math.cos(a) * 0.9 + 0.1, 1, L);
        }
        beam(ps, vc, dOakLog, 0, 0, 0, 0, 1.08, 0, 0.22, L);
        b(ps, vc, iron, -0.17, 0.95, -0.17, 0.17, 1.12, 0.17, 1, L);
        b(ps, vc, oakP, -0.2, 1.08, -0.16, -0.12, 1.42, 0.16, 1, L);
        b(ps, vc, oakP, 0.12, 1.08, -0.16, 0.2, 1.42, 0.16, 1, L);
        if (build < 0.4F) {
            ps.popPose();
            return;
        }
        ps.pushPose();
        ps.translate(0, 1.3, 0);
        ps.mulPose(Axis.XP.rotationDegrees((float) -e.controlA()));
        // The stock and its groove; the springs in their frame.
        b(ps, vc, oakP, -0.12, -0.08, -1.25, 0.12, 0.08, 1.35, 2, L);
        b(ps, vc, dOakP, -0.04, 0.08, -1.15, 0.04, 0.095, 1.3, 2, L);
        b(ps, vc, ironDark, -0.14, -0.1, -0.06, 0.14, 0.1, 0.06, 0, L);
        b(ps, vc, oakLog, -0.48, 0.26, 0.62, 0.48, 0.36, 0.88, 0, L);
        b(ps, vc, oakLog, -0.48, -0.36, 0.62, 0.48, -0.26, 0.88, 0, L);
        for (int s = -1; s <= 1; s += 2) {
            b(ps, vc, rope, s * 0.32 - 0.08, -0.27, 0.68, s * 0.32 + 0.08, 0.27, 0.82, 1, L);
            b(ps, vc, oakLog, s * 0.48 - 0.06, -0.36, 0.62, s * 0.48 + 0.06, 0.36, 0.88, 1, L);
            bolt(ps, vc, s * 0.48, 0.31, 0.6, L);
            bolt(ps, vc, s * 0.48, -0.31, 0.6, L);
            b(ps, vc, iron, s * 0.32 - 0.1, 0.36, 0.65, s * 0.32 + 0.1, 0.42, 0.85, 0, L);
        }
        // The arms, bent back as it is drawn, and their thrum.
        double[] tip = new double[2];
        for (int s = -1; s <= 1; s += 2) {
            double rx = 1.05, rz = 0.5, dx = 0.88, dz = 0.12;
            double x = rx + (dx - rx) * draw, z = rz + (dz - rz) * draw;
            z += Math.sin(Math.toRadians(thrum)) * 0.6;
            tip[0] = x;
            tip[1] = z;
            beam(ps, vc, strip, s * 0.32, 0, 0.75, s * x, 0, z, 0.1, L);
            b(ps, vc, iron, s * x - 0.05, -0.05, z - 0.05, s * x + 0.05, 0.05, z + 0.05, 1, L);
        }
        double clawZ = 0.75 - 1.65 * draw;
        if (draw < 0.02) {
            beam(ps, vc, wool, -tip[0], 0.02, tip[1], tip[0], 0.02, tip[1], 0.03, L);
        } else {
            beam(ps, vc, wool, -tip[0], 0.02, tip[1], 0, 0.14, clawZ, 0.03, L);
            beam(ps, vc, wool, tip[0], 0.02, tip[1], 0, 0.14, clawZ, 0.03, L);
        }
        b(ps, vc, iron, -0.08, 0.08, clawZ - 0.12, 0.08, 0.17, clawZ + 0.04, 2, L);
        // The windlass at the back.
        double turn = draw * Math.PI * 5;
        rodX(ps, vc, strip, 0.0, -1.18, -0.28, 0.28, 0.08, 6, turn, L);
        for (int s = -1; s <= 1; s += 2) {
            ps.pushPose();
            ps.translate(s * 0.3, 0, -1.18);
            ps.mulPose(Axis.XP.rotation((float) turn));
            b(ps, vc, strip, -0.03, -0.3, -0.03, 0.03, 0.3, 0.03, 1, L);
            ps.popPose();
        }
        // The bolt in the groove ([loading] slid in from behind as it is laid).
        boolean nocking = e.step() == SiegeLoading.Step.NOCK && e.state() == SiegeEngineEntity.State.WINDING;
        if (e.loaded() != null && (!firing || t < 2) || nocking) {
            double z0 = (draw > 0.05 ? clawZ : 0.0) - (nocking ? (1 - e.stepShown(pt)) * 1.3 : 0);
            beam(ps, vc, strip, 0, 0.16, z0, 0, 0.16, z0 + 1.45, 0.05, L);
            b(ps, vc, iron, -0.05, 0.11, z0 + 1.45, 0.05, 0.21, z0 + 1.6, 2, L);
            b(ps, vc, iron, -0.02, 0.14, z0 + 1.6, 0.02, 0.18, z0 + 1.68, 2, L);
            b(ps, vc, wool, -0.11, 0.155, z0 + 0.05, 0.11, 0.165, z0 + 0.3, 2, L);
            b(ps, vc, wool, -0.005, 0.1, z0 + 0.05, 0.005, 0.27, z0 + 0.3, 2, L);
        }
        ps.popPose();
        ps.popPose();
        pile(e, ps, vc, L, 1.5, -1.2);
    }

    // ------------------------------------------------------------------ the cannon

    private void cannon(SiegeEngineEntity e, float pt, PoseStack ps, VertexConsumer vc, int L, float build) {
        float since = e.now() - e.recoilAt() + pt;
        // [loading] Thrown back by the blast, it stays back on its trucks till its crew run it out again.
        float back = since >= 0 && since < 12 ? SiegeAnim.cannonRecoil(since) : e.backShown(pt) * 1.2F;
        float kick = SiegeAnim.cannonKick(since);
        double turn = -back / 0.5;
        SiegeLoading.Step step = e.state() == SiegeEngineEntity.State.WINDING ? e.step() : null;
        float prog = e.stepShown(pt);
        // The keg, the rammer (resting) and the balls stay where they stand.
        b(ps, vc, barrel, 0.95, 0, -1.2, 1.45, 0.62, -0.7, 1, L);
        b(ps, vc, iron, 0.94, 0.12, -1.21, 1.46, 0.17, -0.69, 1, L);
        b(ps, vc, iron, 0.94, 0.45, -1.21, 1.46, 0.5, -0.69, 1, L);
        boolean ramming = step == SiegeLoading.Step.RAM_HOME || step == SiegeLoading.Step.SWAB || step == SiegeLoading.Step.CHARGE;
        if (!ramming) {
            beam(ps, vc, strip, 0.98, 0, -0.35, 1.18, 1.55, -0.62, 0.045, L);
            b(ps, vc, black, 1.12, 1.52, -0.66, 1.25, 1.75, -0.53, 1, L);
        }
        pile(e, ps, vc, L, -1.25, -1.0);
        ps.pushPose();
        ps.translate(0, Math.max(0, kick) * 0.008, -back);
        // The carriage: its cheeks sloping to the trail, its transoms; the axle and wheels.
        ps.pushPose();
        ps.translate(0, 0.5, 0.25);
        ps.mulPose(Axis.XP.rotationDegrees(12));
        for (int s = -1; s <= 1; s += 2) {
            b(ps, vc, dOakP, s * 0.36 - 0.07, -0.15, -1.5, s * 0.36 + 0.07, 0.36, 0.38, 2, L);
            b(ps, vc, iron, s * 0.36 - 0.08, 0.3, -0.1, s * 0.36 + 0.08, 0.38, 0.3, 2, L);
            bolt(ps, vc, s * 0.44, 0.1, -0.9, L);
            bolt(ps, vc, s * 0.44, 0.1, 0.1, L);
        }
        b(ps, vc, dOakP, -0.3, -0.12, -1.42, 0.3, 0.12, -1.2, 0, L);
        b(ps, vc, dOakP, -0.3, -0.1, -0.5, 0.3, 0.1, -0.3, 0, L);
        b(ps, vc, iron, -0.06, -0.1, -1.55, 0.06, 0.05, -1.45, 0, L);
        ps.popPose();
        rodX(ps, vc, ironDark, 0.5, 0.3, -0.78, 0.78, 0.06, 6, 0, L);
        wheelAt(ps, vc, -0.66, 0.5, 0.3, 0.5, 0.12, 8, turn, L);
        wheelAt(ps, vc, 0.66, 0.5, 0.3, 0.5, 0.12, 8, turn, L);
        // [loading] The quoin under the breech: driven in to lay the gun (out while it is served level).
        float laid = e.state() == SiegeEngineEntity.State.WINDING ? SiegeLoading.through(e, SiegeLoading.Step.LAY, pt) : 1.0F;
        double elev = e.controlA() * laid;
        double qz = -0.95 + 0.25 * Math.min(1.0, elev / 30.0);
        b(ps, vc, dOakP, -0.16, 0.62, qz - 0.18, 0.16, 0.62 + 0.06 + 0.1 * Math.min(1.0, elev / 30.0), qz + 0.18, 0, L);
        b(ps, vc, dOakP, -0.05, 0.6, qz - 0.42, 0.05, 0.68, qz - 0.18, 2, L);
        // The barrel on its trunnions.
        if (build > 0.5F) {
            ps.pushPose();
            ps.translate(0, 0.95, 0.12);
            ps.mulPose(Axis.XP.rotationDegrees((float) -(elev + kick)));
            SiegeCuboids.rod(ps, vc, metal, 0.21F, -0.72F, 0.0F, 8, 0, L);
            SiegeCuboids.rod(ps, vc, metal, 0.18F, 0.0F, 1.0F, 8, 0, L);
            SiegeCuboids.rod(ps, vc, metal, 0.235F, -0.5F, -0.4F, 8, 0, L);
            SiegeCuboids.rod(ps, vc, metal, 0.225F, -0.06F, 0.03F, 8, 0, L);
            SiegeCuboids.rod(ps, vc, metal, 0.205F, 0.9F, 1.06F, 8, 0, L);
            b(ps, vc, metal, -0.08, -0.08, -0.88, 0.08, 0.08, -0.72, 2, L);
            b(ps, vc, metal, -0.05, -0.05, -0.98, 0.05, 0.05, -0.88, 2, L);
            b(ps, vc, metal, -0.47, -0.06, -0.06, 0.47, 0.06, 0.06, 0, L);
            b(ps, vc, black, -0.11, -0.11, 1.055, 0.11, 0.11, 1.07, 2, L);
            // The touch-hole: a live ember while the fuse burns.
            boolean lit = firing(e) && e.sinceFired(pt) < SiegeEngineEntity.releaseDelay(Engine.CANNON);
            b(ps, vc, lit ? SiegeCuboids.tex("minecraft:block/magma").tint(0xFFC060) : black, -0.035, 0.2, -0.56, 0.035, 0.24, -0.5, 1,
                lit ? LightTexture.FULL_BRIGHT : L);
            // [loading] The bore served: the sponge in and out, the ladle, the wad, the ball rolled in, the rammer's strokes.
            if (step != null) {
                switch (step) {
                    case SWAB -> {
                        double d = 1.1 - Math.abs(Math.sin(prog * Math.PI * 2)) * 1.0;
                        beam(ps, vc, strip, 0, 0, d, 0, 0, d + 1.8, 0.05, L);
                        b(ps, vc, wool, -0.13, -0.13, d - 0.3, 0.13, 0.13, d, 2, L);
                    }
                    case CHARGE -> {
                        double d = 1.1 - Math.sin(prog * Math.PI) * 1.05;
                        beam(ps, vc, strip, 0, 0, d, 0, 0, d + 1.8, 0.045, L);
                        b(ps, vc, iron, -0.12, -0.12, d - 0.32, 0.12, 0.0, d, 2, L);
                        if (prog < 0.5) b(ps, vc, black, -0.09, -0.02, d - 0.28, 0.09, 0.05, d - 0.04, 2, L);
                    }
                    case WAD -> {
                        double d = 1.35 - prog * 0.55;
                        b(ps, vc, wool, -0.11, -0.11, d - 0.1, 0.11, 0.11, d + 0.06, 2, L);
                    }
                    case BALL -> {
                        double d = 1.38 - prog * 0.6;
                        ps.pushPose();
                        ps.translate(0, 0, d);
                        SiegeCuboids.ball(ps, vc, black, 0.15F, L);
                        ps.popPose();
                    }
                    case RAM_HOME -> {
                        double d = 1.1 - Math.abs(Math.sin(prog * Math.PI * 3)) * 1.05;
                        beam(ps, vc, strip, 0, 0, d, 0, 0, d + 1.8, 0.05, L);
                        b(ps, vc, black, -0.1, -0.1, d - 0.18, 0.1, 0.1, d, 2, L);
                    }
                    case PRIME -> {
                        // The powder horn over the touch-hole, tipped to pour.
                        ps.pushPose();
                        ps.translate(0.0, 0.34, -0.53);
                        ps.mulPose(Axis.ZP.rotationDegrees((float) (-30 - 40 * Math.sin(prog * Math.PI))));
                        b(ps, vc, SiegeCuboids.tex("minecraft:block/bone_block_side"), -0.04, -0.04, -0.04, 0.24, 0.05, 0.05, 0, L);
                        ps.popPose();
                    }
                    default -> { }
                }
            }
            ps.popPose();
        }
        ps.popPose();
    }

    // ------------------------------------------------------------------ the ram

    private void ram(SiegeEngineEntity e, float pt, PoseStack ps, VertexConsumer vc, int L, float build) {
        boolean heave = e.heaveShown();
        int every = SiegeEngineEntity.ramEvery(Math.max(1, e.hands()), heave);
        float since = e.now() - e.blowAt() + pt;
        boolean battering = since < every * 2.2F && e.state() == SiegeEngineEntity.State.READY;
        float idle = (float) Math.sin((e.tickCount + pt) * 0.08) * 2.0F;
        float swing = SiegeAnim.ramSwing(since, every, battering, idle, heave);
        double roll = e.wheelTurn(pt);
        for (int s = -1; s <= 1; s += 2) {
            b(ps, vc, oakLog, s * 0.95 - 0.16, 0.32, -1.95, s * 0.95 + 0.16, 0.62, 1.95, 2, L);
            wheelAt(ps, vc, s * 1.2, 0.45, -1.3, 0.45, 0.16, 6, roll, L);
            wheelAt(ps, vc, s * 1.2, 0.45, 1.3, 0.45, 0.16, 6, roll, L);
        }
        for (double z : new double[]{ -1.75, 0.0, 1.75 }) b(ps, vc, oakLog, -0.95, 0.36, z - 0.14, 0.95, 0.58, z + 0.14, 0, L);
        rodX(ps, vc, ironDark, 0.45, -1.3, -1.3, 1.3, 0.05, 6, 0, L);
        rodX(ps, vc, ironDark, 0.45, 1.3, -1.3, 1.3, 0.05, 6, 0, L);
        if (build > 0.3F) {
            for (int s = -1; s <= 1; s += 2) {
                for (double z : new double[]{ -1.75, 1.75 }) beam(ps, vc, oakLog, s * 0.95, 0.6, z, s * 0.95, 2.05, z, 0.22, L);
                b(ps, vc, oakLog, s * 0.95 - 0.12, 1.92, -1.95, s * 0.95 + 0.12, 2.14, 1.95, 2, L);
                beam(ps, vc, oakLog, s * 0.95, 0.62, -1.6, s * 0.95, 1.95, -0.2, 0.12, L);
                beam(ps, vc, oakLog, s * 0.95, 0.62, 1.6, s * 0.95, 1.95, 0.2, 0.12, L);
            }
            b(ps, vc, dOakLog, -0.12, 2.6, -2.05, 0.12, 2.82, 2.05, 2, L);
            for (double z : new double[]{ -1.75, -0.6, 0.6, 1.75 }) {
                beam(ps, vc, oakLog, -1.05, 2.05, z, 0, 2.72, z, 0.12, L);
                beam(ps, vc, oakLog, 1.05, 2.05, z, 0, 2.72, z, 0.12, L);
            }
            b(ps, vc, oakLog, -0.95, 2.4, -0.98, 0.95, 2.55, -0.82, 0, L);
            b(ps, vc, oakLog, -0.95, 2.4, 0.82, 0.95, 2.55, 0.98, 0, L);
        }
        if (build > 0.6F) {
            // The hide roof, two sloping skins over the rafters, and a skin hanging at the front.
            for (int s = -1; s <= 1; s += 2) {
                ps.pushPose();
                ps.translate(s * 1.18, 1.98, 0);
                ps.mulPose(new Quaternionf().rotationZ((float) Math.atan2(0.82, -s * 1.18)));
                b(ps, vc, hide, 0, -0.03, -2.1, 1.44, 0.03, 2.1, 0, L);
                ps.popPose();
                b(ps, vc, hide, s * 1.16 - 0.03, 1.55, -2.0, s * 1.16 + 0.03, 1.98, 2.0, 2, L);
            }
        }
        if (build > 0.8F) {
            // The log on its chains, swinging; its iron cap.
            double len = 1.45, r = Math.toRadians(swing);
            double dz = Math.sin(r) * len, dy = (1 - Math.cos(r)) * len;
            for (double z : new double[]{ -0.9, 0.9 }) {
                beam(ps, vc, chain, -0.15, 2.48, z, -0.1, 1.33 + dy, z + dz, 0.07, L);
                beam(ps, vc, chain, 0.15, 2.48, z, 0.1, 1.33 + dy, z + dz, 0.07, L);
            }
            ps.pushPose();
            ps.translate(0, 1.05 + dy, dz);
            b(ps, vc, oakLog, -0.27, -0.27, -2.15, 0.27, 0.27, 2.2, 2, L);
            b(ps, vc, iron, -0.33, -0.33, 2.2, 0.33, 0.33, 2.62, 2, L);
            b(ps, vc, ironDark, -0.2, -0.2, 2.62, 0.2, 0.2, 2.84, 2, L);
            for (double z : new double[]{ -0.9, 0.9, -1.9, 1.9 }) b(ps, vc, iron, -0.3, -0.3, z - 0.06, 0.3, 0.3, z + 0.06, 2, L);
            for (int i = 0; i < 4; i++) {
                double a = i * Math.PI / 2 + Math.PI / 4;
                b(ps, vc, ironDark, Math.cos(a) * 0.3 - 0.04, Math.sin(a) * 0.3 - 0.04, 2.25, Math.cos(a) * 0.3 + 0.04, Math.sin(a) * 0.3 + 0.04, 2.55, 2, L);
            }
            ps.popPose();
        }
    }
}
