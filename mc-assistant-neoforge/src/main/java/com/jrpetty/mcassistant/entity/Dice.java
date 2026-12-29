package com.jrpetty.mcassistant.entity;

import java.util.Random;
import java.util.UUID;

/**
 * [0.384.0] The day's dice: the same all day for the same folk, town or pair (looked at twice, it comes up the same), and a fresh
 * throw the next day. Java's own dice, set by a hash with the day added to it, come up all but the same from one day to the next (a
 * seed one higher moves the first throw by a ten-thousandth): a quarrel with one chance in ten came every day for years between one
 * pair of towns, and never between another. The seed is stirred first (the finish of splitmix64).
 */
final class Dice {
    private Dice() {}

    static Random of(long who, long day) {
        return new Random(stir(who * 0x9E3779B97F4A7C15L + stir(day + 0x632BE59BD9B4E019L)));
    }

    static Random of(UUID who, long day) {
        return of(who.getMostSignificantBits() * 31L + who.getLeastSignificantBits(), day);
    }

    static long stir(long z) {
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }
}
