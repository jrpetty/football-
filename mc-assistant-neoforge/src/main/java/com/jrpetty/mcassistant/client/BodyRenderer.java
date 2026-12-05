package com.jrpetty.mcassistant.client;

import com.jrpetty.mcassistant.McAssistantMod;
import com.jrpetty.mcassistant.entity.BodyEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.netty.buffer.Unpooled;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * [detective] A body, drawn as the person it was, at rest: a folk in its own face, hair and clothes (a stand-in of it,
 * dressed from the looks the server kept, eyes closed), a player in its own skin, a soldier in its kit. It lies on its
 * back or turned on its side, along the way it fell, tilted with the ground under it (BodyEntity reads the slope), the
 * back of it on the ground and never through it. Past the detail distance it is a covered shape under a sheet; nothing is
 * drawn of a player whose own dying body the client still shows.
 */
public class BodyRenderer extends EntityRenderer<BodyEntity> {

    private static final ResourceLocation SHEET = ResourceLocation.fromNamespaceAndPath(McAssistantMod.MODID, "textures/entity/body_sheet.png");
    private final PlayerModel<Player> wide, slim;
    /** A stand-in of each body's person, dressed once. */
    private static final Map<BodyEntity, java.util.Optional<LivingEntity>> STAND_INS = new WeakHashMap<>();

    public BodyRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        this.wide = new PlayerModel<>(ctx.bakeLayer(ModelLayers.PLAYER), false);
        this.slim = new PlayerModel<>(ctx.bakeLayer(ModelLayers.PLAYER_SLIM), true);
        this.shadowRadius = 0.55F;
        this.shadowStrength = 0.6F;
    }

    @Override
    public ResourceLocation getTextureLocation(BodyEntity b) {
        return SHEET;
    }

    @Override
    public void render(BodyEntity b, float yaw, float pt, PoseStack ps, MultiBufferSource buf, int light) {
        CompoundTag info = b.info();
        String kind = info.getString("kind");
        UUID who = info.hasUUID("who") ? info.getUUID("who") : null;
        Minecraft mc = Minecraft.getInstance();
        if ("player".equals(kind) && who != null && mc.level != null) {
            Player still = mc.level.getPlayerByUUID(who);
            if (still != null && still.isDeadOrDying()) return;            // its own dying body is still drawn
        }
        int pose = info.getInt("pose");
        float tilt = info.getFloat("tilt"), roll = info.getFloat("roll");
        boolean baby = info.getBoolean("baby");
        float len = baby ? 0.5F : 0.9F;
        double far = mc.gameRenderer.getMainCamera().getPosition().distanceToSqr(b.position());
        int detail = com.jrpetty.mcassistant.DetectiveConfig.bodyDetail();
        ps.pushPose();
        ps.mulPose(Axis.YP.rotationDegrees(-b.getYRot()));
        ps.translate(0.0, info.getFloat("lift"), 0.0);                  // up to the line it rests along (BodyEntity.settle)
        ps.mulPose(Axis.XP.rotationDegrees(-tilt));
        ps.mulPose(Axis.ZP.rotationDegrees(roll));
        if (far > (double) detail * detail || info.getBoolean("covered")) {
            sheet(ps, buf, light, len);
            ps.popPose();
            return;
        }
        ps.translate(0.0, pose == 1 ? 0.26 : 0.13, -len);
        if (pose == 1) ps.mulPose(Axis.ZP.rotationDegrees(78F));
        ps.mulPose(Axis.XP.rotationDegrees(90F));
        if (baby) ps.scale(0.55F, 0.55F, 0.55F);
        if ("player".equals(kind)) player(b, who, info, ps, buf, light, pose);
        else standIn(b, info, ps, buf, light, pt);
        ps.popPose();
        super.render(b, yaw, pt, ps, buf, light);
    }

    /** A player, in its own skin, its limbs at rest. */
    private void player(BodyEntity b, UUID who, CompoundTag info, PoseStack ps, MultiBufferSource buf, int light, int pose) {
        PlayerSkin skin = null;
        var conn = Minecraft.getInstance().getConnection();
        if (conn != null && who != null) {
            var pi = conn.getPlayerInfo(who);
            if (pi != null) skin = pi.getSkin();
        }
        if (skin == null) skin = who == null ? DefaultPlayerSkin.get(new UUID(0L, 0L)) : DefaultPlayerSkin.get(who);
        PlayerModel<Player> m = skin.model() == PlayerSkin.Model.SLIM ? slim : wide;
        m.young = false;
        m.attackTime = 0;
        m.riding = false;
        m.crouching = false;
        resetLimbs(m, pose, b.getId());
        ps.pushPose();
        ps.scale(-1.0F, -1.0F, 1.0F);
        ps.translate(0.0F, -1.501F, 0.0F);
        VertexConsumer vc = buf.getBuffer(RenderType.entityCutoutNoCull(skin.texture()));
        m.renderToBuffer(ps, vc, light, OverlayTexture.NO_OVERLAY);
        ps.popPose();
    }

    /** At rest: arms loose at the sides or flung a little out, a knee bent, the head turned a touch. */
    private static void resetLimbs(PlayerModel<Player> m, int pose, int seed) {
        float k = (seed % 5) / 5F;
        m.head.xRot = 0.1F;
        m.head.yRot = pose == 1 ? 0F : (k - 0.5F) * 0.8F;
        m.head.zRot = 0;
        m.body.xRot = 0;
        m.rightArm.xRot = pose == 1 ? -0.9F : -0.1F;
        m.rightArm.yRot = 0;
        m.rightArm.zRot = 0.35F + k * 0.4F;
        m.leftArm.xRot = pose == 1 ? -0.6F : -0.05F;
        m.leftArm.yRot = 0;
        m.leftArm.zRot = -0.25F - (1 - k) * 0.5F;
        m.rightLeg.xRot = pose == 1 ? -0.7F : -0.05F;
        m.rightLeg.yRot = 0;
        m.rightLeg.zRot = 0.08F;
        m.leftLeg.xRot = pose == 1 ? -0.3F : -0.25F * k;
        m.leftLeg.yRot = 0;
        m.leftLeg.zRot = -0.08F;
        m.hat.copyFrom(m.head);
        m.jacket.copyFrom(m.body);
        m.rightSleeve.copyFrom(m.rightArm);
        m.leftSleeve.copyFrom(m.leftArm);
        m.rightPants.copyFrom(m.rightLeg);
        m.leftPants.copyFrom(m.leftLeg);
    }

    /** A folk (or a creature): a stand-in dressed in its own looks, drawn by its own renderer, eyes closed. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private void standIn(BodyEntity b, CompoundTag info, PoseStack ps, MultiBufferSource buf, int light, float pt) {
        LivingEntity e = STAND_INS.computeIfAbsent(b, x -> java.util.Optional.ofNullable(dress(x, info))).orElse(null);
        if (e == null) {
            sheet(ps, buf, light, 0.9F);
            return;
        }
        e.setYRot(180F);
        e.yRotO = 180F;
        e.setYBodyRot(180F);
        e.yBodyRotO = 180F;
        e.setYHeadRot(180F);
        e.yHeadRotO = 180F;
        e.setXRot(0);
        var r = Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(e);
        boolean was = FolkPortrait.drawing();
        FolkPortrait.drawing(true);
        try {
            ((EntityRenderer) r).render(e, 0F, pt, ps, buf, light);
        } catch (RuntimeException ex) {
            STAND_INS.put(b, java.util.Optional.empty());
        } finally {
            FolkPortrait.drawing(was);
        }
    }

    private static LivingEntity dress(BodyEntity b, CompoundTag info) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return null;
        EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.get(ResourceLocation.tryParse(info.getString("type")));
        Entity made = type == null ? null : type.create(mc.level);
        if (!(made instanceof LivingEntity e)) return null;
        byte[] data = info.getByteArray("data");
        if (data.length > 0) {
            RegistryFriendlyByteBuf in = new RegistryFriendlyByteBuf(Unpooled.wrappedBuffer(data), mc.level.registryAccess());
            try {
                List<SynchedEntityData.DataValue<?>> vals = new ArrayList<>();
                int id;
                while ((id = in.readUnsignedByte()) != 255) vals.add(SynchedEntityData.DataValue.read(in, id));
                e.getEntityData().assignValues(vals);
            } catch (RuntimeException ex) {
                // what can be read is kept
            } finally {
                in.release();
            }
        }
        e.setHealth(e.getMaxHealth());
        e.setCustomName(null);                                               // no name tag over a body
        e.setCustomNameVisible(false);
        e.setInvisible(false);
        e.setPose(net.minecraft.world.entity.Pose.STANDING);
        e.setSleepingPos(b.blockPosition());                                 // its eyes closed
        for (Tag t : info.getList("gear", Tag.TAG_COMPOUND)) {
            CompoundTag g = (CompoundTag) t;
            try {
                EquipmentSlot slot = EquipmentSlot.byName(g.getString("slot"));
                e.setItemSlot(slot, ItemStack.parseOptional(mc.level.registryAccess(), g.getCompound("stack")));
            } catch (IllegalArgumentException ignored) {
                // an unknown slot
            }
        }
        e.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        e.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
        return e;
    }

    /** A covered shape: a sheet over a body's length (the far view, and anything that can't be drawn). */
    private static void sheet(PoseStack ps, MultiBufferSource buf, int light, float len) {
        VertexConsumer vc = buf.getBuffer(RenderType.entityCutoutNoCull(SHEET));
        PoseStack.Pose p = ps.last();
        box(vc, p, -0.32F, 0F, -len, 0.32F, 0.22F, len, light);
    }

    private static void box(VertexConsumer vc, PoseStack.Pose p, float x0, float y0, float z0, float x1, float y1, float z1, int light) {
        Matrix4f m = p.pose();
        // top
        quad(vc, p, m, x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0, 0, 1, 0, light);
        // sides
        quad(vc, p, m, x0, y0, z0, x0, y1, z0, x1, y1, z0, x1, y0, z0, 0, 0, -1, light);
        quad(vc, p, m, x1, y0, z1, x1, y1, z1, x0, y1, z1, x0, y0, z1, 0, 0, 1, light);
        quad(vc, p, m, x0, y0, z1, x0, y1, z1, x0, y1, z0, x0, y0, z0, -1, 0, 0, light);
        quad(vc, p, m, x1, y0, z0, x1, y1, z0, x1, y1, z1, x1, y0, z1, 1, 0, 0, light);
    }

    private static void quad(VertexConsumer vc, PoseStack.Pose p, Matrix4f m, float ax, float ay, float az, float bx, float by, float bz,
                             float cx, float cy, float cz, float dx, float dy, float dz, float nx, float ny, float nz, int light) {
        vc.addVertex(m, ax, ay, az).setColor(255, 255, 255, 255).setUv(0, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(p, nx, ny, nz);
        vc.addVertex(m, bx, by, bz).setColor(255, 255, 255, 255).setUv(0, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(p, nx, ny, nz);
        vc.addVertex(m, cx, cy, cz).setColor(255, 255, 255, 255).setUv(1, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(p, nx, ny, nz);
        vc.addVertex(m, dx, dy, dz).setColor(255, 255, 255, 255).setUv(1, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(p, nx, ny, nz);
    }
}
