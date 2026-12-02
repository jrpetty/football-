package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.block.VillageFolkSpawnerBlock;
import com.jrpetty.mcassistant.entity.AssistantEntity;
import com.jrpetty.mcassistant.entity.AssistantEntity.StationTask;
import com.jrpetty.mcassistant.entity.Blink;
import com.jrpetty.mcassistant.entity.CrimeBoard;
import com.jrpetty.mcassistant.entity.Detective;
import com.jrpetty.mcassistant.entity.FolkTalk;
import com.jrpetty.mcassistant.entity.Mystery;
import com.jrpetty.mcassistant.entity.PlayerLaw;
import com.jrpetty.mcassistant.entity.Police;
import com.jrpetty.mcassistant.entity.TalkTopic;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.jrpetty.mcassistant.entity.Villages;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * [crimefix-b] Regression tests for the crime audit's law, badge, arrest, talk and line findings (B2, B5, B6, C2-C5, C9,
 * C10): each turns one of the audit's probes (CrimeAuditGameTests, branch crimeaudit) round, and passes when the fault is
 * gone. Ground: x 19900000 to 19999999, z 78300.
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class CrimeFixBGameTests {

    private static final String EMPTY = "empty";
    private static final int Z = 78300;

    // ------------------------------------------------------------------ the ground and the town (as the audit's probes)

    private static BlockPos flat(ServerLevel level, int cx, int cz, int r) {
        int y = Kit.surface(level, cx, cz).getY();
        for (int x = cx - r; x <= cx + r; x++) {
            for (int z = cz - r; z <= cz + r; z++) {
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

    private static void at(ServerLevel level, long hour) {
        level.setDayTime((level.getDayTime() / 24000L + 1) * 24000L + hour);
        level.updateSkyBrightness();
        level.setWeatherParameters(6000, 0, false, false);
    }

    private static List<VillageFolkEntity> town(GameTestHelper helper, ServerLevel level, BlockPos heart, int n) {
        List<VillageFolkEntity> out = new ArrayList<>();
        StationTask[] trades = { StationTask.FARM, StationTask.SMITH, StationTask.MINE, StationTask.COOK, StationTask.FISH, StationTask.WOOD,
            StationTask.TAILOR, StationTask.FARM, StationTask.SHOP, StationTask.BREW };
        for (int i = 0; i < n; i++) {
            double a = i * Math.PI * 2 / n;
            BlockPos p = heart.offset((int) Math.round(Math.cos(a) * 9), 0, (int) Math.round(Math.sin(a) * 9));
            VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, p, 0.0F);
            helper.assertTrue(f != null, "raised folk " + i);
            f.setJob(trades[i % trades.length]);
            out.add(f);
        }
        return out;
    }

    private static void still(VillageFolkEntity f, Direction looks) {
        f.setNoAi(true);
        f.setYRot(looks.toYRot());
        f.setYHeadRot(looks.toYRot());
        f.setYBodyRot(looks.toYRot());
    }

    private static void place(VillageFolkEntity f, BlockPos p) {
        f.moveTo(p.getX() + 0.5, p.getY(), p.getZ() + 0.5, f.getYRot(), 0.0F);
        f.getNavigation().stop();
    }

    private static void face(net.minecraft.world.entity.Entity f, net.minecraft.world.entity.Entity at) {
        double dx = at.getX() - f.getX(), dz = at.getZ() - f.getZ();
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        f.setYRot(yaw);
        f.setYHeadRot(yaw);
        if (f instanceof net.minecraft.world.entity.LivingEntity l) l.setYBodyRot(yaw);
        f.setXRot(0);
    }

    private static void guard(VillageFolkEntity g) {
        g.setJob(StationTask.GUARD);
        g.setWorkZone(com.jrpetty.mcassistant.entity.WorkZone.around(g.blockPosition(), 8, com.jrpetty.mcassistant.entity.WorkZone.DEFAULT_DEPTH));
        g.keepTradeForTests();
        g.setShift(AssistantEntity.Shift.ALWAYS);
    }

    private static void start(ServerLevel level, int x, int r) {
        Kit.reset(level);
        Kit.hold(level, x, Z, r);
        Kit.prepare(level, x, Z, r);
        Detective.standDownForTests(true);
    }

    /** A sworn special constable with the town's badge in hand (sworn as the operators' staging command does it). */
    private static ServerPlayer constable(GameTestHelper helper, ServerLevel level, UUID village, BlockPos at) {
        Kit.noLeftoverPlayers(level);
        ServerPlayer p = helper.makeMockServerPlayerInLevel();
        p.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        level.getServer().getCommands().performPrefixedCommand(level.getServer().createCommandSourceStack().withPermission(4).withSuppressedOutput(),
            "village crime mystery swear " + p.getName().getString());
        helper.assertTrue(PlayerLaw.swornForTests(village, p.getUUID()), "the player is sworn in");
        ItemStack badge = Detective.badgeForTests(village, p.getName().getString());
        p.getInventory().setItem(p.getInventory().selected, badge);
        return p;
    }

    private static int badgesOf(ServerPlayer p, UUID village) {
        int n = 0;
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
            ItemStack s = p.getInventory().getItem(i);
            if (!s.isEmpty() && village.equals(PlayerLaw.badgeTownForTests(s))) n++;
        }
        return n;
    }

    // ============================================================ cfb01 (B6, from ca02): struck off is struck off

    /**
     * Three false accusations by a special constable: the badge goes back to the stores (not left in the pack), the town no
     * longer counts the player as police (no search, no police talk), a fourth false accusation still counts as a strike but
     * names nobody on the case, and a guard won't swear the player in again yet.
     */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "cfb01_revoked")
    public static void cfb01_revoked(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        final int x = 19900000;
        start(level, x, 40);
        Police.standDownForTests(false);
        BlockPos heart = flat(level, x, Z, 30);
        at(level, 3000L);
        List<VillageFolkEntity> folk = town(helper, level, heart, 8);
        for (VillageFolkEntity f : folk) still(f, Direction.NORTH);
        VillageFolkEntity victim = folk.get(0), culprit = folk.get(1), g = folk.get(7);
        guard(g);
        victim.earn(15);
        UUID village = victim.ownerId();
        helper.runAtTickTime(20, () -> {
            ServerPlayer p = constable(helper, level, village, heart);
            helper.assertTrue(badgesOf(p, village) >= 1, "a badge carried to start with: " + badgesOf(p, village));
            Mystery m = Detective.commitForTests(level, culprit, Mystery.Kind.PICKPOCKET, victim, null);
            Detective.reportForTests(level, m);
            for (int i = 2; i <= 4; i++) Kit.log("cfb01 accuse " + folk.get(i).displayNameCap() + ": " + Detective.accuseForTests(level, folk.get(i), p, m));
            boolean sworn = PlayerLaw.swornForTests(village, p.getUUID());
            boolean police = Detective.policeForTests(village, p);
            String flags = Detective.contextFlags(folk.get(5), p);
            String search = Detective.searchForTests(folk.get(5), p);
            Kit.log("cfb01 after 3 strikes: sworn=" + sworn + " police=" + police + " badges=" + badgesOf(p, village) + " flags='" + flags + "' search='" + search + "'");
            helper.assertTrue(!sworn, "struck off");
            helper.assertTrue(badgesOf(p, village) == 0, "the badge is taken back out of the pack");
            helper.assertTrue(!police, "no longer police");
            helper.assertTrue(!flags.contains("police"), "no police options in the talk menu: " + flags);
            helper.assertTrue(!Detective.searchingForTests(p.getUUID()), "no search begun: " + search);
            UUID before = m.accused();
            String fourth = Detective.accuseForTests(level, folk.get(6), p, m);
            int strikes = Detective.playerForTests(p.getUUID()).getInt("strikes:" + village);
            Kit.log("cfb01 4th accusation: " + fourth + "; strikes " + strikes + "; accused " + m.accused());
            helper.assertTrue(strikes == 4, "the fourth still counts: " + strikes);
            helper.assertTrue(!folk.get(6).getUUID().equals(m.accused()) && java.util.Objects.equals(before, m.accused()),
                "and it names nobody on the case");
            p.moveTo(g.getX() + 1.5, g.getY(), g.getZ());
            String swear = PlayerLaw.swearForTests(g, p);
            Kit.log("cfb01 swear me in: " + swear);
            helper.assertTrue(!PlayerLaw.swornForTests(village, p.getUUID()) && swear.contains("day"), "not sworn again yet, and told how long: " + swear);
            helper.succeed();
        });
    }

    // ============================================================ cfb02 (B2, from ca03): no innocent taken in on a badge

    /** A constable shows its badge to the innocent it accused: refused plainly, nobody led off, no custody, and the price paid. */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "cfb02_wrong_arrest")
    public static void cfb02_wrong_arrest(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        final int x = 19910000;
        start(level, x, 50);
        Police.standDownForTests(false);
        BlockPos heart = flat(level, x, Z, 40);
        at(level, 3000L);
        List<VillageFolkEntity> folk = town(helper, level, heart, 7);
        for (VillageFolkEntity f : folk) still(f, Direction.NORTH);
        VillageFolkEntity victim = folk.get(0), culprit = folk.get(1), innocent = folk.get(3);
        victim.earn(15);
        UUID village = victim.ownerId();
        helper.runAtTickTime(20, () -> {
            ServerPlayer p = constable(helper, level, village, heart);
            Mystery m = Detective.commitForTests(level, culprit, Mystery.Kind.PICKPOCKET, victim, null);
            Detective.reportForTests(level, m);
            Kit.log("cfb02 accuse: " + Detective.accuseForTests(level, innocent, p, m));
            helper.assertTrue(innocent.getUUID().equals(m.accused()), "the innocent is the case's suspect");
            place(innocent, heart.offset(2, 0, 0));
            p.moveTo(heart.getX() + 3.5, heart.getY(), heart.getZ() + 0.5);
            String said = PlayerLaw.badgeArrestForTests(level, p, innocent, p.getMainHandItem());
            Kit.log("cfb02 badge: " + said + " | task " + Police.taskForTests(innocent) + " custody " + Police.custodyRecordForTests(innocent));
            helper.assertTrue(said != null && !said.contains("You've arrested") && said.contains("won't"), "refused, and said so: " + said);
            helper.assertTrue(!Police.taskForTests(innocent).toLowerCase().contains("led"), "not led off: " + Police.taskForTests(innocent));
            helper.assertTrue(Police.custodyRecordForTests(innocent).isEmpty(), "no custody");
            int owed = Detective.playerForTests(p.getUUID()).getCompound("owe").getInt(innocent.getStringUUID());
            helper.assertTrue(owed == 10, "compensation owed: " + owed);
            helper.assertTrue(m.accused() == null, "the case's suspect cleared");
            helper.succeed();
        });
    }

    // ============================================================ cfb03 (B2): a badge arrest always has an end

    /** The guilty, arrested on a constable's badge on a detective case and handed to a guard: its custody has an end. */
    @GameTest(template = EMPTY, timeoutTicks = 3000, batch = "cfb03_badge_end")
    public static void cfb03_badge_end(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        final int x = 19920000;
        start(level, x, 50);
        Police.standDownForTests(false);
        BlockPos heart = flat(level, x, Z, 40);
        at(level, 3000L);
        List<VillageFolkEntity> folk = town(helper, level, heart, 7);
        for (VillageFolkEntity f : folk) still(f, Direction.NORTH);
        VillageFolkEntity victim = folk.get(0), culprit = folk.get(1), g = folk.get(6);
        victim.earn(15);
        UUID village = victim.ownerId();
        helper.runAtTickTime(10, () -> Police.watchHouseForTests(level, Villages.get(village), heart.offset(14, 0, -16)));
        helper.runAtTickTime(20, () -> {
            ServerPlayer p = constable(helper, level, village, heart);
            Mystery m = Detective.commitForTests(level, culprit, Mystery.Kind.PICKPOCKET, victim, null);
            Detective.reportForTests(level, m);
            Kit.log("cfb03 accuse: " + Detective.accuseForTests(level, culprit, p, m) + " -> accused " + m.accused());
            helper.assertTrue(culprit.getUUID().equals(m.accused()), "the culprit is named");
            place(culprit, heart.offset(2, 0, 0));
            p.moveTo(heart.getX() + 3.5, heart.getY(), heart.getZ() + 0.5);
            String said = PlayerLaw.badgeArrestForTests(level, p, culprit, p.getMainHandItem());
            Kit.log("cfb03 badge: " + said);
            helper.assertTrue(said != null && said.contains("You've arrested"), "the arrest goes ahead: " + said);
            guard(g);
            place(g, heart.offset(4, 0, 1));
            g.setNoAi(false);
            culprit.setNoAi(false);
        });
        helper.onEachTick(() -> {
            if (helper.getTick() < 25) return;
            CompoundTag c = Police.custodyRecordForTests(culprit);
            if (c.isEmpty()) {
                if (helper.getTick() > 2900) helper.fail("never handed over: task " + Police.taskForTests(culprit));
                return;
            }
            Kit.log("cfb03 custody: " + c);
            helper.assertTrue(c.getInt("case") > 0 || c.getLong("until") > 0, "custody with an end or a case: " + c);
            helper.succeed();
        });
    }

    // ============================================================ cfb04 (B2): the safety net

    /** Held in a cell with no case and no end (as nothing should be now): a day on, the watch lets it go. */
    @GameTest(template = EMPTY, timeoutTicks = 4000, batch = "cfb04_safety_net")
    public static void cfb04_safety_net(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        final int x = 19930000;
        start(level, x, 50);
        Police.standDownForTests(false);
        BlockPos heart = flat(level, x, Z, 40);
        at(level, 3000L);
        List<VillageFolkEntity> folk = town(helper, level, heart, 6);
        for (VillageFolkEntity f : folk) still(f, Direction.NORTH);
        VillageFolkEntity f = folk.get(2), g = folk.get(5);
        UUID village = f.ownerId();
        long[] cellAt = { -1 };
        helper.runAtTickTime(10, () -> Police.watchHouseForTests(level, Villages.get(village), heart.offset(14, 0, -16)));
        helper.runAtTickTime(20, () -> {
            guard(g);
            place(g, heart.offset(1, 0, 0));
            place(f, heart);
            g.setNoAi(false);
            f.setNoAi(false);
            helper.assertTrue(Police.arrestForTests(level, g, f, 0, "nothing in particular"), "taken in");
            CompoundTag rec = Police.custodyRecordForTests(f);
            helper.assertTrue(rec.getLong("until") > 0, "an arrest with no case is given an end: " + rec);
            PlayerLaw.foreverForTests(f);                                    // as an old save could hold it: no case, no end
        });
        helper.onEachTick(() -> {
            long t = helper.getTick();
            if (t < 25) return;
            String state = Police.custodyForTests(f);
            if (cellAt[0] < 0 && "CELL".equals(state)) {
                cellAt[0] = t;
                Kit.log("cfb04 in the cell at tick " + t + ": " + Police.custodyRecordForTests(f));
                level.setDayTime(level.getDayTime() + 24000L * 2);
            }
            if (cellAt[0] > 0 && state.isEmpty()) {
                Kit.log("cfb04 let go " + (t - cellAt[0]) + " ticks after the clock went on");
                helper.succeed();
                return;
            }
            if (cellAt[0] > 0 && t - cellAt[0] > 400) helper.fail("still held two days on: " + state + " " + Police.custodyRecordForTests(f));
            if (t > 3900) helper.fail("never in a cell: " + state + " " + Police.custodyRecordForTests(f));
        });
    }

    // ============================================================ cfb05 (C3, from ca04): asleep is asleep

    /** A sleeping culprit, questioned and pressed: it answers with sleep, and confesses nothing. */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "cfb05_asleep")
    public static void cfb05_asleep(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        final int x = 19940000;
        start(level, x, 40);
        BlockPos heart = flat(level, x, Z, 30);
        at(level, 3000L);
        List<VillageFolkEntity> folk = town(helper, level, heart, 6);
        for (VillageFolkEntity f : folk) still(f, Direction.NORTH);
        VillageFolkEntity victim = folk.get(0), culprit = folk.get(1);
        victim.earn(15);
        ServerPlayer p = helper.makeMockServerPlayerInLevel();
        helper.runAtTickTime(20, () -> {
            Mystery m = Detective.commitForTests(level, culprit, Mystery.Kind.PICKPOCKET, victim, null);
            Detective.reportForTests(level, m);
            p.moveTo(culprit.getX() + 1.5, culprit.getY(), culprit.getZ());
            culprit.startSleeping(culprit.blockPosition());
            helper.assertTrue(culprit.isSleeping(), "asleep");
            String where = FolkTalk.answer(culprit, p, TalkTopic.SAY, "Where were you when it happened?");
            String p1 = FolkTalk.answer(culprit, p, TalkTopic.SAY, "Come on. The truth, now.");
            String p2 = FolkTalk.answer(culprit, p, TalkTopic.SAY, "Come on. The truth, now.");
            String p3 = FolkTalk.answer(culprit, p, TalkTopic.SAY, "Come on. The truth, now.");
            Kit.log("cfb05 where: " + where + " | press: " + p1 + " / " + p2 + " / " + p3 + " | confessed " + m.confessed());
            helper.assertTrue(!m.confessed(), "no confession in its sleep");
            for (String s : new String[]{ where, p1, p2, p3 }) {
                String low = s.toLowerCase();
                helper.assertTrue(low.contains("zzz") || low.contains("sleep") || low.contains("snore") || low.contains("morning") || low.contains("night")
                    || low.contains("daylight") || low.contains("not now") || low.contains("not... now"), "a sleeper's answer: " + s);
            }
            helper.succeed();
        });
    }

    // ============================================================ cfb06 (C2, from ca06): reporting what you saw

    /** The player sees an assault; "I want to report a crime" to a guard takes its statement on the case. */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "cfb06_report_seen")
    public static void cfb06_report_seen(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        final int x = 19950000;
        start(level, x, 40);
        Police.standDownForTests(false);
        BlockPos heart = flat(level, x, Z, 30);
        at(level, 3000L);
        List<VillageFolkEntity> folk = town(helper, level, heart, 6);
        for (VillageFolkEntity f : folk) still(f, Direction.NORTH);
        VillageFolkEntity victim = folk.get(0), culprit = folk.get(1), g = folk.get(5);
        guard(g);
        still(g, Direction.SOUTH);
        place(victim, heart);
        place(culprit, heart.offset(1, 0, 0));
        ServerPlayer p = helper.makeMockServerPlayerInLevel();
        helper.runAtTickTime(20, () -> {
            p.teleportTo(level, heart.getX() + 5.5, heart.getY(), heart.getZ() + 0.5, 90F, 0F);
            face(p, culprit);
            Mystery m = Detective.commitForTests(level, culprit, Mystery.Kind.ASSAULT, victim, null);
            helper.assertTrue(PlayerLaw.sawForTests(m, p.getUUID()), "the player saw it");
            String said = FolkTalk.answer(g, p, TalkTopic.SAY, "I want to report a crime");
            boolean noted = m.notes().stream().anyMatch(n -> n.text.startsWith("Statement from " + p.getName().getString()));
            Kit.log("cfb06 guard: " + said + " | statement noted " + noted);
            helper.assertTrue(!said.contains("Nothing on the books"), "the guard knows what the player saw: " + said);
            helper.assertTrue(said.contains("Case " + m.id) || said.contains("case " + m.id), "and names the case: " + said);
            helper.assertTrue(noted, "the statement is on the case");
            String again = FolkTalk.answer(g, p, TalkTopic.SAY, "I want to report a crime");
            long statements = m.notes().stream().filter(n -> n.text.startsWith("Statement from " + p.getName().getString())).count();
            Kit.log("cfb06 again: " + again + " | statements " + statements);
            helper.assertTrue(statements == 1, "taken down once");
            helper.succeed();
        });
    }

    // ============================================================ cfb07 (C4, from ca07): no clue held by a child

    /** A child sees an assault: no sighting is written for it, and no clue is left in its keeping. */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "cfb07_child")
    public static void cfb07_child(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        final int x = 19960000;
        start(level, x, 40);
        BlockPos heart = flat(level, x, Z, 30);
        at(level, 3000L);
        List<VillageFolkEntity> folk = town(helper, level, heart, 6);
        for (VillageFolkEntity f : folk) still(f, Direction.NORTH);
        VillageFolkEntity victim = folk.get(0), culprit = folk.get(1), kid = folk.get(2);
        kid.setChild(true);
        place(victim, heart);
        place(culprit, heart.offset(1, 0, 0));
        place(kid, heart.offset(6, 0, 0));
        face(kid, culprit);
        helper.runAtTickTime(20, () -> {
            Mystery m = Detective.commitForTests(level, culprit, Mystery.Kind.ASSAULT, victim, null);
            boolean saw = m.sightings().stream().anyMatch(s -> s.who.equals(kid.getUUID()));
            boolean holds = m.clues().stream().anyMatch(c -> kid.getUUID().equals(c.holder));
            Kit.log("cfb07 child sighting " + saw + ", holds a clue " + holds + "; sightings " + m.sightings().stream().map(s -> s.name).toList());
            helper.assertTrue(!saw && !holds, "no child's sighting, and no clue nobody can collect");
            helper.succeed();
        });
    }

    // ============================================================ cfb08 (B5, from ca08): a folk murder is a detective murder

    /**
     * Justice's brawl, then the witness "silenced": not struck dead from thirty blocks. The assailant plans it, walks over,
     * and does it; a detective murder case opens with the assailant its culprit, and the body describes a wound, never a name.
     */
    @GameTest(template = EMPTY, timeoutTicks = 2400, batch = "cfb08_silenced")
    public static void cfb08_silenced(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        final int x = 19970000;
        start(level, x, 50);
        BlockPos heart = flat(level, x, Z, 40);
        at(level, 3000L);
        List<VillageFolkEntity> folk = town(helper, level, heart, 6);
        for (VillageFolkEntity f : folk) still(f, Direction.NORTH);
        VillageFolkEntity attacker = folk.get(0), victim = folk.get(1), witness = folk.get(2);
        Villages.Village[] vv = { null };
        helper.runAtTickTime(20, () -> {
            try {
                Villages.Village v = Villages.get(attacker.ownerId());
                vv[0] = v;
                Class<?> fc = Class.forName("com.jrpetty.mcassistant.entity.FolkCrimes");
                java.lang.reflect.Method brawl = fc.getDeclaredMethod("brawl", ServerLevel.class, Villages.Village.class, VillageFolkEntity.class, VillageFolkEntity.class);
                brawl.setAccessible(true);
                com.jrpetty.mcassistant.entity.Justice.JCase c = (com.jrpetty.mcassistant.entity.Justice.JCase) brawl.invoke(null, level, v, attacker, victim);
                helper.assertTrue(c != null, "a brawl");
                com.jrpetty.mcassistant.entity.Justice.Wit w = null;
                java.lang.reflect.Field wf = c.getClass().getDeclaredField("witnesses");
                wf.setAccessible(true);
                for (Object o : (List<?>) wf.get(c)) {
                    com.jrpetty.mcassistant.entity.Justice.Wit ww = (com.jrpetty.mcassistant.entity.Justice.Wit) o;
                    if (ww.id.equals(witness.getUUID())) w = ww;
                }
                helper.assertTrue(w != null, "the witness saw the brawl");
                place(witness, heart.offset(28, 0, 0));
                java.lang.reflect.Method silence = fc.getDeclaredMethod("silence", ServerLevel.class, Villages.Village.class, VillageFolkEntity.class,
                    com.jrpetty.mcassistant.entity.Justice.Wit.class);
                silence.setAccessible(true);
                silence.invoke(null, level, v, attacker, w);
                String plan = PlayerLaw.planForTests(attacker.getUUID());
                Kit.log("cfb08 after silence: witness alive " + witness.isAlive() + ", " + (int) witness.distanceTo(attacker) + " blocks off; plan '" + plan + "'");
                helper.assertTrue(witness.isAlive(), "nobody struck dead from afar");
                helper.assertTrue(plan.startsWith("MURDER " + witness.getUUID()), "the assailant means to go to it: " + plan);
                attacker.setNoAi(false);
            } catch (ReflectiveOperationException e) {
                helper.fail("reflection: " + e);
            }
        });
        helper.onEachTick(() -> {
            long t = helper.getTick();
            if (t < 25 || vv[0] == null) return;
            if (t % 200 == 0) Kit.log("cfb08 tick " + t + ": attacker " + (int) attacker.distanceTo(witness) + " blocks from the witness, alive " + witness.isAlive());
            if (witness.isAlive()) {
                if (t > 2300) helper.fail("never went to the witness: " + (int) attacker.distanceTo(witness) + " blocks; plan " + PlayerLaw.planForTests(attacker.getUUID()));
                return;
            }
            Mystery m = null;
            for (Mystery o : Detective.casesForTests(vv[0].id())) if (o.kind == Mystery.Kind.MURDER) m = o;
            List<com.jrpetty.mcassistant.entity.BodyEntity> bodies = com.jrpetty.mcassistant.entity.Bodies.near(level, witness.blockPosition(), 4);
            String cause = bodies.isEmpty() ? "(no body)" : com.jrpetty.mcassistant.entity.Bodies.causeForTests(bodies.get(0));
            Kit.log("cfb08 dead at tick " + t + ", " + String.format("%.1f", attacker.distanceTo(witness)) + " blocks from the attacker; case "
                + (m == null ? "none" : m.id + " culprit " + m.culpritName()) + "; cause '" + cause + "'");
            helper.assertTrue(m != null && attacker.getUUID().equals(m.culprit()), "a detective murder case, the assailant its culprit");
            helper.assertTrue(attacker.distanceTo(witness) < 6, "done close to");
            helper.assertTrue(!cause.contains(attacker.displayNameCap()) && !cause.contains("struck down by"), "the body names nobody: " + cause);
            helper.succeed();
        });
    }

    // ============================================================ cfb09 (C9): never deleted

    /** A case's thing carried at a restart, the culprit's chest full: put away elsewhere near the house, not destroyed. */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "cfb09_stash")
    public static void cfb09_stash(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        final int x = 19980000;
        start(level, x, 40);
        BlockPos heart = flat(level, x, Z, 30);
        at(level, 3000L);
        List<VillageFolkEntity> folk = town(helper, level, heart, 6);
        for (VillageFolkEntity f : folk) still(f, Direction.NORTH);
        VillageFolkEntity victim = folk.get(0), culprit = folk.get(1);
        helper.runAtTickTime(20, () -> {
            Mystery m = Detective.commitForTests(level, culprit, Mystery.Kind.ASSAULT, victim, null);
            BlockPos chest = heart.offset(0, 0, 4);
            level.setBlock(chest, Blocks.CHEST.defaultBlockState(), 3);
            helper.assertTrue(level.getBlockEntity(chest) instanceof Container, "a chest");
            Container c = (Container) level.getBlockEntity(chest);
            for (int i = 0; i < c.getContainerSize(); i++) c.setItem(i, new ItemStack(Items.DIRT, 64));
            BlockPos went = PlayerLaw.stashForTests(level, culprit, m, chest);
            Kit.log("cfb09 the cudgel went to " + (went == null ? "nowhere" : went.toShortString()) + " (the full chest at " + chest.toShortString()
                + "); in hand now " + culprit.getMainHandItem());
            helper.assertTrue(Detective.caseOfForTests(culprit.getMainHandItem()) != m.id, "out of its hand");
            helper.assertTrue(went != null && !went.equals(chest), "put away somewhere near the house, the chest being full");
            helper.succeed();
        });
    }

    // ============================================================ cfb10 (C5): the case it saw

    /**
     * A witness to an older assault, a newer theft elsewhere it knows nothing of: asked with no case in hand, it tells what it
     * saw of the assault (not "I didn't see a thing" about the newest); with the player on the theft, it says which case it means.
     */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "cfb10_which_case")
    public static void cfb10_which_case(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        final int x = 19990000;
        start(level, x, 50);
        BlockPos heart = flat(level, x, Z, 40);
        at(level, 3000L);
        List<VillageFolkEntity> folk = town(helper, level, heart, 8);
        for (VillageFolkEntity f : folk) still(f, Direction.NORTH);
        VillageFolkEntity victim = folk.get(0), culprit = folk.get(1), w = folk.get(2), victim2 = folk.get(4), thief = folk.get(5);
        place(victim, heart);
        place(culprit, heart.offset(1, 0, 0));
        place(w, heart.offset(5, 0, 0));
        face(w, culprit);
        victim2.earn(20);
        ServerPlayer p = helper.makeMockServerPlayerInLevel();
        helper.runAtTickTime(20, () -> {
            Mystery a = Detective.commitForTests(level, culprit, Mystery.Kind.ASSAULT, victim, null);
            helper.assertTrue(a.sightings().stream().anyMatch(s -> s.who.equals(w.getUUID())), "the witness saw the assault");
            Detective.reportForTests(level, a);
            place(victim2, heart.offset(-30, 0, 30));
            place(thief, heart.offset(-31, 0, 30));
            Mystery b = Detective.commitForTests(level, thief, Mystery.Kind.PICKPOCKET, victim2, null);
            Detective.reportForTests(level, b);
            helper.assertTrue(b.sightings().stream().noneMatch(s -> s.who.equals(w.getUUID())), "the witness knows nothing of the theft");
            Mystery.Clue held = null;
            for (Mystery.Clue c : a.clues()) if (w.getUUID().equals(c.holder)) held = c;
            p.moveTo(w.getX() + 1.5, w.getY(), w.getZ());
            String said = FolkTalk.answer(w, p, TalkTopic.SAY, "Did you see what happened?");
            Kit.log("cfb10 no case in hand: " + said + " | clue " + (held == null ? "none held" : held.found()));
            helper.assertTrue(!said.contains("didn't see a thing") && !said.contains("Nothing. I was"), "it tells what it saw: " + said);
            if (held != null) helper.assertTrue(held.found(), "and its clue is had");
            CompoundTag args = new CompoundTag();
            args.putInt("case", b.id);
            CrimeBoard.actForTests(p, "take", args);
            String on = FolkTalk.answer(w, p, TalkTopic.SAY, "Did you see what happened?");
            Kit.log("cfb10 on the theft: " + on);
            helper.assertTrue(on.contains("you mean"), "it says which case it means: " + on);
            helper.succeed();
        });
    }

    // ============================================================ cfb11 (B5): a player's kill, a wound not a name

    /** A player kills a folk with a sword: the body says what the wound is, not who. */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "cfb11_player_kill")
    public static void cfb11_player_kill(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        final int x = 19905000;
        start(level, x, 30);
        BlockPos heart = flat(level, x, Z, 20);
        at(level, 3000L);
        List<VillageFolkEntity> folk = town(helper, level, heart, 5);
        for (VillageFolkEntity f : folk) still(f, Direction.NORTH);
        VillageFolkEntity f = folk.get(0);
        helper.runAtTickTime(20, () -> {
            Kit.noLeftoverPlayers(level);
            ServerPlayer p = helper.makeMockServerPlayerInLevel();
            p.moveTo(f.getX() + 1.5, f.getY(), f.getZ());
            p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
            BlockPos where = f.blockPosition();
            f.hurt(level.damageSources().playerAttack(p), 1000.0F);
            List<com.jrpetty.mcassistant.entity.BodyEntity> bodies = com.jrpetty.mcassistant.entity.Bodies.near(level, where, 3);
            String cause = bodies.isEmpty() ? "(no body)" : com.jrpetty.mcassistant.entity.Bodies.causeForTests(bodies.get(0));
            Kit.log("cfb11 body cause: '" + cause + "'");
            helper.assertTrue(!bodies.isEmpty(), "a body");
            helper.assertTrue(!cause.contains(p.getGameProfile().getName()) && !cause.contains("struck down"), "no name: " + cause);
            helper.assertTrue(cause.contains("blade") || cause.contains("cut"), "a blade's wound: " + cause);
            helper.succeed();
        });
    }

    // ============================================================ cfb12 (C10): no prisoner put in its cell in sight

    /** A prisoner whose guard is gone, a player watching: it walks to its cell or waits; it is never put there in an instant. */
    @GameTest(template = EMPTY, timeoutTicks = 2000, batch = "cfb12_recover_seen")
    public static void cfb12_recover_seen(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        final int x = 19915000;
        start(level, x, 50);
        Police.standDownForTests(false);
        BlockPos heart = flat(level, x, Z, 40);
        at(level, 3000L);
        List<VillageFolkEntity> folk = town(helper, level, heart, 6);
        for (VillageFolkEntity f : folk) still(f, Direction.NORTH);
        VillageFolkEntity f = folk.get(2), g = folk.get(5);
        UUID village = f.ownerId();
        ServerPlayer[] pl = { null };
        double[] last = { Double.NaN, 0, 0 };
        double[] most = { 0 };
        helper.runAtTickTime(10, () -> Police.watchHouseForTests(level, Villages.get(village), heart.offset(14, 0, -16)));
        helper.runAtTickTime(20, () -> {
            Kit.noLeftoverPlayers(level);
            ServerPlayer p = helper.makeMockServerPlayerInLevel();
            p.moveTo(heart.getX() + 4.5, heart.getY(), heart.getZ() - 6.5);
            Blink.watchForTests(p);
            pl[0] = p;
            guard(g);
            place(g, heart.offset(1, 0, 0));
            place(f, heart);
            f.setNoAi(false);
            helper.assertTrue(Police.arrestForTests(level, g, f, 7, "a test of the recovery"), "taken in");
            g.discard();                                                     // its guard gone: the prisoner is on its own
        });
        helper.onEachTick(() -> {
            long t = helper.getTick();
            if (t < 25 || pl[0] == null) return;
            if (!Double.isNaN(last[0])) {
                double dx = f.getX() - last[0], dz = f.getZ() - last[2];
                most[0] = Math.max(most[0], Math.sqrt(dx * dx + dz * dz));
            }
            last[0] = f.getX();
            last[1] = f.getY();
            last[2] = f.getZ();
            if (t % 200 == 0) Kit.log("cfb12 tick " + t + ": " + Police.custodyForTests(f) + " at " + f.blockPosition().toShortString() + ", biggest step " + most[0]);
            if (t >= 1200) {
                String state = Police.custodyForTests(f);
                Blink.unwatchForTests(pl[0]);
                Kit.log("cfb12 end: " + state + ", biggest step in a tick " + String.format("%.2f", most[0]));
                helper.assertTrue(most[0] < 2.0, "never moved in an instant in sight: " + most[0]);
                helper.assertTrue(!state.isEmpty(), "still in the watch's keeping: " + state);
                helper.succeed();
            }
        });
    }
}
