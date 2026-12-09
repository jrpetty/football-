package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.block.GoalNetBlock;
import com.jrpetty.mcassistant.block.GolfFlagBlock;
import com.jrpetty.mcassistant.block.GolfHoleBlock;
import com.jrpetty.mcassistant.block.HoopBlock;
import com.jrpetty.mcassistant.block.VillageFolkSpawnerBlock;
import com.jrpetty.mcassistant.entity.Basketball;
import com.jrpetty.mcassistant.entity.BasketballEntity;
import com.jrpetty.mcassistant.entity.FolkAction;
import com.jrpetty.mcassistant.entity.FolkAction.Act;
import com.jrpetty.mcassistant.entity.Football;
import com.jrpetty.mcassistant.entity.FootballEntity;
import com.jrpetty.mcassistant.entity.FullPitch;
import com.jrpetty.mcassistant.entity.Golf;
import com.jrpetty.mcassistant.entity.GolfBallEntity;
import com.jrpetty.mcassistant.entity.Market;
import com.jrpetty.mcassistant.entity.Pitch;
import com.jrpetty.mcassistant.entity.Sport;
import com.jrpetty.mcassistant.entity.SportTeams;
import com.jrpetty.mcassistant.entity.SportVenues;
import com.jrpetty.mcassistant.entity.SportsStage;
import com.jrpetty.mcassistant.entity.TownJobs;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.jrpetty.mcassistant.entity.Villages;
import com.jrpetty.mcassistant.entity.ZoneChests;
import com.jrpetty.mcassistant.item.LeisureItems;
import com.jrpetty.mcassistant.item.SportsItems;
import com.jrpetty.mcassistant.item.VenueKitItem;
import com.jrpetty.mcassistant.sport.Aim;
import com.jrpetty.mcassistant.sport.BallPhysics;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * [sports6] The games, played out in the world, cause to effect:
 * <ul>
 * <li><b>ss01</b>: a five-a-side match in the cage, five against five with the stores' leather football: kicks, passes,
 *     shots, goals and kick-offs again, two halves, the folk's acts sent to the client (kicks, touches), the final result.</li>
 * <li><b>ss02</b>: a match on the full-size pitch, seven a side: the ball over the lines and back (throw-ins, corners, goal
 *     kicks), the result.</li>
 * <li><b>ss03</b>: three against three on the basketball court with the stores' basketball: dribbles, shots, baskets.</li>
 * <li><b>ss04</b>: two golfers play a hole with the stores' balls: swings, putts, holed, the round in the chronicle.</li>
 * <li><b>ss05</b>: each venue kit puts its venue down whole, and its goals, hoops and holes count: a football into the cage's
 *     goal and the big pitch's, a basketball through the court's rim, a putt into the cup; the course's nine cups.</li>
 * <li><b>ss06</b>: a player starts a team on the team sheet, asks folk friends onto it, and plays a town's end: the result
 *     on the team's record.</li>
 * <li><b>ss07</b>: the grounds by the town's size, age and coin (the court at thirty in stone with forty coins, the full
 *     pitch at sixty in iron with the cage and a hundred and fifty, golf only with wealthy folk); the court laid out of the
 *     stores by the town's hands, its floor, its lines, its hoops.</li>
 * </ul>
 * Each on its own ground in the band x 23,400,000 to 23,440,000, z 52,000.
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class SportsGameTests {

    private static final String EMPTY = "empty";
    private static final int Z = 52000;

    private static BlockPos flat(ServerLevel level, int cx, int cz, int rx, int rz) {
        int y = Kit.surface(level, cx, cz).getY();
        return flatAt(level, cx, cz, rx, rz, y);
    }

    private static BlockPos flatAt(ServerLevel level, int cx, int cz, int rx, int rz, int y) {
        for (int x = cx - rx; x <= cx + rx; x++) {
            for (int z = cz - rz; z <= cz + rz; z++) {
                for (int dy = -3; dy < 0; dy++) {
                    level.setBlock(new BlockPos(x, y + dy, z), dy == -1 ? Blocks.GRASS_BLOCK.defaultBlockState() : Blocks.DIRT.defaultBlockState(), 2 | 16);
                }
                for (int dy = 0; dy < 12; dy++) {
                    BlockPos p = new BlockPos(x, y + dy, z);
                    if (!level.getBlockState(p).isAir()) level.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16);
                }
            }
        }
        return new BlockPos(cx, y, cz);
    }

    private static Container chestAt(ServerLevel level, BlockPos at, ItemStack... goods) {
        level.setBlock(at, Blocks.CHEST.defaultBlockState(), 3);
        ZoneChests.mark(level, at);
        Container box = (Container) level.getBlockEntity(at);
        for (int i = 0; i < goods.length; i++) box.setItem(i, goods[i]);
        box.setChanged();
        return box;
    }

    private static int stock(ServerLevel level, UUID village, Item item) {
        return Market.stock(level, village, s -> s.is(item));
    }

    private static List<VillageFolkEntity> raise(GameTestHelper helper, ServerLevel level, BlockPos heart, int n) {
        List<VillageFolkEntity> out = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, i == 0 ? heart : heart.offset(-6 + (i % 5) * 3, 0, 5 + (i / 5) * 3), 0.0F);
            helper.assertTrue(f != null, "a folk of the town");
            out.add(f);
        }
        return out;
    }

    private static void morning(ServerLevel level) {
        long day = level.getDayTime() / 24000L + 1;
        level.setDayTime(day * 24000L + 2000L);
        level.updateSkyBrightness();
        level.setWeatherParameters(24000, 0, false, false);
    }

    private static void start(ServerLevel level, int x, int r) {
        Kit.reset(level);
        Sport.resetForTests();
        Kit.hold(level, x, Z, r);
        Kit.prepare(level, x, Z, r);
    }

    /**
     * A plan view of a ground for the pictures (when SPORTS_SHOTS names a directory): each column's top block and its height,
     * and the folk (in their kit's colour) and the balls on it, one per line, for sp6tools/shots.py to draw.
     */
    static void shot(ServerLevel level, String name, BlockPos centre, int rx, int rz) {
        String dir = System.getenv("SPORTS_SHOTS");
        if (dir == null) return;
        StringBuilder b = new StringBuilder();
        b.append("C ").append(centre.getX()).append(' ').append(centre.getY()).append(' ').append(centre.getZ()).append(' ').append(rx).append(' ').append(rz).append('\n');
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int x = centre.getX() - rx; x <= centre.getX() + rx; x++) {
            for (int z = centre.getZ() - rz; z <= centre.getZ() + rz; z++) {
                for (int y = centre.getY() + 6; y >= centre.getY() - 4; y--) {
                    BlockState st = level.getBlockState(m.set(x, y, z));
                    if (st.isAir()) continue;
                    b.append("B ").append(x).append(' ').append(y).append(' ').append(z).append(' ')
                        .append(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(st.getBlock()).getPath()).append('\n');
                    break;
                }
            }
        }
        net.minecraft.world.phys.AABB box = new net.minecraft.world.phys.AABB(centre).inflate(rx, 8, rz);
        for (VillageFolkEntity f : level.getEntitiesOfClass(VillageFolkEntity.class, box)) {
            b.append("F ").append(f.getX()).append(' ').append(f.getZ()).append(' ').append(f.clientKit() & 0xFFFFFF).append(' ').append(FolkAction.now(f).word()).append('\n');
        }
        for (com.jrpetty.mcassistant.entity.SportBall ball : level.getEntitiesOfClass(com.jrpetty.mcassistant.entity.SportBall.class, box)) {
            b.append("O ").append(ball.getX()).append(' ').append(ball.getZ()).append(' ').append(ball.getY() - centre.getY()).append('\n');
        }
        try {
            java.nio.file.Files.createDirectories(java.nio.file.Path.of(dir));
            java.nio.file.Files.writeString(java.nio.file.Path.of(dir, name + ".txt"), b.toString());
        } catch (java.io.IOException e) {
            Kit.log("shot " + name + " not written: " + e);
        }
    }

    private static void acts(List<VillageFolkEntity> folk, Set<Act> seen) {
        for (VillageFolkEntity f : folk) if (f.isAlive()) seen.add(FolkAction.now(f));
    }

    // ============================================================ ss01: the cage

    @GameTest(template = EMPTY, timeoutTicks = 4600, batch = "ss01_cage_match")
    public static void ss01_cage_match(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        final int x = 23_400_000;
        start(level, x, 48);
        BlockPos heart = flat(level, x, Z, 40, 40);
        morning(level);
        List<VillageFolkEntity> folk = raise(helper, level, heart, 10);
        UUID id = folk.get(0).ownerId();
        Villages.Village v = Villages.get(id);
        Ledger.Building b = Pitch.putUp(level, id, heart.offset(0, 0, 24), Direction.NORTH);
        Pitch.linesNow(level, b);
        Pitch.netsNow(level, b);
        helper.assertTrue(level.getBlockState(Pitch.at(b, -5, 0)).is(Blocks.COBBLESTONE) && level.getBlockState(Pitch.at(b, 5, 2)).is(Blocks.COBBLESTONE),
            "the cage's boards down both sides: " + level.getBlockState(Pitch.at(b, -5, 0)));
        helper.assertTrue(level.getBlockState(Pitch.at(b, 0, 9)).getBlock() instanceof GoalNetBlock, "a net behind the goal");
        chestAt(level, heart.offset(3, 0, -3), new ItemStack(LeisureItems.LEATHER_FOOTBALL.get()));
        String on = Football.startForTests(level, v, folk.subList(0, 5), "the North End", folk.subList(5, 10), "the South End", true);
        helper.assertTrue(on != null, "a match begun");
        Set<Act> seen = EnumSet.noneOf(Act.class);
        final int[][] last = { null };
        final int[] score = { 0, 0 };
        helper.onEachTick(() -> {
            long t = helper.getTick();
            if (t == 30) helper.assertTrue(Football.kickOffForTests(level, id), "the kick-off");
            if (t < 30) return;
            acts(folk, seen);
            int[] s = Football.scoreForTests(id);
            if (s != null) {
                last[0] = Football.statsForTests(id);
                score[0] = s[0];
                score[1] = s[1];
                if (t == 900) shot(level, "cage_match", b.anchor(), 9, 13);
                if (t % 300 == 0) {
                    net.minecraft.world.entity.Entity ball = Football.ballEntityForTests(level, id);
                    Kit.log("ss01 tick " + t + ": " + s[0] + "-" + s[1] + ", " + Football.phaseForTests(id) + ", stats " + java.util.Arrays.toString(last[0])
                        + "; ball " + (ball == null ? "?" : ball.blockPosition().toShortString()) + "; acts " + seen);
                    if (!"play".equals(Football.phaseForTests(id))) Kit.log("ss01   the restart's taker: " + Football.takerForTests(level, id));
                }
                return;
            }
            String result = Football.lastForTests(id);
            int[] st = last[0];
            Kit.log("ss01 the final whistle: " + result + "; stats " + java.util.Arrays.toString(st) + "; acts seen " + seen);
            helper.assertTrue(result != null && result.contains("North End") && result.contains("South End"), "a result: " + result);
            helper.assertTrue(st != null && st[0] >= 20, "kicks a-plenty: " + (st == null ? 0 : st[0]));
            helper.assertTrue(st[1] >= 3, "passes: " + st[1]);
            helper.assertTrue(st[2] >= 2, "shots: " + st[2]);
            helper.assertTrue(score[0] + score[1] >= 1, "a goal scored: " + score[0] + "-" + score[1]);
            helper.assertTrue(st[8] >= 2 && st[13] == 2, "kick-offs again (after a goal, at half time) and a second half: " + st[8] + ", half " + st[13]);
            helper.assertTrue(seen.contains(Act.KICK) && seen.contains(Act.DRIBBLE), "the kicks and touches on the players' bodies: " + seen);
            helper.assertTrue(stock(level, id, LeisureItems.LEATHER_FOOTBALL.get()) == 1, "the ball back in the stores");
            helper.succeed();
        });
    }

    // ============================================================ ss02: the full-size pitch

    @GameTest(template = EMPTY, timeoutTicks = 4800, batch = "ss02_full_match")
    public static void ss02_full_match(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        final int x = 23_404_000;
        start(level, x, 80);
        BlockPos heart = flat(level, x, Z, 30, 30);
        flatAt(level, x, Z + 56, 22, 30, heart.getY());
        morning(level);
        List<VillageFolkEntity> folk = raise(helper, level, heart, 14);
        UUID id = folk.get(0).ownerId();
        Villages.Village v = Villages.get(id);
        String put = SportsStage.place(level, VenueKitItem.Venue.FULL_PITCH, heart.offset(0, 0, 56), Direction.NORTH, null);
        Ledger.Building b = FullPitch.of(id);
        helper.assertTrue(b != null && FullPitch.ready(level, b), "the full pitch the town's, its goals up: " + put);
        for (net.minecraft.world.entity.Entity e : level.getEntitiesOfClass(FootballEntity.class, new net.minecraft.world.phys.AABB(b.anchor()).inflate(40))) e.discard();
        chestAt(level, heart.offset(3, 0, -3), new ItemStack(LeisureItems.LEATHER_FOOTBALL.get()));
        String on = Football.startOnForTests(level, v, b, folk.subList(0, 7), "the North End", folk.subList(7, 14), "the South End");
        helper.assertTrue(on != null, "a match begun on the big pitch");
        final int[][] last = { null };
        Set<Act> seen = EnumSet.noneOf(Act.class);
        helper.onEachTick(() -> {
            long t = helper.getTick();
            if (t == 30) helper.assertTrue(Football.kickOffForTests(level, id), "the kick-off");
            if (t < 30) return;
            acts(folk, seen);
            int[] s = Football.scoreForTests(id);
            if (s != null) {
                last[0] = Football.statsForTests(id);
                if (t == 1200) shot(level, "full_pitch_match", b.anchor(), 20, 28);
                if (t % 300 == 0) Kit.log("ss02 tick " + t + ": " + s[0] + "-" + s[1] + ", " + Football.phaseForTests(id) + ", stats "
                    + java.util.Arrays.toString(last[0]));
                return;
            }
            int[] st = last[0];
            String result = Football.lastForTests(id);
            Kit.log("ss02 the final whistle: " + result + "; stats " + java.util.Arrays.toString(st) + "; acts " + seen);
            helper.assertTrue(result != null && result.contains("North End"), "a result: " + result);
            helper.assertTrue(st != null && st[0] >= 30 && st[1] >= 5, "kicks and passes: " + java.util.Arrays.toString(st));
            helper.assertTrue(st[9] + st[10] + st[6] >= 1, "the ball out over a line and back in (throw-ins, goal kicks, corners): "
                + st[9] + ", " + st[10] + ", " + st[6]);
            helper.succeed();
        });
    }

    // ============================================================ ss03: the basketball court

    @GameTest(template = EMPTY, timeoutTicks = 2400, batch = "ss03_basketball")
    public static void ss03_basketball(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        final int x = 23_408_000;
        start(level, x, 48);
        BlockPos heart = flat(level, x, Z, 36, 36);
        morning(level);
        List<VillageFolkEntity> folk = raise(helper, level, heart, 6);
        UUID id = folk.get(0).ownerId();
        Villages.Village v = Villages.get(id);
        SportsStage.place(level, VenueKitItem.Venue.BALL_COURT, heart.offset(0, 0, 22), Direction.NORTH, null);
        Ledger.Building court = SportVenues.court(id);
        helper.assertTrue(court != null && Basketball.ready(level, court), "the court the town's, its hoops up");
        for (net.minecraft.world.entity.Entity e : level.getEntitiesOfClass(BasketballEntity.class, new net.minecraft.world.phys.AABB(court.anchor()).inflate(20))) e.discard();
        chestAt(level, heart.offset(3, 0, -3), new ItemStack(SportsItems.BASKETBALL.get()));
        Basketball.quickForTests(true);
        String on = Basketball.startForTests(level, v, folk.subList(0, 3), folk.subList(3, 6));
        helper.assertTrue(on != null, "a game begun");
        final int[][] last = { null };
        Set<Act> seen = EnumSet.noneOf(Act.class);
        helper.onEachTick(() -> {
            long t = helper.getTick();
            acts(folk, seen);
            int[] s = Basketball.scoreForTests(id);
            if (s != null) {
                last[0] = s;
                if (t == 300) shot(level, "basketball_game", court.anchor(), 7, 11);
                if (t % 200 == 0) {
                    net.minecraft.world.entity.Entity bb = Basketball.ballForTests(level, id);
                    Kit.log("ss03 tick " + t + ": " + java.util.Arrays.toString(s) + "; ball " + (bb == null ? "?" : java.util.Arrays.toString(Pitch.local(court, bb.position()))
                        + " up " + String.format(java.util.Locale.ROOT, "%.2f", bb.getY() - court.anchor().getY())) + "; acts " + seen);
                }
                if (t % 100 == 0) Kit.log("ss03   " + Basketball.playForTests(level, id));
                return;
            }
            int[] st = last[0];
            String result = Basketball.lastForTests(id);
            Kit.log("ss03 the final whistle: " + result + "; " + java.util.Arrays.toString(st) + "; acts " + seen);
            Basketball.quickForTests(false);
            helper.assertTrue(st != null && st[2] >= 4, "shots: " + (st == null ? 0 : st[2]));
            helper.assertTrue(st[3] >= 2 && st[0] + st[1] >= 4, "baskets scored: " + st[3] + ", points " + st[0] + "-" + st[1]);
            helper.assertTrue(seen.contains(Act.BOUNCE) && (seen.contains(Act.JUMP_SHOT) || seen.contains(Act.LAYUP)), "the dribble and the shot on their bodies: " + seen);
            helper.assertTrue(result != null && result.contains("basketball court"), "the result: " + result);
            helper.succeed();
        });
    }

    // ============================================================ ss04: a round of golf

    @GameTest(template = EMPTY, timeoutTicks = 4800, batch = "ss04_golf_round")
    public static void ss04_golf_round(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        final int x = 23_412_000;
        start(level, x, 112);                                            // the hole and a long ball past its green, all ticking
        BlockPos heart = flat(level, x, Z, 30, 30);
        flatAt(level, x, Z + 50, 12, 40, heart.getY());
        morning(level);
        List<VillageFolkEntity> folk = raise(helper, level, heart, 3);
        UUID id = folk.get(0).ownerId();
        Villages.Village v = Villages.get(id);
        SportsStage.place(level, VenueKitItem.Venue.GOLF_HOLE, heart.offset(0, 0, 20), Direction.SOUTH, null);
        for (net.minecraft.world.entity.Entity e : level.getEntitiesOfClass(GolfBallEntity.class, new net.minecraft.world.phys.AABB(heart).inflate(40, 10, 100))) e.discard();
        Golf.Course c = Golf.course(id);
        helper.assertTrue(c != null && c.holes.size() == 1, "the hole booked as the town's course");
        chestAt(level, heart.offset(3, 0, -3), new ItemStack(SportsItems.GOLF_BALL.get(), 4));
        int holed0 = Golf.holedForTests;
        Golf.strokesForTests.clear();
        String on = Golf.startForTests(level, v, folk.subList(0, 2));
        helper.assertTrue(on != null, "a round begun: " + on);
        Set<Act> seen = EnumSet.noneOf(Act.class);
        helper.onEachTick(() -> {
            long t = helper.getTick();
            acts(folk, seen);
            int[] r = Golf.roundForTests(id);
            if (r != null) {
                if (t == 200) shot(level, "golf_round", heart.offset(0, 0, 20 + Golf.LENGTHS[0] / 2), 10, Golf.LENGTHS[0] / 2 + 10);
                if (t % 200 == 0) Kit.log("ss04 tick " + t + ": " + java.util.Arrays.toString(r) + "; acts " + seen);
                return;
            }
            String line = Golf.lastForTests(id);
            Kit.log("ss04 the round over: " + line + "; holed " + (Golf.holedForTests - holed0) + "; acts " + seen);
            for (String st : Golf.strokesForTests) Kit.log("ss04   " + st);
            helper.assertTrue(line != null && line.contains("round of golf"), "the round in the chronicle: " + line);
            helper.assertTrue(Golf.holedForTests - holed0 >= 1, "a ball holed");
            helper.assertTrue(seen.contains(Act.GOLF_SWING) && seen.contains(Act.PUTT), "the swing and the putt on their bodies: " + seen);
            helper.assertTrue(stock(level, id, SportsItems.GOLF_BALL.get()) >= 3, "the balls back in the stores");
            helper.succeed();
        });
    }

    // ============================================================ ss05: the venue kits

    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "ss05a_kit_cage")
    public static void ss05a_kit_cage(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        final int x = 23_416_000;
        start(level, x, 24);
        BlockPos at = Kit.surface(level, x, Z);
        SportsStage.place(level, VenueKitItem.Venue.FIVE_A_SIDE, at, Direction.NORTH, null);
        Ledger.Building b = new Ledger.Building(Pitch.STRUCTURE, SportsStageSurface(level, at), Direction.NORTH);
        shot(level, "kit_five_a_side", b.anchor(), 8, 12);
        int lines = 0;
        for (BlockPos p : Pitch.lines(b)) if (level.getBlockState(p).is(Blocks.WHITE_WOOL)) lines++;
        helper.assertTrue(lines == Pitch.lines(b).size(), "every line laid: " + lines);
        helper.assertTrue(level.getBlockState(Pitch.at(b, 2, 7)).getBlock() instanceof FenceBlock && level.getBlockState(Pitch.at(b, 0, 7).above(2)).getBlock() instanceof FenceBlock,
            "the goal's posts and bar");
        helper.assertTrue(level.getBlockState(Pitch.at(b, 0, 9)).getBlock() instanceof GoalNetBlock, "its net");
        kickInto(helper, level, Football.Ground.of(b), 4.0, "ss05a");
    }

    /** The kit's floor (the first free block over the ground it was used on). */
    private static BlockPos SportsStageSurface(ServerLevel level, BlockPos at) {
        BlockPos p = at;
        while (!level.getBlockState(p).canBeReplaced()) p = p.above();
        while (level.getBlockState(p.below()).canBeReplaced()) p = p.below();
        return p;
    }

    /** A football struck from so far out at the back goal: wholly over the line between the posts, a goal. */
    private static void kickInto(GameTestHelper helper, ServerLevel level, Football.Ground g, double from, String tag) {
        for (net.minecraft.world.entity.Entity e : level.getEntitiesOfClass(FootballEntity.class, new net.minecraft.world.phys.AABB(g.b.anchor()).inflate(60))) e.discard();
        Vec3 spot = Pitch.point(g.b, 0.6, g.halfLong - from);
        FootballEntity ball = FootballEntity.setDown(level, spot.x, spot.y + 0.05, spot.z, new ItemStack(LeisureItems.LEATHER_FOOTBALL.get()), null);
        helper.assertTrue(ball != null, "a ball down");
        Vec3 goal = Pitch.point(g.b, 0.0, g.halfLong + 1.5);
        Vec3 dir = new Vec3(goal.x - spot.x, 0, goal.z - spot.z).normalize();
        helper.runAtTickTime(helper.getTick() + 5, () -> ball.kick(new Vec3(dir.x * 0.75, 0.12, dir.z * 0.75), null));
        final int[] best = { 0 };
        helper.onEachTick(() -> {
            if (!ball.isAlive()) return;
            int call = Football.judge(g, ball.position());
            if (call == 1) {
                Kit.log(tag + " the ball in the back goal at " + java.util.Arrays.toString(Pitch.local(g.b, ball.position())) + " (" + ball.position().y + ")");
                helper.succeed();
            }
            best[0] = Math.max(best[0], call);
        });
    }

    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "ss05b_kit_full_pitch")
    public static void ss05b_kit_full_pitch(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        final int x = 23_420_000;
        start(level, x, 48);
        BlockPos at = Kit.surface(level, x, Z);
        SportsStage.place(level, VenueKitItem.Venue.FULL_PITCH, at, Direction.EAST, null);
        BlockPos floor = SportsStageSurface(level, at);
        Ledger.Building b = new Ledger.Building(FullPitch.STRUCTURE, floor, Direction.EAST);
        shot(level, "kit_full_pitch", floor, 28, 20);
        helper.assertTrue(FullPitch.ready(level, b), "both goals up");
        SportVenues.Plan plan = FullPitch.plan(b);
        int[] p = SportVenues.progress(level, SportVenues.fullPitch(floor, Direction.EAST, false));
        Kit.log("ss05b the full pitch: " + p[0] + " of " + p[1] + " cells as drawn");
        helper.assertTrue(p[0] == p[1], "every cell of it as drawn (no benches: no stands for now): " + p[0] + " of " + p[1]);
        helper.assertTrue(level.getBlockState(floor.relative(Direction.EAST, FullPitch.HALF_LONG + 2)).getBlock() instanceof GoalNetBlock,
            "a net behind the goal");
        helper.assertTrue(!plan.cells.isEmpty(), "its plan read");
        kickInto(helper, level, Football.Ground.of(b), FullPitch.SPOT, "ss05b");
    }

    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "ss05c_kit_court")
    public static void ss05c_kit_court(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        final int x = 23_424_000;
        start(level, x, 24);
        BlockPos at = Kit.surface(level, x, Z);
        SportsStage.place(level, VenueKitItem.Venue.BALL_COURT, at, Direction.NORTH, null);
        Ledger.Building court = new Ledger.Building(SportVenues.COURT, SportsStageSurface(level, at), Direction.NORTH);
        shot(level, "kit_ball_court", court.anchor(), 7, 11);
        helper.assertTrue(Basketball.ready(level, court), "both hoops up");
        helper.assertTrue(level.getBlockState(court.anchor().below()).is(Blocks.SMOOTH_STONE) || level.getBlockState(court.anchor().below()).is(Blocks.WHITE_WOOL),
            "a hard floor: " + level.getBlockState(court.anchor().below()));
        Vec3 rim = Basketball.rimForTests(level, court, 1);
        helper.assertTrue(rim != null && Math.abs(rim.y - court.anchor().getY() - 3.05) < 0.01, "the rim at three blocks and a twentieth: " + rim);
        for (net.minecraft.world.entity.Entity e : level.getEntitiesOfClass(BasketballEntity.class, new net.minecraft.world.phys.AABB(court.anchor()).inflate(20))) e.discard();
        // A shot from the top of the key, on the arc solved for the rim.
        Vec3 from = Pitch.point(court, 0.4, Basketball.HALF_LONG - 4.5).add(0, 2.2, 0);
        BasketballEntity ball = BasketballEntity.setDown(level, from.x, from.y - 0.2, from.z, new ItemStack(SportsItems.BASKETBALL.get()), null);
        helper.assertTrue(ball != null, "a ball");
        int baskets0 = Basketball.basketsForTests;
        double dx = rim.x - from.x, dz = rim.z - from.z, d = Math.hypot(dx, dz), angle = Aim.shotAngle(d);
        double v = Aim.shotSpeed(BallPhysics.BASKETBALL, d, rim.y - from.y, angle, 0.4);
        helper.runAtTickTime(helper.getTick() + 3, () -> {
            ball.setPos(from.x, from.y - BallPhysics.BASKETBALL.radius, from.z);       // from the hand, as solved
            ball.release(new Vec3(dx / d * v * Math.cos(angle), v * Math.sin(angle), dz / d * v * Math.cos(angle)), 0.4, null);
        });
        helper.onEachTick(() -> {
            if (Basketball.basketsForTests > baskets0) {
                Kit.log("ss05c a basket from " + String.format("%.2f", d) + " at " + Math.round(Math.toDegrees(angle)) + " degrees and " + String.format("%.3f", v));
                helper.succeed();
            }
        });
    }

    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "ss05d_kit_golf_hole")
    public static void ss05d_kit_golf_hole(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        final int x = 23_428_000;
        start(level, x, 72);                                             // the green out past forty: its chunks ticking
        BlockPos at = Kit.surface(level, x, Z);
        SportsStage.place(level, VenueKitItem.Venue.GOLF_HOLE, at, Direction.NORTH, null);
        BlockPos tee = SportsStageSurface(level, at);
        BlockPos cupAt = tee.relative(Direction.NORTH, Golf.LENGTHS[0]);  // the kit's hole: a first hole's length the way its user faced
        shot(level, "kit_golf_hole", tee.relative(Direction.NORTH, Golf.LENGTHS[0] / 2), 9, Golf.LENGTHS[0] / 2 + 8);
        helper.assertTrue(level.getBlockState(cupAt.below()).getBlock() instanceof GolfHoleBlock, "the cup in the green");
        helper.assertTrue(level.getBlockState(cupAt).getBlock() instanceof GolfFlagBlock, "its flag");
        helper.assertTrue(level.getBlockState(cupAt.below().east(2)).is(Blocks.MOSS_BLOCK), "a green of moss round it");
        for (net.minecraft.world.entity.Entity e : level.getEntitiesOfClass(GolfBallEntity.class, new net.minecraft.world.phys.AABB(tee).inflate(80))) e.discard();
        // A putt from three blocks short, on the line.
        Vec3 cup = GolfHoleBlock.cup(cupAt.below());
        Vec3 from = new Vec3(cup.x, cupAt.getY(), cup.z + 3.0);
        GolfBallEntity ball = GolfBallEntity.setDown(level, from.x, from.y + 0.01, from.z, new ItemStack(SportsItems.GOLF_BALL.get()), UUID.randomUUID(), null);
        helper.assertTrue(ball != null, "a ball on the green");
        int holed0 = Golf.holedForTests;
        helper.runAtTickTime(helper.getTick() + 5, () -> ball.struck(Aim.Club.PUTTER, Aim.puttPower(3.0, 0.3), Math.atan2(cup.z - from.z, cup.x - from.x), 0.0, null));
        final long t0 = helper.getTick();
        helper.onEachTick(() -> {
            long t = helper.getTick() - t0;
            if (t <= 120 && t % 2 == 0) Kit.log(String.format(java.util.Locale.ROOT, "ss05d t%d ball %.3f %.3f %.3f going %.3f %.3f %.3f%s", t,
                ball.getX() - cup.x, ball.getY() - cupAt.getY(), ball.getZ() - cup.z, ball.getDeltaMovement().x, ball.getDeltaMovement().y,
                ball.getDeltaMovement().z, ball.isAlive() ? "" : " (gone)"));
            if (Golf.holedForTests > holed0) {
                Kit.log("ss05d holed from three blocks: the ball at " + ball.position());
                helper.succeed();
            }
        });
    }

    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "ss05e_kit_golf_course")
    public static void ss05e_kit_golf_course(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        final int x = 23_432_000;
        start(level, x, 160);
        BlockPos at = Kit.surface(level, x, Z);
        String said = SportsStage.place(level, VenueKitItem.Venue.GOLF_COURSE, at, Direction.SOUTH, null);
        BlockPos tee = SportsStageSurface(level, at);
        shot(level, "kit_golf_course", tee.relative(Direction.SOUTH, 66).relative(Direction.WEST, 56), 66, 72);
        int cups = 0, flags = 0, par = 0;
        for (Golf.Hole h : SportsStage.course(tee, Direction.SOUTH)) {
            if (level.getBlockState(h.cup.below()).getBlock() instanceof GolfHoleBlock) cups++;
            if (level.getBlockState(h.cup).getBlock() instanceof GolfFlagBlock) flags++;
            par += h.par;
        }
        Kit.log("ss05e " + said + " cups " + cups + ", flags " + flags + ", par " + par);
        helper.assertTrue(cups == 9 && flags == 9, "nine cups and nine flags: " + cups + ", " + flags);
        helper.assertTrue(par == 31, "par thirty-one: " + par);
        helper.succeed();
    }

    // ============================================================ ss06: a player's team

    @GameTest(template = EMPTY, timeoutTicks = 2400, batch = "ss06_player_team")
    public static void ss06_player_team(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        final int x = 23_436_000;
        start(level, x, 48);
        BlockPos heart = flat(level, x, Z, 40, 40);
        morning(level);
        List<VillageFolkEntity> folk = raise(helper, level, heart, 9);
        UUID id = folk.get(0).ownerId();
        Villages.Village v = Villages.get(id);
        Ledger.Building b = Pitch.putUp(level, id, heart.offset(0, 0, 24), Direction.NORTH);
        Pitch.linesNow(level, b);
        chestAt(level, heart.offset(3, 0, -3), new ItemStack(LeisureItems.LEATHER_FOOTBALL.get()));
        ServerPlayer p = helper.makeMockServerPlayerInLevel();
        p.teleportTo(heart.getX() + 0.5, heart.getY(), heart.getZ() + 2.5);
        SportTeams.act(p, "create|The Rovers|" + 0x2E8B3A + "|football");
        SportTeams.Team team = SportTeams.teamOf(p.getUUID());
        helper.assertTrue(team != null && team.name.equals("The Rovers"), "the team started");
        // Two friends asked on; one stranger says no.
        for (int i = 1; i <= 3; i++) {
            if (i < 3) folk.get(i).persona().feelFor(p.getUUID(), p.getName().getString(), 30);
            SportTeams.act(p, "folk|" + folk.get(i).getUUID());
        }
        Kit.log("ss06 the team: " + team.members.size() + " (" + team.record() + ")");
        helper.assertTrue(team.members.size() == 3, "the two friends on, the stranger not: " + team.members.size());
        SportTeams.act(p, "pos|" + folk.get(1).getUUID() + "|Keeper|1");
        helper.assertTrue("Keeper".equals(team.member(folk.get(1).getUUID()).position), "a keeper picked");
        // The other side: a town's end with folk enough in it.
        java.util.Map<String, Integer> ends = new java.util.HashMap<>();
        for (int i = 3; i < folk.size(); i++) ends.merge(Football.teamOf(folk.get(i)), 1, Integer::sum);
        String end = ends.entrySet().stream().max(java.util.Map.Entry.comparingByValue()).get().getKey();
        Football.quickForTests(true);
        String said = SportTeams.challenge(p, SportTeams.townTeam(id, end).id, "football");
        Kit.log("ss06 the challenge to " + end + ": " + said);
        helper.assertTrue(Football.on(id), "the match on: " + said);
        helper.onEachTick(() -> {
            long t = helper.getTick();
            if (t == 20) Football.kickOffForTests(level, id);
            if (Football.on(id)) return;
            Kit.log("ss06 over: " + Football.lastForTests(id) + "; the team: " + team.record() + " " + team.results);
            Football.quickForTests(false);
            helper.assertTrue(team.played == 1, "the result on the team's record: " + team.record());
            helper.assertTrue(!team.results.isEmpty() && team.results.get(0).contains("against"), "and in its results");
            helper.succeed();
        });
    }

    // ============================================================ ss07: the grounds by the town's size, age and coin

    @GameTest(template = EMPTY, timeoutTicks = 600, batch = "ss07_grounds")
    public static void ss07_grounds(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        final int x = 23_440_000;
        start(level, x, 48);
        BlockPos heart = flat(level, x, Z, 40, 40);
        morning(level);
        VillageFolkEntity first = VillageFolkSpawnerBlock.raise(level, heart, 0.0F);
        UUID id = first.ownerId();
        Villages.Village v = Villages.get(id);
        Villages.ageForTests(id, Villages.Age.STONE);
        int coins0 = Ledger.coins(id);
        if (coins0 < 45) Ledger.addCoins(id, 45 - coins0);
        helper.assertTrue(SportVenues.courtWanted(id, 30) && !SportVenues.courtWanted(id, 29), "a court wanted at thirty, in stone, with forty coins");
        helper.assertTrue(!FullPitch.wanted(id, 80), "no full pitch in stone");
        Villages.ageForTests(id, Villages.Age.IRON);
        helper.assertTrue(!FullPitch.wanted(id, 80), "no full pitch before the cage");
        Pitch.putUp(level, id, heart.offset(-24, 0, 24), Direction.NORTH);
        if (Ledger.coins(id) < 160) Ledger.addCoins(id, 160 - Ledger.coins(id));
        helper.assertTrue(FullPitch.wanted(id, 60) && !FullPitch.wanted(id, 59), "the full pitch wanted at sixty, in iron, with the cage and the coin");
        helper.assertTrue(Golf.holesWanted(id, 140) == 0, "no golf course without wealthy folk to play it");
        // The court laid out of the stores, by the town's hands.
        BlockPos anchor = heart.offset(16, 0, 20);
        Ledger.built(id, SportVenues.COURT, anchor, Direction.NORTH);
        chestAt(level, heart.offset(3, 0, -3), new ItemStack(Items.SMOOTH_STONE, 64), new ItemStack(Items.SMOOTH_STONE, 64), new ItemStack(Items.SMOOTH_STONE, 64),
            new ItemStack(Items.SMOOTH_STONE, 64), new ItemStack(Items.WHITE_WOOL, 64), new ItemStack(Items.WHITE_WOOL, 64), new ItemStack(Items.DIRT, 64),
            new ItemStack(Items.OAK_FENCE, 8), new ItemStack(SportsItems.HOOP_ITEM.get(), 2));
        chestAt(level, heart.offset(5, 0, -3), new ItemStack(Items.WHITE_WOOL, 64), new ItemStack(Items.DIRT, 64));
        int stone0 = stock(level, id, Items.SMOOTH_STONE), hoops0 = stock(level, id, SportsItems.HOOP_ITEM.get());
        TownJobs.instantForTests(true);
        List<String> did = new ArrayList<>();
        String done;
        SportVenues.Plan plan = SportVenues.court(anchor, Direction.NORTH);
        while (did.size() < 400 && (done = SportVenues.lay(level, v, plan, "the basketball court", 32)) != null) did.add(done);
        TownJobs.instantForTests(false);
        int[] p = SportVenues.progress(level, plan);
        int stone1 = stock(level, id, Items.SMOOTH_STONE), hoops1 = stock(level, id, SportsItems.HOOP_ITEM.get());
        Kit.log("ss07 the court laid in " + did.size() + " visits: " + p[0] + " of " + p[1] + "; smooth stone " + stone0 + " -> " + stone1 + ", hoops "
            + hoops0 + " -> " + hoops1 + "; " + Basketball.status(level, id));
        helper.assertTrue(p[0] == p[1], "every cell laid: " + p[0] + " of " + p[1]);
        helper.assertTrue(Basketball.ready(level, new Ledger.Building(SportVenues.COURT, anchor, Direction.NORTH)), "its hoops up");
        helper.assertTrue(stone0 - stone1 > 100 && hoops0 - hoops1 == 2, "out of the stores: the floor's stone and the two hoops");
        helper.succeed();
    }
}
