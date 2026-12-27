package com.jrpetty.mcassistant.village;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * [ages7] The ages' wants as a town grows (VillageMath.woodAgeHouses, bedsForAge, ageFood, tentScale) and the list the
 * screens read (AgeTrack). The Wood Age asked for room for everybody and three spare; a real-ground town drawing households
 * faster than it built never had it, and sat in the Wood Age at two hundred and fifty folk with nine houses.
 */
class AgeRulesTest {

    /** The Wood Age's houses and beds as Villages.ageWants reckons them: are both met? */
    private static boolean woodHousesMet(int folk, int housing, int homesBuilt) {
        AgeTrack.Row houses = new AgeTrack.Row("Houses", "houses", AgeTrack.Kind.COUNT, homesBuilt, VillageMath.woodAgeHouses(folk), folk, "");
        AgeTrack.Row beds = new AgeTrack.Row("Beds", "houses", AgeTrack.Kind.SHARE, Math.min(folk, housing), VillageMath.bedsForAge(0, folk), folk, "");
        return houses.met() && beds.met();
    }

    /** The old rule: no house, or fewer than three beds to spare. */
    private static boolean oldWoodHousesMet(int folk, int housing, int homesBuilt) {
        return !(homesBuilt < 1 || folk >= housing - 2);
    }

    @Test
    @DisplayName("a town whose newcomers fill every bed they bring still comes out of the Wood Age once its first houses stand")
    void growthDoesNotHoldTheWoodAge() {
        // A town of 110: two houses, every newcomer in a tent with a bed of its own (room exactly the headcount).
        assertFalse(oldWoodHousesMet(110, 110, 2), "the old rule held it");
        assertTrue(woodHousesMet(110, 110, 2), "a bed each and two houses: met");
        // [beds78] A quarter of the folk in a bed is enough for the Stone Age, however many are still to be housed.
        assertTrue(woodHousesMet(250, 63, 9), "sixty-three of two hundred and fifty");
        assertFalse(woodHousesMet(250, 62, 9), "one short of a quarter");
        assertTrue(woodHousesMet(40, 10, 3), "ten of forty");
        // But not with fewer, nor before any house stands.
        assertFalse(woodHousesMet(40, 9, 3), "nine of forty");
        assertFalse(woodHousesMet(30, 40, 0), "no house yet");
        assertTrue(woodHousesMet(30, 40, 1), "its first house, whatever its size");
        assertTrue(woodHousesMet(10, 12, 1), "a hamlet of ten, one house");
    }

    @Test
    @DisplayName("each age wants a bed for more of the folk than the last: 25, 40, 55, then 70 in a hundred; the last asks for none")
    void bedsByAge() {
        int[] want = { 25, 40, 55, 70, 0 };
        for (int age = 0; age < want.length; age++) {
            assertEquals(want[age], VillageMath.bedShare(age));
            assertEquals(want[age], VillageMath.bedsForAge(age, 100));
        }
        assertEquals(1, VillageMath.bedsForAge(0, 1), "rounded up: a hamlet of one still wants its bed");
        assertEquals(3, VillageMath.bedsForAge(0, 9));
        assertEquals(0, VillageMath.bedsForAge(0, 0));
        assertEquals(0, VillageMath.bedShare(-1));
    }

    @Test
    @DisplayName("the age's larder grows with the town at half the rate past twenty-four; the stocks are sized to twenty-four")
    void food() {
        assertEquals(VillageMath.foodWanted(10), VillageMath.ageFood(10));
        assertEquals(96, VillageMath.ageFood(24));
        assertEquals(96 + 86 * 2, VillageMath.ageFood(110));
        assertTrue(VillageMath.ageFood(250) < VillageMath.foodWanted(250));
        assertTrue(VillageMath.ageFood(250) > VillageMath.ageFood(110), "still more for more mouths");
    }

    @Test
    @DisplayName("the Wood Age's timber is what the houses it still asks for are made of, and a working stock over")
    void timber() {
        assertEquals(80, VillageMath.woodAgeTimber(30, 0));
        assertEquals(32, VillageMath.woodAgeTimber(30, 1));
        assertEquals(32, VillageMath.woodAgeTimber(110, 2));
        assertEquals(32, VillageMath.woodAgeTimber(250, 9), "a working stock, however many homes");
        assertEquals(80, VillageMath.woodAgeTimber(8, 0), "a hamlet's one house");
        assertTrue(VillageMath.woodAgeTimber(30, 0) < VillageMath.timberWanted(24), "less than the six houses' it asked for");
    }

    @Test
    @DisplayName("word of a town in tents slows the road sharply; past a quarter in tents it all but shuts")
    void tents() {
        assertEquals(1.0, VillageMath.tentScale(0, 50), 1e-9);
        assertEquals(1.0, VillageMath.tentScale(5, 50), 1e-9, "a tenth in tents: no slower");
        assertEquals(2.0, VillageMath.tentScale(15, 100), 1e-9, "three in twenty: twice as slow");
        assertEquals(4.0, VillageMath.tentScale(25, 100), 1e-9, "a quarter: four times");
        assertEquals(4.0, VillageMath.tentScale(137, 185), 1e-9, "three in four: four times (and the road shut besides)");
        assertEquals(1.0, VillageMath.tentScale(5, 0), 1e-9);
        assertEquals(0.0, VillageMath.tentShare(0, 40), 1e-9);
        assertEquals(0.5, VillageMath.tentShare(20, 40), 1e-9);
        assertEquals(1.0, VillageMath.tentShare(50, 40), 1e-9);
        assertTrue(VillageMath.tentShare(137, 185) > VillageMath.TRICKLE_TENTS_MOST, "the soak's town: past even the trickle");
        assertTrue(VillageMath.tentShare(30, 110) > VillageMath.DRAW_TENTS_MOST);
    }

    @Test
    @DisplayName("the builders put homes first once a sixth of the town is in tents")
    void homesFirst() {
        assertFalse(VillageMath.homesFirst(0, 40));
        assertFalse(VillageMath.homesFirst(3, 12), "three tents in a hamlet: not yet");
        assertFalse(VillageMath.homesFirst(5, 50), "a tenth: not yet");
        assertTrue(VillageMath.homesFirst(8, 50));
        assertTrue(VillageMath.homesFirst(137, 185));
    }

    @Test
    @DisplayName("every want shows, met or not, with its figures; the board says what is still to do")
    void track() {
        List<AgeTrack.Row> rows = List.of(
            new AgeTrack.Row("Food in the stores", "food in the stores", AgeTrack.Kind.STOCK, 96, 120, 0, ""),
            new AgeTrack.Row("Somewhere to store things", "somewhere to store things", AgeTrack.Kind.BUILDING, 1, 1, 0, "built"),
            new AgeTrack.Row("Timber", "timber", AgeTrack.Kind.STOCK, 140, 288, 0, ""),
            new AgeTrack.Row("Houses", "houses", AgeTrack.Kind.COUNT, 1, 2, 31, ""),      // (a count of two, as a later age might ask)
            new AgeTrack.Row("Beds", "houses", AgeTrack.Kind.SHARE, 5, 8, 31, ""),
            new AgeTrack.Row("A well", "a well", AgeTrack.Kind.BUILDING, 0, 1, 0, "going up"));
        AgeTrack.Track t = new AgeTrack.Track("the Wood Age", "the Stone Age", rows, "");
        assertEquals(1, t.metCount());
        assertEquals("140 / 288", rows.get(2).amounts());
        assertEquals("5 of 31 have a bed (8 needed)", rows.get(4).amounts());
        assertEquals("1 / 2 built", rows.get(3).amounts());
        assertEquals("going up", rows.get(5).amounts());
        assertEquals("Waiting for the Stone Age on: 24 food in the stores, 148 timber, 1 more house, beds for 3 more folk, a well.", t.waitingLine(0));
        assertEquals("Waiting for the Stone Age on: 24 food in the stores, 148 timber and 3 more.", t.waitingLine(2));
        assertEquals("Done: somewhere to store things.", t.doneLine());
        assertEquals(0.5F, rows.get(5).progress(), 1e-6);
        AgeTrack.Row upHouse = new AgeTrack.Row("Houses", "houses", AgeTrack.Kind.COUNT, 0, 1, 31, "going up");
        assertEquals(0.5F, upHouse.progress(), 1e-6);
        assertEquals("0 / 1 built, one going up", upHouse.amounts());
        assertEquals(5 / 8F, rows.get(4).progress(), 1e-6);
        // The journal's text: the block reads back as written, and the page under it is left as it was.
        String text = AgeTrack.toText(t) + "Village at 1, 2 (Redhurst) — 31 folk.";
        AgeTrack.Track back = AgeTrack.fromText(text);
        assertNotNull(back);
        assertEquals(t, back);
        assertEquals("Village at 1, 2 (Redhurst) — 31 folk.", AgeTrack.rest(text));
        assertEquals(null, AgeTrack.fromText("Village at 1, 2."));
        AgeTrack.Track done = new AgeTrack.Track("the Iron Age", "the Diamond Age", List.of(rows.get(1)), "");
        assertTrue(done.waitingLine(0).startsWith("Everything the Diamond Age asks for is in hand"));
    }
}
