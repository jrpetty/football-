package com.jrpetty.mcassistant.entity.goal;

import com.jrpetty.mcassistant.entity.AssistantEntity;
import com.jrpetty.mcassistant.entity.Job;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import javax.annotation.Nullable;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Smelting: load a REAL furnace with input + fuel from the backpack, tend it
 * while vanilla does the cooking (real smelt times, real fuel burn), pull the
 * output, top it up until the order is done. This is the tech-progression
 * unlock: raw iron -> ingots -> iron tools and armor.
 *
 * Everything is legit: input and fuel come from the pack, output comes from
 * the furnace's own recipe logic. If it can't smelt (wrong item), the goal
 * notices the furnace never lights, reclaims its items, and says so.
 */
public class SmeltGoal extends Goal {

    /** What we know how to smelt: canonical word -> input matcher. */
    private static final Map<String, Predicate<ItemStack>> SMELTABLES = new LinkedHashMap<>();

    static {
        SMELTABLES.put("iron", s -> s.is(Items.RAW_IRON) || s.is(Items.IRON_ORE) || s.is(Items.DEEPSLATE_IRON_ORE));
        SMELTABLES.put("gold", s -> s.is(Items.RAW_GOLD) || s.is(Items.GOLD_ORE)
            || s.is(Items.DEEPSLATE_GOLD_ORE) || s.is(Items.NETHER_GOLD_ORE));
        SMELTABLES.put("copper", s -> s.is(Items.RAW_COPPER) || s.is(Items.COPPER_ORE) || s.is(Items.DEEPSLATE_COPPER_ORE));
        SMELTABLES.put("logs", s -> s.is(ItemTags.LOGS)); // -> charcoal
        SMELTABLES.put("stone", s -> s.is(Items.COBBLESTONE) || s.is(Items.COBBLED_DEEPSLATE));
        SMELTABLES.put("sand", s -> s.is(Items.SAND) || s.is(Items.RED_SAND)); // -> glass
        // The mason's firings (Masonry): cobblestone alone to stone (never the deep stone, which the
        // slaters want as it is), stone again to smooth stone, and clay to bricks.
        SMELTABLES.put("cobble", s -> s.is(Items.COBBLESTONE));
        SMELTABLES.put("smooth", s -> s.is(Items.STONE));
        SMELTABLES.put("clay", s -> s.is(Items.CLAY_BALL));
        // One word for the whole larder: what the station brain queues when
        // the ore runs dry and the rancher's drops are waiting.
        SMELTABLES.put("food", com.jrpetty.mcassistant.entity.AssistantEntity.RAW_FOOD);
        SMELTABLES.put("beef", s -> s.is(Items.BEEF));
        SMELTABLES.put("porkchop", s -> s.is(Items.PORKCHOP));
        SMELTABLES.put("chicken", s -> s.is(Items.CHICKEN));
        SMELTABLES.put("mutton", s -> s.is(Items.MUTTON));
        SMELTABLES.put("rabbit", s -> s.is(Items.RABBIT));
        SMELTABLES.put("fish", s -> s.is(Items.COD) || s.is(Items.SALMON));
        SMELTABLES.put("potato", s -> s.is(Items.POTATO));
    }

    public static String smeltableList() {
        return "iron, gold, copper, logs (charcoal), stone, smooth stone, clay (bricks), sand (glass), and raw food (beef, porkchop, chicken, mutton, rabbit, fish, potato)";
    }

    /** Map a spoken clause to a canonical smeltable ("cook the steak" -> "beef"). */
    @Nullable
    public static String canonical(String clause) {
        if (clause.contains("iron")) return "iron";
        if (clause.contains("gold")) return "gold";
        if (clause.contains("copper")) return "copper";
        if (clause.contains("charcoal") || clause.contains("log") || clause.contains("wood")) return "logs";
        if (clause.contains("smooth")) return "smooth";
        if (clause.contains("clay")) return "clay";
        if (clause.contains("stone") || clause.contains("cobble")) return "stone";
        if (clause.contains("brick")) return "clay";
        if (clause.contains("sand") || clause.contains("glass")) return "sand";
        if (clause.contains("beef") || clause.contains("steak")) return "beef";
        if (clause.contains("pork")) return "porkchop";
        if (clause.contains("chicken")) return "chicken";
        if (clause.contains("mutton")) return "mutton";
        if (clause.contains("rabbit")) return "rabbit";
        if (clause.contains("fish") || clause.contains("cod") || clause.contains("salmon")) return "fish";
        if (clause.contains("potato")) return "potato";
        return null;
    }

    // Fuels we'll burn, best first — never tools, never the good stuff. Ordered
    // by how long one item actually burns, because that is what keeps a bank of
    // furnaces lit while nobody is watching: a coal block is 16000 ticks, a
    // stick is 100. Feeding sticks first means walking the row again in eight
    // seconds; feeding coal blocks first means it runs for thirteen minutes.
    // [diver] The diver's kelp blocks before anything: a town's coal is for its torches, its forge and its watch
    // (FuelBook), and a coal block is nine coals.
    private static final java.util.List<Predicate<ItemStack>> FUEL_PRIORITY = java.util.List.of(
        s -> s.is(Items.DRIED_KELP_BLOCK),      //  4000
        s -> s.is(Items.COAL_BLOCK),            // 16000 ticks
        s -> s.is(Items.BLAZE_ROD),             //  2400
        s -> s.is(Items.COAL) || s.is(Items.CHARCOAL),   // 1600
        s -> s.is(ItemTags.LOGS),               //   300
        s -> s.is(ItemTags.PLANKS),             //   300
        s -> s.is(Items.STICK));                //   100

    /**
     * What a village short of coal for its age burns: anything but coal. The Stone Age asks for
     * coal in the stores, and the smelters were burning it — coal last, but coal all the same
     * whenever the pack held no wood, and what the couriers carried out with the ore was eight
     * coal a trip: a mountain town held between none and a hundred and twenty-seven coal through
     * forty-two days of the Stone Age, and was short of the forty-eight it wanted on thirty-two of
     * them. Charcoal is coal to the stores, so it is not burnt either; a smelter with no wood lets
     * the furnace go cold until the stores have the coal.
     */
    private static final java.util.List<Predicate<ItemStack>> NO_COAL = java.util.List.of(
        s -> s.is(Items.DRIED_KELP_BLOCK), s -> s.is(Items.BLAZE_ROD), s -> s.is(ItemTags.LOGS), s -> s.is(ItemTags.PLANKS),
        s -> s.is(Items.STICK));

    /** [economy] What a village under the floor of coal it keeps (Fuel) burns: wood first, and coal only with no wood. */
    private static final java.util.List<Predicate<ItemStack>> WOOD_FIRST = java.util.List.of(
        s -> s.is(Items.DRIED_KELP_BLOCK), s -> s.is(Items.BLAZE_ROD), s -> s.is(ItemTags.LOGS), s -> s.is(ItemTags.PLANKS),
        s -> s.is(Items.STICK), s -> s.is(Items.COAL), s -> s.is(Items.CHARCOAL), s -> s.is(Items.COAL_BLOCK));

    /** The fuels this smelter burns just now, best first. */
    private java.util.List<Predicate<ItemStack>> fuels() {
        return fuelsFor(assistant);
    }

    private static java.util.List<Predicate<ItemStack>> fuelsFor(AssistantEntity a) {
        if (a.savingCoal()) return NO_COAL;
        // [diver] The stores have dried kelp blocks: they are burnt, and no coal at all (FuelBook).
        if (a.kelpForFuel()) return NO_COAL;
        return a.coalLow() ? WOOD_FIRST : FUEL_PRIORITY;
    }

    /** [diver] Would this smelter put this on its fire just now, as its village stands (its coal, the diver's kelp)? */
    public static boolean burnsNow(AssistantEntity a, ItemStack s) {
        for (Predicate<ItemStack> f : fuelsFor(a)) if (f.test(s)) return true;
        return false;
    }

    /** Would a smelter put this on the fire — with the village putting coal by for its age, or not?
     *  (Tests, and anybody asking the same question.) */
    public static boolean burns(ItemStack s, boolean savingCoal) {
        for (Predicate<ItemStack> f : savingCoal ? NO_COAL : FUEL_PRIORITY) if (f.test(s)) return true;
        return false;
    }

    // Foods cook in a furnace or smoker; ores in a furnace or blast furnace;
    // stone/sand/logs only in a plain furnace.
    private static final Set<String> FOODS = Set.of(
        "food", "beef", "porkchop", "chicken", "mutton", "rabbit", "fish", "potato");

    private static boolean isOreWord(String c) {
        return c.equals("iron") || c.equals("gold") || c.equals("copper");
    }

    /** What a piece of coal smelts. */
    private static final int A_COAL = 8;
    /** [bank419] The most fuel put on a fire at once. */
    private static final int FUEL_MOST = 8;

    private final AssistantEntity assistant;
    @Nullable private Job job;
    @Nullable private Predicate<ItemStack> input;
    @Nullable private BlockPos furnacePos;
    // Every furnace it can reach, and which one it is currently at. A smelter
    // with ten furnaces and 200 ore should run all ten with 20 apiece, not fill
    // one and leave nine cold.
    private final java.util.List<BlockPos> furnaces = new java.util.ArrayList<>();
    private int furnaceIndex;
    private int sharePerFurnace = 64;
    private int remainingToLoad;
    private int collected;
    private int stuckTicks;
    private int lastProgressTick;
    private int myGen;
    /** Where the last tick stopped (tests). */
    private String last = "";

    public SmeltGoal(AssistantEntity assistant) {
        this.assistant = assistant;
        this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        Job j = assistant.peekJob();
        return j != null && j.type() == Job.Type.SMELT && assistant.getTarget() == null;
    }

    @Override
    public boolean canContinueToUse() {
        return job != null && assistant.getTarget() == null && assistant.taskGen() == myGen;
    }

    /**
     * Every tick, not every other: a goal the game ticks only on alternate ticks, and only on the odd
     * ones or the even ones as its folk's number falls, never sees a {@code tickCount % 10 == 0}
     * when it is odd — half the village's smelters stood at their furnaces all day and lit none.
     */
    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void start() {
        this.job = assistant.peekJob();
        this.myGen = assistant.taskGen();
        this.collected = 0;
        this.stuckTicks = 0;
        this.lastProgressTick = assistant.tickCount;
        this.furnacePos = null;
        this.input = job != null && job.arg() != null ? SMELTABLES.get(job.arg()) : null;
        if (input == null) {
            finish("I can smelt: " + smeltableList() + ".");
            return;
        }
        int have = assistant.countMatching(input);
        if (have == 0) {
            finish("I don't have any " + job.arg() + " to smelt — \"gather iron\" or \"grab " + job.arg() + " from the chest\" first.");
            return;
        }
        int taken = findFurnaces(job.arg());
        if (furnaces.isEmpty() && taken == 0 && placeCarriedFurnace()) {
            findFurnaces(job.arg()); // set one down and use it
        }
        if (furnaces.isEmpty() && taken > 0) {                           // [fire86] somebody at every one of them
            finish("Every furnace here has somebody at it.");
            return;
        }
        // The smelter's ladder: two furnaces to start, three at 3, four at 10, the whole bank at 20. [bank419] (It was one till ten,
        // which a town's smelter is weeks in coming to: six furnaces, two of them lit, and three hundred raw potatoes in the stores.)
        int bank = assistant.veteranLevel() >= 20 ? Integer.MAX_VALUE
            : assistant.veteranLevel() >= 10 ? 4 : assistant.veteranLevel() >= 3 ? 3 : 2;
        // No more of them than the load fills with a coal's worth each: a coal lit under two potatoes is three parts wasted.
        bank = Math.min(bank, Math.max(1, Math.min(job.amount(), have) / A_COAL));
        if (assistant.isSettler() && com.jrpetty.mcassistant.entity.Smelteries.pressed(assistant.level(), furnaces)) bank = 1;   // [fire86] others waiting: one each
        while (furnaces.size() > bank) furnaces.remove(furnaces.size() - 1);
        for (BlockPos p : furnaces) com.jrpetty.mcassistant.entity.Smelteries.hold(assistant, p);
        this.furnaceIndex = 0;
        this.furnacePos = furnaces.isEmpty() ? null : furnaces.get(0);
        // Divide the load across the whole bank. Ten furnaces and 200 ore is 20
        // apiece — every one of them lit and cooking at once, instead of one
        // furnace holding a stack while nine sit cold.
        this.sharePerFurnace = furnaces.isEmpty() ? 64
            : Math.max(1, Math.min(64, Math.min(job.amount(), have) / furnaces.size()));
        if (furnacePos == null) {
            finish("No usable furnace within 16 blocks — \"craft a furnace\" and place it, or \"build a furnace building\".");
            return;
        }
        // We can smelt if we carry fuel OR the furnace already has fuel / is
        // burning — so a furnace you've already lit works even with an empty pack.
        if (countFuel() == 0 && !furnaceHasFuel(furnacePos)) {
            assistant.topUpKit();   // coal in the smeltery chest is coal it has
        }
        if (countFuel() == 0 && !furnaceHasFuel(furnacePos)) {
            finish("I have no fuel and the furnace isn't lit — give me coal/planks/sticks/logs, or fuel the furnace yourself.");
            return;
        }
        this.remainingToLoad = Math.min(job.amount(), have);
        assistant.say("Smelting " + remainingToLoad + " " + job.arg() + ".");
    }

    @Override
    public void stop() {
        // Interrupted (combat/retreat/stop): the furnace keeps burning what's
        // loaded; the job stays at the head of the queue and resumes.
        this.job = null;
        assistant.getNavigation().stop();
    }

    private void finish(String message) {
        for (BlockPos p : furnaces) com.jrpetty.mcassistant.entity.Smelteries.letGo(assistant, p);   // [fire86]
        assistant.say(message);
        assistant.noteJobOutcome(collected > 0);
        assistant.pollJob();
        this.job = null;
        this.furnacePos = null;
        assistant.getNavigation().stop();
    }

    /** The fuel it carries that it will actually burn (fuels): counted as all of it, a smelter
     *  holding only coal it may not burn would stand at a cold furnace "with fuel" for ever. */
    private int countFuel() {
        int n = 0;
        for (Predicate<ItemStack> f : fuels()) n += assistant.countMatching(f);
        return n;
    }

    /** Tests: where it is, what each furnace holds, and where its last tick stopped. */
    public String stateForTests() {
        StringBuilder sb = new StringBuilder("at " + furnacePos + " #" + furnaceIndex + "/" + furnaces.size() + " load " + remainingToLoad
            + " share " + sharePerFurnace + " stuck " + stuckTicks + " last " + last + " furnaces");
        for (BlockPos p : furnaces) {
            if (assistant.level().getBlockEntity(p) instanceof AbstractFurnaceBlockEntity f) {
                sb.append(" [").append(f.getItem(0)).append('|').append(f.getItem(1)).append('|').append(f.getItem(2)).append(isLit(p) ? " lit" : "").append(']');
            }
        }
        return sb.toString();
    }

    @Override
    public void tick() {
        if (job == null || input == null || furnacePos == null) { last = "nothing to do"; return; }
        if (assistant.tickCount % 20 == 0) for (BlockPos p : furnaces) com.jrpetty.mcassistant.entity.Smelteries.hold(assistant, p);   // [fire86]
        if (assistant.tickCount % 20 == 0 && assistant.isSettler() && assistant.stationTask() == AssistantEntity.StationTask.SMELT)
            com.jrpetty.mcassistant.entity.Smelteries.worked(assistant.ownerId(), assistant.level().getGameTime() / 24000L, 1);   // [open98]

        if (!isFurnaceBlock(assistant.level().getBlockState(furnacePos))) {
            finish("The furnace is gone.");
            return;
        }

        double distSq = assistant.getEyePosition().distanceToSqr(
            furnacePos.getX() + 0.5, furnacePos.getY() + 0.5, furnacePos.getZ() + 0.5);
        assistant.getLookControl().setLookAt(
            furnacePos.getX() + 0.5, furnacePos.getY() + 0.5, furnacePos.getZ() + 0.5);
        if (distSq > assistant.reach() * assistant.reach()) {
            if (assistant.getNavigation().isDone() || assistant.ledAstray(furnacePos)) {
                assistant.walkToWork(furnacePos);
            }
            if (!assistant.gaining(furnacePos, distSq) && ++stuckTicks > 280) {        // fourteen seconds without getting any nearer
                if (assistant.isSettler() && assistant.putBeside(furnacePos)) { stuckTicks = 0; return; }   // [work97] as at a chest
                finish("I couldn't reach the furnace.");
                return;
            }
            last = "walking, " + Math.round(Math.sqrt(distSq) * 10) / 10.0 + " away";
            return;
        }
        stuckTicks = 0;

        if (assistant.tickCount % 10 != 0) return; // tend twice a second
        last = "tending";
        if (!(assistant.level().getBlockEntity(furnacePos) instanceof AbstractFurnaceBlockEntity furnace)) {
            finish("The furnace is gone.");
            return;
        }

        // 1) Pull finished output.
        ItemStack out = furnace.getItem(2);
        if (!out.isEmpty()) {
            int before = out.getCount();
            ItemStack leftover = assistant.insertItem(out.copy());
            int taken = before - leftover.getCount();
            if (taken > 0) {
                out.shrink(taken);
                if (out.isEmpty()) furnace.setItem(2, ItemStack.EMPTY);
                furnace.setChanged();
                collected += taken;
                assistant.popSound();
                assistant.note(AssistantEntity.Deed.ITEMS_SMELTED, taken);
                lastProgressTick = assistant.tickCount;
                assistant.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
            }
        }

        // 2) Top up the input slot from the pack.
        if (remainingToLoad > 0) {
            ItemStack slot0 = furnace.getItem(0);
            var inv = assistant.getInventoryItems();
            for (int i = 0; i < inv.size() && remainingToLoad > 0; i++) {
                ItemStack s = inv.get(i);
                if (s.isEmpty() || !input.test(s)) continue;
                if (!slot0.isEmpty() && !ItemStack.isSameItemSameComponents(slot0, s)) continue;
                int room = slot0.isEmpty() ? s.getMaxStackSize() : slot0.getMaxStackSize() - slot0.getCount();
                int already = slot0.isEmpty() ? 0 : slot0.getCount();
                int shareRoom = Math.max(0, sharePerFurnace - already);
                int mv = Math.min(Math.min(room, s.getCount()),
                    Math.min(remainingToLoad, shareRoom));
                if (mv <= 0) continue;
                if (slot0.isEmpty()) {
                    furnace.setItem(0, s.copyWithCount(mv));
                    slot0 = furnace.getItem(0);
                } else {
                    slot0.grow(mv);
                }
                s.shrink(mv);
                if (s.isEmpty()) inv.set(i, ItemStack.EMPTY);
                remainingToLoad -= mv;
                furnace.setChanged();
                lastProgressTick = assistant.tickCount;
            }
        }

        // 3) Keep it fueled — but only when the furnace has actually gone dark
        //    (not currently burning) and there's still input to smelt. A lit
        //    furnace is already cooking on the fuel it consumed, so leave it be
        //    and don't waste ours (and never bail while it's still burning).
        if (!isLit(furnacePos) && furnace.getItem(1).isEmpty() && !furnace.getItem(0).isEmpty()) {
            for (Predicate<ItemStack> fuelType : fuels()) {
                var inv = assistant.getInventoryItems();
                boolean loaded = false;
                for (int i = 0; i < inv.size(); i++) {
                    ItemStack s = inv.get(i);
                    // FUEL_PRIORITY only lists guaranteed burnables (coal,
                    // charcoal, planks, sticks, logs), so no extra fuel check.
                    if (s.isEmpty() || !fuelType.test(s)) continue;
                    // [bank419] As much as what is in it needs, not four whatever it is: three coal in four lay in the furnace afterwards.
                    double each = Math.max(0.25, s.getBurnTime(null) / 200.0);
                    int mv = Math.min(s.getCount(), Math.max(1, Math.min(FUEL_MOST, (int) Math.ceil(furnace.getItem(0).getCount() / each))));
                    furnace.setItem(1, s.copyWithCount(mv));
                    com.jrpetty.mcassistant.entity.FuelBook.burnt(assistant, s.copyWithCount(mv));   // [diver] the town's fuel books
                    // A smelter's Fire Tender (FolkSkills): the fire well kept, a piece of the load goes further.
                    int saved = assistant instanceof com.jrpetty.mcassistant.entity.VillageFolkEntity folk
                        ? com.jrpetty.mcassistant.entity.FolkSkills.fuelSaved(folk, mv) : 0;
                    s.shrink(mv - saved);
                    if (s.isEmpty()) inv.set(i, ItemStack.EMPTY);
                    furnace.setChanged();
                    lastProgressTick = assistant.tickCount;
                    loaded = true;
                    break;
                }
                if (loaded) break;
            }
            if (furnace.getItem(1).isEmpty()) {
                // Keeping the bank lit is the whole job — go to the chest for
                // more fuel before letting a furnace go cold.
                if (countFuel() > 0 || assistant.topUpKit()) return;
                reclaim(furnace);
                if (leaveThisOne()) return;
                finish("Out of fuel and the furnace went cold — smelted " + collected + " so far.");
                return;
            }
        }

        // 4) Done? Nothing left anywhere in the bank to load, cook or collect. Asked before
        //    walking the row: a bank that still has coal in it after the last firing is
        //    "served" at every furnace, and a smelter that walks it first walks it for ever.
        if (remainingToLoad <= 0 && furnace.getItem(0).isEmpty() && furnace.getItem(2).isEmpty()
            && bankIsIdle()) {
            finish("Smelting done — collected " + collected + " " + (job != null ? resultName(job.arg()) : "items") + ".");
            return;
        }

        // 5) Watchdog: if nothing has moved in ~60s, this probably can't smelt.
        if (assistant.tickCount - lastProgressTick > 1200) {
            reclaim(furnace);
            finish("That furnace isn't making progress — took my materials back (got " + collected + ").");
            return;
        }

        // 6) This one is served — move down the row. A smelter that plants
        //    itself at one furnace leaves the rest to burn out unattended; the
        //    job is keeping the whole bank lit, which means walking it.
        if (furnaces.size() > 1) {
            // [last440] One that has cooked its last and gone out wants nothing more: a smelter stood a minute before it, waiting for it to burn,
            // then gave the job up with the next furnace's load still in it.
            boolean servedThisOne = furnace.getItem(2).isEmpty()          // nothing to collect
                && (furnace.getItem(0).isEmpty() ? remainingToLoad <= 0   // we have nothing more for it
                    : isLit(furnacePos) || !furnace.getItem(1).isEmpty()); // or it has work, and it is burning
            if (servedThisOne) {
                furnaceIndex = (furnaceIndex + 1) % furnaces.size();
                furnacePos = furnaces.get(furnaceIndex);
            }
        }
    }

    /** [bank419] No fuel for this furnace, and others of the bank with something in them yet: on with those. False: this was the last. */
    private boolean leaveThisOne() {
        if (furnaces.size() < 2 || bankIsIdle()) return false;
        com.jrpetty.mcassistant.entity.Smelteries.letGo(assistant, furnacePos);
        furnaces.remove(furnacePos);
        remainingToLoad = 0;                                              // (what came back out of it stays in the pack for another time)
        furnaceIndex %= furnaces.size();
        furnacePos = furnaces.get(furnaceIndex);
        lastProgressTick = assistant.tickCount;
        return true;
    }

    /** Pull our input (and any output) back out so nothing is lost. */
    private void reclaim(AbstractFurnaceBlockEntity furnace) {
        for (int slot : new int[] {0, 2}) {
            ItemStack s = furnace.getItem(slot);
            if (!s.isEmpty()) {
                ItemStack leftover = assistant.insertItem(s.copy());
                furnace.setItem(slot, leftover);
            }
        }
        furnace.setChanged();
    }

    private static String resultName(@Nullable String word) {
        if (word == null) return "items";
        return switch (word) {
            case "iron", "gold", "copper" -> word + " ingots";
            case "logs" -> "charcoal";
            case "stone", "cobble" -> "stone";
            case "smooth" -> "smooth stone";
            case "clay" -> "bricks";
            case "sand" -> "glass";
            default -> "cooked " + word;
        };
    }

    /** Nearest furnace-type block that can smelt the given item. */
    @Nullable
    /** Every furnace this smelter can use, nearest first. Read out of the
     *  chunks' block-entity maps rather than by probing 9,801 positions — a
     *  furnace is a block entity, so the world already knows where they are. */
    private int findFurnaces(String canonical) {
        furnaces.clear();
        java.util.List<BlockPos> taken = new java.util.ArrayList<>();
        BlockPos feet = assistant.feetPos();
        for (com.jrpetty.mcassistant.entity.ZoneChests.Found f
                : com.jrpetty.mcassistant.entity.ZoneChests.around(assistant.level(), feet, 16, 4)) {
            if (!f.stillThere()) continue;
            if (!furnaceAccepts(assistant.level().getBlockState(f.pos()), canonical)) continue;
            if (!assistant.inZone(f.pos())) continue;   // its own patch only
            if (assistant.isSettler() && (com.jrpetty.mcassistant.entity.Smelteries.anothers(assistant, f.pos()) || othersBatch(f.pos()) && isLit(f.pos()))) {
                taken.add(f.pos());                       // [fire86] somebody at it, or their load still cooking
                continue;
            }
            furnaces.add(f.pos());
        }
        if (furnaces.isEmpty() && !taken.isEmpty()) com.jrpetty.mcassistant.entity.Smelteries.turnedAway(assistant.level(), taken);
        furnaces.sort((a, b) -> Double.compare(a.distSqr(feet), b.distSqr(feet)));
        // The right machine first: ore into blast furnaces, food into smokers
        // — half the smelt time — with plain furnaces as the overflow bank.
        // Stable sort, so within each group the nearest still wins.
        furnaces.sort(java.util.Comparator.comparingInt(pos ->
            assistant.level().getBlockState(pos).is(Blocks.FURNACE) ? 1 : 0));
        if (assistant.isSettler()) furnaces.sort(java.util.Comparator.comparingInt(pos -> othersBatch(pos) ? 1 : 0));   // [fire86] an empty one first
        return taken.size();
    }

    /** [fire86] Is there something in this furnace waiting to be smelted that is not what this job is for? */
    private boolean othersBatch(BlockPos pos) {
        return input != null && assistant.level().getBlockEntity(pos) instanceof AbstractFurnaceBlockEntity f
            && !f.getItem(0).isEmpty() && !input.test(f.getItem(0));
    }

    /** Is there nothing left cooking or waiting anywhere in the bank? Finishing
     *  on the state of one furnace would abandon nine still full of ore. */
    private boolean bankIsIdle() {
        for (BlockPos pos : furnaces) {
            if (assistant.level().getBlockEntity(pos) instanceof AbstractFurnaceBlockEntity f) {
                if (!f.getItem(0).isEmpty() || !f.getItem(2).isEmpty()) return false;
            }
        }
        return true;
    }

    /** No furnace nearby but we're carrying one: set it down next to us so
     *  smelting works anywhere (surface or deep in a mine). Mirrors CraftGoal
     *  placing its own crafting table. */
    private boolean placeCarriedFurnace() {
        var inv = assistant.getInventoryItems();
        int idx = -1;
        for (int i = 0; i < inv.size(); i++) {
            if (inv.get(i).is(Items.FURNACE)) { idx = i; break; }
        }
        if (idx < 0) return false;
        BlockPos feet = assistant.feetPos();
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            BlockPos pos = feet.relative(dir);
            if (assistant.level().getBlockState(pos).canBeReplaced()
                && assistant.level().getBlockState(pos.below()).isSolid()) {
                // [film39] A settler's only on its own ground and where the town allows it: findFurnaces counts only the
                // furnaces in its zone, so one set down off it was never found again, and the next smelt set down another
                // beside it (furnaceNearby saw the last one): a heap of twelve on the top corner of a mine's stair.
                if (assistant.isSettler() && (!assistant.inZone(pos)
                        || !com.jrpetty.mcassistant.entity.TownBlocks.mayPlace(assistant.level(), pos, com.jrpetty.mcassistant.entity.TownBlocks.Why.FURNISH)
                        || assistant.level() instanceof net.minecraft.server.level.ServerLevel mine
                            && com.jrpetty.mcassistant.entity.MineWorks.aWay(mine, assistant.ownerId(), pos))) continue;     // [way91]
                assistant.level().setBlockAndUpdate(pos, Blocks.FURNACE.defaultBlockState());
                if (assistant.isSettler()) {
                    com.jrpetty.mcassistant.entity.ZoneChests.mark(assistant.level(), pos);
                }
                inv.get(idx).shrink(1);
                if (inv.get(idx).isEmpty()) inv.set(idx, ItemStack.EMPTY);
                assistant.say("Setting down a furnace here.");
                return true;
            }
        }
        return false;
    }

    /** A plain furnace smelts anything; a blast furnace only ores/metals; a
     *  smoker only food. */
    private static boolean furnaceAccepts(BlockState state, String canonical) {
        if (state.is(Blocks.FURNACE)) return true;
        if (state.is(Blocks.BLAST_FURNACE)) return isOreWord(canonical);
        if (state.is(Blocks.SMOKER)) return FOODS.contains(canonical);
        return false;
    }

    private static boolean isFurnaceBlock(BlockState state) {
        return state.is(Blocks.FURNACE) || state.is(Blocks.BLAST_FURNACE) || state.is(Blocks.SMOKER);
    }

    /** Is the furnace currently burning (fuel lit)? */
    private boolean isLit(BlockPos pos) {
        BlockState state = assistant.level().getBlockState(pos);
        return state.hasProperty(BlockStateProperties.LIT) && state.getValue(BlockStateProperties.LIT);
    }

    /** True if the furnace can burn right now — already lit, or with fuel in
     *  its fuel slot — so we don't need to supply our own. */
    private boolean furnaceHasFuel(BlockPos pos) {
        if (isLit(pos)) return true;
        return assistant.level().getBlockEntity(pos) instanceof AbstractFurnaceBlockEntity f
            && !f.getItem(1).isEmpty();
    }
}
