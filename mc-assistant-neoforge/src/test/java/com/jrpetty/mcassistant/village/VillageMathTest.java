package com.jrpetty.mcassistant.village;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The relationships between a settlement's numbers, which is where every bug
 * in this system has actually lived. Not one of these checks a value — values
 * are a matter of taste. They check that the parts agree with each other,
 * because the parts disagreeing is what broke villages twice.
 */
class VillageMathTest {

    private static final int MAX_FOLK = 500;

    @Test
    @DisplayName("a village either sees its own output, or has carriers to fetch it")
    void nothingIsEverStranded() {
        // THE BUG THIS EXISTS FOR: stores were read from 32 blocks while plots
        // were staked 60+ out, so a village could not see its own harvest, the
        // plan read "short of food" for ever and the ages never advanced.
        // A town too big to see its own edges is allowed — but only if it has
        // somebody whose job is carrying the far fields' output to the middle.
        for (int folk = 1; folk <= MAX_FOLK; folk++) {
            if (VillageMath.storesRadius(folk) >= VillageMath.plotReach(folk)) continue;
            assertTrue(VillageMath.shapeOf(folk)[VillageMath.HAUL] >= 1,
                "at " + folk + " folk the plots reach " + VillageMath.plotReach(folk)
                + " past stores of " + VillageMath.storesRadius(folk)
                + " and there is no carrier");
        }
    }

    @Test
    void timberMarkOfACity() {
        assertEquals(256, VillageMath.timberMark(12), "a hamlet: the least of it");
        assertEquals(VillageMath.timberWanted(60), VillageMath.timberMark(60), "a town of sixty: the timber for its houses");
        assertEquals(VillageMath.TIMBER_MARK_MOST, VillageMath.timberMark(220), "a city: what its crews lay in a few days, and no more");
        for (int folk = 1; folk < 300; folk++) assertTrue(VillageMath.timberMark(folk) >= VillageMath.timberMark(folk - 1), "shrank at " + folk);
    }

    @Test
    void tooFarToGoAgainToday() {
        assertFalse(VillageMath.tooFarToday(90, 10_900), "a short walk: always");
        assertFalse(VillageMath.tooFarToday(400, 1000), "the morning: out to the far wood");
        assertTrue(VillageMath.tooFarToday(400, 7600), "after dinner, four hundred blocks: no");
        assertFalse(VillageMath.tooFarToday(120, 7600), "a field a hundred and twenty blocks out: yes");
        assertTrue(VillageMath.tooFarToday(120, 9600), "but not an hour and a half before dusk");
        assertFalse(VillageMath.tooFarToday(400, 13_000), "at night nobody is asked");
    }

    @Test
    @DisplayName("[homes97] houses side by side: as many as the stores and the tents call for, never in a village")
    void housesSideBySide() {
        assertEquals(1, VillageMath.homesAtOnce(23, 20, 100_000), "a village under twenty-four: one at a time");
        assertEquals(2, VillageMath.homesAtOnce(30, 16, 966), "[raise466] thirty folk, sixteen in tents, two hundred logs by: two");
        assertEquals(1, VillageMath.homesAtOnce(30, 16, 700), "and one without the timber for another");
        assertEquals(2, VillageMath.homesAtOnce(39, 30, 100_000), "never more than two under forty");
        assertEquals(1, VillageMath.homesAtOnce(226, 91, 0), "nothing in the stores: one, as the blocks come in");
        assertEquals(1, VillageMath.homesAtOnce(226, 0, 40_000), "nobody in a tent: one");
        assertEquals(1, VillageMath.homesAtOnce(226, 4, 40_000), "four in tents: one house does it");
        assertEquals(2, VillageMath.homesAtOnce(226, 5, 40_000), "five: two");
        assertEquals(2, VillageMath.homesAtOnce(226, 91, 800), "two houses' worth past the first: two");
        assertEquals(3, VillageMath.homesAtOnce(226, 91, 1600), "four houses' worth: three");
        assertEquals(7, VillageMath.homesAtOnce(226, 91, 36_800), "Foxford's stores: a city's crews");
        assertEquals(4, VillageMath.homesAtOnce(120, 91, 36_800), "a town of a hundred and twenty: four");
        assertEquals(VillageMath.HOMES_AT_ONCE, VillageMath.homesAtOnce(900, 400, 1_000_000), "never more than eight");
        assertEquals(3, VillageMath.homesAtOnce(400, 91, 1600), "and never more than the stores hold: three");
        for (long blocks = 0; blocks < 20_000; blocks += 100)
            for (int tents = 0; tents < 60; tents += 3) {
                int n = VillageMath.homesAtOnce(120, tents, blocks);
                assertTrue(n >= 1 && n <= VillageMath.HOMES_AT_ONCE, n + " at once");
                assertTrue(n == 1 || (long) (n - 1) * VillageMath.HOUSE_BLOCKS <= blocks, n + " houses on " + blocks + " blocks: not made of anything");
                assertTrue(n == 1 || (n - 1) * VillageMath.BEDS_PER_HOUSE < tents, n + " houses for " + tents + " in tents");
            }
    }

    @Test
    @DisplayName("a settlement small enough to be watched over entirely, is")
    void smallVillagesRunUnattended() {
        // Up to the point where a place outgrows the ring, every plot must sit
        // inside it — that is what "grows while you are away" means.
        for (int folk = 1; folk <= MAX_FOLK; folk++) {
            if (VillageMath.loadedRadiusChunks(folk) >= VillageMath.MAX_LOADED_RADIUS) continue;
            assertTrue(VillageMath.loadedRadiusBlocks(folk) >= VillageMath.plotReach(folk),
                "at " + folk + " folk the ring is " + VillageMath.loadedRadiusBlocks(folk)
                + " but plots go out to " + VillageMath.plotReach(folk)
                + " and the ring is not even at its cap");
        }
    }

    @Test
    @DisplayName("there is room on the ground for everybody's plot")
    void everyPlotHasSomewhereToGo() {
        // Ground is claimed whole and never shared, so the disc a village
        // searches has to hold every plot in it with room to spare for the
        // ground that suits nobody. Three times the bare footprint.
        for (int folk = 8; folk <= MAX_FOLK; folk++) {
            double disc = Math.PI * Math.pow(VillageMath.plotReach(folk), 2);
            double needed = 3.0 * folk * averagePlotFootprint(folk);
            assertTrue(disc >= needed,
                "at " + folk + " folk the search disc is " + (long) disc
                + " but the plots want " + (long) needed);
        }
    }

    /** Mean plot footprint with elbow room, weighted by the hands in each trade at this size. */
    private static double averagePlotFootprint(int folk) {
        int[] shape = VillageMath.shapeOf(folk);
        // farm 8, mine 8, wood 14, the hunting grounds 20 (walked wide), the rest 6 — plus two blocks of elbow.
        int[] radii = { 8, 8, 14, 6, 6, 6, 6, 6, 6, 20 };
        double sum = 0;
        int hands = 0;
        for (int i = 0; i < VillageMath.SLOTS.length; i++) {
            double side = 2 * (radii[i] + 2) + 1;
            sum += shape[i] * side * side;
            hands += shape[i];
        }
        return sum / Math.max(1, hands);
    }

    @Test
    @DisplayName("the ring never grows past what the release covers")
    void ringNeverOutgrowsItsRelease() {
        // A ring released one chunk short of what was taken leaves those
        // chunks ticking for the life of the world.
        for (int folk = 1; folk <= MAX_FOLK; folk++) {
            assertTrue(VillageMath.loadedRadiusChunks(folk) <= VillageMath.MAX_LOADED_RADIUS,
                "at " + folk + " folk the ring outgrew MAX_LOADED_RADIUS");
        }
    }

    @Test
    @DisplayName("every number grows with the village and never shrinks")
    void everythingIsMonotonic() {
        for (int folk = 2; folk <= MAX_FOLK; folk++) {
            assertTrue(VillageMath.searchReach(folk) >= VillageMath.searchReach(folk - 1),
                "search reach shrank at " + folk);
            assertTrue(VillageMath.storesRadius(folk) >= VillageMath.storesRadius(folk - 1),
                "stores radius shrank at " + folk);
            assertTrue(VillageMath.loadedRadiusChunks(folk)
                    >= VillageMath.loadedRadiusChunks(folk - 1),
                "loaded ring shrank at " + folk);
        }
    }

    @Test
    @DisplayName("ten folk come out farmers first: four, two miners, a woodcutter, a smelter, a fisher, a hunter")
    void theStatedShapeHolds() {
        // A promise, asked for in so many words: more farmers. Four of ten, and
        // six of ten at the food (the fisher and the hunter with them).
        int[] shape = VillageMath.shapeOf(10);
        assertEquals(4, shape[0], "farmers");
        assertEquals(2, shape[1], "miners");
        assertEquals(1, shape[2], "woodcutters");
        assertEquals(1, shape[3], "smelter");
        assertEquals(0, shape[4], "no watch in a village of ten");
        assertEquals(1, shape[8], "a fisher");
        assertEquals(1, shape[9], "a hunter");
    }

    @Test
    @DisplayName("the farmers are the biggest trade at every size, and about two in five of a town")
    void farmersLead() {
        for (int folk = 1; folk <= MAX_FOLK; folk++) {
            int[] shape = VillageMath.shapeOf(folk);
            for (int i = 1; i < shape.length; i++) {
                assertTrue(shape[0] >= shape[i], "at " + folk + " folk slot " + i + " has more hands than the farms");
            }
            if (folk >= 20) {
                double share = shape[0] / (double) folk;
                assertTrue(share >= 0.33 && share <= 0.45, "at " + folk + " folk the farmers are " + share + " of the town");
            }
        }
    }

    @Test
    @DisplayName("a village never assigns a trade it is too small for")
    void noTradeOpensEarly() {
        for (int folk = 1; folk <= MAX_FOLK; folk++) {
            int[] shape = VillageMath.shapeOf(folk);
            for (int i = 0; i < shape.length; i++) {
                if (shape[i] > 0) {
                    assertTrue(folk >= VillageMath.SLOTS[i].from(),
                        "slot " + i + " staffed at " + folk
                        + " folk but opens at " + VillageMath.SLOTS[i].from());
                }
            }
        }
    }

    @Test
    @DisplayName("everybody gets a trade — nobody is left over")
    void everyHandIsEmployed() {
        for (int folk = 1; folk <= MAX_FOLK; folk++) {
            int[] shape = VillageMath.shapeOf(folk);
            int placed = 0;
            for (int n : shape) placed += n;
            assertEquals(folk, placed, "at " + folk + " folk, " + placed + " were given trades");
        }
    }

    @Test
    @DisplayName("growing far enough opens every trade there is")
    void growthReachesEveryTrade() {
        // The point of breeding: by twenty, no role in the mod is unreachable.
        int[] shape = VillageMath.shapeOf(20);
        for (int i = 0; i < shape.length; i++) {
            assertTrue(shape[i] > 0,
                "slot " + i + " is still empty in a village of twenty");
        }
    }

    @Test
    @DisplayName("a town of a hundred keeps the shape a village of ten had")
    void theShapeSurvivesScale() {
        // Seven farmers to three miners to two woodcutters is the ratio of the
        // weights. It has to still read that way at a hundred, or the ratio was
        // only ever a special case of ten.
        int[] shape = VillageMath.shapeOf(100);
        assertTrue(shape[0] > shape[1] && shape[1] > shape[2],
            "farmers/miners/woodcutters out of order at a hundred: "
            + shape[0] + "/" + shape[1] + "/" + shape[2]);
        double farmToMine = shape[0] / (double) shape[1];
        double mineToWood = shape[1] / (double) shape[2];
        assertTrue(Math.abs(farmToMine - 7.0 / 3.0) < 0.35,
            "farmers to miners is " + farmToMine + ", wanted about 2.33");
        assertTrue(Math.abs(mineToWood - 1.5) < 0.25,
            "miners to woodcutters is " + mineToWood + ", wanted about 1.5");
        for (int i = 0; i < shape.length; i++) {
            assertTrue(shape[i] > 0, "slot " + i + " empty in a town of a hundred");
        }
    }

    @Test
    @DisplayName("the larder is sized to the mouths that eat out of it")
    void foodCoversThePopulation() {
        // A flat sixty-four is a fortnight for ten and twenty minutes for a
        // hundred. Whatever the number is, it has to be at least a day's real
        // meals or a town declares itself well fed and starves.
        for (int folk = 1; folk <= MAX_FOLK; folk++) {
            int aDay = folk * VillageMath.MEALS_PER_DAY;
            assertTrue(VillageMath.foodWanted(folk) >= aDay,
                "at " + folk + " folk the larder target is " + VillageMath.foodWanted(folk)
                + " but they eat " + aDay + " in a day");
        }
    }

    @Test
    @DisplayName("the iron target pays for the watch's armour and a smith's stock")
    void ironCoversTheWatchAndTheTools() {
        for (int folk = 1; folk <= MAX_FOLK; folk++) {
            int guards = Math.max(1, VillageMath.shapeOf(folk)[VillageMath.GUARD]);
            assertTrue(VillageMath.ironForTheWatch(folk) >= guards * VillageMath.ARMOUR_SET,
                "at " + folk + " folk the watch's armour is under-funded");
            assertTrue(
                VillageMath.ironWanted(folk)
                    >= VillageMath.ironForTheWatch(folk) + VillageMath.SMITH_STOCK,
                "at " + folk + " folk the iron target does not cover the watch and a smith's stock");
            assertTrue(VillageMath.ironForEveryone(folk) >= VillageMath.ironForTheWatch(folk),
                "arming everybody costs less than arming the watch at " + folk);
        }
    }

    @Test
    @DisplayName("what the place needs only ever grows with the place")
    void needsAreMonotonic() {
        for (int folk = 2; folk <= MAX_FOLK; folk++) {
            assertTrue(VillageMath.foodWanted(folk) >= VillageMath.foodWanted(folk - 1),
                "food target shrank at " + folk);
            assertTrue(VillageMath.ironWanted(folk) >= VillageMath.ironWanted(folk - 1),
                "iron target shrank at " + folk);
            assertTrue(VillageMath.diamondsWanted(folk) >= VillageMath.diamondsWanted(folk - 1),
                "diamond target shrank at " + folk);
            assertTrue(VillageMath.stoneWanted(folk) >= VillageMath.stoneWanted(folk - 1),
                "stone target shrank at " + folk);
            assertTrue(VillageMath.timberWanted(folk) >= VillageMath.timberWanted(folk - 1),
                "timber target shrank at " + folk);
        }
    }

    @Test
    @DisplayName("there are enough houses for everyone to have a bed in one")
    void housesCoverThePopulation() {
        for (int folk = 1; folk <= MAX_FOLK; folk++) {
            // Counted in the beds the blueprint really lays, not in an
            // assumed occupancy: the house had ONE bed while this test
            // credited it with three, so the target it was checking was a
            // third of what the village would actually build.
            int beds = VillageMath.housesWanted(folk, true) * VillageMath.BEDS_PER_HOUSE;
            assertTrue(beds * 2 >= folk,
                "at " + folk + " folk the crowded target lays " + beds
                + " beds, not half a town's worth");
            assertTrue(VillageMath.housesWanted(folk, true)
                    >= VillageMath.housesWanted(folk, false),
                "the crowded target is smaller than the roomy one at " + folk);
        }
    }

    @Test
    @DisplayName("the last hand in a trade is never spare")
    void neverStripsTheLastOfATrade() {
        // Re-badging must never take a village's only smelter to staff
        // something else — that is the failure it was written to fix.
        for (int folk = 1; folk <= MAX_FOLK; folk++) {
            for (int slot = 0; slot < VillageMath.SLOTS.length; slot++) {
                assertTrue(!VillageMath.overStaffed(folk, slot, 1),
                    "a lone hand in slot " + slot + " read as spare at " + folk + " folk");
            }
        }
    }

    @Test
    @DisplayName("a trade at exactly its share is not over-staffed")
    void shareIsNotSurplus() {
        for (int folk = 1; folk <= MAX_FOLK; folk++) {
            int[] shape = VillageMath.shapeOf(folk);
            for (int i = 0; i < shape.length; i++) {
                if (shape[i] == 0) continue;
                assertTrue(!VillageMath.overStaffed(folk, i, shape[i]),
                    "slot " + i + " read as over-staffed at its own share ("
                    + shape[i] + " of " + folk + ")");
            }
        }
    }

    /** [gang112] A handful is carried a few steps, not across the country. */
    @Test
    void aLoadIsWorthItsWalk() {
        assertEquals(1, VillageMath.loadWorth(0));
        assertEquals(1, VillageMath.loadWorth(40));
        assertEquals(13, VillageMath.loadWorth(110), "five saplings and an apple stay in the pack");
        for (int b = 1; b < 400; b++) assertTrue(VillageMath.loadWorth(b) >= VillageMath.loadWorth(b - 1) && VillageMath.loadWorth(b) >= 1);
    }

    /** [gang112] The hands the fields can spare for the trees: none on a thin larder, never more than half, never the last two. */
    @Test
    void fieldsSpareHandsByWhatIsPutBy() {
        assertEquals(0, VillageMath.fieldsCanSpare(18, 3), "three days of food: nobody leaves the fields");
        assertEquals(4, VillageMath.fieldsCanSpare(18, 4));
        assertEquals(6, VillageMath.fieldsCanSpare(18, 7));
        assertEquals(9, VillageMath.fieldsCanSpare(18, 12));
        assertEquals(0, VillageMath.fieldsCanSpare(2, 30), "never the last two");
        assertEquals(1, VillageMath.fieldsCanSpare(3, 30));
        for (int hands = 0; hands < 60; hands++) for (int days = 0; days < 40; days++) {
            int n = VillageMath.fieldsCanSpare(hands, days);
            assertTrue(n >= 0 && n * 2 <= hands && (n == 0 || hands - n >= 2), hands + " hands, " + days + " days: " + n);
        }
    }

    @Test
    void sundayGameIsAGameAndNotACrowd() {
        assertEquals(0, VillageMath.sundayPlayers(0));
        assertEquals(10, VillageMath.sundayPlayers(10));
        assertEquals(12, VillageMath.sundayPlayers(20));
        assertEquals(16, VillageMath.sundayPlayers(108));
        assertEquals(20, VillageMath.sundayPlayers(300));
    }

    @Test
    void aBigTownHasMoreThanOneBlockOfAllotments() {
        assertFalse(VillageMath.anotherAllotment(0, 0, 90, 300), "the first is asked for elsewhere");
        assertTrue(VillageMath.anotherAllotment(1, 0, 89, 298));
        assertFalse(VillageMath.anotherAllotment(1, 1, 89, 298), "a plot still free");
        assertFalse(VillageMath.anotherAllotment(1, 0, 7, 298), "too few waiting");
        assertFalse(VillageMath.anotherAllotment(1, 0, 40, 90), "a town of ninety has its one");
        assertTrue(VillageMath.anotherAllotment(3, 0, 89, 298));
        assertFalse(VillageMath.anotherAllotment(4, 0, 89, 298), "four and no more");
    }

    /** [again444] The same way looked for from the same spot: at the old pace for six looks, then slower, never past six times. */
    @Test
    void looksLessOftenWhenItGetsNoNearer() {
        assertEquals(1, VillageMath.lookSlower(0));
        assertEquals(1, VillageMath.lookSlower(6));
        assertEquals(2, VillageMath.lookSlower(7));
        assertEquals(6, VillageMath.lookSlower(11));
        assertEquals(6, VillageMath.lookSlower(500));
    }
}
