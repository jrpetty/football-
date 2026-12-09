package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.McAssistantMod;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * [itemaudit] Who makes each of the mod's own things, and when the town wants one: the one place that says it for
 * every item, so the books, the docs and the tests (ItemAuditGameTests) can ask.
 *
 * <p>Nothing is from nothing (the house rule), so every thing the mod adds is made by somebody out of the stores'
 * real makings, at the moment the town wants one: the tailor's beds and garments, the cook's treats, the smith's
 * gold, the shop's workshop for the rest. Each line here names the trade and the moment, and the class that does
 * it; the making itself is that class's. The player's own tools (the spawners, the markers, the charter, the job
 * board) no folk wants, so the shop's workshop makes them on a player's order (Workshop.order: "/village workshop
 * order"). One thing only is made by nobody: a companion's memory core, which forms when the companion falls.
 *
 * <p>A new thing is added here in the same change that hooks its maker, one line ({@link #declare}); the game test
 * ia01 goes through every item the mod registers and fails for one that has no maker here, so a thing nobody makes
 * cannot slip in.
 */
public final class Makers {

    private Makers() {}

    /** Who makes it ("the tailor"), when the town wants one, and where in the code that is. */
    public record Maker(String who, String when, String where) {}

    private static final Map<String, List<Maker>> BY_NAME = new LinkedHashMap<>();
    private static final Map<String, String> UNMADE = new LinkedHashMap<>();

    /** One of the mod's things ({@code name}: its id under mc_assistant) made by this trade at this moment. */
    public static synchronized void declare(String name, String who, String when, String where) {
        BY_NAME.computeIfAbsent(name, k -> new ArrayList<>()).add(new Maker(who, when, where));
    }

    /** One of the mod's things that nobody makes, and why (a short list: see the class comment). */
    public static synchronized void unmade(String name, String why) {
        UNMADE.put(name, why);
    }

    // [health] Made, but by no recipe of the game's (the coin, struck only at the mint), and why.
    private static final Map<String, String> UNCRAFTED = new LinkedHashMap<>();

    /** [health] One of the mod's things somebody makes, but by no recipe anybody could follow at a bench or a fire, and why. */
    public static synchronized void uncrafted(String name, String why) {
        UNCRAFTED.put(name, why);
    }

    /** [health] Why this thing has no recipe though somebody makes it, or null. */
    @Nullable
    public static synchronized String uncrafted(Item item) {
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(item);
        return McAssistantMod.MODID.equals(id.getNamespace()) ? UNCRAFTED.get(id.getPath()) : null;
    }

    /** Who makes this thing, or an empty list if nobody is said to. */
    public static synchronized List<Maker> of(Item item) {
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(item);
        if (!McAssistantMod.MODID.equals(id.getNamespace())) return List.of();
        return List.copyOf(BY_NAME.getOrDefault(id.getPath(), List.of()));
    }

    /** Why nobody makes this thing, or null if somebody does (or nothing is said). */
    @Nullable
    public static synchronized String unmade(Item item) {
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(item);
        return McAssistantMod.MODID.equals(id.getNamespace()) ? UNMADE.get(id.getPath()) : null;
    }

    /** Everything said, by name, in the order it was said (the books and the docs). */
    public static synchronized Map<String, List<Maker>> all() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(BY_NAME));
    }

    /** "the tailor, when ...; the cook, when ...": a thing's makers in a line. */
    public static String words(Item item) {
        List<String> out = new ArrayList<>();
        for (Maker m : of(item)) out.add(m.who() + ", " + m.when());
        String no = unmade(item);
        if (out.isEmpty() && no != null) return "nobody: " + no;
        return out.isEmpty() ? "nobody yet" : String.join("; ", out);
    }

    // ------------------------------------------------------------------ the mod's things, and their makers

    private static final String PLAYERS = "only a player wants one: made on a player's order";

    static {
        // [kitchen] The kitchen and the cellar (entity/Kitchen, item/KitchenItems): each by its own trade, else the shop's workshop.
        declare("packed_lunch", "the cook", "for hands working far off at midday, the cave team, the fleet, caravans and envoys", "Kitchen.pack");
        declare("cheese_wheel", "the cook", "while the stores keep fewer than two wheels (three in autumn), from the rancher's milk", "Kitchen.cook");
        declare("cheese_slice", "the cook", "a wheel cut for meals when food runs short, or on the café's and tavern's tables", "Kitchen.cut");
        declare("honey_cake", "the cook", "a day ahead of a birthday, a wedding, Founding Day or a festival", "Kitchen.cook");
        declare("mead", "the brewer (the café with no brewer)", "while the tavern's bar runs short", "Kitchen.brew");
        declare("cider", "the brewer (the café with no brewer)", "in autumn and for the harvest festival", "Kitchen.brew");
        declare("fish_pie", "the cook", "after a glut at the fish market", "Kitchen.cook");
        declare("herbal_tea", "the healer (the café with no healer)", "for a folk with a cold, and the café on cold days", "Kitchen.brew");
        declare("bandage", "the healer (the tailor with no healer)", "to keep the watch and the cave team at three each, and for the healer's round", "Kitchen.bind");
        // [culture2] The towns' own dishes (Cuisine.cook, from Crafts.now: the cook's first care; a hand at the town's works
        // on a feast day in a town with no cook).
        for (String d : List.of("fish_stew", "game_pie", "berry_tart", "harvest_loaf", "hotpot", "spiced_mutton", "cocoa_cake", "fen_broth")) {
            declare(d, "the cook (a hand at the town's works on a feast day, with no cook)",
                "while the stores keep fewer of the town's own dish than four and one for every four folk, and on feast days",
                "Cuisine.cook / Cuisine.tick");
        }
        // [pets] The pets' things (Pets.craft, from Crafts.now; the shop's book through Workshop.demand).
        declare("pet_bowl", "the shop's workshop", "when a household with a pet has no bowl", "Pets.craft / Workshop.demand");
        declare("dog_bed", "the tailor", "when a household's dog has no bed of its own", "Pets.craft");
        declare("cat_bed", "the tailor", "when a household's cat has no basket", "Pets.craft");
        declare("collar", "the tailor", "when a household's pet has no collar", "Pets.craft");
        declare("pet_treat", "the cook", "while a household with children keeps a pet (two kept)", "Pets.craft");
        // [fashion] The tailor's garments, made on its book (Tailoring.work, from Crafts.tailor).
        for (String g : List.of("long_coat", "leather_jacket", "wool_shawl", "waistcoat", "felt_hat", "flat_cap", "top_hat", "wool_scarf",
                "brooch")) {
            declare(g, "the tailor", "when a folk wants one for the season's look and the town's stock has none", "Tailoring.work");
        }
        declare("rosette", "the tailor", "the day before a fashion show, the show's prize", "Tailoring.work / FashionShow");
        // [arms] The festival tabards and the loom's patterns (Arms).
        declare("tabard", "the tailor", "while the town keeps fewer festival tabards than its grown folk off the watch (six at most)",
            "Arms.makeTabard");
        for (String c : List.of("fish", "pick", "sheaf")) {
            declare(c + "_banner_pattern", "the tailor", "the first time the town's arms carry the " + c + " (it is kept in the stores)",
                "Arms.patternsToHand");
        }
        // [crime] The stocks, and the forger's coin.
        declare("stocks", "the town's hands", "the first time a sentence calls for them (a player's stocks on the square will do)",
            "Trial.putUp");
        declare("forged_coin", "a forger", "never wanted: cast of a copper ingot by a folk tempted to pass it at the stores", "Mischief");
        // [civic] The ribbon for a great work's opening.
        declare("opening_ribbon", "the tailor", "while a great work is under way and the stores have not ribbon enough for its end",
            "BigWorks.tailorRibbon / stringRibbon");
        // [player-civic] The masters' own goods (TradeGoods.craft, from Crafts.now); [itemaudit] till the town has a
        // master of the trade, its best hand at it, one turn in three (TradeGoods.hand).
        declare("reinforced_pickaxe", "a master smith, or the best smith till there is one",
            "while the town has miners or cave dwellers and fewer than two in the stores", "TradeGoods.craft");
        declare("brewers_stout", "a master brewer, or the best brewer till there is one",
            "while the town has a tavern, is fed, and has fewer than six in the stores", "TradeGoods.craft");
        declare("farmhouse_pie", "a master cook, or the best cook till there is one", "while the stores hold fewer than eight",
            "TradeGoods.craft");
        declare("apprentice_journal", "the tailor", "for every young apprentice without one, and one over for a player taken on",
            "TradeGoods.craft");
        // [quests] The quests' things, made at the bench by whoever the quest has make them (QuestItems.make).
        declare("quest_journal", "the shop's workshop", "once quests are going in the town (two kept), and the first quest's giver",
            "QuestRun / Workshop.demand");
        for (String q : List.of("sealed_letter", "parcel", "peace_terms", "spy_report", "smugglers_ledger", "miners_journal", "wooden_toy",
                "childs_drawing")) {
            declare(q, "the quest's own folk, at the bench", "when a quest wants one", "QuestItems.make");
        }
        for (String q : List.of("heirloom_ring", "heirloom_locket", "town_medal", "town_key")) {
            declare(q, "the smith (else the shop)", "when a story or the town's honours want one", "QuestItems.make / QuestRewards");
        }
        // [fleet] [transport]
        declare("fishing_net", "the tailor", "while the fishing fleet has fewer nets than boats", "Fleet.makeNet");
        declare("ferry_bell", "the ferry's builders", "for each landing as a ferry is put in", "Ferries / Railways.takeOrMake");
        // [workitems] The tools of the mine, the woods and the roads, and the roofs' thatch (WorkTools.craft, from Crafts.now
        // and a woodcutter's or a farmer's kit; the shop's book through Workshop.demand for a town without the trade).
        declare("pit_prop", "the woodcutter (else the shop's workshop)", "while the town has miners: eight a miner kept, thirty-two at most",
            "WorkTools.craft");
        declare("rope_coil", "the tailor (else the shop's workshop)", "while a miner has no rope, or a cave dweller fewer than two",
            "WorkTools.craft");
        declare("ore_sack", "the tailor (else the shop's workshop)", "while a miner or a cave dweller has no sack", "WorkTools.craft");
        declare("felling_saw", "the smith (else the shop's workshop)", "while a woodcutter has no saw", "WorkTools.craft");
        declare("thatch", "the farmer (else the shop's workshop)", "in the Wood Age, with four stacks of wheat to spare over the seed",
            "WorkTools.craft");
        declare("thatch_stairs", "the builders, at the bench", "for a roof of thatch going up, out of the stores' thatch or wheat",
            "Thatch.stock");
        declare("thatch_slab", "the builders, at the bench", "for a roof of thatch going up, out of the stores' thatch or wheat",
            "Thatch.stock");
        declare("milestone", "the road crew (else the shop's workshop)", "from the Stone Age, every hundred blocks of a road and at its ends",
            "Milestones.fromTheStores / WorkTools.craft");
        declare("shipping_crate", "the woodcutter (else the shop's workshop)", "two for each courier, three while the town sends caravans",
            "WorkTools.craft");
        declare("window_box", "the shop's workshop", "for each well-off house with a window still bare, four at most", "WindowBoxes.make");
        // [interviews] The letter of application: each shortlisted candidate writes its own, of its own town's paper and
        // ink at the bench, paid for out of its purse, before it goes to an interview for a post.
        declare("letter_of_application", "the candidate itself, at its town's bench",
            "when it is shortlisted for a post that goes to interview (one kept, written over for the next)", "Interviews.write");
        // [police] The Constable's Badge, of the stores' iron and gold (Police.makeBadge).
        declare("constable_badge", "the smith (the shop's workshop with no smith)",
            "for the town's constable when it has none, and for each player the watch swears in as a special constable",
            "Police.smith / Police.badges");
        // [detective] The crime board, tape, markers, bags, the glass and the notebook: anybody at a bench, and the watch keeps its own.
        declare("crime_board", "the shop's workshop (anybody at a bench)", "for a watch house or a Town Hall that has none", "Detective");
        declare("crime_tape", "the watch, at the town's bench", "for a crime scene: the watch strings it round the spot (Casework.tape)", "Casework");
        declare("evidence_marker", "the watch, at the town's bench", "for a crime scene: one by each trace (Casework.tape)", "Casework");
        declare("evidence_bag", "anybody at a bench", "for evidence bagged at a scene, from a body or in a search (Breadcrumbs)", "Breadcrumbs");
        declare("magnifying_glass", "the smith (the shop's workshop with no smith)", "for a detective: it picks out the traces of a crime", "Breadcrumbs.magnify");
        declare("case_notebook", "anybody at a bench", "for a detective: the crime board in a pocket", "CrimeBoard");
        // [war-after] The Wanted Poster: a guard writes one up, of the stores' paper, ink and red dye, for a player who asks (Outlaws.poster).
        declare("wanted_poster", "the watch (a guard writes it up at the town's bench)",
            "when a player asks a guard for a poster of the town's outlaws", "Outlaws.poster");
        // [mayor] The campaign poster, a player candidate's own (the folk candidates' posters go up out of the stores' timber and
        // wool: Polls); the Seal of Office, handed to a player at its oath (MayorDesk.giveSeal).
        declare("campaign_poster", "the shop's workshop", PLAYERS + ", for a player standing in a town's election", "CampaignTrail.placePoster");
        declare("seal_of_office", "the smith (else the shop's workshop)", "when a player is sworn in as a town's leader: the seal handed over at the oath",
            "MayorDesk.giveSeal");
        // [roles-e] The carter's driving whip, of the stores' stick, string and leather (Carters.make).
        declare("driving_whip", "the town, at its bench, for its carter", "once for the carter of a town with a wagon, when it first takes the bench",
            "Carters.whip");
        // [wpd] Word and road: a paper's press bought of its makings in the firm's name and set up (Press.pressReady), its copies
        // printed each morning of the stores' paper and ink (Press.morning); a coach line's stops at each end of its road
        // (Coaches.ready, Coaches.farStop), its tickets stamped at the stop for a player who buys one (Coaches.ticket).
        declare("printing_press", "a newspaper firm, of its makings bought at the market", "once for a paper with no press by its premises", "Press.pressReady");
        declare("newspaper", "a newspaper firm, at its press", "each morning: a copy for each subscriber and buyer, of the stores' paper and ink; one for a player who buys it",
            "Press.morning / Press.buyCopy");
        declare("coach_stop", "a coach line", "once at each end of its road, when it first runs and when the far town is about", "Coaches.ready / Coaches.farStop");
        declare("coach_ticket", "a coach line, at its stop", "for a player who buys a seat", "Coaches.ticket");
        // [wpc-risk] The insurance policy: the holder's copy, written by the office on a sheet of the stores' paper for a player
        // who takes out cover (Insurance.handPolicy); a blank form made at a bench.
        declare("insurance_policy", "an insurer (or the town's mutual), on a sheet of the stores' paper", "for a player who takes out cover",
            "Insurance.handPolicy");
        // [leisure] Home and play (entity/Pastimes: the trades' turns from Crafts.now, the shop's book through
        // Workshop.demand, and the town's own bench where the town has neither trade nor shop; the busker's own lute).
        declare("patchwork_quilt", "the tailor (the shop's workshop with no tailor)",
            "while households saving for one would buy it for their beds (two kept), and one for a wedding's gift", "Pastimes.craft / Quilts.make");
        declare("lute", "the shop's workshop", "for each busker without a lute of its own (three at most), and one for the tavern's band",
            "Pastimes.craft / Workshop.demand");
        declare("lute", "a busker, for itself", "of an evening, in a town with no maker and no lute in the stores", "Lutes.makeOwn");
        declare("draughts_board", "the shop's workshop", "one for the tavern's table and one for the park, till each is out",
            "Pastimes.craft / Workshop.demand");
        declare("kite", "the tailor or the shop's workshop", "once the town has two children: a kite between two (four at most)",
            "Pastimes.craft / Kites.make");
        declare("leather_football", "the tailor (the shop's workshop with no tailor)",
            "once the town has two children, for their kickabouts, and one for the pitch", "Pastimes.craft / Workshop.demand");
        // [sports6] The games' things: the balls, the nets and the flags the tailor's, the hoops and the cups the workshop's, each
        // when the town has the ground for them (SportGear); the clubs, the bibs and the sheets on a player's order.
        declare("basketball", "the tailor (the shop's workshop with no tailor)", "once the town has its basketball court: two for its games",
            "SportGear.wanted / Pastimes.craft");
        declare("golf_ball", "the tailor (the shop's workshop with no tailor)", "once the town has a golf course: eight for its golfers' rounds",
            "SportGear.wanted / Pastimes.craft");
        declare("goal_net", "the tailor (the shop's workshop with no tailor)", "while the town's pitches want nets behind their goals",
            "SportGear.wanted / SportVenues.lay");
        declare("golf_flag", "the tailor (the shop's workshop with no tailor)", "while the course wants a flag for a hole, and the full pitch its corners",
            "SportGear.wanted / SportVenues.lay");
        declare("basketball_hoop", "the shop's workshop", "while the town's court wants its two hoops", "SportGear.wanted / SportVenues.lay");
        declare("golf_hole", "the shop's workshop", "while the golf course wants a cup for a hole", "SportGear.wanted / SportVenues.lay");
        for (String c : List.of("golf_driver", "golf_iron", "golf_wedge", "golf_putter", "team_bib", "team_sheet")) {
            declare(c, "the shop's workshop", PLAYERS, "Workshop.order");
        }
        for (String k : List.of("five_a_side", "full_pitch", "ball_court", "golf_hole", "golf_course")) {
            unmade("venue_kit_" + k, "creative play only: it puts a whole venue down at once; in survival the town builds its own grounds out of its stores");
        }
        for (String c : List.of("red", "yellow", "orange", "light_blue", "lime", "pink", "magenta", "white")) {
            declare(c + "_paper_lantern", "the tailor or the shop's workshop",
                "once the town is settled: one of each of the festival's eight colours kept, for the lines across the square",
                "Pastimes.craft / Lanterns");
        }
        for (String c : List.of("black", "blue", "brown", "cyan", "gray", "green", "light_gray", "purple")) {
            declare(c + "_paper_lantern", "the shop's workshop", "only a player wants one in this colour: made on a player's order",
                "Workshop.order");
        }
        declare("slate_and_chalk", "the shop's workshop (the mason at the town's bench)",
            "while the school stands: one for each pupil with none, and a spare (eight at most)", "Pastimes.craft / Slates");
        // The village's own pieces.
        declare("storehouse_unit", "the builders", "as the storehouse goes up: twenty-seven to a store", "VillageFolkEntity.madeFromStores");
        declare("village_board", "the town's hands", "whenever the town's board has been taken down (the founders bring the first)",
            "VillageBoards.keep");
        declare("village_coin", "the mint", "struck at the town's coin press of the stores' gold: its first coin when a barter town "
            + "comes to coin (CoinPress.firstCoin), then while the treasury runs low, nine coins to a bar of gold it buys of the market", "Market.mint");
        // [eras] The press itself: the smith makes one of the stores when a barter town is ready for coin, and sets it out by its hall.
        declare("coin_press", "the shop's workshop (the smith at the bench)", "when a barter town has the folk, the trades and the gold for "
            + "coin and no press: one, set out by its hall; and to a player's order", "CoinPress.raise");
        // [health] And anybody's gold, brought to a market stall's counter from the Stone Age: eight coins to the ingot.
        declare("village_coin", "the mint, for whoever brings gold", "gold ingots brought to a market stall's counter, from the "
            + "Stone Age: eight coins to the ingot, the mint keeping the ninth", "MarketMaker.mintForPlayer");
        uncrafted("village_coin", "coin is struck only at the town's mint (since the market there is no furnace recipe): money "
            + "anybody could fire for themselves would be worth nothing");
        // The player's own tools: the shop's workshop makes them to a player's order, out of the stores.
        for (String t : List.of("job_board", "village_charter", "founding_kit", "assistant_spawner", "village_folk_spawner", "place_marker", "zone_marker",   // [found23] the kit
                "shop_counter", "shop_sign",   // [player15] a player's own shop
                "assistant_whistle", "ballot_box", "business_core")) {   // [recipes] the whistle, a polling place's box, a business's core
            declare(t, "the shop's workshop", PLAYERS, "Workshop.order");
        }
        // [till] The till, the kiosk and the shop fittings: the joiners at the shop's workshop make them to a player's order
        // (and for the furniture on the shop's own shelf); the town sets a till on each shop's and café's counter, and a
        // business of the town's folk with coin to spare buys a fitting for its floor now and then.
        for (String t : List.of("till", "self_service_kiosk", "display_shelf", "display_case", "produce_crate", "price_board", "basket_stand",
                "larder", "clothes_rack")) {
            declare(t, "the shop's workshop (the joiner at the bench)", PLAYERS, "Workshop.order");
        }
        // [harbour] The ship's wheel, the furled sail, the anchor and the masthead: the shipwright makes them as a ship goes up on the
        // slip (out of the stores' planks, wool and iron); the crane and the lighthouse lens the harbour's works set as the port grows.
        // The workshop makes any of them to a player's order.
        for (String t : List.of("ship_wheel", "furled_sail", "anchor", "masthead", "cargo_crane", "harbour_lamp")) {
            declare(t, "the shop's workshop (the joiner at the bench)", PLAYERS, "Workshop.order");
        }
        for (String t : List.of("ship_wheel", "furled_sail", "anchor", "masthead")) {
            declare(t, "the shipwright", "as a ship is built on the town's slip, piece by piece", "Shipyard.work");
        }
        declare("cargo_crane", "the harbour's works", "when the town builds its stone quay", "Port.works");
        declare("harbour_lamp", "the harbour's works", "when the port becomes a deep-water port, in the lighthouse", "Port.open");
        // [social] The street furniture (item/StreetItems): the town's bench at the storehouse makes what its streets want of the
        // stores (a woodcutter's hand at the wood and the canvas, a mason's at the stone) and the same hand sets it out
        // (StreetAmenities.make, StreetAmenities.setOut), the streets department's funding and the treasury saying how much.
        for (String t : List.of("park_bench", "picnic_table", "cafe_table", "cafe_chair", "parasol", "planter_box", "litter_bin")) {
            declare(t, "the town's bench at the storehouse (a woodcutter's hand)",
                "while the town's streets, terraces and parks want more for its size, as the streets department is funded", "StreetAmenities.make");
        }
        declare("drinking_fountain", "the town's bench at the storehouse (a mason's hand)", "from the Stone Age: one at fifteen folk, another for every thirty",
            "StreetAmenities.make");
        declare("notice_pillar", "the town's bench at the storehouse (a mason's hand)", "at twenty folk, at a crossing, and one more for every sixty",
            "StreetAmenities.make");
        declare("till", "the town's hands", "on each shop's and café's service counter, when the building is fitted out", "Tills.fitTill");
        for (String t : List.of("display_shelf", "display_case", "produce_crate", "price_board", "larder")) {
            declare(t, "the joiners, for a folk-run business", "when a business of the town's folk has coin to spare for its floor", "Fittings.furnish");
        }
        declare("spectacles", "the smith (else the shop)", "for an old folk who reads and has none: the scholar, the librarian, "
            + "the storekeeper first", "Keepsakes.spectacles");                                                     // [individual]
        // [nether] The Nether runners' kit (NetherRunners.smith / tailor, from Crafts; the shop's book through Workshop.demand).
        declare("gold_charm", "the smith (else the shop's workshop)", "for each Nether runner with no gold to wear, so the piglins leave it be",
            "NetherRunners.smith / Workshop.demand");
        declare("runners_satchel", "the tailor (else the shop's workshop)", "for each Nether runner without a satchel to carry the haul in",
            "NetherRunners.tailor / Workshop.demand");
        // [shops-homes] The service counter: the shop's, the café's or the tavern's own cask made over with four of the
        // stores' planks, where it stood, when the building is fitted out (ServicePoints.fit).
        declare("service_counter", "the town's hands, at the building's own cask",
            "when a shop, a store, a café or a tavern is fitted out with its counter", "ServicePoints.fit");
        // [dining] The crockery: the dining house's kitchen makes it of the stores' bricks or clay, onto its shelf.
        for (String c : List.of("plate", "cup")) {
            declare(c, "the dining house's kitchen (its head cook at the bench)",
                "while its tables are short of clean " + c + "s: two to a table", "Dining.keepCrockery");
        }
        // [war] The Captain's horn: a goat horn and a leather, or two bones, a copper ingot and a leather.
        declare("war_horn", "the town, for its Captain", "when its army takes the field and the Captain has no horn",
            "WarHorn.arm");
        // [battle] The War Banner: a player leader's command standard (a banner, a gold ingot and a stick), made on order.
        declare("war_banner", "the shop's workshop", PLAYERS, "Workshop.order");
        // [borders-map] The war room's map table, at the town's bench.
        declare("map_table", "the town's hands, at the bench",
            "once the town wants a war room (a Stone Age town of twelve, a scout's atlas, an enemy or a land dispute): one, under the hall's roof",
            "WarRoom.keepTable");
        // [siege] The engines and their shot: the town's carpenters at the bench out of the stores, at war (SiegeWorks.keep).
        // [siegecraft] An engine put together of its parts once its whole bill is in the stores, as a player's bench does.
        for (String t : List.of("trebuchet", "mangonel", "ballista", "battering_ram")) {
            declare(t, "the carpenter (the town's hands at the bench, of the parts in the stores)", "at war, once the town knows Siege "
                + "Engines (a ram at any age), up to the engines its army wants", "SiegeWorks.keep");
        }
        declare("cannon", "the smith (the town's hands at the bench, of the parts in the stores)", "at war, once the town knows Black "
            + "Powder: two for its army", "SiegeWorks.keep");
        // [siegecraft] The parts, each by its trade: made one at a visit while an engine the town wants is short of one, and only
        // once the stores run to every part that engine still wants.
        for (com.jrpetty.mcassistant.village.SiegeSpec.Part p : com.jrpetty.mcassistant.village.SiegeSpec.Part.values()) {
            declare(p.id(), p.who + " (the town's hands at the bench)", "at war, while an engine its army wants is short of one ("
                + p.partOf().toLowerCase(java.util.Locale.ROOT) + ")", "SiegeWorks.keep");
        }
        declare("siege_stone", "the mason (the town's hands)", "at war, while the stores keep fewer than sixteen for its engines", "SiegeWorks.keep");
        declare("ballista_bolt", "the fletcher (the smith with no fletcher)", "at war, while the stores keep fewer than sixteen for its ballistas",
            "SiegeWorks.keep");
        declare("cannonball", "the smith", "at war, while the stores keep fewer than twelve for its cannons", "SiegeWorks.keep");
        declare("fire_pot", "the potter (the town's hands)", "at war, while the stores keep fewer than eight for its engines", "SiegeWorks.keep");
        unmade("memory_core", "it forms only when a companion falls, holding all it was; a made one would hold nobody");
    }
}
