package com.jrpetty.mcassistant.village;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class WordingTest {

    private static void says(String want, String was) { assertEquals(want, Wording.tidy(was)); }

    @Test
    void putsRight() {
        says("There \u2014 a pair of iron boots, fresh off the anvil.", "There \u2014 a iron boots, fresh off the anvil.");
        says("There \u2014 an iron sword, fresh off the anvil.", "There \u2014 a iron sword, fresh off the anvil.");
        says("All tidy \u2014 picked up 1 item.", "All tidy \u2014 picked up 1 items.");
        says("Farm's tended \u2014 harvested and replanted 1 crop.", "Farm's tended \u2014 harvested and replanted 1 crops.");
        says("They want an oak sapling and an egg.", "They want a oak sapling and a egg.");
        says("An axe from the stores", "A axe from the stores");
        says("I need a pickaxe.", "I need an pickaxe.");
        says("1 torch, 1 loaf, 1 more day", "1 torches, 1 loaves, 1 more days");
        says("a pair of shears for the rancher", "a shears for the rancher");
    }

    @Test
    void leavesAlone() {
        for (String s : new String[]{ "21 items", "1.1 days", "day 1 logs were short", "a one-off", "a useful unit", "an hour ago, an honest day", "a ewe and a union",
            "a pair of iron boots", "a man in boots", "Stall A is mine", "He's a grand old one", "1 of items like that", "Class A or B", "it's a usual thing", "in a hurry",
            "an old hand, an egg, an iron door", "a", "", "level 1 houses", "Bananas are fine", "ma always said", "10,1 coins" }) says(s, s);
    }
}
