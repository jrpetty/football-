package com.jrpetty.mcassistant.client;

import com.jrpetty.mcassistant.McAssistantMod;
import com.jrpetty.mcassistant.entity.AssistantEntity;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.ArmedModel;
import net.minecraft.client.model.HeadedModel;
import net.minecraft.client.model.HierarchicalModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;

/**
 * A village folk's body: a villager's head and nose on a person who can hold
 * things.
 *
 * <p>A villager's arms are folded for good, which is right for somebody who
 * stands at a lectern and wrong for somebody who digs a mine. These have arms
 * of their own that swing as they walk and swing a tool when they work, with
 * the tool in their hand. Everything else a trade wears is a box of its own —
 * the farmer's straw hat, the miner's helmet and lamp, the smelter's apron and
 * goggles, the guard's shield, the hauler's pack — shown only on the folk of
 * that trade.
 *
 * <p>The shape is not written by hand: tools/folk_art.py holds every box and
 * the paint that goes on it, and writes the two GENERATED blocks below. Change
 * a box there, never here.
 */
public class FolkModel extends HierarchicalModel<VillageFolkEntity> implements ArmedModel, HeadedModel {

    public static final ModelLayerLocation LAYER = new ModelLayerLocation(
        ResourceLocation.fromNamespaceAndPath(McAssistantMod.MODID, "village_folk"), "main");

    /** The trades, in StationTask order, by the names the pictures use ([roles-a] kept in OutfitIndex, free of the client). */
    public static final String[] TRADES = OutfitIndex.NAMES;

    /** The outfits drawn since StationTask's first trades (OutfitIndex). */
    public static final int CAVE_OUTFIT = OutfitIndex.CAVE;
    public static final int FLETCHER_OUTFIT = OutfitIndex.FLETCHER, GOLEMS_OUTFIT = OutfitIndex.GOLEMS;
    public static final int FIREWORKS_OUTFIT = OutfitIndex.FIREWORKS, CARTO_OUTFIT = OutfitIndex.CARTOGRAPHER;
    public static final int EMERALD_OUTFIT = OutfitIndex.EMERALD, DIVER_OUTFIT = OutfitIndex.DIVER, NETHER_OUTFIT = OutfitIndex.NETHER;
    public static final int ENGINEER_OUTFIT = OutfitIndex.ENGINEER, HEALER_OUTFIT = OutfitIndex.HEALER;

    /** Which part each trade wears: {part, the part it hangs from, the trade}. */
    private static final String[][] WEARERS = {
        // BEGIN GENERATED WEARERS
        {"beard", "head", "beard"},
        {"none_cloak", "body", "none"},
        {"farmer_crown", "head", "farmer"},
        {"farmer_brim", "head", "farmer"},
        {"farmer_pouch", "body", "farmer"},
        {"lumberjack_cap", "head", "lumberjack"},
        {"lumberjack_cuff", "head", "lumberjack"},
        {"lumberjack_bobble", "head", "lumberjack"},
        {"lumberjack_rack", "body", "lumberjack"},
        {"lumberjack_log_top", "body", "lumberjack"},
        {"lumberjack_log_low", "body", "lumberjack"},
        {"miner_shell", "head", "miner"},
        {"miner_brim", "head", "miner"},
        {"miner_lamp", "head", "miner"},
        {"miner_lantern", "body", "miner"},
        {"rancher_crown", "head", "rancher"},
        {"rancher_brim", "head", "rancher"},
        {"rancher_curl_right", "head", "rancher"},
        {"rancher_curl_left", "head", "rancher"},
        {"rancher_shawl", "body", "rancher"},
        {"rancher_rope", "body", "rancher"},
        {"guard_shell", "head", "guard"},
        {"guard_brim", "head", "guard"},
        {"guard_shield", "body", "guard"},
        {"guard_scabbard", "body", "guard"},
        {"smelter_apron", "body", "smelter"},
        {"smelter_band", "head", "smelter"},
        {"smelter_lens_right", "head", "smelter"},
        {"smelter_lens_left", "head", "smelter"},
        {"fisher_crown", "head", "fisher"},
        {"fisher_brim", "head", "fisher"},
        {"fisher_flap", "head", "fisher"},
        {"fisher_creel", "body", "fisher"},
        {"fisher_lid", "body", "fisher"},
        {"storekeeper_crown", "head", "storekeeper"},
        {"storekeeper_brim", "head", "storekeeper"},
        {"storekeeper_ledger", "body", "storekeeper"},
        {"storekeeper_quill", "head", "storekeeper"},
        {"hauler_cap", "head", "hauler"},
        {"hauler_visor", "head", "hauler"},
        {"hauler_pack", "body", "hauler"},
        {"hauler_roll", "body", "hauler"},
        {"hauler_pan", "body", "hauler"},
        {"blacksmith_apron", "body", "blacksmith"},
        {"blacksmith_scarf", "head", "blacksmith"},
        {"blacksmith_knot", "head", "blacksmith"},
        {"blacksmith_hammer", "body", "blacksmith"},
        {"tailor_beret", "head", "tailor"},
        {"tailor_tape", "body", "tailor"},
        {"tailor_spool", "body", "tailor"},
        {"beekeeper_crown", "head", "beekeeper"},
        {"beekeeper_brim", "head", "beekeeper"},
        {"beekeeper_veil", "head", "beekeeper"},
        {"beekeeper_smoker", "body", "beekeeper"},
        {"brewer_cap", "head", "brewer"},
        {"brewer_apron", "body", "brewer"},
        {"brewer_vial_a", "body", "brewer"},
        {"brewer_vial_b", "body", "brewer"},
        {"brewer_vial_c", "body", "brewer"},
        {"enchanter_hat_base", "head", "enchanter"},
        {"enchanter_hat_mid", "head", "enchanter"},
        {"enchanter_hat_tip", "head", "enchanter"},
        {"enchanter_book", "body", "enchanter"},
        {"cook_band", "head", "cook"},
        {"cook_puff", "head", "cook"},
        {"cook_apron", "body", "cook"},
        {"cook_spoon", "body", "cook"},
        {"shopkeeper_cap", "head", "shopkeeper"},
        {"shopkeeper_visor", "head", "shopkeeper"},
        {"shopkeeper_apron", "body", "shopkeeper"},
        {"shopkeeper_pouch", "body", "shopkeeper"},
        {"scout_hood", "head", "scout"},
        {"scout_feather", "head", "scout"},
        {"scout_cape", "body", "scout"},
        {"scout_satchel", "body", "scout"},
        {"scout_spyglass", "body", "scout"},
        {"hunter_hood", "head", "hunter"},
        {"hunter_mantle", "body", "hunter"},
        {"hunter_quiver", "body", "hunter"},
        {"hunter_fletch", "body", "hunter"},
        {"hunter_knife", "body", "hunter"},
        {"cavedweller_shell", "head", "cavedweller"},
        {"cavedweller_brim", "head", "cavedweller"},
        {"cavedweller_lamp", "head", "cavedweller"},
        {"cavedweller_haft", "body", "cavedweller"},
        {"cavedweller_pickhead", "body", "cavedweller"},
        {"cavedweller_rope", "body", "cavedweller"},
        {"fletcher_cap", "head", "fletcher"},
        {"fletcher_peak", "head", "fletcher"},
        {"fletcher_feather", "head", "fletcher"},
        {"fletcher_apron", "body", "fletcher"},
        {"fletcher_quiver", "body", "fletcher"},
        {"fletcher_fletch", "body", "fletcher"},
        {"golemkeeper_cap", "head", "golemkeeper"},
        {"golemkeeper_apron", "body", "golemkeeper"},
        {"golemkeeper_scarf", "body", "golemkeeper"},
        {"golemkeeper_scarf_end", "body", "golemkeeper"},
        {"golemkeeper_shears", "body", "golemkeeper"},
        {"hair_fall", "head", "look"},
        {"hair_bun", "head", "look"},
        {"hair_tail", "head", "look"},
        {"hair_braid", "head", "look"},
        {"hair_knot", "head", "look"},
        {"hair_puff", "head", "look"},
        {"beard_long", "head", "look"},
        {"spectacles", "head", "look"},
        {"pipe", "head", "pipe"},
        {"cane_right", "right_arm", "cane"},
        {"cane_left", "left_arm", "cane"},
        {"fireworks_apron", "body", "fireworks"},
        {"fireworks_band", "head", "fireworks"},
        {"fireworks_lens_right", "head", "fireworks"},
        {"fireworks_lens_left", "head", "fireworks"},
        {"fireworks_scarf", "body", "fireworks"},
        {"fireworks_tail", "body", "fireworks"},
        {"fireworks_rocket_a", "body", "fireworks"},
        {"fireworks_rocket_b", "body", "fireworks"},
        {"cartographer_specs", "head", "cartographer"},
        {"cartographer_quill", "head", "cartographer"},
        {"cartographer_vane", "head", "cartographer"},
        {"cartographer_compass", "body", "cartographer"},
        {"cartographer_roll", "body", "cartographer"},
        {"emerald_crown", "head", "emerald"},
        {"emerald_brim", "head", "emerald"},
        {"emerald_pack", "body", "emerald"},
        {"emerald_roll", "body", "emerald"},
        {"emerald_lamp", "body", "emerald"},
        {"emerald_purse", "body", "emerald"},
        {"diver_hood", "head", "diver"},
        {"diver_band", "head", "diver"},
        {"diver_goggles", "head", "diver"},
        {"diver_line", "body", "diver"},
        {"diver_rope", "body", "diver"},
        {"diver_knife", "body", "diver"},
        {"netherrunner_helm", "head", "netherrunner"},
        {"netherrunner_neckguard", "head", "netherrunner"},
        {"netherrunner_crest", "head", "netherrunner"},
        {"netherrunner_satchel", "body", "netherrunner"},
        {"engineer_strap", "head", "engineer"},
        {"engineer_lens_right", "head", "engineer"},
        {"engineer_lens_left", "head", "engineer"},
        {"engineer_belt", "body", "engineer"},
        {"engineer_pouch", "body", "engineer"},
        {"engineer_spanner", "body", "engineer"},
        {"engineer_coil", "body", "engineer"},
        {"healer_coif", "head", "healer"},
        {"healer_apron", "body", "healer"},
        {"healer_satchel", "body", "healer"},
        {"banker_band", "head", "banker"},
        {"banker_visor", "head", "banker"},
        {"ferryman_cap", "head", "ferryman"},
        {"ferryman_rope", "body", "ferryman"},
        {"baker_cap", "head", "baker"},
        {"baker_apron", "body", "baker"},
        {"barkeep_apron", "body", "barkeep"},
        {"barkeep_towel", "body", "barkeep"},
        {"innkeeper_keys", "body", "innkeeper"},
        {"waiter_apron", "body", "waiter"},
        {"waiter_napkin", "left_arm", "waiter"},
        // END GENERATED WEARERS
    };

    private final ModelPart root;
    private final ModelPart head;
    private final ModelPart body;
    private final ModelPart rightArm;
    private final ModelPart leftArm;
    private final ModelPart rightLeg;
    private final ModelPart leftLeg;
    private final ModelPart[] worn;
    private final String[] wornBy;
    private final boolean[] onHead;
    /** [guard-kit] The folk's hair and coat, put away under a helmet and a breastplate (FolkArmourModel). */
    private final ModelPart hair;
    private final ModelPart coat;
    /** [guard-kit] The trade's things worn round the body, put away under a breastplate: aprons, a shawl, a mantle. */
    private final boolean[] wraps;
    /** [caves] The things worn on the head that stay on over a helmet: the cave dweller's lamp, strapped to it. */
    private final boolean[] overHelmet;
    /**
     * Every part of the model, gathered once. Its parts never change after it is baked, and putting each back as it was
     * every frame by walking the tree as a stream (ModelPart.getAllParts) built a chain of streams over some hundreds of
     * parts for every folk in sight, every frame.
     */
    private final ModelPart[] allParts;
    /** The outfits (FolkModel.TRADES, by number) each part is worn with, a bit an outfit: wornBy, worked out once. */
    private final long[] wornWith;
    /** The parts that are the folk's own (its beard, its hair's boxes), whatever its trade: wornBy "beard" or "look". */
    private final boolean[] own;
    /** The hair's own boxes (wornBy "look"), which stay on a child. */
    private final boolean[] look;
    /** What individualParts does with each part, by its name, worked out once (one of the KIND_ numbers). */
    private final byte[] kind;
    /** [anim] Its six parts, for the keyframe clips (FolkAnimations). */
    private final FolkAnimations.Rig rig;
    private final ModelPart[] limbs;
    private static final byte KIND_OTHER = 0, KIND_UNDER_HAT = 1, KIND_UNDER_HOOD = 2, KIND_PIPE = 3, KIND_CANE_LEFT = 4,
        KIND_CANE_RIGHT = 5;

    public FolkModel(ModelPart root) {
        this.root = root;
        this.head = root.getChild("head");
        this.body = root.getChild("body");
        this.rightArm = root.getChild("right_arm");
        this.leftArm = root.getChild("left_arm");
        this.rightLeg = root.getChild("right_leg");
        this.leftLeg = root.getChild("left_leg");
        this.rig = new FolkAnimations.Rig(head, body, rightArm, leftArm, rightLeg, leftLeg);   // [anim]
        this.limbs = new ModelPart[]{head, body, rightArm, leftArm, rightLeg, leftLeg};
        this.worn = new ModelPart[WEARERS.length];
        this.wornBy = new String[WEARERS.length];
        this.onHead = new boolean[WEARERS.length];
        this.hair = head.getChild("hair");
        this.coat = body.getChild("coat");
        this.wraps = new boolean[WEARERS.length];
        this.overHelmet = new boolean[WEARERS.length];
        for (int i = 0; i < WEARERS.length; i++) {
            ModelPart parent = switch (WEARERS[i][1]) {
                case "head" -> head;
                case "body" -> body;
                case "right_arm" -> rightArm;                 // [individual] a walking stick in its hand
                case "left_arm" -> leftArm;
                default -> root;
            };
            worn[i] = parent.getChild(WEARERS[i][0]);
            wornBy[i] = WEARERS[i][2];
            onHead[i] = "head".equals(WEARERS[i][1]);
            String name = WEARERS[i][0];
            wraps[i] = !onHead[i] && (name.contains("apron") || name.contains("shawl") || name.contains("mantle")
                || name.contains("tape") || name.contains("cloak") || name.contains("cape"));
            overHelmet[i] = "cavedweller_lamp".equals(name) || "netherrunner_crest".equals(name);   // [nether] the medallion too
        }
        // Worked out once here rather than every frame in setupAnim: the same answers, from the same names. An outfit is
        // a bit of a long, so there can be no more than 64 of them.
        if (TRADES.length > Long.SIZE) throw new IllegalStateException("more outfits than FolkModel.wornWith can hold");
        this.allParts = root.getAllParts().toArray(ModelPart[]::new);
        this.wornWith = new long[WEARERS.length];
        this.own = new boolean[WEARERS.length];
        this.look = new boolean[WEARERS.length];
        this.kind = new byte[WEARERS.length];
        for (int i = 0; i < WEARERS.length; i++) {
            String by = wornBy[i];
            for (int o = 0; o < TRADES.length; o++) if (by.equals(TRADES[o])) wornWith[i] |= 1L << o;
            own[i] = by.equals("beard") || by.equals("look");
            look[i] = "look".equals(by);
            kind[i] = switch (WEARERS[i][0]) {
                case "hair_bun", "hair_puff" -> KIND_UNDER_HAT;
                case "hair_tail", "hair_braid", "hair_knot", "hair_fall" -> KIND_UNDER_HOOD;
                case "pipe" -> KIND_PIPE;
                case "cane_left" -> KIND_CANE_LEFT;
                case "cane_right" -> KIND_CANE_RIGHT;
                default -> KIND_OTHER;
            };
        }
    }

    public static LayerDefinition createBodyLayer() {
        // BEGIN GENERATED GEOMETRY
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition head = root.addOrReplaceChild("head", CubeListBuilder.create().texOffs(0, 0).addBox(-4.0F, -10.0F, -4.0F, 8.0F, 10.0F, 8.0F), PartPose.ZERO);
        head.addOrReplaceChild("hair", CubeListBuilder.create().texOffs(32, 0).addBox(-4.0F, -10.0F, -4.0F, 8.0F, 10.0F, 8.0F, new CubeDeformation(0.5F)), PartPose.ZERO);
        head.addOrReplaceChild("nose", CubeListBuilder.create().texOffs(24, 0).addBox(-1.0F, -1.0F, -6.0F, 2.0F, 4.0F, 2.0F), PartPose.offset(0.0F, -2.0F, 0.0F));
        head.addOrReplaceChild("beard", CubeListBuilder.create().texOffs(44, 50).addBox(-3.0F, -3.0F, -5.0F, 6.0F, 5.0F, 1.0F), PartPose.ZERO);
        PartDefinition body = root.addOrReplaceChild("body", CubeListBuilder.create().texOffs(0, 18).addBox(-4.0F, 0.0F, -3.0F, 8.0F, 12.0F, 6.0F), PartPose.ZERO);
        body.addOrReplaceChild("coat", CubeListBuilder.create().texOffs(0, 36).addBox(-4.0F, 0.0F, -3.0F, 8.0F, 18.0F, 6.0F, new CubeDeformation(0.5F)), PartPose.ZERO);
        PartDefinition rightArm = root.addOrReplaceChild("right_arm", CubeListBuilder.create().texOffs(28, 18).addBox(-3.0F, -2.0F, -2.0F, 4.0F, 12.0F, 4.0F), PartPose.offset(-5.0F, 2.0F, 0.0F));
        PartDefinition leftArm = root.addOrReplaceChild("left_arm", CubeListBuilder.create().texOffs(44, 18).addBox(-1.0F, -2.0F, -2.0F, 4.0F, 12.0F, 4.0F), PartPose.offset(5.0F, 2.0F, 0.0F));
        root.addOrReplaceChild("right_leg", CubeListBuilder.create().texOffs(28, 34).addBox(-2.0F, 0.0F, -2.0F, 4.0F, 12.0F, 4.0F), PartPose.offset(-2.0F, 12.0F, 0.0F));
        root.addOrReplaceChild("left_leg", CubeListBuilder.create().texOffs(44, 34).addBox(-2.0F, 0.0F, -2.0F, 4.0F, 12.0F, 4.0F), PartPose.offset(2.0F, 12.0F, 0.0F));
        body.addOrReplaceChild("none_cloak", CubeListBuilder.create().texOffs(64, 0).addBox(-4.5F, -0.6F, 3.6F, 9.0F, 14.0F, 1.0F), PartPose.ZERO);
        head.addOrReplaceChild("farmer_crown", CubeListBuilder.create().texOffs(64, 17).addBox(-4.0F, -12.0F, -4.0F, 8.0F, 4.0F, 8.0F, new CubeDeformation(0.6F)), PartPose.ZERO);
        head.addOrReplaceChild("farmer_brim", CubeListBuilder.create().texOffs(64, 0).addBox(-8.0F, -8.0F, -8.0F, 16.0F, 1.0F, 16.0F), PartPose.ZERO);
        body.addOrReplaceChild("farmer_pouch", CubeListBuilder.create().texOffs(96, 17).addBox(1.0F, 9.5F, -4.5F, 3.0F, 3.0F, 1.0F), PartPose.ZERO);
        head.addOrReplaceChild("lumberjack_cap", CubeListBuilder.create().texOffs(64, 0).addBox(-4.0F, -11.0F, -4.0F, 8.0F, 3.0F, 8.0F, new CubeDeformation(0.6F)), PartPose.ZERO);
        head.addOrReplaceChild("lumberjack_cuff", CubeListBuilder.create().texOffs(64, 11).addBox(-4.0F, -8.0F, -4.0F, 8.0F, 1.0F, 8.0F, new CubeDeformation(0.85F)), PartPose.ZERO);
        head.addOrReplaceChild("lumberjack_bobble", CubeListBuilder.create().texOffs(96, 0).addBox(-1.0F, -13.5F, -1.0F, 2.0F, 2.0F, 2.0F), PartPose.ZERO);
        body.addOrReplaceChild("lumberjack_rack", CubeListBuilder.create().texOffs(64, 20).addBox(-4.0F, 1.0F, 3.6F, 8.0F, 10.0F, 1.0F), PartPose.ZERO);
        body.addOrReplaceChild("lumberjack_log_top", CubeListBuilder.create().texOffs(64, 31).addBox(-5.0F, 1.5F, 4.6F, 10.0F, 3.0F, 3.0F), PartPose.ZERO);
        body.addOrReplaceChild("lumberjack_log_low", CubeListBuilder.create().texOffs(90, 31).addBox(-5.0F, 5.0F, 4.6F, 10.0F, 3.0F, 3.0F), PartPose.ZERO);
        head.addOrReplaceChild("miner_shell", CubeListBuilder.create().texOffs(64, 0).addBox(-4.0F, -11.0F, -4.0F, 8.0F, 4.0F, 8.0F, new CubeDeformation(0.6F)), PartPose.ZERO);
        head.addOrReplaceChild("miner_brim", CubeListBuilder.create().texOffs(64, 12).addBox(-5.0F, -7.0F, -5.0F, 10.0F, 1.0F, 10.0F), PartPose.ZERO);
        head.addOrReplaceChild("miner_lamp", CubeListBuilder.create().texOffs(96, 0).addBox(-1.5F, -10.0F, -5.6F, 3.0F, 2.0F, 1.0F), PartPose.ZERO);
        body.addOrReplaceChild("miner_lantern", CubeListBuilder.create().texOffs(104, 0).addBox(1.0F, 9.5F, -5.5F, 3.0F, 4.0F, 2.0F), PartPose.ZERO);
        head.addOrReplaceChild("rancher_crown", CubeListBuilder.create().texOffs(64, 0).addBox(-4.0F, -12.0F, -4.0F, 8.0F, 3.0F, 8.0F, new CubeDeformation(0.6F)), PartPose.ZERO);
        head.addOrReplaceChild("rancher_brim", CubeListBuilder.create().texOffs(64, 11).addBox(-7.0F, -9.0F, -7.0F, 14.0F, 1.0F, 14.0F), PartPose.ZERO);
        head.addOrReplaceChild("rancher_curl_right", CubeListBuilder.create().texOffs(64, 26).addBox(-8.0F, -10.0F, -7.0F, 1.0F, 1.0F, 14.0F), PartPose.ZERO);
        head.addOrReplaceChild("rancher_curl_left", CubeListBuilder.create().texOffs(64, 26).addBox(7.0F, -10.0F, -7.0F, 1.0F, 1.0F, 14.0F), PartPose.ZERO);
        body.addOrReplaceChild("rancher_shawl", CubeListBuilder.create().texOffs(64, 41).addBox(-5.0F, -0.8F, -4.0F, 10.0F, 5.0F, 8.0F), PartPose.ZERO);
        body.addOrReplaceChild("rancher_rope", CubeListBuilder.create().texOffs(100, 41).addBox(-4.0F, 9.0F, -4.5F, 3.0F, 3.0F, 1.0F), PartPose.ZERO);
        head.addOrReplaceChild("guard_shell", CubeListBuilder.create().texOffs(64, 0).addBox(-4.0F, -11.0F, -4.0F, 8.0F, 3.0F, 8.0F, new CubeDeformation(0.6F)), PartPose.ZERO);
        head.addOrReplaceChild("guard_brim", CubeListBuilder.create().texOffs(64, 11).addBox(-6.0F, -8.0F, -6.0F, 12.0F, 1.0F, 12.0F), PartPose.ZERO);
        body.addOrReplaceChild("guard_shield", CubeListBuilder.create().texOffs(64, 24).addBox(-4.0F, 1.0F, 3.6F, 8.0F, 10.0F, 1.0F), PartPose.ZERO);
        body.addOrReplaceChild("guard_scabbard", CubeListBuilder.create().texOffs(82, 24).addBox(-0.5F, 0.0F, -1.0F, 1.0F, 8.0F, 2.0F), PartPose.offsetAndRotation(4.7F, 9.0F, 3.0F, 0.28F, 0.0F, -0.08F));
        body.addOrReplaceChild("smelter_apron", CubeListBuilder.create().texOffs(64, 0).addBox(-4.0F, 1.5F, -4.5F, 8.0F, 15.0F, 1.0F), PartPose.ZERO);
        head.addOrReplaceChild("smelter_band", CubeListBuilder.create().texOffs(82, 0).addBox(-4.0F, -9.0F, -4.0F, 8.0F, 2.0F, 8.0F, new CubeDeformation(0.6F)), PartPose.ZERO);
        head.addOrReplaceChild("smelter_lens_right", CubeListBuilder.create().texOffs(114, 0).addBox(-3.0F, -9.0F, -5.6F, 2.0F, 2.0F, 1.0F), PartPose.ZERO);
        head.addOrReplaceChild("smelter_lens_left", CubeListBuilder.create().texOffs(114, 0).addBox(1.0F, -9.0F, -5.6F, 2.0F, 2.0F, 1.0F), PartPose.ZERO);
        head.addOrReplaceChild("fisher_crown", CubeListBuilder.create().texOffs(64, 0).addBox(-4.0F, -11.0F, -4.0F, 8.0F, 3.0F, 8.0F, new CubeDeformation(0.6F)), PartPose.ZERO);
        head.addOrReplaceChild("fisher_brim", CubeListBuilder.create().texOffs(64, 11).addBox(-5.0F, -8.0F, -5.0F, 10.0F, 1.0F, 10.0F), PartPose.ZERO);
        head.addOrReplaceChild("fisher_flap", CubeListBuilder.create().texOffs(64, 22).addBox(-5.0F, 0.0F, 0.0F, 10.0F, 1.0F, 4.0F), PartPose.offsetAndRotation(0.0F, -8.0F, 4.6F, -0.5F, 0.0F, 0.0F));
        body.addOrReplaceChild("fisher_creel", CubeListBuilder.create().texOffs(64, 27).addBox(-3.0F, 5.0F, 3.6F, 6.0F, 5.0F, 3.0F), PartPose.ZERO);
        body.addOrReplaceChild("fisher_lid", CubeListBuilder.create().texOffs(82, 27).addBox(-3.5F, 4.0F, 3.4F, 7.0F, 1.0F, 4.0F), PartPose.ZERO);
        head.addOrReplaceChild("storekeeper_crown", CubeListBuilder.create().texOffs(64, 0).addBox(-4.0F, -12.0F, -4.0F, 8.0F, 3.0F, 8.0F, new CubeDeformation(0.6F)), PartPose.ZERO);
        head.addOrReplaceChild("storekeeper_brim", CubeListBuilder.create().texOffs(64, 11).addBox(-5.0F, -9.0F, -5.0F, 10.0F, 1.0F, 10.0F), PartPose.ZERO);
        body.addOrReplaceChild("storekeeper_ledger", CubeListBuilder.create().texOffs(104, 11).addBox(-4.5F, 9.0F, -4.5F, 3.0F, 4.0F, 1.0F), PartPose.ZERO);
        head.addOrReplaceChild("storekeeper_quill", CubeListBuilder.create().texOffs(112, 11).addBox(-0.5F, -4.0F, -0.5F, 1.0F, 5.0F, 1.0F), PartPose.offsetAndRotation(4.4F, -5.0F, 0.5F, -0.35F, 0.0F, 0.12F));
        head.addOrReplaceChild("hauler_cap", CubeListBuilder.create().texOffs(64, 0).addBox(-4.0F, -10.0F, -4.0F, 8.0F, 2.0F, 8.0F, new CubeDeformation(0.6F)), PartPose.ZERO);
        head.addOrReplaceChild("hauler_visor", CubeListBuilder.create().texOffs(96, 0).addBox(-3.5F, -8.0F, -7.0F, 7.0F, 1.0F, 3.0F), PartPose.ZERO);
        body.addOrReplaceChild("hauler_pack", CubeListBuilder.create().texOffs(64, 10).addBox(-4.0F, 0.5F, 3.6F, 8.0F, 10.0F, 4.0F), PartPose.ZERO);
        body.addOrReplaceChild("hauler_roll", CubeListBuilder.create().texOffs(88, 10).addBox(-5.0F, -2.5F, 4.1F, 10.0F, 3.0F, 3.0F), PartPose.ZERO);
        body.addOrReplaceChild("hauler_pan", CubeListBuilder.create().texOffs(114, 10).addBox(4.0F, 3.0F, 5.0F, 1.0F, 4.0F, 3.0F), PartPose.ZERO);
        body.addOrReplaceChild("blacksmith_apron", CubeListBuilder.create().texOffs(64, 0).addBox(-4.0F, 1.5F, -4.5F, 8.0F, 15.0F, 1.0F), PartPose.ZERO);
        head.addOrReplaceChild("blacksmith_scarf", CubeListBuilder.create().texOffs(64, 17).addBox(-4.0F, -10.0F, -4.0F, 8.0F, 3.0F, 8.0F, new CubeDeformation(0.6F)), PartPose.ZERO);
        head.addOrReplaceChild("blacksmith_knot", CubeListBuilder.create().texOffs(96, 17).addBox(-1.0F, -9.0F, 4.4F, 2.0F, 2.0F, 1.0F), PartPose.ZERO);
        body.addOrReplaceChild("blacksmith_hammer", CubeListBuilder.create().texOffs(100, 0).addBox(4.2F, 8.0F, -1.0F, 1.0F, 6.0F, 1.0F).texOffs(104, 0).addBox(3.7F, 6.5F, -2.0F, 2.0F, 2.0F, 3.0F), PartPose.ZERO);
        head.addOrReplaceChild("tailor_beret", CubeListBuilder.create().texOffs(64, 0).addBox(-4.5F, -11.0F, -4.5F, 9.0F, 2.0F, 9.0F), PartPose.ZERO);
        body.addOrReplaceChild("tailor_tape", CubeListBuilder.create().texOffs(64, 12).addBox(-4.5F, -0.6F, -3.5F, 9.0F, 1.0F, 7.0F), PartPose.ZERO);
        body.addOrReplaceChild("tailor_spool", CubeListBuilder.create().texOffs(100, 0).addBox(1.0F, 9.5F, -4.5F, 2.0F, 3.0F, 1.0F), PartPose.ZERO);
        head.addOrReplaceChild("beekeeper_crown", CubeListBuilder.create().texOffs(64, 0).addBox(-4.0F, -12.0F, -4.0F, 8.0F, 3.0F, 8.0F, new CubeDeformation(0.6F)), PartPose.ZERO);
        head.addOrReplaceChild("beekeeper_brim", CubeListBuilder.create().texOffs(64, 11).addBox(-7.0F, -9.0F, -7.0F, 14.0F, 1.0F, 14.0F), PartPose.ZERO);
        head.addOrReplaceChild("beekeeper_veil", CubeListBuilder.create().texOffs(64, 26).addBox(-6.0F, -8.5F, -6.0F, 12.0F, 9.0F, 12.0F), PartPose.ZERO);
        body.addOrReplaceChild("beekeeper_smoker", CubeListBuilder.create().texOffs(104, 0).addBox(1.5F, 8.5F, -5.0F, 2.0F, 4.0F, 2.0F), PartPose.ZERO);
        head.addOrReplaceChild("brewer_cap", CubeListBuilder.create().texOffs(64, 0).addBox(-4.0F, -11.0F, -4.0F, 8.0F, 2.0F, 8.0F, new CubeDeformation(0.6F)), PartPose.ZERO);
        body.addOrReplaceChild("brewer_apron", CubeListBuilder.create().texOffs(64, 16).addBox(-4.0F, 2.0F, -4.5F, 8.0F, 13.0F, 1.0F), PartPose.ZERO);
        body.addOrReplaceChild("brewer_vial_a", CubeListBuilder.create().texOffs(100, 12).addBox(-3.0F, 7.5F, -5.6F, 1.0F, 2.0F, 1.0F), PartPose.ZERO);
        body.addOrReplaceChild("brewer_vial_b", CubeListBuilder.create().texOffs(104, 12).addBox(-1.0F, 7.5F, -5.6F, 1.0F, 2.0F, 1.0F), PartPose.ZERO);
        body.addOrReplaceChild("brewer_vial_c", CubeListBuilder.create().texOffs(108, 12).addBox(1.0F, 7.5F, -5.6F, 1.0F, 2.0F, 1.0F), PartPose.ZERO);
        head.addOrReplaceChild("enchanter_hat_base", CubeListBuilder.create().texOffs(64, 0).addBox(-5.0F, -11.0F, -5.0F, 10.0F, 2.0F, 10.0F, new CubeDeformation(0.3F)), PartPose.ZERO);
        head.addOrReplaceChild("enchanter_hat_mid", CubeListBuilder.create().texOffs(64, 12).addBox(-3.0F, -14.0F, -3.0F, 6.0F, 3.0F, 6.0F), PartPose.ZERO);
        head.addOrReplaceChild("enchanter_hat_tip", CubeListBuilder.create().texOffs(88, 12).addBox(-1.5F, -17.0F, -1.5F, 3.0F, 3.0F, 3.0F), PartPose.ZERO);
        body.addOrReplaceChild("enchanter_book", CubeListBuilder.create().texOffs(104, 0).addBox(-4.5F, 9.0F, -4.5F, 3.0F, 4.0F, 1.0F), PartPose.ZERO);
        head.addOrReplaceChild("cook_band", CubeListBuilder.create().texOffs(64, 0).addBox(-4.0F, -11.0F, -4.0F, 8.0F, 2.0F, 8.0F, new CubeDeformation(0.6F)), PartPose.ZERO);
        head.addOrReplaceChild("cook_puff", CubeListBuilder.create().texOffs(64, 12).addBox(-4.5F, -15.0F, -4.5F, 9.0F, 4.0F, 9.0F), PartPose.ZERO);
        body.addOrReplaceChild("cook_apron", CubeListBuilder.create().texOffs(64, 26).addBox(-4.0F, 2.0F, -4.5F, 8.0F, 13.0F, 1.0F), PartPose.ZERO);
        body.addOrReplaceChild("cook_spoon", CubeListBuilder.create().texOffs(100, 0).addBox(3.5F, 7.5F, -4.5F, 1.0F, 5.0F, 1.0F), PartPose.ZERO);
        head.addOrReplaceChild("shopkeeper_cap", CubeListBuilder.create().texOffs(64, 0).addBox(-4.0F, -10.0F, -4.0F, 8.0F, 2.0F, 8.0F, new CubeDeformation(0.6F)), PartPose.ZERO);
        head.addOrReplaceChild("shopkeeper_visor", CubeListBuilder.create().texOffs(96, 0).addBox(-3.5F, -8.5F, -7.0F, 7.0F, 1.0F, 3.0F), PartPose.ZERO);
        body.addOrReplaceChild("shopkeeper_apron", CubeListBuilder.create().texOffs(64, 12).addBox(-4.0F, 3.0F, -4.5F, 8.0F, 12.0F, 1.0F), PartPose.ZERO);
        body.addOrReplaceChild("shopkeeper_pouch", CubeListBuilder.create().texOffs(100, 12).addBox(1.0F, 9.0F, -5.0F, 3.0F, 3.0F, 1.0F), PartPose.ZERO);
        head.addOrReplaceChild("scout_hood", CubeListBuilder.create().texOffs(64, 0).addBox(-4.0F, -10.0F, -4.0F, 8.0F, 10.0F, 8.0F, new CubeDeformation(0.75F)), PartPose.ZERO);
        head.addOrReplaceChild("scout_feather", CubeListBuilder.create().texOffs(100, 12).addBox(-0.5F, -4.0F, -0.5F, 1.0F, 4.0F, 1.0F), PartPose.offsetAndRotation(4.2F, -9.0F, 1.0F, 0.0F, 0.0F, 0.45F));
        body.addOrReplaceChild("scout_cape", CubeListBuilder.create().texOffs(64, 20).addBox(-4.5F, 0.0F, 3.3F, 9.0F, 16.0F, 1.0F), PartPose.ZERO);
        body.addOrReplaceChild("scout_satchel", CubeListBuilder.create().texOffs(100, 0).addBox(3.8F, 7.0F, -2.0F, 2.0F, 5.0F, 4.0F), PartPose.ZERO);
        body.addOrReplaceChild("scout_spyglass", CubeListBuilder.create().texOffs(114, 0).addBox(-5.0F, 7.0F, -1.0F, 1.0F, 4.0F, 1.0F), PartPose.ZERO);
        head.addOrReplaceChild("hunter_hood", CubeListBuilder.create().texOffs(64, 0).addBox(-4.0F, -10.0F, -4.0F, 8.0F, 10.0F, 8.0F, new CubeDeformation(0.75F)), PartPose.ZERO);
        body.addOrReplaceChild("hunter_mantle", CubeListBuilder.create().texOffs(64, 20).addBox(-4.5F, -0.5F, -3.5F, 9.0F, 4.0F, 7.0F, new CubeDeformation(0.3F)), PartPose.ZERO);
        body.addOrReplaceChild("hunter_quiver", CubeListBuilder.create().texOffs(100, 0).addBox(-1.5F, -1.0F, 0.0F, 3.0F, 10.0F, 2.0F), PartPose.offsetAndRotation(0.0F, 2.0F, 3.4F, 0.0F, 0.0F, 0.35F));
        body.addOrReplaceChild("hunter_fletch", CubeListBuilder.create().texOffs(112, 0).addBox(-1.0F, -4.0F, 0.5F, 2.0F, 3.0F, 1.0F), PartPose.offsetAndRotation(0.0F, 2.0F, 3.4F, 0.0F, 0.0F, 0.35F));
        body.addOrReplaceChild("hunter_knife", CubeListBuilder.create().texOffs(100, 14).addBox(-5.0F, 8.0F, -1.0F, 1.0F, 4.0F, 1.0F), PartPose.ZERO);
        head.addOrReplaceChild("cavedweller_shell", CubeListBuilder.create().texOffs(64, 0).addBox(-4.0F, -11.0F, -4.0F, 8.0F, 4.0F, 8.0F, new CubeDeformation(0.6F)), PartPose.ZERO);
        head.addOrReplaceChild("cavedweller_brim", CubeListBuilder.create().texOffs(64, 12).addBox(-5.0F, -7.0F, -5.0F, 10.0F, 1.0F, 10.0F), PartPose.ZERO);
        head.addOrReplaceChild("cavedweller_lamp", CubeListBuilder.create().texOffs(104, 0).addBox(-2.0F, -10.5F, -6.8F, 4.0F, 3.0F, 2.0F), PartPose.ZERO);
        body.addOrReplaceChild("cavedweller_haft", CubeListBuilder.create().texOffs(64, 24).addBox(-0.5F, -6.0F, 0.0F, 1.0F, 12.0F, 1.0F), PartPose.offsetAndRotation(0.0F, 6.0F, 4.4F, 0.0F, 0.0F, 0.7F));
        body.addOrReplaceChild("cavedweller_pickhead", CubeListBuilder.create().texOffs(68, 24).addBox(-3.5F, -7.0F, 0.0F, 7.0F, 1.0F, 1.0F), PartPose.offsetAndRotation(0.0F, 6.0F, 4.4F, 0.0F, 0.0F, 0.7F));
        body.addOrReplaceChild("cavedweller_rope", CubeListBuilder.create().texOffs(84, 24).addBox(-6.2F, 7.0F, -2.0F, 2.0F, 4.0F, 4.0F), PartPose.ZERO);
        head.addOrReplaceChild("fletcher_cap", CubeListBuilder.create().texOffs(64, 0).addBox(-4.0F, -11.0F, -4.0F, 8.0F, 3.0F, 8.0F, new CubeDeformation(0.6F)), PartPose.ZERO);
        head.addOrReplaceChild("fletcher_peak", CubeListBuilder.create().texOffs(96, 0).addBox(-3.5F, -8.0F, -7.0F, 7.0F, 1.0F, 3.0F), PartPose.ZERO);
        head.addOrReplaceChild("fletcher_feather", CubeListBuilder.create().texOffs(116, 0).addBox(-0.5F, -6.0F, -0.5F, 1.0F, 6.0F, 1.0F), PartPose.offsetAndRotation(4.2F, -9.5F, 1.5F, -0.45F, 0.0F, 0.3F));
        body.addOrReplaceChild("fletcher_apron", CubeListBuilder.create().texOffs(64, 12).addBox(-3.5F, 2.0F, -4.5F, 7.0F, 13.0F, 1.0F), PartPose.ZERO);
        body.addOrReplaceChild("fletcher_quiver", CubeListBuilder.create().texOffs(84, 12).addBox(-1.5F, -1.0F, 0.0F, 3.0F, 10.0F, 2.0F), PartPose.offsetAndRotation(0.0F, 2.0F, 3.4F, 0.0F, 0.0F, -0.35F));
        body.addOrReplaceChild("fletcher_fletch", CubeListBuilder.create().texOffs(96, 12).addBox(-1.0F, -4.0F, 0.5F, 2.0F, 3.0F, 1.0F), PartPose.offsetAndRotation(0.0F, 2.0F, 3.4F, 0.0F, 0.0F, -0.35F));
        head.addOrReplaceChild("golemkeeper_cap", CubeListBuilder.create().texOffs(64, 28).addBox(-4.0F, -11.0F, -4.0F, 8.0F, 2.0F, 8.0F, new CubeDeformation(0.6F)), PartPose.ZERO);
        body.addOrReplaceChild("golemkeeper_apron", CubeListBuilder.create().texOffs(64, 0).addBox(-4.0F, 1.5F, -4.5F, 8.0F, 15.0F, 1.0F), PartPose.ZERO);
        body.addOrReplaceChild("golemkeeper_scarf", CubeListBuilder.create().texOffs(64, 17).addBox(-4.5F, -1.0F, -3.5F, 9.0F, 2.0F, 7.0F, new CubeDeformation(0.25F)), PartPose.ZERO);
        body.addOrReplaceChild("golemkeeper_scarf_end", CubeListBuilder.create().texOffs(100, 0).addBox(0.8F, 0.6F, -5.6F, 2.0F, 6.0F, 1.0F), PartPose.ZERO);
        body.addOrReplaceChild("golemkeeper_shears", CubeListBuilder.create().texOffs(108, 0).addBox(-5.6F, 8.5F, -1.0F, 1.0F, 3.0F, 2.0F), PartPose.ZERO);
        head.addOrReplaceChild("hair_fall", CubeListBuilder.create().texOffs(0, 60).addBox(-4.0F, -0.5F, 3.6F, 8.0F, 6.0F, 1.0F), PartPose.ZERO);
        head.addOrReplaceChild("hair_bun", CubeListBuilder.create().texOffs(20, 60).addBox(-2.0F, -9.5F, 4.2F, 4.0F, 3.0F, 3.0F), PartPose.ZERO);
        head.addOrReplaceChild("hair_tail", CubeListBuilder.create().texOffs(36, 60).addBox(-1.0F, 0.0F, -0.5F, 2.0F, 8.0F, 2.0F), PartPose.offsetAndRotation(0.0F, -7.5F, 4.4F, 0.42F, 0.0F, 0.0F));
        head.addOrReplaceChild("hair_braid", CubeListBuilder.create().texOffs(46, 60).addBox(-1.0F, 0.0F, -0.5F, 2.0F, 11.0F, 2.0F), PartPose.offsetAndRotation(0.0F, -4.5F, 4.3F, 0.2F, 0.0F, 0.0F));
        head.addOrReplaceChild("hair_knot", CubeListBuilder.create().texOffs(56, 60).addBox(-1.0F, 0.0F, -0.5F, 2.0F, 3.0F, 2.0F), PartPose.offsetAndRotation(0.0F, -4.0F, 4.4F, 0.55F, 0.0F, 0.0F));
        head.addOrReplaceChild("hair_puff", CubeListBuilder.create().texOffs(64, 60).addBox(-4.0F, -10.0F, -4.0F, 8.0F, 5.0F, 8.0F, new CubeDeformation(1.0F)), PartPose.ZERO);
        head.addOrReplaceChild("beard_long", CubeListBuilder.create().texOffs(96, 60).addBox(-3.0F, 2.0F, -5.0F, 6.0F, 6.0F, 1.0F), PartPose.ZERO);
        head.addOrReplaceChild("spectacles", CubeListBuilder.create().texOffs(0, 76).addBox(-4.0F, -7.0F, -5.0F, 8.0F, 3.0F, 1.0F), PartPose.ZERO);
        head.addOrReplaceChild("pipe", CubeListBuilder.create().texOffs(20, 76).addBox(-0.5F, -0.5F, -4.0F, 1.0F, 1.0F, 4.0F).texOffs(30, 76).addBox(-1.0F, -2.5F, -5.0F, 2.0F, 2.0F, 2.0F), PartPose.offsetAndRotation(-2.5F, -2.0F, -4.5F, 0.3F, 0.25F, 0.0F));
        rightArm.addOrReplaceChild("cane_right", CubeListBuilder.create().texOffs(40, 76).addBox(-0.5F, -1.0F, -0.5F, 1.0F, 14.0F, 1.0F).texOffs(44, 76).addBox(-0.5F, -2.0F, -2.5F, 1.0F, 1.0F, 3.0F), PartPose.offset(-1.0F, 9.0F, -1.0F));
        leftArm.addOrReplaceChild("cane_left", CubeListBuilder.create().texOffs(52, 76).addBox(-0.5F, -1.0F, -0.5F, 1.0F, 14.0F, 1.0F).texOffs(56, 76).addBox(-0.5F, -2.0F, -2.5F, 1.0F, 1.0F, 3.0F), PartPose.offset(1.0F, 9.0F, -1.0F));
        body.addOrReplaceChild("fireworks_apron", CubeListBuilder.create().texOffs(64, 0).addBox(-4.0F, 1.5F, -4.5F, 8.0F, 15.0F, 1.0F), PartPose.ZERO);
        head.addOrReplaceChild("fireworks_band", CubeListBuilder.create().texOffs(82, 0).addBox(-4.0F, -9.0F, -4.0F, 8.0F, 2.0F, 8.0F, new CubeDeformation(0.6F)), PartPose.ZERO);
        head.addOrReplaceChild("fireworks_lens_right", CubeListBuilder.create().texOffs(114, 0).addBox(-3.2F, -9.2F, -5.7F, 2.0F, 2.0F, 1.0F), PartPose.ZERO);
        head.addOrReplaceChild("fireworks_lens_left", CubeListBuilder.create().texOffs(114, 0).addBox(1.2F, -9.2F, -5.7F, 2.0F, 2.0F, 1.0F), PartPose.ZERO);
        body.addOrReplaceChild("fireworks_scarf", CubeListBuilder.create().texOffs(64, 20).addBox(-4.5F, -0.5F, -3.5F, 9.0F, 2.0F, 7.0F, new CubeDeformation(0.3F)), PartPose.ZERO);
        body.addOrReplaceChild("fireworks_tail", CubeListBuilder.create().texOffs(98, 20).addBox(-1.0F, 0.0F, -0.5F, 2.0F, 6.0F, 1.0F), PartPose.offsetAndRotation(2.5F, 0.8F, -4.6F, -0.14F, 0.0F, 0.1F));
        body.addOrReplaceChild("fireworks_rocket_a", CubeListBuilder.create().texOffs(64, 32).addBox(-3.6F, 5.5F, -5.3F, 1.0F, 4.0F, 1.0F), PartPose.ZERO);
        body.addOrReplaceChild("fireworks_rocket_b", CubeListBuilder.create().texOffs(70, 32).addBox(-2.3F, 6.5F, -5.3F, 1.0F, 3.0F, 1.0F), PartPose.ZERO);
        head.addOrReplaceChild("cartographer_specs", CubeListBuilder.create().texOffs(64, 0).addBox(-3.5F, -7.0F, -4.6F, 7.0F, 3.0F, 1.0F), PartPose.ZERO);
        head.addOrReplaceChild("cartographer_quill", CubeListBuilder.create().texOffs(96, 0).addBox(-0.5F, -5.0F, -0.5F, 1.0F, 6.0F, 1.0F), PartPose.offsetAndRotation(-4.4F, -6.0F, 1.0F, -0.45F, 0.0F, -0.2F));
        head.addOrReplaceChild("cartographer_vane", CubeListBuilder.create().texOffs(100, 0).addBox(-0.5F, -5.5F, -1.6F, 1.0F, 4.0F, 2.0F), PartPose.offsetAndRotation(-4.4F, -6.0F, 1.0F, -0.45F, 0.0F, -0.2F));
        body.addOrReplaceChild("cartographer_compass", CubeListBuilder.create().texOffs(108, 0).addBox(-1.0F, 3.0F, -3.9F, 2.0F, 2.0F, 1.0F), PartPose.ZERO);
        body.addOrReplaceChild("cartographer_roll", CubeListBuilder.create().texOffs(64, 8).addBox(3.6F, 2.5F, -6.0F, 3.0F, 3.0F, 11.0F), PartPose.ZERO);
        head.addOrReplaceChild("emerald_crown", CubeListBuilder.create().texOffs(64, 0).addBox(-4.0F, -12.0F, -4.0F, 8.0F, 3.0F, 8.0F, new CubeDeformation(0.6F)), PartPose.ZERO);
        head.addOrReplaceChild("emerald_brim", CubeListBuilder.create().texOffs(64, 11).addBox(-8.0F, -9.0F, -8.0F, 16.0F, 1.0F, 16.0F), PartPose.ZERO);
        body.addOrReplaceChild("emerald_pack", CubeListBuilder.create().texOffs(64, 28).addBox(-4.0F, 0.5F, 3.6F, 8.0F, 10.0F, 4.0F), PartPose.ZERO);
        body.addOrReplaceChild("emerald_roll", CubeListBuilder.create().texOffs(88, 28).addBox(-5.0F, -2.5F, 4.1F, 10.0F, 3.0F, 3.0F), PartPose.ZERO);
        body.addOrReplaceChild("emerald_lamp", CubeListBuilder.create().texOffs(100, 36).addBox(4.2F, 3.0F, 5.0F, 1.0F, 3.0F, 2.0F), PartPose.ZERO);
        body.addOrReplaceChild("emerald_purse", CubeListBuilder.create().texOffs(114, 28).addBox(2.5F, 8.5F, -4.6F, 2.0F, 3.0F, 1.0F), PartPose.ZERO);
        head.addOrReplaceChild("diver_hood", CubeListBuilder.create().texOffs(64, 0).addBox(-4.0F, -10.0F, -4.0F, 8.0F, 10.0F, 8.0F, new CubeDeformation(0.55F)), PartPose.ZERO);
        head.addOrReplaceChild("diver_band", CubeListBuilder.create().texOffs(96, 0).addBox(-4.0F, -9.0F, -4.0F, 8.0F, 1.0F, 8.0F, new CubeDeformation(0.8F)), PartPose.ZERO);
        head.addOrReplaceChild("diver_goggles", CubeListBuilder.create().texOffs(64, 20).addBox(-3.5F, -10.4F, -5.6F, 7.0F, 2.0F, 1.0F), PartPose.ZERO);
        body.addOrReplaceChild("diver_line", CubeListBuilder.create().texOffs(84, 20).addBox(-0.5F, -7.5F, -0.5F, 1.0F, 15.0F, 1.0F), PartPose.offsetAndRotation(0.0F, 5.5F, -3.75F, 0.0F, 0.0F, 0.62F));
        body.addOrReplaceChild("diver_rope", CubeListBuilder.create().texOffs(64, 26).addBox(4.2F, 6.5F, -2.0F, 2.0F, 5.0F, 4.0F), PartPose.ZERO);
        body.addOrReplaceChild("diver_knife", CubeListBuilder.create().texOffs(88, 26).addBox(-5.4F, 8.0F, -1.0F, 1.0F, 4.0F, 2.0F), PartPose.ZERO);
        head.addOrReplaceChild("netherrunner_helm", CubeListBuilder.create().texOffs(64, 0).addBox(-4.0F, -11.0F, -4.0F, 8.0F, 4.0F, 8.0F, new CubeDeformation(0.6F)), PartPose.ZERO);
        head.addOrReplaceChild("netherrunner_neckguard", CubeListBuilder.create().texOffs(64, 12).addBox(-4.5F, -7.0F, 3.6F, 9.0F, 4.0F, 1.0F), PartPose.ZERO);
        head.addOrReplaceChild("netherrunner_crest", CubeListBuilder.create().texOffs(104, 0).addBox(-1.0F, -10.0F, -5.6F, 2.0F, 2.0F, 1.0F), PartPose.ZERO);
        body.addOrReplaceChild("netherrunner_satchel", CubeListBuilder.create().texOffs(100, 4).addBox(4.0F, 6.0F, -2.5F, 2.0F, 5.0F, 5.0F), PartPose.ZERO);
        head.addOrReplaceChild("engineer_strap", CubeListBuilder.create().texOffs(64, 0).addBox(-4.0F, -9.5F, -4.0F, 8.0F, 2.0F, 8.0F, new CubeDeformation(0.6F)), PartPose.ZERO);
        head.addOrReplaceChild("engineer_lens_right", CubeListBuilder.create().texOffs(96, 0).addBox(-3.7F, -10.2F, -5.9F, 3.0F, 3.0F, 1.0F), PartPose.ZERO);
        head.addOrReplaceChild("engineer_lens_left", CubeListBuilder.create().texOffs(96, 0).addBox(0.7F, -10.2F, -5.9F, 3.0F, 3.0F, 1.0F), PartPose.ZERO);
        body.addOrReplaceChild("engineer_belt", CubeListBuilder.create().texOffs(64, 12).addBox(-4.0F, 9.0F, -3.0F, 8.0F, 2.0F, 6.0F, new CubeDeformation(0.85F)), PartPose.ZERO);
        body.addOrReplaceChild("engineer_pouch", CubeListBuilder.create().texOffs(96, 12).addBox(-5.6F, 9.6F, -2.0F, 2.0F, 3.0F, 4.0F), PartPose.ZERO);
        body.addOrReplaceChild("engineer_spanner", CubeListBuilder.create().texOffs(110, 12).addBox(4.5F, 9.6F, -1.0F, 1.0F, 5.0F, 1.0F).texOffs(114, 12).addBox(4.0F, 14.4F, -1.5F, 2.0F, 2.0F, 2.0F), PartPose.ZERO);
        body.addOrReplaceChild("engineer_coil", CubeListBuilder.create().texOffs(64, 22).addBox(-2.0F, 8.2F, 3.6F, 4.0F, 4.0F, 2.0F), PartPose.ZERO);
        head.addOrReplaceChild("healer_coif", CubeListBuilder.create().texOffs(64, 0).addBox(-4.0F, -11.0F, -4.0F, 8.0F, 2.0F, 8.0F, new CubeDeformation(0.6F)), PartPose.ZERO);
        body.addOrReplaceChild("healer_apron", CubeListBuilder.create().texOffs(64, 16).addBox(-4.0F, 2.0F, -4.5F, 8.0F, 13.0F, 1.0F), PartPose.ZERO);
        body.addOrReplaceChild("healer_satchel", CubeListBuilder.create().texOffs(96, 12).addBox(0.5F, 8.0F, 3.4F, 3.0F, 4.0F, 2.0F), PartPose.ZERO);
        head.addOrReplaceChild("banker_band", CubeListBuilder.create().texOffs(64, 0).addBox(-4.0F, -9.0F, -4.0F, 8.0F, 1.0F, 8.0F, new CubeDeformation(0.55F)), PartPose.ZERO);
        head.addOrReplaceChild("banker_visor", CubeListBuilder.create().texOffs(64, 12).addBox(-4.0F, -9.0F, -7.2F, 8.0F, 1.0F, 3.0F, new CubeDeformation(0.1F)), PartPose.ZERO);
        head.addOrReplaceChild("ferryman_cap", CubeListBuilder.create().texOffs(64, 0).addBox(-4.0F, -11.0F, -4.0F, 8.0F, 3.0F, 8.0F, new CubeDeformation(0.6F)), PartPose.ZERO);
        body.addOrReplaceChild("ferryman_rope", CubeListBuilder.create().texOffs(64, 16).addBox(-5.0F, 0.5F, -3.2F, 10.0F, 2.0F, 7.0F), PartPose.ZERO);
        head.addOrReplaceChild("baker_cap", CubeListBuilder.create().texOffs(64, 0).addBox(-4.5F, -11.0F, -4.5F, 9.0F, 2.0F, 9.0F), PartPose.ZERO);
        body.addOrReplaceChild("baker_apron", CubeListBuilder.create().texOffs(64, 16).addBox(-4.0F, 2.0F, -4.5F, 8.0F, 13.0F, 1.0F), PartPose.ZERO);
        body.addOrReplaceChild("barkeep_apron", CubeListBuilder.create().texOffs(64, 0).addBox(-4.0F, 9.0F, -4.5F, 8.0F, 11.0F, 1.0F), PartPose.ZERO);
        body.addOrReplaceChild("barkeep_towel", CubeListBuilder.create().texOffs(100, 0).addBox(1.2F, -0.8F, -4.2F, 3.0F, 6.0F, 1.0F), PartPose.ZERO);
        body.addOrReplaceChild("innkeeper_keys", CubeListBuilder.create().texOffs(96, 0).addBox(4.4F, 8.5F, -1.0F, 1.0F, 4.0F, 2.0F), PartPose.ZERO);
        body.addOrReplaceChild("waiter_apron", CubeListBuilder.create().texOffs(64, 0).addBox(-4.0F, 9.0F, -4.5F, 8.0F, 12.0F, 1.0F), PartPose.ZERO);
        leftArm.addOrReplaceChild("waiter_napkin", CubeListBuilder.create().texOffs(100, 0).addBox(-1.0F, 5.0F, -2.0F, 4.0F, 2.0F, 4.0F, new CubeDeformation(0.35F)), PartPose.ZERO);
        return LayerDefinition.create(mesh, 128, 128);
        // END GENERATED GEOMETRY
    }

    @Override
    public ModelPart root() {
        return root;
    }

    @Override
    public ModelPart getHead() {
        return head;
    }

    public ModelPart body() { return body; }
    public ModelPart rightArm() { return rightArm; }
    public ModelPart leftArm() { return leftArm; }
    public ModelPart rightLeg() { return rightLeg; }
    public ModelPart leftLeg() { return leftLeg; }

    /**
     * Which trade's outfit a folk wears: its own (OutfitIndex.of: the cave dweller's helm and lamp, the healer's gown,
     * [roles-a] the banker's waistcoat and the ferryman's jacket, and the rest).
     */
    public static int outfit(AssistantEntity folk) {
        if (folk instanceof VillageFolkEntity v) {                      // [roles-c] its post's own (the baker's, the waiter's)
            int post = v.clientPostOutfit();
            if (post > 0 && post < TRADES.length) return post;
        }
        return OutfitIndex.of(folk.clientJobOrdinal());
    }

    @Override
    public void setupAnim(VillageFolkEntity folk, float limbSwing, float limbSwingAmount,
                          float ageInTicks, float netHeadYaw, float headPitch) {
        long t0 = AnimPerf.now();                                      // [anim] measured (AnimDev's perf)
        // [anim] Only the six limbs are ever posed (their worn things hang from them as baked): put back as they were,
        // not every one of the some two hundred parts, for every folk in sight, every frame.
        for (ModelPart part : limbs) part.resetPose();

        // Dress for the trade. A helmet goes on instead of the trade's hat, not on top of it.
        int outfit = outfit(folk);
        String trade = TRADES[outfit];
        // [nether] A gold charm on the brow is no helmet: the runner's own skullcap stays on under it (NetherClient.CharmLayer).
        boolean helmet = !folk.getItemBySlot(EquipmentSlot.HEAD).isEmpty()
            && !folk.getItemBySlot(EquipmentSlot.HEAD).is(com.jrpetty.mcassistant.item.NetherItems.GOLD_CHARM.get());
        boolean ownHat = FashionLayer.hatOn(folk);          // [fashion] off work, its own hat instead of its trade's
        int regalia = folk.clientRegalia();                 // [regalia19] a ruler's crown instead of its trade's hat
        ownHat |= com.jrpetty.mcassistant.entity.Regalia.crowned(regalia) && !young;
        boolean bare = com.jrpetty.mcassistant.entity.Manner.bareOf(folk.clientManner());   // [individual] its work hat off of an evening
        bare |= folk.clientKit() != 0;                      // [sportfix] in its side's bib for a match: hat off, the colours seen
        long mine = 1L << outfit;
        for (int i = 0; i < worn.length; i++) {
            // [individual] The beard and the hair's own boxes are the folk's own picture's to show or leave clear
            // (client/FolkFaces): a beard on the bearded, a bun on the one who wears one.
            boolean own = this.own[i];
            boolean show = own || (wornWith[i] & mine) != 0;
            worn[i].visible = show && !(onHead[i] && !own && ((helmet && !overHelmet[i]) || ownHat || bare));
            if (!own && com.jrpetty.mcassistant.entity.Regalia.robed(regalia) && !young) worn[i].visible = false;   // [regalia19] robed for office
        }
        individualParts(folk, trade, mine, helmet, ownHat);   // [individual] its hair under a hat, its pipe, its stick
        // [guard-kit] Armour over the clothes, not under them: the hair under a helmet, the coat under a breastplate or
        // leggings, and what is worn round the body (an apron, a shawl, a mantle, a cape) under a breastplate.
        boolean breastplate = folk.getItemBySlot(EquipmentSlot.CHEST).getItem() instanceof net.minecraft.world.item.ArmorItem;
        boolean leggings = folk.getItemBySlot(EquipmentSlot.LEGS).getItem() instanceof net.minecraft.world.item.ArmorItem;
        hair.visible = !(folk.getItemBySlot(EquipmentSlot.HEAD).getItem() instanceof net.minecraft.world.item.ArmorItem);
        coat.visible = !(breastplate || leggings);
        if (breastplate) for (int i = 0; i < worn.length; i++) if (wraps[i]) worn[i].visible = false;

        head.yRot = netHeadYaw * Mth.DEG_TO_RAD;
        head.xRot = headPitch * Mth.DEG_TO_RAD;
        // A child: a big head on a small body, and no trade's clothes yet.
        float headSize = young ? 1.3F : 1.0F;
        head.xScale = headSize;
        head.yScale = headSize;
        head.zScale = headSize;
        if (young) {
            for (int i = 0; i < worn.length; i++) if (!look[i]) worn[i].visible = false;   // [individual] its own hair stays
        }

        // Walking and running: [vision27] the legs keeping pace with the ground, the body dipping and turning (FolkGait).
        FolkGait.apply(folk, head, body, rightArm, leftArm, rightLeg, leftLeg, limbSwing, limbSwingAmount, ageInTicks, young, attackTime > 0.0F);
        // Sat down (on a park bench: entity/Park): legs out in front, hands in the lap. Crouched out of sight
        // (hide-and-seek: entity/Families): knees up, hands on them. [vision27] Lowered into it and got up out of it over a
        // third of a second, not snapped.
        float settle = FolkGait.settle(folk, ageInTicks);
        int poseKind = folk.animSeen().poseKind;
        if (poseKind != 0 || settle < 1.0F) {
            int from = folk.animSeen().poseFrom;
            float into = poseKind != 0 ? settle : 0.0F, outOf = from != 0 && poseKind != from ? 1.0F - settle : 0.0F;
            int kind = poseKind != 0 ? poseKind : from;
            float k = Math.max(into, outOf);
            if (kind == 1) {
                rightLeg.xRot = Mth.lerp(k, rightLeg.xRot, -1.4137167F);
                rightLeg.yRot = Mth.lerp(k, rightLeg.yRot, Mth.PI / 10.0F);
                rightLeg.zRot = Mth.lerp(k, rightLeg.zRot, 0.07853982F);
                leftLeg.xRot = Mth.lerp(k, leftLeg.xRot, -1.4137167F);
                leftLeg.yRot = Mth.lerp(k, leftLeg.yRot, -Mth.PI / 10.0F);
                leftLeg.zRot = Mth.lerp(k, leftLeg.zRot, -0.07853982F);
                rightArm.xRot = Mth.lerp(k, rightArm.xRot, -Mth.PI / 5.0F);
                leftArm.xRot = Mth.lerp(k, leftArm.xRot, -Mth.PI / 5.0F);
            } else if (kind == 2) {
                rightLeg.xRot = Mth.lerp(k, rightLeg.xRot, -0.9F);
                leftLeg.xRot = Mth.lerp(k, leftLeg.xRot, -0.9F);
                rightArm.xRot = Mth.lerp(k, rightArm.xRot, -0.7F);
                leftArm.xRot = Mth.lerp(k, leftArm.xRot, -0.7F);
            }
        }

        // A hand with something in it is carried a little forward.
        boolean rightMain = folk.getMainArm() == HumanoidArm.RIGHT;
        if (!folk.getMainHandItem().isEmpty()) {
            ModelPart arm = rightMain ? rightArm : leftArm;
            arm.xRot = arm.xRot * 0.5F - Mth.PI / 10.0F;
        }
        if (!folk.getOffhandItem().isEmpty()) {
            ModelPart arm = rightMain ? leftArm : rightArm;
            arm.xRot = arm.xRot * 0.5F - Mth.PI / 10.0F;
        }

        // [wagons] A crate carried to or from a wagon: both arms out under it.
        if (com.jrpetty.mcassistant.client.WagonClientHooks.isCarrying(folk.getId())) {
            rightArm.xRot = -1.15F;
            leftArm.xRot = -1.15F;
            rightArm.zRot = 0.12F;
            leftArm.zRot = -0.12F;
        }

        // Breathing: the arms never hang dead still.
        float breath = Mth.cos(ageInTicks * 0.09F) * 0.05F + 0.05F;
        rightArm.zRot += breath;
        leftArm.zRot -= breath;
        rightArm.xRot += Mth.sin(ageInTicks * 0.067F) * 0.05F;
        leftArm.xRot -= Mth.sin(ageInTicks * 0.067F) * 0.05F;

        // A hauler leans into its load when it walks.
        if ("hauler".equals(trade)) {
            body.xRot = 0.12F * Math.min(1.0F, limbSwingAmount * 2.0F);
        }

        swingTool(folk, rightMain ? HumanoidArm.RIGHT : HumanoidArm.LEFT);
        FolkPoses.apply(this, folk, limbSwing, limbSwingAmount, ageInTicks, young);   // [individual] its gait and its moments
        if (folk.animSeen().act == 0 && poseKind == 0 && attackTime <= 0.0F && !folk.isSleeping()
            && com.jrpetty.mcassistant.entity.Manner.idleOf(folk.clientManner()) == com.jrpetty.mcassistant.entity.Manner.NO_IDLE) {
            FolkGait.idle(folk, head, body, rightArm, leftArm, rightLeg, leftLeg, ageInTicks, folk.animSeen().gaitWeight);   // [vision27] never dead still
        }
        FolkAnimations.apply(rig, folk, ageInTicks, rightMain, young, attackTime);    // [anim] what it is doing: its work, its life
        missilePose(folk, rightMain);                                  // [war-bows] over the gait: a drawn bow, a crossbow spanned
        int carried = regalia == 0 || young ? RegaliaModel.NO_HAND : RegaliaLayer.holds(folk);   // [regalia19] the sceptre, the staff
        if (carried != RegaliaModel.NO_HAND) {
            ModelPart arm = carried == RegaliaModel.LEFT ? leftArm : rightArm;
            arm.xRot = arm.xRot * 0.2F - 0.5F;
            arm.yRot *= 0.3F;
            arm.zRot = (carried == RegaliaModel.LEFT ? -1 : 1) * 0.06F;
            for (int i = 0; i < worn.length; i++) if (kind[i] == KIND_CANE_LEFT || kind[i] == KIND_CANE_RIGHT) worn[i].visible = false;
        }
        if (AnimPerf.on) { AnimPerf.setupNs += System.nanoTime() - t0; AnimPerf.posed++; }   // [anim]
    }

    /**
     * [war-bows] A bow drawn (both arms up along its line of sight, the string hand back, as a player draws); a crossbow
     * being spanned (the crossbow's own loading pose, the cord hauled back to the stirrup) or held spanned at the
     * shoulder, ready to loose. Vanilla's own arm poses, so a volley reads as one at any distance.
     */
    private void missilePose(VillageFolkEntity folk, boolean rightMain) {
        net.minecraft.world.item.ItemStack main = folk.getMainHandItem();
        boolean using = folk.isUsingItem() && folk.getUsedItemHand() == net.minecraft.world.InteractionHand.MAIN_HAND;
        if (main.getItem() instanceof net.minecraft.world.item.CrossbowItem) {
            if (using) net.minecraft.client.model.AnimationUtils.animateCrossbowCharge(rightArm, leftArm, folk, rightMain);
            else if (net.minecraft.world.item.CrossbowItem.isCharged(main)) {
                net.minecraft.client.model.AnimationUtils.animateCrossbowHold(rightArm, leftArm, head, rightMain);
            }
            return;
        }
        if (!using || !(main.getItem() instanceof net.minecraft.world.item.BowItem)) return;
        float draw = rightMain ? 0.0F : 0.4F, bow = rightMain ? 0.4F : 0.0F;
        rightArm.yRot = -0.1F + head.yRot - draw;
        leftArm.yRot = 0.1F + head.yRot + bow;
        rightArm.xRot = -Mth.HALF_PI + head.xRot;
        leftArm.xRot = -Mth.HALF_PI + head.xRot;
        rightArm.zRot = 0.0F;
        leftArm.zRot = 0.0F;
    }

    /** [individual] Its own parts: the hair's boxes put away under a hat (a bun and curls) or a hood (the rest), the pipe
     *  only while it smokes it, the walking stick in the hand it does not work with. */
    private void individualParts(VillageFolkEntity folk, String trade, long mine, boolean helmet, boolean ownHat) {
        boolean hatted = helmet || ownHat || "none".equals(trade);
        boolean hooded = helmet || "none".equals(trade) || "scout".equals(trade) || "hunter".equals(trade);
        for (int i = 0; i < worn.length; i++) {
            if (onHead[i] && worn[i].visible && (wornWith[i] & mine) != 0) hatted = true;
        }
        int marks = folk.clientMarks();
        boolean sitting = folk.getPose() == net.minecraft.world.entity.Pose.SITTING;
        boolean stick = com.jrpetty.mcassistant.entity.Individual.stickOf(marks) && !sitting && folk.getOffhandItem().isEmpty();
        boolean rightHanded = folk.getMainArm() == HumanoidArm.RIGHT;
        int idle = com.jrpetty.mcassistant.entity.Manner.idleOf(folk.clientManner());
        for (int i = 0; i < worn.length; i++) {
            switch (kind[i]) {                                   // by the part's name, worked out once (the constructor)
                case KIND_UNDER_HAT -> worn[i].visible = !hatted;
                case KIND_UNDER_HOOD -> worn[i].visible = !hooded;
                case KIND_PIPE -> worn[i].visible = idle == com.jrpetty.mcassistant.entity.Manner.PIPE;
                case KIND_CANE_LEFT -> worn[i].visible = stick && rightHanded;
                case KIND_CANE_RIGHT -> worn[i].visible = stick && !rightHanded;
                default -> { }
            }
        }
    }

    /** The swing of a pick, an axe or a sword — the player's own, move for move. */
    private void swingTool(VillageFolkEntity folk, HumanoidArm side) {
        if (attackTime <= 0.0F) return;
        ModelPart arm = side == HumanoidArm.RIGHT ? rightArm : leftArm;
        float turn = Mth.sin(Mth.sqrt(attackTime) * Mth.TWO_PI) * 0.2F;
        if (side == HumanoidArm.LEFT) turn = -turn;
        body.yRot = turn;
        rightArm.z = Mth.sin(turn) * 5.0F;
        rightArm.x = -Mth.cos(turn) * 5.0F;
        leftArm.z = -Mth.sin(turn) * 5.0F;
        leftArm.x = Mth.cos(turn) * 5.0F;
        rightArm.yRot += turn;
        leftArm.yRot += turn;
        leftArm.xRot += turn;
        float f = 1.0F - attackTime;
        f *= f;
        f *= f;
        f = 1.0F - f;
        float lift = Mth.sin(f * Mth.PI);
        float follow = Mth.sin(attackTime * Mth.PI) * -(head.xRot - 0.7F) * 0.75F;
        arm.xRot -= lift * 1.2F + follow;
        arm.yRot += turn * 2.0F;
        arm.zRot += Mth.sin(attackTime * Mth.PI) * -0.4F;
    }

    @Override
    public void translateToHand(HumanoidArm side, PoseStack pose) {
        (side == HumanoidArm.RIGHT ? rightArm : leftArm).translateAndRotate(pose);
    }
}
