package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.block.VillageFolkSpawnerBlock;
import com.jrpetty.mcassistant.entity.AssistantEntity;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.jrpetty.mcassistant.entity.Villages;
import com.jrpetty.mcassistant.entity.WarDamage;
import com.jrpetty.mcassistant.entity.siege.SiegeApi;
import com.jrpetty.mcassistant.entity.siege.SiegeConfig;
import com.jrpetty.mcassistant.entity.siege.SiegeDamage;
import com.jrpetty.mcassistant.entity.siege.SiegeEngineEntity;
import com.jrpetty.mcassistant.entity.siege.SiegeEngines;
import com.jrpetty.mcassistant.entity.siege.WallSections;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import com.jrpetty.mcassistant.entity.siege.SiegeRegistry;
import com.jrpetty.mcassistant.entity.siege.SiegeTow;
import com.jrpetty.mcassistant.village.SiegeSpec.Ammo;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * [siege] The engines in the field: how quick a practised crew's round really is, shot to shot (the drill, the arm's swing
 * and its settling, the walking between steps, all of it); an engine broken like anything else (an axe, a sword, an arrow,
 * TNT, flint and steel, an enemy's soldier); and moved (a lead, one horse and two, a step too high, the rope parting, kept
 * over a save, a town's crew hauling theirs by hand and with a horse of its own).
 *
 * <p>Its own x band: 15,200,000 and up, each test 2,000 blocks apart, on a stone platform at y 200.
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class SiegeFieldGameTests {

    private static final String EMPTY = "empty";
    private static final int X = 15_200_000, Z = 90_000, Y = 200;

    static void start(ServerLevel level) {
        Kit.reset(level);
        Kit.noLeftoverPlayers(level);
        SiegeEngines.resetForTests();
        SiegeConfig.resetForTests();
        SiegeConfig.windForTests = false;
        SiegeDamage.resetForTests(level);
        WallSections.resetForTests(level);
        WarDamage.resetForTests();
        com.jrpetty.mcassistant.entity.SiegeWorks.resetForTests(level);
        com.jrpetty.mcassistant.entity.WarCommand.resetForTests();
        level.setDayTime(40L * 24000L + 4000L);
    }

    static void arena(ServerLevel level, int x0, int len, int half) {
        for (int cx = (x0 - 32) >> 4; cx <= (x0 + len + 32) >> 4; cx++) {
            for (int cz = (Z - half - 16) >> 4; cz <= (Z + half + 16) >> 4; cz++) {
                level.setChunkForced(cx, cz, true);
                level.getChunk(cx, cz);
            }
        }
        for (int x = x0 - 10; x <= x0 + len; x++) {
            for (int z = Z - half; z <= Z + half; z++) level.setBlock(new BlockPos(x, Y - 1, z), Blocks.SMOOTH_STONE.defaultBlockState(), 2);
        }
    }

    static Villages.Village town(ServerLevel level, int x, int z, int n) {
        Kit.hold(level, x, z, 48);
        Kit.prepare(level, x, z, 48);
        BlockPos heart = Kit.surface(level, x, z);
        VillageFolkSpawnerBlock.raiseParty(level, heart, 0.0F, n);
        return Villages.nearest(level, heart, Villages.VILLAGE_RANGE);
    }

    static List<VillageFolkEntity> grownFolk(UUID v) {
        List<VillageFolkEntity> out = new ArrayList<>();
        for (AssistantEntity a : Villages.folkOf(v)) if (a instanceof VillageFolkEntity f && !f.isBaby()) out.add(f);
        return out;
    }

    // ============================================================ sf01-02: a practised crew's round, shot to shot

    /** The shot-to-shot round before the quicker drills (measured on 0.363.0 with this very test), in ticks. */
    static final int TREBUCHET_ROUND_BEFORE = 323, MANGONEL_ROUND_BEFORE = 151;

    /**
     * A full practised crew (every hand drilled) on an engine firing at will on a mark in its reach: the game time of each
     * shot is noted, and the round is the mean of the gaps between the first three. It must be a third quicker than before.
     */
    static void round(GameTestHelper helper, SiegeApi.Engine kind, int x0, double range, int before) {
        ServerLevel level = helper.getLevel();
        start(level);
        arena(level, x0, (int) range + 20, 8);
        int wants = com.jrpetty.mcassistant.village.SiegeSpec.Engine.valueOf(kind.name()).crew;
        Villages.Village v = town(level, x0 - 300, Z, wants + 3);
        helper.assertTrue(v != null, "a town");
        List<VillageFolkEntity> folk = grownFolk(v.id());
        helper.assertTrue(folk.size() >= wants, wants + " grown folk: " + folk.size());
        List<VillageFolkEntity> crew = folk.subList(0, wants);
        for (int i = 0; i < crew.size(); i++) {
            crew.get(i).getNavigation().stop();
            crew.get(i).teleportTo(x0 - 4.5 + i, Y, Z + 6.5);
        }
        SiegeEngineEntity e = SiegeApi.place(level, kind, new Vec3(x0 + 0.5, Y, Z + 0.5), -90, v.id(), null);
        SiegeApi.stock(e, kind == SiegeApi.Engine.BALLISTA ? SiegeApi.Ammo.BOLT : kind == SiegeApi.Engine.CANNON ? SiegeApi.Ammo.CANNONBALL : SiegeApi.Ammo.STONE, 6);
        SiegeApi.crew(e, crew);
        SiegeEngines.drillForTests(e, 20);
        SiegeEngines.steadyForTests(e);
        SiegeApi.target(e, new Vec3(x0 + range + 0.5, Y, Z + 0.5));
        SiegeApi.fireAtWill(e);
        List<Long> shots = new ArrayList<>();
        helper.onEachTick(() -> {
            while (shots.size() < e.shots()) shots.add(level.getGameTime());
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(shots.size() >= 3, "not three shots yet (" + shots.size() + ", " + e.state() + " " + e.step() + " hands " + e.hands() + "): " + SiegeApi.status(e));
            double gap = (shots.get(2) - shots.get(0)) / 2.0;
            Kit.log(String.format("%s round: shots at %s, %.1f ticks shot to shot (before %d)", kind, shots, gap, before));
            if (before > 0) helper.assertTrue(gap <= before * 0.70, "a third quicker than " + before + ": " + gap);
        });
    }

    @GameTest(template = EMPTY, timeoutTicks = 2400, batch = "sf01_trebuchet_round")
    public static void sf01_trebuchet_round(GameTestHelper helper) {
        round(helper, SiegeApi.Engine.TREBUCHET, X, 120, TREBUCHET_ROUND_BEFORE);
    }

    @GameTest(template = EMPTY, timeoutTicks = 1600, batch = "sf02_mangonel_round")
    public static void sf02_mangonel_round(GameTestHelper helper) {
        round(helper, SiegeApi.Engine.MANGONEL, X + 2000, 50, MANGONEL_ROUND_BEFORE);
    }

    // ============================================================ sf03-05: broken like anything else

    static ServerPlayer player(GameTestHelper helper, double x, double y, double z) {
        ServerPlayer p = helper.makeMockServerPlayerInLevel();
        p.teleportTo(x, y, z);
        return p;
    }

    /** A blow at full swing (the mock player is never ticked, so its swing is wound up by hand). */
    static void swing(ServerPlayer p, SiegeEngineEntity e) {
        net.neoforged.fml.util.ObfuscationReflectionHelper.setPrivateValue(LivingEntity.class, p, 100, "attackStrengthTicker");
        p.attack(e);
    }

    /** This in the player's hand, its heft on him at once (a ticked player would feel it next tick). */
    static void wield(ServerPlayer p, ItemStack weapon) {
        p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, weapon);
        try {
            net.neoforged.fml.util.ObfuscationReflectionHelper.findMethod(LivingEntity.class, "detectEquipmentUpdates").invoke(p);
        } catch (ReflectiveOperationException x) {
            throw new IllegalStateException(x);
        }
    }

    /** Blows till it breaks (at most a hundred): how many. */
    static int blowsToBreak(ServerPlayer p, SiegeEngineEntity e, ItemStack weapon) {
        wield(p, weapon);
        int n = 0;
        while (!e.isRemoved() && n < 100) {
            swing(p, e);
            n++;
        }
        return n;
    }

    /**
     * A stranger's player breaks every kind of engine by hand, as a strong mob: a diamond axe within fifteen blows, an iron
     * sword within forty; each blow shows its health on the hotbar and wears it; broken, it leaves some of its planks and
     * iron behind (never more than it was made of).
     */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "sf03_melee_breaks_every_engine")
    public static void sf03_melee_breaks_every_engine(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level);
        int x0 = X + 4000;
        arena(level, x0, 80, 10);
        ServerPlayer p = player(helper, x0 - 3.5, Y, Z + 0.5);
        List<String> log = new ArrayList<>();
        int i = 0;
        for (SiegeApi.Engine kind : SiegeApi.Engine.values()) {
            com.jrpetty.mcassistant.village.SiegeSpec.Engine k = com.jrpetty.mcassistant.village.SiegeSpec.Engine.valueOf(kind.name());
            SiegeEngineEntity a = SiegeApi.place(level, kind, new Vec3(x0 + 0.5 + i * 14, Y, Z - 4.5), -90, null, UUID.randomUUID());
            SiegeEngineEntity b = SiegeApi.place(level, kind, new Vec3(x0 + 0.5 + i * 14, Y, Z + 5.5), -90, null, UUID.randomUUID());
            float h0 = a.health();
            wield(p, ItemStack.EMPTY);
            swing(p, a);
            float after = a.health();
            int axe = 1 + blowsToBreak(p, a, new ItemStack(Items.DIAMOND_AXE));
            int sword = blowsToBreak(p, b, new ItemStack(Items.IRON_SWORD));
            log.add(String.format("%s %.0f hp: an axe %d blows, a sword %d (a fist took %.1f)", k.title, h0, axe, sword, h0 - after));
            helper.assertTrue(h0 == k.health, k.title + " starts whole: " + h0);
            helper.assertTrue(after < h0, k.title + ": a blow wears it");
            helper.assertTrue(a.isRemoved() && axe <= 15, k.title + " broken by a diamond axe within fifteen blows: " + axe);
            helper.assertTrue(b.isRemoved() && sword <= 40, k.title + " broken by an iron sword within forty blows: " + sword);
            i++;
        }
        int planks = 0;
        for (ItemEntity it : level.getEntitiesOfClass(ItemEntity.class, new net.minecraft.world.phys.AABB(x0 - 10, Y - 2, Z - 20, x0 + 90, Y + 10, Z + 20))) {
            if (it.getItem().is(Items.DARK_OAK_PLANKS)) planks += it.getItem().getCount();
        }
        Kit.log("sf03 " + log + "; planks left about: " + planks);
        // [siegecraft] The planks their parts were made of (a log four), two of each engine: never more than half come back.
        int went = 0;
        for (com.jrpetty.mcassistant.village.SiegeSpec.Engine k : com.jrpetty.mcassistant.village.SiegeSpec.Engine.values()) {
            for (var l : k.bill()) went += 2 * l.what().wood() * l.n() / 4;
        }
        helper.assertTrue(planks > 0 && planks <= went / 2, "some of their planks left, never more than half of what went in: " + planks + " of " + went);
        helper.succeed();
    }

    /** An arrow wears an engine a little; a block of TNT beside one a great deal; flint and steel sets one alight and it burns on. */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "sf04_arrow_tnt_fire")
    public static void sf04_arrow_tnt_fire(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level);
        int x0 = X + 6000;
        arena(level, x0, 60, 10);
        SiegeEngineEntity shotAt = SiegeApi.place(level, SiegeApi.Engine.MANGONEL, new Vec3(x0 + 10.5, Y, Z + 0.5), -90, null, UUID.randomUUID());
        SiegeEngineEntity blown = SiegeApi.place(level, SiegeApi.Engine.TREBUCHET, new Vec3(x0 + 30.5, Y, Z + 0.5), -90, null, UUID.randomUUID());
        SiegeEngineEntity lit = SiegeApi.place(level, SiegeApi.Engine.BALLISTA, new Vec3(x0 + 50.5, Y, Z + 0.5), -90, null, UUID.randomUUID());
        ServerPlayer p = player(helper, x0 + 46.5, Y, Z + 0.5);
        Arrow arrow = new Arrow(level, x0 + 4.5, Y + 1.2, Z + 0.5, new ItemStack(Items.ARROW), null);
        arrow.shoot(1, 0.02, 0, 3.0F, 0);
        level.addFreshEntity(arrow);
        PrimedTnt tnt = new PrimedTnt(level, x0 + 33.0, Y, Z + 0.5, null);
        tnt.setFuse(10);
        level.addFreshEntity(tnt);
        p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.FLINT_AND_STEEL));
        lit.interact(p, net.minecraft.world.InteractionHand.MAIN_HAND);
        helper.assertTrue(lit.isOnFire(), "flint and steel set the ballista alight");
        float[] h0 = { shotAt.health(), blown.health(), lit.health() };
        helper.succeedWhen(() -> {
            float lost = h0[2] - (lit.isRemoved() ? 0 : lit.health());
            helper.assertTrue(shotAt.health() < h0[0], "the arrow struck the mangonel: " + shotAt.health());
            helper.assertTrue(blown.isRemoved() || blown.health() < h0[1] - 30, "the TNT tore the trebuchet: " + blown.health());
            helper.assertTrue(lost >= 20, "the ballista burns on (" + lost + " lost, alight " + lit.isOnFire() + ")");
            Kit.log(String.format("sf04 an arrow took %.1f; TNT %.1f; fire %.1f by now", h0[0] - shotAt.health(), h0[1] - (blown.isRemoved() ? 0 : blown.health()), lost));
        });
    }

    /** A soldier of an enemy town, an iron sword in hand, by a town's engine hacks at it till it is worn. */
    @GameTest(template = EMPTY, timeoutTicks = 600, batch = "sf05_enemy_soldier_hacks_engine")
    public static void sf05_enemy_soldier_hacks_engine(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level);
        int x0 = X + 8000;
        arena(level, x0, 40, 10);
        Villages.Village a = town(level, x0 - 300, Z, 3), b = town(level, x0 + 300, Z, 4);
        helper.assertTrue(a != null && b != null, "two towns");
        com.jrpetty.mcassistant.entity.Wars.begin(a.id(), b.id(), level.getDayTime() / 24000L);
        List<VillageFolkEntity> theirs = grownFolk(b.id());
        helper.assertTrue(!theirs.isEmpty(), "a grown folk of the enemy");
        VillageFolkEntity soldier = theirs.get(0);
        soldier.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        SiegeEngineEntity e = SiegeApi.place(level, SiegeApi.Engine.MANGONEL, new Vec3(x0 + 10.5, Y, Z + 0.5), -90, a.id(), null);
        soldier.getNavigation().stop();
        soldier.teleportTo(x0 + 10.5, Y, Z + 3.0);
        float h0 = e.health();
        helper.succeedWhen(() -> {
            helper.assertTrue(e.isRemoved() || e.health() < h0 - 10, "the enemy soldier hacked at it: " + e.health() + " (soldier "
                + String.format("%.1f", soldier.distanceTo(e)) + " off): " + SiegeApi.status(e));
            Kit.log("sf05 the enemy's soldier wore the mangonel to " + e.health() + ": " + SiegeApi.status(e));
        });
    }

    // ============================================================ sf06-11: moved

    /** Keep this body {@code ahead} blocks before the engine along x (as a man walking on and on). */
    static void lead(net.minecraft.world.entity.Entity holder, SiegeEngineEntity e, double ahead, double z) {
        holder.teleportTo(e.getX() + ahead, Y, z);
        holder.setDeltaMovement(Vec3.ZERO);
    }

    static AbstractHorse horse(ServerLevel level, double x, double z) {
        AbstractHorse h = EntityType.HORSE.create(level);
        h.moveTo(x, Y, z, 0, 0);
        h.setTamed(true);
        h.setNoAi(true);
        level.addFreshEntity(h);
        return h;
    }

    /**
     * A mangonel on a lead follows a player walking on before it, slowly (and the player walks at its pace, its weight on
     * him); hitched it can't be shot; set down, its crew set it up before it may be.
     */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "sf06_lead_follows")
    public static void sf06_lead_follows(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level);
        int x0 = X + 10000;
        arena(level, x0, 60, 8);
        SiegeEngineEntity e = SiegeApi.place(level, SiegeApi.Engine.MANGONEL, new Vec3(x0 + 0.5, Y, Z + 0.5), -90, null, null);
        ServerPlayer p = player(helper, x0 + 7.5, Y, Z + 0.5);
        p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.LEAD));
        e.interact(p, net.minecraft.world.InteractionHand.MAIN_HAND);
        helper.assertTrue(e.getLeashHolder() == p, "tied with a lead from the hand");
        SiegeEngines.readyForTests(e, Ammo.STONE);
        String no = SiegeEngines.fireForTests(e);
        helper.assertTrue(no != null && no.contains("hitched"), "hitched it won't shoot: " + no);
        double start = e.getX();
        long t0 = level.getGameTime();
        boolean[] slowed = { false };
        String[] setNo = { null };
        helper.onEachTick(() -> {
            long t = level.getGameTime() - t0;
            if (t < 100) lead(p, e, 7.5, Z + 0.5);
            var a = p.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED);
            if (a != null && a.getModifier(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("mc_assistant", "siege_tow")) != null) slowed[0] = true;
            if (t == 100) {
                p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                e.interact(p, net.minecraft.world.InteractionHand.MAIN_HAND);           // untied
            }
            if (t == 105) setNo[0] = SiegeEngines.fireForTests(e);
        });
        helper.runAfterDelay(160, () -> {
            double went = e.getX() - start;
            Kit.log(String.format("sf06 hauled %.1f blocks in 100 ticks on a lead; slowed %s; just set down: %s; then: %s", went, slowed[0], setNo[0], SiegeApi.status(e)));
            helper.assertTrue(went > 4.0 && went < 12.0, "it followed, slowly: " + went);
            helper.assertTrue(slowed[0], "its weight on the man hauling it");
            helper.assertTrue(!e.isLeashed(), "untied");
            helper.assertTrue(setNo[0] != null && setNo[0].contains("setting it up"), "just set down, it is set up first: " + setNo[0]);
            helper.assertTrue(SiegeEngines.fireForTests(e) == null, "set up, it shoots");
            helper.succeed();
        });
    }

    /** One horse hauls a mangonel well over twice as far as a man on a lead in the same time; two horses haul a trebuchet further than one. */
    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "sf07_horses_haul_faster")
    public static void sf07_horses_haul_faster(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level);
        int x0 = X + 12000;
        arena(level, x0, 70, 30);
        SiegeEngineEntity onLead = SiegeApi.place(level, SiegeApi.Engine.MANGONEL, new Vec3(x0 + 0.5, Y, Z - 22.5), -90, null, null);
        SiegeEngineEntity oneHorseM = SiegeApi.place(level, SiegeApi.Engine.MANGONEL, new Vec3(x0 + 0.5, Y, Z - 10.5), -90, null, null);
        SiegeEngineEntity oneHorseT = SiegeApi.place(level, SiegeApi.Engine.TREBUCHET, new Vec3(x0 + 0.5, Y, Z + 3.5), -90, null, null);
        SiegeEngineEntity twoHorsesT = SiegeApi.place(level, SiegeApi.Engine.TREBUCHET, new Vec3(x0 + 0.5, Y, Z + 20.5), -90, null, null);
        ServerPlayer p = player(helper, x0 + 7.5, Y, Z - 22.5);
        AbstractHorse h1 = horse(level, x0 + 7.5, Z - 10.5), h2 = horse(level, x0 + 7.5, Z + 3.5), h3 = horse(level, x0 + 7.5, Z + 20.5), h4 = horse(level, x0 + 7.5, Z + 22.5);
        SiegeTow.tieForTests(onLead, p);
        SiegeTow.tieForTests(oneHorseM, h1);
        SiegeTow.tieForTests(oneHorseT, h2);
        SiegeTow.tieForTests(twoHorsesT, h3);
        SiegeTow.yokeForTests(twoHorsesT, h4);
        double[] from = { onLead.getX(), oneHorseM.getX(), oneHorseT.getX(), twoHorsesT.getX() };
        long t0 = level.getGameTime();
        helper.onEachTick(() -> {
            if (level.getGameTime() - t0 > 160) return;
            lead(p, onLead, 7.5, Z - 22.5);
            lead(h1, oneHorseM, 7.5, Z - 10.5);
            lead(h2, oneHorseT, 7.5, Z + 3.5);
            lead(h3, twoHorsesT, 7.5, Z + 20.5);
            lead(h4, twoHorsesT, 7.5, Z + 22.5);
        });
        helper.runAfterDelay(161, () -> {
            double lead = onLead.getX() - from[0], horseM = oneHorseM.getX() - from[1], oneT = oneHorseT.getX() - from[2], twoT = twoHorsesT.getX() - from[3];
            Kit.log(String.format("sf07 in 160 ticks: a mangonel on a lead %.1f, behind a horse %.1f; a trebuchet behind one horse %.1f, two %.1f", lead, horseM, oneT, twoT));
            helper.assertTrue(onLead.isLeashed() && oneHorseM.isLeashed() && oneHorseT.isLeashed() && twoHorsesT.isLeashed(), "every rope held");
            helper.assertTrue(horseM > lead * 2.0, "a horse hauls well over twice a man's pull: " + horseM + " against " + lead);
            helper.assertTrue(twoT > oneT * 1.3, "two horses haul a trebuchet further than one: " + twoT + " against " + oneT);
            helper.succeed();
        });
    }

    /** Hauled at a step: a block's step it rolls over; a two-block wall holds it back. */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "sf08_one_step_not_two")
    public static void sf08_one_step_not_two(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level);
        int x0 = X + 14000;
        arena(level, x0, 40, 14);
        int wx = x0 + 6;
        for (int z = Z - 14; z <= Z + 14; z++) {
            level.setBlock(new BlockPos(wx, Y, z), Blocks.STONE.defaultBlockState(), 3);
            if (z > Z) level.setBlock(new BlockPos(wx, Y + 1, z), Blocks.STONE.defaultBlockState(), 3);
        }
        for (int x = wx + 1; x <= x0 + 40; x++) for (int z = Z - 14; z <= Z; z++) level.setBlock(new BlockPos(x, Y, z), Blocks.STONE.defaultBlockState(), 3);
        SiegeEngineEntity low = SiegeApi.place(level, SiegeApi.Engine.BALLISTA, new Vec3(x0 + 0.5, Y, Z - 6.5), -90, null, null);
        SiegeEngineEntity high = SiegeApi.place(level, SiegeApi.Engine.BALLISTA, new Vec3(x0 + 0.5, Y, Z + 7.5), -90, null, null);
        AbstractHorse a = horse(level, x0 + 7.5, Z - 6.5), b = horse(level, x0 + 7.5, Z + 7.5);
        SiegeTow.tieForTests(low, a);
        SiegeTow.tieForTests(high, b);
        helper.onEachTick(() -> {
            if (low.getX() < wx + 5) lead(a, low, 7.0, Z - 6.5);                // over and on a little, then it stops
            a.teleportTo(a.getX(), Y + 1, a.getZ());
            lead(b, high, 7.0, Z + 7.5);
            b.teleportTo(b.getX(), Y + 2, b.getZ());
        });
        helper.runAfterDelay(200, () -> {
            Kit.log(String.format("sf08 over a one-block step: at x %.1f, y %.1f; at a two-block wall: front %.2f (wall at %d)", low.getX() - x0, low.getY(), high.getBoundingBox().maxX - x0, wx - x0));
            helper.assertTrue(low.getX() > wx + 1 && low.getY() >= Y + 0.99, "over the one-block step: " + low.getX() + " " + low.getY());
            helper.assertTrue(high.getBoundingBox().maxX <= wx + 0.01 && high.getY() < Y + 0.5, "held at the two-block wall: " + high.getBoundingBox().maxX);
            helper.succeed();
        });
    }

    /** The man hauling it carried off fifteen blocks: the rope parts and the lead falls by the engine. */
    @GameTest(template = EMPTY, timeoutTicks = 100, batch = "sf09_rope_parts")
    public static void sf09_rope_parts(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level);
        int x0 = X + 16000;
        arena(level, x0, 30, 6);
        SiegeEngineEntity e = SiegeApi.place(level, SiegeApi.Engine.CANNON, new Vec3(x0 + 0.5, Y, Z + 0.5), -90, null, null);
        ServerPlayer p = player(helper, x0 + 5.5, Y, Z + 0.5);
        SiegeTow.tieForTests(e, p);
        helper.runAfterDelay(5, () -> p.teleportTo(x0 + 20.5, Y, Z + 0.5));
        helper.runAfterDelay(15, () -> {
            boolean lead = !level.getEntitiesOfClass(ItemEntity.class, e.getBoundingBox().inflate(4), it -> it.getItem().is(Items.LEAD)).isEmpty();
            helper.assertTrue(!e.isLeashed(), "the rope parted past ten blocks");
            helper.assertTrue(lead, "its lead fell by it");
            var a = p.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED);
            helper.assertTrue(a == null || a.getModifier(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("mc_assistant", "siege_tow")) == null, "its weight off the man");
            helper.succeed();
        });
    }

    /** Written out and read back (a restart, a chunk unloaded and loaded), it is still on its hauler's lead. */
    @GameTest(template = EMPTY, timeoutTicks = 100, batch = "sf10_hitch_kept_over_save")
    public static void sf10_hitch_kept_over_save(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level);
        int x0 = X + 18000;
        arena(level, x0, 30, 6);
        SiegeEngineEntity e = SiegeApi.place(level, SiegeApi.Engine.RAM, new Vec3(x0 + 0.5, Y, Z + 0.5), -90, null, null);
        AbstractHorse h = horse(level, x0 + 6.5, Z + 0.5);
        SiegeTow.tieForTests(e, h);
        CompoundTag tag = new CompoundTag();
        e.saveWithoutId(tag);
        helper.assertTrue(tag.contains("leash"), "its lead written with it");
        e.discard();
        SiegeEngineEntity back = new SiegeEngineEntity(SiegeRegistry.ENGINE.get(), level);
        back.load(tag);
        level.addFreshEntity(back);
        helper.runAfterDelay(5, () -> {
            helper.assertTrue(back.getLeashHolder() == h, "read back, still hitched to its horse: " + back.getLeashHolder());
            helper.succeed();
        });
    }

    /** A town's crew haul their mangonel twelve blocks by hand (no horse to spare), then set it up; with a horse of the town's, it is hitched and hauled. */
    @GameTest(template = EMPTY, timeoutTicks = 1600, batch = "sf11_town_hauls_its_engine")
    public static void sf11_town_hauls_its_engine(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level);
        int x0 = X + 20000;
        arena(level, x0, 60, 30);
        Villages.Village v = town(level, x0 - 300, Z, 8);
        helper.assertTrue(v != null, "a town");
        List<VillageFolkEntity> folk = grownFolk(v.id());
        helper.assertTrue(folk.size() >= 4, "four grown folk: " + folk.size());
        for (int i = 0; i < 4; i++) {
            folk.get(i).getNavigation().stop();
            folk.get(i).teleportTo(x0 - 2.5 + i, Y, i < 3 ? Z - 22.5 : Z + 10.5);
        }
        SiegeEngineEntity byHand = SiegeApi.place(level, SiegeApi.Engine.MANGONEL, new Vec3(x0 + 0.5, Y, Z - 22.5), -90, v.id(), null);
        SiegeEngineEntity byHorse = SiegeApi.place(level, SiegeApi.Engine.MANGONEL, new Vec3(x0 + 0.5, Y, Z + 8.5), -90, v.id(), null);
        SiegeApi.crew(byHand, folk.subList(0, 3));
        SiegeApi.crew(byHorse, folk.subList(3, 4));
        AbstractHorse h = EntityType.HORSE.create(level);
        h.moveTo(x0 + 6.5, Y, Z + 13.5, 0, 0);
        h.setTamed(true);
        h.setOwnerUUID(v.id());
        level.addFreshEntity(h);
        SiegeApi.haul(byHand, new Vec3(x0 + 12.5, Y, Z - 22.5));
        SiegeApi.haul(byHorse, new Vec3(x0 + 30.5, Y, Z + 8.5));
        boolean[] hitched = { false };
        helper.onEachTick(() -> {
            if (byHorse.getLeashHolder() == h) hitched[0] = true;
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(!SiegeApi.hauling(byHand) && byHand.getX() > x0 + 10, "dragged by hand to its place: x " + (byHand.getX() - x0) + ": " + SiegeApi.status(byHand));
            helper.assertTrue(hitched[0], "the town's horse hitched: " + SiegeApi.status(byHorse));
            helper.assertTrue(!SiegeApi.hauling(byHorse) && byHorse.getX() > x0 + 26, "hauled by the horse to its place: x " + (byHorse.getX() - x0) + ": " + SiegeApi.status(byHorse));
            Kit.log("sf11 by hand: " + SiegeApi.status(byHand) + "; by horse: " + SiegeApi.status(byHorse));
        });
    }
}
