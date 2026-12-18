package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.block.VillageFolkSpawnerBlock;
import com.jrpetty.mcassistant.entity.Appropriations;
import com.jrpetty.mcassistant.entity.AssistantEntity.StationTask;
import com.jrpetty.mcassistant.entity.Careers;
import com.jrpetty.mcassistant.entity.CivicLand;
import com.jrpetty.mcassistant.entity.Commissions;
import com.jrpetty.mcassistant.entity.JobWorth;
import com.jrpetty.mcassistant.entity.LabourMarket;
import com.jrpetty.mcassistant.entity.Policies;
import com.jrpetty.mcassistant.entity.PolicyBook;
import com.jrpetty.mcassistant.entity.TownModel;
import com.jrpetty.mcassistant.entity.TownSnapshot;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.jrpetty.mcassistant.entity.Villages;
import com.jrpetty.mcassistant.entity.WarChest;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * [glue5] The packages wired together, cause to effect: a department's appropriation moved from the book of policies is the
 * Services page's appropriation, priced on paper at what it changes, and the forecast's crime rises as the watch it buys
 * falls; the militia levy and the war chest set from the book are the war chest's own; a commission's fee lines stand at
 * the book's sales tax and licence; a master's hour at a commission costs more than an apprentice's; and the minimum wage
 * is a floor under the rank's pay.
 *
 * <p>Each on its own ground (x 24510000 on, z 75600), in a batch of its own.
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class GlueGameTests {

    private static final String EMPTY = "empty";
    private static final int Z = 75600;

    private static List<VillageFolkEntity> town(GameTestHelper helper, ServerLevel level, int x, int n) {
        Kit.reset(level);
        CivicLand.liveForTests(true);
        PolicyBook.resetForTests();
        Appropriations.resetForTests();
        Commissions.resetForTests();
        Kit.hold(level, x, Z, 64);
        Kit.prepare(level, x, Z, 64);
        List<VillageFolkEntity> folk = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, Kit.surface(level, x - 3 + (i % 4) * 2, Z - 2 + (i / 4) * 2), 0.0F);
            helper.assertTrue(f != null, "folk " + i + " raised");
            f.ensurePersona();
            f.setAgeForTests(30);
            f.setJob(i % 2 == 0 ? StationTask.FARM : StationTask.WOOD);
            folk.add(f);
        }
        return folk;
    }

    // ============================================================ gl01 a department, from the book

    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "gl_gl01_services")
    public static void gl01_a_department_moved_from_the_book(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 24510000;
        level.setDayTime(6 * 24000L + 3000L);
        List<VillageFolkEntity> folk = town(helper, level, x, 8);
        UUID id = folk.get(0).ownerId();
        Villages.Village v = Villages.get(id);
        Ledger.addCoins(id, 400);
        for (Appropriations.Dept d : Appropriations.Dept.values()) Appropriations.needForTests(id, d, 70);
        Appropriations.enactForTests(id, Appropriations.Dept.WATCH, 70);
        Kit.Expect ok = new Kit.Expect();
        PolicyBook.Lever watch = PolicyBook.lever("svc.watch");
        ok.that(watch != null && watch.group == PolicyBook.Group.SERVICES, "the watch's appropriation is a lever of the book, among the services");
        ok.that(PolicyBook.lever("svc.sickpay") != null && PolicyBook.lever("budget.watch") == null, "sick pay is in the book; the old budget steps are not");
        ok.that(watch != null && watch.now(id) == 100, "it stands at its need: " + (watch == null ? -1 : watch.now(id)));
        TownModel.Snapshot s = TownSnapshot.take(level, v);
        ok.that(s.svcNeed[TownModel.D_WATCH] == 70 && s.svcVoted[TownModel.D_WATCH] == 70, "the snapshot holds the department as voted");
        // The forecast: the watch at half its need, against as it is, with the town's crime as it has been.
        s.crimeWeek = 6;
        TownModel.Knobs half = PolicyBook.knobsWith(s.now, Map.of("svc.watch", 50));
        double crimeNow = TownModel.forecast(s, s.now, 6, 6, 11).avg("crime"), crimeHalf = TownModel.forecast(s, half, 6, 6, 11).avg("crime");
        ok.that(crimeHalf > crimeNow * 1.1, "the forecast's crime rises as the watch it buys falls: " + crimeNow + " -> " + crimeHalf);
        s.svcOwn[TownModel.D_WATCH] = 50;                                    // its own coin the last week (no mornings kept yet here)
        double spendNow = TownModel.forecast(s, s.now, 4, 1, 3).avg("spending"), spendHalf = TownModel.forecast(s, half, 4, 1, 3).avg("spending");
        ok.that(spendHalf < spendNow, "and its spending falls: " + spendNow + " -> " + spendHalf);
        // Enacted: the Services page's appropriation is the book's.
        String said = PolicyBook.enact(level, v, Map.of("svc.watch", 50), "the tests", false, null);
        ok.that(!said.startsWith("!"), "enacted: " + said);
        ok.that(Appropriations.voted(id, Appropriations.Dept.WATCH) == 35, "the watch voted half its need: " + Appropriations.voted(id, Appropriations.Dept.WATCH));
        ok.that(watch != null && watch.now(id) == 50, "and the book reads it back: " + (watch == null ? -1 : watch.now(id)));
        if (!ok.clean()) helper.fail(ok.summary());
        helper.succeed();
    }

    // ============================================================ gl02 the war's purse, from the book

    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "gl_gl02_war")
    public static void gl02_the_militia_levy_and_the_war_chest_from_the_book(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 24514000;
        level.setDayTime(6 * 24000L + 3000L);
        List<VillageFolkEntity> folk = town(helper, level, x, 6);
        UUID id = folk.get(0).ownerId();
        Villages.Village v = Villages.get(id);
        Ledger.addCoins(id, 300);
        Kit.Expect ok = new Kit.Expect();
        ok.that(PolicyBook.lever("war.militia") != null && PolicyBook.lever("war.chest") != null, "the levy and the chest are levers of the book");
        String said = PolicyBook.enact(level, v, Map.of("war.militia", 2, "war.chest", 60), "the tests", false, null);
        ok.that(!said.startsWith("!"), "enacted: " + said);
        ok.that(WarChest.levy(id) == 2, "the war chest's levy is the book's: " + WarChest.levy(id));
        ok.that(WarChest.chest(id) == 60, "sixty set aside: " + WarChest.chest(id));
        ok.that(Ledger.coins(id) == 300, "setting coin aside spends none: " + Ledger.coins(id));
        WarChest.levy(id, 0);
        WarChest.fund(id, -WarChest.chest(id));
        if (!ok.clean()) helper.fail(ok.summary());
        helper.succeed();
    }

    // ============================================================ gl03 a commission's fees and its rank

    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "gl_gl03_commission")
    public static void gl03_a_commissions_fees_and_its_makers_rank(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 24518000;
        level.setDayTime(8 * 24000L + 1000L);
        List<VillageFolkEntity> folk = town(helper, level, x, 6);
        UUID id = folk.get(0).ownerId();
        Villages.Village v = Villages.get(id);
        Ledger.addCoins(id, 300);
        VillageFolkEntity smith = folk.get(1);
        smith.setJob(StationTask.SMITH);
        Kit.Expect ok = new Kit.Expect();
        String said = PolicyBook.enact(level, v, Map.of("tax.sales", 10, "licence", 5), "the tests", false, null);
        ok.that(!said.startsWith("!") && Policies.v(id, "tax.sales") == 10, "the sales tax and the licence set in the book: " + said);
        Commissions.Ask a = new Commissions.Ask();
        a.item = Items.IRON_SWORD;
        a.count = 1;
        Careers.setForTests(smith, 0, 0, 50);
        Commissions.Quote low = smithQuote(level, id, a, smith);
        ok.that(low != null, "the smith quotes");
        if (low != null) {
            ok.that(low.taxPct == 10, "the fee line's sales tax is the book's: " + low.taxPct);
            ok.that(low.licence == 500 / 7, "the licence a day's of five coins a week: " + low.licence);
            Careers.setForTests(smith, 3, 0, 50);
            Commissions.Quote high = smithQuote(level, id, a, smith);
            ok.that(high != null && high.rate > low.rate, "a senior smith's hour dearer than an apprentice's: " + low.rate + " -> " + (high == null ? -1 : high.rate)
                + " (pay " + Careers.payFactor(smith) + ")");
        }
        if (!ok.clean()) helper.fail(ok.summary());
        helper.succeed();
    }

    private static Commissions.Quote smithQuote(ServerLevel level, UUID id, Commissions.Ask a, VillageFolkEntity smith) {
        for (Commissions.Quote q : Commissions.quotes(level, id, a)) if (q.maker.kind().equals("folk") && q.maker.folk() == smith) return q;
        return null;
    }

    // ============================================================ gl04 the minimum wage under the rank's pay

    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "gl_gl04_floor")
    public static void gl04_the_minimum_wage_is_a_floor_under_the_ranks_pay(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 24522000;
        level.setDayTime(8 * 24000L + 1000L);
        List<VillageFolkEntity> folk = town(helper, level, x, 6);
        UUID id = folk.get(0).ownerId();
        VillageFolkEntity hand = folk.get(1);
        hand.setJob(StationTask.SMITH);
        Careers.setForTests(hand, 0, 0, 50);
        Kit.Expect ok = new Kit.Expect();
        if (!LabourMarket.live(id)) {
            Kit.log("[VT] gl04: the labour market is not live in this town; the floor is the living wage's");
            helper.succeed();
            return;
        }
        LabourMarket.setMinimum(id, 20, "the tests");
        int min = LabourMarket.minimumWage(id);
        int paid = JobWorth.payOf(hand).worthPart();
        ok.that(Careers.payFactor(hand) < 1.0, "an apprentice's rank pays under the trade's wage: " + Careers.payFactor(hand));
        ok.that(paid >= min, "its wage never under the minimum wage after the rank's cut: " + paid + " against " + min);
        LabourMarket.setMinimum(id, 0, "the tests");
        if (!ok.clean()) helper.fail(ok.summary());
        helper.succeed();
    }
}
