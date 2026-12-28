package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * [harbour] The yard: ships built on the slip (Port), frame by frame and plank by plank, by the town's shipwright (a hand at
 * the yard's works), out of the stores.
 *
 * <ul>
 * <li><b>Ordered</b> by the town (the council orders a brig once the quay is built and it has a port to trade with, a
 *     merchantman at a deep-water port, a smack for the fleet) or commissioned by a player from the Harbour page: the price
 *     (her kind's coin, for the wages and what the stores lack) paid up front. A player's ship is his own: her earnings his,
 *     her home this port.</li>
 * <li><b>Built</b> in the order a yard builds: the keel laid on the keel blocks, the stem and sternpost, the frames (ribs of
 *     stripped spruce) raised at every third station, the planking from the garboard up (each plank over a frame takes its
 *     place), the decks, the bulwarks and rails, the masts stepped, the yards crossed with their canvas furled, the rigging
 *     rove off, her fittings (the wheel, the hold's chests, the captain's cabin) and her colours last. Each piece out of the
 *     stores (planks, logs, wool, iron) or, short, out of her price (a coin a piece).</li>
 * <li><b>Launched</b> with a ceremony: the bell, the town's colours, rockets, the chronicle, a name; the shores knocked out and
 *     she slides stern first down the ways into the water, rights herself, and is brought round to her berth.</li>
 * </ul>
 */
public final class Shipyard {

    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();

    private Shipyard() {}

    static final String WORKS = "harbour/yard";
    /** Pieces a shipwright lays a visit (a second's round). */
    static final int STEPS = 6;
    static final String FUND = "hb.yardfund.";

    /** One step of the yard's work: where in her frame, and what goes there. */
    record Step(int a, int b, int y, BlockState state, ShipDesign.Role role) {}

    /** The yard's steps for her: the keel, the frames, then her plan in its order. */
    static List<Step> steps(Ships.Ship s) {
        ShipDesign.Plan p = s.plan();
        List<Step> out = new ArrayList<>();
        for (ShipDesign.Cell c : p.cells) if (c.role() == ShipDesign.Role.KEEL) out.add(new Step(c.a(), c.b(), c.y(), c.state(), c.role()));
        BlockState rib = Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.Y);
        for (ShipDesign.Cell c : p.cells) {
            if (c.role() == ShipDesign.Role.HULL && Math.floorMod(c.a(), 3) == 1) out.add(new Step(c.a(), c.b(), c.y(), rib, ShipDesign.Role.FRAME));
        }
        for (ShipDesign.Cell c : p.cells) if (c.role() != ShipDesign.Role.KEEL) out.add(new Step(c.a(), c.b(), c.y(), c.state(), c.role()));
        return out;
    }

    /** How far along she is (percent). */
    static int progress(Ships.Ship s) {
        int all = steps(s).size();
        return all == 0 ? 100 : Math.min(100, s.yard * 100 / all);
    }

    /** May the town order (or a player commission) a ship of this kind now? "" if so, or why not. */
    public static String cannot(ServerLevel level, UUID town, ShipClass kind) {
        if (!kind.built()) return "a skiff is the ferryman's boat";
        Port.Tier t = Port.tier(town);
        if (t.ordinal() < kind.tier) return "it wants " + Port.Tier.values()[kind.tier].label;
        if (Port.slip(level, town, kind) == null) return "the harbour has no slip";
        // [harbour] Sized to the water: never a hull the harbour's channel will not clear.
        int[] c = Port.channel(town);
        if (c != null && !Voyages.channelFits(town, kind)) {
            ShipClass b = Fleets.biggestFor(town);
            return "she'd ground in the channel (" + c[0] + " blocks across, " + c[1] + " deep; she wants " + (kind.beam + 2) + " and " + (kind.draught + 1) + ")"
                + (b == null ? "; the water here takes no ship of the yard's" : ". The yard can build you " + b.article);
        }
        for (Ships.Ship s : Ships.of(level, town)) if (s.state == Ships.State.YARD) return s.name + " is on the slip";
        if (Ships.all(level).size() >= HarbourConfig.maxShips()) return "the seas are full of ships (the server's limit)";
        return "";
    }

    /** Order her: the town's (out of its treasury) or a player's (out of his purse). The ship, or null (and why, in why[0]). */
    @Nullable
    public static Ships.Ship order(ServerLevel level, UUID town, ShipClass kind, @Nullable Player buyer, String[] why) {
        String no = cannot(level, town, kind);
        if (!no.isEmpty()) { why[0] = no; return null; }
        if (buyer == null) {
            // The town's own yard: its hands are its own folk; the treasury puts up the fund for the makings it must buy.
            if (Ledger.coins(town) < kind.coins / 2) { why[0] = "the treasury has " + Ledger.coins(town) + " of " + kind.coins / 2 + " coin"; return null; }
            Ledger.takeCoins(town, kind.coins / 2);
        } else if (!Civics.takeCoins(buyer, kind.coins)) {
            why[0] = "her price is " + kind.coins + " coin";
            return null;
        } else {
            Ledger.addCoins(town, kind.coins / 2);                          // the yard's wages go to the town
        }
        Ships.Ship s = Ships.create(level, town, kind, buyer);
        Port.Berth slip = Port.slip(level, town, kind);
        s.origin = slip.origin();
        s.bow = slip.bow();
        s.surface = slip.surface();
        s.berth = 9;
        Ledger.note(town, FUND + s.id, Integer.toString(kind.coins / 2));
        long day = level.getDayTime() / 24000L;
        if (buyer != null) {
            // Her owner's business: her books opened with her price as the capital he put in (ShipBooks).
            Business b = ShipBooks.book(level, s);
            if (b != null) {
                b.today(Businesses.today(level)).capital += kind.coins * 100L;
                b.allTime.capital += kind.coins * 100L;
                PlayerFinance.book(buyer, town, -kind.coins, PlayerFinance.Cat.INVESTED, "a " + kind.label + " commissioned at the yard");
            }
        }
        Villages.tell(town, day, "the keel of " + s.title() + " was laid on the slip" + (buyer == null ? "" : ", for " + buyer.getName().getString()));
        Ships.log(s, day, "her keel laid");
        LOG.info("[MCA-HARBOUR] {}: {} ordered ({}) at {}", Villages.name(town), s.name, kind, s.origin.toShortString());
        return s;
    }

    /** [Ships.tick] The yard's round: a few pieces, a shipwright there first; launched when the last is in. */
    static void tick(ServerLevel level, Ships.Ship s) {
        Villages.Village v = Villages.get(s.home);
        if (v == null || TownLod.away(s.home) || !Arrived.at(level, s.origin)) return;   // [harbour5] asleep: her yard goes on in the books
        if (s.booked > s.yard && fastForStage <= 0) {
            if (!TownLod.settled(s.home)) return;                               // [harbour5] its stores still being brought up to the books
            // [harbour5] What was built of her while her town slept, set up on the slip out of the works' account: at once where nobody
            // sees the slip, else a few pieces a round by the shipwright, as building reads.
            boolean seen = Blink.seenAt(level, s.origin.getX(), s.origin.getZ(), 48);
            int before = s.yard;
            work(level, v, s, seen ? STEPS : s.booked - s.yard, !seen);
            if (s.yard > before) LOG.info("[MCA-HARBOUR] {}: {} pieces of {} built while the town slept set up on the slip{}", Villages.name(s.home),
                s.yard - before, s.name, seen ? " by the shipwright (watched)" : " (nobody near)");
            if (s.yard >= s.booked) caughtUp(level, s);
            return;
        }
        work(level, v, s, fastForStage > 0 ? fastForStage : STEPS);
    }

    /** [harbour5] Her pieces paid for asleep are all on the slip: the account's rest (a piece that found its place taken) back to the stores. */
    static void caughtUp(ServerLevel level, Ships.Ship s) {
        s.booked = 0;
        HarbourBooks.refund(level, s.home, HarbourBooks.yard(s));
        Ships.dirty();
    }

    /** The stage's time-lapse: so many pieces a round instead of a shipwright's few (0: off). */
    public static volatile int fastForStage;

    public static int work(ServerLevel level, Villages.Village v, Ships.Ship s, int budget) {
        return work(level, v, s, budget, false);
    }

    /** The same; [harbour5] {@code unseen}: what was paid for asleep set up where nobody sees the slip (no hand walked to each piece). */
    static int work(ServerLevel level, Villages.Village v, Ships.Ship s, int budget, boolean unseen) {
        List<Step> all = steps(s);
        int laid = 0;
        while (laid < budget && s.yard < all.size()) {
            Step st = all.get(s.yard);
            BlockPos p = ShipPlace.at(s.origin, s.bow, st.a, st.b, st.y);
            BlockState want = st.state.rotate(ShipPlace.rotation(s.bow));
            BlockState now = level.getBlockState(p);
            if (now.equals(want) || st.role == ShipDesign.Role.AIR && now.isAir()) {
                s.yard++;
                continue;
            }
            if (!(now.isAir() || now.canBeReplaced() || now.is(Blocks.STRIPPED_SPRUCE_LOG) || Port.natural(now) || now.is(Blocks.WATER))) {
                s.yard++;                                                       // something of somebody's there: built round
                continue;
            }
            if (!unseen && !TownJobs.atWork(level, v, WORKS, p, "building " + s.name + " on the slip", AssistantEntity.StationTask.WOOD)) break;
            if (st.role != ShipDesign.Role.AIR && !pay(level, v, s, want)) {
                Ledger.note(v.id(), "hb.yardwait", s.name);
                break;
            }
            if (want.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED)) {
                want = want.setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED, false);
            }
            level.setBlock(p, want, ShipPlace.FLAGS);
            if (laid % 2 == 0) level.playSound(null, p, st.role == ShipDesign.Role.YARD ? SoundEvents.WOOL_PLACE : SoundEvents.WOOD_PLACE,
                SoundSource.BLOCKS, 0.7F, 0.8F + level.getRandom().nextFloat() * 0.3F);
            s.yard++;
            laid++;
        }
        if (s.yard >= all.size()) {
            ShipPlace.rig(level, s.plan(), s.origin, s.bow);
            launch(level, v, s);
        }
        Ships.dirty();
        return laid;
    }

    /** Pay for a piece: out of the stores, else out of her price. [organic] Her price buys the piece of a town that has it in
     *  its stores (TownImports.buyOne, a coin into its treasury), never out of nothing: nobody has it, she waits. */
    static boolean pay(ServerLevel level, Villages.Village v, Ships.Ship s, BlockState b) {
        Predicate<ItemStack> what;
        Block k = b.getBlock();
        String id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(k).getPath();
        if (id.endsWith("_log") || id.endsWith("_wood")) what = st -> st.is(ItemTags.LOGS);
        else if (id.contains("wool") || id.contains("carpet") || id.contains("bed") || id.contains("banner") || id.equals("furled_sail")) what = st -> st.is(ItemTags.WOOL);
        else if (id.contains("copper")) what = st -> st.is(Items.COPPER_INGOT) || st.is(Items.RAW_COPPER);
        else if (id.equals("anchor") || id.equals("chain") || id.contains("lantern") || id.equals("bell")) what = st -> st.is(Items.IRON_INGOT) || st.is(Items.IRON_NUGGET);
        else if (id.contains("glass")) what = st -> st.is(Items.GLASS) || st.is(Items.GLASS_PANE);
        else if (b.isAir()) return true;
        else what = st -> st.is(ItemTags.PLANKS);
        String acct = HarbourBooks.yard(s);
        if (books) {
            // [harbour5] Asleep: paid for as awake, and kept on her account by what it was till it is set up on the slip.
            Item kind = HarbourBooks.takeKind(level, v, what, 1);
            if (kind == null) {
                InputWants.want(v.id(), shownFor(id), 1);
                int f = (int) Math.max(0, Harbours.parse(Ledger.note(v.id(), FUND + s.id)));
                if (f > 0) kind = HarbourBooks.buyOneKind(level, v, what);
                if (kind == null) return false;
                Ledger.note(v.id(), FUND + s.id, Integer.toString(f - 1));
                Mint.make(Mint.Reason.BOUGHT, new ItemStack(kind));
            }
            HarbourBooks.add(v.id(), acct, kind, 1);
            return true;
        }
        if (s.yard < s.booked && HarbourBooks.count(HarbourBooks.draw(v.id(), acct, what, 1)) >= 1) return true;   // [harbour5] paid for asleep
        if (TownWork.take(level, v, what, 1) || Fleets.sawn(level, v, what, 1)) return true;   // [fix78] or a plank sawn of the stores' logs
        if (STAGED || fastForStage > 0) {
            Mint.make(Mint.Reason.TEST, new ItemStack(Items.OAK_PLANKS));
            return true;
        }
        // [harbour] The town says it is short of it (its producers hear), and buys it of a town that has it.
        InputWants.want(v.id(), shownFor(id), 1);
        String key = FUND + s.id;
        int f = (int) Math.max(0, Harbours.parse(Ledger.note(v.id(), key)));
        if (f > 0 && TownImports.buyOne(level, v, what, 1)) {
            Ledger.note(v.id(), key, Integer.toString(f - 1));
            Mint.make(Mint.Reason.BOUGHT, new ItemStack(Items.OAK_PLANKS));
            return true;
        }
        return false;
    }

    /** What the town says it wants for a piece of this block (its producers hear). */
    static Item shownFor(String id) {
        return id.endsWith("_log") || id.endsWith("_wood") ? Items.SPRUCE_LOG : id.contains("wool") || id.contains("furled_sail") ? Items.WHITE_WOOL
            : id.contains("glass") ? Items.GLASS : id.equals("anchor") || id.equals("chain") || id.contains("lantern") || id.equals("bell") ? Items.IRON_INGOT : Items.SPRUCE_PLANKS;
    }

    // ------------------------------------------------------------------ [harbour5] the yard asleep

    /** Paying in the books (her town asleep). */
    private static boolean books;

    /**
     * [HarbourBooks.slept] Her yard while her town sleeps: her pieces paid for in their order at the shipwright's pace
     * (HarbourBooks.YARD_A_DAY), each as awake (the stores, else bought of another town's with her fund), kept on her account;
     * nothing set on the slip. The last paid for: launched in the books if nothing of her is on the slip yet, else she waits for
     * her ground to come back to be finished there.
     */
    static void slept(ServerLevel level, Villages.Village v, Ships.Ship s, double days) {
        List<Step> all = steps(s);
        String key = "hb.yardacc." + s.id;
        double acc = Math.min(HarbourBooks.YARD_A_DAY, Harbours.parse(Ledger.note(v.id(), key)) / 100.0) + days * HarbourBooks.YARD_A_DAY;
        int at = Math.max(s.booked, s.yard), paid = 0;
        boolean waiting = false;
        books = true;
        try {
            while (at < all.size()) {
                Step st = all.get(at);
                if (st.role == ShipDesign.Role.AIR) { at++; continue; }
                if (acc < 1) break;
                if (!pay(level, v, s, st.state.rotate(ShipPlace.rotation(s.bow)))) {
                    waiting = true;
                    break;
                }
                at++;
                paid++;
                acc -= 1;
            }
        } finally {
            books = false;
        }
        Ledger.note(v.id(), key, Long.toString(Math.round((waiting ? Math.min(acc, 1.0) : acc) * 100)));
        if (waiting) Ledger.note(v.id(), "hb.yardwait", s.name);
        s.booked = at;
        Ships.dirty();
        if (at >= all.size() && s.yard == 0) {
            Ledger.forget(v.id(), key);
            launchInBooks(level, v, s);
        }
    }

    /**
     * [harbour5] Her last piece paid for while her town sleeps, nothing of her on the slip: launched in the books, as an unseen
     * launch is (her fund's rest back to the treasury, the chronicle), her pieces become her (the account spent on her), and she is
     * at sea off her own harbour: in port there in the books while it sleeps (Voyages.callInBooks), set down at her berth when its
     * ground is back and nobody sees, or brought in from the sea under sail where somebody does.
     */
    static void launchInBooks(ServerLevel level, Villages.Village v, Ships.Ship s) {
        long day = level.getDayTime() / 24000L;
        int left = (int) Math.max(0, Harbours.parse(Ledger.note(v.id(), FUND + s.id)));
        if (left > 0) Ledger.addCoins(v.id(), left);
        Ledger.note(v.id(), FUND + s.id, "0");
        Ledger.forget(v.id(), HarbourBooks.ACCOUNT + HarbourBooks.yard(s));     // her makings are her now
        s.launchedDay = day;
        s.booked = 0;
        s.yard = steps(s).size();
        Villages.tell(v.id(), day, s.title() + ", was launched from the slip" + (s.owner == null ? "" : " for " + s.ownerName)
            + ", to cheers and the bell; " + FolkTalk.pick(level.getRandom(), "she floated", "she took the water well", "she sat true on her waterline"));
        Ships.log(s, day, "launched");
        LOG.info("[MCA-HARBOUR] {}: {} launched (in the books: the town asleep)", Villages.name(v.id()), s.name);
        s.stowed.clear();
        s.castStep = -1;
        s.state = Ships.State.AT_SEA;
        s.dest = v.id();
        s.port = v.id();
        s.arriveAt = level.getGameTime() + 20;
        Ships.dirty();
    }

    /** Her launch: the ceremony, then down the ways stern first and round to a berth. */
    static void launch(ServerLevel level, Villages.Village v, Ships.Ship s) {
        long day = level.getDayTime() / 24000L;
        int left = (int) Math.max(0, Harbours.parse(Ledger.note(v.id(), FUND + s.id)));
        if (left > 0) Ledger.addCoins(v.id(), left);                            // [harbour] her fund's rest back to the treasury
        Ledger.note(v.id(), FUND + s.id, "0");
        s.launchedDay = day;
        Villages.tell(v.id(), day, s.title() + ", was launched from the slip" + (s.owner == null ? "" : " for " + s.ownerName)
            + ", to cheers and the bell; " + FolkTalk.pick(level.getRandom(), "she floated", "she took the water well", "she sat true on her waterline"));
        Ships.log(s, day, "launched");
        LOG.info("[MCA-HARBOUR] {}: {} launched", Villages.name(v.id()), s.name);
        level.playSound(null, s.origin, SoundEvents.BELL_BLOCK, SoundSource.BLOCKS, 2.0F, 1.0F);
        level.playSound(null, s.origin, SoundEvents.PLAYER_LEVELUP, SoundSource.NEUTRAL, 1.5F, 0.7F);
        rockets(level, v, s);
        ceremony(level, v, s);
        int berth = Voyages.freeBerth(level, v.id(), s);
        boolean seen = Blink.seenAt(level, s.origin.getX(), s.origin.getZ(), 64);
        if (!HarbourConfig.movement() || !seen || berth < 0) {
            s.stowed.clear();
            s.stowed.putAll(ShipPlace.remove(level, s.plan(), s.origin, s.bow, Integer.MIN_VALUE));
            s.castStep = -1;
            s.state = Ships.State.AT_SEA;
            s.dest = v.id();
            s.arriveAt = level.getGameTime() + (berth < 0 ? 1200 : 20);
            s.port = v.id();
            Ships.dirty();
            return;
        }
        // Into the water: taken up off the slip, down the ways stern first, settling to her waterline.
        ShipEntity e = Ships.takeUp(level, s, true);
        if (e == null) return;
        Harbours.Shore sh = Harbours.shore(v.id());
        e.floatTo(sh == null ? s.surface : sh.surface);
        e.order(ShipEntity.Leg.astern(Voyages.OFFING, 0.11));
        // Round to her berth's line, along it, and in.
        Port.Layout l = Port.layout(level, v.id());
        Port.Berth b = null;
        for (Port.Berth x : Port.berths(level, v.id())) if (x.index() == berth) b = x;
        if (sh == null || l == null || b == null) return;
        BlockPos o = Port.originFor(sh, l, b, s.kind);
        BlockPos here = s.origin.relative(s.bow.getOpposite(), Voyages.OFFING);
        int across = (o.getX() - here.getX()) * sh.side().getStepX() + (o.getZ() - here.getZ()) * sh.side().getStepZ();
        float h0 = e.heading();
        float toward = ShipEntity.degrees(across > 0 ? sh.side() : sh.side().getOpposite());
        e.order(ShipEntity.Leg.turn(toward, 1.5, 0.5F));
        e.order(ShipEntity.Leg.ahead(Math.abs(across), s.kind.speed * 0.6, 0.6F));
        e.order(ShipEntity.Leg.turn(h0, 1.5, 0.4F));
        int inward = (here.getX() - o.getX()) * sh.out.getStepX() + (here.getZ() - o.getZ()) * sh.out.getStepZ();
        e.order(ShipEntity.Leg.ahead(Math.max(0, inward - 12), s.kind.speed * 0.6, 0.6F));
        e.order(ShipEntity.Leg.ahead(Math.min(12, Math.max(0, inward)), 0.06, 0F));
        e.order(ShipEntity.Leg.hold(20, 0F));
        s.port = v.id();
        s.berth = berth;
        s.origin = o;
        s.bow = b.bow();
        s.surface = sh.surface;
        s.state = Ships.State.INBOUND;
        s.castStep = -1;
        Ships.dirty();
    }

    /** The town's colours in the sky over her. */
    static void rockets(ServerLevel level, Villages.Village v, Ships.Ship s) {
        java.util.List<net.minecraft.world.item.DyeColor> cs = FireworksMaker.townColours(v.id());
        for (int i = 0; i < 4; i++) {
            if (!TownWork.take(level, v, st -> st.is(Items.FIREWORK_ROCKET), 1)) break;   // [organic] the fireworks maker's, or none
            ItemStack rocket = new ItemStack(Items.FIREWORK_ROCKET);
            List<net.minecraft.world.item.component.FireworkExplosion> ex = new ArrayList<>();
            net.minecraft.world.item.DyeColor c = cs.isEmpty() ? s.colour : cs.get(i % cs.size());
            ex.add(new net.minecraft.world.item.component.FireworkExplosion(net.minecraft.world.item.component.FireworkExplosion.Shape.LARGE_BALL,
                it.unimi.dsi.fastutil.ints.IntList.of(c.getFireworkColor()), it.unimi.dsi.fastutil.ints.IntList.of(0xFFFFFF), true, true));
            rocket.set(net.minecraft.core.component.DataComponents.FIREWORKS, new net.minecraft.world.item.component.Fireworks(1 + i % 2, ex));
            BlockPos at = ShipPlace.at(s.origin, s.bow, s.plan().maxA - 3 - i * 4, (i % 2 == 0 ? 1 : -1) * 3, s.plan().mainDeck + 2);
            level.addFreshEntity(new net.minecraft.world.entity.projectile.FireworkRocketEntity(level, at.getX() + 0.5, at.getY(), at.getZ() + 0.5, rocket));
        }
    }

    /** The town's folk nearby cheer her off (a line each, as she goes). */
    static void ceremony(ServerLevel level, Villages.Village v, Ships.Ship s) {
        int n = 0;
        for (AssistantEntity a : Villages.folkOf(v.id())) {
            if (!(a instanceof VillageFolkEntity f) || f.distanceToSqr(Ships.centre(s.origin)) > 48 * 48 || n >= 4) continue;
            FolkTalk.speak(f, FolkTalk.pick(level.getRandom(), "There she goes!", "God bless her and all who sail in her.",
                "Mind the splash.", "Took long enough.", "Float, you beauty.", "That's a week of planks, that is."));
            n++;
        }
    }

    /** Tests: her whole build now (every piece, the stores or her price paying), up to the launch. */
    public static void buildNowForTests(ServerLevel level, Ships.Ship s) {
        Villages.Village v = Villages.get(s.home);
        STAGED = true;                                                      // [organic] a test's or a stage's own ship: said so
        try {
            for (int i = 0; i < 400 && s.state == Ships.State.YARD; i++) work(level, v, s, 100);
        } finally {
            STAGED = false;
        }
    }

    /** [organic] A test's or an operator's stage's ship being set down whole: its pieces are the stage's (Mint TEST), not bought. */
    private static boolean STAGED;

    /** The stage's own ship worked now (a stage's ship: said so, its pieces not of the stores). */
    public static int stagedWork(ServerLevel level, Villages.Village v, Ships.Ship s, int n) {
        STAGED = true;
        try {
            return work(level, v, s, n);
        } finally {
            STAGED = false;
        }
    }

    /** Tests: so many pieces now. */
    public static int workForTests(ServerLevel level, Ships.Ship s, int n) {
        return work(level, Villages.get(s.home), s, n);
    }

    /** Tests: the steps she has in all. */
    public static int stepsForTests(Ships.Ship s) {
        return steps(s).size();
    }
}
