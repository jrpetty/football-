package com.jrpetty.mcassistant.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Map;

/**
 * [siege] Boxes, beams and rods drawn in the game's own block textures, at the game's own sixteen pixels a block: the faces
 * of a long beam are tiled a block at a time (never stretched), a log's grain runs along its length and its rings show on
 * its ends, a rope is a rope's twist and an iron band is iron. The siege engines are built of these (SiegeEngineRenderer),
 * so they stand in the world as if a player had built them of wood, iron, rope and stone, only finer.
 */
final class SiegeCuboids {

    private SiegeCuboids() {}

    /** A material: the texture on its long sides, on its ends, the way its grain runs (0 x, 1 y, 2 z), and a tint. */
    record Tex(TextureAtlasSprite side, TextureAtlasSprite end, int argb) {
        Tex tint(int rgb) {
            return new Tex(side, end, 0xFF000000 | rgb);
        }
    }

    private static final Map<String, TextureAtlasSprite> SPRITES = new HashMap<>();

    static TextureAtlasSprite sprite(String id) {
        return SPRITES.computeIfAbsent(id, k -> Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(ResourceLocation.parse(k)));
    }

    /** Forget the sprites (the atlas was rebuilt: a resource pack changed). */
    static void reload() {
        SPRITES.clear();
    }

    static Tex tex(String side, String end) {
        return new Tex(sprite(side), sprite(end), 0xFFFFFFFF);
    }

    static Tex tex(String all) {
        TextureAtlasSprite s = sprite(all);
        return new Tex(s, s, 0xFFFFFFFF);
    }

    /**
     * A box from (x0,y0,z0) to (x1,y1,z1), its grain along {@code axis} (0 x, 1 y, 2 z): the sides tiled with the side
     * texture (its grain along the axis), the two ends across the axis with the end texture.
     */
    static void box(PoseStack.Pose pose, VertexConsumer vc, Tex t, float x0, float y0, float z0, float x1, float y1, float z1, int axis, int light) {
        float lx = x1 - x0, ly = y1 - y0, lz = z1 - z0;
        // -Y, +Y: u along x, v along z.
        face(pose, vc, axis == 1 ? t.end() : t.side(), t.argb(), x0, y0, z0, 1, 0, 0, 0, 0, 1, lx, lz, 0, -1, 0, light, axis == 0);
        face(pose, vc, axis == 1 ? t.end() : t.side(), t.argb(), x0, y1, z0, 1, 0, 0, 0, 0, 1, lx, lz, 0, 1, 0, light, axis == 0);
        // -Z, +Z: u along x, v up.
        face(pose, vc, axis == 2 ? t.end() : t.side(), t.argb(), x0, y0, z0, 1, 0, 0, 0, 1, 0, lx, ly, 0, 0, -1, light, axis == 0);
        face(pose, vc, axis == 2 ? t.end() : t.side(), t.argb(), x0, y0, z1, 1, 0, 0, 0, 1, 0, lx, ly, 0, 0, 1, light, axis == 0);
        // -X, +X: u along z, v up.
        face(pose, vc, axis == 0 ? t.end() : t.side(), t.argb(), x0, y0, z0, 0, 0, 1, 0, 1, 0, lz, ly, -1, 0, 0, light, axis == 2);
        face(pose, vc, axis == 0 ? t.end() : t.side(), t.argb(), x1, y0, z0, 0, 0, 1, 0, 1, 0, lz, ly, 1, 0, 0, light, axis == 2);
    }

    /**
     * One face: from its origin along u (ux,uy,uz) for {@code lu} and v (vx,vy,vz) for {@code lv}, tiled a block at a time.
     * {@code swap}: the grain runs along u, so the texture is turned a quarter (its v along u).
     */
    private static void face(PoseStack.Pose pose, VertexConsumer vc, TextureAtlasSprite s, int argb,
                             float ox, float oy, float oz, float ux, float uy, float uz, float vx, float vy, float vz,
                             float lu, float lv, float nx, float ny, float nz, int light, boolean swap) {
        if (lu <= 1e-4F || lv <= 1e-4F) return;
        for (float u = 0; u < lu - 1e-4F; u += 1.0F) {
            float u1 = Math.min(u + 1.0F, lu);
            for (float v = 0; v < lv - 1e-4F; v += 1.0F) {
                float v1 = Math.min(v + 1.0F, lv);
                float du = u1 - u, dv = v1 - v;
                float px0 = ox + ux * u + vx * v, py0 = oy + uy * u + vy * v, pz0 = oz + uz * u + vz * v;
                float px1 = ox + ux * u1 + vx * v, py1 = oy + uy * u1 + vy * v, pz1 = oz + uz * u1 + vz * v;
                float px2 = ox + ux * u1 + vx * v1, py2 = oy + uy * u1 + vy * v1, pz2 = oz + uz * u1 + vz * v1;
                float px3 = ox + ux * u + vx * v1, py3 = oy + uy * u + vy * v1, pz3 = oz + uz * u + vz * v1;
                if (!swap) {
                    // The texture's u across the face, its v up the face (the sprite's top at the far end).
                    float a0 = s.getU(0), a1 = s.getU(du), b0 = s.getV(1.0F), b1 = s.getV(1.0F - dv);
                    vert(pose, vc, px0, py0, pz0, a0, b0, argb, light, nx, ny, nz);
                    vert(pose, vc, px1, py1, pz1, a1, b0, argb, light, nx, ny, nz);
                    vert(pose, vc, px2, py2, pz2, a1, b1, argb, light, nx, ny, nz);
                    vert(pose, vc, px3, py3, pz3, a0, b1, argb, light, nx, ny, nz);
                } else {
                    // Turned: the texture's v along the face's u.
                    float a0 = s.getU(0), a1 = s.getU(dv), b0 = s.getV(1.0F), b1 = s.getV(1.0F - du);
                    vert(pose, vc, px0, py0, pz0, a0, b0, argb, light, nx, ny, nz);
                    vert(pose, vc, px1, py1, pz1, a0, b1, argb, light, nx, ny, nz);
                    vert(pose, vc, px2, py2, pz2, a1, b1, argb, light, nx, ny, nz);
                    vert(pose, vc, px3, py3, pz3, a1, b0, argb, light, nx, ny, nz);
                }
            }
        }
    }

    private static void vert(PoseStack.Pose pose, VertexConsumer vc, float x, float y, float z, float u, float v, int argb, int light, float nx, float ny, float nz) {
        vc.addVertex(pose, x, y, z).setColor(argb).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
    }

    /** A box centred on (cx, cy, cz), {@code w} across x, {@code h} up, {@code d} along z. */
    static void centred(PoseStack.Pose pose, VertexConsumer vc, Tex t, float cx, float cy, float cz, float w, float h, float d, int axis, int light) {
        box(pose, vc, t, cx - w / 2, cy - h / 2, cz - d / 2, cx + w / 2, cy + h / 2, cz + d / 2, axis, light);
    }

    /** A beam (or rope, or rod) {@code thick} square from point a to point b, its grain along it. */
    static void beam(PoseStack ps, VertexConsumer vc, Tex t, float ax, float ay, float az, float bx, float by, float bz, float thick, int light) {
        float dx = bx - ax, dy = by - ay, dz = bz - az;
        float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 1e-4F) return;
        ps.pushPose();
        ps.translate(ax, ay, az);
        ps.mulPose(new Quaternionf().rotationTo(0, 0, 1, dx / len, dy / len, dz / len));
        box(ps.last(), vc, t, -thick / 2, -thick / 2, 0, thick / 2, thick / 2, len, 2, light);
        ps.popPose();
    }

    /** A round thing along z (a drum, a barrel, an axle, a log): {@code sides} plates round it, radius r, from z0 to z1. */
    static void rod(PoseStack ps, VertexConsumer vc, Tex t, float r, float z0, float z1, int sides, float turn, int light) {
        float plate = (float) (2 * r * Math.tan(Math.PI / sides)) * 1.02F;
        for (int i = 0; i < sides; i++) {
            ps.pushPose();
            ps.mulPose(new Quaternionf().rotationZ((float) (2 * Math.PI * i / sides) + turn));
            box(ps.last(), vc, t, -plate / 2, r - 0.04F, z0, plate / 2, r, z1, 2, light);
            ps.popPose();
        }
        // Its ends.
        float c = r * 0.93F;
        box(ps.last(), vc, new Tex(t.end(), t.end(), t.argb()), -c * 0.72F, -c * 0.72F, z0 + 0.01F, c * 0.72F, c * 0.72F, z1 - 0.01F, 2, light);
    }

    /** A wheel in the y-z plane, centred, radius r, {@code thick} across x: a rim of plates, spokes, a hub; turned {@code turn} rad. */
    static void wheel(PoseStack ps, VertexConsumer vc, Tex rim, Tex spoke, Tex hub, float r, float thick, int spokes, float turn, boolean tyre, Tex iron, int light) {
        int segs = 12;
        float plate = (float) (2 * r * Math.tan(Math.PI / segs)) * 1.04F;
        for (int i = 0; i < segs; i++) {
            ps.pushPose();
            ps.mulPose(new Quaternionf().rotationX((float) (2 * Math.PI * i / segs) + turn));
            box(ps.last(), vc, rim, -thick / 2, r - 0.12F, -plate / 2, thick / 2, r, plate / 2, 2, light);
            if (tyre) box(ps.last(), vc, iron, -thick / 2 - 0.01F, r - 0.01F, -plate / 2, thick / 2 + 0.01F, r + 0.03F, plate / 2, 2, light);
            ps.popPose();
        }
        for (int i = 0; i < spokes; i++) {
            ps.pushPose();
            ps.mulPose(new Quaternionf().rotationX((float) (2 * Math.PI * i / spokes) + turn));
            box(ps.last(), vc, spoke, -thick / 4, 0, -0.035F, thick / 4, r - 0.1F, 0.035F, 1, light);
            ps.popPose();
        }
        box(ps.last(), vc, hub, -thick / 2 - 0.05F, -0.09F, -0.09F, thick / 2 + 0.05F, 0.09F, 0.09F, 0, light);
    }

    /** A rough ball of radius r (three boxes crossed, a little turned): a stone, a shot. */
    static void ball(PoseStack ps, VertexConsumer vc, Tex t, float r, int light) {
        float a = r * 1.42F, b = r * 1.1F;
        box(ps.last(), vc, t, -b / 2 * 1.3F, -b / 2 * 1.3F, -b / 2 * 1.3F, b / 2 * 1.3F, b / 2 * 1.3F, b / 2 * 1.3F, 1, light);
        ps.pushPose();
        ps.mulPose(new Quaternionf().rotationXYZ(0.785F, 0.0F, 0.0F));
        box(ps.last(), vc, t, -b * 0.62F, -a * 0.5F, -a * 0.5F, b * 0.62F, a * 0.5F, a * 0.5F, 1, light);
        ps.popPose();
        ps.pushPose();
        ps.mulPose(new Quaternionf().rotationXYZ(0.0F, 0.785F, 0.785F));
        box(ps.last(), vc, t, -a * 0.5F, -a * 0.5F, -b * 0.62F, a * 0.5F, a * 0.5F, b * 0.62F, 1, light);
        ps.popPose();
    }

    static Vector3f v(float x, float y, float z) {
        return new Vector3f(x, y, z);
    }
}
