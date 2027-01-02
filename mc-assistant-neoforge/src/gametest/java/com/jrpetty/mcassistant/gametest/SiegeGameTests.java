package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.block.VillageFolkSpawnerBlock;
import com.jrpetty.mcassistant.entity.AssistantEntity;
import com.jrpetty.mcassistant.entity.Inventions;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.jrpetty.mcassistant.entity.Villages;
import com.jrpetty.mcassistant.entity.siege.SiegeAim;
import com.jrpetty.mcassistant.entity.siege.SiegeApi;
import com.jrpetty.mcassistant.entity.siege.SiegeConfig;
import com.jrpetty.mcassistant.entity.siege.SiegeDamage;
import com.jrpetty.mcassistant.entity.siege.SiegeEngineEntity;
import com.jrpetty.mcassistant.entity.siege.SiegeEngines;
import com.jrpetty.mcassistant.entity.siege.SiegeImpact;
import com.jrpetty.mcassistant.entity.siege.SiegeRegistry;
import com.jrpetty.mcassistant.entity.siege.SiegeShot;
import com.jrpetty.mcassistant.entity.siege.SiegeWorks;
import com.jrpetty.mcassistant.village.SiegeSpec.Part;
import com.jrpetty.mcassistant.entity.siege.WallMasons;
import com.jrpetty.mcassistant.entity.siege.WallSections;
import com.jrpetty.mcassistant.entity.SiegeTown;
import com.jrpetty.mcassistant.entity.WarDamage;
import com.jrpetty.mcassistant.entity.Wars;
import com.jrpetty.mcassistant.village.InventionTree.Invention;
import com.jrpetty.mcassistant.village.SiegeSpec.Ammo;
import com.jrpetty.mcassistant.village.SiegeSpec.Engine;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * [siege] The siege engines in a real world: a trebuchet's long shot comes down where its arc said; a stone wall cracks,
 * then gives after several shots; obsidian holds; a ram breaks a gate; a folk crew walks to its posts (never a jump),
 * winds, loads and fires at its ordered target; a player works an engine end to end through the aim screen's own asks;
 * a mixed crew of folk and a player; the server's switch off breaks nothing; the shot is tracked far; the recipes craft;
 * a town at war builds its siege train and brings an engine to the field.
 *
 * <p>Its own x band: 15,000,000 and up (every other test keeps under 14,700,000), each test 2,000 blocks apart, high up
 * on a stone platform of its own at y 200, in clear sky.
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class SiegeGameTests {

    private static final String EMPTY = "empty";
    private static final int X = 15_000_000, Z = 90_000, Y = 200;

    private static void start(ServerLevel level) {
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

    /** A stone platform at y {@link #Y} from x0-10 to x0+len along x, {@code half} either side in z; its chunks held. */
    private static void arena(ServerLevel level, int x0, int len, int half) {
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

    /** A wall of this block across the line at x, {@code w} wide and {@code h} high (centred on Z). */
    private static void wall(ServerLevel level, int x, int w, int h, BlockState st) {
        for (int dz = -w / 2; dz <= w / 2; dz++) {
            for (int y = Y; y < Y + h; y++) level.setBlock(new BlockPos(x, y, Z + dz), st, 3);
        }
    }

    /** A shot from 6 blocks before x, at the wall's middle, flying level and fast (it strikes the face square). */
    private static SiegeShot shotAt(ServerLevel level, int x, Ammo a, Engine k, UUID player) {
        return SiegeEngines.shootForTests(level, k, a, new Vec3(x - 6.0, Y + 1.5, Z + 0.5), new Vec3(2.0, 0.03, 0), null, player);
    }

    private static int impactsSince(int before) {
        return SiegeEngines.lastImpacts().size() - before;
    }

    private static ServerPlayer player(GameTestHelper helper, double x, double y, double z) {
        ServerPlayer p = helper.makeMockServerPlayerInLevel();
        p.teleportTo(x, y, z);
        return p;
    }

    private static Villages.Village town(ServerLevel level, int x, int z, int n) {
        Kit.hold(level, x, z, 48);
        Kit.prepare(level, x, z, 48);
        BlockPos heart = Kit.surface(level, x, z);
        VillageFolkSpawnerBlock.raiseParty(level, heart, 0.0F, n);
        return Villages.nearest(level, heart, Villages.VILLAGE_RANGE);
    }

    private static List<VillageFolkEntity> grownFolk(UUID v) {
        List<VillageFolkEntity> out = new ArrayList<>();
        for (AssistantEntity a : Villages.folkOf(v)) if (a instanceof VillageFolkEntity f && !f.isBaby()) out.add(f);
        return out;
    }

    /** Folk set down by a test somewhere: walked there from where they stand on the platform. */
    private static void setDown(VillageFolkEntity f, double x, double y, double z) {
        f.getNavigation().stop();
        f.teleportTo(x, y, z);
    }

    // ============================================================ sg01: the long shot lands where the arc said

    /**
     * A trebuchet aimed at a spot 130 blocks off: its settings solved (SiegeApi.aim), the arc predicted through the world
     * (SiegeAim.predict, what the aim screen draws), and the shot let go with no spread and no wind: it comes down within a
     * block and a half of the predicted point, over a hundred blocks from the engine.
     */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "sg01_trebuchet_lands_where_predicted")
    public static void sg01_trebuchet_lands_where_predicted(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level);
        int x0 = X;
        arena(level, x0, 175, 8);
        UUID owner = UUID.randomUUID();
        SiegeEngineEntity t = SiegeApi.place(level, SiegeApi.Engine.TREBUCHET, new Vec3(x0 + 0.5, Y, Z + 0.5), -90, null, owner);
        Vec3 target = new Vec3(x0 + 130.5, Y, Z + 0.5);
        boolean reach = SiegeApi.aim(t, target);
        SiegeEngines.steadyForTests(t);
        SiegeAim.Arc arc = SiegeApi.predict(t);
        helper.assertTrue(reach && arc.landing() != null, "in reach, and the arc lands: " + reach + ", " + arc.landing());
        Vec3 predicted = arc.landing();
        helper.assertTrue(predicted.distanceTo(target) < 3.0, "the solved settings aim at the target: " + predicted + " for " + target);
        SiegeEngines.readyForTests(t, Ammo.STONE);
        int before = SiegeEngines.lastImpacts().size();
        String no = SiegeEngines.fireForTests(t);
        helper.assertTrue(no == null, "fired: " + no);
        Kit.log(String.format("sg01 predicted %.1f, %.1f, %.1f (range %.1f, %d ticks); controls %.0f kg, %.2f m", predicted.x, predicted.y,
            predicted.z, arc.range(), arc.ticks(), t.controlA(), t.controlB()));
        helper.succeedWhen(() -> {
            helper.assertTrue(impactsSince(before) >= 1, "not down yet");
            SiegeImpact.Impact i = SiegeEngines.lastImpacts().get(SiegeEngines.lastImpacts().size() - 1);
            Vec3 hit = Vec3.atCenterOf(i.at());
            double off = Math.hypot(hit.x - predicted.x, hit.z - predicted.z);
            double range = Math.hypot(hit.x - t.getX(), hit.z - t.getZ());
            Kit.log(String.format("sg01 landed at %s: %.2f off the prediction, %.1f from the engine; %d broken, %d cracked", i.at(), off, range,
                i.broken(), i.cracked()));
            helper.assertTrue(off < 1.5, "landed " + off + " off the predicted point");
            helper.assertTrue(range > 100, "a long shot: " + range);
        });
    }

    // ============================================================ sg02: a stone wall cracks, then gives

    /**
     * Trebuchet stones into a stone-brick wall: the first cracks the block it strikes (cracked stone bricks) and breaks
     * nothing; it takes several (two to five) for the struck block to give.
     */
    @GameTest(template = EMPTY, timeoutTicks = 600, batch = "sg02_stone_wall_breaks_over_hits")
    public static void sg02_stone_wall_breaks_over_hits(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level);
        int x0 = X + 2000;
        arena(level, x0, 30, 6);
        int wx = x0 + 15;
        wall(level, wx, 5, 4, Blocks.STONE_BRICKS.defaultBlockState());
        BlockPos face = new BlockPos(wx, Y + 1, Z);
        UUID owner = UUID.randomUUID();
        int[] shots = { 0 };
        boolean[] crackedSeen = { false };
        int[] gaveAt = { -1 };
        int[] stands = new int[5];
        int[] before = { SiegeEngines.lastImpacts().size() };
        shotAt(level, wx, Ammo.STONE, Engine.TREBUCHET, owner);
        shots[0] = 1;
        helper.onEachTick(() -> {
            if (gaveAt[0] > 0 || impactsSince(before[0]) < 1) return;
            before[0] = SiegeEngines.lastImpacts().size();
            BlockState st = level.getBlockState(face);
            if (st.is(Blocks.CRACKED_STONE_BRICKS)) crackedSeen[0] = true;
            Kit.log("sg02 after shot " + shots[0] + ": " + st.getBlock() + ", taken " + SiegeDamage.taken(level, face));
            if (st.isAir()) {
                gaveAt[0] = shots[0];
                // [fix78] As it stands the moment the stone gave, before what fell comes to rest against it (or on it).
                for (int dz = -2; dz <= 2; dz++) {
                    for (int h = 0; h < 4; h++) {
                        BlockState at = level.getBlockState(new BlockPos(wx, Y + h, Z + dz));
                        if (at.is(Blocks.STONE_BRICKS) || at.is(Blocks.CRACKED_STONE_BRICKS)) stands[dz + 2]++;
                    }
                }
                Kit.log("sg02 the wall after shot " + shots[0] + ": " + java.util.Arrays.toString(stands) + " of 4 stones standing in each column, worn "
                    + WallSections.wearAt(level, new BlockPos(wx, Y, Z + 2), new Vec3(-1, 0, 0)) + "%, breaches " + WallSections.lastBreaches().size());
                return;
            }
            if (shots[0] < 8) {
                shotAt(level, wx, Ammo.STONE, Engine.TREBUCHET, owner);
                shots[0]++;
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(gaveAt[0] > 0 || shots[0] >= 8 && impactsSince(before[0]) >= 1, "still shooting: " + shots[0]);
            helper.assertTrue(crackedSeen[0], "the stone cracked before it gave");
            helper.assertTrue(gaveAt[0] >= 2 && gaveAt[0] <= 5, "the wall's stone gave at shot " + gaveAt[0]);
            // [siege] The hole is as wide as the stone's own blow (a block each side of where it struck). The stretch it struck
            // (three along, WallSections: Z to Z + 2) wears as a whole, and past half worn a chip is knocked out of its face; the
            // wall past both has lost nothing, and nothing has given way as a whole.
            helper.assertTrue(WallSections.lastBreaches().isEmpty(), "the wall has not given way: " + WallSections.lastBreaches());
            helper.assertTrue(stands[0] == 4, "the wall beside the stretch struck still stands whole: " + stands[0] + " of 4");
            helper.assertTrue(stands[4] >= 3, "a chip out of the stretch struck, no more: " + stands[4] + " of 4");
        });
    }

    // ============================================================ sg03: obsidian holds

    /** Six cannonballs (the hardest shot) into an obsidian wall: not a block of it so much as cracked; the planks beside it go. */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "sg03_obsidian_holds")
    public static void sg03_obsidian_holds(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level);
        int x0 = X + 4000;
        arena(level, x0, 30, 6);
        int wx = x0 + 15;
        wall(level, wx, 5, 4, Blocks.OBSIDIAN.defaultBlockState());
        level.setBlock(new BlockPos(wx - 1, Y, Z + 1), Blocks.OAK_PLANKS.defaultBlockState(), 3);
        UUID owner = UUID.randomUUID();
        int before = SiegeEngines.lastImpacts().size();
        for (int i = 0; i < 6; i++) {
            helper.runAfterDelay(1 + i * 12L, () -> shotAt(level, wx, Ammo.CANNONBALL, Engine.CANNON, owner));
        }
        helper.succeedWhen(() -> {
            helper.assertTrue(impactsSince(before) >= 6, "shots down: " + impactsSince(before));
            int obsidian = 0;
            for (int dz = -2; dz <= 2; dz++) for (int y = Y; y < Y + 4; y++) if (level.getBlockState(new BlockPos(wx, y, Z + dz)).is(Blocks.OBSIDIAN)) obsidian++;
            helper.assertTrue(obsidian == 20, "every obsidian block held: " + obsidian + " of 20");
            helper.assertTrue(SiegeDamage.taken(level, new BlockPos(wx, Y + 1, Z)) == 0, "not even worn");
            helper.assertTrue(level.getBlockState(new BlockPos(wx - 1, Y, Z + 1)).isAir(), "the planks before it went at once");
        });
    }

    // ============================================================ sg04: a ram breaks a gate

    /**
     * A battering ram set on an oak door in a stone wall, four players lending a hand: pushed up to it (it rolls, it does
     * not jump) and swung, blow after blow, till the door gives; the wall round it stands.
     */
    @GameTest(template = EMPTY, timeoutTicks = 1200, batch = "sg04_ram_breaks_gate")
    public static void sg04_ram_breaks_gate(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level);
        int x0 = X + 6000;
        arena(level, x0, 30, 6);
        int wx = x0 + 12;
        wall(level, wx, 7, 4, Blocks.STONE_BRICKS.defaultBlockState());
        BlockPos door = new BlockPos(wx, Y, Z);
        BlockState d = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.WEST);
        level.setBlock(door, d.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER), 3);
        level.setBlock(door.above(), d.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), 3);
        List<ServerPlayer> crew = new ArrayList<>();
        for (int i = 0; i < 4; i++) crew.add(player(helper, x0 + 6.5, Y, Z + 2.5 + (i % 2) * -4));
        SiegeEngineEntity ram = SiegeApi.place(level, SiegeApi.Engine.RAM, new Vec3(x0 + 4.5, Y, Z + 0.5), -90, null, crew.get(0).getUUID());
        SiegeApi.ram(ram, door);
        double[] lastX = { ram.getX() }, maxStep = { 0 };
        helper.onEachTick(() -> {
            if (level.getGameTime() % 60 == 0) for (ServerPlayer p : crew) SiegeApi.help(ram, p);
            maxStep[0] = Math.max(maxStep[0], Math.abs(ram.getX() - lastX[0]));
            if (level.getGameTime() % 100 == 0) Kit.log(String.format("sg04 ram at %.2f (door at %d), %s, hands %d, blows %d, door %s taken %.1f: %s",
                ram.getX(), wx, ram.state(), ram.hands(), ram.blows(), level.getBlockState(door).getBlock(), SiegeDamage.taken(level, door), SiegeApi.status(ram)));
            lastX[0] = ram.getX();
        });
        for (ServerPlayer p : crew) SiegeApi.help(ram, p);
        helper.succeedWhen(() -> {
            helper.assertTrue(SiegeApi.gateDown(ram), "the gate still stands after " + ram.blows() + " blows (" + SiegeApi.status(ram) + ")");
            helper.assertTrue(level.getBlockState(door).isAir() && level.getBlockState(door.above()).isAir(), "the door is gone");
            helper.assertTrue(level.getBlockState(door.north(2)).is(Blocks.STONE_BRICKS) || level.getBlockState(door.north(2)).is(Blocks.CRACKED_STONE_BRICKS),
                "the wall beside it stands");
            helper.assertTrue(ram.blows() >= 4, "it took a good many blows: " + ram.blows());
            helper.assertTrue(maxStep[0] < 0.5, "it rolled up to the gate: the most it moved in a tick was " + maxStep[0]);
            Kit.log("sg04 the gate gave after " + ram.blows() + " blows; " + SiegeApi.status(ram));
        });
    }

    // ============================================================ sg05: a folk crew loads and fires on an order, walking

    /**
     * A town's folk set on a mangonel's crew (SiegeApi.crew), a target given and fire at will ordered: they walk to their
     * posts (never more than a step and a half in a tick: no jump), it is wound (with their hands), loaded out of its pile,
     * and fired; the shot comes down near the target.
     */
    @GameTest(template = EMPTY, timeoutTicks = 1600, batch = "sg05_folk_crew_fires_on_order")
    public static void sg05_folk_crew_fires_on_order(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level);
        int x0 = X + 8000;
        arena(level, x0, 80, 8);
        Villages.Village v = town(level, x0 - 300, Z, 6);
        helper.assertTrue(v != null, "a town");
        List<VillageFolkEntity> folk = grownFolk(v.id());
        helper.assertTrue(folk.size() >= 3, "three grown folk: " + folk.size());
        List<VillageFolkEntity> crew = folk.subList(0, 3);
        for (int i = 0; i < crew.size(); i++) setDown(crew.get(i), x0 - 6.5 + i, Y, Z + 5.5);
        SiegeEngineEntity m = SiegeApi.place(level, SiegeApi.Engine.MANGONEL, new Vec3(x0 + 0.5, Y, Z + 0.5), -90, v.id(), null);
        SiegeApi.stock(m, SiegeApi.Ammo.STONE, 3);
        int took = SiegeApi.crew(m, crew);
        Vec3 target = new Vec3(x0 + 50.5, Y, Z + 0.5);
        SiegeApi.target(m, target);
        SiegeApi.fireAtWill(m);
        int before = SiegeEngines.lastImpacts().size();
        Map<UUID, Vec3> last = new HashMap<>();
        double[] jump = { 0 };
        boolean[] wound = { false };
        int pile0 = SiegeApi.ammo(m, SiegeApi.Ammo.STONE);
        helper.onEachTick(() -> {
            for (VillageFolkEntity f : crew) {
                Vec3 was = last.put(f.getUUID(), f.position());
                if (was != null) jump[0] = Math.max(jump[0], was.distanceTo(f.position()));
            }
            if (m.wind() > 0.2F) wound[0] = true;
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(impactsSince(before) >= 1, "no shot down yet (" + m.state() + ", wind " + m.wind() + ", hands " + m.hands() + "): " + SiegeApi.status(m));
            SiegeImpact.Impact i = SiegeEngines.lastImpacts().get(SiegeEngines.lastImpacts().size() - 1);
            double off = Math.hypot(i.at().getX() + 0.5 - target.x, i.at().getZ() + 0.5 - target.z);
            Kit.log(String.format("sg05 crew of %d took; landed %.1f off the target; the biggest step %.2f; %s", took, off, jump[0], SiegeApi.status(m)));
            helper.assertTrue(took == 3, "three taken on: " + took);
            helper.assertTrue(wound[0], "it was wound by its crew");
            helper.assertTrue(SiegeApi.ammo(m, SiegeApi.Ammo.STONE) < pile0, "loaded out of its pile");
            helper.assertTrue(off < 8.0, "it came down near the ordered target: " + off + " off");
            helper.assertTrue(jump[0] < 1.5, "nobody jumped: the biggest step in a tick " + jump[0]);
            for (VillageFolkEntity f : crew) helper.assertTrue(SiegeApi.isCrew(f), f.getName().getString() + " still on the crew");
        });
    }

    // ============================================================ sg06: a player works an engine end to end

    /**
     * A player with siege stones in its pack works a mangonel through the aim screen's own asks (SiegeEngines.asked): aims
     * it at a spot, does its drill step by step (the skein twisted alone, slowly; latched; the cup loaded out of the pack),
     * and fires; the stone comes down near the spot.
     */
    @GameTest(template = EMPTY, timeoutTicks = 900, batch = "sg06_player_fires_end_to_end")
    public static void sg06_player_fires_end_to_end(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level);
        int x0 = X + 10000;
        arena(level, x0, 70, 6);
        ServerPlayer p = player(helper, x0 - 1.5, Y, Z + 2.5);
        p.getInventory().add(new ItemStack(SiegeRegistry.SIEGE_STONE.get(), 4));
        SiegeEngineEntity m = SiegeApi.place(level, SiegeApi.Engine.MANGONEL, new Vec3(x0 + 0.5, Y, Z + 0.5), -90, null, p.getUUID());
        // Aimed as the screen would: a bearing and two settings (here, the ones solved for 40 blocks off).
        double[] s = Engine.MANGONEL.solve(40, Engine.MANGONEL.muzzleUp, Ammo.STONE, 45, 8);
        helper.assertTrue(s != null, "40 blocks is in reach");
        ask(p, m, "aim", t -> {
            t.putFloat("yaw", -90);
            t.putDouble("a", s[0]);
            t.putDouble("b", s[1]);
        });
        // [loading] Its drill from the screen, a step at a time: the skein twisted (alone: slowly), latched, the cup loaded.
        ask(p, m, "wind", t -> { });
        helper.assertTrue(m.state() == SiegeEngineEntity.State.WINDING && m.step() == com.jrpetty.mcassistant.entity.siege.SiegeLoading.Step.TWIST,
            "its drill begun at the skein: " + m.state() + " " + m.step());
        int before = SiegeEngines.lastImpacts().size();
        boolean[] fired = { false };
        int[] packAtReady = { -1 };
        helper.onEachTick(() -> {
            if (level.getGameTime() % 20 == 0 && m.state() == SiegeEngineEntity.State.WINDING) ask(p, m, "wind", t -> { });
            if (!fired[0] && m.state() == SiegeEngineEntity.State.READY) {
                packAtReady[0] = m.loaded() == Ammo.STONE ? 1 : 0;
                SiegeEngines.steadyForTests(m);
                ask(p, m, "fire", t -> { });
                fired[0] = true;
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(impactsSince(before) >= 1, "not down yet: " + m.state() + " " + m.wind() + " " + SiegeApi.status(m));
            SiegeImpact.Impact i = SiegeEngines.lastImpacts().get(SiegeEngines.lastImpacts().size() - 1);
            double range = Math.hypot(i.at().getX() + 0.5 - m.getX(), i.at().getZ() + 0.5 - m.getZ());
            Kit.log(String.format("sg06 the player's stone came down %.1f blocks off (aimed at 40): %s", range, SiegeApi.status(m)));
            helper.assertTrue(Math.abs(range - 40) < 3.0, "came down near 40 blocks off: " + range);
            helper.assertTrue(m.shots() == 1, "one shot fired: " + m.shots());
            helper.assertTrue(packAtReady[0] == 1, "the cup loaded with a stone from the pack before it was fired");
        });
    }

    private interface Fill {
        void put(CompoundTag t);
    }

    private static void ask(ServerPlayer p, SiegeEngineEntity e, String op, Fill f) {
        CompoundTag t = new CompoundTag();
        t.putString("op", op);
        t.putInt("id", e.getId());
        f.put(t);
        SiegeEngines.asked(p, t);
    }

    // ============================================================ sg07: a mixed crew

    /** Two folk and a player on one ballista: all three count as hands, and together they wind it quicker than the folk alone. */
    @GameTest(template = EMPTY, timeoutTicks = 1200, batch = "sg07_mixed_crew")
    public static void sg07_mixed_crew(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level);
        int x0 = X + 12000;
        arena(level, x0, 90, 8);
        Villages.Village v = town(level, x0 - 300, Z, 5);
        helper.assertTrue(v != null, "a town");
        List<VillageFolkEntity> folk = grownFolk(v.id());
        helper.assertTrue(folk.size() >= 1, "a grown folk: " + folk.size());
        VillageFolkEntity f = folk.get(0);
        setDown(f, x0 - 3.5, Y, Z + 3.5);
        ServerPlayer p = player(helper, x0 - 1.5, Y, Z - 1.5);
        SiegeEngineEntity b = SiegeApi.place(level, SiegeApi.Engine.BALLISTA, new Vec3(x0 + 0.5, Y, Z + 0.5), -90, v.id(), null);
        SiegeApi.stock(b, SiegeApi.Ammo.BOLT, 2);
        SiegeApi.crew(b, List.of(f));
        SiegeApi.target(b, new Vec3(x0 + 70.5, Y, Z + 0.5));
        SiegeApi.fireAtWill(b);
        int before = SiegeEngines.lastImpacts().size();
        int[] mostHands = { 0 };
        helper.onEachTick(() -> {
            if (level.getGameTime() % 60 == 0) SiegeApi.help(b, p);
            mostHands[0] = Math.max(mostHands[0], b.hands());
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(impactsSince(before) >= 1, "not fired yet: " + b.state() + " hands " + b.hands() + " " + SiegeApi.status(b));
            helper.assertTrue(mostHands[0] >= 2, "a folk and a player both at it: " + mostHands[0] + " hands at most");
            Kit.log("sg07 mixed crew: " + mostHands[0] + " hands; " + SiegeApi.status(b));
        });
    }

    // ============================================================ sg08: the switch off breaks nothing

    /** With siege damage switched off on the server, a stone into planks and stone bricks breaks and cracks nothing, and says why. */
    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "sg08_config_off_no_damage")
    public static void sg08_config_off_no_damage(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level);
        SiegeConfig.damageForTests = false;
        int x0 = X + 14000;
        arena(level, x0, 30, 6);
        int wx = x0 + 15;
        wall(level, wx, 3, 3, Blocks.STONE_BRICKS.defaultBlockState());
        level.setBlock(new BlockPos(wx - 1, Y, Z), Blocks.OAK_PLANKS.defaultBlockState(), 3);
        int before = SiegeEngines.lastImpacts().size();
        shotAt(level, wx, Ammo.STONE, Engine.TREBUCHET, UUID.randomUUID());
        helper.succeedWhen(() -> {
            helper.assertTrue(impactsSince(before) >= 1, "not down yet");
            SiegeImpact.Impact i = SiegeEngines.lastImpacts().get(SiegeEngines.lastImpacts().size() - 1);
            helper.assertTrue(i.refused() != null && i.refused().contains("switched off"), "refused, and why: " + i.refused());
            helper.assertTrue(i.broken() == 0 && i.cracked() == 0, "nothing broken or cracked: " + i.broken() + ", " + i.cracked());
            helper.assertTrue(level.getBlockState(new BlockPos(wx - 1, Y, Z)).is(Blocks.OAK_PLANKS), "the planks stand");
            helper.assertTrue(level.getBlockState(new BlockPos(wx, Y + 1, Z)).is(Blocks.STONE_BRICKS), "the bricks stand, uncracked");
            SiegeConfig.resetForTests();
        });
    }

    // ============================================================ sg09: the shot is tracked far

    /**
     * A shot in flight is tracked to clients out to 512 blocks (the server's view distance caps it), sent every tick, drawn
     * at any distance a player could see it from, and never culled for its box; the engine is tracked out to 256.
     */
    @GameTest(template = EMPTY, timeoutTicks = 100, batch = "sg09_shot_tracked_far")
    public static void sg09_shot_tracked_far(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level);
        var shotType = SiegeRegistry.SHOT.get();
        helper.assertTrue(shotType.clientTrackingRange() * 16 >= 256 && shotType.updateInterval() == 1,
            "the shot tracked " + shotType.clientTrackingRange() * 16 + " blocks, sent every " + shotType.updateInterval());
        helper.assertTrue(SiegeRegistry.ENGINE.get().clientTrackingRange() * 16 >= 192, "the engine tracked far");
        SiegeShot s = new SiegeShot(shotType, level);
        helper.assertTrue(s.shouldRenderAtSqrDistance(200 * 200) && s.shouldRenderAtSqrDistance(400 * 400) && s.noCulling,
            "drawn at 200 and 400 blocks, never culled");
        // Tracked by the server to a player beyond 128 blocks: the tracker's own range for it.
        int range = level.getServer().getScaledTrackingDistance(shotType.clientTrackingRange() * 16);
        helper.assertTrue(range > 128, "tracked past 128 blocks: " + range);
        helper.succeed();
    }

    // ============================================================ sg10: the recipes craft

    /**
     * Every engine made at a crafting table of its parts ([siegecraft]: each part of its own makings, SiegecraftGameTests sc01),
     * and every shot from its recipe, the count right.
     */
    @GameTest(template = EMPTY, timeoutTicks = 100, batch = "sg10_recipes_craft")
    public static void sg10_recipes_craft(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Item I = Items.IRON_INGOT, C = Items.COBBLESTONE, E = Items.AIR;
        Item F = SiegeRegistry.partItem(Part.TIMBER_FRAME), W = SiegeRegistry.partItem(Part.WAGON_WHEEL), X = SiegeRegistry.partItem(Part.AXLE),
            N = SiegeRegistry.partItem(Part.WINDLASS), A = SiegeRegistry.partItem(Part.THROWING_ARM);
        check(helper, level, List.of(SiegeRegistry.partItem(Part.SLING), A, SiegeRegistry.partItem(Part.COUNTERWEIGHT), F, X, F, W, N, W), 3,
            SiegeRegistry.TREBUCHET.get(), 1);
        check(helper, level, List.of(E, A, E, SiegeRegistry.partItem(Part.TORSION_SKEIN), F, N, W, E, W), 3, SiegeRegistry.MANGONEL.get(), 1);
        check(helper, level, List.of(E, SiegeRegistry.partItem(Part.BOW_LIMBS), E, E, F, E, W, N, W), 3, SiegeRegistry.BALLISTA.get(), 1);
        check(helper, level, List.of(E, SiegeRegistry.partItem(Part.GUN_BARREL), E, E, F, E, W, X, W), 3, SiegeRegistry.CANNON.get(), 1);
        check(helper, level, List.of(E, SiegeRegistry.partItem(Part.HIDE_ROOF), E, SiegeRegistry.partItem(Part.RAM_HEAD), F, E, W, E, W), 3,
            SiegeRegistry.BATTERING_RAM.get(), 1);
        check(helper, level, List.of(C, C, C, C), 2, SiegeRegistry.SIEGE_STONE.get(), 2);
        check(helper, level, List.of(E, E, Items.IRON_NUGGET, E, Items.STICK, E, Items.FEATHER, E, E), 3, SiegeRegistry.BALLISTA_BOLT.get(), 2);
        check(helper, level, List.of(E, I, E, I, Items.COAL, I, E, I, E), 3, SiegeRegistry.CANNONBALL.get(), 4);
        check(helper, level, List.of(Items.BRICK, Items.BRICK, Items.COAL, Items.STRING), 2, SiegeRegistry.FIRE_POT.get(), 1);
        helper.succeed();
    }

    private static void check(GameTestHelper helper, ServerLevel level, List<Item> grid, int w, Item want, int n) {
        List<ItemStack> stacks = new ArrayList<>();
        for (Item it : grid) stacks.add(it == Items.AIR ? ItemStack.EMPTY : new ItemStack(it));
        CraftingInput in = CraftingInput.of(w, grid.size() / w, stacks);
        var r = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, in, level);
        helper.assertTrue(r.isPresent(), "a recipe for " + want);
        ItemStack out = r.get().value().assemble(in, level.registryAccess());
        helper.assertTrue(out.is(want) && out.getCount() == n, "made " + out + ", wanted " + n + " " + want);
    }

    // ============================================================ sg11: a town builds its siege train, and brings it

    /**
     * A town at war that knows Siege Engines, its stores full: its carpenters build a ram first, then a trebuchet, out of the
     * stores' own logs, iron, rope and stone; then it brings the trebuchet to the field (SiegeApi.deploy): out of the stores,
     * assembled on the spot, a dozen stones carried up to its pile. Without the knowledge it can't bring a cannon, and says so.
     */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "sg11_siege_train")
    public static void sg11_siege_train(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level);
        int x0 = X + 16000;
        Villages.Village a = town(level, x0, Z, 6), b = town(level, x0 + 300, Z, 4);
        helper.assertTrue(a != null && b != null, "two towns");
        long day = level.getDayTime() / 24000L;
        com.jrpetty.mcassistant.entity.Wars.begin(a.id(), b.id(), day);
        Inventions.grant(level, a.id(), Invention.SIEGE_ENGINES);
        List<BlockPos> chests = Villages.storeChests(level, a.id());
        helper.assertTrue(!chests.isEmpty(), "the stores");
        Container c = (Container) level.getBlockEntity(chests.get(0));
        ItemStack[] goods = { new ItemStack(Items.OAK_LOG, 64), new ItemStack(Items.OAK_PLANKS, 64), new ItemStack(Items.IRON_INGOT, 32),
            new ItemStack(Items.STRING, 32), new ItemStack(Items.COBBLESTONE, 64), new ItemStack(Items.LEATHER, 8), new ItemStack(Items.COBBLESTONE, 64) };
        for (int i = 0; i < goods.length; i++) c.setItem(i, goods[i]);
        c.setChanged();
        // [siegecraft] Each engine its parts first, one at a visit, then put together of them.
        List<String> works = new ArrayList<>();
        for (int i = 0; i < 60 && works.stream().noneMatch(w -> w.contains("stone")); i++) works.add(SiegeWorks.makeOne(level, a.id()));
        Kit.log("sg11 " + works);
        List<String> built = works.stream().filter(w -> w.startsWith("built")).toList();
        helper.assertTrue(works.stream().anyMatch(w -> w.contains("stone")), "then the other engines it wants, and stones for them: " + works);
        helper.assertTrue(built.size() >= 2 && built.get(0).contains("battering ram") && built.get(1).contains("trebuchet"), "a ram, then a trebuchet: " + built);
        helper.assertTrue(works.get(0).contains("for a battering ram") && works.indexOf(built.get(0)) == 4, "the ram's four parts made first: " + works);
        BlockPos field = Kit.surface(level, x0 + 60, Z + 20);
        SiegeEngineEntity t = SiegeApi.deploy(level, a.id(), SiegeApi.Engine.TREBUCHET, field, -90, "test-battle");
        helper.assertTrue(t != null, "brought to the field: " + SiegeApi.why());
        helper.assertTrue(t.state() == SiegeEngineEntity.State.BUILDING, "assembled on the spot: " + t.state());
        helper.assertTrue(SiegeApi.ammo(t) >= 1, "stones carried up from the stores (dressed by its masons): " + SiegeApi.ammo(t));
        SiegeEngineEntity cannon = SiegeApi.deploy(level, a.id(), SiegeApi.Engine.CANNON, field.east(6), -90, "test-battle");
        helper.assertTrue(cannon == null && SiegeApi.why().contains("Black Powder"), "no cannon without Black Powder: " + SiegeApi.why());
        helper.succeed();
    }

    // ============================================================ sg12: a wall wears down, then a stretch of it gives way

    /** Where each shot in turn strikes a stretch (along, up), as an engine's spread scatters them over it. */
    private static final double[][] SCATTER = { { 1.5, 2.5 }, { 0.5, 3.5 }, { 2.5, 1.5 }, { 1.5, 4.5 }, { 0.6, 1.5 }, { 2.4, 3.5 }, { 1.5, 1.2 }, { 0.6, 4.4 }, { 2.4, 4.4 }, { 1.5, 3.2 } };

    /** The most the stretch of wall at x (along z from z0 to z0+2, either face) has taken, struck from {@code from}. */
    private static float stretchTaken(ServerLevel level, int x, int y0, int z0, Vec3 from) {
        float best = -1;
        for (int dx = 0; dx < 2; dx++) for (int dz = 0; dz < 3; dz++) for (int y = y0; y < y0 + 6; y++) {
            best = Math.max(best, WallSections.takenAt(level, new BlockPos(x + dx, y, z0 + dz), from));
        }
        return best;
    }

    /** A thick wall two blocks deep and six high, along z at x, nine wide (centred on Z), of this block. */
    private static void thickWall(ServerLevel level, int x, int y0, int z0, int h, BlockState st) {
        for (int dz = -4; dz <= 4; dz++) for (int dx = 0; dx < 2; dx++) for (int y = y0; y < y0 + h; y++) {
            level.setBlock(new BlockPos(x + dx, y, z0 + dz), st, 3);
        }
    }

    /**
     * Trebuchet stones, one after another, into the same stretch of a stone brick wall: the stretch wears (what it has taken
     * climbs with every shot), cracks spread over stones the shots never touched (cracked stone bricks off the line of
     * fire), and at last it gives way as a whole: a breach five wide through the whole of its thickness and height, its bottom
     * course left as rubble to climb, the rubble of its courses out on the ground before it, the wall either side standing.
     */
    @GameTest(template = EMPTY, timeoutTicks = 900, batch = "sg12_wall_wears_to_a_breach")
    public static void sg12_wall_wears_to_a_breach(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level);
        int x0 = X + 18000;
        arena(level, x0, 40, 10);
        int wx = x0 + 20;
        thickWall(level, wx, Y, Z, 6, Blocks.STONE_BRICKS.defaultBlockState());
        UUID owner = UUID.randomUUID();
        Vec3 from = new Vec3(-1, 0, 0);
        BlockPos face = new BlockPos(wx, Y + 2, Z + 1);
        List<Float> worn = new ArrayList<>();
        boolean[] crackedOffLine = { false };
        int[] shots = { 0 }, before = { SiegeEngines.lastImpacts().size() }, breachAt = { -1 };
        Runnable shoot = () -> {
            double[] o = SCATTER[shots[0] % SCATTER.length];
            SiegeEngines.shootForTests(level, Engine.TREBUCHET, Ammo.STONE, new Vec3(wx - 6.0, Y + o[1], Z + o[0]), new Vec3(2.0, 0.0, 0), null, owner);
            shots[0]++;
        };
        shoot.run();
        helper.onEachTick(() -> {
            if (breachAt[0] > 0 || impactsSince(before[0]) < 1) return;
            before[0] = SiegeEngines.lastImpacts().size();
            float t = stretchTaken(level, wx, Y, Z, from);
            worn.add(t);
            for (int dz = -1; dz <= 3; dz++) for (int y = Y; y < Y + 6; y++) {
                if (Math.abs(y - (Y + 2)) >= 2 && level.getBlockState(new BlockPos(wx, y, Z + dz)).is(Blocks.CRACKED_STONE_BRICKS)) crackedOffLine[0] = true;
            }
            Kit.log("sg12 after shot " + shots[0] + ": the stretch has taken " + t + "; breaches " + WallSections.lastBreaches().size());
            if (!WallSections.lastBreaches().isEmpty()) {
                breachAt[0] = shots[0];
                return;
            }
            if (shots[0] < 10) shoot.run();
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(breachAt[0] > 0, "no breach yet after " + shots[0] + " shots: worn " + worn);
            helper.assertTrue(helper.getTick() > 0 && level.getEntitiesOfClass(net.minecraft.world.entity.item.FallingBlockEntity.class,
                new net.minecraft.world.phys.AABB(wx - 20, Y - 2, Z - 12, wx + 12, Y + 12, Z + 12)).isEmpty(), "the rubble still falling");
            WallSections.Breach b = WallSections.lastBreaches().get(0);
            int open = 0, clear = 0;
            for (int dz = -1; dz <= 3; dz++) {
                // [breach435] A block of rubble come to rest on the bottom course is climbed over; where one more has landed on that one the way
                // is over the rubble beside it, and the wall over it is down all the same (where the rubble lands is chance: 1 run in 20 or so).
                boolean through = true, down = true;
                for (int dx = 0; dx < 2; dx++) for (int y = Y + 2; y < Y + 6; y++) if (!level.getBlockState(new BlockPos(wx + dx, y, Z + dz)).isAir()) {
                    through = false;
                    if (y > Y + 2) down = false;
                }
                if (down) open++;
                if (through) clear++;
            }
            int rubble = 0;
            for (int dx = 1; dx <= 9; dx++) for (int dz = -4; dz <= 6; dz++) for (int y = Y; y <= Y + 2; y++) {
                if (!level.getBlockState(new BlockPos(wx - dx, y, Z + dz)).isAir()) rubble++;
            }
            BlockState floor = level.getBlockState(new BlockPos(wx, Y, Z + 1));
            Kit.log(String.format("sg12 the breach at shot %d (%s side, %d wide, centre %s); open columns %d; rubble before it %d; floor %s; worn %s; foot %s top %s",
                breachAt[0], b.side(), b.width(), b.centre().toShortString(), open, rubble, floor.getBlock(), worn, b.foot(), b.top()));
            helper.assertTrue(breachAt[0] >= 3 && breachAt[0] <= 8, "it wore down over several shots, not at once: breach at shot " + breachAt[0]);
            for (int i = 1; i < worn.size(); i++) helper.assertTrue(worn.get(i) >= worn.get(i - 1) || worn.get(i) < 0 && i == worn.size() - 1, "wear only climbs: " + worn);
            helper.assertTrue(crackedOffLine[0], "cracks spread over the stretch before it gave");
            helper.assertTrue(open >= 3 && clear >= 2, "a breach a few blocks wide, through the whole wall: " + open + " columns down, " + clear + " clear");
            helper.assertTrue(!floor.is(Blocks.STONE_BRICKS), "its bottom course broken (rubble to climb, or knocked out): " + floor);
            helper.assertTrue(rubble >= 6, "its courses toppled out onto the ground before it: " + rubble);
            helper.assertTrue(level.getBlockState(new BlockPos(wx, Y + 3, Z - 4)).is(Blocks.STONE_BRICKS) || level.getBlockState(new BlockPos(wx, Y + 3, Z - 4)).is(Blocks.CRACKED_STONE_BRICKS),
                "the wall beyond the breach stands");
            helper.assertTrue(b.foot().getX() < wx && b.top().getX() > wx + 1, "the way in goes from outside to inside: " + b.foot() + " -> " + b.top());
        });
    }

    // ============================================================ sg13: the wear is kept with the world

    /**
     * Two cannonballs into a wall: what the stretch has taken is written out and read back in as a restart would
     * (WallSections' saved data), the same after; the shots after that carry on from it (no fresh start), and the breach
     * comes when all of them together, before the save and after, reach the stretch's strength.
     */
    @GameTest(template = EMPTY, timeoutTicks = 900, batch = "sg13_wall_wear_survives_a_save")
    public static void sg13_wall_wear_survives_a_save(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level);
        int x0 = X + 20000;
        arena(level, x0, 40, 10);
        int wx = x0 + 20;
        thickWall(level, wx, Y, Z, 6, Blocks.STONE_BRICKS.defaultBlockState());
        UUID owner = UUID.randomUUID();
        Vec3 from = new Vec3(-1, 0, 0);
        int[] shots = { 0 }, before = { SiegeEngines.lastImpacts().size() }, breachAt = { -1 };
        float[] saved = { -1, -1 };
        List<Float> worn = new ArrayList<>();
        Runnable shoot = () -> {
            double[] o = SCATTER[shots[0] % SCATTER.length];
            SiegeEngines.shootForTests(level, Engine.CANNON, Ammo.CANNONBALL, new Vec3(wx - 6.0, Y + o[1], Z + o[0]), new Vec3(2.5, 0.0, 0), null, owner);
            shots[0]++;
        };
        shoot.run();
        helper.onEachTick(() -> {
            if (breachAt[0] > 0 || impactsSince(before[0]) < 1) return;
            before[0] = SiegeEngines.lastImpacts().size();
            if (!WallSections.lastBreaches().isEmpty()) {
                breachAt[0] = shots[0];
                return;
            }
            worn.add(stretchTaken(level, wx, Y, Z, from));
            if (shots[0] == 2 && saved[0] < 0) {
                saved[0] = stretchTaken(level, wx, Y, Z, from);
                WallSections.reloadForTests(level);
                saved[1] = stretchTaken(level, wx, Y, Z, from);
                Kit.log("sg13 before the save " + saved[0] + ", read back " + saved[1]);
            }
            if (shots[0] < 10) shoot.run();
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(saved[0] > 0, "worn before the save: " + saved[0]);
            helper.assertTrue(Math.abs(saved[0] - saved[1]) < 0.01, "the same read back: " + saved[0] + " -> " + saved[1]);
            helper.assertTrue(breachAt[0] > 0, "no breach after " + shots[0] + " shots: " + worn);
            double per = saved[0] / 2.0;
            Kit.log("sg13 breach at shot " + breachAt[0] + " (about " + per + " a shot); worn after each shot " + worn);
            helper.assertTrue(worn.size() >= 3 && worn.get(2) >= saved[0], "the shots after the save carried on from it: " + worn);
            float last = worn.get(worn.size() - 1);
            helper.assertTrue(last + per * 1.5 >= SiegeConfig.sectionStrength(), "it gave once all the shots together reached its strength: " + worn);
            helper.assertTrue(breachAt[0] > 2, "not before the save");
        });
    }

    // ============================================================ sg14: a small army's ram is manned first

    /**
     * A town with a ram, a trebuchet, a mangonel and two ballistas in its stores brings its siege train with only five
     * hands: the ram is brought and manned first (three: they swing it as fast as four), the trebuchet gets the other two,
     * and the rest stay at home rather than stand in the field with nobody at them. With three hands, all three go to the
     * ram and no thrower is brought.
     */
    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "sg14_small_army_mans_the_ram")
    public static void sg14_small_army_mans_the_ram(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level);
        int x0 = X + 22000;
        Villages.Village a = town(level, x0, Z, 10);
        helper.assertTrue(a != null, "a town");
        Inventions.grant(level, a.id(), Invention.SIEGE_ENGINES);
        List<BlockPos> chests = Villages.storeChests(level, a.id());
        helper.assertTrue(!chests.isEmpty(), "the stores");
        Container c = (Container) level.getBlockEntity(chests.get(0));
        Item ram = SiegeRegistry.engineItem(Engine.RAM), treb = SiegeRegistry.engineItem(Engine.TREBUCHET),
            mang = SiegeRegistry.engineItem(Engine.MANGONEL), ball = SiegeRegistry.engineItem(Engine.BALLISTA);
        ItemStack[] goods = { new ItemStack(ram), new ItemStack(ram), new ItemStack(treb), new ItemStack(mang), new ItemStack(ball), new ItemStack(ball),
            new ItemStack(treb), new ItemStack(mang), new ItemStack(Items.COBBLESTONE, 64) };
        for (int i = 0; i < goods.length; i++) c.setItem(i, goods[i]);
        c.setChanged();
        List<VillageFolkEntity> folk = grownFolk(a.id());
        helper.assertTrue(folk.size() >= 8, "eight grown folk: " + folk.size());
        BlockPos gate = Kit.surface(level, x0 + 70, Z);
        List<SiegeEngineEntity> five = SiegeApi.siegeTrain(level, a.id(), gate, Direction.WEST, new ArrayList<>(folk.subList(0, 5)), "sg14-five");
        StringBuilder sb = new StringBuilder();
        SiegeEngineEntity theRam = null;
        int hands = 0;
        for (SiegeEngineEntity e : five) {
            sb.append(e.kind().title).append(':').append(SiegeApi.crewOf(e).size()).append(' ');
            hands += SiegeApi.crewOf(e).size();
            if (e.kind() == Engine.RAM) theRam = e;
            helper.assertTrue(SiegeApi.crewOf(e).size() >= 2, e.kind().title + " brought with " + SiegeApi.crewOf(e).size() + " hands: " + sb);
        }
        Kit.log("sg14 five hands: " + sb);
        helper.assertTrue(theRam != null, "the ram brought: " + sb);
        helper.assertTrue(SiegeApi.crewOf(theRam).size() >= 3, "the ram manned first: " + sb);
        helper.assertTrue(five.size() == 2, "the ram and one thrower, no more: " + sb);
        helper.assertTrue(hands == 5, "every hand on an engine: " + hands);
        helper.assertTrue(SiegeApi.why().isEmpty() || theRam != null, SiegeApi.why());
        List<SiegeEngineEntity> three = SiegeApi.siegeTrain(level, a.id(), gate.south(30), Direction.WEST, new ArrayList<>(folk.subList(5, 8)), "sg14-three");
        StringBuilder sb3 = new StringBuilder();
        for (SiegeEngineEntity e : three) sb3.append(e.kind().title).append(':').append(SiegeApi.crewOf(e).size()).append(' ');
        Kit.log("sg14 three hands: " + sb3 + " (" + SiegeApi.why() + ")");
        helper.assertTrue(three.size() == 1 && three.get(0).kind() == Engine.RAM && SiegeApi.crewOf(three.get(0)).size() == 3,
            "three hands: all on the ram, no thrower left unmanned: " + sb3);
        helper.succeed();
    }

    // ============================================================ sg15: the mason rebuilds the breach, walking

    /**
     * A town at war has a stretch of its wall shot through by the enemy's cannon: a breach, every block of it written down
     * (WarDamage). The war over and the shots stopped, a hand of the town's is called to the wall (WallMasons, TownJobs):
     * it walks there (never more than a step and a half in a tick: no jump) and sets the wall back out of the stores, a
     * block at a time and the bottom course first: the breach's floor is dressed stone again before anything higher is.
     */
    @GameTest(template = EMPTY, timeoutTicks = 2400, batch = "sg15_mason_rebuilds_walking")
    public static void sg15_mason_rebuilds_walking(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level);
        int x0 = X + 24000;
        Villages.Village a = town(level, x0, Z, 6), b = town(level, x0 + 300, Z, 4);
        helper.assertTrue(a != null && b != null, "two towns");
        long day = level.getDayTime() / 24000L;
        Wars.begin(a.id(), b.id(), day);
        level.setWeatherParameters(6000, 0, false, false);
        com.jrpetty.mcassistant.entity.TownJobs.instantForTests(false);       // the wall rebuilt by a hand who walks there, as in a game
        BlockPos heart = a.centre();
        int wx = heart.getX() + 12, wz = heart.getZ() + 9;
        int g = Kit.surface(level, wx, wz).getY();
        for (int x = wx - 6; x <= wx + 12; x++) for (int z = wz - 7; z <= wz + 7; z++) {
            level.setBlock(new BlockPos(x, g - 1, z), Blocks.STONE.defaultBlockState(), 2);
            for (int y = g; y < g + 9; y++) level.setBlock(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState(), 2);
        }
        thickWall(level, wx, g, wz, 6, Blocks.STONE_BRICKS.defaultBlockState());
        helper.assertTrue(a.id().equals(SiegeTown.ownerAt(level, new BlockPos(wx, g + 2, wz))), "the wall is the town's: " + SiegeTown.ownerAt(level, new BlockPos(wx, g + 2, wz)));
        int[] shots = { 0 }, before = { SiegeEngines.lastImpacts().size() };
        long[] peaceAt = { -1 };
        int z0 = Math.floorDiv(wz, 3) * 3;                              // the stretch's first block along
        Runnable shoot = () -> {
            double[] o = SCATTER[shots[0] % SCATTER.length];
            SiegeEngines.shootForTests(level, Engine.CANNON, Ammo.CANNONBALL, new Vec3(wx + 8.0, g + o[1], z0 + o[0]), new Vec3(-2.5, 0.0, 0), b.id(), null);
            shots[0]++;
        };
        shoot.run();
        Map<UUID, Vec3> last = new HashMap<>();
        double[] jump = { 0 }, walked = { 0 };
        int[] floorBack = { -1 }, highBack = { -1 };
        UUID[] mason = { null };
        List<BlockPos> floorHit = new ArrayList<>(), highHit = new ArrayList<>();
        helper.onEachTick(() -> {
            if (peaceAt[0] < 0) {
                if (impactsSince(before[0]) < 1) return;
                before[0] = SiegeEngines.lastImpacts().size();
                if (WallSections.lastBreaches().isEmpty()) {
                    if (shots[0] < 9) shoot.run();
                    return;
                }
                // The breach made: the war over, the stores stocked; the rubble left to settle a moment.
                peaceAt[0] = level.getGameTime();
                Wars.end(a.id(), b.id());
                Kit.log("sg15 breach at shot " + shots[0] + "; " + WarDamage.waiting(a.id()) + " blocks written down");
                Container c = (Container) level.getBlockEntity(Villages.storeChests(level, a.id()).get(0));
                c.setItem(0, new ItemStack(Items.STONE_BRICKS, 64));
                c.setItem(1, new ItemStack(Items.STONE_BRICKS, 64));
                c.setItem(2, new ItemStack(Items.COBBLESTONE, 64));
                c.setChanged();
                WallMasons.quietForTests = 0L;
                // What the war knocked out of the wall: its bottom course, and its courses three and more up.
                for (int dz = -4; dz <= 4; dz++) for (int dx = 0; dx < 2; dx++) for (int y = g; y < g + 6; y++) {
                    BlockPos p = new BlockPos(wx + dx, y, wz + dz);
                    if (level.getBlockState(p).is(Blocks.STONE_BRICKS)) continue;
                    if (y == g) floorHit.add(p);
                    else if (y >= g + 3) highHit.add(p);
                }
                Kit.log("sg15 knocked out: " + floorHit.size() + " of the bottom course, " + highHit.size() + " higher");
                return;
            }
            VillageFolkEntity m = WallMasons.mason(level, a.id());
            if (m != null) {
                if (mason[0] == null) mason[0] = m.getUUID();
                Vec3 was = last.put(m.getUUID(), m.position());
                if (was != null) {
                    double step = was.distanceTo(m.position());
                    jump[0] = Math.max(jump[0], step);
                    walked[0] += step;
                }
            }
            // [work97] Bricks shaken down into the gap before the mason set any are none of its work.
            if (WallMasons.set(a.id()) == 0) highHit.removeIf(p -> level.getBlockState(p).is(Blocks.STONE_BRICKS));
            int floor = 0, high = 0;
            for (BlockPos p : floorHit) if (level.getBlockState(p).is(Blocks.STONE_BRICKS)) floor++;
            for (BlockPos p : highHit) if (level.getBlockState(p).is(Blocks.STONE_BRICKS)) high++;
            if (floorBack[0] < 0 && !floorHit.isEmpty() && floor == floorHit.size()) floorBack[0] = WallMasons.set(a.id());
            if (highBack[0] < 0 && high >= 1) highBack[0] = WallMasons.set(a.id());
            if (helper.getTick() % 200 == 0) Kit.log("sg15 @" + helper.getTick() + " mason " + (m == null ? "none" : m.getName().getString() + " at " + m.blockPosition())
                + ", set " + WallMasons.set(a.id()) + ", waiting " + WarDamage.waiting(a.id()) + ", floor " + floor + ", high " + high + "; " + WallMasons.status(a.id()) + "; enemies " + Wars.enemies(a.id()).size());
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(peaceAt[0] > 0, "no breach yet after " + shots[0] + " shots");
            helper.assertTrue(WallMasons.set(a.id()) >= 12, "the mason has set " + WallMasons.set(a.id()) + " of " + WarDamage.waiting(a.id()));
            Kit.log(String.format("sg15 mason walked %.1f blocks, biggest step %.2f; floor back after %d set, high course after %d", walked[0], jump[0], floorBack[0], highBack[0]));
            List<String> news = new ArrayList<>();
            for (var n : com.jrpetty.mcassistant.entity.WarCommand.news(a.id())) news.add(n.text());
            helper.assertTrue(news.stream().anyMatch(t -> t.contains("wall is breaking (")), "the war heard the wall breaking: " + news);
            helper.assertTrue(news.stream().anyMatch(t -> t.contains("a breach in the")), "the war heard of the breach: " + news);
            helper.assertTrue(mason[0] != null, "a hand came to the wall");
            helper.assertTrue(jump[0] < 1.5, "the mason walked (biggest step in a tick " + jump[0] + ")");
            helper.assertTrue(walked[0] > 2.0, "the mason walked to the wall: " + walked[0]);
            helper.assertTrue(!floorHit.isEmpty() && floorBack[0] >= 0, "the breach's bottom course rebuilt (" + floorHit.size() + " knocked out)");
            helper.assertTrue(highBack[0] < 0 || highBack[0] > floorBack[0], "course by course: the floor (" + floorBack[0] + ") before the courses above (" + highBack[0] + ")");
        });
    }

    // ============================================================ sg16: a gate worn down by the engines' shots

    /**
     * Cannonballs into an oak door in a stone wall, no ram: the gate's stretch wears like any wall's and the gate gives at
     * last, heard as a breach at the gate (what the battle takes as its way in), the door gone and the wall beside it
     * standing. (The stretch's strength is set low here to keep the test short.)
     */
    @GameTest(template = EMPTY, timeoutTicks = 900, batch = "sg16_gate_shot_down")
    public static void sg16_gate_shot_down(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level);
        SiegeConfig.sectionStrengthForTests = 30.0;
        int x0 = X + 26000;
        arena(level, x0, 30, 6);
        int wx = x0 + 15;
        wall(level, wx, 7, 4, Blocks.STONE_BRICKS.defaultBlockState());
        BlockPos door = new BlockPos(wx, Y, Z);
        BlockState d = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.WEST);
        level.setBlock(door, d.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER), 3);
        level.setBlock(door.above(), d.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), 3);
        UUID owner = UUID.randomUUID();
        int[] shots = { 0 }, before = { SiegeEngines.lastImpacts().size() };
        Runnable shoot = () -> {
            SiegeEngines.shootForTests(level, Engine.CANNON, Ammo.CANNONBALL, new Vec3(wx - 6.0, Y + 0.6 + (shots[0] % 2) * 0.8, Z + 0.5), new Vec3(2.5, 0.0, 0), null, owner);
            shots[0]++;
        };
        shoot.run();
        helper.onEachTick(() -> {
            if (impactsSince(before[0]) < 1 || !WallSections.lastBreaches().isEmpty()) return;
            before[0] = SiegeEngines.lastImpacts().size();
            Kit.log("sg16 after shot " + shots[0] + ": door " + level.getBlockState(door).getBlock() + ", gate's stretch worn " + WallSections.wearAt(level, door, new Vec3(-1, 0, 0)) + "%");
            if (shots[0] < 12) shoot.run();
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(!WallSections.lastBreaches().isEmpty(), "the gate still stands after " + shots[0] + " shots");
            WallSections.Breach b = WallSections.lastBreaches().get(0);
            Kit.log("sg16 the gate gave at shot " + shots[0] + ": " + b);
            helper.assertTrue(b.gate(), "heard as the gate down: " + b);
            helper.assertTrue(level.getBlockState(door).isAir() && level.getBlockState(door.above()).isAir(), "the door is gone");
            helper.assertTrue(!level.getBlockState(door.north(3)).isAir(), "the wall beside it stands");
        });
    }

    // ============================================================ sg17: a neutral town's claim over a besieged wall

    /**
     * Town A lays siege to town B; a third town, C, at peace with both, has its plan reaching over B's wall (the wall is
     * nearer C's heart: C is the ground's first owner). A's cannon still wears the wall to a breach (B's wall: B's news),
     * and A's ram still breaks the gate in it. The breach is one line in each side's war news (the siege side's "a breach
     * in the ... wall!"; war-battle writes the way in down quietly), and war-battle has it as a way in.
     */
    @GameTest(template = EMPTY, timeoutTicks = 2000, batch = "sg17_neutral_claim_over_besieged_wall")
    public static void sg17_neutral_claim_over_besieged_wall(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level);
        int x0 = X + 28000;
        Villages.Village a = town(level, x0, Z, 4), b = town(level, x0 + 400, Z, 4), c = town(level, x0 + 615, Z, 4);
        helper.assertTrue(a != null && b != null && c != null && !b.id().equals(c.id()) && !a.id().equals(b.id()), "three towns: "
            + (a == null ? "-" : a.centre().toShortString()) + " " + (b == null ? "-" : b.centre().toShortString()) + " " + (c == null ? "-" : c.centre().toShortString()));
        long day = level.getDayTime() / 24000L;
        Wars.begin(a.id(), b.id(), day);
        com.jrpetty.mcassistant.entity.SiegeWorks.Siege siege = com.jrpetty.mcassistant.entity.SiegeWorks.begin(a.id(), b.id());
        // Both plans grown out far (five rings): C's reaches over the wall that stands on B's side of the way between them.
        com.jrpetty.mcassistant.entity.CityGrowth.setRings(b.id(), 5);
        com.jrpetty.mcassistant.entity.CityGrowth.setRings(c.id(), 5);
        BlockPos bc = b.centre(), cc = c.centre();
        int wx = (bc.getX() + cc.getX()) / 2 + 6, wz = bc.getZ();
        Kit.hold(level, wx, wz, 32);
        int g = Kit.surface(level, wx, wz).getY();
        for (int x = wx - 6; x <= wx + 16; x++) for (int z = wz - 9; z <= wz + 9; z++) {
            level.setBlock(new BlockPos(x, g - 1, z), Blocks.STONE.defaultBlockState(), 2);
            for (int y = g; y < g + 9; y++) level.setBlock(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState(), 2);
        }
        for (int dz = -7; dz <= 7; dz++) for (int dx = 0; dx < 2; dx++) for (int y = g; y < g + 6; y++) {
            level.setBlock(new BlockPos(wx + dx, y, wz + dz), Blocks.STONE_BRICKS.defaultBlockState(), 3);
        }
        // A gate in it further along: an oak door in the outer face, the way open behind it.
        BlockPos door = new BlockPos(wx + 1, g, wz + 5);
        BlockState d = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.EAST);
        level.setBlock(door, d.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER), 3);
        level.setBlock(door.above(), d.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), 3);
        level.setBlock(door.west(), Blocks.AIR.defaultBlockState(), 3);
        level.setBlock(door.west().above(), Blocks.AIR.defaultBlockState(), 3);
        List<UUID> owners = SiegeTown.ownersAt(level, new BlockPos(wx, g + 2, wz));
        Kit.log("sg17 the wall's owners " + owners.size() + ", first " + SiegeTown.name(SiegeTown.ownerAt(level, new BlockPos(wx, g + 2, wz))));
        helper.assertTrue(owners.contains(b.id()) && owners.contains(c.id()), "the wall is B's and C's ground both: " + owners.size());
        helper.assertTrue(c.id().equals(SiegeTown.ownerAt(level, new BlockPos(wx, g + 2, wz))), "C (at peace) is its first owner");
        // The cannon at the stretch away from the gate; the ram on the gate, four players at it.
        int z0 = Math.floorDiv(wz - 3, 3) * 3;
        int[] shots = { 0 }, before = { SiegeEngines.lastImpacts().size() };
        Runnable shoot = () -> {
            double[] o = SCATTER[shots[0] % SCATTER.length];
            SiegeEngines.shootForTests(level, Engine.CANNON, Ammo.CANNONBALL, new Vec3(wx + 9.0, g + o[1], z0 + o[0]), new Vec3(-2.5, 0.0, 0), a.id(), null);
            shots[0]++;
        };
        shoot.run();
        helper.onEachTick(() -> {
            if (!WallSections.lastBreaches().isEmpty() || impactsSince(before[0]) < 1) return;
            before[0] = SiegeEngines.lastImpacts().size();
            if (shots[0] < 10) shoot.run();
        });
        List<ServerPlayer> crew = new ArrayList<>();
        for (int i = 0; i < 4; i++) crew.add(player(helper, wx + 8.5, g, wz + 7.5 + (i % 2) * -5));
        SiegeEngineEntity ram = SiegeApi.place(level, SiegeApi.Engine.RAM, new Vec3(wx + 7.5, g, wz + 5.5), 90, a.id(), null);
        SiegeApi.ram(ram, door);
        for (ServerPlayer p : crew) SiegeApi.help(ram, p);
        helper.onEachTick(() -> { if (level.getGameTime() % 60 == 0) for (ServerPlayer p : crew) SiegeApi.help(ram, p); });
        helper.succeedWhen(() -> {
            helper.assertTrue(!WallSections.lastBreaches().isEmpty(), "no breach after " + shots[0] + " shots");
            helper.assertTrue(SiegeApi.gateDown(ram), "the ram has not broken the gate: " + SiegeApi.status(ram));
            WallSections.Breach br = WallSections.lastBreaches().get(0);
            List<String> bNews = new ArrayList<>(), aNews = new ArrayList<>();
            for (var n : com.jrpetty.mcassistant.entity.WarCommand.news(b.id())) if (n.text().contains("breach")) bNews.add(n.text());
            for (var n : com.jrpetty.mcassistant.entity.WarCommand.news(a.id())) if (n.text().contains("breach")) aNews.add(n.text());
            Kit.log("sg17 breach at shot " + shots[0] + " (" + br.side() + ", town " + SiegeTown.name(br.town()) + "); gate down after " + ram.blows()
                + " blows; B's news " + bNews + "; A's news " + aNews + "; war-battle's ways in " + siege.breaches().size());
            helper.assertTrue(!br.gate() && b.id().equals(br.town()), "the breach is in B's wall: " + SiegeTown.name(br.town()));
            helper.assertTrue(bNews.size() == 1, "one breach, one line in B's news: " + bNews);
            helper.assertTrue(aNews.size() == 1, "one breach, one line in A's news: " + aNews);
            helper.assertTrue(siege.breaches().size() == 1, "war-battle has the breach as a way in: " + siege.breaches().size());
        });
    }

    // ============================================================ [loading] sg18-sg22: the drills

    private static final com.jrpetty.mcassistant.entity.siege.SiegeLoading.Step[] CANNON_DRILL = {
        com.jrpetty.mcassistant.entity.siege.SiegeLoading.Step.SWAB, com.jrpetty.mcassistant.entity.siege.SiegeLoading.Step.CHARGE,
        com.jrpetty.mcassistant.entity.siege.SiegeLoading.Step.WAD, com.jrpetty.mcassistant.entity.siege.SiegeLoading.Step.BALL,
        com.jrpetty.mcassistant.entity.siege.SiegeLoading.Step.RAM_HOME, com.jrpetty.mcassistant.entity.siege.SiegeLoading.Step.RUN_OUT,
        com.jrpetty.mcassistant.entity.siege.SiegeLoading.Step.PRIME, com.jrpetty.mcassistant.entity.siege.SiegeLoading.Step.LAY };

    /**
     * Every engine's drill is in its order, and out of order is refused with what comes first: a ball into an unswabbed
     * cannon ("Swab the bore first"), a stone into a trebuchet whose arm is not down, a mangonel's cup before its skein,
     * a ballista's bolt before it is spanned; the swab at the breech is sent to the muzzle; none fires till its drill is done.
     */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "sg18_drill_order_enforced")
    public static void sg18_drill_order_enforced(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level);
        int x0 = X + 30000;
        arena(level, x0, 60, 10);
        ServerPlayer p = player(helper, x0 - 3.5, Y, Z + 3.5);
        var L = com.jrpetty.mcassistant.entity.siege.SiegeLoading.class;
        helper.assertTrue(java.util.Arrays.equals(com.jrpetty.mcassistant.entity.siege.SiegeLoading.cycle(Engine.CANNON), CANNON_DRILL), "the cannon's drill");
        Object[][] cases = {
            { SiegeApi.Engine.CANNON, new ItemStack(SiegeRegistry.CANNONBALL.get()), "Swab the bore first." },
            { SiegeApi.Engine.TREBUCHET, new ItemStack(SiegeRegistry.SIEGE_STONE.get()), "Wind the arm down first." },
            { SiegeApi.Engine.MANGONEL, new ItemStack(SiegeRegistry.SIEGE_STONE.get()), "Twist the skein first." },
            { SiegeApi.Engine.BALLISTA, new ItemStack(SiegeRegistry.BALLISTA_BOLT.get()), "Span the bow first." } };
        int i = 0;
        for (Object[] c : cases) {
            SiegeEngineEntity e = SiegeApi.place(level, (SiegeApi.Engine) c[0], new Vec3(x0 + 10.5 + i * 12, Y, Z + 0.5), -90, null, p.getUUID());
            String no = com.jrpetty.mcassistant.entity.siege.SiegeLoading.byHand(level, e, p, (ItemStack) c[1], null);
            Kit.log("sg18 " + e.kind().title + ": " + no + " (at " + e.step() + ")");
            helper.assertTrue(c[2].equals(no), e.kind().title + ": out of order told what comes first: " + no);
            String fire = SiegeEngines.fireForTests(e);
            helper.assertTrue(fire != null && fire.contains("loaded"), e.kind().title + " will not fire half-loaded: " + fire);
            i++;
        }
        SiegeEngineEntity cannon = SiegeApi.place(level, SiegeApi.Engine.CANNON, new Vec3(x0 + 10.5, Y, Z + 8.5), -90, null, p.getUUID());
        String breech = com.jrpetty.mcassistant.entity.siege.SiegeLoading.byHand(level, cannon, p, new ItemStack(Items.WATER_BUCKET), new Vec3(-1.0, 0.8, 0));
        helper.assertTrue("Swab the bore at the muzzle.".equals(breech), "the swab is done at the muzzle: " + breech);
        String muzzle = com.jrpetty.mcassistant.entity.siege.SiegeLoading.byHand(level, cannon, p, new ItemStack(Items.WATER_BUCKET), new Vec3(1.2, 0.8, 0));
        helper.assertTrue(muzzle == null, "at the muzzle it is begun: " + muzzle);
        helper.succeed();
    }

    /**
     * A town's folk crew of three on a cannon, its keg and pile stocked, a target given and fire at will: they walk to each
     * step's place (never a jump) and serve it through the whole drill, swab to lay, and it fires on its own.
     */
    @GameTest(template = EMPTY, timeoutTicks = 2400, batch = "sg19_crew_serves_the_cannon")
    public static void sg19_crew_serves_the_cannon(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level);
        int x0 = X + 32000;
        arena(level, x0, 100, 8);
        Villages.Village v = town(level, x0 - 300, Z, 6);
        helper.assertTrue(v != null, "a town");
        List<VillageFolkEntity> folk = grownFolk(v.id());
        helper.assertTrue(folk.size() >= 3, "three grown folk: " + folk.size());
        List<VillageFolkEntity> crew = folk.subList(0, 3);
        for (int i = 0; i < crew.size(); i++) setDown(crew.get(i), x0 - 4.5 + i, Y, Z + 4.5);
        SiegeEngineEntity c = SiegeApi.place(level, SiegeApi.Engine.CANNON, new Vec3(x0 + 0.5, Y, Z + 0.5), -90, v.id(), null);
        SiegeApi.stock(c, SiegeApi.Ammo.CANNONBALL, 3);
        com.jrpetty.mcassistant.entity.siege.SiegeLoading.powderForTests(c, 12);
        SiegeApi.crew(c, crew);
        SiegeApi.target(c, new Vec3(x0 + 80.5, Y, Z + 0.5));
        SiegeApi.fireAtWill(c);
        int before = SiegeEngines.lastImpacts().size();
        java.util.Set<String> seen = new java.util.LinkedHashSet<>();
        Map<UUID, Vec3> last = new HashMap<>();
        double[] jump = { 0 };
        helper.onEachTick(() -> {
            if (c.step() != null) seen.add(c.step().name());
            for (VillageFolkEntity f : crew) {
                Vec3 was = last.put(f.getUUID(), f.position());
                if (was != null) jump[0] = Math.max(jump[0], was.distanceTo(f.position()));
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(impactsSince(before) >= 1, "not fired yet (" + c.state() + " " + c.step() + " " + c.stepProgress() + ", hands " + c.hands() + "): " + SiegeApi.status(c));
            Kit.log("sg19 the crew served " + seen + "; biggest step " + String.format("%.2f", jump[0]) + "; " + SiegeApi.status(c));
            for (var st : CANNON_DRILL) {
                if (st == com.jrpetty.mcassistant.entity.siege.SiegeLoading.Step.RUN_OUT) continue;   // never fired: nothing to run out
                helper.assertTrue(seen.contains(st.name()), "the crew did " + st.label + ": " + seen);
            }
            helper.assertTrue(jump[0] < 1.5, "nobody jumped: " + jump[0]);
            helper.assertTrue(c.powder() < 12, "the charge out of its keg: " + c.powder());
        });
    }

    /** Two mangonels, one crewed by one folk and one by three: the three load theirs a good deal quicker (spare hands get the next step ready). */
    @GameTest(template = EMPTY, timeoutTicks = 1400, batch = "sg20_more_crew_is_faster")
    public static void sg20_more_crew_is_faster(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level);
        int x0 = X + 34000;
        arena(level, x0, 40, 16);
        Villages.Village v = town(level, x0 - 300, Z, 7);
        helper.assertTrue(v != null, "a town");
        List<VillageFolkEntity> folk = grownFolk(v.id());
        helper.assertTrue(folk.size() >= 4, "four grown folk: " + folk.size());
        SiegeEngineEntity one = SiegeApi.place(level, SiegeApi.Engine.MANGONEL, new Vec3(x0 + 0.5, Y, Z - 7.5), -90, v.id(), null);
        SiegeEngineEntity three = SiegeApi.place(level, SiegeApi.Engine.MANGONEL, new Vec3(x0 + 0.5, Y, Z + 7.5), -90, v.id(), null);
        for (SiegeEngineEntity m : List.of(one, three)) SiegeApi.stock(m, SiegeApi.Ammo.STONE, 3);
        setDown(folk.get(0), x0 - 1.5, Y, Z - 7.5);
        for (int i = 1; i < 4; i++) setDown(folk.get(i), x0 - 1.5, Y, Z + 6.5 + i * 0.7);
        SiegeApi.crew(one, List.of(folk.get(0)));
        SiegeApi.crew(three, folk.subList(1, 4));
        long t0 = level.getGameTime();
        long[] done = { -1, -1 };
        helper.onEachTick(() -> {
            if (done[0] < 0 && one.state() == SiegeEngineEntity.State.READY) done[0] = level.getGameTime() - t0;
            if (done[1] < 0 && three.state() == SiegeEngineEntity.State.READY) done[1] = level.getGameTime() - t0;
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(done[0] > 0 && done[1] > 0, "not both loaded: one " + one.step() + " " + one.stepProgress() + ", three " + three.step() + " " + three.stepProgress());
            Kit.log("sg20 loaded by one hand in " + done[0] + " ticks, by three in " + done[1]);
            helper.assertTrue(done[1] < done[0] * 0.7, "three hands much quicker than one: " + done[1] + " against " + done[0]);
        });
    }

    /** [blocked493] A mangonel whose first hand is walled in four blocks behind it: the other two load it all the same, the arm latched by one who can get there. */
    @GameTest(template = EMPTY, timeoutTicks = 1400, batch = "sg97_a_hand_shut_off")
    public static void sg97_a_hand_shut_off(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level);
        int x0 = X + 46000;
        arena(level, x0, 40, 16);
        Villages.Village v = town(level, x0 - 300, Z, 7);
        helper.assertTrue(v != null, "a town");
        List<VillageFolkEntity> folk = grownFolk(v.id());
        helper.assertTrue(folk.size() >= 3, "three grown folk: " + folk.size());
        SiegeEngineEntity m = SiegeApi.place(level, SiegeApi.Engine.MANGONEL, new Vec3(x0 + 0.5, Y, Z + 0.5), -90, v.id(), null);
        SiegeApi.stock(m, SiegeApi.Ammo.STONE, 3);
        BlockPos cell = new BlockPos(x0 - 5, Y, Z);
        for (Direction d : Direction.Plane.HORIZONTAL) for (int h = 0; h < 3; h++) level.setBlock(cell.relative(d).above(h), Blocks.OBSIDIAN.defaultBlockState(), 3);
        setDown(folk.get(0), x0 - 4.5, Y, Z + 0.5);
        setDown(folk.get(1), x0 - 1.5, Y, Z + 2.5);
        setDown(folk.get(2), x0 - 1.5, Y, Z - 1.5);
        SiegeApi.crew(m, folk.subList(0, 3));
        long t0 = level.getGameTime();
        helper.succeedWhen(() -> {
            if (helper.getTick() % 200 == 0) Kit.log("sg97 @" + helper.getTick() + " " + m.state() + " " + m.step() + " " + SiegeApi.status(m) + " first hand at " + folk.get(0).blockPosition().toShortString());
            helper.assertTrue(m.state() == SiegeEngineEntity.State.READY, "not loaded: " + m.step() + " " + m.stepProgress());
            Kit.log("sg97 loaded in " + (level.getGameTime() - t0) + " ticks with its first hand shut off at " + folk.get(0).blockPosition().toShortString());
        });
    }

    /**
     * A cannon served by stand-in hands to the ramming, then left (its hands gone): half-loaded, it stays where it was
     * (and says so). Written out and read back as a restart would, it is at the same step, as far through it, with its
     * charge in; given hands again it carries on from there to ready.
     */
    @GameTest(template = EMPTY, timeoutTicks = 1600, batch = "sg21_drill_kept_over_save")
    public static void sg21_drill_kept_over_save(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level);
        int x0 = X + 36000;
        arena(level, x0, 30, 6);
        SiegeEngineEntity c = SiegeApi.place(level, SiegeApi.Engine.CANNON, new Vec3(x0 + 0.5, Y, Z + 0.5), -90, null, null);
        SiegeApi.stock(c, SiegeApi.Ammo.CANNONBALL, 2);
        com.jrpetty.mcassistant.entity.siege.SiegeLoading.powderForTests(c, 6);
        com.jrpetty.mcassistant.entity.siege.SiegeLoading.handsForTests(c, 1, 2000);
        SiegeApi.wind(c);
        int[] phase = { 0 };
        float[] held = { -1 };
        long[] leftAt = { -1 };
        String[] saved = { "" };
        helper.onEachTick(() -> {
            if (phase[0] == 0 && c.step() == com.jrpetty.mcassistant.entity.siege.SiegeLoading.Step.RAM_HOME && c.stepProgress() > 0.3F) {
                com.jrpetty.mcassistant.entity.siege.SiegeLoading.handsForTests(c, 0, 0);
                held[0] = c.stepProgress();
                leftAt[0] = level.getGameTime();
                phase[0] = 1;
            } else if (phase[0] == 1 && level.getGameTime() - leftAt[0] > 60) {
                helper.assertTrue(Math.abs(c.stepProgress() - held[0]) < 0.001F && c.step() == com.jrpetty.mcassistant.entity.siege.SiegeLoading.Step.RAM_HOME,
                    "half-loaded, it stays where it was: " + c.step() + " " + c.stepProgress());
                CompoundTag tag = new CompoundTag();
                c.saveWithoutId(tag);
                SiegeEngineEntity back = new SiegeEngineEntity(SiegeRegistry.ENGINE.get(), level);
                back.load(tag);
                saved[0] = back.step() + " " + back.stepProgress() + " charged " + back.charged() + " powder " + back.powder();
                Kit.log("sg21 left at " + c.step() + " " + c.stepProgress() + " (" + SiegeApi.status(c) + "); read back: " + saved[0]);
                helper.assertTrue(back.step() == c.step() && Math.abs(back.stepProgress() - c.stepProgress()) < 0.001F, "the same step, as far through, read back: " + saved[0]);
                helper.assertTrue(back.charged() == c.charged() && c.charged() > 0, "its charge in, read back: " + back.charged());
                helper.assertTrue(back.state() == SiegeEngineEntity.State.WINDING, "still being loaded, read back: " + back.state());
                com.jrpetty.mcassistant.entity.siege.SiegeLoading.handsForTests(c, 2, 2000);
                phase[0] = 2;
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(phase[0] == 2, "not left half-loaded yet: " + c.step() + " " + c.stepProgress());
            helper.assertTrue(c.state() == SiegeEngineEntity.State.READY && c.loaded() == Ammo.CANNONBALL, "carried on to ready: " + c.state() + " " + c.step());
        });
    }

    /**
     * A player serves a cannon by hand, every step with a right-click on it: a water bucket at the muzzle to swab, two
     * gunpowder for the charge, a wad, a cannonball (a cannonball offered before the charge is refused: "Ladle in the
     * charge first"), an empty hand to ram it home, gunpowder at the breech to prime, an empty hand to lay it; then flint
     * and steel at the touch-hole, and the ball flies.
     */
    @GameTest(template = EMPTY, timeoutTicks = 1200, batch = "sg22_player_loads_by_hand")
    public static void sg22_player_loads_by_hand(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level);
        int x0 = X + 38000;
        arena(level, x0, 100, 6);
        ServerPlayer p = player(helper, x0 + 2.0, Y, Z + 1.5);
        SiegeEngineEntity c = SiegeApi.place(level, SiegeApi.Engine.CANNON, new Vec3(x0 + 0.5, Y, Z + 0.5), -90, null, p.getUUID());
        Vec3 muzzle = new Vec3(1.2, 0.8, 0), breech = new Vec3(-1.0, 0.8, 0);
        int before = SiegeEngines.lastImpacts().size();
        List<String> said = new ArrayList<>();
        boolean[] refusedOrder = { false };
        helper.onEachTick(() -> {
            if (level.getGameTime() % 4 != 0) return;
            var st = c.step();
            ItemStack hand;
            Vec3 at = muzzle;
            if (c.state() == SiegeEngineEntity.State.READY) {
                hand = new ItemStack(Items.FLINT_AND_STEEL);
                at = breech;
            } else if (c.state() == SiegeEngineEntity.State.FIRING) {
                return;
            } else if (st == null) {
                hand = new ItemStack(Items.WATER_BUCKET);
            } else {
                switch (st) {
                    case SWAB -> hand = new ItemStack(Items.WATER_BUCKET);
                    case CHARGE -> {
                        if (!refusedOrder[0]) {
                            String no = com.jrpetty.mcassistant.entity.siege.SiegeLoading.byHand(level, c, p, new ItemStack(SiegeRegistry.CANNONBALL.get()), muzzle);
                            said.add(String.valueOf(no));
                            refusedOrder[0] = "Ladle in the charge first.".equals(no);
                        }
                        hand = new ItemStack(Items.GUNPOWDER, 2);
                    }
                    case WAD -> hand = new ItemStack(Items.PAPER);
                    case BALL -> hand = new ItemStack(SiegeRegistry.CANNONBALL.get());
                    case PRIME -> {
                        hand = new ItemStack(Items.GUNPOWDER);
                        at = breech;
                    }
                    case LAY -> {
                        hand = ItemStack.EMPTY;
                        at = breech;
                    }
                    default -> hand = ItemStack.EMPTY;
                }
            }
            p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, hand);
            c.interactAt(p, at, net.minecraft.world.InteractionHand.MAIN_HAND);
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(impactsSince(before) >= 1, "not fired yet: " + c.state() + " " + c.step() + " " + c.stepProgress() + ": " + SiegeApi.status(c));
            Kit.log("sg22 loaded by hand and fired: " + SiegeApi.status(c) + "; refusals " + said);
            helper.assertTrue(refusedOrder[0], "a ball before the charge refused: " + said);
            helper.assertTrue(c.shots() == 1, "one shot: " + c.shots());
        });
    }
}
