package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.JusticeConfig;
import com.jrpetty.mcassistant.McAssistantMod;
import com.jrpetty.mcassistant.block.VillageFolkSpawnerBlock;
import com.jrpetty.mcassistant.entity.AssistantEntity;
import com.jrpetty.mcassistant.entity.Belonging;
import com.jrpetty.mcassistant.entity.Borders;
import com.jrpetty.mcassistant.entity.Commerce;
import com.jrpetty.mcassistant.entity.Docket;
import com.jrpetty.mcassistant.entity.InWorld;
import com.jrpetty.mcassistant.entity.Jail;
import com.jrpetty.mcassistant.entity.Justice;
import com.jrpetty.mcassistant.entity.Market;
import com.jrpetty.mcassistant.entity.MayorDuty;
import com.jrpetty.mcassistant.entity.Pardons;
import com.jrpetty.mcassistant.entity.PlayerLife;
import com.jrpetty.mcassistant.entity.Standing;
import com.jrpetty.mcassistant.entity.TaxBook;
import com.jrpetty.mcassistant.entity.TradeDesk;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.jrpetty.mcassistant.entity.Villages;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * [citizen2] A player living as a citizen, by screens alone: the trade desk (the town's supply contract signed and delivered,
 * a stake in the works, a bulk order, a route of one's own chartered, a caravan guarded), your say (the taxes urged, the
 * leader's levers, an invention suggested, the scholars sponsored, a border's notice), a pardon asked from the cells (the
 * town's own leader weighing it, and a player leader's docket), and the talk menu's buttons that open them. Each on its own
 * ground (x 23,400,000 to 23,460,000, z 94,500), a batch each.
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class CitizenGameTests {

    private static final String EMPTY = "empty";
    private static final int Z = 94500;

    record Town(BlockPos heart, Villages.Village v, UUID id, List<VillageFolkEntity> folk) {}

    private static Town town(GameTestHelper helper, ServerLevel level, int x, int n) {
        Kit.reset(level);
        Kit.hold(level, x, Z, 40);
        Kit.prepare(level, x, Z, 40);
        BlockPos ground = Kit.surface(level, x, Z);
        int y = ground.getY();
        for (int dx = -30; dx <= 30; dx++) {
            for (int dz = -24; dz <= 24; dz++) {
                level.setBlock(new BlockPos(x + dx, y - 2, Z + dz), Blocks.DIRT.defaultBlockState(), 2);
                level.setBlock(new BlockPos(x + dx, y - 1, Z + dz), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
                for (int h = 0; h <= 10; h++) level.setBlock(new BlockPos(x + dx, y + h, Z + dz), Blocks.AIR.defaultBlockState(), 2);
            }
        }
        level.setDayTime((level.getDayTime() / 24000L + 1) * 24000L + 3000L);
        List<VillageFolkEntity> folk = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, new BlockPos(x - 3 + i * 2, y, Z + 3), 0.0F);
            helper.assertTrue(f != null, "folk " + i + " raised");
            f.ensurePersona();
            f.setNoAi(true);
            folk.add(f);
        }
        UUID id = folk.get(0).ownerId();
        return new Town(new BlockPos(x, y, Z), Villages.get(id), id, folk);
    }

    private static ServerPlayer player(GameTestHelper helper, Town t, int coins, boolean friend) {
        ServerPlayer p = helper.makeMockServerPlayerInLevel();
        p.getAbilities().instabuild = false;
        p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        p.teleportTo(t.heart().getX() + 0.5, t.heart().getY(), t.heart().getZ() - 2.5);
        p.getInventory().clearContent();
        if (coins > 0) p.getInventory().add(new ItemStack(McAssistantMod.VILLAGE_COIN.get(), coins));
        Belonging.resetForTests(p.getUUID());
        Justice.forgetForTests(p.getUUID());
        if (friend) {
            for (VillageFolkEntity f : t.folk()) f.persona().feelFor(p.getUUID(), p.getGameProfile().getName(), 60);
            Standing.stir(t.id(), p.getUUID());
        }
        return p;
    }

    private static String act(ServerPlayer p, String page, String action, CompoundTag args) {
        PlayerLife.act(p, page, action, args == null ? new CompoundTag() : args);
        return PlayerLife.messageForTests(p);
    }

    private static CompoundTag form(Object... kv) {
        CompoundTag a = new CompoundTag();
        a.put("f", com.jrpetty.mcassistant.entity.LifePage.args(kv));
        return a;
    }

    // ============================================================ cz01: the town's supply contract, by buttons

    /** The trade desk offers the town's contract; Sign signs it (no "I'll sign" said); Deliver hands in a week's and pays. */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "cz01_contract")
    public static void cz01_contract(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, level, 23400000, 3);
        Kit.noLeftoverPlayers(level);
        ServerPlayer p = player(helper, t, 5, true);
        helper.runAtTickTime(10, () -> {
            Ledger.addCoins(t.id(), 500);
            PlayerLife.open(p, "trade", null);
            CompoundTag page = PlayerLife.pageForTests(p);
            helper.assertTrue(page.getString("title").equals("The trade desk"), "the trade desk opens: " + page.getString("title"));
            ItemStack want = TradeDesk.wantedForTests(level, t.id());
            Kit.log("[VT] cz01 the town wants " + want.getCount() + " " + want.getHoverName().getString());
            helper.assertTrue(!want.isEmpty(), "a new town is short of something a contract helps with");
            String deliverEarly = act(p, "trade", "deliver", null);
            String sign = act(p, "trade", "sign", null);
            Kit.log("[VT] cz01 deliver before signing: " + deliverEarly + "; sign: " + sign);
            helper.assertTrue(TradeDesk.contractWeeksForTests(t.id(), p.getUUID()) == 0, "signed by a button: " + sign);
            int before = Market.coinsHeld(p);
            String short_ = act(p, "trade", "deliver", null);
            helper.assertTrue(TradeDesk.contractWeeksForTests(t.id(), p.getUUID()) == 0 && Market.coinsHeld(p) == before, "nothing paid without the goods: " + short_);
            int left = want.getCount();
            while (left > 0) { int n = Math.min(left, want.getMaxStackSize()); p.getInventory().add(new ItemStack(want.getItem(), n)); left -= n; }
            String deliver = act(p, "trade", "deliver", null);
            Kit.log("[VT] cz01 deliver: " + deliver + "; coins " + before + " -> " + Market.coinsHeld(p));
            helper.assertTrue(TradeDesk.contractWeeksForTests(t.id(), p.getUUID()) == 1, "a week delivered: " + deliver);
            helper.assertTrue(Market.coinsHeld(p) > before, "paid for the week's delivery");
            helper.assertTrue(p.getInventory().countItem(want.getItem()) == 0, "the goods went to the town");
            Kit.noLeftoverPlayers(level);
            helper.succeed();
        });
    }

    // ============================================================ cz02: a stake, a bulk order, a route, a caravan

    /** Invest asks first, then stakes; a bulk order is priced then ordered; a route is chartered by name (never by a bare talk
     *  button), asked first; an escort signs on. */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "cz02_trade")
    public static void cz02_trade(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, level, 23410000, 3);
        Kit.hold(level, 23410300, Z, 20);
        Kit.prepare(level, 23410300, Z, 20);
        VillageFolkSpawnerBlock.raiseParty(level, Kit.surface(level, 23410300, Z), 0.0F, 3);
        Villages.Village other = Villages.nearest(level, Kit.surface(level, 23410300, Z), Villages.VILLAGE_RANGE);
        Kit.noLeftoverPlayers(level);
        ServerPlayer p = player(helper, t, 200, true);
        helper.runAtTickTime(10, () -> {
            helper.assertTrue(other != null && !other.id().equals(t.id()), "a neighbour");
            Ledger.addCoins(t.id(), 500);
            PlayerLife.open(p, "trade", null);
            // A stake: asked, then made.
            String ask = act(p, "trade", "invest", form("stake", "50"));
            helper.assertTrue(!TradeDesk.investedForTests(t.id(), p.getUUID()) && Market.coinsHeld(p) == 200, "asked first, nothing paid: " + ask);
            String yes = act(p, "trade", "confirm", null);
            Kit.log("[VT] cz02 invest: " + yes);
            helper.assertTrue(TradeDesk.investedForTests(t.id(), p.getUUID()) && Market.coinsHeld(p) == 150, "50 coins into the works: " + yes);
            // A bulk order: priced, then ordered (a small lot, under the asking threshold, or confirmed).
            String quote = act(p, "trade", "quote", form("thing", "minecraft:cobblestone", "count", "16"));
            Kit.log("[VT] cz02 quote: " + quote);
            helper.assertTrue(quote.contains("cobblestone") && quote.contains("c"), "a price quoted first: " + quote);
            String order = act(p, "trade", "order", form("thing", "minecraft:cobblestone", "count", "16"));
            if (PlayerLife.ctx(p).args.contains("ask")) order = act(p, "trade", "confirm", null);
            Kit.log("[VT] cz02 order: " + order);
            helper.assertTrue(!order.isEmpty(), "the order answered: " + order);
            // A route: a bare talk button names no town and takes nothing; the desk names it and asks first.
            int before = Market.coinsHeld(p);
            String bare = Commerce.charter(t.folk().get(0), p, "");
            helper.assertTrue(Market.coinsHeld(p) == before && TradeDesk.routeHolderForTests(t.id(), other.id()).isEmpty(), "no charter for a town nobody named: " + bare);
            PlayerLife.open(p, "trade", com.jrpetty.mcassistant.entity.LifePage.args("tab", "routes"));
            String q = act(p, "trade", "charter", com.jrpetty.mcassistant.entity.LifePage.args("to", other.id().toString()));
            helper.assertTrue(TradeDesk.routeHolderForTests(t.id(), other.id()).isEmpty(), "asked first: " + q);
            String charter = act(p, "trade", "confirm", null);
            Kit.log("[VT] cz02 charter: " + charter);
            helper.assertTrue(TradeDesk.routeHolderForTests(t.id(), other.id()).equals(p.getUUID().toString()), "the route is the player's: " + charter);
            helper.assertTrue(Market.coinsHeld(p) == before - 50, "fifty coins for it");
            String escort = act(p, "trade", "escort", null);
            helper.assertTrue(!Ledger.note(t.id(), "escort/" + p.getUUID()).isEmpty(), "signed on as escort: " + escort);
            // Prices and More draw without a hitch.
            PlayerLife.open(p, "trade", com.jrpetty.mcassistant.entity.LifePage.args("tab", "prices"));
            helper.assertTrue(PlayerLife.pageForTests(p).toString().contains("buy in") || PlayerLife.pageForTests(p).toString().contains("the same"), "the prices table");
            Kit.noLeftoverPlayers(level);
            helper.succeed();
        });
    }

    // ============================================================ cz03: your say

    /** Urging the taxes, an invention suggested, the scholars sponsored, a border's notice; the leader's lever set. */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "cz03_say")
    public static void cz03_say(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, level, 23420000, 3);
        Kit.noLeftoverPlayers(level);
        ServerPlayer p = player(helper, t, 100, true);
        helper.runAtTickTime(10, () -> {
            PlayerLife.open(p, "say", null);
            helper.assertTrue(PlayerLife.pageForTests(p).getString("title").equals("Your say in town"), "your say opens");
            String urge = act(p, "say", "urge", com.jrpetty.mcassistant.entity.LifePage.args("way", "lower"));
            Kit.log("[VT] cz03 urge: " + urge);
            helper.assertTrue(com.jrpetty.mcassistant.entity.CivicLand.live() ? !urge.startsWith("!") : urge.startsWith("!") && urge.contains("no taxes"),
                "the taxes urged lower, or told plainly there are none: " + urge);
            String notices = act(p, "say", "notices", com.jrpetty.mcassistant.entity.LifePage.args("m", "off"));
            helper.assertTrue(Borders.notices(p).equals("off"), "border notices off by a button: " + notices);
            List<com.jrpetty.mcassistant.village.InventionTree.Invention> open = com.jrpetty.mcassistant.entity.Inventions.openNow(t.id());
            if (!open.isEmpty()) {
                String sug = act(p, "say", "suggest", com.jrpetty.mcassistant.entity.LifePage.args("id", open.get(0).id()));
                Kit.log("[VT] cz03 suggest: " + sug);
                helper.assertTrue(sug.contains("You put"), "an invention suggested: " + sug);
            }
            String notLeader = act(p, "say", "set", com.jrpetty.mcassistant.entity.LifePage.args("lever", "HEAD", "rate", 3));
            helper.assertTrue(notLeader.startsWith("!"), "only the leader sets a lever: " + notLeader);
            MayorDuty.installForTests(level, t.v(), p);
            if (!open.isEmpty()) {                                      // the leader picks; then there's something in hand to sponsor
                String pick = act(p, "say", "pick", com.jrpetty.mcassistant.entity.LifePage.args("id", open.get(0).id()));
                Kit.log("[VT] cz03 pick: " + pick);
                helper.assertTrue(com.jrpetty.mcassistant.entity.Inventions.current(t.id()) == open.get(0), "the leader's pick taken up: " + pick);
                int before = Market.coinsHeld(p);
                String sp = act(p, "say", "sponsor", form("coins", "10"));
                Kit.log("[VT] cz03 sponsor: " + sp + "; coins " + before + " -> " + Market.coinsHeld(p));
                helper.assertTrue(Market.coinsHeld(p) < before, "the scholars sponsored: " + sp);
            }
            String set = act(p, "say", "set", com.jrpetty.mcassistant.entity.LifePage.args("lever", "HEAD", "rate", 2));
            Kit.log("[VT] cz03 set: " + set);
            helper.assertTrue(TaxBook.rate(t.id(), TaxBook.Lever.HEAD) == 2, "the leader's head tax at 2: " + set);
            Kit.noLeftoverPlayers(level);
            helper.succeed();
        });
    }

    // ============================================================ cz04: a pardon, the town's own leader

    /** A prisoner asks once; the town's own leader weighs it; the answer lands (free, halved, or no) and it can't be asked again. */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "cz04_pardon")
    public static void cz04_pardon(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, level, 23430000, 2);
        Ledger.Building jail = Jail.jailhouseForTests(level, t.v(), t.heart().offset(18, 0, 0));
        Kit.noLeftoverPlayers(level);
        ServerPlayer p = player(helper, t, 0, true);
        p.teleportTo(Jail.cellsForTests(jail).get(0).getX() + 0.5, Jail.cellsForTests(jail).get(0).getY(), Jail.cellsForTests(jail).get(0).getZ() + 0.5);
        double[] left = { 0 };
        helper.runAtTickTime(10, () -> {
            JusticeConfig.jailDayMinutesForTests = 0.05;
            int id = Justice.openForTests(level, t.v(), Justice.Charge.THEFT, p, null);
            Jail.lockUpForTests(level, t.v(), p, id);
            String early = Pardons.why(p);
            helper.assertTrue(early != null, "no pardon before the court: " + early);
            Jail.sentenceForTests(level, t.v(), p, id, 3000);
            helper.assertTrue(Pardons.why(p) == null, "a sentence served can be pleaded");
            PlayerLife.open(p, "record", com.jrpetty.mcassistant.entity.LifePage.args("tab", "jail"));
            helper.assertTrue(PlayerLife.pageForTests(p).toString().contains("Ask for a pardon"), "the jail tab's button");
            left[0] = Jail.custodyForTests(p.getUUID()).getDouble("left");
            String asked = act(p, "record", "pardon", null);
            Kit.log("[VT] cz04 asked: " + asked);
            helper.assertTrue(Pardons.stateForTests(p.getUUID()).equals("asked"), "the plea made: " + asked);
            helper.assertTrue(Pardons.why(p) != null, "once is enough while it's weighed");
            Pardons.dueNowForTests(level, p.getUUID());
        });
        helper.onEachTick(() -> {
            if (helper.getTick() < 15) return;
            String s = Pardons.stateForTests(p.getUUID());
            boolean free = !Jail.held(p.getUUID());
            if (free || s.equals("halved") || s.equals("refused")) {
                Kit.log("[VT] cz04 answer: " + (free ? "pardoned" : s) + ", left " + left[0] + " -> " + Jail.custodyForTests(p.getUUID()).getDouble("left"));
                if (s.equals("halved")) helper.assertTrue(Jail.custodyForTests(p.getUUID()).getDouble("left") < left[0] * 0.6, "halved");
                if (!free) helper.assertTrue(Pardons.why(p) != null, "not asked twice in one sentence");
                helper.assertTrue(!Justice.convictions(p.getUUID()).isEmpty() || free || Jail.held(p.getUUID()), "the record kept");
                Kit.noLeftoverPlayers(level);
                helper.succeed();
            }
            if (helper.getTick() > 300) { Kit.noLeftoverPlayers(level); helper.fail("cz04 no answer to the plea: " + s); }
        });
    }

    // ============================================================ cz05: a pardon on a player leader's desk

    /** With a player leading, the plea goes on its docket as the court's item; Pardon frees the prisoner, belongings and all. */
    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "cz05_pardon_desk")
    public static void cz05_pardon_desk(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, level, 23440000, 2);
        Ledger.Building jail = Jail.jailhouseForTests(level, t.v(), t.heart().offset(18, 0, 0));
        Kit.noLeftoverPlayers(level);
        ServerPlayer leader = player(helper, t, 0, true);
        ServerPlayer p = player(helper, t, 0, true);
        BlockPos cell = Jail.cellsForTests(jail).get(0);
        p.teleportTo(cell.getX() + 0.5, cell.getY(), cell.getZ() + 0.5);
        p.getInventory().add(new ItemStack(net.minecraft.world.item.Items.APPLE, 3));
        helper.runAtTickTime(10, () -> {
            MayorDuty.installForTests(level, t.v(), leader);
            int id = Justice.openForTests(level, t.v(), Justice.Charge.THEFT, p, null);
            Jail.lockUpForTests(level, t.v(), p, id);
            Jail.sentenceForTests(level, t.v(), p, id, 3000);
            String asked = act(p, "record", "pardon", null);
            int item = Pardons.docketForTests(t.id(), p.getUUID());
            Kit.log("[VT] cz05 asked: " + asked + "; docket item " + item);
            helper.assertTrue(item >= 0, "the plea is on the leader's docket");
            String self = Pardons.ask(level, leader);
            helper.assertTrue(self.startsWith("!"), "the leader isn't in the cells: " + self);
            String decided = Docket.decide(level, leader, t.v(), item, "pardon");
            Kit.log("[VT] cz05 decided: " + decided + "; held " + Jail.held(p.getUUID()) + ", apples " + p.getInventory().countItem(net.minecraft.world.item.Items.APPLE));
            helper.assertTrue(!Jail.held(p.getUUID()), "pardoned: out of the cells: " + decided);
            helper.assertTrue(p.getInventory().countItem(net.minecraft.world.item.Items.APPLE) == 3, "its things handed back");
            helper.assertTrue(Pardons.docketForTests(t.id(), p.getUUID()) < 0, "off the docket");
            Kit.noLeftoverPlayers(level);
            helper.succeed();
        });
    }

    // ============================================================ cz06: the talk menu's buttons, the routes

    /** "Show me the trade desk" and "I'd like to have my say" open their pages; a desk route points at its counter. */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "cz06_talk")
    public static void cz06_talk(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, level, 23450000, 2);
        Kit.noLeftoverPlayers(level);
        ServerPlayer p = player(helper, t, 10, true);
        helper.runAtTickTime(10, () -> {
            VillageFolkEntity f = t.folk().get(0);
            java.util.Set<String> menu = new java.util.HashSet<>();
            for (com.jrpetty.mcassistant.client.TalkMenu.Entry e : com.jrpetty.mcassistant.client.TalkMenu.all()) menu.add(e.text());
            helper.assertTrue(menu.contains("Show me the trade desk") && menu.contains("I'd like to have my say"), "both are talk buttons");
            String a = PlayerLife.heard(f, p, "Show me the trade desk");
            helper.assertTrue(a != null && PlayerLife.ctx(p).page.equals("trade"), "the trade desk from talk: " + a);
            String b = PlayerLife.heard(f, p, "I'd like to have my say");
            helper.assertTrue(b != null && PlayerLife.ctx(p).page.equals("say"), "your say from talk: " + b);
            Kit.log("[VT] cz06 " + a + " / " + b);
            PlayerLife.open(p, "all", null);
            String desk = act(p, "all", "go", com.jrpetty.mcassistant.entity.LifePage.args("a", "desk:auction"));
            Kit.log("[VT] cz06 desk: " + desk);
            helper.assertTrue(!desk.isEmpty(), "a desk route answers: " + desk);
            InWorld.Route r = InWorld.route("village inventions suggest");
            helper.assertTrue(r != null && r.action().startsWith("life:say"), "suggesting an invention has its button: " + (r == null ? "none" : r.action()));
            Kit.noLeftoverPlayers(level);
            helper.succeed();
        });
    }

    // ============================================================ cz07: widowed: a folk spouse's estate to the player

    /** A player's folk spouse dies: its purse goes into the player's account at the treasury (no coin from nothing: out of the
     *  purse, through the treasury), the marriage ends, and the town is told. */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "cz07_widowed")
    public static void cz07_widowed(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, level, 23460000, 2);
        Kit.noLeftoverPlayers(level);
        ServerPlayer p = player(helper, t, 0, true);
        VillageFolkEntity f = t.folk().get(0);
        helper.runAtTickTime(10, () -> {
            f.life().partnerWith(p.getUUID(), p.getGameProfile().getName());
            com.jrpetty.mcassistant.entity.PlayerFamily.wed(level, t.id(), f.getUUID(), p.getUUID());
            helper.assertTrue(com.jrpetty.mcassistant.entity.PlayerFamily.isSpouse(f, p), "wed");
            helper.assertTrue(p.getUUID().equals(com.jrpetty.mcassistant.entity.PlayerFamily.playerSpouseOf(f)), "the folk's spouse is the player");
            f.earn(25);
            int purse = f.purse();
            int saved = Commerce.savedForTests(t.id(), p.getUUID());
            int treasury = Ledger.coins(t.id());
            f.kill();
            int after = Commerce.savedForTests(t.id(), p.getUUID());
            Kit.log("[VT] cz07 purse " + purse + "; account " + saved + " -> " + after + "; treasury " + treasury + " -> " + Ledger.coins(t.id()));
            helper.assertTrue(com.jrpetty.mcassistant.entity.PlayerFamily.spouse(t.id(), p.getUUID()) == null, "the marriage ends with a death");
            helper.assertTrue(after - saved == purse, "the purse into the player's account: " + saved + " -> " + after + " of " + purse);
            // [fix78] The parish pays for its coffin out of the treasury (CommissionWants.died): what it put down is not lost.
            int coffin = 0;
            for (net.minecraft.nbt.CompoundTag j : com.jrpetty.mcassistant.entity.Commissions.jobs(t.id())) {
                if (j.getString("deliver").equals("GRAVE") && j.getString("payer").equals("TOWN")) coffin += j.getInt("paid");
            }
            helper.assertTrue(Ledger.coins(t.id()) - treasury + coffin == purse, "the coin went through the treasury, none made: "
                + treasury + " -> " + Ledger.coins(t.id()) + ", " + coffin + " of it down on the coffin");
            Kit.noLeftoverPlayers(level);
            helper.succeed();
        });
    }
}
