package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.block.VillageFolkSpawnerBlock;
import com.jrpetty.mcassistant.entity.AssistantEntity;
import com.jrpetty.mcassistant.entity.AssistantEntity.StationTask;
import com.jrpetty.mcassistant.entity.Business;
import com.jrpetty.mcassistant.entity.Businesses;
import com.jrpetty.mcassistant.entity.Careers;
import com.jrpetty.mcassistant.entity.Enterprise;
import com.jrpetty.mcassistant.entity.FolkProfile;
import com.jrpetty.mcassistant.entity.LabourMarket;
import com.jrpetty.mcassistant.entity.MarketMaker;
import com.jrpetty.mcassistant.entity.PlayerLife;
import com.jrpetty.mcassistant.entity.ShiftRole;
import com.jrpetty.mcassistant.entity.Shifts;
import com.jrpetty.mcassistant.entity.TownBudget;
import com.jrpetty.mcassistant.entity.Values;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.jrpetty.mcassistant.entity.Villages;
import com.jrpetty.mcassistant.entity.Wealth;
import com.jrpetty.mcassistant.entity.WorkLife;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * [careers] Careers with promotions (Careers): the ranks, the posts, the pay, the teaching, the drama and the player's own.
 * <ul>
 * <li><b>cr01</b>: a foreman's post at the mines is held, so nobody is promoted however ready; it falls vacant, and the
 *     next review gives it to the best qualified, the chronicle told, the others passed over.</li>
 * <li><b>cr02</b>: two hands are too few for a foreman: ready or not, no post, no promotion.</li>
 * <li><b>cr03</b>: a firm's journeyman made master at the review: the pay rises with the rank, and the payday takes the raise
 *     out of the firm's till.</li>
 * <li><b>cr04</b>: a hand under a foreman learns faster than one with no senior at its workplace; the teacher is named.</li>
 * <li><b>cr05</b>: misconduct puts a foreman back a rank (and its pay with it); a hand of no rank who did worse is dismissed.</li>
 * <li><b>cr06</b>: passed over for a firm's foreman's post, a hand's spirits drop; passed over twice, it goes to a rival firm
 *     that gives it the title (the labour market open).</li>
 * <li><b>cr07</b>: a player in a job asks for a review on the career page after a good week: promoted, the bars shown first.</li>
 * <li><b>cr08</b>: a player who owns a firm promotes a folk hand on the staff tab of the career page.</li>
 * <li><b>cr09</b>: an old folk with no heir and its savings retires; the labour market does not put it back to work; a younger
 *     one without savings works on.</li>
 * <li><b>cr10</b>: a career survives a save and load; the books start a folk at a rank by its hand at the trade; the
 *     profile and the board carry it.</li>
 * </ul>
 * Each on its own ground, x 9,700,000 to 9,720,000 at z 97,700.
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class CareerGameTests {

    private static final String EMPTY = "empty";
    private static final int Z = 97700;

    /** A town of so many folk at these trades, every purse at {@code purse}; the Iron Age; the market open if asked. */
    private static List<VillageFolkEntity> town(GameTestHelper helper, ServerLevel level, int x, int purse, boolean market, StationTask... trades) {
        Kit.reset(level);
        Careers.resetForTests();
        Enterprise.resetForTests();
        Enterprise.autoForTests(false);
        MarketMaker.liveForTests(market);
        LabourMarket.onPaperForTests(true);
        level.setDayTime(30 * 24000L + 7000L);
        Kit.hold(level, x, Z, 64);
        Kit.prepare(level, x, Z, 64);
        List<VillageFolkEntity> folk = new ArrayList<>();
        for (int i = 0; i < trades.length; i++) {
            VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, Kit.surface(level, x - 6 + (i % 6) * 2, Z - 4 + (i / 6) * 2), 0.0F);
            helper.assertTrue(f != null, "folk " + i + " raised");
            f.ensurePersona();
            f.setAgeForTests(30);
            f.setJob(trades[i]);
            if (trades[i] == StationTask.NONE) f.setWorkZone(null);
            f.keepTradeForTests();
            f.spend(f.purse());
            f.earn(purse);
            Values.setForTests(f, Values.Value.TRADITION, 100);
            Values.setForTests(f, Values.Value.WEALTH, 0);
            folk.add(f);
        }
        UUID id = folk.get(0).ownerId();
        Villages.ageForTests(id, Villages.Age.IRON);
        Ledger.addCoins(id, 500);
        TownBudget.pressureForTests(id, 0);
        if (market) MarketMaker.openForTests(level, Villages.get(id));
        return folk;
    }

    private static long day(ServerLevel level) {
        return level.getDayTime() / 24000L;
    }

    private static void level(VillageFolkEntity f, StationTask t, int lv) {
        f.tradeXpForTests(t, AssistantEntity.xpForLevel(lv));
    }

    private static int rank(VillageFolkEntity f) {
        return Careers.careerForTests(f).rank();
    }

    private static void done(ServerLevel level) {
        MarketMaker.liveForTests(false);
        Enterprise.autoForTests(true);
        LabourMarket.onPaperForTests(false);
    }

    // ============================================================ cr01 a vacancy, and the best for it

    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "cr01_vacancy")
    public static void cr01_vacancy(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<VillageFolkEntity> folk = town(helper, level, 9700000, 30, false, StationTask.MINE, StationTask.MINE, StationTask.MINE, StationTask.MINE,
            StationTask.MINE, StationTask.FARM);
        VillageFolkEntity boss = folk.get(0), ash = folk.get(1), bram = folk.get(2), cole = folk.get(3), dell = folk.get(4);
        UUID id = boss.ownerId();
        Villages.Village v = Villages.get(id);
        long d = day(level);
        level(boss, StationTask.MINE, 20);
        level(ash, StationTask.MINE, 16);
        level(bram, StationTask.MINE, 9);
        level(cole, StationTask.MINE, 8);
        level(dell, StationTask.MINE, 2);
        Careers.setForTests(boss, 2, d - 30, 70);
        Careers.setForTests(ash, 1, d - 20, 70);
        Careers.setForTests(bram, 1, d - 20, 60);
        Careers.setForTests(cole, 1, d - 20, 60);
        Careers.setForTests(dell, 0, d - 5, 50);
        Careers.reviewNow(level, v);
        Kit.log("[VT] cr01 with the post held: boss " + rank(boss) + " ash " + rank(ash) + " bram " + rank(bram) + " cole " + rank(cole));
        helper.assertTrue(rank(ash) == 1 && rank(bram) == 1 && rank(cole) == 1, "the foreman's post is held: nobody promoted");
        // The foreman leaves the mines for the fields: the post falls vacant.
        boss.setJob(StationTask.FARM);
        Careers.reviewNow(level, v);
        List<String> news = Careers.newsForTests(id);
        Kit.log("[VT] cr01 after the post fell vacant: ash " + rank(ash) + " (" + Careers.titleOf(ash) + ") bram " + rank(bram) + " cole " + rank(cole)
            + " news " + news + "; bram's history " + Careers.careerForTests(bram).history());
        helper.assertTrue(rank(ash) == 2 && "Foreman".equals(Careers.titleOf(ash)), "the best qualified made foreman: " + Careers.titleOf(ash));
        helper.assertTrue(rank(bram) == 1 && rank(cole) == 1, "the others stay senior hands");
        helper.assertTrue(news.stream().anyMatch(s -> s.contains(ash.displayNameCap()) && s.contains("foreman")), "the word goes round: " + news);
        helper.assertTrue(Careers.careerForTests(bram).history().stream().anyMatch(s -> s.contains("Passed over")), "bram knows it was passed over");
        helper.succeed();
    }

    // ============================================================ cr02 no post, no promotion

    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "cr02_novacancy")
    public static void cr02_novacancy(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<VillageFolkEntity> folk = town(helper, level, 9702000, 30, false, StationTask.MINE, StationTask.MINE, StationTask.FARM, StationTask.FARM);
        VillageFolkEntity ash = folk.get(0), bram = folk.get(1);
        Villages.Village v = Villages.get(ash.ownerId());
        long d = day(level);
        level(ash, StationTask.MINE, 18);
        level(bram, StationTask.MINE, 12);
        Careers.setForTests(ash, 1, d - 30, 80);
        Careers.setForTests(bram, 1, d - 30, 80);
        for (int i = 0; i < 3; i++) Careers.reviewNow(level, v);
        Kit.log("[VT] cr02 ash " + rank(ash) + " bram " + rank(bram) + " cap " + Careers.cap(Careers.Track.WORKS, 2, 2));
        helper.assertTrue(Careers.cap(Careers.Track.WORKS, 2, 2) == 0, "two hands have no foreman's post");
        helper.assertTrue(rank(ash) == 1 && rank(bram) == 1, "ready as they are, no post, no promotion");
        helper.succeed();
    }

    // ============================================================ cr03 the raise, out of the till

    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "cr03_raise")
    public static void cr03_raise(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<VillageFolkEntity> folk = town(helper, level, 9704000, 30, false, StationTask.SMITH, StationTask.NONE, StationTask.FARM, StationTask.FARM,
            StationTask.FARM);
        VillageFolkEntity bram = folk.get(0), cole = folk.get(1);
        UUID id = bram.ownerId();
        Villages.Village v = Villages.get(id);
        level(bram, StationTask.SMITH, 30);
        Business b = Enterprise.foundForTests(level, v, "toolsmith", bram);
        helper.assertTrue(b != null, "the toolshop opened");
        Careers.styleForTests(bram, Careers.Style.FAIR);
        cole.setJob(StationTask.SMITH);
        if (!Enterprise.hands(id, b).contains(cole)) Enterprise.staffForTests(id, b, cole);
        level(cole, StationTask.SMITH, 20);
        b.till = 2_000_000L;
        long d = day(level);
        Careers.setForTests(cole, 1, d - 20, 70);
        int before = Wealth.wage(cole);
        Careers.reviewNow(level, v);
        int after = Wealth.wage(cole);
        long till = b.till;
        int paid = Businesses.paysHand(level, v, cole, after);
        long out = till - b.till;
        Kit.log("[VT] cr03 cole " + Careers.titleOf(cole) + " rank " + rank(cole) + " wage " + before + " -> " + after + "; paid " + paid + ", the till " + till + " -> " + b.till
            + " history " + Careers.careerForTests(cole).history());
        helper.assertTrue(rank(cole) == 2, "the journeyman made master by its employer: " + Careers.titleOf(cole));
        helper.assertTrue(after > before, "the raise comes with the rank: " + before + " -> " + after);
        helper.assertTrue(out >= after * 100L - 100 && out > before * 100L, "paid out of the firm's till at the new rate: " + out);
        helper.succeed();
    }

    // ============================================================ cr04 under a master's eye

    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "cr04_mentor")
    public static void cr04_mentor(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<VillageFolkEntity> folk = town(helper, level, 9706000, 30, false, StationTask.MINE, StationTask.MINE, StationTask.MINE,
            StationTask.WOOD, StationTask.WOOD);
        VillageFolkEntity boss = folk.get(0), pip = folk.get(1), wren = folk.get(2), oak = folk.get(3), elm = folk.get(4);
        Villages.Village v = Villages.get(boss.ownerId());
        long d = day(level);
        level(boss, StationTask.MINE, 15);
        level(pip, StationTask.MINE, 1);
        level(wren, StationTask.MINE, 3);
        level(oak, StationTask.WOOD, 1);
        level(elm, StationTask.WOOD, 3);
        Careers.setForTests(boss, 2, d - 30, 70);
        Careers.setForTests(pip, 0, d - 2, 50);
        Careers.setForTests(wren, 0, d - 2, 50);
        Careers.setForTests(oak, 0, d - 2, 50);
        Careers.setForTests(elm, 0, d - 2, 50);
        int pipXp = Careers.xpForTests(pip), oakXp = Careers.xpForTests(oak);
        Careers.teachForTests(level, v);
        int pipGain = Careers.xpForTests(pip) - pipXp, oakGain = Careers.xpForTests(oak) - oakXp;
        String mentor = Careers.careerForTests(pip).history().toString();
        Kit.log("[VT] cr04 under the foreman +" + pipGain + ", with nobody over it +" + oakGain + "; " + mentor);
        helper.assertTrue(pipGain > 0 && pipGain > oakGain, "the hand under a foreman learns faster: +" + pipGain + " against +" + oakGain);
        helper.assertTrue(mentor.contains(boss.displayNameCap()), "taken under the foreman's wing, by name");
        helper.succeed();
    }

    // ============================================================ cr05 misconduct

    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "cr05_misconduct")
    public static void cr05_misconduct(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<VillageFolkEntity> folk = town(helper, level, 9708000, 30, false, StationTask.MINE, StationTask.MINE, StationTask.MINE, StationTask.MINE,
            StationTask.FARM);
        VillageFolkEntity boss = folk.get(0), lout = folk.get(1);
        long d = day(level);
        level(boss, StationTask.MINE, 15);
        level(lout, StationTask.MINE, 1);
        Careers.setForTests(boss, 2, d - 30, 70);
        Careers.setForTests(lout, 0, d - 5, 50);
        int wageBefore = Wealth.wage(boss);
        double payBefore = Careers.careerForTests(boss).pay();
        Careers.misconductForTests(level, boss, 5, "a fight at the pithead");
        Careers.misconductForTests(level, lout, 6, "stealing from the stores");
        Kit.log("[VT] cr05 boss " + Careers.titleOf(boss) + " pay x" + payBefore + " -> x" + Careers.careerForTests(boss).pay() + " wage " + wageBefore + " -> " + Wealth.wage(boss)
            + "; lout at " + lout.stationTask() + " " + Careers.careerForTests(lout).history());
        helper.assertTrue(rank(boss) == 1 && Careers.careerForTests(boss).pay() < payBefore, "the foreman put back a rank, and its pay with it");
        helper.assertTrue(lout.stationTask() == StationTask.NONE, "the hand of no rank dismissed");
        helper.assertTrue(Careers.careerForTests(lout).history().stream().anyMatch(s -> s.contains("Dismissed")), "its history says so");
        helper.succeed();
    }

    // ============================================================ cr06 passed over, and off to a rival

    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "cr06_passedover")
    public static void cr06_passedover(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<VillageFolkEntity> folk = town(helper, level, 9710000, 30, true, StationTask.SMELT, StationTask.SMELT, StationTask.NONE, StationTask.NONE,
            StationTask.NONE, StationTask.NONE, StationTask.NONE, StationTask.FARM, StationTask.FARM, StationTask.FARM, StationTask.FARM, StationTask.FARM);
        VillageFolkEntity ox = folk.get(0), wren = folk.get(1), ash = folk.get(2), bram = folk.get(3), fin = folk.get(4), cole = folk.get(5),
            dell = folk.get(6), eve = folk.get(7);
        UUID id = ox.ownerId();
        Villages.Village v = Villages.get(id);
        level(ox, StationTask.SMELT, 20);
        level(wren, StationTask.SMELT, 20);
        Business first = Enterprise.foundForTests(level, v, "potter", ox);
        Business rival = Enterprise.foundForTests(level, v, "glassworks", wren);
        if (rival == null) rival = Enterprise.foundForTests(level, v, "potter", wren);
        helper.assertTrue(first != null && rival != null, "two firms of the trade");
        Careers.styleForTests(ox, Careers.Style.FAIR);
        Careers.styleForTests(wren, Careers.Style.FAIR);
        first.till = 2_000_000L;
        rival.till = 2_000_000L;
        for (VillageFolkEntity f : List.of(ash, bram, fin, cole)) {
            f.setJob(StationTask.SMELT);
            if (!Enterprise.hands(id, first).contains(f)) Enterprise.staffForTests(id, first, f);
        }
        dell.setJob(StationTask.SMELT);
        if (!Enterprise.hands(id, rival).contains(dell)) Enterprise.staffForTests(id, rival, dell);
        for (VillageFolkEntity f : Enterprise.hands(id, rival)) if (f != dell && !rival.ownedBy(f.getUUID())) f.setJob(StationTask.FARM);   // its own one hand
        for (VillageFolkEntity f : Enterprise.hands(id, first)) if (!List.of(ash, bram, fin, cole).contains(f) && !first.ownedBy(f.getUUID())) f.setJob(StationTask.FARM);
        level(ash, StationTask.SMELT, 16);
        level(bram, StationTask.SMELT, 9);
        level(fin, StationTask.SMELT, 9);
        level(cole, StationTask.SMELT, 2);
        level(dell, StationTask.SMELT, 2);
        long d = day(level);
        Careers.setForTests(ash, 1, d - 20, 70);
        Careers.setForTests(bram, 1, d - 20, 60);
        Careers.setForTests(fin, 1, d - 20, 60);
        Careers.setForTests(cole, 0, d - 5, 50);
        Careers.setForTests(dell, 0, d - 5, 50);
        Careers.passedForTests(bram, 1);                                    // passed over once before, elsewhere
        bram.refreshMood();
        fin.refreshMood();
        int bramBefore = bram.persona().mood(), finBefore = fin.persona().mood();
        // The rival is too small for a foreman yet: nowhere to go.
        Careers.reviewNow(level, v);
        bram.refreshMood();
        fin.refreshMood();
        int bramAfter = bram.persona().mood(), finAfter = fin.persona().mood();
        Kit.log("[VT] cr06 ash " + Careers.titleOf(ash) + "; bram mood " + bramBefore + " -> " + bramAfter + " " + bram.persona().moodWhy() + "; fin " + finBefore + " -> " + finAfter
            + "; hands first " + Enterprise.hands(id, first).size() + " rival " + Enterprise.hands(id, rival).size());
        helper.assertTrue(rank(ash) == 2, "the abler hand made foreman");
        int bramCareer = Careers.moodForTests(bram), finCareer = Careers.moodForTests(fin);
        Kit.log("[VT] cr06 the career's part of their spirits: bram " + bramCareer + " fin " + finCareer + "; bram at " + LabourMarket.employerForTests(bram)
            + " " + Careers.careerForTests(bram).history());
        // The career's own part of their spirits (the reasons named are only the three heaviest, and a town has its own).
        helper.assertTrue(bramCareer < 0 && finCareer < 0,
            "passed over, their spirits drop: " + bramCareer + ", " + finCareer + " " + bram.persona().moodWhy());
        helper.assertTrue(LabourMarket.employerForTests(bram).equals("firm:" + first.id), "with no post free elsewhere, it stays: " + LabourMarket.employerForTests(bram));
        // The rival takes on a second hand: it has a foreman's post now, and one passed over twice goes for it.
        eve.setJob(StationTask.SMELT);
        if (!Enterprise.hands(id, rival).contains(eve)) Enterprise.staffForTests(id, rival, eve);
        level(eve, StationTask.SMELT, 2);
        Careers.setForTests(eve, 0, d - 5, 50);
        Careers.reviewNow(level, v);
        String bramAt = LabourMarket.employerForTests(bram), finAt = LabourMarket.employerForTests(fin);
        VillageFolkEntity mover = bramAt.equals("firm:" + rival.id) ? bram : finAt.equals("firm:" + rival.id) ? fin : null;
        Kit.log("[VT] cr06 then bram at " + bramAt + " as " + Careers.titleOf(bram) + ", fin at " + finAt + " as " + Careers.titleOf(fin) + "; news " + Careers.newsForTests(id)
            + " " + Careers.careerForTests(bram).history());
        helper.assertTrue(mover != null && rank(mover) == 2, "one passed over goes to the rival that gives it the title");
        done(level);
        helper.succeed();
    }

    // ============================================================ cr07 the player asks for a review

    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "cr07_player")
    public static void cr07_player(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<VillageFolkEntity> folk = town(helper, level, 9712000, 30, false, StationTask.FARM, StationTask.FARM, StationTask.MINE);
        UUID id = folk.get(0).ownerId();
        helper.runAtTickTime(5, () -> {
            ServerPlayer p = helper.makeMockServerPlayerInLevel();
            p.teleportTo(folk.get(0).getX(), folk.get(0).getY(), folk.get(0).getZ());
            Shifts.xpForTests(p, ShiftRole.FARM, 150);
            WorkLife.hireForTests(level, p, id, "town:FARM", "The town's fields", "FARM", 8, false);
            CompoundTag root = p.getPersistentData().getCompound("mca_earning");
            CompoundTag j = root.getCompound("job");
            j.putLong("since", day(level) - 9);
            j.putLong("reviewed", day(level));
            root.put("job", j);
            for (long dd = day(level) - 6; dd < day(level); dd++) WorkLife.dayForTests(p, dd, 12, 7, true);
            PlayerLife.open(p, "career", null);
            String page = PlayerLife.pageForTests(p).toString();
            PlayerLife.act(p, "career", "review", new CompoundTag());
            String said = PlayerLife.messageForTests(p);
            CompoundTag after = WorkLife.jobForTests(p);
            String again = PlayerLife.pageForTests(p).toString();
            Kit.log("[VT] cr07 '" + said + "' rank " + after.getInt("rank") + " " + WorkLife.rankTitle(after));
            Kit.noLeftoverPlayers(level);
            helper.assertTrue(page.contains("Ask for a review") && page.contains("Time in post"), "the page shows the next rank's needs and the button");
            helper.assertTrue(after.getInt("rank") == 1 && said.contains("Promoted"), "promoted through the career page: " + said);
            helper.assertTrue(again.contains("Farmhand"), "the history and the title follow");
            helper.succeed();
        });
    }

    // ============================================================ cr08 the owner promotes on the staff tab

    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "cr08_owner")
    public static void cr08_owner(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<VillageFolkEntity> folk = town(helper, level, 9714000, 30, false, StationTask.FARM, StationTask.NONE, StationTask.FARM, StationTask.FARM);
        UUID id = folk.get(0).ownerId();
        Villages.Village v = Villages.get(id);
        helper.runAtTickTime(5, () -> {
            ServerPlayer p = helper.makeMockServerPlayerInLevel();
            p.teleportTo(folk.get(0).getX(), folk.get(0).getY(), folk.get(0).getZ());
            Business b = Enterprise.foundForTests(level, v, "baker", null);
            helper.assertTrue(b != null, "a bakery");
            b.owners.clear();
            b.owners.add(new Business.Stake(Business.Holder.PLAYER, p.getUUID(), p.getGameProfile().getName(), Business.WHOLE));
            b.till = 2_000_000L;
            VillageFolkEntity hand = folk.get(1);
            hand.setJob(Enterprise.kindOf(id, b).work());
            Enterprise.staffForTests(id, b, hand);
            level(hand, hand.stationTask(), 14);
            Careers.setForTests(hand, 1, day(level) - 20, 60);
            PlayerLife.open(p, "career", com.jrpetty.mcassistant.entity.LifePage.args("tab", "staff"));
            String page = PlayerLife.pageForTests(p).toString();
            PlayerLife.act(p, "career", "promote", com.jrpetty.mcassistant.entity.LifePage.args("h", hand.getUUID().toString(), "firm", b.id));
            String said = PlayerLife.messageForTests(p);
            Kit.log("[VT] cr08 '" + said + "' " + Careers.titleOf(hand) + " rank " + rank(hand));
            Kit.noLeftoverPlayers(level);
            helper.assertTrue(page.contains(hand.displayNameCap()) && page.contains("Promote to"), "the staff tab lists the hand with its record and a button");
            helper.assertTrue(rank(hand) == 2 && !said.startsWith("!"), "the owner's promotion stands: " + said);
            helper.succeed();
        });
    }

    // ============================================================ cr09 retiring

    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "cr09_retire")
    public static void cr09_retire(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<VillageFolkEntity> folk = town(helper, level, 9716000, 400, true, StationTask.MINE, StationTask.MINE, StationTask.FARM, StationTask.FARM,
            StationTask.FARM, StationTask.FARM);
        VillageFolkEntity old = folk.get(0), poor = folk.get(1);
        Villages.Village v = Villages.get(old.ownerId());
        old.setAgeForTests(68);
        poor.setAgeForTests(67);
        poor.spend(poor.purse());
        boolean went = Careers.retireForTests(level, old);
        boolean poorWent = Careers.retireForTests(level, poor);
        LabourMarket.morningNow(level, v);
        Kit.log("[VT] cr09 old retired " + went + " at " + old.stationTask() + " " + Careers.careerForTests(old).history() + "; poor retired " + poorWent + " at "
            + poor.stationTask() + "; talk: " + Careers.talk(old));
        helper.assertTrue(went && old.lines().retired() && old.stationTask() == StationTask.NONE, "the old hand with savings retires");
        helper.assertTrue(Careers.careerForTests(old).history().stream().anyMatch(s -> s.contains("Retired")), "its history says so, and how it lives");
        helper.assertTrue(!poorWent && poor.stationTask() == StationTask.MINE, "one without savings works on to seventy");
        done(level);
        helper.succeed();
    }

    // ============================================================ cr10 kept with the world, and shown

    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "cr10_kept")
    public static void cr10_kept(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<VillageFolkEntity> folk = town(helper, level, 9718000, 30, false, StationTask.MINE, StationTask.MINE, StationTask.SMITH, StationTask.FARM);
        VillageFolkEntity a = folk.get(0), b = folk.get(1), smith = folk.get(2);
        Villages.Village v = Villages.get(a.ownerId());
        level(a, StationTask.MINE, 6);
        level(b, StationTask.MINE, 1);
        level(smith, StationTask.SMITH, 13);
        Careers.reviewNow(level, v);
        int ra = rank(a), rb = rank(b), rs = rank(smith);
        CompoundTag saved = Careers.careerForTests(a).save();
        Careers.Career back = new Careers.Career();
        back.load(saved);
        CompoundTag prof = FolkProfile.build(a, null);
        String work = prof.getCompound("work").getCompound("career").toString();
        CompoundTag board = Careers.report(level, a.ownerId());
        Kit.log("[VT] cr10 first ranks: a " + ra + " b " + rb + " smith " + rs + " (" + Careers.titleOf(smith) + "); back " + back.rank() + " " + back.history()
            + "; profile " + work + "; board " + board);
        helper.assertTrue(ra == 1 && rb == 0 && rs == 2, "the books start each by its hand at the trade: " + ra + " " + rb + " " + rs);
        helper.assertTrue(back.rank() == ra && back.history().equals(Careers.careerForTests(a).history()) && back.since() == Careers.careerForTests(a).since(),
            "the career comes back from its save as it was");
        helper.assertTrue(work.contains("Senior hand") && work.contains("needs"), "the profile's work tab carries the rank and the next step");
        helper.assertTrue(board.contains("whoswho") && board.contains("ranks"), "the board's Careers page has its parts");
        helper.succeed();
    }
}
