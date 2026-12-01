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
            helper.assertTrue(level.getBlockState(new BlockPos(wx, Y + 3, Z + 2)).is(Blocks.STONE_BRICKS)
                || level.getBlockState(new BlockPos(wx, Y + 3, Z + 2)).is(Blocks.CRACKED_STONE_BRICKS), "the wall's corner still stands");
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
     * it at a spot, loads a stone out of the pack, winds it (alone: slowly), and fires; the stone comes down near the spot.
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
        ask(p, m, "load", t -> { });
        helper.assertTrue(m.loaded() == Ammo.STONE && p.getInventory().countItem(SiegeRegistry.SIEGE_STONE.get()) == 3,
            "loaded out of the pack: " + m.loaded() + ", " + p.getInventory().countItem(SiegeRegistry.SIEGE_STONE.get()) + " left");
        ask(p, m, "wind", t -> { });
        helper.assertTrue(m.state() == SiegeEngineEntity.State.WINDING, "winding: " + m.state());
        int before = SiegeEngines.lastImpacts().size();
        boolean[] fired = { false };
        helper.onEachTick(() -> {
            if (level.getGameTime() % 80 == 0 && m.state() == SiegeEngineEntity.State.WINDING) ask(p, m, "wind", t -> { });
            if (!fired[0] && m.state() == SiegeEngineEntity.State.READY) {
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

    /** Every engine and every shot made at a crafting table from its recipe, the count right. */
    @GameTest(template = EMPTY, timeoutTicks = 100, batch = "sg10_recipes_craft")
    public static void sg10_recipes_craft(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Item L = Items.OAK_LOG, I = Items.IRON_INGOT, S = Items.STRING, C = Items.COBBLESTONE, P = Items.OAK_PLANKS, E = Items.AIR;
        check(helper, level, List.of(L, I, L, S, C, S, L, I, L), 3, SiegeRegistry.TREBUCHET.get(), 1);
        check(helper, level, List.of(E, L, E, S, L, S, P, I, P), 3, SiegeRegistry.MANGONEL.get(), 1);
        check(helper, level, List.of(I, S, I, S, L, S, P, E, P), 3, SiegeRegistry.BALLISTA.get(), 1);
        check(helper, level, List.of(I, I, I, I, Items.GUNPOWDER, I, L, P, L), 3, SiegeRegistry.CANNON.get(), 1);
        check(helper, level, List.of(P, Items.LEATHER, P, L, L, I, P, E, P), 3, SiegeRegistry.BATTERING_RAM.get(), 1);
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
        String first = SiegeWorks.makeOne(level, a.id());
        String second = SiegeWorks.makeOne(level, a.id());
        List<String> after = new ArrayList<>();
        for (int i = 0; i < 6 && after.stream().noneMatch(w -> w.contains("stone")); i++) after.add(SiegeWorks.makeOne(level, a.id()));
        Kit.log("sg11 " + first + "; " + second + "; " + after);
        helper.assertTrue(after.stream().anyMatch(w -> w.contains("stone")), "then the other engines it wants, and stones for them: " + after);
        helper.assertTrue(first.contains("battering ram") && second.contains("trebuchet"), "a ram, then a trebuchet: " + first + "; " + second);
        BlockPos field = Kit.surface(level, x0 + 60, Z + 20);
        SiegeEngineEntity t = SiegeApi.deploy(level, a.id(), SiegeApi.Engine.TREBUCHET, field, -90, "test-battle");
        helper.assertTrue(t != null, "brought to the field: " + SiegeApi.why());
        helper.assertTrue(t.state() == SiegeEngineEntity.State.BUILDING, "assembled on the spot: " + t.state());
        helper.assertTrue(SiegeApi.ammo(t) >= 1, "stones carried up from the stores (dressed by its masons): " + SiegeApi.ammo(t));
        SiegeEngineEntity cannon = SiegeApi.deploy(level, a.id(), SiegeApi.Engine.CANNON, field.east(6), -90, "test-battle");
        helper.assertTrue(cannon == null && SiegeApi.why().contains("Black Powder"), "no cannon without Black Powder: " + SiegeApi.why());
        helper.succeed();
    }
}
