package com.jrpetty.mcassistant.net;

/**
 * [wire111] Text for a packet, never longer than the packet takes. A string a character over its limit is an exception while the packet is
 * written, and an exception there puts the player off the server: a long enough list of titles, or a card with much on it, did. What is
 * written for a player to read goes through here first.
 */
public final class Wire {

    private Wire() {}

    /** The text, cut to this many characters: at the end of a line if it has lines, else at a word, and "…" where it stops. */
    public static String fit(String s, int most) {
        if (s == null) return "";
        if (s.length() <= most) return s;
        if (most <= 1) return s.substring(0, Math.max(0, most));
        int line = s.lastIndexOf('\n', most - 1);
        if (line >= most / 2) return s.substring(0, line);                       // (one fact a line: the last whole one)
        int end = most - 1, word = s.lastIndexOf(' ', end);
        if (word >= end - 24 && word > 0) end = word;
        if (Character.isHighSurrogate(s.charAt(end - 1))) end--;                 // never half a letter
        return s.substring(0, end) + "…";
    }
}
