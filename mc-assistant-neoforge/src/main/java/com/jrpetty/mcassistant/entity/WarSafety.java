package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.AssistantConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * [battle] What the wars may and may not touch, in one place: every block a siege, a fire arrow or a sapper's mine would
 * change asks {@link #mayBreak} first, and every battle asks {@link #scale} how many it may put under command.
 *
 * <ul>
 * <li><b>Siege damage</b> (config siegeDamage): off, nothing is broken or burned; the siege is a blockade and a fight.</li>
 * <li><b>Players' land</b> (config siegeHitsPlayerLand, off by default): a block a player set down (PlayerBlocks), and any
 *     block of a town a player leads (PlayerLeader), is never broken or set alight by the wars.</li>
 * <li><b>Protected zones</b> (config protectedZones): rectangles of ground no war touches.</li>
 * <li><b>The hard things</b>: bedrock, a chest or anything with a block entity (a sign, a banner, a board), a bed, a bell
 *     and the town's job blocks are never broken, whatever the config says.</li>
 * </ul>
 * Every block the wars do change is written down (WarDamage) so the town puts it back after the peace.
 */
public final class WarSafety {

    private WarSafety() {}

    /** Tests: force siege damage on or off, and the players' land rule (null: as the config says). */
    @Nullable static Boolean damageForTests, playerLandForTests;

    public static void damageForTests(@Nullable Boolean on) { damageForTests = on; }
    public static void playerLandForTests(@Nullable Boolean on) { playerLandForTests = on; }

    public static void resetForTests() {
        damageForTests = null;
        playerLandForTests = null;
        zones = null;
    }

    /** May the wars break or burn blocks at all? */
    public static boolean damage() {
        return damageForTests != null ? damageForTests : AssistantConfig.siegeDamage();
    }

    /** May a fire arrow set anything alight? */
    public static boolean fire() {
        return damage() && AssistantConfig.fireArrows();
    }

    static boolean playerLand() {
        return playerLandForTests != null ? playerLandForTests : AssistantConfig.siegeHitsPlayerLand();
    }

    /** The most a side puts under command in companies (config battleScale). */
    public static int scale() {
        return Math.max(8, AssistantConfig.battleScale());
    }

    /** Is this town's land a player's (a player leads it)? Then it is off limits unless the config allows. */
    public static boolean playersTown(@Nullable UUID town) {
        return town != null && PlayerLeader.leaderId(town) != null;
    }

    /** Why the wars may not break blocks in this town at all (null: they may). */
    @Nullable
    public static String whyNot(@Nullable UUID town) {
        if (!damage()) return "siege damage is off in the config (siegeDamage)";
        if (!playerLand() && playersTown(town)) return "a player leads " + Villages.name(town) + ", and the config keeps players' land safe (siegeHitsPlayerLand)";
        return null;
    }

    /** May a war break (or burn) this block of this town's? */
    public static boolean mayBreak(ServerLevel level, @Nullable UUID town, BlockPos p) {
        if (whyNot(town) != null) return false;
        if (inZone(p)) return false;
        BlockState st = level.getBlockState(p);
        if (st.isAir()) return true;
        if (st.getDestroySpeed(level, p) < 0) return false;                       // bedrock, barriers
        if (st.hasBlockEntity()) return false;                                     // chests, signs, banners, the board
        if (st.getBlock() instanceof net.minecraft.world.level.block.BedBlock || st.getBlock() instanceof net.minecraft.world.level.block.BellBlock) return false;
        if (!playerLand() && PlayerBlocks.placed(level, p)) return false;
        return true;
    }

    /** May the wars set this block alight (it may break, and it burns)? */
    public static boolean mayBurn(ServerLevel level, @Nullable UUID town, BlockPos p) {
        return fire() && mayBreak(level, town, p);
    }

    // ------------------------------------------------------------------ the government and war

    /**
     * How a town's government sits with going to war (added to its elder's stance, WarAndPeace.stance): a democracy's
     * council debates and its folk vote, and it is slow to war (-2; -1 when it is provoked: a grievance that weighs eight
     * and more, or broken faith); a commune or a guild republic a little slow (-1, a guild minding its trade); a hereditary lord a little quick (+1); military rule quick (+2); the rest as their elders are.
     */
    public static int governmentLean(UUID town, boolean provoked) {
        Government.Form f = Government.of(town);
        if (f == null) return 0;
        return switch (f) {
            case DEMOCRACY -> provoked ? -1 : -2;
            case COMMUNE, GUILD -> -1;
            case LORD -> 1;
            case JUNTA -> 2;
            default -> 0;
        };
    }

    static String governmentWords(UUID town, int lean) {
        Government.Form f = Government.of(town);
        if (f == null || lean == 0) return "";
        return lean < 0 ? ", under " + f.words + " slow to war" : ", under " + f.words + " quick to war";
    }

    // ------------------------------------------------------------------ protected zones

    private static List<int[]> zones;

    /** Tests: these zones instead of the config's. */
    public static void zonesForTests(List<int[]> z) {
        zones = z;
    }

    static List<int[]> zones() {
        if (zones != null) return zones;
        List<int[]> out = new ArrayList<>();
        try {
            for (String s : AssistantConfig.protectedZones()) {
                String[] p = s.split(",");
                if (p.length != 4) continue;
                int x1 = Integer.parseInt(p[0].trim()), z1 = Integer.parseInt(p[1].trim()), x2 = Integer.parseInt(p[2].trim()), z2 = Integer.parseInt(p[3].trim());
                out.add(new int[]{ Math.min(x1, x2), Math.min(z1, z2), Math.max(x1, x2), Math.max(z1, z2) });
            }
        } catch (RuntimeException e) {
            return out;
        }
        return out;
    }

    /** Is this spot in a protected zone? */
    public static boolean inZone(BlockPos p) {
        for (int[] z : zones()) if (p.getX() >= z[0] && p.getX() <= z[2] && p.getZ() >= z[1] && p.getZ() <= z[3]) return true;
        return false;
    }
}
