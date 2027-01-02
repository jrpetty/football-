package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.entity.goal.Blueprints;
import com.jrpetty.mcassistant.entity.goal.BuildGoal;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [city9] Each family's house its own: the same drawing and the town's own woods, but not every roof and every frame
 * alike.
 *
 * <p>A town's houses all go up to one drawing out of one stock of wood, so a street of them was a row of the same
 * house. Once a house stands, the town's hands dress it once, by where it stands (and the same way again once it has
 * its second storey and its new roof), so that two neighbours are seldom the same:
 * <ul>
 * <li><b>its roof</b> kept as built (about one in three), laid again in another of the town's roofing woods (its
 *     look's list: Palettes) that the stores have to spare, or in stone, the slate look: cobblestone, and stone bricks
 *     from the Iron Age;</li>
 * <li><b>its frame</b> (the posts and beams) kept, stripped to the bare wood, or in a dark timber against the walls.</li>
 * </ul>
 * Paid for out of the stores in planks and logs of the wood (a stair is a plank and a half, a slab half), only while
 * they keep a builder's load of it besides; what comes off goes back into the stores. Nothing is done to a player's
 * house, a household's own house, the founders' first house, or a house going up a storey. Written in the town's books
 * once done, so a house is dressed once.
 */
public final class CityDress {

    private CityDress() {}

    private static final Map<UUID, Integer> CURSOR = new ConcurrentHashMap<>();
    /** The stores keep this many planks or logs of a wood besides. */
    static final int KEEP = 64;

    public static void resetForTests() {
        CURSOR.clear();
    }

    static long mix(BlockPos p, long salt) {
        long h = p.asLong() ^ salt;
        h ^= h >>> 33;
        h *= 0xff51afd7ed558ccdL;
        h ^= h >>> 33;
        h *= 0xc4ceb9fe1a85ec53L;
        h ^= h >>> 33;
        return h;
    }

    /** Why the last house looked at was not dressed (the board, the tests). */
    private static volatile String lastWhy = "";

    private static int no(String why) {
        lastWhy = why;
        return 0;
    }

    /** [dress437] Why each house still waits, as of the last look at it. */
    private static final java.util.Map<UUID, java.util.Map<Long, String>> WHY = new java.util.concurrent.ConcurrentHashMap<>();

    /** The board's line: how many of the town's houses are dressed, kept as built, or waiting (and why, the first). */
    public static String line(UUID id) {
        int dressed = 0, kept = 0, waiting = 0;
        java.util.Map<String, Integer> why = new java.util.TreeMap<>();
        for (String w : WHY.getOrDefault(id, java.util.Map.of()).values()) why.merge(w, 1, Integer::sum);
        for (Ledger.Building b : Ledger.buildings(id)) {
            if (!house(b.structure())) continue;
            String n = Ledger.note(id, noteKey(b));
            if (n == null || !n.startsWith(drawing(id, b) + ":")) waiting++;
            else if (n.endsWith(":kept")) kept++;
            else dressed++;
        }
        return dressed + " dressed, " + kept + " kept as built, " + waiting + " to see to" + (waiting > 0 && !why.isEmpty() ? " " + why : "");
    }

    /** Which roof this house has: 0 as built, 1 another of the town's roofing woods, 2 stone. */
    public static int roofChoice(BlockPos anchor) {
        return (int) Math.floorMod(mix(anchor, 0x51ED), 3L);
    }

    /** Which frame: 0 as built, 1 stripped, 2 a dark timber. */
    public static int frameChoice(BlockPos anchor) {
        return (int) Math.floorMod(mix(anchor, 0xF4A3E), 3L);
    }

    static boolean house(String s) {
        return s.equals("house") || s.equals("house2");
    }

    /** One house a visit dressed, if it is due and the stores can pay. True if one was. */
    public static boolean tick(ServerLevel level, Villages.Village v) {
        UUID id = v.id();
        if (Villages.ageOf(id).ordinal() < Villages.Age.STONE.ordinal()) return false;
        List<Ledger.Building> homes = new ArrayList<>();
        for (Ledger.Building b : Ledger.buildings(id)) if (house(b.structure())) homes.add(b);
        if (homes.isEmpty()) return false;
        int start = CURSOR.getOrDefault(id, 0);
        for (int k = 0; k < Math.min(6, homes.size()); k++) {
            Ledger.Building b = homes.get(Math.floorMod(start + k, homes.size()));
            lastWhy = "";
            int r = dress(level, v, b, false);
            java.util.Map<Long, String> waits = WHY.computeIfAbsent(id, x -> new java.util.concurrent.ConcurrentHashMap<>());
            if (r == 0 && !lastWhy.isEmpty() && !lastWhy.equals("dressed")) waits.put(b.anchor().asLong(), lastWhy);
            else waits.remove(b.anchor().asLong());
            if (r == 0) TownBudget.putBy(id, 0);                             // [dress443] nothing to be done there now: its money free again
            if (r < 0) { CURSOR.put(id, start + k); return false; }          // its hand on the way: this house next visit
            if (r > 0) { CURSOR.put(id, start + k + 1); return true; }
        }
        CURSOR.put(id, start + Math.min(6, homes.size()));
        return false;
    }

    static String noteKey(Ledger.Building b) {
        return "city9.dressed." + b.anchor().getX() + "," + b.anchor().getY() + "," + b.anchor().getZ();
    }

    /** The drawing the house stands to now. */
    static String drawing(UUID id, Ledger.Building b) {
        return b.structure().equals("house2") || Ledger.grown(id, b.anchor()) ? "house2" : "house";
    }

    /**
     * Dress one house: 1 done, 0 nothing to do (or the stores cannot pay yet), -1 waiting for a hand. {@code free}: the
     * tests and the pictures, out of nothing and with no hand.
     */
    public static int dress(ServerLevel level, Villages.Village v, Ledger.Building b, boolean free) {
        UUID id = v.id();
        String done = Ledger.note(id, noteKey(b));
        if (done != null && done.startsWith(drawing(id, b) + ":")) return no("dressed");     // dressed for the drawing it stands to now
        if (!Land.areaLoaded(level, b.anchor(), 7)) return no("not loaded");
        if (HousingMarket.isPrivate(id, b.anchor()) || Beliefs.untouchable(id, b) || Grow.raisingNow(id, b.anchor())) return no("private, the founders' or going up");
        if (PlayerBlocks.placed(level, b.anchor())) return no("a player's");
        String drawing = drawing(id, b);
        boolean iron = Villages.ageOf(id).ordinal() >= Villages.Age.IRON.ordinal();
        int roofChoice = roofChoice(b.anchor());
        // The roof's make: 1, a wood of the town's roofing list other than the house's own that the stores can spare;
        // 2, stone (cobblestone, stone bricks from the Iron Age), the slate look of the better streets.
        String roofWood = null;
        if (roofChoice == 1) {
            roofWood = altWood(level, v, b, free);
            if (roofWood == null && !free) return no("no roofing wood to spare");                          // none to spare yet: later
        } else if (roofChoice == 2) {
            roofWood = iron ? "stone_brick" : "cobblestone";
        }
        int frame = frameChoice(b.anchor());
        List<BuildGoal.Placement> roof = new ArrayList<>(), posts = new ArrayList<>();
        for (BuildGoal.Placement p : BuildGoal.plan(drawing, b.anchor(), b.facing(), 13)) {
            if (p.part() != BuildGoal.Part.BLOCK) continue;
            switch (p.style()) {
                case ROOF_STAIR, ROOF_STAIR_TOP, ROOF_SLAB, ROOF_SLAB_TOP -> roof.add(p);
                case POST, BEAM_ACROSS, BEAM_ALONG -> posts.add(p);
                default -> { }
            }
        }
        // What each cell becomes.
        List<BlockPos> at = new ArrayList<>();
        List<BlockState> put = new ArrayList<>();
        int stairs = 0, slabs = 0, logs = 0;
        String logWood = null;
        if (roofWood != null) {
            Block stair = block(roofWood + "_stairs"), slab = block(roofWood + "_slab");
            for (BuildGoal.Placement p : roof) {
                BlockState st = level.getBlockState(p.pos());
                if (st.getBlock() instanceof StairBlock && stair != null && st.getBlock() != stair) {
                    at.add(p.pos()); put.add(copy(st, stair.defaultBlockState())); stairs++;
                } else if (st.getBlock() instanceof SlabBlock && slab != null && st.getBlock() != slab && st.getFluidState().isEmpty()) {
                    at.add(p.pos()); put.add(copy(st, slab.defaultBlockState())); slabs++;
                }
            }
        }
        if (frame > 0) {
            String timber = null;                                            // [timber444] the other wood its frame is to have, once its own is known
            for (BuildGoal.Placement p : posts) {
                BlockState st = level.getBlockState(p.pos());
                if (!(st.getBlock() instanceof RotatedPillarBlock) || !st.is(net.minecraft.tags.BlockTags.LOGS)) continue;
                String wood = woodOf(st.getBlock());
                if (wood == null) continue;
                if (frame == 2 && timber == null) {
                    timber = otherTimber(level, id, wood.replace("stripped_", ""), posts.size(), free);
                    if (timber == null) frame = 1;                           // none to be had: its own wood, stripped
                }
                Block to = frame == 1 ? block("stripped_" + wood.replace("stripped_", "") + "_log") : block(timber + "_log");
                if (to == null || to == st.getBlock()) continue;
                logWood = frame == 1 ? wood.replace("stripped_", "") : timber;
                at.add(p.pos()); put.add(copy(st, to.defaultBlockState())); logs++;
            }
        }
        if (at.isEmpty()) {
            Ledger.note(id, noteKey(b), drawing + ":kept");
            return 0;
        }
        int planks = (stairs * 3 + 1) / 2 + (slabs + 1) / 2;
        Item payIn = roofWood == null ? null : roofWood.equals("stone_brick") ? Items.STONE_BRICKS
            : roofWood.equals("cobblestone") ? Items.COBBLESTONE : item(roofWood + "_planks");
        Item logItem = logWood == null ? null : item(logWood + "_log");
        if (!free) {
            if (planks > 0 && payIn != null && roofChoice == 1) TownWood.sawn(level, v, roofWood, planks + KEEP, true);   // [work97]
            // [dress437] A stone roof out of the town's plain stone, cut to brick as it goes on: a city with ninety thousand stone kept two
            // hundred bricks by it, a roof wants near that and more, and a third of its houses waited for ever, "short of planks or stone".
            if (payIn == Items.STONE_BRICKS && Market.stock(level, id, s -> s.is(Items.STONE_BRICKS)) < planks + KEEP
                && Market.stock(level, id, s -> s.is(Items.STONE)) >= planks + TownBudget.KEEP_STONE) payIn = Items.STONE;
            Item plankItem = payIn;
            if (planks > 0 && (plankItem == null || Market.stock(level, id, s -> s.is(plankItem)) < planks + KEEP)) return no("short of " + (plankItem == null ? "roofing" : plankItem.getDescription().getString().toLowerCase(java.util.Locale.ROOT)));
            if (logs > 0 && (logItem == null || Market.stock(level, id, s -> s.is(logItem)) < logs + KEEP)) {
                // Short of the timber: the frame stays as built and the roof goes ahead (the frame never holds it up).
                int roofCells = stairs + slabs;
                at = new ArrayList<>(at.subList(0, roofCells));
                put = new ArrayList<>(put.subList(0, roofCells));
                logs = 0;
                if (at.isEmpty()) return no("short of logs");
            }
            for (BlockPos p : at) if (!TownBlocks.mayBuild(level, v, p, b.anchor(), TownBlocks.Why.RENOVATE)) return no("the gate");   // its own cells
            // [dress443] The money for it first, out of the small works' purse as a lamp's is (a stone roof off a heap nobody will buy waits for none):
            // a hand was sent with none to be had, stood by the house, and went home again; and what it costs put by while it walks there.
            boolean heap = planks > 0 && TownBudget.stoneInAHeap(level, id, new ItemStack(plankItem));
            int nPlanks = planks;
            Item logOf = logItem;
            java.util.function.IntPredicate paid = k -> TownBudget.outOfWhatIsPutBy(() -> TownJobs.asSmall(() -> (heap || nPlanks == 0
                    || TownBudget.mayTake(level, id, new ItemStack(plankItem), nPlanks) >= nPlanks)
                && (k == 0 || TownBudget.mayTake(level, id, new ItemStack(logOf), k) >= k
                    && TownBudget.mayTakeBoth(level, id, heap || nPlanks == 0 ? ItemStack.EMPTY : new ItemStack(plankItem, nPlanks), new ItemStack(logOf, k)))));
            if (!paid.test(logs)) {
                // [timber444] The roof alone, if the money runs to that: its frame stays as built.
                if (logs == 0 || planks == 0 || !paid.test(0)) return no("the day's money");
                at = new ArrayList<>(at.subList(0, stairs + slabs));
                put = new ArrayList<>(put.subList(0, stairs + slabs));
                logs = 0;
            }
            int nLogs = logs;
            // The gardens' hand (it is at the houses already): a crew of its own went without a hand in a town of ninety.
            if (!TownJobs.atWork(level, v, "gardens", b.anchor(), "giving a house its own roof and timbers")) {
                TownBudget.putBy(id, (heap ? 0 : TownBudget.costs(level, id, new ItemStack(plankItem == null ? Items.STONE : plankItem), planks))
                    + (logs == 0 ? 0 : TownBudget.costs(level, id, new ItemStack(logItem), logs)));
                return -1;
            }
            TownBudget.putBy(id, 0);
            java.util.function.Supplier<Boolean> roofing = () -> Crafts.take(level, v, s -> s.is(plankItem), nPlanks);
            if (planks > 0 && !(heap ? TownBudget.earning(roofing) : TownJobs.asSmall(roofing))) return no("the stores");
            if (logs > 0 && !TownJobs.asSmall(() -> Crafts.take(level, v, s -> s.is(logOf), nLogs))) {
                if (planks > 0) Crafts.store(level, v, new ItemStack(plankItem, planks));
                return no("the stores");
            }
        }
        for (int i = 0; i < at.size(); i++) {
            BlockState was = level.getBlockState(at.get(i));
            level.setBlock(at.get(i), put.get(i), 2 | 16);
            TownBlocks.traced(v, at.get(i), TownBlocks.Why.RENOVATE);
            if (!free) {
                Item back = was.getBlock().asItem();
                if (back != Items.AIR) Crafts.store(level, v, new ItemStack(back));
            }
        }
        Ledger.note(id, noteKey(b), drawing + ":" + (roofWood == null ? "frame" : roofWood));
        return 1;
    }

    /** [timber444] The woods a frame is picked out in, the darkest first. */
    private static final String[] TIMBERS = { "dark_oak", "spruce", "mangrove", "oak", "acacia", "jungle", "birch", "cherry" };

    /**
     * [timber444] A wood for a frame that is not the house's own: the darkest the stores can spare, or null if they have none. (It was dark oak or
     * nothing, and a dozen houses of a town with four thousand logs and no dark oak within a day's walk were "short of logs" for ever.)
     */
    @Nullable
    private static String otherTimber(ServerLevel level, UUID id, String own, int logs, boolean free) {
        for (String w : TIMBERS) {
            Item log = item(w + "_log");
            if (w.equals(own) || log == null) continue;
            if (free) return w;
            if (Market.stock(level, id, s -> s.is(log)) < logs + KEEP) continue;
            if (Market.stock(level, id, s -> s.is(net.minecraft.tags.ItemTags.LOGS)) - logs
                < com.jrpetty.mcassistant.village.VillageMath.timberMark(Villages.headcount(id))) return null;     // the builders' timber first
            return w;
        }
        return null;
    }

    /** The first wood of the town's roofing list that is not this house's roof and that the stores can spare enough
     *  planks of (any, for the tests' free dressing); null if none. */
    @Nullable
    static String altWood(ServerLevel level, Villages.Village v, Ledger.Building b, boolean free) {
        String own = null;
        int stairs = 0, slabs = 0;
        for (BuildGoal.Placement p : BuildGoal.plan(drawing(v.id(), b), b.anchor(), b.facing(), 13)) {
            if (!BuildGoal.isRoof(p.style())) continue;
            BlockState st = level.getBlockState(p.pos());
            if (st.getBlock() instanceof StairBlock) stairs++; else if (st.getBlock() instanceof SlabBlock) slabs++;
            if (own != null || p.style() != Blueprints.Style.ROOF_STAIR) continue;
            String path = BuiltInRegistries.BLOCK.getKey(st.getBlock()).getPath();
            if (path.endsWith("_stairs")) own = path.substring(0, path.length() - 7);
        }
        // [dress443] What this roof will want, not a cottage's: thirteen houses of a city were to have birch, which the stores ran to ninety-six
        // planks of and their roofs wanted half as many again, and never had any other wood.
        int want = Math.max(96, (stairs * 3 + 1) / 2 + (slabs + 1) / 2) + KEEP;
        for (int k = 0; k < 6; k++) {
            String w = roofWood(v.id(), k);
            if (w == null || w.equals(own)) continue;
            if (free) return w;
            Item planks = item(w + "_planks");
            if (planks != null && Market.stock(level, v.id(), s -> s.is(planks)) >= want) return w;   // a two-storey roof's worth besides
            // [work97] Or sawn for it out of logs of that wood: nobody saws planks to lay them by, and a town with four thousand
            // logs had "no roofing wood to spare" for twenty-nine of its houses.
            if (TownWood.sawn(level, v, w, want, false)) return w;
        }
        return null;
    }

    /** The town's roofing wood for a choice: null to keep what the house was built in. */
    @Nullable
    static String roofWood(UUID id, int choice) {
        List<String> woods = new ArrayList<>();
        for (Item it : Palettes.ranked(id, Blueprints.Style.ROOF_STAIR)) {
            String path = BuiltInRegistries.ITEM.getKey(it).getPath();
            if (path.endsWith("_stairs") && block(path.replace("_stairs", "_planks")) != null) {
                String w = path.substring(0, path.length() - "_stairs".length());
                if (block(w + "_slab") != null && !woods.contains(w)) woods.add(w);
            }
        }
        return choice < woods.size() ? woods.get(choice) : null;
    }

    @Nullable
    static String woodOf(Block log) {
        String path = BuiltInRegistries.BLOCK.getKey(log).getPath();
        return path.endsWith("_log") ? path.substring(0, path.length() - 4) : null;
    }

    @Nullable
    static Block block(String path) {
        ResourceLocation rl = ResourceLocation.withDefaultNamespace(path);
        return BuiltInRegistries.BLOCK.containsKey(rl) ? BuiltInRegistries.BLOCK.get(rl) : null;
    }

    @Nullable
    static Item item(String path) {
        ResourceLocation rl = ResourceLocation.withDefaultNamespace(path);
        return BuiltInRegistries.ITEM.containsKey(rl) ? BuiltInRegistries.ITEM.get(rl) : null;
    }

    /** The new block in the old one's shape: its facing, its half, its axis, its corner. */
    @SuppressWarnings({ "unchecked", "rawtypes" })
    static BlockState copy(BlockState from, BlockState to) {
        for (Property p : from.getProperties()) {
            if (to.hasProperty(p)) to = to.setValue(p, from.getValue(p));
        }
        return to;
    }
}
