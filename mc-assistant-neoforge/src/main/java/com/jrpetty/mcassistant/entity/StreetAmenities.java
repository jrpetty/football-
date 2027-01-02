package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.McAssistantMod;
import com.jrpetty.mcassistant.block.CafeChairBlock;
import com.jrpetty.mcassistant.block.CafeTableBlock;
import com.jrpetty.mcassistant.block.FurnitureBlock;
import com.jrpetty.mcassistant.block.LitterBinBlock;
import com.jrpetty.mcassistant.block.LitterBinBlockEntity;
import com.jrpetty.mcassistant.block.ParasolBlock;
import com.jrpetty.mcassistant.block.ParkBenchBlock;
import com.jrpetty.mcassistant.block.Wood;
import com.jrpetty.mcassistant.item.FurnitureItem;
import com.jrpetty.mcassistant.item.StreetItems;
import com.jrpetty.mcassistant.village.Chronicle;
import com.jrpetty.mcassistant.village.Ledger;
import com.jrpetty.mcassistant.village.TownPlan;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * [social] The town's amenities out of doors (item/StreetItems): the park benches, picnic and café tables, parasols, planters,
 * bins, fountains and notice pillars, beside the corner benches, window boxes and notice board StreetFurniture puts out:
 * what the town wants of them for its size, its means and what the streets department is paid (Appropriations), where each
 * piece goes, and the hands that make it and set it down.
 *
 * <p><b>What it wants.</b> Benches along its streets and round its parks (one for every four folk); café tables with two
 * chairs and a parasol on the terrace of each café, diner, bakery and the tavern; planters along the avenues; a litter bin
 * for every ten folk and one at each terrace; picnic tables in the parks and by the water; drinking fountains from the
 * Stone Age; a notice pillar at a crossing at twenty folk. All of it scaled by the streets' funding and the treasury: a
 * starved department or an empty treasury sets out fewer, a rich town more.
 *
 * <p><b>Nothing from nothing.</b> A piece is taken out of the stores; if the stores have none, a hand the town can spare
 * makes one at the storehouse's bench out of the stores' timber (Bench: the game's own recipes; a fountain's stone and
 * copper), on the public works' account. The hand then walks out and sets it down (TownJobs), in the town's own wood
 * (TownWood: what the stores hold most of).
 *
 * <p><b>Where.</b> On the verge beside a street, facing it (never on the street, the square, a doorway, the way in to a door
 * or a building's ground: TownBlocks.DECOR; never on another's site, SiteClaims, nor the market place's ground or the gap
 * round it: MarketPlace), spaced along it; a café set out on the open ground by a terrace's door; picnic tables at a park's
 * edge and the waterfront. Each piece is kept on the town's books (the ledger's note) with the ones a player puts up in
 * town, so the folk can find a seat (Outings). A piece claims no ground of its own: a bench on a lot's edge would keep a
 * market place or a great park off the lot for good. It gives way instead: a site laid out over one later (the market
 * place, a park, a pit), the streets' hand takes it up into the stores ({@link #giveWay}), a bin's contents with it.
 *
 * <p><b>The bins.</b> Once a bin is half full the streets' hand empties it into the stores: the bottles and the bowls are
 * used again (nothing is thrown away).
 *
 * <p><b>The bills.</b> The notice pillar shows what the town's books say: the market, the next feast, the work going,
 * the news ({@link #bills}).
 */
@EventBusSubscriber(modid = McAssistantMod.MODID)
public final class StreetAmenities {

    private StreetAmenities() {}

    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();

    /** The ledger's note of the town's pieces: "kind@x,y,z" each, ";" between. */
    static final String NOTE = "street.furniture";
    /** Its claims' kind (SiteClaims): the gazebo's; the pieces claim none (they give way: giveWay). Not asked about. */
    static final String CLAIM = "street furniture";
    /** The kinds, by their item's name. */
    public static final String BENCH = "park_bench", PICNIC = "picnic_table", TABLE = "cafe_table", CHAIR = "cafe_chair", PARASOL = "parasol",
        PLANTER = "planter_box", BIN = "litter_bin", FOUNTAIN = "drinking_fountain", PILLAR = "notice_pillar";
    /** The buildings with a terrace out front. */
    static final List<String> TERRACES = List.of("cafe", "tavern", "restaurant", "bakery");
    /** A piece of work at most this often, in each town (ticks). */
    static final long EVERY = 400L;

    /** One of the town's pieces: its kind and where it stands. */
    public record Piece(String kind, BlockPos pos) {}

    private static final Map<UUID, List<Piece>> PIECES = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> LAST = new ConcurrentHashMap<>();
    /** Each town's verge cells, worked out now and then: {when, cells}. */
    private static final Map<UUID, Object[]> VERGES = new ConcurrentHashMap<>();
    /** What each town is short of for its next piece, in words (the Living page). */
    private static final Map<UUID, String> SHORT = new ConcurrentHashMap<>();
    /** The last few pieces set out in each town (the Living page). */
    private static final Map<UUID, List<String>> LATELY = new ConcurrentHashMap<>();
    /** When each town last looked for a spot for a kind of piece and found none ("town/kind"): not looked for again a while. */
    private static final Map<String, Long> MISSED = new ConcurrentHashMap<>();
    /** How long a town waits before it looks again for a spot it could not find (a new street, a building gone up). */
    static final long MISS_WAIT = 6000L;
    /** The day each town's habitat was last reckoned (Attractiveness, each morning). */
    private static final Map<UUID, Long> RECKONED = new ConcurrentHashMap<>();

    private static volatile boolean live = true;

    public static void resetForTests() {
        gazeboFolkForTests = 0;
        MISSED.clear();
        PIECES.clear();
        LAST.clear();
        VERGES.clear();
        SHORT.clear();
        LATELY.clear();
        RECKONED.clear();
    }

    /** Tests: the town's furnishing stood down (the other features' tests see their towns as they were) or up. */
    public static void standDownForTests(boolean down) {
        live = !down;
    }

    // ------------------------------------------------------------------ the books

    /** The town's pieces, as its books have them. */
    public static List<Piece> pieces(UUID village) {
        return PIECES.computeIfAbsent(village, StreetAmenities::read);
    }

    private static List<Piece> read(UUID village) {
        List<Piece> out = new CopyOnWriteArrayList<>();
        String s = Ledger.note(village, NOTE);
        if (s == null || s.isEmpty()) return out;
        for (String one : s.split(";")) {
            int at = one.indexOf('@');
            if (at <= 0) continue;
            String[] p = one.substring(at + 1).split(",");
            if (p.length != 3) continue;
            try {
                out.add(new Piece(one.substring(0, at), new BlockPos(Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2]))));
            } catch (NumberFormatException ignored) { }
        }
        return out;
    }

    private static void write(UUID village) {
        StringBuilder sb = new StringBuilder();
        for (Piece p : pieces(village)) {
            if (sb.length() > 0) sb.append(';');
            sb.append(p.kind()).append('@').append(p.pos().getX()).append(',').append(p.pos().getY()).append(',').append(p.pos().getZ());
        }
        Ledger.note(village, NOTE, sb.toString());
    }

    static void add(UUID village, String kind, BlockPos pos) {
        List<Piece> l = pieces(village);
        Piece p = new Piece(kind, pos.immutable());
        if (l.contains(p)) return;
        l.add(p);
        write(village);
    }

    /** The pieces whose block is gone (broken, burnt), let go. */
    static void prune(ServerLevel level, UUID village) {
        List<Piece> l = pieces(village);
        boolean gone = l.removeIf(p -> Arrived.at(level, p.pos()) && !(level.getBlockState(p.pos()).getBlock() instanceof FurnitureBlock));
        if (gone) write(village);
    }

    /** How many pieces of this kind the town has. */
    public static int count(UUID village, String kind) {
        int n = 0;
        for (Piece p : pieces(village)) if (p.kind().equals(kind)) n++;
        return n;
    }

    /** How many seats the town's furniture has (a bench one, a picnic table two, a café chair one). */
    public static int seats(UUID village) {
        return count(village, BENCH) + 2 * count(village, PICNIC) + count(village, CHAIR);
    }

    /** How many pieces the town has set out, in all. */
    public static int placed(UUID village) {
        return pieces(village).size();
    }

    /** A piece of furniture a player puts up in a town goes on its books too, so the folk sit on it. */
    @SubscribeEvent
    public static void onPlace(BlockEvent.EntityPlaceEvent e) {
        if (!(e.getLevel() instanceof ServerLevel level) || !(e.getPlacedBlock().getBlock() instanceof FurnitureBlock)) return;
        Villages.Village v = Villages.nearest(level, e.getPos(), 96);
        if (v == null) return;
        add(v.id(), BuiltInRegistries.BLOCK.getKey(e.getPlacedBlock().getBlock()).getPath(), e.getPos());
    }

    // ------------------------------------------------------------------ seats for the folk

    /**
     * The free seats near a spot: the town's pieces on its books within so far, and any within a dozen blocks besides (a
     * player's own, not yet on the books), nearest first.
     */
    public static List<Seating.Spot> freeSeats(ServerLevel level, Villages.Village v, BlockPos near, int r, @Nullable Entity me) {
        List<Seating.Spot> out = new ArrayList<>();
        for (Piece p : pieces(v.id())) {
            if (p.pos().distSqr(near) > (double) r * r || !Arrived.at(level, p.pos())) continue;
            if (!Seating.dry(level, p.pos())) continue;
            for (Seating.Spot s : Seating.spots(level, p.pos())) if (!Seating.taken(level, s, me)) out.add(s);
        }
        for (Seating.Spot s : Seating.near(level, near, Math.min(r, 8), me)) if (!out.contains(s)) out.add(s);
        // [lifefix] The gazebo's bench too (built, not set out as a piece): sat in as any bench of the town's.
        BlockPos gazebo = gazeboAt(v.id());
        if (gazebo != null && gazebo.distSqr(near) <= (double) r * r && Arrived.at(level, gazebo)) {
            for (Seating.Spot s : Seating.near(level, gazebo, 2, me)) if (!out.contains(s)) out.add(s);
        }
        out.sort(Comparator.comparingDouble(s -> s.pos().distSqr(near)));
        return out;
    }

    /** [lifefix] The middle of the town's gazebo, if it has one finished. */
    @Nullable
    static BlockPos gazeboAt(UUID village) {
        if (!gazeboDone(village)) return null;
        String note = Ledger.note(village, "street.gazebo");
        if (note == null || note.isEmpty()) return null;
        try {
            String[] p = note.split(",");
            return new BlockPos(Integer.parseInt(p[0].trim()), Integer.parseInt(p[1].trim()), Integer.parseInt(p[2].trim()));
        } catch (RuntimeException bad) {
            return null;
        }
    }

    /** Into a litter bin near here (within four blocks) with room, if there is one: true if it went in. */
    static boolean toBin(ServerLevel level, BlockPos near, ItemStack s) {
        for (BlockPos q : BlockPos.betweenClosed(near.offset(-4, -1, -4), near.offset(4, 1, 4))) {
            if (!(level.getBlockEntity(q) instanceof LitterBinBlockEntity bin)) continue;
            ItemStack left = bin.drop(s.copy());
            if (left.isEmpty()) return true;
        }
        return false;
    }

    // ------------------------------------------------------------------ the town's round

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        int tick = event.getServer().getTickCount();
        if (tick % 20 != 11) return;
        com.jrpetty.mcassistant.Guard.run("street furniture", () -> {
            for (ServerLevel level : event.getServer().getAllLevels()) {
                for (Villages.Village v : Villages.every()) {
                    if (!v.dim().equals(level.dimension()) || !Arrived.at(level, v.centre())) continue;
                    round(level, v);
                }
            }
        });
    }

    /** A second of the town's streets: the outings looked over; every so often a piece made, set out, or a bin emptied. */
    static void round(ServerLevel level, Villages.Village v) {
        if (Villages.headcount(v.id()) <= 0) return;
        if (Outings.live()) Outings.round(level, v);
        long day = level.getDayTime() / 24000L;
        // [social] Each morning, the town's habitat reckoned: what word of it goes about on the road (Attractiveness).
        Long r = RECKONED.get(v.id());
        if (live && (r == null || r != day) && level.getDayTime() % 24000L >= 500L) {
            RECKONED.put(v.id(), day);
            Attractiveness.reckon(level, v);
        }
        if (!live) return;
        long now = level.getGameTime();
        Long last = LAST.get(v.id());
        if (last != null && now - last < EVERY && now >= last) return;
        LAST.put(v.id(), now);
        prune(level, v.id());
        if (giveWay(level, v)) return;
        if (emptyBins(level, v)) return;
        furnish(level, v);
    }

    // ------------------------------------------------------------------ what the town wants

    /** How many of each kind the town wants now, for its size, its age, its terraces and parks, its funding and its means. */
    public static Map<String, Integer> wanted(ServerLevel level, Villages.Village v) {
        Map<String, Integer> out = new LinkedHashMap<>();
        UUID id = v.id();
        int heads = Villages.headcount(id);
        if (heads < 8) return out;
        double k = scale(id);
        int terraces = 0;
        for (Ledger.Building b : Ledger.buildings(id)) if (TERRACES.contains(b.structure())) terraces++;
        int parks = Park.parks(id).size();
        boolean stone = Villages.ageOf(id).ordinal() >= Villages.Age.STONE.ordinal();
        out.put(BENCH, Math.max(2, (int) Math.round(heads / 4.0 * k)));
        out.put(BIN, Math.max(1, (int) Math.round(heads / 10.0 * k)) + terraces);
        int tables = (int) Math.round(terraces * (heads >= 30 ? 2 : 1) * Math.min(1.0, k));
        out.put(TABLE, tables);
        out.put(CHAIR, tables * 2);
        out.put(PARASOL, tables);
        out.put(PLANTER, (int) Math.round(heads / (stone ? 8.0 : 16.0) * k));
        out.put(PICNIC, (int) Math.round((parks * 2 + heads / 25.0 + (waterfront(level, v) != null ? 1 : 0)) * Math.min(1.0, k)));
        out.put(FOUNTAIN, stone ? (int) Math.round((heads >= 15 ? 1 : 0) + heads / 30.0 * Math.min(1.0, k)) : 0);
        out.put(PILLAR, heads >= 20 ? 1 + heads / 60 : 0);
        return out;
    }

    /** The streets' funding (Appropriations: the level of its need paid) and the treasury, as one scale: 0.4 to 1.5. */
    static double scale(UUID village) {
        double streets = Math.max(0.3, Math.min(1.25, Appropriations.level(village, Appropriations.Dept.STREETS)));
        int coins = EconomyEra.meansCoins(village);                   // [eras] the stores' goods to spare where there is no coin
        double rich = coins >= 400 ? 1.2 : coins >= 150 ? 1.1 : coins >= 30 ? 1.0 : 0.8;
        return Math.max(0.4, Math.min(1.5, streets * rich));
    }

    /** The order the town sets pieces out in: somewhere to sit first, then the terraces, the bins, the flowers, the rest. */
    static final List<String> ORDER = List.of(BENCH, TABLE, CHAIR, BIN, PARASOL, PICNIC, PLANTER, FOUNTAIN, PILLAR);

    /** The next piece the town is short of, and a spot for it: set out, or made first. */
    static void furnish(ServerLevel level, Villages.Village v) {
        Map<String, Integer> want = wanted(level, v);
        if (want.isEmpty()) return;
        if (gazebo(level, v)) return;                                  // a gazebo going up takes the hand's turn
        for (String kind : ORDER) {
            int w = want.getOrDefault(kind, 0);
            if (count(v.id(), kind) >= w) continue;
            String key = v.id() + "/" + kind;
            Long missed = MISSED.get(key);
            long now = level.getGameTime();
            if (missed != null && now - missed < MISS_WAIT && now >= missed) continue;   // looked lately and found nowhere
            Spot spot = site(level, v, kind);
            if (spot == null) {
                MISSED.put(key, now);
                SHORT.put(v.id(), "no spot yet for " + words(kind));
                continue;
            }
            if (setOut(level, v, kind, spot)) return;
            return;                                                    // waiting on a hand or the makings: one thing at a time
        }
        SHORT.remove(v.id());
    }

    /** A spot for a piece: where, and which way it faces. */
    record Spot(BlockPos pos, Direction facing) {}

    /** Set a piece out at its spot: one out of the stores (made first at the town's bench if there is none), by hand. */
    static boolean setOut(ServerLevel level, Villages.Village v, String kind, Spot spot) {
        Item item = itemOf(kind);
        UUID id = v.id();
        if (Market.stock(level, id, s -> s.is(item)) <= 0) {
            List<BlockPos> chests = Villages.storeChests(level, id);
            BlockPos at = chests.isEmpty() ? v.centre() : chests.get(0);
            if (!TownJobs.atWork(level, v, "street furniture", at, "making " + words(kind) + " at the storehouse bench",
                    kind.equals(FOUNTAIN) || kind.equals(PILLAR) ? AssistantEntity.StationTask.SMELT : AssistantEntity.StationTask.WOOD)) {
                SHORT.put(id, "waiting for a hand to make " + words(kind));
                return false;
            }
            if (make(level, v, item, kind).isEmpty()) {
                MISSED.put(id + "/" + kind, level.getGameTime());            // [idle470] nothing to make it of: the next thing first, and no hand called to the bench for it again yet
                return false;
            }
        }
        if (!TownBlocks.mayAll(level, v, TownBlocks.Why.DECOR, spot.pos())) return false;
        if (!TownJobs.atWork(level, v, "street furniture", spot.pos(), "setting out " + words(kind))) {
            SHORT.put(id, "waiting for a hand to set out " + words(kind));
            return false;
        }
        ItemStack one = Crafts.takeOne(level, v, s -> s.is(item));
        if (one.isEmpty()) return false;
        BlockState st = stateFor(level, v, kind, one, spot);
        level.setBlock(spot.pos(), st, Block.UPDATE_ALL);
        level.playSound(null, spot.pos(), st.getSoundType().getPlaceSound(), SoundSource.BLOCKS, 0.8F, 1.0F);
        add(id, kind, spot.pos());
        VERGES.remove(id);
        MISSED.keySet().removeIf(k -> k.startsWith(id + "/"));       // a new piece: a chair's table, a bench's pair, a bin's bench
        String line = words(kind) + " set out " + where(level, v, spot.pos());
        List<String> lately = LATELY.computeIfAbsent(id, x -> java.util.Collections.synchronizedList(new ArrayList<>()));
        lately.add(line);
        while (lately.size() > 6) lately.remove(0);
        SHORT.remove(id);
        LOG.info("[MCA-STREETS] {}: {} at {}", Villages.name(id), line, spot.pos().toShortString());
        return true;
    }

    /** One made at the town's bench out of the stores, on the public works' account (into the stores); empty if not. */
    static ItemStack make(ServerLevel level, Villages.Village v, Item item, String kind) {
        Villages.Age age = Villages.ageOf(v.id());
        if (!Tiers.allows(level, age, item)) {
            SHORT.put(v.id(), words(kind) + ": " + Tiers.refusal(level, age, item));
            return ItemStack.EMPTY;
        }
        Bench.Hand hand = Bench.handOf(level, v, null, null);
        if (!hand.table()) {                                            // the pieces are three by three: a crafting table's work
            SHORT.put(v.id(), words(kind) + " wants a crafting table at the storehouse");
            return ItemStack.EMPTY;
        }
        String wanting = "";
        // By the recipe of the town's own wood (the stores' most first), or its own colour of canvas: that recipe's makings
        // out of the stores, or made there (Bench), and the piece made of them, in that wood.
        for (String name : recipesFor(level, v, kind)) {
            var holder = level.getRecipeManager().byKey(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(McAssistantMod.MODID, name));
            if (holder.isEmpty() || !(holder.get().value() instanceof net.minecraft.world.item.crafting.CraftingRecipe r)) continue;
            List<Bench.Want> wants = wants(r);
            if (wants.isEmpty()) continue;
            Bench.Plan p = Bench.plan(level, v, wants, hand);
            if (!p.ok()) {
                if (wanting.isEmpty()) wanting = p.chain();
                continue;
            }
            Accounts.Scope scope = Accounts.as(Accounts.Dept.WORKS, Accounts.Purpose.BUILD);
            try {
                if (!Bench.take(level, v, p, null)) continue;
            } finally {
                scope.close();
            }
            ItemStack out = r.getResultItem(level.registryAccess()).copy();
            Crafts.store(level, v, out.copy());
            LOG.info("[MCA-STREETS] {}: the town's bench made {} for the streets (by {})", Villages.name(v.id()), Bench.words(item, out.getCount()), name);
            return out;
        }
        SHORT.put(v.id(), words(kind) + " wants " + (wanting.isEmpty() ? "a way to make it" : wanting));
        return ItemStack.EMPTY;
    }

    /** The recipes to make a piece by, in the order the town tries them: its woods as its stores hold them (most first), then
     *  oak; the parasol in the town's colour, then white, then any; the rest their one. */
    static List<String> recipesFor(ServerLevel level, Villages.Village v, String kind) {
        List<String> out = new ArrayList<>();
        Block b = ((net.minecraft.world.item.BlockItem) itemOf(kind)).getBlock();
        if (b.defaultBlockState().hasProperty(Wood.PROPERTY)) {
            for (String w : TownWood.held(level, v.id())) {
                Wood x = Wood.named(w);
                if (x != null && !out.contains(name(kind, x))) out.add(name(kind, x));
            }
            if (!out.contains(kind)) out.add(kind);
        } else if (b.defaultBlockState().hasProperty(ParasolBlock.COLOUR)) {
            DyeColor mine = PARASOL_COLOURS.get(Math.floorMod(v.id().hashCode(), PARASOL_COLOURS.size()));
            out.add(mine == DyeColor.WHITE ? kind : kind + "_" + mine.getName());
            if (!out.contains(kind)) out.add(kind);
            for (DyeColor c : DyeColor.values()) if (c != DyeColor.WHITE && !out.contains(kind + "_" + c.getName())) out.add(kind + "_" + c.getName());
        } else {
            out.add(kind);
        }
        return out;
    }

    private static String name(String kind, Wood w) {
        return w == Wood.OAK ? kind : kind + "_" + w.getSerializedName();
    }

    /** A crafting recipe's makings as the bench's wants: each kind of ingredient and how many of it. */
    static List<Bench.Want> wants(net.minecraft.world.item.crafting.CraftingRecipe r) {
        Map<String, Object[]> by = new LinkedHashMap<>();
        for (net.minecraft.world.item.crafting.Ingredient ing : r.getIngredients()) {
            if (ing.isEmpty()) continue;
            List<Item> kinds = new ArrayList<>();
            for (ItemStack s : ing.getItems()) if (!kinds.contains(s.getItem())) kinds.add(s.getItem());
            if (kinds.isEmpty()) continue;
            String key = kinds.toString();
            Object[] e = by.computeIfAbsent(key, k -> new Object[]{ ing, kinds, 0 });
            e[2] = (Integer) e[2] + 1;
        }
        List<Bench.Want> out = new ArrayList<>();
        for (Object[] e : by.values()) {
            net.minecraft.world.item.crafting.Ingredient ing = (net.minecraft.world.item.crafting.Ingredient) e[0];
            @SuppressWarnings("unchecked") List<Item> kinds = (List<Item>) e[1];
            int n = (Integer) e[2];
            out.add(new Bench.Want(s -> ing.test(s) && s.getComponentsPatch().isEmpty(), kinds, n, Bench.words(kinds.get(0), n)));
        }
        return out;
    }

    /** The block a piece is set down as: its wood (its own, else the town's), its colour, the way it faces. */
    static BlockState stateFor(ServerLevel level, Villages.Village v, String kind, ItemStack one, Spot spot) {
        Block b = ((net.minecraft.world.item.BlockItem) one.getItem()).getBlock();
        BlockState st = b.defaultBlockState();
        if (st.hasProperty(Wood.PROPERTY)) {
            Wood w = FurnitureBlock.on(one, Wood.PROPERTY, null);
            st = st.setValue(Wood.PROPERTY, w != null ? w : townWood(level, v));
        }
        if (st.hasProperty(ParasolBlock.COLOUR)) {
            DyeColor c = FurnitureBlock.on(one, ParasolBlock.COLOUR, null);
            st = st.setValue(ParasolBlock.COLOUR, c != null ? c : PARASOL_COLOURS.get(Math.floorMod(v.id().hashCode(), PARASOL_COLOURS.size())));
            st = st.setValue(ParasolBlock.ON_TABLE, level.getBlockState(spot.pos().below()).getBlock() instanceof CafeTableBlock);
        }
        if (st.hasProperty(FurnitureBlock.FACING)) st = st.setValue(FurnitureBlock.FACING, spot.facing());
        if (st.hasProperty(ParkBenchBlock.PART)) st = st.setValue(ParkBenchBlock.PART, ParkBenchBlockPart.of(level, spot.pos(), spot.facing()));
        return st;
    }

    /** The town's own colours for its parasols, when a plain one is set out: one of these, the town's. */
    static final List<DyeColor> PARASOL_COLOURS = List.of(DyeColor.RED, DyeColor.GREEN, DyeColor.BLUE, DyeColor.YELLOW, DyeColor.ORANGE, DyeColor.CYAN);

    /** The wood the town builds in: what its stores hold most of (TownWood), else oak. */
    static Wood townWood(ServerLevel level, Villages.Village v) {
        for (String w : TownWood.held(level, v.id())) {
            Wood x = Wood.named(w);
            if (x != null) return x;
        }
        return Wood.OAK;
    }

    static Item itemOf(String kind) {
        return BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(McAssistantMod.MODID, kind));
    }

    /** "a park bench". */
    static String words(String kind) {
        return switch (kind) {
            case BENCH -> "a park bench";
            case PICNIC -> "a picnic table";
            case TABLE -> "a café table";
            case CHAIR -> "a café chair";
            case PARASOL -> "a parasol";
            case PLANTER -> "a planter box";
            case BIN -> "a litter bin";
            case FOUNTAIN -> "a drinking fountain";
            default -> "a notice pillar";
        };
    }

    /** Where in words: "by the café", "by the park", "on the avenue north of the square". */
    static String where(ServerLevel level, Villages.Village v, BlockPos p) {
        for (Ledger.Building b : Ledger.buildings(v.id())) {
            if (b.anchor().distSqr(p) > 12 * 12) continue;
            if (TERRACES.contains(b.structure()) || Park.isGreen(b.structure())) return "by the " + Villages.spoken(b.structure());
        }
        int dx = p.getX() - v.centre().getX(), dz = p.getZ() - v.centre().getZ();
        String side = Math.abs(dx) > Math.abs(dz) ? (dx > 0 ? "east" : "west") : (dz > 0 ? "south" : "north");
        return "on the street " + side + " of the square";
    }

    // ------------------------------------------------------------------ where

    /** A spot for the next piece of this kind, or null. */
    @Nullable
    static Spot site(ServerLevel level, Villages.Village v, String kind) {
        return switch (kind) {
            case TABLE -> terraceTable(level, v);
            case CHAIR -> chairSpot(level, v);
            case PARASOL -> parasolSpot(level, v);
            case BENCH -> benchSpot(level, v);
            case BIN -> binSpot(level, v);
            case PICNIC -> picnicSpot(level, v);
            case PLANTER -> vergeSpot(level, v, PLANTER, 5, true);
            case FOUNTAIN -> vergeSpot(level, v, FOUNTAIN, 18, false);
            default -> vergeSpot(level, v, PILLAR, 24, false);
        };
    }

    /** Is this cell somewhere a piece may stand: on firm ground at the surface, room over it, open ground the gate lets the
     *  town's dressing into (no street, square, doorway, way in or building's ground), no farmland, no other site's claim. */
    static boolean open(ServerLevel level, Villages.Village v, BlockPos p, int headroom) {
        if (!Arrived.at(level, p)) return false;
        for (int h = 0; h < headroom; h++) {
            BlockState st = level.getBlockState(p.above(h));
            if (!st.canBeReplaced() || !level.getFluidState(p.above(h)).isEmpty()) return false;
            if (!st.isAir() && !st.is(net.minecraft.tags.BlockTags.REPLACEABLE)) return false;
        }
        BlockState below = level.getBlockState(p.below());
        if (!below.isFaceSturdy(level, p.below(), Direction.UP) || below.is(Blocks.DIRT_PATH) || below.is(Blocks.GRAVEL) || below.is(Blocks.FARMLAND)
                || below.getBlock() instanceof FurnitureBlock) return false;
        int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, p.getX(), p.getZ());
        if (Math.abs(top - p.getY()) > 0) return false;
        int dx = p.getX() - v.centre().getX(), dz = p.getZ() - v.centre().getZ();
        if (Villages.onFarmland(v.id(), dx, dz, 0, 0)) return false;
        if (!TownBlocks.allows(level, v, p, TownBlocks.Why.DECOR)) return false;
        if (Scene.doorNear(level, p, 1) != null) return false;
        if (onMarket(v.id(), p)) return false;
        return SiteClaims.meets(v.id(), p.getX(), p.getZ(), p.getX(), p.getZ(), 0, "plot", "plaza", CLAIM) == null;
    }

    /** [square6] On the market place's ground, or the gap of a block it keeps round it (MarketPlace)? */
    static boolean onMarket(UUID village, BlockPos p) {
        MarketPlace.Site m = MarketPlace.site(village);
        return m != null && p.getX() >= m.x0() - 1 && p.getX() <= m.x1() + 1 && p.getZ() >= m.z0() - 1 && p.getZ() <= m.z1() + 1;
    }

    /**
     * A piece in the way of a site laid out since (the market place, a park, a pit, a field: anything SiteClaims holds but a
     * building's plot, the square and the gazebo, which the pieces are set beside on purpose): the streets' hand takes it
     * up, into the stores in its own wood, a bin's contents with it. One a turn; true when one was.
     */
    static boolean giveWay(ServerLevel level, Villages.Village v) {
        UUID id = v.id();
        for (Piece p : pieces(id)) {
            BlockPos at = p.pos();
            if (!Arrived.at(level, at)) continue;
            String site = onMarket(id, at) ? "market place"
                : SiteClaims.meets(id, at.getX(), at.getZ(), at.getX(), at.getZ(), 0, "plot", "plaza", CLAIM, "gazebo");
            if (site == null) continue;
            BlockState st = level.getBlockState(at);
            if (!(st.getBlock() instanceof FurnitureBlock)) continue;
            if (!TownJobs.atWork(level, v, "street furniture", at, "taking up " + words(p.kind()) + " for the " + site)) return true;
            if (level.getBlockEntity(at) instanceof LitterBinBlockEntity bin) for (ItemStack s : bin.empty()) Crafts.store(level, v, s);
            ItemStack piece = FurnitureBlock.stackOf(st.getBlock(), st);
            level.removeBlock(at, false);
            Crafts.store(level, v, piece);
            pieces(id).remove(p);
            write(id);
            VERGES.remove(id);
            String line = words(p.kind()) + " taken up for the " + site;
            List<String> lately = LATELY.computeIfAbsent(id, x -> java.util.Collections.synchronizedList(new ArrayList<>()));
            lately.add(line);
            while (lately.size() > 6) lately.remove(0);
            LOG.info("[MCA-STREETS] {}: {} at {}", Villages.name(id), line, at.toShortString());
            return true;
        }
        return false;
    }

    /** No piece of this kind within so many blocks (the spacing along a street). */
    static boolean spaced(UUID village, String kind, BlockPos p, int apart) {
        for (Piece q : pieces(village)) if (q.kind().equals(kind) && q.pos().distSqr(p) < (double) apart * apart) return false;
        return true;
    }

    /** No piece of any kind on this cell or right beside it (a bin beside a bench is placed on purpose: binSpot). */
    static boolean clear(UUID village, BlockPos p, int apart) {
        for (Piece q : pieces(village)) if (Math.abs(q.pos().getX() - p.getX()) <= apart && Math.abs(q.pos().getZ() - p.getZ()) <= apart
            && Math.abs(q.pos().getY() - p.getY()) <= 2) return false;
        return true;
    }

    /**
     * The verge cells: beside a street of the plan (an avenue, a ring street, a side street the town has come to), not on
     * it, facing it; worked out from the plan and kept a while, nearest the square first.
     */
    @SuppressWarnings("unchecked")
    static List<Spot> verges(ServerLevel level, Villages.Village v) {
        Object[] c = VERGES.get(v.id());
        long now = level.getGameTime();
        if (c != null && now - (Long) c[0] < 6000L && now >= (Long) c[0]) return (List<Spot>) c[1];
        List<Spot> out = new ArrayList<>();
        int reach = Math.min(80, TownPlan.reach(Math.max(1, CityGrowth.rings(v.id()))));
        BlockPos centre = v.centre();
        com.jrpetty.mcassistant.village.TownLayout plan = Layouts.of(v);
        for (int dx = -reach; dx <= reach; dx++) {
            for (int dz = -reach; dz <= reach; dz++) {
                if (plan.isStreet(dx, dz) || TownPlan.isSquare(dx, dz)) continue;
                if (Math.max(Math.abs(dx), Math.abs(dz)) == TownPlan.PLAZA) continue;   // the square's wall line
                Direction to = null;
                for (Direction d : Direction.Plane.HORIZONTAL) {
                    int nx = dx + d.getStepX(), nz = dz + d.getStepZ();
                    if (plan.isStreet(nx, nz) && !TownPlan.isSquare(nx, nz)) { to = d; break; }
                }
                if (to == null) continue;
                int x = centre.getX() + dx, z = centre.getZ() + dz;
                if (!Arrived.here(level, x >> 4, z >> 4)) continue;
                int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
                if (Math.abs(y - centre.getY()) > 10) continue;
                out.add(new Spot(new BlockPos(x, y, z), to));
            }
        }
        out.sort(Comparator.comparingInt(s -> Math.max(Math.abs(s.pos().getX() - centre.getX()), Math.abs(s.pos().getZ() - centre.getZ()))));
        VERGES.put(v.id(), new Object[]{ now, out });
        return out;
    }

    /** A verge spot for a piece of this kind, so far from the last of its kind, the first that is open. */
    @Nullable
    static Spot vergeSpot(ServerLevel level, Villages.Village v, String kind, int apart, boolean avenuesFirst) {
        List<Spot> all = verges(level, v);
        for (int pass = avenuesFirst ? 0 : 1; pass < 2; pass++) {
            for (Spot s : all) {
                if (pass == 0 && !onAvenue(v, s.pos())) continue;
                if (!spaced(v.id(), kind, s.pos(), apart) || !clear(v.id(), s.pos(), 1)) continue;
                if (open(level, v, s.pos(), kind.equals(PILLAR) ? 3 : 2)) return s;
            }
        }
        return null;
    }

    static boolean onAvenue(Villages.Village v, BlockPos p) {
        int dx = Math.abs(p.getX() - v.centre().getX()), dz = Math.abs(p.getZ() - v.centre().getZ());
        return dx <= TownPlan.AVENUE + 1 || dz <= TownPlan.AVENUE + 1;
    }

    /**
     * A bench: first the second half of a lone bench (so benches stand in twos); then round a park's edge, facing in; then
     * the verge of a street, facing it, every eight blocks.
     */
    @Nullable
    static Spot benchSpot(ServerLevel level, Villages.Village v) {
        for (Piece p : pieces(v.id())) {
            if (!p.kind().equals(BENCH) || !Arrived.at(level, p.pos())) continue;
            BlockState st = level.getBlockState(p.pos());
            if (!(st.getBlock() instanceof ParkBenchBlock) || st.getValue(ParkBenchBlock.PART) != ParkBenchBlock.Part.SINGLE) continue;
            Direction f = st.getValue(FurnitureBlock.FACING);
            for (Direction side : new Direction[]{ f.getClockWise(), f.getCounterClockWise() }) {
                BlockPos q = p.pos().relative(side);
                if (open(level, v, q, 2)) return new Spot(q, f);
            }
        }
        Spot park = parkEdge(level, v, BENCH, 7);
        if (park != null) return park;
        return vergeSpot(level, v, BENCH, 8, true);
    }

    /** A cell just outside a park's ground, facing into it, so far from others of its kind. */
    @Nullable
    static Spot parkEdge(ServerLevel level, Villages.Village v, String kind, int apart) {
        for (Ledger.Building b : Ledger.buildings(v.id())) {
            if (!Park.isGreen(b.structure()) || !Arrived.at(level, b.anchor())) continue;
            int[] fp = Footways.footprint(b, true);
            List<Spot> ring = new ArrayList<>();
            for (int x = fp[0] - 1; x <= fp[1] + 1; x++) {
                ring.add(edge(level, x, fp[2] - 1, Direction.SOUTH));
                ring.add(edge(level, x, fp[3] + 1, Direction.NORTH));
            }
            for (int z = fp[2]; z <= fp[3]; z++) {
                ring.add(edge(level, fp[0] - 1, z, Direction.EAST));
                ring.add(edge(level, fp[1] + 1, z, Direction.WEST));
            }
            for (Spot s : ring) {
                if (s == null || !spaced(v.id(), kind, s.pos(), apart) || !clear(v.id(), s.pos(), 1)) continue;
                if (open(level, v, s.pos(), 2)) return s;
            }
        }
        return null;
    }

    @Nullable
    private static Spot edge(ServerLevel level, int x, int z, Direction facing) {
        if (!Arrived.here(level, x >> 4, z >> 4)) return null;
        return new Spot(new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z), facing);
    }

    /** A bin: beside a bench that has none within six blocks, else by a terrace's door, else on a verge. */
    @Nullable
    static Spot binSpot(ServerLevel level, Villages.Village v) {
        for (Piece p : pieces(v.id())) {
            if (!p.kind().equals(BENCH) && !p.kind().equals(TABLE) && !p.kind().equals(PICNIC)) continue;
            if (!spaced(v.id(), BIN, p.pos(), 6)) continue;
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockPos q = p.pos().relative(d, 2);
                if (open(level, v, q, 2) && clearExcept(v.id(), q, p.pos())) return new Spot(q, Direction.NORTH);
            }
        }
        return vergeSpot(level, v, BIN, 10, true);
    }

    private static boolean clearExcept(UUID village, BlockPos q, BlockPos by) {
        for (Piece p : pieces(village)) {
            if (p.pos().equals(by)) continue;
            if (Math.abs(p.pos().getX() - q.getX()) <= 1 && Math.abs(p.pos().getZ() - q.getZ()) <= 1) return false;
        }
        return true;
    }

    /** A café table on a terrace: open ground near the door of a café, a diner, a bakery or the tavern, with room for a chair
     *  either side of it, off the way in. */
    @Nullable
    static Spot terraceTable(ServerLevel level, Villages.Village v) {
        for (Ledger.Building b : Ledger.buildings(v.id())) {
            if (!TERRACES.contains(b.structure()) || !Arrived.at(level, b.anchor())) continue;
            int have = 0;
            for (Piece p : pieces(v.id())) if (p.kind().equals(TABLE) && p.pos().distSqr(b.anchor()) < 14 * 14) have++;
            int heads = Villages.headcount(v.id());
            if (have >= (heads >= 30 ? 2 : 1)) continue;
            BlockPos door = frontOf(level, v, b);
            List<BlockPos> cells = new ArrayList<>();
            for (BlockPos q : BlockPos.betweenClosed(door.offset(-5, -1, -5), door.offset(5, 1, 5))) cells.add(q.immutable());
            cells.sort(Comparator.comparingDouble(q -> q.distSqr(door)));
            for (BlockPos q : cells) {
                if (q.distSqr(door) < 2 * 2 || !spaced(v.id(), TABLE, q, 3) || !clear(v.id(), q, 1)) continue;
                if (!open(level, v, q, 3)) continue;
                for (Direction d : new Direction[]{ Direction.EAST, Direction.NORTH }) {
                    if (open(level, v, q.relative(d), 2) && open(level, v, q.relative(d.getOpposite()), 2)) return new Spot(q, d);
                }
            }
        }
        return null;
    }

    /** The way out of a building's front door (the cell outside it), else the middle of the open ground before its front. */
    static BlockPos frontOf(ServerLevel level, Villages.Village v, Ledger.Building b) {
        BlockPos door = Neighbourly.doorSpot(level, v.id(), b.anchor());
        if (!door.equals(b.anchor())) return door;
        for (BlockPos q : BlockPos.betweenClosed(b.anchor().offset(-8, -1, -8), b.anchor().offset(8, 2, 8))) {
            BlockState st = level.getBlockState(q);
            if (st.getBlock() instanceof net.minecraft.world.level.block.DoorBlock
                    && st.getValue(net.minecraft.world.level.block.DoorBlock.HALF) == net.minecraft.world.level.block.state.properties.DoubleBlockHalf.LOWER) {
                Direction d = st.getValue(net.minecraft.world.level.block.DoorBlock.FACING);
                BlockPos a = q.relative(d), c = q.relative(d.getOpposite());
                return (a.distSqr(b.anchor()) > c.distSqr(b.anchor()) ? a : c).immutable();
            }
        }
        int[] fp = Footways.footprint(b, true);
        Direction front = b.facing().getOpposite();
        int x = (fp[0] + fp[1]) / 2, z = (fp[2] + fp[3]) / 2;
        if (front == Direction.NORTH) z = fp[2] - 1;
        else if (front == Direction.SOUTH) z = fp[3] + 1;
        else if (front == Direction.WEST) x = fp[0] - 1;
        else x = fp[1] + 1;
        return new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
    }

        /** A chair at a café table with fewer than two: on the open side of it, facing it. */
    @Nullable
    static Spot chairSpot(ServerLevel level, Villages.Village v) {
        for (Piece p : pieces(v.id())) {
            if (!p.kind().equals(TABLE) || !Arrived.at(level, p.pos()) || !(level.getBlockState(p.pos()).getBlock() instanceof CafeTableBlock)) continue;
            int chairs = 0;
            for (Direction d : Direction.Plane.HORIZONTAL) if (level.getBlockState(p.pos().relative(d)).getBlock() instanceof CafeChairBlock) chairs++;
            if (chairs >= 2) continue;
            for (Direction d : new Direction[]{ Direction.EAST, Direction.WEST, Direction.NORTH, Direction.SOUTH }) {
                BlockPos q = p.pos().relative(d);
                BlockPos opposite = p.pos().relative(d.getOpposite());
                boolean pairSide = chairs == 0 || level.getBlockState(opposite).getBlock() instanceof CafeChairBlock;
                if (pairSide && open(level, v, q, 2)) return new Spot(q, d.getOpposite());
            }
        }
        return null;
    }

    /** A parasol through a café table that has none, if there is room for the canopy over it. */
    @Nullable
    static Spot parasolSpot(ServerLevel level, Villages.Village v) {
        for (Piece p : pieces(v.id())) {
            if (!p.kind().equals(TABLE) || !Arrived.at(level, p.pos()) || !(level.getBlockState(p.pos()).getBlock() instanceof CafeTableBlock)) continue;
            BlockPos up = p.pos().above();
            if (level.getBlockState(up).getBlock() instanceof ParasolBlock || !level.getBlockState(up).isAir()) continue;
            boolean room = true;
            for (BlockPos q : BlockPos.betweenClosed(up.offset(-1, 1, -1), up.offset(1, 2, 1))) if (!level.getBlockState(q).isAir()) { room = false; break; }
            if (room) return new Spot(up, Direction.NORTH);
        }
        return null;
    }

    /** A picnic table: at a park's edge, else by the water, else on a wide verge; room to sit on both sides. */
    @Nullable
    static Spot picnicSpot(ServerLevel level, Villages.Village v) {
        Spot park = parkEdge(level, v, PICNIC, 5);
        if (park != null && sides(level, v, park)) return park;
        BlockPos water = waterfront(level, v);
        if (water != null) {
            for (BlockPos q : BlockPos.betweenClosed(water.offset(-4, -1, -4), water.offset(4, 1, 4))) {
                BlockPos p = q.immutable();
                if (!spaced(v.id(), PICNIC, p, 5) || !clear(v.id(), p, 1) || !open(level, v, p, 2)) continue;
                for (Direction d : new Direction[]{ Direction.NORTH, Direction.EAST }) {
                    Spot s = new Spot(p, d);
                    if (sides(level, v, s)) return s;
                }
            }
        }
        return null;
    }

    /** Room to get to both benches of a picnic table: the cells either side of its long sides standable. */
    private static boolean sides(ServerLevel level, Villages.Village v, Spot s) {
        return Seating.standable(level, s.pos().relative(s.facing())) && Seating.standable(level, s.pos().relative(s.facing().getOpposite()));
    }

    /** The water's edge nearest the town's middle within its reach (a bank a folk can stand on by water), or null. */
    @Nullable
    static BlockPos waterfront(ServerLevel level, Villages.Village v) {
        Object[] c = WATER.get(v.id());
        long now = level.getGameTime();
        if (c != null && now - (Long) c[0] < 12000L && now >= (Long) c[0]) return (BlockPos) c[1];
        BlockPos best = null;
        BlockPos centre = v.centre();
        double bd = Double.MAX_VALUE;
        for (int dx = -56; dx <= 56; dx += 4) {
            for (int dz = -56; dz <= 56; dz += 4) {
                int x = centre.getX() + dx, z = centre.getZ() + dz;
                if (!Arrived.here(level, x >> 4, z >> 4) || TownPlan.isSquare(dx, dz)) continue;
                int y = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1;
                BlockPos w = new BlockPos(x, y, z);
                if (!level.getFluidState(w).is(FluidTags.WATER) || Math.abs(y - centre.getY()) > 8) continue;
                for (Direction d : Direction.Plane.HORIZONTAL) {
                    BlockPos bank = w.relative(d).above();
                    if (!Arrived.at(level, bank)) continue;                               // [open462] over the edge of what has come
                    if (!level.getFluidState(bank.below()).isEmpty() || !Seating.standable(level, bank)) continue;
                    if (!Shores.walkedTo(level, v, bank)) continue;                       // [shore429] and home again
                    double dist = bank.distSqr(centre);
                    if (dist < bd) { bd = dist; best = bank.immutable(); }
                }
            }
        }
        WATER.put(v.id(), new Object[]{ now, best });
        return best;
    }

    private static final Map<UUID, Object[]> WATER = new ConcurrentHashMap<>();

    /**
     * Where the young hang about: just off a park's edge (the far side from the square), else the outer edge of the first
     * ring street; never on the square.
     */
    @Nullable
    static BlockPos edgeOfGreen(ServerLevel level, Villages.Village v) {
        BlockPos centre = v.centre();
        for (Ledger.Building b : Ledger.buildings(v.id())) {
            if (!Park.isGreen(b.structure()) || !Arrived.at(level, b.anchor())) continue;
            int[] fp = Footways.footprint(b, true);
            int x = b.anchor().getX() >= centre.getX() ? fp[1] + 2 : fp[0] - 2;
            int z = b.anchor().getZ();
            if (!Arrived.here(level, x >> 4, z >> 4)) continue;
            return new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
        }
        int u = TownPlan.RING + TownPlan.STREET + 1;
        int x = centre.getX() + u, z = centre.getZ() + u;
        if (!Arrived.here(level, x >> 4, z >> 4)) return null;
        return new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
    }

    // ------------------------------------------------------------------ the gazebo

    /** The ledger's note of the town's gazebo: "x,y,z,facing,done". */
    static final String GAZEBO = "street.gazebo";
    /** A gazebo at this many folk, from the Stone Age; a piece of it laid each turn, this many blocks at a time. */
    static final int GAZEBO_FOLK = 30, GAZEBO_STEP = 8;

    /**
     * The town's gazebo, once it has thirty folk and builds in stone: a five-block square deck of its own planks on a corner
     * post at each corner, rails round three sides and the fourth open to the street, a stepped roof of its stairs with an
     * overhang, a lantern under it where the town has them, and a bench of three across the back. Set back off a street on
     * open ground, claimed, and laid a few blocks a turn by the streets' hand, out of the stores (TownWood: the town's own
     * wood, paid for block by block; nothing laid that the stores cannot give). True while the hand is at it.
     */
    static boolean gazebo(ServerLevel level, Villages.Village v) {
        UUID id = v.id();
        if (Villages.headcount(id) < (gazeboFolkForTests > 0 ? gazeboFolkForTests : GAZEBO_FOLK) || Villages.ageOf(id).ordinal() < Villages.Age.STONE.ordinal()) return false;
        String note = Ledger.note(id, GAZEBO);
        BlockPos c;
        Direction open;
        if (note == null || note.isEmpty()) {
            String key = id + "/gazebo";
            Long missed = MISSED.get(key);
            long now = level.getGameTime();
            if (missed != null && now - missed < MISS_WAIT * 2 && now >= missed) return false;
            Spot s = gazeboSite(level, v);
            if (s == null) {
                MISSED.put(key, now);
                return false;
            }
            c = s.pos();
            open = s.facing();
            Ledger.note(id, GAZEBO, c.getX() + "," + c.getY() + "," + c.getZ() + "," + open.getName() + ",0");
            SiteClaims.claim(id, "gazebo", c.getX() - 3, c.getZ() - 3, c.getX() + 3, c.getZ() + 3);
        } else {
            String[] p = note.split(",");
            if (p.length < 5 || p[4].equals("1")) return false;
            Long missed = MISSED.get(id + "/gazebo");                            // [idle470] the stores had nothing for it a while ago
            long now = level.getGameTime();
            if (missed != null && now - missed < MISS_WAIT && now >= missed) return false;
            c = new BlockPos(Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2]));
            open = Direction.byName(p[3]);
            if (open == null) open = Direction.SOUTH;
        }
        if (!Arrived.at(level, c)) return false;
        Wood wood = townWood(level, v);
        List<Object[]> plan = gazeboPlan(c, open, wood);
        int laid = 0;
        for (Object[] step : plan) {
            BlockPos at = (BlockPos) step[0];
            BlockState want = (BlockState) step[1];
            if (sameShape(level.getBlockState(at), want)) continue;
            if (laid == 0 && !TownJobs.atWork(level, v, "street furniture", c, "building the gazebo", AssistantEntity.StationTask.WOOD)) {
                SHORT.put(id, "waiting for a hand to build the gazebo");
                return true;
            }
            boolean ok;
            if (want.getBlock() instanceof FurnitureBlock) {
                ItemStack one = Crafts.takeOne(level, v, x -> x.is(want.getBlock().asItem()));
                if (one.isEmpty()) one = make(level, v, want.getBlock().asItem(), BENCH).isEmpty() ? ItemStack.EMPTY
                    : Crafts.takeOne(level, v, x -> x.is(want.getBlock().asItem()));
                ok = !one.isEmpty();
                if (ok) {
                    level.setBlock(at, want, Block.UPDATE_ALL);
                    add(id, BENCH, at);
                }
            } else if (want.is(Blocks.LANTERN)) {
                ok = Masonry.canLight(level, v) && TownWood.lay(level, v, at, want, "the gazebo");
                if (!ok) continue;                                    // no lantern: the gazebo stands without one
            } else {
                ok = TownWood.lay(level, v, at, want, "the gazebo");
            }
            if (!ok) {
                SHORT.put(id, "the gazebo waits on the stores for " + want.getBlock().getName().getString().toLowerCase(java.util.Locale.ROOT));
                if (laid == 0) MISSED.put(id + "/gazebo", level.getGameTime());
                return laid > 0;
            }
            if (++laid >= GAZEBO_STEP) break;
        }
        // Shapes settled (the rails joined, the roof's corners turned) once all is down.
        for (Object[] step : plan) {
            BlockPos at = (BlockPos) step[0];
            BlockState st = level.getBlockState(at);
            BlockState shaped = Block.updateFromNeighbourShapes(st, level, at);
            if (shaped != st) level.setBlock(at, shaped, Block.UPDATE_CLIENTS);
        }
        boolean done = true;
        for (Object[] step : plan) {
            if (((BlockState) step[1]).is(Blocks.LANTERN)) continue;
            if (!sameShape(level.getBlockState((BlockPos) step[0]), (BlockState) step[1])) { done = false; break; }
        }
        if (done) {
            Ledger.note(id, GAZEBO, c.getX() + "," + c.getY() + "," + c.getZ() + "," + open.getName() + ",1");
            List<String> lately = LATELY.computeIfAbsent(id, x -> java.util.Collections.synchronizedList(new ArrayList<>()));
            lately.add("the gazebo finished " + where(level, v, c));
            LOG.info("[MCA-STREETS] {}: the gazebo finished at {}", Villages.name(id), c.toShortString());
            Villages.tell(id, level.getDayTime() / 24000L, "The town's gazebo was finished " + where(level, v, c));
        }
        return laid > 0;
    }

    /** Tests: the town's size for a gazebo (0: as the game has it). */
    private static volatile int gazeboFolkForTests = 0;

    public static void gazeboFolkForTests(int folk) {
        gazeboFolkForTests = folk;
    }

    /** Has the town finished its gazebo? */
    public static boolean gazeboDone(UUID village) {
        String note = Ledger.note(village, GAZEBO);
        return note != null && note.endsWith(",1");
    }

    /**
     * The gazebo's blocks, in the order they go down: the deck (in place of the ground), the corner posts, the rails, the
     * bench across the back, the roof from the eaves up, the lantern. {@code c} is the middle of its deck at ground height,
     * {@code open} the side open to the street.
     */
    static List<Object[]> gazeboPlan(BlockPos c, Direction open, Wood wood) {
        List<Object[]> out = new ArrayList<>();
        String w = wood.getSerializedName();
        BlockState planks = block(w + "_planks"), log = block(w.equals("crimson") || w.equals("warped") ? w + "_stem" : w.equals("bamboo") ? "bamboo_block" : w + "_log");
        BlockState fence = block(w + "_fence"), stair = block(w + "_stairs"), slab = block(w + "_slab");
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) out.add(new Object[]{ c.offset(dx, -1, dz), planks });
        for (int dx : new int[]{ -2, 2 }) for (int dz : new int[]{ -2, 2 }) for (int h = 0; h < 3; h++) out.add(new Object[]{ c.offset(dx, h, dz), log });
        Direction right = open.getClockWise();
        for (int k = -1; k <= 1; k++) {
            for (Direction side : new Direction[]{ open.getOpposite(), right, right.getOpposite() }) {
                BlockPos at = c.relative(side, 2).relative(side.getClockWise(), k);
                out.add(new Object[]{ at, fence });
            }
            if (k != 0) out.add(new Object[]{ c.relative(open, 2).relative(right, k), fence });   // the front's two rails either side of the way in
        }
        Direction faces = open;                                       // the bench looks out of the open side
        for (int k = -1; k <= 1; k++) {
            BlockPos at = c.relative(open.getOpposite(), 1).relative(right, k);
            BlockState bench = com.jrpetty.mcassistant.item.StreetItems.PARK_BENCH.get().defaultBlockState()
                .setValue(FurnitureBlock.FACING, faces).setValue(Wood.PROPERTY, wood)
                .setValue(ParkBenchBlock.PART, k == 0 ? ParkBenchBlock.Part.MIDDLE : k > 0 ? ParkBenchBlock.Part.RIGHT : ParkBenchBlock.Part.LEFT);   // right: the sitter's
            out.add(new Object[]{ at, bench });
        }
        // The roof: a ring of stairs round the seven-block eaves, planks inside it; then a ring round five; a slab on top.
        for (int ring = 3, y = 3; ring >= 1; ring--, y++) {
            for (int dx = -ring; dx <= ring; dx++) {
                for (int dz = -ring; dz <= ring; dz++) {
                    BlockPos at = c.offset(dx, y, dz);
                    if (Math.max(Math.abs(dx), Math.abs(dz)) == ring) {
                        Direction in = Math.abs(dx) >= Math.abs(dz) ? (dx > 0 ? Direction.WEST : Direction.EAST) : (dz > 0 ? Direction.NORTH : Direction.SOUTH);
                        out.add(new Object[]{ at, ring == 1 ? slab : stair.setValue(net.minecraft.world.level.block.StairBlock.FACING, in) });
                    } else if (ring > 1) {
                        out.add(new Object[]{ at, planks });
                    }
                }
            }
        }
        out.add(new Object[]{ c.above(5), slab });                    // the cap
        out.add(new Object[]{ c.above(2), Blocks.LANTERN.defaultBlockState().setValue(net.minecraft.world.level.block.LanternBlock.HANGING, true) });
        return out;
    }

    /** The same thing, whatever its wood (TownWood lays the town's own: spruce stairs for oak's). */
    static boolean sameShape(BlockState have, BlockState want) {
        if (have.getBlock() == want.getBlock()) return true;
        String a = BuiltInRegistries.BLOCK.getKey(have.getBlock()).getPath(), b = BuiltInRegistries.BLOCK.getKey(want.getBlock()).getPath();
        String wa = TownWood.of(have.getBlock()), wb = TownWood.of(want.getBlock());
        return wa != null && wb != null && a.startsWith(wa) && b.startsWith(wb) && a.substring(wa.length()).equals(b.substring(wb.length()));
    }

    private static BlockState block(String name) {
        return BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.withDefaultNamespace(name)).defaultBlockState();
    }

    /** A spot for the gazebo: open ground three blocks back off a street's verge, its deck and the cells round it all clear. */
    @Nullable
    static Spot gazeboSite(ServerLevel level, Villages.Village v) {
        for (Spot s : verges(level, v)) {
            BlockPos c = s.pos().relative(s.facing().getOpposite(), 3);
            int dx = c.getX() - v.centre().getX(), dz = c.getZ() - v.centre().getZ();
            if (Math.max(Math.abs(dx), Math.abs(dz)) < TownPlan.RING + TownPlan.STREET + 3) continue;   // out past the first ring
            boolean ok = true;
            for (int x = -3; x <= 3 && ok; x++) {
                for (int z = -3; z <= 3 && ok; z++) {
                    BlockPos q = new BlockPos(c.getX() + x, c.getY(), c.getZ() + z);
                    int qx = q.getX() - v.centre().getX(), qz = q.getZ() - v.centre().getZ();
                    if (Layouts.street(v, qx, qz) || TownPlan.isSquare(qx, qz)) { ok = false; break; }
                    if (Math.abs(x) <= 2 && Math.abs(z) <= 2 && (!open(level, v, q, 5) || !clear(v.id(), q, 0))) ok = false;
                }
            }
            if (ok) return new Spot(c, s.facing());
        }
        return null;
    }

    // ------------------------------------------------------------------ the bins

    /** A bin half full or more, emptied into the stores by the streets' hand (sweepers first). True if a hand is at it. */
    static boolean emptyBins(ServerLevel level, Villages.Village v) {
        for (Piece p : pieces(v.id())) {
            if (!p.kind().equals(BIN) || !Arrived.at(level, p.pos())) continue;
            BlockState st = level.getBlockState(p.pos());
            if (!(st.getBlock() instanceof LitterBinBlock) || st.getValue(LitterBinBlock.FILL) < 2) continue;
            if (!(level.getBlockEntity(p.pos()) instanceof LitterBinBlockEntity bin)) continue;
            if (!TownJobs.atWork(level, v, "street furniture", p.pos(), "emptying the litter bin", AssistantEntity.StationTask.HAUL)) return true;
            int n = 0;
            for (ItemStack s : bin.empty()) {
                n += s.getCount();
                Crafts.store(level, v, s);
            }
            level.playSound(null, p.pos(), SoundEvents.BARREL_CLOSE, SoundSource.BLOCKS, 0.6F, 1.2F);
            LOG.info("[MCA-STREETS] {}: a litter bin emptied into the stores ({} things)", Villages.name(v.id()), n);
            return true;
        }
        return false;
    }

    // ------------------------------------------------------------------ the bills

    /** What the notice pillar has pasted up: the town's own news, read off its books. */
    public static List<String> bills(ServerLevel level, Villages.Village v) {
        UUID id = v.id();
        long day = level.getDayTime() / 24000L;
        List<String> out = new ArrayList<>();
        for (int d = 0; d < 7; d++) {
            if (Market.marketDay(id, day + d)) {
                out.add(d == 0 ? "Market day today, on the square" : "Market day in " + d + (d == 1 ? " day" : " days"));
                break;
            }
        }
        if (RestDay.today(id, day)) out.add("The day of rest: the service, then the games");
        Festivals.Feast soon = null;
        long soonest = Long.MAX_VALUE;
        for (Festivals.Feast f : Festivals.Feast.values()) {
            long when = Festivals.next(id, day, f);
            if (when < soonest) { soonest = when; soon = f; }
        }
        if (soon != null && soonest - day <= 12) {
            long in = soonest - day;
            out.add(cap(soon.words) + (in == 0 ? " today" : " in " + in + (in == 1 ? " day" : " days")));
        }
        int jobs = 0;
        for (JobMarket.Opening o : JobMarket.openings(id)) {
            if (o.state != JobMarket.State.OPEN || jobs >= 2) continue;
            out.add("Wanted: a " + o.trade.toLowerCase(java.util.Locale.ROOT).replace('_', ' ') + ", " + o.wage + " a day");
            jobs++;
        }
        List<Chronicle.Entry> news = Chronicle.of(id);
        for (int i = news.size() - 1, k = 0; i >= 0 && k < 2; i--, k++) {
            Chronicle.Entry e = news.get(i);
            if (day - e.day() <= 7) out.add("Day " + e.day() + ": " + e.text());
        }
        if (out.isEmpty()) out.add("Bill posters will be prosecuted");
        return out;
    }

    /** The bills for a player at a pillar here: a heading and each bill. */
    public static List<String> notices(ServerLevel level, BlockPos pos) {
        Villages.Village v = Villages.nearest(level, pos, 128);
        List<String> out = new ArrayList<>();
        if (v == null) {
            out.add("The pillar is bare: no town has pasted anything up here.");
            return out;
        }
        out.add("§6Pasted up on the pillar at " + Villages.name(v.id()) + ":");
        for (String b : bills(level, v)) out.add("§7 - " + b);
        return out;
    }

    private static String cap(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    // ------------------------------------------------------------------ the Living page

    /** What the streets have, want and are short of, for the Living page. */
    static CompoundTag report(ServerLevel level, Villages.Village v) {
        CompoundTag out = new CompoundTag();
        Map<String, Integer> want = wanted(level, v);
        ListTag kinds = new ListTag();
        for (String k : ORDER) {
            CompoundTag t = new CompoundTag();
            t.putString("kind", words(k).substring(2));
            t.putInt("have", count(v.id(), k));
            t.putInt("want", want.getOrDefault(k, 0));
            kinds.add(t);
        }
        out.put("kinds", kinds);
        out.putInt("seats", seats(v.id()));
        out.putString("short", SHORT.getOrDefault(v.id(), ""));
        out.putInt("scalePct", (int) Math.round(scale(v.id()) * 100));
        String g = Ledger.note(v.id(), GAZEBO);
        out.putString("gazebo", gazeboDone(v.id()) ? "The town's gazebo stands, its bench of three under its roof."
            : g != null && !g.isEmpty() ? "The gazebo is going up, a few blocks a turn."
            : Villages.headcount(v.id()) < GAZEBO_FOLK ? "A gazebo comes at " + GAZEBO_FOLK + " folk, once the town builds in stone." : "");
        ListTag lately = new ListTag();
        for (String s : LATELY.getOrDefault(v.id(), List.of())) lately.add(net.minecraft.nbt.StringTag.valueOf(s));
        out.put("lately", lately);
        return out;
    }

    // ------------------------------------------------------------------ the tests

    /** For the tests: one piece of work now (a piece made, set out, or a bin emptied), whatever the clock. */
    public static void workForTests(ServerLevel level, Villages.Village v) {
        LAST.remove(v.id());
        MISSED.keySet().removeIf(k -> k.startsWith(v.id() + "/"));
        prune(level, v.id());
        if (giveWay(level, v)) return;
        if (emptyBins(level, v)) return;
        furnish(level, v);
    }

    /** For the tests: a piece put on the town's books as a player's would be. */
    public static void addForTests(UUID village, String kind, BlockPos pos) {
        add(village, kind, pos);
    }

    /** For the tests: what the town is short of now, in words. */
    public static String shortForTests(UUID village) {
        return SHORT.getOrDefault(village, "");
    }

    /** For the tests: the next spot for a piece of this kind. */
    @Nullable
    public static BlockPos siteForTests(ServerLevel level, Villages.Village v, String kind) {
        Spot s = site(level, v, kind);
        return s == null ? null : s.pos();
    }

    /** The bench's part in a row, as the block works it out (for a bench set down by the town). */
    static final class ParkBenchBlockPart {
        static ParkBenchBlock.Part of(ServerLevel level, BlockPos pos, Direction f) {
            boolean left = same(level.getBlockState(pos.relative(f.getCounterClockWise())), f);
            boolean right = same(level.getBlockState(pos.relative(f.getClockWise())), f);
            return left && right ? ParkBenchBlock.Part.MIDDLE : left ? ParkBenchBlock.Part.RIGHT : right ? ParkBenchBlock.Part.LEFT : ParkBenchBlock.Part.SINGLE;
        }

        private static boolean same(BlockState st, Direction f) {
            return st.getBlock() instanceof ParkBenchBlock && st.getValue(FurnitureBlock.FACING) == f;
        }
    }
}
