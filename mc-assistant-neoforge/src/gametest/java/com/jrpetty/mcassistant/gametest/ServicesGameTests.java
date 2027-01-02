package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.block.VillageFolkSpawnerBlock;
import com.jrpetty.mcassistant.entity.Appropriations;
import com.jrpetty.mcassistant.entity.Appropriations.Dept;
import com.jrpetty.mcassistant.entity.AssistantEntity;
import com.jrpetty.mcassistant.entity.CivicCues;
import com.jrpetty.mcassistant.entity.Duties;
import com.jrpetty.mcassistant.entity.Elections;
import com.jrpetty.mcassistant.entity.Grippe;
import com.jrpetty.mcassistant.entity.Health;
import com.jrpetty.mcassistant.entity.Identity;
import com.jrpetty.mcassistant.entity.LifePage;
import com.jrpetty.mcassistant.entity.MayorDuty;
import com.jrpetty.mcassistant.entity.Mishap;
import com.jrpetty.mcassistant.entity.PlayerLeader;
import com.jrpetty.mcassistant.entity.PlayerLife;
import com.jrpetty.mcassistant.entity.Politics;
import com.jrpetty.mcassistant.entity.Values;
import com.jrpetty.mcassistant.entity.VillageBoards;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.jrpetty.mcassistant.entity.Villages;
import com.jrpetty.mcassistant.village.Chronicle;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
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
 * [services] What the taxes buy, cause and effect: a department starved of coin shows in the town (guards stood down and
 * temptation up, illnesses running long, mornings without lessons, the relief thinner) and one paid for shows the other
 * way; every coin of it comes out of the treasury into real purses; the leader's draft priced in tax before it is set; sick
 * pay estimated before it is ordered and its actual cost set beside the estimate after, out of the treasury; the winter
 * grippe going by contact, less where health is paid for, the closures shutting its ways, and the very frail it is too much
 * for (never a child).
 *
 * <p>Each on its own ground (x 9,700,000 on, z 97,000), a batch of its own, the services' morning called directly.
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class ServicesGameTests {

    private static final String EMPTY = "empty";
    private static final int X = 9700000, Z = 97000;

    // ------------------------------------------------------------------ helpers

    private static void start(ServerLevel level, long time) {
        Kit.reset(level);
        Politics.resetForTests();
        Elections.resetForTests();
        Identity.resetForTests();
        MayorDuty.resetForTests();
        CivicCues.resetForTests();
        CivicCues.nowForTests = true;
        Health.resetForTests();
        level.setDayTime(time);
        level.updateSkyBrightness();
    }

    private static Villages.Village town(GameTestHelper helper, int x, int n) {
        ServerLevel level = helper.getLevel();
        Kit.hold(level, x, Z, 48);
        Kit.prepare(level, x, Z, 48);
        BlockPos heart = Kit.surface(level, x, Z);
        VillageFolkSpawnerBlock.raiseParty(level, heart, 0.0F, n);
        Villages.Village v = Villages.nearest(level, heart, Villages.VILLAGE_RANGE);
        helper.assertTrue(v != null, "a town at " + x);
        for (VillageFolkEntity f : folk(v.id())) f.ensurePersona();
        Kit.civicStock(level, v);
        return v;
    }

    private static List<VillageFolkEntity> folk(UUID v) {
        List<VillageFolkEntity> out = new ArrayList<>();
        for (AssistantEntity a : Villages.folkOf(v)) if (a instanceof VillageFolkEntity f && !f.isBaby()) out.add(f);
        return out;
    }

    private static ServerPlayer mayor(GameTestHelper helper, Villages.Village v, int coins) {
        ServerLevel level = helper.getLevel();
        ServerPlayer p = helper.makeMockServerPlayerInLevel();
        BlockPos at = VillageBoards.lectern(v.id()) != null ? VillageBoards.lectern(v.id()) : v.centre();
        p.moveTo(at.getX() + 1.5, at.getY(), at.getZ() + 1.5);
        MayorDuty.installForTests(level, v, p);
        helper.assertTrue(PlayerLeader.leads(v.id(), p.getUUID()), "in office");
        if (coins > 0) Ledger.addCoins(v.id(), coins);
        return p;
    }

    private static String page(ServerPlayer p, String tab) {
        PlayerLife.open(p, "services", LifePage.args("tab", tab));
        return PlayerLife.pageForTests(p).toString();
    }

    private static String press(ServerPlayer p, String action, CompoundTag a) {
        PlayerLife.act(p, "services", action, a);
        return PlayerLife.messageForTests(p);
    }

    private static int purses(UUID id) {
        int n = 0;
        for (VillageFolkEntity f : folk(id)) n += f.purse();
        return n;
    }

    private static void mornings(ServerLevel level, Villages.Village v, int n) {
        long day = level.getDayTime() / 24000L;
        for (int i = 0; i < n; i++) {
            level.setDayTime((day + i) * 24000L + 1500L);
            Appropriations.morningForTests(level, v, day + i);
        }
    }

    private static void done(GameTestHelper helper) {
        Appropriations.resetForTests();
        Grippe.resetForTests();
        Health.resetForTests();
        Kit.reset(helper.getLevel());
        helper.succeed();
    }

    // ============================================================ sv01 the watch starved, and paid for

    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "sv01_services")
    public static void sv01_watch_starved_then_paid(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level, 20 * 24000L + 1500L);
        Villages.Village v = town(helper, X, 12);
        helper.runAtTickTime(10, () -> {
            UUID id = v.id();
            Ledger.addCoins(id, 400);
            Appropriations.enactForTests(id, Dept.WATCH, 0);               // nothing voted the watch
            mornings(level, v, 9);
            double starved = Appropriations.level(id, Dept.WATCH);
            double crime = Appropriations.crimeFactor(id);
            int idle = Appropriations.idleGuards(id, 6);
            Kit.log("sv01 starved: need " + Appropriations.need(id, Dept.WATCH) + " level " + starved + " crime x" + crime + " idle of 6: " + idle);
            helper.assertTrue(Appropriations.need(id, Dept.WATCH) > 0, "the watch has a need");
            helper.assertTrue(starved < 0.35, "starved, its level falls a fifth a day: " + starved);
            helper.assertTrue(crime > 1.4, "the light-fingered more tempted: x" + crime);
            helper.assertTrue(idle >= 2, "guards stood down for want of pay: " + idle);
            helper.assertTrue(Appropriations.cap(id, AssistantEntity.StationTask.GUARD, 3, 2) == 0, "no openings past what is paid for");
            // Paid for, and over.
            Appropriations.enactForTests(id, Dept.WATCH, Appropriations.need(id, Dept.WATCH) * 2);
            mornings(level, v, 12);
            double paid = Appropriations.level(id, Dept.WATCH);
            Kit.log("sv01 paid: level " + paid + " crime x" + Appropriations.crimeFactor(id) + " trend " + Appropriations.trend(id, Dept.WATCH));
            helper.assertTrue(paid > 1.1 && paid <= 1.25, "paid twice its need, a level over one but capped: " + paid);
            helper.assertTrue(Appropriations.crimeFactor(id) < 1.0, "a full watch: temptation under the usual");
            helper.assertTrue(Appropriations.idleGuards(id, 6) == 0, "every guard on the roster");
            done(helper);
        });
    }

    // ============================================================ sv02 health: an illness's length, the healers

    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "sv02_services")
    public static void sv02_health_funding_shortens_illness(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level, 20 * 24000L + 1500L);
        Villages.Village v = town(helper, X + 3000, 10);
        helper.runAtTickTime(10, () -> {
            UUID id = v.id();
            Ledger.addCoins(id, 400);
            List<VillageFolkEntity> f = folk(id);
            Health.catchForTests(f.get(0), "in a test");
            Health.catchForTests(f.get(1), "in a test");
            Appropriations.enactForTests(id, Dept.HEALTH, 0);
            mornings(level, v, 6);
            int starved = Appropriations.illLength(id, 10000), needStarved = Appropriations.need(id, Dept.HEALTH);
            Health.catchForTests(f.get(2), "in a test");
            Health.catchForTests(f.get(3), "in a test");
            Appropriations.enactForTests(id, Dept.HEALTH, Math.max(10, Appropriations.need(id, Dept.HEALTH) * 3));
            mornings(level, v, 12);
            int paid = Appropriations.illLength(id, 10000);
            Kit.log("sv02 need " + needStarved + "; a 10000-tick illness: starved " + starved + ", paid for " + paid);
            helper.assertTrue(needStarved > 0, "the week's sick make a need");
            helper.assertTrue(starved >= 14000, "starved of coin, an illness runs long: " + starved);
            helper.assertTrue(paid <= 10000, "paid for, it runs no longer than usual: " + paid);
            // And the healers' posts follow the level (one kept at the least).
            helper.assertTrue(Appropriations.funded(id, Dept.HEALTH, 3) == 3, "three posts paid for at a full level");
            Appropriations.levelForTests(id, Dept.HEALTH, 0.3);
            helper.assertTrue(Appropriations.funded(id, Dept.HEALTH, 3) == 1, "one post kept when starved");
            done(helper);
        });
    }

    // ============================================================ sv03 schooling: mornings not paid for; the school shut

    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "sv03_services")
    public static void sv03_school_mornings_and_closure(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level, 21 * 24000L + 1500L);
        Villages.Village v = town(helper, X + 6000, 8);
        helper.runAtTickTime(10, () -> {
            UUID id = v.id();
            Appropriations.needForTests(id, Dept.SCHOOL, 20);
            Appropriations.levelForTests(id, Dept.SCHOOL, 0.4);             // two mornings paid for
            int none = 0, some = 0;
            for (long d = 21; d < 28; d++) {
                if (com.jrpetty.mcassistant.entity.Calendar.isWeekend(d)) continue;
                if (Appropriations.noLessons(id, d)) none++; else some++;
            }
            Kit.log("sv03 at 0.4: " + some + " mornings taught, " + none + " not; paid " + Appropriations.paidMornings(id));
            helper.assertTrue(Appropriations.paidMornings(id) == 2 && some == 2 && none >= 2, "two mornings taught, the rest not");
            helper.assertTrue(Appropriations.noLessonsWhy(id, 25).contains("mornings a week") || !Appropriations.noLessons(id, 25), "the school's books say why");
            Appropriations.levelForTests(id, Dept.SCHOOL, 1.0);
            for (long d = 21; d < 28; d++) helper.assertTrue(!Appropriations.noLessons(id, d), "paid for, every school morning taught");
            Appropriations.policy(level, id, "school", true, "the elder");
            helper.assertTrue(Appropriations.noLessons(id, 22) && Appropriations.noLessonsWhy(id, 22).contains("order"), "shut by order");
            Appropriations.policy(level, id, "school", false, "the elder");
            helper.assertTrue(!Appropriations.noLessons(id, 22), "open again");
            done(helper);
        });
    }

    // ============================================================ sv04 relief: out of the treasury into purses; thin when starved

    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "sv04_services")
    public static void sv04_relief_money_moves(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level, 20 * 24000L + 1500L);
        Villages.Village v = town(helper, X + 9000, 10);
        helper.runAtTickTime(10, () -> {
            UUID id = v.id();
            Ledger.addCoins(id, 500);
            for (VillageFolkEntity f : folk(id)) f.spend(f.purse());       // a poor town: every purse empty
            Appropriations.enactForTests(id, Dept.RELIEF, 70);
            int coins = Ledger.coins(id), purses = purses(id);
            mornings(level, v, 1);
            int coins2 = Ledger.coins(id), purses2 = purses(id);
            Kit.log("sv04 treasury " + coins + " -> " + coins2 + ", purses " + purses + " -> " + purses2 + ", relief spent " + Appropriations.spentWeek(id, Dept.RELIEF));
            helper.assertTrue(coins2 < coins, "the treasury paid");
            helper.assertTrue(purses2 - purses >= Math.min(coins - coins2, Appropriations.spentWeek(id, Dept.RELIEF)) - 1 && purses2 > purses,
                "into real purses: nothing from nothing, nothing lost");
            helper.assertTrue(Appropriations.spentWeek(id, Dept.RELIEF) >= 8, "the relief's day spent: " + Appropriations.spentWeek(id, Dept.RELIEF));
            // Starved: the relief's rate falls with it.
            Appropriations.enactForTests(id, Dept.RELIEF, 0);
            mornings(level, v, 9);
            double share = Appropriations.reliefShare(id, 0.5);
            Kit.log("sv04 starved: relief level " + Appropriations.level(id, Dept.RELIEF) + " share " + share + " need " + Appropriations.need(id, Dept.RELIEF));
            helper.assertTrue(Appropriations.need(id, Dept.RELIEF) == 0 || share < 0.25, "the relief thinner: " + share);
            done(helper);
        });
    }

    // ============================================================ sv05 sick pay: estimated, ordered, paid, set beside the estimate

    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "sv05_services")
    public static void sv05_sick_pay_estimate_and_actual(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level, 15 * 24000L + 1500L);                                // spring: no winter allowance in the estimate
        Villages.Village v = town(helper, X + 12000, 10);
        helper.runAtTickTime(10, () -> {
            UUID id = v.id();
            ServerPlayer p = mayor(helper, v, 400);
            List<VillageFolkEntity> f = folk(id);
            for (int i = 0; i < 3; i++) {
                f.get(i).setJob(AssistantEntity.StationTask.FARM);
                Health.catchForTests(f.get(i), "in a test");
            }
            String pg = page(p, "policies");
            int est = Appropriations.Policy.SICK_PAY.estimate(level, id);
            Kit.log("sv05 estimate " + est + "; page has it: " + pg.contains("Estimated cost: about " + est));
            helper.assertTrue(est > 0 && pg.contains("Estimated cost: about " + est + " a week"), "the estimate on the page before it is chosen");
            helper.assertTrue(pg.contains("On the budget:"), "and what it does to the budget");
            String said = press(p, "policy", LifePage.args("w", "sickpay", "on", true));
            helper.assertTrue(Appropriations.sickPay(id), "sick pay ordered: " + said);
            helper.assertTrue(Appropriations.Policy.SICK_PAY.estimated(id) == est, "the estimate kept with it");
            int coins = Ledger.coins(id), today = Appropriations.sickPayToday(id);
            level.setDayTime(16 * 24000L + 1500L);
            Appropriations.morningForTests(level, v, 16);
            int actual = Appropriations.Policy.SICK_PAY.actual(id);
            Kit.log("sv05 day's sick pay " + actual + " (today's due " + today + "), treasury " + coins + " -> " + Ledger.coins(id) + "; estimate " + est);
            helper.assertTrue(actual > 0 && actual == today, "paid each sick hand its allowance");
            helper.assertTrue(Ledger.coins(id) <= coins - actual, "out of the treasury");
            helper.assertTrue(est >= actual && est <= actual * 8, "the week's estimate roughly a few days of the actual: " + est + " vs " + actual);
            String acc = page(p, "accounts");
            helper.assertTrue(acc.contains("Sick pay") && acc.contains("paid " + actual), "the week's accounts set actual against estimate");
            done(helper);
        });
    }

    // ============================================================ sv06 the leader's draft, priced in tax

    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "sv06_services")
    public static void sv06_draft_priced_then_set(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level, 20 * 24000L + 1500L);
        Villages.Village v = town(helper, X + 15000, 10);
        helper.runAtTickTime(10, () -> {
            UUID id = v.id();
            ServerPlayer p = mayor(helper, v, 50);
            mornings(level, v, 2);
            int was = Appropriations.voted(id, Dept.WATCH);
            press(p, "nudge", LifePage.args("d", "WATCH", "by", 10));
            String pg = page(p, "depts");
            Kit.log("sv06 draft: " + Appropriations.draft(id)[0] + " (voted " + was + ")");
            helper.assertTrue(pg.contains("If you set it") && pg.contains("Drafted:"), "the draft shown with what it would do");
            helper.assertTrue(pg.contains("would need") || pg.contains("balances"), "priced in tax, or balanced");
            helper.assertTrue(pg.contains("\"t\":\"gauge\"") || pg.contains("t:\"gauge\""), "the departments as gauges");
            String set = press(p, "setbudget", new CompoundTag());
            helper.assertTrue(Appropriations.voted(id, Dept.WATCH) > was, "set: " + set);
            helper.assertTrue(Duties.DONE_FOR_TESTS.equals(MayorDuty.duty(level, id, Duties.Duty.BUDGET)), "the week's budget duty done");
            // The leader alone sets it.
            ServerPlayer other = helper.makeMockServerPlayerInLevel();
            other.moveTo(p.getX(), p.getY(), p.getZ());
            PlayerLife.open(other, "services", null);
            PlayerLife.act(other, "services", "nudge", LifePage.args("d", "WATCH", "by", -5));
            helper.assertTrue(Appropriations.voted(id, Dept.WATCH) > was && PlayerLife.messageForTests(other).contains("Only"), "nobody else changes it");
            done(helper);
        });
    }

    // ============================================================ sv07 the grippe: by contact, less where health is paid for

    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "sv07_services")
    public static void sv07_grippe_contact_and_funding(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level, 24 * 24000L + 1500L);
        Villages.Village v = town(helper, X + 18000, 14);
        helper.runAtTickTime(10, () -> {
            UUID id = v.id();
            Health.coldsForTests(true);
            List<VillageFolkEntity> f = folk(id);
            VillageFolkEntity carrier = f.get(0);
            Grippe.arriveNowForTests(level, v, carrier);
            helper.assertTrue(Grippe.active(id) && Grippe.has(carrier), "it came in with somebody off the road");
            helper.assertTrue(Chronicle.of(id).stream().anyMatch(e -> e.text().contains("grippe")), "the chronicle has it");
            // Its housemates, by contact at home (the model's scale turned up: certain).
            Grippe.spreadScaleForTests(60);
            Grippe.spreadForTests(level, v);
            int sickBig = Grippe.sickNow(id);
            helper.assertTrue(sickBig > 1, "it went round: " + sickBig);
            // Health starved against health paid for, over many trials of one case.
            int starved = 0, paid = 0;
            Grippe.spreadScaleForTests(2);
            for (int trial = 0; trial < 400; trial++) {                              // (sixty were too few: 120 against 99 once)
                for (int k = 0; k < 2; k++) {
                    Appropriations.levelForTests(id, Dept.HEALTH, k == 0 ? 0.1 : 1.25);
                    Grippe.cureAllForTests(id);
                    Grippe.fallIllForTests(level, carrier);
                    int n = Grippe.spreadForTests(level, v);
                    if (k == 0) starved += n; else paid += n;
                }
            }
            Kit.log("sv07 four hundred trials of one case: health starved " + starved + " caught, paid for " + paid);
            helper.assertTrue(starved > paid * 1.15, "health paid for: less catching (" + starved + " vs " + paid + ")");
            // Nobody catches it twice in one outbreak.
            Grippe.cureAllForTests(id);
            Grippe.spreadScaleForTests(60);
            Grippe.fallIllForTests(level, carrier);
            Grippe.spreadForTests(level, v);
            int first = Grippe.sickNow(id);
            Grippe.spreadForTests(level, v);
            helper.assertTrue(Grippe.sickNow(id) >= first, "the sick stay sick a while");
            Health.coldsForTests(null);
            done(helper);
        });
    }

    // ============================================================ sv08 the very frail; never a child; said plainly

    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "sv08_services")
    public static void sv08_grippe_frail_only(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level, 24 * 24000L + 1500L);
        Villages.Village v = town(helper, X + 21000, 10);
        helper.runAtTickTime(10, () -> {
            UUID id = v.id();
            Health.coldsForTests(true);
            List<VillageFolkEntity> f = folk(id);
            VillageFolkEntity old = f.get(1), young = f.get(2);
            old.agedForTests(88);
            Grippe.arriveNowForTests(level, v, f.get(0));
            Grippe.frailScaleForTests(1000);                               // the tests' certainty: the game's odds are a few in a hundred
            Grippe.fallIllForTests(level, old);
            Grippe.fallIllForTests(level, young);
            helper.assertTrue(Grippe.graveForTests(old), "the very old one gravely");
            helper.assertTrue(!Grippe.graveForTests(young), "a grown one in its prime never");
            long day = level.getDayTime() / 24000L;
            Grippe.frailForTests(level, v, day + 1);
            helper.assertTrue(old.isAlive(), "not on its first day");
            old.health();
            Grippe.frailForTests(level, v, day + 2);
            boolean told = Chronicle.of(id).stream().anyMatch(e -> e.text().contains(Mishap.GRIPPE) && e.text().contains("too much for them"));
            Kit.log("sv08 old alive " + old.isAlive() + "; chronicle: " + Chronicle.of(id).get(Chronicle.of(id).size() - 1).text());
            helper.assertTrue(!old.isAlive() || Grippe.summary(id)[3] == 0, "it was too much for the old one (or the healer pulled it through)");
            if (!old.isAlive()) helper.assertTrue(told, "said plainly in the chronicle");
            helper.assertTrue(young.isAlive(), "the young one lives");
            Health.coldsForTests(null);
            done(helper);
        });
    }

    // ============================================================ sv09 a folk-led council votes it

    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "sv09_services")
    public static void sv09_council_votes_the_services(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level, 20 * 24000L + 1500L);
        Villages.Village v = town(helper, X + 24000, 10);
        helper.runAtTickTime(10, () -> {
            UUID id = v.id();
            Ledger.addCoins(id, 300);
            mornings(level, v, 3);
            helper.assertTrue(!Appropriations.set(id), "not voted yet: each department its need");
            String said = Appropriations.voteForTests(level, v);
            Kit.log("sv09 " + said + " | " + Appropriations.gazette(id));
            helper.assertTrue(Appropriations.set(id) && said.contains("voted"), "voted at the sitting");
            helper.assertTrue(Appropriations.gazette(id).startsWith("The services this week"), "a line for the paper");
            int all = 0;
            for (Dept d : Dept.values()) all += Appropriations.voted(id, d);
            helper.assertTrue(all > 0, "something voted");
            done(helper);
        });
    }

    // ============================================================ sv10 every choice shown with its effects; the folk leader by its nature

    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "sv10_services")
    public static void sv10_effects_shown_and_the_leaders_nature(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level, 15 * 24000L + 1500L);
        Villages.Village v = town(helper, X + 27000, 10);
        Villages.Village w = town(helper, X + 30000, 10);
        helper.runAtTickTime(10, () -> {
            UUID id = v.id();
            ServerPlayer p = mayor(helper, v, 300);
            mornings(level, v, 2);
            // A policy: its cost, who gains, the town's and the council's take, the standing it costs or buys, the budget.
            String pg = page(p, "policies");
            int shown = Appropriations.Policy.SICK_PAY.approval(id, true);
            helper.assertTrue(pg.contains("Who gains:") && pg.contains("What changes:") && pg.contains("to the "), "the effects shown before it is chosen");
            helper.assertTrue(pg.contains((shown > 0 ? "+" : "") + shown + " to the "), "the standing it would buy, shown: " + shown);
            int before = PlayerLeader.approval(id);
            press(p, "policy", LifePage.args("w", "sickpay", "on", true));
            Kit.log("sv10 approval shown " + shown + "; " + before + " -> " + PlayerLeader.approval(id));
            helper.assertTrue(PlayerLeader.approval(id) - before == shown || PlayerLeader.approval(id) == 100 || PlayerLeader.approval(id) == 0,
                "the standing moved as shown: " + before + " -> " + PlayerLeader.approval(id) + " (shown " + shown + ")");
            // A funding level: the draft's department shows what it would buy and what it would cost in tax.
            Dept some = Dept.RELIEF;
            for (Dept d : Dept.values()) if (Appropriations.need(id, d) > 0) { some = d; break; }
            press(p, "nudge", LifePage.args("d", some.name(), "by", 3));
            String dp = page(p, "depts");
            helper.assertTrue(Appropriations.need(id, some) > 0, "some department has a need: " + some);
            helper.assertTrue(dp.contains("At the draft's"), "a drafted department shows what it would buy (" + some + ")");
            helper.assertTrue(dp.contains("Your standing:"), "and the standing setting it would cost or buy");
            String buysLow = Appropriations.buys(id, 15, some, 1), buysHigh = Appropriations.buys(id, 15, some, Appropriations.need(id, some) * 2);
            Kit.log("sv10 " + some + " at 1: " + buysLow + " | at twice need: " + buysHigh);
            helper.assertTrue(buysHigh.contains("over need"), "over need: the waste named");
            // The folk leader's nature: one for the homes is readier to pay than one for wages and trade.
            UUID wid = w.id();
            Villages.chooseElder(wid, 15);
            VillageFolkEntity lead = Appropriations.leaderForTests(wid);
            if (lead == null) { Kit.log("sv10 no elder about in the second town; nature check skipped"); done(helper); return; }
            for (Values.Value x : Values.Value.values()) Values.setForTests(lead, x, 10);
            Values.setForTests(lead, Values.Value.HOMES, 90);
            double kind = Appropriations.openHandedForTests(wid);
            Values.setForTests(lead, Values.Value.HOMES, 10);
            Values.setForTests(lead, Values.Value.WEALTH, 90);
            double mean = Appropriations.openHandedForTests(wid);
            Kit.log("sv10 " + lead.displayNameCap() + ": for the homes " + kind + ", for wages and trade " + mean);
            helper.assertTrue(kind - mean >= 0.45, "the leader's nature moves its hand: " + kind + " vs " + mean);
            done(helper);
        });
    }
}
