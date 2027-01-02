package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.entity.Commissions.Ask;
import com.jrpetty.mcassistant.entity.Commissions.Delivery;
import com.jrpetty.mcassistant.entity.Commissions.Payer;
import com.jrpetty.mcassistant.entity.Commissions.Quote;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * [commissions] The town's own orders, once a day: who wants something made, and orders it (Commissions), out of its own
 * money, from the maker it thinks best.
 * <ul>
 * <li><b>Folk</b>, out of their purses, when they can spare it twice over: a chest, a barrel, a bookshelf or a lantern for a
 *     home that has few comforts yet; an iron tool for a farmer, a woodcutter or a miner still working with a worse one; a
 *     ring when it has just married. It chooses its maker as folk do: the price, weighed by the maker's name for its work.</li>
 * <li><b>Firms</b>, out of their tills, the things of their trade they wear out: barrels for a tavern or a brewery, chests for a
 *     shop, tools for a farm, a holt or a mine; from another firm of the trade where there is one (business to business).</li>
 * <li><b>The council</b>, out of the treasury, a public work a week while it is in funds: lanterns for the streets, benches
 *     for the square, flower pots, torches for the lanes.</li>
 * <li><b>The war</b>: a town at war orders arrows and arms for its watch, and an engine its own siege works cannot run to.</li>
 * </ul>
 * Some of the folk's orders go on the board a day first, for a player crafter to take. The town's workshops under siege lose
 * work (Commissions.siegeDamage).
 */
public final class CommissionWants {

    private CommissionWants() {}

    static void resetForTests() { LOOKS.clear(); }

    /** Days between a folk's own orders, a firm's, the council's. */
    static final int FOLK_EVERY = 20, FIRM_EVERY = 10, TOWN_EVERY = 7;
    /** The most of the town's orders open at once from folk. */
    static final int MOST_OPEN = 6;

    static CompoundTag ai(UUID village) {
        return Accounts.sub(Commissions.book(village), "ai");
    }

    static boolean due(UUID village, String who, long day, int every) {
        CompoundTag t = ai(village);
        return !t.contains(who) || day - t.getLong(who) >= every;
    }

    static void did(UUID village, String who, long day) {
        ai(village).putLong(who, day);
    }

    /** The day's look (Commissions.tick). */
    static void day(ServerLevel level, Villages.Village v, long day) {
        UUID id = v.id();
        if (Villages.folkOf(id).size() < 4) return;
        if (Commissions.hasBook(id)) Commissions.siegeDamage(level, v, day);
        com.jrpetty.mcassistant.Guard.run("commissions: war", () -> war(level, v, day));
        com.jrpetty.mcassistant.Guard.run("commissions: council", () -> council(level, v, day));
        com.jrpetty.mcassistant.Guard.run("commissions: firms", () -> firms(level, v, day, new Look(), Long.MAX_VALUE));
        com.jrpetty.mcassistant.Guard.run("commissions: folk", () -> folk(level, v, day, new Look(), Integer.MAX_VALUE, Long.MAX_VALUE));
        Accounts.dirty();
    }

    /** [work97] One town's look at what is wanted, part done: which part is next, the folk asked so far, the orders put in. */
    static final class Look {
        int part, placed, firmsAsked;
        final java.util.Set<UUID> asked = new java.util.HashSet<>();
    }

    private static final Map<UUID, Look> LOOKS = new java.util.concurrent.ConcurrentHashMap<>();
    /** [work97] Folk who ask the makers their prices in one go. */
    static final int ASKING = 4;
    /** [benches490] ...and how long they may be about it: past this the next is asked for a round on (a price asked of every maker in a city of three
     *  hundred was a fiftieth of a second, and four in one go a twelfth). */
    static final long ASKING_FOR = 8_000_000L;

    /** [work97] The day's look to be taken, a part at a time ({@link #more}). */
    static void begin(UUID town) {
        LOOKS.put(town, new Look());
    }

    /**
     * [work97] The next part of the day's look: the war's orders, the council's, the firms', then the folk's, four customers at a
     * time. A town of two hundred asked every maker in it for a price on behalf of everybody with six coins, all in the one tick,
     * once a day: two thirds of a second with the whole game stood still.
     */
    static void more(ServerLevel level, Villages.Village v, long day) {
        UUID id = v.id();
        Look k = LOOKS.get(id);
        if (k == null) return;
        if (Villages.folkOf(id).size() < 4) { LOOKS.remove(id); return; }
        switch (k.part++) {
            case 0 -> {
                if (Commissions.hasBook(id)) Commissions.siegeDamage(level, v, day);
                com.jrpetty.mcassistant.Guard.run("commissions: war", () -> war(level, v, day));
            }
            case 1 -> com.jrpetty.mcassistant.Guard.run("commissions: council", () -> council(level, v, day));
            case 2 -> com.jrpetty.mcassistant.Guard.run("commissions: firms", () -> {
                if (!firms(level, v, day, k, System.nanoTime() + ASKING_FOR)) k.part--;      // [benches490] the rest of them next round
            });
            default -> com.jrpetty.mcassistant.Guard.run("commissions: folk", () -> {
                if (folk(level, v, day, k, ASKING, System.nanoTime() + ASKING_FOR)) LOOKS.remove(id);
            });
        }
        if (k.part > 200) LOOKS.remove(id);
        Accounts.dirty();
    }

    /** [watch89] What folk and firms order that is made of iron. */
    static final java.util.Set<Item> IRONWORK = java.util.Set.of(Items.IRON_HOE, Items.IRON_AXE, Items.IRON_PICKAXE, Items.LANTERN);

    /** [watch89] Has this customer an order for one of these in already, and not had it? */
    static boolean waitingFor(UUID village, String payerId, Item it) {
        for (CompoundTag j : Commissions.jobs(village)) {
            String s = j.getString("status");
            if ((s.equals("open") || s.equals("board") || s.equals("ready")) && j.getString("payerId").equals(payerId)
                && Commissions.item(j.getString("item")) == it) return true;
        }
        return false;
    }

    static int openFrom(UUID village, Payer payer) {
        int n = 0;
        for (CompoundTag j : Commissions.jobs(village)) {
            String s = j.getString("status");
            if (j.getInt("parent") == 0 && j.getString("payer").equals(payer.name()) && (s.equals("open") || s.equals("board") || s.equals("ready"))) n++;
        }
        return n;
    }

    /** The maker a customer of the town picks: the dearer the price and the worse the name, the less it likes it. */
    @Nullable
    static Quote choose(ServerLevel level, UUID village, Ask a, @Nullable String notMaker) {
        Quote best = null;
        double score = Double.MAX_VALUE;
        for (Quote q : Commissions.quotes(level, village, a)) {
            if (!q.ok || q.maker.key().equals(notMaker)) continue;
            double s = q.total * (1.3 - q.reputation / 200.0) + q.days * 2;
            if (s < score) { score = s; best = q; }
        }
        return best;
    }

    // ------------------------------------------------------------------ folk

    static final Item[] FURNITURE = { Items.CHEST, Items.BARREL, Items.BOOKSHELF, Items.LANTERN, Items.FLOWER_POT, Items.PAINTING };

    /** The folk's orders, {@code most} customers asking prices at the most; true when everybody has been asked, or two have ordered. */
    static boolean folk(ServerLevel level, Villages.Village v, long day, Look look, int most, long till) {
        UUID id = v.id();
        if (openFrom(id, Payer.FOLK) >= MOST_OPEN) return true;
        List<VillageFolkEntity> folk = new ArrayList<>();
        for (AssistantEntity a : Villages.folkOf(id)) if (a instanceof VillageFolkEntity f && f.isAlive() && !f.isBaby() && f.purse() >= 6) folk.add(f);
        folk.sort(Comparator.comparingInt(f -> -f.purse()));
        int asking = 0;
        for (VillageFolkEntity f : folk) {
            if (look.placed >= 2) return true;
            if (look.asked.contains(f.getUUID())) continue;
            if (asking >= most || asking > 0 && System.nanoTime() > till) return false;
            look.asked.add(f.getUUID());
            String who = "folk/" + f.getUUID();
            if (!due(id, who, day, FOLK_EVERY)) continue;
            Ask a = want(level, id, f, day);
            if (a == null) continue;
            a.payer = Payer.FOLK;
            a.payerId = f.getUUID().toString();
            a.payerName = f.displayNameCap();
            asking++;
            Quote q = choose(level, id, a, "folk:" + f.getUUID());
            if (q == null || f.purse() < q.total * 2) continue;           // it spends what it can spare twice over
            did(id, who, day);
            Commissions.Result r = Commissions.place(level, q, null);
            if (!r.ok()) continue;
            look.placed++;
            // Some go on the board a day first, for a player crafter, while a player is about the town.
            CompoundTag j = Commissions.job(id, r.n());
            if (j != null && q.parts.isEmpty() && playerAbout(level, v) && level.getRandom().nextInt(3) == 0) {
                j.putString("status", "board");
                j.putString("maker", "town:crafters");
                j.putString("makerName", "the board");
            }
        }
        return true;
    }

    static boolean playerAbout(ServerLevel level, Villages.Village v) {
        for (net.minecraft.server.level.ServerPlayer p : level.players()) {
            Villages.Village near = Villages.nearest(level, p.blockPosition(), 200);
            if (near != null && near.id().equals(v.id())) return true;
        }
        return false;
    }

    /** What this folk would order now, or null: a ring when just married, a better tool, something for its home. */
    @Nullable
    static Ask want(ServerLevel level, UUID village, VillageFolkEntity f, long day) {
        Ask a = new Ask();
        a.delivery = Delivery.SELF;
        AssistantEntity.StationTask t = f.stationTask();
        Item tool = switch (t) {
            case FARM -> Items.IRON_HOE;
            case WOOD -> Items.IRON_AXE;
            case MINE, CAVE -> Items.IRON_PICKAXE;
            case FISH -> Items.FISHING_ROD;
            default -> null;
        };
        Villages.Village v = Villages.get(village);
        boolean noIron = v != null && WatchKit.ironShort(level, v);            // [watch89]
        if (tool != null && !(noIron && IRONWORK.contains(tool)) && f.countCarried(s -> s.is(tool) || s.is(Items.DIAMOND_PICKAXE) || s.is(Items.DIAMOND_AXE)) == 0
                && Math.floorMod(f.getUUID().hashCode() + (int) day, 3) == 0) {
            a.item = tool;
            return a;
        }
        if (Homes.homeOf(f) != null && f.comforts() < 4) {
            a.item = FURNITURE[Math.floorMod(f.getUUID().hashCode() + (int) (day / FOLK_EVERY), FURNITURE.length)];
            if (noIron && IRONWORK.contains(a.item)) a.item = Items.BARREL;
            a.delivery = Delivery.HOME;
            return a;
        }
        return null;
    }

    /** [families] Just married (Families.wed): a ring from the smith for the one it married, if its purse runs to it. */
    public static void wed(UUID village, UUID who) {
        net.minecraft.server.MinecraftServer s = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
        Villages.Village v = Villages.get(village);
        if (s == null || v == null) return;
        ServerLevel level = s.getLevel(v.dim());
        VillageFolkEntity f = level == null ? null : Commissions.findFolk(village, who.toString());
        if (f != null) married(level, village, f);
    }

    static void married(ServerLevel level, UUID village, VillageFolkEntity f) {
        Item ring = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(
            com.jrpetty.mcassistant.McAssistantMod.MODID, "heirloom_ring"));
        if (ring == Items.AIR) return;
        Ask a = new Ask();
        a.item = ring;
        a.payer = Payer.FOLK;
        a.payerId = f.getUUID().toString();
        a.payerName = f.displayNameCap();
        a.delivery = Delivery.SELF;
        Quote q = choose(level, village, a, null);
        if (q != null && f.purse() >= q.total + 4) Commissions.place(level, q, null);
    }

    // ------------------------------------------------------------------ the dead

    /** A coffin: a chest of timber from the carpenter (the game has no coffin of its own; a chest is the shape of one). */
    static final Item COFFIN = Items.CHEST;

    /**
     * [commissions] A death in the town (VillageFolkEntity.die), before its purse goes to its heir: a coffin from the carpenter
     * for one the yard will take (not the sea's, not the cairn's), rushed for the funeral. Its partner or child pays out of
     * its own purse; failing them, or if they can't run to it, the treasury (a pauper's coffin).
     * The coffin goes into the ground with it.
     */
    public static void died(ServerLevel level, VillageFolkEntity dead) {
        UUID id = dead.ownerId();
        if (id == null || dead.isShowcase() || (TownWays.settled(level, id) && Beliefs.burial(id) != Beliefs.Burial.YARD)) return;   // as Beliefs.died has it
        Ask a = new Ask();
        a.item = COFFIN;
        a.rush = true;
        a.delivery = Delivery.GRAVE;
        a.forWhom = dead.displayNameCap();
        VillageFolkEntity heir = Businesses.heirOf(id, dead);
        Quote q = null;
        if (heir != null) {
            a.payer = Payer.FOLK;
            a.payerId = heir.getUUID().toString();
            a.payerName = heir.displayNameCap();
            q = Commissions.pick(level, id, a, null);
            if (q != null && heir.purse() < q.total + 2) q = null;      // the whole of it, and a little over, or the parish
        }
        if (q == null) {
            a.payer = Payer.TOWN;
            a.payerId = id.toString();
            a.payerName = "the parish";
            q = Commissions.pick(level, id, a, null);
            if (q != null && Businesses.treasuryPence(id) < q.total * 300L) q = null;   // a treasury that can spare it, else a shroud
        }
        if (q != null) Commissions.place(level, q, null);
    }

    /** Tests: a coffin for this one, as the death would order it. */
    public static void diedForTests(ServerLevel level, VillageFolkEntity dead) {
        died(level, dead);
    }

    // ------------------------------------------------------------------ firms

    /** The firms' orders: one placed a day, four asking a price at the most; true when they are done with for the day. */
    static boolean firms(ServerLevel level, Villages.Village v, long day, Look look, long till) {
        UUID id = v.id();
        int asked = look.firmsAsked;
        for (Business b : Businesses.all(id)) {
            if (look.firmsAsked >= ASKING) return true;                    // [work97] the rest tomorrow
            if (look.firmsAsked > asked && System.nanoTime() > till) return false;
            if (!b.open || b.mirror() || b.town() || b.till < 3000) continue;
            String who = "firm/" + b.id;
            if (!due(id, who, day, FIRM_EVERY)) continue;
            Item it = switch (b.type) {
                case TAVERN, BREWERY, INN -> Items.BARREL;
                case SHOP -> Items.CHEST;
                case FARM -> Items.IRON_HOE;
                case WOODLOT -> Items.IRON_AXE;
                case MINE -> Items.IRON_PICKAXE;
                case FISHERY -> Items.FISHING_ROD;
                case CAFE, RESTAURANT, BAKERY -> Items.SMOKER;
                default -> null;
            };
            if (it == null) continue;
            // [watch89] Nobody orders a second while it waits on the first, nor a thing of iron while the town has none to spare.
            if (IRONWORK.contains(it) && WatchKit.ironShort(level, v) || waitingFor(id, b.id, it)) continue;
            did(id, who, day);
            Ask a = new Ask();
            a.item = it;
            a.count = it == Items.BARREL || it == Items.CHEST ? 2 : 1;
            a.payer = Payer.FIRM;
            a.payerId = b.id;
            a.payerName = b.name;
            a.delivery = Delivery.STORES;
            look.firmsAsked++;
            Quote q = choose(level, id, a, "firm:" + b.id);
            if (q == null || b.till < q.total * 300L) continue;           // a till three times the price
            if (Commissions.place(level, q, null).ok()) return true;
        }
        return true;
    }

    // ------------------------------------------------------------------ the council

    /** The council's round of public works: lanterns for the streets, benches (stairs, as the square has them), pots, torches, a statue's stone. */
    static final Item[] WORKS = { Items.LANTERN, Items.OAK_STAIRS, Items.FLOWER_POT, Items.TORCH, Items.CHISELED_STONE_BRICKS };
    static final int[] WORK_COUNTS = { 8, 6, 6, 32, 12 };

    static void council(ServerLevel level, Villages.Village v, long day) {
        UUID id = v.id();
        if (Villages.ageOf(id).ordinal() < Villages.Age.STONE.ordinal()) return;
        if (!due(id, "council", day, TOWN_EVERY) || openFrom(id, Payer.TOWN) > 0) return;
        if (Businesses.treasuryPence(id) < 200 * 100L) return;
        did(id, "council", day);
        int k = (int) Math.floorMod(day / TOWN_EVERY, WORKS.length);
        Ask a = new Ask();
        a.item = TownWood.item(level, v, WORKS[k]);                       // [organic3] benches of the wood the town has, not oak bought in
        a.count = WORK_COUNTS[k];
        a.payer = Payer.TOWN;
        a.payerId = id.toString();
        a.payerName = "the council";
        a.delivery = Delivery.STORES;
        Quote q = choose(level, id, a, null);
        if (q == null || Businesses.treasuryPence(id) < q.total * 400L) return;
        Commissions.place(level, q, null);
    }

    // ------------------------------------------------------------------ the war

    static void war(ServerLevel level, Villages.Village v, long day) {
        UUID id = v.id();
        if (Wars.enemies(id).isEmpty() || openFrom(id, Payer.WAR) > 1) return;
        if (!due(id, "war", day, 2) || Businesses.treasuryPence(id) < 150 * 100L) return;
        did(id, "war", day);
        List<Ask> asks = new ArrayList<>();
        if (Market.stock(level, id, s -> s.is(Items.ARROW)) < 64) asks.add(warAsk(id, Items.ARROW, 64));
        if (Market.stock(level, id, s -> s.is(Items.IRON_SWORD)) < 4) asks.add(warAsk(id, Items.IRON_SWORD, 4));
        if (Market.stock(level, id, s -> s.is(Items.SHIELD)) < 2) asks.add(warAsk(id, Items.SHIELD, 4));
        if (Market.stock(level, id, s -> s.is(Items.IRON_CHESTPLATE)) < 1 && Businesses.treasuryPence(id) >= 300 * 100L) asks.add(warAsk(id, Items.IRON_CHESTPLATE, 2));
        // An engine the town's own siege works can't run to (its stores short of the makings): ordered in, the makings bought.
        Item ram = com.jrpetty.mcassistant.entity.siege.SiegeRegistry.engineItem(com.jrpetty.mcassistant.village.SiegeSpec.Engine.RAM);
        if (Businesses.treasuryPence(id) >= 400 * 100L && Market.stock(level, id, s -> s.is(ram)) + Commissions.onOrder(id, ram) == 0
                && Market.stock(level, id, s -> s.is(net.minecraft.tags.ItemTags.LOGS)) < 24) asks.add(warAsk(id, ram, 1));
        for (Ask a : asks) {
            Quote q = choose(level, id, a, null);
            if (q != null && Businesses.treasuryPence(id) >= q.total * 200L) Commissions.place(level, q, null);
        }
    }

    static Ask warAsk(UUID village, Item it, int n) {
        Ask a = new Ask();
        a.item = it;
        a.count = n;
        a.payer = Payer.WAR;
        a.payerId = village.toString();
        a.payerName = "the war council";
        a.delivery = Delivery.STORES;
        return a;
    }

    /** Tests: the day's look now. */
    public static void dayForTests(ServerLevel level, Villages.Village v, long day) {
        day(level, v, day);
    }

    /** Tests: this folk orders one of this as the folk do (the maker it likes best, if it can spare the price twice over); the job's number, or 0. */
    public static int orderForTests(ServerLevel level, VillageFolkEntity f, Item it, boolean board) {
        UUID id = f.ownerId();
        Ask a = new Ask();
        a.item = it;
        a.payer = Payer.FOLK;
        a.payerId = f.getUUID().toString();
        a.payerName = f.displayNameCap();
        a.delivery = Delivery.SELF;
        Quote q = choose(level, id, a, "folk:" + f.getUUID());
        if (q == null || f.purse() < q.total * 2) return 0;
        Commissions.Result r = Commissions.place(level, q, null);
        if (!r.ok()) return 0;
        if (board) {
            CompoundTag j = Commissions.job(id, r.n());
            j.putString("status", "board");
            j.putString("maker", "town:crafters");
            j.putString("makerName", "the board");
        }
        return r.n();
    }

    /** Tests: this folk's want now. */
    @Nullable
    public static Item wantForTests(ServerLevel level, VillageFolkEntity f, long day) {
        Ask a = want(level, f.ownerId(), f, day);
        return a == null ? null : a.item;
    }

}
