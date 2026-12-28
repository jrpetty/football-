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
 * ([econ7-mint] fifty to an ingot, five to a nugget, four hundred and fifty to a block), booked in the census as struck
 * (CoinCensus.Flow.MINT). Nothing else in the town makes coin.
 *
 * <p><b>Setting one up.</b> [econ7-mint] The town's government funds it (TownMint: a proposal to the council with its
 * cost, then the smith makes it of the stores' stone and timber, or the mint's department pays for it where there is coin);
 * a player may make one and set it down in a town (it is then that town's press). Taken down, the town has no mint until
 * it funds or sets out another.
 *
 * <p><b>The coin.</b> The town's minter strikes the stores' gold (TownMint): into a sealed reserve until Coin Day, when the
 * reserve goes out as purses and the treasury's working coin; into the treasury after it, as the town needs it. A
 * player's gold brought to the press is struck for it at forty-nine coins to the bar, the mint keeping the fiftieth
 * (MarketMaker.mintForPlayer; before Coin Day the fiftieth goes to the reserve), or given to the mint whole (crouching).
 * Struck gold is melted into the coin: none of it goes back into the stores.
 */
public final class CoinPress {

    private CoinPress() {}

    /** The town's notes: where its press stands ("x,y,z"). */
    static final String AT = "press.at";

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
        if (!Arrived.at(level, p)) return true;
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
     * Where a new press goes: [econ7] on real ground by the treasury or the hall (else the hall's square, the board, the
     * heart): level with the building's own ground (a step at most), with open, flat ground round it to walk up to, clear of
     * the ballot box and the fields. Never on top of a wall, a roof or a fence: the old look took the top of whatever stood
     * in the column within six blocks, and a town's press went up on the corner of its square's wall, three blocks up.
     */
    @Nullable
    static BlockPos spot(ServerLevel level, Villages.Village v) {
        List<BlockPos[]> bases = new ArrayList<>();
        for (String s : new String[]{ "treasury", "townhall", "hall" }) {
            Ledger.Building b = Villages.builtStructure(v.id(), s);
            if (b != null) bases.add(new BlockPos[]{ b.anchor(), new BlockPos(b.facing().getNormal()) });
        }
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
            for (int[] o : new int[][]{ { 2, 4 }, { 2, -4 }, { 3, 5 }, { 3, -5 }, { 4, 6 }, { 4, -6 }, { 5, 2 }, { 5, -2 }, { 6, 4 }, { 6, -4 },
                    { 3, 2 }, { 3, -2 }, { 7, 0 }, { 8, 3 }, { 8, -3 }, { 2, 7 }, { 2, -7 } }) {
                BlockPos p = ground(level, b[0].relative(face, o[0]).relative(side, o[1]), b[0].getY());
                if (p == null || (box != null && p.closerThan(box, 2.5))) continue;
                if (Villages.onFarmland(v.id(), p.getX(), p.getZ(), 1, 1)) continue;
                return p;
            }
        }
        // [econ7] A crowded square (stalls, tents, a fountain at every one of those places): the nearest open, flat ground
        // further out, ring by ring, round the treasury or hall first.
        for (BlockPos[] b : bases) {
            for (int r = 3; r <= 16; r++) {
                for (int dx = -r; dx <= r; dx++) {
                    for (int dz = -r; dz <= r; dz++) {
                        if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                        BlockPos p = ground(level, b[0].offset(dx, 0, dz), b[0].getY());
                        if (p == null || (box != null && p.closerThan(box, 2.5))) continue;
                        if (Villages.onFarmland(v.id(), p.getX(), p.getZ(), 1, 1)) continue;
                        return p;
                    }
                }
            }
        }
        // Last of all the old look (the top of what stands in the column), but never above the base's own ground.
        for (BlockPos[] b : bases) {
            for (int[] o : new int[][]{ { 2, 4 }, { 2, -4 }, { 4, 6 }, { 5, 2 }, { 6, 4 }, { 7, 0 } }) {
                Direction face = Direction.getNearest(b[1].getX(), 0, b[1].getZ());
                if (face.getAxis() == Direction.Axis.Y) face = Direction.SOUTH;
                BlockPos p = Polls.outdoors(level, b[0].relative(face, o[0]).relative(face.getClockWise(), o[1]), b[0].getY());
                if (p == null || p.getY() > b[0].getY() + 1 || (box != null && p.closerThan(box, 2.5))) continue;
                net.minecraft.world.level.block.state.BlockState below = level.getBlockState(p.below());
                if (below.is(net.minecraft.tags.BlockTags.WALLS) || below.is(net.minecraft.tags.BlockTags.FENCES)) continue;
                return p;
            }
        }
        return null;
    }

    /**
     * [econ7] Real ground at this column for a block to stand on: the lowest place within a step of {@code baseY} with room
     * to stand, on a sturdy block that is not a wall, fence, slab or stair, and with at least six of its eight neighbours
     * open, flat ground at its own height (so it is walked up to, and is not the top of a wall or a pillar); or null.
     */
    @Nullable
    static BlockPos ground(ServerLevel level, BlockPos col, int baseY) {
        if (!Arrived.at(level, col)) return null;
        for (int y = baseY - 1; y <= baseY + 1; y++) {
            BlockPos p = new BlockPos(col.getX(), y, col.getZ());
            if (!Polls.standable(level, p)) continue;
            net.minecraft.world.level.block.state.BlockState below = level.getBlockState(p.below());
            if (below.is(net.minecraft.tags.BlockTags.WALLS) || below.is(net.minecraft.tags.BlockTags.FENCES) || below.is(net.minecraft.tags.BlockTags.SLABS)
                || below.is(net.minecraft.tags.BlockTags.STAIRS) || below.is(net.minecraft.tags.BlockTags.LEAVES) || below.hasBlockEntity()) continue;
            int open = 0;
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if ((dx != 0 || dz != 0) && Polls.standable(level, p.offset(dx, 0, dz))) open++;
                }
            }
            if (open >= 6) return p;
        }
        return null;
    }

    // ------------------------------------------------------------------ striking

    /** Coins to one of this metal (0: the press takes nothing else). */
    public static int coinsFor(Item metal) {
        if (metal == Items.GOLD_INGOT) return Market.COINS_PER_GOLD;
        if (metal == Items.GOLD_NUGGET) return COINS_PER_NUGGET;
        if (metal == Items.GOLD_BLOCK) return Market.COINS_PER_GOLD * 9;
        return 0;
    }

    /** [econ7-mint] A nugget's coins: a tenth of a bar's fifty, rounded down (nine nuggets strike under the bar they make). */
    public static final int COINS_PER_NUGGET = 5;

    /**
     * Strike coin of the town's own metal: {@code count} of {@code metal} out of its stores (all or nothing), so many coins
     * to each, into the treasury, booked as struck (CoinCensus.Flow.MINT). A town that keeps its eras must have its press
     * standing. Returns the coins struck (0: no press, no such metal, or the stores short of it).
     */
    public static int strike(ServerLevel level, UUID village, Item metal, int count) {
        int each = coinsFor(metal);
        Villages.Village v = Villages.get(village);
        if (each <= 0 || count <= 0 || v == null) return 0;
        if (EconomyEra.tracked(village) && (!stands(level, village) || !EconomyEra.coin(village))) return 0;   // [econ7-mint] before Coin Day: the reserve's (TownMint)
        if (!TownWork.take(level, v, s -> s.is(metal) && s.isComponentsPatchEmpty(), count)) return 0;
        return struck(village, each * count, count + " " + net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(metal).getPath());
    }

    /** Coin struck of metal already out of the stores (the caller took it): into the treasury, booked. Returns the coins. */
    static int struck(UUID village, int coins, String of) {
        if (coins <= 0) return 0;
        Ledger.addCoins(village, coins);
        CoinCensus.flow(village, CoinCensus.Flow.MINT, coins);
        tally(village, coins, of);
        return coins;
    }

    /** [econ7-mint] Coin struck, on the press's tally (the caller put it where it goes and booked it): the total, the last striking. */
    static void tally(UUID village, int coins, String of) {
        if (coins <= 0) return;
        long all = parse(Ledger.note(village, EconomyEra.STRUCK)) + coins;
        Ledger.note(village, EconomyEra.STRUCK, Long.toString(all));
        Ledger.note(village, "press.last", EconomyEra.today() + "|" + coins + "|" + of);
    }

    /** Coins the town's press has struck, all told. */
    public static long struckInAll(UUID village) {
        return parse(Ledger.note(village, EconomyEra.STRUCK));
    }

    private static long parse(@Nullable String s) {
        try { return s == null || s.isEmpty() ? 0 : Long.parseLong(s); } catch (NumberFormatException e) { return 0; }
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

    /**
     * Used by a player: gold in hand struck for it (forty-nine coins to the bar), or, crouching, given to the mint whole
     * (TownMint.playerGold); with nothing in hand, what the press has done and a word from its minter.
     */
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
        if (hand.is(Items.GOLD_INGOT) && (EconomyEra.tracked(id) || EconomyEra.coin(id))) said = TownMint.playerGold(level, v, p, p.isShiftKeyDown());
        else {
            String mint = TownMint.boardLines(level, id).isEmpty() ? "" : TownMint.boardLines(level, id).get(0) + " ";
            said = "The coin press of " + Villages.name(id) + ": " + struckInAll(id) + " coins struck in all; the stores hold "
                + EconomyEra.gold(level, id) + " gold ingots. " + mint + (EconomyEra.commons(id)
                    ? "The town has no use for coin yet: " + EconomyEra.banner(id) + "."
                    : "Bring a gold ingot in hand to have it struck (forty-nine coins to the bar; the mint keeps one), or crouch to give it to the mint.");
            if (TownMint.minterId(id) != null && !EconomyEra.commons(id)) said += " The minter: \"" + TownMint.minterSays(level, id, p.getRandom()) + "\"";
        }
        p.displayClientMessage(net.minecraft.network.chat.Component.literal(said), false);
    }

    /** Tests: where a new press would go now. */
    @Nullable
    public static BlockPos spotForTests(ServerLevel level, Villages.Village v) {
        return spot(level, v);
    }

    /** Tests: the press's spot noted (a press the test set down). */
    public static void registerForTests(UUID village, BlockPos at) {
        Ledger.note(village, AT, at.getX() + "," + at.getY() + "," + at.getZ());
    }

    /** Tests: the first coin, now: the stores' gold struck into the mint's reserve (a press's morning at the most), and Coin Day. */
    public static void firstCoinForTests(ServerLevel level, Villages.Village v, long day) {
        int bars = Math.min(TownMint.BARS_A_DAY, EconomyEra.gold(level, v.id()));
        if (bars > 0 && TownWork.take(level, v, s -> s.is(Items.GOLD_INGOT) && s.isComponentsPatchEmpty(), bars, false)) {
            int coins = bars * Market.COINS_PER_GOLD;
            TownMint.reserveForTests(v.id(), TownMint.reserve(v.id()) + coins);
            CoinCensus.flow(v.id(), CoinCensus.Flow.MINT, coins);
            tally(v.id(), coins, bars + " gold_ingot");
        }
        TownMint.coinDayForTests(level, v, day);
    }
}
