package com.jrpetty.mcassistant;

import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * Every number that used to be a guess baked into the code: how hungry a
 * specialist is, how big a patch it claims, how many you may run, and how long
 * a veteran takes to make. Edit these in config/mc_assistant-common.toml and
 * restart — nobody should have to wait on a new build to rebalance a mod.
 */
public final class AssistantConfig {

    private AssistantConfig() {}

    public static final ModConfigSpec SPEC;

    // --- running costs ---
    public static final ModConfigSpec.IntValue FOOD_INTERVAL;
    public static final ModConfigSpec.IntValue CHARGE_INTERVAL;
    public static final ModConfigSpec.BooleanValue UPKEEP_ENABLED;
    public static final ModConfigSpec.BooleanValue WAGES_ENABLED;
    public static final ModConfigSpec.IntValue WAGE_INTERVAL;
    public static final ModConfigSpec.IntValue FREE_HIRES;

    // --- crew and patches ---
    public static final ModConfigSpec.IntValue MAX_CREW;
    public static final ModConfigSpec.IntValue DEFAULT_ZONE_RADIUS;
    public static final ModConfigSpec.IntValue MAX_ZONE_RADIUS;

    // --- progression ---
    public static final ModConfigSpec.IntValue XP_PER_LEVEL_FACTOR;
    public static final ModConfigSpec.BooleanValue LOYALTY_ENABLED;

    // --- behaviour ---
    public static final ModConfigSpec.BooleanValue CHUNK_LOADING;
    public static final ModConfigSpec.IntValue WORK_TICK_INTERVAL;
    public static final ModConfigSpec.BooleanValue NATURAL_VILLAGES;
    public static final ModConfigSpec.IntValue VILLAGE_SPACING;
    public static final ModConfigSpec.IntValue VILLAGE_MIN_FOLK;
    public static final ModConfigSpec.IntValue VILLAGE_MAX_FOLK;
    public static final ModConfigSpec.IntValue VILLAGE_SETTLER_BASE;                    // [grow54]
    public static final ModConfigSpec.BooleanValue VILLAGE_SIZE_MIGRATED;              // [grow54]
    public static final ModConfigSpec.BooleanValue VILLAGE_GROWTH_MIGRATED;            // [growth5]
    public static final ModConfigSpec.BooleanValue VILLAGE_BREEDING;
    public static final ModConfigSpec.BooleanValue VILLAGE_RAIDS;
    public static final ModConfigSpec.BooleanValue RAID_MUSTER, CASTLE_WALLS;      // [defence]
    public static final ModConfigSpec.IntValue VILLAGE_GROWTH_CAP;
    public static final ModConfigSpec.DoubleValue VILLAGE_GROWTH_SPEED;          // [growth5]
    public static final ModConfigSpec.IntValue VILLAGE_FOUNDING_MOST;
    public static final ModConfigSpec.IntValue VILLAGE_CHARTER_FOLK;
    // [found23] starting a town: who may, how many each, the free kit, the walk there
    public static final ModConfigSpec.ConfigValue<String> FOUNDING_WHO;
    public static final ModConfigSpec.IntValue FOUNDING_TOWNS_PER_PLAYER, FOUNDING_TRAVEL_REACH, FOUNDING_SITE_REACH;
    public static final ModConfigSpec.BooleanValue FOUNDING_FREE_KIT, FOUNDING_NEEDS_ITEM, FOUNDING_TRAVEL, FOUNDING_HINTS;
    public static final ModConfigSpec.BooleanValue VILLAGE_WARS;
    public static final ModConfigSpec.BooleanValue TOWN_BORDERS;          // [borders-map]
    public static final ModConfigSpec.IntValue TOWN_BORDER_REACH;         // [borders-map]
    public static final ModConfigSpec.IntValue BATTLE_DETAIL;      // [war]
    public static final ModConfigSpec.IntValue BATTLE_DEATHS;      // [war]
    public static final ModConfigSpec.IntValue BATTLE_VIEW;        // [war]
    public static final ModConfigSpec.IntValue BATTLE_SCALE;       // [battle] the most fighters a side under command
    public static final ModConfigSpec.BooleanValue SIEGE_DAMAGE, SIEGE_PLAYER_LAND, FIRE_ARROWS;   // [battle]
    public static final ModConfigSpec.ConfigValue<java.util.List<? extends String>> PROTECTED_ZONES;   // [battle]
    public static final ModConfigSpec.IntValue VILLAGE_LOADED_CHUNKS;
    public static final ModConfigSpec.BooleanValue REPLACE_VILLAGERS;
    public static final ModConfigSpec.BooleanValue PROTECT_TRADED_VILLAGERS;
    public static final ModConfigSpec.BooleanValue VILLAGE_COLONIES;
    public static final ModConfigSpec.BooleanValue VILLAGES_SHARE_GOODS;
    public static final ModConfigSpec.IntValue VILLAGE_COLONY_AT;
    public static final ModConfigSpec.IntValue VILLAGE_WORLD_CAP;
    public static final ModConfigSpec.IntValue VILLAGE_BUILD_SPEED;
    public static final ModConfigSpec.BooleanValue VILLAGE_RESHAPE_LAND;
    public static final ModConfigSpec.BooleanValue VILLAGE_PHANTOMS;
    /** [economy] How much faster crops grow on a village's tended fields (Fields). */
    public static final ModConfigSpec.DoubleValue VILLAGE_CROP_GROWTH;
    /** [disasters] Fire from the forges, floods and droughts (entity/Disasters), and how rare. */
    public static final ModConfigSpec.BooleanValue VILLAGE_DISASTERS;
    /** [styles] The look new towns build in (a theme: data/mc_assistant/themes, THEMES.md). */
    public static final ModConfigSpec.ConfigValue<String> VILLAGE_THEME;
    public static final ModConfigSpec.IntValue VILLAGE_SPARK_DAYS;
    public static final ModConfigSpec.IntValue VILLAGE_FLOOD_RAIN_DAYS;
    public static final ModConfigSpec.IntValue VILLAGE_DROUGHT_DAYS;
    /** [police] The watch and players who break a town's law (entity/PlayerLaw). */
    public static final ModConfigSpec.BooleanValue VILLAGE_WATCH_POLICES_PLAYERS;
    public static final ModConfigSpec.BooleanValue VILLAGE_PLAYER_JAIL;
    public static final ModConfigSpec.IntValue VILLAGE_PLAYER_JAIL_SECONDS;
    /** [scale] Level of detail for towns (entity/TownLod) and the server's tick budget (entity/TownScheduler). */
    public static final ModConfigSpec.BooleanValue TOWN_LOD;
    public static final ModConfigSpec.IntValue TOWN_LOD_FULL_RANGE;
    public static final ModConfigSpec.IntValue TOWN_LOD_AWAY_SECONDS;
    public static final ModConfigSpec.IntValue TOWN_LOD_STEP_SECONDS;
    public static final ModConfigSpec.IntValue TOWN_LOD_WAKE_DAYS;                       // [long6]
    public static final ModConfigSpec.IntValue PATH_BUDGET_MS;
    public static final ModConfigSpec.IntValue TOWN_TICK_BUDGET_MS;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();

        b.comment("Running costs. A working specialist eats and burns a core charge;",
                  "raise the intervals to make a crew cheaper, or switch upkeep off entirely.")
         .push("upkeep");
        UPKEEP_ENABLED = b.comment("Do specialists consume food and redstone at all?")
            .define("enabled", true);
        FOOD_INTERVAL = b.comment("Ticks of work per ration eaten (3000 = 2.5 minutes).")
            .defineInRange("foodIntervalTicks", 3000, 200, 200000);
        CHARGE_INTERVAL = b.comment("Ticks of work per redstone core charge (12000 = 10 minutes).")
            .defineInRange("chargeIntervalTicks", 12000, 200, 400000);
        WAGES_ENABLED = b.comment("Do specialists draw a wage in metal on top of food and redstone?",
                                  "A wage is SPENT, not carried: hand over a diamond and it is gone.")
            .define("wagesEnabled", true);
        WAGE_INTERVAL = b.comment("Ticks of work per wage (24000 = one Minecraft day).",
                                  "Iron covers one, gold two, a diamond four.")
            .defineInRange("wageIntervalTicks", 24000, 1200, 1000000);
        b.pop();

        b.comment("How many specialists you may run, and how much ground they claim.")
         .push("crew");
        MAX_CREW = b.comment("Maximum assistants per player.")
            .defineInRange("maxPerPlayer", 10, 1, 64);
        DEFAULT_ZONE_RADIUS = b.comment("Half-width of the patch a bot claims when given a job.")
            .defineInRange("defaultZoneRadius", 12, 4, 60);
        MAX_ZONE_RADIUS = b.comment("Largest patch the -/+ buttons and the wand will allow.")
            .defineInRange("maxZoneRadius", 60, 8, 64);
        FREE_HIRES = b.comment("How many assistants you may hire before they start costing",
                               "diamonds. Past this, the Nth hire wants (N - this) diamonds in hand.")
            .defineInRange("freeHires", 3, 0, 64);
        b.pop();

        b.comment("Veteran levels. Level = sqrt(lifetimeXp / factor), so a bigger",
                  "factor means slower levelling.")
         .push("progression");
        XP_PER_LEVEL_FACTOR = b.comment("Divisor in the level curve: xp needed for level L is",
                                        "factor * L squared. 25 puts level 20 at 10,000 xp and",
                                        "level 35 at 30,625 — a couple of hours of solid work for",
                                        "a real veteran rather than twenty minutes. Drop it to 10",
                                        "for the old, much faster curve.")
            .defineInRange("levelCurveFactor", 25, 1, 400);
        LOYALTY_ENABLED = b.comment("Do long-serving specialists earn small permanent bonuses?")
            .define("loyaltyEnabled", true);
        b.pop();

        b.comment("How the work brain behaves.")
         .push("behaviour");
        CHUNK_LOADING = b.comment("Keep a station's chunks loaded so it works while you're away.",
                                  "Turn off if you'd rather save the server the tickets.")
            .define("keepStationChunksLoaded", true);
        WORK_TICK_INTERVAL = b.comment("Ticks between work decisions for a stationed bot.",
                                       "Lower is more responsive and slightly more expensive.")
            .defineInRange("workTickInterval", 40, 5, 400);
        b.pop();

        b.comment("Settlements that grow on the map by themselves.")
         .push("villages");
        NATURAL_VILLAGES = b.comment(
                "Let Village Folk settlements generate in the world as chunks are explored.",
                "They keep their own chunks loaded and grow whether or not you are watching.")
            .define("naturalVillages", true);
        VILLAGE_SPACING = b.comment(
                "Blocks between candidate settlement sites. One village per grid cell,",
                "its exact spot fixed by the world seed. Bigger means rarer and further apart.")
            .defineInRange("villageSpacing", 768, 256, 8000);
        // [grow54] Thirty to forty: a village of eight or twelve had too few hands to build its first houses, feed itself
        // and staff its trades at once, and sat for days at its founding size.
        VILLAGE_MIN_FOLK = b.comment("Fewest folk a settlement the world grows on its own is founded with.",
                "(A colony sends out at most ten of its own, however high this is: see villageSettlerBase.)")
            .defineInRange("villageMinFolk", 30, 1, 60);
        VILLAGE_MAX_FOLK = b.comment("Most folk a settlement the world grows on its own is founded with.")
            .defineInRange("villageMaxFolk", 40, 1, 60);
        VILLAGE_SETTLER_BASE = b.comment(                                               // [grow54]
                "A village smaller than this sends word for settlers: small parties walk in on the road every few",
                "minutes, bringing their own bedding, food and tools, and are taken in as they come, till the village",
                "has this many folk. Past it, it grows by its own children and the odd newcomer as ever. Villages of",
                "eight or twelve founded under older builds are brought up to it the same way. 0: no settlers sent for.")
            .defineInRange("villageSettlerBase", 30, 0, 500);
        VILLAGE_SIZE_MIGRATED = b.comment(                                              // [grow54]
                "Set by the mod: whether villageMinFolk and villageMaxFolk have been moved from the old defaults",
                "(8 and 12) to the new ones (30 and 40). Done once, and only if they were exactly 8 and 12; sizes an",
                "admin chose are never touched. Leave it as it is.")
            .define("villageSizeMigrated", false);
        VILLAGE_GROWTH_MIGRATED = b.comment(                                            // [growth5]
                "Set by the mod: whether villageGrowthCap and villageColonyAt have been moved from the old defaults",
                "(100 and 40) to the new ones (300 and 120). Done once, and only if they were exactly the old",
                "defaults; values an admin chose are never touched. Leave it as it is.")
            .define("villageGrowthMigrated", false);
        VILLAGE_RAIDS = b.comment(
                "Raiders come at walled villages with a watch, about one night in five:",
                "the bell rings, the guards take the walls, everybody else goes indoors.")
            .define("villageRaids", true);
        RAID_MUSTER = b.comment(                                                       // [defence]
                "When the bell rings, everybody but the watch runs to the village square and the guards ring them",
                "round there (entity/Muster). Off: the old way, the guards on the walls and everybody else indoors.")
            .define("raidMusterAtSquare", true);
        CASTLE_WALLS = b.comment(                                                      // [defence]
                "Towns plan a castle wall round the whole town and build it out of their stores, upgrading it as",
                "they come of age and moving it out as they grow (entity/CastleWall).")
            .define("castleWalls", true);
        VILLAGE_BREEDING = b.comment(
                "Let settlements grow their own people. Two folk who are fed and in work",
                "have a chance of raising a child, which costs them the food it takes.",
                "Without this a village can only ever shrink.")
            .define("villageBreeding", true);
        VILLAGE_GROWTH_CAP = b.comment(
                "How large a settlement may grow, by raising children and taking in newcomers. The trade shares",
                "keep scaling with it: a watch at eleven, a carrier at twelve, a",
                "storekeeper at thirteen, a pen at fourteen and a boat at sixteen,",
                "and past that it is simply more of everything in the same proportion.",
                "A town spreads with the SQUARE ROOT of its population, because what it",
                "needs is area: a hundred folk stake plots up to ~250 blocks out, five",
                "hundred up to ~500. Every one of those people is a ticking entity.")
            .defineInRange("villageGrowthCap", 300, 2, 500);
        VILLAGE_GROWTH_SPEED = b.comment(                                              // [growth5]
                "How fast towns grow: the pace newcomers are drawn to a town that has work, food and a roof to",
                "offer (they walk in with their own bedding and build their own houses), and the pace of courting,",
                "births and children growing up. 1.0 is a slow, old-fashioned pace (a town of twenty takes weeks to",
                "double); the default 3.0 takes a town of twenty past sixty in a week or so. Food, work and room still",
                "decide whether anybody comes or is born at all: this only sets how quickly.")
            .defineInRange("villageGrowthSpeed", 3.0, 0.25, 10.0);
        VILLAGE_FOUNDING_MOST = b.comment(
                "The most folk a player may found a village with at its board (two to five",
                "hundred). A founding party may be bigger than villageGrowthCap: the cap is on",
                "children, so a village founded over it raises none until it is smaller.")
            .defineInRange("villageFoundingMost", 500, 2, 500);
        VILLAGE_CHARTER_FOLK = b.comment(
                "How many folk a Village Charter, or a Village Folk Spawner set down away from any village,",
                "founds a village with: the founding screen at the board starts here, and the player may",
                "choose anything from two to villageFoundingMost before confirming. (Villages the world grows",
                "on its own are founded with villageMinFolk to villageMaxFolk; colonies with up to ten.)")
            .defineInRange("villageCharterFolk", 70, 2, 500);
        FOUNDING_WHO = b.comment(                                                         // [found23]
                "Who may found a town (the founding screen, a spawner, a charter): everyone, citizens (a citizen",
                "of some town), or operators. Operators always may; commands are for operators either way.")
            .define("foundingWho", "everyone", o -> o instanceof String w && (w.equals("everyone") || w.equals("citizens") || w.equals("operators")));
        FOUNDING_TOWNS_PER_PLAYER = b.comment(
                "How many towns one player may found (those still standing, and those being founded). 0: no limit.",
                "Operators, and the owner of a single-player world, have no limit.")
            .defineInRange("foundingTownsPerPlayer", 3, 0, 1000);
        FOUNDING_FREE_KIT = b.comment(
                "Give every player one Founding Kit the first time they join: right-click it to start a town.")
            .define("foundingFreeKit", true);
        FOUNDING_NEEDS_ITEM = b.comment(
                "Starting a town from the founding screen (the U page, a folk, a village board) uses up a Founding Kit,",
                "a Village Folk Spawner or a Village Charter from the player's pack. Off: it is free. Creative: always free.")
            .define("foundingNeedsItem", true);
        FOUNDING_TRAVEL = b.comment(
                "Let the founding screen's \"Take me there\" carry the player to the spot chosen, if it is within",
                "foundingTravelReach. Off: they walk.")
            .define("foundingTravel", true);
        FOUNDING_TRAVEL_REACH = b.comment(
                "How far \"Take me there\" may carry a player, in blocks.")
            .defineInRange("foundingTravelReach", 256, 0, 100000);
        FOUNDING_SITE_REACH = b.comment(
                "How far round the player the founding screen looks for good spots for a town, in blocks (only ground",
                "already loaded is read).")
            .defineInRange("foundingSiteReach", 160, 32, 256);
        FOUNDING_HINTS = b.comment(
                "Tell a player with no town of their own, out in the wild, that they can start one (a notice now and",
                "then, and on first joining).")
            .define("foundingHints", true);
        VILLAGE_WARS = b.comment(
                "Let towns go to war with each other: a feud that boils over, a war council, scouts sent to count",
                "the enemy, the town on a war footing, war bands, raids, sieges and peace talks. Off, a feud",
                "stays a feud and nobody marches.")
            .define("villageWars", true);
        TOWN_BORDERS = b.comment(                                           // [borders-map]
                "Towns claim the land round them, more as they grow: their folk plant banners at the border and",
                "set stones where the roads cross it, players are told when they cross one, and where two towns'",
                "claims meet they dispute the ground (envoys, treaties, arbiters, payment, a feud, a war). Off, no",
                "town claims anything and the map table draws no borders.")
            .define("townBorders", true);
        TOWN_BORDER_REACH = b.comment(                                      // [borders-map]
                "How far a town's lands run for its size, in percent: 100 is the usual; lower it for a crowded",
                "map of many towns close together, raise it for a wide one.")
            .defineInRange("townBorderReach", 100, 25, 300);
        BATTLE_DETAIL = b.comment(
                "[war] How many of each army's fighters are drawn in full on a battlefield a player is watching; the",
                "rest of a bigger army fight on paper alongside them. Lower it on a busy server.")
            .defineInRange("battleDetail", 24, 4, 60);
        BATTLE_DEATHS = b.comment(
                "[war] The chance in a hundred that a fighter beaten down in battle dies rather than yields. Every",
                "death is written in the town's books, mourned and remembered.")
            .defineInRange("battleDeaths", 5, 0, 100);
        BATTLE_VIEW = b.comment(
                "[war] How near (in blocks) a player must be to a battlefield, a march or a siege for it to be fought",
                "in full; with nobody that near it is reckoned on paper, with the same outcomes.")
            .defineInRange("battleView", 112, 32, 256);
        BATTLE_SCALE = b.comment(                                                   // [battle]
                "[battle] The most fighters a side puts under command in companies on a field or before a wall, all",
                "companies together. The rest of a bigger army fight on paper. Lower it on a busy server.")
            .defineInRange("battleScale", 48, 8, 160);
        SIEGE_DAMAGE = b.comment(                                                   // [battle]
                "[battle] Sieges may break blocks: a sapper's mine brings a stretch of wall down, fire arrows set roofs",
                "alight, a ram breaks a gate. Every block is written down and the town puts it back after the war. Off,",
                "a siege is fought, starved and talked out without a block changed.")
            .define("siegeDamage", true);
        SIEGE_PLAYER_LAND = b.comment(                                              // [battle]
                "[battle] May a siege or a raid touch what players built (any block a player set down) or a town a",
                "player leads? Off (the default), a player's town and a player's blocks are never broken or burned by",
                "the wars: the siege there is a blockade and a fight in the field.")
            .define("siegeHitsPlayerLand", false);
        FIRE_ARROWS = b.comment(                                                    // [battle]
                "[battle] Archers may loose fire arrows over a wall (roofs catch and the town's fire brigade turns out).",
                "Needs siegeDamage. Off, the arrows still fly, unlit.")
            .define("fireArrows", true);
        PROTECTED_ZONES = b.comment(                                                // [battle]
                "[battle] Ground the wars never touch: each entry \"x1,z1,x2,z2\" (block corners, any order). No siege",
                "work, fire or breach inside, and no battle is drawn up on it.")
            .defineListAllowEmpty("protectedZones", java.util.List.of(), () -> "0,0,0,0", o -> o instanceof String);
        VILLAGE_LOADED_CHUNKS = b.comment(
                "How many chunks around its heart a settlement keeps ticking while",
                "nobody is there, as a radius. Six is a 13x13 square (169 chunks): the",
                "heart, the stores and every building lot. Each folk also keeps the",
                "chunks round its own plot awake, so the fields work either way; a",
                "village that generates in every direction as you explore keeps one",
                "such ring apiece for ever, and the cost is the square of the number.",
                "Raise it if your machine can pay for it.")
            .defineInRange("villageLoadedChunks", 6, 2, 24);
        // [emerald] Off by default now: the folk and the game's villagers are two peoples, kept apart (TwoPeoples).
        REPLACE_VILLAGERS = b.comment(
                "The old takeover, OFF by default. Off, the folk and the game's own",
                "villagers are two peoples kept completely apart: villagers stay",
                "villagers, their villages stay theirs (no town is founded near one,",
                "and no folk uses their beds, chests, job blocks or bells), villagers",
                "never claim a town's beds, job blocks or bell, and a town's emerald",
                "trader walks out to trade with them.",
                "On, villagers are turned into Village Folk as you meet them and work",
                "the village they lived in (its houses, beds, chests, furnaces and",
                "fields); the settlement is credited with the buildings it already has.",
                "That REMOVES TRADING with those villagers: they are gone. Wandering",
                "traders are untouched either way.")
            .define("replaceVillagers", false);
        PROTECT_TRADED_VILLAGERS = b.comment(
                "Leave alone any villager you have traded with, named or cured. Off by",
                "default: the swap is meant to be complete, and a swap that skips the",
                "villagers you have actually met looks exactly like one that does not work.",
                "Turn it on to keep a curated trading hall.")
            .define("protectTradedVillagers", false);
        VILLAGE_COLONIES = b.comment(
                "Let a grown village send settlers out to found a new village a couple of",
                "hundred blocks away, which then grows up through the ages of its own.",
                "This is how settlements spread across the map over a long game.")
            .define("villageColonies", true);
        VILLAGES_SHARE_GOODS = b.comment(
                "Let villages on good terms send each other goods and coin outright, with nobody carrying",
                "them: a hand when one is short, food for an ally, tribute to a bigger neighbour, an",
                "envoy's gift. Off (the default), every village is its own: it keeps to its own stores,",
                "its own chests and its own treasury, and never touches another's. Trade between",
                "villages still goes by caravan, on the road, paid for, under a pact.")
            .define("villagesShareGoods", false);
        VILLAGE_COLONY_AT = b.comment(
                "How many people a village (of the Stone Age or later) must have before it",
                "sends a founding party out. It sends one every two game days at most. [growth5] A hundred and twenty:",
                "at forty, a town sent ten of its own away every other day and never got much past fifty.")
            .defineInRange("villageColonyAt", 120, 10, 500);
        VILLAGE_WORLD_CAP = b.comment(
                "The most Village Folk the whole world may hold. Past it no village raises",
                "a child or sends out a founding party. With townLod on, only the towns a",
                "player is near tick their folk (a town of five hundred costs about as much",
                "as the one you stand in); with it off every one of them ticks everywhere.")
            .defineInRange("villageWorldCap", 2500, 20, 5000);
        VILLAGE_BUILD_SPEED = b.comment(
                "How fast village builders lay their blocks, as a percentage: 100 is the",
                "usual pace, 200 twice as fast, 50 half. (The materials still have to be",
                "gathered; this is only the laying of them.)")
            .defineInRange("villageBuildSpeed", 100, 25, 400);
        VILLAGE_RESHAPE_LAND = b.comment(
                "Let villages reshape the land round them: level the town's ground (cutting",
                "and filling up to six blocks), dig sand for glass, and cut irrigation",
                "channels to their fields. Turn it off to keep your terrain as it is;",
                "buildings still get the footings they need to stand.")
            .define("villageReshapeLand", true);
        VILLAGE_PHANTOMS = b.comment(
                "Let phantoms trouble the villages. Off by default: no phantom spawns over a",
                "village (its town's reach and twenty-four blocks round it) for a player who",
                "has not slept, and one that strays in from outside is seen off in a puff of",
                "smoke (one from a spawn egg, a spawner or a command is left alone). Either way",
                "a phantom never goes for the folk: it hunts players, as in the game.")
            .define("villagePhantoms", false);
        VILLAGE_CROP_GROWTH = b.comment(
                "How much faster crops grow on a village's tended fields (the farmland inside a",
                "farmer's plot) than in the wild: 2.0 is twice as fast, 1.0 the game's own pace.",
                "A farmer's care (its level, a watered and lit field, a composter) lifts it a",
                "tenth more again at most. So do the saplings in a woodcutter's own wood.",
                "Wild crops and your own farms are never touched; the",
                "crops still have to be planted, and the harvest still has to be brought in.")
            .defineInRange("villageCropGrowth", 2.0, 1.0, 8.0);
        // [disasters] Fire, flood and drought (entity/Disasters, FireSafety, Floods, Droughts).
        VILLAGE_DISASTERS = b.comment(
                "Fire, flood and drought in the villages: now and then a lit forge throws a spark into",
                "the timber beside it, a river rises over the low ground in a wet spell, and a long dry",
                "summer withers the fields that have no water. Each is answered (the bell and a bucket",
                "chain, levees, irrigation) and none is ruinous: a fire takes a building or two at most",
                "and is rebuilt from the stores, a flood is only water in empty cells and every block of",
                "it is taken up again, a drought slows the dry fields and starves nobody. Off, none of",
                "them happens (a lightning fire is still put out and rebuilt).")
            .define("villageDisasters", true);
        VILLAGE_SPARK_DAYS = b.comment(
                "About how many days pass between sparks from a forge in a careless town (timber or wool",
                "beside its lit furnaces, no water at hand, in ordinary weather). A dry spell makes them",
                "twice as likely, a drought three times; stone round the forge stops them altogether.")
            .defineInRange("villageSparkDays", 10, 2, 1000);
        VILLAGE_FLOOD_RAIN_DAYS = b.comment(
                "How many of the last seven days must have been wet, in spring or autumn, before rain",
                "on a town by a river brings the river up over its low ground. Higher is rarer;",
                "eight means never.")
            .defineInRange("villageFloodRainDays", 3, 1, 8);
        VILLAGE_DROUGHT_DAYS = b.comment(
                "How many days running without rain, in summer, make a drought: the fields with no",
                "water near them grow at a quarter of their pace until it rains.")
            .defineInRange("villageDroughtDays", 6, 2, 60);
        // [police] The watch and the players (entity/PlayerLaw).
        VILLAGE_WATCH_POLICES_PLAYERS = b.comment(
                "Let a town's watch police the players too: a player seen taking from the stores, breaking",
                "the town's buildings, striking its folk or killing its animals is warned first (\"Put that",
                "back, stranger\"), then fined or has the goods taken back, and a repeat offender is barred",
                "(the gate shuts on it, the shops refuse it) until the fine is paid at the watch house. Real",
                "harm to the folk has the watch draw its weapons and drive the player out. Off, the watch",
                "leaves players to the old laws and the town's standing alone.")
            .define("villageWatchPolicesPlayers", true);
        VILLAGE_PLAYER_JAIL = b.comment(
                "Let the watch lock a barred player in the watch house's cells for a short while",
                "(villagePlayerJailSeconds) as well as fining it. Off by default: a player is only ever",
                "fined, barred and driven out.")
            .define("villagePlayerJail", false);
        VILLAGE_PLAYER_JAIL_SECONDS = b.comment(
                "How long a player is kept in the cells, in seconds, when villagePlayerJail is on.")
            .defineInRange("villagePlayerJailSeconds", 120, 10, 1200);
        // [styles] The towns' look (entity/Themes).
        VILLAGE_THEME = b.comment(
                "The look the towns build in: a theme from data/mc_assistant/themes (a datapack may add one).",
                "\"medieval\" is the folk's own timber, stone and slate. A town keeps the theme it was given;",
                "an operator may change one town's with /village theme set <theme>, and its older buildings are",
                "renovated to the new look by its own builders.")
            .define("villageTheme", "medieval");
        b.pop();

        b.comment("How much of the world's towns the server simulates in full (many big towns).")
         .push("performance");
        TOWN_LOD = b.comment(
                "Level of detail for towns. A town with no player near goes to sleep: the chunks it keeps",
                "loaded for its work are let go and it is simulated by a step every few seconds, at the rates",
                "it was measured to work at while somebody was there (its stores, its treasury, its children).",
                "It goes on trading and is at war as before. When a player comes near it wakes, and what it",
                "made while it slept is in its stores. Off, every town keeps its chunks loaded and ticks in full.")
            .define("townLod", true);
        TOWN_LOD_FULL_RANGE = b.comment(
                "How near a town's ground (in blocks) a player must be for it to run in full; within view",
                "distance it still runs, its town-wide planners at a slower beat.")
            .defineInRange("townLodFullRange", 128, 32, 1024);
        TOWN_LOD_AWAY_SECONDS = b.comment(
                "How long a town waits with nobody near before it goes to sleep, in seconds.")
            .defineInRange("townLodAwaySeconds", 60, 5, 3600);
        TOWN_LOD_STEP_SECONDS = b.comment(
                "How often a sleeping town's step runs, in seconds.")
            .defineInRange("townLodStepSeconds", 5, 1, 60);
        TOWN_LOD_WAKE_DAYS = b.comment(                                                   // [long6]
                "A sleeping town with nobody near still has a day of its own in full every this many days asleep",
                "(two towns at a time, in turn), so it farms and builds for real and its rates stay its own. A town",
                "younger than three days of watching never sleeps: it has no rates of its own yet. 0: never.")
            .defineInRange("townLodWakeDays", 2, 0, 60);
        PATH_BUDGET_MS = b.comment(
                "How many milliseconds of each tick the folk may spend finding their way, all told. Past it a",
                "folk's search waits a tick (never one near a player, never two ticks running). 0: no limit.")
            .defineInRange("pathBudgetMs", 10, 0, 50);
        TOWN_TICK_BUDGET_MS = b.comment(
                "How many milliseconds of each tick the towns' own rounds (their elections, homes, streets,",
                "assemblies...) may take, all towns together. Past it the next town waits a tick or more.")
            .defineInRange("townTickBudgetMs", 5, 1, 50);
        b.pop();

        SPEC = b.build();
    }

    // --- convenience readers, safe before the config has loaded ---

    public static int foodInterval() { return read(FOOD_INTERVAL, 3000); }
    public static int chargeInterval() { return read(CHARGE_INTERVAL, 12000); }
    public static boolean upkeepEnabled() { return read(UPKEEP_ENABLED, true); }
    public static boolean wagesEnabled() { return read(WAGES_ENABLED, true); }
    public static int wageInterval() { return read(WAGE_INTERVAL, 24000); }
    public static int freeHires() { return read(FREE_HIRES, 3); }
    public static int maxCrew() { return read(MAX_CREW, 10); }
    public static int defaultZoneRadius() { return read(DEFAULT_ZONE_RADIUS, 12); }
    public static int maxZoneRadius() { return read(MAX_ZONE_RADIUS, 60); }
    public static int levelCurveFactor() { return read(XP_PER_LEVEL_FACTOR, 25); }
    public static boolean loyaltyEnabled() { return read(LOYALTY_ENABLED, true); }
    public static boolean chunkLoading() { return read(CHUNK_LOADING, true); }
    public static int workTickInterval() { return read(WORK_TICK_INTERVAL, 40); }
    public static boolean naturalVillages() { return read(NATURAL_VILLAGES, true); }
    public static int villageSpacing() { return read(VILLAGE_SPACING, 768); }
    public static int villageMinFolk() { return read(VILLAGE_MIN_FOLK, 30); }                    // [grow54] was 8
    public static int villageMaxFolk() { return read(VILLAGE_MAX_FOLK, 40); }                    // [grow54] was 12
    public static int villageSettlerBase() { return read(VILLAGE_SETTLER_BASE, 30); }            // [grow54]
    public static boolean villageBreeding() { return read(VILLAGE_BREEDING, true); }
    public static boolean villageRaids() { return read(VILLAGE_RAIDS, true); }
    public static boolean raidMuster() { return read(RAID_MUSTER, true); }           // [defence]
    public static boolean castleWalls() { return read(CASTLE_WALLS, true); }         // [defence]
    public static int villageGrowthCap() { return read(VILLAGE_GROWTH_CAP, 300); }
    public static double villageGrowthSpeed() { return read(VILLAGE_GROWTH_SPEED, 3.0); }   // [growth5]
    public static int villageFoundingMost() { return read(VILLAGE_FOUNDING_MOST, 500); }
    public static int villageCharterFolk() { return read(VILLAGE_CHARTER_FOLK, 70); }
    public static String foundingWho() { return read(FOUNDING_WHO, "everyone"); }                 // [found23]
    public static int foundingTownsPerPlayer() { return read(FOUNDING_TOWNS_PER_PLAYER, 3); }
    public static boolean foundingFreeKit() { return read(FOUNDING_FREE_KIT, true); }
    public static boolean foundingNeedsItem() { return read(FOUNDING_NEEDS_ITEM, true); }
    public static boolean foundingTravel() { return read(FOUNDING_TRAVEL, true); }
    public static int foundingTravelReach() { return read(FOUNDING_TRAVEL_REACH, 256); }
    public static int foundingSiteReach() { return read(FOUNDING_SITE_REACH, 160); }
    public static boolean foundingHints() { return read(FOUNDING_HINTS, true); }
    public static boolean villageWars() { return read(VILLAGE_WARS, true); }
    public static boolean townBorders() { return read(TOWN_BORDERS, true); }                 // [borders-map]
    public static int townBorderReach() { return read(TOWN_BORDER_REACH, 100); }             // [borders-map]
    public static int battleDetail() { return read(BATTLE_DETAIL, 24); }
    public static int battleDeaths() { return read(BATTLE_DEATHS, 5); }
    public static double battleView() { return read(BATTLE_VIEW, 112); }
    public static int battleScale() { return read(BATTLE_SCALE, 48); }                       // [battle]
    public static boolean siegeDamage() { return read(SIEGE_DAMAGE, true); }
    public static boolean siegeHitsPlayerLand() { return read(SIEGE_PLAYER_LAND, false); }
    public static boolean fireArrows() { return read(FIRE_ARROWS, true); }
    @SuppressWarnings("unchecked")
    public static java.util.List<String> protectedZones() { return (java.util.List<String>) read(PROTECTED_ZONES, java.util.List.of()); }
    public static int villageLoadedChunks() { return read(VILLAGE_LOADED_CHUNKS, 6); }
    public static boolean replaceVillagers() {                                            // [emerald] off: two peoples
        Boolean t = replaceForTests;
        return t != null ? t : read(REPLACE_VILLAGERS, false);
    }

    /** [emerald] Tests: the old takeover switched on (or off) for one test whatever the file says; null for the file's. */
    private static volatile Boolean replaceForTests;

    public static void replaceVillagersForTests(@javax.annotation.Nullable Boolean on) { replaceForTests = on; }
    public static boolean protectTradedVillagers() { return read(PROTECT_TRADED_VILLAGERS, false); }
    public static boolean villageColonies() { return read(VILLAGE_COLONIES, true); }
    public static boolean villagesShareGoods() { return read(VILLAGES_SHARE_GOODS, false); }
    public static int villageColonyAt() { return read(VILLAGE_COLONY_AT, 120); }
    public static int villageWorldCap() { return read(VILLAGE_WORLD_CAP, 2500); }
    public static int villageBuildSpeed() { return read(VILLAGE_BUILD_SPEED, 100); }
    public static boolean villageReshapeLand() { return read(VILLAGE_RESHAPE_LAND, true); }
    public static boolean villagePhantoms() { return read(VILLAGE_PHANTOMS, false); }
    public static double villageCropGrowth() { return read(VILLAGE_CROP_GROWTH, 2.0); }
    public static boolean villageDisasters() { return read(VILLAGE_DISASTERS, true); }          // [disasters]
    public static String villageTheme() { return read(VILLAGE_THEME, "medieval"); }               // [styles]
    public static int villageSparkDays() { return read(VILLAGE_SPARK_DAYS, 10); }
    public static int villageFloodRainDays() { return read(VILLAGE_FLOOD_RAIN_DAYS, 3); }
    public static int villageDroughtDays() { return read(VILLAGE_DROUGHT_DAYS, 6); }
    public static boolean villageWatchPolicesPlayers() { return read(VILLAGE_WATCH_POLICES_PLAYERS, true); }   // [police]
    public static boolean villagePlayerJail() { return read(VILLAGE_PLAYER_JAIL, false); }
    public static int villagePlayerJailSeconds() { return read(VILLAGE_PLAYER_JAIL_SECONDS, 120); }
    public static boolean townLod() { return read(TOWN_LOD, true); }                          // [scale]
    public static int townLodFullRange() { return read(TOWN_LOD_FULL_RANGE, 128); }
    public static int townLodAwaySeconds() { return read(TOWN_LOD_AWAY_SECONDS, 60); }
    public static int townLodStepSeconds() { return read(TOWN_LOD_STEP_SECONDS, 5); }
    public static int townLodWakeDays() { return read(TOWN_LOD_WAKE_DAYS, 2); }                // [long6]
    public static int pathBudgetMs() { return read(PATH_BUDGET_MS, 10); }
    public static int townTickBudgetMs() { return read(TOWN_TICK_BUDGET_MS, 5); }

    /** Config values throw if read before the file is loaded (early world gen,
     *  datagen, a dedicated server still booting) — fall back rather than crash. */
    /**
     * [grow54] Once, when the config loads: a file still holding the old village sizes exactly (8 and 12, as an older
     * build wrote them) is moved to the new ones (30 and 40) and marked done; any other sizes are kept. Logged once.
     */
    public static void migrateVillageSizes() {
        try {
            if (!SPEC.isLoaded()) return;
            com.jrpetty.mcassistant.village.SizeMigration.Result r = com.jrpetty.mcassistant.village.SizeMigration.decide(
                VILLAGE_MIN_FOLK.get(), VILLAGE_MAX_FOLK.get(), VILLAGE_SIZE_MIGRATED.get());
            if (VILLAGE_SIZE_MIGRATED.get() && !r.migrated()) return;          // decided before: nothing to do
            if (r.migrated()) {
                VILLAGE_MIN_FOLK.set(r.min());
                VILLAGE_MAX_FOLK.set(r.max());
                com.mojang.logging.LogUtils.getLogger().info("[MCA-CONFIG] villageMinFolk/villageMaxFolk were the old defaults "
                    + "(8 and 12): moved to {} and {} (villageSizeMigrated set; sizes an admin chose are never changed)", r.min(), r.max());
            }
            VILLAGE_SIZE_MIGRATED.set(true);
            SPEC.save();
        } catch (RuntimeException e) {
            com.mojang.logging.LogUtils.getLogger().warn("[MCA-CONFIG] the village sizes could not be checked: {}", e.toString());
        }
    }

    /**
     * [growth5] Once, when the config loads: a file still holding the old growth cap and colony size exactly (100 and
     * 40) has them moved to the new ones (300 and 120): the old pair held a town at fifty, sending ten away every
     * other day. Any other values are kept. Logged once.
     */
    public static void migrateGrowth() {
        try {
            if (!SPEC.isLoaded() || VILLAGE_GROWTH_MIGRATED.get()) return;
            boolean moved = false;
            if (VILLAGE_GROWTH_CAP.get() == 100) { VILLAGE_GROWTH_CAP.set(300); moved = true; }
            if (VILLAGE_COLONY_AT.get() == 40) { VILLAGE_COLONY_AT.set(120); moved = true; }
            if (moved) com.mojang.logging.LogUtils.getLogger().info("[MCA-CONFIG] villageGrowthCap/villageColonyAt were the old defaults: "
                + "now {} and {} (villageGrowthMigrated set; values an admin chose are never changed)", VILLAGE_GROWTH_CAP.get(), VILLAGE_COLONY_AT.get());
            VILLAGE_GROWTH_MIGRATED.set(true);
            SPEC.save();
        } catch (RuntimeException e) {
            com.mojang.logging.LogUtils.getLogger().warn("[MCA-CONFIG] the growth settings could not be checked: {}", e.toString());
        }
    }

    private static <T> T read(ModConfigSpec.ConfigValue<T> value, T fallback) {
        try {
            T v = value.get();
            return v == null ? fallback : v;
        } catch (IllegalStateException e) {
            return fallback;
        }
    }
}
