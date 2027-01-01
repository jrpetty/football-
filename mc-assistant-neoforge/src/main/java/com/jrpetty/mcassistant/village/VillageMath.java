package com.jrpetty.mcassistant.village;

/**
 * The arithmetic a settlement runs on, with no Minecraft in it.
 *
 * <p>These numbers used to live in three different files that had no idea the
 * others existed, and that is exactly how villages came to be blind to their
 * own harvest: plots were staked sixty blocks out while the stores were read
 * from thirty-two, and nothing anywhere was in a position to notice. The
 * numbers are one thing now, in one place, and the test beside this file
 * asserts the relationships BETWEEN them rather than the values themselves —
 * because the values are a matter of taste and the relationships are not.
 *
 * <p>Deliberately free of Minecraft types so it can be run in an ordinary
 * test on an ordinary machine, which is the only reason any of it is checked
 * at all.
 */
public final class VillageMath {

    private VillageMath() {}

    /** The shape a settlement is measured against: ten folk, four of them
     *  farming. Not a cap — a village of twenty wants twice of everything. */
    public static final int VILLAGE_SIZE = 10;

    /** Chunks a young settlement keeps awake around itself. */
    public static final int LOADED_RADIUS = 4;

    /**
     * The most ground a settlement ever keeps ticking while you are away.
     * Eight chunks is a 17x17 square — about what vanilla keeps awake around
     * world spawn — and it is a CAP, not a target. A town of a hundred spreads
     * further than this, and its outermost plots simply work when somebody is
     * in the area rather than around the clock. That is a deliberate trade: a
     * four-hundred-block city ticking for free is not something a server can
     * be asked to pay for.
     */
    public static final int MAX_LOADED_RADIUS = 8;

    /** How far a folk's ground search scans outward from where it starts. One
     *  number for every trade: the ring, the stores and the plots all have to
     *  be reasoned about together, and they cannot be while each trade reaches
     *  a different distance. */
    public static final int SCAN = 48;

    /** The furthest a search will ever start from the heart. A town has to be
     *  allowed to spread or its people have nowhere to work; it does not have
     *  to be allowed to spread without limit. */
    public static final int MAX_REACH = 520;

    /**
     * How far a folk's ground search STARTS from the village heart.
     *
     * <p>Grows with the SQUARE ROOT of the headcount, because what a village
     * needs is AREA and area goes as the square of the radius. Growing it
     * linearly would have a town of a hundred reaching to the horizon; growing
     * it not at all — which is what it did until now — packs a hundred plots
     * into a space that fits twenty, and eighty of those people would have
     * stood in the square with no trade for ever, because ground here is
     * claimed whole and never shared.
     *
     * <p>The coefficient carries three times the bare footprint of the plots,
     * because a farmer needs water and a miner needs stone and most ground
     * suits neither.
     */
    public static int searchReach(int folk) {
        double spread = 20.0 * Math.sqrt(Math.max(0, folk - 8));
        return (int) Math.min(MAX_REACH, Math.max(TOWN_FIELDS, Math.round(12 + spread)));
    }

    /**
     * The nearest a field, a wood or a mine is looked for: beyond the town's first
     * block of lots (TownPlan: the square, the ring street, two lots and the next
     * street, forty-one blocks), with a plot's own width to spare. The town's ground
     * is for its streets and houses.
     */
    public static final int TOWN_FIELDS = 50;

    /** The furthest a plot can end up from the heart. EVERYTHING ELSE IS
     *  DERIVED FROM THIS rather than guessed alongside it — the ring, the
     *  stores, whether the place needs carriers at all. Three numbers guessed
     *  separately is precisely how a village came to be unable to see its own
     *  harvest. */
    public static int plotReach(int folk) {
        return searchReach(folk) + SCAN;
    }

    /**
     * Chunks kept awake. Derived from the plots so a small settlement is
     * covered entirely, then capped — see {@link #MAX_LOADED_RADIUS}. A
     * village up to about twenty runs completely unattended; a town past that
     * keeps its heart and its inner ring alive and works its far fields when
     * you are near.
     */
    public static int loadedRadiusChunks(int folk) {
        return loadedRadiusChunks(folk, MAX_LOADED_RADIUS);
    }

    /** The same, with the cap the server is willing to pay for. */
    public static int loadedRadiusChunks(int folk, int cap) {
        int chunks = (plotReach(folk) + 15) / 16;              // ceiling
        return Math.max(LOADED_RADIUS, Math.min(Math.max(LOADED_RADIUS, cap), chunks));
    }

    /** The same ring in blocks. */
    public static int loadedRadiusBlocks(int folk) {
        return loadedRadiusChunks(folk) * 16;
    }

    /** How far out the village's own stores are counted from: as far as its plots
     *  reach. It was capped at the core (128), and a town of sixty-six with its mines a
     *  hundred and fifty blocks out could not see the iron banked in them — its Iron Age
     *  read "short of iron" with the iron sitting in its own chests. The count is one
     *  sweep of the loaded chunks' chest lists, cached for ten seconds a village. */
    public static int storesRadius(int folk) {
        return Math.min(MAX_REACH + SCAN, plotReach(folk) + 8);
    }

    // ------------------------------------------------------------ trade shares

    /** One trade's share of a full village, and the headcount it opens at. */
    public record Slot(int weight, int from, int max) {
        Slot(int weight, int from) { this(weight, from, Integer.MAX_VALUE); }
    }

    /** The live table's trades that every town has (the crafts wait on their
     *  buildings, so they are left out). Farmers, miners, woodcutters, smelter,
     *  watch, carrier, storekeeper, pen, boat, hunt. */
    public static final Slot[] SLOTS = {
        new Slot(7, 1),    // FARM
        new Slot(3, 2),    // MINE
        new Slot(2, 3),    // WOOD
        new Slot(1, 6),    // SMELT
        new Slot(1, 11),   // GUARD
        new Slot(1, 12),   // HAUL
        new Slot(1, 13),   // STORE
        new Slot(1, 14),   // RANCH
        new Slot(1, 8),    // FISH
        new Slot(1, 10, 4),   // HUNT: up to four, however big the town (the game would not last)
    };

    /** Index of the carrier in {@link #SLOTS} — the trade a town past its own
     *  eyesight cannot do without. */
    public static final int HAUL = 5;

    /**
     * Which trade the next pair of hands should take: whichever is furthest
     * below its share, ties going to the trade the village wants most of.
     * Returns an index into {@link #SLOTS}, or -1 when the settlement is too
     * small to want anything at all.
     */
    public static int pick(int folk, int[] have) {
        int total = Math.max(1, folk);
        int best = -1;
        double bestDeficit = -Double.MAX_VALUE;
        int bestWeight = 0;
        // The shares scaled to fit the hands there are, as the live table's are (Villages.fit): the
        // weights of the trades a town this size has add up to more than ten once it has its fishers
        // and hunters, and unscaled the farmers' share would take every hand.
        int weights = 0;
        for (Slot s : SLOTS) if (total >= s.from()) weights += s.weight();
        double fit = weights <= VILLAGE_SIZE ? 1.0 : VILLAGE_SIZE / (double) weights;
        for (int i = 0; i < SLOTS.length; i++) {
            if (total < SLOTS[i].from() || (i < have.length && have[i] >= SLOTS[i].max())) continue;
            double target = Math.min(SLOTS[i].max(), SLOTS[i].weight() * total / (double) VILLAGE_SIZE * fit);
            double deficit = target - (i < have.length ? have[i] : 0);
            if (deficit > bestDeficit
                || (deficit == bestDeficit && SLOTS[i].weight() > bestWeight)) {
                bestDeficit = deficit;
                bestWeight = SLOTS[i].weight();
                best = i;
            }
        }
        return best;
    }

    /**
     * Is this trade carrying more hands than the shape calls for? Never true
     * of a trade down to its last hand, whatever the arithmetic says — the
     * last farmer in a village is not spare.
     */
    public static boolean overStaffed(int folk, int slot, int have) {
        if (slot < 0 || slot >= SLOTS.length) return have > 0;
        double target = Math.min(SLOTS[slot].max(), SLOTS[slot].weight() * Math.max(1, folk) / (double) VILLAGE_SIZE);
        return have > Math.max(1, (int) Math.ceil(target));
    }

    // ------------------------------------------------ what the place needs
    //
    // Every one of these used to be a constant: sixty-four food, sixty-four
    // iron, eight diamonds, whether the settlement was ten people or a
    // hundred. Sixty-four food is a fortnight's larder for ten and about
    // twenty minutes' eating for a hundred, so a town would have declared
    // itself well fed and then starved. A village works out what it needs from
    // how many mouths and hands it actually has.

    /** Meals one pair of hands eats in a Minecraft day. A folk eats a ration
     *  every 6750 ticks of work (the assistants' 3000, and more than twice as long:
     *  villagers are not hired hands on a clock, and keep two meals a day), against
     *  a 24000-tick day. */
    public static final int MEALS_PER_DAY = 4;

    /** Iron in a full set of armour: helmet 5, chest 8, legs 7, boots 4. */
    public static final int ARMOUR_SET = 24;

    /** Iron in one trade's tool, near enough — a pickaxe or axe is three. */
    public static final int TOOL_IRON = 3;

    /**
     * Food the stores should hold: a day of actual meals for actual people,
     * with a floor so a hamlet still keeps a sensible larder. At ten folk that
     * is the sixty-four it always was; at a hundred it is five hundred, because
     * a hundred people eat a hundred people's worth. It is the same day's meals
     * a village must have put by before it raises a child ({@link #larderForBirth}),
     * so a village that is growing is a village whose larder is full.
     */
    public static int foodWanted(int folk) {
        return Math.max(64, folk * MEALS_PER_DAY);
    }

    /** Food in the stores before a child is raised: a day's meals for everybody. */
    public static int larderForBirth(int folk) {
        return Math.max(0, folk) * MEALS_PER_DAY;
    }

    /** [ages7] The headcount an age's stock is sized to, at most (Villages.ageWants). */
    public static final int AGE_FOLK = 24;

    /**
     * [ages7] The food an age asks to see in the stores before the next: a day's meals for a town of up to {@link #AGE_FOLK}
     * ({@link #foodWanted}), and half a day's for every mouth past that. A day's meals for everybody climbed away from a
     * town that was drawing households faster than its fields widened (each newcomer four more, and the road open while
     * nobody went hungry); the larder before a child stays a full day's ({@link #larderForBirth}).
     */
    public static int ageFood(int folk) {
        int sized = Math.min(Math.max(0, folk), AGE_FOLK);
        return foodWanted(sized) + Math.max(0, folk - AGE_FOLK) * MEALS_PER_DAY / 2;
    }

    /**
     * [ages7] The timber the Wood Age asks to see put by: what the houses it still asks for are made of (forty-eight a house,
     * {@link #timberWanted}'s measure) and half a stack of logs over as a working stock. It asked for six houses' timber for a
     * town of twenty-four or more (two hundred and eighty-eight) while its builders spent every log on the next house for the
     * tents at the edge and its smelters burnt the rest for charcoal: two real-ground towns, every other want met, held
     * under it from their fourth day to their sixteenth, one with nine houses up. A survival player out of the Wood Age has
     * a roof and a pile of logs, not a year's.
     */
    /** [ages7] The timber a town keeps by it once its first house stands: a hundred and twenty-eight planks' worth. */
    public static final int WOOD_STOCK = 32;

    public static int woodAgeTimber(int folk, int homesBuilt) {
        return WOOD_STOCK + 48 * Math.max(0, woodAgeHouses(folk) - Math.max(0, homesBuilt));
    }

    /**
     * [ages7] The homes the Wood Age asks to see standing before the Stone Age: its first house, whatever its size (the beds
     * for the rest are {@link #bedsForAge}'s). Two for a town of a dozen held a growth soak's town in the Wood Age from its
     * fourth day with everything else met: its builders could not pay for a second house out of a thinned wood.
     */
    public static int woodAgeHouses(int folk) {
        return 1;
    }

    /**
     * [tents] The share of a town sleeping in tents at the edge: its tents' beds against its headcount, nought to one.
     */
    public static double tentShare(int tents, int folk) {
        if (folk <= 0 || tents <= 0) return 0.0;
        return Math.min(1.0, tents / (double) folk);
    }

    /** [tents] Past this share of the town in tents nobody new is drawn by the work but a lone hand now and then. */
    public static final double DRAW_TENTS_MOST = 0.25;
    /** [tents] Past this share not even the lone hand: the town houses the folk it has first. */
    public static final double TRICKLE_TENTS_MOST = 0.5;
    /** [tents] From this share in tents (and {@link #HOMES_FIRST_TENTS} tents or more) the town's builders put homes first. */
    public static final double HOMES_FIRST_SHARE = 0.15;
    public static final int HOMES_FIRST_TENTS = 4;
    /** [tents] Once homes are first, they stay first till the tents are down to this share (Villages.homesFirst). */
    public static final double HOMES_FIRST_OFF = 0.10;

    /** [gang112] The fewest things worth carrying so many blocks to the stores on their own: one from forty blocks or less, one in eight past it. */
    public static int loadWorth(int blocks) {
        return blocks <= 40 ? 1 : blocks / 8;
    }

    /**
     * [gang112] How many of so many farmers (or fishers) the town can send to the trees for a day, with this many days of food put by: none
     * under four days, a quarter, a third past six, half past nine; and never the last two.
     */
    public static int fieldsCanSpare(int hands, int days) {
        if (days < 4 || hands <= 2) return 0;
        return Math.max(0, Math.min(hands - 2, days >= 9 ? hands / 2 : days >= 6 ? hands / 3 : hands / 4));
    }

    /** [walk425] Under this many blocks nobody thinks twice about the walk to its plot; the ticks a block of it takes over hill and street; the hour the work out there ends. */
    public static final int A_LONG_WALK = 96, TICKS_A_BLOCK = 8, LIGHT_GOES = 11_000;

    /** [walk425] At this time of day, with its plot so far off: is the walk there longer than the time it would have to work at it? */
    public static boolean tooFarToday(double blocks, int timeOfDay) {
        return blocks >= A_LONG_WALK && timeOfDay < 12_000 && LIGHT_GOES - timeOfDay < 2 * blocks * TICKS_A_BLOCK;
    }

    /**
     * [homes97] From this many folk a town may have more than one house going up at once. [raise466] Twenty-four, two at the most till it is
     * forty: a new town of thirty, ten to sixteen of them in tents, had a second crew allowed it and a hundred and fifty to two hundred
     * logs lying in its stores, and put its houses up one after another all the same.
     */
    public static final int HOMES_BESIDE_FOLK = 24, HOMES_BESIDE_TOWN = 40;
    /** [homes97] The most houses a town has going up at once, [street425] a city: a town under a hundred and sixty, four. */
    public static final int HOMES_AT_ONCE = 8, HOMES_AT_ONCE_TOWN = 4;
    /** [street425] And one more past four for every so many folk. */
    public static final int FOLK_A_HOUSE_CREW = 32;
    /** [homes97] What a house comes to in blocks of timber and stone, near enough, and how many houses' worth past the last calls for another. */
    public static final int HOUSE_BLOCKS = 400, HOUSES_A_CREW = 2;

    /**
     * [homes97] How many houses a town puts up side by side: one, and another for every two houses' worth of blocks in its
     * stores; never more than its size has crews for, nor than it takes to empty its tents (four beds a house). One in a town under twenty-four, two in one under forty.
     * [street425] Four was the most whether the town was forty or four hundred: one of two hundred and fifty-nine, a hundred and twenty-four of
     * them waiting for a home, had five builders and thirteen thousand blocks of wood and stone in its stores, and put up two houses a day.
     */
    public static int homesAtOnce(int folk, int tents, long blocks) {
        if (folk < HOMES_BESIDE_FOLK) return 1;
        long byStores = 1 + Math.max(0, blocks) / ((long) HOUSE_BLOCKS * HOUSES_A_CREW);
        int byTents = (Math.max(0, tents) + BEDS_PER_HOUSE - 1) / BEDS_PER_HOUSE;
        return (int) Math.max(1, Math.min(folk < HOMES_BESIDE_TOWN ? 2 : homesMost(folk), Math.min(byStores, byTents)));
    }

    /** [street425] The most houses a town of so many has the hands to have going up at once. */
    public static int homesMost(int folk) {
        return Math.max(HOMES_AT_ONCE_TOWN, Math.min(HOMES_AT_ONCE, folk / FOLK_A_HOUSE_CREW));
    }

    /** [tents] Do the builders put homes ahead of everything but the age's own buildings: a sixth or more of the town in tents. */
    public static boolean homesFirst(int tents, int folk) {
        return tents >= HOMES_FIRST_TENTS && tentShare(tents, folk) >= HOMES_FIRST_SHARE;
    }

    /**
     * [ages7] How much slower word of the work gets about while the town has folk sleeping in tents at the edge (Settlers.drawGap):
     * not at all while a tenth of the town or fewer are in tents; then sharply slower, four times as slow at a quarter (past
     * which the road all but shuts: {@link #DRAW_TENTS_MOST}). A real-ground town of a hundred and nine drawn by the work had
     * seventy-two in tents and two houses: households kept coming to a town with nowhere to put them. [tents] The old scale
     * (three times at most, from a quarter) was undone by the town's size, which sped the road as fast: a town of a hundred
     * and eighty-five with three in four of its folk in tents still drew a household every five hours.
     */
    public static double tentScale(int tents, int folk) {
        double share = tentShare(tents, folk);
        if (share <= 0.10) return 1.0;
        return Math.min(4.0, 1.0 + (share - 0.10) * 20.0);
    }

    /**
     * [beds78] The share of the folk an age wants in a bed before the next, in hundredths, by the age the town is in: a
     * quarter for the Stone Age, two in five for the Iron, then more than half and seven in ten. It was all but one in ten
     * from the start, and a growing town (always behind its own newcomers and births) sat in its age for want of beds with
     * everything else done.
     */
    private static final int[] BED_SHARE = { 25, 40, 55, 70 };

    /** [beds78] The share of the folk, in hundredths, the next age wants in a bed (0 past the last age that asks). */
    public static int bedShare(int ageOrdinal) {
        return ageOrdinal >= 0 && ageOrdinal < BED_SHARE.length ? BED_SHARE[ageOrdinal] : 0;
    }

    /** [beds78] How many of the folk must have a bed before the town comes out of this age (Wood 0 to Diamond 3), rounded up. */
    public static int bedsForAge(int ageOrdinal, int folk) {
        return (Math.max(0, folk) * bedShare(ageOrdinal) + 99) / 100;
    }

    /** Iron to put a full set of armour on every watchman — the first call on
     *  a settlement's metal, because they are the ones walking at things in
     *  the dark. */
    public static int ironForTheWatch(int folk) {
        return Math.max(1, shapeOf(folk)[GUARD]) * ARMOUR_SET;
    }

    /** Iron to armour everybody, not just the watch — what a town works
     *  towards once its own people are the thing worth protecting. */
    public static int ironForEveryone(int folk) {
        return folk * ARMOUR_SET;
    }

    /** A smith's working stock: what the workshop keeps in hand for tools as they wear. */
    public static final int SMITH_STOCK = 32;

    /**
     * What the Iron Age is actually asking for: the watch in armour, and a smith's stock
     * for the tools. It asked for a decent tool in every hand on top — three iron a head,
     * four hundred for a village of a hundred — and the real-terrain long games, whose
     * miners bring in a handful of iron a day, reached the Iron Age by day six and could
     * never leave it.
     */
    public static int ironWanted(int folk) {
        return Math.max(64, ironForTheWatch(folk) + SMITH_STOCK);
    }

    /** Diamonds: a pickaxe for every mining crew, and never fewer than the
     *  eight it takes to say a town has diamonds at all. A diamond pickaxe is
     *  what makes obsidian — and therefore the last age — possible. */
    public static int diamondsWanted(int folk) {
        int miners = Math.max(1, shapeOf(folk)[MINE]);
        return Math.max(8, 3 * Math.max(1, miners / 6));
    }

    /** Beds the house blueprint actually lays. Two, along the side walls. */
    public static final int BEDS_PER_HOUSE = 4;

    /** Roofs. Two beds apiece, so the crowded target beds out most of a town
     *  and the roomy one gets a young village started. */
    public static int housesWanted(int folk, boolean crowded) {
        return crowded ? Math.max(2, folk / 3) : Math.max(1, folk / 4);
    }

    /** Timber: what the houses on the list are actually made of. */
    public static int timberWanted(int folk) {
        // Forty-eight a house: a house is seventy-odd blocks of which the floor and
        // much of the wall go up in stone when there is any. At ninety-six a
        // house the nineteen folk of a three-day-old village wanted three hundred
        // and eighty-four logs and planks in the stores before they would call
        // themselves out of the Wood Age — more than they would ever have, because
        // every house they built spent it.
        return Math.max(96, housesWanted(folk, false) * 48);
    }

    /** [work97] The most timber a town's share of woodcutters is measured by: what every crew it may have lays in a few days. */
    public static final int TIMBER_MARK_MOST = 1200;

    /** [again444] How many times slower a folk that has not got off the spot looks for the same way again, by how many looks running have left it
     *  there: as before for the first six, then slower and slower, to six times. */
    public static int lookSlower(int noNearer) {
        return Math.max(1, Math.min(6, noNearer - 5));
    }

    /**
     * [work97] The logs a town puts by before it can spare an axe. The timber for its houses while it is small; a town of two
     * hundred goes on building four or five at a time, not two hundred, and its mark went on growing with its folk: thirty-seven
     * of them cut wood, most two hundred blocks and more from home, with four thousand logs in the stores.
     */
    public static int timberMark(int folk) {
        return Math.max(256, Math.min(TIMBER_MARK_MOST, timberWanted(folk)));
    }

    /** Stone: the wall, the smeltery, and the houses that follow them. */
    public static int stoneWanted(int folk) {
        return Math.max(192, folk * 16);
    }

    /** Coal: fuel for the forge, and torches for everybody down a hole. */
    public static int coalWanted(int folk) {
        return Math.max(32, folk * 2);
    }

    /** Obsidian for the way out of the world. Fixed: a portal is a portal
     *  whether ten people built it or five hundred. */
    public static int obsidianWanted(int folk) {
        return 10;
    }

    /** [allot441] Plots to a block of allotments, the most blocks a town lays out, and the folk to each after the first. */
    public static final int ALLOTMENT_PLOTS = 4, ALLOTMENT_BLOCKS = 4, ALLOTMENT_FOLK = 50;

    /**
     * [allot441] Another block of allotments, once every plot is let and as many households again as a block has plots are waiting for one:
     * a city of three hundred had four plots, and close on ninety households with no garden. The first is asked for elsewhere.
     */
    public static boolean anotherAllotment(int blocks, int free, int gardenless, int folk) {
        return blocks > 0 && blocks < Math.min(ALLOTMENT_BLOCKS, folk / ALLOTMENT_FOLK) && free == 0
            && gardenless >= (blocks + 1) * ALLOTMENT_PLOTS;
    }

    /** Index of the watch and the mine in {@link #SLOTS}. */
    public static final int GUARD = 4;
    public static final int MINE = 1;

    /**
     * The shape a village of this size settles into, as a count per slot —
     * what you would get by handing out every pair of hands in turn.
     */
    public static int[] shapeOf(int folk) {
        int[] have = new int[SLOTS.length];
        for (int i = 0; i < folk; i++) {
            int pick = pick(i + 1, have);
            if (pick >= 0) have[pick]++;
        }
        return have;
    }

    /** [sunday426] How many play at tag on the square of a Sunday, of so many folk: all of a hamlet, and in a city no more than a game is any good with. */
    public static int sundayPlayers(int folk) {
        return folk <= 12 ? Math.max(0, folk) : Math.min(20, 12 + (folk - 12) / 24);
    }
}
