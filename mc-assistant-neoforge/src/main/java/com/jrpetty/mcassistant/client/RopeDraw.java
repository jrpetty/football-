package com.jrpetty.mcassistant.client;

import com.jrpetty.mcassistant.McAssistantMod;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import org.joml.Vector3f;

/**
 * [harbour] Rope drawn as rope: a thin tarred line from one point to another with the least sag, its four faces lit like
 * anything else; and a shroud's ratlines, the short rungs between it and the next shroud that a hand climbs aloft by. Used by
 * the masthead's renderer (a moored ship's rigging) and the ship under sail's.
 */
public final class RopeDraw {

    private RopeDraw() {}

    public static final ResourceLocation ROPE = ResourceLocation.fromNamespaceAndPath(McAssistantMod.MODID, "block/rigging_rope");
    public static final ResourceLocation CANVAS = ResourceLocation.fromNamespaceAndPath(McAssistantMod.MODID, "block/sail_canvas");

    public static TextureAtlasSprite sprite(ResourceLocation id) {
        return Minecraft.getInstance().getModelManager().getAtlas(TextureAtlas.LOCATION_BLOCKS).getSprite(id);
    }

    /** One rope, x0..x1 in the pose's frame, so thick, with a little sag. */
    public static void rope(PoseStack.Pose pose, VertexConsumer vc, TextureAtlasSprite sp, float x0, float y0, float z0, float x1, float y1, float z1,
                            float thick, float sag, int light) {
        float len = (float) Math.sqrt((x1 - x0) * (x1 - x0) + (y1 - y0) * (y1 - y0) + (z1 - z0) * (z1 - z0));
        if (len < 1e-3F) return;
        int n = Math.max(1, Math.min(8, (int) (len / 3)));
        float px = x0, py = y0, pz = z0;
        for (int i = 1; i <= n; i++) {
            float t = i / (float) n;
            float x = x0 + (x1 - x0) * t, y = y0 + (y1 - y0) * t - sag * len * 4 * t * (1 - t), z = z0 + (z1 - z0) * t;
            segment(pose, vc, sp, px, py, pz, x, y, z, thick, light);
            px = x;
            py = y;
            pz = z;
        }
    }

    /** A straight piece of rope: a square tube. */
    public static void segment(PoseStack.Pose pose, VertexConsumer vc, TextureAtlasSprite sp, float x0, float y0, float z0, float x1, float y1, float z1,
                               float thick, int light) {
        Vector3f d = new Vector3f(x1 - x0, y1 - y0, z1 - z0);
        if (d.lengthSquared() < 1e-8F) return;
        d.normalize();
        Vector3f up = Math.abs(d.y) > 0.95F ? new Vector3f(1, 0, 0) : new Vector3f(0, 1, 0);
        Vector3f p1 = new Vector3f(d).cross(up).normalize().mul(thick / 2);
        Vector3f p2 = new Vector3f(d).cross(p1).normalize().mul(thick / 2);
        float u0 = sp.getU0(), u1 = sp.getU1(), v0 = sp.getV0(), v1 = sp.getV1();
        Vector3f[] corners = { new Vector3f(p1).add(p2), new Vector3f(p1).sub(p2), new Vector3f(p1).negate().sub(p2), new Vector3f(p1).negate().add(p2) };
        for (int i = 0; i < 4; i++) {
            Vector3f a = corners[i], b = corners[(i + 1) % 4];
            Vector3f nrm = new Vector3f(a).add(b).normalize();
            quad(pose, vc, x0 + a.x, y0 + a.y, z0 + a.z, x1 + a.x, y1 + a.y, z1 + a.z, x1 + b.x, y1 + b.y, z1 + b.z, x0 + b.x, y0 + b.y, z0 + b.z,
                nrm, u0, v0, u1, v1, light, 0xFFFFFFFF);
        }
    }

    public static void quad(PoseStack.Pose pose, VertexConsumer vc, float ax, float ay, float az, float bx, float by, float bz, float cx, float cy, float cz,
                            float dx, float dy, float dz, Vector3f n, float u0, float v0, float u1, float v1, int light, int argb) {
        vc.addVertex(pose, ax, ay, az).setColor(argb).setUv(u0, v0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, n.x, n.y, n.z);
        vc.addVertex(pose, bx, by, bz).setColor(argb).setUv(u1, v0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, n.x, n.y, n.z);
        vc.addVertex(pose, cx, cy, cz).setColor(argb).setUv(u1, v1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, n.x, n.y, n.z);
        vc.addVertex(pose, dx, dy, dz).setColor(argb).setUv(u0, v1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, n.x, n.y, n.z);
    }

    /** A shroud's ratlines to the next shroud: rungs every so often from near its foot to two thirds of the way up. */
    public static void ratlines(PoseStack.Pose pose, VertexConsumer vc, TextureAtlasSprite sp, float[] a, float[] b, int light) {
        // a, b: {x0,y0,z0 (top), x1,y1,z1 (foot)} of two shrouds
        for (float t = 0.08F; t < 0.72F; t += 0.07F) {
            float ax = a[3] + (a[0] - a[3]) * t, ay = a[4] + (a[1] - a[4]) * t, az = a[5] + (a[2] - a[5]) * t;
            float bx = b[3] + (b[0] - b[3]) * t, by = b[4] + (b[1] - b[4]) * t, bz = b[5] + (b[2] - b[5]) * t;
            segment(pose, vc, sp, ax, ay, az, bx, by, bz, 0.035F, light);
        }
    }
}
