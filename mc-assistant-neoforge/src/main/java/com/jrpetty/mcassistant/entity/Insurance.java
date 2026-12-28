package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.entity.goal.BuildGoal;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * [wpc-risk] Insurance: an office that prices risk, takes premiums and meets claims, out of a real till.
 *
 * <ul>
 * <li><b>Who insures.</b> An insurer is a firm like any other (Enterprise, FeeFirms): a folk who sees the town's want of
 *     cover founds one, or a player charters one; its premiums are its takings, its claims its costs, its till its
 *     reserves. Where the bank stands and no firm will, the town runs a mutual: premiums into the treasury on its own
 *     tally, claims out of it as far as the tally goes (a town of twenty, the bank standing).</li>
 * <li><b>The policies.</b> <i>Buildings</i> (fire, flood, storm and siege damage) on a house; <i>contents</i> (burglary, fire
 *     and flood) on what a household keeps at home; <i>goods in transit</i>, a load on the road between towns or a ship's
 *     cargo, by the voyage. Each has a sum insured, a weekly premium and a flat excess of a tenth of any claim.</li>
 * <li><b>The premium</b> is what the office expects to pay out, a quarter over (its costs and profit), from what it can see:
 *     the house's walls (timber, thatch and wool against stone), a lit forge or a fire with timber right beside it (and
 *     whether a cauldron stands by it), a fire station in the town, the fires and floods this ground has had, the
 *     burglaries in its quarter lately, the town at war (siege), and for a load the length of its road and the war.</li>
 * <li><b>Claims.</b> After a fire, a flood or a burglary the office's loss adjuster walks the site the next morning and the
 *     claim is paid out of the till: the loss as the adjuster puts it (the rebuilding's quote, the watch's valuation of what
 *     was taken), less the excess, up to the sum insured. A padded claim is paid at the watch's figure and noted. An office
 *     that cannot meet the morning's claims pays them a share each, as far as its till goes, and goes under (a firm to the
 *     court, Enterprise.bankrupt; the mutual shut for a month); its policies lapse.</li>
 * <li><b>Who buys.</b> Folk weigh it weekly: the prudent (the thrifty, the timid, a Guardian's heart) and the comfortable buy,
 *     the reckless and the poor go without; a household unsure of the weeks ahead buys the security, one too pinched to spare
 *     the coin does not. Players buy at the bank's counter or on the Insurance page, and are handed the policy itself (a
 *     paper of the stores', written).</li>
 * </ul>
 * Kept with the town's accounts ("insurance").
 */
public final class Insurance {

    private Insurance() {}

    public static final String KIND = "insurer";
    /** A policy two coins a week to begin with (each is priced by its risk); the office's desk, ledgers and strongbox to set up. */
    public static final FeeFirms.Service SERVICE = new FeeFirms.Service("policy", "policies", 2, 3000, new Office());
    public static final String MUTUAL = "mutual";
    /** The office's loading on what it expects to pay; the excess (one in so many of the sum); days a claim waits for the adjuster. */
    static final double LOADING = 1.25;
    static final int EXCESS_PART = 10, ADJUST_DAYS = 1, SHUT_DAYS = 28, CLAIMS_KEPT = 40, GRACE_DAYS = 3;
    /** What the office expects to pay a week, in the hundred of the sum, before the risk: on a building, on contents, on a load. */
    static final double BUILDING_RATE = 0.6, CONTENTS_RATE = 0.8, TRANSIT_RATE = 0.5;

    public enum Cover {
        BUILDING("buildings", "fire, flood, storm and siege damage"),
        CONTENTS("contents", "burglary, fire and flood"),
        TRANSIT("goods in transit", "a load lost on the road or at sea");

        public final String word, perils;

        Cover(String word, String perils) {
            this.word = word;
            this.perils = perils;
        }

        @Nullable
        static Cover named(String s) {
            try { return valueOf(s.toUpperCase(Locale.ROOT)); } catch (RuntimeException e) { return null; }
        }
    }

    // ------------------------------------------------------------------ the books

    static CompoundTag book(UUID village) {
        return Accounts.sub(Accounts.town(village), "insurance");
    }

    static CompoundTag policies(UUID village) {
        return Accounts.sub(book(village), "policies");
    }

    static ListTag list(UUID village, String key) {
        CompoundTag b = book(village);
        if (!b.contains(key, Tag.TAG_LIST)) b.put(key, new ListTag());
        return b.getList(key, Tag.TAG_COMPOUND);
    }

    /** The perils this ground has had: fires, floods, burglaries, by the building's anchor. */
    static CompoundTag history(UUID village, BlockPos anchor) {
        return Accounts.sub(Accounts.sub(book(village), "history"), Long.toString(anchor.asLong()));
    }

    static long today(ServerLevel level) {
        return level.getDayTime() / 24000L;
    }

    // ------------------------------------------------------------------ the insurers

    /** An insurer: a firm, or (no firm) the town's mutual. */
    public record Insurer(@Nullable Business firm, String name) {
        public boolean mutual() { return firm == null; }

        String key() { return firm == null ? MUTUAL : firm.id; }
    }

    /** The town's mutual: open with the bank in a town of twenty, unless it is shut after a catastrophe. */
    static boolean mutualOpen(UUID village, long day) {
        if (Policies.v(village, "mutual") == 0) return false;              // [glue5] the council keeps no mutual (the book of policies)
        return Bank.open(village) && Villages.headcount(village) >= MUTUAL_FROM && Accounts.sub(book(village), "mutual").getLong("shutUntil") <= day;
    }

    /** The folk a town wants before the council will run a mutual beside its bank. */
    static final int MUTUAL_FROM = 20;

    /** The office a new policy goes to: the firm with the deepest till, else the mutual, else nobody. */
    @Nullable
    public static Insurer insurer(UUID village, long day) {
        Business best = null;
        for (Business b : FeeFirms.firms(village, KIND)) if (best == null || b.till > best.till) best = b;
        if (best != null) return new Insurer(best, best.name);
        return mutualOpen(village, day) ? new Insurer(null, "the town's mutual") : null;
    }

    /** The office a policy is with, if it still trades. */
    @Nullable
    static Insurer insurerOf(UUID village, CompoundTag pol) {
        String k = pol.getString("insurer");
        if (MUTUAL.equals(k)) return new Insurer(null, "the town's mutual");
        Business b = Businesses.of(village, k);
        return b == null || !b.open ? null : new Insurer(b, b.name);
    }

    /** What an office has to meet claims with, pennies: its till, or the mutual's tally (as far as the treasury holds it). */
    static long reserves(UUID village, Insurer i) {
        if (i.firm() != null) return Math.max(0, i.firm().till);
        long fund = Accounts.sub(book(village), "mutual").getLong("fund");
        return Math.max(0, Math.min(fund, Ledger.coins(village) * 100L));
    }

    // ------------------------------------------------------------------ the risk and the price

    /** What the office can see of a building's risk, and the week's rate it comes to (in the hundred of the sum). */
    public record Risk(double timber, boolean forge, boolean cauldron, boolean station, int fires, int floods, int burglaries, boolean war,
                       double rate, List<String> why) {}

    /** The building at this anchor in the town's ledger, or null. */
    @Nullable
    static Ledger.Building building(UUID village, BlockPos anchor) {
        return Homes.building(village, anchor);
    }

    /** A building's risk for a cover, read off its walls and what is round it, and the town's books. */
    public static Risk risk(ServerLevel level, UUID village, BlockPos anchor, Cover cover) {
        List<String> why = new ArrayList<>();
        Ledger.Building b = building(village, anchor);
        double timber = 0;
        boolean forge = false, cauldron = false;
        if (b != null && Arrived.at(level, anchor)) {
            int[] box = BuildGoal.box(b.structure(), b.anchor(), b.facing(), false);
            int solid = 0, burns = 0;
            for (int x = box[0]; x <= box[1]; x++) {
                for (int z = box[2]; z <= box[3]; z++) {
                    for (int y = anchor.getY() - 1; y <= anchor.getY() + 12; y++) {
                        BlockPos p = new BlockPos(x, y, z);
                        BlockState st = level.getBlockState(p);
                        if (st.isAir() || !st.getFluidState().isEmpty()) continue;
                        solid++;
                        if (st.isFlammable(level, p, Direction.UP)) burns++;
                    }
                }
            }
            timber = solid == 0 ? 0 : burns / (double) solid;
            // A forge or a fire with timber right beside it, in the house or just outside it (FireSafety's own test).
            for (int x = box[0] - 4; x <= box[1] + 4 && !forge; x++) {
                for (int z = box[2] - 4; z <= box[3] + 4 && !forge; z++) {
                    for (int y = anchor.getY() - 1; y <= anchor.getY() + 6; y++) {
                        BlockPos p = new BlockPos(x, y, z);
                        BlockState st = level.getBlockState(p);
                        if (!(st.getBlock() instanceof AbstractFurnaceBlock) && !(st.getBlock() instanceof CampfireBlock)) continue;
                        if (!FireSafety.burnables(level, p).isEmpty()) {
                            forge = true;
                            cauldron = FireSafety.cauldronNear(level, p);
                            break;
                        }
                    }
                }
            }
        }
        Disasters.Town t = Disasters.known(village);
        boolean station = t != null && t.station;
        CompoundTag h = history(village, anchor);
        int fires = Math.min(3, h.getInt("fires")), floods = Math.min(3, h.getInt("floods"));
        int burglaries = Math.min(6, burglariesNear(village, anchor, today(level)));
        boolean war = WarFooting.footing(village) == Wars.Footing.WAR;
        double rate;
        if (cover == Cover.CONTENTS) {
            rate = CONTENTS_RATE * (1 + 0.5 * timber) * (1 + 0.15 * burglaries) * (war ? 1.2 : 1.0);
            if (burglaries > 0) why.add(burglaries + (burglaries == 1 ? " burglary" : " burglaries") + " in the quarter lately");
        } else {
            rate = BUILDING_RATE * (1 + 1.5 * timber) * (forge ? (cauldron ? 1.3 : 1.6) : 1.0) * (station ? 0.85 : 1.0)
                * (1 + 0.25 * fires) * (1 + 0.3 * floods) * (war ? 1.5 : 1.0) * (1 + 0.03 * burglaries);
            if (forge) why.add(cauldron ? "a fire beside timber, a cauldron near" : "a lit forge with timber right beside it");
            if (station) why.add("a fire station in the town");
        }
        if (timber >= 0.5) why.add("mostly timber (" + Math.round(timber * 100) + "% of it burns)");
        else if (timber <= 0.15 && b != null) why.add("stone, or near enough");
        if (fires > 0) why.add(fires + (fires == 1 ? " fire" : " fires") + " on this ground before");
        if (floods > 0) why.add(floods + (floods == 1 ? " flood" : " floods") + " here before");
        if (war) why.add("the town at war: a siege's damage");
        return new Risk(timber, forge, cauldron, station, fires, floods, burglaries, war, rate, why);
    }

    static int burglariesNear(UUID village, BlockPos at, long day) {
        int n = 0;
        for (Crime.Case c : Crime.cases(village)) {
            if (c.kind != Crime.Kind.BURGLARY || day - c.day > 28 || c.day > day) continue;
            if (c.where.distSqr(at) <= 48 * 48) n++;
        }
        return n;
    }

    /** A quote: the cover, the sum insured (coin), the week's premium, the excess, why, and on what. */
    public record Quote(Cover cover, int sum, int premium, int excess, Risk risk, String what) {}

    /** What it would cost to insure this house (buildings: its rebuilding cost; contents: what its household keeps at home). */
    public static Quote quote(ServerLevel level, UUID village, Homes.Home h, Cover cover) {
        int sum = cover == Cover.CONTENTS ? contentsOf(village, h) : (int) Math.max(10, Math.round(HousingMarket.worth(village, h)));
        Risk r = risk(level, village, h.anchor, cover);
        return price(cover, sum, r, address(village, h));
    }

    static Quote price(Cover cover, int sum, Risk r, String what) {
        int premium = (int) Math.max(1, Math.ceil(sum * r.rate() / 100.0 * LOADING - 1e-9));
        int excess = Math.max(1, sum / EXCESS_PART);
        return new Quote(cover, sum, premium, excess, r, what);
    }

    /** What a household keeps at home, by BaseWorth: ten coins at the least. */
    static int contentsOf(UUID village, Homes.Home h) {
        int n = 0;
        for (VillageFolkEntity f : Homes.loadedMembers(village, h)) if (!f.isBaby()) n += Possessions.homeWorth(f);
        return Math.max(10, n);
    }

    static String address(UUID village, Homes.Home h) {
        Villages.Village v = Villages.get(village);
        return v == null ? "a house" : Homes.address(village, v, h);
    }

    // ------------------------------------------------------------------ policies

    /** The live policy of this cover on this house, or null. */
    @Nullable
    public static CompoundTag policyOn(UUID village, BlockPos anchor, Cover cover) {
        CompoundTag all = policies(village);
        for (String k : all.getAllKeys()) {
            CompoundTag p = all.getCompound(k);
            if (!p.getBoolean("lapsed") && p.getLong("anchor") == anchor.asLong() && cover.name().equals(p.getString("cover"))) return p;
        }
        return null;
    }

    /** A player's live policies here. */
    public static List<CompoundTag> playerPolicies(UUID village, UUID player) {
        List<CompoundTag> out = new ArrayList<>();
        CompoundTag all = policies(village);
        for (String k : all.getAllKeys()) {
            CompoundTag p = all.getCompound(k);
            if (p.getBoolean("player") && p.hasUUID("holder") && player.equals(p.getUUID("holder"))) out.add(p);
        }
        return out;
    }

    /** A policy written: on the books, its first week paid. */
    static CompoundTag write(UUID village, Quote q, UUID holder, String holderName, boolean player, Insurer ins, BlockPos anchor, long day) {
        CompoundTag b = book(village);
        int id = b.getInt("next") + 1;
        b.putInt("next", id);
        CompoundTag p = new CompoundTag();
        p.putInt("id", id);
        p.putString("cover", q.cover().name());
        p.putUUID("holder", holder);
        p.putString("holderName", holderName);
        p.putBoolean("player", player);
        p.putString("insurer", ins.key());
        p.putString("insurerName", ins.name());
        p.putLong("anchor", anchor.asLong());
        p.putString("what", q.what());
        p.putInt("sum", q.sum());
        p.putInt("premium", q.premium());
        p.putInt("excess", q.excess());
        p.putLong("since", day);
        p.putLong("due", day + 7);
        p.putString("why", String.join("; ", q.risk().why()));
        policies(village).put(Integer.toString(id), p);
        Accounts.add(b, "written", 1);
        Accounts.dirty();
        return p;
    }

    /** A folk pays a premium to the office: into the firm's till (its takings) or the treasury on the mutual's tally. */
    static boolean premiumFromFolk(ServerLevel level, UUID village, Insurer ins, VillageFolkEntity f, int coins) {
        if (ins.firm() != null) return FeeFirms.chargeFolk(level, ins.firm(), f, coins, "policy", 1);
        if (f.purse() < coins || !f.spend(coins)) return false;
        toMutual(village, coins * 100L);
        return true;
    }

    /** A player pays a premium: out of its pack, then its account; to the office. Coins paid (all or none). */
    static int premiumFromPlayer(ServerLevel level, UUID village, Insurer ins, ServerPlayer p, int coins, String why) {
        int paid = PropertyBook.pay(p, village, coins, PlayerFinance.Cat.PREMIUMS, why, true);
        if (paid <= 0) return 0;
        afterPlayerPaid(level, village, ins, paid, p.getGameProfile().getName());
        return paid;
    }

    /** A player away: out of its account only, all or none. */
    static int premiumOffline(ServerLevel level, UUID village, Insurer ins, UUID player, int coins, String why) {
        if (PropertyBook.account(village, player) < coins) return 0;
        int paid = PropertyBook.payOffline(village, player, coins, PlayerFinance.Cat.PREMIUMS, why);
        if (paid <= 0) return 0;
        afterPlayerPaid(level, village, ins, paid, null);
        return paid;
    }

    /** PropertyBook put the player's coin in the treasury: to the firm's till (booked as its takings), or kept on the mutual's tally. */
    private static void afterPlayerPaid(ServerLevel level, UUID village, Insurer ins, int paid, @Nullable String who) {
        if (ins.firm() != null) {
            ins.firm().till += Businesses.fromTreasury(village, paid * 100L);
            FeeFirms.fee(level, village, ins.firm(), "policy", 1, paid * 100L, who, true);
        } else {
            Accounts.add(Accounts.sub(book(village), "mutual"), "fund", paid * 100L);
            TownBudget.in(village, PREMIUMS, paid * 100L);   // [glue5] its own line in the treasury's accounts
        }
    }

    static void toMutual(UUID village, long pence) {
        Businesses.toTreasury(village, pence);
        Accounts.add(Accounts.sub(book(village), "mutual"), "fund", pence);
        TownBudget.in(village, PREMIUMS, pence);
        Accounts.dirty();
    }

    /** A folk household takes out a policy on a house: the first week paid out of the holder's purse. The policy, or null. */
    @Nullable
    static CompoundTag folkBuys(ServerLevel level, Villages.Village v, VillageFolkEntity holder, Homes.Home h, Cover cover, long day) {
        UUID id = v.id();
        Insurer ins = insurer(id, day);
        if (ins == null || policyOn(id, h.anchor, cover) != null) return null;
        Quote q = quote(level, id, h, cover);
        if (!premiumFromFolk(level, id, ins, holder, q.premium())) return null;
        CompoundTag p = write(id, q, holder.getUUID(), holder.displayNameCap(), false, ins, h.anchor, day);
        Villages.tell(id, day, holder.displayNameCap() + " insured " + q.what() + " (" + cover.word + ") with " + ins.name() + ": " + q.sum()
            + " coins of cover at " + q.premium() + Homes.coins(q.premium()) + " a week");
        holder.persona().remember(day, "I insured " + q.what() + " with " + ins.name(), 2);
        return p;
    }

    /** A player takes out a policy on a house it owns or lives in. The answer in words ("!" first if it could not). */
    public static String playerBuys(ServerLevel level, ServerPlayer p, UUID village, long anchor, Cover cover) {
        long day = today(level);
        Homes.Home h = Homes.homes(village).get(anchor);
        if (h == null) return "!That isn't a house on the town's books.";
        if (!insurable(village, h, p.getUUID(), cover)) return "!You can only insure a house you own" + (cover == Cover.CONTENTS ? " or rent" : "") + ".";
        Insurer ins = insurer(village, day);
        if (ins == null) return "!There is nobody here to insure you: no insurer has opened, and the town's mutual wants a bank.";
        if (policyOn(village, h.anchor, cover) != null) return "!" + capital(address(village, h)) + " is insured for that already.";
        Quote q = quote(level, village, h, cover);
        if (premiumFromPlayer(level, village, ins, p, q.premium(), "insurance on " + q.what()) <= 0)
            return "!The first week's premium is " + q.premium() + Homes.coins(q.premium()) + ", and you haven't it on you or in the bank.";
        CompoundTag pol = write(village, q, p.getUUID(), p.getGameProfile().getName(), true, ins, h.anchor, day);
        handPolicy(level, p, village, pol);
        Advancements.grant(p, Advancements.COVERED);
        Villages.tell(village, day, p.getGameProfile().getName() + " insured " + q.what() + " (" + cover.word + ") with " + ins.name());
        return "Insured with " + ins.name() + ": " + q.sum() + "c of cover on " + q.what() + " (" + cover.perils + "), " + q.premium()
            + "c a week, the first paid; an excess of a tenth of any claim (" + q.excess() + "c at most).";
    }

    /** Is this house the player's to insure for this cover: its own (buildings or contents), or its home as a tenant (contents)? */
    static boolean insurable(UUID village, Homes.Home h, UUID player, Cover cover) {
        if (h.tenure == Homes.Tenure.PLAYER && player.equals(h.landlord)) return true;
        return cover == Cover.CONTENTS && Tenancy.held(h.anchor) && h.anchor.equals(Tenancy.home(village, player));
    }

    /** The policy as a paper in the player's hand: a sheet of the stores' paper, written up (none left: the books are enough). */
    static void handPolicy(ServerLevel level, ServerPlayer p, UUID village, CompoundTag pol) {
        Villages.Village v = Villages.get(village);
        if (v == null || !Crafts.take(level, v, s -> s.is(net.minecraft.world.item.Items.PAPER), 1)) return;
        net.minecraft.world.item.ItemStack doc = com.jrpetty.mcassistant.item.PolicyItem.of(Villages.name(village), pol);
        if (!p.getInventory().add(doc)) p.drop(doc, false);
    }

    /** A player gives up a policy (no refund of the week paid). */
    public static String playerCancels(ServerLevel level, ServerPlayer p, UUID village, int id) {
        CompoundTag pol = policies(village).getCompound(Integer.toString(id));
        if (pol.isEmpty() || !pol.getBoolean("player") || !p.getUUID().equals(pol.getUUID("holder"))) return "!That is not your policy.";
        if (pol.getBoolean("lapsed")) return "!It has lapsed already.";
        lapse(village, pol, "given up by its holder", today(level));
        return "Your policy on " + pol.getString("what") + " is given up from today.";
    }

    static void lapse(UUID village, CompoundTag pol, String why, long day) {
        pol.putBoolean("lapsed", true);
        pol.putString("lapsedWhy", why);
        pol.putLong("lapsedDay", day);
        Accounts.dirty();
    }

    // ------------------------------------------------------------------ the week's premiums

    /** Each policy due: its week's premium out of its holder (a folk's purse; a player's pack or account); unpaid past grace, lapsed. */
    static void premiums(ServerLevel level, Villages.Village v, long day) {
        UUID id = v.id();
        CompoundTag all = policies(id);
        for (String k : new ArrayList<>(all.getAllKeys())) {
            CompoundTag pol = all.getCompound(k);
            if (pol.getBoolean("lapsed") || pol.getLong("due") > day) continue;
            Insurer ins = insurerOf(id, pol);
            if (ins == null) { lapse(id, pol, "its insurer has closed", day); continue; }
            int coins = pol.getInt("premium");
            boolean paid = false;
            UUID holder = pol.getUUID("holder");
            if (pol.getBoolean("player")) {
                ServerPlayer p = level.getServer() == null ? null : level.getServer().getPlayerList().getPlayer(holder);
                paid = (p != null ? premiumFromPlayer(level, id, ins, p, coins, "insurance on " + pol.getString("what"))
                    : premiumOffline(level, id, ins, holder, coins, "insurance on " + pol.getString("what"))) > 0;
            } else {
                VillageFolkEntity f = Homes.loaded(id, holder);
                paid = f != null && premiumFromFolk(level, id, ins, f, coins);
            }
            if (paid) {
                pol.putLong("due", pol.getLong("due") + 7);
                Accounts.add(pol, "paidIn", coins);
            } else if (day - pol.getLong("due") >= GRACE_DAYS) {
                lapse(id, pol, "its premium unpaid", day);
                Villages.tell(id, day, pol.getString("holderName") + "'s insurance on " + pol.getString("what") + " lapsed: its premium unpaid");
            }
        }
    }

    // ------------------------------------------------------------------ claims

    /** A claim lodged: for the adjuster to see tomorrow. */
    static void lodge(UUID village, CompoundTag pol, String peril, int loss, @Nullable Integer watchFigure, String note, long day) {
        CompoundTag c = new CompoundTag();
        c.putInt("policy", pol.getInt("id"));
        c.putString("peril", peril);
        c.putInt("loss", Math.max(0, loss));
        if (watchFigure != null) c.putInt("watch", watchFigure);
        c.putString("note", note);
        c.putLong("day", day);
        c.putLong("adjust", day + ADJUST_DAYS);
        list(village, "pending").add(c);
        Accounts.dirty();
    }

    /** The morning's claims: each the adjuster has walked paid, the office's till shared out pro rata if it cannot meet them all. */
    static void settle(ServerLevel level, Villages.Village v, long day) {
        UUID id = v.id();
        ListTag pending = list(id, "pending");
        if (pending.isEmpty()) return;
        Map<String, List<CompoundTag>> byOffice = new LinkedHashMap<>();
        Map<String, Insurer> offices = new LinkedHashMap<>();
        for (int i = pending.size() - 1; i >= 0; i--) {
            CompoundTag c = pending.getCompound(i);
            if (c.getLong("adjust") > day) continue;
            pending.remove(i);
            CompoundTag pol = policies(id).getCompound(Integer.toString(c.getInt("policy")));
            if (pol.isEmpty()) continue;
            Insurer ins = insurerOf(id, pol);
            if (ins == null) { record(id, pol, c, 0, "its insurer had closed", day); continue; }
            offices.put(ins.key(), ins);
            byOffice.computeIfAbsent(ins.key(), k -> new ArrayList<>()).add(c);
        }
        for (Map.Entry<String, List<CompoundTag>> e : byOffice.entrySet()) {
            Insurer ins = offices.get(e.getKey());
            String adjuster = adjuster(id, ins);
            long due = 0;
            List<long[]> each = new ArrayList<>();
            for (CompoundTag c : e.getValue()) {
                CompoundTag pol = policies(id).getCompound(Integer.toString(c.getInt("policy")));
                long owed = owed(pol, c) * 100L;
                each.add(new long[]{ owed });
                due += owed;
            }
            long have = reserves(id, ins);
            boolean bust = due > have;
            double share = due <= 0 ? 1.0 : Math.min(1.0, have / (double) due);
            for (int i = 0; i < e.getValue().size(); i++) {
                CompoundTag c = e.getValue().get(i);
                CompoundTag pol = policies(id).getCompound(Integer.toString(c.getInt("policy")));
                long pay = (long) Math.floor(each.get(i)[0] * share / 100.0) * 100L;
                long got = payFrom(level, id, ins, pay, day, pol);
                payTo(level, id, pol, got);
                Accounts.add(pol, "claims", 1);
                Accounts.add(pol, "paidOut", got / 100);
                String padded = c.contains("watch") && c.getInt("loss") > c.getInt("watch") ? "; the claim was padded: paid at the watch's figure" : "";
                record(id, pol, c, (int) (got / 100), adjuster + " walked " + c.getString("note") + (bust ? "; the office could pay only "
                    + Math.round(share * 100) + " in the hundred" : "") + padded, day);
                Villages.tell(id, day, ins.name() + "'s loss adjuster, " + adjuster + ", saw " + c.getString("note") + ": " + got / 100 + " coins paid to "
                    + pol.getString("holderName") + (bust ? " (a share of what was owed)" : ""));
            }
            if (bust) bust(level, v, ins, day, due - have);
        }
        Accounts.dirty();
    }

    /**
     * What a claim is owed, coin: the loss as the adjuster puts it (a padded one at the watch's figure), within the sum, less
     * the excess: a tenth of it, a coin at the least, and never more than the policy's own (a tenth of its sum).
     */
    static int owed(CompoundTag pol, CompoundTag c) {
        int loss = c.getInt("loss");
        if (c.contains("watch")) loss = Math.min(loss, c.getInt("watch"));
        int covered = Math.min(pol.getInt("sum"), loss);
        return Math.max(0, covered - excessOn(pol, covered));
    }

    /** The excess on a claim of so much: a tenth of it, a coin at the least, the policy's tenth of its sum at the most. */
    public static int excessOn(CompoundTag pol, int covered) {
        return Math.max(1, Math.min(pol.getInt("excess"), covered / EXCESS_PART));
    }

    /** Is a claim on a policy on this building still waiting for the adjuster? */
    public static boolean pendingFor(UUID village, BlockPos anchor) {
        ListTag pending = list(village, "pending");
        for (int i = 0; i < pending.size(); i++) {
            CompoundTag pol = policies(village).getCompound(Integer.toString(pending.getCompound(i).getInt("policy")));
            if (pol.getLong("anchor") == anchor.asLong() && !Cover.TRANSIT.name().equals(pol.getString("cover"))) return true;
        }
        return false;
    }

    /** The adjuster's name: the firm's hand or founder, or the bank's clerk for the mutual. */
    static String adjuster(UUID village, Insurer ins) {
        if (ins.firm() != null) {
            for (VillageFolkEntity f : Enterprise.hands(village, ins.firm())) return f.displayNameCap();
            CompoundTag r = FeeFirms.record(village, ins.firm());
            if (r != null && r.hasUUID("founder")) {
                VillageFolkEntity f = Homes.loaded(village, r.getUUID("founder"));
                if (f != null) return f.displayNameCap();
            }
            return "its clerk";
        }
        return "the bank's clerk";
    }

    /** So much out of the office (never more than it holds): the firm's till, its costs on the day; or the mutual's tally out of the treasury. */
    static long payFrom(ServerLevel level, UUID village, Insurer ins, long pence, long day, CompoundTag pol) {
        if (pence <= 0) return 0;
        Business b = ins.firm();
        if (b != null) {
            long got = Math.min(pence, Math.max(0, b.till)) / 100 * 100;
            b.till -= got;
            Business.Day d = b.today(Businesses.today(level));
            d.other += got;
            d.spent("other", "claims it paid out", got);                               // [biz7]
            b.allTime.other += got;
            b.note(Businesses.today(level), "a claim met: " + Businesses.pence(got) + " to " + pol.getString("holderName"));
            Businesses.dirty();
            return got;
        }
        CompoundTag m = Accounts.sub(book(village), "mutual");
        long got = Businesses.fromTreasury(village, Math.min(pence, Math.max(0, m.getLong("fund"))));
        m.putLong("fund", m.getLong("fund") - got);
        claimed(m, day, got);
        return got;
    }

    /** [glue5] The mutual's premiums, as the treasury's accounts name them (TownBudget's revenue by kind). */
    public static final String PREMIUMS = "the mutual's premiums";

    /** [glue5] A claim met out of the treasury on the mutual's tally, kept by day for the week's accounts. */
    private static void claimed(CompoundTag m, long day, long pence) {
        long[] d = m.getLongArray("cday"), p = m.getLongArray("cpaid");
        if (d.length != 7) { d = new long[7]; p = new long[7]; java.util.Arrays.fill(d, -99); }
        int i = (int) Math.floorMod(day, 7L);
        if (d[i] != day) { d[i] = day; p[i] = 0; }
        p[i] += pence;
        m.putLongArray("cday", d);
        m.putLongArray("cpaid", p);
    }

    /** [glue5] What the mutual paid out in claims the last seven days, coins. */
    public static int mutualClaimsWeek(UUID village, long day) {
        CompoundTag m = Accounts.sub(book(village), "mutual");
        long[] d = m.getLongArray("cday"), p = m.getLongArray("cpaid");
        long n = 0;
        for (int i = 0; i < Math.min(d.length, p.length); i++) if (day - d[i] < 7 && day >= d[i]) n += p[i];
        return (int) (n / 100);
    }

    /** A claim's coin to its holder: a folk's purse, a player's account (booked), the market's cash for a load. */
    static void payTo(ServerLevel level, UUID village, CompoundTag pol, long pence) {
        if (pence <= 0) return;
        int coins = (int) (pence / 100);
        if (pence % 100 != 0) Businesses.toTreasury(village, pence % 100);
        if (coins <= 0) return;
        if (pol.getString("cover").equals(Cover.TRANSIT.name()) && pol.getBoolean("market")) {
            MarketMaker.cashIn(village, coins * 100L);
            return;
        }
        UUID holder = pol.getUUID("holder");
        if (pol.getBoolean("player")) {
            PropertyBook.putAccount(village, holder, pol.getString("holderName"), coins);
            PlayerFinance.internal(holder, village, coins * 100L, PlayerFinance.Cat.CLAIMS, "insurance claim on " + pol.getString("what"));
            return;
        }
        VillageFolkEntity f = Homes.loaded(village, holder);
        if (f != null) f.earn(coins);
        else Businesses.toTreasury(village, coins * 100L);              // the holder gone: its estate the town's
    }

    /** A claim on the record (the Insurance page, the bank's counter). */
    static void record(UUID village, CompoundTag pol, CompoundTag c, int paid, String note, long day) {
        CompoundTag r = new CompoundTag();
        r.putLong("day", day);
        r.putInt("policy", pol.getInt("id"));
        r.putString("holder", pol.getString("holderName"));
        if (pol.hasUUID("holder")) r.putUUID("holderId", pol.getUUID("holder"));
        r.putString("cover", pol.getString("cover"));
        r.putString("peril", c.getString("peril"));
        r.putInt("loss", c.getInt("loss"));
        r.putInt("paid", paid);
        r.putString("insurer", pol.getString("insurerName"));
        r.putString("note", note);
        ListTag l = list(village, "claims");
        l.add(r);
        while (l.size() > CLAIMS_KEPT) l.remove(0);
        Accounts.add(book(village), "paidAll", paid);
    }

    /** An office that could not meet its claims: a firm to the court, the mutual shut a month; its policies lapse. */
    static void bust(ServerLevel level, Villages.Village v, Insurer ins, long day, long shortBy) {
        UUID id = v.id();
        CompoundTag all = policies(id);
        for (String k : all.getAllKeys()) {
            CompoundTag p = all.getCompound(k);
            if (!p.getBoolean("lapsed") && ins.key().equals(p.getString("insurer"))) lapse(id, p, ins.name() + " went under", day);
        }
        Accounts.add(book(id), "busts", 1);
        Villages.tell(id, day, ins.name() + " could not meet its claims (" + Businesses.pence(shortBy) + " short): its policyholders were paid a share, and it is finished");
        if (ins.firm() != null) Enterprise.bankrupt(level, id, ins.firm(), day, "claims it could not meet, " + Businesses.pence(shortBy) + " beyond its reserves");
        else Accounts.sub(book(id), "mutual").putLong("shutUntil", day + SHUT_DAYS);
    }

    // ------------------------------------------------------------------ the perils

    /** Who owns a building, for its rebuilding and its cover: the town, a folk (a household, or a landlord), or a player. */
    public record Owner(String kind, @Nullable UUID who, String name, @Nullable Homes.Home home) {
        public boolean town() { return kind.equals("town"); }

        public boolean player() { return kind.equals("player"); }
    }

    /** The owner of the building at this anchor. */
    public static Owner ownerOf(UUID village, BlockPos anchor) {
        Homes.Home h = Homes.homes(village).get(anchor.asLong());
        if (h == null || Homes.seat(h) || Flats.isFlat(h)) return new Owner("town", null, "the town", h);
        if (h.tenure == Homes.Tenure.PLAYER && h.landlord != null) return new Owner("player", h.landlord, h.landlordName, h);
        if (Homes.folkLet(h)) return new Owner("landlord", h.landlord, h.landlordName, h);
        if (h.tenure == Homes.Tenure.OWNED && !h.members.isEmpty()) {
            VillageFolkEntity lead = null;
            for (VillageFolkEntity f : Homes.loadedMembers(village, h)) if (!f.isBaby() && (lead == null || f.purse() > lead.purse())) lead = f;
            UUID who = lead != null ? lead.getUUID() : h.members.get(0);
            return new Owner("household", who, lead != null ? lead.displayNameCap() : "its household", h);
        }
        return new Owner("town", null, "the town", h);
    }

    /**
     * A fire out (Rebuilding.afterFire): written on the ground's history; a claim lodged on the building's policy for the
     * rebuilding's quote, and on the contents' for what the flames reached. True if the building was insured.
     */
    public static boolean fire(ServerLevel level, UUID village, BlockPos anchor, int quoteCoins, int burnt, String cause, long day) {
        CompoundTag h = history(village, anchor);
        h.putInt("fires", h.getInt("fires") + 1);
        h.putLong("lastFire", day);
        String where = place(village, anchor);
        CompoundTag b = policyOn(village, anchor, Cover.BUILDING);
        if (b != null) lodge(village, b, "fire", quoteCoins, null, "the burnt house, " + where + " (" + burnt + " blocks burnt, " + cause + ")", day);
        CompoundTag c = policyOn(village, anchor, Cover.CONTENTS);
        if (c != null && burnt >= 6) {
            int loss = (int) Math.round(c.getInt("sum") * Math.min(1.0, burnt / 40.0));
            lodge(village, c, "fire", loss, null, "what the fire spoiled in " + where, day);
        }
        Accounts.dirty();
        return b != null;
    }

    /** The flood on a house's floor (Floods): its history; a claim on its contents (a quarter of them spoilt) and its walls' mending. */
    public static void flood(ServerLevel level, UUID village, BlockPos anchor, long day) {
        CompoundTag h = history(village, anchor);
        if (h.getLong("lastFlood") == day) return;
        h.putInt("floods", h.getInt("floods") + 1);
        h.putLong("lastFlood", day);
        String where = place(village, anchor);
        CompoundTag c = policyOn(village, anchor, Cover.CONTENTS);
        if (c != null) lodge(village, c, "flood", c.getInt("sum") / 4, null, "the flood's mark on " + where, day);
        CompoundTag b = policyOn(village, anchor, Cover.BUILDING);
        if (b != null) lodge(village, b, "flood", Math.max(1, b.getInt("sum") / 12), null, "the flood's damage to " + where, day);
        Accounts.dirty();
    }

    /**
     * A burglary reported (Crime.report): the victim's home's contents policy claims what was taken, at the watch's valuation.
     * Now and then a hard-up, careless holder pads it; the adjuster pays the watch's figure, and it is noted.
     */
    public static void burglary(ServerLevel level, UUID village, Crime.Case c) {
        if (c.kind != Crime.Kind.BURGLARY || c.victim() == null) return;
        long day = today(level);
        BlockPos home = null;
        Homes.Home h = Homes.homeOf(village, c.victim());
        if (h != null) home = h.anchor;
        if (home == null) return;
        CompoundTag hist = history(village, home);
        hist.putInt("burglaries", hist.getInt("burglaries") + 1);
        CompoundTag pol = policyOn(village, home, Cover.CONTENTS);
        if (pol == null) return;
        int worth = Math.max(1, c.worth() + c.coins());
        int claimed = worth;
        VillageFolkEntity victim = Homes.loaded(village, c.victim());
        if (victim != null && Wealth.tier(victim).ordinal() <= Wealth.Tier.GETTING_BY.ordinal()
                && Temperament.marks(victim).contains(Temperament.Mark.CARELESS) && level.getRandom().nextInt(10) == 0) {
            claimed = worth * 3 / 2 + 1;                                   // padded; the watch's book says otherwise
            Accounts.add(book(village), "padded", 1);
        }
        lodge(village, pol, "burglary", claimed, worth, "the house that was robbed, " + place(village, home) + " (" + c.goods() + ")", day);
    }

    static String place(UUID village, BlockPos anchor) {
        Homes.Home h = Homes.homes(village).get(anchor.asLong());
        return h != null ? address(village, h) : "the building at " + anchor.toShortString();
    }

    // ------------------------------------------------------------------ goods in transit

    /**
     * [wpc-risk] A load bought of another town (EconRegion.strike): the buying market insures it with the town's office if it
     * has one and the premium is worth paying; out of the market's cash into the office. Returns the premium paid, coin.
     */
    public static int insureLoad(ServerLevel level, UUID buyer, UUID shipment, long goodsPence, double roadBlocks, String what) {
        long day = today(level);
        Insurer ins = insurer(buyer, day);
        if (ins == null || goodsPence < 300) return 0;
        int sum = (int) (goodsPence / 100);
        double rate = TRANSIT_RATE + Shipments.ROAD_LOSS_PER_THOUSAND * roadBlocks / 1000.0;
        if (WarFooting.footing(buyer) == Wars.Footing.WAR) rate *= 2;
        if (Raids.raided(buyer)) rate *= 1.5;
        List<String> why = new ArrayList<>();
        why.add(Math.round(roadBlocks) + " blocks of road");
        Quote q = price(Cover.TRANSIT, sum, new Risk(0, false, false, false, 0, 0, 0, false, rate, why), what);
        long cash = MarketMaker.cashOut(buyer, q.premium() * 100L);
        if (cash < q.premium() * 100L) { MarketMaker.cashIn(buyer, cash); return 0; }
        if (ins.firm() != null) {
            ins.firm().till += cash;
            FeeFirms.fee(level, buyer, ins.firm(), "policy", 1, cash, "the market", false);
        } else toMutual(buyer, cash);
        CompoundTag p = write(buyer, q, new UUID(0, 0), "the market", false, ins, BlockPos.ZERO, day);
        p.putBoolean("market", true);
        p.putString("shipment", shipment.toString());
        p.putLong("due", Long.MAX_VALUE);                                  // by the journey: no weekly premium
        return q.premium();
    }

    /** A load lost on the road (EconRegion.lost): if it was insured, the claim lodged and settled now (the road's report is the adjuster's). */
    public static boolean claimLoad(ServerLevel level, UUID buyer, UUID shipment, String why) {
        CompoundTag all = policies(buyer);
        for (String k : all.getAllKeys()) {
            CompoundTag p = all.getCompound(k);
            if (p.getBoolean("lapsed") || !shipment.toString().equals(p.getString("shipment"))) continue;
            long day = today(level);
            CompoundTag c = new CompoundTag();
            c.putString("peril", "lost load");
            c.putInt("loss", p.getInt("sum"));
            c.putString("note", "the load lost on the road (" + why + ")");
            c.putLong("day", day);
            c.putLong("adjust", day);
            c.putInt("policy", p.getInt("id"));
            list(buyer, "pending").add(c);
            Villages.Village v = Villages.get(buyer);
            if (v != null) settle(level, v, day);
            lapse(buyer, p, "its journey over", day);
            return true;
        }
        return false;
    }

    /** A load that came in: its journey's policy closed. */
    public static void loadArrived(UUID buyer, UUID shipment, long day) {
        CompoundTag all = policies(buyer);
        for (String k : all.getAllKeys()) {
            CompoundTag p = all.getCompound(k);
            if (!p.getBoolean("lapsed") && shipment.toString().equals(p.getString("shipment"))) lapse(buyer, p, "delivered", day);
        }
    }

    /**
     * [wpc-risk] A ship's cargo insured for a voyage (Voyages): the home town's insurer firm takes the premium out of the
     * treasury into its till. With no insurer firm in the town she sails uninsured (the town carries its own risk). Coin paid.
     */
    public static int shipPremium(ServerLevel level, UUID home, String ship, int worth) {
        long day = today(level);
        Insurer ins = insurer(home, day);
        if (ins == null || ins.firm() == null || worth <= 0) return 0;
        int premium = Math.max(1, worth * HarbourConfig.insurancePercent() / 100);
        if (Ledger.takeCoins(home, premium) < premium) return 0;
        ins.firm().till += premium * 100L;
        FeeFirms.fee(level, home, ins.firm(), "policy", 1, premium * 100L, "the town's ship " + ship, false);
        CompoundTag v = Accounts.sub(Accounts.sub(book(home), "ships"), ship);
        v.putString("insurer", ins.firm().id);
        v.putInt("worth", worth);
        v.putLong("day", day);
        return premium;
    }

    /** A ship lost at sea: her voyage's insurer pays the cargo's worth into the treasury, as far as its till goes. Coin paid. */
    public static int shipClaim(ServerLevel level, UUID home, String ship) {
        CompoundTag ships = Accounts.sub(book(home), "ships");
        if (!ships.contains(ship)) return 0;
        CompoundTag s = ships.getCompound(ship);
        ships.remove(ship);
        Business b = Businesses.of(home, s.getString("insurer"));
        if (b == null || !b.open) return 0;
        long day = today(level);
        long owed = s.getInt("worth") * 100L;
        long got = Math.min(owed, Math.max(0, b.till)) / 100 * 100;
        b.till -= got;
        Business.Day d = b.today(Businesses.today(level));
        d.other += got;
        d.spent("other", "claims it paid out", got);                                   // [biz7]
        b.allTime.other += got;
        Businesses.toTreasury(home, got);
        Businesses.dirty();
        Villages.tell(home, day, b.name + " paid " + got / 100 + " coins on the cargo of " + ship + ", lost at sea" + (got < owed ? " (all it had)" : ""));
        Villages.Village v = Villages.get(home);
        if (got < owed && v != null) bust(level, v, new Insurer(b, b.name), day, owed - got);
        return (int) (got / 100);
    }

    /** Is a ship's present voyage insured with an office? */
    public static boolean shipInsured(UUID home, String ship) {
        return Accounts.sub(book(home), "ships").contains(ship);
    }

    // ------------------------------------------------------------------ the day

    /** Each morning (Homes.payday): the adjusters' claims, the week's premiums, folk weighing cover, the rebuilding of ruins. */
    static void morning(ServerLevel level, Villages.Village v, long day) {
        if (!EconomyEra.capital(v.id())) return;                                 // [eras] not before capital
        UUID id = v.id();
        CompoundTag b = book(id);
        if (b.getLong("day") == day) return;
        b.putLong("day", day);
        FeeFirms.guard("insurance claims", () -> settle(level, v, day));
        FeeFirms.guard("insurance premiums", () -> premiums(level, v, day));
        if (Math.floorMod(day + id.hashCode(), 7) == 2) FeeFirms.guard("insurance buyers", () -> folkWeigh(level, v, day));
        FeeFirms.guard("rebuilding", () -> Rebuilding.morning(level, v, day));
        Accounts.dirty();
    }

    /**
     * The week's folk buyers: each household that owns its house (or a landlord its houses) weighs cover by prudence, standing
     * and confidence against the premium, and buys it if the scales tip; contents only the more careful.
     */
    static void folkWeigh(ServerLevel level, Villages.Village v, long day) {
        UUID id = v.id();
        if (insurer(id, day) == null) return;
        for (Homes.Home h : new ArrayList<>(Homes.homes(id).values())) {
            if (Homes.seat(h) || Flats.isFlat(h) || !Arrived.at(level, h.anchor)) continue;
            VillageFolkEntity holder = null;
            if (h.tenure == Homes.Tenure.OWNED) {
                for (VillageFolkEntity f : Homes.loadedMembers(id, h)) if (!f.isBaby() && (holder == null || f.purse() > holder.purse())) holder = f;
            } else if (Homes.folkLet(h)) holder = Homes.loaded(id, h.landlord);
            if (holder == null) continue;
            int lean = lean(holder);
            Quote q = quote(level, id, h, Cover.BUILDING);
            if (policyOn(id, h.anchor, Cover.BUILDING) == null && lean + (q.risk().fires() > 0 || q.risk().forge() ? 1 : 0) >= 1
                    && holder.purse() >= q.premium() * 4) folkBuys(level, v, holder, h, Cover.BUILDING, day);
            if (h.tenure == Homes.Tenure.OWNED && lean >= 2 && policyOn(id, h.anchor, Cover.CONTENTS) == null) {
                Quote c = quote(level, id, h, Cover.CONTENTS);
                if (c.sum() >= 15 && holder.purse() >= c.premium() * 6) folkBuys(level, v, holder, h, Cover.CONTENTS, day);
            }
        }
    }

    /**
     * How a folk leans toward insuring: the prudent (thrifty, timid, clever; a Guardian's heart) up, the reckless (reckless,
     * spendthrift, careless; a Free Spirit) down; the comfortable up and the poor down; unsure of the weeks ahead it buys the
     * security, too pinched (very unsure) it cannot spare it, quite sure it does not bother.
     */
    static int lean(VillageFolkEntity f) {
        java.util.EnumSet<Temperament.Mark> m = Temperament.marks(f);
        int n = 0;
        if (m.contains(Temperament.Mark.THRIFTY) || m.contains(Temperament.Mark.TIMID) || m.contains(Temperament.Mark.CLEVER)) n++;
        if (m.contains(Temperament.Mark.RECKLESS) || m.contains(Temperament.Mark.SPENDTHRIFT) || m.contains(Temperament.Mark.CARELESS)) n--;
        Values.Value top = Values.top(f);
        if (top == Values.Value.SAFETY) n++;
        if (top == Values.Value.LEISURE) n--;
        Wealth.Tier t = Wealth.tier(f);
        if (t.ordinal() >= Wealth.Tier.COMFORTABLE.ordinal()) n++;
        if (t == Wealth.Tier.POOR) n -= 2;
        int c = Confidence.of(f);
        if (c < 40) n--;                                                   // too pinched to spare it
        else if (c <= 52) n++;                                             // wary: it buys the security
        return n;
    }

    // ------------------------------------------------------------------ the firm

    /** The insurer's kind (FeeFirms): the town's want of cover, its day. */
    static final class Office implements FeeFirms.Kind {
        @Override
        public double wanted(ServerLevel level, Villages.Village v) {
            UUID id = v.id();
            if (Villages.ageOf(id).ordinal() < Villages.Age.STONE.ordinal()) return 0;
            int owners = 0, players = 0;
            for (Homes.Home h : Homes.homes(id).values()) {
                if (h.tenure == Homes.Tenure.OWNED || Homes.folkLet(h)) owners++;
                if (h.tenure == Homes.Tenure.PLAYER) players++;
            }
            int loads = EconRegion.partners(id).size();
            return owners * 0.6 + players + loads * 1.5;
        }

        @Override
        public double unitCost(ServerLevel level, UUID village) {
            return CostBook.atMarket(level, village, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.PAPER));
        }

        @Override
        public void opened(ServerLevel level, Villages.Village v, Business b, CompoundTag r, long day) {
            Villages.tell(v.id(), day, b.name + " opened: insurance on houses, what is in them, and goods on the road, priced by their risk");
        }

        @Override
        public void morning(ServerLevel level, Villages.Village v, Business b, CompoundTag r, long day) {
            FeeFirms.restock(level, v.id(), b, net.minecraft.world.item.Items.PAPER, 2);   // the policies' paper and the ledger's
            r.putInt("policies", live(v.id(), b.id));
        }

        @Override
        public String signLine(UUID village, Business b, CompoundTag r) {
            return "Cover from 1c/wk";
        }
    }

    /** The live policies with an office. */
    static int live(UUID village, String insurer) {
        int n = 0;
        CompoundTag all = policies(village);
        for (String k : all.getAllKeys()) if (!all.getCompound(k).getBoolean("lapsed") && insurer.equals(all.getCompound(k).getString("insurer"))) n++;
        return n;
    }

    // ------------------------------------------------------------------ the bank's counter

    /** The Insurance section of the bank's counter: the office, the player's policies, cover it may take out, its claims. */
    static void deskSection(DeskRows d, ServicePoints.Visit visit) {
        ServerPlayer p = visit.player();
        if (p == null) return;
        ServerLevel level = visit.level();
        UUID id = visit.village().id();
        long day = today(level);
        d.section("Insurance");
        Insurer ins = insurer(id, day);
        d.line(ins == null ? "Nobody insures here yet: no insurer has opened, and the town's mutual wants a bank."
            : "Cover is written by " + ins.name() + " (" + Businesses.pence(reserves(id, ins)) + " in reserve to meet claims). An excess of a tenth on every claim.");
        for (CompoundTag pol : playerPolicies(id, p.getUUID())) {
            if (pol.getBoolean("lapsed")) continue;
            CompoundTag r = d.row("insureCancel", "Give up", capital(Cover.named(pol.getString("cover")).word) + " on " + pol.getString("what"),
                pol.getInt("sum") + "c of cover, " + pol.getInt("premium") + "c a week, excess a tenth (" + pol.getInt("excess") + "c at most); " + pol.getInt("claims")
                    + " claims, " + pol.getInt("paidOut") + "c paid. With " + pol.getString("insurerName") + ".",
                new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.PAPER), "");
            r.getCompound("args").putInt("policy", pol.getInt("id"));
        }
        if (ins != null) {
            for (Homes.Home h : Homes.homes(id).values()) {
                for (Cover c : new Cover[]{ Cover.BUILDING, Cover.CONTENTS }) {
                    if (!insurable(id, h, p.getUUID(), c) || policyOn(id, h.anchor, c) != null) continue;
                    Quote q = quote(level, id, h, c);
                    CompoundTag r = d.row("insureBuy", "Insure", capital(c.word) + ": " + q.what(), q.premium() + "c a week for " + q.sum() + "c of cover ("
                        + c.perils + "), excess a tenth of a claim" + (q.risk().why().isEmpty() ? "" : ". Priced on: " + String.join(", ", q.risk().why())),
                        new net.minecraft.world.item.ItemStack(c == Cover.BUILDING ? net.minecraft.world.item.Items.BRICKS : net.minecraft.world.item.Items.CHEST),
                        Market.coinsHeld(p) + PropertyBook.account(id, p.getUUID()) < q.premium() ? "You need " + q.premium() + "c for the first week." : "");
                    r.getCompound("args").putLong("anchor", h.anchor.asLong());
                    r.getCompound("args").putString("cover", c.name());
                }
            }
        }
        d.row("insurePage", "Open", "The Insurance page", "Your policies, quotes, claims, and the town's offices.",
            new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.WRITABLE_BOOK), "");
    }

    static ServicePoints.Result deskAct(ServicePoints.Visit visit, String action, CompoundTag args) {
        ServerPlayer p = visit.player();
        if (p == null) return ServicePoints.Result.no("");
        UUID id = visit.village().id();
        String said = switch (action) {
            case "insureBuy" -> {
                Cover c = Cover.named(args.getString("cover"));
                yield c == null ? "!Insure what?" : playerBuys(visit.level(), p, id, args.getLong("anchor"), c);
            }
            case "insureCancel" -> playerCancels(visit.level(), p, id, args.getInt("policy"));
            case "insurePage" -> {
                PlayerLife.open(p, "insurance", null);
                yield "The Insurance page.";
            }
            default -> "!";
        };
        return said.startsWith("!") ? ServicePoints.Result.no(said.substring(1)) : ServicePoints.Result.done(said);
    }

    // ------------------------------------------------------------------ words

    static String capital(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    /** A folk's card line about its cover, or null. */
    @Nullable
    public static String cardLine(VillageFolkEntity f) {
        UUID id = f.ownerId();
        if (id == null) return null;
        int n = 0, premium = 0;
        CompoundTag all = policies(id);
        for (String k : all.getAllKeys()) {
            CompoundTag p = all.getCompound(k);
            if (p.getBoolean("lapsed") || p.getBoolean("player") || !p.hasUUID("holder") || !f.getUUID().equals(p.getUUID("holder"))) continue;
            n++;
            premium += p.getInt("premium");
        }
        return n == 0 ? null : "Insured: " + n + (n == 1 ? " policy" : " policies") + ", " + premium + " a week in premiums";
    }

    /** The claims on record (newest first), for a player (null: everybody's). */
    public static List<CompoundTag> claimsOf(UUID village, @Nullable UUID player) {
        List<CompoundTag> out = new ArrayList<>();
        ListTag l = list(village, "claims");
        for (int i = l.size() - 1; i >= 0; i--) {
            CompoundTag c = l.getCompound(i);
            if (player == null || c.hasUUID("holderId") && player.equals(c.getUUID("holderId"))) out.add(c);
        }
        return out;
    }

    /** The town's offices for the page: each with its policies, premiums in, claims paid, reserves. */
    public static List<String> officeLines(ServerLevel level, UUID village) {
        List<String> out = new ArrayList<>();
        long day = today(level);
        for (Business b : FeeFirms.firms(village, KIND)) {
            Business.Line l = b.last(Businesses.today(level), 7).lines.get(SERVICE.line());
            long in = l == null ? 0 : l.revenue;
            out.add(b.name + ": " + live(village, b.id) + " policies, " + Businesses.pence(in) + " of premiums this week, " + Businesses.pence(Math.max(0, b.till))
                + " in its till against claims");
        }
        if (mutualOpen(village, day)) {
            out.add("The town's mutual: " + live(village, MUTUAL) + " policies, " + Businesses.pence(Accounts.sub(book(village), "mutual").getLong("fund")) + " on its tally");
        } else if (Accounts.sub(book(village), "mutual").getLong("shutUntil") > day) {
            out.add("The town's mutual is shut till day " + (Accounts.sub(book(village), "mutual").getLong("shutUntil") + 1) + ", after claims it could not meet");
        }
        CompoundTag b = book(village);
        out.add(b.getInt("written") + " policies written in all, " + b.getInt("paidAll") + " coins paid on claims, " + b.getInt("busts") + " offices gone under");
        return out;
    }

    // ------------------------------------------------------------------ tests

    public static void morningForTests(ServerLevel level, Villages.Village v, long day) {
        book(v.id()).remove("day");
        morning(level, v, day);
    }

    public static void settleForTests(ServerLevel level, Villages.Village v, long day) {
        settle(level, v, day);
    }

    public static Quote quoteForTests(ServerLevel level, UUID village, BlockPos anchor, Cover c) {
        return quote(level, village, Homes.homes(village).get(anchor.asLong()), c);
    }

    @Nullable
    public static CompoundTag folkBuysForTests(ServerLevel level, Villages.Village v, VillageFolkEntity holder, BlockPos anchor, Cover c) {
        return folkBuys(level, v, holder, Homes.homes(v.id()).get(anchor.asLong()), c, today(level));
    }

    public static int pendingForTests(UUID village) {
        return list(village, "pending").size();
    }

    public static long fundForTests(UUID village) {
        return Accounts.sub(book(village), "mutual").getLong("fund");
    }

    public static void mutualShutForTests(UUID village, long until) {
        Accounts.sub(book(village), "mutual").putLong("shutUntil", until);
    }

    public static void historyForTests(UUID village, BlockPos anchor, int fires) {
        history(village, anchor).putInt("fires", fires);
    }
}
