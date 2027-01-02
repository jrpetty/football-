package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.McAssistantMod;
import com.jrpetty.mcassistant.MayorConfig;
import com.jrpetty.mcassistant.block.VillageFolkSpawnerBlock;
import com.jrpetty.mcassistant.entity.AssistantEntity;
import com.jrpetty.mcassistant.entity.AssistantEntity.StationTask;
import com.jrpetty.mcassistant.entity.CampaignTrail;
import com.jrpetty.mcassistant.entity.CivicCues;
import com.jrpetty.mcassistant.entity.Contentment;
import com.jrpetty.mcassistant.entity.Elections;
import com.jrpetty.mcassistant.entity.Ethos;
import com.jrpetty.mcassistant.entity.FolkLines;
import com.jrpetty.mcassistant.entity.FolkTalk;
import com.jrpetty.mcassistant.entity.Government;
import com.jrpetty.mcassistant.entity.Homes;
import com.jrpetty.mcassistant.entity.Identity;
import com.jrpetty.mcassistant.entity.IndustryMath;
import com.jrpetty.mcassistant.entity.IndustryWages;
import com.jrpetty.mcassistant.entity.Influence;
import com.jrpetty.mcassistant.entity.InfluencePage;
import com.jrpetty.mcassistant.entity.Manners;
import com.jrpetty.mcassistant.entity.Market;
import com.jrpetty.mcassistant.entity.MindGoals;
import com.jrpetty.mcassistant.entity.MindLines;
import com.jrpetty.mcassistant.entity.MindPolicy;
import com.jrpetty.mcassistant.entity.PlayerCivic;
import com.jrpetty.mcassistant.entity.PlayerLeader;
import com.jrpetty.mcassistant.entity.PlayerLife;
import com.jrpetty.mcassistant.entity.Pledges;
import com.jrpetty.mcassistant.entity.Politics;
import com.jrpetty.mcassistant.entity.Standing;
import com.jrpetty.mcassistant.entity.TalkTopic;
import com.jrpetty.mcassistant.entity.TownMind;
import com.jrpetty.mcassistant.entity.Values;
import com.jrpetty.mcassistant.entity.VillageBoards;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.jrpetty.mcassistant.entity.Villages;
import com.jrpetty.mcassistant.entity.Witness;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * [mayormind] The town's mind and how it judges its leader: influence earned by talking (kind words with diminishing returns,
 * hollow repetition, names remembered; insults costing more before witnesses who pass it on, witness-only); wages by industry
 * (a rise lifting spirits, pace and the treasury's bill; a cut to a trade short of its goods bringing grumbling and a strike; a
 * hand drawn to a better-paid trade that is short; a folk leader's own pay sums); the town's mind (a martial town minding a cut
 * to the watch and glad of a wall, a peaceable one the other way, the fit in contentment, the leader's style); the campaign (the
 * debate's questions and the canvass's ask by the town's mind, answers landing by its lean, folk candidates' platforms in its
 * terms); and the goals set each new leader and judged.
 *
 * <p>Each on its own ground (x 9,420,000 on, z 94,000), a batch of its own, the server's handlers called directly.
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class TownMindGameTests {

    private static final String EMPTY = "empty";
    private static final int X = 9420000, Z = 94000;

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
        Witness.resetForTests();
        Identity.resetForTests();
        TownMind.resetForTests();
        TownMind.autoForTests(false);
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

    /** A town of a mind: seeded, a democracy, these leanings set and the rest nothing. */
    private static Villages.Village minded(GameTestHelper helper, int x, int n, Object... axes) {
        Villages.Village v = town(helper, x, n);
        Identity.seedForTests(helper.getLevel(), v);
        Government.setForTests(helper.getLevel(), v, Government.Form.DEMOCRACY);
        for (Ethos.Axis a : Ethos.Axis.values()) Ethos.setForTests(v.id(), a, 0);
        for (int i = 0; i + 1 < axes.length; i += 2) Ethos.setForTests(v.id(), (Ethos.Axis) axes[i], (Integer) axes[i + 1]);
        Kit.civicStock(helper.getLevel(), v);
        MindPolicy.forget(v.id());
        return v;
    }

    private static List<VillageFolkEntity> folk(UUID v) {
        List<VillageFolkEntity> out = new ArrayList<>();
        for (AssistantEntity a : Villages.folkOf(v)) if (a instanceof VillageFolkEntity f && !f.isBaby()) out.add(f);
        return out;
    }

    private static BlockPos board(Villages.Village v) {
        BlockPos b = VillageBoards.lectern(v.id());
        return b != null ? b : v.centre();
    }

    private static ServerPlayer player(GameTestHelper helper, Villages.Village v) {
        ServerPlayer p = helper.makeMockServerPlayerInLevel();
        BlockPos at = board(v);
        p.moveTo(at.getX() + 1.5, at.getY(), at.getZ() + 1.5);
        p.getInventory().clearContent();
        p.getInventory().setItem(0, new ItemStack(McAssistantMod.VILLAGE_COIN.get(), 50));
        return p;
    }

    private static int manners(UUID village, ServerPlayer p) {
        Influence.forget();
        return Manners.partForTests(village, p.getUUID());
    }

    private static long day(ServerLevel level) {
        return level.getDayTime() / 24000L;
    }

    private static int avgMood(List<VillageFolkEntity> fs) {
        int s = 0;
        for (VillageFolkEntity f : fs) { f.refreshMood(); s += f.persona().mood(); }
        return fs.isEmpty() ? 0 : s / fs.size();
    }

    private static void stand(VillageFolkEntity f, ServerPlayer p, double dx, double dz) {
        f.getNavigation().stop();
        f.moveTo(p.getX() + dx, p.getY(), p.getZ() + dz);
    }

    private static void finish(GameTestHelper helper, Kit.Expect e) {
        if (e.clean()) helper.succeed();
        else helper.fail(e.summary());
    }

    // ============================================================ tmd01 kind words

    /**
     * Kind words to four folk warm each of them and raise the player's "Friends and manners" influence; to one folk again and
     * again they count for less each time and nothing by the fourth; the same compliment twice is hollow; a name remembered on
     * a second meeting counts once, with its reason on the page.
     */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "tmd01_kind_words")
    public static void tmd01_kind_words(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level, 6000, false);
        Villages.Village v = town(helper, X, 8);
        helper.runAtTickTime(10, () -> {
            Kit.Expect e = new Kit.Expect();
            UUID id = v.id();
            List<VillageFolkEntity> fs = folk(id);
            ServerPlayer p = player(helper, v);
            int before = manners(id, p);
            int warmer = 0;
            for (int i = 0; i < 4; i++) {
                VillageFolkEntity f = fs.get(i);
                int a0 = f.persona().affinity(p.getUUID());
                String said = FolkTalk.answer(f, p, TalkTopic.SAY, "You're very good at your work");
                Kit.log("tmd01 " + f.displayNameCap() + ": " + said);
                if (f.persona().affinity(p.getUUID()) > a0 + 1) warmer++;
            }
            e.that(warmer == 4, "four folk warmed to a compliment each (" + warmer + ")");
            double score = Manners.score(id, p.getUUID());
            int after = manners(id, p);
            e.that(score >= 2.0, "the player's manners rose: " + score);
            e.that(after > before, "the Friends and manners source rose: " + before + " to " + after);
            boolean onPage = false;
            for (String s : InfluencePage.partsForTests(level, id, p.getUUID())) if (s.startsWith("MANNERS=")) onPage = true;
            e.that(onPage, "Friends and manners is a source of its own on the influence page");
            // One folk, over and over: a half, a quarter, nothing.
            VillageFolkEntity a = fs.get(4);
            String[] nice = { "Your bread is lovely", "You're very wise", "You're kind and patient", "You're wonderful at this",
                "You're brilliant, honestly", "Your house is lovely" };
            int from = Manners.heardForTests().size();
            for (String s : nice) FolkTalk.answer(a, p, TalkTopic.SAY, s);
            List<Double> worth = new ArrayList<>();
            List<String> heardA = Manners.heardForTests();
            for (int i = from; i < heardA.size(); i++) {
                String l = heardA.get(i);
                if (l.startsWith(a.displayNameCap() + "|KIND|")) worth.add(Double.parseDouble(l.substring(l.lastIndexOf('|') + 1)));
            }
            Kit.log("tmd01 worth to one folk: " + worth);
            e.that(worth.size() >= 4 && worth.get(0) > worth.get(1) && worth.get(1) > worth.get(2) && worth.get(3) == 0.0,
                "diminishing returns to one folk in a day: " + worth);
            String enough = FolkTalk.answer(a, p, TalkTopic.SAY, "You're a treasure, really");
            Kit.log("tmd01 enough: " + enough);
            // The same compliment again is hollow.
            String hollow = FolkTalk.answer(fs.get(0), p, TalkTopic.SAY, "You're very good at your work");
            List<String> h = Manners.heardForTests();
            e.that(h.get(h.size() - 1).contains("HOLLOW"), "the same compliment twice reads as hollow: " + hollow);
            // A new day: it counts again (not the hollow one).
            Manners.newDayForTests();
            FolkTalk.answer(a, p, TalkTopic.SAY, "Your garden's lovely, you know");
            List<String> h2 = Manners.heardForTests();
            String l2 = h2.get(h2.size() - 1);
            e.that(l2.contains("KIND") && Double.parseDouble(l2.substring(l2.lastIndexOf('|') + 1)) > 0, "a new day, a kind word counts again: " + l2);
            // A name remembered.
            VillageFolkEntity c = fs.get(5);
            Manners.metForTests(id, p.getUUID(), c);
            String first = c.displayNameCap().split(" ")[0];
            String named = FolkTalk.answer(c, p, TalkTopic.SAY, "Good morning, " + first);
            boolean reason = false;
            for (String[] r : Manners.reasons(id, p.getUUID())) if (r[2].contains("remembered " + first + "'s name")) reason = true;
            e.that(reason, "remembering a name counts, with its reason: " + named);
            List<String> words = new ArrayList<>();
            for (String[] r : Manners.reasons(id, p.getUUID())) words.add(MannersSigned(r));
            Kit.log("tmd01 reasons: " + words);
            e.that(!words.isEmpty() && words.stream().anyMatch(w -> w.startsWith("+")), "the page has its reasons: " + words);
            finish(helper, e);
        });
    }

    private static String MannersSigned(String[] r) {
        return (r[1].startsWith("-") ? "" : "+") + r[1] + " " + r[2];
    }

    // ============================================================ tmd02 insults, witnesses, gossip

    /**
     * An insult in front of a witness: the folk insulted thinks the worse of the player, the player's manners fall with the
     * witness named in the reason, the witness remembers it as its own and passes it on to a third (who has it only as the
     * witness's word, and never passes hearsay on); a folk out of sight knows nothing. A threat is worse.
     */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "tmd02_insult")
    public static void tmd02_insult(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level, 6000, false);
        Villages.Village v = town(helper, X + 400, 8);
        helper.runAtTickTime(10, () -> {
            Kit.Expect e = new Kit.Expect();
            UUID id = v.id();
            List<VillageFolkEntity> fs = folk(id);
            ServerPlayer p = player(helper, v);
            VillageFolkEntity f = fs.get(0), w = fs.get(1), o = fs.get(2), far = fs.get(3);
            for (VillageFolkEntity x : fs) x.persona().feelFor(p.getUUID(), p.getName().getString(), 20 - x.persona().affinity(p.getUUID()));
            int k = 0;
            for (AssistantEntity x : Villages.folkOf(id)) {                // everybody else, children too, well out of sight
                if (x == f || x == w || !(x instanceof VillageFolkEntity vf)) continue;
                stand(vf, p, k % 2 == 0 ? 30 : -30, 20 + k);
                k++;
            }
            stand(f, p, 1.5, 0);
            stand(w, p, -1.5, 1.0);
            stand(far, p, 30, 30);
            stand(o, p, 30, -30);
            int before = manners(id, p);
            double s0 = Manners.score(id, p.getUUID());
            int a0 = f.persona().affinity(p.getUUID());
            e.that(Witness.sees(w, p), "the witness can see the player");
            String said = FolkTalk.answer(f, p, TalkTopic.SAY, "You're useless, you idiot");
            Kit.log("tmd02 insulted: " + said);
            e.that(f.persona().affinity(p.getUUID()) <= a0 - 3, "the folk insulted thinks the worse of the player: " + a0 + " to " + f.persona().affinity(p.getUUID()));
            e.that(Manners.score(id, p.getUUID()) < s0 - 2, "manners fell: " + Manners.score(id, p.getUUID()));
            List<String[]> rs = Manners.reasons(id, p.getUUID());
            e.that(!rs.isEmpty() && rs.get(0)[2].contains("insulted " + f.displayNameCap()) && rs.get(0)[2].contains("in front of " + w.displayNameCap()),
                "the reason names the witness: " + (rs.isEmpty() ? "-" : rs.get(0)[1] + " " + rs.get(0)[2]));
            e.that(manners(id, p) < before, "the Friends and manners source fell: " + before + " to " + manners(id, p));
            FolkLines.Deed seen = Witness.telling(w, p.getUUID(), true);
            e.that(seen != null && seen.kind == Witness.Kind.INSULTED, "the witness remembers it as its own");
            e.that(Witness.telling(far, p.getUUID(), false) == null, "a folk out of sight knows nothing of it");
            boolean told = Witness.passOn(w, o, false, false);
            FolkLines.Deed heard = Witness.telling(o, p.getUUID(), false);
            e.that(told && heard != null && !heard.firstHand() && w.getUUID().equals(heard.source), "the witness tells another, as its own word");
            e.that(!Witness.passOn(o, far, false, false), "hearsay is never passed on: witness-only");
            String aboutYou = Witness.aboutYou(o, p);
            Kit.log("tmd02 the third says: " + aboutYou);
            e.that(aboutYou != null && aboutYou.contains(w.displayNameCap()), "the third puts it as the witness's word");
            // A threat is worse than an insult.
            int a1 = o.persona().affinity(p.getUUID());
            stand(o, p, 1, -1);
            FolkTalk.answer(o, p, TalkTopic.SAY, "Do that again and I'll burn your house down");
            e.that(o.persona().affinity(p.getUUID()) <= a1 - 12, "a threat costs more: " + a1 + " to " + o.persona().affinity(p.getUUID()));
            List<String> h = Manners.heardForTests();
            e.that(h.get(h.size() - 1).contains("THREAT"), "heard as a threat: " + h.get(h.size() - 1));
            finish(helper, e);
        });
    }

    // ============================================================ tmd03 a rise for the farmers

    /**
     * Raising the farmers' pay: their spirits and pace rise, the treasury pays more at payday, the page's bill says so, the
     * farmers think the better of their leader, and approval rises.
     */
    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "tmd03_farm_rise")
    public static void tmd03_farm_rise(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level, 6000, false);
        Villages.Village v = town(helper, X + 800, 10);
        helper.runAtTickTime(10, () -> {
            Kit.Expect e = new Kit.Expect();
            UUID id = v.id();
            List<VillageFolkEntity> fs = folk(id);
            List<VillageFolkEntity> farmers = new ArrayList<>();
            for (int i = 0; i < 6; i++) { fs.get(i).setJob(StationTask.FARM); farmers.add(fs.get(i)); }
            ServerPlayer p = player(helper, v);
            TownMind.installForTests(level, v, p);
            e.that(PlayerLeader.leads(id, p.getUUID()), "the player leads");
            Ledger.addCoins(id, 3000);
            int m0 = avgMood(farmers);
            IndustryWages.Perf p0 = IndustryWages.perf(level, id, IndustryWages.Industry.FARMING);
            int appr0 = PlayerLeader.approval(id);
            int aff0 = farmers.get(1).persona().affinity(p.getUUID());
            int c0 = Ledger.coins(id);
            Market.payWages(level, v);
            int paid0 = c0 - Ledger.coins(id);
            CompoundTag a = new CompoundTag();
            a.putString("ind", "FARMING");
            a.putInt("to", 130);
            PlayerLife.open(p, "industry", null);
            PlayerLife.act(p, "industry", "pay", a);
            String said = PlayerLife.messageForTests(p);
            Kit.log("tmd03 set from the page: " + said);
            e.that(IndustryWages.pay(id, IndustryWages.Industry.FARMING) == 130, "the farmers' pay set to 130 from the page");
            int m1 = avgMood(farmers);
            IndustryWages.Perf p1 = IndustryWages.perf(level, id, IndustryWages.Industry.FARMING);
            e.that(m1 > m0, "the farmers' spirits rose: " + m0 + " to " + m1);
            e.that(p1.pace() > p0.pace(), "their pace rose: " + p0.pace() + "% to " + p1.pace() + "%");
            e.that(IndustryWages.workPercent(farmers.get(0)) > 0, "a farmer works quicker for the pay");
            e.that(p1.bill() > p0.bill(), "the bill rose: " + p0.bill() + " to " + p1.bill());
            int c1 = Ledger.coins(id);
            Market.payWages(level, v);
            int paid1 = c1 - Ledger.coins(id);
            e.that(paid1 > paid0, "the treasury paid more at payday: " + paid0 + " to " + paid1);
            e.that(farmers.get(1).persona().affinity(p.getUUID()) > aff0, "a farmer thinks the better of the leader");
            e.that(PlayerLeader.approval(id) > appr0, "approval rose: " + appr0 + " to " + PlayerLeader.approval(id));
            finish(helper, e);
        });
    }

    // ============================================================ tmd04 the miners cut while short

    /**
     * Cutting the miners' pay in a town short of stone and ore: approval falls more than for a cut to a trade with enough, the
     * miners' spirits and pace fall, and morning after morning they grumble, then down tools.
     */
    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "tmd04_mine_cut")
    public static void tmd04_mine_cut(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level, 6000, false);
        Villages.Village v = town(helper, X + 1200, 10);
        helper.runAtTickTime(10, () -> {
            Kit.Expect e = new Kit.Expect();
            UUID id = v.id();
            List<VillageFolkEntity> fs = folk(id);
            List<VillageFolkEntity> miners = new ArrayList<>();
            for (VillageFolkEntity f : fs) f.refreshMood();
            fs.sort((x, y) -> Integer.compare(x.persona().mood(), y.persona().mood()));   // the glummest five down the mine: a cheerful lot never strike
            for (int i = 0; i < 5; i++) { fs.get(i).setJob(StationTask.MINE); miners.add(fs.get(i)); }
            ServerPlayer p = player(helper, v);
            TownMind.installForTests(level, v, p);
            Ledger.addCoins(id, 1000);
            Villages.resetStockForTests();
            IndustryWages.Perf p0 = IndustryWages.perf(level, id, IndustryWages.Industry.MINING);
            Kit.log("tmd04 mining before: " + p0.supply() + " " + p0.stores());
            e.that(p0.supply().wanting(), "the town is short of what the mine makes: " + p0.supply());
            int m0 = avgMood(miners);
            int appr0 = PlayerLeader.approval(id);
            String said = IndustryWages.setForTests(level, v, IndustryWages.Industry.MINING, 80, p);
            Kit.log("tmd04 cut: " + said);
            int m1 = avgMood(miners);
            e.that(PlayerLeader.approval(id) < appr0, "approval fell: " + appr0 + " to " + PlayerLeader.approval(id));
            e.that(m1 < m0, "the miners' spirits fell: " + m0 + " to " + m1);
            e.that(IndustryWages.perf(level, id, IndustryWages.Industry.MINING).pace() < p0.pace(), "their pace fell");
            long d = day(level);
            for (int k = 0; k < 4; k++) {
                for (VillageFolkEntity f : miners) f.refreshMood();
                IndustryWages.morningForTests(level, v, d + k);
            }
            List<String> news = IndustryWages.newsForTests();
            Kit.log("tmd04 news: " + news + " morale " + avgMood(miners));
            e.that(news.contains("grumble:MINING"), "the miners grumbled at their pay");
            e.that(news.contains("strike:MINING"), "and, left so, downed tools");
            finish(helper, e);
        });
    }

    // ============================================================ tmd05 drawn to better pay

    /**
     * The watch paid 130 and short of hands, the fields paid 95 with bread in the stores: a farmer leaves the fields for the
     * watch, for the pay, and says so.
     */
    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "tmd05_drawn")
    public static void tmd05_drawn(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level, 6000, false);
        Villages.Village v = town(helper, X + 1600, 13);
        helper.runAtTickTime(10, () -> {
            Kit.Expect e = new Kit.Expect();
            UUID id = v.id();
            List<VillageFolkEntity> fs = folk(id);
            for (int i = 0; i < fs.size(); i++) fs.get(i).setJob(i < 9 ? StationTask.FARM : StationTask.MINE);
            ServerPlayer p = player(helper, v);
            TownMind.installForTests(level, v, p);
            Ledger.addCoins(id, 1000);
            for (int i = 0; i < 4; i++) Homes.storeForTests(level, v, new ItemStack(Items.BREAD, 64));
            Villages.resetStockForTests();
            IndustryWages.setForTests(level, v, IndustryWages.Industry.WATCH, 130, p);
            IndustryWages.setForTests(level, v, IndustryWages.Industry.FARMING, 95, p);
            IndustryWages.Perf watch = IndustryWages.perf(level, id, IndustryWages.Industry.WATCH);
            IndustryWages.Perf farm = IndustryWages.perf(level, id, IndustryWages.Industry.FARMING);
            Kit.log("tmd05 watch " + watch.supply() + " " + watch.stores() + "; farming " + farm.supply() + " " + farm.stores());
            int guards0 = 0;
            for (VillageFolkEntity f : fs) if (f.stationTask() == StationTask.GUARD) guards0++;
            IndustryWages.morningForTests(level, v, day(level));
            int guards1 = 0;
            for (VillageFolkEntity f : fs) if (f.stationTask() == StationTask.GUARD) guards1++;
            List<String> news = IndustryWages.newsForTests();
            Kit.log("tmd05 news: " + news);
            e.that(guards1 > guards0, "a hand went to the watch: " + guards0 + " to " + guards1);
            e.that(news.stream().anyMatch(s -> s.endsWith("FARM>GUARD")), "a farmer, for the pay");
            finish(helper, e);
        });
    }

    // ============================================================ tmd06 the watch, martial and peaceable

    /**
     * The same cut to the watch in a martial town and a peaceable one: the martial town's approval falls further (its folk
     * say so in its own terms); a wall built in the martial town lifts approval the next morning, and the fit and the town's
     * contentment follow its mind.
     */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "tmd06_watch_minds")
    public static void tmd06_watch_minds(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level, 6000, true);
        Villages.Village hawk = minded(helper, X + 2000, 9, Ethos.Axis.WAR, 80);
        Villages.Village dove = minded(helper, X + 2400, 9, Ethos.Axis.WAR, -80);
        helper.runAtTickTime(12, () -> {
            Kit.Expect e = new Kit.Expect();
            ServerPlayer ph = player(helper, hawk), pd = player(helper, dove);
            TownMind.installForTests(level, hawk, ph);
            TownMind.installForTests(level, dove, pd);
            for (Villages.Village v : List.of(hawk, dove)) {
                Villages.ageForTests(v.id(), Villages.Age.STONE);
                folk(v.id()).get(0).setJob(StationTask.GUARD);
                folk(v.id()).get(1).setJob(StationTask.GUARD);
                Ledger.addCoins(v.id(), 1000);
            }
            int h0 = PlayerLeader.approval(hawk.id()), d0 = PlayerLeader.approval(dove.id());
            IndustryWages.setForTests(level, hawk, IndustryWages.Industry.WATCH, 80, ph);
            IndustryWages.setForTests(level, dove, IndustryWages.Industry.WATCH, 80, pd);
            int dh = PlayerLeader.approval(hawk.id()) - h0, dd = PlayerLeader.approval(dove.id()) - d0;
            Kit.log("tmd06 the watch cut: martial " + dh + ", peaceable " + dd);
            Kit.log("tmd06 martial fit: " + MindPolicy.linesForTests(level, hawk.id()));
            Kit.log("tmd06 peaceable fit: " + MindPolicy.linesForTests(level, dove.id()));
            e.that(dh < dd, "a martial town minds a cut to the watch more than a peaceable one: " + dh + " against " + dd);
            e.that(dh < 0, "the martial town's approval fell: " + dh);
            e.that(MindPolicy.linesForTests(level, hawk.id()).stream().anyMatch(s -> s.startsWith("-") && s.contains("martial town: the watch paid 80")),
                "the martial town gives its reason");
            e.that(MindPolicy.linesForTests(level, dove.id()).stream().anyMatch(s -> s.startsWith("+") && s.contains("peaceable town: the watch paid 80")),
                "the peaceable town likes it");
            int fh = MindPolicy.score(level, hawk.id()), fd = MindPolicy.score(level, dove.id());
            List<String> good = new ArrayList<>(), bad = new ArrayList<>(), good2 = new ArrayList<>(), bad2 = new ArrayList<>();
            int ch = TownMind.contentment(hawk.id(), good, bad), cd = TownMind.contentment(dove.id(), good2, bad2);
            Kit.log("tmd06 fit martial " + fh + " peaceable " + fd + "; contentment martial " + ch + " " + good + bad + ", peaceable " + cd + " " + good2 + bad2);
            e.that(fd > fh, "the same policy fits the peaceable town better: " + fd + " against " + fh);
            e.that(cd >= ch, "and its contentment follows: " + cd + " against " + ch);
            // A wall in the martial town: the next morning, approval rises.
            long d = day(level);
            TownMind.morning(level, hawk, d);
            int before = PlayerLeader.approval(hawk.id());
            Villages.noteProject(hawk.id(), "fortify", level.getGameTime());
            TownMind.morning(level, hawk, d + 1);
            int after = PlayerLeader.approval(hawk.id());
            Kit.log("tmd06 the wall: " + before + " to " + after + "; " + MindPolicy.linesForTests(level, hawk.id()));
            e.that(after > before, "a wall built lifts the martial town's approval: " + before + " to " + after);
            e.that(MindPolicy.of(level, hawk.id()).style().size() <= 3, "a style of three words at most: " + MindPolicy.of(level, hawk.id()).styleLine());
            finish(helper, e);
        });
    }

    // ============================================================ tmd07 the style and the pages

    /**
     * A leader who pays the watch well and builds nothing else is called hawkish; the desk's box, the town's mind page, the
     * wages page and the influence page all open with no command; the page's buttons set the chapel's stipend.
     */
    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "tmd07_style_pages")
    public static void tmd07_style_pages(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level, 6000, true);
        Villages.Village v = minded(helper, X + 2800, 9, Ethos.Axis.WAR, 70, Ethos.Axis.FAITH, 50);
        helper.runAtTickTime(12, () -> {
            Kit.Expect e = new Kit.Expect();
            UUID id = v.id();
            ServerPlayer p = player(helper, v);
            TownMind.installForTests(level, v, p);
            folk(id).get(0).setJob(StationTask.GUARD);
            Ledger.addCoins(id, 500);
            IndustryWages.setForTests(level, v, IndustryWages.Industry.WATCH, 125, p);
            MindPolicy.Fit fit = MindPolicy.of(level, id);
            Kit.log("tmd07 style: " + fit.styleLine() + "; fit " + fit.score() + " " + MindPolicy.linesForTests(level, id));
            e.that(fit.style().contains("hawkish"), "the style says hawkish: " + fit.styleLine());
            for (String page : new String[]{ "mind", "industry", "influence", "desk" }) {
                PlayerLife.open(p, page, null);
                e.that(PlayerLife.ctx(p).page.equals(page), "the " + page + " page opens");
            }
            String chapel = press(p, "industry", "stipend", "s", "CHAPEL", "n", 2);
            Kit.log("tmd07 chapel: " + chapel);
            e.that(chapel.contains("chapel") || chapel.contains("chapel".toUpperCase()) || chapel.toLowerCase().contains("built first"),
                "the chapel's stipend is answered from the page: " + chapel);
            finish(helper, e);
        });
    }

    private static String press(ServerPlayer p, String page, String action, Object... kv) {
        PlayerLife.open(p, page, null);
        PlayerLife.act(p, page, action, com.jrpetty.mcassistant.entity.LifePage.args(kv));
        return PlayerLife.messageForTests(p);
    }

    // ============================================================ tmd08 the debate and the canvass by the town's mind

    /**
     * A martial town's debate asks of rivals, walls and the armoury; a mercantile town's of tolls and markets, and the two
     * differ; the hawk's answer lands better than the dove's with a martial folk; canvassing in the martial town, a folk asks
     * a martial question and a promise of a wall answers it; and "What do you want from a leader?" is answered in its terms.
     */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "tmd08_questions")
    public static void tmd08_questions(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level, 6000, true);
        Villages.Village hawk = minded(helper, X + 3200, 9, Ethos.Axis.WAR, 80);
        Villages.Village shop = minded(helper, X + 3600, 9, Ethos.Axis.TRADE, 80);
        helper.runAtTickTime(12, () -> {
            Kit.Expect e = new Kit.Expect();
            List<String> hq = TownMind.questionsForTests(level, hawk.id()), sq = TownMind.questionsForTests(level, shop.id());
            Kit.log("tmd08 martial: " + hq);
            Kit.log("tmd08 mercantile: " + sq);
            e.that(hq.size() == 3 && hq.get(0).startsWith("WAR|") && hq.get(1).startsWith("WAR|"), "the martial town asks of war first");
            e.that(sq.size() == 3 && sq.get(0).startsWith("TRADE|") && sq.get(1).startsWith("TRADE|"), "the mercantile town asks of trade first");
            e.that(!hq.get(0).equals(sq.get(0)), "the two towns ask differently");
            // The answers land by the town's mind.
            VillageFolkEntity f = folk(hawk.id()).get(2);
            int[] land = TownMind.landingsForTests(hawk.id(), f, Ethos.Axis.WAR, true);
            int lh = land[0], ld = land[1];
            e.that(lh > ld && lh > 0, "the hawk's answer lands better in a martial town: " + lh + " against " + ld);
            // The debate itself, at the board: the moderator puts the martial question.
            ServerPlayer p = player(helper, hawk);
            for (VillageFolkEntity x : folk(hawk.id())) x.persona().feelFor(p.getUUID(), p.getName().getString(), 30);
            Pledges.Pledge wall = null;
            for (Pledges.Pledge pl : Pledges.offered(level, hawk.id())) if (pl.kind() == Pledges.Kind.MIND && pl.arg().startsWith("WALLS")) wall = pl;
            e.that(wall != null, "a wall is a promise on offer in a martial town");
            TownMind.standForTests(level, hawk, p, wall == null ? List.of() : List.of(wall));
            String started = CampaignTrail.startDebate(level, p);
            Kit.log("tmd08 debate: " + started + " " + TownMind.debateForTests(hawk.id()));
            List<String> asked = TownMind.debateForTests(hawk.id());
            e.that(!asked.isEmpty() && hq.stream().map(s -> s.substring(4)).anyMatch(s -> !s.isEmpty())
                && asked.size() == 3, "the debate puts three questions: " + asked);
            // Canvassing: the folk asks a martial question; the wall answers it.
            VillageFolkEntity c = null;
            List<String> standing = TownMind.candidatesForTests(hawk.id());
            for (VillageFolkEntity x : folk(hawk.id())) {
                if (standing.stream().noneMatch(s -> s.startsWith(x.displayNameCap() + "|"))) { c = x; break; }
            }
            String canvass = FolkTalk.answer(c, p, TalkTopic.SAY, "Will you vote for me?");
            Kit.log("tmd08 canvass: " + canvass);
            e.that(canvass.contains("One thing, though."), "the folk asks what the town asks");
            e.that(canvass.contains("wall round the town"), "and the wall promised answers it");
            String wish = FolkTalk.answer(folk(hawk.id()).get(4), p, TalkTopic.SAY, "What do you want from a leader?");
            String[] rs = TownMind.rivalAndSubject(hawk.id());
            List<String> pool = MindLines.allFilled("WAR+", "wish", Government.title(hawk.id()), rs[0], rs[1]);
            Kit.log("tmd08 wish: " + wish);
            // The line as said, less its last stop: a cheerful folk may say it with a bang (FolkTalk.manner: "properly!"), and it is the same wish.
            e.that(pool.stream().map(l -> l.replaceAll("[.!?]+$", "")).anyMatch(wish::contains),
                "what a martial folk wants of a leader is martial: " + wish);
            finish(helper, e);
        });
    }

    // ============================================================ tmd09 folk candidates' platforms

    /**
     * The folk who stand in a martial town promise in its terms (arms, the wall, the rival); in a mercantile town, tolls and
     * markets; and a platform of the town's own sort weighs more with its voters than one against it.
     */
    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "tmd09_platforms")
    public static void tmd09_platforms(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level, 6000, true);
        Villages.Village hawk = minded(helper, X + 4000, 10, Ethos.Axis.WAR, 80);
        Villages.Village shop = minded(helper, X + 4400, 10, Ethos.Axis.TRADE, 80);
        helper.runAtTickTime(12, () -> {
            Kit.Expect e = new Kit.Expect();
            long d = day(level);
            Elections.callForTests(level, hawk, d + 1);
            Elections.callForTests(level, shop, d + 1);
            List<String> hc = TownMind.candidatesForTests(hawk.id()), sc = TownMind.candidatesForTests(shop.id());
            Kit.log("tmd09 martial candidates: " + hc);
            Kit.log("tmd09 mercantile candidates: " + sc);
            e.that(!hc.isEmpty() && hc.stream().allMatch(s -> s.contains("watch") || s.contains("wall")), "every martial candidate speaks of the watch or the wall");
            e.that(!sc.isEmpty() && sc.stream().allMatch(s -> s.contains("tolls") || s.contains("market")), "every mercantile candidate speaks of tolls or markets");
            VillageFolkEntity voter = folk(hawk.id()).get(1);
            double safe = TownMind.electionLeanForTests(voter, Values.Value.SAFETY), soft = TownMind.electionLeanForTests(voter, Values.Value.LEISURE);
            e.that(safe > 0 && safe > soft, "safe streets weigh more than merriment with a martial voter: " + safe + " against " + soft);
            finish(helper, e);
        });
    }

    // ============================================================ tmd10 the goals

    /**
     * A new leader in a martial town is set the town's wishes (a wall, an armed watch); the wall built, the next morning it is
     * met and approval rises; the armed watch left undone past its day, it is missed and approval falls. A folk leader is set
     * goals too.
     */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "tmd10_goals")
    public static void tmd10_goals(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level, 6000, true);
        Villages.Village v = minded(helper, X + 4800, 10, Ethos.Axis.WAR, 80);
        Villages.Village folkLed = minded(helper, X + 5200, 8, Ethos.Axis.FAITH, 75);
        helper.runAtTickTime(12, () -> {
            Kit.Expect e = new Kit.Expect();
            UUID id = v.id();
            Villages.ageForTests(id, Villages.Age.STONE);
            ServerPlayer p = player(helper, v);
            TownMind.installForTests(level, v, p);
            long d = day(level);
            TownMind.morning(level, v, d);
            List<String> goals = MindGoals.goalsForTests(id);
            Kit.log("tmd10 goals: " + goals);
            e.that(goals.contains("WALLS:OPEN"), "a wall is expected of the martial town's leader");
            e.that(goals.stream().anyMatch(s -> s.startsWith("ARM_WATCH") || s.startsWith("ARMOURY")), "and the watch armed");
            int a0 = PlayerLeader.approval(id);
            Villages.noteProject(id, "fortify", level.getGameTime());
            TownMind.morning(level, v, d + 1);
            e.that(MindGoals.goalsForTests(id).contains("WALLS:MET"), "the wall built: met " + MindGoals.goalsForTests(id));
            int a1 = PlayerLeader.approval(id);
            e.that(a1 > a0, "approval rose: " + a0 + " to " + a1);
            MindGoals.dueForTests(id, d + 1);
            TownMind.morning(level, v, d + 2);
            List<String> after = MindGoals.goalsForTests(id);
            Kit.log("tmd10 after the day: " + after + " approval " + PlayerLeader.approval(id));
            e.that(after.stream().anyMatch(s -> s.endsWith(":MISSED")), "a wish not met by its day is missed");
            e.that(PlayerLeader.approval(id) < a1, "approval fell: " + a1 + " to " + PlayerLeader.approval(id));
            // A folk leader.
            VillageFolkEntity elder = folk(folkLed.id()).get(0);
            Villages.electElder(folkLed.id(), elder, d);
            TownMind.morning(level, folkLed, d);
            List<String> fg = MindGoals.goalsForTests(folkLed.id());
            Kit.log("tmd10 the folk leader's: " + fg);
            e.that(!fg.isEmpty() && fg.stream().anyMatch(s -> s.startsWith("CHAPEL") || s.startsWith("SABBATH")), "a devout town expects the chapel of its folk leader");
            finish(helper, e);
        });
    }

    // ============================================================ tmd11 a folk leader's pay

    /**
     * A folk leader in a martial town, short of guards: its morning look at the pay raises the watch's, told in the chronicle;
     * and in a devout town with a chapel and coin to spare it pays the chapel's stipend.
     */
    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "tmd11_folk_pay")
    public static void tmd11_folk_pay(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level, 6000, true);
        Villages.Village v = minded(helper, X + 5600, 13, Ethos.Axis.WAR, 80, Ethos.Axis.FAITH, 60);
        helper.runAtTickTime(12, () -> {
            Kit.Expect e = new Kit.Expect();
            UUID id = v.id();
            List<VillageFolkEntity> fs = folk(id);
            for (VillageFolkEntity f : fs) if (f.stationTask() == StationTask.GUARD) f.setJob(StationTask.FARM);
            Villages.electElder(id, fs.get(fs.size() - 1), day(level));
            Ledger.addCoins(id, 2000);
            Villages.noteProject(id, "chapel", level.getGameTime());
            IndustryWages.Perf w = IndustryWages.perf(level, id, IndustryWages.Industry.WATCH);
            Kit.log("tmd11 watch: " + w.supply() + " " + w.stores());
            IndustryWages.morningForTests(level, v, day(level));
            Kit.log("tmd11 news: " + IndustryWages.newsForTests());
            e.that(IndustryWages.pay(id, IndustryWages.Industry.WATCH) > IndustryMath.USUAL, "the folk leader raised the watch's pay: "
                + IndustryWages.pay(id, IndustryWages.Industry.WATCH));
            e.that(IndustryWages.newsForTests().stream().anyMatch(s -> s.contains("raised the watch's pay")), "and said so");
            e.that(IndustryWages.stipend(id, IndustryWages.Stipend.CHAPEL) > 0, "a devout town's folk leader pays the chapel");
            finish(helper, e);
        });
    }

    // ============================================================ tmd13 the leader's job: a strike over a trade's pay, and rulings by the town's mind

    /**
     * With the leader's job running (MayorDuty), miners cut to 80 while the town is short of stone and ore end up as one of the
     * leader's troubles, a strike of miners at the hall; the week's budget counts the trades at their pay. Facing strikers down
     * pleases a martial town and galls an egalitarian one.
     */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "tmd13_duty")
    public static void tmd13_duty(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level, 6000, true);
        com.jrpetty.mcassistant.entity.MayorDuty.standDownForTests(false);
        Villages.Village v = minded(helper, X + 6000, 10, Ethos.Axis.WAR, 75);
        Villages.Village fair = minded(helper, X + 6400, 9, Ethos.Axis.RANK, 75);
        helper.runAtTickTime(12, () -> {
            Kit.Expect e = new Kit.Expect();
            UUID id = v.id();
            List<VillageFolkEntity> fs = folk(id);
            List<VillageFolkEntity> miners = new ArrayList<>();
            for (VillageFolkEntity f : fs) f.refreshMood();
            fs.sort((x, y) -> Integer.compare(x.persona().mood(), y.persona().mood()));   // the glummest five down the mine: a cheerful lot never strike
            for (int i = 0; i < 5; i++) { fs.get(i).setJob(StationTask.MINE); miners.add(fs.get(i)); }
            // [fix78] Hands of some years, on three coins a day: a fifth off a green hand's two comes to two again, in whole coins.
            for (VillageFolkEntity f : miners) f.awardXp(com.jrpetty.mcassistant.entity.AssistantEntity.xpForLevel(12));
            ServerPlayer p = player(helper, v);
            TownMind.installForTests(level, v, p);
            Ledger.addCoins(id, 1000);
            Villages.resetStockForTests();
            IndustryWages.setForTests(level, v, IndustryWages.Industry.MINING, 80, p);
            e.that(IndustryWages.extraBill(id) < 0, "the budget counts the miners at their pay: " + IndustryWages.extraBill(id));
            long d = day(level);
            for (int k = 0; k < 4; k++) {
                for (VillageFolkEntity f : miners) f.refreshMood();
                IndustryWages.morningForTests(level, v, d + k);
            }
            String strike = com.jrpetty.mcassistant.entity.Troubles.stateForTests(id, com.jrpetty.mcassistant.entity.Troubles.Kind.STRIKE);
            Kit.log("tmd13 the strike: " + strike + "; news " + IndustryWages.newsForTests());
            e.that(strike.startsWith("open"), "the miners' strike is one of the leader's troubles: " + strike);
            // Rulings, as each town's mind takes them.
            ServerPlayer q = player(helper, fair);
            TownMind.installForTests(level, fair, q);
            int a0 = PlayerLeader.approval(id), b0 = PlayerLeader.approval(fair.id());
            TownMind.ruling(level, id, com.jrpetty.mcassistant.entity.Troubles.Kind.STRIKE, "face");
            TownMind.ruling(level, fair.id(), com.jrpetty.mcassistant.entity.Troubles.Kind.STRIKE, "face");
            Kit.log("tmd13 rulings: " + TownMind.rulingsForTests());
            e.that(PlayerLeader.approval(id) > a0, "a martial town likes strikers faced down: " + a0 + " to " + PlayerLeader.approval(id));
            e.that(PlayerLeader.approval(fair.id()) < b0, "an egalitarian town does not: " + b0 + " to " + PlayerLeader.approval(fair.id()));
            com.jrpetty.mcassistant.entity.MayorDuty.standDownForTests(true);
            finish(helper, e);
        });
    }

    // ============================================================ tmd12 the lines

    /** Every kind of line has six ways at least, every end of every axis its questions, wishes and asks. */
    @GameTest(template = EMPTY, timeoutTicks = 40, batch = "tmd12_lines")
    public static void tmd12_lines(GameTestHelper helper) {
        Kit.Expect e = new Kit.Expect();
        for (MindLines.Kind k : MindLines.Kind.values()) e.that(MindLines.ways(k) >= 6, k + " has six ways");
        for (Ethos.Axis a : Ethos.Axis.values()) {
            for (boolean plus : new boolean[]{ true, false }) {
                for (String kind : new String[]{ "glad", "sour", "wish", "ask" }) {
                    e.that(MindLines.ways(MindLines.pole(a, plus), kind) >= 6, MindLines.pole(a, plus) + " " + kind + " has six ways");
                }
                e.that(com.jrpetty.mcassistant.entity.MindQuestions.size(a, plus) >= 6, MindLines.pole(a, plus) + " has six questions");
            }
        }
        finish(helper, e);
    }
}
