package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.block.VillageFolkSpawnerBlock;
import com.jrpetty.mcassistant.entity.AssistantEntity;
import com.jrpetty.mcassistant.entity.CivicCues;
import com.jrpetty.mcassistant.entity.CivicPosts;
import com.jrpetty.mcassistant.entity.Crime;
import com.jrpetty.mcassistant.entity.Docket;
import com.jrpetty.mcassistant.entity.Duties;
import com.jrpetty.mcassistant.entity.DutyLines;
import com.jrpetty.mcassistant.entity.Elections;
import com.jrpetty.mcassistant.entity.Government;
import com.jrpetty.mcassistant.entity.Health;
import com.jrpetty.mcassistant.entity.Homes;
import com.jrpetty.mcassistant.entity.Identity;
import com.jrpetty.mcassistant.entity.Influence;
import com.jrpetty.mcassistant.entity.Market;
import com.jrpetty.mcassistant.entity.MayorDesk;
import com.jrpetty.mcassistant.entity.MayorDuty;
import com.jrpetty.mcassistant.entity.Mint;
import com.jrpetty.mcassistant.entity.Petitions;
import com.jrpetty.mcassistant.entity.PlayerCivic;
import com.jrpetty.mcassistant.entity.PlayerLeader;
import com.jrpetty.mcassistant.entity.PlayerLife;
import com.jrpetty.mcassistant.entity.Politics;
import com.jrpetty.mcassistant.entity.Standing;
import com.jrpetty.mcassistant.entity.Troubles;
import com.jrpetty.mcassistant.entity.VillageBoards;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.jrpetty.mcassistant.entity.Villages;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * [mayorduty] Being the one who leads is a job: the order of the day drawn from the town's real state and decided on the
 * desk (a petition paid for and built of the stores' makings, a dispute ruled, a ribbon cut), an item ignored lapsing with
 * its consequence, the standing duties (the council chaired or missed, surgery, the budget), each of the town's troubles
 * begun, worse, and put right by one of its routes, the steward deciding while the leader is away and the "while you were
 * away" box on its return, a town the folk lead settling its own trouble, neglect bringing a recall petition, a great leader
 * offered a monument of the stores' stone, and every form of government's leader with the same job under its own title.
 *
 * <p>Each on its own ground (x 9,500,000 on, z 95,000), a batch of its own, the job's morning and round called directly
 * (MayorDuty stood down otherwise, so nothing happens behind a test's back).
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class MayorDutyGameTests {

    private static final String EMPTY = "empty";
    private static final int X = 9500000, Z = 95000;

    // ------------------------------------------------------------------ helpers

    private static void start(ServerLevel level, long time) {
        Kit.reset(level);
        Politics.resetForTests();
        Elections.resetForTests();
        PlayerCivic.resetForTests();
        Influence.resetForTests();
        CivicCues.resetForTests();
        CivicCues.nowForTests = true;
        Standing.resetForTests();
        Identity.resetForTests();
        MayorDuty.resetForTests();
        Crime.hurryForTests(false);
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

    private static BlockPos board(Villages.Village v) {
        BlockPos b = VillageBoards.lectern(v.id());
        return b != null ? b : v.centre();
    }

    /** A player put in office, at the board, the treasury given something to work with. */
    private static ServerPlayer mayor(GameTestHelper helper, Villages.Village v, int coins) {
        ServerLevel level = helper.getLevel();
        ServerPlayer p = helper.makeMockServerPlayerInLevel();
        BlockPos at = board(v);
        p.moveTo(at.getX() + 1.5, at.getY(), at.getZ() + 1.5);
        p.getInventory().clearContent();
        MayorDuty.installForTests(level, v, p);
        helper.assertTrue(PlayerLeader.leads(v.id(), p.getUUID()), "in office in " + Villages.name(v.id()));
        if (coins > 0) Ledger.addCoins(v.id(), coins);
        for (VillageFolkEntity f : folk(v.id())) f.persona().met(p.getUUID());
        return p;
    }

    private static long day(ServerLevel level) {
        return level.getDayTime() / 24000L;
    }

    private static void at(ServerLevel level, long day, long t) {
        level.setDayTime(day * 24000L + t);
    }

    private static CompoundTag args(Object... kv) {
        return com.jrpetty.mcassistant.entity.LifePage.args(kv);
    }

    private static String press(ServerPlayer p, String action, CompoundTag a) {
        PlayerLife.open(p, "desk", null);
        PlayerLife.act(p, "desk", action, a);
        return PlayerLife.messageForTests(p);
    }

    private static void store(ServerLevel level, Villages.Village v, Item it, int n) {
        for (int left = n; left > 0; left -= it.getDefaultMaxStackSize()) Homes.storeForTests(level, v, new ItemStack(it, Math.min(left, it.getDefaultMaxStackSize())));
    }

    private static void hate(VillageFolkEntity a, VillageFolkEntity b) {
        a.life().feel(b.getUUID(), b.displayNameCap(), -50 - a.life().affinity(b.getUUID()));
        b.life().feel(a.getUUID(), a.displayNameCap(), -50 - b.life().affinity(a.getUUID()));
    }

    private static int opinion(VillageFolkEntity f, ServerPlayer p) {
        return f.persona().affinity(p.getUUID());
    }

    private static boolean recordHas(UUID village, String s) {
        for (String r : MayorDuty.recordForTests(village)) if (r.contains(s)) return true;
        return false;
    }

    private static void done(GameTestHelper helper, ServerPlayer... ps) {
        for (ServerPlayer p : ps) helper.getLevel().getServer().getPlayerList().remove(p);
        helper.succeed();
    }

    // ============================================================ md01 the docket from the town's real state; a ruling; the ribbon

    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "md01_docket")
    public static void md01_docket_from_real_state(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level, 2 * 24000L + 2000L);
        Villages.Village v = town(helper, X, 9);
        helper.runAtTickTime(10, () -> {
            UUID id = v.id();
            ServerPlayer p = mayor(helper, v, 60);
            List<VillageFolkEntity> folk = folk(id);
            hate(folk.get(1), folk.get(2));
            BlockPos spot = MayorDuty.lampSpotForTests(level, v);
            if (spot != null) MayorDuty.petitionForTests(level, v, folk.get(3), spot, "LIGHT");
            BlockPos built = v.centre().offset(30, 0, 22);
            MayorDuty.raisedForTests(id, "tavern", built);
            MayorDuty.morningForTests(level, v, day(level));
            List<String> docket = MayorDuty.docketForTests(id);
            Kit.log("md01 docket: " + docket);
            helper.assertTrue(docket.size() >= 2 && docket.size() <= 8, "two to eight things on the desk: " + docket);
            helper.assertTrue(MayorDuty.docketIdForTests(id, Docket.Kind.DISPUTE) > 0, "the two who can't abide each other are a dispute: " + docket);
            helper.assertTrue(MayorDuty.docketIdForTests(id, Docket.Kind.RIBBON) > 0, "the tavern finished is an opening: " + docket);
            if (spot != null) helper.assertTrue(MayorDuty.docketIdForTests(id, Docket.Kind.PETITION) > 0, "the petition is on the desk: " + docket);
            // The page shows it, with its choices.
            int dis = MayorDuty.docketIdForTests(id, Docket.Kind.DISPUTE);
            CompoundTag item = MayorDuty.docketTagForTests(id, dis);
            VillageFolkEntity pa = null, pb = null;
            for (VillageFolkEntity f : folk) {
                if (f.getUUID().toString().equals(item.getString("a"))) pa = f;
                if (f.getUUID().toString().equals(item.getString("b"))) pb = f;
            }
            helper.assertTrue(pa != null && pb != null, "the dispute's two parties: " + item);
            PlayerLife.open(p, "desk", null);
            String page = PlayerLife.pageForTests(p).toString();
            helper.assertTrue(page.contains("The order of the day") && page.contains("For " + pa.displayNameCap()), "the Today tab, with the ruling's buttons");
            // Ruling for the first party.
            int a0 = opinion(pa, p), b0 = opinion(pb, p);
            String ruled = press(p, "dk", args("id", dis, "o", "a"));
            Kit.log("md01 ruled: " + ruled + " | " + MayorDuty.saidForTests());
            helper.assertTrue(opinion(pa, p) > a0 && opinion(pb, p) < b0, "the winner warms, the loser cools: " + a0 + "->" + opinion(pa, p)
                + ", " + b0 + "->" + opinion(pb, p));
            helper.assertTrue(MayorDuty.docketIdForTests(id, Docket.Kind.DISPUTE) < 0, "decided, off the desk");
            // The ribbon: refused from afar, cut on the spot.
            int rib = MayorDuty.docketIdForTests(id, Docket.Kind.RIBBON);
            String far = press(p, "dk", args("id", rib, "o", "cut"));
            helper.assertTrue(far.startsWith("!"), "not cut from the board: " + far);
            p.moveTo(built.getX() + 0.5, built.getY(), built.getZ() + 2.5);
            int ap = PlayerLeader.approval(id);
            String cut = press(p, "dk", args("id", rib, "o", "cut"));
            Kit.log("md01 ribbon: " + cut + " approval " + ap + " -> " + PlayerLeader.approval(id));
            helper.assertTrue(cut.contains("ribbon") && PlayerLeader.approval(id) > ap, "the ribbon cut, approval up: " + cut);
            helper.assertTrue(recordHas(id, "ribbon"), "on the record: " + MayorDuty.recordForTests(id));
            done(helper, p);
        });
    }

    // ============================================================ md02 a petition approved: the treasury pays, the stores' makings build it

    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "md02_petition")
    public static void md02_petition_paid_and_built(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level, 2 * 24000L + 2000L);
        Villages.Village v = town(helper, X + 3000, 8);
        Villages.Village seller = town(helper, X + 3400, 6);
        helper.runAtTickTime(10, () -> {
            UUID id = v.id();
            ServerPlayer p = mayor(helper, v, 60);
            store(level, seller, Items.TORCH, 40);
            store(level, v, Items.OAK_FENCE, 2);
            BlockPos spot = MayorDuty.lampSpotForTests(level, v);
            helper.assertTrue(spot != null, "somewhere for a street light");
            MayorDuty.clearPetitionsForTests(id);                            // only the street light on the desk: a folk may have raised another already
            int n = MayorDuty.petitionForTests(level, v, folk(id).get(0), spot, "LIGHT");
            MayorDuty.morningForTests(level, v, day(level));
            int item = MayorDuty.docketIdForTests(id, Docket.Kind.PETITION);
            helper.assertTrue(item > 0, "the petition on the desk: " + MayorDuty.docketForTests(id));
            int coins = Ledger.coins(id), sellerCoins = Ledger.coins(seller.id()), purses = 0;
            for (VillageFolkEntity f : folk(id)) purses += f.purse();
            long conjured = Mint.conjured();
            String said = press(p, "dk", args("id", item, "o", "yes"));
            int purses2 = 0;
            for (VillageFolkEntity f : folk(id)) purses2 += f.purse();
            Kit.log("md02 approved: " + said + " treasury " + coins + " -> " + Ledger.coins(id) + ", seller " + sellerCoins + " -> " + Ledger.coins(seller.id())
                + ", purses " + purses + " -> " + purses2 + ", petition " + Petitions.stateForTests(id, n));
            helper.assertTrue(Ledger.coins(id) == coins - 6, "six coins out of the treasury: " + coins + " -> " + Ledger.coins(id));
            helper.assertTrue(purses2 - purses + Ledger.coins(seller.id()) - sellerCoins == 6, "every coin went somewhere real (the seller, a hand's pay)");
            helper.assertTrue(Petitions.stateForTests(id, n).startsWith("approved"), "on the town's works: " + Petitions.stateForTests(id, n));
            int built = Petitions.workForTests(level, v);
            Kit.log("md02 built " + built + ": " + level.getBlockState(spot) + " / " + level.getBlockState(spot.above()) + " " + Petitions.stateForTests(id, n));
            helper.assertTrue(level.getBlockState(spot).is(net.minecraft.tags.BlockTags.WOODEN_FENCES) && level.getBlockState(spot.above()).is(Blocks.TORCH), "the street light stands");
            helper.assertTrue(Petitions.stateForTests(id, n).startsWith("done"), "the petition done");
            helper.assertTrue(Mint.conjured() == conjured, "nothing from nothing");
            done(helper, p);
        });
    }

    /**
     * md22: [light470] A street light approved, and a stair laid since where it was to stand: it goes up close by instead. And one with no spot left about
     * it at all is let go, and the town told. (A hand was sent to one such every morning for a week.)
     */
    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "md22_light_moves")
    public static void md22_a_light_where_there_is_room(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level, 2 * 24000L + 2000L);
        Villages.Village v = town(helper, X + 63000, 8);
        helper.runAtTickTime(10, () -> {
            UUID id = v.id();
            store(level, v, Items.TORCH, 40);
            store(level, v, Items.OAK_FENCE, 8);
            MayorDuty.clearPetitionsForTests(id);
            BlockPos spot = MayorDuty.lampSpotForTests(level, v);
            helper.assertTrue(spot != null, "somewhere for a street light");
            int n = MayorDuty.petitionForTests(level, v, folk(id).get(0), spot, "LIGHT");
            Petitions.approveForTests(level, id, n);
            level.setBlockAndUpdate(spot.below(), Blocks.COBBLESTONE_STAIRS.defaultBlockState());
            int built = Petitions.workForTests(level, v);
            BlockPos at = Petitions.atForTests(id, n);
            Kit.log("md22 a stair under " + spot.toShortString() + ": built " + built + " at " + at.toShortString() + " " + level.getBlockState(at)
                + " / " + level.getBlockState(at.above()) + ", " + Petitions.stateForTests(id, n));
            helper.assertTrue(built == 1 && !at.equals(spot) && at.distSqr(spot) < 36 && level.getBlockState(at.above()).is(Blocks.TORCH)
                && level.getBlockState(spot).isAir(), "the light close by: " + built + " at " + at);
            // And one with every spot about it taken.
            BlockPos full = at.offset(0, 0, 20);
            full = Kit.surface(level, full.getX(), full.getZ());
            for (BlockPos q : BlockPos.betweenClosed(full.offset(-5, 0, -5), full.offset(5, 0, 5))) level.setBlock(q, Blocks.COBBLESTONE_STAIRS.defaultBlockState(), 2);
            int m = MayorDuty.petitionForTests(level, v, folk(id).get(1), full, "LIGHT");
            Petitions.approveForTests(level, id, m);
            int none = Petitions.workForTests(level, v);
            Kit.log("md22 nowhere to put it: " + none + ", " + Petitions.stateForTests(id, m) + "; the news " + Villages.news(id));
            helper.assertTrue(none == 0 && Petitions.stateForTests(id, m).startsWith("lapsed"), "let go: " + Petitions.stateForTests(id, m));
            helper.succeed();
        });
    }

    // ============================================================ md03 ignored: an item lapses with its consequence

    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "md03_lapse")
    public static void md03_ignored_item_lapses(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level, 2 * 24000L + 2000L);
        Villages.Village v = town(helper, X + 6000, 8);
        helper.runAtTickTime(10, () -> {
            UUID id = v.id();
            ServerPlayer p = mayor(helper, v, 40);
            List<VillageFolkEntity> folk = folk(id);
            hate(folk.get(1), folk.get(2));
            long d = day(level);
            MayorDuty.morningForTests(level, v, d);
            int item = MayorDuty.docketIdForTests(id, Docket.Kind.DISPUTE);
            helper.assertTrue(item > 0, "a dispute: " + MayorDuty.docketForTests(id));
            MayorDesk.approvalForTests(id, 60);
            int a0 = opinion(folk.get(1), p), b0 = opinion(folk.get(2), p), rel = folk.get(1).life().affinity(folk.get(2).getUUID());
            // The leader was about the whole time, and let it sit past its day.
            at(level, d + 2, 2000);
            Ledger.note(id, "civic.seen", Long.toString(d + 2));
            MayorDuty.morningForTests(level, v, d + 2);
            Kit.log("md03 lapsed: approval " + PlayerLeader.approval(id) + " neglect " + MayorDuty.neglectForTests(id) + " record " + MayorDuty.recordForTests(id)
                + " trend " + MayorDuty.trendForTests(id));
            helper.assertTrue(MayorDuty.docketIdForTests(id, Docket.Kind.DISPUTE) != item, "off the desk");
            helper.assertTrue(PlayerLeader.approval(id) < 60, "approval paid for it");
            helper.assertTrue(MayorDuty.neglectForTests(id) >= 1, "neglect counted");
            helper.assertTrue(opinion(folk.get(1), p) < a0 && opinion(folk.get(2), p) < b0, "both think less of the leader");
            helper.assertTrue(folk.get(1).life().affinity(folk.get(2).getUUID()) < rel, "and the quarrel goes on, worse");
            helper.assertTrue(recordHas(id, "left undecided"), "the record says so");
            boolean reason = false;
            for (String t : MayorDuty.trendForTests(id)) if (t.contains("ignored")) reason = true;
            helper.assertTrue(reason, "the trend gives the reason: " + MayorDuty.trendForTests(id));
            done(helper, p);
        });
    }

    // ============================================================ md04 the council: chaired in person, then missed

    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "md04_council")
    public static void md04_council_chaired_then_missed(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level, 3 * 24000L + 10000L);                                  // day 3: the council sits this afternoon
        Villages.Village v = town(helper, X + 9000, 8);
        helper.runAtTickTime(10, () -> {
            UUID id = v.id();
            ServerPlayer p = mayor(helper, v, 40);
            MayorDesk.approvalForTests(id, 55);
            // From afar: refused.
            BlockPos b = board(v);
            p.moveTo(b.getX() + 60, b.getY(), b.getZ() + 60);
            String far = press(p, "chair", new CompoundTag());
            helper.assertTrue(far.startsWith("!"), "not chaired from afar: " + far);
            p.moveTo(b.getX() + 1.5, b.getY(), b.getZ() + 1.5);
            String chaired = press(p, "chair", new CompoundTag());
            Kit.log("md04 chaired: " + chaired + " approval " + PlayerLeader.approval(id));
            helper.assertTrue(chaired.startsWith("You chaired"), "chaired: " + chaired);
            helper.assertTrue(Duties.DONE_FOR_TESTS.equals(MayorDuty.duty(level, id, Duties.Duty.COUNCIL)), "done on the calendar");
            helper.assertTrue(PlayerLeader.approval(id) > 55, "approval for it");
            // The next week: nobody in the chair.
            MayorDesk.approvalForTests(id, 55);
            at(level, 11, 2000);
            MayorDuty.morningForTests(level, v, 11);                           // the morning after day 10's sitting
            Kit.log("md04 missed: " + MayorDuty.duty(level, id, Duties.Duty.COUNCIL) + " approval " + PlayerLeader.approval(id) + " " + MayorDuty.trendForTests(id));
            helper.assertTrue("missed".equals(MayorDuty.duty(level, id, Duties.Duty.COUNCIL)), "missed on the calendar");
            helper.assertTrue(PlayerLeader.approval(id) <= 51, "a missed meeting costs approval: " + PlayerLeader.approval(id));
            helper.assertTrue(recordHas(id, "missed"), "on the record");
            done(helper, p);
        });
    }

    // ============================================================ md05 famine: begun, worse, food bought in

    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "md05_famine")
    public static void md05_famine(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level, 2 * 24000L + 2000L);
        Villages.Village v = town(helper, X + 12000, 8);
        Villages.Village seller = town(helper, X + 12400, 5);
        helper.runAtTickTime(10, () -> {
            UUID id = v.id();
            ServerPlayer p = mayor(helper, v, 200);
            store(level, seller, Items.BREAD, 64 * 2);
            // The larder emptied (eaten, say): what the stores hold of food taken out.
            java.util.function.Predicate<ItemStack> food = s -> s.get(net.minecraft.core.component.DataComponents.FOOD) != null;
            for (int i = 0; i < 200 && Market.stock(level, id, food) > 0; i++) {
                if (!com.jrpetty.mcassistant.entity.TownWork.takeFromTown(level, id, food, Math.min(16, Market.stock(level, id, food))))
                    com.jrpetty.mcassistant.entity.TownWork.takeFromTown(level, id, food, 1);
            }
            Kit.log("md05 the larder: " + Market.stock(level, id, food));
            helper.assertTrue(MayorDuty.triggerRealForTests(level, v, Troubles.Kind.FAMINE) || Troubles.triggerForTests(level, v, Troubles.Kind.FAMINE), "a food shortage");
            Troubles.escalateForTests(level, v, Troubles.Kind.FAMINE);
            helper.assertTrue(Troubles.stateForTests(id, Troubles.Kind.FAMINE).endsWith("stage 1"), "worse: " + Troubles.stateForTests(id, Troubles.Kind.FAMINE));
            int ap = PlayerLeader.approval(id), coins = Ledger.coins(id);
            int t = Troubles.idForTests(id, Troubles.Kind.FAMINE);
            PlayerLife.open(p, "desk", args("tab", "problems"));
            helper.assertTrue(PlayerLife.pageForTests(p).toString().contains("Steps"), "the Problems tab shows its steps");
            String r = press(p, "tr", args("id", t, "k", "ration"));
            String bought = press(p, "tr", args("id", t, "k", "buy"));
            if (!Troubles.stateForTests(id, Troubles.Kind.FAMINE).equals("solved")) MayorDuty.roundForTests(level, v);
            Kit.log("md05: " + r + " | " + bought + " -> " + Troubles.stateForTests(id, Troubles.Kind.FAMINE) + " treasury " + coins + " -> " + Ledger.coins(id)
                + " food " + Market.stock(level, id, s -> s.is(Items.BREAD)) + " trend " + MayorDuty.trendForTests(id));
            helper.assertTrue(Ledger.coins(id) < coins, "the treasury paid for the bread");
            helper.assertTrue("solved".equals(Troubles.stateForTests(id, Troubles.Kind.FAMINE)), "put right: " + Troubles.stateForTests(id, Troubles.Kind.FAMINE));
            boolean why = false;
            for (String s : MayorDuty.trendForTests(id)) if (s.contains("handled the food shortage well")) why = true;
            helper.assertTrue(why, "\"handled the food shortage well\" on the trend: " + MayorDuty.trendForTests(id));
            done(helper, p);
        });
    }

    // ============================================================ md06 strike: down tools, heard, demand met

    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "md06_strike")
    public static void md06_strike(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level, 2 * 24000L + 2000L);
        Villages.Village v = town(helper, X + 15000, 10);
        helper.runAtTickTime(10, () -> {
            UUID id = v.id();
            ServerPlayer p = mayor(helper, v, 60);
            List<VillageFolkEntity> folk = folk(id);
            for (int i = 0; i < 6; i++) folk.get(i).setJob(AssistantEntity.StationTask.WOOD);
            java.util.Map<VillageFolkEntity, AssistantEntity.StationTask> was = new java.util.HashMap<>();
            for (VillageFolkEntity f : folk) was.put(f, f.stationTask());
            helper.assertTrue(Troubles.triggerForTests(level, v, Troubles.Kind.STRIKE), "a strike");
            List<VillageFolkEntity> out = new ArrayList<>();
            for (VillageFolkEntity f : folk) if (f.stationTask() == AssistantEntity.StationTask.NONE && was.get(f) != AssistantEntity.StationTask.NONE) out.add(f);
            helper.assertTrue(out.size() >= 2, "the hands of the biggest trade down tools: " + out.size());
            int t = Troubles.idForTests(id, Troubles.Kind.STRIKE);
            String early = press(p, "tr", args("id", t, "k", "meet"));
            helper.assertTrue(early.startsWith("!"), "no offer before they're heard: " + early);
            VillageFolkEntity lead = out.get(0);
            p.moveTo(lead.getX() + 1, lead.getY(), lead.getZ());
            String heard = com.jrpetty.mcassistant.entity.FolkTalk.answer(lead, p, com.jrpetty.mcassistant.entity.TalkTopic.SAY, "What do you want?");
            Kit.log("md06 heard (in talk): " + heard + " -> " + Troubles.stateForTests(id, Troubles.Kind.STRIKE));
            if (!Troubles.stateForTests(id, Troubles.Kind.STRIKE).contains("1 of 3")) heard += " | desk: " + press(p, "tr", args("id", t, "k", "hear"));
            helper.assertTrue(Troubles.stateForTests(id, Troubles.Kind.STRIKE).contains("1 of 3"), "heard in talk: " + heard);
            int wage = PlayerLeader.wageRate(id);
            String met = press(p, "tr", args("id", t, "k", "meet"));
            Kit.log("md06 met: " + met + " wages " + wage + " -> " + PlayerLeader.wageRate(id) + " -> " + Troubles.stateForTests(id, Troubles.Kind.STRIKE));
            int back = 0;
            for (VillageFolkEntity f : out) if (f.stationTask() == was.get(f)) back++;
            helper.assertTrue("solved".equals(Troubles.stateForTests(id, Troubles.Kind.STRIKE)), "settled");
            helper.assertTrue(back == out.size(), "back at their trade: " + back + " of " + out.size());
            helper.assertTrue(PlayerLeader.wageRate(id) > wage, "the wages raised to what they asked: " + wage + " -> " + PlayerLeader.wageRate(id));
            done(helper, p);
        });
    }

    // ============================================================ md07 sickness: real colds, quarantine, remedies

    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "md07_sickness")
    public static void md07_sickness(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level, 4 * 24000L + 2000L);
        Villages.Village v = town(helper, X + 18000, 9);
        helper.runAtTickTime(10, () -> {
            UUID id = v.id();
            ServerPlayer p = mayor(helper, v, 60);
            Health.coldsForTests(true);
            List<VillageFolkEntity> folk = folk(id);
            for (int i = 0; i < 3; i++) Health.catchForTests(folk.get(i), "a test's drizzle");
            store(level, v, Items.HONEY_BOTTLE, 64);
            boolean began = MayorDuty.triggerRealForTests(level, v, Troubles.Kind.SICKNESS);
            Kit.log("md07 began " + began + ": " + Troubles.stateForTests(id, Troubles.Kind.SICKNESS));
            helper.assertTrue(began, "three ill is sickness in the town");
            int t = Troubles.idForTests(id, Troubles.Kind.SICKNESS);
            press(p, "tr", args("id", t, "k", "quarantine"));
            helper.assertTrue(Troubles.quarantined(id), "the sick houses kept apart");
            Troubles.escalateForTests(level, v, Troubles.Kind.SICKNESS);
            String last = "";
            for (int i = 0; i < 30 && Troubles.idForTests(id, Troubles.Kind.SICKNESS) > 0; i++) last = press(p, "tr", args("id", t, "k", "herbs"));
            MayorDuty.roundForTests(level, v);
            Kit.log("md07 dosed: " + last + " -> " + Troubles.stateForTests(id, Troubles.Kind.SICKNESS) + " honey " + Market.stock(level, id, s -> s.is(Items.HONEY_BOTTLE)));
            helper.assertTrue("solved".equals(Troubles.stateForTests(id, Troubles.Kind.SICKNESS)), "everybody well");
            helper.assertTrue(Market.stock(level, id, s -> s.is(Items.HONEY_BOTTLE)) < 64, "the remedies came out of the stores");
            Health.coldsForTests(null);
            done(helper, p);
        });
    }

    // ============================================================ md08 crime wave: constables and a bounty, three quiet days

    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "md08_crime")
    public static void md08_crime_wave(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level, 2 * 24000L + 2000L);
        Villages.Village v = town(helper, X + 21000, 10);
        helper.runAtTickTime(10, () -> {
            UUID id = v.id();
            ServerPlayer p = mayor(helper, v, 60);
            helper.assertTrue(Troubles.triggerForTests(level, v, Troubles.Kind.CRIME), "a crime wave");
            int t = Troubles.idForTests(id, Troubles.Kind.CRIME);
            int guards = 0, coins = Ledger.coins(id);
            for (VillageFolkEntity f : folk(id)) if (f.stationTask() == AssistantEntity.StationTask.GUARD) guards++;
            String c = press(p, "tr", args("id", t, "k", "constables"));
            String b = press(p, "tr", args("id", t, "k", "bounty"));
            int guards2 = 0;
            for (VillageFolkEntity f : folk(id)) if (f.stationTask() == AssistantEntity.StationTask.GUARD) guards2++;
            Kit.log("md08: " + c + " | " + b + " guards " + guards + " -> " + guards2);
            helper.assertTrue(guards2 > guards, "more on the watch");
            helper.assertTrue(Ledger.coins(id) == coins - 10, "the bounty held out of the treasury");
            long d = day(level);
            at(level, d + 3, 2000);
            MayorDuty.morningForTests(level, v, d + 3);
            Kit.log("md08 three days on: " + Troubles.stateForTests(id, Troubles.Kind.CRIME));
            helper.assertTrue("solved".equals(Troubles.stateForTests(id, Troubles.Kind.CRIME)), "three quiet days: over");
            done(helper, p);
        });
    }

    // ============================================================ md09 debt: a neighbour's loan, paid back day by day

    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "md09_debt")
    public static void md09_debt(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level, 2 * 24000L + 2000L);
        Villages.Village v = town(helper, X + 24000, 8);
        Villages.Village rich = town(helper, X + 24400, 5);
        helper.runAtTickTime(10, () -> {
            UUID id = v.id();
            ServerPlayer p = mayor(helper, v, 0);
            Ledger.takeCoins(id, Ledger.coins(id));
            Ledger.addCoins(rich.id(), 2000);
            boolean began = MayorDuty.triggerRealForTests(level, v, Troubles.Kind.DEBT) || Troubles.triggerForTests(level, v, Troubles.Kind.DEBT);
            helper.assertTrue(began, "the treasury in debt");
            int t = Troubles.idForTests(id, Troubles.Kind.DEBT);
            int lender = Ledger.coins(rich.id());
            String l = press(p, "tr", args("id", t, "k", "loan"));
            Kit.log("md09 loan: " + l + " treasury " + Ledger.coins(id) + " lender " + lender + " -> " + Ledger.coins(rich.id()) + " -> " + Troubles.stateForTests(id, Troubles.Kind.DEBT));
            helper.assertTrue(Ledger.coins(id) > 0 && Ledger.coins(rich.id()) < lender, "the coin came from the neighbour's treasury");
            helper.assertTrue("solved".equals(Troubles.stateForTests(id, Troubles.Kind.DEBT)), "out of the red");
            int before = Ledger.coins(rich.id());
            long d = day(level);
            at(level, d + 1, 2000);
            MayorDuty.morningForTests(level, v, d + 1);
            helper.assertTrue(Ledger.coins(rich.id()) > before, "paid back a day's share: " + before + " -> " + Ledger.coins(rich.id()));
            done(helper, p);
        });
    }

    // ============================================================ md10 feud: both sides heard, terms at the hall

    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "md10_feud")
    public static void md10_feud(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level, 2 * 24000L + 2000L);
        Villages.Village v = town(helper, X + 27000, 8);
        helper.runAtTickTime(10, () -> {
            UUID id = v.id();
            ServerPlayer p = mayor(helper, v, 30);
            List<VillageFolkEntity> folk = folk(id);
            hate(folk.get(2), folk.get(4));
            helper.assertTrue(Troubles.triggerForTests(level, v, Troubles.Kind.FEUD), "a feud");
            int t = Troubles.idForTests(id, Troubles.Kind.FEUD);
            String early = press(p, "tr", args("id", t, "k", "apology"));
            helper.assertTrue(early.startsWith("!"), "no terms before both are heard: " + early);
            int rel = folk.get(2).life().affinity(folk.get(4).getUUID());
            for (VillageFolkEntity f : List.of(folk.get(2), folk.get(4))) {
                p.moveTo(f.getX() + 1, f.getY(), f.getZ());
                String said = com.jrpetty.mcassistant.entity.FolkTalk.answer(f, p, com.jrpetty.mcassistant.entity.TalkTopic.SAY, "Tell me your side");
                Kit.log("md10 in talk: " + said + " -> " + Troubles.stateForTests(id, Troubles.Kind.FEUD));
            }
            for (String side : new String[]{ "hearA", "hearB" }) {           // whoever talk did not reach, walked up to and heard at the desk
                for (VillageFolkEntity f : List.of(folk.get(2), folk.get(4))) {
                    p.moveTo(f.getX() + 1, f.getY(), f.getZ());
                    press(p, "tr", args("id", t, "k", side));
                }
            }
            Kit.log("md10 heard: " + Troubles.stateForTests(id, Troubles.Kind.FEUD));
            helper.assertTrue(Troubles.stateForTests(id, Troubles.Kind.FEUD).contains("2 of 3"), "both sides heard");
            BlockPos b = board(v);
            p.moveTo(b.getX() + 1.5, b.getY(), b.getZ() + 1.5);
            String terms = press(p, "tr", args("id", t, "k", "apology"));
            Kit.log("md10 terms: " + terms + " affinity " + rel + " -> " + folk.get(2).life().affinity(folk.get(4).getUUID()));
            helper.assertTrue("solved".equals(Troubles.stateForTests(id, Troubles.Kind.FEUD)), "settled");
            helper.assertTrue(folk.get(2).life().affinity(folk.get(4).getUUID()) > rel, "they think better of each other");
            done(helper, p);
        });
    }

    // ============================================================ md11 fire: burnt blocks put back on a works day

    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "md11_fire")
    public static void md11_fire(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level, 2 * 24000L + 2000L);
        Villages.Village v = town(helper, X + 30000, 8);
        helper.runAtTickTime(10, () -> {
            UUID id = v.id();
            ServerPlayer p = mayor(helper, v, 30);
            BlockPos anchor = Kit.surface(level, v.centre().getX() + 14, v.centre().getZ() - 14);
            List<BlockPos> burnt = new ArrayList<>();
            for (int i = 0; i < 4; i++) burnt.add(anchor.offset(i, 0, 0));
            int n = MayorDuty.fireForTests(level, v, anchor, burnt);
            helper.assertTrue(n == 4, "four blocks burnt: " + n);
            helper.assertTrue(MayorDuty.triggerRealForTests(level, v, Troubles.Kind.FIRE), "fire damage is trouble");
            int planks = Market.stock(level, id, s -> s.is(net.minecraft.tags.ItemTags.PLANKS));
            String w = press(p, "tr", args("id", Troubles.idForTests(id, Troubles.Kind.FIRE), "k", "works"));
            if (!"solved".equals(Troubles.stateForTests(id, Troubles.Kind.FIRE))) MayorDuty.roundForTests(level, v);
            Kit.log("md11: " + w + " -> " + Troubles.stateForTests(id, Troubles.Kind.FIRE) + " planks " + planks + " -> " + Market.stock(level, id, s -> s.is(Items.OAK_PLANKS)));
            helper.assertTrue(level.getBlockState(burnt.get(0)).is(net.minecraft.tags.BlockTags.PLANKS), "put back");   // [organic4] in the wood the stores paid
            helper.assertTrue(Market.stock(level, id, s -> s.is(net.minecraft.tags.ItemTags.PLANKS)) < planks, "out of the stores");
            helper.assertTrue("solved".equals(Troubles.stateForTests(id, Troubles.Kind.FIRE)), "rebuilt");
            done(helper, p);
        });
    }

    // ============================================================ md12 bandits: a militia, hired guards, monsters put down

    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "md12_bandits")
    public static void md12_bandits(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level, 2 * 24000L + 2000L);
        Villages.Village v = town(helper, X + 33000, 9);
        Villages.Village n = town(helper, X + 33400, 5);
        helper.runAtTickTime(10, () -> {
            UUID id = v.id();
            ServerPlayer p = mayor(helper, v, 60);
            helper.assertTrue(Troubles.triggerForTests(level, v, Troubles.Kind.BANDITS), "bandits on the roads");
            Troubles.escalateForTests(level, v, Troubles.Kind.BANDITS);
            int t = Troubles.idForTests(id, Troubles.Kind.BANDITS);
            String m = press(p, "tr", args("id", t, "k", "militia"));
            int nb = Ledger.coins(n.id());
            String h = press(p, "tr", args("id", t, "k", "hire"));
            helper.assertTrue(Ledger.coins(n.id()) == nb + 15, "the neighbour paid for its guards");
            // Three monsters put down near the town (one for real, by the death event).
            Zombie z = EntityType.ZOMBIE.create(level);
            z.moveTo(v.centre().getX() + 20, v.centre().getY() + 1, v.centre().getZ() + 20);
            level.addFreshEntity(z);
            z.kill();
            Troubles.killedForTests(id);
            Troubles.killedForTests(id);
            MayorDuty.roundForTests(level, v);
            Kit.log("md12: " + m + " | " + h + " -> " + Troubles.stateForTests(id, Troubles.Kind.BANDITS));
            helper.assertTrue("solved".equals(Troubles.stateForTests(id, Troubles.Kind.BANDITS)), "the roads clear");
            done(helper, p);
        });
    }

    // ============================================================ md13 housing: rough sleepers, the hall's floor, then beds

    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "md13_housing")
    public static void md13_housing(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level, 2 * 24000L + 2000L);
        Villages.Village v = town(helper, X + 36000, 8);
        Villages.Village seller = town(helper, X + 36400, 5);
        helper.runAtTickTime(10, () -> {
            UUID id = v.id();
            ServerPlayer p = mayor(helper, v, 80);
            store(level, seller, Items.WHITE_BED, 24);
            List<VillageFolkEntity> rough = new ArrayList<>();
            for (VillageFolkEntity f : folk(id)) if (f.bedPos() == null) rough.add(f);
            boolean began = rough.size() >= 2 ? MayorDuty.triggerRealForTests(level, v, Troubles.Kind.HOUSING) : Troubles.triggerForTests(level, v, Troubles.Kind.HOUSING);
            helper.assertTrue(began, "folk sleeping rough: " + rough.size());
            int t = Troubles.idForTests(id, Troubles.Kind.HOUSING);
            press(p, "tr", args("id", t, "k", "hall"));
            helper.assertTrue(Troubles.hallOpen(id), "the hall's floor open");
            String beds = press(p, "tr", args("id", t, "k", "beds"));
            Kit.log("md13 beds: " + beds + " in the stores " + Market.stock(level, id, s -> s.is(Items.WHITE_BED)));
            store(level, v, Items.WHITE_BED, 12);                              // the rest, as the houses the builders put up bring theirs
            // The beds made up where the folk sleep (as the houses take them out of the stores).
            int x = 0;
            for (VillageFolkEntity f : folk(id)) {
                if (f.bedPos() != null) continue;
                BlockPos bed = Kit.surface(level, v.centre().getX() - 24 + x * 2, v.centre().getZ() + 24);
                x++;
                if (com.jrpetty.mcassistant.entity.TownWork.takeFromTown(level, id, s -> s.is(Items.WHITE_BED), 1)) {
                    level.setBlock(bed.north(), Blocks.WHITE_BED.defaultBlockState().setValue(net.minecraft.world.level.block.BedBlock.PART,
                        net.minecraft.world.level.block.state.properties.BedPart.HEAD).setValue(net.minecraft.world.level.block.BedBlock.FACING, net.minecraft.core.Direction.NORTH), 2);
                    level.setBlock(bed, Blocks.WHITE_BED.defaultBlockState().setValue(net.minecraft.world.level.block.BedBlock.FACING, net.minecraft.core.Direction.NORTH), 2);
                    f.takeBedForTests(bed);
                }
            }
            MayorDuty.roundForTests(level, v);
            Kit.log("md13 -> " + Troubles.stateForTests(id, Troubles.Kind.HOUSING));
            helper.assertTrue("solved".equals(Troubles.stateForTests(id, Troubles.Kind.HOUSING)), "everybody in a bed");
            done(helper, p);
        });
    }

    // ============================================================ md14 scandal: found at an audit, the books, confronted, dismissed

    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "md14_scandal")
    public static void md14_scandal(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level, 5 * 24000L + 2000L);                                  // day 5: the steward's accounts are on the desk
        Villages.Village v = town(helper, X + 39000, 8);
        helper.runAtTickTime(10, () -> {
            UUID id = v.id();
            ServerPlayer p = mayor(helper, v, 60);
            VillageFolkEntity aide = folk(id).get(3);
            CivicPosts.grant(level, id, CivicPosts.Post.TREASURER, aide.getUUID(), aide.displayNameCap(), false, "appointed by the test");
            Crime.honestyForTests(aide, 10);
            MayorDuty.morningForTests(level, v, day(level));
            int acc = MayorDuty.docketIdForTests(id, Docket.Kind.ACCOUNTS);
            helper.assertTrue(acc > 0, "the accounts on the desk: " + MayorDuty.docketForTests(id));
            int coins = Ledger.coins(id), purse = aide.purse();
            String audit = press(p, "dk", args("id", acc, "o", "audit"));
            Kit.log("md14 audit: " + audit + " treasury " + coins + " -> " + Ledger.coins(id) + " aide " + purse + " -> " + aide.purse());
            helper.assertTrue(Troubles.idForTests(id, Troubles.Kind.SCANDAL) > 0, "the audit found it");
            helper.assertTrue(aide.purse() > purse && Ledger.coins(id) < coins, "the coin really went from the treasury to its purse");
            int t = Troubles.idForTests(id, Troubles.Kind.SCANDAL);
            press(p, "tr", args("id", t, "k", "evidence"));
            p.moveTo(aide.getX() + 1, aide.getY(), aide.getZ());
            press(p, "tr", args("id", t, "k", "confront"));
            String d = press(p, "tr", args("id", t, "k", "dismiss"));
            Kit.log("md14 dismissed: " + d + " treasury " + Ledger.coins(id) + " posts " + CivicPosts.of(id, aide.getUUID()));
            helper.assertTrue("solved".equals(Troubles.stateForTests(id, Troubles.Kind.SCANDAL)), "dealt with");
            helper.assertTrue(CivicPosts.of(id, aide.getUUID()).isEmpty(), "out of its post");
            helper.assertTrue(Ledger.coins(id) >= coins - 1, "the coin recovered: " + coins + " -> " + Ledger.coins(id));
            Crime.honestyForTests(aide, null);
            done(helper, p);
        });
    }

    // ============================================================ md15 border: an envoy, the line agreed

    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "md15_border")
    public static void md15_border(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level, 2 * 24000L + 2000L);
        Villages.Village v = town(helper, X + 42000, 8);
        Villages.Village n = town(helper, X + 42300, 6);
        helper.runAtTickTime(10, () -> {
            UUID id = v.id();
            ServerPlayer p = mayor(helper, v, 60);
            helper.assertTrue(Troubles.triggerForTests(level, v, Troubles.Kind.BORDER), "a border dispute");
            int t = Troubles.idForTests(id, Troubles.Kind.BORDER);
            String early = press(p, "tr", args("id", t, "k", "agree"));
            helper.assertTrue(early.startsWith("!"), "nothing agreed before an envoy or a walk: " + early);
            int rel = Ledger.relation(id, n.id()), theirs = Ledger.coins(n.id());
            String e = press(p, "tr", args("id", t, "k", "envoy"));
            String a = press(p, "tr", args("id", t, "k", "agree"));
            Kit.log("md15: " + e + " | " + a + " relation " + rel + " -> " + Ledger.relation(id, n.id()));
            helper.assertTrue(Ledger.coins(n.id()) == theirs + 10, "the gifts in their treasury");
            helper.assertTrue(Ledger.relation(id, n.id()) > rel, "on better terms");
            helper.assertTrue("solved".equals(Troubles.stateForTests(id, Troubles.Kind.BORDER)), "the line agreed");
            done(helper, p);
        });
    }

    // ============================================================ md16 away: the steward decides, the troubles go on, the box on return

    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "md16_away")
    public static void md16_steward_while_away(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level, 2 * 24000L + 2000L);
        Villages.Village v = town(helper, X + 45000, 9);
        helper.runAtTickTime(10, () -> {
            UUID id = v.id();
            ServerPlayer p = mayor(helper, v, 60);
            List<VillageFolkEntity> folk = folk(id);
            hate(folk.get(1), folk.get(2));
            for (int i = 3; i < 8; i++) folk.get(i).setJob(AssistantEntity.StationTask.MINE);
            long d = day(level);
            MayorDuty.morningForTests(level, v, d);
            int item = MayorDuty.docketIdForTests(id, Docket.Kind.DISPUTE);
            helper.assertTrue(item > 0, "a dispute on the desk");
            // Off on its travels, and not seen since before it was posted.
            BlockPos home = board(v);
            p.moveTo(home.getX() + 6000, 120, home.getZ() + 6000);
            Ledger.note(id, "civic.seen", Long.toString(d - 1));
            helper.assertTrue(Troubles.triggerForTests(level, v, Troubles.Kind.STRIKE), "a strike while away");
            at(level, d + 2, 2000);
            MayorDuty.morningForTests(level, v, d + 2);
            Kit.log("md16 away: record " + MayorDuty.recordForTests(id) + " away " + MayorDuty.awayForTests(id) + " said " + MayorDuty.saidForTests());
            helper.assertTrue(MayorDuty.docketTagForTests(id, item).isEmpty(), "dealt with in its absence");
            helper.assertTrue(recordHas(id, "the steward"), "by the steward");
            helper.assertTrue(!MayorDuty.awayForTests(id).isEmpty(), "noted for its return");
            helper.assertTrue(Troubles.stateForTests(id, Troubles.Kind.STRIKE).startsWith("open") && Troubles.stateForTests(id, Troubles.Kind.STRIKE).endsWith("stage 1"),
                "the trouble went on and got worse: " + Troubles.stateForTests(id, Troubles.Kind.STRIKE));
            // Home again: told, and the desk has the box.
            p.moveTo(home.getX() + 1.5, home.getY(), home.getZ() + 1.5);
            MayorDuty.roundForTests(level, v);
            PlayerLife.open(p, "desk", args("tab", "today"));
            String page = PlayerLife.pageForTests(p).toString();
            helper.assertTrue(page.contains("While you were away"), "the box on the Today tab");
            press(p, "noted", new CompoundTag());
            helper.assertTrue(MayorDuty.awayForTests(id).isEmpty(), "read, and cleared");
            done(helper, p);
        });
    }

    // ============================================================ md17 a town the folk lead settles its own trouble

    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "md17_ai_town")
    public static void md17_ai_town_settles(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level, 2 * 24000L + 2000L);
        Villages.Village v = town(helper, X + 48000, 8);
        Villages.Village seller = town(helper, X + 48400, 5);
        helper.runAtTickTime(10, () -> {
            UUID id = v.id();
            Ledger.addCoins(id, 200);
            helper.assertTrue(PlayerLeader.leaderId(id) == null, "the folk lead it");
            List<VillageFolkEntity> folk = folk(id);
            for (int i = 0; i < 5; i++) folk.get(i).setJob(AssistantEntity.StationTask.WOOD);
            helper.assertTrue(Troubles.triggerForTests(level, v, Troubles.Kind.STRIKE), "a strike there too");
            int idle = 0;
            for (VillageFolkEntity f : folk) if (f.stationTask() == AssistantEntity.StationTask.NONE) idle++;
            int coins = Ledger.coins(id);
            long d = day(level);
            at(level, d + 1, 2000);
            MayorDuty.morningForTests(level, v, d + 1);
            int idle2 = 0;
            for (VillageFolkEntity f : folk) if (f.stationTask() == AssistantEntity.StationTask.NONE) idle2++;
            List<String> board = MayorDuty.board(level, id, d + 1);
            Kit.log("md17: " + Troubles.stateForTests(id, Troubles.Kind.STRIKE) + " idle " + idle + " -> " + idle2 + " treasury " + coins + " -> " + Ledger.coins(id) + " board " + board);
            helper.assertTrue("solved".equals(Troubles.stateForTests(id, Troubles.Kind.STRIKE)), "its own leader settled it");
            helper.assertTrue(idle2 < idle && Ledger.coins(id) < coins, "the strikers paid out of its treasury, and back at work");
            boolean shown = false;
            for (String s : board) if (s.contains("settled")) shown = true;
            helper.assertTrue(shown, "and the board says so: " + board);
            done(helper);
        });
    }

    // ============================================================ md18 neglect: a recall petition, then the council

    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "md18_neglect")
    public static void md18_neglect_recall(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level, 2 * 24000L + 2000L);
        Villages.Village v = town(helper, X + 51000, 8);
        helper.runAtTickTime(10, () -> {
            UUID id = v.id();
            ServerPlayer p = mayor(helper, v, 30);
            long d = day(level);
            helper.assertTrue(Ledger.note(id, "civic.recall") == null || Ledger.note(id, "civic.recall").isEmpty(), "no recall yet");
            for (int i = 0; i < 8; i++) MayorDuty.neglectForTests(level, id, 1);
            String due = Ledger.note(id, "civic.recall");
            Kit.log("md18 neglect " + MayorDuty.neglectForTests(id) + " recall " + due + " record " + MayorDuty.recordForTests(id));
            helper.assertTrue(due != null && due.equals(Long.toString(d + 1)), "a recall vote called for tomorrow: " + due);
            helper.assertTrue(recordHas(id, "petition to recall"), "the petition on the record");
            // The vote, the next morning, with the town fed up.
            MayorDesk.approvalForTests(id, 15);
            for (VillageFolkEntity f : folk(id)) f.persona().feelFor(p.getUUID(), p.getName().getString(), -60);
            PlayerLeader.judgeForTests(level, v, d + 1);
            Kit.log("md18 after the vote: leads " + PlayerLeader.leads(id, p.getUUID()));
            helper.assertTrue(!PlayerLeader.leads(id, p.getUUID()), "recalled");
            done(helper, p);
        });
    }

    // ============================================================ md19 a great leader: a statue of the stores' stone

    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "md19_great")
    public static void md19_great_leader_statue(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level, 2 * 24000L + 2000L);
        Villages.Village v = town(helper, X + 54000, 8);
        helper.runAtTickTime(10, () -> {
            UUID id = v.id();
            ServerPlayer p = mayor(helper, v, 60);
            store(level, v, Items.STONE_BRICKS, 32);
            store(level, v, Items.OAK_SIGN, 4);
            // A trouble put right first.
            Troubles.triggerForTests(level, v, Troubles.Kind.FAMINE);
            store(level, v, Items.BREAD, 128);
            MayorDuty.roundForTests(level, v);
            helper.assertTrue("solved".equals(Troubles.stateForTests(id, Troubles.Kind.FAMINE)), "a trouble put right");
            long d = day(level);
            for (int i = 0; i < 5; i++) {
                MayorDesk.approvalForTests(id, 82);
                at(level, d + i, 2000);
                Ledger.note(id, "civic.seen", Long.toString(d + i));
                MayorDuty.morningForTests(level, v, d + i);
            }
            int item = MayorDuty.docketIdForTests(id, Docket.Kind.STATUE);
            helper.assertTrue(item > 0, "a monument offered: " + MayorDuty.docketForTests(id));
            int stone = Market.stock(level, id, s -> s.is(Items.STONE_BRICKS) || s.is(Items.COBBLESTONE));
            long conjured = Mint.conjured();
            String said = press(p, "dk", args("id", item, "o", "statue"));
            int stone2 = Market.stock(level, id, s -> s.is(Items.STONE_BRICKS) || s.is(Items.COBBLESTONE));
            Kit.log("md19 statue: " + said + " stone " + stone + " -> " + stone2 + " repute " + MayorDuty.repute(id, p.getUUID()));
            helper.assertTrue(said.startsWith("A statue"), "raised: " + said);
            helper.assertTrue(stone - stone2 >= 11, "of the stores' own stone");
            helper.assertTrue(Mint.conjured() == conjured, "nothing from nothing");
            helper.assertTrue(MayorDuty.repute(id, p.getUUID()) >= 6, "a reputation carried to the next election");
            done(helper, p);
        });
    }

    // ============================================================ md20 every line six ways; the same job under a lord

    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "md20_forms")
    public static void md20_lines_and_forms(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level, 2 * 24000L + 2000L);
        Villages.Village v = town(helper, X + 57000, 8);
        helper.runAtTickTime(10, () -> {
            for (DutyLines.Kind k : DutyLines.Kind.values()) helper.assertTrue(DutyLines.ways(k) >= 6, k + " is said six ways at least");
            UUID id = v.id();
            Identity.liveForTests();
            Identity.seedForTests(level, v);
            Government.setForTests(level, v, Government.Form.LORD);
            ServerPlayer p = mayor(helper, v, 40);
            List<VillageFolkEntity> folk = folk(id);
            hate(folk.get(1), folk.get(2));
            MayorDuty.morningForTests(level, v, day(level));
            PlayerLife.open(p, "desk", null);
            String page = PlayerLife.pageForTests(p).toString();
            Kit.log("md20 lord: " + Government.title(id) + " meeting " + Duties.meeting(id) + " docket " + MayorDuty.docketForTests(id));
            helper.assertTrue(Government.title(id).equals("lord"), "a lord");
            helper.assertTrue(Duties.meeting(id).equals("the lord's court"), "its meeting under its own name");
            helper.assertTrue(MayorDuty.docketForTests(id).size() >= 2, "the same order of the day");
            helper.assertTrue(page.contains("Lord's desk"), "the desk under the lord's title");
            Identity.resetForTests();
            done(helper, p);
        });
    }

    // ============================================================ md21 surgery, the budget, an inspection

    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "md21_duties")
    public static void md21_surgery_and_budget(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level, 8 * 24000L + 1200L);                                  // day 8: the second morning of the week, surgery
        Villages.Village v = town(helper, X + 60000, 9);
        helper.runAtTickTime(10, () -> {
            UUID id = v.id();
            ServerPlayer p = mayor(helper, v, 120);
            MayorDuty.morningForTests(level, v, 8);
            List<String> queue = new ArrayList<>();
            PlayerLife.open(p, "desk", args("tab", "duties"));
            String page = PlayerLife.pageForTests(p).toString();
            helper.assertTrue(page.contains("Surgery: waiting to see you"), "folk waiting at surgery");
            at(level, 8, 3000);
            for (VillageFolkEntity f : folk(id)) {
                String s = press(p, "hear", args("who", f.getUUID().toString(), "how", "listen"));
                if (!s.startsWith("!")) queue.add(s);
            }
            Kit.log("md21 surgery: " + queue + " -> " + MayorDuty.duty(level, id, Duties.Duty.SURGERY));
            helper.assertTrue(queue.size() >= 2 && Duties.DONE_FOR_TESTS.equals(MayorDuty.duty(level, id, Duties.Duty.SURGERY)), "surgery held");
            // The budget: relief up, set, and paid out the next morning to the poorest. [services] six departments now.
            int was = com.jrpetty.mcassistant.entity.Appropriations.voted(id, com.jrpetty.mcassistant.entity.Appropriations.Dept.RELIEF);
            press(p, "budget", args("line", 5, "by", 10));
            String set = press(p, "setbudget", new CompoundTag());
            helper.assertTrue(com.jrpetty.mcassistant.entity.Appropriations.voted(id, com.jrpetty.mcassistant.entity.Appropriations.Dept.RELIEF) > was,
                "relief raised: " + set);
            helper.assertTrue(Duties.DONE_FOR_TESTS.equals(MayorDuty.duty(level, id, Duties.Duty.BUDGET)), "the budget set for the week");
            int coins = Ledger.coins(id), purses = 0;
            for (VillageFolkEntity f : folk(id)) purses += f.purse();
            at(level, 9, 2000);
            MayorDuty.morningForTests(level, v, 9);
            com.jrpetty.mcassistant.entity.Appropriations.morningForTests(level, v, 9);   // [services] the departments paid after payday
            int purses2 = 0;
            for (VillageFolkEntity f : folk(id)) purses2 += f.purse();
            Kit.log("md21 budget: " + set + " treasury " + coins + " -> " + Ledger.coins(id) + " purses " + purses + " -> " + purses2);
            helper.assertTrue(Ledger.coins(id) < coins && purses2 > purses, "paid out of the treasury into real purses");
            done(helper, p);
        });
    }
}
