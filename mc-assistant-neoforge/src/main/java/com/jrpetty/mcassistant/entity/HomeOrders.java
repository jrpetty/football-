package com.jrpetty.mcassistant.entity;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

import com.jrpetty.mcassistant.McAssistantMod;
import com.jrpetty.mcassistant.village.Ledger;
import com.jrpetty.mcassistant.village.TalkWords;

/**
 * [carry106] Goods brought to a player: "bring 32 oak logs to my house", "deliver 64 cobblestone here", said to any folk of the town. Paid
 * for when it is ordered (the town's own price, and the carriage); a courier packs it at the storehouse, walks it over and puts it in the
 * player's hands, or in a chest at the door if nobody is in. The carriage is the courier's to keep.
 *
 * <p>Nothing is made and nothing is moved by itself: the goods leave the stores in the courier's pack. An order the stores turn out to be
 * short of is filled as far as it goes and the rest paid back; one nobody could deliver in {@link #KEPT} days is paid back whole. Orders
 * are kept in the town's own books (Ledger), one a player at a time.
 */
@EventBusSubscriber(modid = McAssistantMod.MODID)
public final class HomeOrders {

    private HomeOrders() {}

    /** The most in one order (three stacks: a back can carry so much), and the days an order is kept. */
    static final int MOST = 192, KEPT = 5;
    /** Over this many coins it says the price and waits for a yes. */
    static final int ASK_OVER = 10;
    /** How far from the heart it goes; how near the door the player must be to be handed it; how near a chest must be. */
    static final int REACH = 220, IN = 40, CHEST = 8;
    private static final String KEY = "homeorder/";

    enum Stage { WAITING, PACKING, OUT, OWED }

    static final class Order {
        final UUID player;
        String item = "";
        int count, price, carriage;
        long day;
        Stage stage = Stage.WAITING;
        @Nullable UUID carrier;
        BlockPos at = BlockPos.ZERO;
        /** Coins to go back to them when they are next in the world. */
        int owe;
        /** To their house, not to where they stood. */
        boolean home;
        /** Not kept: how the walk is getting on, and not to be tried again till. */
        double best = Double.MAX_VALUE;
        long progress, notBefore;

        Order(UUID player) {
            this.player = player;
        }

        String write() {
            return item + "|" + count + "|" + price + "|" + carriage + "|" + day + "|" + stage.name() + "|" + (carrier == null ? "" : carrier) + "|" + at.getX() + "|" + at.getY() + "|" + at.getZ() + "|" + (home ? 1 : 0) + "|" + owe;
        }

        @Nullable
        static Order read(UUID player, String s) {
            String[] f = s.split("\\|", -1);
            if (f.length < 10) return null;
            try {
                Order o = new Order(player);
                o.item = f[0];
                o.count = Integer.parseInt(f[1]);
                o.price = Integer.parseInt(f[2]);
                o.carriage = Integer.parseInt(f[3]);
                o.day = Long.parseLong(f[4]);
                o.stage = Stage.valueOf(f[5]);
                o.carrier = f[6].isEmpty() ? null : UUID.fromString(f[6]);
                o.at = new BlockPos(Integer.parseInt(f[7]), Integer.parseInt(f[8]), Integer.parseInt(f[9]));
                o.home = f.length > 10 && f[10].equals("1");
                o.owe = f.length > 11 ? Integer.parseInt(f[11]) : 0;
                return o;
            } catch (IllegalArgumentException e) {
                return null;
            }
        }
    }

    /** Each town's orders, as its books have them. */
    private static final Map<UUID, Map<UUID, Order>> ORDERS = new ConcurrentHashMap<>();
    /** A price named and not yet agreed to, by the player. */
    private static final Map<UUID, Quote> QUOTES = new ConcurrentHashMap<>();

    private record Quote(UUID folk, Item item, int count, BlockPos at, boolean home, int price, int carriage, long until) {}

    @SubscribeEvent
    public static void onStopped(ServerStoppedEvent e) {
        resetForTests();
    }

    static void resetForTests() {
        ORDERS.clear();
        QUOTES.clear();
    }

    static Map<UUID, Order> of(UUID village) {
        return ORDERS.computeIfAbsent(village, k -> {
            Map<UUID, Order> m = new ConcurrentHashMap<>();
            for (Map.Entry<String, String> n : Ledger.notes(village).entrySet()) {
                if (!n.getKey().startsWith(KEY) || n.getValue().isEmpty()) continue;
                try {
                    UUID p = UUID.fromString(n.getKey().substring(KEY.length()));
                    Order o = Order.read(p, n.getValue());
                    if (o != null) m.put(p, o);
                } catch (IllegalArgumentException ignored) {
                    // no order of ours
                }
            }
            return m;
        });
    }

    private static void keep(UUID village, Order o) {
        of(village).put(o.player, o);
        Ledger.note(village, KEY + o.player, o.write());
    }

    private static void done(UUID village, Order o) {
        of(village).remove(o.player);
        Ledger.note(village, KEY + o.player, "");
    }

    static String goods(Order o) {
        Item it = Commerce.itemOf(o.item);
        return it == null ? "goods" : Bench.words(it, o.count);
    }

    // ------------------------------------------------------------------ ordered

    @Nullable
    static String talk(VillageFolkEntity f, Player p, String text) {
        UUID id = f.ownerId();
        if (id == null || !(f.level() instanceof ServerLevel level) || !(p instanceof ServerPlayer sp) || f.isBaby()) return null;
        RandomSource r = f.getRandom();
        Quote q = QUOTES.get(p.getUUID());
        if (q != null && (!q.folk.equals(f.getUUID()) || level.getGameTime() > q.until)) {
            QUOTES.remove(p.getUUID());
            q = null;
        }
        if (q != null) {
            int yes = TalkWords.sendIt(text) ? 1 : TalkWords.yesNo(text, "");
            if (yes != 0) QUOTES.remove(p.getUUID());
            if (yes > 0) return place(level, id, f, sp, q);
            if (yes < 0) return FolkTalk.pick(r, "Right you are.", "Your arms, then.", "No harm in asking the price.", "Fair enough. It's a lot of coins for a walk.", "Suit yourself.", "I'll not send it, then.");
        }
        Order had = of(id).get(p.getUUID());
        if (TalkWords.whereIsIt(text) && had != null) return how(level, had, r);
        TalkWords.Delivery d = TalkWords.delivery(text);
        if (d == null) return null;
        Item want = Services.itemNamed(d.goods());
        if (want == null) return d.plain() ? FolkTalk.pick(r, "Bring you what? Say what, and how many.", "Happy to. What is it you're after?", "\"Deliver\" wants something after it.", "I'll need a bit more than that. What, and how many?") : null;
        Villages.Village v = Villages.get(id);
        if (v == null) return null;
        BlockPos at = d.home() ? Meetings.houseOf(level, id, p) : p.blockPosition();
        if (at == null) return FolkTalk.pick(r, "To your house? You haven't got one. Not here.", "Which house? Buy one first, then we'll talk about carrying things to it.", "I'd need a door to knock on.",
            "You've no house here yet. Say \"here\" and they'll bring it to where you're stood.", "To where? You sleep in a field, as far as I know.", "Get a roof. Then the logs.");
        if (!at.closerThan(v.centre(), REACH)) return FolkTalk.pick(r, "Out here? That's past where we carry to.", "Nobody's walking that far with a sack.", "That's further than we go.", "Come nearer town and ask me again.", "You'd be paying more for boots than goods.", "Too far. Sorry.");
        if (Standing.of(id, p.getUUID(), level.getGameTime()).title() == Standing.Title.OUTCAST) return FolkTalk.pick(r, "Nobody here's carrying anything for you.", "Fetch it yourself.", "Not to your door.");
        if (had != null) return how(level, had, r) + " " + FolkTalk.pick(r, "One at a time.", "Let that one land first.", "Then you can have another.", "Ask me again when that's come.");
        if (!StoreDeliveries.couriers(id)) return FolkTalk.pick(r, "Who by? We've no courier. You'll have to come and get it.", "There's nobody to carry it. We could do with a courier.", "Not without a courier, and we haven't one.");
        ItemStack one = new ItemStack(want);
        String what = Commerce.name(want);
        if (Prices.each(want) <= 0) return "We don't deal in " + what + ".";
        int count = Math.max(1, TalkWords.howMany(d.goods(), 16));
        if (count > MOST) return FolkTalk.pick(r, count + "? One back can carry " + MOST + ". Ask for that.", "That's a wagon, not a courier. " + MOST + " at the most.", "They've only the two arms. " + MOST + ", tops.");
        int spare = Budget.spare(level, id, one);
        if (spare <= 0) return FolkTalk.pick(r, "We've no " + what + " to spare.", "Not a scrap of " + what + " to sell you, I'm afraid.", "The stores want all the " + what + " they've got.");
        if (spare < count) return "We could spare you " + spare + " " + what + ", not " + count + ". Ask for " + spare + "?";
        int price = count >= 16 ? Commerce.bulkPrice(level, id, want, count) : Math.max(Market.leastLot(level, id, one, count), (int) Math.ceil(Market.askEach(level, id, one) * (double) count));
        int carriage = carriage(v.centre(), at);
        Quote now = new Quote(f.getUUID(), want, count, at.immutable(), d.home(), price, carriage, level.getGameTime() + 1200);
        if (Market.coinsHeld(p) < price + carriage) return Bench.words(want, count) + " would be " + coins(price) + ", and " + carriage + " for the carrying. You've " + Market.coinsHeld(p) + ".";
        if (price + carriage <= ASK_OVER) return place(level, id, f, sp, now);
        QUOTES.put(p.getUUID(), now);
        return FolkTalk.cap(Bench.words(want, count)) + ": " + coins(price) + ", and " + carriage + " for the carrying. " + FolkTalk.pick(r, "Shall I send it?", "Do you want it?", "Say the word and it's on its way.", "Yes or no?", "Will I tell them?", "Is that all right?");
    }

    /** Has this folk just named a price to them, and is waiting on a yes? */
    static boolean asked(VillageFolkEntity f, Player p) {
        Quote q = QUOTES.get(p.getUUID());
        return q != null && q.folk.equals(f.getUUID()) && f.level().getGameTime() <= q.until;
    }

    private static String coins(int n) {
        return n == 1 ? "a coin" : n + " coins";
    }

    /** What the walk is worth: two coins, and one more for every sixty-four blocks of it. */
    static int carriage(BlockPos heart, BlockPos at) {
        return 2 + (int) Math.min(4, Math.sqrt(heart.distSqr(at)) / 64.0);
    }

    private static String place(ServerLevel level, UUID id, VillageFolkEntity f, ServerPlayer p, Quote q) {
        int total = q.price + q.carriage;
        if (Market.coinsHeld(p) < total) return "That's " + coins(total) + ", and you've " + Market.coinsHeld(p) + ".";
        if (of(id).containsKey(p.getUUID())) return "You've one on its way already.";
        Market.payOut(p, total);
        Ledger.addCoins(id, total);
        CoinCensus.playerIn(id, total, p, PlayerFinance.Cat.PURCHASES, "goods brought to the door");
        Economy.sold(id, q.price);
        Order o = new Order(p.getUUID());
        o.item = Commerce.idOf(q.item);
        o.count = q.count;
        o.price = q.price;
        o.carriage = q.carriage;
        o.day = level.getDayTime() / 24000L;
        o.at = q.at;
        o.home = q.home;
        keep(id, o);
        RandomSource r = f.getRandom();
        String tail = q.home ? FolkTalk.pick(r, " Be in, or leave a chest by the door.", " If you're out they'll use the chest, if there's a chest.", " They'll knock.") : FolkTalk.pick(r, " Stay about here.", " Don't wander off.", " They'll look for you here.");
        return FolkTalk.pick(r, "Done. " + coins(total) + ".", "I'll tell them at the storehouse. " + FolkTalk.cap(coins(total)) + ", thank you.", "Right. It's on the list, and that's " + coins(total) + ".", "Consider it carried. " + FolkTalk.cap(coins(total)) + ".",
            "I'll see somebody brings it. " + FolkTalk.cap(coins(total)) + ".", "Paid and promised. " + FolkTalk.cap(coins(total)) + ".") + tail;
    }

    private static String how(ServerLevel level, Order o, RandomSource r) {
        VillageFolkEntity c = o.carrier != null && level.getEntity(o.carrier) instanceof VillageFolkEntity f ? f : null;
        String g = goods(o);
        if (o.stage == Stage.OWED) return "We couldn't get your " + g + " to you. There's money to come back.";
        if (c == null) return FolkTalk.pick(r, "Your " + g + " are next on the list.", "Nobody's picked your " + g + " up yet. They will.", "Still at the storehouse, your " + g + ".", "Your " + g + ": waiting on a pair of hands.");
        String n = c.displayNameCap();
        return o.stage == Stage.PACKING ? n + "'s packing your " + g + " now." : FolkTalk.pick(r, n + "'s on the way with your " + g + ".", n + " has your " + g + ". They set off already.", "Your " + g + " are on " + n + "'s back.");
    }

    // ------------------------------------------------------------------ carried

    @Nullable
    static Order carriedBy(VillageFolkEntity c) {
        UUID v = c.ownerId();
        if (v == null) return null;
        Map<UUID, Order> m = of(v);
        if (m.isEmpty()) return null;
        for (Order o : m.values()) if (c.getUUID().equals(o.carrier) && (o.stage == Stage.PACKING || o.stage == Stage.OUT)) return o;
        return null;
    }

    /** The orders a courier could set out with now. */
    static int waiting(ServerLevel level, UUID village) {
        int n = 0;
        for (Order o : of(village).values()) if (ready(level, o)) n++;
        return n;
    }

    /** Waiting to go, with the player by to take it or a chest there to put it in. */
    private static boolean ready(ServerLevel level, Order o) {
        return o.stage == Stage.WAITING && level.getGameTime() >= o.notBefore && (by(level, o) != null || chest(level, o) != null);
    }

    @Nullable
    private static ServerPlayer by(ServerLevel level, Order o) {
        return level.getPlayerByUUID(o.player) instanceof ServerPlayer p && p.isAlive() && !p.isSpectator() && p.blockPosition().closerThan(o.at, IN) ? p : null;
    }

    /** A chest or a barrel they put down near the spot; or, at their house, one that came with it. Never the town's stores, a workshop's or a neighbour's. */
    @Nullable
    private static BlockPos chest(ServerLevel level, Order o) {
        BlockPos at = o.at;
        if (!Arrived.at(level, at)) return null;
        BlockPos best = null;
        for (BlockPos p : BlockPos.betweenClosed(at.offset(-CHEST, -3, -CHEST), at.offset(CHEST, 5, CHEST))) {
            if (!Arrived.at(level, p) || !(level.getBlockEntity(p) instanceof ChestBlockEntity || level.getBlockEntity(p) instanceof BarrelBlockEntity)) continue;
            if (ZoneChests.isVillageStore(level.getBlockEntity(p)) || !PlayerBlocks.placed(level, p) && !(o.home && p.closerThan(at, 5.0))) continue;
            if (best == null || p.distSqr(at) < best.distSqr(at)) best = p.immutable();
        }
        return best;
    }

    /** A courier's turn at it (Couriers.work): on with the one it has, or one waiting taken up. False if there is none. */
    static boolean courier(VillageFolkEntity c, ServerLevel level) {
        UUID id = c.ownerId();
        if (id == null) return false;
        Order o = carriedBy(c);
        if (o == null) {
            if (of(id).isEmpty() || c.stashable() > 0 || Sweepers.appointed(c)) return false;
            for (Order w : of(id).values()) if (ready(level, w) && (o == null || w.day < o.day)) o = w;
            if (o == null) return false;
            o.carrier = c.getUUID();
            o.stage = Stage.PACKING;
            o.best = Double.MAX_VALUE;
            o.progress = level.getGameTime();
            keep(id, o);
            c.brain("an order to carry: " + goods(o) + " to " + name(level, o));
            if (level.getRandom().nextInt(2) == 0) FolkTalk.speak(c, FolkTalk.pick(c.getRandom(), "Order for " + name(level, o) + ". I'll take it.", FolkTalk.cap(goods(o)) + ", to the door. Off we go.", "One of ours has paid for legs. Mine, apparently.",
                "I'll run this over to " + name(level, o) + ".", "Carriage paid! My favourite words.", "Right. " + FolkTalk.cap(goods(o)) + "."));
        }
        step(c, level, id, o);
        return true;
    }

    private static String name(ServerLevel level, Order o) {
        return level.getPlayerByUUID(o.player) instanceof ServerPlayer p ? Belonging.first(p) : "the door";
    }

    private static void step(VillageFolkEntity c, ServerLevel level, UUID id, Order o) {
        Villages.Village v = Villages.get(id);
        Item it = Commerce.itemOf(o.item);
        if (v == null) return;
        if (it == null) { payBack(level, id, o, o.price + o.carriage, "the order went astray"); return; }
        if (o.stage == Stage.PACKING) {
            BlockPos from = Couriers.base(level, id);
            if (from == null) { again(level, id, o); return; }
            if (!near(c, from, 3.5)) { walk(c, level, id, o, from); return; }
            int packed = 0;
            for (ItemStack lot : Store.fromStores(level, id, s -> s.is(it) && !s.isEnchanted(), o.count)) {
                ItemStack left = c.insertGiven(lot.copy());
                packed += lot.getCount() - left.getCount();
                if (!left.isEmpty()) TownWork.give(level, v, left);
            }
            c.swing(InteractionHand.MAIN_HAND);
            if (packed <= 0) { payBack(level, id, o, o.price + o.carriage, "the stores had none left by the time " + c.displayNameCap() + " got there"); return; }
            if (packed < o.count) fewer(level, id, o, packed);
            o.stage = Stage.OUT;
            o.best = Double.MAX_VALUE;
            o.progress = level.getGameTime();
            keep(id, o);
            return;
        }
        ServerPlayer p = by(level, o);
        BlockPos box = p != null ? null : chest(level, o);
        BlockPos to = p != null ? p.blockPosition() : box != null ? box : o.at;
        if (!near(c, to, p != null ? 4.0 : 3.5)) { walk(c, level, id, o, to); return; }
        if (p == null && box == null) {                                      // gone out since: back with it (its pack goes into the stores), and another time
            c.brain("nobody in and no chest: " + goods(o) + " back to the stores");
            again(level, id, o);
            return;
        }
        int put = 0;
        var inv = c.getInventoryItems();
        for (int i = 0; i < inv.size() && put < o.count; i++) {
            ItemStack s = inv.get(i);
            if (s.isEmpty() || !s.is(it) || s.isEnchanted()) continue;
            int k = Math.min(s.getCount(), o.count - put);
            if (p != null) {
                Dealings.give(p, s.split(k));
                put += k;
            } else {
                ItemStack lot = s.split(k);
                ItemStack left = Stacking.insert((Container) level.getBlockEntity(box), lot);
                put += k - left.getCount();
                if (!left.isEmpty()) {
                    if (s.isEmpty()) inv.set(i, left); else s.grow(left.getCount());
                    break;
                }
            }
            if (s.isEmpty() && inv.get(i) == s) inv.set(i, ItemStack.EMPTY);
        }
        c.swing(InteractionHand.MAIN_HAND);
        if (put <= 0) {                                                      // a chest with no room, or its pack emptied on the way
            again(level, id, o);
            return;
        }
        String full = goods(o);
        if (put < o.count) fewer(level, id, o, put);
        int got = Ledger.takeCoins(id, o.carriage);
        if (got > 0) c.earn(got);
        String n = c.displayNameCap();
        if (p != null) {
            c.getLookControl().setLookAt(p, 30.0F, 30.0F);
            String you = Belonging.first(p);
            FolkTalk.speak(c, FolkTalk.pick(c.getRandom(), FolkTalk.cap(goods(o)) + ". Sign here. I'm joking, I can't read.", "Order for " + you + "! " + FolkTalk.cap(goods(o)) + ". Mind, it's heavy. It was heavy.", "There you are, " + you + ". " + FolkTalk.cap(goods(o)) + ", and not one dropped.",
                "Delivery! I've always wanted to say that.", FolkTalk.cap(goods(o)) + ", as asked. Nice to get out of the storehouse.", "Here. " + FolkTalk.cap(goods(o)) + ". You live a long way from everything."));
            c.persona().feelFor(p.getUUID(), p.getName().getString(), 1);
            if (put > 0 && !full.equals(goods(o))) p.sendSystemMessage(Component.literal(n + " brought " + goods(o) + " of your " + full + "; the rest is paid back."));
        } else if (level.getServer().getPlayerList().getPlayer(o.player) instanceof ServerPlayer away) {
            away.sendSystemMessage(Component.literal(n + " left " + goods(o) + " in the chest at your door."));
        }
        c.brain("delivered: " + goods(o));
        c.note(AssistantEntity.Deed.LOADS_HAULED, 1);
        int[] day = Couriers.office(level, id).staff.computeIfAbsent(c.getUUID(), k -> new int[2]);
        day[0]++;
        day[1] += put;
        Storekeeping.bookRun(level, id, n, goods(o) + " to a door in town", put, "");
        if (o.owe > 0) {                                                      // away, and some of the price to come back
            o.stage = Stage.OWED;
            o.carrier = null;
            keep(id, o);
        } else {
            done(id, o);
        }
    }

    /** Fewer than were paid for: the price of the rest back, now or when they are next in the world. */
    private static void fewer(ServerLevel level, UUID id, Order o, int have) {
        int back = (int) Math.floor(o.price * (double) (o.count - have) / Math.max(1, o.count));
        o.count = have;
        o.price -= back;
        ServerPlayer p = level.getServer().getPlayerList().getPlayer(o.player);
        if (back > 0 && p != null) give(id, p, back);
        else o.owe += Math.max(0, back);
    }

    private static void give(UUID id, ServerPlayer p, int coins) {
        int got = Ledger.takeCoins(id, coins);
        Dealings.giveCoins(p, got);
        CoinCensus.playerOut(id, got, p, PlayerFinance.Cat.REFUNDS, "an order's price back");
    }

    /** It could not be done: their coins back, now or when they are next in the world. */
    private static void payBack(ServerLevel level, UUID id, Order o, int coins, String why) {
        ServerPlayer p = level.getServer().getPlayerList().getPlayer(o.player);
        if (p == null) {
            o.owe += coins;
            o.stage = Stage.OWED;
            o.carrier = null;
            keep(id, o);
            return;
        }
        give(id, p, coins);
        p.sendSystemMessage(Component.literal("Your " + goods(o) + " never came: " + why + ". You have your " + coins(coins) + " back."));
        done(id, o);
    }

    /** Back in the world, with coins to come. */
    private static void settle(ServerLevel level, UUID id, Order o) {
        ServerPlayer p = level.getServer().getPlayerList().getPlayer(o.player);
        if (p == null) return;
        give(id, p, o.owe);
        p.sendSystemMessage(Component.literal("The town was short on your order while you were away: " + coins(o.owe) + " back to you."));
        done(id, o);
    }

    private static void again(ServerLevel level, UUID id, Order o) {
        o.stage = Stage.WAITING;
        o.carrier = null;
        o.notBefore = level.getGameTime() + 1200;
        keep(id, o);
    }

    private static boolean near(VillageFolkEntity c, BlockPos to, double r) {
        return c.distanceToSqr(to.getX() + 0.5, to.getY(), to.getZ() + 0.5) <= r * r;
    }

    /** Walk on towards there; forty-five seconds getting no nearer and it is put beside it, as any stuck hand is, or gives it up for now. */
    private static void walk(VillageFolkEntity c, ServerLevel level, UUID id, Order o, BlockPos to) {
        long now = level.getGameTime();
        double d = c.distanceToSqr(to.getX() + 0.5, to.getY(), to.getZ() + 0.5);
        if (d < o.best - 1.0) {
            o.best = d;
            o.progress = now;
        } else if (now - o.progress > 900L || now < o.progress) {
            o.best = Double.MAX_VALUE;
            o.progress = now;
            if (!c.putBeside(to)) again(level, id, o);
            return;
        }
        if (c.getNavigation().isDone() || c.tickCount % 60 < 4) c.walkTo(to, 1.0D);
    }

    /** The town's round (StoreDeliveries.tick): an order whose courier is gone goes back on the list; one too old, or owed for, is paid back. */
    static void tick(ServerLevel level, Villages.Village v) {
        Collection<Order> all = of(v.id()).values();
        if (all.isEmpty()) return;
        long day = level.getDayTime() / 24000L;
        for (Order o : List.copyOf(all)) {
            if (o.stage == Stage.OWED) {
                if (level.getServer().getPlayerList().getPlayer(o.player) != null) settle(level, v.id(), o);
                continue;
            }
            if (o.carrier != null) {
                boolean at = false;
                for (AssistantEntity a : Villages.folkOf(v.id())) if (a.getUUID().equals(o.carrier) && a.isAlive() && a.stationTask() == AssistantEntity.StationTask.HAUL) { at = true; break; }
                if (!at) again(level, v.id(), o);
            } else if (day - o.day > KEPT) {
                payBack(level, v.id(), o, o.price + o.carriage, "nobody was in, and there was no chest at the door");
            }
        }
    }

    /** What this courier is at for a player, in words, or null. */
    @Nullable
    static String doing(VillageFolkEntity c) {
        Order o = carriedBy(c);
        return o == null ? null : (o.stage == Stage.PACKING ? "packing " : "carrying ") + goods(o) + " to " + (c.level() instanceof ServerLevel l ? name(l, o) : "a door");
    }

    // ------------------------------------------------------------------ for the tests

    /** Tests: this player's order as it stands ("WAITING:minecraft:oak_log:32:price:carriage"), or null. */
    @Nullable
    public static String orderForTests(UUID village, Player p) {
        Order o = of(village).get(p.getUUID());
        return o == null ? null : o.stage + ":" + o.item + ":" + o.count + ":" + o.price + ":" + o.carriage;
    }

    /** Tests: the towns' orders read back out of their books. */
    public static void reloadForTests() {
        ORDERS.clear();
    }

    public static boolean courierForTests(VillageFolkEntity c, ServerLevel level) {
        return courier(c, level);
    }

    public static void tickForTests(ServerLevel level, Villages.Village v) {
        tick(level, v);
    }
}
