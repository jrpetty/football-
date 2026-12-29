package com.jrpetty.mcassistant.entity;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * [firm95] A firm and the people in it: goods its owner made or gathered put on its shelves, what a hand gathers on a
 * firm's wages going to the firm that pays them, and what folk make of a job given and of the business of the player who
 * asks after trade.
 */
public final class FirmHands {

    private FirmHands() {}

    // ------------------------------------------------------------------ the owner's own goods

    /** Fit to go on a shelf as this ware: whole, the player's own, no shift's goods. */
    private static boolean fit(ItemStack x, String key) {
        return !x.isEmpty() && !Market.isCoin(x) && !x.isDamaged() && !Shifts.isShiftItem(x) && Stockroom.key(x).equals(key);
    }

    /** How many of this ware the player carries. */
    static int carried(ServerPlayer p, String key) {
        int n = 0;
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) if (fit(p.getInventory().getItem(i), key)) n += p.getInventory().getItem(i).getCount();
        return n;
    }

    /**
     * What the owner carries of a ware onto the firm's shelf: into the town's stores in the firm's name, as all its stock is,
     * at what such goods cost to make (its owner's capital, as if they had paid the firm that much in). "!" refused.
     */
    static String putIn(ServerLevel level, ServerPlayer p, Villages.Village v, Business b, String key) {
        UUID id = v.id();
        if (!b.ownedBy(p.getUUID())) return "!Only an owner stocks it out of their own pack.";
        BusinessTypes.BusinessType t = Enterprise.kindOf(id, b);
        if (t == null || !t.wares().contains(key)) return "!It doesn't sell that.";
        int have = carried(p, key);
        String name = Stockroom.plural(key).toLowerCase(Locale.ROOT);
        if (have <= 0) return "!You carry no " + name + " fit to sell.";
        long room = Businesses.room(id, b) - b.stockUnits();
        if (room <= 0) return "!Its room in the stores is full: sell some first, or take a warehouse.";
        int want = (int) Math.min(have, room), put = 0;
        long cost = 0;
        for (int i = 0; i < p.getInventory().getContainerSize() && put < want; i++) {
            ItemStack x = p.getInventory().getItem(i);
            if (!fit(x, key)) continue;
            int k = Math.min(x.getCount(), want - put);
            ItemStack one = x.copyWithCount(k);
            ItemStack left = Market.intoStores(level, id, one);
            int in = k - left.getCount();
            if (in <= 0) break;
            cost += Math.round(CostBook.of(x).total() * 100 * in);
            x.shrink(in);
            put += in;
        }
        p.getInventory().setChanged();
        if (put <= 0) return "!The stores are full: there's nowhere to keep them.";
        long day = Businesses.today(level);
        b.stock.computeIfAbsent(key, k -> new Business.Lot()).add(put, cost);
        b.today(day).capital += cost;
        b.allTime.capital += cost;
        b.note(day, p.getGameProfile().getName() + " put " + put + " " + name + " of their own on its shelves");
        Businesses.dirty();
        return put + " " + name + " on " + b.name + "'s shelves" + (put < have ? "; there's no room for the rest." : ".") + " Folk pay the firm, and the firm pays you: take your drawings under Money.";
    }

    // ------------------------------------------------------------------ on a firm's wages

    /** What a hand gathers on a firm's wages is the firm's, not the town's: into its stock, as a folk hand's is. */
    static void forTheFirm(ServerPlayer p, Shifts.Shift s, ItemStack st) {
        switch (s.role) {
            case FARM, WOOD, MINE, FISH -> { }
            default -> { return; }                                          // hauled, smelted or made of what was the town's already
        }
        if (WorkLife.commissioned(p) || !WorkLife.employee(p, s.village, s.role)) return;
        String e = PlayerJobs.job(p).getString("employer");
        if (!e.startsWith("firm:")) return;
        Business b = Businesses.of(s.village, e.substring(5));
        if (b != null && b.open && !b.town()) Enterprise.output(p.serverLevel(), s.village, b, st);
    }

    // ------------------------------------------------------------------ what folk make of it

    /** A folk taken on at a player's firm: it knows who gave it the work, and says so once. */
    static void tookOn(Business b, VillageFolkEntity f) {
        if (!f.persona().rolled() || f.level().isClientSide) return;
        for (Business.Stake s : b.owners) {
            if (s.holder() != Business.Holder.PLAYER || s.who() == null) continue;
            Witness.remembers(f, s.who(), s.name(), Witness.Kind.EMPLOYED, b.name);
            f.persona().feelFor(s.who(), s.name(), 5);
        }
        FolkTalk.speak(f, FolkTalk.pick(f.getRandom(),
            "Taken on at " + b.name + ". That's the rent seen to.",
            "I start at " + b.name + ". Somebody has to.",
            b.name + " wants me. First time I've been wanted all week.",
            "Work at " + b.name + ". I'll need to find my other boot.",
            "Got a place at " + b.name + ". My mother will want it in writing.",
            "Off to " + b.name + ", then. Wages and everything.",
            b.name + ". Regular hours. I'd forgotten there were any."));
    }

    /**
     * "How's business?", asked of a folk by a player who has one: what anybody can see of theirs from the street (its
     * shelves, its prices). Null for the usual answer: the player keeps none here, or this folk works at it.
     */
    @Nullable
    static String ofYours(ServerLevel level, UUID village, VillageFolkEntity f, Player p, @Nullable Business worksAt) {
        if (worksAt != null) return null;
        List<Business> yours = MyBusinesses.mine(village, p.getUUID());
        if (yours.isEmpty()) return null;
        Business b = yours.get(f.getRandom().nextInt(yours.size()));
        BusinessTypes.BusinessType t = Enterprise.kindOf(village, b);
        if (t == null || t.wares().isEmpty()) return FolkTalk.pick(f.getRandom(), "You'd know better than me. " + b.name + "'s yours.", "Me? I don't keep one. You do.");
        List<String> none = new ArrayList<>(), dear = new ArrayList<>(), cheap = new ArrayList<>();
        for (String k : t.wares()) {
            ItemStack one = Stockroom.sampleOf(k);
            if (one.isEmpty()) continue;
            String name = Stockroom.plural(k).toLowerCase(Locale.ROOT);
            Business.Lot lot = b.stock.get(k);
            if (lot == null || lot.qty <= 0) { none.add(name); continue; }
            double going = Market.askEach(level, village, one), price = Sellers.priceOf(level, village, b, one);
            if (price > going * 1.15) dear.add(name);
            else if (price < going * 0.9) cheap.add(name);
        }
        var r = f.getRandom();
        if (none.size() == t.wares().size()) return FolkTalk.pick(r,
            "At " + b.name + "? There's nothing on the shelves. Hard to do business with nothing.",
            "I looked in at " + b.name + ". Lovely shelves. Nothing on them.",
            "You'd sell more at " + b.name + " if you had something to sell.",
            b.name + "'s been bare since I last passed. I had coin on me, too.",
            "I'd have bought " + none.get(0) + " at " + b.name + ". There weren't any.",
            "Yours? Empty. I've seen fuller graves.");
        if (!dear.isEmpty()) return FolkTalk.pick(r,
            "Your " + dear.get(0) + " are dear. I'm only saying what the queue says.",
            "I priced the " + dear.get(0) + " at " + b.name + ". Then I went home.",
            "Folk like " + b.name + ". They'd like it more if the " + dear.get(0) + " cost less.",
            "You ask a fair bit for " + dear.get(0) + ". The stores ask less.",
            b.name + "? Good place. For " + dear.get(0) + " I'd want to be better paid.",
            "The " + dear.get(0) + " at yours. Is that the price, or the year?");
        if (!none.isEmpty()) return FolkTalk.pick(r,
            b.name + "'s doing all right. You're out of " + none.get(0) + ", though.",
            "I came by yours for " + none.get(0) + ". None. I took it well.",
            "Get some " + none.get(0) + " in at " + b.name + " and I'll stop complaining.",
            "Not bad, from the street. No " + none.get(0) + ", mind.",
            "They ask for " + none.get(0) + " at yours. They get told no.",
            "You want " + none.get(0) + " on those shelves. I would buy them. Probably.");
        if (!cheap.isEmpty()) return FolkTalk.pick(r,
            "Your " + cheap.get(0) + " are cheap. I'm not complaining. Don't tell anyone.",
            "At those prices for " + cheap.get(0) + "? " + b.name + "'ll never want for customers. Coin, maybe.",
            "I bought " + cheap.get(0) + " at the stores yesterday, and then I saw yours. I've not slept.",
            "You could ask more for " + cheap.get(0) + ". I didn't say that.",
            b.name + "'s the cheapest " + cheap.get(0) + " in town. Somebody had to be.",
            "The " + cheap.get(0) + " at yours are a bargain. Is something wrong with them?");
        return FolkTalk.pick(r,
            b.name + "? Full shelves, fair prices. I've nothing to say, and I tried.",
            "Yours looks well from the street. I look at it a lot.",
            "Folk speak of " + b.name + ". Not unkindly, for here.",
            "I've no business of my own. " + b.name + " will do me.",
            "You're asking me about " + b.name + "? It's you that has the books.",
            "Can't fault " + b.name + ". Give me a week.");
    }

    // ------------------------------------------------------------------ for tests

    public static String putInForTests(ServerPlayer p, Villages.Village v, Business b, String key) { return putIn(p.serverLevel(), p, v, b, key); }

    public static String moveInForTests(ServerPlayer p, UUID village, String premises, String firm) { return Premises.moveIn(p.serverLevel(), p, village, premises, firm); }

    public static String adviceForTests(ServerLevel level, UUID village, Business b) { return Enterprise.advice(village, b, Businesses.today(level)); }

    public static ItemStack sampleForTests(String key) { return Stockroom.sampleOf(key); }

    /** Which shop this folk keeps, by its key, or "". */
    public static String keepsForTests(VillageFolkEntity f) {
        PlayerShops.Shop s = ShopKeepers.shopOf(f);
        return s == null ? "" : s.key();
    }
}
