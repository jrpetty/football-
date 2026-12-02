package com.jrpetty.mcassistant.client;

import com.jrpetty.mcassistant.block.FurledSailBlock;
import com.jrpetty.mcassistant.entity.ShipDesign;
import com.jrpetty.mcassistant.entity.ShipEntity;
import com.jrpetty.mcassistant.item.HarbourItems;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * [harbour] A ship under sail, drawn. Her hull is her plan's blocks, baked once into a mesh (faces between two solid blocks
 * of hers left out) and drawn each frame turned to her heading, rocking on the swell and heeling to her canvas. Her canvas is
 * drawn as cloth: each sail let fall from its yard as she sets it (the furled roll on the yard goes as the sail comes down),
 * filling and bellying forward with the wind as she gathers way, shivering at the leech while she is luffing or hove to; her
 * colours stream from every masthead and her ensign from its staff; her standing rigging is rope, with ratlines up the
 * shrouds. Far off, the rope and the ratlines are left out, and the cloth drawn coarser.
 */
public class ShipRenderer extends EntityRenderer<ShipEntity> {

    /** One vertex: where (her frame), the atlas place, the colour, the normal. */
    private record Mesh(float[] pos, float[] uv, int[] colour, float[] normal, int count) {}

    private record Baked(Mesh solid, Mesh translucent) {}

    private static final Map<Long, Baked> CACHE = new HashMap<>();

    public ShipRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        this.shadowRadius = 0F;
    }

    @Override
    public ResourceLocation getTextureLocation(ShipEntity entity) {
        return TextureAtlas.LOCATION_BLOCKS;
    }

    @Override
    public boolean shouldRender(ShipEntity e, net.minecraft.client.renderer.culling.Frustum frustum, double x, double y, double z) {
        return true;
    }

    // ------------------------------------------------------------------ the bake

    private static Baked baked(ShipEntity e, boolean set) {
        if (e.fittingVersion() > 0 || e.isVisitor()) {
            // Fitted out by her people (or a ship from over the sea): her own plan's mesh, made again when her fitting changes.
            ShipDesign.Plan p = e.plan();
            Baked[] two = FITTED.computeIfAbsent(p, k -> new Baked[2]);
            int i = set ? 1 : 0;
            if (two[i] == null) two[i] = bake(p, set);
            return two[i];
        }
        long key = ((long) e.kind().ordinal() << 40) | ((long) e.colour().getId() << 8) | (set ? 1 : 0);
        return CACHE.computeIfAbsent(key, k -> bake(e.plan(), set));
    }

    private static final Map<ShipDesign.Plan, Baked[]> FITTED = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());
    private static final Map<ShipDesign.Plan, List<Drawn>> ANIMATED = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    /**
     * Her blocks drawn by their block entity's renderer (beds, chests and the like on her): each drawn as it stands in its own
     * place, turned as her plan has it, never as its item. A bed's item is both halves lying north to south, so drawn at each
     * half's place it would put a whole bed through her side or her bulkhead; drawn as a block entity each half is its own
     * piece, turned to its facing, within its own block.
     */
    private static List<Drawn> animated(ShipDesign.Plan p) {
        return ANIMATED.computeIfAbsent(p, k -> {
            List<Drawn> out = new java.util.ArrayList<>();
            for (ShipDesign.Cell c : ShipDesign.drawnByBlockEntity(k)) {
                if (!(c.state().getBlock() instanceof EntityBlock eb)) continue;
                // Placed outside the world's height: nothing in the world is ever taken for its other half or its light.
                BlockEntity be = eb.newBlockEntity(new BlockPos(0, OUT_OF_WORLD, 0), c.state());
                if (be != null) out.add(new Drawn(c, be));
            }
            return out;
        });
    }

    private record Drawn(ShipDesign.Cell cell, BlockEntity be) {}

    /** Over any world's build height (2031 at the most) yet a place the game can pack: a block entity drawn on her finds no neighbour there. */
    private static final int OUT_OF_WORLD = 2040;

    /** Forget the baked hulls (a resource reload). */
    public static void forget() {
        CACHE.clear();
        FITTED.clear();
        ANIMATED.clear();
    }

    private static final class Builder {
        float[] pos = new float[3 * 4096], uv = new float[2 * 4096], normal = new float[3 * 4096];
        int[] colour = new int[4096];
        int n;

        void add(float x, float y, float z, float u, float v, int c, float nx, float ny, float nz) {
            if (n >= colour.length) {
                int m = colour.length * 2;
                pos = java.util.Arrays.copyOf(pos, 3 * m);
                uv = java.util.Arrays.copyOf(uv, 2 * m);
                normal = java.util.Arrays.copyOf(normal, 3 * m);
                colour = java.util.Arrays.copyOf(colour, m);
            }
            pos[3 * n] = x;
            pos[3 * n + 1] = y;
            pos[3 * n + 2] = z;
            uv[2 * n] = u;
            uv[2 * n + 1] = v;
            colour[n] = c;
            normal[3 * n] = nx;
            normal[3 * n + 1] = ny;
            normal[3 * n + 2] = nz;
            n++;
        }

        Mesh mesh() {
            return new Mesh(pos, uv, colour, normal, n);
        }
    }

    static Baked bake(ShipDesign.Plan plan, boolean set) {
        BlockRenderDispatcher br = Minecraft.getInstance().getBlockRenderer();
        Map<Long, ShipDesign.Cell> m = plan.byKey();
        Builder solid = new Builder(), clear = new Builder();
        RandomSource rand = RandomSource.create(42);
        for (ShipDesign.Cell c : plan.cells) {
            if (c.role() == ShipDesign.Role.AIR || c.role() == ShipDesign.Role.FLAG) continue;
            BlockState st = c.state();
            if (set && st.getBlock() instanceof FurledSailBlock) st = st.setValue(FurledSailBlock.SET, true);
            if (st.getRenderShape() != RenderShape.MODEL) continue;
            BakedModel model = br.getBlockModel(st);
            boolean translucent = ItemBlockRenderTypes.getChunkRenderType(st) == RenderType.translucent();
            Builder out = translucent ? clear : solid;
            int tint = -1;
            for (Direction d : DIRS) {
                if (d != null) {
                    ShipDesign.Cell n = m.get(ShipDesign.pack(c.a() + d.getStepX(), c.b() + d.getStepZ(), c.y() + d.getStepY()));
                    if (n != null && n.role() != ShipDesign.Role.AIR && n.role() != ShipDesign.Role.FLAG
                        && n.state().isSolidRender(EmptyBlockGetter.INSTANCE, BlockPos.ZERO) && st.isSolidRender(EmptyBlockGetter.INSTANCE, BlockPos.ZERO)) continue;
                }
                rand.setSeed(42);
                List<BakedQuad> quads = model.getQuads(st, d, rand, ModelData.EMPTY, null);
                for (BakedQuad q : quads) {
                    int[] v = q.getVertices();
                    int stride = v.length / 4;
                    Vector3f nrm = new Vector3f(q.getDirection().getStepX(), q.getDirection().getStepY(), q.getDirection().getStepZ());
                    int col = 0xFFFFFFFF;
                    if (q.isTinted()) {
                        if (tint == -1) tint = Minecraft.getInstance().getBlockColors().getColor(st, null, null, q.getTintIndex());
                        col = 0xFF000000 | (tint & 0xFFFFFF);
                    }
                    float shade = q.isShade() ? 1F : 1F;
                    int sc = shadeColour(col, shade);
                    for (int i = 0; i < 4; i++) {
                        int o = i * stride;
                        float x = Float.intBitsToFloat(v[o]) + c.a() - 0.5F, y = Float.intBitsToFloat(v[o + 1]) + c.y(),
                            z = Float.intBitsToFloat(v[o + 2]) + c.b() - 0.5F;
                        float u = Float.intBitsToFloat(v[o + 4]), w = Float.intBitsToFloat(v[o + 5]);
                        out.add(x, y, z, u, w, sc, nrm.x, nrm.y, nrm.z);
                    }
                }
            }
        }
        return new Baked(solid.mesh(), clear.mesh());
    }

    private static int shadeColour(int argb, float s) {
        int r = (int) (((argb >> 16) & 255) * s), g = (int) (((argb >> 8) & 255) * s), b = (int) ((argb & 255) * s);
        return (argb & 0xFF000000) | (r << 16) | (g << 8) | b;
    }

    private static final Direction[] DIRS = { null, Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST };

    // ------------------------------------------------------------------ the frame

    @Override
    public void render(ShipEntity e, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        float time = e.tickCount + partial;
        float sail = e.sail();
        float speed = e.speedNow();
        ShipDesign.Plan plan = e.plan();
        double dist = this.entityRenderDispatcher.distanceToSqr(e);
        boolean near = dist < 110 * 110, mid = dist < 220 * 220;
        float fill = Mth.clamp(sail * (0.45F + 0.55F * Math.min(1F, speed / (float) plan.kind.speed)), 0F, 1F);
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-Mth.rotLerp(partial, e.headingO, e.heading())));
        // The swell under her, and her heel to her canvas.
        float calm = e.swayAmount();                                            // eased out alongside: no jolt at her berth
        float roll = (Mth.sin(time * 0.045F) * 0.9F + fill * 3.2F) * calm;
        float pitch = Mth.sin(time * 0.031F + 1.3F) * 0.55F * calm;
        pose.mulPose(Axis.XP.rotationDegrees(roll));
        pose.mulPose(Axis.ZP.rotationDegrees(pitch));
        pose.translate(0, Mth.sin(time * 0.06F) * 0.04F * calm, 0);
        Baked b = baked(e, sail > 0.12F);
        PoseStack.Pose p = pose.last();
        draw(p, buffers.getBuffer(Sheets.cutoutBlockSheet()), b.solid(), light);
        if (b.translucent().count() > 0) draw(p, buffers.getBuffer(Sheets.translucentCullBlockSheet()), b.translucent(), light);
        if (near) {
            net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher bes = Minecraft.getInstance().getBlockEntityRenderDispatcher();
            for (Drawn d : animated(plan)) {
                BlockEntityRenderer<BlockEntity> r = bes.getRenderer(d.be());
                if (r == null) continue;
                ShipDesign.Cell c = d.cell();
                d.be().setLevel(e.level());
                pose.pushPose();
                pose.translate(c.a() - 0.5F, c.y(), c.b() - 0.5F);
                r.render(d.be(), partial, pose, buffers, light, OverlayTexture.NO_OVERLAY);
                pose.popPose();
            }
        }
        VertexConsumer vc = buffers.getBuffer(Sheets.cutoutBlockSheet());
        if (sail > 0.01F) sails(p, vc, plan, sail, fill, time, light, mid ? 1 : 2);
        flags(p, vc, plan, e, time, light, fill);
        if (near) rigging(p, vc, plan, light);
        pose.popPose();
        super.render(e, yaw, partial, pose, buffers, light);
    }

    private static void draw(PoseStack.Pose p, VertexConsumer vc, Mesh m, int light) {
        float[] pos = m.pos(), uv = m.uv(), n = m.normal();
        int[] col = m.colour();
        for (int i = 0; i < m.count(); i++) {
            vc.addVertex(p, pos[3 * i], pos[3 * i + 1], pos[3 * i + 2]).setColor(col[i]).setUv(uv[2 * i], uv[2 * i + 1])
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(p, n[3 * i], n[3 * i + 1], n[3 * i + 2]);
        }
    }

    // ------------------------------------------------------------------ canvas

    private interface Surface {
        /** The point of the sail at (s across, t down), its frame. */
        Vector3f at(float s, float t);
    }

    private static void sails(PoseStack.Pose p, VertexConsumer vc, ShipDesign.Plan plan, float sail, float fill, float time, int light, int coarse) {
        TextureAtlasSprite sp = RopeDraw.sprite(RopeDraw.CANVAS);
        int canvas = 0xFF000000 | plan.canvas;
        for (ShipDesign.Sail s : plan.sails) {
            final float flap = (1F - fill) * 0.18F;
            switch (s.kind()) {
                case SQUARE -> {
                    float h = (s.y0() - s.y1()) * sail, w0 = s.w0(), w1 = s.w0() + (s.w1() - s.w0()) * sail;
                    float depth = fill * Math.max(w0, w1) * 0.22F;
                    float ax = s.a0() + 0.18F;
                    Surface surf = (u, t) -> {
                        float half = w0 + (w1 - w0) * t;
                        float bz = -half + 2 * half * u;
                        float belly = depth * Mth.sin((float) Math.PI * u) * Mth.sin((float) Math.PI * Math.min(1F, t * 0.95F + 0.05F));
                        float shiver = flap * Mth.sin(time * 0.55F + u * 7F + t * 5F) * t;
                        return new Vector3f(ax + belly + shiver - 0.5F, s.y0() - h * t, bz);
                    };
                    cloth(p, vc, sp, surf, Math.max(2, (int) Math.ceil(2 * Math.max(w0, w1)) / coarse), Math.max(2, (int) Math.ceil(h) / coarse + 1),
                        light, canvas);
                }
                case GAFF -> {
                    float depth = fill * 0.9F;
                    Surface surf = (u, t) -> {
                        float t2 = t * sail;
                        float lx = s.a0(), ly = s.y1() + (s.y0() - s.y1()) * t2;
                        float ex = s.a1(), ey = s.y1() + (s.w0() - s.y1()) * t2;
                        float x = lx + (ex - lx) * u, y = ly + (ey - ly) * u;
                        float belly = depth * Mth.sin((float) Math.PI * u) * Mth.sin((float) Math.PI * Math.max(0.05F, t));
                        float shiver = flap * Mth.sin(time * 0.6F + u * 6F) * u;
                        return new Vector3f(x - 0.5F, y, belly + shiver);
                    };
                    cloth(p, vc, sp, surf, Math.max(2, (int) Math.abs(s.a0() - s.a1()) / coarse), Math.max(2, (int) (s.w0() - s.y1()) / coarse), light, canvas);
                }
                case JIB -> {
                    float depth = fill * 0.7F;
                    Surface surf = (u, t) -> {
                        // u along the stay from the tack (bowsprit) to the head; t from the stay out to the clew.
                        float tx = s.a1(), ty = s.y1(), hx = s.a0(), hy = s.y0(), cx = s.w1(), cy = s.w0();
                        float sx = tx + (hx - tx) * u * sail, sy = ty + (hy - ty) * u * sail;
                        float x = sx + (cx - sx) * t * (1 - u * 0.85F), y = sy + (cy - sy) * t * (1 - u * 0.85F);
                        float belly = depth * Mth.sin((float) Math.PI * t) * (1 - u * 0.6F);
                        float shiver = flap * Mth.sin(time * 0.7F + u * 8F) * t;
                        return new Vector3f(x - 0.5F, y, belly + shiver);
                    };
                    cloth(p, vc, sp, surf, 4, 3, light, canvas);
                }
            }
        }
    }

    /** A sheet of cloth over (0..1)², both faces, each cell the canvas's sprite (its seams a block apart). */
    private static void cloth(PoseStack.Pose p, VertexConsumer vc, TextureAtlasSprite sp, Surface f, int nu, int nt, int light, int argb) {
        nu = Math.min(nu, 16);
        nt = Math.min(nt, 12);
        Vector3f[][] g = new Vector3f[nu + 1][nt + 1];
        for (int i = 0; i <= nu; i++) for (int j = 0; j <= nt; j++) g[i][j] = f.at(i / (float) nu, j / (float) nt);
        float u0 = sp.getU0(), u1 = sp.getU1(), v0 = sp.getV0(), v1 = sp.getV1();
        for (int i = 0; i < nu; i++) {
            for (int j = 0; j < nt; j++) {
                Vector3f a = g[i][j], b = g[i + 1][j], c = g[i + 1][j + 1], d = g[i][j + 1];
                Vector3f n = new Vector3f(b).sub(a).cross(new Vector3f(d).sub(a)).normalize();
                if (!Float.isFinite(n.x)) n.set(1, 0, 0);
                RopeDraw.quad(p, vc, a.x, a.y, a.z, b.x, b.y, b.z, c.x, c.y, c.z, d.x, d.y, d.z, n, u0, v0, u1, v1, light, argb);
                Vector3f m = new Vector3f(n).negate();
                RopeDraw.quad(p, vc, d.x, d.y, d.z, c.x, c.y, c.z, b.x, b.y, b.z, a.x, a.y, a.z, m, u0, v1, u1, v0, light, argb);
            }
        }
    }

    // ------------------------------------------------------------------ colours

    private static void flags(PoseStack.Pose p, VertexConsumer vc, ShipDesign.Plan plan, ShipEntity e, float time, int light, float fill) {
        TextureAtlasSprite sp = Minecraft.getInstance().getModelManager().getAtlas(TextureAtlas.LOCATION_BLOCKS)
            .getSprite(ResourceLocation.withDefaultNamespace("block/white_wool"));
        int colour = 0xFF000000 | e.colour().getTextureDiffuseColor();
        float stream = 0.35F + 0.65F * fill;
        for (ShipDesign.Cell c : plan.cells) {
            if (c.role() != ShipDesign.Role.FLAG) continue;
            boolean pennant = c.y() > plan.mainDeck + 6;
            float len = pennant ? 3.2F : 2.2F, wide = pennant ? 0.55F : 1.3F;
            float x0 = c.a() - 0.5F + 0.5F, y0 = c.y() + (pennant ? 0.4F : 1.4F), z0 = c.b() - 0.5F + 0.5F;
            Surface f = (u, t) -> {
                float w = wide * (pennant ? 1 - u * 0.8F : 1);
                float wave = Mth.sin(time * 0.35F - u * 4F) * 0.28F * u * (1.2F - stream * 0.5F);
                float droop = (1 - stream) * u * len * 0.6F;
                return new Vector3f(x0 + u * len * stream, y0 - t * w - droop, z0 + wave);
            };
            cloth(p, vc, sp, f, pennant ? 6 : 5, 2, light, colour);
            if (!pennant) {
                // The staff it flies from.
                RopeDraw.segment(p, vc, RopeDraw.sprite(RopeDraw.ROPE), x0, c.y() - 0.2F, z0, x0, y0 + 0.2F, z0, 0.08F, light);
            }
        }
    }

    // ------------------------------------------------------------------ rope

    private static void rigging(PoseStack.Pose p, VertexConsumer vc, ShipDesign.Plan plan, int light) {
        TextureAtlasSprite sp = RopeDraw.sprite(RopeDraw.ROPE);
        for (List<ShipDesign.Rope> ropes : plan.ropes.values()) {
            for (int i = 0; i < ropes.size(); i++) {
                ShipDesign.Rope r = ropes.get(i);
                RopeDraw.rope(p, vc, sp, r.a0() - 0.5F, r.y0(), r.b0() - 0.5F, r.a1() - 0.5F, r.y1(), r.b1() - 0.5F, 0.06F, 0.008F, light);
                if (r.ratlines() && i + 1 < ropes.size()) {
                    ShipDesign.Rope n = ropes.get(i + 1);
                    RopeDraw.ratlines(p, vc, sp, new float[]{ r.a0() - 0.5F, r.y0(), r.b0() - 0.5F, r.a1() - 0.5F, r.y1(), r.b1() - 0.5F },
                        new float[]{ n.a0() - 0.5F, n.y0(), n.b0() - 0.5F, n.a1() - 0.5F, n.y1(), n.b1() - 0.5F }, light);
                }
            }
        }
    }

    /** Tests and the stage: is the furled sail block what the hull draws while she is under sail? */
    static boolean drawsSet() {
        return HarbourItems.FURLED_SAIL.get().defaultBlockState().hasProperty(FurledSailBlock.SET);
    }
}
