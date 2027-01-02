package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.village.OwnWords;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.PositionalRandomFactory;

/**
 * [alike107] One folk's own dice (VillageFolkEntity.getRandom): the game's, as they were, but knowing whose they are. So a line picked with them
 * (FolkTalk.pick, in some two thousand places) is picked as that folk would: out of the ones it leans to, not what it has just said, nor what
 * somebody has just said beside it.
 */
final class Tongue implements RandomSource {

    private final VillageFolkEntity folk;
    private final RandomSource dice;
    /** The last things it said, as OwnWords.key has them. */
    private final int[] said = new int[14];
    private int at;

    /** What was last said by anybody, where and when: a line heard a minute ago is not said again next to it. */
    private static final int LATELY = 40;
    private static final int[] KEYS = new int[LATELY];
    private static final double[] X = new double[LATELY], Z = new double[LATELY];
    private static final long[] WHEN = new long[LATELY];
    private static int next;

    Tongue(VillageFolkEntity folk, RandomSource dice) {
        this.folk = folk;
        this.dice = dice;
    }

    static void resetForTests() {
        synchronized (KEYS) {
            java.util.Arrays.fill(KEYS, 0);
        }
    }

    String pick(String[] options) {
        if (options.length == 1) return options[0];
        int[] own = new int[said.length];                                       // newest first
        for (int i = 0; i < own.length; i++) own[i] = said[Math.floorMod(at - 1 - i, said.length)];
        int i = OwnWords.choose(self(folk), nature(folk), options, own, near(), dice.nextDouble());
        String line = options[i];
        if (line != null && line.length() > 3) {
            int k = OwnWords.key(line);
            said[at] = k;
            at = (at + 1) % said.length;
            synchronized (KEYS) {
                int n = next++ % LATELY;
                KEYS[n] = k;
                X[n] = folk.getX();
                Z[n] = folk.getZ();
                WHEN[n] = folk.level().getGameTime();
            }
        }
        return line;
    }

    private int[] near() {
        int[] out = new int[LATELY];
        int n = 0;
        long now = folk.level().getGameTime();
        synchronized (KEYS) {
            for (int i = 0; i < LATELY; i++) {
                if (KEYS[i] == 0 || now - WHEN[i] > 3600 || now < WHEN[i]) continue;
                double dx = X[i] - folk.getX(), dz = Z[i] - folk.getZ();
                if (dx * dx + dz * dz < 40.0 * 40.0) out[n++] = KEYS[i];
            }
        }
        return n == 0 ? NONE : java.util.Arrays.copyOf(out, n);
    }

    private static final int[] NONE = new int[0];

    /** What tells it from every other. */
    static long self(VillageFolkEntity f) {
        return f.getUUID().getMostSignificantBits() ^ Long.rotateLeft(f.getUUID().getLeastSignificantBits(), 23);
    }

    static int nature(VillageFolkEntity f) {
        Social.Life life = f.life();
        if (life == null) return 0;
        return (life.has(Social.Trait.CHEERFUL) ? OwnWords.CHEERFUL : 0) | (life.has(Social.Trait.GRUMPY) ? OwnWords.GRUMPY : 0) | (life.has(Social.Trait.SHY) ? OwnWords.SHY : 0)
            | (life.has(Social.Trait.SOCIABLE) ? OwnWords.SOCIABLE : 0) | (life.has(Social.Trait.CURIOUS) ? OwnWords.CURIOUS : 0);
    }

    // ------------------------------------------------------------------ the dice, as they were

    @Override public RandomSource fork() { return dice.fork(); }
    @Override public PositionalRandomFactory forkPositional() { return dice.forkPositional(); }
    @Override public void setSeed(long seed) { dice.setSeed(seed); }
    @Override public int nextInt() { return dice.nextInt(); }
    @Override public int nextInt(int bound) { return dice.nextInt(bound); }
    @Override public long nextLong() { return dice.nextLong(); }
    @Override public boolean nextBoolean() { return dice.nextBoolean(); }
    @Override public float nextFloat() { return dice.nextFloat(); }
    @Override public double nextDouble() { return dice.nextDouble(); }
    @Override public double nextGaussian() { return dice.nextGaussian(); }
}
