package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.McAssistantMod;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * [eras] The coin press: the town's mint, and the one honest way money is made. A screw press of iron over a little
 * furnace, on a stone footing ({@code mc_assistant:coin_press}): gold goes in, coin comes out, so many to the metal
 * (nine to an ingot, one to a nugget, eighty-one to a block), into the treasury and booked in the census as struck
 * (CoinCensus.Flow.MINT). Nothing else in the town makes coin.
 *
 * <p><b>Setting one up.</b> A barter town with the folk, the trades and smelted gold for coin makes its press at the bench
 * out of the stores (five iron, a furnace, three smooth stone) and sets it out before its hall or board; a player may make
 * one and set it down in a town (it is then that town's press). Taken down, the town has no mint until it sets out another.
 *
 * <p><b>The first coin</b> ({@link #firstCoin}): the morning a barter town is ready and its press stands, the press strikes
 * the stores' gold, the town takes its route (EconomyEra, Collective), and on the market route the treasury pays every
 * grown folk a purse of it for its share of the commons: real coin, struck of real gold, every penny in the census. After
 * that the town's mint strikes more of the stores' gold whenever the treasury runs low (Market.mint), and a player's gold
 * brought to the press or a stall's counter is struck for it, the press keeping a coin a bar (MarketMaker.mintForPlayer).
 */
public final class CoinPress {

    private CoinPress() {}

    /** The town's notes: where its press stands ("x,y,z"), and the day it last tried to make one. */
    static final String AT = "press.at", TRIED = "press.tried";
    /** The most of the stores' gold the first striking takes (the rest kept for the smith and the next striking). */
    static final int FIRST_MOST = 8;
    /** Of the first coin, the share paid out to the folk as their purses (the rest the treasury's to start the market). */
    static final double FIRST_TO_FOLK = 0.5;

    static void resetForTests() { }

    // ------------------------------------------------------------------ where it stands

    /** Where the town's press stands, by its books (null if it has none). */
    @Nullable
    public static BlockPos at(UUID village) {
        return Regimes.parse(Ledger.note(village, AT));
    }

    /** Does the town's press stand (unloaded ground: trust the books)? */
    public static boolean stands(ServerLevel level, UUID village) {
        BlockPos p = at(village);
        if (p == null) return false;
        if (!level.isLoaded(p)) return true;
        if (level.getBlockState(p).is(McAssistantMod.COIN_PRESS.get())) return true;
        Ledger.forget(village, AT);
        return false;
    }

    /** A press set down by hand in a town: that town's mint from now on. */
    public static void placedByHand(ServerLevel level, BlockPos at) {
        Villages.Village v = Villages.nearest(level, at, Villages.VILLAGE_RANGE);
        if (v == null) return;
        boolean had = stands(level, v.id());
        Ledger.note(v.id(), AT, at.getX() + "," + at.getY() + "," + at.getZ());
        if (!had) Villages.tell(v.id(), level.getDayTime() / 24000L, "a coin press was set up in the town: " + Villages.name(v.id())
            + " has a mint" + (EconomyEra.coin(v.id()) ? "" : ", should it come to want coin"));
    }

    /** A press taken down: the town has no mint until another is set out. */
    public static void broken(ServerLevel level, BlockPos at) {
        Villages.Village v = Villages.nearest(level, at, Villages.VILLAGE_RANGE);
        if (v == null || !at.equals(at(v.id()))) return;
        Ledger.forget(v.id(), AT);
        Villages.tell(v.id(), level.getDayTime() / 24000L, "the town's coin press was taken down: no coin can be struck till another stands");
    }

    /**
     * A barter town ready for coin but for its press (EconomyEra.morning): the town makes one at the bench out of its
     * stores and sets it out before its hall, else out from its board, else by its heart. Once a day at most.
     */
    static void raise(ServerLevel level, Villages.Village v, long day) {
        UUID id = v.id();
        if (stands(level, id)) return;
        String tried = Ledger.note(id, TRIED);
        if (tried != null && tried.equals(Long.toString(day))) return;
        Ledger.note(id, TRIED, Long.toString(day));
        BlockPos spot = spot(level, v);
        if (spot == null) return;
        if (!TownWork.makeOrTake(level, v, McAssistantMod.COIN_PRESS_ITEM.get())) return;   // [organic] made of the stores, or one they hold
        Direction face = VillageBoards.facingOf(id) != null ? VillageBoards.facingOf(id) : Direction.SOUTH;
        level.setBlock(spot, McAssistantMod.COIN_PRESS.get().defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, face), Block.UPDATE_ALL);
        Mint.placed("CoinPress.raise", true);
        Ledger.note(id, AT, spot.getX() + "," + spot.getY() + "," + spot.getZ());
        level.sendParticles(ParticleTypes.HAPPY_VILLAGER, spot.getX() + 0.5, spot.getY() + 1.0, spot.getZ() + 0.5, 8, 0.3, 0.3, 0.3, 0.0);
        Villages.tell(id, day, "the smith made a coin press of the stores' iron, and it was set out by the hall: " + Villages.name(id) + " has a mint");
    }

    /** Where a new press goes: out of doors, a few steps off the hall's door or the board, clear of the ballot box. */
    @Nullable
    static BlockPos spot(ServerLevel level, Villages.Village v) {
        List<BlockPos[]> bases = new ArrayList<>();
        try {
            CivicLand.Spot hall = CivicLand.beforeTheHall(level, v);
            if (hall != null) bases.add(new BlockPos[]{ hall.focus(), new BlockPos(hall.audience().getNormal()) });
        } catch (RuntimeException ignored) { }
        BlockPos board = VillageBoards.lectern(v.id());
        Direction bf = VillageBoards.facingOf(v.id()) != null ? VillageBoards.facingOf(v.id()) : Direction.SOUTH;
        if (board != null) bases.add(new BlockPos[]{ board, new BlockPos(bf.getNormal()) });
        bases.add(new BlockPos[]{ v.centre(), new BlockPos(Direction.NORTH.getNormal()) });
        BlockPos box = Regimes.parse(Ledger.note(v.id(), "polls.box"));
        for (BlockPos[] b : bases) {
            Direction face = Direction.getNearest(b[1].getX(), 0, b[1].getZ());
            if (face.getAxis() == Direction.Axis.Y) face = Direction.SOUTH;
            Direction side = face.getClockWise();
            for (int[] o : new int[][]{ { 2, 4 }, { 2, -4 }, { 3, 5 }, { 3, -5 }, { 4, 6 }, { 5, 2 }, { 5, -2 }, { 6, 4 } }) {
                BlockPos p = Polls.outdoors(level, b[0].relative(face, o[0]).relative(side, o[1]), b[0].getY());
                if (p == null || (box != null && p.closerThan(box, 2.5))) continue;
                if (Villages.onFarmland(v.id(), p.getX(), p.getZ(), 1, 1)) continue;
                return p;
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ striking

    /** Coins to one of this metal (0: the press takes nothing else). */
    public static int coinsFor(Item metal) {
        if (metal == Items.GOLD_INGOT) return Market.COINS_PER_GOLD;
        if (metal == Items.GOLD_NUGGET) return 1;
        if (metal == Items.GOLD_BLOCK) return Market.COINS_PER_GOLD * 9;
        return 0;
    }

    /**
     * Strike coin of the town's own metal: {@code count} of {@code metal} out of its stores (all or nothing), so many coins
     * to each, into the treasury, booked as struck (CoinCensus.Flow.MINT). A town that keeps its eras must have its press
     * standing. Returns the coins struck (0: no press, no such metal, or the stores short of it).
     */
    public static int strike(ServerLevel level, UUID village, Item metal, int count) {
        int each = coinsFor(metal);
        Villages.Village v = Villages.get(village);
        if (each <= 0 || count <= 0 || v == null) return 0;
        if (EconomyEra.tracked(village) && !stands(level, village)) return 0;
        if (!TownWork.take(level, v, s -> s.is(metal) && s.isComponentsPatchEmpty(), count)) return 0;
        return struck(village, each * count, count + " " + net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(metal).getPath());
    }

    /** Coin struck of metal already out of the stores (the caller took it): into the treasury, booked. Returns the coins. */
    static int struck(UUID village, int coins, String of) {
        if (coins <= 0) return 0;
        Ledger.addCoins(village, coins);
        CoinCensus.flow(village, CoinCensus.Flow.MINT, coins);
        long all = parse(Ledger.note(village, EconomyEra.STRUCK)) + coins;
        Ledger.note(village, EconomyEra.STRUCK, Long.toString(all));
        Ledger.note(village, "press.last", EconomyEra.today() + "|" + coins + "|" + of);
        return coins;
    }

    /** Coins the town's press has struck, all told. */
    public static long struckInAll(UUID village) {
        return parse(Ledger.note(village, EconomyEra.STRUCK));
    }

    private static long parse(@Nullable String s) {
        try { return s == null || s.isEmpty() ? 0 : Long.parseLong(s); } catch (NumberFormatException e) { return 0; }
    }

    // ------------------------------------------------------------------ the first coin

    /**
     * The market switch (EconomyEra.morning, a barter town ready with its press standing): the route taken, the stores'
     * gold struck (up to eight bars, all but none kept), the town come to coin, and on the market route half the coin paid
     * out to the grown folk, an equal purse each, for their share of the commons (the rest the treasury's, the market's
     * float to come). Every coin struck of the stores' gold, every purse out of the treasury: the census balances.
     */
    static void firstCoin(ServerLevel level, Villages.Village v, long day) {
        UUID id = v.id();
        int bars = Math.min(FIRST_MOST, EconomyEra.gold(level, id));
        if (bars <= 0) return;
        EconomyEra.Route route = Collective.decide(id) ? EconomyEra.Route.COLLECTIVE : EconomyEra.Route.MARKET;
        int coins = strike(level, id, Items.GOLD_INGOT, bars);
        if (coins <= 0) return;
        int paid = 0, each = 0, folkPaid = 0;
        List<VillageFolkEntity> grown = new ArrayList<>();
        for (AssistantEntity a : Villages.folkOf(id)) if (a instanceof VillageFolkEntity f && !f.isBaby()) grown.add(f);
        if (route == EconomyEra.Route.MARKET && !grown.isEmpty()) {
            each = Math.max(1, (int) Math.floor(coins * FIRST_TO_FOLK / grown.size()));
            int share = (int) Math.floor(coins * FIRST_TO_FOLK);
            for (VillageFolkEntity f : grown) {
                if (paid + each > Math.max(each, share)) break;            // [econ7] half to the folk, as said: a coin each to the first
                int got = Ledger.takeCoins(id, each);
                if (got <= 0) break;
                f.earn(got);
                paid += got;
                folkPaid++;
            }
        }
        Ledger.note(id, EconomyEra.FIRST, day + "|" + coins + "|" + bars + "|" + paid + "|" + grown.size() + "|" + each);
        EconomyEra.advance(level, v, EconomyEra.Stage.COIN, route, day);
        BlockPos p = at(id);
        if (p != null && level.isLoaded(p)) {
            level.playSound(null, p, SoundEvents.ANVIL_USE, SoundSource.BLOCKS, 1.0F, 1.2F);
            level.sendParticles(ParticleTypes.WAX_ON, p.getX() + 0.5, p.getY() + 1.0, p.getZ() + 0.5, 16, 0.4, 0.4, 0.4, 0.0);
        }
        Villages.tell(id, day, "the press struck " + coins + " coins of " + bars + " bars of the stores' gold"
            + (paid > 0 ? "; " + folkPaid + " folk had " + each + " each for their share of the commons" : "; the treasury keeps them for dealings with other towns"));
        com.mojang.logging.LogUtils.getLogger().info("[eras] {} struck its first coin on day {}: {} of {} bars, {} paid to {} folk ({})",
            Villages.name(id), day + 1, coins, bars, paid, grown.size(), route.cap);
    }

    // ------------------------------------------------------------------ the board, the player

    /** The board's line in a coin town: the coin struck in all, the first striking's day. */
    @Nullable
    public static String boardLine(UUID village) {
        long all = struckInAll(village);
        String first = Ledger.note(village, EconomyEra.FIRST);
        if (all <= 0 && (first == null || first.isEmpty())) return null;
        String when = "";
        if (first != null && !first.isEmpty()) {
            String[] p = first.split("\\|");
            try { when = "; the first on day " + (Long.parseLong(p[0]) + 1); } catch (NumberFormatException ignored) { }
        }
        return "The coin press: " + all + " coins struck of the town's gold in all" + when + ".";
    }

    /** Why a player's gold cannot be struck here now (no press in a town that keeps its eras, no coin yet), or null. */
    @Nullable
    public static String noPress(ServerLevel level, UUID village) {
        if (!EconomyEra.tracked(village)) return null;
        if (!EconomyEra.coin(village)) return "There's no coin in " + Villages.name(village) + " yet: the town has struck none, and its stalls swap goods for goods.";
        if (!stands(level, village)) return "There's no coin press standing in " + Villages.name(village) + ": no gold can be struck till one is set out.";
        return null;
    }

    /** Used by a player: gold in hand struck for it (a coin town), else what the press has done. */
    public static void use(ServerLevel level, BlockPos pos, ServerPlayer p) {
        Villages.Village v = Villages.nearest(level, pos, Villages.VILLAGE_RANGE);
        if (v == null) {
            p.displayClientMessage(net.minecraft.network.chat.Component.literal("A coin press, standing in no town: it strikes nothing on its own."), false);
            return;
        }
        UUID id = v.id();
        if (!pos.equals(at(id))) placedByHand(level, pos);
        ItemStack hand = p.getMainHandItem();
        String said;
        if (hand.is(Items.GOLD_INGOT) && EconomyEra.coin(id)) said = MarketMaker.mintForPlayer(level, v, p);
        else {
            String first = Ledger.note(id, EconomyEra.FIRST);
            said = "The coin press of " + Villages.name(id) + ": " + struckInAll(id) + " coins struck in all; the stores hold "
                + EconomyEra.gold(level, id) + " gold ingots. " + (EconomyEra.coin(id)
                    ? "Bring a gold ingot in hand to have it struck (eight coins to the bar; the press keeps one)."
                    : "The town has struck no coin yet: " + EconomyEra.banner(id) + ".")
                + (first == null || first.isEmpty() ? "" : "");
        }
        p.displayClientMessage(net.minecraft.network.chat.Component.literal(said), false);
    }

    /** Tests: the press's spot noted (a press the test set down). */
    public static void registerForTests(UUID village, BlockPos at) {
        Ledger.note(village, AT, at.getX() + "," + at.getY() + "," + at.getZ());
    }

    /** Tests: the first coin, now (the stage's checks not asked). */
    public static void firstCoinForTests(ServerLevel level, Villages.Village v, long day) {
        firstCoin(level, v, day);
    }
}
