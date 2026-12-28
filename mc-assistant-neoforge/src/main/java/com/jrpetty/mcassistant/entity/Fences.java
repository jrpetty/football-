package com.jrpetty.mcassistant.entity;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;

/**
 * [wpd] A fence, and the black market behind it: where stolen goods go to become coin, and how the watch follows them.
 *
 * <ul>
 * <li><b>The fence.</b> One at a time in a town of thirty or more: a grown folk who cares for money and little for
 *     honesty (Mischief.honesty), not the elder, not the watch. Nobody is appointed; it is simply who would.</li>
 * <li><b>Buying in.</b> Each morning a folk holding stolen goods (the case's mark on them: Mischief) and not honest enough
 *     to hand them back sells them to the fence for a third of what they are worth, out of the fence's purse into its
 *     own. The goods keep their mark: what was stolen stays stolen.</li>
 * <li><b>Selling on.</b> The fence sells to folk of easy conscience at three fifths of the market's price, quietly; more
 *     of it, and sooner, when the thing is scarce (the price index well up) or the town is at war. Buying from a fence is a
 *     crime (handling stolen goods): an honest folk who sees the deal (within sight) remembers it, and tells the watch.</li>
 * <li><b>The trace.</b> Every deal is in the fence's ledger (the town's books, not the paper's: no black-market price shows
 *     anywhere official). When the watch's inquiry finds a case's goods on somebody (Inquiry.search), it asks how they got
 *     there, and the ledger answers: the buyer, the fence, the thief. The fence is known to the watch from then on.</li>
 * <li><b>A player</b> is offered goods ("No questions asked?") only once it has seen the fence deal with its own eyes,
 *     or a folk who trusts it (a close friend who has bought there) has put a word in. It buys in the talk, at the fence's
 *     price; if an honest folk sees, it is on the player's record as handling stolen goods (Witness, the watch).</li>
 * </ul>
 * Without going too far: one fence, no gangs, nothing organised.
 */
public final class Fences {

    private Fences() {}

    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();

    /** The smallest town with a fence; honesty under this to be one, and to buy from one; buying-in price, selling price. */
    static final int TOWN = 30, FENCE_HONESTY = 40, BUYER_HONESTY = 45, KEEPS_HONESTY = 50;
    static final double BUYS_AT = 1.0 / 3, SELLS_AT = 0.6;

    static CompoundTag book(UUID village) {
        return Accounts.sub(Accounts.town(village), "fence");
    }

    // ------------------------------------------------------------------ the fence

    /** The town's fence now, or null (too small a town, or nobody who would). */
    @Nullable
    public static VillageFolkEntity fenceOf(UUID village) {
        if (Villages.headcount(village) < TOWN) return null;
        CompoundTag b = book(village);
        if (b.hasUUID("who")) {
            VillageFolkEntity f = Homes.loaded(village, b.getUUID("who"));
            if (f != null && f.isAlive() && (would(village, f) || b.getBoolean("pinned"))) return f;
        }
        VillageFolkEntity best = null;
        int bestScore = Integer.MIN_VALUE;
        for (AssistantEntity a : Villages.folkOf(village)) {
            if (!(a instanceof VillageFolkEntity f) || !would(village, f)) continue;
            int s = Values.weight(f, Values.Value.WEALTH) - Mischief.honesty(f);
            if (s > bestScore) { bestScore = s; best = f; }
        }
        if (best != null && (!b.hasUUID("who") || !b.getUUID("who").equals(best.getUUID()))) {
            b.putUUID("who", best.getUUID());
            b.putString("name", best.displayNameCap());
            b.remove("known");
            Accounts.dirty();
        }
        return best;
    }

    /** Would this folk fence: grown, caring for money (forty or more), honest under forty, not the elder or the watch. */
    static boolean would(UUID village, VillageFolkEntity f) {
        if (f.isBaby() || !f.isAlive() || f.isElder() || f.isShowcase() || f.isHired()) return false;
        if (f.stationTask() == AssistantEntity.StationTask.GUARD) return false;
        return Mischief.honesty(f) < FENCE_HONESTY && Values.weight(f, Values.Value.WEALTH) >= 40;
    }

    /** Is this folk the town's fence? */
    public static boolean isFence(VillageFolkEntity f) {
        UUID v = f.ownerId();
        if (v == null) return false;
        CompoundTag b = book(v);
        return b.hasUUID("who") && b.getUUID("who").equals(f.getUUID());
    }

    // ------------------------------------------------------------------ the morning

    /** The fence's day: stolen goods bought in from those who hold them, and sold on to those who will buy. */
    public static void morning(ServerLevel level, Villages.Village v, long day) {
        UUID id = v.id();
        VillageFolkEntity fence = fenceOf(id);
        if (fence == null) return;
        CompoundTag b = book(id);
        if (b.getLong("day") == day) return;
        b.putLong("day", day);
        buyIn(level, id, fence, day);
        sellOn(level, id, fence, day);
        Accounts.dirty();
    }

    /** What the fence is offered: each folk with stolen goods it will not hand back sells them at a third of their worth. */
    static void buyIn(ServerLevel level, UUID village, VillageFolkEntity fence, long day) {
        for (AssistantEntity a : Villages.folkOf(village)) {
            if (!(a instanceof VillageFolkEntity f) || f == fence || f.isBaby() || !f.isAlive()) continue;
            if (Mischief.honesty(f) >= KEEPS_HONESTY) continue;
            for (ItemStack s : List.copyOf(f.getInventoryItems())) {
                int caseId = Crime.stolenCase(s);
                if (s.isEmpty() || caseId <= 0 || s.is(com.jrpetty.mcassistant.McAssistantMod.FORGED_COIN.get())) continue;
                int pay = (int) Math.max(1, Math.round(Prices.of(s) * BUYS_AT));
                if (fence.purse() < pay) return;
                ItemStack lot = s.copy();
                int took = f.removeMatching(x -> x.is(lot.getItem()) && Crime.stolenCase(x) == caseId, lot.getCount());
                if (took <= 0) continue;
                lot.setCount(took);
                if (!fence.spend(pay)) {
                    f.insertItem(lot);
                    return;
                }
                f.earn(pay);
                ItemStack left = fence.insertItem(lot);
                if (!left.isEmpty()) Crafts.store(level, Villages.get(village), left);   // a fence with full pockets: the rest hidden in the stores
                deal(village, "in", caseId, f.getUUID(), f.displayNameCap(), fence.getUUID(), fence.displayNameCap(), lot, pay, day);
                f.brain("sold " + took + " " + itemName(lot) + " to " + fence.displayNameCap() + " for " + pay + "c, no questions asked");
                fence.brain("bought " + took + " " + itemName(lot) + " off " + f.displayNameCap() + " for " + pay + "c");
            }
        }
    }

    /** What the fence sells on: to folk of easy conscience, at three fifths of the market, more when the thing is scarce. */
    static void sellOn(ServerLevel level, UUID village, VillageFolkEntity fence, long day) {
        boolean war = Wars.footing(village) == Wars.Footing.WAR;
        Random rnd = new Random(Campaigns.seed(fence.getUUID(), day));   // [health380] (hash and day added, the first toss came up the same for years: one fence never sold)
        int sold = 0;
        for (ItemStack s : List.copyOf(fence.getInventoryItems())) {
            int caseId = Crime.stolenCase(s);
            if (s.isEmpty() || caseId <= 0) continue;
            double scarce = PriceIndex.factor(village, s.copyWithCount(1));
            int most = war || scarce >= 1.5 ? 2 : 1;
            if (sold >= most || (!war && scarce < 1.5 && rnd.nextInt(2) == 0)) continue;
            int price = (int) Math.max(1, Math.round(Market.askEach(level, village, s.copyWithCount(1)) * s.getCount() * SELLS_AT));
            VillageFolkEntity buyer = buyerFor(village, fence, caseId, price);
            if (buyer == null) continue;
            ItemStack lot = s.copy();
            int took = fence.removeMatching(x -> x.is(lot.getItem()) && Crime.stolenCase(x) == caseId, lot.getCount());
            if (took <= 0) continue;
            lot.setCount(took);
            if (!buyer.spend(price)) {
                fence.insertItem(lot);
                continue;
            }
            fence.earn(price);
            buyer.insertItem(lot);
            sold++;
            deal(village, "out", caseId, fence.getUUID(), fence.displayNameCap(), buyer.getUUID(), buyer.displayNameCap(), lot, price, day);
            buyer.brain("bought " + took + " " + itemName(lot) + " off " + fence.displayNameCap() + " for " + price + "c: cheap, and best not asked about");
            witnessed(level, village, fence, buyer, null, lot, day);
        }
    }

    /** One of easy conscience with the coin, not the thief of that case and not the fence. */
    @Nullable
    static VillageFolkEntity buyerFor(UUID village, VillageFolkEntity fence, int caseId, int price) {
        UUID thief = thiefOf(village, caseId);
        for (AssistantEntity a : Villages.folkOf(village)) {
            if (!(a instanceof VillageFolkEntity f) || f == fence || f.isBaby() || !f.isAlive() || f.getUUID().equals(thief)) continue;
            if (Mischief.honesty(f) >= BUYER_HONESTY || f.purse() < price + 2) continue;
            return f;
        }
        return null;
    }

    /** An honest folk who sees a deal (within sight of the fence) remembers it and tells the watch: the fence is known. */
    static void witnessed(ServerLevel level, UUID village, VillageFolkEntity fence, @Nullable VillageFolkEntity buyer, @Nullable Player player, ItemStack lot, long day) {
        String who = buyer != null ? buyer.displayNameCap() : player != null ? player.getName().getString() : "somebody";
        for (VillageFolkEntity w : level.getEntitiesOfClass(VillageFolkEntity.class, fence.getBoundingBox().inflate(Witness.SIGHT),
                x -> x != fence && x != buyer && x.isAlive() && !x.isBaby() && !x.isSleeping() && x.hasLineOfSight(fence))) {
            if (Mischief.honesty(w) < 60) continue;
            w.persona().remember(day, "I saw " + who + " buy " + itemName(lot) + " off " + fence.displayNameCap() + ", no questions asked", 3);
            w.brain("saw " + who + " buying off " + fence.displayNameCap() + ": told the watch");
            CompoundTag b = book(village);
            b.putBoolean("known", true);
            Accounts.add(b, "reported", 1);
            if (player != null) {
                Witness.seen(level, player, Witness.Kind.HANDLED, itemName(lot), fence, -6);
                Accounts.add(Accounts.sub(b, "handlers"), player.getUUID().toString(), 1);
            }
            Accounts.dirty();
            return;
        }
        // Nobody honest saw: a player standing by has seen how the fence deals, and may be offered goods itself.
        if (buyer != null) {
            for (Player p : level.players()) {
                if (p.distanceToSqr(fence) <= Witness.SIGHT * Witness.SIGHT && p.hasLineOfSight(fence)) {
                    Accounts.sub(book(village), "seen").putLong(p.getUUID().toString(), day);
                    Accounts.dirty();
                }
            }
        }
    }

    // ------------------------------------------------------------------ the ledger and the trace

    static void deal(UUID village, String way, int caseId, UUID from, String fromName, UUID to, String toName, ItemStack lot, int coins, long day) {
        CompoundTag d = new CompoundTag();
        d.putString("way", way);
        d.putInt("case", caseId);
        d.putUUID("from", from);
        d.putString("fromName", fromName);
        d.putUUID("to", to);
        d.putString("toName", toName);
        d.putString("item", BuiltInRegistries.ITEM.getKey(lot.getItem()).toString());
        d.putInt("n", lot.getCount());
        d.putInt("coins", coins);
        d.putLong("day", day);
        ListTag l = book(village).getList("ledger", Tag.TAG_COMPOUND);
        l.add(d);
        while (l.size() > 64) l.remove(0);
        book(village).put("ledger", l);
        Accounts.dirty();
        LOG.info("[MCA-FENCE] {}: {} {} {} {} ({}c, case {})", Villages.name(village), fromName, way.equals("in") ? "sold to the fence" : "the fence sold to", toName,
            lot.getCount() + " " + itemName(lot), coins, caseId);
    }

    /** Who sold a case's goods to the fence (the thief, as the ledger has it), or null. */
    @Nullable
    static UUID thiefOf(UUID village, int caseId) {
        for (Tag x : book(village).getList("ledger", Tag.TAG_COMPOUND)) {
            CompoundTag d = (CompoundTag) x;
            if (d.getInt("case") == caseId && d.getString("way").equals("in")) return d.getUUID("from");
        }
        return null;
    }

    /**
     * The watch found a case's goods on somebody (Inquiry.search): how they got there, as the fence's ledger tells it, in
     * words for the case's clues; the fence known to the watch from then on. Empty when the goods never went through a fence.
     */
    public static List<String> trace(UUID village, int caseId, UUID holder) {
        List<String> out = new ArrayList<>();
        String bought = null, sold = null;
        for (Tag x : book(village).getList("ledger", Tag.TAG_COMPOUND)) {
            CompoundTag d = (CompoundTag) x;
            if (d.getInt("case") != caseId) continue;
            if (d.getString("way").equals("out") && d.getUUID("to").equals(holder)) bought = d.getString("toName") + " bought it off " + d.getString("fromName") + " for " + d.getInt("coins") + "c on day " + d.getLong("day");
            if (d.getString("way").equals("in")) sold = d.getString("fromName") + " had sold it to " + d.getString("toName") + " for " + d.getInt("coins") + "c on day " + d.getLong("day");
        }
        if (bought != null) out.add(bought);
        if (sold != null) out.add(sold);
        if (!out.isEmpty()) {
            CompoundTag b = book(village);
            b.putBoolean("known", true);
            Accounts.add(b, "traced", 1);
            Accounts.dirty();
        }
        return out;
    }

    /** The thief a trace names, for the inquiry's suspect (the one who sold the case's goods to the fence), or null. */
    @Nullable
    public static UUID tracedThief(UUID village, int caseId) {
        return thiefOf(village, caseId);
    }

    /** The thief's name as the ledger has it. */
    public static String tracedThiefName(UUID village, int caseId) {
        for (Tag x : book(village).getList("ledger", Tag.TAG_COMPOUND)) {
            CompoundTag d = (CompoundTag) x;
            if (d.getInt("case") == caseId && d.getString("way").equals("in")) return d.getString("fromName");
        }
        return "";
    }

    /** Is the town's fence known to the watch (a deal reported, or a trace)? */
    public static boolean known(UUID village) {
        return book(village).getBoolean("known");
    }

    // ------------------------------------------------------------------ a player and the fence

    /** May the fence offer this player goods: it saw a deal with its own eyes, or a close friend who buys there spoke for it. */
    public static boolean trusts(UUID village, VillageFolkEntity fence, Player p) {
        CompoundTag b = book(village);
        if (b.getCompound("seen").contains(p.getUUID().toString())) return true;
        for (Tag x : b.getList("ledger", Tag.TAG_COMPOUND)) {
            CompoundTag d = (CompoundTag) x;
            if (!d.getString("way").equals("out")) continue;
            VillageFolkEntity buyer = Homes.loaded(village, d.getUUID("to"));
            if (buyer != null && buyer.persona().rolled() && buyer.persona().affinity(p.getUUID()) >= Social.CLOSE) return true;
        }
        return false;
    }

    /** The fence's best piece and its price for a player, or null. */
    @Nullable
    static Object[] offer(ServerLevel level, UUID village, VillageFolkEntity fence) {
        for (ItemStack s : fence.getInventoryItems()) {
            if (s.isEmpty() || Crime.stolenCase(s) <= 0) continue;
            int price = (int) Math.max(1, Math.round(Market.askEach(level, village, s.copyWithCount(1)) * s.getCount() * SELLS_AT));
            return new Object[]{ s, price };
        }
        return null;
    }

    /** The talk with a fence: "Anything going cheap?" and "I'll take it." Null when the words are not that, or this is no fence. */
    @Nullable
    public static String talk(VillageFolkEntity f, Player p, String lower) {
        if (!isFence(f) || !(f.level() instanceof ServerLevel level)) return null;
        boolean asks = lower.contains("going cheap") || lower.contains("no questions");
        boolean takes = lower.contains("i'll take it") || lower.contains("i will take it");
        if (!asks && !takes) return null;
        UUID village = f.ownerId();
        long day = level.getDayTime() / 24000L;
        Random r = new Random(f.getUUID().hashCode() + day);
        if (!trusts(village, f, p)) {
            String[] no = { "Cheap? Try the market.", "I don't know what you mean.", "Going cheap? My patience, maybe.", "I sell nothing. Ask at the stores.",
                "You've the wrong idea about me.", "Never seen you before. Let's keep it that way." };
            return no[r.nextInt(no.length)];
        }
        Object[] o = offer(level, village, f);
        if (o == null) {
            String[] none = { "Nothing just now. Come back another day.", "Dry week. Nothing going.", "Cupboard's bare, friend.",
                "Not a thing. The watch has been busy.", "Ask me next week.", "Nothing that would interest you." };
            return none[r.nextInt(none.length)];
        }
        ItemStack s = (ItemStack) o[0];
        int price = (int) o[1];
        if (asks) {
            String what = s.getCount() + " " + itemName(s);
            String[] say = { what + ". " + price + "c. No questions asked.", "I could let you have " + what + " for " + price + "c. Where it came from is my business.",
                what + ", " + price + "c. Cheaper than the market, and quieter.", "Keep your voice down. " + what + ", " + price + "c.",
                price + "c for " + what + ". Take it or don't.", what + ". Fell off a cart. " + price + "c." };
            return say[r.nextInt(say.length)] + " (Say \"I'll take it\".)";
        }
        if (!(p instanceof ServerPlayer sp)) return null;
        int paid = PropertyBook.pay(sp, village, price, PlayerFinance.Cat.HELD, "goods off " + f.displayNameCap(), true);
        if (paid <= 0) return "Come back when you've " + price + "c.";
        // Out of the treasury where PropertyBook put it, into the fence's purse.
        f.earn((int) (Businesses.fromTreasury(village, paid * 100L) / 100));
        int caseId = Crime.stolenCase(s);
        ItemStack lot = s.copy();
        f.removeMatching(x -> x.is(lot.getItem()) && Crime.stolenCase(x) == caseId, lot.getCount());
        ItemStack handed = lot.copy();                                      // add() empties the stack it is given
        if (!sp.getInventory().add(handed)) sp.drop(handed, false);
        deal(village, "out", caseId, f.getUUID(), f.displayNameCap(), p.getUUID(), p.getName().getString(), lot, paid, day);
        witnessed(level, village, f, null, p, lot, day);
        return "Pleasure. You didn't get it from me.";
    }

    static String itemName(ItemStack s) {
        return s.getHoverName().getString().toLowerCase(java.util.Locale.ROOT);
    }

    // ------------------------------------------------------------------ tests

    public static void morningForTests(ServerLevel level, Villages.Village v) {
        book(v.id()).remove("day");
        morning(level, v, level.getDayTime() / 24000L);
    }

    public static List<String> ledgerForTests(UUID village) {
        List<String> out = new ArrayList<>();
        for (Tag x : book(village).getList("ledger", Tag.TAG_COMPOUND)) {
            CompoundTag d = (CompoundTag) x;
            out.add(d.getString("way") + "|" + d.getString("fromName") + "|" + d.getString("toName") + "|" + d.getInt("case") + "|" + d.getInt("coins"));
        }
        return out;
    }

    /** Tests: this stack marked as a case's stolen goods (as Mischief marks what it takes). */
    public static ItemStack stolenForTests(ItemStack s, int caseId) {
        Crime.mark(s, Crime.STOLEN, caseId);
        return s;
    }

    public static boolean knownForTests(UUID village) {
        return known(village);
    }

    public static void seenForTests(UUID village, UUID player, long day) {
        Accounts.sub(book(village), "seen").putLong(player.toString(), day);
        Accounts.dirty();
    }

    public static void fenceForTests(UUID village, VillageFolkEntity f) {
        book(village).putBoolean("pinned", true);
        book(village).putUUID("who", f.getUUID());
        book(village).putString("name", f.displayNameCap());
        Accounts.dirty();
    }
}
