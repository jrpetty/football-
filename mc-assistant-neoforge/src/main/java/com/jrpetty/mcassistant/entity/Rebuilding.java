package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.entity.goal.BuildGoal;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [disasters] Rebuilding after a fire, and a bed for the night while it is done.
 *
 * <ul>
 * <li><b>What stood.</b> The moment the fire brigade sees a fire on or beside one of the town's buildings, it
 *     takes that building down as it stands, block by block, from the building's own drawing (Blueprints, as
 *     BuildGoal lays it out): what is at each of its places now. When the fire is out, every place where
 *     something stood and now there is nothing (or a flame) is a burnt block.</li>
 * <li><b>Whose it is.</b> [wpc-risk] The town's own buildings (its houses to let, its hall, its workshops) are put back at
 *     the town's cost, out of its stores, as below. A house a folk or a player owns is its owner's to put back: the builders
 *     quote the work at full cost (each block at the market's price, each trade's hours at its going rate, a tenth for the
 *     tools and the foreman, a tenth for the builders), the owner's insurer pays its claim the morning after (Insurance),
 *     and the owner commissions the work, out of that and its own purse (and its savings), the whole quote held for the
 *     builders. Short of it, a poor owner may be helped by the council's relief (as far as the relief department is paid for); otherwise the
 *     house stands a ruin, its household lodging out, until the owner can pay. Each block laid on a commission is paid for
 *     to the market as it goes in, the hand at it paid its hours, the builders' tenth to the treasury when it stands.</li>
 * <li><b>Put back from the stores.</b> The burnt blocks go back as a job on the town's works (TownJobs), the
 *     lowest first, a few every couple of seconds, by a hand there at the building, each paid for out of the
 *     stores: the same block if the stores hold it; else what it is made of (a plank for a plank, a stair, a
 *     slab, a fence or a door; a log for a log; wool for wool or a rug; nine wheat for a bale of hay). Never for
 *     nothing: short of the makings, the work waits, and the board says what for.</li>
 * <li><b>A bed for the night.</b> The household of a burnt house (or one with the flood on its floor) sleeps
 *     elsewhere till it is done: in a spare bed at a neighbour's (a house with more beds made up than folk),
 *     else at the inn, else by the meeting hall's fire. At dusk it walks there and goes to bed, and in the
 *     morning back to its day.</li>
 * </ul>
 */
public final class Rebuilding {

    private Rebuilding() {}

    /** Blocks put back at a go (every two seconds). */
    static final int STEP = 4;

    /** A displaced folk's night away: the bed (or the spot by the hall's fire), whose it is, and its walk there. */
    static final class Lodge {
        @Nullable final BlockPos bed;
        final BlockPos spot;
        final String with;
        final long night;
        double best = Double.MAX_VALUE;
        long progress;
        int walkTick = -1000;

        Lodge(@Nullable BlockPos bed, BlockPos spot, String with, long night, long now) {
            this.bed = bed == null ? null : bed.immutable();
            this.spot = spot.immutable();
            this.with = with;
            this.night = night;
            this.progress = now;
        }
    }

    private static final Map<UUID, Lodge> LODGE = new ConcurrentHashMap<>();
    /** The nights each folk has spent away from a burnt or flooded home (tests, the card). */
    private static final Map<UUID, Integer> NIGHTS = new ConcurrentHashMap<>();

    static void resetForTests() {
        LODGE.clear();
        NIGHTS.clear();
    }

    // ------------------------------------------------------------------ what stood

    /** The drawing a building stands to now: a house with its second storey, a raised building's tall one. */
    static String drawing(UUID village, Ledger.Building b) {
        return Themes.design(village, plainDrawing(village, b));          // [styles] the theme's own design of it, if any
    }

    private static String plainDrawing(UUID village, Ledger.Building b) {
        if (b.structure().equals("house") && Ledger.grown(village, b.anchor())) return "house2";
        if (Grow.tall(village, b.anchor()) && com.jrpetty.mcassistant.entity.goal.Blueprints.has(b.structure() + com.jrpetty.mcassistant.entity.goal.Blueprints.TALL)) {
            return b.structure() + com.jrpetty.mcassistant.entity.goal.Blueprints.TALL;
        }
        return b.structure();
    }

    /** [styles] What each place of a building's drawing is for (its Blueprints.Style), for what may be put back there. */
    private static Map<Long, com.jrpetty.mcassistant.entity.goal.Blueprints.Style> styles(UUID village, BlockPos anchor) {
        Map<Long, com.jrpetty.mcassistant.entity.goal.Blueprints.Style> out = new HashMap<>();
        for (Ledger.Building b : Ledger.buildings(village)) {
            if (!b.anchor().equals(anchor)) continue;
            for (BuildGoal.Placement p : BuildGoal.plan(drawing(village, b), b.anchor(), b.facing(), 13)) {
                if (p.part() == BuildGoal.Part.BLOCK) out.put(p.pos().asLong(), p.style());
            }
            break;
        }
        return out;
    }

    /** The building as it stands: what is at each place of its drawing now (nothing, a flame or air left out). */
    static Map<Long, BlockState> snapshot(ServerLevel level, UUID village, Ledger.Building b) {
        Map<Long, BlockState> out = new LinkedHashMap<>();
        for (BuildGoal.Placement p : BuildGoal.plan(drawing(village, b), b.anchor(), b.facing(), 13)) {
            if (p.part() == BuildGoal.Part.CLEAR || !Arrived.at(level, p.pos())) continue;
            BlockState st = level.getBlockState(p.pos());
            if (st.isAir() || st.is(BlockTags.FIRE) || !st.getFluidState().isEmpty()) continue;
            out.put(p.pos().asLong(), st);
            // A door's or a bed's other half, with it (the drawing has only the one).
            if (st.getBlock() instanceof DoorBlock) {
                BlockPos up = p.pos().above();
                BlockState u = level.getBlockState(up);
                if (u.getBlock() instanceof DoorBlock) out.put(up.asLong(), u);
            } else if (st.getBlock() instanceof BedBlock) {
                BlockPos other = p.pos().relative(BedBlock.getConnectedDirection(st));
                BlockState o = level.getBlockState(other);
                if (o.getBlock() instanceof BedBlock) out.put(other.asLong(), o);
            }
        }
        return out;
    }

    /** The town's building this spot is on or beside (its footprint and a little round it), or null. */
    @Nullable
    static Ledger.Building buildingAt(UUID village, BlockPos p, int margin) {
        Ledger.Building best = null;
        double bd = Double.MAX_VALUE;
        for (Ledger.Building b : Ledger.buildings(village)) {
            if (b.structure().equals("fortify") || b.structure().equals("wall")) continue;
            int[] box = BuildGoal.box(b.structure(), b.anchor(), b.facing(), false);   // [house34b] its own ground, not one past an even drawing's end
            if (p.getX() < box[0] - margin || p.getX() > box[1] + margin || p.getZ() < box[2] - margin || p.getZ() > box[3] + margin) continue;
            if (p.getY() < b.anchor().getY() - 2 || p.getY() > b.anchor().getY() + 40) continue;
            double d = b.anchor().distSqr(p);
            if (d < bd) { bd = d; best = b; }
        }
        return best;
    }

    // ------------------------------------------------------------------ after the fire

    /**
     * The fire out: each building it touched gone over against what stood when the fire was first seen, and
     * what burned set to be put back. Returns the blocks burnt.
     */
    static int afterFire(ServerLevel level, Villages.Village v, Map<Long, Map<Long, BlockState>> stood, String where, String cause) {
        Disasters.Town t = Disasters.town(v.id());
        long day = level.getDayTime() / 24000L;
        int all = 0;
        for (Map.Entry<Long, Map<Long, BlockState>> e : stood.entrySet()) {
            BlockPos anchor = BlockPos.of(e.getKey());
            Ledger.Building b = null;
            for (Ledger.Building x : Ledger.buildings(v.id())) if (x.anchor().equals(anchor)) b = x;
            if (b == null) continue;
            List<Map.Entry<Long, BlockState>> burnt = new ArrayList<>();
            for (Map.Entry<Long, BlockState> c : e.getValue().entrySet()) {
                BlockPos p = BlockPos.of(c.getKey());
                if (!Arrived.at(level, p)) continue;
                BlockState now = level.getBlockState(p);
                if (now.isAir() || now.is(BlockTags.FIRE)) burnt.add(c);
            }
            if (burnt.isEmpty()) continue;
            String name = FireBrigade.named(b.structure());
            Disasters.Rebuild r = null;
            for (Disasters.Rebuild x : t.rebuilds) if (x.anchor.equals(anchor)) r = x;
            if (r == null) {
                r = new Disasters.Rebuild(b.structure(), anchor, name, day, cause);
                t.rebuilds.add(r);
            }
            burnt.sort(Comparator.comparingInt(c -> BlockPos.of(c.getKey()).getY()));
            for (Map.Entry<Long, BlockState> c : burnt) {
                if (r.cells.putIfAbsent(c.getKey(), c.getValue()) == null) r.total++;
            }
            t.burnt += burnt.size();
            all += burnt.size();
            boolean home = Homes.isHome(b.structure());
            // [wpc-risk] Whose it is: the town's is put back from its stores; an owner's is quoted, claimed for, and commissioned.
            Insurance.Owner owner = Insurance.ownerOf(v.id(), anchor);
            int quote = owner.town() ? 0 : commission(level, v, r, owner, day);
            boolean insured = Insurance.fire(level, v.id(), anchor, quote, burnt.size(), cause, day);
            String how = owner.town() ? ": it will be rebuilt from the stores"
                : insured ? ": " + owner.name() + "'s to rebuild, the builders' quote " + quote + Homes.coins(quote) + ", the insurer's adjuster to see it in the morning"
                : ": " + owner.name() + "'s to rebuild, uninsured; the builders quote " + quote + Homes.coins(quote);
            Disasters.record(v.id(), day, "the fire burnt " + burnt.size() + (burnt.size() == 1 ? " block" : " blocks") + " of " + name
                + how + (home ? ", and its household is staying with the neighbours till it is" : ""));
            if (!owner.town() && !insured) fund(level, v, r, day);
        }
        Disasters.dirty();
        return all;
    }

    /** Every two seconds: the first burnt building's blocks put back, a few at a time, by hand, out of the stores. */
    static void tick(ServerLevel level, Villages.Village v, Disasters.Town t) {
        if (!t.rebuilds.isEmpty()) work(level, v, t, TownTraits.rebuildPace(v.id(), STEP));   // [identity] Fire-born: twice as fast
    }

    /** Put back so many burnt blocks. Returns how many went back. */
    static int work(ServerLevel level, Villages.Village v, Disasters.Town t, int most) {
        if (t.rebuilds.isEmpty()) return 0;
        Disasters.Rebuild r = null;
        for (Disasters.Rebuild x : t.rebuilds) if (workable(v.id(), x)) { r = x; break; }   // [wpc-risk] an owner's waits for its money
        if (r == null) return 0;
        if (!Arrived.at(level, r.anchor) || FireBrigade.burningNear(v.id(), r.anchor)) return 0;   // not while it still burns
        if (r.cells.isEmpty()) {
            finish(level, v, t, r);
            return 0;
        }
        BlockPos first = BlockPos.of(r.cells.keySet().iterator().next());
        if (!TownJobs.atWork(level, v, "rebuild", first, "rebuilding " + r.where + " after the fire")) return 0;
        int n = 0;
        Map<Long, com.jrpetty.mcassistant.entity.goal.Blueprints.Style> styles = styles(v.id(), r.anchor);   // [styles]
        var it = r.cells.entrySet().iterator();
        while (it.hasNext() && n < most) {
            Map.Entry<Long, BlockState> c = it.next();
            BlockPos p = BlockPos.of(c.getKey());
            BlockState now = level.getBlockState(p);
            boolean open = now.isAir() || now.is(BlockTags.FIRE) || BuildGoal.isWildPlant(now);
            if (!open) {                                       // something there now: it was put back, or the place is taken
                it.remove();
                continue;
            }
            BlockState was = c.getValue();
            // [styles] What stood there is not put back if it was never fit to build with (earth in an Iron Age wall, a
            // block of the Nether's): the town's proper block goes in instead, out of the stores (Materials).
            var style = styles.get(c.getKey());
            String short_ = null;
            boolean paid = false;
            if (style != null && Materials.unfit(v.id(), style, was)) {
                BlockState instead = Materials.take(level, v, style);
                if (instead == null) short_ = "proper building blocks";
                else { was = instead; paid = true; }
            }
            if (!paid && short_ == null) short_ = pay(level, v, was);
            if (short_ != null) {
                r.waits = short_;
                Disasters.dirty();
                return n;
            }
            boolean twoPart = was.getBlock() instanceof DoorBlock || was.getBlock() instanceof BedBlock || was.getBlock() instanceof DoublePlantBlock;
            charge(level, v, r, was);                                       // [wpc-risk] an owner's commission pays for it as it goes in
            level.setBlock(p, was, twoPart ? 2 | 16 : 3);
            level.playSound(null, p, was.getSoundType().getPlaceSound(), SoundSource.BLOCKS, 0.8F, 1.0F);
            it.remove();
            r.put++;
            t.rebuilt++;
            n++;
        }
        r.waits = "";
        if (r.cells.isEmpty()) finish(level, v, t, r);
        Disasters.dirty();
        return n;
    }

    private static void finish(ServerLevel level, Villages.Village v, Disasters.Town t, Disasters.Rebuild r) {
        t.rebuilds.remove(r);
        long day = level.getDayTime() / 24000L;
        CompoundTag c = commissionOf(v.id(), r.anchor);
        if (c != null) {
            settleCommission(level, v, r, c, day);
            Disasters.dirty();
            return;
        }
        Disasters.record(v.id(), day, Disasters.capital(r.where) + " was rebuilt after the fire of day " + (r.day + 1) + ": "
            + r.put + (r.put == 1 ? " block" : " blocks") + " put back out of the stores");
        Disasters.dirty();
    }

    // ------------------------------------------------------------------ [wpc-risk] an owner's rebuilding

    /** The owners' commissions to rebuild, by anchor (the town's accounts). */
    static CompoundTag commissions(UUID village) {
        return Accounts.sub(Accounts.town(village), "rebuilds");
    }

    @Nullable
    static CompoundTag commissionOf(UUID village, BlockPos anchor) {
        CompoundTag all = commissions(village);
        String k = Long.toString(anchor.asLong());
        return all.contains(k) ? all.getCompound(k) : null;
    }

    /** May the builders work on this one now: the town's, or an owner's with its money held? */
    static boolean workable(UUID village, Disasters.Rebuild r) {
        CompoundTag c = commissionOf(village, r.anchor);
        return c == null || "funded".equals(c.getString("state"));
    }

    /** What the owners' commissions hold for their builders, pennies (the coin census). */
    public static long escrowPence(UUID village) {
        long n = 0;
        CompoundTag all = commissions(village);
        for (String k : all.getAllKeys()) n += Math.max(0, all.getCompound(k).getLong("escrow"));
        return n;
    }

    /** The trade that lays a block: carpenters the timber, masons the rest. */
    static BuildOrders.Trade tradeOf(BlockState st) {
        return wooden(st) || st.is(BlockTags.LOGS) ? BuildOrders.Trade.CARPENTERS : BuildOrders.Trade.MASONS;
    }

    /** One block's makings at the market's price today, pennies. */
    static long materialPence(ServerLevel level, UUID village, BlockState st) {
        Item item = st.getBlock().asItem();
        if (item == Items.AIR) return 0;
        if (st.getBlock() instanceof DoorBlock && st.getValue(DoorBlock.HALF) == net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER) return 0;
        if (st.getBlock() instanceof BedBlock && st.getValue(BedBlock.PART) == net.minecraft.world.level.block.state.properties.BedPart.HEAD) return 0;
        return Math.round(BuildOrders.unit(level, village, item) * 100);
    }

    /** One block's labour at its trade's going rate, pennies. */
    static long labourPence(UUID village, BlockState st, int heightAbove) {
        BuildOrders.Trade tr = tradeOf(st);
        return Math.round(BuildOrders.minutes(tr, heightAbove) / 60.0 * BuildOrders.hourly(village, tr) * 100 * (100 + BuildOrders.OVERHEADS) / 100.0);
    }

    /**
     * The builders' quote for an owner's burnt house, written down as its commission (waiting for its money): every block at
     * the market's price, its trade's hours, the tools and the foreman, the builders' tenth. Returns the quote, coin.
     */
    static int commission(ServerLevel level, Villages.Village v, Disasters.Rebuild r, Insurance.Owner owner, long day) {
        UUID id = v.id();
        long materials = 0, labour = 0;
        for (Map.Entry<Long, BlockState> e : r.cells.entrySet()) {
            BlockPos p = BlockPos.of(e.getKey());
            materials += materialPence(level, id, e.getValue());
            labour += labourPence(id, e.getValue(), p.getY() - r.anchor.getY());
        }
        long margin = (materials + labour) * BuildOrders.MARGIN / 100;
        long total = materials + labour + margin;
        CompoundTag c = commissions(id).getCompound(Long.toString(r.anchor.asLong()));
        boolean fresh = c.isEmpty();
        c.putString("kind", owner.kind());
        if (owner.who() != null) c.putUUID("who", owner.who());
        c.putString("name", owner.name());
        c.putLong("quote", c.getLong("quote") + total);                     // a second fire before the first is mended adds to it
        c.putLong("margin", c.getLong("margin") + margin);
        c.putLong("day", day);
        if (fresh) c.putString("state", "waiting");
        else if ("funded".equals(c.getString("state"))) c.putString("state", "waiting");   // the new damage wants paying for too
        commissions(id).put(Long.toString(r.anchor.asLong()), c);
        Accounts.dirty();
        return (int) ((total + 99) / 100);
    }

    /**
     * The owner commissions the work: what the quote wants over what is held, out of its purse (and its household's, and
     * its savings at the bank) or a player's pack and account; a poor owner short of it helped by the council's relief; short
     * still, the house stands a ruin till it can. True if it is funded.
     */
    static boolean fund(ServerLevel level, Villages.Village v, Disasters.Rebuild r, long day) {
        UUID id = v.id();
        CompoundTag c = commissionOf(id, r.anchor);
        if (c == null) return true;
        if ("funded".equals(c.getString("state"))) return true;
        long want = c.getLong("quote") - c.getLong("escrow") - c.getLong("spent");
        int coins = (int) Math.max(0, (want + 99) / 100);
        Insurance.Owner owner = Insurance.ownerOf(id, r.anchor);
        if (owner.town()) {                                               // no longer an owner's (sold back, gone): the town's again
            refund(level, v, c, owner);
            commissions(id).remove(Long.toString(r.anchor.asLong()));
            return true;
        }
        int paid = coins <= 0 ? 0 : ownerPays(level, v, owner, coins);
        if (paid < coins) {
            int relief = relief(level, v, owner, coins, day);
            if (relief > 0 && ownerPays(level, v, owner, coins - relief) >= coins - relief) {
                paid = coins;
                c.putInt("relief", c.getInt("relief") + relief);
                Businesses.fromTreasury(id, relief * 100L);
                Villages.tell(id, day, "the council's relief gave " + relief + Homes.coins(relief) + " toward rebuilding " + r.where + " for " + owner.name());
            } else paid = 0;
        }
        if (paid < coins) {
            if (!"ruin".equals(c.getString("state"))) {
                c.putString("state", "ruin");
                c.putLong("ruinDay", day);
                r.waits = owner.name() + "'s coin: it stands a ruin";
                Disasters.record(id, day, Disasters.capital(r.where) + " stands a ruin: " + owner.name() + " cannot pay the builders' "
                    + coins + Homes.coins(coins) + ", and nobody will");
            }
            Accounts.dirty();
            return false;
        }
        c.putLong("escrow", c.getLong("escrow") + paid * 100L);
        c.putString("state", "funded");
        r.waits = "";
        Disasters.record(id, day, owner.name() + " commissioned the builders to put back " + r.where + " for " + c.getLong("quote") / 100 + " coins"
            + (c.getInt("relief") > 0 ? ", the council's relief helping" : ""));
        Accounts.dirty();
        Disasters.dirty();
        return true;
    }

    /** All of it, or none: out of the owner's purse(s) and savings, or a player's pack and account, into the builders' hold. */
    static int ownerPays(ServerLevel level, Villages.Village v, Insurance.Owner owner, int coins) {
        UUID id = v.id();
        if (coins <= 0) return 0;
        if (owner.player() && owner.who() != null) {
            ServerPlayer p = level.getServer() == null ? null : level.getServer().getPlayerList().getPlayer(owner.who());
            int paid = p != null ? PropertyBook.pay(p, id, coins, PlayerFinance.Cat.INVESTED, "rebuilding after the fire", true)
                : PropertyBook.account(id, owner.who()) >= coins ? PropertyBook.payOffline(id, owner.who(), coins, PlayerFinance.Cat.INVESTED, "rebuilding after the fire") : 0;
            if (paid > 0) Ledger.takeCoins(id, paid);                       // PropertyBook put it in the treasury: it is the builders'
            return paid;
        }
        List<VillageFolkEntity> payers = new ArrayList<>();
        if (owner.kind().equals("household") && owner.home() != null) {
            for (VillageFolkEntity f : Homes.loadedMembers(id, owner.home())) if (!f.isBaby()) payers.add(f);
        } else if (owner.who() != null) {
            VillageFolkEntity f = Homes.loaded(id, owner.who());
            if (f != null) payers.add(f);
        }
        int have = 0;
        for (VillageFolkEntity f : payers) have += f.purse() + Math.max(0, Bank.balance(f));
        if (have < coins) return 0;
        payers.sort((a, b) -> Integer.compare(b.purse() + Bank.balance(b), a.purse() + Bank.balance(a)));
        int left = coins;
        for (VillageFolkEntity f : payers) {
            if (left <= 0) break;
            if (f.purse() < left && Bank.balance(f) > 0) Bank.withdraw(id, Bank.state(id), f, left - f.purse());
            int k = Math.min(left, f.purse());
            if (k > 0 && f.spend(k)) left -= k;
        }
        return coins - left;
    }

    /** The council's relief for a poor owner: in quarters of what is short, the treasury willing; [glue5] as many quarters as the
     *  relief department is paid for (Appropriations: none starved or never voted, two at its need, three over it). */
    static int relief(ServerLevel level, Villages.Village v, Insurance.Owner owner, int coins, long day) {
        UUID id = v.id();
        double lvl = Appropriations.level(id, Appropriations.Dept.RELIEF);
        int step = !Appropriations.set(id) || Appropriations.need(id, Appropriations.Dept.RELIEF) <= 0 ? 0
            : Math.max(0, Math.min(3, (int) Math.round((Math.min(ServicesMath.MOST, lvl) - 0.5) * 4)));
        if (step <= 0 || owner.player() || owner.who() == null) return 0;
        VillageFolkEntity f = Homes.loaded(id, owner.who());
        if (f == null || Wealth.tier(f).ordinal() > Wealth.Tier.GETTING_BY.ordinal()) return 0;
        int grant = coins * step / 4;
        return Ledger.coins(id) >= grant + 20 ? grant : 0;
    }

    /** A block laid on an owner's commission: its makings' price to the market, the hand's hours into its purse. */
    static void charge(ServerLevel level, Villages.Village v, Disasters.Rebuild r, BlockState was) {
        UUID id = v.id();
        CompoundTag c = commissionOf(id, r.anchor);
        if (c == null) return;
        long mat = Math.min(materialPence(level, id, was), c.getLong("escrow"));
        if (mat > 0) {
            c.putLong("escrow", c.getLong("escrow") - mat);
            if (MarketMaker.live(id)) MarketMaker.cashIn(id, mat);
            else Businesses.toTreasury(id, mat);
            c.putLong("spent", c.getLong("spent") + mat);
        }
        long lab = Math.min(labourPence(id, was, 0), c.getLong("escrow"));
        c.putLong("labourDue", c.getLong("labourDue") + lab);
        c.putLong("escrow", c.getLong("escrow") - lab);
        c.putLong("spent", c.getLong("spent") + lab);
        long due = c.getLong("labourDue");
        if (due >= 100) {
            VillageFolkEntity hand = TownJobs.handAt(level, id, "rebuild");
            int coins = (int) (due / 100);
            if (hand != null) hand.earn(coins);
            else Businesses.toTreasury(id, coins * 100L);                  // the council's crews: the treasury's
            c.putLong("labourDue", due - coins * 100L);
            Accounts.add(c, "wages", coins);
        }
        Accounts.dirty();
    }

    /** An owner's house stands again: the builders' tenth and the odd pennies to the treasury, what was not spent back to the owner. */
    static void settleCommission(ServerLevel level, Villages.Village v, Disasters.Rebuild r, CompoundTag c, long day) {
        UUID id = v.id();
        long margin = Math.min(c.getLong("margin"), c.getLong("escrow")) + c.getLong("labourDue");
        c.putLong("escrow", c.getLong("escrow") - Math.min(c.getLong("margin"), c.getLong("escrow")));
        c.putLong("labourDue", 0);
        if (margin > 0) Businesses.toTreasury(id, margin);
        Insurance.Owner owner = Insurance.ownerOf(id, r.anchor);
        long back = refund(level, v, c, owner);
        commissions(id).remove(Long.toString(r.anchor.asLong()));
        Disasters.record(id, day, Disasters.capital(r.where) + " was rebuilt after the fire of day " + (r.day + 1) + " for " + c.getString("name") + ": "
            + r.put + (r.put == 1 ? " block" : " blocks") + " put back by the builders, " + (c.getLong("quote") - back) / 100 + " coins all told"
            + (back >= 100 ? ", " + back / 100 + " back to the owner" : ""));
        Accounts.dirty();
    }

    /** What a commission holds unspent, back to its owner (a folk's purse, a player's account); odd pennies to the treasury. Pennies. */
    static long refund(ServerLevel level, Villages.Village v, CompoundTag c, Insurance.Owner owner) {
        UUID id = v.id();
        long left = c.getLong("escrow");
        c.putLong("escrow", 0);
        if (left <= 0) return 0;
        int coins = (int) (left / 100);
        if (left % 100 != 0) Businesses.toTreasury(id, left % 100);
        UUID who = c.hasUUID("who") ? c.getUUID("who") : null;
        if (coins > 0) {
            if ("player".equals(c.getString("kind")) && who != null) {
                PropertyBook.putAccount(id, who, c.getString("name"), coins);
                PlayerFinance.internal(who, id, coins * 100L, PlayerFinance.Cat.CASHED, "the builders' money not spent on the rebuilding");
            } else {
                VillageFolkEntity f = who == null ? null : Homes.loaded(id, who);
                if (f != null) f.earn(coins);
                else Businesses.toTreasury(id, coins * 100L);
            }
        }
        return left;
    }

    /** Each morning (Insurance.morning, after the claims): each owner's commission waiting or a ruin tries again for its money. */
    static void morning(ServerLevel level, Villages.Village v, long day) {
        Disasters.Town t = Disasters.known(v.id());
        if (t == null) return;
        for (Disasters.Rebuild r : new ArrayList<>(t.rebuilds)) {
            CompoundTag c = commissionOf(v.id(), r.anchor);
            if (c == null || "funded".equals(c.getString("state")) || Insurance.pendingFor(v.id(), r.anchor)) continue;   // the adjuster first
            fund(level, v, r, day);
        }
    }

    /**
     * A burnt block paid for out of the stores: the block itself, else what it is made of. Null if paid; else
     * what the work waits for ("planks", "wool").
     */
    @Nullable
    static String pay(ServerLevel level, Villages.Village v, BlockState was) {
        Item item = was.getBlock().asItem();
        // A door's top half and a bed's head came with their other half.
        if (was.getBlock() instanceof DoorBlock && was.getValue(DoorBlock.HALF) == net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER) return null;
        if (was.getBlock() instanceof BedBlock && was.getValue(BedBlock.PART) == net.minecraft.world.level.block.state.properties.BedPart.HEAD) return null;
        if (item != Items.AIR && Crafts.take(level, v, s -> s.is(item), 1)) return null;
        if (was.is(BlockTags.WOOL) || was.is(BlockTags.WOOL_CARPETS) || was.getBlock() instanceof BedBlock) {
            if (was.getBlock() instanceof BedBlock) return Crafts.take(level, v, s -> s.is(ItemTags.WOOL), 3) && Crafts.usePlanks(level, v, 3) ? null : "wool and planks for a bed";
            return Crafts.take(level, v, s -> s.is(ItemTags.WOOL), 1) ? null : "wool";
        }
        if (was.is(BlockTags.LOGS)) return Crafts.take(level, v, s -> s.is(ItemTags.LOGS), 1) ? null : "logs";
        if (was.is(Blocks.HAY_BLOCK)) return Crafts.take(level, v, s -> s.is(Items.WHEAT), 9) ? null : "nine wheat for a bale of hay";
        if (was.is(Blocks.BOOKSHELF)) return Crafts.take(level, v, s -> s.is(Items.BOOK), 3) && Crafts.usePlanks(level, v, 6) ? null : "books for a shelf";
        if (wooden(was)) return Crafts.usePlanks(level, v, 1) ? null : "planks";
        return item == Items.AIR ? null : Crafts.named(new net.minecraft.world.item.ItemStack(item)).replaceFirst("^a ", "");
    }

    /** A wooden thing a carpenter makes of the stores' planks: planks, stairs, slabs, fences, gates, doors, trapdoors, ladders. */
    static boolean wooden(BlockState s) {
        return s.is(BlockTags.PLANKS) || s.is(BlockTags.WOODEN_STAIRS) || s.is(BlockTags.WOODEN_SLABS) || s.is(BlockTags.WOODEN_FENCES)
            || s.is(BlockTags.FENCE_GATES) || s.is(BlockTags.WOODEN_DOORS) || s.is(BlockTags.WOODEN_TRAPDOORS) || s.is(Blocks.LADDER)
            || s.is(BlockTags.WOODEN_PRESSURE_PLATES) || s.is(BlockTags.WOODEN_BUTTONS) || s.is(BlockTags.SIGNS)
            || s.is(Blocks.CRAFTING_TABLE) || s.is(Blocks.BARREL) || s.is(Blocks.COMPOSTER) || s.is(Blocks.LECTERN);
    }

    // ------------------------------------------------------------------ a bed for the night

    /** Is this folk's home burnt and waiting to be rebuilt, or under the flood? */
    static boolean displaced(VillageFolkEntity f) {
        UUID id = f.ownerId();
        BlockPos home = Homes.homeOf(f);
        if (id == null || home == null) return false;
        Disasters.Town t = Disasters.known(id);
        if (t == null) return false;
        for (Disasters.Rebuild r : t.rebuilds) if (r.anchor.equals(home)) return true;
        return t.flood != null && t.flood.homes.contains(home.asLong());
    }

    static boolean lodged(VillageFolkEntity f) {
        return LODGE.containsKey(f.getUUID());
    }

    /**
     * From the folk's tick (Disasters.hold): a folk whose home is burnt or flooded, from dusk to dawn, at a
     * neighbour's spare bed, the inn, or by the hall's fire. True while it is lodging.
     */
    static boolean lodging(VillageFolkEntity f, ServerLevel level) {
        Lodge l = LODGE.get(f.getUUID());
        long dt = level.getDayTime(), t = Math.floorMod(dt, 24000L), night = Math.floorDiv(dt - 12500L, 24000L);
        boolean dark = t >= 12500L && t < 23500L;
        if (!dark || f.isHired() || f.trip() != null || f.expedition() != null || f.getTarget() != null
                || f.stationTask() == AssistantEntity.StationTask.GUARD                // the watch keeps its night where it is
                || (l == null && (f.tickCount % 40 != 23 || !displaced(f)))) {
            if (l != null) {
                LODGE.remove(f.getUUID());
                if (f.isSleeping()) f.stopSleeping();
                if (!dark) f.brain("up and home after a night " + l.with);
            }
            return false;
        }
        long now = level.getGameTime();
        if (l == null) {
            l = find(level, f, night, now);
            if (l == null) {
                Weave.noBed(f);                                             // [weave] nowhere at all: a refugee, to a town at peace
                return false;
            }
            LODGE.put(f.getUUID(), l);
            NIGHTS.merge(f.getUUID(), 1, Integer::sum);
            if (f.isSleeping()) f.stopSleeping();
            f.clearQueue();
            f.getNavigation().stop();
            f.brain("its home is " + (Floods.homeFlooded(f) ? "under the flood" : "burnt") + ": the night " + l.with);
            if (!f.isBaby() && f.getRandom().nextInt(2) == 0) {
                FolkTalk.speak(f, FolkTalk.pick(f.getRandom(), "We're stopping " + l.with + " till the house is put right.",
                    "Home's no place to sleep just now. I'm " + l.with + ".", "Kind of them to put us up."));
            }
        }
        if (f.isSleeping()) return true;
        double d = f.blockPosition().distSqr(l.spot);
        if (d > 4.0) {
            if (d < l.best - 1.0) {
                l.best = d;
                l.progress = now;
            } else if (now - l.progress > 600 || now < l.progress) {
                BlockPos by = Trades.floorSpot(level, l.spot, 2);   // no nearer in half a minute: set down by it
                if (by != null) f.moveTo(by.getX() + 0.5, by.getY(), by.getZ() + 0.5, f.getYRot(), 0.0F);
                l.progress = now;
            }
            if (f.getNavigation().isDone() || f.tickCount - l.walkTick > 60) {
                f.walkTo(l.spot, 0.9D);
                l.walkTick = f.tickCount;
            }
            f.hobbyNow = "on their way to sleep " + l.with;
            return true;
        }
        f.getNavigation().stop();
        if (l.bed != null && level.getBlockState(l.bed).getBlock() instanceof BedBlock && !level.getBlockState(l.bed).getValue(BedBlock.OCCUPIED)) {
            f.startSleeping(l.bed);
            f.hobbyNow = "asleep " + l.with;
        } else {
            f.hobbyNow = "dozing " + l.with;
        }
        return true;
    }

    /** Where a displaced folk sleeps tonight: a neighbour's spare bed, the inn's, or by the hall. Null with nowhere. */
    @Nullable
    private static Lodge find(ServerLevel level, VillageFolkEntity f, long night, long now) {
        UUID id = f.ownerId();
        if (id == null) return null;
        BlockPos home = Homes.homeOf(f);
        Disasters.Town t = Disasters.known(id);
        java.util.Set<Long> away = new java.util.HashSet<>();
        if (t != null) {
            for (Disasters.Rebuild r : t.rebuilds) away.add(r.anchor.asLong());
            if (t.flood != null) away.addAll(t.flood.homes);
        }
        java.util.Set<BlockPos> taken = new java.util.HashSet<>();
        for (Lodge l : LODGE.values()) if (l.bed != null) taken.add(l.bed);
        BlockPos near = home != null ? home : f.blockPosition();
        BlockPos best = null;
        Homes.Home bestHome = null;
        double bd = Double.MAX_VALUE;
        for (Homes.Home h : Homes.homes(id).values()) {
            if (away.contains(h.anchor.asLong())) continue;
            for (BlockPos bed : Homes.bedsIn(level, id, h)) {
                if (taken.contains(bed) || !Homes.free(level, id, bed)) continue;
                double d = bed.distSqr(near);
                if (d < bd) { bd = d; best = bed; bestHome = h; }
            }
        }
        if (best != null) return new Lodge(best, best, "at the " + household(id, bestHome) + "'s", night, now);
        Ledger.Building inn = Inn.inn(id);
        if (inn != null && Arrived.at(level, inn.anchor())) {
            BlockPos bed = Inn.freeBed(level, id, inn);
            if (bed != null && !taken.contains(bed)) return new Lodge(bed, bed, "at the inn", night, now);
        }
        BlockPos hall = Villages.builtAt(id, "hall");
        if (hall == null) hall = Villages.builtAt(id, "townhall");
        if (hall != null) return new Lodge(null, hall, "by the meeting hall's fire", night, now);
        return null;
    }

    /** A household by its first member's family name, or "neighbours". */
    private static String household(UUID village, @Nullable Homes.Home h) {
        if (h == null || h.members.isEmpty()) return "neighbours";
        VillageFolkEntity m = Homes.loaded(village, h.members.get(0));
        if (m == null) return "neighbours";
        String name = m.displayNameCap();
        int sp = name.lastIndexOf(' ');
        return sp > 0 ? name.substring(sp + 1) : name;
    }

    // ------------------------------------------------------------------ the card

    @Nullable
    static String cardPart(VillageFolkEntity f) {
        Lodge l = LODGE.get(f.getUUID());
        if (l != null) return "sleeping " + l.with + " while their home is put right";
        if (displaced(f) && !Floods.homeFlooded(f)) return "their home was burnt: sleeping at a neighbour's till it is rebuilt";
        return null;
    }

    // ------------------------------------------------------------------ tests

    /** Tests: the burnt blocks still to put back, by building anchor. */
    public static Map<BlockPos, Integer> waitingForTests(UUID village) {
        Map<BlockPos, Integer> out = new HashMap<>();
        Disasters.Town t = Disasters.known(village);
        if (t != null) for (Disasters.Rebuild r : t.rebuilds) out.put(r.anchor, r.cells.size());
        return out;
    }

    /** Tests: the burnt blocks of the first rebuilding, place by place. */
    public static Map<BlockPos, BlockState> cellsForTests(UUID village) {
        Map<BlockPos, BlockState> out = new LinkedHashMap<>();
        Disasters.Town t = Disasters.known(village);
        if (t != null && !t.rebuilds.isEmpty()) for (Map.Entry<Long, BlockState> e : t.rebuilds.get(0).cells.entrySet()) out.put(BlockPos.of(e.getKey()), e.getValue());
        return out;
    }

    /** Tests: put back what the stores will pay for, now. Returns the blocks put back. */
    public static int workForTests(ServerLevel level, UUID village) {
        Villages.Village v = Villages.get(village);
        Disasters.Town t = Disasters.known(village);
        if (v == null || t == null) return 0;
        int n = 0;
        for (int i = 0; i < 100 && !t.rebuilds.isEmpty(); i++) {
            int k = work(level, v, t, 16);
            if (k == 0 && !t.rebuilds.isEmpty() && !t.rebuilds.get(0).waits.isEmpty()) break;
            n += k;
        }
        return n;
    }

    /** [wpc-risk] Tests: an owner's commission's state ("waiting", "funded", "ruin"), or "" for the town's own (or none). */
    public static String stateForTests(UUID village, BlockPos anchor) {
        CompoundTag c = commissionOf(village, anchor);
        return c == null ? "" : c.getString("state");
    }

    /** [wpc-risk] Tests: an owner's commission's quote, pennies (0 for none). */
    public static long quoteForTests(UUID village, BlockPos anchor) {
        CompoundTag c = commissionOf(village, anchor);
        return c == null ? 0 : c.getLong("quote");
    }

    /** Tests: what the first rebuilding waits for ("" if nothing). */
    public static String waitsForTests(UUID village) {
        Disasters.Town t = Disasters.known(village);
        return t == null || t.rebuilds.isEmpty() ? "" : t.rebuilds.get(0).waits;
    }

    /** Tests: is this folk's home burnt or flooded? */
    public static boolean displacedForTests(VillageFolkEntity f) {
        return displaced(f);
    }
}
