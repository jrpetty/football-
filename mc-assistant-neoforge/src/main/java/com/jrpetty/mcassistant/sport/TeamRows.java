package com.jrpetty.mcassistant.sport;

import java.util.Arrays;

/**
 * [sportfix] The rows of the team sheet's page as both ends read them (entity/SportTeams writes them, client/TeamScreen
 * reads them): one fact a line, a letter, a bar, then its fields between bars. Each kind of row has its fields in a fixed
 * order here, so the writer and the reader cannot drift apart again (the league row once went out with nine fields and was
 * read as ten: the sheet crashed on its League tab). A row read back with fields missing or garbled reads as blank or
 * nought in those places, never an error: a short row from an older server is a row with less in it.
 */
public final class TeamRows {

    private TeamRows() {}

    /** The league row's fields, in order: name, played, won, drawn, lost, for, against, points, colour. */
    public static final int L_NAME = 0, L_PLAYED = 1, L_WON = 2, L_DRAWN = 3, L_LOST = 4, L_FOR = 5, L_AGAINST = 6, L_POINTS = 7, L_COLOUR = 8,
        L_FIELDS = 9;

    /** A team's line in the league table. */
    public record League(String name, int played, int won, int drawn, int lost, int scored, int conceded, int points, int colour) {}

    /** The league row's text, its letter first: "L|name|P|W|D|L|for|against|points|colour". */
    public static String league(League l) {
        return "L|" + clean(l.name()) + '|' + l.played() + '|' + l.won() + '|' + l.drawn() + '|' + l.lost() + '|' + l.scored() + '|'
            + l.conceded() + '|' + l.points() + '|' + (l.colour() & 0xFFFFFF);
    }

    /** A league row's fields (after "L|", split on the bars) read back; whatever is missing or garbled reads as blank or nought. */
    public static League league(String[] f) {
        return new League(str(f, L_NAME), num(f, L_PLAYED), num(f, L_WON), num(f, L_DRAWN), num(f, L_LOST), num(f, L_FOR), num(f, L_AGAINST),
            num(f, L_POINTS), num(f, L_COLOUR) & 0xFFFFFF);
    }

    /** A page's line split into its letter and its fields ({"L", ...}), or null if it is not a row (no letter and bar). */
    public static String[] split(String line) {
        if (line == null || line.length() < 2 || line.charAt(1) != '|') return null;
        String[] f = line.substring(2).split("\\|", -1);
        String[] out = new String[f.length + 1];
        out[0] = line.substring(0, 1);
        System.arraycopy(f, 0, out, 1, f.length);
        return out;
    }

    /** The fields of a split line, without its letter. */
    public static String[] fields(String[] split) {
        return split == null || split.length < 2 ? new String[0] : Arrays.copyOfRange(split, 1, split.length);
    }

    /** The field at i, or blank. */
    public static String str(String[] f, int i) {
        return f != null && i >= 0 && i < f.length && f[i] != null ? f[i] : "";
    }

    /** The field at i as a whole number, or nought. */
    public static int num(String[] f, int i) {
        String s = str(f, i).trim();
        if (s.isEmpty()) return 0;
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** A name made safe for a row: no bar (it would split the row), no line break (it would end it). */
    public static String clean(String s) {
        return s == null ? "" : s.replace('|', '/').replace('\n', ' ').replace('\r', ' ');
    }
}
