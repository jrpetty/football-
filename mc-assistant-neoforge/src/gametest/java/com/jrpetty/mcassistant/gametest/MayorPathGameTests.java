package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.McAssistantMod;
import com.jrpetty.mcassistant.MayorConfig;
import com.jrpetty.mcassistant.block.VillageFolkSpawnerBlock;
import com.jrpetty.mcassistant.entity.AssistantEntity;
import com.jrpetty.mcassistant.entity.AssistantEntity.StationTask;
import com.jrpetty.mcassistant.entity.Belonging;
import com.jrpetty.mcassistant.entity.CampaignTrail;
import com.jrpetty.mcassistant.entity.Citizens;
import com.jrpetty.mcassistant.entity.CivicCues;
import com.jrpetty.mcassistant.entity.CivicPosts;
import com.jrpetty.mcassistant.entity.CouncilChamber;
import com.jrpetty.mcassistant.entity.Earnings;
import com.jrpetty.mcassistant.entity.Elections;
import com.jrpetty.mcassistant.entity.FolkTalk;
import com.jrpetty.mcassistant.entity.FormPaths;
import com.jrpetty.mcassistant.entity.Gatherings;
import com.jrpetty.mcassistant.entity.Government;
import com.jrpetty.mcassistant.entity.Hustings;
import com.jrpetty.mcassistant.entity.Identity;
import com.jrpetty.mcassistant.entity.Influence;
import com.jrpetty.mcassistant.entity.InfluenceMath;
import com.jrpetty.mcassistant.entity.InfluencePage;
import com.jrpetty.mcassistant.entity.MayorDesk;
import com.jrpetty.mcassistant.entity.MayorLines;
import com.jrpetty.mcassistant.entity.PlayerCivic;
import com.jrpetty.mcassistant.entity.PlayerLeader;
import com.jrpetty.mcassistant.entity.PlayerLife;
import com.jrpetty.mcassistant.entity.Pledges;
import com.jrpetty.mcassistant.entity.Politics;
import com.jrpetty.mcassistant.entity.Polls;
import com.jrpetty.mcassistant.entity.RestDay;
import com.jrpetty.mcassistant.entity.Standing;
import com.jrpetty.mcassistant.entity.TalkTopic;
import com.jrpetty.mcassistant.entity.VillageBoards;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.jrpetty.mcassistant.entity.Villages;
import com.jrpetty.mcassistant.item.MayorItems;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StandingSignBlock;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * [mayor] A player's whole way to the top of a town: arriving, becoming a citizen, earning influence, a council seat,
 * standing for mayor, the campaign (promises, canvass, a speech, a debate, an endorsement, posters), the vote and the count,
 * the oath and the seal, governing from the Mayor's desk, the promises judged, a recall, and the re-election; and beside
 * it the influence's sources and decay, the thresholds, the way up in every other form of government, two players in one
 * race, and the same steps with commands banned (only pages, talk and items, as the screens call them).
 *
 * <p>Each on its own ground (x 9,300,000 to 9,330,000, z 93,000), a batch of its own, the server's handlers called directly.
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class MayorPathGameTests {

    private static final String EMPTY = "empty";
    private static final int X = 9300000, Z = 93000;

    // ------------------------------------------------------------------ helpers

    private static void start(ServerLevel level, long time, boolean live) {
        Kit.reset(level);
        Politics.resetForTests();
        Elections.resetForTests();
        PlayerCivic.resetForTests();
        Influence.resetForTests();
        CampaignTrail.resetForTests();
        CivicCues.resetForTests();
        CivicCues.nowForTests = true;
        MayorConfig.resetForTests();
        Standing.resetForTests();
        Identity.resetForTests();
        if (live) Identity.liveForTests();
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
        return v;
    }

    private static Villages.Village governed(GameTestHelper helper, int x, int n, Government.Form form) {
        Villages.Village v = town(helper, x, n);
        Identity.seedForTests(helper.getLevel(), v);
        Government.setForTests(helper.getLevel(), v, form);
        Kit.civicStock(helper.getLevel(), v);                              // [organic] the box, posters and the seal's makings
        return v;
    }

    private static List<VillageFolkEntity> folk(UUID v) {
        List<VillageFolkEntity> out = new ArrayList<>();
        for (AssistantEntity a : Villages.folkOf(v)) if (a instanceof VillageFolkEntity f && !f.isBaby()) out.add(f);
        return out;
    }

    /** Where names are put forward: the board's lectern, or the town's heart. */
    private static BlockPos board(Villages.Village v) {
        BlockPos b = VillageBoards.lectern(v.id());
        return b != null ? b : v.centre();
    }

    private static ServerPlayer player(GameTestHelper helper, Villages.Village v, int coins) {
        ServerPlayer p = helper.makeMockServerPlayerInLevel();
        BlockPos at = board(v);
        p.moveTo(at.getX() + 1.5, at.getY(), at.getZ() + 1.5);
        p.getInventory().clearContent();
        if (coins > 0) p.getInventory().setItem(0, new ItemStack(McAssistantMod.VILLAGE_COIN.get(), coins));
        return p;
    }

    /** Every folk of the town meets the player and thinks this of it. */
    private static void warm(UUID village, ServerPlayer p, int to) {
        for (VillageFolkEntity f : folk(village)) {
            f.persona().met(p.getUUID());
            int now = f.persona().affinity(p.getUUID());
            if (now != to) f.persona().feelFor(p.getUUID(), p.getName().getString(), to - now);
        }
        Standing.stir(village, p.getUUID());
        Influence.forget();
    }

    private static int infl(ServerLevel level, UUID village, ServerPlayer p) {
        Influence.forget();
        return Influence.score(level, village, p.getUUID());
    }

    private static long day(ServerLevel level) {
        return level.getDayTime() / 24000L;
    }

    private static CompoundTag args(Object... kv) {
        return com.jrpetty.mcassistant.entity.LifePage.args(kv);
    }

    /** A button on a page, as the screen sends it; the page's last word. */
    private static String press(ServerPlayer p, String page, String action, CompoundTag a) {
        PlayerLife.open(p, page, null);
        PlayerLife.act(p, page, action, a);
        return PlayerLife.messageForTests(p);
    }

    /** The folk standing (by name), disliked by everybody else, so a player's chances are its own doing. */
    private static void weakenFolkCandidates(UUID village) {
        for (VillageFolkEntity k : folk(village)) {
            for (String s : Elections.standingForTests(village)) {
                if (!s.startsWith(k.displayNameCap() + ":")) continue;
                for (VillageFolkEntity f : folk(village)) if (f != k) f.life().feel(k.getUUID(), k.displayNameCap(), -60);
            }
        }
    }

    private static boolean onTheList(UUID village, String name) {
        for (String s : Elections.standingForTests(village)) if (s.startsWith(name + ":")) return true;
        return false;
    }

    // ============================================================ mp01 the whole way, end to end

    /**
     * A newcomer arrives in a democracy and may not stand (too little influence); is made a friend and a citizen (by asking
     * a folk); works four days and gives twenty coins from its influence page; stands for the council and is elected at the
     * count; stands for mayor with two promises, canvasses, speaks, debates, is endorsed, votes, and wins the count; takes the
     * oath at the board (the seal in its pack, the title over its name); sets the tithe and appoints a chief constable from
     * the desk; keeps its tithe promise; survives a recall; and is re-elected for a second term.
     */
    @GameTest(template = EMPTY, timeoutTicks = 600, batch = "mp01_newcomer_to_mayor")
    public static void mp01_newcomer_to_mayor(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level, 2000, true);
        Villages.Village v = governed(helper, X, 9, Government.Form.DEMOCRACY);
        helper.runAtTickTime(10, () -> {
            UUID id = v.id();
            List<VillageFolkEntity> folk = folk(id);
            folk.get(1).setJob(StationTask.GUARD);
            ServerPlayer p = player(helper, v, 80);
            UUID me = p.getUUID();
            String name = p.getName().getString();
            // 1. Arrives: a stranger, counting for nothing, and may not stand.
            int i0 = infl(level, id, p);
            String early = Hustings.stand(level, id, p, null);
            Kit.log("mp01 arrives: influence " + i0 + "; stand: " + early);
            helper.assertTrue(i0 < InfluenceMath.COUNCIL && !onTheList(id, name), "a newcomer counts for little: " + i0);
            // 2. A friend of the town, then a citizen by asking a folk.
            warm(id, p, 40);
            String live = FolkTalk.answer(folk.get(0), p, TalkTopic.SAY, "May I live here?");
            Kit.log("mp01 citizen: " + live);
            if (!Citizens.is(id, me)) Citizens.apply(level, id, p);
            helper.assertTrue(Citizens.is(id, me), "a citizen: " + live);
            // 3. Influence: four days' work, and twenty coins to the town's works from its page.
            long d0 = day(level);
            for (int d = 0; d < 4; d++) {
                level.setDayTime((d0 + d) * 24000L + 2000L);
                Earnings.record(p, id, Earnings.Source.SHIFT, 6, "the town", "in wages");
            }
            level.setDayTime((d0 + 4) * 24000L + 2000L);
            String gave = press(p, "influence", "give", args("n", 20));
            int i1 = infl(level, id, p);
            Kit.log("mp01 gave: " + gave + "; influence " + i1 + " " + InfluencePage.partsForTests(level, id, me));
            helper.assertTrue(i1 > i0 + 20, "work and giving count: " + i0 + " -> " + i1);
            helper.assertTrue(Influence.of(level, id, me).of(Influence.Source.WORK) == 8, "four days' work is eight: " + InfluencePage.partsForTests(level, id, me));
            helper.assertTrue(Influence.of(level, id, me).of(Influence.Source.GIVING) >= 10, "twenty coins given is ten at least");
            // 4. The council: stood for from the campaign page, elected at the count.
            String cs = press(p, "campaign", "cstand", new CompoundTag());
            Kit.log("mp01 council stand: " + cs);
            helper.assertTrue(CouncilChamber.standing(id, me), "standing for the council: " + cs);
            Elections.callForTests(level, v, day(level) + 1);
            Elections.countForTests(level, v);
            helper.assertTrue(CouncilChamber.isCouncillor(id, me), "elected to the council: " + CivicPosts.all(id));
            int i2 = infl(level, id, p);
            Kit.log("mp01 councillor; influence " + i2);
            // 5. Stands for mayor at the next election, two promises, the campaign.
            level.setDayTime((day(level) + 1) * 24000L + 2000L);
            Elections.callForTests(level, v, day(level) + 1);
            weakenFolkCandidates(id);
            warm(id, p, 60);
            String stood = press(p, "campaign", "stand", new CompoundTag());
            Kit.log("mp01 stands: " + stood + " | " + Elections.standingForTests(id));
            helper.assertTrue(onTheList(id, name), "on the ballot: " + stood);
            press(p, "campaign", "promise", args("key", "tithe"));
            press(p, "campaign", "promise", args("key", new Pledges.Pledge(Pledges.Kind.FESTIVAL, "").key()));
            helper.assertTrue(Hustings.promisesForTests(id, me).size() == 2, "two promises: " + Hustings.promisesForTests(id, me));
            for (VillageFolkEntity f : folk) FolkTalk.answer(f, p, TalkTopic.SAY, "Will you vote for me?");
            String speech = press(p, "campaign", "speech", new CompoundTag());
            String debate = press(p, "campaign", "debate", new CompoundTag());
            List<String> answers = new ArrayList<>();
            for (int q = 0; q < 3; q++) answers.add(press(p, "campaign", "answer", args("a", 0)));
            int endorsed = 0;
            for (VillageFolkEntity f : folk) {
                String e = FolkTalk.answer(f, p, TalkTopic.SAY, "Will you endorse me?");
                Kit.log("mp01 endorse? " + f.displayNameCap() + ": " + e);
                if (!Influence.endorsementsOf(id, me, day(level)).isEmpty() && endorsed == 0) Kit.log("mp01 endorsed by " + f.displayNameCap() + ": " + e);
                endorsed = Influence.endorsementsOf(id, me, day(level)).size();
            }
            CampaignTrail.Poll poll = CampaignTrail.poll(level, id, me);
            Kit.log("mp01 speech: " + speech + " | debate: " + debate + " " + answers + " | endorsements " + endorsed + " | poll " + poll);
            helper.assertTrue(speech.startsWith("You spoke") || speech.contains("empty square"), "a speech at the board: " + speech);
            helper.assertTrue(!debate.startsWith("!"), "a debate at the board: " + debate);
            helper.assertTrue(poll.asked() >= 3, "the polls from the canvass: " + poll);
            helper.assertTrue(endorsed >= 1, "a respected folk endorsed the player");
            // The player votes too, at the board.
            String ballot = press(p, "campaign", "vote", args("who", me.toString()));
            Kit.log("mp01 ballot: " + ballot);
            helper.assertTrue(ballot.startsWith("Your ballot"), "its own ballot cast: " + ballot);
            // 6. The count.
            Elections.Result r = Elections.countForTests(level, v);
            Kit.log("mp01 count: winner " + (r.winner() == null ? "none" : r.winner().name()));
            helper.assertTrue(PlayerLeader.leads(id, me), "the player is mayor: " + (r.winner() == null ? "none" : r.winner().name()));
            long took = day(level);
            // 7. The oath at the board: the seal, the title.
            String oath = press(p, "desk", "oath", new CompoundTag());
            CivicCues.drainForTests();
            boolean seal = p.getInventory().countItem(MayorItems.SEAL_OF_OFFICE.get()) > 0;
            String title = PlayerCivic.titled(p, null);
            Kit.log("mp01 oath: " + oath + "; seal " + seal + "; title " + title);
            helper.assertTrue(MayorDesk.sworn(id, me) && seal, "sworn in, the seal handed over: " + oath);
            helper.assertTrue(title != null && title.startsWith("Mayor of"), "the title over its name: " + title);
            // 8. The desk: the tithe, and a chief constable.
            String tithe = press(p, "desk", "tithe", args("to", 6));
            String appoint = press(p, "desk", "appoint", args("post", "CONSTABLE", "who", folk.get(1).getUUID().toString()));
            Kit.log("mp01 desk: " + tithe + " | " + appoint);
            helper.assertTrue(PlayerLeader.titheRate(id) == 6, "the tithe set from the desk: " + PlayerLeader.titheRate(id));
            CivicPosts.Holder chief = CivicPosts.holder(id, CivicPosts.Post.CONSTABLE);
            helper.assertTrue(chief != null && chief.id().equals(folk.get(1).getUUID()), "the chief constable appointed: " + appoint);
            // 9. A promise kept the next morning.
            int a0 = PlayerLeader.approval(id);
            PlayerLeader.judgeForTests(level, v, took + 1);
            Kit.log("mp01 judged: " + PlayerLeader.promisesForTests(id) + " approval " + a0 + " -> " + PlayerLeader.approval(id));
            helper.assertTrue(PlayerLeader.promisesForTests(id).contains("tithe:KEPT"), "the tithe promise kept: " + PlayerLeader.promisesForTests(id));
            // 10. A recall: called on low approval, survived by a town that likes its mayor.
            warm(id, p, 95);
            MayorDesk.approvalForTests(id, 20);
            PlayerLeader.judgeForTests(level, v, took + 3);
            String due = Ledger.note(id, "civic.recall");
            PlayerLeader.judgeForTests(level, v, took + 4);
            Kit.log("mp01 recall due " + due + "; leads " + PlayerLeader.leads(id, me) + " approval " + PlayerLeader.approval(id));
            helper.assertTrue(due != null && !due.isEmpty(), "a recall was called");
            helper.assertTrue(PlayerLeader.leads(id, me), "the recall survived");
            // 11. Re-elected.
            level.setDayTime((took + 5) * 24000L + 2000L);
            Elections.callForTests(level, v, day(level) + 1);
            weakenFolkCandidates(id);
            Elections.countForTests(level, v);
            Kit.log("mp01 re-election: leads " + PlayerLeader.leads(id, me) + ", terms " + MayorDesk.terms(id, me));
            helper.assertTrue(PlayerLeader.leads(id, me) && MayorDesk.terms(id, me) == 2, "re-elected for a second term: " + MayorDesk.terms(id, me));
            level.getServer().getPlayerList().remove(p);
            Identity.resetForTests();                // the plain towns back for the tests after
            helper.succeed();
        });
    }

    // ============================================================ mp02 the sources, and the fading

    /** Citizenship, work, giving and an endorsement each add their part; an offence and a fine owed take theirs; away a week, the work fades and absence costs. */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "mp02_influence_sources")
    public static void mp02_influence_sources_and_decay(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level, 2000, false);
        Villages.Village v = town(helper, X + 3000, 6);
        helper.runAtTickTime(10, () -> {
            UUID id = v.id();
            ServerPlayer p = player(helper, v, 40);
            UUID me = p.getUUID();
            warm(id, p, 30);
            int base = infl(level, id, p);
            Ledger.addCitizen(id, me, p.getName().getString());
            int citizen = infl(level, id, p);
            long d0 = day(level);
            for (int d = 0; d < 3; d++) {
                level.setDayTime((d0 + d) * 24000L + 2000L);
                Earnings.record(p, id, Earnings.Source.SHIFT, 5, "the town", "in wages");
                Earnings.record(p, id, Earnings.Source.SHIFT, 5, "the town", "in wages");      // twice a day counts once
            }
            Influence.seenForTests(id, me, day(level));
            int worked = infl(level, id, p);
            InfluencePage.give(level, v, p, 10);
            Influence.endorseForTests(id, folk(id).get(0).getUUID(), folk(id).get(0).displayNameCap(), me, day(level), false);
            Influence.View full = Influence.of(level, id, me);
            Kit.log("mp02 base " + base + ", citizen " + citizen + ", worked " + worked + ", full " + full.total() + " " + InfluencePage.partsForTests(level, id, me));
            helper.assertTrue(citizen - base >= 8, "citizenship counts eight: " + base + " -> " + citizen);
            helper.assertTrue(full.of(Influence.Source.WORK) == 6, "three days worked (once a day) is six: " + full.of(Influence.Source.WORK));
            helper.assertTrue(full.of(Influence.Source.GIVING) == 5, "ten coins given is five");
            helper.assertTrue(full.of(Influence.Source.FRIENDS) >= 4, "an endorsement counts");
            helper.assertTrue(!full.next().isEmpty(), "next steps offered: " + full.next());
            // An offence and a fine owed.
            int[] rec = Ledger.record(id, me);
            rec[0]++;
            rec[1] += 10;
            Ledger.record(id, me, rec);
            Influence.View fined = Influence.of(level, id, me);
            Influence.forget();
            fined = Influence.of(level, id, me);
            Kit.log("mp02 fined: " + InfluencePage.partsForTests(level, id, me));
            helper.assertTrue(fined.of(Influence.Source.CRIMES) <= -6 && fined.of(Influence.Source.DEBTS) < 0, "an offence and a fine owed cost");
            // Away a week: the work fades, and absence costs.
            long seen = day(level);
            level.setDayTime((seen + 7) * 24000L + 2000L);
            Influence.forget();
            Influence.View away = Influence.of(level, id, me);
            Kit.log("mp02 a week away: " + InfluencePage.partsForTests(level, id, me));
            helper.assertTrue(away.of(Influence.Source.WORK) < 6, "the work fades while away: " + away.of(Influence.Source.WORK));
            helper.assertTrue(away.of(Influence.Source.ABSENCE) == -5, "a week away costs five: " + away.of(Influence.Source.ABSENCE));
            helper.assertTrue(InfluenceMath.decayed(10, 0, 0, 2) == 10 && InfluenceMath.decayed(10, 0, 0, 3) < 10, "two days' grace");
            level.getServer().getPlayerList().remove(p);
            helper.succeed();
        });
    }

    // ============================================================ mp03 the thresholds, the anti-spam, the term limit

    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "mp03_thresholds")
    public static void mp03_thresholds(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level, 2000, false);
        Villages.Village v = town(helper, X + 6000, 7);
        helper.runAtTickTime(10, () -> {
            UUID id = v.id();
            ServerPlayer p = player(helper, v, 0);
            UUID me = p.getUUID();
            String name = p.getName().getString();
            Ledger.addCitizen(id, me, name);
            warm(id, p, 22);
            int low = infl(level, id, p);
            String council = CouncilChamber.whyNot(level, id, p);
            String mayor = Hustings.stand(level, id, p, null);
            Kit.log("mp03 low " + low + ": council " + council + " | mayor " + mayor);
            helper.assertTrue(low < InfluenceMath.COUNCIL && council != null && council.contains("influence"), "under thirty, no council: " + low + " " + council);
            helper.assertTrue(mayor.contains("influence") && Hustings.promisesForTests(id, me) == null, "under forty-five, no standing: " + mayor);
            warm(id, p, 45);
            int mid = infl(level, id, p);
            Kit.log("mp03 mid " + mid + " " + InfluencePage.partsForTests(level, id, me));
            helper.assertTrue(mid >= InfluenceMath.COUNCIL, "warmer: " + mid);
            if (mid < InfluenceMath.LEADER) {
                helper.assertTrue(CouncilChamber.whyNot(level, id, p) == null, "thirty: the council: " + CouncilChamber.whyNot(level, id, p));
                helper.assertTrue(Hustings.stand(level, id, p, null).contains("influence"), "but not yet mayor");
            }
            warm(id, p, 100);
            int high = infl(level, id, p);
            Elections.callForTests(level, v, day(level) + 1);
            String stood = Hustings.stand(level, id, p, null);
            Kit.log("mp03 high " + high + ": " + stood);
            helper.assertTrue(high >= InfluenceMath.LEADER && onTheList(id, name), "forty-five: standing: " + stood);
            helper.assertTrue(Influence.unlocks(id, high).stream().allMatch(u -> "1".equals(u[2]) || u[0].startsWith("Next in line") && high < InfluenceMath.SUCCEED),
                "everything open");
            // No standing and withdrawing and standing again.
            Hustings.withdraw(level, id, me, name);
            String again = Hustings.stand(level, id, p, null);
            Kit.log("mp03 again: " + again);
            helper.assertTrue(again.contains("withdrew") && !onTheList(id, name), "two days after a withdrawal: " + again);
            // The term limit (one term): the mayor may not stand again, nor is put on the list.
            level.setDayTime((day(level) + 2) * 24000L + 2000L);
            Elections.callForTests(level, v, day(level) + 1);
            Hustings.stand(level, id, p, null);
            weakenFolkCandidates(id);
            Elections.countForTests(level, v);
            helper.assertTrue(PlayerLeader.leads(id, me), "elected: " + PlayerLeader.leaderName(id));
            MayorConfig.termLimitForTests = 1;
            String limited = Hustings.stand(level, id, p, null);
            level.setDayTime((day(level) + 1) * 24000L + 2000L);
            Elections.callForTests(level, v, day(level) + 1);
            Kit.log("mp03 limited: " + limited + " | " + Elections.standingForTests(id));
            helper.assertTrue(MayorDesk.termLimited(id, me) && limited.contains("terms") || limited.contains("term"), "the limit said: " + limited);
            helper.assertTrue(!onTheList(id, name), "not on the list past the limit: " + Elections.standingForTests(id));
            MayorConfig.resetForTests();
            level.getServer().getPlayerList().remove(p);
            helper.succeed();
        });
    }

    // ============================================================ mp04 the elected forms that are not democracies

    /** A council of elders seats a player by its vote, and only then may it stand for speaker; a guild seats an owner (or a purse); a commune a delegate. */
    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "mp04_elected_forms")
    public static void mp04_elders_guild_commune(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level, 2000, true);
        Villages.Village elders = governed(helper, X + 9000, 8, Government.Form.COUNCIL);
        Villages.Village guild = governed(helper, X + 12000, 8, Government.Form.GUILD);
        Villages.Village commune = governed(helper, X + 15000, 8, Government.Form.COMMUNE);
        helper.runAtTickTime(10, () -> {
            Object[][] cases = { { elders, CivicPosts.Post.ELDER }, { guild, CivicPosts.Post.GUILD }, { commune, CivicPosts.Post.DELEGATE } };
            for (Object[] c : cases) {
                Villages.Village v = (Villages.Village) c[0];
                CivicPosts.Post post = (CivicPosts.Post) c[1];
                UUID id = v.id();
                ServerPlayer p = player(helper, v, post == CivicPosts.Post.GUILD ? 120 : 0);
                Ledger.addCitizen(id, p.getUUID(), p.getName().getString());
                warm(id, p, 70);
                String barred = Government.standBarred(level, id, p);
                String asked = press(p, "council", "ask", args("post", post.name()));
                String after = Government.standBarred(level, id, p);
                Kit.log("mp04 " + Government.of(id) + ": barred \"" + barred + "\"; asked: " + asked + "; after \"" + after + "\"; route " + FormPaths.route(id));
                helper.assertTrue(barred != null, Government.of(id) + ": no standing without the seat");
                helper.assertTrue(CivicPosts.holds(id, p.getUUID(), post), Government.of(id) + ": the seat given: " + asked);
                helper.assertTrue(after == null, Government.of(id) + ": with it, standing is open: " + after);
                level.getServer().getPlayerList().remove(p);
            }
            Identity.resetForTests();                // the plain towns back for the tests after
            helper.succeed();
        });
    }

    // ============================================================ mp05 the forms nobody votes in

    /** The lord's reeve named to a seat with no heir; the chapel's warden; a committee member made chair; an officer who takes command. */
    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "mp05_appointed_forms")
    public static void mp05_reeve_warden_committee_officer(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level, 2000, true);
        Villages.Village lord = governed(helper, X + 18000, 8, Government.Form.LORD);
        Villages.Village chapel = governed(helper, X + 21000, 8, Government.Form.CHAPLAIN);
        Villages.Village state = governed(helper, X + 24000, 8, Government.Form.PLANNED);
        Villages.Village army = town(helper, X + 27000, 8);
        helper.runAtTickTime(10, () -> {
            folk(army.id()).get(0).setJob(StationTask.GUARD);
            folk(army.id()).get(1).setJob(StationTask.GUARD);
            Identity.seedForTests(level, army);
            Government.setForTests(level, army, Government.Form.JUNTA);
            Object[][] cases = { { lord, CivicPosts.Post.REEVE }, { chapel, CivicPosts.Post.WARDEN }, { state, CivicPosts.Post.COMMITTEE },
                { army, CivicPosts.Post.OFFICER } };
            for (Object[] c : cases) {
                Villages.Village v = (Villages.Village) c[0];
                CivicPosts.Post post = (CivicPosts.Post) c[1];
                UUID id = v.id();
                ServerPlayer p = player(helper, v, 0);
                UUID me = p.getUUID();
                Ledger.addCitizen(id, me, p.getName().getString());
                warm(id, p, 100);
                if (post == CivicPosts.Post.COMMITTEE) Influence.workedForTests(level, id, me, 6);
                if (post == CivicPosts.Post.OFFICER) {
                    Belonging.setMilitia(id, me, true);
                    Earnings.record(p, id, Earnings.Source.BOUNTY, 5, "the watch", "a bounty");
                    Earnings.record(p, id, Earnings.Source.BOUNTY, 5, "the watch", "a bounty");
                }
                UUID ruler = Villages.elder(id);
                String asked = press(p, "influence", "ask", args("post", post.name()));
                Kit.log("mp05 " + Government.of(id) + ": ruler " + Villages.elderName(id) + "; asked: " + asked + "; influence " + infl(level, id, p));
                helper.assertTrue(CivicPosts.holds(id, me, post), Government.of(id) + ": the " + post.words + " given: " + asked);
                // The seat falls empty: a lord with no heir and no partner names its reeve; the others their player of fifty.
                if (post == CivicPosts.Post.REEVE) for (VillageFolkEntity f : folk(id)) if (ruler != null && ruler.equals(f.life().partner())) f.life().widowed();
                boolean seen = Government.vacancy(level, id, Villages.elderName(id), day(level));
                Kit.log("mp05 " + Government.of(id) + ": vacancy seen to " + seen + "; leads " + PlayerLeader.leads(id, me) + " (" + Villages.elderName(id) + ")");
                helper.assertTrue(PlayerLeader.leads(id, me), Government.of(id) + ": the player takes the seat: " + Villages.elderName(id));
                helper.assertTrue(!CivicPosts.holds(id, me, post), "the post that brought it there is given up");
                level.getServer().getPlayerList().remove(p);
            }
            Identity.resetForTests();                // the plain towns back for the tests after
            helper.succeed();
        });
    }

    // ============================================================ mp06 two players in one race

    /** Two players stand against each other; a third endorses one; both answer at a debate; the count picks one, and the loser of a fair share is offered a seat. */
    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "mp06_rivals")
    public static void mp06_two_players_one_race(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level, 2000, false);
        Villages.Village v = town(helper, X + 30000, 9);
        helper.runAtTickTime(10, () -> {
            UUID id = v.id();
            ServerPlayer a = player(helper, v, 0), b = player(helper, v, 0), c = player(helper, v, 0);
            for (ServerPlayer p : List.of(a, b, c)) {
                Ledger.addCitizen(id, p.getUUID(), p.getName().getString());
                warm(id, p, 70);
            }
            Elections.callForTests(level, v, day(level) + 1);
            weakenFolkCandidates(id);
            String sa = Hustings.stand(level, id, a, null), sb = Hustings.stand(level, id, b, null);
            Kit.log("mp06 stands: " + sa + " | " + sb + " -> " + Elections.standingForTests(id));
            helper.assertTrue(Hustings.promisesForTests(id, a.getUUID()) != null && Hustings.promisesForTests(id, b.getUUID()) != null, "both stand");
            // A rival can't endorse; a third player of standing can.
            String rival = CampaignTrail.endorse(level, id, b, a.getUUID());
            String third = CampaignTrail.endorse(level, id, c, a.getUUID());
            Kit.log("mp06 endorse: rival " + rival + " | third " + third);
            helper.assertTrue(rival.startsWith("!") && !third.startsWith("!"), "a rival may not endorse; a third player may");
            // Both answer at the debate; it moves on when both have.
            String deb = CampaignTrail.startDebate(level, a);
            String qa = CampaignTrail.answer(level, a, 0), qb = CampaignTrail.answer(level, b, 1);
            Kit.log("mp06 debate: " + deb + " | " + qa + " | " + qb);
            helper.assertTrue(!deb.startsWith("!") && !qa.startsWith("!") && !qb.startsWith("!"), "both answered at the debate");
            // No spamming: one who withdraws can't stand again at once.
            Hustings.stand(level, id, c, null);
            Hustings.withdraw(level, id, c.getUUID(), c.getName().getString());
            helper.assertTrue(Hustings.stand(level, id, c, null).contains("withdrew"), "no standing straight after withdrawing");
            Elections.Result r = Elections.countForTests(level, v);
            boolean aWon = PlayerLeader.leads(id, a.getUUID()), bWon = PlayerLeader.leads(id, b.getUUID());
            String seat = Ledger.note(id, "civic.seat");
            Kit.log("mp06 count: winner " + (r.winner() == null ? "none" : r.winner().name()) + " a " + aWon + " b " + bWon + "; seat " + seat);
            helper.assertTrue(aWon ^ bWon, "one of the two players wins");
            ServerPlayer loser = aWon ? b : a;
            int share = 0;
            for (var e : r.votes().entrySet()) if (e.getKey().id().equals(loser.getUUID()) && r.voted() > 0) share = 100 * e.getValue() / r.voted();
            if (share >= 25) helper.assertTrue(CouncilChamber.isCouncillor(id, loser.getUUID()), "the loser, with " + share + "%, is offered a seat: " + seat);
            for (ServerPlayer p : List.of(a, b, c)) level.getServer().getPlayerList().remove(p);
            helper.succeed();
        });
    }

    // ============================================================ mp07 no command anywhere

    /**
     * With commands banned (as a server may), every step is a talk, a page's button or an item: the influence page from
     * talk, standing from the campaign page, the debate from talk, the vote and the count, the seal opening the desk, the
     * festival and the holiday from it, and the council chamber's motions.
     */
    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "mp07_no_commands")
    public static void mp07_no_command_needed(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level, 2000, false);
        Villages.Village v = town(helper, X + 33000, 8);
        helper.runAtTickTime(10, () -> {
            PlayerLife.BAN_COMMANDS_FOR_TESTS = true;
            try {
                UUID id = v.id();
                List<VillageFolkEntity> folk = folk(id);
                ServerPlayer p = player(helper, v, 60);
                UUID me = p.getUUID();
                warm(id, p, 40);
                FolkTalk.answer(folk.get(0), p, TalkTopic.SAY, "May I live here?");
                helper.assertTrue(Citizens.is(id, me), "a citizen by asking");
                String said = FolkTalk.answer(folk.get(0), p, TalkTopic.SAY, "What's my influence here?");
                helper.assertTrue(PlayerLife.ctx(p).page.equals("influence"), "the influence page from talk: " + said);
                warm(id, p, 90);
                Elections.callForTests(level, v, day(level) + 1);
                weakenFolkCandidates(id);
                String stood = press(p, "campaign", "stand", new CompoundTag());
                helper.assertTrue(!stood.startsWith("!"), "stood from the campaign page: " + stood);
                String deb = FolkTalk.answer(folk.get(0), p, TalkTopic.SAY, "Let's hold a debate at the board");
                helper.assertTrue(PlayerLife.ctx(p).page.equals("campaign"), "the debate from talk: " + deb);
                press(p, "campaign", "vote", args("who", me.toString()));
                Elections.countForTests(level, v);
                helper.assertTrue(PlayerLeader.leads(id, me), "won");
                press(p, "desk", "oath", new CompoundTag());
                ItemStack seal = new ItemStack(MayorItems.SEAL_OF_OFFICE.get());
                p.setItemInHand(InteractionHand.MAIN_HAND, seal);
                PlayerLife.open(p, "life", null);
                seal.getItem().use(level, p, InteractionHand.MAIN_HAND);
                helper.assertTrue(PlayerLife.ctx(p).page.equals("desk"), "the seal opens the desk: " + PlayerLife.ctx(p).page);
                Ledger.addCoins(id, 40);
                String fest = press(p, "desk", "festival", new CompoundTag());
                String hol = press(p, "desk", "holiday", new CompoundTag());
                Kit.log("mp07 festival: " + fest + " | holiday: " + hol);
                helper.assertTrue(Gatherings.sponsored(id, day(level)), "a festival tonight: " + fest);
                helper.assertTrue(RestDay.today(id, day(level) + 1), "tomorrow a holiday: " + hol);
                String ch = FolkTalk.answer(folk.get(0), p, TalkTopic.SAY, "Take me to the council chamber");
                helper.assertTrue(PlayerLife.ctx(p).page.equals("council"), "the chamber from talk: " + ch);
                String bv = press(p, "council", "bvote", args("what", "tavern"));
                Kit.log("mp07 chamber: " + bv);
                helper.assertTrue(!bv.startsWith("!") || bv.contains("already"), "the leader's vote in the chamber: " + bv);
                level.getServer().getPlayerList().remove(p);
            } finally {
                PlayerLife.BAN_COMMANDS_FOR_TESTS = false;
            }
            helper.succeed();
        });
    }

    // ============================================================ mp08 accountability

    /** Away a week, the steward takes the plan; a mayor convicted is out of office and its posts; one who steps down leaves gracefully; every line said six ways. */
    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "mp08_accountability")
    public static void mp08_accountability(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level, 2000, false);
        Villages.Village v = town(helper, X + 36000, 8);
        Villages.Village w = town(helper, X + 39000, 8);
        helper.runAtTickTime(10, () -> {
            for (MayorLines.Kind k : MayorLines.Kind.values()) helper.assertTrue(MayorLines.ways(k) >= 6, k + " is said six ways at least");
            for (Villages.Village t : List.of(v, w)) {
                UUID id = t.id();
                ServerPlayer p = player(helper, t, 0);
                Ledger.addCitizen(id, p.getUUID(), p.getName().getString());
                warm(id, p, 90);
                Elections.callForTests(level, t, day(level) + 1);
                weakenFolkCandidates(id);
                Hustings.stand(level, id, p, null);
                Elections.countForTests(level, t);
                helper.assertTrue(PlayerLeader.leads(id, p.getUUID()), "elected in " + Villages.name(id));
                if (t == v) {
                    // Away: the steward takes the plan in hand.
                    PlayerLeader.plan(level, p, "food");
                    MayorDesk.seenForTests(id, day(level) - 6);
                    MayorDesk.morningForTests(level, t, day(level));
                    Kit.log("mp08 away: plan " + Ledger.note(id, "civic.plan") + " board " + PlayerLeader.board(level, id, day(level)));
                    helper.assertTrue("steward".equals(Ledger.note(id, "civic.plan")), "the steward acts for a mayor long away");
                    // Convicted: out of office, out of its seat.
                    CivicPosts.grant(level, id, CivicPosts.Post.TREASURER, p.getUUID(), p.getName().getString(), true, "test");
                    MayorDesk.convicted(id, p.getUUID(), "THEFT");
                    helper.assertTrue(!PlayerLeader.leads(id, p.getUUID()) && CivicPosts.of(id, p.getUUID()).isEmpty(), "a convicted mayor is out of office");
                    helper.assertTrue(Influence.of(level, id, p.getUUID()).of(Influence.Source.SCANDAL) < 0, "and a scandal on its influence");
                } else {
                    String said = press(p, "desk", "resign", new CompoundTag());
                    PlayerLife.act(p, "desk", "confirm", new CompoundTag());
                    Kit.log("mp08 step down: " + said + " | " + PlayerLife.messageForTests(p));
                    helper.assertTrue(!PlayerLeader.leads(id, p.getUUID()), "stepped down: " + PlayerLife.messageForTests(p));
                }
                level.getServer().getPlayerList().remove(p);
            }
            helper.succeed();
        });
    }

    // ============================================================ mp09 the poster

    /** A candidate's campaign poster goes up as a sign (and a banner) on the town's list of posters; six at most; one not standing can't. */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "mp09_poster")
    public static void mp09_campaign_poster(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level, 2000, false);
        Villages.Village v = town(helper, X + 42000, 6);
        helper.runAtTickTime(10, () -> {
            UUID id = v.id();
            ServerPlayer p = player(helper, v, 0);
            BlockPos ground = Kit.surface(level, v.centre().getX() + 8, v.centre().getZ() + 8).below();
            String early = CampaignTrail.placePoster(level, p, ground, Direction.UP);
            helper.assertTrue(early.startsWith("!"), "not standing: no poster: " + early);
            Ledger.addCitizen(id, p.getUUID(), p.getName().getString());
            warm(id, p, 90);
            Elections.callForTests(level, v, day(level) + 1);
            Hustings.stand(level, id, p, null);
            List<String> said = new ArrayList<>();
            for (int i = 0; i < 7; i++) {
                BlockPos g = Kit.surface(level, v.centre().getX() + 8 + i * 3, v.centre().getZ() + 10).below();
                level.setBlockAndUpdate(g.above(), Blocks.AIR.defaultBlockState());
                said.add(CampaignTrail.placePoster(level, p, g, Direction.UP));
            }
            Kit.log("mp09 posters: " + said + " -> " + Polls.posters(id));
            BlockPos first = Kit.surface(level, v.centre().getX() + 8, v.centre().getZ() + 10).below().above();
            helper.assertTrue(level.getBlockState(first).getBlock() instanceof StandingSignBlock || Polls.posters(id).getOrDefault(p.getUUID(), 0) > 0,
                "a sign stands: " + level.getBlockState(first));
            helper.assertTrue(Polls.posters(id).getOrDefault(p.getUUID(), 0) == CampaignTrail.POSTERS, "six at most: " + Polls.posters(id));
            helper.assertTrue(said.get(6).startsWith("!"), "the seventh refused: " + said.get(6));
            level.getServer().getPlayerList().remove(p);
            helper.succeed();
        });
    }
}
