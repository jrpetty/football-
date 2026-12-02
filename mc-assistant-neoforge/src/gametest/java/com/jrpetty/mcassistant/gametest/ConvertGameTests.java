package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.AssistantConfig;
import com.jrpetty.mcassistant.VillagerTakeover;
import com.jrpetty.mcassistant.entity.Storehouses;
import com.jrpetty.mcassistant.entity.VillageBoards;
import com.jrpetty.mcassistant.entity.Villages;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * [convert] The villages of the game's own villagers, taken over (replaceVillagers) and made towns of the folk: where the
 * town's civic pieces go in a village that is already built.
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class ConvertGameTests {

    private static final String EMPTY = "empty";
    static final int X = -3_300_000, Z = -3_300_000;

    private static AABB around(BlockPos p, double r) {
        return new AABB(p).inflate(r);
    }

    /** A probe: a vanilla village of each kind placed, taken over, and what the town did with it logged. */
    @GameTest(template = EMPTY, timeoutTicks = 3400, batch = "cv00_probe")
    public static void cv00_probe(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        String[] kinds = { "plains", "desert", "savanna", "taiga", "snowy" };
        AssistantConfig.replaceVillagersForTests(true);
        VillagerTakeover.suspended = true;
        final int r = 112;
        BlockState[][] before = new BlockState[kinds.length][];
        int[] ys = new int[kinds.length];
        for (int k = 0; k < kinds.length; k++) {
            final int cx = X, cz = Z + 2000 * k;
            Kit.hold(level, cx, cz, 144);
            Kit.prepare(level, cx, cz, 144);
            BlockPos ground = Kit.surface(level, cx, cz);
            ys[k] = ground.getY();
            List<String> said = Kit.command(level, "place structure minecraft:village_" + kinds[k] + " " + cx + " " + ground.getY() + " " + cz);
            Kit.log("cv00 " + kinds[k] + " placed: " + said);
            before[k] = scan(level, cx, cz, r, ys[k] - 6, ys[k] + 30);
            map(level, kinds[k] + "-before", ground, 48);
        }
        helper.runAtTickTime(20, () -> {
            int villagers = level.getEntitiesOfClass(Villager.class, new AABB(X - 200, -100, Z - 200, X + 200, 300, Z + 10000)).size();
            VillagerTakeover.suspended = false;
            int turned = VillagerTakeover.sweep(level);
            Kit.log("cv00: " + villagers + " villagers, " + turned + " turned");
        });
        helper.runAtTickTime(3200, () -> {
            for (int k = 0; k < kinds.length; k++) {
                String kind = kinds[k];
                final int cx = X, cz = Z + 2000 * k, y0 = ys[k] - 6, y1 = ys[k] + 30;
                BlockState[] after = scan(level, cx, cz, r, y0, y1);
                Map<String, Integer> changes = new TreeMap<>();
                int w = 2 * r + 1, h = y1 - y0 + 1, n = 0;
                for (int i = 0; i < before[k].length; i++) {
                    if (before[k][i] == after[i]) continue;
                    String c = name(before[k][i]) + " -> " + name(after[i]);
                    changes.merge(c, 1, Integer::sum);
                    if (n++ < 300) {
                        int y = i % h, xz = i / h, dx = xz / w - r, dz = xz % w - r;
                        Kit.log("cv00 " + kind + "  @" + new BlockPos(cx + dx, y0 + y, cz + dz).toShortString() + " " + c);
                    }
                }
                for (Map.Entry<String, Integer> e : changes.entrySet()) Kit.log("cv00 " + kind + " change " + e.getValue() + "x " + e.getKey());
            }
            for (Villages.Village v : Villages.every()) {
                Kit.log("cv00 town " + Villages.name(v.id()) + " heart " + v.centre().toShortString()
                    + " folk " + Villages.headcount(v.id()) + " board " + VillageBoards.boardOf(v.id()) + " facing " + VillageBoards.facingOf(v.id())
                    + " stores " + Villages.storeChests(level, v.id()) + " storehouse " + Storehouses.doorFor(level, v.id())
                    + " built " + Villages.builtList(v.id()) + " ledger " + com.jrpetty.mcassistant.village.Ledger.buildings(v.id()));
                map(level, Villages.name(v.id()), v.centre(), 48);
            }
            AssistantConfig.replaceVillagersForTests(null);
            helper.succeed();
        });
    }

    /** A map of the ground round a spot, a character a column, for the log: what tops each column, and where the town's
     *  pieces stand. # built, = path, ~ water, f farmland/crops, D door, b bell, W board, C chest, . ground, , growth,
     *  digits: the ground's height above (+) the spot's, letters a-e below. */
    static void map(ServerLevel level, String label, BlockPos at, int r) {
        StringBuilder sb = new StringBuilder();
        for (int dz = -r; dz <= r; dz++) {
            sb.setLength(0);
            for (int dx = -r; dx <= r; dx++) {
                int x = at.getX() + dx, z = at.getZ() + dz;
                int top = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
                BlockState s = level.getBlockState(new BlockPos(x, top, z));
                char c = mapChar(level, x, z, top, at.getY());
                if (dx == 0 && dz == 0) c = '@';
                sb.append(c);
            }
            Kit.log("map " + label + " " + String.format("%+04d", dz) + " " + sb);
        }
    }

    static char mapChar(ServerLevel level, int x, int z, int top, int y0) {
        for (int y = top + 1; y >= y0 - 6 && y >= top - 6; y--) {
            BlockState s = level.getBlockState(new BlockPos(x, y, z));
            if (s.getBlock() instanceof com.jrpetty.mcassistant.block.VillageBoardBlock) return 'W';
            if (s.is(net.minecraft.world.level.block.Blocks.CHEST) || s.is(net.minecraft.world.level.block.Blocks.BARREL)) return 'C';
            if (s.is(net.minecraft.world.level.block.Blocks.BELL)) return 'b';
            if (s.is(net.minecraft.tags.BlockTags.DOORS)) return 'D';
        }
        BlockState s = level.getBlockState(new BlockPos(x, top, z));
        if (!s.getFluidState().isEmpty()) return '~';
        if (s.is(net.minecraft.world.level.block.Blocks.DIRT_PATH)) return '=';
        if (s.is(net.minecraft.world.level.block.Blocks.FARMLAND) || s.is(net.minecraft.tags.BlockTags.CROPS)) return 'f';
        if (!com.jrpetty.mcassistant.entity.Terraform.natural(s)) return '#';
        if (com.jrpetty.mcassistant.entity.Terraform.growth(s) && !s.isAir()) return ',';
        int d = top + 1 - y0;
        if (d == 0) return '.';
        if (d > 0) return d > 9 ? '9' : (char) ('0' + d);
        return d < -5 ? 'e' : (char) ('a' - d - 1);
    }

    static String name(BlockState s) {
        return BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath();
    }

    /** Every block in the box, column by column. */
    static BlockState[] scan(ServerLevel level, int cx, int cz, int r, int y0, int y1) {
        int w = 2 * r + 1, h = y1 - y0 + 1;
        BlockState[] out = new BlockState[w * w * h];
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        int i = 0;
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                for (int y = y0; y <= y1; y++) out[i++] = level.getBlockState(p.set(cx + dx, y, cz + dz));
            }
        }
        return out;
    }
}
