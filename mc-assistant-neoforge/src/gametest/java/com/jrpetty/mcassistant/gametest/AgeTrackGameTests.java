package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.entity.VillageBoards;
import com.jrpetty.mcassistant.entity.Villages;
import com.jrpetty.mcassistant.entity.ZoneChests;
import com.jrpetty.mcassistant.village.AgeTrack;
import com.jrpetty.mcassistant.village.AgeTrackTag;
import com.jrpetty.mcassistant.village.VillageMath;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * [ages7] What the next age waits on, as the journal, the town's books and the board show it (Villages.ageTrack): every
 * want of the age, met and unmet, with the same figures the age itself goes by, so the unmet are exactly the needs that
 * hold advance back and the age comes the moment the last is met. And the Wood Age's houses as a town outgrows its beds:
 * its first houses standing and a bed (a tent's will do) for a quarter of its folk, not room for everybody and three spare.
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class AgeTrackGameTests {

    private static final String EMPTY = "empty";

    /** A marked store chest at this spot, filled with these. */
    static void chestAt(ServerLevel level, BlockPos at, ItemStack... goods) {
        level.setBlock(at, Blocks.CHEST.defaultBlockState(), 3);
        ZoneChests.mark(level, at);
        Container box = (Container) level.getBlockEntity(at);
        for (int i = 0; i < goods.length; i++) box.setItem(i, goods[i]);
        box.setChanged();
        Villages.forgetStock();
    }

    private static ItemStack[] stacks(net.minecraft.world.item.Item item, int count) {
        List<ItemStack> out = new ArrayList<>();
        for (int left = count; left > 0; left -= 64) out.add(new ItemStack(item, Math.min(64, left)));
        return out.toArray(new ItemStack[0]);
    }

    /** The track's rows as "label:met", for the log and the checks. */
    private static String shown(AgeTrack.Track t) {
        StringBuilder sb = new StringBuilder();
        for (AgeTrack.Row r : t.rows()) sb.append(sb.length() == 0 ? "" : ", ").append(r.label()).append(r.met() ? " ✔ " : " ✘ ").append(r.amounts());
        return sb.toString();
    }

    /** Every unmet row is a need, with the same words and shortfall; every need is an unmet row; in the same order. */
    private static String matches(ServerLevel level, UUID id, AgeTrack.Track t) {
        List<Villages.Need> needs = new ArrayList<>(Villages.needs(level, id));
        List<String> rows = new ArrayList<>(), held = new ArrayList<>();
        for (AgeTrack.Row r : t.rows()) if (!r.met()) rows.add(r.what() + (r.kind() == AgeTrack.Kind.STOCK ? " " + r.shortBy() : ""));
        for (Villages.Need n : needs) held.add(n.what() + (n.task() == Villages.Task.BUILD ? "" : " " + n.amount()));
        return rows.equals(held) ? null : "the screens' unmet " + rows + " against the needs " + held;
    }

    /** The journal's text (as the J key's answer sends it), the books' tag and the board: each says the same as the track. */
    private static String everywhere(ServerLevel level, UUID id, AgeTrack.Track t) {
        String page = com.jrpetty.mcassistant.net.AssistantNetwork.journalText(level, Villages.get(id));
        AgeTrack.Track text = AgeTrack.fromText(page);
        if (!t.equals(text)) return "the journal's text reads back " + text;
        if (!AgeTrack.rest(page).startsWith("Village at ")) return "the journal's page under the panel: " + AgeTrack.rest(page);
        AgeTrack.Track tag = AgeTrackTag.fromTag(com.jrpetty.mcassistant.entity.Annals.snapshot(level, Villages.get(id)).getCompound("ages"));
        if (!t.equals(tag)) return "the books' tag reads back " + tag;
        List<String> board = VillageBoards.compose(level, id);
        String waiting = t.waitingLine(6);
        if (board.stream().noneMatch(l -> l.contains(waiting))) return "the board has no line " + waiting + ": " + board;
        if (t.metCount() > 0 && t.metCount() < t.rows().size() && board.stream().noneMatch(l -> l.contains(t.doneLine())))
            return "the board has no line " + t.doneLine();
        return null;
    }

    /**
     * A Wood Age town of thirty: its storehouse and shelter up, timber put by, no house, no well, no food; then all of it,
     * and the Stone Age; then the Stone Age's wants, some met (the stone) and some not (the coal, the wall, the smeltery,
     * the hall), shown and held back alike.
     */
    @GameTest(template = EMPTY, timeoutTicks = 100, batch = "at01_track_wood_and_stone")
    public static void at01_track_wood_and_stone(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        final int x = 152000, z = 40000;
        Kit.hold(level, x, z, 16);
        Kit.prepare(level, x, z, 16);
        BlockPos heart = Kit.surface(level, x, z);
        long now = level.getGameTime();
        UUID id = UUID.randomUUID();
        int folk = 30;
        Villages.restore(level, id, heart, Villages.Age.WOOD, List.of("storage", "shelter"), folk);
        Villages.bedsForTests(id, now, folk);                          // a bed each (tents and the camp)
        chestAt(level, heart.offset(2, 0, 0), stacks(Items.OAK_LOG, VillageMath.timberWanted(Math.min(folk, Villages.AGE_FOLK)) + 10));
        AgeTrack.Track wood = Villages.ageTrack(level, id);
        Kit.log("at01 wood: " + shown(wood) + " | " + wood.waitingLine(0));
        helper.assertTrue(wood.age().equals("the Wood Age") && wood.next().equals("the Stone Age"), "the Wood Age, next the Stone: " + wood);
        List<String> labels = new ArrayList<>();
        for (AgeTrack.Row r : wood.rows()) labels.add(r.label());
        helper.assertTrue(labels.equals(List.of("Food in the stores", "Somewhere to store things", "Timber", "A shelter", "Houses", "Beds", "A well")),
            "every want of the Wood Age, in its order: " + labels);
        boolean[] met = new boolean[wood.rows().size()];
        for (int i = 0; i < met.length; i++) met[i] = wood.rows().get(i).met();
        helper.assertTrue(!met[0] && met[1] && met[2] && met[3] && !met[4] && met[5] && !met[6],
            "food, the first house and the well unmet; the rest met (shown ticked): " + shown(wood));
        helper.assertTrue(wood.rows().get(0).need() == VillageMath.ageFood(folk) && wood.rows().get(0).have() == 0, "the food's figures: " + wood.rows().get(0));
        helper.assertTrue(wood.rows().get(4).have() == 0 && wood.rows().get(4).need() == 1, "no house of one: " + wood.rows().get(4));
        String bad = matches(level, id, wood);
        helper.assertTrue(bad == null, "wood: " + bad);
        bad = everywhere(level, id, wood);
        helper.assertTrue(bad == null, "wood: " + bad);
        helper.assertTrue(Villages.ageOf(id) == Villages.Age.WOOD, "still in the Wood Age with three wants unmet");

        // The well and the first house go up and the larder fills: nothing left, and the Stone Age at the next reckoning.
        Villages.noteProject(id, "well", now);
        Villages.noteProject(id, "house", now);
        chestAt(level, heart.offset(-2, 0, 0), stacks(Items.BREAD, VillageMath.ageFood(folk)));
        AgeTrack.Track ready = Villages.ageTrack(level, id);
        helper.assertTrue(ready.metCount() == ready.rows().size(), "every want met: " + shown(ready));
        helper.assertTrue(ready.waitingLine(0).startsWith("Everything the Stone Age asks for is in hand"), ready.waitingLine(0));
        List<Villages.Need> left = Villages.needs(level, id);
        helper.assertTrue(left.isEmpty() && Villages.ageOf(id) == Villages.Age.STONE, "into the Stone Age the moment the last is met: "
            + Villages.ageOf(id) + ", left " + left);

        // The Stone Age: the stone in hand, the rest not.
        chestAt(level, heart.offset(0, 0, 2), stacks(Items.COBBLESTONE, VillageMath.stoneWanted(Math.min(folk, Villages.AGE_FOLK))));
        AgeTrack.Track stone = Villages.ageTrack(level, id);
        Kit.log("at01 stone: " + shown(stone) + " | " + stone.waitingLine(0));
        labels.clear();
        for (AgeTrack.Row r : stone.rows()) labels.add(r.label());
        helper.assertTrue(labels.equals(List.of("Stone", "Coal", "A wall round the square", "Beds", "A smeltery", "A meeting hall", "Food in the stores")),
            "every want of the Stone Age, in its order: " + labels);
        helper.assertTrue(stone.next().equals("the Iron Age") && stone.rows().get(0).met() && !stone.rows().get(1).met() && !stone.rows().get(2).met()
                && stone.rows().get(3).met() && !stone.rows().get(4).met() && !stone.rows().get(5).met() && stone.rows().get(6).met(),
            "the stone, the beds and the food met; the coal, the wall, the smeltery and the hall not: " + shown(stone));
        bad = matches(level, id, stone);
        helper.assertTrue(bad == null, "stone: " + bad);
        bad = everywhere(level, id, stone);
        helper.assertTrue(bad == null, "stone: " + bad);
        helper.succeed();
    }

    /**
     * The Wood Age's houses as the town outgrows them. A town of a hundred and ten drawn by the work, two houses standing and
     * beds for twenty-eight: the old rules (room for everybody, then for nine in ten) held it in the Wood Age; [beds78] a
     * quarter of its folk in a bed is enough. Nine beds for forty, or a town of thirty with no house, is not.
     */
    @GameTest(template = EMPTY, timeoutTicks = 100, batch = "at02_wood_houses_as_it_grows")
    public static void at02_wood_houses_as_it_grows(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        final int x = 152800, z = 40000;
        Kit.hold(level, x, z, 8);
        Kit.prepare(level, x, z, 8);
        BlockPos heart = Kit.surface(level, x, z);
        long now = level.getGameTime();
        List<String> built = List.of("storage", "shelter", "house", "house", "well");
        String[] report = new String[3];
        int[][] cases = { { 110, 28, 1 }, { 40, 9, 0 }, { 30, 30, 0 } };   // folk, beds, met?
        for (int i = 0; i < cases.length; i++) {
            UUID id = UUID.randomUUID();
            List<String> b = i == 2 ? List.of("storage", "shelter", "well") : built;
            Villages.restore(level, id, heart.offset(i * 300, 0, 0), Villages.Age.WOOD, b, cases[i][0]);
            Villages.bedsForTests(id, now, cases[i][1]);
            AgeTrack.Track t = Villages.ageTrack(level, id);
            boolean houses = false;
            for (AgeTrack.Row r : t.rows()) if (r.label().equals("Houses") || r.label().equals("Beds")) houses = r.met() && (houses || r.label().equals("Houses"));
            List<String> shortOf = new ArrayList<>();
            for (Villages.Need n : Villages.needs(level, id)) shortOf.add(n.what());
            report[i] = cases[i][0] + " folk, " + cases[i][1] + " beds, " + b + ": " + shown(t) + "; short of " + shortOf;
            Kit.log("at02 " + report[i]);
            boolean want = cases[i][2] == 1;
            helper.assertTrue(houses == want, (want ? "met: " : "not met: ") + report[i]);
            helper.assertTrue(shortOf.contains("houses") || shortOf.contains("more houses") ? !want : want, "the needs agree: " + report[i]);
        }
        helper.succeed();
    }

    /**
     * The Wood Age's own buildings, one at a time, before the next house while a quarter of its folk have a bed, even with a house asked for
     * by the party that came (Newcomers asks for one): a real-ground town of forty-four with one crew, a house always at the
     * head of its list, had not begun its well by its ninth day. With a crowd on the ground the house still comes first.
     */
    @GameTest(template = EMPTY, timeoutTicks = 100, batch = "at03_wood_well_before_the_house")
    public static void at03_wood_well_before_the_house(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        final int x = 153600, z = 40000;
        Kit.hold(level, x, z, 8);
        Kit.prepare(level, x, z, 8);
        BlockPos heart = Kit.surface(level, x, z);
        long now = level.getGameTime();
        UUID id = UUID.randomUUID();
        Villages.restore(level, id, heart, Villages.Age.WOOD, List.of("storage", "shelter", "house"), 40);
        Villages.bedsForTests(id, now, 40);                              // a bed each, most in tents
        Villages.request(id, "house");                                   // asked for by the party that came
        List<String> list = Villages.projectsWanted(id);
        Kit.log("at03 forty, a bed each, a house asked for: " + list);
        helper.assertTrue(list.indexOf("well") >= 0 && list.indexOf("house") == list.indexOf("well") + 1,
            "the well, then the house: " + list);
        // One of the age's buildings at a time: with the shelter still to build, the shelter, then the house, then the well.
        UUID young = UUID.randomUUID();
        Villages.restore(level, young, heart.offset(-300, 0, 0), Villages.Age.WOOD, List.of("storage", "house"), 40);
        Villages.bedsForTests(young, now, 40);
        Villages.request(young, "house");
        List<String> first = Villages.projectsWanted(young);
        Kit.log("at03 forty, no shelter yet: " + first);
        helper.assertTrue(first.indexOf("shelter") < first.indexOf("house") && first.indexOf("house") < first.indexOf("well"),
            "the shelter, the house, then the well: " + first);
        UUID crowd = UUID.randomUUID();
        Villages.restore(level, crowd, heart.offset(300, 0, 0), Villages.Age.WOOD, List.of("storage", "shelter", "house"), 40);
        Villages.bedsForTests(crowd, now, 9);                            // thirty-one on the ground: short of the quarter the age asks for
        Villages.request(crowd, "house");
        List<String> crowded = Villages.projectsWanted(crowd);
        Kit.log("at03 forty, nine beds: " + crowded);
        // The storehouse's units still head the list (Villages.storehouseFirst: nothing goes before them), then the house.
        int shed = Math.max(crowded.indexOf("storage"), crowded.indexOf("storehouse"));
        helper.assertTrue(crowded.indexOf("house") == shed + 1 && crowded.indexOf("house") < crowded.indexOf("well"),
            "a house next with nine beds for forty, only the storehouse before it: " + crowded);
        helper.succeed();
    }

    /** Past the last age: the Nether Age with its gateway lit shows the next great work and what it asks the stores for. */
    @GameTest(template = EMPTY, timeoutTicks = 100, batch = "at04_nether_great_work")
    public static void at04_nether_great_work(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        final int x = 154400, z = 40000;
        Kit.hold(level, x, z, 8);
        Kit.prepare(level, x, z, 8);
        BlockPos heart = Kit.surface(level, x, z);
        UUID id = UUID.randomUUID();
        Villages.restore(level, id, heart, Villages.Age.NETHER, List.of("storage", "shelter", "house", "well", "fortify", "smeltery", "hall",
            "workshop", "watchtower", "market", "lighthouse", "chapel", "gateway"), 40);
        AgeTrack.Track t = Villages.ageTrack(level, id);
        Kit.log("at04 nether: " + shown(t) + " | " + t.waitingLine(0));
        helper.assertTrue(t.next().isEmpty() && !t.greatWork().isEmpty(), "no age after it, a great work next: " + t);
        helper.assertTrue(t.rows().size() == 4 && t.rows().get(3).kind() == AgeTrack.Kind.BUILDING, "the stores' three and the work itself: " + shown(t));
        helper.assertTrue(t.waitingLine(0).startsWith("Waiting for " + t.greatWork() + " on: "), t.waitingLine(0));
        String bad = matches(level, id, t);
        helper.assertTrue(bad == null, "nether: " + bad);
        bad = everywhere(level, id, t);
        helper.assertTrue(bad == null, "nether: " + bad);
        helper.succeed();
    }

    /**
     * A town of two hundred, every bed in a tent but a few houses' worth, walked through every age: with each age's
     * buildings up and the stock it asks for put by, it comes into the next, and none of the marks grew past what a town
     * gathers (the stocks are sized to twenty-four, the larder half a day past it). The old Wood Age wanted room for two
     * hundred and three; the old Diamond and Nether Ages' diamonds grew with the miners.
     */
    @GameTest(template = EMPTY, timeoutTicks = 100, batch = "at05_big_town_every_age")
    public static void at05_big_town_every_age(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        final int x = 155200, z = 40000;
        Kit.hold(level, x, z, 16);
        Kit.prepare(level, x, z, 16);
        BlockPos heart = Kit.surface(level, x, z);
        long now = level.getGameTime();
        UUID id = UUID.randomUUID();
        int folk = 200;
        Villages.restore(level, id, heart, Villages.Age.WOOD, List.of("storage", "shelter", "house", "house", "well"), folk);
        Villages.bedsForTests(id, now, folk);
        helper.assertTrue(Villages.builtWords(id).equals("storage, shelter, house \u00d72, well"), "the journal counts its houses: " + Villages.builtWords(id));
        helper.assertTrue(com.jrpetty.mcassistant.VillageCommands.statusText(level, Villages.get(id)).contains("Built: storage, shelter, house \u00d72, well"),
            "and its page says so");
        int a = Math.min(folk, Villages.AGE_FOLK);
        chestAt(level, heart.offset(2, 0, 0), stacks(Items.BREAD, VillageMath.ageFood(folk)));
        chestAt(level, heart.offset(-2, 0, 0), stacks(Items.OAK_LOG, VillageMath.woodAgeTimber(folk, 2)));
        String[][] buildings = { {}, { "fortify", "smeltery", "hall" }, { "workshop", "watchtower", "market" }, { "lighthouse", "chapel" }, { "gateway" } };
        int[] dx = { 0, 4, 6, 8, 10 };
        List<String> walk = new ArrayList<>();
        for (int step = 0; step < 4; step++) {
            Villages.Age at = Villages.ageOf(id);
            switch (at) {
                case STONE -> {
                    chestAt(level, heart.offset(0, 0, dx[1]), stacks(Items.COBBLESTONE, VillageMath.stoneWanted(a)));
                    chestAt(level, heart.offset(0, 0, -dx[1]), stacks(Items.COAL, VillageMath.coalWanted(a)));
                }
                case IRON -> chestAt(level, heart.offset(0, 0, dx[2]), stacks(Items.IRON_INGOT, 2 * VillageMath.ironWanted(a)));
                case DIAMOND -> chestAt(level, heart.offset(0, 0, -dx[2]), stacks(Items.DIAMOND, 2 * VillageMath.diamondsWanted(a)));
                default -> { }
            }
            for (String b : buildings[at.ordinal()]) Villages.noteProject(id, b, now);
            Villages.bedsForTests(id, now, folk);
            Villages.forgetStock();
            AgeTrack.Track t = Villages.ageTrack(level, id);
            walk.add(at.label + ": " + shown(t));
            Villages.needs(level, id);
            Kit.log("at05 " + at.label + " -> " + Villages.ageOf(id).label + ": " + shown(t));
            helper.assertTrue(Villages.ageOf(id).ordinal() == at.ordinal() + 1, "a town of two hundred comes out of " + at.label + ": " + shown(t));
        }
        helper.assertTrue(Villages.ageOf(id) == Villages.Age.NETHER, "into the Nether Age: " + walk);
        helper.succeed();
    }

    /**
     * Folk with no bed and bedding in the stores (a big founding party's bedding chests): a bed each out of the stores,
     * laid by the heart and claimed, four at a go; the stores' beds go down by as many.
     */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "at06_bedding_out_of_the_stores")
    public static void at06_bedding_out_of_the_stores(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<com.jrpetty.mcassistant.entity.VillageFolkEntity> folk = MineSiteGameTests.town(level, 156000, 24,
            6, com.jrpetty.mcassistant.entity.AssistantEntity.StationTask.FARM);
        helper.assertTrue(folk.size() == 6, "the town");
        UUID id = folk.get(0).ownerId();
        Villages.Village v = Villages.get(id);
        BlockPos heart = v.centre();
        for (BlockPos p : BlockPos.betweenClosed(heart.offset(-20, -4, -20), heart.offset(20, 4, 20)))
            if (level.getBlockState(p).getBlock() instanceof net.minecraft.world.level.block.BedBlock) level.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16);
        for (var f : folk) f.forgetBed();
        for (BlockPos p : Villages.storeChests(level, id)) if (level.getBlockEntity(p) instanceof Container c) { c.clearContent(); c.setChanged(); }
        // A bed does not stack: five of them, one to a slot.
        chestAt(level, heart.offset(3, 0, 3), new ItemStack(Items.RED_BED), new ItemStack(Items.RED_BED), new ItemStack(Items.RED_BED),
            new ItemStack(Items.BLUE_BED), new ItemStack(Items.BLUE_BED));
        com.jrpetty.mcassistant.entity.Settlers.liveForTests(true, -1);
        try {
            int before = com.jrpetty.mcassistant.entity.Market.stock(level, id, s -> s.is(net.minecraft.tags.ItemTags.BEDS));
            com.jrpetty.mcassistant.entity.Settlers.pitchForTests(level, v);
            int after = com.jrpetty.mcassistant.entity.Market.stock(level, id, s -> s.is(net.minecraft.tags.ItemTags.BEDS));
            int bedded = 0;
            for (var f : folk) if (f.bedPos() != null && level.getBlockState(f.bedPos()).getBlock() instanceof net.minecraft.world.level.block.BedBlock) bedded++;
            Kit.log("at06 beds in the stores " + before + " -> " + after + "; folk with a bed " + bedded + " of " + folk.size());
            helper.assertTrue(before == 5 && after == 1, "four beds out of the stores: " + before + " -> " + after);
            helper.assertTrue(bedded == 4, "four folk with a bed of their own, laid in the world: " + bedded);
        } finally {
            com.jrpetty.mcassistant.entity.Settlers.liveForTests(false, -1);
        }
        helper.succeed();
    }

    /**
     * [open98] Beds past any use: with 54 in the stores the tailor unpicks four at a sitting for their own colour of wool, then the
     * two still over the mark, and then no more. The treasury is not charged for the town's own beds.
     */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "at07_spare_beds_unpicked")
    public static void at07_spare_beds_unpicked(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<com.jrpetty.mcassistant.entity.VillageFolkEntity> folk = MineSiteGameTests.town(level, 157200, 24,
            4, com.jrpetty.mcassistant.entity.AssistantEntity.StationTask.FARM);
        helper.assertTrue(folk.size() == 4, "the town");
        UUID id = folk.get(0).ownerId();
        Villages.Village v = Villages.get(id);
        BlockPos heart = v.centre();
        for (BlockPos p : Villages.storeChests(level, id)) if (level.getBlockEntity(p) instanceof Container c) { c.clearContent(); c.setChanged(); }
        ItemStack[] red = new ItemStack[27], blue = new ItemStack[24];
        for (int i = 0; i < red.length; i++) red[i] = new ItemStack(Items.RED_BED);
        for (int i = 0; i < blue.length; i++) blue[i] = new ItemStack(Items.BLUE_BED);
        chestAt(level, heart.offset(3, 0, 3), red);
        chestAt(level, heart.offset(5, 0, 3), blue);
        chestAt(level, heart.offset(7, 0, 3), new ItemStack(Items.BLUE_BED), new ItemStack(Items.BLUE_BED), new ItemStack(Items.BLUE_BED));
        chestAt(level, heart.offset(9, 0, 3));
        java.util.function.Predicate<ItemStack> beds = s -> s.is(net.minecraft.tags.ItemTags.BEDS), wool = s -> s.is(net.minecraft.tags.ItemTags.WOOL);
        int coins = com.jrpetty.mcassistant.village.Ledger.coins(id);
        int b0 = com.jrpetty.mcassistant.entity.Market.stock(level, id, beds), w0 = com.jrpetty.mcassistant.entity.Market.stock(level, id, wool);
        StringBuilder said = new StringBuilder();
        int[] b = new int[3], w = new int[3];
        for (int i = 0; i < 3; i++) {
            said.append(com.jrpetty.mcassistant.entity.Crafts.unpickForTests(level, v)).append("; ");
            Villages.forgetStock();
            b[i] = com.jrpetty.mcassistant.entity.Market.stock(level, id, beds);
            w[i] = com.jrpetty.mcassistant.entity.Market.stock(level, id, wool);
        }
        String seen = "beds " + b0 + " -> " + java.util.Arrays.toString(b) + ", wool " + w0 + " -> " + java.util.Arrays.toString(w) + ", coins " + coins + " -> "
            + com.jrpetty.mcassistant.village.Ledger.coins(id) + "; " + said;
        Kit.log("at07 " + seen);
        helper.assertTrue(b0 == 54 && b[0] == 50 && b[1] == 48 && b[2] == 48, "down to the mark and no further: " + seen);
        helper.assertTrue(w[0] == w0 + 12 && w[1] == w0 + 18 && w[2] == w[1], "three wool to a bed: " + seen);
        helper.assertTrue(com.jrpetty.mcassistant.village.Ledger.coins(id) == coins, "nobody charged: " + seen);
        helper.succeed();
    }

    /**
     * [tents] A Stone Age town of sixty with its age's buildings up and a bed each: with nobody in tents it raises its amenities
     * after its houses; with twenty of its sixty in tents at the edge its builders put the homes first (every crew it may
     * have, no café, tavern or park on the list), the road is down to a lone hand now and then and children come four
     * times as slowly; with forty in tents the road is shut and no child is born. The soak's town on 0.372 took in a
     * household every five hours, and had its children, with three in four of its folk in tents, and raised a café, a
     * tavern and a school before its eighth house.
     */
    @GameTest(template = EMPTY, timeoutTicks = 100, batch = "at07_homes_first_with_tents")
    public static void at07_homes_first_with_tents(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        final int x = 156800, z = 40000;
        Kit.hold(level, x, z, 8);
        Kit.prepare(level, x, z, 8);
        BlockPos heart = Kit.surface(level, x, z);
        long now = level.getGameTime();
        UUID id = UUID.randomUUID();
        Villages.restore(level, id, heart, Villages.Age.STONE,
            List.of("storage", "storehouse", "shelter", "house", "well", "fortify", "smeltery", "hall", "house", "house"), 60);
        Villages.storehouseFirstDoneForTests(id);
        Villages.bedsForTests(id, now, 60);
        Villages.tentedForTests(id, 0);
        List<String> easy = Villages.projectsWanted(id);
        boolean amenities = easy.contains("cafe") || easy.contains("tavern") || easy.contains("fountain");
        Kit.log("at07 sixty, nobody in tents: " + easy + "; homes first " + Villages.homesFirst(id) + ", crews " + Villages.crewsAllowed(id));
        helper.assertTrue(!Villages.homesFirst(id) && amenities, "nobody in tents: the amenities on the list: " + easy);
        Villages.tentedForTests(id, 20);
        List<String> tents = Villages.projectsWanted(id);
        Kit.log("at07 sixty, twenty in tents: " + tents + "; crews " + Villages.crewsAllowed(id) + "; growth " + Villages.growthNote(level, id)
            + "; scale " + com.jrpetty.mcassistant.entity.Settlers.tentScale(id));
        helper.assertTrue(Villages.homesFirst(id), "twenty of sixty in tents: homes first");
        helper.assertTrue(tents.contains("house") && !tents.contains("cafe") && !tents.contains("tavern") && !tents.contains("fountain")
            && !tents.contains("park"), "the house on the list, no amenity: " + tents);
        helper.assertTrue(Villages.crewsAllowed(id) >= 3, "every crew a town of sixty may have: " + Villages.crewsAllowed(id));
        helper.assertTrue(Villages.growthNote(level, id).contains("tents"), "the growth line says why: " + Villages.growthNote(level, id));
        helper.assertTrue(com.jrpetty.mcassistant.entity.Settlers.tentScale(id) >= 4.0 - 1e-9, "the road four times slower at a third in tents");
        helper.assertTrue(com.jrpetty.mcassistant.entity.VillageFolkEntity.birthsWithTents(id), "children still, to households with houses");
        Villages.tentedForTests(id, 40);
        Villages.Village v = Villages.get(id);
        String gate = com.jrpetty.mcassistant.entity.Settlers.drawGate(level, v);
        Kit.log("at07 sixty, forty in tents: road " + gate + "; births " + com.jrpetty.mcassistant.entity.VillageFolkEntity.birthsWithTents(id));
        helper.assertTrue(gate != null && gate.contains("tents"), "two in three in tents: the road shut: " + gate);
        helper.assertTrue(!com.jrpetty.mcassistant.entity.VillageFolkEntity.birthsWithTents(id), "and no child born");
        Villages.tentedForTests(id, 0);
        helper.succeed();
    }

    /**
     * [ahead80] A Diamond Age town of sixty with ten in tents: its homes come first still, but not alone. A house up last, the
     * lighthouse its age asks for goes ahead of the next house; the lighthouse up last, the house: so with beds for a third of
     * them (the house stood first for good) and with a bed or a tent each (the age's buildings did). And one amenity is on its
     * list with them, where a young town's has none (at07). [high92] With twenty in tents, one after every four homes; none
     * before.
     */
    @GameTest(template = EMPTY, timeoutTicks = 100, batch = "at09_grown_town_keeps_building")
    public static void at09_grown_town_keeps_building(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        final int x = 158400, z = 40000;
        Kit.hold(level, x, z, 8);
        Kit.prepare(level, x, z, 8);
        BlockPos heart = Kit.surface(level, x, z);
        long now = level.getGameTime();
        List<String> past = List.of("storage", "storehouse", "shelter", "house", "well", "fortify", "smeltery", "hall", "workshop", "watchtower", "market");
        for (int beds : new int[]{ 20, 60 }) for (String last : new String[]{ "house", "lighthouse" }) {
            List<String> built = new java.util.ArrayList<>(past);
            for (int i = 0; i < 6; i++) built.add("house");
            if (!built.get(built.size() - 1).equals(last)) built.add(last);
            UUID id = UUID.randomUUID();
            Villages.restore(level, id, heart, Villages.Age.DIAMOND, built, 60);
            Villages.storehouseFirstDoneForTests(id);
            Villages.bedsForTests(id, now, beds);
            Villages.tentedForTests(id, 0);
            List<String> easy = Villages.projectsWanted(id);
            java.util.function.Predicate<String> own = s -> s.equals("house") || s.equals("manor") || s.equals("lighthouse") || s.equals("chapel") || s.equals("graveyard")
                || s.equals("pen") || s.startsWith("flats") || s.startsWith("terrace");
            Villages.tentedForTests(id, 10);
            List<String> some = Villages.projectsWanted(id);
            boolean first = Villages.homesFirst(id);
            Villages.tentedForTests(id, 20);
            List<String> many = Villages.projectsWanted(id);
            Kit.log("at09 " + beds + " beds, " + last + " up last: nobody in tents " + easy + "; ten of sixty (homes first " + first + ") " + some + "; twenty " + many);
            String next = last.equals("house") ? "lighthouse" : "house";
            helper.assertTrue(first && some.contains("house") && some.contains("chapel"), "homes first, and the age's own on the list: " + some);
            helper.assertTrue(some.indexOf(next) < some.indexOf(last.equals("house") ? "house" : "chapel"), "turn about: " + beds + " beds, " + last + " up last, " + next + " next: " + some);
            helper.assertTrue(easy.stream().filter(own.negate()).count() > 1 && some.stream().filter(own.negate()).count() == 1,
                "one amenity beside the homes: " + some);
            helper.assertTrue(many.contains("house") && many.stream().filter(own.negate()).count() == 1, "a third in tents, six homes up in a row: one amenity: " + many);
            List<String> three = new java.util.ArrayList<>(past);
            three.add("cafe");
            for (int i = 0; i < 3; i++) three.add("house");
            UUID other = UUID.randomUUID();
            Villages.restore(level, other, heart, Villages.Age.DIAMOND, three, 60);
            Villages.storehouseFirstDoneForTests(other);
            Villages.bedsForTests(other, now, beds);
            Villages.tentedForTests(other, 20);
            List<String> soon = Villages.projectsWanted(other);
            helper.assertTrue(soon.contains("house") && soon.stream().allMatch(own), "a third in tents, three homes since the café: no amenity yet: " + soon);
            Villages.tentedForTests(other, 0);
            Villages.tentedForTests(id, 0);
        }
        helper.succeed();
    }

    /**
     * [due431] A Diamond Age town of sixty in debt, everybody housed. Three homes up since its last building: all but its homes and
     * its age's own put off for what it owes. Four homes: its shop comes round, on credit, with a crew for it beside the homes', and
     * the rest still put off. The shop up: put off again.
     */
    @GameTest(template = EMPTY, timeoutTicks = 100, batch = "at09b_a_town_in_debt_gets_its_shop")
    public static void at09b_a_town_in_debt_gets_its_shop(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        final int x = 158400, z = 40600;
        Kit.hold(level, x, z, 8);
        Kit.prepare(level, x, z, 8);
        BlockPos heart = Kit.surface(level, x, z);
        long now = level.getGameTime();
        for (int homes : new int[]{ 3, 4, 5, 6 }) {
            List<String> built = new java.util.ArrayList<>(List.of("storage", "storehouse", "shelter", "house", "well", "fortify", "smeltery", "hall",
                "workshop", "watchtower", "market", "lighthouse", "chapel"));
            for (int i = 0; i < homes; i++) built.add("house");
            if (homes >= 5) built.add("shop");
            UUID id = UUID.randomUUID();
            Villages.restore(level, id, heart, Villages.Age.DIAMOND, built, 60);
            Villages.storehouseFirstDoneForTests(id);
            Villages.bedsForTests(id, now, 80);
            Villages.tentedForTests(id, 0);
            // [due432] The last one went up yesterday; and, the last time round, three days ago, with everybody housed since.
            Villages.dueUpForTests(id, now, homes == 6 ? 72000L : 24000L);
            com.jrpetty.mcassistant.entity.TownBudget.pressureForTests(id, 2);
            com.jrpetty.mcassistant.entity.TownBudget.putOffForTests(id);
            List<String> wanted = Villages.projectsWanted(id);
            String next = Villages.nextProject(id);
            int crews = Villages.crewsAllowed(id);
            boolean waits = com.jrpetty.mcassistant.entity.TownBudget.worksWait(id, "shop"), tavern = Villages.setAsideNow(id, "tavern");
            Kit.log("at09b " + homes + " homes" + (homes >= 5 ? " and the shop" : "") + " since: next " + next + ", crews " + crews + ", the shop waits on money " + waits
                + ", the tavern put off " + tavern + "; wanted " + wanted);
            com.jrpetty.mcassistant.entity.TownBudget.pressureForTests(id, null);
            if (homes == 6) {
                helper.assertTrue(!"shop".equals(next) && !tavern && "tavern".equals(next) && wanted.indexOf("tavern") == 0 && crews == 2,
                    "everybody housed, and three days since the last: the next one, ahead of any home: " + next + ", " + crews + " crews; " + wanted);
                continue;
            }
            helper.assertTrue(tavern, homes + ": the tavern waits on what the town owes");
            if (homes == 4) helper.assertTrue("shop".equals(next) && crews == 2 && !waits, "its shop comes round: " + next + ", " + crews + " crews, waits " + waits);
            else helper.assertTrue(!"shop".equals(next) && crews == 1, homes + ": nothing but homes: " + next + ", " + crews + " crews");
        }
        helper.succeed();
    }

    /**
     * [beds78] The founders' camp comes off a grown town's square though not everybody has a bed in a house: the beds nobody
     * calls their own into the stores, the ones that are somebody's out to the tents at the edge and still theirs, and the
     * leader's beds out of the stores never laid on the square again. The bed a player set down there is left alone. In the
     * Wood Age the camp stays as it is.
     */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "at08_camp_off_the_square")
    public static void at08_camp_off_the_square(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<com.jrpetty.mcassistant.entity.VillageFolkEntity> folk = MineSiteGameTests.town(level, 157600, 24,
            6, com.jrpetty.mcassistant.entity.AssistantEntity.StationTask.FARM);
        helper.assertTrue(folk.size() == 6, "the town");
        UUID id = folk.get(0).ownerId();
        Villages.Village v = Villages.get(id);
        BlockPos heart = v.centre();
        for (BlockPos p : BlockPos.betweenClosed(heart.offset(-20, -4, -20), heart.offset(20, 4, 20)))
            if (level.getBlockState(p).getBlock() instanceof net.minecraft.world.level.block.BedBlock) level.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16);
        for (var f : folk) f.forgetBed();
        chestAt(level, heart.offset(3, 0, 3));
        int laid = com.jrpetty.mcassistant.VillageSpawner.pitchCamp(level, heart, 9);
        List<BlockPos> camp = com.jrpetty.mcassistant.VillageSpawner.campBeds(level, heart);
        helper.assertTrue(laid == 9 && camp.size() == 9, "a camp of nine: " + laid);
        // Six of them somebody's; one of the other three set down by a player.
        for (int i = 0; i < 6; i++) folk.get(i).takeBedForTests(camp.get(i));
        BlockPos mine = camp.get(8);
        com.jrpetty.mcassistant.entity.PlayerBlocks.markForTests(level, mine, true);
        // A house of the town's own (no bed in it): the town is housed.
        com.jrpetty.mcassistant.village.Ledger.built(id, "house", heart.offset(30, 0, 0), net.minecraft.core.Direction.NORTH);
        com.jrpetty.mcassistant.entity.Settlers.liveForTests(true, -1);
        try {
            Villages.ageForTests(id, Villages.Age.WOOD);
            for (int i = 0; i < 4; i++) com.jrpetty.mcassistant.entity.Settlers.pitchForTests(level, v);
            helper.assertTrue(com.jrpetty.mcassistant.VillageSpawner.campBeds(level, heart).size() == 9, "in the Wood Age the camp stays");
            Villages.ageForTests(id, Villages.Age.STONE);
            int stored = com.jrpetty.mcassistant.entity.Market.stock(level, id, s -> s.is(net.minecraft.tags.ItemTags.BEDS));
            for (int i = 0; i < 4; i++) com.jrpetty.mcassistant.entity.Settlers.pitchForTests(level, v);
            List<BlockPos> left = com.jrpetty.mcassistant.VillageSpawner.campBeds(level, heart);
            int now = com.jrpetty.mcassistant.entity.Market.stock(level, id, s -> s.is(net.minecraft.tags.ItemTags.BEDS));
            int out = 0;
            for (var f : folk) if (f.bedPos() != null && com.jrpetty.mcassistant.entity.Settlers.isTent(id, f.bedPos())
                && level.getBlockState(f.bedPos()).getBlock() instanceof net.minecraft.world.level.block.BedBlock) out++;
            Kit.log("at08 the camp: " + left.size() + " left on the square, " + (now - stored) + " into the stores, " + out + " folk with a tent of their own");
            helper.assertTrue(left.equals(List.of(mine)), "only the player's bed left on the square: " + left);
            helper.assertTrue(now - stored == 2, "the two nobody's into the stores: " + (now - stored));
            helper.assertTrue(out == 6, "six with their own beds out with the tents: " + out);
            // The leader's beds out of the stores: with the tents too, for one with none.
            folk.get(0).forgetBed();
            com.jrpetty.mcassistant.entity.Settlers.pitchForTests(level, v);
            helper.assertTrue(com.jrpetty.mcassistant.VillageSpawner.campBeds(level, heart).equals(List.of(mine)), "and none laid on the square again");
        } finally {
            com.jrpetty.mcassistant.entity.PlayerBlocks.markForTests(level, mine, false);
            com.jrpetty.mcassistant.entity.Settlers.liveForTests(false, -1);
        }
        helper.succeed();
    }

    /**
     * [books457] A world opened again, and the first of a town's folk to load one that remembers it in its first week: the town is as far on as its
     * own books have it. And a town from before they were kept, by the register of its buildings. (A city of three hundred, in the Nether Age, came
     * back in the Wood Age with nothing built, began its storehouse again, and its works stood idle: twice, and it had built two of everything.)
     */
    @GameTest(template = EMPTY, timeoutTicks = 100, batch = "at10_as_its_books_have_it")
    public static void at10_as_its_books_have_it(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        final int x = 155200, z = 40000;
        Kit.hold(level, x, z, 8);
        Kit.prepare(level, x, z, 8);
        BlockPos heart = Kit.surface(level, x, z);
        List<String> far = List.of("storage", "shelter", "well", "house", "house", "smeltery", "hall", "gateway");
        UUID id = UUID.randomUUID();
        Villages.restore(level, id, heart, Villages.Age.NETHER, far, 40);
        com.jrpetty.mcassistant.entity.TownRoll.writeForTests(id);
        // Closed and opened: one that has not been loaded since it was founded comes in first, and then the rest.
        Villages.offTheRegisterForTests(id);
        Villages.restore(level, id, heart.above(3), Villages.Age.WOOD, List.of(), 40);
        Villages.restore(level, id, heart, Villages.Age.NETHER, far, 40);
        Kit.log("at10 by its books: " + Villages.ageOf(id) + " " + Villages.builtList(id) + " at " + Villages.get(id).centre().toShortString());
        helper.assertTrue(Villages.ageOf(id) == Villages.Age.NETHER, "of the age its books have it: " + Villages.ageOf(id));
        helper.assertTrue(Villages.builtList(id).equals(far), "and its buildings: " + Villages.builtList(id));
        helper.assertTrue(Villages.get(id).centre().equals(heart), "and its heart: " + Villages.get(id).centre().toShortString());
        // What went up since is written down with the rest.
        Villages.upForTests(id, "library");
        com.jrpetty.mcassistant.entity.TownRoll.writeForTests(id);
        Villages.offTheRegisterForTests(id);
        Villages.restore(level, id, heart, Villages.Age.WOOD, List.of("storage"), 40);
        helper.assertTrue(Villages.hasBuilt(id, "library") && Villages.ageOf(id) == Villages.Age.NETHER, "and the library since: " + Villages.builtList(id));
        // A world from before: nothing written but the register of its buildings, one of them still going up.
        UUID old = UUID.randomUUID();
        int k = 0;
        for (String b : far) com.jrpetty.mcassistant.village.Ledger.built(old, b, heart.offset(20 * k++, 0, 60), net.minecraft.core.Direction.NORTH);
        BlockPos going = heart.offset(-40, 0, 60);
        com.jrpetty.mcassistant.village.Ledger.built(old, "storage", going, net.minecraft.core.Direction.NORTH);
        com.jrpetty.mcassistant.village.Ledger.raising(old, going, true);
        com.jrpetty.mcassistant.village.Ledger.note(old, "culture.arms.age", "4");
        Villages.restore(level, old, heart.offset(600, 0, 0), Villages.Age.WOOD, List.of(), 300);
        List<String> has = new ArrayList<>(Villages.builtList(old)), want = new ArrayList<>(far);
        java.util.Collections.sort(has);
        java.util.Collections.sort(want);
        Kit.log("at10 by the register: " + Villages.ageOf(old) + " " + has);
        helper.assertTrue(has.equals(want), "by the register, what stands and not what is going up: " + has);
        helper.assertTrue(Villages.ageOf(old) == Villages.Age.NETHER, "and the age its arms were last seen at: " + Villages.ageOf(old));
        Villages.forget(old);
        Villages.forget(id);
        helper.succeed();
    }
}
