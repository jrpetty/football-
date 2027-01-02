package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.DetectiveConfig;
import com.jrpetty.mcassistant.McAssistantMod;
import com.jrpetty.mcassistant.block.VillageFolkSpawnerBlock;
import com.jrpetty.mcassistant.detective.EvidencePlan;
import com.jrpetty.mcassistant.entity.AssistantEntity;
import com.jrpetty.mcassistant.entity.AssistantEntity.StationTask;
import com.jrpetty.mcassistant.entity.Crime;
import com.jrpetty.mcassistant.entity.CrimeBoard;
import com.jrpetty.mcassistant.entity.Detective;
import com.jrpetty.mcassistant.entity.Market;
import com.jrpetty.mcassistant.entity.Mystery;
import com.jrpetty.mcassistant.entity.PlayerLaw;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.jrpetty.mcassistant.entity.Villages;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

/**
 * [crimefix] Regression tests for the crime audit's case lifecycle, board and generator findings (the crimeaudit probes
 * ca01, ca05 and ca09, turned round to pass when fixed), and for the fixes made with them: every evidence profile can be
 * convicted from its full evidence and the watch never loops arrest and acquittal; a player's case left lying goes back
 * to the watch and its scene's clues are filed, not lost; petty cases are cards on the board; the board's take and court
 * are the investigator's; a bounty nobody earns goes back; the archive is pruned; followers get a digest, not a flood;
 * the sworn hear of a new case; the day's petty temptations leave the detective game's crimes to it.
 *
 * <p>Ground: x 20100000 to 20299999, z 78000.
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class CrimeFixAGameTests {

    private static final String EMPTY = "empty";
    private static final int Z = 78000;

    // ------------------------------------------------------------------ helpers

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
            int r = n > 10 ? 12 : 9;
            BlockPos p = heart.offset((int) Math.round(Math.cos(a) * r), 0, (int) Math.round(Math.sin(a) * r));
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

    /** A sworn special constable of the town (sworn as the operators' staging command does it). */
    private static ServerPlayer constable(GameTestHelper helper, ServerLevel level, UUID village, BlockPos at) {
        ServerPlayer p = helper.makeMockServerPlayerInLevel();
        p.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        level.getServer().getCommands().performPrefixedCommand(level.getServer().createCommandSourceStack().withPermission(4).withSuppressedOutput(),
            "village crime mystery swear " + p.getName().getString());
        helper.assertTrue(PlayerLaw.swornForTests(village, p.getUUID()), "the player is sworn in");
        return p;
    }

    private static CompoundTag caseArg(int id) {
        CompoundTag a = new CompoundTag();
        a.putInt("case", id);
        return a;
    }

    private static void log(String prefix, Mystery m) {
        Kit.log(prefix + " case " + m.id + " " + m.title() + " (" + m.profile() + ") status " + m.status() + " culprit " + m.culpritName()
            + " investigator " + m.investigatorName() + " accused " + m.accused() + " acquittals " + m.acquittals() + " left " + m.left().size());
        for (Mystery.Clue c : m.clues()) Kit.log(prefix + "   clue " + c.n + " " + c.kind + (c.strong ? " (strong)" : "") + (c.found() ? " found by " + c.foundBy() : " UNFOUND")
            + ": " + c.text);
        for (Mystery.Note n : m.notes()) Kit.log(prefix + "   note " + n.name + ": " + n.text);
    }

    private static long count(Mystery m, String start) {
        return m.notes().stream().filter(n -> n.text.startsWith(start)).count();
    }

    // ============================================================ cfa01: petty cases are cards on the board (ca01)

    /**
     * A petty case and a detective case open together: the petty case is a card of its own on the Current tab (its stage,
     * its notes), and none of the board's lines carries a raw colour code; the petty case is not also a footnote line.
     */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "cfa01_board_petty")
    public static void cfa01_board_petty(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        final int x = 20100000;
        start(level, x, 40);
        BlockPos heart = flat(level, x, Z, 30);
        at(level, 3000L);
        List<VillageFolkEntity> folk = town(helper, level, heart, 7);
        for (VillageFolkEntity f : folk) still(f, Direction.NORTH);
        VillageFolkEntity victim = folk.get(0), thief = folk.get(1), culprit = folk.get(2), victim2 = folk.get(3);
        victim.earn(15);
        victim2.earn(15);
        ServerPlayer p = helper.makeMockServerPlayerInLevel();
        p.moveTo(heart.getX() + 0.5, heart.getY(), heart.getZ() + 0.5);
        helper.runAtTickTime(20, () -> {
            Crime.Case c = Crime.commitForTests(level, thief, Crime.Kind.PICKPOCKET, victim, null);
            helper.assertTrue(c != null, "a petty case committed");
            Crime.reportForTests(level, c);
            Mystery m = Detective.commitForTests(level, culprit, Mystery.Kind.PICKPOCKET, victim2, null);
            helper.assertTrue(m != null, "a detective case committed");
            Detective.reportForTests(level, m);
            Villages.Village v = Villages.get(victim.ownerId());
            CompoundTag board = CrimeBoard.buildForTests(p, v);
            CompoundTag petty = null, mystery = null;
            for (Tag t : board.getList("cases", Tag.TAG_COMPOUND)) {
                CompoundTag k = (CompoundTag) t;
                if (k.getBoolean("petty") && k.getInt("id") == c.id) petty = k;
                if (!k.getBoolean("petty") && k.getInt("id") == m.id) mystery = k;
            }
            List<String> other = new ArrayList<>();
            for (int i = 0; i < board.getList("other", Tag.TAG_STRING).size(); i++) other.add(board.getList("other", Tag.TAG_STRING).getString(i));
            Kit.log("cfa01 petty card " + petty + "; other " + other);
            helper.assertTrue(mystery != null && mystery.getBoolean("current"), "the detective case is on the Current tab");
            helper.assertTrue(petty != null, "the petty case is a card of its own");
            helper.assertTrue(petty.getBoolean("current"), "on the Current tab");
            helper.assertTrue(petty.getString("title").contains(c.place) && !petty.getString("statusWords").isEmpty(), "with its title and stage");
            helper.assertTrue(!petty.getList("plainNotes", Tag.TAG_STRING).isEmpty(), "and its notes");
            helper.assertTrue(other.stream().noneMatch(s -> s.matches("^R[A-Z]\\|.*")), "no raw colour codes: " + other);
            helper.assertTrue(other.stream().noneMatch(s -> s.contains(c.what())), "the petty case is not also a footnote line: " + other);
            helper.succeed();
        });
    }

    // ============================================================ cfa02: the watch never loops arrest and acquittal (B1, ca05)

    /**
     * Thin cases (single clues, one assault) left to the watch, three game days of its rounds: no case is named and let
     * go more than twice, and none is still going round the loop at the end.
     */
    @GameTest(template = EMPTY, timeoutTicks = 3000, batch = "cfa02_no_loop")
    public static void cfa02_no_loop(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        final int x = 20120000;
        start(level, x, 40);
        BlockPos heart = flat(level, x, Z, 30);
        at(level, 3000L);
        List<VillageFolkEntity> folk = town(helper, level, heart, 10);
        for (VillageFolkEntity f : folk) still(f, Direction.NORTH);
        VillageFolkEntity g = folk.get(9);
        guard(g);
        Detective.hurryForTests(true);
        List<Integer> ids = new ArrayList<>();
        helper.runAtTickTime(20, () -> {
            for (int i = 0; i < 4; i++) {
                VillageFolkEntity victim = folk.get(i * 2), culprit = folk.get(i * 2 + 1);
                victim.earn(15);
                Detective.profileForTests(i == 3 ? EvidencePlan.Profile.MEDIUM : EvidencePlan.Profile.SINGLE);
                Detective.seedForTests(500L + i);
                Mystery m = Detective.commitForTests(level, culprit, i == 3 ? Mystery.Kind.ASSAULT : Mystery.Kind.PICKPOCKET, victim, null);
                victim.setHealth(victim.getMaxHealth());
                if (m == null) continue;
                Detective.reportForTests(level, m);
                ids.add(m.id);
            }
            Detective.profileForTests(null);
            Detective.seedForTests(null);
            helper.assertTrue(ids.size() >= 3, "the cases are made: " + ids.size());
        });
        helper.onEachTick(() -> {
            if (ids.isEmpty()) return;
            long t = helper.getTick();
            if (t % 20 == 0 && t <= 2420) {
                level.setDayTime(level.getDayTime() + 600);                     // 120 rounds: three game days
                Detective.roundForTests(level);
            }
            if (t == 2440) {
                Detective.hurryForTests(false);
                int solved = 0;
                for (int id : ids) {
                    Mystery m = Detective.caseForTests(id);
                    log("cfa02", m);
                    long acquitted = count(m, "The court let ");
                    helper.assertTrue(acquitted <= 2, "case " + id + " named and let go " + acquitted + " times");
                    helper.assertTrue(m.status() != Mystery.Status.ARREST && m.status() != Mystery.Status.COURT || acquitted == 0,
                        "case " + id + " is not still going round: " + m.status());
                    if (m.status() == Mystery.Status.SOLVED) solved++;
                }
                Kit.log("cfa02 " + solved + " of " + ids.size() + " solved by the watch");
                helper.succeed();
            }
        });
    }

    // ============================================================ cfa03: every profile can be convicted from its full evidence (B1, ca09)

    /**
     * Many crimes, every evidence profile, a run of seeds: with every clue found, the watch's questioning names the culprit
     * and the court would convict on what the case holds (the clues, the watch's slip of the tongue, the few left).
     */
    @GameTest(template = EMPTY, timeoutTicks = 600, batch = "cfa03_winnable")
    public static void cfa03_winnable(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        final int x = 20140000;
        start(level, x, 40);
        BlockPos heart = flat(level, x, Z, 30);
        at(level, 3000L);
        List<VillageFolkEntity> folk = town(helper, level, heart, 12);
        for (VillageFolkEntity f : folk) still(f, Direction.NORTH);
        helper.runAtTickTime(20, () -> {
            Map<String, int[]> by = new TreeMap<>();
            List<String> failed = new ArrayList<>();
            java.util.Random r = new java.util.Random(11);
            int total = 0;
            for (EvidencePlan.Profile prof : EvidencePlan.Profile.values()) {
                // [flake421] Faint leads need a town whose folk differ enough (a dozen drawn at random do not always: the plan comes out with
                // one lead then, as it should), so that profile is given more goes at it.
                for (int s = 0; s < (prof == EvidencePlan.Profile.SUBTLE ? 40 : 8); s++) {
                    if (s >= 8 && by.keySet().stream().anyMatch(k -> k.endsWith("/" + prof))) break;
                    for (Mystery.Kind kind : new Mystery.Kind[]{ Mystery.Kind.PICKPOCKET, Mystery.Kind.ASSAULT }) {
                        VillageFolkEntity culprit = folk.get(r.nextInt(folk.size())), victim = folk.get(r.nextInt(folk.size()));
                        if (culprit == victim) continue;
                        victim.earn(10);
                        victim.setHealth(victim.getMaxHealth());
                        Detective.profileForTests(prof);
                        Detective.seedForTests(1000L + s * 31L + kind.ordinal());
                        Mystery m = Detective.commitForTests(level, culprit, kind, victim, null);
                        Detective.profileForTests(null);
                        Detective.seedForTests(null);
                        victim.setHealth(victim.getMaxHealth());
                        if (m == null) continue;
                        total++;
                        for (Mystery.Clue c : m.clues()) Detective.findForTests(level, m, c, null);
                        for (int i = 0; i < 16 && m.accused() == null && m.status().current(); i++) Detective.questionForTests(level, m);
                        boolean ok = culprit.getUUID().equals(m.accused()) && Detective.convictsForTests(m);
                        int[] row = by.computeIfAbsent(kind + "/" + m.profile(), k -> new int[2]);
                        row[0]++;
                        if (ok) row[1]++;
                        else {
                            failed.add(m.id + " " + kind + "/" + m.profile());
                            log("cfa03 NOT WINNABLE", m);
                        }
                    }
                }
            }
            for (Map.Entry<String, int[]> e : by.entrySet()) Kit.log("cfa03 " + e.getKey() + ": " + e.getValue()[1] + " of " + e.getValue()[0] + " convictable");
            Kit.log("cfa03 " + total + " cases, not winnable: " + failed);
            helper.assertTrue(total >= 40, "enough cases made: " + total);
            for (EvidencePlan.Profile prof : EvidencePlan.Profile.values()) {
                helper.assertTrue(by.keySet().stream().anyMatch(k -> k.endsWith("/" + prof)), "the profile " + prof + " was tried");
            }
            helper.assertTrue(failed.isEmpty(), "every case can be convicted from its full evidence: " + failed);
            helper.succeed();
        });
    }

    // ============================================================ cfa04: a player's case left lying goes back to the watch (B3, ca05)

    /**
     * A case taken by a player at the board, then left alone two game days: it goes back to the watch, with a note on the
     * board. Days later its scene is released: the clues still lying in the world are found by the watch and filed on the
     * board, none lost.
     */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "cfa04_handed_back")
    public static void cfa04_handed_back(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        final int x = 20160000;
        start(level, x, 40);
        BlockPos heart = flat(level, x, Z, 30);
        at(level, 3000L);
        List<VillageFolkEntity> folk = town(helper, level, heart, 8);
        for (VillageFolkEntity f : folk) still(f, Direction.NORTH);
        VillageFolkEntity v1 = folk.get(0), c1 = folk.get(1), g = folk.get(7);
        guard(g);
        v1.earn(15);
        ServerPlayer p = helper.makeMockServerPlayerInLevel();
        p.moveTo(heart.getX() + 0.5, heart.getY(), heart.getZ() + 0.5);
        helper.runAtTickTime(20, () -> {
            Detective.profileForTests(EvidencePlan.Profile.OBVIOUS);
            Mystery m = Detective.commitForTests(level, c1, Mystery.Kind.ASSAULT, v1, null);
            Detective.profileForTests(null);
            v1.setHealth(v1.getMaxHealth());
            helper.assertTrue(m != null, "the assault is done");
            Detective.reportForTests(level, m);
            CrimeBoard.actForTests(p, "take", caseArg(m.id));
            helper.assertTrue(p.getUUID().equals(m.investigator()), "the player has the case");
            Detective.roundForTests(level);
            helper.assertTrue(p.getUUID().equals(m.investigator()), "still the player's while it is worked");
            // Two game days without a touch.
            Detective.idleForTests(m, 24000L * 2 + 100);
            Detective.roundForTests(level);
            log("cfa04 handed back", m);
            helper.assertTrue(!p.getUUID().equals(m.investigator()), "back with the watch: " + m.investigatorName());
            helper.assertTrue(m.notes().stream().anyMatch(n -> n.text.contains("two days without a word from " + p.getName().getString())),
                "the board says why");
            helper.assertTrue(Detective.playerForTests(p.getUUID()).getInt("working") != m.id, "no longer the player's working case");
            helper.assertTrue(Detective.mailForTests(p.getUUID()) == 0, "the player, online, was told at once");
            // The trace clues still lying in the world, before the scene is released.
            Set<Integer> lying = new java.util.TreeSet<>();
            for (Map.Entry<Long, Integer> e : m.traces().entrySet()) {
                Mystery.Clue c = e.getValue() > 0 ? m.clue(e.getValue()) : null;
                if (c != null && !c.found()) lying.add(c.n);
            }
            Kit.log("cfa04 unfound clues lying in the world: " + lying);
            helper.assertTrue(!lying.isEmpty(), "(the test has trace clues to lose)");
            level.setDayTime(level.getDayTime() + 24000L * 6);
            Detective.roundForTests(level);
            log("cfa04 released", m);
            helper.assertTrue(m.status().current(), "the case stays open on the board");
            helper.assertTrue(m.traces().isEmpty(), "the scene released: its traces taken up");
            for (int n : lying) {
                Mystery.Clue c = m.clue(n);
                helper.assertTrue(c.found() && c.foundBy().equals("the watch"), "clue " + n + " found by the watch as the scene came down: " + c.foundBy());
            }
            helper.succeed();
        });
    }

    // ============================================================ cfa05: the board's take and court (C7)

    /** One player's case can't be taken from it at the board; the court hears only its investigator or a constable. */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "cfa05_take_court")
    public static void cfa05_take_court(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        final int x = 20180000;
        start(level, x, 40);
        BlockPos heart = flat(level, x, Z, 30);
        at(level, 3000L);
        List<VillageFolkEntity> folk = town(helper, level, heart, 7);
        for (VillageFolkEntity f : folk) still(f, Direction.NORTH);
        VillageFolkEntity victim = folk.get(0), culprit = folk.get(1);
        victim.earn(15);
        ServerPlayer a = helper.makeMockServerPlayerInLevel(), b = helper.makeMockServerPlayerInLevel();
        a.moveTo(heart.getX() + 0.5, heart.getY(), heart.getZ() + 0.5);
        b.moveTo(heart.getX() + 1.5, heart.getY(), heart.getZ() + 0.5);
        helper.runAtTickTime(20, () -> {
            Mystery m = Detective.commitForTests(level, culprit, Mystery.Kind.PICKPOCKET, victim, null);
            Detective.reportForTests(level, m);
            CrimeBoard.actForTests(a, "take", caseArg(m.id));
            helper.assertTrue(a.getUUID().equals(m.investigator()), "the first player takes it");
            CrimeBoard.actForTests(b, "take", caseArg(m.id));
            helper.assertTrue(a.getUUID().equals(m.investigator()), "the second can't take it from the first: " + m.investigatorName());
            Villages.Village v = Villages.get(victim.ownerId());
            CompoundTag card = null;
            for (Tag t : CrimeBoard.buildForTests(b, v).getList("cases", Tag.TAG_COMPOUND)) if (((CompoundTag) t).getInt("id") == m.id) card = (CompoundTag) t;
            helper.assertTrue(card != null && card.getString("takenBy").equals(a.getName().getString()) && !card.getBoolean("mayPresent"),
                "the second's board says whose it is, and offers no court: " + card);
            // Arrested (as the watch would): a stranger can't force it to court, the investigator can.
            Detective.arrestForTests(level, m, culprit.getUUID(), culprit.displayNameCap());
            CrimeBoard.actForTests(b, "court", caseArg(m.id));
            helper.assertTrue(m.status() == Mystery.Status.ARREST && m.verdict().isEmpty(), "the stranger is refused: " + m.status() + " " + m.verdict());
            CrimeBoard.actForTests(a, "court", caseArg(m.id));
            log("cfa05", m);
            helper.assertTrue(!m.verdict().isEmpty(), "the investigator presents it and the court sits: " + m.verdict());
            helper.succeed();
        });
    }

    // ============================================================ cfa06: a bounty nobody earns goes back (C8)

    /** A bounty on a case the watch solves goes back to its poster; one on a case gone cold, too; a solver gets one solved. */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "cfa06_bounty")
    public static void cfa06_bounty(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        final int x = 20200000;
        start(level, x, 40);
        BlockPos heart = flat(level, x, Z, 30);
        at(level, 3000L);
        List<VillageFolkEntity> folk = town(helper, level, heart, 8);
        for (VillageFolkEntity f : folk) still(f, Direction.NORTH);
        ServerPlayer p = helper.makeMockServerPlayerInLevel();
        p.moveTo(heart.getX() + 0.5, heart.getY(), heart.getZ() + 0.5);
        helper.runAtTickTime(20, () -> {
            folk.get(0).earn(15);
            folk.get(2).earn(15);
            p.getInventory().clearContent();
            p.getInventory().add(new ItemStack(McAssistantMod.VILLAGE_COIN.get(), 20));
            // Solved by the watch: every clue found, its culprit tried and convicted, no player's hand in it.
            Detective.profileForTests(EvidencePlan.Profile.OBVIOUS);
            Mystery solved = Detective.commitForTests(level, folk.get(1), Mystery.Kind.PICKPOCKET, folk.get(0), null);
            Detective.profileForTests(null);
            Detective.reportForTests(level, solved);
            CompoundTag a = caseArg(solved.id);
            a.putInt("coins", 5);
            CrimeBoard.actForTests(p, "bounty", a);
            helper.assertTrue(Market.coinsHeld(p) == 15 && solved.bounty() == 5, "five coins posted: " + Market.coinsHeld(p));
            for (Mystery.Clue c : solved.clues()) Detective.findForTests(level, solved, c, null);
            Detective.arrestForTests(level, solved, folk.get(1).getUUID(), folk.get(1).displayNameCap());
            Detective.courtForTests(level, solved);
            log("cfa06 solved", solved);
            helper.assertTrue(solved.status() == Mystery.Status.SOLVED, "the court convicted: " + solved.verdict());
            helper.assertTrue(Market.coinsHeld(p) == 20 && solved.bounty() == 0, "the bounty came back: " + Market.coinsHeld(p));
            // Gone cold.
            Mystery cold = Detective.commitForTests(level, folk.get(3), Mystery.Kind.PICKPOCKET, folk.get(2), null);
            Detective.reportForTests(level, cold);
            CompoundTag b = caseArg(cold.id);
            b.putInt("coins", 7);
            CrimeBoard.actForTests(p, "bounty", b);
            helper.assertTrue(Market.coinsHeld(p) == 13, "seven posted");
            cold.closeForTests(level);
            log("cfa06 cold", cold);
            helper.assertTrue(Market.coinsHeld(p) == 20 && cold.bounty() == 0, "gone cold, the bounty came back: " + Market.coinsHeld(p));
            helper.assertTrue(Detective.owedForTests(p.getUUID()) == 0, "nothing left owing");
            helper.succeed();
        });
    }

    // ============================================================ cfa07: the archive is pruned and bounded (P6)

    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "cfa07_prune")
    public static void cfa07_prune(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        final int x = 20220000;
        start(level, x, 40);
        BlockPos heart = flat(level, x, Z, 30);
        at(level, 3000L);
        List<VillageFolkEntity> folk = town(helper, level, heart, 4);
        for (VillageFolkEntity f : folk) still(f, Direction.NORTH);
        helper.runAtTickTime(20, () -> {
            UUID village = folk.get(0).ownerId();
            long day = level.getDayTime() / 24000L;
            Detective.archiveForTests(village, 5, day - 120);
            Detective.archiveForTests(village, 70, day);
            int before = Detective.casesForTests(village).size();
            Detective.pruneForTests(level);
            int after = Detective.casesForTests(village).size();
            Kit.log("cfa07 archive " + before + " -> " + after);
            helper.assertTrue(before == 75, "seventy-five closed cases made: " + before);
            helper.assertTrue(after == 60, "the archive keeps the last sixty: " + after);
            helper.assertTrue(Detective.casesForTests(village).stream().allMatch(m -> m.time / 24000L == day), "the oldest went first");
            helper.succeed();
        });
    }

    // ============================================================ cfa08: followers get a digest; asking doesn't follow (P8)

    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "cfa08_digest")
    public static void cfa08_digest(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        final int x = 20240000;
        start(level, x, 40);
        BlockPos heart = flat(level, x, Z, 30);
        at(level, 3000L);
        List<VillageFolkEntity> folk = town(helper, level, heart, 7);
        for (VillageFolkEntity f : folk) still(f, Direction.NORTH);
        VillageFolkEntity victim = folk.get(0), culprit = folk.get(1), other = folk.get(4);
        victim.earn(15);
        ServerPlayer p = helper.makeMockServerPlayerInLevel();
        helper.runAtTickTime(20, () -> {
            Mystery m = Detective.commitForTests(level, culprit, Mystery.Kind.PICKPOCKET, victim, null);
            Detective.reportForTests(level, m);
            p.moveTo(other.getX() + 1, other.getY(), other.getZ());
            Kit.log("cfa08 asked: " + Detective.askForTests(other, p, "Where were you when it happened?"));
            CompoundTag card = null;
            for (Tag t : CrimeBoard.buildForTests(p, Villages.get(victim.ownerId())).getList("cases", Tag.TAG_COMPOUND))
                if (((CompoundTag) t).getInt("id") == m.id) card = (CompoundTag) t;
            helper.assertTrue(card != null && !card.getBoolean("followed"), "a question doesn't follow the case");
            CrimeBoard.actForTests(p, "follow", caseArg(m.id));
            for (int i = 0; i < 6; i++) Detective.noteForTests(m, null, "The watch writes note " + i + ".");
            int waiting = Detective.digestForTests(p.getUUID());
            Kit.log("cfa08 six notes: " + waiting + " waiting for the digest");
            helper.assertTrue(waiting == 5, "the first told at once, the other five held for the minute's digest: " + waiting);
            helper.succeed();
        });
    }

    // ============================================================ cfa09: the sworn hear of a new case (C6)

    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "cfa09_ping")
    public static void cfa09_ping(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        final int x = 20260000;
        start(level, x, 40);
        BlockPos heart = flat(level, x, Z, 30);
        at(level, 3000L);
        List<VillageFolkEntity> folk = town(helper, level, heart, 7);
        for (VillageFolkEntity f : folk) still(f, Direction.NORTH);
        folk.get(0).earn(15);
        folk.get(2).earn(15);
        helper.runAtTickTime(20, () -> {
            UUID village = folk.get(0).ownerId();
            Kit.noLeftoverPlayers(level);
            ServerPlayer sworn = constable(helper, level, village, heart.offset(3, 0, 3));
            ServerPlayer plain = helper.makeMockServerPlayerInLevel();
            plain.moveTo(heart.getX() + 0.5, heart.getY(), heart.getZ() - 2.5);
            Mystery m = Detective.commitForTests(level, folk.get(1), Mystery.Kind.PICKPOCKET, folk.get(0), null);
            Detective.reportForTests(level, m);
            Long first = Detective.pingedForTests(sworn.getUUID());
            helper.assertTrue(first != null, "the sworn constable in town was told");
            helper.assertTrue(Detective.pingedForTests(plain.getUUID()) == null, "a player who isn't sworn was not");
            Mystery m2 = Detective.commitForTests(level, folk.get(3), Mystery.Kind.PICKPOCKET, folk.get(2), null);
            Detective.reportForTests(level, m2);
            helper.assertTrue(first.equals(Detective.pingedForTests(sworn.getUUID())), "a second straight after: not told again (rate-limited)");
            helper.succeed();
        });
    }

    // ============================================================ cfa10: the day's petty temptations leave the detective crimes alone (B4, C1)

    /**
     * A poor, low, dishonest folk with no trade that tempts it to forge or smuggle, and not hungry: the day's petty
     * temptations, four weeks of them, plan nothing (a purse, a house, a window are the detective game's), though it is
     * tempted. With folk crime off, nothing at all, hungry or not.
     */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "cfa10_petty_gate")
    public static void cfa10_petty_gate(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        final int x = 20280000;
        start(level, x, 40);
        BlockPos heart = flat(level, x, Z, 30);
        at(level, 3000L);
        List<VillageFolkEntity> folk = town(helper, level, heart, 8);
        for (VillageFolkEntity f : folk) still(f, Direction.NORTH);
        helper.runAtTickTime(20, () -> {
            UUID village = folk.get(0).ownerId();
            VillageFolkEntity sour = folk.get(4);
            sour.setJob(StationTask.FISH);
            sour.spend(sour.purse());
            sour.persona().setMood(15, List.of("tired"));
            Crime.honestyForTests(sour, 10);
            int tempted = Crime.temptationForTests(level, sour);
            long day = level.getDayTime() / 24000L;
            int plans = 0;
            for (int d = 0; d < 28; d++) {
                sour.spend(sour.purse());
                plans += Crime.dailyForTests(level, Villages.get(village), day + d);
            }
            Kit.log("cfa10 tempted " + tempted + "; four weeks: " + plans + " petty plans; cases " + Crime.casesForTests(village).size());
            helper.assertTrue(plans == 0 && Crime.plansForTests(village) == 0, "no petty purse, house or window planned: " + plans);
            DetectiveConfig.enabledForTests = false;
            sour.persona().setMood(10, List.of("hungry"));
            int off = 0;
            for (int d = 28; d < 56; d++) off += Crime.dailyForTests(level, Villages.get(village), day + d);
            DetectiveConfig.enabledForTests = null;
            helper.assertTrue(off == 0, "folk crime off: nothing planned: " + off);
            Crime.honestyForTests(sour, null);
            helper.succeed();
        });
    }

    // ============================================================ cfa11: an acquittal counts towards going cold (B1)

    /** The culprit named with nothing to hold it on, tried and let go; again, and the case goes cold rather than going round. */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "cfa11_acquittals")
    public static void cfa11_acquittals(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        final int x = 20290000;
        start(level, x, 40);
        BlockPos heart = flat(level, x, Z, 30);
        at(level, 3000L);
        List<VillageFolkEntity> folk = town(helper, level, heart, 7);
        for (VillageFolkEntity f : folk) still(f, Direction.NORTH);
        VillageFolkEntity victim = folk.get(0), culprit = folk.get(1);
        victim.earn(15);
        helper.runAtTickTime(20, () -> {
            Detective.profileForTests(EvidencePlan.Profile.SINGLE);
            Mystery m = Detective.commitForTests(level, culprit, Mystery.Kind.PICKPOCKET, victim, null);
            Detective.profileForTests(null);
            Detective.reportForTests(level, m);
            Detective.arrestForTests(level, m, culprit.getUUID(), culprit.displayNameCap());
            helper.assertTrue(!Detective.convictsForTests(m), "(nothing found yet: the court can't convict)");
            Detective.courtForTests(level, m);
            helper.assertTrue(m.status() == Mystery.Status.OPEN && m.acquittals() == 1, "let go once, open: " + m.status());
            Detective.arrestForTests(level, m, culprit.getUUID(), culprit.displayNameCap());
            Detective.courtForTests(level, m);
            log("cfa11", m);
            helper.assertTrue(m.status() == Mystery.Status.COLD, "let go twice, it goes cold: " + m.status());
            helper.succeed();
        });
    }

    // ============================================================ cfa12: a reopened cold case has its clues (P7)

    /** A case gone cold with clues still lying unfound, its scene cleaned up; reopened, the watch files what was there. */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "cfa12_reopen")
    public static void cfa12_reopen(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        final int x = 20295000;
        start(level, x, 40);
        BlockPos heart = flat(level, x, Z, 30);
        at(level, 3000L);
        List<VillageFolkEntity> folk = town(helper, level, heart, 7);
        for (VillageFolkEntity f : folk) still(f, Direction.NORTH);
        VillageFolkEntity victim = folk.get(0), culprit = folk.get(1);
        ServerPlayer p = helper.makeMockServerPlayerInLevel();
        p.moveTo(heart.getX() + 0.5, heart.getY(), heart.getZ() + 0.5);
        helper.runAtTickTime(20, () -> {
            Detective.profileForTests(EvidencePlan.Profile.OBVIOUS);
            Mystery m = Detective.commitForTests(level, culprit, Mystery.Kind.ASSAULT, victim, null);
            Detective.profileForTests(null);
            victim.setHealth(victim.getMaxHealth());
            Detective.reportForTests(level, m);
            Set<Integer> lying = new java.util.TreeSet<>();
            for (Map.Entry<Long, Integer> e : m.traces().entrySet()) {
                Mystery.Clue c = e.getValue() > 0 ? m.clue(e.getValue()) : null;
                if (c != null && !c.found()) lying.add(c.n);
            }
            helper.assertTrue(!lying.isEmpty(), "(trace clues to lose)");
            Detective.closeAndCleanForTests(level, m);
            helper.assertTrue(m.status() == Mystery.Status.COLD && m.traces().isEmpty(), "cold, its scene cleaned up");
            for (int n : lying) helper.assertTrue(!m.clue(n).found(), "clue " + n + " still unfound while cold");
            CrimeBoard.actForTests(p, "reopen", caseArg(m.id));
            log("cfa12", m);
            helper.assertTrue(m.status() == Mystery.Status.OPEN, "reopened");
            for (int n : lying) helper.assertTrue(m.clue(n).found(), "clue " + n + " filed by the watch on the reopening");
            helper.succeed();
        });
    }
}
