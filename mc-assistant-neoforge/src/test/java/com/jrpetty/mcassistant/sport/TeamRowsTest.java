package com.jrpetty.mcassistant.sport;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * [sportfix] The team sheet's league row, as the server writes it and the sheet reads it back: every field where the other
 * end looks for it (the League tab once read the colour from a tenth field the row never had, and the client crashed), a
 * name with a bar in it kept to one field, and a short or garbled row read as blanks and noughts, not an error.
 */
class TeamRowsTest {

    @Test
    void leagueRowRoundTrips() {
        TeamRows.League l = new TeamRows.League("The Rovers", 5, 3, 1, 1, 11, 6, 10, 0xB02E26);
        String row = TeamRows.league(l);
        String[] split = TeamRows.split(row);
        assertEquals("L", split[0]);
        String[] f = TeamRows.fields(split);
        assertEquals(TeamRows.L_FIELDS, f.length, "nine fields: " + row);
        assertEquals(l, TeamRows.league(f));
        assertEquals("10", f[TeamRows.L_POINTS], "the points where the sheet reads them");
        assertEquals(Integer.toString(0xB02E26), f[TeamRows.L_COLOUR], "the colour last");
    }

    @Test
    void aBarInANameStaysOneField() {
        String row = TeamRows.league(new TeamRows.League("Rock|Roll\nFC", 1, 1, 0, 0, 2, 0, 3, 0x3352C0));
        String[] f = TeamRows.fields(TeamRows.split(row));
        assertEquals(TeamRows.L_FIELDS, f.length);
        assertEquals("Rock/Roll FC", TeamRows.league(f).name());
        assertEquals(3, TeamRows.league(f).points());
    }

    @Test
    void aShortOrGarbledRowReadsAsNoughts() {
        TeamRows.League l = TeamRows.league(TeamRows.fields(TeamRows.split("L|The Greens|2|1")));
        assertEquals("The Greens", l.name());
        assertEquals(2, l.played());
        assertEquals(1, l.won());
        assertEquals(0, l.points());
        assertEquals(0, l.colour());
        TeamRows.League bad = TeamRows.league(new String[]{ "X", "two", "", null });
        assertEquals(0, bad.played());
        assertEquals(0, bad.colour());
        assertEquals(TeamRows.league(new String[0]).name(), "");
        assertNull(TeamRows.split("L"));
        assertNull(TeamRows.split("nonsense"));
    }

    @Test
    void theFieldNumbersMatchTheWrittenOrder() {
        TeamRows.League l = new TeamRows.League("A", 7, 4, 2, 1, 9, 5, 14, 0x123456);
        String[] f = TeamRows.fields(TeamRows.split(TeamRows.league(l)));
        assertEquals("7", f[TeamRows.L_PLAYED]);
        assertEquals("4", f[TeamRows.L_WON]);
        assertEquals("2", f[TeamRows.L_DRAWN]);
        assertEquals("1", f[TeamRows.L_LOST]);
        assertEquals("9", f[TeamRows.L_FOR]);
        assertEquals("5", f[TeamRows.L_AGAINST]);
    }
}
