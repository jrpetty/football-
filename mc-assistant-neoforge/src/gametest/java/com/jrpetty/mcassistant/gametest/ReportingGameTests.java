package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.block.VillageFolkSpawnerBlock;
import com.jrpetty.mcassistant.entity.AssistantEntity;
import com.jrpetty.mcassistant.entity.AssistantEntity.StationTask;
import com.jrpetty.mcassistant.entity.Blink;
import com.jrpetty.mcassistant.entity.Crime;
import com.jrpetty.mcassistant.entity.Detective;
import com.jrpetty.mcassistant.entity.Mystery;
import com.jrpetty.mcassistant.entity.PlayerLaw;
import com.jrpetty.mcassistant.entity.Police;
import com.jrpetty.mcassistant.entity.Reporting;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.jrpetty.mcassistant.entity.Villages;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

/**
 * [reporting] Folk walk up to the police to report a crime (Reporting): a witness walks to a guard and tells it; a victim
 * walks to a sworn player with the badge, and the player takes the report (the case is theirs, the statement on it); a
 * player who ignores them is left for the watch house desk; a murder's body is found by a real folk who walks to the
 * watch; the culprit never reports its own crime; a sleeper waits for the morning; and no folk is ever put anywhere in a
 * player's sight, only walked.
 *
 * <p>Each test has its own batch and its own ground: x 15800000 to 15899999, z 73000.
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class ReportingGameTests {

    private static final String EMPTY = "empty";
    private static final int Z = 73000;

    // ------------------------------------------------------------------ helpers

    private static void start(ServerLevel level, int x, int r) {
        Kit.reset(level);
        Police.standDownForTests(false);
        Kit.hold(level, x, Z, r);
        Kit.prepare(level, x, Z, r);
        Detective.standDownForTests(true);
    }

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

    private static void morning(ServerLevel level, long hour) {
        level.setDayTime((level.getDayTime() / 24000L + 1) * 24000L + hour);
        level.updateSkyBrightness();
        level.setWeatherParameters(6000, 0, false, false);
    }

    private static VillageFolkEntity folk(GameTestHelper helper, ServerLevel level, BlockPos at, String who) {
        VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, at, 0.0F);
        helper.assertTrue(f != null, "raised " + who);
        if (!f.isBaby() && f.stationTask() == StationTask.GUARD) f.setJob(StationTask.FARM);
        return f;
    }

    private static VillageFolkEntity guard(GameTestHelper helper, ServerLevel level, BlockPos at, String who) {
        VillageFolkEntity g = folk(helper, level, at, who);
        g.setJob(StationTask.GUARD);
        g.setWorkZone(com.jrpetty.mcassistant.entity.WorkZone.around(g.blockPosition(), 8, com.jrpetty.mcassistant.entity.WorkZone.DEFAULT_DEPTH));
        g.keepTradeForTests();
        g.setShift(AssistantEntity.Shift.ALWAYS);
        return g;
    }

    private static void at(VillageFolkEntity f, BlockPos p, Direction looks) {
        f.moveTo(p.getX() + 0.5, p.getY(), p.getZ() + 0.5, looks.toYRot(), 0.0F);
        f.setYHeadRot(looks.toYRot());
        f.setYBodyRot(looks.toYRot());
        f.getNavigation().stop();
    }

    /** A sworn special constable of the town, the badge in hand: a stand-in player who also counts as watching (Blink). */
    private static ServerPlayer constable(GameTestHelper helper, ServerLevel level, UUID village, BlockPos at) {
        Kit.noLeftoverPlayers(level);                                   // the swearing finds the player by its name: only this one
        ServerPlayer p = BlinkGameTests.watcher(helper, level, at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        // Sworn as the operators' staging command swears one (for the camera): the town's record and a badge.
        level.getServer().getCommands().performPrefixedCommand(level.getServer().createCommandSourceStack().withPermission(4).withSuppressedOutput(),
            "village crime mystery swear " + p.getName().getString());
        helper.assertTrue(PlayerLaw.swornForTests(village, p.getUUID()), "the player is sworn in");
        ItemStack badge = Detective.badgeForTests(village, p.getName().getString());
        p.getInventory().setItem(p.getInventory().selected, badge);
        return p;
    }

    private static boolean noted(int caseId, boolean mystery, String... parts) {
        for (String n : Reporting.notesForTests(caseId, mystery)) {
            boolean all = true;
            for (String part : parts) if (!n.contains(part)) { all = false; break; }
            if (all) return true;
        }
        return false;
    }

    private static void logNotes(String prefix, int caseId, boolean mystery) {
        for (String n : Reporting.notesForTests(caseId, mystery)) Kit.log(prefix + "   note: " + n);
    }

    private static void quiet(VillageFolkEntity f) {
        f.spend(f.purse());
        f.earn(12);
    }

    // ============================================================ rp01: a witness walks to a guard

    /**
     * A purse picked; a witness who saw it sets off to tell. The nearest of the watch is a guard two dozen blocks off (no
     * player of the watch about): it walks up to the guard, stops at talking distance, faces it and tells it, and the case
     * has it: "Wren walked up to Hob of the watch and reported it". A player watches all along: nobody jumps.
     */
    @GameTest(template = EMPTY, timeoutTicks = 1400, batch = "rp01_witness_guard")
    public static void rp01_witness_guard(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        final int x = 15800000;
        start(level, x, 48);
        BlockPos heart = flat(level, x, Z, 40);
        morning(level, 2500L);
        VillageFolkEntity victim = folk(helper, level, heart, "the victim");
        VillageFolkEntity culprit = folk(helper, level, heart.offset(-1, 0, 0), "the culprit");
        VillageFolkEntity witness = folk(helper, level, heart.offset(0, 0, 6), "the witness");
        VillageFolkEntity g = guard(helper, level, heart.offset(0, 0, -24), "the guard");
        quiet(victim);
        int[] id = { -1 };
        boolean[] culpritReported = { false };
        ServerPlayer[] eye = { null };
        helper.runAtTickTime(20, () -> {
            at(victim, heart, Direction.NORTH);
            at(culprit, heart.offset(-1, 0, 0), Direction.EAST);
            at(witness, heart.offset(0, 0, 6), Direction.SOUTH);
            at(g, heart.offset(0, 0, -24), Direction.NORTH);
            Mystery m = Detective.commitForTests(level, culprit, Mystery.Kind.PICKPOCKET, victim, null);
            helper.assertTrue(m != null, "the purse is picked");
            id[0] = m.id;
            eye[0] = BlinkGameTests.watcher(helper, level, heart.getX() + 12.5, heart.getY(), heart.getZ() - 8.5);
            Blink.reset();
            Blink.setOn(true);
            Reporting.beginForTests(witness, m.id, true, "witness");
            String to = Reporting.targetForTests(witness);
            Kit.log("rp01 case " + m.id + ": the witness sets off to " + to);
            helper.assertTrue(to.startsWith("guard:" + g.displayNameCap()), "the witness makes for the guard: " + to);
        });
        helper.onEachTick(() -> {
            long t = helper.getTick();
            if (id[0] < 0) return;
            if (Reporting.reportingForTests(culprit)) culpritReported[0] = true;
            if (t % 100 == 0) Kit.log("rp01 tick " + t + ": witness " + Reporting.targetForTests(witness) + ", " + String.format("%.1f", witness.distanceTo(g))
                + " from the guard; seen jumps " + Blink.seenJumps());
            if (noted(id[0], true, witness.displayNameCap() + " walked up to " + g.displayNameCap() + " of the watch and reported it")) {
                logNotes("rp01", id[0], true);
                double d = witness.distanceTo(g);
                long jumps = Blink.seenJumps();
                BlinkGameTests.letGo(level, eye[0]);
                helper.assertTrue(d <= 4.5, "it told the guard at talking distance: " + String.format("%.1f", d));
                helper.assertTrue(jumps == 0, "nobody jumped in the player's sight: " + jumps);
                helper.assertTrue(!culpritReported[0], "the culprit never reported it");
                helper.succeed();
                return;
            }
            if (t > 1300) {
                logNotes("rp01", id[0], true);
                BlinkGameTests.letGo(level, eye[0]);
                helper.fail("rp01 the witness never told the guard: " + Reporting.targetForTests(witness) + ", " + String.format("%.1f", witness.distanceTo(g)) + " off");
            }
        });
    }

    // ============================================================ rp02: a victim walks to a sworn player, who takes it

    /**
     * A purse picked and missed; no guard about, but a player sworn in as a special constable, badge in hand, eighteen
     * blocks off. The victim is told to be coming ("…is coming to you with a report"), walks up to the player, stops at
     * talking distance and reports; right-clicked, its report opens the talk screen with the three answers; asked, it says
     * only what it saw (nothing: it only missed its coins); "I'll take the report" makes the case the player's, its
     * statement goes on the case, and the notes have it all.
     */
    @GameTest(template = EMPTY, timeoutTicks = 1200, batch = "rp02_victim_player")
    public static void rp02_victim_player(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        final int x = 15820000;
        start(level, x, 48);
        BlockPos heart = flat(level, x, Z, 40);
        morning(level, 3000L);
        VillageFolkEntity victim = folk(helper, level, heart, "the victim");
        VillageFolkEntity culprit = folk(helper, level, heart.offset(-1, 0, 0), "the culprit");
        quiet(victim);
        UUID village = victim.ownerId();
        int[] id = { -1 };
        ServerPlayer[] you = { null };
        boolean[] culpritReported = { false }, done = { false };
        helper.runAtTickTime(20, () -> {
            at(victim, heart, Direction.NORTH);
            at(culprit, heart.offset(-1, 0, 0), Direction.EAST);
            you[0] = constable(helper, level, village, heart.offset(18, 0, 3));
            Mystery m = Detective.commitForTests(level, culprit, Mystery.Kind.PICKPOCKET, victim, null);
            helper.assertTrue(m != null, "the purse is picked");
            id[0] = m.id;
            at(culprit, heart.offset(-20, 0, -20), Direction.WEST);
            Blink.reset();
            Blink.setOn(true);
            Reporting.mysteryReportForTests(level, m, m.victimName);
            String to = Reporting.targetForTests(victim);
            Kit.log("rp02 case " + m.id + ": the victim sets off to " + to);
            helper.assertTrue(to.startsWith("player:" + you[0].getName().getString()), "the victim makes for the sworn player: " + to);
        });
        helper.onEachTick(() -> {
            long t = helper.getTick();
            if (id[0] < 0 || done[0]) return;
            ServerPlayer p = you[0];
            if (Reporting.reportingForTests(culprit)) culpritReported[0] = true;
            if (t % 100 == 0) Kit.log("rp02 tick " + t + ": victim " + Reporting.targetForTests(victim) + ", " + String.format("%.1f", victim.distanceTo(p)) + " from the player");
            if (Reporting.targetForTests(victim).endsWith(":1")) {
                done[0] = true;
                double d = victim.distanceTo(p);
                helper.assertTrue(d <= 4.0, "it stopped at talking distance: " + String.format("%.1f", d));
                helper.assertTrue(noted(id[0], true, victim.displayNameCap() + " walked up to " + p.getName().getString() + ", special constable,", "reported it"),
                    "the case has it: walked up to the player, a special constable");
                helper.assertTrue(Reporting.contextForTests(victim, p).contains("reporting"), "the talk screen offers the answers");
                String opened = Reporting.talkForTests(victim, p, null);
                Kit.log("rp02 right-clicked: " + opened);
                helper.assertTrue(opened != null && opened.endsWith("Will you take it?"), "right-clicked, its report: " + opened);
                String saw = Reporting.talkForTests(victim, p, "What did you see, exactly?");
                Kit.log("rp02 asked what it saw: " + saw);
                helper.assertTrue(saw != null && !saw.isBlank(), "it says what it saw");
                String took = Reporting.talkForTests(victim, p, "I'll take the report");
                Kit.log("rp02 took the report: " + took);
                Mystery m = Detective.caseForTests(id[0]);
                logNotes("rp02", id[0], true);
                helper.assertTrue(took != null && took.contains("your case"), "it's the player's case now: " + took);
                helper.assertTrue(p.getUUID().equals(m.investigator()), "the player is the investigator");
                helper.assertTrue(Detective.playerForTests(p.getUUID()).getInt("working") == m.id, "the player's questions go to it");
                helper.assertTrue(noted(id[0], true, "took the report from " + victim.displayNameCap()), "the case has it: the report taken");
                helper.assertTrue(noted(id[0], true, "Statement from " + victim.displayNameCap()), "its statement is on the case");
                helper.assertTrue(Reporting.targetForTests(victim).endsWith(":3") && Reporting.contextForTests(victim, p).contains("reported"),
                    "it stays a while for questions: " + Reporting.targetForTests(victim));
                helper.assertTrue(Reporting.talkForTests(victim, p, "I'll take the report") == null, "it isn't taken twice");
                long jumps = Blink.seenJumps();
                BlinkGameTests.letGo(level, p);
                helper.assertTrue(jumps == 0, "nobody jumped in the player's sight: " + jumps);
                helper.assertTrue(!culpritReported[0], "the culprit never reported it");
                helper.succeed();
                return;
            }
            if (t > 1100) {
                BlinkGameTests.letGo(level, p);
                helper.fail("rp02 the victim never reached the player: " + Reporting.targetForTests(victim) + ", " + String.format("%.1f", victim.distanceTo(p)) + " off");
            }
        });
    }

    // ============================================================ rp03: ignored, it goes to the watch house

    /**
     * The same, but the player says nothing. Twenty seconds on, the victim gives up on it ("I'll take that as a no"),
     * walks to the watch house, stands at the front desk and reports it there (the casebook's pages turn), and the case has
     * both: the player didn't take it, and it walked up to the desk at the watch house and reported it.
     */
    @GameTest(template = EMPTY, timeoutTicks = 2600, batch = "rp03_ignored_desk")
    public static void rp03_ignored_desk(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        final int x = 15840000;
        start(level, x, 56);
        BlockPos heart = flat(level, x, Z, 48);
        morning(level, 2000L);
        VillageFolkEntity victim = folk(helper, level, heart, "the victim");
        VillageFolkEntity culprit = folk(helper, level, heart.offset(-1, 0, 0), "the culprit");
        quiet(victim);
        UUID village = victim.ownerId();
        Villages.Village v = Villages.get(village);
        BlockPos site = heart.offset(16, 0, -20);
        int[] id = { -1 };
        ServerPlayer[] you = { null };
        boolean[] waited = { false };
        helper.runAtTickTime(10, () -> Police.watchHouseForTests(level, v, site));
        helper.runAtTickTime(30, () -> {
            at(victim, heart, Direction.NORTH);
            at(culprit, heart.offset(-1, 0, 0), Direction.EAST);
            you[0] = constable(helper, level, village, heart.offset(-14, 0, 5));
            Mystery m = Detective.commitForTests(level, culprit, Mystery.Kind.PICKPOCKET, victim, null);
            helper.assertTrue(m != null, "the purse is picked");
            id[0] = m.id;
            at(culprit, heart.offset(-24, 0, 20), Direction.WEST);
            Blink.reset();
            Blink.setOn(true);
            Reporting.mysteryReportForTests(level, m, m.victimName);
            String to = Reporting.targetForTests(victim);
            Kit.log("rp03 case " + m.id + ": the victim sets off to " + to);
            helper.assertTrue(to.startsWith("player:"), "the victim makes for the player first: " + to);
        });
        helper.onEachTick(() -> {
            long t = helper.getTick();
            if (id[0] < 0) return;
            ServerPlayer p = you[0];
            String to = Reporting.targetForTests(victim);
            if (to.startsWith("player:") && to.endsWith(":1")) waited[0] = true;
            if (t % 100 == 0) Kit.log("rp03 tick " + t + ": victim " + to + " at " + victim.blockPosition().toShortString() + ", "
                + String.format("%.1f", Math.sqrt(victim.blockPosition().distSqr(site))) + " from the watch house");
            if (noted(id[0], true, victim.displayNameCap() + " walked up to the desk at the watch house and reported it")) {
                logNotes("rp03", id[0], true);
                long jumps = Blink.seenJumps();
                BlinkGameTests.letGo(level, p);
                helper.assertTrue(waited[0], "it waited on the player first");
                helper.assertTrue(noted(id[0], true, p.getName().getString() + " didn't take it"), "the case has it: the player didn't take it");
                helper.assertTrue(Math.sqrt(victim.blockPosition().distSqr(site)) <= 6.5, "it is at the desk, in the watch house: "
                    + victim.blockPosition().toShortString() + " vs " + site.toShortString());
                helper.assertTrue(jumps == 0, "nobody jumped in the player's sight: " + jumps);
                helper.assertTrue(Police.tallyForTests(village, 0, "report") > 0, "[crimefix] and it is written in the watch's casebook");
                helper.succeed();
                return;
            }
            if (t > 2500) {
                logNotes("rp03", id[0], true);
                BlinkGameTests.letGo(level, p);
                helper.fail("rp03 it never reported at the desk: " + to + " at " + victim.blockPosition().toShortString());
            }
        });
    }

    // ============================================================ rp04: a body found, and reported by its finder

    /**
     * A murder nobody saw. When it comes to light, it is not "a passer-by": the grown folk nearest it who is up and about
     * finds it, the case says it reported it, and it walks up to the nearest guard and tells it (shaken, plainly). The
     * culprit never reports it; nobody jumps.
     */
    @GameTest(template = EMPTY, timeoutTicks = 1600, batch = "rp04_body_finder")
    public static void rp04_body_finder(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        final int x = 15860000;
        start(level, x, 64);
        BlockPos heart = flat(level, x, Z, 56);
        morning(level, 4000L);
        VillageFolkEntity victim = folk(helper, level, heart, "the victim");
        VillageFolkEntity culprit = folk(helper, level, heart.offset(-1, 0, 0), "the culprit");
        VillageFolkEntity finder = folk(helper, level, heart.offset(0, 0, 30), "the finder");
        VillageFolkEntity g = guard(helper, level, heart.offset(0, 0, 52), "the guard");
        int[] id = { -1 };
        boolean[] culpritReported = { false };
        ServerPlayer[] eye = { null };
        helper.runAtTickTime(20, () -> {
            at(victim, heart, Direction.NORTH);
            at(culprit, heart.offset(-1, 0, 0), Direction.EAST);
            at(finder, heart.offset(0, 0, 30), Direction.SOUTH);
            at(g, heart.offset(0, 0, 52), Direction.SOUTH);
            Mystery m = Detective.commitForTests(level, culprit, Mystery.Kind.MURDER, victim, null);
            helper.assertTrue(m != null, "the murder is done");
            id[0] = m.id;
            Kit.log("rp04 case " + m.id + ": " + m.title() + ", sightings " + m.sightings().size());
            helper.assertTrue(m.sightings().isEmpty(), "nobody saw it");
            eye[0] = BlinkGameTests.watcher(helper, level, heart.getX() - 14.5, heart.getY(), heart.getZ() + 36.5);
            Blink.reset();
            Blink.setOn(true);
            Reporting.mysteryReportForTests(level, m, "a passer-by");
            String to = Reporting.targetForTests(finder);
            Kit.log("rp04 the finder sets off to " + to);
            helper.assertTrue(noted(m.id, true, "Reported by " + finder.displayNameCap()), "reported by its finder, by name");
            helper.assertTrue(to.startsWith("guard:" + g.displayNameCap()), "the finder makes for the guard: " + to);
        });
        helper.onEachTick(() -> {
            long t = helper.getTick();
            if (id[0] < 0) return;
            if (Reporting.reportingForTests(culprit)) culpritReported[0] = true;
            if (t % 100 == 0) Kit.log("rp04 tick " + t + ": finder " + Reporting.targetForTests(finder) + ", " + String.format("%.1f", finder.distanceTo(g)) + " from the guard");
            if (noted(id[0], true, finder.displayNameCap() + " walked up to " + g.displayNameCap() + " of the watch and reported it")) {
                logNotes("rp04", id[0], true);
                long jumps = Blink.seenJumps();
                BlinkGameTests.letGo(level, eye[0]);
                helper.assertTrue(finder.distanceTo(g) <= 4.5, "it told the guard face to face");
                helper.assertTrue(!culpritReported[0], "the culprit never reported it");
                helper.assertTrue(jumps == 0, "nobody jumped in the player's sight: " + jumps);
                helper.succeed();
                return;
            }
            if (t > 1500) {
                logNotes("rp04", id[0], true);
                BlinkGameTests.letGo(level, eye[0]);
                helper.fail("rp04 the finder never told the guard: " + Reporting.targetForTests(finder));
            }
        });
    }

    // ============================================================ rp05: the culprit never reports

    /**
     * The culprit, asked to report its own crime (a detective case and a petty one, as victim, witness or finder), never
     * sets off; the case named as reported by the culprit goes to the victim instead.
     */
    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "rp05_culprit")
    public static void rp05_culprit(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        final int x = 15880000;
        start(level, x, 40);
        BlockPos heart = flat(level, x, Z, 32);
        morning(level, 3000L);
        VillageFolkEntity victim = folk(helper, level, heart, "the victim");
        VillageFolkEntity culprit = folk(helper, level, heart.offset(-1, 0, 0), "the culprit");
        guard(helper, level, heart.offset(0, 0, -20), "the guard");
        quiet(victim);
        helper.runAtTickTime(20, () -> {
            at(victim, heart, Direction.NORTH);
            at(culprit, heart.offset(-1, 0, 0), Direction.EAST);
            Mystery m = Detective.commitForTests(level, culprit, Mystery.Kind.PICKPOCKET, victim, null);
            helper.assertTrue(m != null, "the purse is picked");
            for (String role : List.of("victim", "witness", "finder")) Reporting.beginForTests(culprit, m.id, true, role);
            helper.assertTrue(!Reporting.reportingForTests(culprit), "the culprit never sets off with its own crime");
            Reporting.mysteryReportForTests(level, m, m.culpritName());
            helper.assertTrue(!Reporting.reportingForTests(culprit), "named as the reporter, still not the culprit");
            helper.assertTrue(Reporting.reportingForTests(victim), "the victim reports it instead: " + Reporting.targetForTests(victim));
            quiet(victim);
            at(culprit, heart.offset(-1, 0, 0), Direction.EAST);
            Crime.Case c = Crime.commitForTests(level, culprit, Crime.Kind.PICKPOCKET, victim, null);
            if (c != null) {
                Reporting.beginForTests(culprit, c.id, false, "witness");
                helper.assertTrue(!Reporting.reportingForTests(culprit), "nor a petty case of its own");
            } else {
                Kit.log("rp05 the petty case could not be had (the victim's purse); the detective case stands");
            }
        });
        helper.runAtTickTime(200, () -> {
            helper.assertTrue(!Reporting.reportingForTests(culprit), "the culprit never reported, a while on");
            helper.succeed();
        });
    }

    // ============================================================ rp06: a sleeper reports in the morning

    /**
     * The victim is asleep when its case comes to light: it is not woken, and nothing walks; its report waits with the
     * watch's books (kept with the world). Up again, it sets off.
     */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "rp06_sleeper")
    public static void rp06_sleeper(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        final int x = 15890000;
        start(level, x, 40);
        BlockPos heart = flat(level, x, Z, 32);
        morning(level, 3000L);
        VillageFolkEntity victim = folk(helper, level, heart, "the victim");
        VillageFolkEntity culprit = folk(helper, level, heart.offset(-1, 0, 0), "the culprit");
        guard(helper, level, heart.offset(0, 0, -20), "the guard");
        quiet(victim);
        UUID village = victim.ownerId();
        helper.runAtTickTime(20, () -> {
            at(victim, heart, Direction.NORTH);
            at(culprit, heart.offset(-1, 0, 0), Direction.EAST);
            Mystery m = Detective.commitForTests(level, culprit, Mystery.Kind.PICKPOCKET, victim, null);
            helper.assertTrue(m != null, "the purse is picked");
            victim.startSleeping(heart);
            helper.assertTrue(victim.isSleeping(), "the victim is asleep");
            int before = Reporting.laterForTests(village);
            Reporting.beginForTests(victim, m.id, true, "victim");
            helper.assertTrue(victim.isSleeping() && !Reporting.reportingForTests(victim), "not woken, and nothing walks");
            helper.assertTrue(Reporting.laterForTests(village) == before + 1, "its report waits for the morning");
            victim.stopSleeping();
            Reporting.roundForTests(level, village);
            helper.assertTrue(Reporting.reportingForTests(victim), "up again, it sets off: " + Reporting.targetForTests(victim));
            helper.assertTrue(Reporting.laterForTests(village) == before, "and nothing waits any more");
            helper.succeed();
        });
    }
}
